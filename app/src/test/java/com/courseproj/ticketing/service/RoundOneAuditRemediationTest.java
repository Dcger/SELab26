package com.courseproj.ticketing.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.di.MutableAppClock;
import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway.EscrowSessionStatus;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.ui.client.ClientDashboardActivity;
import com.courseproj.ticketing.ui.common.UiForms;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.Test;

/**
 * Deterministic single-factor regression suite for Round 1 dual-agent (Gemini 4 Neon + GPT Astra)
 * remediation findings across restart durability, audit attribution, natural expiry, and UI forms.
 */
public class RoundOneAuditRemediationTest {
  private static final Runnable NO_OP = () -> { };

  @Test
  public void capturedPendingEscrowSurvivesRestartAndCancelAuditsAllOrders() {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase sharedDb = new InMemoryTicketDatabase(clock);
    AppContainer first = new AppContainer(sharedDb, clock, NO_OP);
    first.seedDemoDataIfEmpty();

    String orgId =
        sharedDb
            .userRepository()
            .findByUsername(AppContainer.DEMO_ORG_USER)
            .orElseThrow()
            .getUserId();
    String adminId =
        sharedDb
            .userRepository()
            .findByUsername(AppContainer.DEMO_ADMIN_USER)
            .orElseThrow()
            .getUserId();
    String b1 = registerBuyer(first, "b_cap_1", "13810000001");
    String b2 = registerBuyer(first, "b_cap_2", "13810000002");
    String b3 = registerBuyer(first, "b_cap_3", "13810000003");
    String b4 = registerBuyer(first, "b_cap_4", "13810000004");

    LocalDateTime now = first.now();
    Event draft =
        first.eventService().createDraft(
            orgId,
            EventDraftCommand.standard(
                "Restart Cancel Reconcile",
                now.plusDays(6),
                now.minusMinutes(5),
                Money.of("100.00"),
                1,
                new EventDetail("Desc", List.of("a.png"), "", "Consent", "Hall")));
    first.eventService().submitForAudit(orgId, draft.getEventId());
    Event pub = first.eventService().auditEvent(adminId, draft.getEventId(), true);

    Order soldOrder = first.ticketOrderService().submitOrder(b1, pub.getEventId(), true, null, now);
    first.ticketOrderService().onPaymentSuccess(soldOrder.getOrderId(), "TXN-SOLD-1", now);
    Order wlOrder = first.ticketOrderService().submitOrder(b2, pub.getEventId(), true, null, now);
    first.ticketOrderService().onPaymentSuccess(wlOrder.getOrderId(), "TXN-WL-1", now);
    Order unpaidPending =
        first.ticketOrderService().submitOrder(b3, pub.getEventId(), true, null, now);
    Order capturedPending =
        first.ticketOrderService().submitOrder(b4, pub.getEventId(), true, null, now);
    assertTrue(
        first.paymentGateway().captureEscrowPayment(capturedPending.getOrderId(), "TXN-BANK-CAP"));

    // Restart container with fresh clock and gateway: captured pending session must stay PAID
    AppContainer restarted = new AppContainer(sharedDb, new MutableAppClock(ZoneOffset.UTC), NO_OP);
    assertEquals(
        EscrowSessionStatus.PAID,
        restarted
            .paymentGateway()
            .findSession(capturedPending.getOrderId())
            .orElseThrow()
            .getStatus());
    assertEquals(
        "TXN-BANK-CAP",
        restarted
            .paymentGateway()
            .capturedTransactionId(capturedPending.getOrderId())
            .orElseThrow());

    restarted.eventService().cancelEvent(orgId, pub.getEventId(), restarted.now());
    assertEquals(
        OrderStatus.CLOSED,
        sharedDb.orderRepository().findById(unpaidPending.getOrderId()).orElseThrow().getStatus());
    Order reconciled =
        sharedDb.orderRepository().findById(capturedPending.getOrderId()).orElseThrow();
    assertEquals(OrderStatus.REFUNDED, reconciled.getStatus());
    assertEquals(Money.of("100.00"), reconciled.getRefundedAmount());
    assertTrue(sharedDb.ticketRepository().findByOrderId(capturedPending.getOrderId()).isEmpty());

    assertCancelAuditBreakdown(
        sharedDb, orgId, soldOrder, wlOrder, unpaidPending, capturedPending);

    int logsBeforeReplay = sharedDb.auditLogRepository().query(AuditLogFilter.all()).size();
    restarted.ticketOrderService().onPaymentSuccess(
        capturedPending.getOrderId(), "TXN-BANK-CAP", restarted.now());
    assertEquals(
        logsBeforeReplay, sharedDb.auditLogRepository().query(AuditLogFilter.all()).size());
  }

  private static void assertCancelAuditBreakdown(
      InMemoryTicketDatabase sharedDb,
      String orgId,
      Order soldOrder,
      Order wlOrder,
      Order unpaidPending,
      Order capturedPending) {
    List<AuditLog> orgLogs =
        sharedDb.auditLogRepository().query(new AuditLogFilter(null, null, orgId, null));
    assertTrue(
        hasTargetLog(orgLogs, unpaidPending.getOrderId(), AuditAction.ORDER_CLOSE, "CLOSED"));
    assertTrue(
        hasTargetLog(
            orgLogs,
            capturedPending.getOrderId(),
            AuditAction.ORDER_PAYMENT,
            "paid=100.00, fee=0.00, refunded=100.00"));
    assertTrue(
        hasTargetLog(
            orgLogs,
            wlOrder.getOrderId(),
            AuditAction.WAITLIST_PROCESS,
            "paid=100.00, fee=0.00, refunded=100.00"));
    String soldTicketId =
        sharedDb
            .ticketRepository()
            .findByOrderId(soldOrder.getOrderId())
            .orElseThrow()
            .getTicketId();
    assertTrue(
        hasTargetLog(
            orgLogs,
            soldTicketId,
            AuditAction.TICKET_REFUND,
            "CANCELED_REFUND: paid=100.00, fee=0.00, refunded=100.00"));
  }

  @Test
  public void naturalOrderExpiryLateCallbackAuditMidSeedHealAndClockBounds() {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase db = new InMemoryTicketDatabase(clock);
    AppContainer c = new AppContainer(db, clock, db::clearAll);

    // Overflowing advance rejected before mutating clock or firing cleanup listener
    assertThrows(
        ValidationException.class, () -> clock.advance(Duration.ofSeconds(Long.MAX_VALUE)));
    assertFalse(clock.isSimulated());
    assertEquals(0L, c.deadlineCleanupRunCount());

    // Simulate mid-seed interruption after 5 demo users + 1 unsubmitted draft event exist
    seedInterruptedFiveUsersAndSingleDraft(c);
    assertEquals(0, db.eventRepository().findByStatus(EventStatus.PUBLISHED).size());
    c.seedDemoDataIfEmpty();
    assertEquals(3, db.eventRepository().findByStatus(EventStatus.PUBLISHED).size());
    assertEquals(1, db.eventRepository().findByStatus(EventStatus.PENDING_REVIEW).size());
    int ordersAfterSeed = db.orderRepository().findAll().size();
    c.seedDemoDataIfEmpty();
    assertEquals(ordersAfterSeed, db.orderRepository().findAll().size());

    // Single clock step + render banner sync executes runAllDueDeadlineCleanups only once
    long beforeStep = c.deadlineCleanupRunCount();
    c.advanceClockAndSync(Duration.ofMinutes(1));
    c.syncDueDeadlinesOnRender();
    assertEquals(beforeStep + 1, c.deadlineCleanupRunCount());

    // Natural wall-clock passage past expiresAt unblocks new submitOrder without manual sweep
    Event symphony =
        db.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("交响乐"))
            .findFirst()
            .orElseThrow();
    String b1 = registerBuyer(c, "nat_b1", "13820000001");
    String b2 = registerBuyer(c, "nat_b2", "13820000002");
    LocalDateTime t0 = c.now();
    Order s1 = c.ticketOrderService().submitOrder(b1, symphony.getEventId(), true, "OK", t0);
    c.ticketOrderService().onPaymentSuccess(s1.getOrderId(), "TXN-NAT-1", t0);
    Order stalePending =
        c.ticketOrderService().submitOrder(b2, symphony.getEventId(), true, "OK", t0);
    assertEquals(OrderMode.BUY, stalePending.getMode());

    LocalDateTime tAfterExpiry = t0.plusMinutes(16);
    Order reordered =
        c.ticketOrderService().submitOrder(b2, symphony.getEventId(), true, "OK", tAfterExpiry);
    assertEquals(OrderMode.BUY, reordered.getMode());
    assertEquals(
        OrderStatus.CLOSED,
        db.orderRepository().findById(stalePending.getOrderId()).orElseThrow().getStatus());

    // Late bank callback on closed order records explicit paid/fee/refunded breakdown
    c.ticketOrderService().onPaymentSuccess(stalePending.getOrderId(), "TXN-LATE-1", tAfterExpiry);
    List<AuditLog> payLogs =
        db.auditLogRepository()
            .query(new AuditLogFilter(null, null, b2, AuditAction.ORDER_PAYMENT));
    assertTrue(
        hasTargetLog(
            payLogs,
            stalePending.getOrderId(),
            AuditAction.ORDER_PAYMENT,
            "paid=200.00, fee=0.00, refunded=200.00"));
  }

  @Test
  public void adminDetailAuditExceptionPriorityRbacAndUiFormEdgeCases() throws IOException {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase db = new InMemoryTicketDatabase(clock);
    AppContainer c = new AppContainer(db, clock, NO_OP);
    c.seedDemoDataIfEmpty();

    String adminId =
        db.userRepository().findByUsername(AppContainer.DEMO_ADMIN_USER).orElseThrow().getUserId();
    String orgId =
        db.userRepository().findByUsername(AppContainer.DEMO_ORG_USER).orElseThrow().getUserId();
    String buyerId =
        db.userRepository().findByUsername(AppContainer.DEMO_BUYER2_USER).orElseThrow().getUserId();
    Event pending = db.eventRepository().findByStatus(EventStatus.PENDING_REVIEW).get(0);

    int sensitiveBefore =
        db.auditLogRepository()
            .query(new AuditLogFilter(null, null, adminId, AuditAction.ADMIN_QUERY_SENSITIVE))
            .size();
    c.eventService().listEventsByStatusForAdmin(adminId, EventStatus.PENDING_REVIEW);
    assertEquals(
        sensitiveBefore,
        db.auditLogRepository()
            .query(new AuditLogFilter(null, null, adminId, AuditAction.ADMIN_QUERY_SENSITIVE))
            .size());
    Event detailed =
        c.eventService().queryEventDetailForAdmin(adminId, pending.getEventId(), c.now());
    assertEquals(pending.getEventId(), detailed.getEventId());
    List<AuditLog> sensitiveAfter =
        db.auditLogRepository()
            .query(new AuditLogFilter(null, null, adminId, AuditAction.ADMIN_QUERY_SENSITIVE));
    assertEquals(sensitiveBefore + 1, sensitiveAfter.size());
    assertEquals(pending.getEventId(), sensitiveAfter.get(0).getTargetObjectId());

    verifyAuditEventPriorityAndInspectorRbac(c, db, adminId, orgId, buyerId);
    verifyConsentDefaultDateBoundsAndCommaUrls(c, db, buyerId);
  }

  private static void verifyAuditEventPriorityAndInspectorRbac(
      AppContainer c, InMemoryTicketDatabase db, String adminId, String orgId, String buyerId) {
    Event unconfigured = new Event("EVT-UNCFG", orgId, "Unconfigured");
    db.eventRepository().save(unconfigured);
    int auditCountBefore =
        db.auditLogRepository()
            .query(new AuditLogFilter(null, null, null, AuditAction.EVENT_AUDIT))
            .size();
    assertThrows(
        InvalidStateTransitionException.class,
        () -> c.eventService().auditEvent(adminId, unconfigured.getEventId(), true));
    assertEquals(
        EventStatus.DRAFT,
        db.eventRepository().findById(unconfigured.getEventId()).orElseThrow().getStatus());
    assertEquals(
        auditCountBefore,
        db.auditLogRepository()
            .query(new AuditLogFilter(null, null, null, AuditAction.EVENT_AUDIT))
            .size());

    Event pub = db.eventRepository().findByStatus(EventStatus.PUBLISHED).get(0);
    assertThrows(
        PermissionDeniedException.class,
        () -> c.eventService().assignInspectorByUsername(buyerId, pub.getEventId(), "scanner"));
    assertThrows(
        PermissionDeniedException.class,
        () ->
            c.eventService().assignInspectorByUsername(buyerId, pub.getEventId(), "no_such_user"));
  }

  private static void verifyConsentDefaultDateBoundsAndCommaUrls(
      AppContainer c, InMemoryTicketDatabase db, String buyerId) throws IOException {
    LocalDateTime endBound = UiForms.parseOptionalDateTime("2026-11-29", "截止时间", true);
    assertEquals(LocalDate.of(2026, 11, 29).atTime(LocalTime.MAX), endBound);
    AuditLogFilter endFilter = new AuditLogFilter(null, endBound, null, null);
    assertTrue(
        endFilter.matches(
            new AuditLog(
                "L-LAST",
                buyerId,
                UserRole.PARTICIPANT,
                AuditAction.ORDER_PAYMENT,
                "O1",
                LocalDateTime.of(2026, 11, 29, 23, 59, 59, 999_999_999),
                "OK")));
    assertFalse(
        endFilter.matches(
            new AuditLog(
                "L-NEXT",
                buyerId,
                UserRole.PARTICIPANT,
                AuditAction.ORDER_PAYMENT,
                "O1",
                LocalDateTime.of(2026, 11, 30, 0, 0),
                "OK")));
    assertNull(UiForms.parseOptionalDateTime(" \u3000 ", "起始时间", false));

    List<String> commaUrl = List.of("https://img.example/a,b.png");
    assertEquals(commaUrl, UiForms.parseImageUrls(UiForms.formatImageUrls(commaUrl)));
    assertThrows(
        ValidationException.class,
        () ->
            ClientDashboardActivity.buildValidatedCriteria(
                "music", "2026-02-31", "", null, true));

    Path clientUi =
        Paths.get("src/main/java/com/courseproj/ticketing/ui/client/ClientDashboardActivity.java");
    if (!Files.exists(clientUi)) {
      clientUi = Paths.get("app").resolve(clientUi);
    }
    String clientSource = new String(Files.readAllBytes(clientUi), StandardCharsets.UTF_8);
    assertTrue(clientSource.contains("须主动勾选方可下单）\", false)"));

    Event tour =
        db.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("春季巡演"))
            .findFirst()
            .orElseThrow();
    assertThrows(
        ValidationException.class,
        () -> c.ticketOrderService().submitOrder(buyerId, tour.getEventId(), false, null, c.now()));
    assertEquals(
        0, db.eventRepository().findById(tour.getEventId()).orElseThrow().getReservedCount());
    assertEquals(TicketStatus.UNUSED, buyTicketAndCheckConsentOnSoldOut(c, db, buyerId));
  }

  private static TicketStatus buyTicketAndCheckConsentOnSoldOut(
      AppContainer c, InMemoryTicketDatabase db, String buyerId) {
    String bA = registerBuyer(c, "soldout_a", "13830000001");
    String bB = registerBuyer(c, "soldout_b", "13830000002");
    Event sym =
        db.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("交响乐"))
            .findFirst()
            .orElseThrow();
    Order o1 = c.ticketOrderService().submitOrder(bA, sym.getEventId(), true, "OK", c.now());
    c.ticketOrderService().onPaymentSuccess(o1.getOrderId(), "TXN-SO-1", c.now());
    Order o2 = c.ticketOrderService().submitOrder(bB, sym.getEventId(), true, "OK", c.now());
    c.ticketOrderService().onPaymentSuccess(o2.getOrderId(), "TXN-SO-2", c.now());
    assertThrows(
        ValidationException.class,
        () -> c.ticketOrderService().submitOrder(buyerId, sym.getEventId(), false, "OK", c.now()));
    assertTrue(c.ticketOrderService().listParticipantPendingOrders(buyerId).isEmpty());
    return db.ticketRepository().findByOrderId(o1.getOrderId()).orElseThrow().getStatus();
  }

  private static void seedInterruptedFiveUsersAndSingleDraft(AppContainer c) {
    c.authService().register(
        AppContainer.DEMO_ADMIN_USER,
        "13600000001",
        AppContainer.DEMO_ADMIN_PASS,
        UserRole.ADMIN,
        "OK");
    String orgId =
        c.authService()
            .register(
                AppContainer.DEMO_ORG_USER,
                "13900000001",
                AppContainer.DEMO_ORG_PASS,
                UserRole.ORGANIZER,
                "OK")
            .getUserId();
    c.authService().register(
        AppContainer.DEMO_BUYER_USER,
        "13800000001",
        AppContainer.DEMO_BUYER_PASS,
        UserRole.PARTICIPANT,
        "OK");
    c.authService().register(
        AppContainer.DEMO_BUYER2_USER,
        "13800000002",
        AppContainer.DEMO_BUYER2_PASS,
        UserRole.PARTICIPANT,
        "OK");
    c.authService().register(
        AppContainer.DEMO_SCANNER_USER,
        "13700000001",
        AppContainer.DEMO_SCANNER_PASS,
        UserRole.INSPECTOR,
        "OK");
    c.eventService().createDraft(
        orgId,
        EventDraftCommand.standard(
            "Partial Draft",
            c.now().plusDays(5),
            c.now(),
            Money.of("50.00"),
            10,
            new EventDetail("D", List.of(), "", "C", "S")));
  }

  private static String registerBuyer(AppContainer c, String username, String phone) {
    return c.authService()
        .register(username, phone, "Buyer123!", UserRole.PARTICIPANT, "OK")
        .getUserId();
  }

  private static boolean hasTargetLog(
      List<AuditLog> logs, String targetId, AuditAction action, String expectedSubstring) {
    return logs.stream()
        .anyMatch(
            l ->
                targetId.equals(l.getTargetObjectId())
                    && l.getActionType() == action
                    && l.getResult().contains(expectedSubstring));
  }
}
