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
import java.time.LocalDateTime;
import java.util.List;
import org.junit.Test;

/**
 * Deterministic single-factor persistence round-trip and corrupted-column rejection tests for
 * {@link EntityMappers}.
 */
public class EntityMapperAndIntegrityTest {
  private static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 1, 10, 0);

  @Test
  public void lengthPrefixedListEncodingHandlesDelimitersAndRejectsSingleFactorCorruption() {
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
        ValidationException.class, () -> EntityMappers.decodeStringList("x1:a", "nonDigitLen"));
    assertThrows(
        ValidationException.class, () -> EntityMappers.decodeStringList("10:short", "truncated"));
  }

  @Test
  public void entityMappersRoundTripAllEventOrderAndTicketStatusesLosslessly() {
    for (EventStatus status : EventStatus.values()) {
      Event original = buildValidEventForStatus(status);
      Event restored = EntityMappers.toDomain(EntityMappers.toEntity(original));
      assertEquals(original.toSnapshot(), restored.toSnapshot());
    }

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
      Order restored = EntityMappers.toDomain(EntityMappers.toEntity(original));
      assertEquals(original.getStatus(), restored.getStatus());
      assertEquals(original.getTransactionId(), restored.getTransactionId());
      assertEquals(original.getAmount(), restored.getAmount());
    }

    for (TicketStatus status : TicketStatus.values()) {
      boolean hasSeat =
          status == TicketStatus.UNUSED
              || status == TicketStatus.CHECKED_IN
              || status == TicketStatus.EXPIRED;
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
    }
  }

  @Test
  public void entityMappersRejectSingleFactorCorruptedDatabaseColumns() {
    UserEntity unverifiedInspector =
        new UserEntity(
            "U-BAD-INSP",
            new UserEntity.AccountColumns("gate", "hash", "13800000000", "INSPECTOR", false),
            new UserEntity.ProfileColumns(null, 0, null, "DEV-1", ""));
    assertThrows(ValidationException.class, () -> EntityMappers.toDomain(unverifiedInspector));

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
