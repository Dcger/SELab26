package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;

/**
 * Purchase or waitlist payment order managing stock reservation expiry and payment idempotency.
 */
public class Order {
  private final String orderId;
  private final String userId;
  private final String eventId;
  private final OrderMode mode;
  private final Money amount;
  private OrderStatus status;
  private final LocalDateTime expiresAt;
  private String transactionId;
  private final LocalDateTime createdAt;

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
    this.orderId = requireNonBlank(orderId, "orderId");
    this.userId = requireNonBlank(userId, "userId");
    this.eventId = requireNonBlank(eventId, "eventId");
    if (mode == null || status == null || expiresAt == null || createdAt == null) {
      throw new ValidationException("Order mode, status, expiresAt, and createdAt are required");
    }
    if (amount == null || !amount.isPositive()) {
      throw new ValidationException("Order amount must be strictly positive");
    }
    if (expiresAt.isBefore(createdAt)) {
      throw new ValidationException("Order expiresAt must not precede createdAt");
    }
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
    if (now == null) {
      throw new ValidationException("Reference timestamp now must not be null");
    }
    return !now.isBefore(this.expiresAt);
  }

  /**
   * Checks whether payment can still be confirmed ({@code status == PENDING && !isExpired(now)}).
   *
   * @param now current reference timestamp
   * @return true if eligible to transition to PAID
   */
  public boolean canConfirmPayment(LocalDateTime now) {
    return this.status == OrderStatus.PENDING && !isExpired(now);
  }

  /**
   * Confirms escrow payment within the validity window and records the gateway transaction ID.
   *
   * @param paymentTransactionId external gateway transaction reference
   * @param now payment confirmation timestamp
   */
  public void markPaid(String paymentTransactionId, LocalDateTime now) {
    String cleanTxnId = requireNonBlank(paymentTransactionId, "transactionId");
    if (!canConfirmPayment(now)) {
      throw new InvalidStateTransitionException(
          "Order " + this.orderId + " cannot confirm payment in status " + this.status);
    }
    this.transactionId = cleanTxnId;
    this.status = OrderStatus.PAID;
  }

  /**
   * Closes an unpaid PENDING order upon cancellation, failure, or expiration.
   */
  public void markClosed() {
    if (this.status != OrderStatus.PENDING) {
      throw new InvalidStateTransitionException(
          "Only PENDING orders can be closed; current: " + this.status);
    }
    this.status = OrderStatus.CLOSED;
  }

  /**
   * Transitions a PAID order (or a CLOSED order receiving a late payment callback) to REFUNDED.
   *
   * @param lateTransactionId optional transaction ID if triggered by late payment race
   */
  public void markRefunded(String lateTransactionId) {
    if (this.status != OrderStatus.PAID && this.status != OrderStatus.CLOSED) {
      throw new InvalidStateTransitionException(
          "Cannot mark order REFUNDED from status " + this.status);
    }
    if (lateTransactionId != null && !lateTransactionId.trim().isEmpty()) {
      this.transactionId = lateTransactionId.trim();
    }
    this.status = OrderStatus.REFUNDED;
  }

  /**
   * Restores persisted transactionId when hydrating from database storage.
   *
   * @param persistedTransactionId nullable persisted transaction ID
   */
  public void restoreTransactionId(String persistedTransactionId) {
    this.transactionId =
        persistedTransactionId == null || persistedTransactionId.trim().isEmpty()
            ? null
            : persistedTransactionId.trim();
  }

  public String getOrderId() {
    return orderId;
  }

  public String getUserId() {
    return userId;
  }

  public String getEventId() {
    return eventId;
  }

  public OrderMode getMode() {
    return mode;
  }

  public Money getAmount() {
    return amount;
  }

  public OrderStatus getStatus() {
    return status;
  }

  public LocalDateTime getExpiresAt() {
    return expiresAt;
  }

  public String getTransactionId() {
    return transactionId;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
