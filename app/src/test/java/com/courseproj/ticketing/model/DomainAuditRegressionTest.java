package com.courseproj.ticketing.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.OrganizerStatsDto;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/**
 * Targeted regression suite covering Round 1 findings in {@code docs/audits/M1.md}.
 */
public class DomainAuditRegressionTest {
  private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 1, 10, 0);

  @Test
  public void platformRuleMalformedTrailingDuplicateAndOrderIndependentEquality() {
    List<String> invalidSpecs =
        List.of(
            ",",
            "48:0.20,",
            ",48:0.20",
            "48:0.20:",
            ":0.20",
            "168:0.20,48:0.10",
            "168:0.10,48:0.10",
            "72:0.10",
            "24:0.30,48:0.20",
            "48:notANumber");
    for (String badSpec : invalidSpecs) {
      assertThrows(
          "Expected ValidationException for spec: " + badSpec,
          ValidationException.class,
          () ->
              new PlatformRule(
                  "R-BAD",
                  new BigDecimal("0.085"),
                  new BigDecimal("0.05"),
                  new BigDecimal("0.15"),
                  badSpec,
                  BASE_TIME));
    }

    ValidationException dupEx =
        assertThrows(
            ValidationException.class,
            () ->
                new PlatformRule(
                    "R-DUP",
                    new BigDecimal("0.085"),
                    new BigDecimal("0.05"),
                    new BigDecimal("0.15"),
                    "168:0.05,168:0.10,48:0.20",
                    BASE_TIME));
    assertTrue(dupEx.getMessage().contains("Duplicate minHours"));

    assertThrows(
        ValidationException.class,
        () ->
            new PlatformRule(
                "R-DELAY100",
                new BigDecimal("0.085"),
                BigDecimal.ONE,
                BigDecimal.ONE,
                DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                BASE_TIME));

    PlatformRule r1 =
        new PlatformRule(
            "R-EQ",
            new BigDecimal("0.085"),
            new BigDecimal("0.05"),
            new BigDecimal("0.15"),
            "  48:0.20, 168:0.05\u3000 ",
            BASE_TIME);
    PlatformRule r2 =
        new PlatformRule(
            "R-EQ",
            new BigDecimal("0.0850"),
            new BigDecimal("0.050"),
            new BigDecimal("0.150"),
            "168:0.050,48:0.200",
            BASE_TIME);
    assertEquals(r1, r2);
    assertEquals(r1.hashCode(), r2.hashCode());
    assertEquals("168:0.05,48:0.20", r1.getTieredRefundRatesSpec());
  }

  @Test
  public void eventSnapshotImmutabilityOverflowRehydrateAndStockStatusGuards() {
    Event event = new Event("E-1", "U-ORG-1", "Concert");
    event.applyDraft(
        EventDraftCommand.standard(
            "Concert",
            BASE_TIME.plusDays(5),
            BASE_TIME,
            Money.of("100.00"),
            10,
            sampleDetail()));

    assertThrows(InvalidStateTransitionException.class, event::reserveOneSeat);
    assertThrows(InvalidStateTransitionException.class, event::confirmReservedSeatSold);
    assertThrows(InvalidStateTransitionException.class, event::allocateOneSeatForWaitlist);
    assertEquals(0, event.getReservedCount());
    assertEquals(0, event.getSoldCount());

    assertThrows(
        ValidationException.class,
        () ->
            event.lockRateSnapshots(
                new BigDecimal("0.08"), new BigDecimal("0.15"), new BigDecimal("0.10")));
    assertEquals(DomainConstants.DEFAULT_COMMISSION_RATE, event.getCommissionRateSnapshot());

    PlatformRule initialRule =
        new PlatformRule(
            "R-INIT",
            new BigDecimal("0.08"),
            new BigDecimal("0.05"),
            new BigDecimal("0.15"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            BASE_TIME);
    event.submitForReview(initialRule);
    assertThrows(
        InvalidStateTransitionException.class,
        () ->
            event.lockRateSnapshots(
                new BigDecimal("0.12"), new BigDecimal("0.08"), new BigDecimal("0.20")));
    assertEquals(new BigDecimal("0.08"), event.getCommissionRateSnapshot());

    event.transitStatus(EventStatus.PUBLISHED);
    assertThrows(
        InvalidStateTransitionException.class,
        () ->
            event.lockRateSnapshots(
                new BigDecimal("0.12"), new BigDecimal("0.08"), new BigDecimal("0.20")));
    assertEquals(new BigDecimal("0.08"), event.getCommissionRateSnapshot());

    assertThrows(
        ValidationException.class,
        () ->
            Event.rehydrate(
                EventSnapshot.builder()
                    .eventId("E-OVF")
                    .organizerId("U-ORG-1")
                    .title("Overflow")
                    .eventTime(BASE_TIME.plusDays(5))
                    .saleStartTime(BASE_TIME)
                    .price(Money.of("100.00"))
                    .maxCapacity(10)
                    .soldCount(Integer.MAX_VALUE)
                    .reservedCount(Integer.MAX_VALUE)
                    .status(EventStatus.PUBLISHED)
                    .detail(sampleDetail())
                    .build()));
    assertEquals(10, event.availableStock());
  }

  @Test
  public void eventScheduleEqualBoundaryHttpsEndpointAndCumulativePenalty() {
    assertThrows(
        ValidationException.class,
        () ->
            EventDraftCommand.standard(
                "ZeroWindow",
                BASE_TIME,
                BASE_TIME,
                Money.of("100.00"),
                10,
                sampleDetail()));
    assertThrows(
        ValidationException.class,
        () ->
            EventDraftCommand.withRealName(
                "InsecureAuth",
                BASE_TIME.plusDays(2),
                BASE_TIME,
                Money.of("100.00"),
                10,
                "http://auth.invalid/verify",
                sampleDetail()));
    assertThrows(
        ValidationException.class,
        () ->
            EventDraftCommand.withRealName(
                "NoHost",
                BASE_TIME.plusDays(2),
                BASE_TIME,
                Money.of("100.00"),
                10,
                "https://",
                sampleDetail()));

    EventDraftCommand validRealName =
        EventDraftCommand.withRealName(
            "SecureShow",
            BASE_TIME.plusDays(3),
            BASE_TIME,
            Money.of("99.90"),
            10,
            "https://auth.organizer.example/v1/verify",
            sampleDetail());
    Event event = new Event("E-PENALTY", "U-ORG-1", "SecureShow");
    event.applyDraft(validRealName);
    event.submitForReview(PlatformRule.defaultRule(BASE_TIME));
    event.transitStatus(EventStatus.PUBLISHED);

    event.reserveOneSeat();
    event.confirmReservedSeatSold();
    event.postponeTo(BASE_TIME.plusDays(10), BASE_TIME);
    assertEquals(1, event.getEventDelayCount());
    assertEquals(Money.of("49.95"), event.calculateTriggeredPenalty());

    event.transitStatus(EventStatus.CANCELED);
    assertEquals(1, event.getCanceledSoldCount());
    assertTrue(event.isCanceledFromPublished());
    event.releaseOneSoldSeat();
    assertEquals(0, event.getSoldCount());
    assertEquals(Money.of("199.80"), event.calculateTriggeredPenalty());
  }

  @Test
  public void orderPaymentWindowRefundTransactionAndRehydrateGuards() {
    LocalDateTime expiresAt = BASE_TIME.plusMinutes(15);
    assertThrows(
        ValidationException.class,
        () ->
            new Order(
                "O-EQ", "U-1", "E-1", OrderMode.BUY, Money.of("100.00"), BASE_TIME, BASE_TIME));

    Order order =
        new Order("O-1", "U-1", "E-1", OrderMode.BUY, Money.of("100.00"), BASE_TIME, expiresAt);
    assertFalse(order.canConfirmPayment(BASE_TIME.minusMinutes(1)));
    assertThrows(
        ValidationException.class,
        () -> order.markPaid("TXN-EARLY", BASE_TIME.minusMinutes(1)));
    assertEquals(OrderStatus.PENDING, order.getStatus());
    assertNull(order.getTransactionId());

    InvalidStateTransitionException expiredEx =
        assertThrows(
            InvalidStateTransitionException.class, () -> order.markPaid("TXN-EXP", expiresAt));
    assertTrue(expiredEx.getMessage().contains("expired"));
    assertEquals(OrderStatus.PENDING, order.getStatus());

    order.markClosed();
    assertThrows(InvalidStateTransitionException.class, () -> order.markRefunded(null));
    assertThrows(InvalidStateTransitionException.class, () -> order.markRefunded("\u3000 "));
    assertEquals(OrderStatus.CLOSED, order.getStatus());
    assertNull(order.getTransactionId());
    order.markRefunded("TXN-LATE-CALLBACK");
    assertEquals(OrderStatus.REFUNDED, order.getStatus());
    assertEquals("TXN-LATE-CALLBACK", order.getTransactionId());

    Order paidOrder =
        new Order("O-2", "U-1", "E-1", OrderMode.BUY, Money.of("100.00"), BASE_TIME, expiresAt);
    paidOrder.markPaid("TXN-ORIG", BASE_TIME);
    assertThrows(ValidationException.class, () -> paidOrder.markRefunded("TXN-OVERWRITE"));
    assertEquals(OrderStatus.PAID, paidOrder.getStatus());
    assertEquals("TXN-ORIG", paidOrder.getTransactionId());
    paidOrder.markPaidOrderRefunded();
    assertEquals("TXN-ORIG", paidOrder.getTransactionId());
    assertEquals(OrderStatus.REFUNDED, paidOrder.getStatus());
  }

  @Test
  public void ticketAtomicWaitlistFulfillmentAndRehydrateInvariants() {
    Ticket waitTicket =
        Ticket.createWaitlisting("T-ATOM", "O-1", "E-1", "U-1", Money.of("100.00"), BASE_TIME);
    assertThrows(
        RuleViolationException.class, () -> waitTicket.transitState(TicketStatus.UNUSED));

    assertThrows(
        ValidationException.class, () -> waitTicket.fulfillFromWaitlist("A1", " \u3000 "));
    assertNull(waitTicket.getSeatNumber());
    assertNull(waitTicket.getQrCode());
    assertEquals(TicketStatus.WAITLISTING, waitTicket.getStatus());

    waitTicket.fulfillFromWaitlist("A1", "QR-VALID-1");
    assertEquals(TicketStatus.UNUSED, waitTicket.getStatus());
    assertEquals("A1", waitTicket.getSeatNumber());
    assertEquals("QR-VALID-1", waitTicket.getQrCode());

    assertThrows(
        InvalidStateTransitionException.class,
        () -> waitTicket.assignSeatAndQrCode("A2", "QR-VALID-2"));
    assertEquals("A1", waitTicket.getSeatNumber());
    assertEquals("QR-VALID-1", waitTicket.getQrCode());
    waitTicket.transitState(TicketStatus.CHECKED_IN);
    assertThrows(
        InvalidStateTransitionException.class,
        () -> waitTicket.assignSeatAndQrCode("A3", "QR-VALID-3"));
    assertEquals("A1", waitTicket.getSeatNumber());
    assertEquals("QR-VALID-1", waitTicket.getQrCode());

    Order paidOrder =
        new Order(
            "O-PAID",
            "U-9",
            "E-9",
            OrderMode.BUY,
            Money.of("50.00"),
            BASE_TIME,
            BASE_TIME.plusMinutes(10));
    paidOrder.markPaid("TXN-9", BASE_TIME);
    Ticket sameId = Ticket.issueForPaidOrder("T-ATOM", paidOrder, "B1", "QR-9", BASE_TIME);
    assertEquals(waitTicket, sameId);
    assertEquals(waitTicket.hashCode(), sameId.hashCode());
  }

  @Test
  public void unicodeWhitespaceAuditTargetAndCheckInValidGuards() {
    assertThrows(
        ValidationException.class, () -> DomainPreconditions.stripUnicodeWhitespace(null));
    assertThrows(
        ValidationException.class,
        () -> new Comment("C-1", "E-1", "U-1", "alice", "\u3000\u3000", BASE_TIME));
    assertThrows(
        ValidationException.class,
        () -> new EventDetail("Desc", List.of(), "", "\u3000", "Zone A").validateContent());
    Comment trimmedComment =
        new Comment("C-1", "E-1", "U-1", "alice", "\u3000 现场音效超赞！ \u3000", BASE_TIME);
    assertEquals("现场音效超赞！", trimmedComment.getContent());

    assertThrows(
        ValidationException.class,
        () ->
            new AuditLog(
                "L-NULL",
                "U-1",
                UserRole.INSPECTOR,
                AuditAction.TICKET_CHECK_IN,
                null,
                BASE_TIME,
                "OK"));
    assertThrows(
        ValidationException.class,
        () ->
            new AuditLog(
                "L-BLANK",
                "U-1",
                UserRole.ORGANIZER,
                AuditAction.EVENT_DELAY,
                "\u3000 ",
                BASE_TIME,
                "OK"));

    assertThrows(ValidationException.class, () -> CheckInResultDto.valid(null, "A-01"));
    assertThrows(ValidationException.class, () -> CheckInResultDto.valid("T-1", "\u3000"));
  }

  @Test
  public void settlementCommissionCapAndIsolatedOrganizerStatsGuards() {
    assertThrows(
        ValidationException.class,
        () ->
            new EventSettlement(
                "S-BAD",
                "E-1",
                "U-ORG-1",
                Money.of("100.00"),
                Money.of("500.00"),
                Money.ZERO,
                BASE_TIME));
    EventSettlement canceledSettlement =
        new EventSettlement(
            "S-CANCEL",
            "E-1",
            "U-ORG-1",
            Money.ZERO,
            Money.ZERO,
            Money.of("149.85"),
            BASE_TIME);
    assertEquals(Money.of("-149.85"), canceledSettlement.calculateNetIncome());
    assertThrows(
        ValidationException.class,
        () -> EventSettlement.verifyPersistedNet(canceledSettlement, Money.ZERO));

    assertThrows(
        ValidationException.class,
        () -> validStatsBuilder().activeParticipantCount(11).build());

    Map<LocalDate, Integer> nullKeyMap = new HashMap<>();
    nullKeyMap.put(null, 2);
    assertThrows(
        ValidationException.class, () -> validStatsBuilder().salesCountByDate(nullKeyMap).build());

    Map<LocalDate, Integer> nullValueMap = new HashMap<>();
    nullValueMap.put(LocalDate.of(2026, 12, 1), null);
    assertThrows(
        ValidationException.class,
        () -> validStatsBuilder().salesCountByDate(nullValueMap).build());

    assertThrows(
        ValidationException.class,
        () ->
            validStatsBuilder()
                .salesCountByDate(Map.of(LocalDate.of(2026, 12, 1), -5))
                .build());
    assertThrows(
        ValidationException.class,
        () -> validStatsBuilder().grossTicketRevenue(Money.of("-1.00")).build());

    WaitlistEntry w1 =
        new WaitlistEntry("W-1", "O-1", "U-1", "E-1", 1, WaitlistStatus.WAITING, BASE_TIME);
    WaitlistEntry w2 =
        new WaitlistEntry("W-1", "O-2", "U-2", "E-1", 2, WaitlistStatus.WAITING, BASE_TIME);
    assertEquals(w1, w2);
    assertEquals(w1.hashCode(), w2.hashCode());
    assertNotEquals(w1, new Object());
  }

  private static OrganizerStatsDto.Builder validStatsBuilder() {
    return OrganizerStatsDto.builder()
        .eventId("E-1")
        .maxCapacity(10)
        .activeParticipantCount(2)
        .remainingStatus(RemainingStatus.AMPLE)
        .salesCountByDate(Map.of(LocalDate.of(2026, 12, 1), 2))
        .grossTicketRevenue(Money.of("200.00"))
        .estimatedOrSettledNetIncome(Money.of("183.00"))
        .organizerDelayCount(0);
  }

  private static EventDetail sampleDetail() {
    return new EventDetail("Live Show", List.of("p1.jpg"), "", "Agree notice", "Row 1");
  }
}
