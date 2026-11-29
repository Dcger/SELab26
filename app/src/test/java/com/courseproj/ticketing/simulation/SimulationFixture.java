package com.courseproj.ticketing.simulation;

import static org.junit.Assert.assertEquals;

import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.service.AuthService;
import com.courseproj.ticketing.service.CheckInService;
import com.courseproj.ticketing.service.CommentService;
import com.courseproj.ticketing.service.EventService;
import com.courseproj.ticketing.service.SettlementService;
import com.courseproj.ticketing.service.TicketOrderService;
import com.courseproj.ticketing.service.WaitlistService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Shared multi-role environment and concurrency helpers for {@link CornerCaseSimulationTest}. */
final class SimulationFixture {
  static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 10, 0);
  static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

  final TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
  final MockThirdPartyAuthGateway authGw = new MockThirdPartyAuthGateway();
  final MockEscrowPaymentGateway payGw = new MockEscrowPaymentGateway();
  final AuthService auth = new AuthService(db, authGw, FIXED_CLOCK);
  final SettlementService settlement = new SettlementService(db, auth, FIXED_CLOCK);
  final EventService events = new EventService(db, auth, payGw, FIXED_CLOCK);
  final WaitlistService waitlists = new WaitlistService(db, payGw);
  final TicketOrderService orders = new TicketOrderService(db, auth, authGw, payGw);
  final CheckInService checkIn = new CheckInService(db, auth);
  final CommentService comments = new CommentService(db, auth);
  final String adminId =
      auth.register("adm", "13600000001", "P1!", UserRole.ADMIN, "OK").getUserId();
  final String orgId =
      auth.register("org", "13900000001", "P1!", UserRole.ORGANIZER, "OK").getUserId();
  final String inspId =
      auth.register("insp", "13700000001", "P1!", UserRole.INSPECTOR, "OK").getUserId();

  String addParticipant(String name) {
    return auth.register(name, "13800000001", "P1!", UserRole.PARTICIPANT, "OK").getUserId();
  }

  Event publish(String title, LocalDateTime start, Money price, int cap, boolean rn) {
    EventDetail d = new EventDetail("Live", List.of("a.png"), "", "Consent", "Hall");
    EventDraftCommand cmd =
        rn
            ? EventDraftCommand.withRealName(
                title, start, NOW, price, cap, "https://org-auth.mock/verify", d)
            : EventDraftCommand.standard(title, start, NOW, price, cap, d);
    Event draft = events.createDraft(orgId, cmd);
    events.submitForAudit(orgId, draft.getEventId());
    return events.auditEvent(adminId, draft.getEventId(), true);
  }

  Order buyAndPay(String uid, String eid, String txn, LocalDateTime at) {
    Order o = orders.submitOrder(uid, eid, true, null, at);
    orders.onPaymentSuccess(o.getOrderId(), txn, at);
    return o;
  }

  Order buyAndPayWithToken(String uid, String eid, String token, String txn, LocalDateTime at) {
    Order o = orders.submitOrder(uid, eid, true, token, at);
    orders.onPaymentSuccess(o.getOrderId(), txn, at);
    return o;
  }

  Ticket ticketOf(Order order) {
    return db.ticketRepository().findByOrderId(order.getOrderId()).orElseThrow();
  }

  Ticket ticketById(String ticketId) {
    return db.ticketRepository().findById(ticketId).orElseThrow();
  }

  ParticipantEventView singleView() {
    return events.searchEventsForParticipant(EventSearchCriteria.allPublished()).get(0);
  }

  void assertSingleWinnerOnDoubleGateScan(String eventId, String qr, LocalDateTime start)
      throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch go = new CountDownLatch(1);
    try {
      Future<CheckInResultDto> f1 =
          pool.submit(
              () -> {
                ready.countDown();
                go.await();
                return checkIn.scanAndVerify(inspId, eventId, qr, start);
              });
      Future<CheckInResultDto> f2 =
          pool.submit(
              () -> {
                ready.countDown();
                go.await();
                return checkIn.scanAndVerify(inspId, eventId, qr, start);
              });
      ready.await();
      go.countDown();
      assertEquals(1, (f1.get().isValid() ? 1 : 0) + (f2.get().isValid() ? 1 : 0));
    } finally {
      pool.shutdownNow();
    }
  }

  void runConcurrentRush(String eventId, List<String> buyers, int expectedBuys) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(24);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Order>> futures = new ArrayList<>();
    try {
      for (int i = 0; i < buyers.size(); i++) {
        String uid = buyers.get(i);
        int idx = i;
        futures.add(
            pool.submit(
                () -> {
                  go.await();
                  Order o = orders.submitOrder(uid, eventId, true, null, NOW);
                  if (o.getMode() == OrderMode.BUY) {
                    orders.onPaymentSuccess(o.getOrderId(), "TX-R-" + idx, NOW);
                  }
                  return o;
                }));
      }
      go.countDown();
      int buyCount = 0;
      for (Future<Order> f : futures) {
        if (f.get().getMode() == OrderMode.BUY) {
          buyCount++;
        }
      }
      assertEquals(expectedBuys, buyCount);
    } finally {
      pool.shutdownNow();
    }
  }

  int runConcurrentDuplicateRefund(Ticket ticket) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch go = new CountDownLatch(1);
    try {
      List<Future<Boolean>> futures = new ArrayList<>();
      for (int i = 0; i < 2; i++) {
        futures.add(
            pool.submit(
                () -> {
                  ready.countDown();
                  go.await();
                  try {
                    orders.refundTicket(
                        ticket.getUserId(), ticket.getTicketId(), NOW.plusMinutes(1));
                    return true;
                  } catch (InvalidStateTransitionException ex) {
                    return false;
                  }
                }));
      }
      ready.await();
      go.countDown();
      return (futures.get(0).get() ? 1 : 0) + (futures.get(1).get() ? 1 : 0);
    } finally {
      pool.shutdownNow();
    }
  }
}
