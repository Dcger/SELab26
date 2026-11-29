package com.courseproj.ticketing.infra.db;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
import com.courseproj.ticketing.infra.db.entity.WaitlistEntryEntity;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.util.Objects;

/**
 * Forward state-machine monotonicity and immutable-credential guards enforced when updating
 * existing persisted records in {@link RoomTicketDatabase} and {@link InMemoryTicketDatabase}.
 */
final class PersistenceMutationGuards {
  private PersistenceMutationGuards() {
    throw new AssertionError("Utility guard class cannot be instantiated");
  }

  static void verifyUserUpdateMonotonicity(UserEntity candidate, UserEntity existing) {
    if (!existing.getAccount().getRole().equals(candidate.getAccount().getRole())) {
      throw new RuleViolationException(
          "Cannot alter RBAC role of existing user " + candidate.getUserId());
    }
    if (existing.getAccount().isRealNameVerified()
        && !candidate.getAccount().isRealNameVerified()) {
      throw new RuleViolationException(
          "Cannot downgrade realNameVerified flag on user " + candidate.getUserId());
    }
    String role = existing.getAccount().getRole();
    if (UserRole.PARTICIPANT.name().equals(role)
        && !Objects.equals(
            existing.getProfile().getRegisteredAt(), candidate.getProfile().getRegisteredAt())) {
      throw new RuleViolationException(
          "Cannot alter registeredAt of participant " + candidate.getUserId());
    }
    if (UserRole.ORGANIZER.name().equals(role)
        && candidate.getProfile().getOrganizerDelayCount()
            < existing.getProfile().getOrganizerDelayCount()) {
      throw new RuleViolationException(
          "Organizer delayCount cannot decrease for " + candidate.getUserId());
    }
  }

  static void verifyEventUpdateMonotonicity(EventEntity candidate, EventEntity existing) {
    if (!existing.getOrganizerId().equals(candidate.getOrganizerId())) {
      throw new RuleViolationException(
          "Cannot transfer ownership of existing event " + candidate.getEventId());
    }
    Event prev = EntityMappers.toDomain(existing);
    Event next = EntityMappers.toDomain(candidate);
    if (prev.getStatus() != next.getStatus() && !prev.canTransitTo(next.getStatus())) {
      throw new InvalidStateTransitionException(
          "Illegal persisted event transition from "
              + prev.getStatus()
              + " to "
              + next.getStatus());
    }
    switch (prev.getStatus()) {
      case DRAFT, REJECTED -> {
        // Editable prior to review or after admin rejection (subject to EventSnapshot invariants).
      }
      case PENDING_REVIEW -> verifyPendingReviewFrozen(prev, next);
      case PUBLISHED -> verifyFromPublishedTransition(prev, next);
      case FINISHED -> verifyFinishedFrozen(prev, next);
      case CANCELED -> verifyCanceledFrozen(prev, next);
      default -> throw new RuleViolationException("Unsupported event status " + prev.getStatus());
    }
  }

  private static void verifyPendingReviewFrozen(Event prev, Event next) {
    verifyFrozenPresentationPriceAndRates(prev, next);
    if (next.getMaxCapacity() != prev.getMaxCapacity()
        || !Objects.equals(prev.getEventTime(), next.getEventTime())
        || !next.calculateTriggeredPenalty().equals(prev.calculateTriggeredPenalty())) {
      throw new RuleViolationException(
          "Submitted PENDING_REVIEW event cannot alter capacity, eventTime, or penalty");
    }
  }

  private static void verifyFromPublishedTransition(Event prev, Event next) {
    verifyFrozenPresentationPriceAndRates(prev, next);
    switch (next.getStatus()) {
      case PUBLISHED -> verifyPublishedInPlaceProgression(prev, next);
      case CANCELED -> verifyPublishedToCanceled(prev, next);
      case FINISHED -> verifyPublishedToFinished(prev, next);
      default ->
          throw new InvalidStateTransitionException(
              "Illegal transition out of PUBLISHED to " + next.getStatus());
    }
  }

  private static void verifyPublishedInPlaceProgression(Event prev, Event next) {
    if (next.getMaxCapacity() < prev.getMaxCapacity()) {
      throw new RuleViolationException("Cannot shrink maxCapacity of PUBLISHED event");
    }
    if (next.getEventTime().isBefore(prev.getEventTime())) {
      throw new RuleViolationException("Cannot move PUBLISHED eventTime earlier");
    }
    if (next.getEventTime().isAfter(prev.getEventTime())) {
      Money minPenalty = prev.calculateTriggeredPenalty().add(prev.computeSingleDelayPenalty());
      if (next.getEventDelayCount() <= prev.getEventDelayCount()
          || next.calculateTriggeredPenalty().compareTo(minPenalty) < 0) {
        throw new RuleViolationException(
            "Postponing PUBLISHED event requires incrementing delayCount and accruing penalty");
      }
    } else if (next.getEventDelayCount() != prev.getEventDelayCount()
        || !next.calculateTriggeredPenalty().equals(prev.calculateTriggeredPenalty())) {
      throw new RuleViolationException(
          "PUBLISHED delayCount and penalty cannot change when eventTime is unchanged");
    }
  }

  private static void verifyPublishedToCanceled(Event prev, Event next) {
    Money expectedPenalty =
        prev.calculateTriggeredPenalty().add(prev.computeSingleCancellationPenalty());
    boolean validCancel =
        next.isCanceledFromPublished()
            && next.getMaxCapacity() == prev.getMaxCapacity()
            && Objects.equals(prev.getEventTime(), next.getEventTime())
            && next.getEventDelayCount() == prev.getEventDelayCount()
            && next.getCanceledSoldCount() == prev.getSoldCount()
            && next.getSoldCount() <= prev.getSoldCount()
            && next.getReservedCount() <= prev.getReservedCount()
            && next.calculateTriggeredPenalty().equals(expectedPenalty);
    if (!validCancel) {
      throw new RuleViolationException(
          "PUBLISHED -> CANCELED must record canceledFromPublished, canceledSoldCount, and "
              + "cancellation penalty");
    }
  }

  private static void verifyPublishedToFinished(Event prev, Event next) {
    if (!hasIdenticalScheduleCapacityAndPenalties(prev, next)
        || next.getSoldCount() != prev.getSoldCount()
        || next.getReservedCount() > prev.getReservedCount()) {
      throw new RuleViolationException(
          "PUBLISHED -> FINISHED cannot alter capacity, eventTime, soldCount, or penalties");
    }
  }

  private static void verifyFinishedFrozen(Event prev, Event next) {
    verifyFrozenPresentationPriceAndRates(prev, next);
    if (!hasIdenticalScheduleCapacityAndPenalties(prev, next)
        || next.getSoldCount() != prev.getSoldCount()
        || next.getReservedCount() > prev.getReservedCount()) {
      throw new RuleViolationException(
          "FINISHED event is immutable except releasing expired reservedCount");
    }
  }

  private static void verifyCanceledFrozen(Event prev, Event next) {
    verifyFrozenPresentationPriceAndRates(prev, next);
    boolean validReleaseOnly =
        hasIdenticalScheduleCapacityAndPenalties(prev, next)
            && next.isCanceledFromPublished() == prev.isCanceledFromPublished()
            && next.getCanceledSoldCount() == prev.getCanceledSoldCount()
            && next.getSoldCount() <= prev.getSoldCount()
            && next.getReservedCount() <= prev.getReservedCount();
    if (!validReleaseOnly) {
      throw new RuleViolationException(
          "CANCELED event is immutable except releasing refunded soldCount/reservedCount");
    }
  }

  private static boolean hasIdenticalScheduleCapacityAndPenalties(Event prev, Event next) {
    return next.getMaxCapacity() == prev.getMaxCapacity()
        && Objects.equals(prev.getEventTime(), next.getEventTime())
        && next.getEventDelayCount() == prev.getEventDelayCount()
        && next.calculateTriggeredPenalty().equals(prev.calculateTriggeredPenalty());
  }

  private static void verifyFrozenPresentationPriceAndRates(Event prev, Event next) {
    boolean samePresentationAndPrice =
        Objects.equals(prev.getTitle(), next.getTitle())
            && Objects.equals(prev.getSaleStartTime(), next.getSaleStartTime())
            && prev.getPrice().equals(next.getPrice())
            && prev.isRequireRealName() == next.isRequireRealName()
            && Objects.equals(prev.getThirdPartyAuthApi(), next.getThirdPartyAuthApi())
            && Objects.equals(prev.getDetail(), next.getDetail());
    if (!samePresentationAndPrice || !hasSameRateSnapshots(prev, next)) {
      throw new RuleViolationException(
          "Locked event presentation, price, real-name policy, and rate snapshots are immutable");
    }
  }

  private static boolean hasSameRateSnapshots(Event prev, Event next) {
    return prev.getCommissionRateSnapshot().compareTo(next.getCommissionRateSnapshot()) == 0
        && prev.getDelayPenaltyRateSnapshot().compareTo(next.getDelayPenaltyRateSnapshot()) == 0
        && prev.getCancelPenaltyRateSnapshot().compareTo(next.getCancelPenaltyRateSnapshot()) == 0;
  }

  static void verifyOrderUpdateMonotonicity(OrderEntity candidate, OrderEntity existing) {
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
    if (prevPay.getTransactionId() != null
        && !prevPay.getTransactionId().equals(nextPay.getTransactionId())) {
      throw new RuleViolationException(
          "Persisted payment transactionId cannot be overwritten on order "
              + candidate.getOrderId());
    }
    OrderStatus prevStatus = OrderStatus.valueOf(prevPay.getStatus());
    OrderStatus nextStatus = OrderStatus.valueOf(nextPay.getStatus());
    if (!isAllowedOrderTransition(prevStatus, nextStatus)) {
      throw new InvalidStateTransitionException(
          "Illegal persisted order transition from " + prevStatus + " to " + nextStatus);
    }
  }

  private static boolean isAllowedOrderTransition(OrderStatus prev, OrderStatus next) {
    if (prev == next) {
      return true;
    }
    return switch (prev) {
      case PENDING -> next == OrderStatus.PAID || next == OrderStatus.CLOSED;
      case PAID, CLOSED -> next == OrderStatus.REFUNDED;
      case REFUNDED -> false;
    };
  }

  static void verifyTicketOrderEligibility(TicketEntity candidate, OrderEntity order) {
    OrderMode orderMode = OrderMode.valueOf(order.getPayment().getMode());
    OrderStatus orderStatus = OrderStatus.valueOf(order.getPayment().getStatus());
    TicketStatus ticketStatus = TicketStatus.valueOf(candidate.getCredential().getStatus());
    if (orderMode == OrderMode.BUY
        && (ticketStatus == TicketStatus.WAITLISTING
            || ticketStatus == TicketStatus.WAITLIST_REFUNDED)) {
      throw new RuleViolationException(
          "BUY order cannot be associated with waitlist ticket status " + ticketStatus);
    }
    boolean refundState =
        ticketStatus == TicketStatus.REFUNDED || ticketStatus == TicketStatus.WAITLIST_REFUNDED;
    if (refundState) {
      if (orderStatus != OrderStatus.PAID && orderStatus != OrderStatus.REFUNDED) {
        throw new RuleViolationException(
            "Refunded ticket requires PAID or REFUNDED order; found: " + orderStatus);
      }
    } else if (orderStatus != OrderStatus.PAID) {
      throw new RuleViolationException(
          "Active or waitlisting ticket requires PAID order; found: " + orderStatus);
    }
  }

  static void verifyTicketUpdateMonotonicity(TicketEntity candidate, TicketEntity existing) {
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
    Ticket prev = EntityMappers.toDomain(existing);
    Ticket next = EntityMappers.toDomain(candidate);
    if (prev.getSeatNumber() != null) {
      if (!Objects.equals(prev.getSeatNumber(), next.getSeatNumber())
          || !Objects.equals(prev.getQrCode(), next.getQrCode())) {
        throw new RuleViolationException(
            "Issued seatNumber and qrCode cannot be altered on ticket " + candidate.getTicketId());
      }
    } else if (next.getSeatNumber() != null && next.getStatus() != TicketStatus.UNUSED) {
      throw new RuleViolationException(
          "Waitlisting ticket cannot forge seat/QR credentials when transitioning to "
              + next.getStatus());
    }
    if (prev.getStatus() != next.getStatus() && !prev.canTransitTo(next.getStatus())) {
      throw new InvalidStateTransitionException(
          "Illegal persisted ticket transition from "
              + prev.getStatus()
              + " to "
              + next.getStatus());
    }
  }

  static void verifyWaitlistOrderStatus(WaitlistEntryEntity candidate, OrderEntity order) {
    OrderStatus orderStatus = OrderStatus.valueOf(order.getPayment().getStatus());
    WaitlistStatus wlStatus = WaitlistStatus.valueOf(candidate.getStatus());
    if (wlStatus == WaitlistStatus.WAITING || wlStatus == WaitlistStatus.FULFILLED) {
      if (orderStatus != OrderStatus.PAID) {
        throw new RuleViolationException(
            "Active/fulfilled waitlist entry requires PAID order; found: " + orderStatus);
      }
    } else if (orderStatus != OrderStatus.PAID && orderStatus != OrderStatus.REFUNDED) {
      throw new RuleViolationException(
          "Refunded waitlist entry requires PAID or REFUNDED order; found: " + orderStatus);
    }
  }

  static void verifyWaitlistUpdateMonotonicity(
      WaitlistEntryEntity candidate, WaitlistEntryEntity existing) {
    boolean sameCore =
        existing.getOrderId().equals(candidate.getOrderId())
            && existing.getUserId().equals(candidate.getUserId())
            && existing.getEventId().equals(candidate.getEventId())
            && existing.getQueueNumber() == candidate.getQueueNumber()
            && existing.getCreatedAt().equals(candidate.getCreatedAt());
    if (!sameCore) {
      throw new RuleViolationException(
          "Immutable waitlist entry attributes cannot be modified: " + candidate.getWaitlistId());
    }
    WaitlistStatus prev = WaitlistStatus.valueOf(existing.getStatus());
    WaitlistStatus next = WaitlistStatus.valueOf(candidate.getStatus());
    if (prev != next && prev != WaitlistStatus.WAITING) {
      throw new InvalidStateTransitionException(
          "Illegal persisted waitlist transition from " + prev + " to " + next);
    }
  }
}
