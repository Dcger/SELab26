package com.courseproj.ticketing.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.di.MutableAppClock;
import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.Test;

/**
 * Regression tests for all M4-M7 audit findings (#2-#10): escrow restart rehydration, late-night
 * same-day demo show time, coordinated deadline cleanup, post-start refund/expand/delay guards,
 * bank-captured cancel reconciliation, inspector state guards, waitlist audits, and readable seats.
 */
public class M4ToM7AuditRegressionTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 29, 22, 59);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-11-29T22:59:00Z"), ZoneOffset.UTC);
  private static final Runnable NO_OP = () -> { };

  @Test
  public void restartRehydratesEscrowSessionsForRefundCancelAndSweep_finding2() {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase sharedDb = new InMemoryTicketDatabase(clock);
    AppContainer firstLaunch = new AppContainer(sharedDb, clock, NO_OP);
    firstLaunch.seedDemoDataIfEmpty();

    String buyerId =
        sharedDb.userRepository().findByUsername(AppContainer.DEMO_BUYER_USER).orElseThrow()
            .getUserId();
    String orgId =
        sharedDb.userRepository().findByUsername(AppContainer.DEMO_ORG_USER).orElseThrow()
            .getUserId();
    Event standardShow =
        sharedDb.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("春季巡演"))
            .findFirst()
            .orElseThrow();
    Order paidOrder =
        firstLaunch.ticketOrderService()
            .submitOrder(buyerId, standardShow.getEventId(), true, null, firstLaunch.now());
    firstLaunch.ticketOrderService()
        .onPaymentSuccess(paidOrder.getOrderId(), "TXN-PERSIST-1", firstLaunch.now());
    Ticket ticket = sharedDb.ticketRepository().findByOrderId(paidOrder.getOrderId()).orElseThrow();

    // Simulate process restart: same DB, brand-new AppContainer with fresh MockEscrowPaymentGateway
    AppContainer restarted = new AppContainer(sharedDb, clock, NO_OP);
    restarted.seedDemoDataIfEmpty();
    Ticket refunded =
        restarted.ticketOrderService().refundTicket(buyerId, ticket.getTicketId(), restarted.now());
    assertEquals(TicketStatus.REFUNDED, refunded.getStatus());

    Event canceled =
        restarted.eventService().cancelEvent(orgId, standardShow.getEventId(), restarted.now());
    assertEquals(EventStatus.CANCELED, canceled.getStatus());
  }

  @Test
  public void lateNightSameDayShowTimeStaysScannableAndCleanupUnblocksSettlement_finding3_4() {
    LocalDateTime lateNight = LocalDateTime.of(2026, 11, 29, 22, 59);
    LocalDateTime showTime = AppContainer.computeSameDayShowTime(lateNight);
    assertEquals(lateNight.toLocalDate(), showTime.toLocalDate());
    assertTrue(showTime.isAfter(lateNight));

    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase db = new InMemoryTicketDatabase(clock);
    AppContainer container = new AppContainer(db, clock, NO_OP);
    container.seedDemoDataIfEmpty();

    String adminId =
        db.userRepository().findByUsername(AppContainer.DEMO_ADMIN_USER).orElseThrow().getUserId();
    String buyer1 =
        db.userRepository().findByUsername(AppContainer.DEMO_BUYER_USER).orElseThrow().getUserId();
    String buyer2 =
        db.userRepository().findByUsername(AppContainer.DEMO_BUYER2_USER).orElseThrow().getUserId();
    String scannerId =
        db.userRepository().findByUsername(AppContainer.DEMO_SCANNER_USER).orElseThrow()
            .getUserId();

    Event todayShow =
        db.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("校园草坪音乐节"))
            .findFirst()
            .orElseThrow();
    Ticket demoTicket =
        container.ticketOrderService().listParticipantTickets(buyer1).get(0);
    assertTrue(demoTicket.getSeatNumber().startsWith("SEAT-"));
    CheckInResultDto scan =
        container.checkInService()
            .scanAndVerify(scannerId, todayShow.getEventId(), demoTicket.getQrCode(),
                container.now());
    assertTrue(scan.isValid());

    // Fill 2-seat real-name event + add 1 waitlist entry, then run coordinated deadline cleanup
    Event rnShow =
        db.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(Event::isRequireRealName)
            .findFirst()
            .orElseThrow();
    for (int i = 0; i < 2; i++) {
      Order o =
          container.ticketOrderService()
              .submitOrder(buyer1, rnShow.getEventId(), true, "PASS-OK", container.now());
      container.ticketOrderService()
          .onPaymentSuccess(o.getOrderId(), "TXN-RN-" + i, container.now());
    }
    Order wl =
        container.ticketOrderService()
            .submitOrder(buyer2, rnShow.getEventId(), true, "PASS-OK", container.now());
    container.ticketOrderService().onPaymentSuccess(wl.getOrderId(), "TXN-RN-WL", container.now());

    LocalDateTime nextDay = rnShow.getEventTime().plusDays(1).toLocalDate().atTime(10, 0);
    clock.advance(Duration.between(container.now(), nextDay));
    container.runDeadlineCleanup(rnShow.getEventId(), container.now());

    container.commentService().postComment(buyer1, rnShow.getEventId(), "Superb!", container.now());
    EventSettlement settled =
        container.settlementService().settleEventFunds(adminId, rnShow.getEventId(),
            container.now());
    assertEquals(Money.of("400.00"), settled.getGrossSales());
  }

  @Test
  public void delayedEventCannotBeRefundedExpandedOrAutoFilledAfterStart_finding5_6() {
    Fixture f = new Fixture();
    LocalDateTime start = LocalDateTime.of(2026, 12, 10, 19, 0);
    Event ev = f.publish(start, 1);
    Order o1 = f.buyAndPay(f.buyer1, ev.getEventId(), "TXN-1");
    Order o2 = f.buyAndPay(f.buyer2, ev.getEventId(), "TXN-2");
    LocalDateTime delayedStart = LocalDateTime.of(2026, 12, 10, 20, 0);
    f.events.delayEvent(f.orgId, ev.getEventId(), delayedStart, NOW.plusDays(1));

    Ticket t1 = f.db.ticketRepository().findByOrderId(o1.getOrderId()).orElseThrow();
    Money balanceBefore = f.payments.getEscrowBalance();
    assertThrows(
        InvalidStateTransitionException.class,
        () -> f.orders.refundTicket(f.buyer1, t1.getTicketId(), delayedStart));
    assertEquals(
        TicketStatus.UNUSED,
        f.db.ticketRepository().findById(t1.getTicketId()).orElseThrow().getStatus());
    assertEquals(balanceBefore, f.payments.getEscrowBalance());

    assertThrows(
        InvalidStateTransitionException.class,
        () -> f.events.expandCapacity(f.orgId, ev.getEventId(), 2, delayedStart));
    assertEquals(1, f.db.eventRepository().findById(ev.getEventId()).orElseThrow()
        .getMaxCapacity());
    assertTrue(f.waitlists.triggerAutoFill(ev.getEventId(), 1, delayedStart).isEmpty());
    assertEquals(
        TicketStatus.WAITLISTING,
        f.db.ticketRepository().findByOrderId(o2.getOrderId()).orElseThrow().getStatus());
  }

  @Test
  public void delayRejectedAfterCheckInAndCancelReconcilesBankCapturedPending_finding6_7() {
    Fixture f = new Fixture();
    LocalDateTime start = LocalDateTime.of(2026, 12, 10, 19, 0);
    Event ev1 = f.publish(start, 2);
    f.events.assignInspector(f.orgId, ev1.getEventId(), f.inspectorId);
    Order o1 = f.buyAndPay(f.buyer1, ev1.getEventId(), "TXN-C1");
    Ticket t1 = f.db.ticketRepository().findByOrderId(o1.getOrderId()).orElseThrow();
    assertTrue(
        f.checkIn.scanAndVerify(f.inspectorId, ev1.getEventId(), t1.getQrCode(), start).isValid());

    assertThrows(
        RuleViolationException.class,
        () -> f.events.delayEvent(f.orgId, ev1.getEventId(), start.plusDays(7),
            start.plusMinutes(10)));
    Event stillOriginal = f.db.eventRepository().findById(ev1.getEventId()).orElseThrow();
    assertEquals(start, stillOriginal.getEventTime());
    assertEquals(0, stillOriginal.getEventDelayCount());

    Event ev2 = f.publish(NOW.plusDays(5), 2);
    Order pending = f.orders.submitOrder(f.buyer1, ev2.getEventId(), true, null, NOW);
    f.payments.captureEscrowPayment(pending.getOrderId(), "TXN-BANK-ONLY");
    Event canceled = f.events.cancelEvent(f.orgId, ev2.getEventId(), NOW.plusMinutes(1));
    assertEquals(EventStatus.CANCELED, canceled.getStatus());
    assertEquals(0, canceled.getReservedCount());
    assertEquals(
        OrderStatus.REFUNDED,
        f.db.orderRepository().findById(pending.getOrderId()).orElseThrow().getStatus());
  }

  @Test
  public void inspectorDraftGuardWaitlistAuditsAndScanOrderEnforced_finding8_10() {
    Fixture f = new Fixture();
    Event draft =
        f.events.createDraft(
            f.orgId,
            EventDraftCommand.standard(
                "DraftOnly",
                NOW.plusDays(5),
                NOW,
                Money.of("100"),
                1,
                new EventDetail("d", List.of(), "", "c", "s")));
    assertThrows(
        InvalidStateTransitionException.class,
        () -> f.events.assignInspector(f.orgId, draft.getEventId(), f.inspectorId));
    assertFalse(
        f.db.userRepository().findInspectorById(f.inspectorId).orElseThrow()
            .isAuthorizedFor(draft.getEventId()));

    assertThrows(
        ValidationException.class,
        () -> f.checkIn.scanAndVerify(f.inspectorId, "EVT-MISSING", "QR-ANY", NOW));

    f.events.submitForAudit(f.orgId, draft.getEventId());
    f.events.auditEvent(f.adminId, draft.getEventId(), true);
    assertThrows(
        PermissionDeniedException.class,
        () -> f.checkIn.scanAndVerify(f.inspectorId, draft.getEventId(), "QR-ANY", NOW));

    f.buyAndPay(f.buyer1, draft.getEventId(), "TXN-W1");
    f.buyAndPay(f.buyer2, draft.getEventId(), "TXN-W2");
    int beforeWlAudit =
        f.db.auditLogRepository()
            .query(new AuditLogFilter(null, null, null, AuditAction.WAITLIST_PROCESS))
            .size();
    assertEquals(
        1,
        f.waitlists.refundUnfilledWaitlist(draft.getEventId(), draft.getEventTime().plusDays(1)));
    int afterWlAudit =
        f.db.auditLogRepository()
            .query(new AuditLogFilter(null, null, null, AuditAction.WAITLIST_PROCESS))
            .size();
    assertEquals(beforeWlAudit + 1, afterWlAudit);
  }

  private static final class Fixture {
    final TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    final MockThirdPartyAuthGateway authGw = new MockThirdPartyAuthGateway();
    final MockEscrowPaymentGateway payments = new MockEscrowPaymentGateway();
    final AuthService auth = new AuthService(db, authGw, FIXED_CLOCK);
    final EventService events = new EventService(db, auth, payments, FIXED_CLOCK);
    final WaitlistService waitlists = new WaitlistService(db, payments);
    final TicketOrderService orders = new TicketOrderService(db, auth, authGw, payments);
    final CheckInService checkIn = new CheckInService(db, auth);
    final String adminId =
        auth.register("adm", "13600000001", "P1!", UserRole.ADMIN, "OK").getUserId();
    final String orgId =
        auth.register("org", "13900000001", "P1!", UserRole.ORGANIZER, "OK").getUserId();
    final String buyer1 =
        auth.register("p1", "13800000001", "P1!", UserRole.PARTICIPANT, "OK").getUserId();
    final String buyer2 =
        auth.register("p2", "13800000002", "P1!", UserRole.PARTICIPANT, "OK").getUserId();
    final String inspectorId =
        auth.register("g1", "13700000001", "P1!", UserRole.INSPECTOR, "OK").getUserId();

    Event publish(LocalDateTime eventTime, int cap) {
      Event d =
          events.createDraft(
              orgId,
              EventDraftCommand.standard(
                  "Show",
                  eventTime,
                  NOW.minusHours(1),
                  Money.of("100.00"),
                  cap,
                  new EventDetail("Desc", List.of("a.png"), "", "Consent", "Hall")));
      events.submitForAudit(orgId, d.getEventId());
      return events.auditEvent(adminId, d.getEventId(), true);
    }

    Order buyAndPay(String buyerId, String eventId, String txn) {
      Order o = orders.submitOrder(buyerId, eventId, true, null, NOW);
      orders.onPaymentSuccess(o.getOrderId(), txn, NOW);
      return o;
    }
  }
}
