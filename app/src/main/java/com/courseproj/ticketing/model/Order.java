package com.courseproj.ticketing.model;

import java.time.LocalDateTime;

/**
 * Purchase or waitlist payment order managing stock reservation expiry and payment idempotency.
 */
public class Order {
  private String orderId;
  private String userId;
  private String eventId;
  private OrderMode mode;
  private Money amount;
  private OrderStatus status;
  private LocalDateTime expiresAt;
  private String transactionId;
  private LocalDateTime createdAt;

  /**
   * Constructs a payment order record.
   *
   * @param orderId globally unique order identifier
   * @param userId buyer participant identifier
   * @param eventId target event identifier
   * @param mode BUY (with 1 seat reserved) or WAITLIST (prepaid without seat reservation)
   * @param amount total payable amount into platform escrow
   * @param status initial or persisted order status
   * @param expiresAt payment deadline timestamp
   * @param createdAt creation timestamp
   */
  public Order(
      String orderId,
      String userId,
      String eventId,
      OrderMode mode,
      Money amount,
      OrderStatus status,
      LocalDateTime expiresAt,
      LocalDateTime createdAt) {
    this.orderId = orderId;
    this.userId = userId;
    this.eventId = eventId;
    this.mode = mode;
    this.amount = amount;
    this.status = status;
    this.expiresAt = expiresAt;
    this.createdAt = createdAt;
  }

  /**
   * Checks whether this pending order has reached or passed its payment expiration timestamp.
   *
   * @param now current reference timestamp
   * @return true if {@code now >= expiresAt}
   */
  public boolean isExpired(LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Checks whether payment can still be confirmed ({@code status == PENDING && !isExpired(now)}).
   *
   * @param now current reference timestamp
   * @return true if eligible to transition to PAID
   */
  public boolean canConfirmPayment(LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getOrderId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getUserId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getEventId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public OrderMode getMode() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getAmount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public OrderStatus getStatus() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getExpiresAt() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getTransactionId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getCreatedAt() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
