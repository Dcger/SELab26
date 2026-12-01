package com.courseproj.ticketing.service;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNegative;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.PaymentGateway;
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
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** Prepaid FIFO admission, promotion and full original-route refunds. */
public class WaitlistService {
  private static final String SYSTEM_OPERATOR_ID = "SYSTEM";

  private final TicketDatabase db;
  private final PaymentGateway payments;

  public WaitlistService(TicketDatabase db, PaymentGateway payments) {
    this.db = requireNonNull(db, "database");
    this.payments = requireNonNull(payments, "payments");
  }

  public WaitlistEntry enqueueWaitlist(Order paidWaitlistOrder, LocalDateTime now) {
    requireNonNull(paidWaitlistOrder, "paidWaitlistOrder");
    requireNonNull(now, "now");
    return db.transactionManager().executeInTransaction(() -> {
      Order order = order(paidWaitlistOrder.getOrderId());
      var existing = db.waitlistRepository().findByOrderId(order.getOrderId());
      if (existing.isPresent()) {
        return existing.get();
      }
      Event event = event(order.getEventId());
      if (order.getMode() != OrderMode.WAITLIST || order.getStatus() != OrderStatus.PAID
          || !order.getAmount().equals(event.getPrice()) || !event.checkSaleAvailable(now)) {
        throw new RuleViolationException("Expected a paid full-price waitlist order during sale");
      }
      WaitlistEntry entry = new WaitlistEntry(UUID.randomUUID().toString(), order.getOrderId(),
          order.getUserId(), event.getEventId(), db.waitlistRepository().nextQueueNumber(
              event.getEventId()), WaitlistStatus.WAITING, now);
      db.waitlistRepository().save(entry);
      db.ticketRepository().save(Ticket.createWaitlisting(UUID.randomUUID().toString(),
          order.getOrderId(), event.getEventId(), order.getUserId(), order.getAmount(), now));
      appendWaitlistAudit(order.getUserId(), entry.getOrderId(), now,
          "QUEUED:" + entry.getQueueNumber());
      // A seat can become free between WAITLIST order creation and payment confirmation.
      if (event.availableStock() > 0) {
        fill(event, event.availableStock(), now);
        return db.waitlistRepository().findByOrderId(order.getOrderId())
            .orElseThrow(() -> new RuleViolationException("Missing waitlist entry"));
      }
      return entry;
    });
  }

  public List<Ticket> triggerAutoFill(String eventId, int availableSeats, LocalDateTime now) {
    requireNonNegative(availableSeats, "availableSeats");
    requireNonNull(now, "now");
    return db.transactionManager().executeInTransaction(() -> {
      Event event = event(eventId);
      return event.checkSaleAvailable(now) ? fill(event, availableSeats, now) : List.of();
    });
  }

  private List<Ticket> fill(Event event, int limit, LocalDateTime now) {
    List<Ticket> filled = new ArrayList<>();
    for (WaitlistEntry entry : db.waitlistRepository().findActiveQueueByEventOrdered(
        event.getEventId())) {
      if (filled.size() == limit || event.availableStock() == 0) {
        break;
      }
      Ticket ticket = db.ticketRepository().findByOrderId(entry.getOrderId())
          .orElseThrow(() -> new RuleViolationException("Missing prepaid waitlist ticket"));
      String seat = allocateSeatNumber(event.getEventId());
      event.allocateOneSeatForWaitlist();
      ticket.fulfillFromWaitlist(seat, UUID.randomUUID().toString());
      entry.transitTo(WaitlistStatus.FULFILLED);
      db.ticketRepository().save(ticket);
      db.waitlistRepository().save(entry);
      appendWaitlistAudit(entry.getUserId(), entry.getOrderId(), now, "FULFILLED:" + seat);
      filled.add(ticket);
    }
    if (!filled.isEmpty()) {
      db.eventRepository().save(event);
    }
    return filled;
  }

  public int refundUnfilledWaitlist(String eventId, LocalDateTime now) {
    requireNonNull(now, "now");
    return withEscrow(() -> {
      Event event = event(eventId);
      if (event.getStatus() != EventStatus.FINISHED && (event.getStatus() != EventStatus.PUBLISHED
          || !event.isCheckInClosed(now))) {
        throw new RuleViolationException("Waitlist refund deadline has not been reached");
      }
      return refundQueue(
          eventId,
          WaitlistStatus.REFUNDED_UNFILLED,
          SYSTEM_OPERATOR_ID,
          UserRole.ADMIN,
          now);
    });
  }

  static String formatRefundAudit(String prefix, Money paid, Money fee, Money refunded) {
    return prefix + ": paid=" + paid + ", fee=" + fee + ", refunded=" + refunded;
  }

  <T> T withEscrow(Supplier<T> action) {
    return payments.executeAtomically(() -> db.transactionManager().executeInTransaction(action));
  }

  Event event(String id) {
    return db.eventRepository().findById(id)
        .orElseThrow(() -> new ValidationException("Unknown event"));
  }

  Order order(String id) {
    return db.orderRepository().findById(id)
        .orElseThrow(() -> new ValidationException("Unknown order"));
  }

  String allocateSeatNumber(String eventId) {
    List<Ticket> existing = db.ticketRepository().findByEventId(eventId);
    Set<String> usedSeats = new HashSet<>();
    for (Ticket t : existing) {
      if (t.getSeatNumber() != null) {
        usedSeats.add(t.getSeatNumber());
      }
    }
    int seq = 1;
    while (true) {
      String candidate = String.format(Locale.ROOT, "SEAT-%03d", seq);
      if (!usedSeats.contains(candidate)) {
        return candidate;
      }
      seq++;
    }
  }

  private int refundQueue(
      String eventId,
      WaitlistStatus target,
      String operatorId,
      UserRole operatorRole,
      LocalDateTime now) {
    var queue = db.waitlistRepository().findActiveQueueByEventOrdered(eventId);
    for (WaitlistEntry entry : queue) {
      Ticket ticket = db.ticketRepository().findByOrderId(entry.getOrderId())
          .orElseThrow(() -> new RuleViolationException("Missing prepaid waitlist ticket"));
      refund(ticket, target == WaitlistStatus.CANCELED_REFUNDED
          ? TicketStatus.REFUNDED : TicketStatus.WAITLIST_REFUNDED);
      entry.transitTo(target);
      db.waitlistRepository().save(entry);
      appendAudit(
          operatorId,
          operatorRole,
          AuditAction.WAITLIST_PROCESS,
          entry.getOrderId(),
          now,
          formatRefundAudit(
              target.name(), ticket.getPaidAmount(), Money.ZERO, ticket.getRefundedAmount()));
    }
    return queue.size();
  }

  // Caller holds the combined escrow/database transaction and has saved the cancellation snapshot.
  void refundCanceledEvent(UserAccount operator, Event event, LocalDateTime now) {
    String id = event.getEventId();
    String opId = operator.getUserId();
    UserRole opRole = operator.getRole();
    refundQueue(id, WaitlistStatus.CANCELED_REFUNDED, opId, opRole, now);
    for (Ticket ticket : db.ticketRepository().findByEventId(id)) {
      if (ticket.getStatus() == TicketStatus.UNUSED) {
        refund(ticket, TicketStatus.REFUNDED);
        event.releaseOneSoldSeat();
        appendAudit(
            opId,
            opRole,
            AuditAction.TICKET_REFUND,
            ticket.getTicketId(),
            now,
            formatRefundAudit(
                "CANCELED_REFUND",
                ticket.getPaidAmount(),
                Money.ZERO,
                ticket.getRefundedAmount()));
      } else if (ticket.getStatus() == TicketStatus.CHECKED_IN
          || ticket.getStatus() == TicketStatus.EXPIRED) {
        throw new RuleViolationException("Cannot cancel an event with used or expired tickets");
      }
    }
    for (Order pending : db.orderRepository().findByEventAndStatus(id, OrderStatus.PENDING)) {
      closeOrRefundPendingOnCancel(pending, event, opId, opRole, now);
    }
    if (event.getSoldCount() != 0 || event.getReservedCount() != 0
        || !db.orderRepository().findByEventAndStatus(id, OrderStatus.PAID).isEmpty()) {
      throw new RuleViolationException("Event inventory or payments remain unreconciled");
    }
    db.eventRepository().save(event);
  }

  private void closeOrRefundPendingOnCancel(
      Order pending, Event event, String opId, UserRole opRole, LocalDateTime now) {
    boolean closedSession = payments.closePayment(pending.getOrderId());
    if (closedSession) {
      pending.markClosed();
      db.orderRepository().save(pending);
      appendAudit(opId, opRole, AuditAction.ORDER_CLOSE, pending.getOrderId(), now, "CLOSED");
    } else {
      String capturedTxn = payments.capturedTransactionId(pending.getOrderId())
          .orElseThrow(() -> new RuleViolationException("Cannot close pending payment"));
      pending.markClosed();
      db.orderRepository().save(pending);
      appendAudit(opId, opRole, AuditAction.ORDER_CLOSE, pending.getOrderId(), now, "CLOSED");
      pending.markRefunded(capturedTxn);
      if (!payments.refund(pending.getOrderId(), pending.getAmount())) {
        throw new RuleViolationException("Escrow rejected full refund for captured pending order");
      }
      db.orderRepository().save(pending);
      appendAudit(
          opId,
          opRole,
          AuditAction.ORDER_PAYMENT,
          pending.getOrderId(),
          now,
          formatRefundAudit("REFUNDED", pending.getAmount(), Money.ZERO, pending.getAmount()));
    }
    if (pending.getMode() == OrderMode.BUY) {
      event.releaseOneReservedSeat();
    }
  }

  private void refund(Ticket ticket, TicketStatus target) {
    Order order = order(ticket.getOrderId());
    order.markPaidOrderRefunded();
    ticket.transitState(target);
    if (!payments.refund(order.getOrderId(), order.getAmount())) {
      throw new RuleViolationException("Escrow rejected full refund");
    }
    db.orderRepository().save(order);
    db.ticketRepository().save(ticket);
  }

  private void appendWaitlistAudit(
      String userId, String orderId, LocalDateTime now, String summary) {
    appendAudit(userId, UserRole.PARTICIPANT, AuditAction.WAITLIST_PROCESS, orderId, now, summary);
  }

  private void appendAudit(
      String opId,
      UserRole opRole,
      AuditAction action,
      String targetId,
      LocalDateTime now,
      String summary) {
    db.auditLogRepository().append(new AuditLog(
        DomainConstants.AUDIT_LOG_ID_PREFIX + UUID.randomUUID(),
        opId,
        opRole,
        action,
        targetId,
        now,
        summary));
  }
}
