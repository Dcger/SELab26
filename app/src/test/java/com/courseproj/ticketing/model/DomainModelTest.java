package com.courseproj.ticketing.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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
 * Unit tests for M1 domain entities, state machines, Money precision, platform rules, and DTOs.
 * Covers AC-13, AC-15, AC-18 and foundational invariants for Corner Cases #1, #2, #4, #5, #8, #9.
 */
public class DomainModelTest {
  private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 1, 10, 0);

  @Test
  public void moneyPrecisionHalfUpAndValueSemantics_ac15() {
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
    assertThrows(ValidationException.class, () -> Money.of("   "));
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
  public void participantEventViewPhysicallyStripsExactStockNumbers_corner1() {
    Event event = buildPublishedEvent(100);
    for (int i = 0; i < 70; i++) {
      event.allocateOneSeatForWaitlist();
    }
    ParticipantEventView view = ParticipantEventView.fromEvent(event);
    assertEquals(RemainingStatus.TIGHT, view.getRemainingStatus());
    assertEquals(DomainConstants.DEFAULT_COMMISSION_RATE, view.getDisplayedCommissionRate());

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
  public void platformRuleValidationAndTieredOrFreeRefundFees_ac18_corner2_corner8() {
    assertThrows(
        ValidationException.class,
        () ->
            new PlatformRule(
                "R1",
                new BigDecimal("0.085"),
                new BigDecimal("0.10"),
                new BigDecimal("0.05"),
                DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                BASE_TIME));
    assertThrows(
        ValidationException.class,
        () ->
            new PlatformRule(
                "R2",
                new BigDecimal("0.085"),
                new BigDecimal("0.10"),
                new BigDecimal("0.10"),
                DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                BASE_TIME));
    assertThrows(
        ValidationException.class,
        () ->
            new PlatformRule(
                "R3",
                new BigDecimal("-0.01"),
                new BigDecimal("0.05"),
                new BigDecimal("0.15"),
                DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                BASE_TIME));

    PlatformRule rule = PlatformRule.defaultRule(BASE_TIME);
    assertTrue(rule.validateRule());
    Money paid = Money.of("100.00");

    assertEquals(Money.of("5.00"), rule.calculateRefundFee(paid, 200L, false));
    assertEquals(Money.of("10.00"), rule.calculateRefundFee(paid, 100L, false));
    assertEquals(Money.of("20.00"), rule.calculateRefundFee(paid, 48L, false));
    assertThrows(RuleViolationException.class, () -> rule.calculateRefundFee(paid, 47L, false));
    assertThrows(RuleViolationException.class, () -> rule.calculateRefundFee(paid, 24L, false));

    assertEquals(Money.ZERO, rule.calculateRefundFee(paid, 24L, true));
  }

  @Test
  public void ticketStateMachineExhaustiveMatrix_req006_corner4_corner5() {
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
        Ticket ticket =
            new Ticket("T-1", "O-1", "E-1", "U-1", Money.of("80.00"), BASE_TIME, from);
        boolean expectedLegal = legalTargets.get(from).contains(to);
        assertEquals(expectedLegal, ticket.canTransitTo(to));
        if (expectedLegal) {
          ticket.transitState(to);
          assertEquals(to, ticket.getStatus());
        } else {
          assertThrows(InvalidStateTransitionException.class, () -> ticket.transitState(to));
        }
      }
    }
  }

  @Test
  public void eventLifecycleSaleWindowPostponementAndViolationGuards_corner7_corner9() {
    EventDetail detail =
        new EventDetail("Live Concert", List.of("img1.png"), "", "Splash risk consent", "Zone A");
    Event event = new Event("E-100", "ORG-1", "Concert");
    LocalDateTime saleStart = BASE_TIME.plusHours(2);
    LocalDateTime eventStart = BASE_TIME.plusDays(5);
    event.applyDraftConfiguration(
        "Concert", eventStart, saleStart, Money.of("120.00"), 50, true, "https://auth/api", detail);

    assertFalse(event.checkSaleAvailable(saleStart));
    event.transitStatus(EventStatus.PENDING_REVIEW);
    assertFalse(event.checkSaleAvailable(saleStart));
    event.transitStatus(EventStatus.REJECTED);
    assertFalse(event.checkSaleAvailable(saleStart));
    event.transitStatus(EventStatus.PENDING_REVIEW);
    event.transitStatus(EventStatus.PUBLISHED);

    assertFalse(event.checkSaleAvailable(saleStart.minusMinutes(1)));
    assertTrue(event.checkSaleAvailable(saleStart));
    assertFalse(event.checkSaleAvailable(eventStart));

    assertThrows(
        RuleViolationException.class,
        () ->
            event.applyDraftConfiguration(
                "Concert",
                eventStart,
                saleStart,
                Money.of("200.00"),
                50,
                false,
                "",
                detail));
    assertThrows(ValidationException.class, () -> event.expandMaxCapacity(0));
    assertThrows(ValidationException.class, () -> event.expandMaxCapacity(-5));
    assertThrows(
        ValidationException.class,
        () -> event.postponeTo(BASE_TIME.minusHours(1), BASE_TIME));

    LocalDateTime delayedTime = eventStart.plusDays(7);
    event.postponeTo(delayedTime, BASE_TIME);
    assertTrue(event.isDelayed());
    assertEquals(delayedTime, event.getEventTime());
  }

  @Test
  public void orderExpiryWaitlistCommentAndSettlementInvariants() {
    LocalDateTime expiresAt = BASE_TIME.plusMinutes(15);
    Order order =
        new Order(
            "ORD-1",
            "U-1",
            "E-1",
            OrderMode.BUY,
            Money.of("100.00"),
            OrderStatus.PENDING,
            expiresAt,
            BASE_TIME);
    assertTrue(order.canConfirmPayment(expiresAt.minusSeconds(1)));
    assertTrue(order.isExpired(expiresAt));
    assertFalse(order.canConfirmPayment(expiresAt));
    order.markClosed();
    order.markRefunded("LATE-TXN-1");
    assertEquals(OrderStatus.REFUNDED, order.getStatus());

    WaitlistEntry entry =
        new WaitlistEntry("W-1", "ORD-2", "U-2", "E-1", 1, WaitlistStatus.WAITING, BASE_TIME);
    entry.transitTo(WaitlistStatus.FULFILLED);
    assertEquals(WaitlistStatus.FULFILLED, entry.getStatus());
    assertThrows(
        InvalidStateTransitionException.class,
        () -> entry.transitTo(WaitlistStatus.REFUNDED_UNFILLED));

    assertThrows(
        ValidationException.class,
        () -> new Comment("C-1", "E-1", "U-1", "alice", "   \n ", BASE_TIME));
    Comment comment = new Comment("C-1", "E-1", "U-1", "alice", "Great show!", BASE_TIME);
    assertEquals("Great show!", comment.getContent());

    EventSettlement settlement =
        new EventSettlement(
            "S-1",
            "E-1",
            "ORG-1",
            Money.of("999.00"),
            Money.of("84.92"),
            Money.of("49.95"),
            null,
            BASE_TIME);
    assertEquals(Money.of("864.13"), settlement.getNetIncome());
  }

  @Test
  public void auditFilterUserPrivacyAndDtoContracts_req002_req020() {
    AuditLog log =
        new AuditLog(
            "L-1",
            "ADMIN-1",
            UserRole.ADMIN,
            AuditAction.ADMIN_QUERY_SENSITIVE,
            "E-1",
            BASE_TIME,
            "Queried tickets");
    AuditLogFilter hitFilter =
        new AuditLogFilter(
            BASE_TIME.minusMinutes(1),
            BASE_TIME.plusMinutes(1),
            "ADMIN-1",
            AuditAction.ADMIN_QUERY_SENSITIVE);
    assertTrue(hitFilter.matches(log));

    Inspector inspector =
        new Inspector("U-I1", "INSP-1", "gate01", "hash", "13800000000", "DEV-1", List.of("E-1"));
    assertTrue(inspector.isAuthorizedFor("E-1"));
    assertFalse(inspector.isAuthorizedFor("E-2"));
    inspector.grantEventAuthorization("E-2");
    assertTrue(inspector.isAuthorizedFor("E-2"));

    Organizer organizer =
        new Organizer("U-O1", "ORG-1", "org01", "hash", "13900000000", true, 0, Money.ZERO);
    organizer.recordDelay();
    organizer.addSettledIncome(Money.of("500.00"));
    assertEquals(1, organizer.getDelayCount());
    assertEquals(Money.of("500.00"), organizer.getTotalSettledIncome());

    for (Field field : UserAccount.class.getDeclaredFields()) {
      String lower = field.getName().toLowerCase();
      if ("realnameverified".equals(lower)) {
        assertEquals(boolean.class, field.getType());
      } else {
        assertFalse(lower.contains("realname"));
        assertFalse(lower.contains("idcard"));
        assertFalse(lower.contains("nationalid"));
      }
    }

    EventDraftCommand draftCmd =
        new EventDraftCommand(
            "Show",
            BASE_TIME.plusDays(3),
            BASE_TIME,
            Money.of("50.00"),
            20,
            false,
            "",
            new EventDetail("Desc", List.of(), "", "Consent", "Seats"));
    assertEquals("Show", draftCmd.getTitle());
    assertEquals("", EventSearchCriteria.allPublished().getKeyword());
    assertTrue(CheckInResultDto.valid("T-1", "A-01").isValid());
    OrganizerStatsDto stats =
        new OrganizerStatsDto(
            "E-1",
            20,
            5,
            RemainingStatus.AMPLE,
            Map.of(LocalDate.of(2026, 12, 1), 5),
            Money.of("250.00"),
            Money.of("228.75"),
            0);
    assertEquals(5, stats.getActiveParticipantCount());
  }

  private static Event buildPublishedEvent(int capacity) {
    EventDetail detail =
        new EventDetail("Music Live", List.of("p1.jpg"), "", "Agree notice", "Row 1");
    Event event = new Event("EVT-" + capacity, "ORG-1", "Music Live");
    event.applyDraftConfiguration(
        "Music Live",
        BASE_TIME.plusDays(10),
        BASE_TIME.minusHours(1),
        Money.of("100.00"),
        capacity,
        false,
        "",
        detail);
    event.transitStatus(EventStatus.PENDING_REVIEW);
    event.transitStatus(EventStatus.PUBLISHED);
    return event;
  }
}
