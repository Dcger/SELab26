package com.courseproj.ticketing.service;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.PaymentGateway;
import com.courseproj.ticketing.gateway.ThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistEntry;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Coordinates reservations, escrow callbacks and refunds under the shared escrow and DB locks. */
public class TicketOrderService {
  private final TicketDatabase db;
  private final AuthService auth;
  private final ThirdPartyAuthGateway identity;
  private final PaymentGateway payments;
  private final WaitlistService waitlists;

  public TicketOrderService(TicketDatabase db, AuthService auth, ThirdPartyAuthGateway identity,
      PaymentGateway payments) {
    this.db = requireNonNull(db, "database");
    this.auth = requireNonNull(auth, "auth");
    this.identity = requireNonNull(identity, "identity");
    this.payments = requireNonNull(payments, "payments");
    this.waitlists = new WaitlistService(db, payments);
  }

  public Order submitOrder(String participantUserId, String eventId, boolean agreedToConsent,
      String realNameAuthToken, LocalDateTime now) {
    requireNonNull(now, "now");
    String buyer = participantId(participantUserId);
    Event precheck = waitlists.event(eventId);
    validateOrderPreconditions(buyer, precheck, agreedToConsent, now);
    // Execute external third-party identity check outside global escrow/DB locks.
    if (precheck.isRequireRealName()
        && !identity.verifyIdentity(precheck.getThirdPartyAuthApi(), realNameAuthToken)) {
      throw new AuthenticationException("Event identity verification failed");
    }
    return waitlists.withEscrow(() -> {
      String lockedBuyer = participantId(participantUserId);
      List<Order> pendingList =
          db.orderRepository().findByEventAndStatus(eventId, OrderStatus.PENDING);
      for (Order pending : pendingList) {
        if (pending.isExpired(now)) {
          closePending(pending, now);
        }
      }
      Event event = waitlists.event(eventId);
      validateOrderPreconditions(lockedBuyer, event, agreedToConsent, now);
      OrderMode mode = event.availableStock() > 0 ? OrderMode.BUY : OrderMode.WAITLIST;
      if (mode == OrderMode.BUY) {
        event.reserveOneSeat();
        db.eventRepository().save(event);
      }
      Duration hold = Duration.ofMinutes(DomainConstants.DEFAULT_ORDER_EXPIRATION_MINUTES);
      LocalDateTime expires = Duration.between(now, event.getEventTime()).compareTo(hold) < 0
          ? event.getEventTime() : now.plus(hold);
      Order order = new Order(UUID.randomUUID().toString(), lockedBuyer, event.getEventId(), mode,
          event.getPrice(), now, expires);
      db.orderRepository().save(order);
      requireNonBlank(payments.createEscrowPayment(order.getOrderId(), order.getAmount(), expires),
          "cashierToken");
      return order;
    });
  }

  private void validateOrderPreconditions(
      String buyer, Event event, boolean agreedToConsent, LocalDateTime now) {
    if (!agreedToConsent) {
      throw new ValidationException("Informed consent is required");
    }
    if (!event.checkSaleAvailable(now)) {
      throw new InvalidStateTransitionException("Ticket sales are closed");
    }
    String id = event.getEventId();
    Optional<Order> existingPending =
        db.orderRepository().findPendingOrderByUserAndEvent(buyer, id);
    if ((existingPending.isPresent() && !existingPending.get().isExpired(now))
        || db.waitlistRepository().findActiveByUserAndEvent(buyer, id).isPresent()) {
      throw new RuleViolationException("Participant already has a pending order or queue entry");
    }
  }

  public void onPaymentSuccess(String orderId, String transactionId, LocalDateTime now) {
    String txn = requireNonBlank(transactionId, "transactionId");
    requireNonNull(now, "now");
    waitlists.withEscrow(() -> {
      Order order = waitlists.order(orderId);
      if (order.getTransactionId() != null) {
        if (!txn.equals(order.getTransactionId())) {
          throw new RuleViolationException("Callback conflicts with recorded payment");
        }
        return null;
      }
      if (now.isBefore(order.getCreatedAt())) {
        throw new ValidationException("Callback predates order");
      }
      Event event = waitlists.event(order.getEventId());
      if (!payments.captureEscrowPayment(order.getOrderId(), txn)) {
        throw new RuleViolationException("Escrow capture failed");
      }
      if (order.getStatus() == OrderStatus.CLOSED || order.isExpired(now)
          || !event.checkSaleAvailable(now)) {
        refundLatePayment(order, event, txn, now);
        auditWithResult(
            order,
            AuditAction.ORDER_PAYMENT,
            order.getOrderId(),
            now,
            WaitlistService.formatRefundAudit(
                "REFUNDED", order.getAmount(), Money.ZERO, order.getAmount()));
      } else {
        order.markPaid(txn, now);
        db.orderRepository().save(order);
        if (order.getMode() == OrderMode.BUY) {
          event.confirmReservedSeatSold();
          db.eventRepository().save(event);
          String ticketId = UUID.randomUUID().toString();
          String seat = waitlists.allocateSeatNumber(event.getEventId());
          db.ticketRepository().save(Ticket.issueForPaidOrder(ticketId, order, seat,
              UUID.randomUUID().toString(), now));
        } else {
          waitlists.enqueueWaitlist(order, now);
        }
        audit(order, AuditAction.ORDER_PAYMENT, order.getOrderId(), now);
      }
      return null;
    });
  }

  public boolean closeExpiredOrFailedOrder(String orderId, LocalDateTime now) {
    requireNonNull(now, "now");
    return waitlists.withEscrow(() -> closePending(waitlists.order(orderId), now));
  }

  public int sweepExpiredOrders(LocalDateTime now) {
    requireNonNull(now, "now");
    return waitlists.withEscrow(() -> {
      int closed = 0;
      for (Order order : db.orderRepository().findExpiredPendingOrders(now)) {
        if (closePending(order, now)) {
          closed++;
        }
      }
      return closed;
    });
  }

  private boolean closePending(Order order, LocalDateTime now) {
    if (order.getStatus() != OrderStatus.PENDING) {
      return order.getStatus() == OrderStatus.CLOSED;
    }
    if (now.isBefore(order.getCreatedAt())) {
      throw new ValidationException("Closure predates order");
    }
    Event event = waitlists.event(order.getEventId());
    if (!payments.closePayment(order.getOrderId())) {
      String captured = payments.capturedTransactionId(order.getOrderId())
          .orElseThrow(() -> new RuleViolationException("Escrow session could not be closed"));
      if (!order.isExpired(now)) {
        return false;
      }
      refundLatePayment(order, event, captured, now);
      auditWithResult(
          order,
          AuditAction.ORDER_PAYMENT,
          order.getOrderId(),
          now,
          WaitlistService.formatRefundAudit(
              "REFUNDED", order.getAmount(), Money.ZERO, order.getAmount()));
      return true;
    }
    closeLocal(order, event, now);
    return true;
  }

  private void refundLatePayment(Order order, Event event, String txn, LocalDateTime now) {
    if (order.getStatus() == OrderStatus.PENDING) {
      closeLocal(order, event, now);
    }
    order.markRefunded(txn);
    refundEscrow(order, order.getAmount());
    db.orderRepository().save(order);
  }

  private void closeLocal(Order order, Event event, LocalDateTime now) {
    order.markClosed();
    db.orderRepository().save(order);
    if (order.getMode() == OrderMode.BUY) {
      event.releaseOneReservedSeat();
      db.eventRepository().save(event);
      waitlists.triggerAutoFill(event.getEventId(), 1, now);
    }
    audit(order, AuditAction.ORDER_CLOSE, order.getOrderId(), now);
  }

  public Ticket refundTicket(String participantUserId, String ticketId, LocalDateTime now) {
    requireNonNull(now, "now");
    return waitlists.withEscrow(() -> {
      String buyer = participantId(participantUserId);
      Ticket ticket = db.ticketRepository().findById(ticketId)
          .orElseThrow(() -> new ValidationException("Unknown ticket"));
      if (!buyer.equals(ticket.getUserId())) {
        throw new PermissionDeniedException("Only the ticket owner may request a refund");
      }
      Event event = waitlists.event(ticket.getEventId());
      if (ticket.getStatus() != TicketStatus.UNUSED || event.getStatus() != EventStatus.PUBLISHED
          || !now.isBefore(event.getEventTime())) {
        throw new InvalidStateTransitionException("Ticket is no longer eligible for refund");
      }
      if (now.isBefore(ticket.getPurchaseTime())) {
        throw new ValidationException("Refund predates purchase");
      }
      Order order = waitlists.order(ticket.getOrderId());
      Money fee = db.settlementRepository().getCurrentRule().calculateRefundFee(
          ticket.getPaidAmount(), ChronoUnit.HOURS.between(now, event.getEventTime()),
          event.isDelayed());
      Money refundAmount = ticket.getPaidAmount().subtract(fee);
      refundEscrow(order, refundAmount);
      order.markPaidOrderRefunded(refundAmount);
      db.orderRepository().save(order);
      ticket.recordRefund(refundAmount);
      db.ticketRepository().save(ticket);
      event.releaseOneSoldSeat();
      db.eventRepository().save(event);
      waitlists.triggerAutoFill(event.getEventId(), 1, now);
      auditWithResult(
          order,
          AuditAction.TICKET_REFUND,
          ticket.getTicketId(),
          now,
          "REFUNDED: paid="
              + ticket.getPaidAmount()
              + ", fee="
              + fee
              + ", refunded="
              + refundAmount);
      return ticket;
    });
  }

  public List<Ticket> listParticipantTickets(String participantUserId) {
    return db.ticketRepository().findByUserId(participantId(participantUserId));
  }

  /** Lists all open PENDING orders belonging to the authenticated participant across all events. */
  public List<Order> listParticipantPendingOrders(String participantUserId) {
    return db.orderRepository().findByUserAndStatus(
        participantId(participantUserId), OrderStatus.PENDING);
  }

  /** Finds the authenticated participant's active WAITING waitlist entry for an event, if any. */
  public Optional<WaitlistEntry> findParticipantActiveWaitlist(
      String participantUserId, String eventId) {
    String buyer = participantId(participantUserId);
    String cleanEventId = requireNonBlank(eventId, "eventId");
    return db.waitlistRepository().findActiveByUserAndEvent(buyer, cleanEventId);
  }

  private String participantId(String id) {
    return auth.requireAuthenticatedRole(id, UserRole.PARTICIPANT).getUserId();
  }

  private void refundEscrow(Order order, Money amount) {
    if (!payments.refund(order.getOrderId(), amount)) {
      throw new RuleViolationException("Escrow rejected refund");
    }
  }

  private void audit(Order order, AuditAction action, String target, LocalDateTime now) {
    auditWithResult(order, action, target, now, order.getStatus().name());
  }

  private void auditWithResult(
      Order order, AuditAction action, String target, LocalDateTime now, String result) {
    db.auditLogRepository().append(new AuditLog(DomainConstants.AUDIT_LOG_ID_PREFIX
        + UUID.randomUUID(), order.getUserId(), UserRole.PARTICIPANT, action, target,
        now, result));
  }
}
