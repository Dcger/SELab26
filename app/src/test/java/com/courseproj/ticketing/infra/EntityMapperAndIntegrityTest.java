package com.courseproj.ticketing.infra;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.infra.db.EntityMappers;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import com.courseproj.ticketing.infra.db.entity.UserEntity;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSnapshot;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.OrderStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.model.WaitlistStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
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
    UserEntity unverifiedInspector =
        new UserEntity(
            "U-BAD-INSP",
            new UserEntity.AccountColumns("gate", "hash", "13800000000", "INSPECTOR", false),
            new UserEntity.ProfileColumns(null, 0, null, "DEV-1", ""));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(unverifiedInspector));

    UserEntity pollutedParticipant =
        new UserEntity(
            "U-DIRTY-PART",
            new UserEntity.AccountColumns("alice", "hash", "13800000000", "PARTICIPANT", true),
            new UserEntity.ProfileColumns(BASE.toString(), 2, null, null, null));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(pollutedParticipant));

    UserEntity pollutedOrganizer =
        new UserEntity(
            "U-DIRTY-ORG",
            new UserEntity.AccountColumns("org", "hash", "13800000000", "ORGANIZER", true),
            new UserEntity.ProfileColumns(BASE.toString(), 0, "0.00", null, null));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(pollutedOrganizer));

    UserEntity pollutedInspector =
        new UserEntity(
            "U-DIRTY-INSP",
            new UserEntity.AccountColumns("gate", "hash", "13800000000", "INSPECTOR", true),
            new UserEntity.ProfileColumns(null, 1, null, "DEV-1", ""));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(pollutedInspector));

    UserEntity pollutedAdmin =
        new UserEntity(
            "U-DIRTY-ADM",
            new UserEntity.AccountColumns("root", "hash", "13800000000", "ADMIN", true),
            new UserEntity.ProfileColumns(null, 0, null, "STRAY-DEV", null));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(pollutedAdmin));

    UserEntity unknownRole =
        new UserEntity(
            "U-BAD-ROLE",
            new UserEntity.AccountColumns("u1", "hash", "13800000000", "SUPERUSER", true),
            new UserEntity.ProfileColumns(null, 0, null, null, null));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(unknownRole));

    EventEntity strayDetailOnEmptyDraft =
        new EventEntity(
            "E-BAD-DET",
            "U-ORG-1",
            new EventEntity.ScheduleColumns("Draft", null, null, "0.00", "DRAFT"),
            new EventEntity.InventoryColumns(0, 0, 0, 0, 0, false),
            new EventEntity.GovernanceColumns(false, "", "0.085", "0.050", "0.150", "0.00"),
            new EventEntity.DetailColumns(false, "StrayDesc", null, null, null, null));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(strayDetailOnEmptyDraft));

    OrderEntity badTimestampOrder =
        new OrderEntity(
            "O-BAD-TS",
            "U-1",
            "E-1",
            new OrderEntity.PaymentColumns(
                "BUY", "100.00", "PENDING", "NOT-A-DATE", BASE.plusMinutes(15).toString(), null));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(badTimestampOrder));

    TicketEntity unpaidCredentialMismatch =
        new TicketEntity(
            "T-BAD-CRED",
            "O-1",
            "E-1",
            "U-1",
            new TicketEntity.CredentialColumns(null, null, BASE.toString(), "100.00", "UNUSED"));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(unpaidCredentialMismatch));

    EventSettlementEntity tamperedNetSettlement =
        new EventSettlementEntity(
            "S-TAMPER",
            "E-1",
            "U-ORG-1",
            "1000.00",
            "85.00",
            "0.00",
            "999.99",
            BASE.toString());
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
      assertEquals("2026-12-01T10:00:00.123456789", entity.getPayment().getCreatedAt());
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
                  .status(status)
                  .build());
      Ticket restored = EntityMappers.toDomain(EntityMappers.toEntity(original));
      assertEquals(original.getStatus(), restored.getStatus());
      assertEquals(original.getSeatNumber(), restored.getSeatNumber());
      assertEquals(original.getQrCode(), restored.getQrCode());
      assertEquals(original.getPaidAmount(), restored.getPaidAmount());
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
    assertEquals("2026-12-01T10:00:00.000000000", seatlessEntity.getCredential().getPurchaseTime());
    Ticket restoredSeatless = EntityMappers.toDomain(seatlessEntity);
    assertEquals(TicketStatus.REFUNDED, restoredSeatless.getStatus());
    assertEquals(null, restoredSeatless.getSeatNumber());
    assertEquals(null, restoredSeatless.getQrCode());
    assertEquals(Money.of("88.50"), restoredSeatless.getPaidAmount());

    for (WaitlistStatus wlStatus : WaitlistStatus.values()) {
      WaitlistEntry original =
          new WaitlistEntry("W-" + wlStatus.name(), "O-W", "U-1", "E-1", 3, wlStatus, BASE);
      WaitlistEntry restored = EntityMappers.toDomain(EntityMappers.toEntity(original));
      assertEquals(original.getStatus(), restored.getStatus());
      assertEquals(original.getQueueNumber(), restored.getQueueNumber());
      assertEquals(original.getCreatedAt(), restored.getCreatedAt());
    }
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
