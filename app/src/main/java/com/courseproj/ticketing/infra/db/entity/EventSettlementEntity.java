package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import java.util.Objects;

/**
 * Room SQLite table row for completed per-event financial settlement statements (REQ-014/REQ-015).
 */
@Entity(
    tableName = "event_settlements",
    foreignKeys = {
      @ForeignKey(
          entity = EventEntity.class,
          parentColumns = "event_id",
          childColumns = "event_id",
          onDelete = ForeignKey.RESTRICT),
      @ForeignKey(
          entity = UserEntity.class,
          parentColumns = "user_id",
          childColumns = "organizer_id",
          onDelete = ForeignKey.RESTRICT)
    },
    indices = {@Index(value = {"event_id"}, unique = true), @Index("organizer_id")})
public final class EventSettlementEntity {
  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "settlement_id")
  private final String settlementId;

  @NonNull
  @ColumnInfo(name = "event_id")
  private final String eventId;

  @NonNull
  @ColumnInfo(name = "organizer_id")
  private final String organizerId;

  @NonNull
  @ColumnInfo(name = "gross_sales")
  private final String grossSales;

  @NonNull
  @ColumnInfo(name = "commission_amount")
  private final String commissionAmount;

  @NonNull
  @ColumnInfo(name = "penalty_amount")
  private final String penaltyAmount;

  @NonNull
  @ColumnInfo(name = "net_income")
  private final String netIncome;

  @NonNull
  @ColumnInfo(name = "settled_at")
  private final String settledAt;

  public EventSettlementEntity(
      @NonNull String settlementId,
      @NonNull String eventId,
      @NonNull String organizerId,
      @NonNull String grossSales,
      @NonNull String commissionAmount,
      @NonNull String penaltyAmount,
      @NonNull String netIncome,
      @NonNull String settledAt) {
    this.settlementId = Objects.requireNonNull(settlementId, "settlementId");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.organizerId = Objects.requireNonNull(organizerId, "organizerId");
    this.grossSales = Objects.requireNonNull(grossSales, "grossSales");
    this.commissionAmount = Objects.requireNonNull(commissionAmount, "commissionAmount");
    this.penaltyAmount = Objects.requireNonNull(penaltyAmount, "penaltyAmount");
    this.netIncome = Objects.requireNonNull(netIncome, "netIncome");
    this.settledAt = Objects.requireNonNull(settledAt, "settledAt");
  }

  @NonNull
  public String getSettlementId() {
    return settlementId;
  }

  @NonNull
  public String getEventId() {
    return eventId;
  }

  @NonNull
  public String getOrganizerId() {
    return organizerId;
  }

  @NonNull
  public String getGrossSales() {
    return grossSales;
  }

  @NonNull
  public String getCommissionAmount() {
    return commissionAmount;
  }

  @NonNull
  public String getPenaltyAmount() {
    return penaltyAmount;
  }

  @NonNull
  public String getNetIncome() {
    return netIncome;
  }

  @NonNull
  public String getSettledAt() {
    return settledAt;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof EventSettlementEntity other)) {
      return false;
    }
    return Objects.equals(settlementId, other.settlementId)
        && Objects.equals(eventId, other.eventId)
        && Objects.equals(organizerId, other.organizerId)
        && Objects.equals(grossSales, other.grossSales)
        && Objects.equals(commissionAmount, other.commissionAmount)
        && Objects.equals(penaltyAmount, other.penaltyAmount)
        && Objects.equals(netIncome, other.netIncome)
        && Objects.equals(settledAt, other.settledAt);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        settlementId,
        eventId,
        organizerId,
        grossSales,
        commissionAmount,
        penaltyAmount,
        netIncome,
        settledAt);
  }
}
