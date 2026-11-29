package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;
import java.util.Objects;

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
  private Money refundedAmount;
  private final LocalDateTime createdAt;

  /**
   * Constructs a new PENDING payment order record requiring {@code expiresAt > createdAt}.
   *
   * @param orderId globally unique order identifier
   * @param userId buyer participant identifier
   * @param eventId target event identifier
   * @param mode BUY (with 1 seat reserved) or WAITLIST (prepaid without seat reservation)
   * @param amount total payable amount into platform escrow (> 0.00)
   * @param createdAt order creation timestamp
   * @param expiresAt payment deadline timestamp (strictly after createdAt)
   */
  public Order(
      String orderId,
      String userId,
      String eventId,
      OrderMode mode,
      Money amount,
      LocalDateTime createdAt,
      LocalDateTime expiresAt) {
    this.orderId = requireNonBlank(orderId, "orderId");
    this.userId = requireNonBlank(userId, "userId");
    this.eventId = requireNonBlank(eventId, "eventId");
    this.mode = requireNonNull(mode, "mode");
    Money candidateAmount = requireNonNull(amount, "amount");
    if (!candidateAmount.isPositive()) {
      throw new ValidationException("Order amount must be strictly positive");
    }
    this.amount = candidateAmount;
    this.createdAt = requireNonNull(createdAt, "createdAt");
    this.expiresAt = requireNonNull(expiresAt, "expiresAt");
    if (!this.expiresAt.isAfter(this.createdAt)) {
      throw new ValidationException("Order expiresAt must be strictly after createdAt");
    }
    this.refundedAmount = Money.ZERO;
    this.status = OrderStatus.PENDING;
  }

  private Order(PersistedState state) {
    this(
        state.orderId,
        state.userId,
        state.eventId,
        state.mode,
        state.amount,
        state.createdAt,
        state.expiresAt);
    OrderStatus persistedStatus = requireNonNull(state.status, "status");
    String cleanTxn = optionalTrimmed(state.transactionId);
    if (persistedStatus == OrderStatus.PAID || persistedStatus == OrderStatus.REFUNDED) {
      this.transactionId = requireNonBlank(cleanTxn, "transactionId");
    } else if (!cleanTxn.isEmpty()) {
      throw new ValidationException(
          "Order in status " + persistedStatus + " must not carry a payment transactionId");
    }
    this.refundedAmount = resolvePersistedRefundedAmount(persistedStatus, state.refundedAmount);
    this.status = persistedStatus;
  }

  private Money resolvePersistedRefundedAmount(OrderStatus persistedStatus, Money candidate) {
    if (persistedStatus == OrderStatus.REFUNDED) {
      Money effective = candidate == null ? this.amount : candidate;
      if (effective.isNegative() || effective.compareTo(this.amount) > 0) {
        throw new ValidationException("Persisted refundedAmount must be within [0, amount]");
      }
      return effective;
    }
    if (candidate != null && !candidate.isZero()) {
      throw new ValidationException(
          "Order in status " + persistedStatus + " must not carry a positive refundedAmount");
    }
    return Money.ZERO;
  }

  /**
   * Atomically rehydrates a persisted {@link Order} record while enforcing status/transactionId
   * invariants.
   *
   * @param state persisted order fields
   * @return rehydrated Order
   */
  public static Order rehydrate(PersistedState state) {
    return new Order(requireNonNull(state, "persistedState"));
  }

  /**
   * Exports current order fields into a persistence state carrier for Room storage.
   *
   * @return immutable persisted state snapshot
   */
  public PersistedState toPersistedState() {
    return PersistedState.builder()
        .orderId(this.orderId)
        .userId(this.userId)
        .eventId(this.eventId)
        .mode(this.mode)
        .amount(this.amount)
        .status(this.status)
        .createdAt(this.createdAt)
        .expiresAt(this.expiresAt)
        .transactionId(this.transactionId)
        .refundedAmount(this.status == OrderStatus.REFUNDED ? this.refundedAmount : null)
        .build();
  }

  /**
   * Checks whether this order has reached or passed its payment expiration timestamp.
   *
   * @param now current reference timestamp
   * @return true if {@code now >= expiresAt}
   */
  public boolean isExpired(LocalDateTime now) {
    return !requireNonNull(now, "now").isBefore(this.expiresAt);
  }

  /**
   * Checks whether payment can be confirmed ({@code status == PENDING && createdAt <= now <
   * expiresAt}).
   *
   * @param now current reference timestamp
   * @return true if eligible to transition to PAID
   */
  public boolean canConfirmPayment(LocalDateTime now) {
    requireNonNull(now, "now");
    return this.status == OrderStatus.PENDING
        && !now.isBefore(this.createdAt)
        && now.isBefore(this.expiresAt);
  }

  /**
   * Confirms escrow payment within {@code [createdAt, expiresAt)} and records the transaction ID.
   * Leaves order untouched if any precondition fails.
   *
   * @param paymentTransactionId external gateway transaction reference
   * @param now payment confirmation timestamp
   */
  public void markPaid(String paymentTransactionId, LocalDateTime now) {
    String cleanTxnId = requireNonBlank(paymentTransactionId, "transactionId");
    requireNonNull(now, "now");
    if (this.status != OrderStatus.PENDING) {
      throw new InvalidStateTransitionException(
          "Order " + this.orderId + " cannot confirm payment in status " + this.status);
    }
    if (now.isBefore(this.createdAt)) {
      throw new ValidationException("Payment confirmation time cannot precede order creation time");
    }
    if (isExpired(now)) {
      throw new InvalidStateTransitionException(
          "Order " + this.orderId + " cannot confirm payment because it expired at " + expiresAt);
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
   * Marks an already-PAID order as REFUNDED for 100% full amount while preserving its original
   * payment transaction ID.
   */
  public void markPaidOrderRefunded() {
    markPaidOrderRefunded(this.amount);
  }

  /**
   * Marks an already-PAID order as REFUNDED with the exact refunded amount (after deducting any
   * tiered handling fee) while preserving its original payment transaction ID.
   *
   * @param actualRefundedAmount exact amount returned to the buyer in [0, amount]
   */
  public void markPaidOrderRefunded(Money actualRefundedAmount) {
    Money checkedRefund = requireNonNull(actualRefundedAmount, "actualRefundedAmount");
    if (checkedRefund.isNegative() || checkedRefund.compareTo(this.amount) > 0) {
      throw new ValidationException(
          "actualRefundedAmount must be within [0, " + this.amount + "]");
    }
    if (this.status != OrderStatus.PAID) {
      throw new InvalidStateTransitionException(
          "Cannot mark PAID order refunded from status " + this.status);
    }
    requireNonBlank(this.transactionId, "existingTransactionId");
    this.refundedAmount = checkedRefund;
    this.status = OrderStatus.REFUNDED;
  }

  /**
   * Transitions a PAID order (preserving original transactionId) or a CLOSED order receiving a
   * late payment callback (requiring a non-blank {@code lateTransactionId}, Corner Case #11) to
   * REFUNDED with 100% full refund.
   *
   * @param lateTransactionId required non-blank transaction ID when transitioning from CLOSED;
   *     must be null/blank or match existing transactionId when transitioning from PAID
   */
  public void markRefunded(String lateTransactionId) {
    String cleanLateTxn = optionalTrimmed(lateTransactionId);
    if (this.status == OrderStatus.PAID) {
      requireNonBlank(this.transactionId, "existingTransactionId");
      if (!cleanLateTxn.isEmpty() && !cleanLateTxn.equals(this.transactionId)) {
        throw new ValidationException(
            "Cannot overwrite existing transactionId on PAID order " + this.orderId);
      }
      this.refundedAmount = this.amount;
      this.status = OrderStatus.REFUNDED;
      return;
    }
    if (this.status == OrderStatus.CLOSED) {
      if (cleanLateTxn.isEmpty()) {
        throw new InvalidStateTransitionException(
            "Unpaid CLOSED order cannot transition to REFUNDED without lateTransactionId");
      }
      this.transactionId = cleanLateTxn;
      this.refundedAmount = this.amount;
      this.status = OrderStatus.REFUNDED;
      return;
    }
    throw new InvalidStateTransitionException(
        "Cannot mark order REFUNDED from status " + this.status);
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

  public Money getRefundedAmount() {
    return refundedAmount;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof Order other)) {
      return false;
    }
    return Objects.equals(this.orderId, other.orderId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.orderId);
  }

  /** Persistence hydration carrier for {@link Order}. */
  public static final class PersistedState {
    private final String orderId;
    private final String userId;
    private final String eventId;
    private final OrderMode mode;
    private final Money amount;
    private final OrderStatus status;
    private final LocalDateTime createdAt;
    private final LocalDateTime expiresAt;
    private final String transactionId;
    private final Money refundedAmount;

    private PersistedState(Builder builder) {
      this.orderId = builder.orderId;
      this.userId = builder.userId;
      this.eventId = builder.eventId;
      this.mode = builder.mode;
      this.amount = builder.amount;
      this.status = builder.status;
      this.createdAt = builder.createdAt;
      this.expiresAt = builder.expiresAt;
      this.transactionId = builder.transactionId;
      this.refundedAmount = builder.refundedAmount;
    }

    public static Builder builder() {
      return new Builder();
    }

    /** Fluent builder for {@link PersistedState}. */
    public static final class Builder {
      private String orderId;
      private String userId;
      private String eventId;
      private OrderMode mode;
      private Money amount;
      private OrderStatus status;
      private LocalDateTime createdAt;
      private LocalDateTime expiresAt;
      private String transactionId;
      private Money refundedAmount;

      private Builder() {}

      public Builder orderId(String value) {
        this.orderId = value;
        return this;
      }

      public Builder userId(String value) {
        this.userId = value;
        return this;
      }

      public Builder eventId(String value) {
        this.eventId = value;
        return this;
      }

      public Builder mode(OrderMode value) {
        this.mode = value;
        return this;
      }

      public Builder amount(Money value) {
        this.amount = value;
        return this;
      }

      public Builder status(OrderStatus value) {
        this.status = value;
        return this;
      }

      public Builder createdAt(LocalDateTime value) {
        this.createdAt = value;
        return this;
      }

      public Builder expiresAt(LocalDateTime value) {
        this.expiresAt = value;
        return this;
      }

      public Builder transactionId(String value) {
        this.transactionId = value;
        return this;
      }

      public Builder refundedAmount(Money value) {
        this.refundedAmount = value;
        return this;
      }

      public PersistedState build() {
        return new PersistedState(this);
      }
    }
  }
}
