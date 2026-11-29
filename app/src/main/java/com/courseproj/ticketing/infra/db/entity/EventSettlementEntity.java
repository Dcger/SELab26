package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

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
  @PrimaryKey @NonNull @ColumnInfo(name = "settlement_id")
  public String settlementId;

  @NonNull @ColumnInfo(name = "event_id")
  public String eventId;

  @NonNull @ColumnInfo(name = "organizer_id")
  public String organizerId;

  @NonNull @ColumnInfo(name = "gross_sales")
  public String grossSales;

  @NonNull @ColumnInfo(name = "commission_amount")
  public String commissionAmount;

  @NonNull @ColumnInfo(name = "penalty_amount")
  public String penaltyAmount;

  @NonNull @ColumnInfo(name = "net_income")
  public String netIncome;

  @NonNull @ColumnInfo(name = "settled_at")
  public String settledAt;
}
