package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Room SQLite table row for purchase and waitlist orders (REQ-005 / REQ-007).
 */
@Entity(
    tableName = "orders",
    foreignKeys = {
      @ForeignKey(
          entity = UserEntity.class,
          parentColumns = "user_id",
          childColumns = "user_id",
          onDelete = ForeignKey.RESTRICT),
      @ForeignKey(
          entity = EventEntity.class,
          parentColumns = "event_id",
          childColumns = "event_id",
          onDelete = ForeignKey.RESTRICT)
    },
    indices = {
      @Index({"user_id", "event_id", "status"}),
      @Index({"event_id", "status"}),
      @Index({"status", "expires_at"}),
      @Index(value = {"transaction_id"}, unique = true)
    })
public final class OrderEntity {
  @PrimaryKey @NonNull @ColumnInfo(name = "order_id")
  public String orderId;

  @NonNull @ColumnInfo(name = "user_id")
  public String userId;

  @NonNull @ColumnInfo(name = "event_id")
  public String eventId;

  @NonNull @ColumnInfo(name = "mode")
  public String mode;

  @NonNull @ColumnInfo(name = "amount")
  public String amount;

  @NonNull @ColumnInfo(name = "status")
  public String status;

  @NonNull @ColumnInfo(name = "created_at")
  public String createdAt;

  @NonNull @ColumnInfo(name = "expires_at")
  public String expiresAt;

  @ColumnInfo(name = "transaction_id")
  public String transactionId;

  @ColumnInfo(name = "refunded_amount")
  public String refundedAmount;
}
