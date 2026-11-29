package com.courseproj.ticketing.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.Before;
import org.junit.Test;

public class EventAndWaitlistServiceTest {
  private static final Clock CLOCK = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
  private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
  private static final Money PRICE = Money.of("20");
  private final InMemoryTicketDatabase db = new InMemoryTicketDatabase(CLOCK);
  private final MockEscrowPaymentGateway payments = new MockEscrowPaymentGateway();
  private final AuthService auth = new AuthService(db, new MockThirdPartyAuthGateway(), CLOCK);
  private final EventService events = new EventService(db, auth, payments, CLOCK);
  private final WaitlistService queue = new WaitlistService(db, payments);
  private final EventDraftCommand draft = EventDraftCommand.standard("Concert", NOW.plusDays(3),
      NOW, PRICE, 1, new EventDetail("Concert hall", List.of(), null, "Consent", "Stalls"));
  private String owner;
  private String admin;
  private String id;

  @Before
  public void setup() {
    owner = register("owner", UserRole.ORGANIZER);
    admin = register("admin", UserRole.ADMIN);
    id = events.createDraft(owner, draft).getEventId();
  }

  @Test
  public void reviewVisibilityOwnershipAndDelay() {
    var search = EventSearchCriteria.allPublished();
    assertTrue(events.searchEventsForParticipant(search).isEmpty());
    String other = register("other", UserRole.ORGANIZER);
    assertThrows(PermissionDeniedException.class, () -> events.submitForAudit(other, id));
    assertEquals(EventStatus.DRAFT, stored().getStatus());
    events.submitForAudit(owner, id);
    assertTrue(events.searchEventsForParticipant(search).isEmpty());
    assertThrows(PermissionDeniedException.class, () -> events.auditEvent(owner, id, true));
    assertEquals(EventStatus.PENDING_REVIEW, stored().getStatus());
    events.auditEvent(admin, id, false);
    assertTrue(events.searchEventsForParticipant(search).isEmpty());
    assertEquals(EventStatus.DRAFT, events.updateDraft(owner, id, draft).getStatus());
    publish();
    assertEquals(1, events.searchEventsForParticipant(search).size());
    assertThrows(RuleViolationException.class, () -> events.updateDraft(owner, id, draft));
    assertEquals(PRICE, stored().getPrice());
    assertThrows(ValidationException.class, () -> events.delayEvent(owner, id, NOW, NOW));
    assertEquals(draft.eventTime(), stored().getEventTime());
    events.delayEvent(owner, id, NOW.plusDays(5), NOW);
    assertEquals(1, db.userRepository().findOrganizerById(owner).orElseThrow().getDelayCount());
    assertTrue(events.searchEventsForParticipant(search).get(0).isDelayed());
    String inspector = register("scanner", UserRole.INSPECTOR);
    assertThrows(PermissionDeniedException.class,
        () -> events.assignInspector(other, id, inspector));
    assertFalse(db.userRepository().findInspectorById(inspector).orElseThrow().isAuthorizedFor(id));
    events.assignInspector(owner, id, inspector);
    assertTrue(db.userRepository().findInspectorById(inspector).orElseThrow().isAuthorizedFor(id));
  }

  @Test
  public void expansionFillsOldestAndDeadlineRefundsOnlyUnfilled() {
    publish();
    buyLastSeat();
    Order first = paid("first", OrderMode.WAITLIST, true);
    Order second = paid("second", OrderMode.WAITLIST, true);
    var head = queue.enqueueWaitlist(first, NOW);
    assertEquals(head.getQueueNumber(), queue.enqueueWaitlist(first, NOW).getQueueNumber());
    assertTrue(queue.enqueueWaitlist(second, NOW).getQueueNumber() > head.getQueueNumber());
    assertEquals(2, events.expandCapacity(owner, id, 1, NOW).getSoldCount());
    assertEquals(TicketStatus.UNUSED, ticket(first).getStatus());
    assertNotNull(ticket(first).getQrCode());
    assertEquals(TicketStatus.WAITLISTING, ticket(second).getStatus());
    assertThrows(RuleViolationException.class,
        () -> queue.refundUnfilledWaitlist(id, draft.eventTime().plusHours(1)));
    assertEquals(PRICE.multiplyCount(3), payments.getEscrowBalance());
    LocalDateTime cutoff = draft.eventTime().plusDays(1).toLocalDate().atStartOfDay();
    assertEquals(1, queue.refundUnfilledWaitlist(id, cutoff));
    assertEquals(0, queue.refundUnfilledWaitlist(id, cutoff));
    assertEquals(TicketStatus.WAITLIST_REFUNDED, ticket(second).getStatus());
    assertEquals(WaitlistStatus.REFUNDED_UNFILLED,
        db.waitlistRepository().findByOrderId(second.getOrderId()).orElseThrow().getStatus());
    assertEquals(PRICE.multiplyCount(2), payments.getEscrowBalance());
  }

  @Test
  public void failedSecondRefundRollsBackFirstRefundAndCancellationThenRetries() {
    publish();
    // Missing escrow session for the sold ticket makes the second refund fail.
    Order buy = paid("buyer", OrderMode.BUY, false);
    issue(buy);
    Order waiting = paid("waiting", OrderMode.WAITLIST, true);
    queue.enqueueWaitlist(waiting, NOW);
    int logs = db.auditLogRepository().query(AuditLogFilter.all()).size();
    assertThrows(RuleViolationException.class, () -> events.cancelEvent(owner, id, NOW));
    assertEquals(EventStatus.PUBLISHED, stored().getStatus());
    assertEquals(1, stored().getSoldCount());
    assertEquals(TicketStatus.WAITLISTING, ticket(waiting).getStatus());
    assertEquals(OrderStatus.PAID,
        db.orderRepository().findById(waiting.getOrderId()).orElseThrow().getStatus());
    assertEquals(PRICE, payments.getEscrowBalance());
    assertEquals(logs, db.auditLogRepository().query(AuditLogFilter.all()).size());
    capture(buy);
    events.delayEvent(owner, id, NOW.plusDays(7), NOW);
    Event canceled = events.cancelEvent(owner, id, NOW);
    assertEquals(EventStatus.CANCELED, canceled.getStatus());
    assertEquals(0, canceled.getSoldCount());
    assertEquals(1, canceled.getCanceledSoldCount());
    assertEquals(Money.of("4"), canceled.calculateTriggeredPenalty());
    assertEquals(TicketStatus.REFUNDED, ticket(buy).getStatus());
    assertEquals(TicketStatus.REFUNDED, ticket(waiting).getStatus());
    assertEquals(Money.ZERO, payments.getEscrowBalance());
  }

  @Test
  public void cancellationClosesPendingOrderAndReleasesReservation() {
    publish();
    Order pending = new Order("pending", register("buyer", UserRole.PARTICIPANT), id,
        OrderMode.BUY, PRICE, NOW, NOW.plusMinutes(15));
    db.orderRepository().save(pending);
    Event event = stored();
    event.reserveOneSeat();
    db.eventRepository().save(event);
    payments.createEscrowPayment(pending.getOrderId(), PRICE, pending.getExpiresAt());
    assertEquals(0, events.cancelEvent(owner, id, NOW).getReservedCount());
    assertEquals(OrderStatus.CLOSED,
        db.orderRepository().findById(pending.getOrderId()).orElseThrow().getStatus());
    assertEquals(MockEscrowPaymentGateway.EscrowSessionStatus.CLOSED,
        payments.findSession(pending.getOrderId()).orElseThrow().getStatus());
  }

  @Test
  public void queueRejectsUnpaidAndDuplicateBuyerWithoutIssuingAnotherTicket() {
    publish();
    buyLastSeat();
    String buyer = register("waiting", UserRole.PARTICIPANT);
    Order unpaid = new Order("unpaid", buyer, id, OrderMode.WAITLIST, PRICE, NOW,
        NOW.plusMinutes(15));
    db.orderRepository().save(unpaid);
    assertThrows(RuleViolationException.class, () -> queue.enqueueWaitlist(unpaid, NOW));
    assertTrue(db.ticketRepository().findByOrderId("unpaid").isEmpty());
    assertTrue(db.waitlistRepository().findActiveQueueByEventOrdered(id).isEmpty());
    unpaid.markPaid("txn-unpaid", NOW);
    db.orderRepository().save(unpaid);
    queue.enqueueWaitlist(unpaid, NOW);
    Order duplicate = new Order("second", buyer, id, OrderMode.WAITLIST, PRICE, NOW,
        NOW.plusMinutes(15));
    duplicate.markPaid("txn-second", NOW);
    db.orderRepository().save(duplicate);
    assertThrows(RuleViolationException.class, () -> queue.enqueueWaitlist(duplicate, NOW));
    assertTrue(db.ticketRepository().findByOrderId("second").isEmpty());
    assertEquals(1, db.waitlistRepository().findActiveQueueByEventOrdered(id).size());
  }

  private String register(String name, UserRole role) {
    return auth.register(name, "13800000001", "Secret1!", role, "PASS-" + name).getUserId();
  }

  private void publish() {
    events.submitForAudit(owner, id);
    events.auditEvent(admin, id, true);
  }

  private Event stored() {
    return db.eventRepository().findById(id).orElseThrow();
  }

  private Ticket ticket(Order order) {
    return db.ticketRepository().findByOrderId(order.getOrderId()).orElseThrow();
  }

  private Order paid(String name, OrderMode mode, boolean captured) {
    Order order = new Order(name, register(name, UserRole.PARTICIPANT), id, mode, PRICE, NOW,
        NOW.plusMinutes(15));
    order.markPaid("txn-" + name, NOW);
    db.orderRepository().save(order);
    if (captured) {
      capture(order);
    }
    return order;
  }

  private void capture(Order order) {
    payments.createEscrowPayment(order.getOrderId(), PRICE, order.getExpiresAt());
    payments.captureEscrowPayment(order.getOrderId(), order.getTransactionId());
  }

  private void buyLastSeat() {
    issue(paid("buyer", OrderMode.BUY, true));
  }

  private void issue(Order buy) {
    Event event = stored();
    event.reserveOneSeat();
    event.confirmReservedSeatSold();
    db.eventRepository().save(event);
    db.ticketRepository().save(Ticket.issueForPaidOrder("sold", buy, "seat", "qr", NOW));
  }
}
