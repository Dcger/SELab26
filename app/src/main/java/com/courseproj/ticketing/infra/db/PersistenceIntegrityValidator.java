package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.model.DomainPreconditions.checkedAddExact;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.infra.db.entity.AuditLogEntity;
import com.courseproj.ticketing.infra.db.entity.CommentEntity;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
import com.courseproj.ticketing.infra.db.entity.WaitlistEntryEntity;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventRevision;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Shared cross-table referential integrity, uniqueness, immutability, and query-filter predicates
 * guaranteeing identical semantics across {@link InMemoryTicketDatabase} and
 * {@link RoomTicketDatabase}.
 */
final class PersistenceIntegrityValidator {
  private PersistenceIntegrityValidator() {
    throw new AssertionError("Utility validator class cannot be instantiated");
  }

  static void validateUserUpsert(
      UserEntity candidate, UserEntity existingById, UserEntity existingByUsername) {
    if (existingByUsername != null
        && !existingByUsername.userId.equals(candidate.userId)) {
      throw new ValidationException(
          "Username already exists: " + candidate.username);
    }
    if (existingById != null) {
      PersistenceMutationGuards.verifyUserUpdateMonotonicity(candidate, existingById);
    }
  }

  static void validateEventUpsert(
      EventEntity candidate,
      UserEntity organizer,
      EventEntity existingEvent,
      PlatformRule activeRule) {
    if (organizer == null
        || !UserRole.ORGANIZER.name().equals(organizer.role)) {
      throw new ValidationException(
          "Event organizerId must reference an existing ORGANIZER account: "
              + candidate.organizerId);
    }
    if (existingEvent != null) {
      Event prev = EntityMappers.toDomain(existingEvent);
      Event next = EntityMappers.toDomain(candidate);
      EventRevision.validate(prev, next);
      if ((prev.getStatus() == EventStatus.DRAFT || prev.getStatus() == EventStatus.REJECTED)
          && next.getStatus() == EventStatus.PENDING_REVIEW
          && activeRule != null
          && (next.getCommissionRateSnapshot().compareTo(activeRule.getCommissionRate()) != 0
              || next.getDelayPenaltyRateSnapshot().compareTo(activeRule.getDelayPenaltyRate()) != 0
              || next.getCancelPenaltyRateSnapshot().compareTo(activeRule.getCancelPenaltyRate())
                  != 0)) {
        throw new RuleViolationException(
            "Entering PENDING_REVIEW must lock current active platform rule rates");
      }
    }
  }

  static void validateOrderUpsert(
      OrderEntity candidate,
      UserEntity buyer,
      EventEntity event,
      OrderEntity existingOrder,
      OrderEntity activePendingForPair,
      OrderEntity existingByTxn,
      TicketEntity existingTicket) {
    if (buyer == null || !UserRole.PARTICIPANT.name().equals(buyer.role)) {
      throw new ValidationException(
          "Order userId must reference an existing PARTICIPANT account: " + candidate.userId);
    }
    if (event == null) {
      throw new ValidationException(
          "Order eventId must reference an existing event: " + candidate.eventId);
    }
    if (OrderStatus.PENDING.name().equals(candidate.status)
        && activePendingForPair != null
        && !activePendingForPair.orderId.equals(candidate.orderId)) {
      throw new RuleViolationException(
          "User already holds an active PENDING order for event " + candidate.eventId);
    }
    if (candidate.transactionId != null
        && existingByTxn != null
        && !existingByTxn.orderId.equals(candidate.orderId)) {
      throw new RuleViolationException(
          "Duplicate payment transactionId across orders: "
              + candidate.transactionId);
    }
    if (existingOrder != null) {
      PersistenceMutationGuards.verifyOrderUpdateMonotonicity(candidate, existingOrder);
    }
    verifyRefundedOrderMatchesTicket(candidate, existingTicket);
  }

  private static void verifyRefundedOrderMatchesTicket(
      OrderEntity candidate, TicketEntity existingTicket) {
    if (!OrderStatus.REFUNDED.name().equals(candidate.status) || existingTicket == null) {
      return;
    }
    if (!TicketStatus.REFUNDED.name().equals(existingTicket.status)
        && !TicketStatus.WAITLIST_REFUNDED.name().equals(existingTicket.status)) {
      return;
    }
    String orderRefund =
        candidate.refundedAmount == null ? candidate.amount : candidate.refundedAmount;
    String ticketRefund =
        existingTicket.refundedAmount == null
            ? existingTicket.paidAmount
            : existingTicket.refundedAmount;
    if (!Money.of(orderRefund).equals(Money.of(ticketRefund))) {
      throw new RuleViolationException(
          "Refunded order amount must match refunded ticket amount for " + candidate.orderId);
    }
  }

  static void verifyTicketReferences(
      TicketEntity candidate, OrderEntity order, EventEntity event, UserEntity buyer) {
    if (order == null || event == null || buyer == null) {
      throw new ValidationException(
          "Ticket must reference existing order, event, and user records");
    }
    if (!order.userId.equals(candidate.userId)
        || !order.eventId.equals(candidate.eventId)
        || !order.amount.equals(candidate.paidAmount)) {
      throw new ValidationException(
          "Ticket userId, eventId, and paidAmount must match originating order "
              + order.orderId);
    }
    PersistenceMutationGuards.verifyTicketOrderEligibility(candidate, order);
  }

  static void validateTicketUniqueness(
      TicketEntity candidate,
      TicketEntity existingById,
      TicketEntity existingByOrder,
      TicketEntity existingByQr,
      Collection<TicketEntity> eventTickets) {
    if (existingByOrder != null
        && !existingByOrder.ticketId.equals(candidate.ticketId)) {
      throw new RuleViolationException(
          "Order already associated with another ticket: " + candidate.orderId);
    }
    if (candidate.qrCode != null
        && existingByQr != null
        && !existingByQr.ticketId.equals(candidate.ticketId)) {
      throw new RuleViolationException(
          "Duplicate ticket QR code rejected: " + candidate.qrCode);
    }
    if (existingById != null) {
      PersistenceMutationGuards.verifyTicketUpdateMonotonicity(candidate, existingById);
    }
    verifyActiveSeatExclusivity(candidate, eventTickets);
  }

  private static void verifyActiveSeatExclusivity(
      TicketEntity candidate, Collection<TicketEntity> eventTickets) {
    String candidateSeat = candidate.seatNumber;
    if (candidateSeat == null
        || !isSeatOccupyingStatus(candidate.status)) {
      return;
    }
    for (TicketEntity other : eventTickets) {
      if (!other.ticketId.equals(candidate.ticketId)
          && isSeatOccupyingStatus(other.status)
          && candidateSeat.equals(other.seatNumber)) {
        throw new RuleViolationException(
            "Seat " + candidateSeat + " is already occupied in event " + candidate.eventId);
      }
    }
  }

  private static boolean isSeatOccupyingStatus(String statusName) {
    return TicketStatus.UNUSED.name().equals(statusName)
        || TicketStatus.CHECKED_IN.name().equals(statusName)
        || TicketStatus.EXPIRED.name().equals(statusName);
  }

  static void verifyWaitlistReferences(
      WaitlistEntryEntity candidate, OrderEntity order, UserEntity buyer, EventEntity event) {
    if (order == null
        || buyer == null
        || event == null
        || !OrderMode.WAITLIST.name().equals(order.mode)
        || !order.userId.equals(candidate.userId)
        || !order.eventId.equals(candidate.eventId)) {
      throw new ValidationException(
          "WaitlistEntry must reference a matching WAITLIST order, user, and event");
    }
    PersistenceMutationGuards.verifyWaitlistOrderStatus(candidate, order);
  }

  static void validateWaitlistUniqueness(
      WaitlistEntryEntity candidate,
      WaitlistEntryEntity existingById,
      WaitlistEntryEntity existingByOrder,
      WaitlistEntryEntity activeWaitingForPair,
      Collection<WaitlistEntryEntity> eventEntries) {
    if (existingByOrder != null
        && !existingByOrder.waitlistId.equals(candidate.waitlistId)) {
      throw new RuleViolationException(
          "WAITLIST order already bound to another waitlist entry: " + candidate.orderId);
    }
    if (WaitlistStatus.WAITING.name().equals(candidate.status)
        && activeWaitingForPair != null
        && !activeWaitingForPair.waitlistId.equals(candidate.waitlistId)) {
      throw new RuleViolationException(
          "Participant already holds an active WAITING entry for event " + candidate.eventId);
    }
    if (existingById != null) {
      PersistenceMutationGuards.verifyWaitlistUpdateMonotonicity(candidate, existingById);
    }
    for (WaitlistEntryEntity other : eventEntries) {
      if (!other.waitlistId.equals(candidate.waitlistId)
          && other.queueNumber == candidate.queueNumber) {
        throw new RuleViolationException(
            "Duplicate queueNumber " + candidate.queueNumber + " for " + other.eventId);
      }
    }
  }

  static int computeNextQueueNumber(Collection<WaitlistEntryEntity> eventEntries) {
    int maxQueue = 0;
    for (WaitlistEntryEntity entry : eventEntries) {
      if (entry.queueNumber > maxQueue) {
        maxQueue = entry.queueNumber;
      }
    }
    return checkedAddExact(maxQueue, 1, "queueNumber");
  }

  static void validateCommentInsert(
      CommentEntity candidate,
      EventEntity event,
      UserEntity author,
      CommentEntity existingComment) {
    if (event == null || author == null) {
      throw new ValidationException("Comment must reference existing event and author user");
    }
    if (!UserRole.PARTICIPANT.name().equals(author.role)) {
      throw new RuleViolationException(
          "Only PARTICIPANT accounts may publish comments; found role: "
              + author.role);
    }
    if (!Objects.equals(author.username, candidate.authorUsername)) {
      throw new ValidationException(
          "Comment authorUsername must match persisted username of user " + candidate.userId);
    }
    if (!EventStatus.FINISHED.name().equals(event.status)) {
      throw new InvalidStateTransitionException(
          "Comments can only be published after event reaches FINISHED; current: "
              + event.status);
    }
    if (existingComment != null) {
      throw new RuleViolationException(
          "Comments are immutable and cannot be overwritten: " + candidate.commentId);
    }
  }

  static void validateSettlementInsert(
      EventSettlementEntity candidate,
      EventEntity event,
      UserEntity organizer,
      EventSettlementEntity existingById,
      EventSettlementEntity existingByEvent) {
    if (event == null || organizer == null) {
      throw new ValidationException("EventSettlement must reference existing event and organizer");
    }
    if (!event.organizerId.equals(candidate.organizerId)) {
      throw new ValidationException(
          "EventSettlement organizerId must match owning organizer of event " + event.eventId);
    }
    String eventStatus = event.status;
    if (!EventStatus.FINISHED.name().equals(eventStatus)
        && !EventStatus.CANCELED.name().equals(eventStatus)) {
      throw new InvalidStateTransitionException(
          "EventSettlement requires FINISHED or CANCELED event; current: " + eventStatus);
    }
    if (existingById != null || existingByEvent != null) {
      throw new RuleViolationException(
          "Event has already been settled and cannot be overwritten: " + candidate.eventId);
    }
  }

  static List<Event> filterAndSortPublishedEvents(
      Collection<EventEntity> candidates, EventSearchCriteria criteria, LocalDateTime now) {
    requireNonNull(criteria, "criteria");
    requireNonNull(now, "now");
    String lowerKeyword = criteria.getKeyword().toLowerCase(Locale.ROOT);
    List<Event> matched = new ArrayList<>();
    for (EventEntity entity : candidates) {
      Event event = EntityMappers.toDomain(entity);
      if (matchesPublishedCriteria(event, criteria, lowerKeyword, now)) {
        matched.add(event);
      }
    }
    matched.sort(Comparator.comparing(Event::getEventTime).thenComparing(Event::getEventId));
    return Collections.unmodifiableList(matched);
  }

  private static boolean matchesPublishedCriteria(
      Event event, EventSearchCriteria criteria, String lowerKeyword, LocalDateTime now) {
    if (event.getStatus() != EventStatus.PUBLISHED) {
      return false;
    }
    if (!criteria.isIncludeUpcomingSales() && event.getSaleStartTime().isAfter(now)) {
      return false;
    }
    if (criteria.getStartTimeFrom() != null
        && event.getEventTime().isBefore(criteria.getStartTimeFrom())) {
      return false;
    }
    if (criteria.getStartTimeTo() != null
        && event.getEventTime().isAfter(criteria.getStartTimeTo())) {
      return false;
    }
    if (criteria.getRemainingStatusFilter() != null
        && event.getRemainingStatus() != criteria.getRemainingStatusFilter()) {
      return false;
    }
    return lowerKeyword.isEmpty() || matchesKeyword(event, lowerKeyword);
  }

  private static boolean matchesKeyword(Event event, String lowerKeyword) {
    if (event.getTitle().toLowerCase(Locale.ROOT).contains(lowerKeyword)) {
      return true;
    }
    EventDetail detail = event.getDetail();
    return detail != null
        && detail.getDescription().toLowerCase(Locale.ROOT).contains(lowerKeyword);
  }

  static List<AuditLog> filterAndSortAuditLogs(
      Collection<AuditLogEntity> entities, AuditLogFilter filter) {
    AuditLogFilter effective = filter == null ? AuditLogFilter.all() : filter;
    List<AuditLog> matched = new ArrayList<>();
    for (AuditLogEntity entity : entities) {
      AuditLog log = EntityMappers.toDomain(entity);
      if (effective.matches(log)) {
        matched.add(log);
      }
    }
    matched.sort(
        Comparator.comparing(AuditLog::getTimestamp)
            .reversed()
            .thenComparing(Comparator.comparing(AuditLog::getLogId).reversed()));
    return Collections.unmodifiableList(matched);
  }
}
