package com.courseproj.ticketing.infra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.room.Delete;
import androidx.room.Update;
import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway.EscrowSessionSnapshot;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway.EscrowSessionStatus;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.infra.db.dao.AuditLogDao;
import com.courseproj.ticketing.infra.db.dao.CommentDao;
import com.courseproj.ticketing.infra.db.entity.AuditLogEntity;
import com.courseproj.ticketing.infra.db.entity.CommentEntity;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.PlatformRuleEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
import com.courseproj.ticketing.infra.db.entity.WaitlistEntryEntity;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Comment;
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
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import com.courseproj.ticketing.repository.AuditLogRepository;
import com.courseproj.ticketing.repository.CommentRepository;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.Test;

/**
 * Unit tests for M2 repositories, Room entity privacy/immutability guarantees, transactional
 * rollback, and standalone authentication/escrow payment gateways (AC-01, AC-06, AC-12).
 */
public class RepositoryAndGatewayTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 12, 0);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T12:00:00Z"), ZoneOffset.UTC);

  @Test
  public void sqliteEntitiesHaveZeroPiiAndAuditCommentApisAreAppendOnly_ac01_ac12() {
    List<Class<?>> persistedClasses =
        List.of(
            UserEntity.class,
            UserEntity.AccountColumns.class,
            UserEntity.ProfileColumns.class,
            EventEntity.class,
            EventEntity.ScheduleColumns.class,
            EventEntity.InventoryColumns.class,
            EventEntity.GovernanceColumns.class,
            EventEntity.DetailColumns.class,
            OrderEntity.class,
            OrderEntity.PaymentColumns.class,
            TicketEntity.class,
            TicketEntity.CredentialColumns.class,
            WaitlistEntryEntity.class,
            CommentEntity.class,
            PlatformRuleEntity.class,
            EventSettlementEntity.class,
            AuditLogEntity.class,
            MockThirdPartyAuthGateway.class);

    for (Class<?> clazz : persistedClasses) {
      for (Field field : clazz.getDeclaredFields()) {
        String lower = field.getName().toLowerCase();
        if (lower.equals("realnameverified") || lower.equals("requirerealname")) {
          assertEquals(boolean.class, field.getType());
        } else {
          assertFalse("Forbidden PII field in " + clazz, lower.contains("realname"));
          assertFalse("Forbidden PII field in " + clazz, lower.contains("fullname"));
          assertFalse("Forbidden PII field in " + clazz, lower.contains("idcard"));
          assertFalse("Forbidden PII field in " + clazz, lower.contains("nationalid"));
        }
      }
    }

    for (Class<?> immutableApi :
        List.of(
            AuditLogRepository.class,
            AuditLogDao.class,
            CommentRepository.class,
            CommentDao.class)) {
      for (Method method : immutableApi.getDeclaredMethods()) {
        String lower = method.getName().toLowerCase();
        assertFalse(method.isAnnotationPresent(Update.class));
        assertFalse(method.isAnnotationPresent(Delete.class));
        assertFalse("Forbidden delete method on " + immutableApi, lower.contains("delete"));
        assertFalse("Forbidden remove method on " + immutableApi, lower.contains("remove"));
        assertFalse("Forbidden update method on " + immutableApi, lower.contains("update"));
      }
    }
  }

  @Test
  public void thirdPartyAuthGatewaySimulatesSuccessMismatchAndOutageWithoutStoringTokens_ac01() {
    MockThirdPartyAuthGateway gateway = new MockThirdPartyAuthGateway();
    String endpoint = DomainConstants.PUBLIC_SECURITY_AUTH_ENDPOINT;

    assertTrue(gateway.verifyIdentity(endpoint, "PASS-USER-001"));
    assertFalse(gateway.verifyIdentity(endpoint, null));
    assertFalse(gateway.verifyIdentity(endpoint, "\u3000  "));
    assertFalse(gateway.verifyIdentity(endpoint, "INVALID-ID-99"));
    assertFalse(gateway.verifyIdentity(endpoint, "fail-mismatch"));

    assertThrows(
        AuthenticationException.class, () -> gateway.verifyIdentity(endpoint, "TIMEOUT"));
    assertThrows(
        ValidationException.class,
        () -> gateway.verifyIdentity("http://insecure.gov/verify", "PASS-001"));

    gateway.markEndpointUnreachable(endpoint);
    assertThrows(
        AuthenticationException.class, () -> gateway.verifyIdentity(endpoint, "PASS-USER-001"));
    gateway.restoreEndpoint(endpoint);
    assertTrue(gateway.verifyIdentity(endpoint, "PASS-USER-001"));
  }

  @Test
  public void escrowPaymentGatewayEnforcesPublicEscrowIdempotencyAndConcurrentSingleRefund_ac06()
      throws Exception {
    MockEscrowPaymentGateway gateway = new MockEscrowPaymentGateway();
    assertEquals(DomainConstants.PLATFORM_ESCROW_ACCOUNT_ID, gateway.getEscrowAccountId());
    assertEquals(Money.ZERO, gateway.getEscrowBalance());

    LocalDateTime expires = NOW.plusMinutes(15);
    String token = gateway.createEscrowPayment("O-100", Money.of("100.00"), expires);
    assertEquals(token, gateway.createEscrowPayment("O-100", Money.of("100.00"), expires));
    assertThrows(
        RuleViolationException.class,
        () -> gateway.createEscrowPayment("O-100", Money.of("120.00"), expires));

    EscrowSessionSnapshot created = gateway.findSession("O-100").orElseThrow();
    assertEquals(Money.of("100.00"), created.getOrderAmount());
    assertEquals(DomainConstants.PLATFORM_ESCROW_ACCOUNT_ID, created.getBeneficiaryAccountId());
    assertEquals(EscrowSessionStatus.CREATED, created.getStatus());

    assertTrue(gateway.captureEscrowPayment("O-100", "TXN-100"));
    assertTrue(gateway.captureEscrowPayment("O-100", "TXN-100"));
    assertEquals(Money.of("100.00"), gateway.getEscrowBalance());
    assertThrows(
        RuleViolationException.class, () -> gateway.captureEscrowPayment("O-100", "TXN-OTHER"));
    assertEquals(Money.of("100.00"), gateway.getEscrowBalance());
    assertFalse(gateway.closePayment("O-100"));
    assertEquals(EscrowSessionStatus.PAID, gateway.findSession("O-100").orElseThrow().getStatus());

    assertThrows(ValidationException.class, () -> gateway.refund("O-100", Money.of("-1.00")));
    assertThrows(ValidationException.class, () -> gateway.refund("O-100", Money.of("100.01")));
    assertEquals(Money.of("100.00"), gateway.getEscrowBalance());

    runConcurrentRefunds(gateway, "O-100", Money.of("80.00"), 16);
    assertEquals(Money.of("20.00"), gateway.getEscrowBalance());
    assertThrows(RuleViolationException.class, () -> gateway.refund("O-100", Money.of("50.00")));
    assertEquals(Money.of("20.00"), gateway.getEscrowBalance());

    gateway.createEscrowPayment("O-LATE", Money.of("60.00"), expires);
    assertTrue(gateway.closePayment("O-LATE"));
    assertTrue(gateway.closePayment("O-LATE"));
    assertTrue(gateway.refund("O-LATE", Money.of("60.00")));
    assertEquals(Money.of("20.00"), gateway.getEscrowBalance());
  }

  @Test
  public void userAndEventRepositoriesRoundTripAllRolesStatusesAndSearchFilters() {
    TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    Participant buyer =
        new Participant("U-BUY-1", "alice", "hash1", "13800000001", true, NOW.minusDays(2));
    Organizer org =
        new Organizer("U-ORG-1", "livehouse", "hash2", "13900000001", true, 1, Money.of("50.00"));
    Inspector insp =
        new Inspector(
            "U-INSP-1", "gateA", "hash3", "13700000001", "DEV-01", List.of("E:1;special", "E-2"));
    PlatformAdmin admin = new PlatformAdmin("U-ADM-1", "admin", "hash4", "13600000001");

    db.userRepository().save(buyer);
    db.userRepository().save(org);
    db.userRepository().save(insp);
    db.userRepository().save(admin);

    Participant loadedBuyer =
        (Participant) db.userRepository().findByUsername("alice").orElseThrow();
    assertEquals(NOW.minusDays(2), loadedBuyer.getRegisteredAt());
    assertEquals("13800000001", loadedBuyer.getPhone());
    assertTrue(loadedBuyer.isRealNameVerified());
    Organizer loadedOrg = db.userRepository().findOrganizerById("U-ORG-1").orElseThrow();
    assertEquals(1, loadedOrg.getDelayCount());
    assertEquals(Money.of("50.00"), loadedOrg.getTotalSettledIncome());
    assertTrue(db.userRepository().findOrganizerById("U-BUY-1").isEmpty());
    Inspector loadedInsp = db.userRepository().findInspectorById("U-INSP-1").orElseThrow();
    assertEquals("DEV-01", loadedInsp.getDeviceId());
    assertEquals(List.of("E:1;special", "E-2"), loadedInsp.getAuthorizedEventIds());

    Participant dupName =
        new Participant("U-BUY-2", "alice", "hash5", "13800000099", true, NOW);
    assertThrows(ValidationException.class, () -> db.userRepository().save(dupName));
    assertEquals("U-BUY-1", db.userRepository().findByUsername("alice").orElseThrow().getUserId());

    PlatformAdmin roleTamper = new PlatformAdmin("U-BUY-1", "alice", "hash1", "13800000001");
    assertThrows(RuleViolationException.class, () -> db.userRepository().save(roleTamper));
    assertEquals(
        UserRole.PARTICIPANT,
        db.userRepository().findById("U-BUY-1").orElseThrow().getRole());

    Event rawDraft = new Event("E-RAW", "U-ORG-1", "RawDraft");
    db.eventRepository().save(rawDraft);
    assertEquals(
        EventStatus.DRAFT, db.eventRepository().findById("E-RAW").orElseThrow().getStatus());
    rawDraft.transitStatus(EventStatus.CANCELED);
    db.eventRepository().save(rawDraft);
    assertEquals(
        EventStatus.CANCELED, db.eventRepository().findById("E-RAW").orElseThrow().getStatus());

    Event activeSale =
        buildPublishedEvent("E-ACT", "Rock Symphony", NOW.minusHours(2), NOW.plusDays(3));
    Event upcomingSale =
        buildPublishedEvent("E-UP", "Jazz Future", NOW.plusHours(4), NOW.plusDays(6));
    db.eventRepository().save(activeSale);
    db.eventRepository().save(upcomingSale);

    assertEquals(
        2, db.eventRepository().searchPublished(EventSearchCriteria.allPublished()).size());
    EventSearchCriteria onSaleOnly = new EventSearchCriteria("", null, null, null, false);
    List<Event> activeOnly = db.eventRepository().searchPublished(onSaleOnly);
    assertEquals(1, activeOnly.size());
    assertEquals("E-ACT", activeOnly.get(0).getEventId());

    EventSearchCriteria jazzFilter =
        new EventSearchCriteria("jazz", null, null, RemainingStatus.AMPLE, true);
    assertEquals(1, db.eventRepository().searchPublished(jazzFilter).size());
  }

  @Test
  public void orderTicketAndWaitlistEnforceMutualExclusionAndAllowSeatReuseAfterRefund() {
    TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    seedOrganizerParticipantAndPublishedEvent(db);
    Participant secondBuyer =
        new Participant("U-BUY-2", "bob", "hash2", "13800000002", true, NOW);
    db.userRepository().save(secondBuyer);

    Order firstOrder =
        new Order(
            "O-1", "U-BUY-1", "E-PUB", OrderMode.BUY, Money.of("100.00"), NOW, NOW.plusMinutes(15));
    db.orderRepository().save(firstOrder);
    assertTrue(db.orderRepository().findPendingOrderByUserAndEvent("U-BUY-1", "E-PUB").isPresent());

    Order dupPending =
        new Order(
            "O-DUP",
            "U-BUY-1",
            "E-PUB",
            OrderMode.BUY,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    assertThrows(RuleViolationException.class, () -> db.orderRepository().save(dupPending));
    assertTrue(db.orderRepository().findById("O-DUP").isEmpty());

    assertTrue(db.orderRepository().findExpiredPendingOrders(NOW.plusMinutes(14)).isEmpty());
    assertEquals(1, db.orderRepository().findExpiredPendingOrders(NOW.plusMinutes(15)).size());

    firstOrder.markPaid("TXN-1", NOW.plusMinutes(1));
    db.orderRepository().save(firstOrder);
    Ticket firstTicket = Ticket.issueForPaidOrder("T-1", firstOrder, "A-01", "QR-001", NOW);
    db.ticketRepository().save(firstTicket);

    Order secondOrder =
        new Order(
            "O-2", "U-BUY-2", "E-PUB", OrderMode.BUY, Money.of("100.00"), NOW, NOW.plusMinutes(15));
    secondOrder.markPaid("TXN-2", NOW.plusMinutes(2));
    db.orderRepository().save(secondOrder);

    Ticket collidingSeat =
        Ticket.issueForPaidOrder("T-SEAT-DUP", secondOrder, "A-01", "QR-002", NOW);
    assertThrows(RuleViolationException.class, () -> db.ticketRepository().save(collidingSeat));
    assertTrue(db.ticketRepository().findById("T-SEAT-DUP").isEmpty());
    Ticket collidingQr = Ticket.issueForPaidOrder("T-QR-DUP", secondOrder, "A-02", "QR-001", NOW);
    assertThrows(RuleViolationException.class, () -> db.ticketRepository().save(collidingQr));
    assertTrue(db.ticketRepository().findById("T-QR-DUP").isEmpty());
    assertEquals("A-01", db.ticketRepository().findById("T-1").orElseThrow().getSeatNumber());

    firstTicket.transitState(TicketStatus.REFUNDED);
    db.ticketRepository().save(firstTicket);
    Ticket reallocatedSeat = Ticket.issueForPaidOrder("T-2", secondOrder, "A-01", "QR-002", NOW);
    db.ticketRepository().save(reallocatedSeat);
    assertEquals(
        TicketStatus.REFUNDED,
        db.ticketRepository().findByQrCode("QR-001").orElseThrow().getStatus());
    assertEquals(
        TicketStatus.UNUSED,
        db.ticketRepository().findByQrCode("QR-002").orElseThrow().getStatus());

    verifyWaitlistFifoAndDuplicateGuard(db);
  }

  @Test
  public void governanceRepositoriesAndTransactionalRollbackPreserveAtomicity_ac12() {
    TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    seedOrganizerParticipantAndPublishedEvent(db);

    assertEquals(
        DomainConstants.DEFAULT_COMMISSION_RATE,
        db.settlementRepository().getCurrentRule().getCommissionRate());
    PlatformRule customRule =
        new PlatformRule(
            "R-2026",
            new BigDecimal("0.10"),
            new BigDecimal("0.06"),
            new BigDecimal("0.18"),
            DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
            NOW);
    db.settlementRepository().saveCurrentRule(customRule);
    assertEquals(customRule, db.settlementRepository().getCurrentRule());

    Comment c1 = new Comment("C-1", "E-PUB", "U-BUY-1", "alice", "Great concert!", NOW);
    assertThrows(
        InvalidStateTransitionException.class, () -> db.commentRepository().save(c1));
    assertTrue(db.commentRepository().findByEventId("E-PUB").isEmpty());

    EventSettlement settlement =
        new EventSettlement(
            "S-1", "E-PUB", "U-ORG-1", Money.ZERO, Money.ZERO, Money.of("150.00"), NOW);
    assertThrows(
        InvalidStateTransitionException.class,
        () -> db.settlementRepository().saveSettlement(settlement));

    Event concluded = db.eventRepository().findById("E-PUB").orElseThrow();
    concluded.transitStatus(EventStatus.FINISHED);
    db.eventRepository().save(concluded);

    db.commentRepository().save(c1);
    Comment overwriteAttempt = new Comment("C-1", "E-PUB", "U-BUY-1", "alice", "Tampered", NOW);
    assertThrows(RuleViolationException.class, () -> db.commentRepository().save(overwriteAttempt));
    Comment loadedComment = db.commentRepository().findByEventId("E-PUB").get(0);
    assertEquals("Great concert!", loadedComment.getContent());
    assertEquals("alice", loadedComment.getAuthorUsername());
    assertEquals(NOW, loadedComment.getCreatedAt());

    db.settlementRepository().saveSettlement(settlement);
    EventSettlement loadedSettlement =
        db.settlementRepository().findSettlementByEventId("E-PUB").orElseThrow();
    assertEquals(Money.of("-150.00"), loadedSettlement.getNetIncome());
    assertEquals(Money.of("150.00"), loadedSettlement.getPenaltyAmount());
    EventSettlement dupSettlement =
        new EventSettlement(
            "S-2", "E-PUB", "U-ORG-1", Money.of("100.00"), Money.of("10.00"), Money.ZERO, NOW);
    assertThrows(
        RuleViolationException.class,
        () -> db.settlementRepository().saveSettlement(dupSettlement));
    assertEquals(
        "S-1",
        db.settlementRepository().findSettlementByEventId("E-PUB").orElseThrow().getSettlementId());

    verifyAuditLogAppendOnlyAndRollback(db);
  }

  private static void verifyAuditLogAppendOnlyAndRollback(TicketDatabase db) {
    AuditLog log1 =
        new AuditLog(
            "L-1",
            "U-ORG-1",
            UserRole.ORGANIZER,
            AuditAction.EVENT_CREATE,
            "E-PUB",
            NOW,
            "Created");
    AuditLog log2 =
        new AuditLog(
            "L-2",
            "U-ADM-1",
            UserRole.ADMIN,
            AuditAction.ADMIN_QUERY_SENSITIVE,
            "E-PUB",
            NOW.plusNanos(50_000_000L),
            "Queried");
    db.auditLogRepository().append(log1);
    db.auditLogRepository().append(log2);
    assertThrows(RuleViolationException.class, () -> db.auditLogRepository().append(log1));
    List<AuditLog> queriedLogs = db.auditLogRepository().query(null);
    assertEquals(List.of(log2, log1), queriedLogs);
    assertEquals(AuditAction.ADMIN_QUERY_SENSITIVE, queriedLogs.get(0).getActionType());
    assertEquals("Queried", queriedLogs.get(0).getResult());
    assertEquals(NOW.plusNanos(50_000_000L), queriedLogs.get(0).getTimestamp());
    assertEquals(
        List.of(log2),
        db.auditLogRepository()
            .query(new AuditLogFilter(null, null, "U-ADM-1", AuditAction.ADMIN_QUERY_SENSITIVE)));

    assertThrows(
        RuleViolationException.class,
        () ->
            db.transactionManager()
                .runInTransaction(
                    () -> {
                      Participant rolledBackUser =
                          new Participant("U-RB", "tempuser", "h", "13500000000", true, NOW);
                      db.userRepository().save(rolledBackUser);
                      db.auditLogRepository().append(log1);
                    }));
    assertTrue(db.userRepository().findById("U-RB").isEmpty());
    assertEquals(2, db.auditLogRepository().query(AuditLogFilter.all()).size());
  }

  private static void verifyWaitlistFifoAndDuplicateGuard(TicketDatabase db) {
    Participant p3 = new Participant("U-BUY-3", "carol", "h3", "13800000003", true, NOW);
    db.userRepository().save(p3);
    Order wOrder1 =
        new Order(
            "O-W1",
            "U-BUY-1",
            "E-PUB",
            OrderMode.WAITLIST,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    wOrder1.markPaid("TXN-W1", NOW);
    Order wOrder2 =
        new Order(
            "O-W2",
            "U-BUY-3",
            "E-PUB",
            OrderMode.WAITLIST,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    wOrder2.markPaid("TXN-W2", NOW);
    db.orderRepository().save(wOrder1);
    db.orderRepository().save(wOrder2);

    int q1 = db.waitlistRepository().nextQueueNumber("E-PUB");
    assertEquals(1, q1);
    WaitlistEntry w1 =
        new WaitlistEntry("W-1", "O-W1", "U-BUY-1", "E-PUB", q1, WaitlistStatus.WAITING, NOW);
    db.waitlistRepository().save(w1);

    int q2 = db.waitlistRepository().nextQueueNumber("E-PUB");
    assertEquals(2, q2);
    WaitlistEntry w2 =
        new WaitlistEntry("W-2", "O-W2", "U-BUY-3", "E-PUB", q2, WaitlistStatus.WAITING, NOW);
    db.waitlistRepository().save(w2);
    assertEquals(List.of(w1, w2), db.waitlistRepository().findActiveQueueByEventOrdered("E-PUB"));

    Order wOrderDup =
        new Order(
            "O-WDUP",
            "U-BUY-1",
            "E-PUB",
            OrderMode.WAITLIST,
            Money.of("100.00"),
            NOW,
            NOW.plusMinutes(15));
    wOrderDup.markPaid("TXN-WDUP", NOW);
    db.orderRepository().save(wOrderDup);
    WaitlistEntry duplicateUserWaiting =
        new WaitlistEntry("W-DUP", "O-WDUP", "U-BUY-1", "E-PUB", 3, WaitlistStatus.WAITING, NOW);
    assertThrows(
        RuleViolationException.class, () -> db.waitlistRepository().save(duplicateUserWaiting));
    assertEquals(2, db.waitlistRepository().findActiveQueueByEventOrdered("E-PUB").size());
  }

  private static void runConcurrentRefunds(
      MockEscrowPaymentGateway gateway, String orderId, Money refundAmount, int threads)
      throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    try {
      CountDownLatch ready = new CountDownLatch(threads);
      CountDownLatch start = new CountDownLatch(1);
      List<Callable<Boolean>> tasks = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        tasks.add(
            () -> {
              ready.countDown();
              start.await();
              return gateway.refund(orderId, refundAmount);
            });
      }
      List<Future<Boolean>> futures = new ArrayList<>();
      for (Callable<Boolean> task : tasks) {
        futures.add(pool.submit(task));
      }
      ready.await();
      start.countDown();
      for (Future<Boolean> future : futures) {
        assertTrue(future.get());
      }
    } finally {
      pool.shutdownNow();
    }
  }

  private static void seedOrganizerParticipantAndPublishedEvent(TicketDatabase db) {
    Organizer org =
        new Organizer("U-ORG-1", "org1", "hash", "13900000000", true, 0, Money.ZERO);
    Participant buyer =
        new Participant("U-BUY-1", "alice", "hash", "13800000000", true, NOW.minusDays(1));
    db.userRepository().save(org);
    db.userRepository().save(buyer);
    db.eventRepository()
        .save(buildPublishedEvent("E-PUB", "Main Show", NOW.minusHours(1), NOW.plusDays(5)));
  }

  private static Event buildPublishedEvent(
      String eventId, String title, LocalDateTime saleStart, LocalDateTime eventTime) {
    Event event = new Event(eventId, "U-ORG-1", title);
    event.applyDraft(
        EventDraftCommand.standard(
            title,
            eventTime,
            saleStart,
            Money.of("100.00"),
            10,
            new EventDetail(
                title + " live performance",
                List.of("https://img.example/1.png", "https://img.example/2.png?a=1&b=2"),
                "https://vid.example/trailer.mp4",
                "Informed consent required",
                "Zone A")));
    event.submitForReview(PlatformRule.defaultRule(NOW));
    event.transitStatus(EventStatus.PUBLISHED);
    return event;
  }
}
