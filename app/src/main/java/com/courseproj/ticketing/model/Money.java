package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;

/**
 * Immutable monetary value object backed by {@link BigDecimal} with 2 decimal places (HALF_UP).
 */
public final class Money implements Comparable<Money> {
  /** Zero yuan constant. */
  public static final Money ZERO = new Money(BigDecimal.ZERO);

  private final BigDecimal amount;

  /**
   * Creates a normalized Money instance rounded to 2 decimal places.
   *
   * @param amount raw decimal value, must not be null
   * @throws ValidationException if amount is null
   */
  public Money(BigDecimal amount) {
    this.amount = amount;
  }

  /**
   * Parses a decimal string into a Money value object.
   *
   * @param text numeric string such as "99.90"
   * @return normalized Money instance
   * @throws ValidationException if text is null or not a valid decimal
   */
  public static Money of(String text) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Returns the underlying normalized BigDecimal amount.
   *
   * @return amount with scale 2
   */
  public BigDecimal getAmount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Adds another Money value to this instance.
   *
   * @param other addend
   * @return sum as a new Money instance
   */
  public Money add(Money other) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Subtracts another Money value from this instance.
   *
   * @param other subtrahend
   * @return difference as a new Money instance
   */
  public Money subtract(Money other) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Multiplies this Money amount by a ratio (e.g., 0.085 for 8.5%) using HALF_UP rounding.
   *
   * @param rate decimal multiplier or percentage ratio
   * @return rounded product Money instance
   */
  public Money multiplyRate(BigDecimal rate) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Multiplies this Money amount by an integer quantity.
   *
   * @param count integer multiplier
   * @return product Money instance
   */
  public Money multiplyCount(int count) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Checks whether this monetary amount is strictly positive (> 0.00).
   *
   * @return true if strictly greater than zero
   */
  public boolean isPositive() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Checks whether this monetary amount is negative (< 0.00).
   *
   * @return true if strictly less than zero
   */
  public boolean isNegative() {
    throw new UnsupportedOperationException("Contract stub");
  }

  @Override
  public int compareTo(Money other) {
    throw new UnsupportedOperationException("Contract stub");
  }

  @Override
  public boolean equals(Object obj) {
    throw new UnsupportedOperationException("Contract stub");
  }

  @Override
  public int hashCode() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
