package com.courseproj.ticketing.gateway;

import com.courseproj.ticketing.model.Money;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * External payment gateway contract routing all ticket and waitlist funds exclusively into the
 * platform public escrow account rather than any administrator personal account (REQ-014).
 */
public interface PaymentGateway {
  /** Groups local escrow mutations with a database transaction. Acquire escrow before the DB. */
  <T> T executeAtomically(Supplier<T> action);

  /**
   * Creates an escrow payment session bound to the platform public escrow account.
   *
   * @param orderId unique order identifier
   * @param amount payable amount (> 0.00)
   * @param expiresAt payment deadline
   * @return cashier invocation token/reference string
   */
  String createEscrowPayment(String orderId, Money amount, LocalDateTime expiresAt);

  /** Records receipt into escrow, idempotently for the same order and transaction. */
  boolean captureEscrowPayment(String orderId, String transactionId);

  /** Looks up a captured payment whose success callback may still be in flight. */
  Optional<String> capturedTransactionId(String orderId);

  /**
   * Executes an idempotent original-route refund from platform escrow back to the buyer.
   * Calling this method multiple times for the same orderId must refund at most once.
   *
   * @param orderId order identifier to refund
   * @param refundAmount exact amount to refund (after fee deduction or 100% full refund)
   * @return true if refund succeeded or was already completed idempotently
   */
  boolean refund(String orderId, Money refundAmount);

  /**
   * Closes an unpaid cashier session upon order cancellation or payment timeout.
   *
   * @param orderId order identifier whose payment session should be closed
   * @return true if closed cleanly
   */
  boolean closePayment(String orderId);
}
