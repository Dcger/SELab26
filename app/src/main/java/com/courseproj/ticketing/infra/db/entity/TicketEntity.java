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
  /** Seat/QR credentials, purchase timestamp, paid amount, and lifecycle status. */
  public static final class CredentialColumns {
    @ColumnInfo(name = "seat_number")
    private final String seatNumber;

    @ColumnInfo(name = "qr_code")
    private final String qrCode;

    @NonNull
    @ColumnInfo(name = "purchase_time")
    private final String purchaseTime;

    @NonNull
    @ColumnInfo(name = "paid_amount")
    private final String paidAmount;

    @NonNull
    @ColumnInfo(name = "status")
    private final String status;

    public CredentialColumns(
        String seatNumber,
        String qrCode,
        @NonNull String purchaseTime,
        @NonNull String paidAmount,
        @NonNull String status) {
      this.seatNumber = seatNumber;
      this.qrCode = qrCode;
      this.purchaseTime = Objects.requireNonNull(purchaseTime, "purchaseTime");
      this.paidAmount = Objects.requireNonNull(paidAmount, "paidAmount");
      this.status = Objects.requireNonNull(status, "status");
    }

    public String getSeatNumber() {
      return seatNumber;
    }

    public String getQrCode() {
      return qrCode;
    }

    @NonNull
    public String getPurchaseTime() {
      return purchaseTime;
    }

    @NonNull
    public String getPaidAmount() {
      return paidAmount;
    }

    @NonNull
    public String getStatus() {
      return status;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof CredentialColumns other)) {
        return false;
      }
      return Objects.equals(seatNumber, other.seatNumber)
          && Objects.equals(qrCode, other.qrCode)
          && Objects.equals(purchaseTime, other.purchaseTime)
          && Objects.equals(paidAmount, other.paidAmount)
          && Objects.equals(status, other.status);
    }

    @Override
    public int hashCode() {
      return Objects.hash(seatNumber, qrCode, purchaseTime, paidAmount, status);
    }
  }

  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "ticket_id")
  private final String ticketId;

  @NonNull
  @ColumnInfo(name = "order_id")
  private final String orderId;

  @NonNull
  @ColumnInfo(name = "event_id")
  private final String eventId;

  @NonNull
  @ColumnInfo(name = "user_id")
  private final String userId;

  @NonNull
  @Embedded
  private final CredentialColumns credential;

  public TicketEntity(
      @NonNull String ticketId,
      @NonNull String orderId,
      @NonNull String eventId,
      @NonNull String userId,
      @NonNull CredentialColumns credential) {
    this.ticketId = Objects.requireNonNull(ticketId, "ticketId");
    this.orderId = Objects.requireNonNull(orderId, "orderId");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.userId = Objects.requireNonNull(userId, "userId");
    this.credential = Objects.requireNonNull(credential, "credential");
  }

  @NonNull
  public String getTicketId() {
    return ticketId;
  }

  @NonNull
  public String getOrderId() {
    return orderId;
  }

  @NonNull
  public String getEventId() {
    return eventId;
  }

  @NonNull
  public String getUserId() {
    return userId;
  }

  @NonNull
  public CredentialColumns getCredential() {
    return credential;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof TicketEntity other)) {
      return false;
    }
    return Objects.equals(ticketId, other.ticketId)
        && Objects.equals(orderId, other.orderId)
        && Objects.equals(eventId, other.eventId)
        && Objects.equals(userId, other.userId)
        && Objects.equals(credential, other.credential);
  }

  @Override
  public int hashCode() {
    return Objects.hash(ticketId, orderId, eventId, userId, credential);
  }
}
