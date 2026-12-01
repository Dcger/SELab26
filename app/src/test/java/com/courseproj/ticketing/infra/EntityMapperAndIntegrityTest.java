package com.courseproj.ticketing.infra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.sqlite.db.SupportSQLiteDatabase;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.infra.db.EntityMappers;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketingRoomDatabase;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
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
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/**
 * Deterministic single-factor persistence round-trip and corrupted-column rejection tests for
 * {@link EntityMappers}.
 */
public class EntityMapperAndIntegrityTest {
  private static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 1, 10, 0, 0, 123_456_789);

  @Test
  public void lengthPrefixedListEncodingHandlesDelimitersOverflowAndSingleFactorCorruption() {
    List<String> trickyItems = List.of("a:b;c,d", "", "123:456\nline2", "\u3000unicode");
    String encoded = EntityMappers.encodeStringList(trickyItems);
    assertEquals(trickyItems, EntityMappers.decodeStringList(encoded, "tricky"));
    assertEquals(List.of(), EntityMappers.decodeStringList("", "empty"));
    assertEquals(List.of(), EntityMappers.decodeStringList(null, "null"));

    assertThrows(
        ValidationException.class, () -> EntityMappers.decodeStringList("abc", "missingColon"));
    assertThrows(
        ValidationException.class, () -> EntityMappers.decodeStringList(":val", "emptyLen"));
    assertThrows(
        ValidationException.class, () -> EntityMappers.decodeStringList("-1:a", "negativeLen"));
    assertThrows(
        ValidationException.class, () -> EntityMappers.decodeStringList("x1:a", "nonDigitLen"));
    assertThrows(
        ValidationException.class, () -> EntityMappers.decodeStringList("10:short", "truncated"));
    assertThrows(
        ValidationException.class,
        () -> EntityMappers.decodeStringList("2147483647:a", "intMaxTruncated"));
    assertThrows(
        ValidationException.class,
        () -> EntityMappers.decodeStringList("99999999999999:a", "longDigitOverflow"));
  }

  @Test
  public void entityMappersRoundTripAllBoundaryEventOrderTicketAndWaitlistStatesLosslessly() {
    Event rawDraft = new Event("E-RAW-DRAFT", "U-ORG-1", "RawDraft");
    Event restoredRaw = EntityMappers.toDomain(EntityMappers.toEntity(rawDraft));
    assertEquals(rawDraft.toSnapshot(), restoredRaw.toSnapshot());
    rawDraft.transitStatus(EventStatus.CANCELED);
    Event restoredCanceledRaw = EntityMappers.toDomain(EntityMappers.toEntity(rawDraft));
    assertEquals(rawDraft.toSnapshot(), restoredCanceledRaw.toSnapshot());

    for (EventStatus status : EventStatus.values()) {
      Event original = buildValidEventForStatus(status);
      Event restored = EntityMappers.toDomain(EntityMappers.toEntity(original));
      assertEquals(original.toSnapshot(), restored.toSnapshot());
    }

    Event complexPublished =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-COMPLEX-PUB")
                .organizerId("U-ORG-1")
                .title("RealNameDelayed")
                .eventTime(BASE.plusDays(8))
                .saleStartTime(BASE)
                .price(Money.of("199.90"))
                .maxCapacity(50)
                .soldCount(12)
                .reservedCount(3)
                .status(EventStatus.PUBLISHED)
                .eventDelayCount(2)
                .accruedPenalty(Money.of("999.50"))
                .requireRealName(true)
                .thirdPartyAuthApi("https://verify.org.example/api")
                .rateSnapshots(
                    new BigDecimal("0.11"), new BigDecimal("0.07"), new BigDecimal("0.19"))
                .detail(new EventDetail("Desc", List.of("p1.png"), "v1.mp4", "Consent", "VIP"))
                .build());
    assertEquals(
        complexPublished.toSnapshot(),
        EntityMappers.toDomain(EntityMappers.toEntity(complexPublished)).toSnapshot());

    Event canceledPublished =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-CANCEL-PUB")
                .organizerId("U-ORG-1")
                .title("CanceledAfterSales")
                .eventTime(BASE.plusDays(5))
                .saleStartTime(BASE)
                .price(Money.of("100.00"))
                .maxCapacity(20)
                .canceledSoldCount(6)
                .canceledFromPublished(true)
                .accruedPenalty(Money.of("300.00"))
                .status(EventStatus.CANCELED)
                .detail(new EventDetail("Desc", List.of(), "", "Consent", "Hall"))
                .build());
    assertEquals(
        canceledPublished.toSnapshot(),
        EntityMappers.toDomain(EntityMappers.toEntity(canceledPublished)).toSnapshot());

    Event finishedWithLingeringReserve =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId("E-FIN-RES")
                .organizerId("U-ORG-1")
                .title("FinishedShow")
                .eventTime(BASE.plusDays(2))
                .saleStartTime(BASE)
                .price(Money.of("100.00"))
                .maxCapacity(10)
                .soldCount(9)
                .reservedCount(1)
                .status(EventStatus.FINISHED)
                .detail(new EventDetail("Desc", List.of(), "", "Consent", "Hall"))
                .build());
    assertEquals(
        finishedWithLingeringReserve.toSnapshot(),
        EntityMappers.toDomain(EntityMappers.toEntity(finishedWithLingeringReserve)).toSnapshot());

    verifyOrderTicketAndWaitlistRoundTrips();
  }

  @Test
  public void entityMappersRejectSingleFactorCorruptedDatabaseColumns() {
    UserEntity unverifiedInspector = new UserEntity();
    unverifiedInspector.userId = "U-BAD-INSP";
    unverifiedInspector.username = "gate";
    unverifiedInspector.passwordHash = "hash";
    unverifiedInspector.phone = "13800000000";
    unverifiedInspector.role = "INSPECTOR";
    unverifiedInspector.inspectorDeviceId = "DEV-1";
    unverifiedInspector.inspectorAuthorizedEvents = "";
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(unverifiedInspector));

    UserEntity pollutedParticipant = new UserEntity();
    pollutedParticipant.userId = "U-DIRTY-PART";
    pollutedParticipant.username = "alice";
    pollutedParticipant.passwordHash = "hash";
    pollutedParticipant.phone = "13800000000";
    pollutedParticipant.role = "PARTICIPANT";
    pollutedParticipant.realNameVerified = true;
    pollutedParticipant.registeredAt = BASE.toString();
    pollutedParticipant.organizerDelayCount = 2;
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(pollutedParticipant));

    UserEntity pollutedOrganizer = new UserEntity();
    pollutedOrganizer.userId = "U-DIRTY-ORG";
    pollutedOrganizer.username = "org";
    pollutedOrganizer.passwordHash = "hash";
    pollutedOrganizer.phone = "13800000000";
    pollutedOrganizer.role = "ORGANIZER";
    pollutedOrganizer.realNameVerified = true;
    pollutedOrganizer.registeredAt = BASE.toString();
    pollutedOrganizer.organizerSettledIncome = "0.00";
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(pollutedOrganizer));

    UserEntity pollutedInspector = new UserEntity();
    pollutedInspector.userId = "U-DIRTY-INSP";
    pollutedInspector.username = "gate";
    pollutedInspector.passwordHash = "hash";
    pollutedInspector.phone = "13800000000";
    pollutedInspector.role = "INSPECTOR";
    pollutedInspector.realNameVerified = true;
    pollutedInspector.organizerDelayCount = 1;
    pollutedInspector.inspectorDeviceId = "DEV-1";
    pollutedInspector.inspectorAuthorizedEvents = "";
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(pollutedInspector));

    UserEntity pollutedAdmin = new UserEntity();
    pollutedAdmin.userId = "U-DIRTY-ADM";
    pollutedAdmin.username = "root";
    pollutedAdmin.passwordHash = "hash";
    pollutedAdmin.phone = "13800000000";
    pollutedAdmin.role = "ADMIN";
    pollutedAdmin.realNameVerified = true;
    pollutedAdmin.inspectorDeviceId = "STRAY-DEV";
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(pollutedAdmin));

    UserEntity unknownRole = new UserEntity();
    unknownRole.userId = "U-BAD-ROLE";
    unknownRole.username = "u1";
    unknownRole.passwordHash = "hash";
    unknownRole.phone = "13800000000";
    unknownRole.role = "SUPERUSER";
    unknownRole.realNameVerified = true;
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(unknownRole));
  }

  @Test
  public void rejectsCorruptOrderOrTicketRows() {
    EventEntity strayDetailOnEmptyDraft = new EventEntity();
    strayDetailOnEmptyDraft.eventId = "E-BAD-DET";
    strayDetailOnEmptyDraft.organizerId = "U-ORG-1";
    strayDetailOnEmptyDraft.title = "Draft";
    strayDetailOnEmptyDraft.price = "0.00";
    strayDetailOnEmptyDraft.status = "DRAFT";
    strayDetailOnEmptyDraft.thirdPartyAuthApi = "";
    strayDetailOnEmptyDraft.commissionRateSnapshot = "0.085";
    strayDetailOnEmptyDraft.delayPenaltyRateSnapshot = "0.050";
    strayDetailOnEmptyDraft.cancelPenaltyRateSnapshot = "0.150";
    strayDetailOnEmptyDraft.accruedPenalty = "0.00";
    strayDetailOnEmptyDraft.description = "StrayDesc";
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(strayDetailOnEmptyDraft));

    OrderEntity badTimestampOrder = new OrderEntity();
    badTimestampOrder.orderId = "O-BAD-TS";
    badTimestampOrder.userId = "U-1";
    badTimestampOrder.eventId = "E-1";
    badTimestampOrder.mode = "BUY";
    badTimestampOrder.amount = "100.00";
    badTimestampOrder.status = "PENDING";
    badTimestampOrder.createdAt = "NOT-A-DATE";
    badTimestampOrder.expiresAt = BASE.plusMinutes(15).toString();
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(badTimestampOrder));

    TicketEntity unpaidCredentialMismatch = new TicketEntity();
    unpaidCredentialMismatch.ticketId = "T-BAD-CRED";
    unpaidCredentialMismatch.orderId = "O-1";
    unpaidCredentialMismatch.eventId = "E-1";
    unpaidCredentialMismatch.userId = "U-1";
    unpaidCredentialMismatch.purchaseTime = BASE.toString();
    unpaidCredentialMismatch.paidAmount = "100.00";
    unpaidCredentialMismatch.status = "UNUSED";
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(unpaidCredentialMismatch));

    EventSettlementEntity tamperedNetSettlement = new EventSettlementEntity();
    tamperedNetSettlement.settlementId = "S-TAMPER";
    tamperedNetSettlement.eventId = "E-1";
    tamperedNetSettlement.organizerId = "U-ORG-1";
    tamperedNetSettlement.grossSales = "1000.00";
    tamperedNetSettlement.commissionAmount = "85.00";
    tamperedNetSettlement.penaltyAmount = "0.00";
    tamperedNetSettlement.netIncome = "999.99";
    tamperedNetSettlement.settledAt = BASE.toString();
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(tamperedNetSettlement));
  }

  private static void verifyOrderTicketAndWaitlistRoundTrips() {
    for (OrderStatus status : OrderStatus.values()) {
      String txn =
          (status == OrderStatus.PAID || status == OrderStatus.REFUNDED) ? "TXN-OK" : null;
      Order original =
          Order.rehydrate(
              Order.PersistedState.builder()
                  .orderId("O-" + status.name())
                  .userId("U-1")
                  .eventId("E-1")
                  .mode(OrderMode.BUY)
                  .amount(Money.of("88.50"))
                  .status(status)
                  .createdAt(BASE)
                  .expiresAt(BASE.plusMinutes(15))
                  .transactionId(txn)
                  .build());
      OrderEntity entity = EntityMappers.toEntity(original);
      assertEquals("2026-12-01T10:00:00.123456789", entity.createdAt);
      Order restored = EntityMappers.toDomain(entity);
      assertEquals(original.getUserId(), restored.getUserId());
      assertEquals(original.getEventId(), restored.getEventId());
      assertEquals(original.getMode(), restored.getMode());
      assertEquals(original.getAmount(), restored.getAmount());
      assertEquals(original.getStatus(), restored.getStatus());
      assertEquals(original.getTransactionId(), restored.getTransactionId());
      assertEquals(original.getCreatedAt(), restored.getCreatedAt());
      assertEquals(original.getExpiresAt(), restored.getExpiresAt());
    }

    for (TicketStatus status : TicketStatus.values()) {
      boolean hasSeat =
          status == TicketStatus.UNUSED
              || status == TicketStatus.CHECKED_IN
              || status == TicketStatus.EXPIRED
              || status == TicketStatus.REFUNDED;
      Money refund =
          status == TicketStatus.REFUNDED
              ? Money.of("70.00")
              : (status == TicketStatus.WAITLIST_REFUNDED ? Money.of("88.50") : null);
      Ticket original =
          Ticket.rehydrate(
              Ticket.PersistedState.builder()
                  .ticketId("T-" + status.name())
                  .orderId("O-1")
                  .eventId("E-1")
                  .userId("U-1")
                  .seatNumber(hasSeat ? "B-12" : null)
                  .qrCode(hasSeat ? "QR-" + status.name() : null)
                  .purchaseTime(BASE)
                  .paidAmount(Money.of("88.50"))
                  .refundedAmount(refund)
                  .status(status)
                  .build());
      Ticket restored = EntityMappers.toDomain(EntityMappers.toEntity(original));
      assertEquals(original.getStatus(), restored.getStatus());
      assertEquals(original.getSeatNumber(), restored.getSeatNumber());
      assertEquals(original.getQrCode(), restored.getQrCode());
      assertEquals(original.getPaidAmount(), restored.getPaidAmount());
      assertEquals(original.getRefundedAmount(), restored.getRefundedAmount());
      assertEquals(original.getRefundFee(), restored.getRefundFee());
      assertEquals(original.getPurchaseTime(), restored.getPurchaseTime());
    }

    verifySeatlessRefundedAndWaitlistRoundTrips();
  }

  private static void verifySeatlessRefundedAndWaitlistRoundTrips() {
    Ticket seatlessRefunded =
        Ticket.rehydrate(
            Ticket.PersistedState.builder()
                .ticketId("T-REFUNDED-WAITLIST")
                .orderId("O-WL")
                .eventId("E-1")
                .userId("U-1")
                .seatNumber(null)
                .qrCode(null)
                .purchaseTime(LocalDateTime.of(2026, 12, 1, 10, 0))
                .paidAmount(Money.of("88.50"))
                .status(TicketStatus.REFUNDED)
                .build());
    TicketEntity seatlessEntity = EntityMappers.toEntity(seatlessRefunded);
    assertEquals("2026-12-01T10:00:00.000000000", seatlessEntity.purchaseTime);
    Ticket restoredSeatless = EntityMappers.toDomain(seatlessEntity);
    assertEquals(TicketStatus.REFUNDED, restoredSeatless.getStatus());
    assertEquals(null, restoredSeatless.getSeatNumber());
    assertEquals(null, restoredSeatless.getQrCode());
    assertEquals(Money.of("88.50"), restoredSeatless.getPaidAmount());
    assertEquals(Money.of("88.50"), restoredSeatless.getRefundedAmount());
    assertEquals(Money.ZERO, restoredSeatless.getRefundFee());

    for (WaitlistStatus wlStatus : WaitlistStatus.values()) {
      WaitlistEntry original =
          new WaitlistEntry("W-" + wlStatus.name(), "O-W", "U-1", "E-1", 3, wlStatus, BASE);
      WaitlistEntry restored = EntityMappers.toDomain(EntityMappers.toEntity(original));
      assertEquals(original.getStatus(), restored.getStatus());
      assertEquals(original.getQueueNumber(), restored.getQueueNumber());
      assertEquals(original.getCreatedAt(), restored.getCreatedAt());
    }
  }

  @Test
  public void nonDestructiveMigrationsCrossTableRefundSymmetryAndRateLockGuards()
      throws IOException {
    verifyRoomMigrationsAndV2Backfill();
    verifyCrossTableRefundGuardsAndPendingReviewRateLock();
  }

  private static void verifyRoomMigrationsAndV2Backfill() throws IOException {
    Path dbSourcePath =
        Paths.get("src/main/java/com/courseproj/ticketing/infra/db/TicketingRoomDatabase.java");
    if (!Files.exists(dbSourcePath)) {
      dbSourcePath = Paths.get("app").resolve(dbSourcePath);
    }
    String dbSource = new String(Files.readAllBytes(dbSourcePath), StandardCharsets.UTF_8);
    assertFalse(dbSource.contains("fallbackToDestructiveMigration"));
    assertTrue(dbSource.contains("version = 4"));
    assertTrue(dbSource.contains("addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)"));

    List<String> sqlStatements = new ArrayList<>();
    SupportSQLiteDatabase recorder =
        (SupportSQLiteDatabase)
            Proxy.newProxyInstance(
                SupportSQLiteDatabase.class.getClassLoader(),
                new Class<?>[] {SupportSQLiteDatabase.class},
                (proxy, method, args) -> {
                  if ("execSQL".equals(method.getName()) && args != null && args.length > 0) {
                    sqlStatements.add(String.valueOf(args[0]));
                  }
                  return null;
                });
    TicketingRoomDatabase.MIGRATION_1_2.migrate(recorder);
    TicketingRoomDatabase.MIGRATION_2_3.migrate(recorder);
    TicketingRoomDatabase.MIGRATION_3_4.migrate(recorder);
    assertEquals(6, sqlStatements.size());
    assertTrue(sqlStatements.get(2).contains("ALTER TABLE `tickets` ADD COLUMN `refunded_amount`"));
    assertTrue(sqlStatements.get(3).contains("SELECT o.`refunded_amount` FROM `orders` o"));
    assertTrue(sqlStatements.get(4).contains("CREATE TABLE IF NOT EXISTS `runtime_state`"));
    assertTrue(sqlStatements.get(5).contains("SELECT 'demo_seed_complete', 'true'"));
  }

  private static void verifyCrossTableRefundGuardsAndPendingReviewRateLock() {
    InMemoryTicketDatabase db = new InMemoryTicketDatabase();
    Organizer org =
        new Organizer("U-ORG-1", "org1", "H", "13900000001", true, 0, Money.ZERO);
    Participant buyer = new Participant("U-BUY-1", "buy1", "H", "13800000001", true, BASE);
    db.userRepository().save(org);
    db.userRepository().save(buyer);
    db.settlementRepository()
        .saveCurrentRule(
            new PlatformRule(
                "R-ACTIVE",
                new BigDecimal("0.085"),
                new BigDecimal("0.05"),
                new BigDecimal("0.15"),
                "48:0.05",
                BASE));

    Event draft = buildValidEventForStatus(EventStatus.DRAFT);
    db.eventRepository().save(draft);
    assertPendingReviewRateBypassBlocked(db, draft, "0.01", "0.05", "0.15");
    assertPendingReviewRateBypassBlocked(db, draft, "0.085", "0.02", "0.15");
    assertPendingReviewRateBypassBlocked(db, draft, "0.085", "0.05", "0.25");
    Event rejected = buildValidEventForStatus(EventStatus.REJECTED);
    db.eventRepository().save(rejected);
    assertPendingReviewRateBypassBlocked(db, rejected, "0.01", "0.05", "0.15");

    Event pub = buildValidEventForStatus(EventStatus.PUBLISHED);
    db.eventRepository().save(pub);
    Order paidOrder = new Order("O-PAID-1", buyer.getUserId(), pub.getEventId(), OrderMode.BUY,
        Money.of("100.00"), BASE, BASE.plusMinutes(15));
    paidOrder.markPaid("TXN-1", BASE);
    db.orderRepository().save(paidOrder);

    Ticket ticket =
        Ticket.issueForPaidOrder("T-1", paidOrder, "A-01", "QR-T-1", BASE);
    ticket.recordRefund(Money.of("95.00"));
    db.ticketRepository().save(ticket);

    // Unmasked verifyTicketUpdateMonotonicity while Order is still PAID
    Ticket tamperedTicket =
        Ticket.rehydrate(
            Ticket.PersistedState.builder()
                .ticketId("T-1")
                .orderId(paidOrder.getOrderId())
                .eventId(pub.getEventId())
                .userId(buyer.getUserId())
                .seatNumber("A-01")
                .qrCode("QR-T-1")
                .purchaseTime(BASE)
                .paidAmount(Money.of("100.00"))
                .refundedAmount(Money.of("80.00"))
                .status(TicketStatus.REFUNDED)
                .build());
    RuleViolationException monoEx =
        assertThrows(
            RuleViolationException.class, () -> db.ticketRepository().save(tamperedTicket));
    assertTrue(monoEx.getMessage().contains("Persisted refundedAmount cannot be altered"));
    assertEquals(
        Money.of("95.00"), db.ticketRepository().findById("T-1").orElseThrow().getRefundedAmount());

    // Reverse cross-table order save mismatch rejected while Order stays PAID
    paidOrder.markPaidOrderRefunded(Money.of("80.00"));
    assertThrows(RuleViolationException.class, () -> db.orderRepository().save(paidOrder));
    assertEquals(
        OrderStatus.PAID,
        db.orderRepository().findById(paidOrder.getOrderId()).orElseThrow().getStatus());

    // Matching 95.00 order save succeeds, and v2->v3 backfill preserves partial 5.00 fee & logs
    Order matchingOrder = db.orderRepository().findById(paidOrder.getOrderId()).orElseThrow();
    matchingOrder.markPaidOrderRefunded(Money.of("95.00"));
    db.orderRepository().save(matchingOrder);
    db.auditLogRepository()
        .append(
            new AuditLog(
                "AUDIT-V2",
                buyer.getUserId(),
                UserRole.PARTICIPANT,
                AuditAction.TICKET_REFUND,
                "T-1",
                BASE,
                "REFUNDED"));
    db.simulateV2ToV3TicketBackfill();
    Ticket backfilled = db.ticketRepository().findById("T-1").orElseThrow();
    assertEquals(Money.of("95.00"), backfilled.getRefundedAmount());
    assertEquals(Money.of("5.00"), backfilled.getRefundFee());
    assertEquals(1, db.auditLogRepository().query(null).size());
  }

  private static void assertPendingReviewRateBypassBlocked(
      InMemoryTicketDatabase db, Event existing, String comm, String delay, String cancel) {
    Event forgedPending =
        Event.rehydrate(
            EventSnapshot.builder()
                .eventId(existing.getEventId())
                .organizerId(existing.getOrganizerId())
                .title(existing.getTitle())
                .eventTime(existing.getEventTime())
                .saleStartTime(existing.getSaleStartTime())
                .price(existing.getPrice())
                .maxCapacity(existing.getMaxCapacity())
                .status(EventStatus.PENDING_REVIEW)
                .rateSnapshots(new BigDecimal(comm), new BigDecimal(delay), new BigDecimal(cancel))
                .detail(existing.getDetail())
                .build());
    assertThrows(RuleViolationException.class, () -> db.eventRepository().save(forgedPending));
    Event stored = db.eventRepository().findById(existing.getEventId()).orElseThrow();
    assertEquals(existing.getStatus(), stored.getStatus());
    assertEquals(
        0,
        existing.getCommissionRateSnapshot().compareTo(stored.getCommissionRateSnapshot()));
  }

  private static Event buildValidEventForStatus(EventStatus status) {
    return Event.rehydrate(
        EventSnapshot.builder()
            .eventId("E-" + status.name())
            .organizerId("U-ORG-1")
            .title("Show " + status.name())
            .eventTime(BASE.plusDays(5))
            .saleStartTime(BASE)
            .price(Money.of("120.00"))
            .maxCapacity(50)
            .status(status)
            .detail(new EventDetail("Desc", List.of("img1.png"), "", "Consent", "Hall 1"))
            .build());
  }
}
