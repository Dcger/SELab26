package com.courseproj.ticketing.infra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSnapshot;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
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
import org.junit.Test;

/**
 * Targeted deterministic regression suite covering Round 2 M2 audit findings (#1-#5, R2-S1, and
 * remaining mutation-guard branches).
 */
public class RepositoryRoundTwoAuditRegressionTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 12, 0);
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

  @Test
  public void pendingReviewFreezesContractFieldsAcrossInPlaceAndApprovalTransitions() {
    TicketDatabase db = new InMemoryTicketDatabase(CLOCK);
    seedOrganizerAndParticipant(db);

    Event submitted = new Event("E-REV", "U-ORG-1", "ReviewShow");
    submitted.applyDraft(
        EventDraftCommand.standard(
            "ReviewShow", NOW.plusDays(5), NOW, Money.of("100.00"), 50, sampleDetail()));
    submitted.submitForReview(PlatformRule.defaultRule(NOW));
    db.eventRepository().save(submitted);

    Event priceTamperInReview =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-REV")
                .organizerId("U-ORG-1")
                .title("ReviewShow")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW)
                .price(Money.of("999.00"))
                .maxCapacity(50)
                .status(EventStatus.PENDING_REVIEW)
                .detail(sampleDetail())
                .build());
    assertThrows(
        RuleViolationException.class, () -> db.eventRepository().save(priceTamperInReview));
    assertEquals(
        Money.of("100.00"), db.eventRepository().findById("E-REV").orElseThrow().getPrice());

    Event rateTamperInReview =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-REV")
                .organizerId("U-ORG-1")
                .title("ReviewShow")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW)
                .price(Money.of("100.00"))
                .maxCapacity(50)
                .status(EventStatus.PENDING_REVIEW)
                .rateSnapshots(BigDecimal.ZERO, new BigDecimal("0.050"), new BigDecimal("0.150"))
                .detail(sampleDetail())
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(rateTamperInReview));
    assertEquals(
        new BigDecimal("0.085"),
        db.eventRepository().findById("E-REV").orElseThrow().getCommissionRateSnapshot());

    Event capacityInflatedApproval =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-REV")
                .organizerId("U-ORG-1")
                .title("ReviewShow")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW)
                .price(Money.of("100.00"))
                .maxCapacity(60)
                .status(EventStatus.PUBLISHED)
                .detail(sampleDetail())
                .build());
    assertThrows(
        RuleViolationException.class, () -> db.eventRepository().save(capacityInflatedApproval));
    Event stillPending = db.eventRepository().findById("E-REV").orElseThrow();
    assertEquals(EventStatus.PENDING_REVIEW, stillPending.getStatus());
    assertEquals(50, stillPending.getMaxCapacity());
  }

  @Test
  public void publishedToCanceledCannotEvadePenaltyAndTerminalEventsStayFrozen() {
    TicketDatabase db = new InMemoryTicketDatabase(CLOCK);
    seedOrganizerAndParticipant(db);

    Event pub = buildRealNamePublishedEvent("E-PUB-C");
    pub.reserveOneSeat();
    pub.confirmReservedSeatSold();
    db.eventRepository().save(pub);

    Event launderedCancel =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-PUB-C")
                .organizerId("U-ORG-1")
                .title("RealNameShow")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW.minusHours(1))
                .price(Money.of("100.00"))
                .maxCapacity(10)
                .canceledSoldCount(0)
                .canceledFromPublished(false)
                .accruedPenalty(Money.ZERO)
                .requireRealName(true)
                .thirdPartyAuthApi("https://auth.org.example/verify")
                .status(EventStatus.CANCELED)
                .detail(sampleDetail())
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(launderedCancel));
    Event intactPub = db.eventRepository().findById("E-PUB-C").orElseThrow();
    assertEquals(EventStatus.PUBLISHED, intactPub.getStatus());
    assertFalse(intactPub.isCanceledFromPublished());

    verifyPublishedInPlaceGuards(db);
    verifyCanceledAndFinishedTerminalGuards(db);
  }

  @Test
  public void syntheticEscrowTxnCollisionWaitlistForgedCredentialsAndRemainingBranchGuards() {
    MockEscrowPaymentGateway gateway = new MockEscrowPaymentGateway();
    LocalDateTime expires = NOW.plusMinutes(15);
    gateway.createEscrowPayment("O-1", Money.of("100.00"), expires);
    assertTrue(gateway.captureEscrowPayment("O-1", "SETTLED-O-2"));
    gateway.createEscrowPayment("O-2", Money.of("60.00"), expires);
    assertTrue(gateway.closePayment("O-2"));
    assertTrue(gateway.refund("O-2", Money.of("60.00")));
    String txn1 = gateway.findSession("O-1").orElseThrow().getTransactionId();
    String txn2 = gateway.findSession("O-2").orElseThrow().getTransactionId();
    assertNotEquals(txn1, txn2);

    TicketDatabase db = new InMemoryTicketDatabase(CLOCK);
    seedOrganizerAndParticipant(db);
    Event pub = buildRealNamePublishedEvent("E-GUARD");
    db.eventRepository().save(pub);

    Participant alteredRegTime =
        new Participant("U-BUY-1", "alice", "hash", "13800000000", true, NOW.plusHours(3));
    assertThrows(RuleViolationException.class, () -> db.userRepository().save(alteredRegTime));
    assertEquals(
        NOW.minusDays(1),
        ((Participant) db.userRepository().findById("U-BUY-1").orElseThrow()).getRegisteredAt());

    Order closedBuy =
        new Order(
            "O-CLOSED-BUY",
            "U-BUY-1",
            "E-GUARD",
            OrderMode.BUY,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    closedBuy.markClosed();
    db.orderRepository().save(closedBuy);

    Order revivedPaid =
        Order.rehydrate(
            Order.PersistedState.builder()
                .orderId("O-CLOSED-BUY")
                .userId("U-BUY-1")
                .eventId("E-GUARD")
                .mode(OrderMode.BUY)
                .amount(Money.of("100.00"))
                .status(OrderStatus.PAID)
                .createdAt(NOW)
                .expiresAt(NOW.plusMinutes(15))
                .transactionId("TXN-REVIVE")
                .build());
    assertThrows(
        InvalidStateTransitionException.class, () -> db.orderRepository().save(revivedPaid));
    assertEquals(
        OrderStatus.CLOSED,
        db.orderRepository().findById("O-CLOSED-BUY").orElseThrow().getStatus());

    Ticket ticketOnClosedOrder =
        Ticket.rehydrate(
            Ticket.PersistedState.builder()
                .ticketId("T-ON-CLOSED")
                .orderId("O-CLOSED-BUY")
                .eventId("E-GUARD")
                .userId("U-BUY-1")
                .seatNumber("A-01")
                .qrCode("QR-CLOSED")
                .purchaseTime(NOW)
                .paidAmount(Money.of("100.00"))
                .status(TicketStatus.UNUSED)
                .build());
    assertThrows(
        RuleViolationException.class, () -> db.ticketRepository().save(ticketOnClosedOrder));

    verifyWaitlistForgedRefundCredentialsAndTimestampOrder(db);
  }

  private static void verifyPublishedInPlaceGuards(TicketDatabase db) {
    Event silentDelay =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-PUB-C")
                .organizerId("U-ORG-1")
                .title("RealNameShow")
                .eventTime(NOW.plusDays(20))
                .saleStartTime(NOW.minusHours(1))
                .price(Money.of("100.00"))
                .maxCapacity(10)
                .soldCount(1)
                .eventDelayCount(0)
                .accruedPenalty(Money.ZERO)
                .requireRealName(true)
                .thirdPartyAuthApi("https://auth.org.example/verify")
                .status(EventStatus.PUBLISHED)
                .detail(sampleDetail())
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(silentDelay));
    assertEquals(
        NOW.plusDays(5), db.eventRepository().findById("E-PUB-C").orElseThrow().getEventTime());

    Event realNameDisabled =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-PUB-C")
                .organizerId("U-ORG-1")
                .title("RealNameShow")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW.minusHours(1))
                .price(Money.of("100.00"))
                .maxCapacity(10)
                .soldCount(1)
                .requireRealName(false)
                .thirdPartyAuthApi("")
                .status(EventStatus.PUBLISHED)
                .detail(sampleDetail())
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(realNameDisabled));

    Event shrunkCap =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-PUB-C")
                .organizerId("U-ORG-1")
                .title("RealNameShow")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW.minusHours(1))
                .price(Money.of("100.00"))
                .maxCapacity(5)
                .soldCount(1)
                .requireRealName(true)
                .thirdPartyAuthApi("https://auth.org.example/verify")
                .status(EventStatus.PUBLISHED)
                .detail(sampleDetail())
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(shrunkCap));
    assertEquals(10, db.eventRepository().findById("E-PUB-C").orElseThrow().getMaxCapacity());
  }

  private static void verifyCanceledAndFinishedTerminalGuards(TicketDatabase db) {
    Event legalCancel = db.eventRepository().findById("E-PUB-C").orElseThrow();
    legalCancel.transitStatus(EventStatus.CANCELED);
    legalCancel.releaseOneSoldSeat();
    db.eventRepository().save(legalCancel);
    assertEquals(1, db.eventRepository().findById("E-PUB-C").orElseThrow().getCanceledSoldCount());

    Event zeroedCanceledSold =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-PUB-C")
                .organizerId("U-ORG-1")
                .title("RealNameShow")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW.minusHours(1))
                .price(Money.of("100.00"))
                .maxCapacity(10)
                .canceledSoldCount(0)
                .canceledFromPublished(true)
                .accruedPenalty(Money.of("150.00"))
                .requireRealName(true)
                .thirdPartyAuthApi("https://auth.org.example/verify")
                .status(EventStatus.CANCELED)
                .detail(sampleDetail())
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(zeroedCanceledSold));
    assertEquals(1, db.eventRepository().findById("E-PUB-C").orElseThrow().getCanceledSoldCount());

    Event fin = buildRealNamePublishedEvent("E-FIN-IMM");
    db.eventRepository().save(fin);
    fin.transitStatus(EventStatus.FINISHED);
    db.eventRepository().save(fin);

    Event revivedFin = buildRealNamePublishedEvent("E-FIN-IMM");
    assertThrows(
        InvalidStateTransitionException.class, () -> db.eventRepository().save(revivedFin));

    Event expandedFin =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-FIN-IMM")
                .organizerId("U-ORG-1")
                .title("RealNameShow")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW.minusHours(1))
                .price(Money.of("100.00"))
                .maxCapacity(200)
                .requireRealName(true)
                .thirdPartyAuthApi("https://auth.org.example/verify")
                .status(EventStatus.FINISHED)
                .detail(sampleDetail())
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(expandedFin));
    assertEquals(10, db.eventRepository().findById("E-FIN-IMM").orElseThrow().getMaxCapacity());
  }

  private static void verifyWaitlistForgedRefundCredentialsAndTimestampOrder(TicketDatabase db) {
    Order paidWl =
        new Order(
            "O-WL-1",
            "U-BUY-1",
            "E-GUARD",
            OrderMode.WAITLIST,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    paidWl.markPaid("TXN-WL-1", NOW);
    db.orderRepository().save(paidWl);

    Ticket wlTicket =
        Ticket.createWaitlisting(
            "T-WL-1", "O-WL-1", "E-GUARD", "U-BUY-1", Money.of("100.00"), NOW);
    db.ticketRepository().save(wlTicket);

    Ticket forgedRefundTicket =
        Ticket.rehydrate(
            Ticket.PersistedState.builder()
                .ticketId("T-WL-1")
                .orderId("O-WL-1")
                .eventId("E-GUARD")
                .userId("U-BUY-1")
                .seatNumber("FAKE-SEAT")
                .qrCode("FAKE-QR")
                .purchaseTime(NOW)
                .paidAmount(Money.of("100.00"))
                .status(TicketStatus.REFUNDED)
                .build());
    assertThrows(
        RuleViolationException.class, () -> db.ticketRepository().save(forgedRefundTicket));
    Ticket preservedWl = db.ticketRepository().findById("T-WL-1").orElseThrow();
    assertEquals(TicketStatus.WAITLISTING, preservedWl.getStatus());
    assertNull(preservedWl.getSeatNumber());
    assertNull(preservedWl.getQrCode());

    AuditLog wholeMinute =
        new AuditLog(
            "L-WHOLE",
            "U-ORG-1",
            UserRole.ORGANIZER,
            AuditAction.EVENT_CREATE,
            "E-GUARD",
            NOW,
            "A");
    AuditLog plus50ms =
        new AuditLog(
            "L-50MS",
            "U-ORG-1",
            UserRole.ORGANIZER,
            AuditAction.EVENT_PUBLISH,
            "E-GUARD",
            NOW.plusNanos(50_000_000L),
            "B");
    AuditLog plus100ms =
        new AuditLog(
            "L-100MS",
            "U-ORG-1",
            UserRole.ORGANIZER,
            AuditAction.EVENT_DELAY,
            "E-GUARD",
            NOW.plusNanos(100_000_000L),
            "C");
    db.auditLogRepository().append(plus50ms);
    db.auditLogRepository().append(wholeMinute);
    db.auditLogRepository().append(plus100ms);
    assertEquals(List.of(plus100ms, plus50ms, wholeMinute), db.auditLogRepository().query(null));
  }

  private static void seedOrganizerAndParticipant(TicketDatabase db) {
    db.userRepository()
        .save(new Organizer("U-ORG-1", "org1", "hash", "13900000000", true, 0, Money.ZERO));
    db.userRepository()
        .save(new Participant("U-BUY-1", "alice", "hash", "13800000000", true, NOW.minusDays(1)));
  }

  private static Event buildRealNamePublishedEvent(String eventId) {
    Event event = new Event(eventId, "U-ORG-1", "RealNameShow");
    event.applyDraft(
        EventDraftCommand.withRealName(
            "RealNameShow",
            NOW.plusDays(5),
            NOW.minusHours(1),
            Money.of("100.00"),
            10,
            "https://auth.org.example/verify",
            sampleDetail()));
    event.submitForReview(PlatformRule.defaultRule(NOW));
    event.transitStatus(EventStatus.PUBLISHED);
    return event;
  }

  private static EventDetail sampleDetail() {
    return new EventDetail("Desc", List.of("img.png"), "", "Consent", "Zone A");
  }
}
