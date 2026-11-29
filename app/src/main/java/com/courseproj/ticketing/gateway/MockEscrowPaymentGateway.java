package com.courseproj.ticketing.gateway;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Money;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe standalone escrow payment gateway routing all buyer funds exclusively into the
 * platform public escrow account ({@link DomainConstants#PLATFORM_ESCROW_ACCOUNT_ID}) and enforcing
 * single-execution original-route refunds (REQ-001 / REQ-014 / Corner Case #11).
 */
public class MockEscrowPaymentGateway implements PaymentGateway {
  /** Prefix attached to generated cashier session invocation tokens. */
  public static final String CASHIER_TOKEN_PREFIX = "ESCROW-";

  /** Lifecycle status of an escrow payment session. */
  public enum EscrowSessionStatus {
    CREATED,
    PAID,
    CLOSED,
    REFUNDED
  }

  /** Immutable snapshot of a single order's escrow payment session. */
  public static final class EscrowSessionSnapshot {
    private final String orderId;
    private final String beneficiaryAccountId;
    private final String cashierToken;
    private final Money orderAmount;
    private final LocalDateTime expiresAt;
    private final EscrowSessionStatus status;
    private final String transactionId;
    private final Money refundedAmount;

    private EscrowSessionSnapshot(
        String orderId,
        String cashierToken,
        Money orderAmount,
        LocalDateTime expiresAt,
        EscrowSessionStatus status,
        String transactionId,
        Money refundedAmount) {
      this.orderId = orderId;
      this.beneficiaryAccountId = DomainConstants.PLATFORM_ESCROW_ACCOUNT_ID;
      this.cashierToken = cashierToken;
      this.orderAmount = orderAmount;
      this.expiresAt = expiresAt;
      this.status = status;
      this.transactionId = transactionId;
      this.refundedAmount = refundedAmount;
    }

    public String getOrderId() {
      return orderId;
    }

    public String getBeneficiaryAccountId() {
      return beneficiaryAccountId;
    }

    public String getCashierToken() {
      return cashierToken;
    }

    public Money getOrderAmount() {
      return orderAmount;
    }

    public LocalDateTime getExpiresAt() {
      return expiresAt;
    }

    public EscrowSessionStatus getStatus() {
      return status;
    }

    public String getTransactionId() {
      return transactionId;
    }

    public Money getRefundedAmount() {
      return refundedAmount;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof EscrowSessionSnapshot other)) {
        return false;
      }
      return Objects.equals(orderId, other.orderId)
          && Objects.equals(beneficiaryAccountId, other.beneficiaryAccountId)
          && Objects.equals(cashierToken, other.cashierToken)
          && Objects.equals(orderAmount, other.orderAmount)
          && Objects.equals(expiresAt, other.expiresAt)
          && status == other.status
          && Objects.equals(transactionId, other.transactionId)
          && Objects.equals(refundedAmount, other.refundedAmount);
    }

    @Override
    public int hashCode() {
      return Objects.hash(
          orderId,
          beneficiaryAccountId,
          cashierToken,
          orderAmount,
          expiresAt,
          status,
          transactionId,
          refundedAmount);
    }
  }

  private final ReentrantLock lock = new ReentrantLock();
  private final Map<String, EscrowSessionSnapshot> sessions = new LinkedHashMap<>();
  private Money escrowBalance = Money.ZERO;

  @Override
  public String createEscrowPayment(String orderId, Money amount, LocalDateTime expiresAt) {
    String cleanOrderId = requireNonBlank(orderId, "orderId");
    Money checkedAmount = requireNonNull(amount, "amount");
    if (!checkedAmount.isPositive()) {
      throw new ValidationException("Escrow payment amount must be strictly positive");
    }
    LocalDateTime checkedExpiresAt = requireNonNull(expiresAt, "expiresAt");

    lock.lock();
    try {
      EscrowSessionSnapshot existing = sessions.get(cleanOrderId);
      if (existing != null) {
        if (existing.orderAmount.equals(checkedAmount)
            && existing.expiresAt.equals(checkedExpiresAt)) {
          return existing.cashierToken;
        }
        throw new RuleViolationException(
            "Escrow payment session already exists with different parameters for " + cleanOrderId);
      }
      String token = CASHIER_TOKEN_PREFIX + cleanOrderId;
      EscrowSessionSnapshot created =
          new EscrowSessionSnapshot(
              cleanOrderId,
              token,
              checkedAmount,
              checkedExpiresAt,
              EscrowSessionStatus.CREATED,
              null,
              Money.ZERO);
      sessions.put(cleanOrderId, created);
      return token;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Captures buyer funds into the platform public escrow account for an existing order session.
   * Supports both timely payments and late bank settlements arriving after session closure.
   *
   * @param orderId target order identifier
   * @param transactionId gateway payment transaction reference
   * @return true when funds are captured into platform public escrow (idempotent for same txnId)
   */
  public boolean captureEscrowPayment(String orderId, String transactionId) {
    String cleanOrderId = requireNonBlank(orderId, "orderId");
    String cleanTxnId = requireNonBlank(transactionId, "transactionId");

    lock.lock();
    try {
      EscrowSessionSnapshot existing = requireExistingSession(cleanOrderId);
      if (existing.status == EscrowSessionStatus.PAID) {
        if (cleanTxnId.equals(existing.transactionId)) {
          return true;
        }
        throw new RuleViolationException(
            "Escrow session already paid with a different transactionId for " + cleanOrderId);
      }
      if (existing.status == EscrowSessionStatus.REFUNDED) {
        throw new RuleViolationException(
            "Cannot capture payment on already refunded escrow session " + cleanOrderId);
      }
      Money updatedBalance = escrowBalance.add(existing.orderAmount);
      sessions.put(
          cleanOrderId,
          new EscrowSessionSnapshot(
              existing.orderId,
              existing.cashierToken,
              existing.orderAmount,
              existing.expiresAt,
              EscrowSessionStatus.PAID,
              cleanTxnId,
              Money.ZERO));
      escrowBalance = updatedBalance;
      return true;
    } finally {
      lock.unlock();
    }
  }

  @Override
  public boolean refund(String orderId, Money refundAmount) {
    String cleanOrderId = requireNonBlank(orderId, "orderId");
    Money checkedRefund = requireNonNull(refundAmount, "refundAmount");
    if (checkedRefund.isNegative()) {
      throw new ValidationException("Refund amount must not be negative");
    }

    lock.lock();
    try {
      EscrowSessionSnapshot existing = requireExistingSession(cleanOrderId);
      if (checkedRefund.compareTo(existing.orderAmount) > 0) {
        throw new ValidationException(
            "Refund amount "
                + checkedRefund
                + " cannot exceed order amount "
                + existing.orderAmount);
      }
      if (existing.status == EscrowSessionStatus.REFUNDED) {
        if (existing.refundedAmount.equals(checkedRefund)) {
          return true;
        }
        throw new RuleViolationException(
            "Order "
                + cleanOrderId
                + " was already refunded with amount "
                + existing.refundedAmount);
      }
      Money baseBalance =
          existing.status == EscrowSessionStatus.PAID
              ? escrowBalance
              : escrowBalance.add(existing.orderAmount);
      Money nextBalance = baseBalance.subtract(checkedRefund);
      String effectiveTxn =
          existing.transactionId != null ? existing.transactionId : "SETTLED-" + cleanOrderId;
      sessions.put(
          cleanOrderId,
          new EscrowSessionSnapshot(
              existing.orderId,
              existing.cashierToken,
              existing.orderAmount,
              existing.expiresAt,
              EscrowSessionStatus.REFUNDED,
              effectiveTxn,
              checkedRefund));
      escrowBalance = nextBalance;
      return true;
    } finally {
      lock.unlock();
    }
  }

  @Override
  public boolean closePayment(String orderId) {
    String cleanOrderId = requireNonBlank(orderId, "orderId");

    lock.lock();
    try {
      EscrowSessionSnapshot existing = sessions.get(cleanOrderId);
      if (existing == null) {
        return false;
      }
      if (existing.status == EscrowSessionStatus.CLOSED) {
        return true;
      }
      if (existing.status != EscrowSessionStatus.CREATED) {
        return false;
      }
      sessions.put(
          cleanOrderId,
          new EscrowSessionSnapshot(
              existing.orderId,
              existing.cashierToken,
              existing.orderAmount,
              existing.expiresAt,
              EscrowSessionStatus.CLOSED,
              null,
              Money.ZERO));
      return true;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Returns the immutable platform public escrow account identifier receiving all funds.
   *
   * @return {@link DomainConstants#PLATFORM_ESCROW_ACCOUNT_ID}
   */
  public String getEscrowAccountId() {
    return DomainConstants.PLATFORM_ESCROW_ACCOUNT_ID;
  }

  /**
   * Returns current net funds held in the platform public escrow account.
   *
   * @return current escrow balance
   */
  public Money getEscrowBalance() {
    lock.lock();
    try {
      return escrowBalance;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Retrieves an immutable snapshot of the escrow session for a given orderId if present.
   *
   * @param orderId order identifier
   * @return optional escrow session snapshot
   */
  public Optional<EscrowSessionSnapshot> findSession(String orderId) {
    String cleanOrderId = requireNonBlank(orderId, "orderId");
    lock.lock();
    try {
      return Optional.ofNullable(sessions.get(cleanOrderId));
    } finally {
      lock.unlock();
    }
  }

  private EscrowSessionSnapshot requireExistingSession(String cleanOrderId) {
    EscrowSessionSnapshot existing = sessions.get(cleanOrderId);
    if (existing == null) {
      throw new RuleViolationException("Escrow payment session does not exist for " + cleanOrderId);
    }
    return existing;
  }
}
