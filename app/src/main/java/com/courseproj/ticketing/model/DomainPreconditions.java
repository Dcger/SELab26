package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;

/**
 * Shared domain precondition guards eliminating duplicated null/blank/range/rate/URI checks across
 * entities and DTOs, including full Unicode whitespace handling (e.g., U+3000 ideographic space).
 */
public final class DomainPreconditions {
  private DomainPreconditions() {
    throw new AssertionError("Utility class cannot be instantiated");
  }

  /**
   * Strips leading and trailing ASCII and Unicode whitespace characters (including U+3000 and
   * U+00A0) in an Android API 26+ compatible manner.
   *
   * @param value input string, must not be null
   * @return stripped substring
   */
  public static String stripUnicodeWhitespace(String value) {
    int length = value.length();
    int start = 0;
    while (start < length) {
      int codePoint = value.codePointAt(start);
      if (!isUnicodeSpace(codePoint)) {
        break;
      }
      start += Character.charCount(codePoint);
    }
    int end = length;
    while (end > start) {
      int codePoint = value.codePointBefore(end);
      if (!isUnicodeSpace(codePoint)) {
        break;
      }
      end -= Character.charCount(codePoint);
    }
    return value.substring(start, end);
  }

  private static boolean isUnicodeSpace(int codePoint) {
    return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
  }

  /**
   * Normalizes an optional nullable string by stripping leading/trailing Unicode whitespace,
   * returning an empty string when null or blank.
   *
   * @param value optional candidate string
   * @return stripped string or {@code ""}
   */
  public static String optionalTrimmed(String value) {
    return value == null ? "" : stripUnicodeWhitespace(value);
  }

  /**
   * Validates that a string is neither null nor Unicode-blank, returning its stripped value.
   *
   * @param value candidate string
   * @param fieldName attribute name for diagnostic message
   * @return stripped non-empty string
   * @throws ValidationException if value is null or contains only whitespace
   */
  public static String requireNonBlank(String value, String fieldName) {
    if (value == null) {
      throw new ValidationException(fieldName + " must not be blank");
    }
    String stripped = stripUnicodeWhitespace(value);
    if (stripped.isEmpty()) {
      throw new ValidationException(fieldName + " must not be blank");
    }
    return stripped;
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

  /**
   * Validates that an external API endpoint is a well-formed HTTPS URI with a non-empty host
   * (enforcing encrypted transport per REQ-002 and REQ-020).
   *
   * @param endpointText candidate URI string
   * @param fieldName attribute name for diagnostic message
   * @return stripped validated HTTPS URI string
   * @throws ValidationException if blank, non-HTTPS, missing host, or syntactically invalid
   */
  public static String requireHttpsEndpoint(String endpointText, String fieldName) {
    String cleaned = requireNonBlank(endpointText, fieldName);
    try {
      URI uri = new URI(cleaned);
      String scheme = uri.getScheme();
      String host = uri.getHost();
      if (scheme == null || !"https".equalsIgnoreCase(scheme)) {
        throw new ValidationException(fieldName + " must use encrypted https scheme");
      }
      if (host == null || stripUnicodeWhitespace(host).isEmpty()) {
        throw new ValidationException(fieldName + " must include a valid host");
      }
      return cleaned;
    } catch (URISyntaxException ex) {
      throw new ValidationException(fieldName + " is not a valid URI: " + cleaned);
    }
  }

  /**
   * Validates platform commission, delay penalty, and cancellation penalty rate invariants:
   * {@code commissionRate in [0, 1)}, {@code delayPenaltyRate in [0, 1)},
   * {@code cancelPenaltyRate in (delayPenaltyRate, 1]} (REQ-010 / REQ-014).
   *
   * @param commissionRate platform commission ratio
   * @param delayPenaltyRate delay penalty ratio
   * @param cancelPenaltyRate cancellation penalty ratio
   */
  public static void validateFeeRates(
      BigDecimal commissionRate,
      BigDecimal delayPenaltyRate,
      BigDecimal cancelPenaltyRate) {
    requireNonNull(commissionRate, "commissionRate");
    requireNonNull(delayPenaltyRate, "delayPenaltyRate");
    requireNonNull(cancelPenaltyRate, "cancelPenaltyRate");
    if (commissionRate.compareTo(BigDecimal.ZERO) < 0
        || commissionRate.compareTo(DomainConstants.MAX_RATE_BOUND) >= 0) {
      throw new ValidationException("commissionRate must be in [0, 1)");
    }
    if (delayPenaltyRate.compareTo(BigDecimal.ZERO) < 0
        || delayPenaltyRate.compareTo(DomainConstants.MAX_RATE_BOUND) >= 0) {
      throw new ValidationException("delayPenaltyRate must be in [0, 1)");
    }
    if (cancelPenaltyRate.compareTo(BigDecimal.ZERO) < 0
        || cancelPenaltyRate.compareTo(DomainConstants.MAX_RATE_BOUND) > 0) {
      throw new ValidationException("cancelPenaltyRate must be in [0, 1]");
    }
    if (cancelPenaltyRate.compareTo(delayPenaltyRate) <= 0) {
      throw new ValidationException(
          "Cancellation penalty rate must be strictly greater than delay penalty rate");
    }
  }
}
