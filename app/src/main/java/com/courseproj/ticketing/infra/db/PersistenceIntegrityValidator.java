package com.courseproj.ticketing.infra.db;

import static com.courseproj.ticketing.model.DomainPreconditions.checkedAddExact;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.EventSearchCriteria;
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
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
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
        && !existingByUsername.getUserId().equals(candidate.getUserId())) {
      throw new ValidationException(
          "Username already exists: " + candidate.getAccount().getUsername());
    }
    if (existingById != null
        && !existingById.getAccount().getRole().equals(candidate.getAccount().getRole())) {
      throw new RuleViolationException(
          "Cannot alter RBAC role of existing user " + candidate.getUserId());
    }
  }

  static void validateEventUpsert(
      EventEntity candidate, UserEntity organizer, EventEntity existingEvent) {
    if (organizer == null
        || !UserRole.ORGANIZER.name().equals(organizer.getAccount().getRole())) {
      throw new ValidationException(
          "Event organizerId must reference an existing ORGANIZER account: "
              + candidate.getOrganizerId());
    }
    if (existingEvent != null
        && !existingEvent.getOrganizerId().equals(candidate.getOrganizerId())) {
      throw new RuleViolationException(
          "Cannot transfer ownership of existing event " + candidate.getEventId());
    }
  }

  static void validateOrderUpsert(
      OrderEntity candidate,
      UserEntity buyer,
      EventEntity event,
      OrderEntity existingOrder,
      OrderEntity activePendingForPair) {
    if (buyer == null || !UserRole.PARTICIPANT.name().equals(buyer.getAccount().getRole())) {
      throw new ValidationException(
          "Order userId must reference an existing PARTICIPANT account: " + candidate.getUserId());
    }
    if (event == null) {
      throw new ValidationException(
          "Order eventId must reference an existing event: " + candidate.getEventId());
    }
    if (OrderStatus.PENDING.name().equals(candidate.getPayment().getStatus())
        && activePendingForPair != null
        && !activePendingForPair.getOrderId().equals(candidate.getOrderId())) {
      throw new RuleViolationException(
          "User already holds an active PENDING order for event " + candidate.getEventId());
    }
    if (existingOrder != null) {
      verifyImmutableOrderCore(candidate, existingOrder);
    }
  }

  private static void verifyImmutableOrderCore(OrderEntity candidate, OrderEntity existing) {
    OrderEntity.PaymentColumns nextPay = candidate.getPayment();
    OrderEntity.PaymentColumns prevPay = existing.getPayment();
    boolean sameImmutableCore =
        existing.getUserId().equals(candidate.getUserId())
            && existing.getEventId().equals(candidate.getEventId())
            && prevPay.getMode().equals(nextPay.getMode())
            && prevPay.getAmount().equals(nextPay.getAmount())
            && prevPay.getCreatedAt().equals(nextPay.getCreatedAt())
            && prevPay.getExpiresAt().equals(nextPay.getExpiresAt());
    if (!sameImmutableCore) {
      throw new RuleViolationException(
          "Immutable order attributes cannot be modified for order " + candidate.getOrderId());
    }
  }

  static void verifyTicketReferences(
      TicketEntity candidate, OrderEntity order, EventEntity event, UserEntity buyer) {
    if (order == null || event == null || buyer == null) {
      throw new ValidationException(
          "Ticket must reference existing order, event, and user records");
    }
    if (!order.getUserId().equals(candidate.getUserId())
        || !order.getEventId().equals(candidate.getEventId())
        || !order.getPayment().getAmount().equals(candidate.getCredential().getPaidAmount())) {
      throw new ValidationException(
          "Ticket userId, eventId, and paidAmount must match originating order "
              + order.getOrderId());
    }
  }

  static void validateTicketUniqueness(
      TicketEntity candidate,
      TicketEntity existingById,
      TicketEntity existingByOrder,
      TicketEntity existingByQr,
      Collection<TicketEntity> eventTickets) {
    if (existingByOrder != null
        && !existingByOrder.getTicketId().equals(candidate.getTicketId())) {
      throw new RuleViolationException(
          "Order already associated with another ticket: " + candidate.getOrderId());
    }
    if (candidate.getCredential().getQrCode() != null
        && existingByQr != null
        && !existingByQr.getTicketId().equals(candidate.getTicketId())) {
      throw new RuleViolationException(
          "Duplicate ticket QR code rejected: " + candidate.getCredential().getQrCode());
    }
    if (existingById != null) {
      verifyImmutableTicketCore(candidate, existingById);
    }
    verifyActiveSeatExclusivity(candidate, eventTickets);
  }

  private static void verifyImmutableTicketCore(TicketEntity candidate, TicketEntity existing) {
    boolean sameCore =
        existing.getOrderId().equals(candidate.getOrderId())
            && existing.getEventId().equals(candidate.getEventId())
            && existing.getUserId().equals(candidate.getUserId())
            && existing.getCredential().getPurchaseTime()
                .equals(candidate.getCredential().getPurchaseTime())
            && existing.getCredential().getPaidAmount()
                .equals(candidate.getCredential().getPaidAmount());
    if (!sameCore) {
      throw new RuleViolationException(
          "Immutable ticket attributes cannot be modified for ticket " + candidate.getTicketId());
    }
  }

  private static void verifyActiveSeatExclusivity(
      TicketEntity candidate, Collection<TicketEntity> eventTickets) {
    String candidateSeat = candidate.getCredential().getSeatNumber();
    if (candidateSeat == null
        || !isSeatOccupyingStatus(candidate.getCredential().getStatus())) {
      return;
    }
    for (TicketEntity other : eventTickets) {
      if (!other.getTicketId().equals(candidate.getTicketId())
          && isSeatOccupyingStatus(other.getCredential().getStatus())
          && candidateSeat.equals(other.getCredential().getSeatNumber())) {
        throw new RuleViolationException(
            "Seat " + candidateSeat + " is already occupied in event " + candidate.getEventId());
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
        || !OrderMode.WAITLIST.name().equals(order.getPayment().getMode())
        || !order.getUserId().equals(candidate.getUserId())
        || !order.getEventId().equals(candidate.getEventId())) {
      throw new ValidationException(
          "WaitlistEntry must reference a matching WAITLIST order, user, and event");
    }
  }

  static void validateWaitlistUniqueness(
      WaitlistEntryEntity candidate,
      WaitlistEntryEntity existingById,
      WaitlistEntryEntity existingByOrder,
      WaitlistEntryEntity activeWaitingForPair,
      Collection<WaitlistEntryEntity> eventEntries) {
    if (existingByOrder != null
        && !existingByOrder.getWaitlistId().equals(candidate.getWaitlistId())) {
      throw new RuleViolationException(
          "WAITLIST order already bound to another waitlist entry: " + candidate.getOrderId());
    }
    if (WaitlistStatus.WAITING.name().equals(candidate.getStatus())
        && activeWaitingForPair != null
        && !activeWaitingForPair.getWaitlistId().equals(candidate.getWaitlistId())) {
      throw new RuleViolationException(
          "Participant already holds an active WAITING entry for event " + candidate.getEventId());
    }
    verifyUniqueQueueNumberAndImmutability(candidate, existingById, eventEntries);
  }

  private static void verifyUniqueQueueNumberAndImmutability(
      WaitlistEntryEntity candidate,
      WaitlistEntryEntity existingById,
      Collection<WaitlistEntryEntity> eventEntries) {
    if (existingById != null) {
      boolean sameCore =
          existingById.getOrderId().equals(candidate.getOrderId())
              && existingById.getUserId().equals(candidate.getUserId())
              && existingById.getEventId().equals(candidate.getEventId())
              && existingById.getQueueNumber() == candidate.getQueueNumber()
              && existingById.getCreatedAt().equals(candidate.getCreatedAt());
      if (!sameCore) {
        throw new RuleViolationException(
            "Immutable waitlist entry attributes cannot be modified: " + candidate.getWaitlistId());
      }
    }
    for (WaitlistEntryEntity other : eventEntries) {
      if (!other.getWaitlistId().equals(candidate.getWaitlistId())
          && other.getQueueNumber() == candidate.getQueueNumber()) {
        throw new RuleViolationException(
            "Duplicate queueNumber " + candidate.getQueueNumber() + " for " + other.getEventId());
      }
    }
  }

  static int computeNextQueueNumber(Collection<WaitlistEntryEntity> eventEntries) {
    int maxQueue = 0;
    for (WaitlistEntryEntity entry : eventEntries) {
      if (entry.getQueueNumber() > maxQueue) {
        maxQueue = entry.getQueueNumber();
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
    if (!Objects.equals(author.getAccount().getUsername(), candidate.getAuthorUsername())) {
      throw new ValidationException(
          "Comment authorUsername must match persisted username of user " + candidate.getUserId());
    }
    if (existingComment != null) {
      throw new RuleViolationException(
          "Comments are immutable and cannot be overwritten: " + candidate.getCommentId());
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
    if (!event.getOrganizerId().equals(candidate.getOrganizerId())) {
      throw new ValidationException(
          "EventSettlement organizerId must match owning organizer of event " + event.getEventId());
    }
    if (existingById != null || existingByEvent != null) {
      throw new RuleViolationException(
          "Event has already been settled and cannot be overwritten: " + candidate.getEventId());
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
