package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import java.util.Objects;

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
  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "waitlist_id")
  private final String waitlistId;

  @NonNull
  @ColumnInfo(name = "order_id")
  private final String orderId;

  @NonNull
  @ColumnInfo(name = "user_id")
  private final String userId;

  @NonNull
  @ColumnInfo(name = "event_id")
  private final String eventId;

  @ColumnInfo(name = "queue_number")
  private final int queueNumber;

  @NonNull
  @ColumnInfo(name = "status")
  private final String status;

  @NonNull
  @ColumnInfo(name = "created_at")
  private final String createdAt;

  public WaitlistEntryEntity(
      @NonNull String waitlistId,
      @NonNull String orderId,
      @NonNull String userId,
      @NonNull String eventId,
      int queueNumber,
      @NonNull String status,
      @NonNull String createdAt) {
    this.waitlistId = Objects.requireNonNull(waitlistId, "waitlistId");
    this.orderId = Objects.requireNonNull(orderId, "orderId");
    this.userId = Objects.requireNonNull(userId, "userId");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.queueNumber = queueNumber;
    this.status = Objects.requireNonNull(status, "status");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  @NonNull
  public String getWaitlistId() {
    return waitlistId;
  }

  @NonNull
  public String getOrderId() {
    return orderId;
  }

  @NonNull
  public String getUserId() {
    return userId;
  }

  @NonNull
  public String getEventId() {
    return eventId;
  }

  public int getQueueNumber() {
    return queueNumber;
  }

  @NonNull
  public String getStatus() {
    return status;
  }

  @NonNull
  public String getCreatedAt() {
    return createdAt;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof WaitlistEntryEntity other)) {
      return false;
    }
    return queueNumber == other.queueNumber
        && Objects.equals(waitlistId, other.waitlistId)
        && Objects.equals(orderId, other.orderId)
        && Objects.equals(userId, other.userId)
        && Objects.equals(eventId, other.eventId)
        && Objects.equals(status, other.status)
        && Objects.equals(createdAt, other.createdAt);
  }

  @Override
  public int hashCode() {
    return Objects.hash(waitlistId, orderId, userId, eventId, queueNumber, status, createdAt);
  }
}
