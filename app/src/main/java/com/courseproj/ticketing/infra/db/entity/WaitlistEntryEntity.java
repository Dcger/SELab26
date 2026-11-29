package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Room SQLite table row for FIFO prepaid waitlist queue entries (REQ-007).
 */
@Entity(
    tableName = "waitlist_entries",
    foreignKeys = {
      @ForeignKey(
          entity = OrderEntity.class,
          parentColumns = "order_id",
          childColumns = "order_id",
          onDelete = ForeignKey.RESTRICT),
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
      @Index(value = {"order_id"}, unique = true),
      @Index(value = {"event_id", "queue_number"}, unique = true),
      @Index({"user_id", "event_id", "status"})
    })
public final class WaitlistEntryEntity {
  @PrimaryKey @NonNull @ColumnInfo(name = "waitlist_id")
  public String waitlistId;

  @NonNull @ColumnInfo(name = "order_id")
  public String orderId;

  @NonNull @ColumnInfo(name = "user_id")
  public String userId;

  @NonNull @ColumnInfo(name = "event_id")
  public String eventId;

  @ColumnInfo(name = "queue_number")
  public int queueNumber;

  @NonNull @ColumnInfo(name = "status")
  public String status;

  @NonNull @ColumnInfo(name = "created_at")
  public String createdAt;
}
