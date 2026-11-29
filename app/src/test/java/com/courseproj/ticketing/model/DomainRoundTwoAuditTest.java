package com.courseproj.ticketing.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.Test;

/**
 * Targeted regression suite covering Round 2 findings and re-review table in
 * {@code docs/audits/M1.md} (lines 147-224).
 */
public class DomainRoundTwoAuditTest {
  private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 1, 10, 0);

  @Test
  public void submitForReviewAtomicityAndResubmissionLocksLatestRule() {
    Event emptyDraft = new Event("E-EMPTY", "U-ORG-1", "EmptyDraft");
    PlatformRule raisedRule =
        new PlatformRule(
            "R-12",
            new BigDecimal("0.12"),
            new BigDecimal("0.08"),
            new BigDecimal("0.20"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            BASE_TIME);

    assertThrows(ValidationException.class, () -> emptyDraft.submitForReview(raisedRule));
    assertEquals(EventStatus.DRAFT, emptyDraft.getStatus());
    assertEquals(DomainConstants.DEFAULT_COMMISSION_RATE, emptyDraft.getCommissionRateSnapshot());

    Event resubmitted = new Event("E-RESUB", "U-ORG-1", "ResubmitShow");
    resubmitted.applyDraft(
        EventDraftCommand.standard(
            "ResubmitShow",
            BASE_TIME.plusDays(5),
            BASE_TIME,
            Money.of("100.00"),
            20,
            sampleDetail()));
    PlatformRule rule8Pct =
        new PlatformRule(
            "R-8",
            new BigDecimal("0.08"),
            new BigDecimal("0.05"),
            new BigDecimal("0.15"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            BASE_TIME);
    resubmitted.submitForReview(rule8Pct);
    resubmitted.transitStatus(EventStatus.REJECTED);

    assertThrows(
        RuleViolationException.class,
        () -> resubmitted.transitStatus(EventStatus.PENDING_REVIEW));
    resubmitted.submitForReview(raisedRule);
    resubmitted.transitStatus(EventStatus.PUBLISHED);
    assertEquals(new BigDecimal("0.12"), resubmitted.getCommissionRateSnapshot());
    assertEquals(new BigDecimal("0.08"), resubmitted.getDelayPenaltyRateSnapshot());
  }

  @Test
  public void unpublishedCancellationFreeExpansionAndTinyAmountPenaltyInvariants() {
    Event draft = new Event("E-UNPUB", "U-ORG-1", "WithdrawnDraft");
    draft.applyDraft(
        EventDraftCommand.standard(
            "WithdrawnDraft",
            BASE_TIME.plusDays(5),
            BASE_TIME,
            Money.of("100.00"),
            10,
            sampleDetail()));
    draft.transitStatus(EventStatus.CANCELED);
    assertFalse(draft.isCanceledFromPublished());
    assertEquals(Money.ZERO, draft.calculateTriggeredPenalty());

    Event expanded = new Event("E-EXP", "U-ORG-1", "ExpandedShow");
    expanded.applyDraft(
        EventDraftCommand.standard(
            "ExpandedShow",
            BASE_TIME.plusDays(5),
            BASE_TIME,
            Money.of("100.00"),
            10,
            sampleDetail()));
    expanded.submitForReview(PlatformRule.defaultRule(BASE_TIME));
    expanded.transitStatus(EventStatus.PUBLISHED);
    expanded.postponeTo(BASE_TIME.plusDays(8), BASE_TIME);
    assertEquals(Money.of("50.00"), expanded.calculateTriggeredPenalty());

    expanded.expandMaxCapacity(90);
    assertEquals(100, expanded.getMaxCapacity());
    assertEquals(Money.of("50.00"), expanded.calculateTriggeredPenalty());

    Event microEvent = new Event("E-MICRO", "U-ORG-1", "MicroShow");
    microEvent.applyDraft(
        EventDraftCommand.standard(
            "MicroShow",
            BASE_TIME.plusDays(5),
            BASE_TIME,
            Money.of("0.01"),
            1,
            sampleDetail()));
    microEvent.submitForReview(PlatformRule.defaultRule(BASE_TIME));
    microEvent.transitStatus(EventStatus.PUBLISHED);

    Money singleDelay = microEvent.computeSingleDelayPenalty();
    Money singleCancel = microEvent.computeSingleCancellationPenalty();
    assertEquals(Money.of("0.01"), singleDelay);
    assertEquals(Money.of("0.02"), singleCancel);
    assertTrue(singleCancel.compareTo(singleDelay) > 0);

    microEvent.postponeTo(BASE_TIME.plusDays(6), BASE_TIME);
    assertEquals(Money.of("0.01"), microEvent.calculateTriggeredPenalty());
    microEvent.transitStatus(EventStatus.CANCELED);
    assertEquals(Money.of("0.03"), microEvent.calculateTriggeredPenalty());
  }

  @Test
  public void finishedEventTimeoutReleaseAndCounterOverflowAtomicity() {
    Event event = new Event("E-FIN", "U-ORG-1", "LateOrderShow");
    event.applyDraft(
        EventDraftCommand.standard(
            "LateOrderShow",
            BASE_TIME.plusHours(1),
            BASE_TIME.minusHours(1),
            Money.of("100.00"),
            1,
            sampleDetail()));
    event.submitForReview(PlatformRule.defaultRule(BASE_TIME));
    event.transitStatus(EventStatus.PUBLISHED);

    Order pendingOrder =
        new Order(
            "O-LATE",
            "U-1",
            "E-FIN",
            OrderMode.BUY,
            Money.of("100.00"),
            BASE_TIME,
            BASE_TIME.plusHours(2));
    event.reserveOneSeat();
    assertEquals(1, event.getReservedCount());

    event.transitStatus(EventStatus.FINISHED);
    pendingOrder.markClosed();
    event.releaseOneReservedSeat();
    assertEquals(0, event.getReservedCount());
    assertThrows(RuleViolationException.class, event::releaseOneReservedSeat);

    LocalDateTime originalEventTime = BASE_TIME.plusDays(5);
    Event maxDelayEvent =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-MAXD")
                .organizerId("U-ORG-1")
                .title("MaxDelay")
                .eventTime(originalEventTime)
                .saleStartTime(BASE_TIME)
                .price(Money.of("100.00"))
                .maxCapacity(10)
                .status(EventStatus.PUBLISHED)
                .eventDelayCount(Integer.MAX_VALUE)
                .accruedPenalty(Money.of("50.00"))
                .detail(sampleDetail())
                .build());
    assertThrows(
        ValidationException.class,
        () -> maxDelayEvent.postponeTo(originalEventTime.plusDays(2), BASE_TIME));
    assertEquals(originalEventTime, maxDelayEvent.getEventTime());
    assertEquals(Integer.MAX_VALUE, maxDelayEvent.getEventDelayCount());
    assertThrows(
        ValidationException.class, () -> maxDelayEvent.expandMaxCapacity(Integer.MAX_VALUE));

    Organizer maxOrganizer =
        new Organizer(
            "U-ORG-MAX", "org", "hash", "13900000000", true, Integer.MAX_VALUE, Money.ZERO);
    assertThrows(ValidationException.class, maxOrganizer::recordDelay);
    assertEquals(Integer.MAX_VALUE, maxOrganizer.getDelayCount());
  }

  @Test
  public void eventSnapshotRoundTripAndCrossStatusDirtyStateGuards() {
    Event unconfiguredDraft = new Event("E-RAW", "U-ORG-1", "RawDraft");
    Event rehydratedDraft = Event.rehydrate(unconfiguredDraft.toSnapshot());
    assertEquals(EventStatus.DRAFT, rehydratedDraft.getStatus());
    assertEquals(0, rehydratedDraft.getMaxCapacity());

    unconfiguredDraft.transitStatus(EventStatus.CANCELED);
    Event rehydratedCanceledDraft = Event.rehydrate(unconfiguredDraft.toSnapshot());
    assertEquals(EventStatus.CANCELED, rehydratedCanceledDraft.getStatus());
    assertFalse(rehydratedCanceledDraft.isCanceledFromPublished());

    assertThrows(
        ValidationException.class,
        () ->
            EventSnapshot.builder()
                .eventId("E-NEG")
                .organizerId("U-ORG-1")
                .title("NegPrice")
                .price(Money.of("-1.00"))
                .status(EventStatus.DRAFT)
                .build());
    assertThrows(
        ValidationException.class,
        () ->
            EventSnapshot.builder()
                .eventId("E-DIRTY-DRAFT")
                .organizerId("U-ORG-1")
                .title("DirtyDraft")
                .eventTime(BASE_TIME.plusDays(5))
                .saleStartTime(BASE_TIME)
                .price(Money.of("100.00"))
                .maxCapacity(10)
                .soldCount(1)
                .status(EventStatus.DRAFT)
                .detail(sampleDetail())
                .build());
    assertThrows(
        ValidationException.class,
        () ->
            EventSnapshot.builder()
                .eventId("E-DIRTY-PUB")
                .organizerId("U-ORG-1")
                .title("DirtyPub")
                .eventTime(BASE_TIME.plusDays(5))
                .saleStartTime(BASE_TIME)
                .price(Money.of("100.00"))
                .maxCapacity(10)
                .canceledSoldCount(2)
                .status(EventStatus.PUBLISHED)
                .detail(sampleDetail())
                .build());
  }

  @Test
  public void orderRehydrateEnforcesTransactionInvariants() {
    LocalDateTime expires = BASE_TIME.plusMinutes(15);
    Order rehydratedPending =
        Order.rehydrate(
            Order.PersistedState.builder()
                .orderId("O-P")
                .userId("U-1")
                .eventId("E-1")
                .mode(OrderMode.BUY)
                .amount(Money.of("80.00"))
                .status(OrderStatus.PENDING)
                .createdAt(BASE_TIME)
                .expiresAt(expires)
                .build());
    assertNull(rehydratedPending.getTransactionId());

    Order rehydratedPaid =
        Order.rehydrate(
            Order.PersistedState.builder()
                .orderId("O-PAID")
                .userId("U-1")
                .eventId("E-1")
                .mode(OrderMode.BUY)
                .amount(Money.of("80.00"))
                .status(OrderStatus.PAID)
                .createdAt(BASE_TIME)
                .expiresAt(expires)
                .transactionId("TXN-100")
                .build());
    assertEquals("TXN-100", rehydratedPaid.getTransactionId());

    assertThrows(
        ValidationException.class,
        () ->
            Order.rehydrate(
                Order.PersistedState.builder()
                    .orderId("O-BAD1")
                    .userId("U-1")
                    .eventId("E-1")
                    .mode(OrderMode.BUY)
                    .amount(Money.of("80.00"))
                    .status(OrderStatus.PAID)
                    .createdAt(BASE_TIME)
                    .expiresAt(expires)
                    .build()));
    assertThrows(
        ValidationException.class,
        () ->
            Order.rehydrate(
                Order.PersistedState.builder()
                    .orderId("O-BAD2")
                    .userId("U-1")
                    .eventId("E-1")
                    .mode(OrderMode.BUY)
                    .amount(Money.of("80.00"))
                    .status(OrderStatus.PENDING)
                    .createdAt(BASE_TIME)
                    .expiresAt(expires)
                    .transactionId("TXN-UNEXPECTED")
                    .build()));
    assertThrows(
        InvalidStateTransitionException.class,
        () -> Ticket.issueForPaidOrder("T-UNPAID", rehydratedPending, "A1", "QR-1", BASE_TIME));
  }

  @Test
  public void ticketRehydrateEnforcesStatusSpecificCredentialInvariants() {
    assertThrows(
        ValidationException.class,
        () ->
            Ticket.rehydrate(
                Ticket.PersistedState.builder()
                    .ticketId("T-BAD-CHK")
                    .orderId("O-PAID")
                    .eventId("E-1")
                    .userId("U-1")
                    .purchaseTime(BASE_TIME)
                    .paidAmount(Money.of("80.00"))
                    .status(TicketStatus.CHECKED_IN)
                    .build()));
    assertThrows(
        ValidationException.class,
        () ->
            Ticket.rehydrate(
                Ticket.PersistedState.builder()
                    .ticketId("T-BAD-WREF")
                    .orderId("O-PAID")
                    .eventId("E-1")
                    .userId("U-1")
                    .seatNumber("A1")
                    .qrCode("QR-1")
                    .purchaseTime(BASE_TIME)
                    .paidAmount(Money.of("80.00"))
                    .status(TicketStatus.WAITLIST_REFUNDED)
                    .build()));
    assertThrows(
        ValidationException.class,
        () ->
            Ticket.rehydrate(
                Ticket.PersistedState.builder()
                    .ticketId("T-HALF")
                    .orderId("O-PAID")
                    .eventId("E-1")
                    .userId("U-1")
                    .seatNumber("A1")
                    .qrCode("")
                    .purchaseTime(BASE_TIME)
                    .paidAmount(Money.of("80.00"))
                    .status(TicketStatus.UNUSED)
                    .build()));

    Ticket waitlisting =
        Ticket.createWaitlisting("T-RT", "O-1", "E-1", "U-1", Money.of("80.00"), BASE_TIME);
    assertEquals(waitlisting, Ticket.rehydrate(waitlisting.toPersistedState()));
    waitlisting.fulfillFromWaitlist("A2", "QR-RT");
    Ticket rehydratedUnused = Ticket.rehydrate(waitlisting.toPersistedState());
    assertEquals(TicketStatus.UNUSED, rehydratedUnused.getStatus());
    assertEquals("A2", rehydratedUnused.getSeatNumber());
  }

  private static EventDetail sampleDetail() {
    return new EventDetail("Live Show", List.of("p1.jpg"), "", "Agree notice", "Row 1");
  }
}
