package com.courseproj.ticketing.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.di.MutableAppClock;
import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway.EscrowSessionStatus;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.UserRole;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.Test;

/**
 * Deterministic single-factor regression suite for Round 2 review findings (Gemini 4 Neon +
 * independent coding-agent self-review): legacy v2/v3 upgrade non-wipe preservation, reset clock
 * clearance, CLOSED-order late-capture rehydration, observer rollback, and clock saver atomicity.
 */
public class RoundTwoAuditRemediationTest {
  private static final Runnable NO_OP = () -> { };

  @Test
  public void legacyUpgradePreservesAllDataAndResetClearsPersistedClock() {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase legacyDb = new InMemoryTicketDatabase(clock);
    AppContainer v2 = new AppContainer(legacyDb, clock, legacyDb::clearAll);
    v2.seedDemoDataIfEmpty();
    String customUser = registerBuyer(v2, "legacy_v2_user", "13899990001");
    Event tour =
        legacyDb.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("春季巡演"))
            .findFirst()
            .orElseThrow();
    Order o =
        v2.ticketOrderService().submitOrder(customUser, tour.getEventId(), true, null, v2.now());
    v2.ticketOrderService().onPaymentSuccess(o.getOrderId(), "TXN-V2-1", v2.now());
    Ticket t = legacyDb.ticketRepository().findByOrderId(o.getOrderId()).orElseThrow();
    v2.ticketOrderService().refundTicket(customUser, t.getTicketId(), v2.now());
    int logsBefore = legacyDb.auditLogRepository().query(AuditLogFilter.all()).size();

    // Simulate pre-v4 legacy DB lacking demo_seed_complete key + v2->v3 ticket backfill
    legacyDb.putRuntimeValue("demo_seed_complete", "");
    legacyDb.simulateV2ToV3TicketBackfill();

    AppContainer upgraded =
        new AppContainer(legacyDb, new MutableAppClock(ZoneOffset.UTC), legacyDb::clearAll);
    upgraded.seedDemoDataIfEmpty();
    assertTrue(legacyDb.userRepository().findById(customUser).isPresent());
    Ticket surviving = legacyDb.ticketRepository().findById(t.getTicketId()).orElseThrow();
    assertEquals(Money.of("95.00"), surviving.getRefundedAmount());
    assertEquals(Money.of("5.00"), surviving.getRefundFee());
    assertTrue(legacyDb.auditLogRepository().query(AuditLogFilter.all()).size() >= logsBefore);

    // resetDemoData resets persisted clock_offset even when clearStorageAction is NO_OP
    upgraded.clock().advance(Duration.ofHours(6));
    assertTrue(upgraded.clock().isSimulated());
    AppContainer noOpReset =
        new AppContainer(legacyDb, new MutableAppClock(ZoneOffset.UTC), legacyDb::clearAll);
    noOpReset.resetDemoData();
    AppContainer afterReset =
        new AppContainer(legacyDb, new MutableAppClock(ZoneOffset.UTC), NO_OP);
    assertFalse(afterReset.clock().isSimulated());

    legacyDb.putRuntimeValue("clock_offset", "CORRUPTED-DURATION");
    assertThrows(
        ValidationException.class,
        () -> new AppContainer(legacyDb, new MutableAppClock(ZoneOffset.UTC), NO_OP));
  }

  @Test
  public void closedOrderCaptureRehydrateGatewayGuardsAndClockSaverAtomicity() {
    MutableAppClock clock = new MutableAppClock(ZoneOffset.UTC);
    InMemoryTicketDatabase db = new InMemoryTicketDatabase(clock);
    AppContainer first = new AppContainer(db, clock, NO_OP);
    first.seedDemoDataIfEmpty();
    String buyer = registerBuyer(first, "closed_cap_b", "13877770001");
    Event tour =
        db.eventRepository().findByStatus(EventStatus.PUBLISHED).stream()
            .filter(e -> e.getTitle().contains("春季巡演"))
            .findFirst()
            .orElseThrow();
    Order closedOrder =
        first.ticketOrderService().submitOrder(buyer, tour.getEventId(), true, null, first.now());
    assertTrue(
        first
            .ticketOrderService()
            .closeExpiredOrFailedOrder(closedOrder.getOrderId(), first.now()));
    assertTrue(
        first.paymentGateway().captureEscrowPayment(closedOrder.getOrderId(), "TXN-CLOSED-LATE"));
    Money balBefore = first.paymentGateway().getEscrowBalance();

    AppContainer restarted = new AppContainer(db, new MutableAppClock(ZoneOffset.UTC), NO_OP);
    assertEquals(
        EscrowSessionStatus.PAID,
        restarted.paymentGateway().findSession(closedOrder.getOrderId()).orElseThrow().getStatus());
    assertEquals(
        "TXN-CLOSED-LATE",
        restarted.paymentGateway().capturedTransactionId(closedOrder.getOrderId()).orElseThrow());
    assertEquals(balBefore, restarted.paymentGateway().getEscrowBalance());

    verifyGatewayRehydrateRollbackAndClockFailureAtomicity(db, tour);
  }

  private static void verifyGatewayRehydrateRollbackAndClockFailureAtomicity(
      InMemoryTicketDatabase db, Event tour) {
    LocalDateTime t0 = LocalDateTime.of(2026, 12, 2, 10, 0);
    Order p1 =
        new Order(
            "O-G1",
            "U1",
            tour.getEventId(),
            OrderMode.BUY,
            Money.of("100.00"),
            t0,
            t0.plusHours(1));
    Order p2 =
        new Order(
            "O-G2",
            "U2",
            tour.getEventId(),
            OrderMode.BUY,
            Money.of("100.00"),
            t0,
            t0.plusHours(1));
    MockEscrowPaymentGateway gw = new MockEscrowPaymentGateway();
    gw.rehydrateOrderSession(p1, "   ");
    assertEquals(EscrowSessionStatus.CREATED, gw.findSession("O-G1").orElseThrow().getStatus());
    assertEquals(Money.ZERO, gw.getEscrowBalance());

    MockEscrowPaymentGateway dupGw = new MockEscrowPaymentGateway();
    dupGw.rehydrateOrderSession(p1, "TXN-DUP");
    assertThrows(RuleViolationException.class, () -> dupGw.rehydrateOrderSession(p2, "TXN-DUP"));
    assertEquals(Money.of("100.00"), dupGw.getEscrowBalance());

    gw.setCapturedPaymentObserver(
        (id, txn) -> {
          if ("TXN-FAIL".equals(txn)) {
            throw new RuleViolationException("Observer write failure");
          }
        });
    assertThrows(RuleViolationException.class, () -> gw.captureEscrowPayment("O-G1", "TXN-FAIL"));
    assertEquals(EscrowSessionStatus.CREATED, gw.findSession("O-G1").orElseThrow().getStatus());
    assertEquals(Money.ZERO, gw.getEscrowBalance());

    verifyAtomicRollbackAndClockSaverFailure(db);
  }

  private static void verifyAtomicRollbackAndClockSaverFailure(InMemoryTicketDatabase db) {
    InMemoryTicketDatabase rbDb = new InMemoryTicketDatabase();
    AppContainer rbContainer = new AppContainer(rbDb, new MutableAppClock(ZoneOffset.UTC), NO_OP);
    rbContainer.seedDemoDataIfEmpty();
    String rbBuyer = registerBuyer(rbContainer, "rb_buyer", "13877770099");
    Event rbTour = rbDb.eventRepository().findByStatus(EventStatus.PUBLISHED).get(0);
    Order rbOrder =
        rbContainer
            .ticketOrderService()
            .submitOrder(rbBuyer, rbTour.getEventId(), true, "OK", rbContainer.now());
    assertThrows(
        RuleViolationException.class,
        () ->
            rbContainer
                .paymentGateway()
                .executeAtomically(
                    () -> {
                      rbContainer
                          .paymentGateway()
                          .captureEscrowPayment(rbOrder.getOrderId(), "TXN-RB");
                      throw new RuleViolationException("Abort");
                    }));
    AppContainer rbRestarted = new AppContainer(rbDb, new MutableAppClock(ZoneOffset.UTC), NO_OP);
    assertEquals(
        EscrowSessionStatus.CREATED,
        rbRestarted.paymentGateway().findSession(rbOrder.getOrderId()).orElseThrow().getStatus());

    MutableAppClock failClock = new MutableAppClock(ZoneOffset.UTC);
    AppContainer failContainer = new AppContainer(failingClockWriteDb(db), failClock, NO_OP);
    assertThrows(ValidationException.class, () -> failClock.advance(Duration.ofMinutes(10)));
    assertFalse(failClock.isSimulated());
    assertEquals(0L, failContainer.deadlineCleanupRunCount());
  }

  private static TicketDatabase failingClockWriteDb(TicketDatabase delegate) {
    return (TicketDatabase)
        Proxy.newProxyInstance(
            TicketDatabase.class.getClassLoader(),
            new Class<?>[] {TicketDatabase.class},
            (proxy, method, args) -> {
              if ("putRuntimeValue".equals(method.getName()) && "clock_offset".equals(args[0])) {
                throw new ValidationException("Simulated runtime_state write failure");
              }
              return method.invoke(delegate, args);
            });
  }

  private static String registerBuyer(AppContainer c, String username, String phone) {
    return c.authService()
        .register(username, phone, "Buyer123!", UserRole.PARTICIPANT, "OK")
        .getUserId();
  }
}
