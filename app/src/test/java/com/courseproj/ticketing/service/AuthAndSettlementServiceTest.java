package com.courseproj.ticketing.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.OrganizerStatsDto;
import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Inspector;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.Organizer;
import com.courseproj.ticketing.model.Participant;
import com.courseproj.ticketing.model.PlatformAdmin;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.RemainingStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/**
 * Unit tests for M3 {@link AuthService} and {@link SettlementService} covering real-name
 * registration, salted password login, RBAC enforcement, rate snapshot settlement isolation,
 * desensitized daily stats, and immutable audit trails (AC-01, AC-02, AC-11, AC-12, AC-15, AC-18).
 */
public class AuthAndSettlementServiceTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 10, 0);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

  @Test
  public void registerLoginAndRbacEnforceRealNameSaltedHashesAndAtomicity_ac01() {
    TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    MockThirdPartyAuthGateway authGateway = new MockThirdPartyAuthGateway();
    AuthService authService = new AuthService(db, authGateway, FIXED_CLOCK);

    Participant alice =
        (Participant)
            authService.register(
                "alice", "13800000001", "Pass#2026", UserRole.PARTICIPANT, "PASS-ALICE");
    Organizer org =
        (Organizer)
            authService.register(
                "liveorg", "13900000001", "Pass#2026", UserRole.ORGANIZER, "PASS-ORG");
    Inspector insp =
        (Inspector)
            authService.register(
                "gate01", "13700000001", "Pass#2026", UserRole.INSPECTOR, "PASS-INSP");
    PlatformAdmin admin =
        (PlatformAdmin)
            authService.register("root", "13600000001", "Pass#2026", UserRole.ADMIN, "PASS-ADM");

    assertTrue(alice.isRealNameVerified());
    assertNotEquals("Pass#2026", alice.getPasswordHash());
    assertNotEquals(alice.getPasswordHash(), org.getPasswordHash());
    assertEquals(NOW, alice.getRegisteredAt());
    assertTrue(insp.getDeviceId().startsWith(DomainConstants.DEFAULT_INSPECTOR_DEVICE_PREFIX));

    assertEquals(alice, authService.login("alice", "Pass#2026"));
    assertThrows(AuthenticationException.class, () -> authService.login("alice", "WrongPass"));
    assertThrows(AuthenticationException.class, () -> authService.login("nobody", "Pass#2026"));
    assertThrows(AuthenticationException.class, () -> authService.login("alice", "\u3000 "));
    assertThrows(AuthenticationException.class, () -> authService.login(null, "Pass#2026"));

    authService.assertRole(admin, UserRole.ADMIN);
    assertThrows(AuthenticationException.class, () -> authService.assertRole(null, UserRole.ADMIN));
    assertThrows(ValidationException.class, () -> authService.assertRole(admin, null));
    assertThrows(
        PermissionDeniedException.class, () -> authService.assertRole(alice, UserRole.ADMIN));

    verifyRegistrationSingleFactorFailuresLeaveStateUnchanged(db, authGateway, authService);
  }

  @Test
  public void configureRulesEnforcesAdminRoleValidationAndAuditLogging_ac02_ac18() {
    TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    AuthService auth = new AuthService(db, new MockThirdPartyAuthGateway(), FIXED_CLOCK);
    SettlementService settlementService = new SettlementService(db, auth, FIXED_CLOCK);

    UserAccount buyer =
        auth.register("buyer1", "13800000001", "Secret1!", UserRole.PARTICIPANT, "PASS-1");
    UserAccount admin =
        auth.register("admin1", "13600000001", "Secret1!", UserRole.ADMIN, "PASS-2");

    PlatformRule validRule =
        new PlatformRule(
            "RULE-85",
            new BigDecimal("0.085"),
            new BigDecimal("0.050"),
            new BigDecimal("0.150"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            NOW);

    assertThrows(
        PermissionDeniedException.class,
        () -> settlementService.configureRules(buyer.getUserId(), validRule));
    assertEquals(DomainConstants.DEFAULT_RULE_ID, settlementService.getCurrentRule().getRuleId());

    assertThrows(
        AuthenticationException.class,
        () -> settlementService.configureRules("USR-MISSING", validRule));
    assertThrows(
        ValidationException.class, () -> settlementService.configureRules(admin.getUserId(), null));

    assertEquals(validRule, settlementService.configureRules(admin.getUserId(), validRule));
    assertEquals(validRule, settlementService.getCurrentRule());

    List<AuditLog> configLogs =
        settlementService.queryAuditLogs(
            admin.getUserId(),
            new AuditLogFilter(NOW, NOW, admin.getUserId(), AuditAction.RULE_CONFIG));
    assertEquals(1, configLogs.size());
    assertEquals("RULE-85", configLogs.get(0).getTargetObjectId());
  }

  @Test
  public void settleEventFundsEnforcesSnapshotIsolationAndPrecision_ac15_corner8_14() {
    TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    AuthService auth = new AuthService(db, new MockThirdPartyAuthGateway(), FIXED_CLOCK);
    SettlementService settlementService = new SettlementService(db, auth, FIXED_CLOCK);

    Organizer org =
        (Organizer) auth.register("orgA", "13900000001", "Secret1!", UserRole.ORGANIZER, "PASS");
    Participant p1 =
        (Participant)
            auth.register("buyerA", "13800000001", "Secret1!", UserRole.PARTICIPANT, "PASS");
    Participant p2 =
        (Participant)
            auth.register("buyerB", "13800000002", "Secret1!", UserRole.PARTICIPANT, "PASS");
    PlatformAdmin admin =
        (PlatformAdmin)
            auth.register("adminA", "13600000001", "Secret1!", UserRole.ADMIN, "PASS");

    PlatformRule rule85 = PlatformRule.defaultRule(NOW);
    settlementService.configureRules(admin.getUserId(), rule85);

    Event eventM = createPublishedEvent(org.getUserId(), "E-M", Money.of("99.90"), 1, rule85);
    eventM.reserveOneSeat();
    eventM.confirmReservedSeatSold();
    eventM.postponeTo(NOW.plusDays(12), NOW);
    org.recordDelay();
    db.userRepository().save(org);
    db.eventRepository().save(eventM);
    seedPaidOrderAndTicket(
        db, "O-M1", "T-M1", p1.getUserId(), "E-M", Money.of("99.90"), TicketStatus.CHECKED_IN, NOW);

    assertThrows(
        InvalidStateTransitionException.class,
        () -> settlementService.settleEventFunds(admin.getUserId(), "E-M", NOW.plusDays(13)));
    assertTrue(db.settlementRepository().findSettlementByEventId("E-M").isEmpty());

    PlatformRule raisedRule12 =
        new PlatformRule(
            "R-12",
            new BigDecimal("0.120"),
            new BigDecimal("0.080"),
            new BigDecimal("0.200"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            NOW.plusHours(1));
    settlementService.configureRules(admin.getUserId(), raisedRule12);

    seedSecondEventWithOneExpiredAndOneRefundedTicket(
        db, org.getUserId(), p1.getUserId(), p2.getUserId(), raisedRule12);
    eventM.transitStatus(EventStatus.FINISHED);
    db.eventRepository().save(eventM);

    EventSettlement settledM =
        settlementService.settleEventFunds(admin.getUserId(), "E-M", NOW.plusDays(13));
    assertEquals(Money.of("99.90"), settledM.getGrossSales());
    assertEquals(Money.of("8.49"), settledM.getCommissionAmount());
    assertEquals(Money.of("5.00"), settledM.getPenaltyAmount());
    assertEquals(Money.of("86.41"), settledM.getNetIncome());

    EventSettlement settledN =
        settlementService.settleEventFunds(admin.getUserId(), "E-N", NOW.plusDays(13));
    assertEquals(Money.of("100.00"), settledN.getGrossSales());
    assertEquals(Money.of("12.00"), settledN.getCommissionAmount());
    assertEquals(Money.ZERO, settledN.getPenaltyAmount());
    assertEquals(Money.of("88.00"), settledN.getNetIncome());

    assertThrows(
        RuleViolationException.class,
        () -> settlementService.settleEventFunds(admin.getUserId(), "E-M", NOW.plusDays(14)));
    assertEquals(
        Money.of("174.41"),
        db.userRepository()
            .findOrganizerById(org.getUserId())
            .orElseThrow()
            .getTotalSettledIncome());

    verifyCanceledEventSettlementDeductsPenalty(
        db, settlementService, org.getUserId(), admin.getUserId());
  }

  private static void seedSecondEventWithOneExpiredAndOneRefundedTicket(
      TicketDatabase db, String orgId, String p1Id, String p2Id, PlatformRule raisedRule12) {
    Event eventN = createPublishedEvent(orgId, "E-N", Money.of("100.00"), 2, raisedRule12);
    eventN.reserveOneSeat();
    eventN.confirmReservedSeatSold();
    eventN.reserveOneSeat();
    eventN.confirmReservedSeatSold();
    db.eventRepository().save(eventN);
    seedPaidOrderAndTicket(
        db, "O-N1", "T-N1", p1Id, "E-N", Money.of("100.00"), TicketStatus.EXPIRED, NOW);
    Order refundedOrder =
        seedPaidOrderAndTicket(
            db, "O-N2", "T-N2", p2Id, "E-N", Money.of("100.00"), TicketStatus.UNUSED, NOW);
    refundedOrder.markPaidOrderRefunded();
    db.orderRepository().save(refundedOrder);
    Ticket tN2 = db.ticketRepository().findById("T-N2").orElseThrow();
    tN2.transitState(TicketStatus.REFUNDED);
    db.ticketRepository().save(tN2);
    eventN.releaseOneSoldSeat();
    db.eventRepository().save(eventN);
    eventN.transitStatus(EventStatus.FINISHED);
    db.eventRepository().save(eventN);
  }

  @Test
  public void desensitizedStatsAndSensitiveQueriesRecordAuditTrail_ac11_ac12_corner15() {
    TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    AuthService auth = new AuthService(db, new MockThirdPartyAuthGateway(), FIXED_CLOCK);
    SettlementService settlementService = new SettlementService(db, auth, FIXED_CLOCK);

    Organizer orgOwner =
        (Organizer)
            auth.register("ownerOrg", "13900000001", "Secret1!", UserRole.ORGANIZER, "PASS");
    Organizer otherOrg =
        (Organizer)
            auth.register("rivalOrg", "13900000002", "Secret1!", UserRole.ORGANIZER, "PASS");
    Participant p1 =
        (Participant) auth.register("p1", "13800000001", "Secret1!", UserRole.PARTICIPANT, "PASS");
    Participant p2 =
        (Participant) auth.register("p2", "13800000002", "Secret1!", UserRole.PARTICIPANT, "PASS");
    PlatformAdmin admin =
        (PlatformAdmin) auth.register("adm", "13600000001", "Secret1!", UserRole.ADMIN, "PASS");

    Event event =
        createPublishedEvent(
            orgOwner.getUserId(), "E-STAT", Money.of("100.00"), 10, PlatformRule.defaultRule(NOW));
    event.reserveOneSeat();
    event.confirmReservedSeatSold();
    event.reserveOneSeat();
    event.confirmReservedSeatSold();
    db.eventRepository().save(event);

    LocalDateTime day1 = LocalDateTime.of(2026, 12, 1, 11, 0);
    LocalDateTime day2 = LocalDateTime.of(2026, 12, 2, 15, 30);
    seedPaidOrderAndTicket(
        db,
        "O-S1",
        "T-S1",
        p1.getUserId(),
        "E-STAT",
        Money.of("100.00"),
        TicketStatus.UNUSED,
        day1);
    seedPaidOrderAndTicket(
        db,
        "O-S2",
        "T-S2",
        p2.getUserId(),
        "E-STAT",
        Money.of("100.00"),
        TicketStatus.UNUSED,
        day2);

    assertThrows(
        PermissionDeniedException.class,
        () -> settlementService.viewDesensitizedStats(p1.getUserId(), "E-STAT", day2));
    assertThrows(
        PermissionDeniedException.class,
        () -> settlementService.viewDesensitizedStats(otherOrg.getUserId(), "E-STAT", day2));
    assertThrows(
        PermissionDeniedException.class,
        () -> settlementService.adminQueryEventTickets(orgOwner.getUserId(), "E-STAT", day2));
    assertThrows(
        PermissionDeniedException.class,
        () -> settlementService.queryAuditLogs(orgOwner.getUserId(), AuditLogFilter.all()));

    int logsBeforeOwnerView =
        settlementService.queryAuditLogs(admin.getUserId(), AuditLogFilter.all()).size();
    OrganizerStatsDto ownerStats =
        settlementService.viewDesensitizedStats(orgOwner.getUserId(), "E-STAT", day2);
    assertEquals(2, ownerStats.getActiveParticipantCount());
    assertEquals(RemainingStatus.AMPLE, ownerStats.getRemainingStatus());
    assertEquals(
        Map.of(LocalDate.of(2026, 12, 1), 1, LocalDate.of(2026, 12, 2), 1),
        ownerStats.getSalesCountByDate());
    assertEquals(Money.of("200.00"), ownerStats.getGrossTicketRevenue());
    assertEquals(Money.of("183.00"), ownerStats.getEstimatedOrSettledNetIncome());
    assertEquals(
        logsBeforeOwnerView,
        settlementService.queryAuditLogs(admin.getUserId(), AuditLogFilter.all()).size());

    verifyAdminSensitiveQueryLogsAndNoDeleteMethods(settlementService, admin.getUserId(), day2);
  }

  private static void verifyAdminSensitiveQueryLogsAndNoDeleteMethods(
      SettlementService settlementService, String adminId, LocalDateTime day2) {
    settlementService.viewDesensitizedStats(adminId, "E-STAT", day2.plusMinutes(5));
    List<Ticket> inspected =
        settlementService.adminQueryEventTickets(adminId, "E-STAT", day2.plusMinutes(10));
    assertEquals(2, inspected.size());

    List<AuditLog> sensitiveQueries =
        settlementService.queryAuditLogs(
            adminId,
            new AuditLogFilter(
                day2, day2.plusMinutes(15), adminId, AuditAction.ADMIN_QUERY_SENSITIVE));
    assertEquals(2, sensitiveQueries.size());

    for (Method method : SettlementService.class.getDeclaredMethods()) {
      String lower = method.getName().toLowerCase();
      assertFalse(lower.contains("delete"));
      assertFalse(lower.contains("remove"));
    }
  }

  private static void verifyRegistrationSingleFactorFailuresLeaveStateUnchanged(
      TicketDatabase db, MockThirdPartyAuthGateway authGateway, AuthService authService) {
    int auditCountBefore = db.auditLogRepository().query(AuditLogFilter.all()).size();

    assertThrows(
        ValidationException.class,
        () ->
            authService.register("alice", "13800000099", "Pass#2026", UserRole.PARTICIPANT, "OK"));
    assertThrows(
        ValidationException.class,
        () ->
            authService.register(
                "\u3000 ", "13800000099", "Pass#2026", UserRole.PARTICIPANT, "OK"));
    assertThrows(
        ValidationException.class,
        () -> authService.register("bob", "\u3000 ", "Pass#2026", UserRole.PARTICIPANT, "OK"));
    assertThrows(
        ValidationException.class,
        () -> authService.register("bob", "13800000099", "\u3000 ", UserRole.PARTICIPANT, "OK"));
    assertThrows(
        ValidationException.class,
        () -> authService.register("bob", "13800000099", "Pass#2026", null, "OK"));

    assertThrows(
        AuthenticationException.class,
        () ->
            authService.register(
                "bob", "13800000099", "Pass#2026", UserRole.PARTICIPANT, "INVALID-ID"));
    assertTrue(db.userRepository().findByUsername("bob").isEmpty());

    authGateway.markEndpointUnreachable(DomainConstants.PUBLIC_SECURITY_AUTH_ENDPOINT);
    assertThrows(
        AuthenticationException.class,
        () ->
            authService.register("bob", "13800000099", "Pass#2026", UserRole.PARTICIPANT, "PASS"));
    authGateway.restoreEndpoint(DomainConstants.PUBLIC_SECURITY_AUTH_ENDPOINT);
    assertTrue(db.userRepository().findByUsername("bob").isEmpty());
    assertEquals(auditCountBefore, db.auditLogRepository().query(AuditLogFilter.all()).size());
  }

  private static void verifyCanceledEventSettlementDeductsPenalty(
      TicketDatabase db, SettlementService settlementService, String orgId, String adminId) {
    Event canceledEvt =
        createPublishedEvent(
            orgId, "E-CANC", Money.of("100.00"), 10, PlatformRule.defaultRule(NOW));
    canceledEvt.transitStatus(EventStatus.CANCELED);
    db.eventRepository().save(canceledEvt);

    EventSettlement cancelSettlement =
        settlementService.settleEventFunds(adminId, "E-CANC", NOW.plusDays(1));
    assertEquals(Money.ZERO, cancelSettlement.getGrossSales());
    assertEquals(Money.ZERO, cancelSettlement.getCommissionAmount());
    assertEquals(Money.of("150.00"), cancelSettlement.getPenaltyAmount());
    assertEquals(Money.of("-150.00"), cancelSettlement.getNetIncome());
    assertEquals(
        Money.of("24.41"),
        db.userRepository().findOrganizerById(orgId).orElseThrow().getTotalSettledIncome());
  }

  private static Event createPublishedEvent(
      String organizerId, String eventId, Money price, int capacity, PlatformRule rule) {
    Event event = new Event(eventId, organizerId, "Show " + eventId);
    event.applyDraft(
        EventDraftCommand.standard(
            "Show " + eventId,
            NOW.plusDays(10),
            NOW.minusHours(2),
            price,
            capacity,
            new EventDetail("Live", List.of("a.png"), "", "Consent", "Zone A")));
    event.submitForReview(rule);
    event.transitStatus(EventStatus.PUBLISHED);
    return event;
  }

  private static Order seedPaidOrderAndTicket(
      TicketDatabase db,
      String orderId,
      String ticketId,
      String buyerId,
      String eventId,
      Money amount,
      TicketStatus targetStatus,
      LocalDateTime purchaseTime) {
    Order order =
        new Order(
            orderId,
            buyerId,
            eventId,
            OrderMode.BUY,
            amount,
            purchaseTime,
            purchaseTime.plusMinutes(15));
    order.markPaid("TXN-" + orderId, purchaseTime);
    db.orderRepository().save(order);
    Ticket ticket =
        Ticket.issueForPaidOrder(
            ticketId, order, "SEAT-" + ticketId, "QR-" + ticketId, purchaseTime);
    if (targetStatus != TicketStatus.UNUSED) {
      ticket.transitState(targetStatus);
    }
    db.ticketRepository().save(ticket);
    return order;
  }
}
