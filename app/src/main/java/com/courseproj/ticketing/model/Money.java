package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Immutable monetary value object backed by {@link BigDecimal} with 2 decimal places (HALF_UP).
 */
public final class Money implements Comparable<Money> {
  /** Zero yuan constant (0.00). */
  public static final Money ZERO = new Money(BigDecimal.ZERO);

  private final BigDecimal amount;

  /**
   * Creates a normalized Money instance rounded to 2 decimal places using HALF_UP.
   *
   * @param amount raw decimal value, must not be null
   * @throws ValidationException if amount is null
   */
  public Money(BigDecimal amount) {
    if (amount == null) {
      throw new ValidationException("Monetary amount must not be null");
    }
    this.amount = amount.setScale(DomainConstants.MONEY_SCALE, RoundingMode.HALF_UP);
  }

  /**
   * Parses a decimal string into a normalized Money value object.
   *
   * @param text numeric string such as "99.90"
   * @return normalized Money instance
   * @throws ValidationException if text is null, blank, or not a valid decimal
   */
  public static Money of(String text) {
    if (text == null || text.trim().isEmpty()) {
      throw new ValidationException("Monetary text must not be blank");
    }
    try {
      return new Money(new BigDecimal(text.trim()));
    } catch (NumberFormatException ex) {
      throw new ValidationException("Invalid monetary format: " + text);
    }
  }

  /**
   * Returns the underlying normalized BigDecimal amount with scale 2.
   *
   * @return amount with scale 2
   */
  public BigDecimal getAmount() {
    return amount;
  }

  /**
   * Adds another Money value to this instance.
   *
   * @param other addend, must not be null
   * @return sum as a new Money instance
   */
  public Money add(Money other) {
    requireNonNullMoney(other);
    return new Money(this.amount.add(other.amount));
  }

  /**
   * Subtracts another Money value from this instance.
   *
   * @param other subtrahend, must not be null
   * @return difference as a new Money instance
   */
  public Money subtract(Money other) {
    requireNonNullMoney(other);
    return new Money(this.amount.subtract(other.amount));
  }

  /**
   * Multiplies this Money amount by a ratio (e.g., 0.085 for 8.5%) using HALF_UP rounding.
   *
   * @param rate decimal multiplier or percentage ratio
   * @return rounded product Money instance
   * @throws ValidationException if rate is null
   */
  public Money multiplyRate(BigDecimal rate) {
    if (rate == null) {
      throw new ValidationException("Multiplier rate must not be null");
    }
    return new Money(this.amount.multiply(rate));
  }

  /**
   * Multiplies this Money amount by an integer quantity.
   *
   * @param count integer multiplier
   * @return product Money instance
   */
  public Money multiplyCount(int count) {
    return new Money(this.amount.multiply(BigDecimal.valueOf(count)));
  }

  /**
   * Checks whether this monetary amount equals 0.00.
   *
   * @return true if equal to zero
   */
  public boolean isZero() {
    return this.amount.compareTo(BigDecimal.ZERO) == 0;
  }

  /**
   * Checks whether this monetary amount is strictly positive (> 0.00).
   *
   * @return true if strictly greater than zero
   */
  public boolean isPositive() {
    return this.amount.compareTo(BigDecimal.ZERO) > 0;
  }

  /**
   * Checks whether this monetary amount is strictly negative (< 0.00).
   *
   * @return true if strictly less than zero
   */
  public boolean isNegative() {
    return this.amount.compareTo(BigDecimal.ZERO) < 0;
  }

  private static void requireNonNullMoney(Money other) {
    if (other == null) {
      throw new ValidationException("Operand Money must not be null");
    }
  }

  @Override
  public int compareTo(Money other) {
    requireNonNullMoney(other);
    return this.amount.compareTo(other.amount);
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof Money other)) {
      return false;
    }
    return Objects.equals(this.amount, other.amount);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.amount);
  }

  @Override
  public String toString() {
    return this.amount.toPlainString();
  }
}
