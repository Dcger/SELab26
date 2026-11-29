package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.ValidationException;

/**
 * Shared domain precondition guards eliminating duplicated null/blank/range checks across entities
 * and DTOs.
 */
public final class DomainPreconditions {
  private DomainPreconditions() {
    throw new AssertionError("Utility class cannot be instantiated");
  }

  /**
   * Validates that a string is neither null nor blank, returning its trimmed value.
   *
   * @param value candidate string
   * @param fieldName attribute name for diagnostic message
   * @return trimmed non-empty string
   * @throws ValidationException if value is null or blank
   */
  public static String requireNonBlank(String value, String fieldName) {
    if (value == null || value.trim().isEmpty()) {
      throw new ValidationException(fieldName + " must not be blank");
    }
    return value.trim();
  }

  /**
   * Validates that an object reference is non-null.
   *
   * @param <T> reference type
   * @param value candidate reference
   * @param fieldName attribute name for diagnostic message
   * @return non-null value
   * @throws ValidationException if value is null
   */
  public static <T> T requireNonNull(T value, String fieldName) {
    if (value == null) {
      throw new ValidationException(fieldName + " must not be null");
    }
    return value;
  }

  /**
   * Validates that an integer is strictly positive (> 0).
   *
   * @param value candidate integer
   * @param fieldName attribute name for diagnostic message
   * @return validated positive integer
   * @throws ValidationException if value <= 0
   */
  public static int requirePositive(int value, String fieldName) {
    if (value <= 0) {
      throw new ValidationException(fieldName + " must be strictly positive");
    }
    return value;
  }

  /**
   * Validates that an integer is non-negative (>= 0).
   *
   * @param value candidate integer
   * @param fieldName attribute name for diagnostic message
   * @return validated non-negative integer
   * @throws ValidationException if value < 0
   */
  public static int requireNonNegative(int value, String fieldName) {
    if (value < 0) {
      throw new ValidationException(fieldName + " must not be negative");
    }
    return value;
  }
}
