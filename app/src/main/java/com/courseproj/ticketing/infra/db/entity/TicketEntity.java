package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Room SQLite table row for mutually exclusive electronic tickets (REQ-006 / REQ-015 / REQ-017).
 */
@Entity(
    tableName = "tickets",
    foreignKeys = {
      @ForeignKey(
          entity = OrderEntity.class,
          parentColumns = "order_id",
          childColumns = "order_id",
          onDelete = ForeignKey.RESTRICT),
      @ForeignKey(
          entity = EventEntity.class,
          parentColumns = "event_id",
          childColumns = "event_id",
          onDelete = ForeignKey.RESTRICT),
      @ForeignKey(
          entity = UserEntity.class,
          parentColumns = "user_id",
          childColumns = "user_id",
          onDelete = ForeignKey.RESTRICT)
    },
    indices = {
      @Index(value = {"order_id"}, unique = true),
      @Index(value = {"qr_code"}, unique = true),
      @Index({"event_id", "seat_number"}),
      @Index("user_id")
    })
public final class TicketEntity {
  @PrimaryKey @NonNull @ColumnInfo(name = "ticket_id")
  public String ticketId;

  @NonNull @ColumnInfo(name = "order_id")
  public String orderId;

  @NonNull @ColumnInfo(name = "event_id")
  public String eventId;

  @NonNull @ColumnInfo(name = "user_id")
  public String userId;

  @ColumnInfo(name = "seat_number")
  public String seatNumber;

  @ColumnInfo(name = "qr_code")
  public String qrCode;

  @NonNull @ColumnInfo(name = "purchase_time")
  public String purchaseTime;

  @NonNull @ColumnInfo(name = "paid_amount")
  public String paidAmount;

  @ColumnInfo(name = "refunded_amount")
  public String refundedAmount;

  @NonNull @ColumnInfo(name = "status")
  public String status;
}
