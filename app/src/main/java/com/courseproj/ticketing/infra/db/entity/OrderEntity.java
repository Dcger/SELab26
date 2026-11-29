package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Embedded;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import java.util.Objects;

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
  /** Payment mode, escrow amount, lifecycle status, and timestamps. */
  public static final class PaymentColumns {
    @NonNull
    @ColumnInfo(name = "mode")
    private final String mode;

    @NonNull
    @ColumnInfo(name = "amount")
    private final String amount;

    @NonNull
    @ColumnInfo(name = "status")
    private final String status;

    @NonNull
    @ColumnInfo(name = "created_at")
    private final String createdAt;

    @NonNull
    @ColumnInfo(name = "expires_at")
    private final String expiresAt;

    @ColumnInfo(name = "transaction_id")
    private final String transactionId;

    public PaymentColumns(
        @NonNull String mode,
        @NonNull String amount,
        @NonNull String status,
        @NonNull String createdAt,
        @NonNull String expiresAt,
        String transactionId) {
      this.mode = Objects.requireNonNull(mode, "mode");
      this.amount = Objects.requireNonNull(amount, "amount");
      this.status = Objects.requireNonNull(status, "status");
      this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
      this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
      this.transactionId = transactionId;
    }

    @NonNull
    public String getMode() {
      return mode;
    }

    @NonNull
    public String getAmount() {
      return amount;
    }

    @NonNull
    public String getStatus() {
      return status;
    }

    @NonNull
    public String getCreatedAt() {
      return createdAt;
    }

    @NonNull
    public String getExpiresAt() {
      return expiresAt;
    }

    public String getTransactionId() {
      return transactionId;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof PaymentColumns other)) {
        return false;
      }
      return Objects.equals(mode, other.mode)
          && Objects.equals(amount, other.amount)
          && Objects.equals(status, other.status)
          && Objects.equals(createdAt, other.createdAt)
          && Objects.equals(expiresAt, other.expiresAt)
          && Objects.equals(transactionId, other.transactionId);
    }

    @Override
    public int hashCode() {
      return Objects.hash(mode, amount, status, createdAt, expiresAt, transactionId);
    }
  }

  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "order_id")
  private final String orderId;

  @NonNull
  @ColumnInfo(name = "user_id")
  private final String userId;

  @NonNull
  @ColumnInfo(name = "event_id")
  private final String eventId;

  @NonNull
  @Embedded
  private final PaymentColumns payment;

  public OrderEntity(
      @NonNull String orderId,
      @NonNull String userId,
      @NonNull String eventId,
      @NonNull PaymentColumns payment) {
    this.orderId = Objects.requireNonNull(orderId, "orderId");
    this.userId = Objects.requireNonNull(userId, "userId");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.payment = Objects.requireNonNull(payment, "payment");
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

  @NonNull
  public PaymentColumns getPayment() {
    return payment;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof OrderEntity other)) {
      return false;
    }
    return Objects.equals(orderId, other.orderId)
        && Objects.equals(userId, other.userId)
        && Objects.equals(eventId, other.eventId)
        && Objects.equals(payment, other.payment);
  }

  @Override
  public int hashCode() {
    return Objects.hash(orderId, userId, eventId, payment);
  }
}
