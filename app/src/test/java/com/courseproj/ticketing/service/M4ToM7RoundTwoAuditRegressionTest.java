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
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.EntityMappers;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Participant;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import com.courseproj.ticketing.ui.common.QrCodeRenderer;
import com.courseproj.ticketing.ui.common.UiForms;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;

/**
 * Deterministic single-factor regression suite for Round 2 deep audit findings (R2-1 through
 * R2-11): light/NoActionBar theme & UI layering isolation, retained voluntary refund fee
 * rehydration, coordinated multi-event deadline cleanup & forward-only clock, zombie past-event
 * publication guards, sub-second midnight clamp & self-healing seed, and service/gateway guards.
 */
public class M4ToM7RoundTwoAuditRegressionTest {
  private static final Runnable NO_OP = () -> { };

  @Test
  public void partialRefundRetainedFeeSurvivesRestartAndIdempotentReplay_r2_5() {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase sharedDb = new InMemoryTicketDatabase(clock);
    AppContainer first = new AppContainer(sharedDb, clock, NO_OP);
    first.seedDemoDataIfEmpty();

    String buyerId =
        sharedDb
            .userRepository()
            .findByUsername(AppContainer.DEMO_BUYER_USER)
            .orElseThrow()
            .getUserId();
    Event tour =
        sharedDb.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("春季巡演"))
            .findFirst()
            .orElseThrow();
    Order order =
        first.ticketOrderService().submitOrder(buyerId, tour.getEventId(), true, null, first.now());
    first.ticketOrderService().onPaymentSuccess(order.getOrderId(), "TXN-PARTIAL-1", first.now());
    Ticket ticket = sharedDb.ticketRepository().findByOrderId(order.getOrderId()).orElseThrow();
    assertNull(ticket.getRefundedAmount());
    assertEquals(Money.ZERO, ticket.getRefundFee());

    Ticket refunded =
        first.ticketOrderService().refundTicket(buyerId, ticket.getTicketId(), first.now());
    assertEquals(Money.of("100.00"), refunded.getPaidAmount());
    assertEquals(Money.of("5.00"), refunded.getRefundFee());
    assertEquals(Money.of("95.00"), refunded.getRefundedAmount());
    Ticket roundTrippedTicket = EntityMappers.toDomain(EntityMappers.toEntity(refunded));
    assertEquals(Money.of("95.00"), roundTrippedTicket.getRefundedAmount());
    assertEquals(Money.of("5.00"), roundTrippedTicket.getRefundFee());

    Ticket forgedRefund =
        Ticket.rehydrate(
            Ticket.PersistedState.builder()
                .ticketId(refunded.getTicketId())
                .orderId(refunded.getOrderId())
                .eventId(refunded.getEventId())
                .userId(refunded.getUserId())
                .seatNumber(refunded.getSeatNumber())
                .qrCode(refunded.getQrCode())
                .purchaseTime(refunded.getPurchaseTime())
                .paidAmount(refunded.getPaidAmount())
                .refundedAmount(Money.of("80.00"))
                .status(TicketStatus.REFUNDED)
                .build());
    assertThrows(
        RuleViolationException.class, () -> sharedDb.ticketRepository().save(forgedRefund));
    assertEquals(
        Money.of("95.00"),
        sharedDb
            .ticketRepository()
            .findById(refunded.getTicketId())
            .orElseThrow()
            .getRefundedAmount());

    List<AuditLog> refundLogs =
        sharedDb
            .auditLogRepository()
            .query(new AuditLogFilter(null, null, null, AuditAction.TICKET_REFUND));
    assertEquals(1, refundLogs.size());
    assertTrue(refundLogs.get(0).getResult().contains("paid=100.00, fee=5.00, refunded=95.00"));

    Money expectedBalance = first.paymentGateway().getEscrowBalance();
    Money expectedRefund =
        first.paymentGateway().findSession(order.getOrderId()).orElseThrow().getRefundedAmount();
    assertEquals(Money.of("95.00"), expectedRefund);
    assertEquals(Money.of("125.00"), expectedBalance);

    Order persistedOrder = sharedDb.orderRepository().findById(order.getOrderId()).orElseThrow();
    Order mappedRoundTrip = EntityMappers.toDomain(EntityMappers.toEntity(persistedOrder));
    assertEquals(Money.of("95.00"), mappedRoundTrip.getRefundedAmount());

    AppContainer restarted = new AppContainer(sharedDb, clock, NO_OP);
    assertEquals(expectedBalance, restarted.paymentGateway().getEscrowBalance());
    assertEquals(
        expectedRefund,
        restarted
            .paymentGateway()
            .findSession(order.getOrderId())
            .orElseThrow()
            .getRefundedAmount());
    assertTrue(restarted.paymentGateway().refund(order.getOrderId(), expectedRefund));
  }

  @Test
  public void pastEventSubmissionAndApprovalBlockedWhileRejectionRemainsAllowed_r2_7() {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase db = new InMemoryTicketDatabase(clock);
    AuthService auth = new AuthService(db, new MockThirdPartyAuthGateway(), clock);
    EventService events = new EventService(db, auth, new MockEscrowPaymentGateway(), clock);

    String orgId =
        auth.register("org", "13900000001", "P1!", UserRole.ORGANIZER, "OK").getUserId();
    String adminId =
        auth.register("adm", "13600000001", "P1!", UserRole.ADMIN, "OK").getUserId();
    LocalDateTime now = clock.now();
    EventDetail detail = new EventDetail("Desc", List.of("a.png"), "", "Consent", "Hall");

    assertThrows(
        ValidationException.class,
        () ->
            events.createDraft(
                orgId,
                EventDraftCommand.standard(
                    "Past Draft",
                    now.minusDays(3),
                    now.minusDays(5),
                    Money.of("100"),
                    10,
                    detail)));
    assertTrue(events.listOrganizerEvents(orgId).isEmpty());

    Event editableDraft =
        events.createDraft(
            orgId,
            EventDraftCommand.standard(
                "Editable Draft", now.plusHours(2), now, Money.of("100"), 10, detail));
    assertThrows(
        ValidationException.class,
        () ->
            events.updateDraft(
                orgId,
                editableDraft.getEventId(),
                EventDraftCommand.standard(
                    "Editable Draft",
                    now.minusHours(1),
                    now.minusHours(2),
                    Money.of("100"),
                    10,
                    detail)));
    assertEquals(
        now.plusHours(2),
        db.eventRepository().findById(editableDraft.getEventId()).orElseThrow().getEventTime());

    Event withdrawablePending =
        events.createDraft(
            orgId,
            EventDraftCommand.standard(
                "Pending Withdraw", now.plusDays(4), now, Money.of("100"), 10, detail));
    events.submitForAudit(orgId, withdrawablePending.getEventId());
    Event canceledPending =
        events.cancelEvent(orgId, withdrawablePending.getEventId(), clock.now());
    assertEquals(EventStatus.CANCELED, canceledPending.getStatus());
    assertFalse(canceledPending.isCanceledFromPublished());
    assertEquals(Money.ZERO, canceledPending.calculateTriggeredPenalty());

    Event soonDraft =
        events.createDraft(
            orgId,
            EventDraftCommand.standard(
                "Soon Draft", now.plusHours(2), now, Money.of("100"), 10, detail));
    events.submitForAudit(orgId, soonDraft.getEventId());

    clock.advance(Duration.ofHours(3));
    assertThrows(
        ValidationException.class, () -> events.submitForAudit(orgId, editableDraft.getEventId()));
    assertEquals(
        EventStatus.DRAFT,
        db.eventRepository().findById(editableDraft.getEventId()).orElseThrow().getStatus());
    assertThrows(
        InvalidStateTransitionException.class,
        () -> events.submitForAudit(orgId, canceledPending.getEventId()));

    assertThrows(
        RuleViolationException.class,
        () -> events.auditEvent(adminId, soonDraft.getEventId(), true));
    assertEquals(
        EventStatus.PENDING_REVIEW,
        db.eventRepository().findById(soonDraft.getEventId()).orElseThrow().getStatus());

    Event rejected = events.auditEvent(adminId, soonDraft.getEventId(), false);
    assertEquals(EventStatus.REJECTED, rejected.getStatus());
  }

  @Test
  public void forwardClockDueCleanupsAndPendingOrdersOnFinishedEvents_r2_6() {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    assertThrows(ValidationException.class, () -> clock.advance(Duration.ofMinutes(-1)));

    InMemoryTicketDatabase db = new InMemoryTicketDatabase(clock);
    AppContainer c = new AppContainer(db, clock, NO_OP);
    c.seedDemoDataIfEmpty();

    String buyer1 =
        db.userRepository().findByUsername(AppContainer.DEMO_BUYER_USER).orElseThrow().getUserId();
    String buyer2 =
        db.userRepository().findByUsername(AppContainer.DEMO_BUYER2_USER).orElseThrow().getUserId();
    String buyer3 =
        c.authService()
            .register("buyer3_auto", "13800000099", "Buyer123!", UserRole.PARTICIPANT, "OK")
            .getUserId();
    Event symphony =
        db.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("交响乐"))
            .findFirst()
            .orElseThrow();
    Order s1 =
        c.ticketOrderService().submitOrder(buyer1, symphony.getEventId(), true, "OK", c.now());
    c.ticketOrderService().onPaymentSuccess(s1.getOrderId(), "TXN-S1", c.now());
    Order s2 =
        c.ticketOrderService().submitOrder(buyer2, symphony.getEventId(), true, "OK", c.now());
    c.ticketOrderService().onPaymentSuccess(s2.getOrderId(), "TXN-S2", c.now());
    Order wlOrder =
        c.ticketOrderService().submitOrder(buyer3, symphony.getEventId(), true, "OK", c.now());
    c.ticketOrderService().onPaymentSuccess(wlOrder.getOrderId(), "TXN-WL", c.now());
    WaitlistEntry wlEntry =
        db.waitlistRepository().findByOrderId(wlOrder.getOrderId()).orElseThrow();

    Event todayShow =
        db.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("校园草坪"))
            .findFirst()
            .orElseThrow();
    Order pendingToday =
        c.ticketOrderService().submitOrder(buyer2, todayShow.getEventId(), true, null, c.now());

    // Even if only expireUncheckedTickets transitions event to FINISHED, pending order stays listed
    c.checkInService()
        .expireUncheckedTickets(todayShow.getEventId(), todayShow.getEventTime().plusDays(1));
    assertEquals(1, c.ticketOrderService().listParticipantPendingOrders(buyer2).size());

    // Advancing +16 minutes automatically sweeps expired pending orders via clock listener
    clock.advance(Duration.ofMinutes(16));
    assertEquals(
        OrderStatus.CLOSED,
        db.orderRepository().findById(pendingToday.getOrderId()).orElseThrow().getStatus());
    assertTrue(c.ticketOrderService().listParticipantPendingOrders(buyer2).isEmpty());

    // Advancing +11 days automatically finishes due shows, refunds waitlists, and expires tickets
    clock.advance(Duration.ofDays(11));
    assertTrue(db.eventRepository().findByStatus(EventStatus.PUBLISHED).isEmpty());
    assertEquals(
        TicketStatus.EXPIRED,
        db.ticketRepository().findByOrderId(s1.getOrderId()).orElseThrow().getStatus());
    assertEquals(
        WaitlistStatus.REFUNDED_UNFILLED,
        db.waitlistRepository().findByOrderId(wlEntry.getOrderId()).orElseThrow().getStatus());
    Ticket wlTicket = db.ticketRepository().findByOrderId(wlOrder.getOrderId()).orElseThrow();
    assertEquals(TicketStatus.WAITLIST_REFUNDED, wlTicket.getStatus());
    assertEquals(Money.of("200.00"), wlTicket.getRefundedAmount());
    assertEquals(Money.ZERO, wlTicket.getRefundFee());
  }

  @Test
  public void lastSecondSameDayClampSelfHealingSeedAndRbacGuards_r2_4_9_10_11() {
    LocalDateTime subSecondBeforeMidnight =
        LocalDateTime.of(2026, 11, 29, 23, 59, 59, 500_000_000);
    LocalDateTime showTime = AppContainer.computeSameDayShowTime(subSecondBeforeMidnight);
    assertEquals(subSecondBeforeMidnight.toLocalDate(), showTime.toLocalDate());
    assertTrue(showTime.isAfter(subSecondBeforeMidnight));

    // Interrupted partial seed (only admin present) self-heals on next seedDemoDataIfEmpty()
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase partialDb = new InMemoryTicketDatabase(clock);
    AuthService preAuth = new AuthService(partialDb, new MockThirdPartyAuthGateway(), clock);
    preAuth.register(
        AppContainer.DEMO_ADMIN_USER,
        "13600000001",
        AppContainer.DEMO_ADMIN_PASS,
        UserRole.ADMIN,
        "PASS-ADMIN");
    assertTrue(partialDb.userRepository().findByUsername(AppContainer.DEMO_ORG_USER).isEmpty());

    AppContainer recovered = new AppContainer(partialDb, clock, partialDb::clearAll);
    recovered.seedDemoDataIfEmpty();
    assertTrue(partialDb.userRepository().findByUsername(AppContainer.DEMO_ORG_USER).isPresent());
    assertEquals(3, partialDb.eventRepository().findByStatus(EventStatus.PUBLISHED).size());

    verifyGatewayCommentUsernameAndQrBounds(partialDb, recovered);
  }

  private static void verifyGatewayCommentUsernameAndQrBounds(
      InMemoryTicketDatabase db, AppContainer c) {
    // R2-10(1): CommentService.listComments rejects null / blank / unknown eventId
    assertThrows(ValidationException.class, () -> c.commentService().listComments(null));
    assertThrows(ValidationException.class, () -> c.commentService().listComments("EVT-UNKNOWN"));

    // R2-10(2): Unpaid CREATED escrow session rejects positive refund without fabricating balance
    MockEscrowPaymentGateway gw = new MockEscrowPaymentGateway();
    gw.createEscrowPayment("O-UNPAID", Money.of("100.00"), LocalDateTime.of(2026, 12, 1, 12, 0));
    assertThrows(RuleViolationException.class, () -> gw.refund("O-UNPAID", Money.of("80.00")));
    assertEquals(Money.ZERO, gw.getEscrowBalance());

    // R2-10(3): Persisted UserAccount rejects username mutation
    Participant buyer =
        (Participant)
            db.userRepository().findByUsername(AppContainer.DEMO_BUYER_USER).orElseThrow();
    Participant renamed =
        new Participant(
            buyer.getUserId(),
            "renamed_buyer",
            buyer.getPasswordHash(),
            buyer.getPhone(),
            true,
            buyer.getRegisteredAt());
    assertThrows(RuleViolationException.class, () -> db.userRepository().save(renamed));
    assertEquals(
        AppContainer.DEMO_BUYER_USER,
        db.userRepository().findById(buyer.getUserId()).orElseThrow().getUsername());

    // R2-4: CheckInService.sampleAuthorizedUnusedQr rejects unauthorized inspector
    String unauthInsp =
        c.authService()
            .register("gate_unauth", "13700009999", "P1!", UserRole.INSPECTOR, "OK")
            .getUserId();
    Event pub = db.eventRepository().findByStatus(EventStatus.PUBLISHED).get(0);
    assertThrows(
        PermissionDeniedException.class,
        () -> c.checkInService().sampleAuthorizedUnusedQr(unauthInsp, pub.getEventId()));

    // R2-11: QrCodeRenderer rejects oversized dimensions cleanly before int overflow
    assertThrows(
        ValidationException.class, () -> QrCodeRenderer.renderQrBitmap("QR-TOKEN", 50_000));
  }

  @Test
  public void uiLayerNeverBypassesServicesAndThemePinsLightNoActionBar_r2_1_2_4()
      throws IOException {
    Path themesPath = Paths.get("src/main/res/values/themes.xml");
    if (!Files.exists(themesPath)) {
      themesPath = Paths.get("app/src/main/res/values/themes.xml");
    }
    String themesXml = new String(Files.readAllBytes(themesPath), StandardCharsets.UTF_8);
    assertTrue(themesXml.contains("Theme.MaterialComponents.Light.NoActionBar"));
    assertFalse(themesXml.contains("DayNight"));

    Path uiRoot = Paths.get("src/main/java/com/courseproj/ticketing/ui");
    if (!Files.exists(uiRoot)) {
      uiRoot = Paths.get("app/src/main/java/com/courseproj/ticketing/ui");
    }
    try (Stream<Path> walk = Files.walk(uiRoot)) {
      List<Path> javaFiles =
          walk.filter(p -> p.toString().endsWith(".java")).collect(Collectors.toList());
      assertFalse(javaFiles.isEmpty());
      for (Path file : javaFiles) {
        String source = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertFalse("UI must not call database() in " + file, source.contains(".database()"));
        assertFalse(
            "UI must not import repository package in " + file,
            source.contains("com.courseproj.ticketing.repository"));
        assertFalse(
            "UI must not expose obsolete next-day advance in " + file,
            source.contains("推进至次日"));
        assertFalse(
            "UI must not truncate timestamps to integer hours in " + file,
            source.contains(".toHours()"));
      }
      Path orgRenderer = uiRoot.resolve("client/OrganizerViewRenderer.java");
      String orgSource = new String(Files.readAllBytes(orgRenderer), StandardCharsets.UTF_8);
      assertTrue(orgSource.contains("撤回待审申请"));
      assertTrue(orgSource.contains("UiForms.addField"));
      assertFalse(
          orgSource.contains(
              "? \"https://org-auth.mock/verify\" : existing.getThirdPartyAuthApi()"));
    }
  }

  @Test
  public void losslessDateTimeRoundTripAndFullEventDetailFormatting_manualReview_3_4() {
    LocalDateTime saleAt = LocalDateTime.of(2026, 12, 5, 19, 0);
    LocalDateTime showAt = LocalDateTime.of(2026, 12, 5, 19, 30);
    LocalDateTime withSeconds = LocalDateTime.of(2026, 12, 5, 19, 5, 37);
    LocalDateTime withNanos = LocalDateTime.of(2026, 12, 5, 19, 5, 37, 123_456_789);

    assertEquals(
        saleAt, UiForms.parseRequiredDateTime(UiForms.formatEditableDateTime(saleAt), "开售时间"));
    assertEquals(
        showAt, UiForms.parseRequiredDateTime(UiForms.formatEditableDateTime(showAt), "开演时间"));
    assertEquals(
        withSeconds,
        UiForms.parseRequiredDateTime(UiForms.formatEditableDateTime(withSeconds), "秒级时间"));
    assertEquals(
        withNanos,
        UiForms.parseRequiredDateTime(UiForms.formatEditableDateTime(withNanos), "纳秒时间"));
    assertThrows(
        ValidationException.class,
        () -> UiForms.parseRequiredDateTime("2026-02-31 12:00", "非法日期"));

    Event ev = new Event("EVT-DET-1", "ORG-1", "Detail Check");
    ev.applyDraft(
        EventDraftCommand.withRealName(
            "Detail Check",
            showAt,
            saleAt,
            Money.of("180.00"),
            30,
            "https://org-auth.mock/verify",
            new EventDetail(
                "Full intro", List.of("p1.png"), "https://v.mock/1.mp4", "Consent text", "VIP-A")));
    String rendered = UiForms.formatFullEventDetail(ev);
    assertTrue(rendered.contains("Full intro"));
    assertTrue(rendered.contains("p1.png"));
    assertTrue(rendered.contains("https://v.mock/1.mp4"));
    assertTrue(rendered.contains("Consent text"));
    assertTrue(rendered.contains("VIP-A"));
    assertTrue(rendered.contains("https://org-auth.mock/verify"));
  }
}
