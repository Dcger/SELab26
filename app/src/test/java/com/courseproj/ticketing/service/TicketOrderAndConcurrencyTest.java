package com.courseproj.ticketing.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Participant;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.junit.Test;

public class TicketOrderAndConcurrencyTest {
  private static final Clock CLOCK = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
  private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
  private static final Money PRICE = Money.of("100");
  private static final String ENDPOINT = "https://identity.example/verify";
  private final InMemoryTicketDatabase db = new InMemoryTicketDatabase(CLOCK);
  private final MockEscrowPaymentGateway escrow = new MockEscrowPaymentGateway();
  private final MockThirdPartyAuthGateway identity = new MockThirdPartyAuthGateway();
  private final AuthService auth = new AuthService(db, identity, CLOCK);
  private final EventService events = new EventService(db, auth, escrow, CLOCK);
  private final TicketOrderService service = new TicketOrderService(db, auth, identity, escrow);
  private final String owner = auth.register("owner", "13800000001", "Secret1!",
      UserRole.ORGANIZER, "PASS").getUserId();
  private final String admin = auth.register("admin", "13800000002", "Secret1!",
      UserRole.ADMIN, "PASS").getUserId();

  @Test
  public void admissionChecksBeforeReserveOrCharge() {
    String id = publish(1, true);
    String buyer = buyer(0);
    assertThrows(ValidationException.class, () -> service.submitOrder(buyer, id, false, "OK", NOW));
    assertThrows(AuthenticationException.class,
        () -> service.submitOrder(buyer, id, true, "", NOW));
    assertThrows(InvalidStateTransitionException.class,
        () -> service.submitOrder(buyer, id, true, "OK", NOW.minusNanos(1)));
    assertThrows(PermissionDeniedException.class,
        () -> service.submitOrder(owner, id, true, "", NOW));
    assertEquals(0, event(id).getReservedCount());
    assertTrue(db.orderRepository().findPendingOrderByUserAndEvent(buyer, id).isEmpty());
    Order buy = service.submitOrder(buyer, id, true, "OK", NOW);
    assertThrows(RuleViolationException.class,
        () -> service.submitOrder(buyer, id, true, "OK", NOW));
    String waiting = buyer(1);
    identity.markEndpointUnreachable(ENDPOINT);
    assertThrows(AuthenticationException.class,
        () -> service.submitOrder(waiting, id, true, "OK", NOW));
    assertTrue(db.orderRepository().findPendingOrderByUserAndEvent(waiting, id).isEmpty());
    assertEquals(1, event(id).getReservedCount());
    assertEquals(Money.ZERO, escrow.getEscrowBalance());
    assertTrue(service.listParticipantTickets(buyer).isEmpty());
    pay(buy, NOW);
    pay(buy, NOW);
    assertEquals(1, service.listParticipantTickets(buyer).size());
    assertEquals(PRICE, escrow.getEscrowBalance());
  }

  @Test
  public void timeoutAndCallbackRaceAtDeadlineRefundsOnce() throws Exception {
    String id = publish(1, false);
    Order first = submit(buyer(0), id);
    Order queued = submit(buyer(1), id);
    pay(queued, NOW);
    LocalDateTime deadline = first.getExpiresAt();
    assertEquals(0, service.sweepExpiredOrders(deadline.minusNanos(1)));
    parallel(2, index -> {
      if (index == 0) {
        service.sweepExpiredOrders(deadline);
      } else {
        pay(first, deadline);
      }
      return index;
    });
    int logs = db.auditLogRepository().query(AuditLogFilter.all()).size();
    pay(first, deadline.plusSeconds(1));
    assertThrows(RuleViolationException.class,
        () -> service.onPaymentSuccess(first.getOrderId(), "different", deadline));
    assertEquals(logs, db.auditLogRepository().query(AuditLogFilter.all()).size());
    assertEquals(OrderStatus.REFUNDED, stored(first).getStatus());
    assertTrue(service.listParticipantTickets(first.getUserId()).isEmpty());
    assertEquals(TicketStatus.UNUSED, ticket(queued).getStatus());
    assertEquals(0, event(id).getReservedCount());
    assertEquals(1, event(id).getSoldCount());
    assertEquals(PRICE, escrow.getEscrowBalance());
    assertEquals(PRICE, escrow.findSession(first.getOrderId()).orElseThrow().getRefundedAmount());
  }

  @Test
  public void sweepReconcilesBankCaptureBeforeDelayedCallback() {
    String id = publish(1, false);
    Order first = submit(buyer(0), id);
    escrow.captureEscrowPayment(first.getOrderId(), "txn-" + first.getOrderId());
    assertFalse(service.closeExpiredOrFailedOrder(first.getOrderId(), NOW));
    assertEquals(1, service.sweepExpiredOrders(first.getExpiresAt()));
    assertEquals(OrderStatus.REFUNDED, stored(first).getStatus());
    assertEquals(1, event(id).availableStock());
    assertEquals(Money.ZERO, escrow.getEscrowBalance());
    pay(first, first.getExpiresAt());
    assertEquals(0, service.sweepExpiredOrders(first.getExpiresAt()));
    assertTrue(service.listParticipantTickets(first.getUserId()).isEmpty());
  }

  @Test
  public void transactionReplayAcrossOrdersLeavesSecondReservationPayable() {
    String id = publish(2, false);
    Order first = submit(buyer(0), id);
    Order second = submit(buyer(1), id);
    pay(first, NOW);
    assertThrows(RuleViolationException.class, () -> service.onPaymentSuccess(
        second.getOrderId(), stored(first).getTransactionId(), NOW));
    assertEquals(OrderStatus.PENDING, stored(second).getStatus());
    assertEquals(1, event(id).getReservedCount());
    assertEquals(PRICE, escrow.getEscrowBalance());
    pay(second, NOW);
    assertEquals(2, event(id).getSoldCount());
  }

  @Test
  public void closedReservationCanBeResoldBeforeLateCallback() {
    String id = publish(1, false);
    Order first = submit(buyer(0), id);
    assertTrue(service.closeExpiredOrFailedOrder(first.getOrderId(), NOW));
    assertTrue(service.closeExpiredOrFailedOrder(first.getOrderId(), NOW));
    Order second = submit(buyer(1), id);
    pay(second, NOW);
    pay(first, first.getExpiresAt());
    assertFalse(service.closeExpiredOrFailedOrder(second.getOrderId(), NOW));
    assertEquals(1, event(id).getSoldCount());
    assertEquals(0, event(id).availableStock());
    assertEquals(TicketStatus.UNUSED, ticket(second).getStatus());
    assertEquals(OrderStatus.REFUNDED, stored(first).getStatus());
    assertEquals(PRICE, escrow.getEscrowBalance());
  }

  @Test
  public void refundAt48HoursPromotesWaitlistOnceUnderConcurrentRetry() throws Exception {
    String id = publish(1, false);
    Order buy = submit(buyer(0), id);
    pay(buy, NOW);
    Order queued = submit(buyer(1), id);
    pay(queued, NOW);
    String ticketId = ticket(buy).getTicketId();
    LocalDateTime limit = event(id).getEventTime().minusHours(48);
    assertThrows(PermissionDeniedException.class,
        () -> service.refundTicket(queued.getUserId(), ticketId, limit));
    assertThrows(RuleViolationException.class,
        () -> service.refundTicket(buy.getUserId(), ticketId, limit.plusNanos(1)));
    assertEquals(TicketStatus.UNUSED, ticket(buy).getStatus());
    assertEquals(PRICE.multiplyCount(2), escrow.getEscrowBalance());
    List<Boolean> results = parallel(2, index -> {
      try {
        service.refundTicket(buy.getUserId(), ticketId, limit);
        return true;
      } catch (InvalidStateTransitionException alreadyRefunded) {
        return false;
      }
    });
    assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
    assertEquals(Money.of("80"), escrow.findSession(buy.getOrderId()).orElseThrow()
        .getRefundedAmount());
    assertEquals(Money.of("120"), escrow.getEscrowBalance());
    assertEquals(TicketStatus.UNUSED, ticket(queued).getStatus());
    assertEquals(1, event(id).getSoldCount());
  }

  @Test
  public void delayedEventRefundsInFullInside48Hours() {
    String id = publish(1, false);
    Order buy = submit(buyer(0), id);
    pay(buy, NOW);
    LocalDateTime newStart = event(id).getEventTime().plusHours(1);
    events.delayEvent(owner, id, newStart, NOW);
    service.refundTicket(buy.getUserId(), ticket(buy).getTicketId(), newStart.minusHours(1));
    assertEquals(Money.ZERO, escrow.getEscrowBalance());
    assertEquals(1, event(id).availableStock());
  }

  @Test
  public void oneThousandRequestsForOneHundredSeats() throws Exception {
    verifyRush(1000, 100);
  }

  @Test
  public void twoHundredRequestsForFiveSeats() throws Exception {
    verifyRush(200, 5);
  }

  private void verifyRush(int requests, int capacity) throws Exception {
    String id = publish(capacity, false);
    List<String> buyers = new ArrayList<>();
    for (int i = 0; i < requests; i++) {
      buyers.add(buyer(i));
    }
    List<Order> orders = parallel(requests, i -> {
      Order result = submit(buyers.get(i), id);
      if (result.getMode() == OrderMode.BUY) {
        pay(result, NOW);
      }
      return result;
    });
    assertEquals(requests - capacity,
        orders.stream().filter(order -> order.getMode() == OrderMode.WAITLIST).count());
    var issued = db.ticketRepository().findByEventId(id);
    Set<String> seats = new HashSet<>();
    Set<String> codes = new HashSet<>();
    Set<String> ids = new HashSet<>();
    for (Ticket ticket : issued) {
      assertEquals(TicketStatus.UNUSED, ticket.getStatus());
      assertTrue(seats.add(ticket.getSeatNumber()));
      assertTrue(codes.add(ticket.getQrCode()));
      assertTrue(ids.add(ticket.getTicketId()));
    }
    assertEquals(capacity, issued.size());
    assertEquals(capacity, event(id).getSoldCount());
    assertEquals(0, event(id).getReservedCount());
    assertEquals(PRICE.multiplyCount(capacity), escrow.getEscrowBalance());
    Ticket returned = issued.get(0);
    service.refundTicket(returned.getUserId(), returned.getTicketId(), NOW);
    Order replacement = submit(buyer(requests), id);
    assertEquals(OrderMode.BUY, replacement.getMode());
    pay(replacement, NOW);
    assertNotEquals(returned.getTicketId(), ticket(replacement).getTicketId());
    assertEquals(capacity, event(id).getSoldCount());
  }

  private static <T> List<T> parallel(int count, IntFunction<T> task) throws Exception {
    var workers = Executors.newFixedThreadPool(Math.min(count, 32));
    var start = new CountDownLatch(1);
    List<Future<T>> futures = new ArrayList<>();
    try {
      for (int i = 0; i < count; i++) {
        int index = i;
        futures.add(workers.submit(() -> {
          start.await();
          return task.apply(index);
        }));
      }
      start.countDown();
      List<T> results = new ArrayList<>();
      for (Future<T> future : futures) {
        results.add(future.get(60, TimeUnit.SECONDS));
      }
      return results;
    } finally {
      workers.shutdownNow();
    }
  }

  private String publish(int seats, boolean verified) {
    EventDetail detail = new EventDetail("Show", List.of(), null, "Consent", "Stalls");
    LocalDateTime start = NOW.plusDays(8);
    var draft = verified
        ? EventDraftCommand.withRealName("Show", start, NOW, PRICE, seats, ENDPOINT, detail)
        : EventDraftCommand.standard("Show", start, NOW, PRICE, seats, detail);
    String id = events.createDraft(owner, draft).getEventId();
    events.submitForAudit(owner, id);
    events.auditEvent(admin, id, true);
    return id;
  }

  private String buyer(int index) {
    String id = "buyer-" + index;
    db.userRepository().save(new Participant(id, id, "hash", "13800000001", true, NOW));
    return id;
  }

  private Order submit(String buyer, String id) {
    return service.submitOrder(buyer, id, true, null, NOW);
  }

  private void pay(Order order, LocalDateTime time) {
    service.onPaymentSuccess(order.getOrderId(), "txn-" + order.getOrderId(), time);
  }

  private Order stored(Order order) {
    return db.orderRepository().findById(order.getOrderId()).orElseThrow();
  }

  private Event event(String id) {
    return db.eventRepository().findById(id).orElseThrow();
  }

  private Ticket ticket(Order order) {
    return db.ticketRepository().findByOrderId(order.getOrderId()).orElseThrow();
  }
}
