package com.courseproj.ticketing.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.OrganizerStatsDto;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

/**
 * Core unit tests for M1 domain entities, state machines, Money precision, platform rules, and
 * desensitized DTO contracts.
 */
public class DomainModelTest {
  private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 1, 10, 0);

  @Test
  public void moneyPrecisionHalfUpBoundariesAndValueSemantics_ac15() {
    assertEquals(Money.of("0.01"), new Money(new BigDecimal("0.005")));
    assertEquals(Money.of("0.00"), new Money(new BigDecimal("0.004")));
    assertEquals(Money.of("-0.01"), new Money(new BigDecimal("-0.005")));

    Money price = Money.of("99.90");
    Money commission = price.multiplyRate(new BigDecimal("0.085"));
    Money delayPenalty = price.multiplyRate(new BigDecimal("0.050"));
    Money cancelPenalty = price.multiplyRate(new BigDecimal("0.150"));

    assertEquals(Money.of("8.49"), commission);
    assertEquals(Money.of("5.00"), delayPenalty);
    assertEquals(Money.of("14.99"), cancelPenalty);
    assertEquals("86.41", price.subtract(commission).subtract(delayPenalty).toString());
    assertEquals(Money.of("99.9"), price);
    assertEquals(Money.of("99.9").hashCode(), price.hashCode());
    assertTrue(price.isPositive());
    assertFalse(price.isNegative());
    assertTrue(Money.ZERO.isZero());
    assertNotEquals(price, Money.ZERO);

    assertThrows(ValidationException.class, () -> new Money(null));
    assertThrows(ValidationException.class, () -> Money.of("\u3000  "));
    assertThrows(ValidationException.class, () -> Money.of("abc"));
  }

  @Test
  public void remainingStatusBoundaryAndExpansionRecalculation_ac13_corner1() {
    Event event = buildPublishedEvent(100);
    for (int i = 0; i < 69; i++) {
      event.reserveOneSeat();
      event.confirmReservedSeatSold();
    }
    assertEquals(31, event.availableStock());
    assertEquals(RemainingStatus.AMPLE, event.getRemainingStatus());

    event.reserveOneSeat();
    assertEquals(30, event.availableStock());
    assertEquals(RemainingStatus.TIGHT, event.getRemainingStatus());
    event.confirmReservedSeatSold();
    assertEquals(RemainingStatus.TIGHT, event.getRemainingStatus());

    for (int i = 0; i < 30; i++) {
      event.allocateOneSeatForWaitlist();
    }
    assertEquals(0, event.availableStock());
    assertEquals(RemainingStatus.SOLD_OUT, event.getRemainingStatus());

    event.expandMaxCapacity(100);
    assertEquals(200, event.getMaxCapacity());
    assertEquals(100, event.availableStock());
    assertEquals(RemainingStatus.AMPLE, event.getRemainingStatus());

    Event threeSeatEvent = buildPublishedEvent(3);
    threeSeatEvent.allocateOneSeatForWaitlist();
    threeSeatEvent.allocateOneSeatForWaitlist();
    assertEquals(RemainingStatus.AMPLE, threeSeatEvent.getRemainingStatus());
  }

  @Test
  public void participantEventViewStripsStockAndPreservesSnapshots_corner1_corner14() {
    Event draft = new Event("E-DRAFT", "U-ORG-1", "Draft");
    draft.applyDraft(
        EventDraftCommand.standard(
            "Draft",
            BASE_TIME.plusDays(3),
            BASE_TIME,
            Money.of("80.00"),
            50,
            sampleDetail()));
    assertThrows(
        InvalidStateTransitionException.class, () -> ParticipantEventView.fromEvent(draft));

    PlatformRule customRule =
        new PlatformRule(
            "R-CUSTOM",
            new BigDecimal("0.12"),
            new BigDecimal("0.08"),
            new BigDecimal("0.20"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            BASE_TIME);
    draft.submitForReview(customRule);
    assertThrows(
        InvalidStateTransitionException.class, () -> ParticipantEventView.fromEvent(draft));

    draft.transitStatus(EventStatus.PUBLISHED);
    draft.postponeTo(BASE_TIME.plusDays(10), BASE_TIME);
    ParticipantEventView view = ParticipantEventView.fromEvent(draft);
    assertTrue(view.isDelayed());
    assertEquals(new BigDecimal("0.12"), view.getDisplayedCommissionRate());
    assertEquals(new BigDecimal("0.20"), view.getDisplayedCancelPenaltyRate());

    for (Field field : ParticipantEventView.class.getDeclaredFields()) {
      String lower = field.getName().toLowerCase();
      assertFalse(lower.contains("capacity"));
      assertFalse(lower.contains("sold"));
      assertFalse(lower.contains("reserved"));
      assertFalse(lower.contains("stock"));
    }
    for (Method method : ParticipantEventView.class.getDeclaredMethods()) {
      String lower = method.getName().toLowerCase();
      assertFalse(lower.contains("capacity"));
      assertFalse(lower.contains("soldcount"));
      assertFalse(lower.contains("availablestock"));
    }
  }

  @Test
  public void platformRuleValidationAndTieredHourBoundaries_ac14_ac18_corner2_corner8() {
    PlatformRule rule = PlatformRule.defaultRule(BASE_TIME);
    assertTrue(rule.validateRule());
    Money paid = Money.of("100.00");

    assertEquals(Money.of("5.00"), rule.calculateRefundFee(paid, 168L, false));
    assertEquals(Money.of("10.00"), rule.calculateRefundFee(paid, 167L, false));
    assertEquals(Money.of("10.00"), rule.calculateRefundFee(paid, 72L, false));
    assertEquals(Money.of("20.00"), rule.calculateRefundFee(paid, 71L, false));
    assertEquals(Money.of("20.00"), rule.calculateRefundFee(paid, 48L, false));
    assertThrows(RuleViolationException.class, () -> rule.calculateRefundFee(paid, 47L, false));
    assertEquals(Money.ZERO, rule.calculateRefundFee(paid, 24L, true));
  }

  @Test
  public void ticketStateMachineExhaustiveMatrixAndCommentEligibility_req006_corner16() {
    Map<TicketStatus, Set<TicketStatus>> legalTargets =
        Map.of(
            TicketStatus.WAITLISTING,
                EnumSet.of(
                    TicketStatus.UNUSED, TicketStatus.WAITLIST_REFUNDED, TicketStatus.REFUNDED),
            TicketStatus.UNUSED,
                EnumSet.of(
                    TicketStatus.CHECKED_IN, TicketStatus.REFUNDED, TicketStatus.EXPIRED),
            TicketStatus.CHECKED_IN, EnumSet.noneOf(TicketStatus.class),
            TicketStatus.REFUNDED, EnumSet.noneOf(TicketStatus.class),
            TicketStatus.WAITLIST_REFUNDED, EnumSet.noneOf(TicketStatus.class),
            TicketStatus.EXPIRED, EnumSet.noneOf(TicketStatus.class));

    for (TicketStatus from : TicketStatus.values()) {
      for (TicketStatus to : TicketStatus.values()) {
        Ticket ticket = buildTicketInStatus(from);
        boolean expectedLegal = legalTargets.get(from).contains(to);
        assertEquals(expectedLegal, ticket.canTransitTo(to));
        if (expectedLegal) {
          if (from == TicketStatus.WAITLISTING && to == TicketStatus.UNUSED) {
            assertThrows(RuleViolationException.class, () -> ticket.transitState(to));
            assertEquals(from, ticket.getStatus());
            ticket.assignSeatAndQrCode("A-01", "QR-WAIT-1");
            Ticket roundTrip = Ticket.rehydrate(ticket.toPersistedState());
            assertEquals(TicketStatus.UNUSED, roundTrip.getStatus());
            assertEquals("A-01", roundTrip.getSeatNumber());
            assertEquals("QR-WAIT-1", roundTrip.getQrCode());
          } else {
            ticket.transitState(to);
          }
          assertEquals(to, ticket.getStatus());
        } else {
          assertThrows(InvalidStateTransitionException.class, () -> ticket.transitState(to));
          assertEquals(from, ticket.getStatus());
        }
      }
    }

    assertFalse(buildTicketInStatus(TicketStatus.WAITLISTING).isValidPurchaseForComment());
    assertFalse(buildTicketInStatus(TicketStatus.REFUNDED).isValidPurchaseForComment());
    assertFalse(buildTicketInStatus(TicketStatus.WAITLIST_REFUNDED).isValidPurchaseForComment());
    assertTrue(buildTicketInStatus(TicketStatus.UNUSED).isValidPurchaseForComment());
    assertTrue(buildTicketInStatus(TicketStatus.CHECKED_IN).isValidPurchaseForComment());
    assertTrue(buildTicketInStatus(TicketStatus.EXPIRED).isValidPurchaseForComment());
  }

  @Test
  public void eventStatusExhaustiveMatrixAndSaleWindow_req005_req021_corner9() {
    Map<EventStatus, Set<EventStatus>> legalTargets =
        Map.of(
            EventStatus.DRAFT, EnumSet.of(EventStatus.PENDING_REVIEW, EventStatus.CANCELED),
            EventStatus.PENDING_REVIEW,
                EnumSet.of(EventStatus.PUBLISHED, EventStatus.REJECTED, EventStatus.CANCELED),
            EventStatus.REJECTED,
                EnumSet.of(EventStatus.DRAFT, EventStatus.PENDING_REVIEW, EventStatus.CANCELED),
            EventStatus.PUBLISHED, EnumSet.of(EventStatus.CANCELED, EventStatus.FINISHED),
            EventStatus.CANCELED, EnumSet.noneOf(EventStatus.class),
            EventStatus.FINISHED, EnumSet.noneOf(EventStatus.class));

    PlatformRule activeRule = PlatformRule.defaultRule(BASE_TIME);
    for (EventStatus from : EventStatus.values()) {
      for (EventStatus to : EventStatus.values()) {
        Event event = buildConfiguredEventInStatus(from);
        boolean expectedLegal = legalTargets.get(from).contains(to);
        assertEquals(expectedLegal, event.canTransitTo(to));
        if (expectedLegal) {
          if (to == EventStatus.PENDING_REVIEW) {
            assertThrows(RuleViolationException.class, () -> event.transitStatus(to));
            assertEquals(from, event.getStatus());
            event.submitForReview(activeRule);
          } else {
            event.transitStatus(to);
          }
          assertEquals(to, event.getStatus());
        } else {
          assertThrows(InvalidStateTransitionException.class, () -> event.transitStatus(to));
          assertEquals(from, event.getStatus());
        }
      }
    }

    LocalDateTime saleStart = BASE_TIME.plusHours(2);
    LocalDateTime eventStart = BASE_TIME.plusDays(5);
    Event saleWindowEvent = new Event("E-WIN", "U-ORG-1", "WindowShow");
    saleWindowEvent.applyDraft(
        EventDraftCommand.standard(
            "WindowShow", eventStart, saleStart, Money.of("80.00"), 30, sampleDetail()));
    assertFalse(saleWindowEvent.checkSaleAvailable(saleStart));
    saleWindowEvent.submitForReview(activeRule);
    assertFalse(saleWindowEvent.checkSaleAvailable(saleStart));
    saleWindowEvent.transitStatus(EventStatus.REJECTED);
    assertFalse(saleWindowEvent.checkSaleAvailable(saleStart));
    saleWindowEvent.submitForReview(activeRule);
    saleWindowEvent.transitStatus(EventStatus.PUBLISHED);
    assertFalse(saleWindowEvent.checkSaleAvailable(saleStart.minusMinutes(1)));
    assertTrue(saleWindowEvent.checkSaleAvailable(saleStart));
    assertFalse(saleWindowEvent.checkSaleAvailable(eventStart));
  }

  @Test
  public void canonicalRoleIdsInspectorWaitlistPrivacyAndFilterPredicates() {
    Organizer organizer =
        new Organizer("U-ORG-1", "org01", "hash", "13900000000", true, 0, Money.ZERO);
    Inspector inspector =
        new Inspector("U-INSP-1", "gate01", "hash", "13800000000", "DEV-1", List.of("E-1"));
    PlatformAdmin admin = new PlatformAdmin("U-ADM-1", "root", "hash", "13700000000");
    Participant participant =
        new Participant("U-PART-1", "alice", "hash", "13600000000", true, BASE_TIME);

    assertEquals("U-ORG-1", organizer.getOrganizerId());
    assertEquals("U-INSP-1", inspector.getInspectorId());
    assertEquals("U-ADM-1", admin.getAdminId());
    assertEquals(BASE_TIME, participant.getRegisteredAt());

    assertTrue(inspector.isAuthorizedFor("E-1"));
    assertFalse(inspector.isAuthorizedFor("E-2"));
    inspector.grantEventAuthorization("E-2");
    assertTrue(inspector.isAuthorizedFor("E-2"));

    WaitlistEntry waitlist =
        new WaitlistEntry("W-1", "O-1", "U-PART-1", "E-1", 1, WaitlistStatus.WAITING, BASE_TIME);
    waitlist.transitTo(WaitlistStatus.FULFILLED);
    assertEquals(WaitlistStatus.FULFILLED, waitlist.getStatus());
    assertThrows(
        InvalidStateTransitionException.class,
        () -> waitlist.transitTo(WaitlistStatus.REFUNDED_UNFILLED));
    assertEquals(WaitlistStatus.FULFILLED, waitlist.getStatus());

    assertPiiAbsent(UserAccount.class, "realnameverified");
    assertPiiAbsent(CheckInResultDto.class, "");
    assertPiiAbsent(OrganizerStatsDto.class, "");

    AuditLog log =
        new AuditLog(
            "L-1",
            "U-ADM-1",
            UserRole.ADMIN,
            AuditAction.ADMIN_QUERY_SENSITIVE,
            "E-1",
            BASE_TIME,
            "Queried tickets");
    assertTrue(AuditLogFilter.all().matches(log));
    assertFalse(AuditLogFilter.all().matches(null));
    assertFalse(new AuditLogFilter(BASE_TIME.plusMinutes(1), null, null, null).matches(log));
    assertFalse(new AuditLogFilter(null, BASE_TIME.minusMinutes(1), null, null).matches(log));
    assertFalse(new AuditLogFilter(null, null, "OTHER", null).matches(log));
    assertFalse(new AuditLogFilter(null, null, null, AuditAction.EVENT_CREATE).matches(log));
    assertThrows(
        ValidationException.class,
        () -> new AuditLogFilter(BASE_TIME.plusHours(1), BASE_TIME, null, null));
    assertThrows(
        ValidationException.class,
        () -> new EventSearchCriteria("", BASE_TIME.plusHours(1), BASE_TIME, null, true));
    assertNull(CheckInResultDto.invalid("Already scanned").getTicketId());
    assertEquals(
        Map.of(LocalDate.of(2026, 12, 1), 3),
        OrganizerStatsDto.builder()
            .eventId("E-1")
            .maxCapacity(10)
            .activeParticipantCount(3)
            .remainingStatus(RemainingStatus.AMPLE)
            .salesCountByDate(Map.of(LocalDate.of(2026, 12, 1), 3))
            .grossTicketRevenue(Money.of("300.00"))
            .estimatedOrSettledNetIncome(Money.of("274.50"))
            .organizerDelayCount(0)
            .build()
            .getSalesCountByDate());
  }

  private static void assertPiiAbsent(Class<?> clazz, String allowedBooleanField) {
    for (Field field : clazz.getDeclaredFields()) {
      String lower = field.getName().toLowerCase();
      if (lower.equals(allowedBooleanField)) {
        assertEquals(boolean.class, field.getType());
      } else {
        assertFalse(lower.contains("realname"));
        assertFalse(lower.contains("fullname"));
        assertFalse(lower.contains("idcard"));
        assertFalse(lower.contains("nationalid"));
        if (clazz != UserAccount.class) {
          assertFalse(lower.contains("phone"));
          assertFalse(lower.contains("username"));
        }
      }
    }
  }

  private static EventDetail sampleDetail() {
    return new EventDetail("Live Show", List.of("p1.jpg"), "", "Agree notice", "Row 1");
  }

  private static Event buildPublishedEvent(int capacity) {
    Event event = new Event("EVT-" + capacity, "U-ORG-1", "Music Live");
    event.applyDraft(
        EventDraftCommand.standard(
            "Music Live",
            BASE_TIME.plusDays(10),
            BASE_TIME.minusHours(1),
            Money.of("100.00"),
            capacity,
            sampleDetail()));
    event.submitForReview(PlatformRule.defaultRule(BASE_TIME));
    event.transitStatus(EventStatus.PUBLISHED);
    return event;
  }

  private static Event buildConfiguredEventInStatus(EventStatus status) {
    return Event.rehydrate(
        EventSnapshot.builder()
            .eventId("E-" + status.name())
            .organizerId("U-ORG-1")
            .title("Show")
            .eventTime(BASE_TIME.plusDays(5))
            .saleStartTime(BASE_TIME)
            .price(Money.of("100.00"))
            .maxCapacity(20)
            .status(status)
            .detail(sampleDetail())
            .build());
  }

  private static Ticket buildTicketInStatus(TicketStatus status) {
    boolean withCreds =
        status == TicketStatus.UNUSED
            || status == TicketStatus.CHECKED_IN
            || status == TicketStatus.EXPIRED;
    return Ticket.rehydrate(
        Ticket.PersistedState.builder()
            .ticketId("T-" + status.name())
            .orderId("O-1")
            .eventId("E-1")
            .userId("U-1")
            .seatNumber(withCreds ? "A-01" : null)
            .qrCode(withCreds ? "QR-" + status.name() : null)
            .purchaseTime(BASE_TIME)
            .paidAmount(Money.of("80.00"))
            .status(status)
            .build());
  }

  @Test
  public void ticketRefundAtomicityAndCanceledSnapshotInvariants() {
    Ticket unused = buildTicketInStatus(TicketStatus.UNUSED);
    assertThrows(ValidationException.class, () -> unused.recordRefund(null));
    assertEquals(TicketStatus.UNUSED, unused.getStatus());
    assertEquals(null, unused.getRefundedAmount());

    assertThrows(ValidationException.class, () -> unused.recordRefund(Money.of("-0.01")));
    assertEquals(TicketStatus.UNUSED, unused.getStatus());
    assertEquals(null, unused.getRefundedAmount());

    assertThrows(ValidationException.class, () -> unused.recordRefund(Money.of("80.01")));
    assertEquals(TicketStatus.UNUSED, unused.getStatus());
    assertEquals(null, unused.getRefundedAmount());

    Ticket checkedIn = buildTicketInStatus(TicketStatus.CHECKED_IN);
    assertThrows(
        InvalidStateTransitionException.class, () -> checkedIn.recordRefund(Money.of("80.00")));
    assertEquals(TicketStatus.CHECKED_IN, checkedIn.getStatus());
    assertEquals(null, checkedIn.getRefundedAmount());

    unused.recordRefund(Money.ZERO);
    assertEquals(TicketStatus.REFUNDED, unused.getStatus());
    assertEquals(Money.ZERO, unused.getRefundedAmount());
    assertEquals(Money.of("80.00"), unused.getRefundFee());
    assertThrows(
        InvalidStateTransitionException.class, () -> unused.recordRefund(Money.of("80.00")));
    assertEquals(Money.ZERO, unused.getRefundedAmount());

    verifyTicketRefundRehydrateBounds();
    verifyCanceledSnapshotSoldCountBound();
  }

  private static void verifyTicketRefundRehydrateBounds() {
    assertThrows(
        ValidationException.class,
        () ->
            Ticket.rehydrate(
                Ticket.PersistedState.builder()
                    .ticketId("T-WL-PART")
                    .orderId("O-1")
                    .eventId("E-1")
                    .userId("U-1")
                    .purchaseTime(BASE_TIME)
                    .paidAmount(Money.of("80.00"))
                    .refundedAmount(Money.of("70.00"))
                    .status(TicketStatus.WAITLIST_REFUNDED)
                    .build()));
    assertThrows(
        ValidationException.class,
        () ->
            Ticket.rehydrate(
                Ticket.PersistedState.builder()
                    .ticketId("T-UNISSUED-PART")
                    .orderId("O-1")
                    .eventId("E-1")
                    .userId("U-1")
                    .purchaseTime(BASE_TIME)
                    .paidAmount(Money.of("80.00"))
                    .refundedAmount(Money.of("70.00"))
                    .status(TicketStatus.REFUNDED)
                    .build()));
    assertThrows(
        ValidationException.class,
        () ->
            Ticket.rehydrate(
                Ticket.PersistedState.builder()
                    .ticketId("T-UNUSED-DIRTY")
                    .orderId("O-1")
                    .eventId("E-1")
                    .userId("U-1")
                    .seatNumber("A-01")
                    .qrCode("QR-1")
                    .purchaseTime(BASE_TIME)
                    .paidAmount(Money.of("80.00"))
                    .refundedAmount(Money.of("10.00"))
                    .status(TicketStatus.UNUSED)
                    .build()));
    assertThrows(
        ValidationException.class,
        () ->
            Ticket.rehydrate(
                Ticket.PersistedState.builder()
                    .ticketId("T-OVER")
                    .orderId("O-1")
                    .eventId("E-1")
                    .userId("U-1")
                    .seatNumber("A-01")
                    .qrCode("QR-1")
                    .purchaseTime(BASE_TIME)
                    .paidAmount(Money.of("80.00"))
                    .refundedAmount(Money.of("80.01"))
                    .status(TicketStatus.REFUNDED)
                    .build()));
    assertThrows(
        ValidationException.class,
        () ->
            Ticket.rehydrate(
                Ticket.PersistedState.builder()
                    .ticketId("T-NEG")
                    .orderId("O-1")
                    .eventId("E-1")
                    .userId("U-1")
                    .seatNumber("A-01")
                    .qrCode("QR-1")
                    .purchaseTime(BASE_TIME)
                    .paidAmount(Money.of("80.00"))
                    .refundedAmount(Money.of("-0.01"))
                    .status(TicketStatus.REFUNDED)
                    .build()));
  }

  private static void verifyCanceledSnapshotSoldCountBound() {
    assertThrows(
        ValidationException.class,
        () -> buildCanceledSnapshot(1, 0));
    Event midCancel = Event.rehydrate(buildCanceledSnapshot(1, 1));
    assertEquals(1, midCancel.getSoldCount());
    assertEquals(1, roundTripEvent(midCancel).getCanceledSoldCount());
    Event postCancel = Event.rehydrate(buildCanceledSnapshot(0, 1));
    assertEquals(0, postCancel.getSoldCount());
    assertEquals(1, roundTripEvent(postCancel).getCanceledSoldCount());
  }

  private static Event roundTripEvent(Event ev) {
    return Event.rehydrate(ev.toSnapshot());
  }

  private static EventSnapshot buildCanceledSnapshot(int soldCount, int canceledSoldCount) {
    return EventSnapshot.builder()
        .eventId("E-CANC")
        .organizerId("U-ORG-1")
        .title("Canceled Show")
        .eventTime(BASE_TIME.plusDays(5))
        .saleStartTime(BASE_TIME)
        .price(Money.of("100.00"))
        .maxCapacity(10)
        .soldCount(soldCount)
        .canceledSoldCount(canceledSoldCount)
        .canceledFromPublished(true)
        .accruedPenalty(Money.of("150.00"))
        .status(EventStatus.CANCELED)
        .detail(sampleDetail())
        .build();
  }
}
