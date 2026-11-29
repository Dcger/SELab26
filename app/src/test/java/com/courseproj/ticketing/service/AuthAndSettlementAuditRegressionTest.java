package com.courseproj.ticketing.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.Organizer;
import com.courseproj.ticketing.model.Participant;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.Before;
import org.junit.Test;

/**
 * Regression tests for M3 audit round 1 findings: settlement escrow reconciliation guards,
 * real-name verification on every authentication entry point, and failure atomicity.
 */
public class AuthAndSettlementAuditRegressionTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 10, 0);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

  private TicketDatabase db;
  private AuthService auth;
  private SettlementService settlement;
  private String orgId;
  private String buyerId;
  private String adminId;

  @Before
  public void setUp() {
    db = new InMemoryTicketDatabase(FIXED_CLOCK);
    auth = new AuthService(db, new MockThirdPartyAuthGateway(), FIXED_CLOCK);
    settlement = new SettlementService(db, auth, FIXED_CLOCK);
    orgId = auth.register("org", "13900000001", "Secret1!", UserRole.ORGANIZER, "P").getUserId();
    buyerId =
        auth.register("buyer", "13800000001", "Secret1!", UserRole.PARTICIPANT, "P").getUserId();
    adminId = auth.register("adm", "13600000001", "Secret1!", UserRole.ADMIN, "P").getUserId();
  }

  @Test
  public void unverifiedAccountsAreRejectedByEveryAuthenticationEntry() {
    Participant unverified =
        new Participant(
            "U-UNVER", "unver", auth.hashPassword("Pass#1"), "13800000099", false, NOW);
    db.userRepository().save(unverified);

    assertThrows(AuthenticationException.class, () -> auth.login("unver", "Pass#1"));
    assertThrows(AuthenticationException.class, () -> auth.requireAuthenticatedUser("U-UNVER"));
    assertThrows(
        AuthenticationException.class,
        () -> auth.requireAuthenticatedRole("U-UNVER", UserRole.PARTICIPANT));
    assertThrows(
        AuthenticationException.class, () -> auth.assertRole(unverified, UserRole.PARTICIPANT));

    Organizer unverifiedOrg =
        new Organizer(
            "U-UNORG", "unorg", auth.hashPassword("Pass#1"), "13900000099", false, 0, Money.ZERO);
    db.userRepository().save(unverifiedOrg);
    assertThrows(AuthenticationException.class, () -> auth.login("unorg", "Pass#1"));
    assertThrows(
        AuthenticationException.class,
        () -> settlement.viewDesensitizedStats("U-UNORG", "E-ANY", NOW));

    assertEquals(buyerId, auth.login("buyer", "Secret1!").getUserId());
    assertEquals(adminId, auth.requireAuthenticatedRole(adminId, UserRole.ADMIN).getUserId());
  }

  @Test
  public void invalidRuleCannotReachConfigureRulesAndActiveRuleStaysUnchanged_ac18() {
    PlatformRule before = settlement.getCurrentRule();
    int logsBefore = auditCount();
    assertThrows(
        ValidationException.class,
        () ->
            new PlatformRule(
                "R-BAD",
                new BigDecimal("0.08"),
                new BigDecimal("0.15"),
                new BigDecimal("0.15"),
                DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                NOW));
    assertEquals(before, settlement.getCurrentRule());
    assertEquals(logsBefore, auditCount());
  }

  @Test
  public void nonAdminCannotSettleAndStateStaysUnchanged() {
    seedFinishedEventWithCheckedInTicket("E-NA");
    assertSettlementRejected(PermissionDeniedException.class, orgId, "E-NA");
    assertEquals(Money.of("100.00"), settle("E-NA").getGrossSales());
  }

  @Test
  public void reservedSeatAloneBlocksSettlement() {
    Event reopened = createPublishedEvent("E-RES2", 2);
    reopened.reserveOneSeat();
    reopened.transitStatus(EventStatus.FINISHED);
    db.eventRepository().save(reopened);
    assertSettlementRejected(RuleViolationException.class, adminId, "E-RES2");

    reopened.releaseOneReservedSeat();
    db.eventRepository().save(reopened);
    assertEquals(Money.ZERO, settle("E-RES2").getGrossSales());
  }

  @Test
  public void pendingWaitlistOrderAloneBlocksSettlementUntilClosed() {
    seedFinishedEventWithCheckedInTicket("E-PEND");
    Order pending =
        new Order(
            "O-PEND", buyerId, "E-PEND", OrderMode.WAITLIST, Money.of("100.00"), NOW,
            NOW.plusMinutes(15));
    db.orderRepository().save(pending);
    assertSettlementRejected(RuleViolationException.class, adminId, "E-PEND");

    pending.markClosed();
    db.orderRepository().save(pending);
    assertEquals(Money.of("100.00"), settle("E-PEND").getGrossSales());
  }

  @Test
  public void canceledEventWithUnrefundedPaidOrderBlocksSettlementUntilRefunded() {
    Event event = createPublishedEvent("E-CPAID", 2);
    event.reserveOneSeat();
    event.confirmReservedSeatSold();
    db.eventRepository().save(event);
    Order order = seedPaidOrderAndTicket("O-CP", "T-CP", "E-CPAID", TicketStatus.UNUSED);
    event.transitStatus(EventStatus.CANCELED);
    db.eventRepository().save(event);
    Ticket ticket = db.ticketRepository().findById("T-CP").orElseThrow();
    ticket.transitState(TicketStatus.REFUNDED);
    db.ticketRepository().save(ticket);
    event.releaseOneSoldSeat();
    db.eventRepository().save(event);
    assertSettlementRejected(RuleViolationException.class, adminId, "E-CPAID");

    order.markPaidOrderRefunded();
    db.orderRepository().save(order);
    assertEquals(Money.ZERO, settle("E-CPAID").getGrossSales());
  }

  @Test
  public void finishedEventWithOrphanPaidOrderBlocksSettlement() {
    seedFinishedEventWithCheckedInTicket("E-ORPH");
    Order orphan =
        new Order(
            "O-ORPH", buyerId, "E-ORPH", OrderMode.BUY, Money.of("100.00"), NOW,
            NOW.plusMinutes(15));
    orphan.markPaid("TXN-ORPH", NOW);
    db.orderRepository().save(orphan);
    assertSettlementRejected(RuleViolationException.class, adminId, "E-ORPH");

    orphan.markPaidOrderRefunded();
    db.orderRepository().save(orphan);
    assertEquals(Money.of("100.00"), settle("E-ORPH").getGrossSales());
  }

  @Test
  public void soldCountMismatchAloneBlocksFinishedSettlement() {
    Event event = createPublishedEvent("E-MIS", 2);
    event.reserveOneSeat();
    event.confirmReservedSeatSold();
    event.transitStatus(EventStatus.FINISHED);
    db.eventRepository().save(event);
    assertSettlementRejected(RuleViolationException.class, adminId, "E-MIS");
  }

  @Test
  public void postponedThenCanceledEventStacksPenaltiesAndPersistsNegativeIncome_corner8() {
    Event event = createPublishedEvent("E-PC", 10);
    event.postponeTo(NOW.plusDays(20), NOW);
    event.transitStatus(EventStatus.CANCELED);
    db.eventRepository().save(event);

    EventSettlement result = settle("E-PC");
    assertEquals(Money.of("50.00").add(Money.of("150.00")), result.getPenaltyAmount());
    assertEquals(Money.of("-200.00"), result.getNetIncome());
    assertEquals(
        Money.of("-200.00"),
        db.userRepository().findOrganizerById(orgId).orElseThrow().getTotalSettledIncome());
  }

  private EventSettlement settle(String eventId) {
    return settlement.settleEventFunds(adminId, eventId, NOW.plusDays(30));
  }

  private void assertSettlementRejected(
      Class<? extends RuntimeException> expected, String callerId, String eventId) {
    Money incomeBefore =
        db.userRepository().findOrganizerById(orgId).orElseThrow().getTotalSettledIncome();
    int logsBefore = auditCount();
    assertThrows(
        expected, () -> settlement.settleEventFunds(callerId, eventId, NOW.plusDays(30)));
    assertTrue(db.settlementRepository().findSettlementByEventId(eventId).isEmpty());
    assertEquals(
        incomeBefore,
        db.userRepository().findOrganizerById(orgId).orElseThrow().getTotalSettledIncome());
    assertEquals(logsBefore, auditCount());
  }

  private int auditCount() {
    return db.auditLogRepository().query(AuditLogFilter.all()).size();
  }

  private Event seedFinishedEventWithCheckedInTicket(String eventId) {
    Event event = createPublishedEvent(eventId, 2);
    event.reserveOneSeat();
    event.confirmReservedSeatSold();
    db.eventRepository().save(event);
    seedPaidOrderAndTicket("O-" + eventId, "T-" + eventId, eventId, TicketStatus.CHECKED_IN);
    event.transitStatus(EventStatus.FINISHED);
    db.eventRepository().save(event);
    return event;
  }

  private Event createPublishedEvent(String eventId, int capacity) {
    Event event = new Event(eventId, orgId, "Show " + eventId);
    event.applyDraft(
        EventDraftCommand.standard(
            "Show " + eventId,
            NOW.plusDays(10),
            NOW.minusHours(2),
            Money.of("100.00"),
            capacity,
            new EventDetail("Live", List.of("a.png"), "", "Consent", "Zone A")));
    event.submitForReview(PlatformRule.defaultRule(NOW));
    event.transitStatus(EventStatus.PUBLISHED);
    return event;
  }

  private Order seedPaidOrderAndTicket(
      String orderId, String ticketId, String eventId, TicketStatus targetStatus) {
    Order order =
        new Order(
            orderId, buyerId, eventId, OrderMode.BUY, Money.of("100.00"), NOW,
            NOW.plusMinutes(15));
    order.markPaid("TXN-" + orderId, NOW);
    db.orderRepository().save(order);
    Ticket ticket =
        Ticket.issueForPaidOrder(ticketId, order, "SEAT-" + ticketId, "QR-" + ticketId, NOW);
    if (targetStatus != TicketStatus.UNUSED) {
      ticket.transitState(targetStatus);
    }
    db.ticketRepository().save(ticket);
    return order;
  }
}
