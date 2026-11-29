package com.courseproj.ticketing.service;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.OrganizerStatsDto;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Organizer;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.RemainingStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Platform governance rule configuration, escrow fund settlement, desensitized organizer
 * statistics, and auditable admin query service corresponding to UML {@code SettlementService}
 * (REQ-014 / REQ-015 / REQ-016 / REQ-020).
 */
public class SettlementService {
  private final TicketDatabase database;
  private final AuthService authService;
  private final Clock clock;

  /**
   * Constructs a {@link SettlementService} using the system default clock.
   *
   * @param database transactional persistence facade
   * @param authService RBAC authentication service
   */
  public SettlementService(TicketDatabase database, AuthService authService) {
    this(database, authService, Clock.systemDefaultZone());
  }

  /**
   * Constructs a {@link SettlementService} with an explicit reference clock.
   *
   * @param database transactional persistence facade
   * @param authService RBAC authentication service
   * @param clock reference clock for rule configuration audit entries
   */
  public SettlementService(TicketDatabase database, AuthService authService, Clock clock) {
    this.database = requireNonNull(database, "database");
    this.authService = requireNonNull(authService, "authService");
    this.clock = requireNonNull(clock, "clock");
  }

  /**
   * Updates the global platform commission, postponement/cancellation penalty, and tiered refund
   * configuration after verifying {@code cancelPenaltyRate > delayPenaltyRate >= 0} (REQ-014).
   *
   * @param adminUserId acting platform administrator user ID
   * @param newRule candidate platform rule
   * @return saved PlatformRule
   * @throws PermissionDeniedException if caller is not an ADMIN
   * @throws ValidationException if rates are negative or cancelPenaltyRate <= delayPenaltyRate
   */
  public PlatformRule configureRules(String adminUserId, PlatformRule newRule) {
    return database
        .transactionManager()
        .executeInTransaction(
            () -> {
              UserAccount admin = authService.requireAuthenticatedRole(adminUserId, UserRole.ADMIN);
              PlatformRule checkedRule = requireNonNull(newRule, "newRule");
              checkedRule.validateRule();
              database.settlementRepository().saveCurrentRule(checkedRule);
              database
                  .auditLogRepository()
                  .append(
                      new AuditLog(
                          DomainConstants.AUDIT_LOG_ID_PREFIX + UUID.randomUUID(),
                          admin.getUserId(),
                          UserRole.ADMIN,
                          AuditAction.RULE_CONFIG,
                          checkedRule.getRuleId(),
                          LocalDateTime.now(clock),
                          "Configured global rule: commission="
                              + checkedRule.getCommissionRate().toPlainString()
                              + ", delayPenalty="
                              + checkedRule.getDelayPenaltyRate().toPlainString()
                              + ", cancelPenalty="
                              + checkedRule.getCancelPenaltyRate().toPlainString()));
              return checkedRule;
            });
  }

  /**
   * Retrieves the active global platform rule for display on organizer application and checkout UI.
   *
   * @return active PlatformRule
   */
  public PlatformRule getCurrentRule() {
    return database.settlementRepository().getCurrentRule();
  }

  /**
   * Settles escrow funds for a concluded or canceled event using the rate snapshot locked on the
   * event, deducting platform commission and triggered penalties, and updating organizer income.
   *
   * @param adminUserId acting platform administrator user ID
   * @param eventId target event ID
   * @param now settlement timestamp
   * @return persisted EventSettlement statement
   * @throws PermissionDeniedException if caller is not an ADMIN
   * @throws InvalidStateTransitionException if event has neither concluded nor been canceled
   */
  public EventSettlement settleEventFunds(
      String adminUserId, String eventId, LocalDateTime now) {
    return database
        .transactionManager()
        .executeInTransaction(
            () -> {
              UserAccount admin = authService.requireAuthenticatedRole(adminUserId, UserRole.ADMIN);
              String cleanEventId = requireNonBlank(eventId, "eventId");
              LocalDateTime checkedNow = requireNonNull(now, "now");
              Event event = requireExistingEvent(cleanEventId);
              assertSettleableEventStatus(event);
              if (database
                  .settlementRepository()
                  .findSettlementByEventId(cleanEventId)
                  .isPresent()) {
                throw new RuleViolationException("Event has already been settled: " + cleanEventId);
              }

              List<Ticket> eventTickets = database.ticketRepository().findByEventId(cleanEventId);
              Money grossSales = computeSettleableGrossSales(event, eventTickets);
              Money commissionAmount = grossSales.multiplyRate(event.getCommissionRateSnapshot());
              Money penaltyAmount = event.calculateTriggeredPenalty();

              Organizer organizer =
                  database
                      .userRepository()
                      .findOrganizerById(event.getOrganizerId())
                      .orElseThrow(
                          () ->
                              new ValidationException(
                                  "Owning organizer not found: " + event.getOrganizerId()));

              EventSettlement settlement =
                  new EventSettlement(
                      DomainConstants.SETTLEMENT_ID_PREFIX + UUID.randomUUID(),
                      cleanEventId,
                      organizer.getOrganizerId(),
                      grossSales,
                      commissionAmount,
                      penaltyAmount,
                      checkedNow);
              organizer.addSettledIncome(settlement.getNetIncome());

              database.settlementRepository().saveSettlement(settlement);
              database.userRepository().save(organizer);
              database
                  .auditLogRepository()
                  .append(
                      new AuditLog(
                          DomainConstants.AUDIT_LOG_ID_PREFIX + UUID.randomUUID(),
                          admin.getUserId(),
                          UserRole.ADMIN,
                          AuditAction.SETTLEMENT_EXECUTE,
                          cleanEventId,
                          checkedNow,
                          "Settled event funds to platform/organizer ledger: net="
                              + settlement.getNetIncome()));
              return settlement;
            });
  }

  /**
   * Computes desensitized sales by purchase date, total participant count, capacity tier, and
   * organizer revenue for an event without exposing buyer names or phone numbers (REQ-015/REQ-020).
   *
   * @param callerUserId acting organizer (owner) or platform admin user ID
   * @param eventId target event ID
   * @param now query timestamp (records sensitive query audit log when called by ADMIN)
   * @return desensitized OrganizerStatsDto
   * @throws PermissionDeniedException if caller is neither owning ORGANIZER nor ADMIN
   */
  public OrganizerStatsDto viewDesensitizedStats(
      String callerUserId, String eventId, LocalDateTime now) {
    return database
        .transactionManager()
        .executeInTransaction(
            () -> {
              UserAccount caller = authService.requireAuthenticatedUser(callerUserId);
              if (!caller.hasRole(UserRole.ADMIN) && !caller.hasRole(UserRole.ORGANIZER)) {
                throw new PermissionDeniedException(
                    "Only owning ORGANIZER or ADMIN may view event statistics");
              }
              String cleanEventId = requireNonBlank(eventId, "eventId");
              LocalDateTime checkedNow = requireNonNull(now, "now");
              Event event = requireExistingEvent(cleanEventId);
              if (caller.hasRole(UserRole.ORGANIZER)
                  && !caller.getUserId().equals(event.getOrganizerId())) {
                throw new PermissionDeniedException(
                    "Organizer " + caller.getUserId() + " does not own event " + cleanEventId);
              }
              if (event.getMaxCapacity() <= 0) {
                throw new ValidationException(
                    "Cannot compute statistics for event without configured capacity: "
                        + cleanEventId);
              }

              OrganizerStatsDto stats = buildDesensitizedStats(event);
              if (caller.hasRole(UserRole.ADMIN)) {
                database
                    .auditLogRepository()
                    .append(
                        new AuditLog(
                            DomainConstants.AUDIT_LOG_ID_PREFIX + UUID.randomUUID(),
                            caller.getUserId(),
                            UserRole.ADMIN,
                            AuditAction.ADMIN_QUERY_SENSITIVE,
                            cleanEventId,
                            checkedNow,
                            "Admin queried desensitized event statistics and organizer revenue"));
              }
              return stats;
            });
  }

  /**
   * Allows a platform administrator to inspect ticket records for an event while automatically
   * recording an immutable ADMIN_QUERY_SENSITIVE audit log entry (REQ-016 / REV-005).
   *
   * @param adminUserId acting platform administrator user ID
   * @param eventId target event ID
   * @param now query timestamp
   * @return tickets associated with the event
   * @throws PermissionDeniedException if caller is not an ADMIN
   */
  public List<Ticket> adminQueryEventTickets(
      String adminUserId, String eventId, LocalDateTime now) {
    return database
        .transactionManager()
        .executeInTransaction(
            () -> {
              UserAccount admin = authService.requireAuthenticatedRole(adminUserId, UserRole.ADMIN);
              String cleanEventId = requireNonBlank(eventId, "eventId");
              LocalDateTime checkedNow = requireNonNull(now, "now");
              requireExistingEvent(cleanEventId);
              List<Ticket> tickets = database.ticketRepository().findByEventId(cleanEventId);
              database
                  .auditLogRepository()
                  .append(
                      new AuditLog(
                          DomainConstants.AUDIT_LOG_ID_PREFIX + UUID.randomUUID(),
                          admin.getUserId(),
                          UserRole.ADMIN,
                          AuditAction.ADMIN_QUERY_SENSITIVE,
                          cleanEventId,
                          checkedNow,
                          "Admin queried event ticket records (count=" + tickets.size() + ")"));
              return tickets;
            });
  }

  /**
   * Queries immutable audit logs matching time range, operator ID, and action type (REQ-016).
   *
   * @param adminUserId acting platform administrator user ID
   * @param filter multi-condition filter
   * @return matching immutable AuditLog entries
   * @throws PermissionDeniedException if caller is not an ADMIN
   */
  public List<AuditLog> queryAuditLogs(String adminUserId, AuditLogFilter filter) {
    return database
        .transactionManager()
        .executeInTransaction(
            () -> {
              authService.requireAuthenticatedRole(adminUserId, UserRole.ADMIN);
              return database.auditLogRepository().query(filter);
            });
  }

  private Event requireExistingEvent(String cleanEventId) {
    return database
        .eventRepository()
        .findById(cleanEventId)
        .orElseThrow(() -> new ValidationException("Event not found: " + cleanEventId));
  }

  private static void assertSettleableEventStatus(Event event) {
    if (event.getStatus() != EventStatus.FINISHED && event.getStatus() != EventStatus.CANCELED) {
      throw new InvalidStateTransitionException(
          "Event must be FINISHED or CANCELED before settlement; current: " + event.getStatus());
    }
  }

  private Money computeSettleableGrossSales(Event event, List<Ticket> tickets) {
    if (!database
        .waitlistRepository()
        .findActiveQueueByEventOrdered(event.getEventId())
        .isEmpty()) {
      throw new RuleViolationException(
          "Cannot settle event while WAITING waitlist entries remain unrefunded");
    }
    assertNoPendingOrders(event);
    Money gross = sumActiveTicketsMatchingSoldCount(event, tickets);
    reconcilePaidOrders(event, tickets, gross);
    return gross;
  }

  private void assertNoPendingOrders(Event event) {
    if (event.getReservedCount() > 0) {
      throw new RuleViolationException(
          "Cannot settle event while reserved seats remain: " + event.getReservedCount());
    }
    if (!database
        .orderRepository()
        .findByEventAndStatus(event.getEventId(), OrderStatus.PENDING)
        .isEmpty()) {
      throw new RuleViolationException("Cannot settle event while PENDING orders remain open");
    }
  }

  private void reconcilePaidOrders(Event event, List<Ticket> tickets, Money gross) {
    Map<String, Money> activeAmountByOrder = new HashMap<>();
    for (Ticket ticket : tickets) {
      if (isActiveNonRefundedTicket(ticket.getStatus())) {
        activeAmountByOrder.put(ticket.getOrderId(), ticket.getPaidAmount());
      }
    }
    List<Order> paidOrders =
        database.orderRepository().findByEventAndStatus(event.getEventId(), OrderStatus.PAID);
    Money paidTotal = Money.ZERO;
    for (Order order : paidOrders) {
      Money ticketAmount = activeAmountByOrder.get(order.getOrderId());
      if (ticketAmount == null || !ticketAmount.equals(order.getAmount())) {
        throw new RuleViolationException(
            "PAID order is not backed by an active non-refunded ticket: " + order.getOrderId());
      }
      paidTotal = paidTotal.add(order.getAmount());
    }
    if (paidOrders.size() != activeAmountByOrder.size() || !paidTotal.equals(gross)) {
      throw new RuleViolationException(
          "Escrow PAID orders disagree with active tickets for event " + event.getEventId());
    }
  }

  private static Money sumActiveTicketsMatchingSoldCount(Event event, List<Ticket> tickets) {
    if (event.getStatus() == EventStatus.CANCELED) {
      if (event.getSoldCount() > 0) {
        throw new RuleViolationException(
            "Cannot settle CANCELED event while soldCount remains unrefunded");
      }
      for (Ticket ticket : tickets) {
        if (ticket.getStatus() != TicketStatus.REFUNDED
            && ticket.getStatus() != TicketStatus.WAITLIST_REFUNDED) {
          throw new RuleViolationException(
              "Cannot settle CANCELED event while non-refunded ticket exists: "
                  + ticket.getTicketId());
        }
      }
      return Money.ZERO;
    }

    Money gross = Money.ZERO;
    int activeTicketCount = 0;
    for (Ticket ticket : tickets) {
      if (ticket.getStatus() == TicketStatus.WAITLISTING) {
        throw new RuleViolationException(
            "Cannot settle FINISHED event while WAITLISTING ticket remains unrefunded: "
                + ticket.getTicketId());
      }
      if (isActiveNonRefundedTicket(ticket.getStatus())) {
        activeTicketCount++;
        gross = gross.add(ticket.getPaidAmount());
      }
    }
    if (activeTicketCount != event.getSoldCount()) {
      throw new RuleViolationException(
          "Event soldCount ("
              + event.getSoldCount()
              + ") disagrees with non-refunded ticket count ("
              + activeTicketCount
              + ")");
    }
    return gross;
  }

  private OrganizerStatsDto buildDesensitizedStats(Event event) {
    List<Ticket> tickets = database.ticketRepository().findByEventId(event.getEventId());
    int activeParticipants = 0;
    Money grossRevenue = Money.ZERO;
    Map<LocalDate, Integer> dailySales = new TreeMap<>();
    for (Ticket ticket : tickets) {
      if (isActiveNonRefundedTicket(ticket.getStatus())) {
        activeParticipants++;
        grossRevenue = grossRevenue.add(ticket.getPaidAmount());
        LocalDate purchaseDate = ticket.getPurchaseTime().toLocalDate();
        dailySales.merge(purchaseDate, 1, Integer::sum);
      }
    }

    Optional<EventSettlement> settledOpt =
        database.settlementRepository().findSettlementByEventId(event.getEventId());
    Money effectiveGross = settledOpt.map(EventSettlement::getGrossSales).orElse(grossRevenue);
    Money netIncome =
        settledOpt
            .map(EventSettlement::getNetIncome)
            .orElseGet(
                () -> {
                  Money commission = effectiveGross.multiplyRate(event.getCommissionRateSnapshot());
                  return effectiveGross
                      .subtract(commission)
                      .subtract(event.calculateTriggeredPenalty());
                });

    Organizer organizer =
        database
            .userRepository()
            .findOrganizerById(event.getOrganizerId())
            .orElseThrow(
                () ->
                    new ValidationException(
                        "Owning organizer not found: " + event.getOrganizerId()));
    RemainingStatus displayStatus =
        (event.getStatus() == EventStatus.CANCELED || event.getStatus() == EventStatus.FINISHED)
            ? RemainingStatus.SOLD_OUT
            : event.getRemainingStatus();

    return OrganizerStatsDto.builder()
        .eventId(event.getEventId())
        .maxCapacity(event.getMaxCapacity())
        .activeParticipantCount(activeParticipants)
        .remainingStatus(displayStatus)
        .salesCountByDate(dailySales)
        .grossTicketRevenue(effectiveGross)
        .estimatedOrSettledNetIncome(netIncome)
        .organizerDelayCount(organizer.getDelayCount())
        .build();
  }

  private static boolean isActiveNonRefundedTicket(TicketStatus status) {
    return status == TicketStatus.UNUSED
        || status == TicketStatus.CHECKED_IN
        || status == TicketStatus.EXPIRED;
  }
}
