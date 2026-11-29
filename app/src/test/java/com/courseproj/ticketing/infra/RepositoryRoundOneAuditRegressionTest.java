package com.courseproj.ticketing.infra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway.EscrowSessionStatus;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.RoomTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.DomainConstants;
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
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.Test;

/**
 * Targeted deterministic regression suite covering Round 1 M2 audit findings (#1-#10 and S-1..S-3).
 */
public class RepositoryRoundOneAuditRegressionTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 12, 0);
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

  @Test
  public void escrowGatewayBlocksUnpaidZeroOrClosedPartialRefundsAndCrossOrderTxnReplay() {
    MockEscrowPaymentGateway gateway = new MockEscrowPaymentGateway();
    LocalDateTime expires = NOW.plusMinutes(15);

    gateway.createEscrowPayment("O-CLOSED", Money.of("100.00"), expires);
    assertTrue(gateway.closePayment("O-CLOSED"));
    assertThrows(
        RuleViolationException.class, () -> gateway.refund("O-CLOSED", Money.of("20.00")));
    assertEquals(Money.ZERO, gateway.getEscrowBalance());
    assertEquals(
        EscrowSessionStatus.CLOSED, gateway.findSession("O-CLOSED").orElseThrow().getStatus());
    assertThrows(
        RuleViolationException.class,
        () -> gateway.createEscrowPayment("O-CLOSED", Money.of("100.00"), expires));
    assertEquals(
        EscrowSessionStatus.CLOSED, gateway.findSession("O-CLOSED").orElseThrow().getStatus());

    gateway.createEscrowPayment("O-CREATED", Money.of("100.00"), expires);
    assertThrows(RuleViolationException.class, () -> gateway.refund("O-CREATED", Money.ZERO));
    assertEquals(Money.ZERO, gateway.getEscrowBalance());
    assertEquals(
        EscrowSessionStatus.CREATED, gateway.findSession("O-CREATED").orElseThrow().getStatus());

    gateway.createEscrowPayment("O-OTHER", Money.of("50.00"), expires);
    assertTrue(gateway.captureEscrowPayment("O-CREATED", "TXN-SHARED"));
    assertEquals(Money.of("100.00"), gateway.getEscrowBalance());
    assertThrows(
        RuleViolationException.class, () -> gateway.captureEscrowPayment("O-OTHER", "TXN-SHARED"));
    assertEquals(Money.of("100.00"), gateway.getEscrowBalance());
    assertEquals(
        EscrowSessionStatus.CREATED, gateway.findSession("O-OTHER").orElseThrow().getStatus());

    MockThirdPartyAuthGateway authGateway = new MockThirdPartyAuthGateway();
    authGateway.markEndpointUnreachable("https://Auth.Gov.Mock/verify");
    assertThrows(
        AuthenticationException.class,
        () -> authGateway.verifyIdentity("https://auth.gov.mock/verify", "PASS-01"));
    authGateway.restoreEndpoint("https://AUTH.GOV.MOCK/verify");
    assertTrue(authGateway.verifyIdentity("https://auth.gov.mock/verify", "PASS-01"));
  }

  @Test
  public void ticketAndWaitlistRejectUnpaidOrdersMismatchedModesAndDuplicateOrderTransactions() {
    TicketDatabase db = new InMemoryTicketDatabase(CLOCK);
    seedOrganizerParticipantAndPublishedEvent(db);
    Participant p2 = new Participant("U-BUY-2", "bob", "h2", "13800000002", true, NOW);
    db.userRepository().save(p2);

    Order pendingBuy =
        new Order(
            "O-PEND-BUY",
            "U-BUY-1",
            "E-PUB",
            OrderMode.BUY,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    db.orderRepository().save(pendingBuy);

    Ticket unpaidTicket =
        Ticket.rehydrate(
            Ticket.PersistedState.builder()
                .ticketId("T-UNPAID")
                .orderId("O-PEND-BUY")
                .eventId("E-PUB")
                .userId("U-BUY-1")
                .seatNumber("A-01")
                .qrCode("QR-UNPAID")
                .purchaseTime(NOW)
                .paidAmount(Money.of("100.00"))
                .status(TicketStatus.UNUSED)
                .build());
    assertThrows(RuleViolationException.class, () -> db.ticketRepository().save(unpaidTicket));
    assertTrue(db.ticketRepository().findById("T-UNPAID").isEmpty());

    pendingBuy.markPaid("TXN-BUY-1", NOW.plusMinutes(1));
    db.orderRepository().save(pendingBuy);
    Ticket buyWaitlistMismatch =
        Ticket.createWaitlisting(
            "T-BAD-MODE", "O-PEND-BUY", "E-PUB", "U-BUY-1", Money.of("100.00"), NOW);
    assertThrows(
        RuleViolationException.class, () -> db.ticketRepository().save(buyWaitlistMismatch));
    assertTrue(db.ticketRepository().findById("T-BAD-MODE").isEmpty());

    Order replayTxnOrder =
        new Order(
            "O-REPLAY",
            "U-BUY-2",
            "E-PUB",
            OrderMode.BUY,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    replayTxnOrder.markPaid("TXN-BUY-1", NOW.plusMinutes(2));
    assertThrows(RuleViolationException.class, () -> db.orderRepository().save(replayTxnOrder));
    assertTrue(db.orderRepository().findById("O-REPLAY").isEmpty());

    Order pendingWl =
        new Order(
            "O-PEND-WL",
            "U-BUY-2",
            "E-PUB",
            OrderMode.WAITLIST,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    db.orderRepository().save(pendingWl);
    WaitlistEntry unpaidWl =
        new WaitlistEntry(
            "W-UNPAID", "O-PEND-WL", "U-BUY-2", "E-PUB", 1, WaitlistStatus.WAITING, NOW);
    assertThrows(RuleViolationException.class, () -> db.waitlistRepository().save(unpaidWl));
    assertTrue(db.waitlistRepository().findByOrderId("O-PEND-WL").isEmpty());
  }

  @Test
  public void updateGuardsBlockReverseTransitionsAndTamperingOnTicketOrderEventWaitlistAndUser() {
    TicketDatabase db = new InMemoryTicketDatabase(CLOCK);
    seedOrganizerParticipantAndPublishedEvent(db);

    Order order =
        new Order(
            "O-1",
            "U-BUY-1",
            "E-PUB",
            OrderMode.WAITLIST,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    order.markPaid("TXN-ORIG", NOW);
    db.orderRepository().save(order);

    Order tamperedTxn =
        Order.rehydrate(
            Order.PersistedState.builder()
                .orderId("O-1")
                .userId("U-BUY-1")
                .eventId("E-PUB")
                .mode(OrderMode.WAITLIST)
                .amount(Money.of("100.00"))
                .status(OrderStatus.PAID)
                .createdAt(NOW)
                .expiresAt(NOW.plusMinutes(15))
                .transactionId("TXN-TAMPER")
                .build());
    assertThrows(RuleViolationException.class, () -> db.orderRepository().save(tamperedTxn));
    assertEquals("TXN-ORIG", db.orderRepository().findById("O-1").orElseThrow().getTransactionId());

    WaitlistEntry wl =
        new WaitlistEntry("W-1", "O-1", "U-BUY-1", "E-PUB", 1, WaitlistStatus.WAITING, NOW);
    db.waitlistRepository().save(wl);
    wl.transitTo(WaitlistStatus.FULFILLED);
    db.waitlistRepository().save(wl);
    WaitlistEntry revivedWl =
        new WaitlistEntry("W-1", "O-1", "U-BUY-1", "E-PUB", 1, WaitlistStatus.WAITING, NOW);
    assertThrows(
        InvalidStateTransitionException.class, () -> db.waitlistRepository().save(revivedWl));
    assertEquals(
        WaitlistStatus.FULFILLED,
        db.waitlistRepository().findByOrderId("O-1").orElseThrow().getStatus());

    Ticket ticket = Ticket.issueForPaidOrder("T-1", order, "A-01", "QR-ORIG", NOW);
    ticket.transitState(TicketStatus.CHECKED_IN);
    db.ticketRepository().save(ticket);

    Ticket revivedTicket =
        Ticket.rehydrate(
            Ticket.PersistedState.builder()
                .ticketId("T-1")
                .orderId("O-1")
                .eventId("E-PUB")
                .userId("U-BUY-1")
                .seatNumber("A-01")
                .qrCode("QR-ORIG")
                .purchaseTime(NOW)
                .paidAmount(Money.of("100.00"))
                .status(TicketStatus.UNUSED)
                .build());
    assertThrows(
        InvalidStateTransitionException.class, () -> db.ticketRepository().save(revivedTicket));
    assertEquals(
        TicketStatus.CHECKED_IN, db.ticketRepository().findById("T-1").orElseThrow().getStatus());

    Ticket tamperedQrTicket =
        Ticket.rehydrate(
            Ticket.PersistedState.builder()
                .ticketId("T-1")
                .orderId("O-1")
                .eventId("E-PUB")
                .userId("U-BUY-1")
                .seatNumber("A-01")
                .qrCode("QR-NEW")
                .purchaseTime(NOW)
                .paidAmount(Money.of("100.00"))
                .status(TicketStatus.CHECKED_IN)
                .build());
    assertThrows(RuleViolationException.class, () -> db.ticketRepository().save(tamperedQrTicket));
    assertEquals("QR-ORIG", db.ticketRepository().findById("T-1").orElseThrow().getQrCode());

    verifyEventAndUserUpdateMonotonicity(db);
  }

  @Test
  public void organizerCommentRejectionNullDraftOrderingAndNestedRollbackParity() {
    TicketDatabase db = new InMemoryTicketDatabase(CLOCK);
    seedOrganizerParticipantAndPublishedEvent(db);

    Event rawDraft = new Event("E-A-RAW", "U-ORG-1", "RawDraft");
    db.eventRepository().save(rawDraft);
    Event cfgDraft = new Event("E-B-CFG", "U-ORG-1", "CfgDraft");
    cfgDraft.applyDraft(
        EventDraftCommand.standard(
            "CfgDraft",
            NOW.plusDays(3),
            NOW,
            Money.of("50.00"),
            10,
            new EventDetail("Desc", List.of(), "", "Consent", "Zone")));
    db.eventRepository().save(cfgDraft);
    List<Event> drafts = db.eventRepository().findByStatus(EventStatus.DRAFT);
    assertEquals(
        List.of("E-B-CFG", "E-A-RAW"),
        List.of(drafts.get(0).getEventId(), drafts.get(1).getEventId()));

    Event pub = db.eventRepository().findById("E-PUB").orElseThrow();
    pub.transitStatus(EventStatus.FINISHED);
    db.eventRepository().save(pub);

    Comment orgComment =
        new Comment("C-ORG", "E-PUB", "U-ORG-1", "org1", "Official self-praise!", NOW);
    assertThrows(RuleViolationException.class, () -> db.commentRepository().save(orgComment));
    assertTrue(db.commentRepository().findByEventId("E-PUB").isEmpty());

    int count =
        db.transactionManager()
            .executeInTransaction(
                () -> {
                  db.userRepository()
                      .save(new Participant("U-TX-OK", "dave", "h", "13600000009", true, NOW));
                  return 1;
                });
    assertEquals(1, count);
    assertTrue(db.userRepository().findById("U-TX-OK").isPresent());

    PlatformRule ruleBefore = db.settlementRepository().getCurrentRule();
    assertThrows(
        RuleViolationException.class,
        () ->
            db.transactionManager()
                .runInTransaction(
                    () -> {
                      db.settlementRepository()
                          .saveCurrentRule(
                              new PlatformRule(
                                  "R-TEMP",
                                  new BigDecimal("0.12"),
                                  new BigDecimal("0.05"),
                                  new BigDecimal("0.15"),
                                  DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                                  NOW));
                      db.userRepository()
                          .save(new Participant("U-NEST", "eve", "h", "13600000010", true, NOW));
                      try {
                        db.transactionManager()
                            .runInTransaction(
                                () -> {
                                  throw new ValidationException("inner failure");
                                });
                      } catch (ValidationException ignored) {
                        // Outer caller attempts to swallow inner transaction failure.
                      }
                    }));
    assertTrue(db.userRepository().findById("U-NEST").isEmpty());
    assertEquals(ruleBefore, db.settlementRepository().getCurrentRule());

    assertThrows(ValidationException.class, () -> RoomTicketDatabase.from(null));
    assertThrows(
        ValidationException.class, () -> db.transactionManager().executeInTransaction(null));
    assertThrows(ValidationException.class, () -> db.transactionManager().runInTransaction(null));
  }

  private static void verifyEventAndUserUpdateMonotonicity(TicketDatabase db) {
    Event tamperedPrice =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-PUB")
                .organizerId("U-ORG-1")
                .title("Main Show")
                .eventTime(NOW.plusDays(5))
                .saleStartTime(NOW.minusHours(1))
                .price(Money.of("999.00"))
                .maxCapacity(10)
                .status(EventStatus.PUBLISHED)
                .detail(new EventDetail("Desc", List.of(), "", "Consent", "Zone A"))
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(tamperedPrice));
    assertEquals(
        Money.of("100.00"), db.eventRepository().findById("E-PUB").orElseThrow().getPrice());

    Organizer org = db.userRepository().findOrganizerById("U-ORG-1").orElseThrow();
    org.recordDelay();
    db.userRepository().save(org);
    Organizer zeroedDelay =
        new Organizer("U-ORG-1", "org1", "hash", "13900000000", true, 0, Money.ZERO);
    assertThrows(RuleViolationException.class, () -> db.userRepository().save(zeroedDelay));
    assertEquals(1, db.userRepository().findOrganizerById("U-ORG-1").orElseThrow().getDelayCount());

    Participant downgradedBuyer =
        new Participant("U-BUY-1", "alice", "hash", "13800000000", false, NOW.minusDays(1));
    assertThrows(RuleViolationException.class, () -> db.userRepository().save(downgradedBuyer));
    assertTrue(db.userRepository().findById("U-BUY-1").orElseThrow().isRealNameVerified());
  }

  private static void seedOrganizerParticipantAndPublishedEvent(TicketDatabase db) {
    db.userRepository()
        .save(new Organizer("U-ORG-1", "org1", "hash", "13900000000", true, 0, Money.ZERO));
    db.userRepository()
        .save(new Participant("U-BUY-1", "alice", "hash", "13800000000", true, NOW.minusDays(1)));
    Event event = new Event("E-PUB", "U-ORG-1", "Main Show");
    event.applyDraft(
        EventDraftCommand.standard(
            "Main Show",
            NOW.plusDays(5),
            NOW.minusHours(1),
            Money.of("100.00"),
            10,
            new EventDetail("Desc", List.of(), "", "Consent", "Zone A")));
    event.submitForReview(PlatformRule.defaultRule(NOW));
    event.transitStatus(EventStatus.PUBLISHED);
    db.eventRepository().save(event);
  }
}
