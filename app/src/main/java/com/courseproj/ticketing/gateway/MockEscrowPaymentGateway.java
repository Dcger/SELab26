package com.courseproj.ticketing.gateway;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderStatus;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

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
  private final Map<String, String> orderIdByTransactionId = new LinkedHashMap<>();
  private Money escrowBalance = Money.ZERO;
  private volatile BiConsumer<String, String> capturedPaymentObserver;

  /** Registers an optional persistence listener notified when bank capture succeeds. */
  public void setCapturedPaymentObserver(BiConsumer<String, String> observer) {
    this.capturedPaymentObserver = observer;
  }

  @Override
  public <T> T executeAtomically(Supplier<T> action) {
    requireNonNull(action, "action");
    lock.lock();
    try {
      var savedSessions = new LinkedHashMap<>(sessions);
      var savedTransactions = new LinkedHashMap<>(orderIdByTransactionId);
      Money savedBalance = escrowBalance;
      try {
        return action.get();
      } catch (RuntimeException | Error failure) {
        rollbackCapturedObserver(savedSessions, failure);
        sessions.clear();
        sessions.putAll(savedSessions);
        orderIdByTransactionId.clear();
        orderIdByTransactionId.putAll(savedTransactions);
        escrowBalance = savedBalance;
        throw failure;
      }
    } finally {
      lock.unlock();
    }
  }

  private void rollbackCapturedObserver(
      Map<String, EscrowSessionSnapshot> savedSessions, Throwable primaryFailure) {
    BiConsumer<String, String> observer = capturedPaymentObserver;
    if (observer == null) {
      return;
    }
    for (Map.Entry<String, EscrowSessionSnapshot> entry : sessions.entrySet()) {
      EscrowSessionSnapshot current = entry.getValue();
      EscrowSessionSnapshot prior = savedSessions.get(entry.getKey());
      if (current.status == EscrowSessionStatus.PAID
          && (prior == null || prior.status != EscrowSessionStatus.PAID)) {
        try {
          observer.accept(entry.getKey(), "");
        } catch (RuntimeException rollbackEx) {
          primaryFailure.addSuppressed(rollbackEx);
        }
      }
    }
  }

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
        if (existing.status == EscrowSessionStatus.CREATED
            && existing.orderAmount.equals(checkedAmount)
            && existing.expiresAt.equals(checkedExpiresAt)) {
          return existing.cashierToken;
        }
        throw new RuleViolationException(
            "Escrow payment session cannot be recreated in status "
                + existing.status
                + " for "
                + cleanOrderId);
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
   * Supports both timely payments and late bank settlements arriving after session closure while
   * rejecting cross-order transactionId replay.
   *
   * @param orderId target order identifier
   * @param transactionId gateway payment transaction reference
   * @return true when funds are captured into platform public escrow (idempotent for same txnId)
   */
  @Override
  public boolean captureEscrowPayment(String orderId, String transactionId) {
    String cleanOrderId = requireNonBlank(orderId, "orderId");
    String cleanTxnId = requireNonBlank(transactionId, "transactionId");

    lock.lock();
    try {
      EscrowSessionSnapshot existing = requireExistingSession(cleanOrderId);
      if (existing.status == EscrowSessionStatus.PAID
          && cleanTxnId.equals(existing.transactionId)) {
        return true;
      }
      assertTransactionIdUnusedByOtherOrder(cleanOrderId, cleanTxnId);
      if (existing.status == EscrowSessionStatus.PAID) {
        throw new RuleViolationException(
            "Escrow session already paid with a different transactionId for " + cleanOrderId);
      }
      if (existing.status == EscrowSessionStatus.REFUNDED) {
        throw new RuleViolationException(
            "Cannot capture payment on already refunded escrow session " + cleanOrderId);
      }
      Money updatedBalance = escrowBalance.add(existing.orderAmount);
      BiConsumer<String, String> observer = capturedPaymentObserver;
      if (observer != null) {
        observer.accept(cleanOrderId, cleanTxnId);
      }
      orderIdByTransactionId.put(cleanTxnId, cleanOrderId);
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
  public Optional<String> capturedTransactionId(String orderId) {
    return findSession(orderId).filter(session -> session.getStatus() == EscrowSessionStatus.PAID)
        .map(EscrowSessionSnapshot::getTransactionId);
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
      Money nextBalance = computeBalanceAfterRefund(existing, checkedRefund);
      String effectiveTxn =
          existing.transactionId != null
              ? existing.transactionId
              : allocateSyntheticTransactionId(cleanOrderId);
      orderIdByTransactionId.put(effectiveTxn, cleanOrderId);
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

  private Money computeBalanceAfterRefund(EscrowSessionSnapshot existing, Money checkedRefund) {
    return switch (existing.status) {
      case PAID -> escrowBalance.subtract(checkedRefund);
      case CLOSED -> {
        if (!checkedRefund.equals(existing.orderAmount)) {
          throw new RuleViolationException(
              "Closed session only permits 100% late-callback refund for " + existing.orderId);
        }
        yield escrowBalance;
      }
      case CREATED ->
          throw new RuleViolationException(
              "Uncaptured CREATED session cannot be refunded for " + existing.orderId);
      default ->
          throw new RuleViolationException("Unsupported refund status " + existing.status);
    };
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

  /**
   * Rehydrates an escrow session from a persisted {@link Order} upon standalone app restart so
   * existing PENDING and PAID orders remain refundable and closable.
   *
   * @param order persisted order record
   */
  public void rehydrateOrderSession(Order order) {
    rehydrateOrderSession(order, null);
  }

  /**
   * Rehydrates an escrow session from a persisted {@link Order} and any bank-captured transaction
   * reference recorded before business callback completion.
   *
   * @param order persisted order record
   * @param capturedPendingTxn bank-captured transaction ID for a still-PENDING order, or null
   */
  public void rehydrateOrderSession(Order order, String capturedPendingTxn) {
    requireNonNull(order, "order");
    lock.lock();
    try {
      String orderId = order.getOrderId();
      if (sessions.containsKey(orderId)) {
        return;
      }
      String cleanCaptured = optionalTrimmed(capturedPendingTxn);
      boolean bankCapturedUnreconciled =
          (order.getStatus() == OrderStatus.PENDING || order.getStatus() == OrderStatus.CLOSED)
              && !cleanCaptured.isEmpty();
      EscrowSessionStatus status =
          bankCapturedUnreconciled ? EscrowSessionStatus.PAID : mapOrderStatus(order.getStatus());
      String txn = bankCapturedUnreconciled ? cleanCaptured : order.getTransactionId();
      if (txn != null) {
        assertTransactionIdUnusedByOtherOrder(orderId, txn);
      }
      Money refunded =
          status == EscrowSessionStatus.REFUNDED ? order.getRefundedAmount() : Money.ZERO;
      if (status == EscrowSessionStatus.PAID) {
        escrowBalance = escrowBalance.add(order.getAmount());
      } else if (status == EscrowSessionStatus.REFUNDED) {
        escrowBalance = escrowBalance.add(order.getAmount().subtract(refunded));
      }
      if (txn != null) {
        orderIdByTransactionId.put(txn, orderId);
      }
      sessions.put(
          orderId,
          new EscrowSessionSnapshot(
              orderId,
              CASHIER_TOKEN_PREFIX + orderId,
              order.getAmount(),
              order.getExpiresAt(),
              status,
              txn,
              refunded));
    } finally {
      lock.unlock();
    }
  }

  /** Clears all in-memory escrow sessions and resets balance to zero (for demo reset). */
  public void clearAllSessions() {
    lock.lock();
    try {
      sessions.clear();
      orderIdByTransactionId.clear();
      escrowBalance = Money.ZERO;
    } finally {
      lock.unlock();
    }
  }

  private static EscrowSessionStatus mapOrderStatus(OrderStatus orderStatus) {
    return switch (orderStatus) {
      case PENDING -> EscrowSessionStatus.CREATED;
      case PAID -> EscrowSessionStatus.PAID;
      case CLOSED -> EscrowSessionStatus.CLOSED;
      case REFUNDED -> EscrowSessionStatus.REFUNDED;
    };
  }

  private String allocateSyntheticTransactionId(String cleanOrderId) {
    String baseCandidate = "SETTLED-" + cleanOrderId;
    String owner = orderIdByTransactionId.get(baseCandidate);
    if (owner == null || owner.equals(cleanOrderId)) {
      return baseCandidate;
    }
    int suffix = 1;
    while (true) {
      String numbered = baseCandidate + "-" + suffix;
      String numberedOwner = orderIdByTransactionId.get(numbered);
      if (numberedOwner == null || numberedOwner.equals(cleanOrderId)) {
        return numbered;
      }
      suffix++;
    }
  }

  private void assertTransactionIdUnusedByOtherOrder(String cleanOrderId, String cleanTxnId) {
    String existingOwner = orderIdByTransactionId.get(cleanTxnId);
    if (existingOwner != null && !existingOwner.equals(cleanOrderId)) {
      throw new RuleViolationException(
          "TransactionId " + cleanTxnId + " is already bound to order " + existingOwner);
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
