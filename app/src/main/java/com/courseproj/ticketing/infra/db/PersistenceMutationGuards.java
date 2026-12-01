package com.courseproj.ticketing.infra.db;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
import com.courseproj.ticketing.infra.db.entity.WaitlistEntryEntity;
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
    if (!existing.username.equals(candidate.username)) {
      throw new RuleViolationException(
          "Cannot alter username of existing user " + candidate.userId);
    }
    if (!existing.role.equals(candidate.role)) {
      throw new RuleViolationException(
          "Cannot alter RBAC role of existing user " + candidate.userId);
    }
    if (existing.realNameVerified
        && !candidate.realNameVerified) {
      throw new RuleViolationException(
          "Cannot downgrade realNameVerified flag on user " + candidate.userId);
    }
    String role = existing.role;
    if (UserRole.PARTICIPANT.name().equals(role)
        && !Objects.equals(
            existing.registeredAt, candidate.registeredAt)) {
      throw new RuleViolationException(
          "Cannot alter registeredAt of participant " + candidate.userId);
    }
    if (UserRole.ORGANIZER.name().equals(role)
        && candidate.organizerDelayCount
            < existing.organizerDelayCount) {
      throw new RuleViolationException(
          "Organizer delayCount cannot decrease for " + candidate.userId);
    }
  }

  static void verifyOrderUpdateMonotonicity(OrderEntity candidate, OrderEntity existing) {
    boolean sameImmutableCore =
        existing.userId.equals(candidate.userId)
            && existing.eventId.equals(candidate.eventId)
            && existing.mode.equals(candidate.mode)
            && existing.amount.equals(candidate.amount)
            && existing.createdAt.equals(candidate.createdAt)
            && existing.expiresAt.equals(candidate.expiresAt);
    if (!sameImmutableCore) {
      throw new RuleViolationException(
          "Immutable order attributes cannot be modified for order " + candidate.orderId);
    }
    if (existing.transactionId != null
        && !existing.transactionId.equals(candidate.transactionId)) {
      throw new RuleViolationException(
          "Persisted payment transactionId cannot be overwritten on order "
              + candidate.orderId);
    }
    OrderStatus prevStatus = OrderStatus.valueOf(existing.status);
    OrderStatus nextStatus = OrderStatus.valueOf(candidate.status);
    if (!isAllowedOrderTransition(prevStatus, nextStatus)) {
      throw new InvalidStateTransitionException(
          "Illegal persisted order transition from " + prevStatus + " to " + nextStatus);
    }
    if (prevStatus == OrderStatus.REFUNDED
        && !Objects.equals(existing.refundedAmount, candidate.refundedAmount)) {
      throw new RuleViolationException(
          "Persisted refundedAmount cannot be altered on order " + candidate.orderId);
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
    OrderMode orderMode = OrderMode.valueOf(order.mode);
    OrderStatus orderStatus = OrderStatus.valueOf(order.status);
    TicketStatus ticketStatus = TicketStatus.valueOf(candidate.status);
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
      if (orderStatus == OrderStatus.REFUNDED) {
        String orderRefund = order.refundedAmount == null ? order.amount : order.refundedAmount;
        String ticketRefund =
            candidate.refundedAmount == null ? candidate.paidAmount : candidate.refundedAmount;
        if (!Money.of(orderRefund).equals(Money.of(ticketRefund))) {
          throw new RuleViolationException(
              "Refunded ticket amount must match refunded order amount for " + candidate.ticketId);
        }
      }
    } else if (orderStatus != OrderStatus.PAID) {
      throw new RuleViolationException(
          "Active or waitlisting ticket requires PAID order; found: " + orderStatus);
    }
  }

  static void verifyTicketUpdateMonotonicity(TicketEntity candidate, TicketEntity existing) {
    boolean sameCore =
        existing.orderId.equals(candidate.orderId)
            && existing.eventId.equals(candidate.eventId)
            && existing.userId.equals(candidate.userId)
            && existing.purchaseTime
                .equals(candidate.purchaseTime)
            && existing.paidAmount
                .equals(candidate.paidAmount);
    if (!sameCore) {
      throw new RuleViolationException(
          "Immutable ticket attributes cannot be modified for ticket " + candidate.ticketId);
    }
    Ticket prev = EntityMappers.toDomain(existing);
    Ticket next = EntityMappers.toDomain(candidate);
    if (prev.getSeatNumber() != null) {
      if (!Objects.equals(prev.getSeatNumber(), next.getSeatNumber())
          || !Objects.equals(prev.getQrCode(), next.getQrCode())) {
        throw new RuleViolationException(
            "Issued seatNumber and qrCode cannot be altered on ticket " + candidate.ticketId);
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
    if (prev.getRefundedAmount() != null
        && !Objects.equals(prev.getRefundedAmount(), next.getRefundedAmount())) {
      throw new RuleViolationException(
          "Persisted refundedAmount cannot be altered on ticket " + candidate.ticketId);
    }
  }

  static void verifyWaitlistOrderStatus(WaitlistEntryEntity candidate, OrderEntity order) {
    OrderStatus orderStatus = OrderStatus.valueOf(order.status);
    WaitlistStatus wlStatus = WaitlistStatus.valueOf(candidate.status);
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
        existing.orderId.equals(candidate.orderId)
            && existing.userId.equals(candidate.userId)
            && existing.eventId.equals(candidate.eventId)
            && existing.queueNumber == candidate.queueNumber
            && existing.createdAt.equals(candidate.createdAt);
    if (!sameCore) {
      throw new RuleViolationException(
          "Immutable waitlist entry attributes cannot be modified: " + candidate.waitlistId);
    }
    WaitlistStatus prev = WaitlistStatus.valueOf(existing.status);
    WaitlistStatus next = WaitlistStatus.valueOf(candidate.status);
    if (prev != next && prev != WaitlistStatus.WAITING) {
      throw new InvalidStateTransitionException(
          "Illegal persisted waitlist transition from " + prev + " to " + next);
    }
  }
}
