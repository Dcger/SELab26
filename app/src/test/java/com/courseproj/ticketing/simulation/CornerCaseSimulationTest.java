package com.courseproj.ticketing.simulation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.RemainingStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.service.AuthService;
import com.courseproj.ticketing.service.CheckInService;
import com.courseproj.ticketing.service.CommentService;
import com.courseproj.ticketing.service.EventService;
import com.courseproj.ticketing.service.SettlementService;
import com.courseproj.ticketing.service.TicketOrderService;
import com.courseproj.ticketing.service.WaitlistService;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.Test;

/**
 * Multi-role simulation test suite covering all 16 scenarios in {@code corner_case.md} (#1-#16).
 */
public class CornerCaseSimulationTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 10, 0);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

  @Test
  public void corner1_remainingStatus30PercentBoundaryAndExpansionBaseline() {
    SimEnv env = new SimEnv();
    Event ev = env.publish("Boundary Show", NOW.plusDays(10), Money.of("100"), 10, false);
    for (int i = 0; i < 6; i++) {
      env.buyAndPay(env.addParticipant("u" + i), ev.getEventId(), "T-" + i, NOW);
    }
    ParticipantEventView at40 = env.singleView();
    assertEquals(RemainingStatus.AMPLE, at40.getRemainingStatus());

    env.buyAndPay(env.addParticipant("u6"), ev.getEventId(), "T-6", NOW);
    assertEquals(RemainingStatus.TIGHT, env.singleView().getRemainingStatus());

    for (int i = 7; i < 10; i++) {
      env.buyAndPay(env.addParticipant("u" + i), ev.getEventId(), "T-" + i, NOW);
    }
    assertEquals(RemainingStatus.SOLD_OUT, env.singleView().getRemainingStatus());

    env.events.expandCapacity(env.orgId, ev.getEventId(), 10, NOW);
    assertEquals(RemainingStatus.AMPLE, env.singleView().getRemainingStatus());

    for (Field field : ParticipantEventView.class.getDeclaredFields()) {
      assertFalse(field.getName().toLowerCase().contains("remainingcount"));
      assertFalse(field.getName().toLowerCase().contains("stock"));
    }
  }

  @Test
  public void corner2_3_48HourBlockBrokenByDelayAndMixedWaitlistFillAndRefund() {
    SimEnv env = new SimEnv();
    LocalDateTime start = NOW.plusDays(10);
    Event ev = env.publish("Waitlist Gala", start, Money.of("100"), 1, false);
    String a = env.addParticipant("a");
    String b = env.addParticipant("b");
    String c = env.addParticipant("c");
    String d = env.addParticipant("d");

    Order oa = env.buyAndPay(a, ev.getEventId(), "TXN-A", NOW);
    Order ob = env.buyAndPay(b, ev.getEventId(), "TXN-B", NOW);
    Order oc = env.buyAndPay(c, ev.getEventId(), "TXN-C", NOW);
    Order od = env.buyAndPay(d, ev.getEventId(), "TXN-D", NOW);
    assertEquals(OrderMode.WAITLIST, ob.getMode());
    assertThrows(
        RuleViolationException.class,
        () -> env.orders.submitOrder(b, ev.getEventId(), true, null, NOW));

    Ticket ta = env.ticketOf(oa);
    assertThrows(
        RuleViolationException.class,
        () -> env.orders.refundTicket(a, ta.getTicketId(), start.minusHours(24)));

    env.events.delayEvent(env.orgId, ev.getEventId(), start.plusDays(7), start.minusHours(24));
    env.orders.refundTicket(a, ta.getTicketId(), start.minusHours(23));
    assertEquals(
        Money.of("100.00"),
        env.payGw.findSession(oa.getOrderId()).orElseThrow().getRefundedAmount());
    assertEquals(TicketStatus.UNUSED, env.ticketOf(ob).getStatus());
    assertEquals(RemainingStatus.SOLD_OUT, env.singleView().getRemainingStatus());

    env.events.expandCapacity(env.orgId, ev.getEventId(), 1, start.minusHours(20));
    assertEquals(TicketStatus.UNUSED, env.ticketOf(oc).getStatus());
    assertEquals(TicketStatus.WAITLISTING, env.ticketOf(od).getStatus());

    int refunded =
        env.waitlists.refundUnfilledWaitlist(ev.getEventId(), start.plusDays(8));
    assertEquals(1, refunded);
    assertEquals(TicketStatus.WAITLIST_REFUNDED, env.ticketOf(od).getStatus());
  }

  @Test
  public void corner4_5_13_doubleGateScanExpiryCrossEventIsolationAndNoRefundAfterCheckIn()
      throws Exception {
    SimEnv env = new SimEnv();
    LocalDateTime start = NOW.plusDays(10);
    Event evA = env.publish("Sat Show", start, Money.of("100"), 2, false);
    Event evB = env.publish("Sun Show", start, Money.of("100"), 2, false);
    env.events.assignInspector(env.orgId, evA.getEventId(), env.inspId);

    String p1 = env.addParticipant("p1");
    String p2 = env.addParticipant("p2");
    Ticket tA1 = env.ticketOf(env.buyAndPay(p1, evA.getEventId(), "TXN-A1", NOW));
    Ticket tA2 = env.ticketOf(env.buyAndPay(p2, evA.getEventId(), "TXN-A2", NOW));
    Ticket tB = env.ticketOf(env.buyAndPay(p1, evB.getEventId(), "TXN-B1", NOW));

    assertThrows(
        PermissionDeniedException.class,
        () -> env.checkIn.scanAndVerify(env.inspId, evB.getEventId(), tB.getQrCode(), start));
    assertFalse(
        env.checkIn.scanAndVerify(env.inspId, evA.getEventId(), tB.getQrCode(), start).isValid());
    assertEquals(
        TicketStatus.UNUSED,
        env.db.ticketRepository().findById(tB.getTicketId()).orElseThrow().getStatus());

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch go = new CountDownLatch(1);
    try {
      Future<CheckInResultDto> f1 =
          pool.submit(() -> {
            ready.countDown();
            go.await();
            return env.checkIn.scanAndVerify(env.inspId, evA.getEventId(), tA1.getQrCode(), start);
          });
      Future<CheckInResultDto> f2 =
          pool.submit(() -> {
            ready.countDown();
            go.await();
            return env.checkIn.scanAndVerify(env.inspId, evA.getEventId(), tA1.getQrCode(), start);
          });
      ready.await();
      go.countDown();
      assertEquals(1, (f1.get().isValid() ? 1 : 0) + (f2.get().isValid() ? 1 : 0));
    } finally {
      pool.shutdownNow();
    }

    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.orders.refundTicket(p1, tA1.getTicketId(), start.minusHours(1)));
    assertEquals(1, env.checkIn.expireUncheckedTickets(evA.getEventId(), start.plusDays(1)));
    assertEquals(
        TicketStatus.EXPIRED,
        env.db.ticketRepository().findById(tA2.getTicketId()).orElseThrow().getStatus());
    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.orders.refundTicket(p2, tA2.getTicketId(), start.plusDays(1)));
    assertFalse(
        env.checkIn
            .scanAndVerify(env.inspId, evA.getEventId(), tA2.getQrCode(), start.plusDays(1))
            .isValid());
  }

  @Test
  public void corner6_7_8_9_14_15_16_governanceSecuritySnapshotsAndCommentEligibility() {
    SimEnv env = new SimEnv();
    assertThrows(
        ValidationException.class,
        () ->
            new PlatformRule(
                "BAD",
                new BigDecimal("0.08"),
                new BigDecimal("0.10"),
                new BigDecimal("0.05"),
                DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                NOW));

    PlatformRule r85 =
        new PlatformRule(
            "R85",
            new BigDecimal("0.085"),
            new BigDecimal("0.05"),
            new BigDecimal("0.15"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            NOW);
    env.settlement.configureRules(env.adminId, r85);

    LocalDateTime start = NOW.plusDays(10);
    Event draft =
        env.events.createDraft(
            env.orgId,
            EventDraftCommand.withRealName(
                "RealName Show",
                start,
                NOW,
                Money.of("99.90"),
                4,
                "https://org-auth.mock/verify",
                new EventDetail("Desc", List.of(), "", "Consent", "Hall")));
    assertTrue(env.events.searchEventsForParticipant(EventSearchCriteria.allPublished()).isEmpty());
    String p1 = env.addParticipant("p1");
    String p2 = env.addParticipant("p2");
    String p3 = env.addParticipant("p3");
    assertThrows(
        InvalidStateTransitionException.class,
        () -> env.orders.submitOrder(p1, draft.getEventId(), true, "PASS", NOW));

    env.events.submitForAudit(env.orgId, draft.getEventId());
    env.events.auditEvent(env.adminId, draft.getEventId(), true);
    env.events.assignInspector(env.orgId, draft.getEventId(), env.inspId);

    env.settlement.configureRules(
        env.adminId,
        new PlatformRule(
            "R12",
            new BigDecimal("0.12"),
            new BigDecimal("0.08"),
            new BigDecimal("0.20"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            NOW.plusHours(1)));

    assertThrows(
        RuleViolationException.class,
        () ->
            env.events.updateDraft(
                env.orgId,
                draft.getEventId(),
                EventDraftCommand.standard(
                    "Raised", start, NOW, Money.of("200"), 1,
                    new EventDetail("d", List.of(), "", "c", "s"))));

    env.authGw.markEndpointUnreachable("https://org-auth.mock/verify");
    assertThrows(
        AuthenticationException.class,
        () -> env.orders.submitOrder(p1, draft.getEventId(), true, "PASS", NOW));
    env.authGw.restoreEndpoint("https://org-auth.mock/verify");

    Ticket t1 = env.ticketOf(env.buyAndPayRealName(p1, draft.getEventId(), "TXN-1", NOW));
    Ticket t2 = env.ticketOf(env.buyAndPayRealName(p2, draft.getEventId(), "TXN-2", NOW));
    Ticket t3 = env.ticketOf(env.buyAndPayRealName(p3, draft.getEventId(), "TXN-3", NOW));
    verifyPostEventCommentsSettlementAndAudit(env, draft.getEventId(), start, p1, p2, p3, t1, t2);
    assertNotNullId(t3.getTicketId());
  }

  private static void assertNotNullId(String id) {
    assertFalse(id == null || id.isEmpty());
  }

  private static void verifyPostEventCommentsSettlementAndAudit(
      SimEnv env,
      String eventId,
      LocalDateTime start,
      String p1,
      String p2,
      String p3,
      Ticket t1,
      Ticket t2) {
    env.orders.refundTicket(p1, t1.getTicketId(), NOW.plusHours(1));
    env.checkIn.scanAndVerify(env.inspId, eventId, t2.getQrCode(), start);

    assertThrows(
        RuleViolationException.class,
        () -> env.comments.postComment(p2, eventId, "Too early", start));
    env.checkIn.expireUncheckedTickets(eventId, start.plusDays(1));

    LocalDateTime after = start.plusDays(1);
    assertThrows(
        RuleViolationException.class,
        () -> env.comments.postComment(p1, eventId, "Refunded", after));
    assertThrows(
        PermissionDeniedException.class,
        () -> env.comments.postComment(env.orgId, eventId, "Fake official", after));
    assertThrows(
        ValidationException.class,
        () -> env.comments.postComment(p2, eventId, "  \n ", after));
    Comment cChecked = env.comments.postComment(p2, eventId, "Loved it", after);
    Comment cExpired = env.comments.postComment(p3, eventId, "Missed it", after);
    assertEquals("p2", cChecked.getAuthorUsername());
    assertEquals("p3", cExpired.getAuthorUsername());

    EventSettlement settled =
        env.settlement.settleEventFunds(env.adminId, eventId, start.plusDays(2));
    assertEquals(Money.of("199.80"), settled.getGrossSales());
    assertEquals(Money.of("16.98"), settled.getCommissionAmount());

    env.settlement.adminQueryEventTickets(env.adminId, eventId, start.plusDays(2));
    assertFalse(
        env.settlement
            .queryAuditLogs(
                env.adminId,
                new AuditLogFilter(null, null, env.adminId, AuditAction.ADMIN_QUERY_SENSITIVE))
            .isEmpty());
  }

  @Test
  public void corner10_11_12_concurrencyLateCallbackAndDuplicateClickIdempotency()
      throws Exception {
    SimEnv env = new SimEnv();
    Event ev = env.publish("Rush Show", NOW.plusDays(10), Money.of("100"), 5, false);
    int threads = 40;
    List<String> buyers = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      buyers.add(env.addParticipant("r" + i));
    }
    ExecutorService pool = Executors.newFixedThreadPool(16);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Order>> futures = new ArrayList<>();
    try {
      for (int i = 0; i < threads; i++) {
        String uid = buyers.get(i);
        int idx = i;
        futures.add(
            pool.submit(() -> {
              go.await();
              Order o = env.orders.submitOrder(uid, ev.getEventId(), true, null, NOW);
              if (o.getMode() == OrderMode.BUY) {
                env.orders.onPaymentSuccess(o.getOrderId(), "TXN-R-" + idx, NOW);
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
      assertEquals(5, buyCount);
    } finally {
      pool.shutdownNow();
    }
    Set<String> seats = new HashSet<>();
    for (Ticket t : env.db.ticketRepository().findByEventId(ev.getEventId())) {
      assertTrue(seats.add(t.getSeatNumber()));
    }
    assertEquals(5, seats.size());

    SimEnv raceEnv = new SimEnv();
    Event raceEv = raceEnv.publish("Race Show", NOW.plusDays(10), Money.of("100"), 1, false);
    String u1 = raceEnv.addParticipant("late1");
    String u2 = raceEnv.addParticipant("late2");
    Order o1 = raceEnv.orders.submitOrder(u1, raceEv.getEventId(), true, null, NOW);
    assertThrows(
        RuleViolationException.class,
        () -> raceEnv.orders.submitOrder(u1, raceEv.getEventId(), true, null, NOW));
    assertEquals(1, raceEnv.orders.sweepExpiredOrders(o1.getExpiresAt()));
    Order o2 = raceEnv.buyAndPay(u2, raceEv.getEventId(), "TXN-U2", o1.getExpiresAt());
    raceEnv.orders.onPaymentSuccess(o1.getOrderId(), "TXN-LATE", o1.getExpiresAt().plusSeconds(1));
    raceEnv.orders.onPaymentSuccess(o1.getOrderId(), "TXN-LATE", o1.getExpiresAt().plusSeconds(2));
    assertEquals(
        OrderStatus.REFUNDED,
        raceEnv.db.orderRepository().findById(o1.getOrderId()).orElseThrow().getStatus());
    assertEquals(TicketStatus.UNUSED, raceEnv.ticketOf(o2).getStatus());
  }

  private static final class SimEnv {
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
              ? EventDraftCommand.withRealName(title, start, NOW, price, cap,
                  "https://org-auth.mock/verify", d)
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

    Order buyAndPayRealName(String uid, String eid, String txn, LocalDateTime at) {
      Order o = orders.submitOrder(uid, eid, true, "PASS-OK", at);
      orders.onPaymentSuccess(o.getOrderId(), txn, at);
      return o;
    }

    Ticket ticketOf(Order order) {
      return db.ticketRepository().findByOrderId(order.getOrderId()).orElseThrow();
    }

    ParticipantEventView singleView() {
      return events.searchEventsForParticipant(EventSearchCriteria.allPublished()).get(0);
    }
  }
}
