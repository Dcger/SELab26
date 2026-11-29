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
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** Prepaid FIFO admission, promotion and full original-route refunds. */
public class WaitlistService {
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
      db.auditLogRepository().append(new AuditLog(DomainConstants.AUDIT_LOG_ID_PREFIX
          + UUID.randomUUID(), order.getUserId(), UserRole.PARTICIPANT,
          AuditAction.WAITLIST_PROCESS,
          entry.getOrderId(), now, Integer.toString(entry.getQueueNumber())));
      // A seat can become free between WAITLIST order creation and payment confirmation.
      if (event.availableStock() > 0) {
        fill(event, event.availableStock());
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
      return event.getStatus() == EventStatus.PUBLISHED && !event.isCheckInClosed(now)
          ? fill(event, availableSeats) : List.of();
    });
  }

  private List<Ticket> fill(Event event, int limit) {
    List<Ticket> filled = new ArrayList<>();
    for (WaitlistEntry entry : db.waitlistRepository().findActiveQueueByEventOrdered(
        event.getEventId())) {
      if (filled.size() == limit || event.availableStock() == 0) {
        break;
      }
      Ticket ticket = db.ticketRepository().findByOrderId(entry.getOrderId())
          .orElseThrow(() -> new RuleViolationException("Missing prepaid waitlist ticket"));
      event.allocateOneSeatForWaitlist();
      ticket.fulfillFromWaitlist(ticket.getTicketId(), UUID.randomUUID().toString());
      entry.transitTo(WaitlistStatus.FULFILLED);
      db.ticketRepository().save(ticket);
      db.waitlistRepository().save(entry);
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
      return refundQueue(eventId, WaitlistStatus.REFUNDED_UNFILLED);
    });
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

  private int refundQueue(String eventId, WaitlistStatus target) {
    var queue = db.waitlistRepository().findActiveQueueByEventOrdered(eventId);
    for (WaitlistEntry entry : queue) {
      Ticket ticket = db.ticketRepository().findByOrderId(entry.getOrderId())
          .orElseThrow(() -> new RuleViolationException("Missing prepaid waitlist ticket"));
      refund(ticket, target == WaitlistStatus.CANCELED_REFUNDED
          ? TicketStatus.REFUNDED : TicketStatus.WAITLIST_REFUNDED);
      entry.transitTo(target);
      db.waitlistRepository().save(entry);
    }
    return queue.size();
  }

  // Caller holds the combined escrow/database transaction and has saved the cancellation snapshot.
  void refundCanceledEvent(Event event) {
    String id = event.getEventId();
    refundQueue(id, WaitlistStatus.CANCELED_REFUNDED);
    for (Ticket ticket : db.ticketRepository().findByEventId(id)) {
      if (ticket.getStatus() == TicketStatus.UNUSED) {
        refund(ticket, TicketStatus.REFUNDED);
        event.releaseOneSoldSeat();
      } else if (ticket.getStatus() == TicketStatus.CHECKED_IN
          || ticket.getStatus() == TicketStatus.EXPIRED) {
        throw new RuleViolationException("Cannot cancel an event with used or expired tickets");
      }
    }
    for (Order pending : db.orderRepository().findByEventAndStatus(id, OrderStatus.PENDING)) {
      if (!payments.closePayment(pending.getOrderId())) {
        throw new RuleViolationException("Cannot close pending payment");
      }
      pending.markClosed();
      db.orderRepository().save(pending);
      if (pending.getMode() == OrderMode.BUY) {
        event.releaseOneReservedSeat();
      }
    }
    if (event.getSoldCount() != 0 || event.getReservedCount() != 0
        || !db.orderRepository().findByEventAndStatus(id, OrderStatus.PAID).isEmpty()) {
      throw new RuleViolationException("Event inventory or payments remain unreconciled");
    }
    db.eventRepository().save(event);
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
}
