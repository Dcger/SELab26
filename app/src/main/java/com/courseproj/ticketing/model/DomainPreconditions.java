package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.LocalDateTime;

/**
 * Shared domain precondition guards eliminating duplicated null/blank/range/rate/URI/overflow
 * checks across entities and DTOs, including full Unicode whitespace handling (e.g., U+3000).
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
   * @throws ValidationException if value is null
   */
  public static String stripUnicodeWhitespace(String value) {
    requireNonNull(value, "value");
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
   * Adds two integers and converts 32-bit overflow into a domain {@link ValidationException}
   * rather than leaking a raw {@link ArithmeticException}.
   *
   * @param base current integer value
   * @param delta increment to add
   * @param fieldName counter name for diagnostic message
   * @return exact sum
   * @throws ValidationException if 32-bit integer overflow occurs
   */
  public static int checkedAddExact(int base, int delta, String fieldName) {
    try {
      return Math.addExact(base, delta);
    } catch (ArithmeticException ex) {
      throw new ValidationException("Numeric overflow while updating " + fieldName);
    }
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
   * Normalizes and validates an optional or mandatory third-party HTTPS authentication endpoint.
   *
   * @param rawEndpoint nullable candidate URI string
   * @param mandatory true when requireRealName is enabled
   * @param fieldName attribute name for diagnostic message
   * @return validated HTTPS URI string, or {@code ""} when optional and blank
   */
  public static String normalizeHttpsEndpoint(
      String rawEndpoint, boolean mandatory, String fieldName) {
    String cleaned = optionalTrimmed(rawEndpoint);
    if (mandatory || !cleaned.isEmpty()) {
      return requireHttpsEndpoint(cleaned, fieldName);
    }
    return "";
  }

  /**
   * Shared validator for configured event schedule, positive price, positive capacity, detail
   * completeness, and third-party HTTPS endpoint.
   *
   * @param eventTime scheduled start time
   * @param saleStartTime scheduled sale opening time (strictly before eventTime)
   * @param price ticket price (strictly positive)
   * @param maxCapacity maximum capacity (strictly positive)
   * @param requireRealName whether real-name verification is required
   * @param thirdPartyAuthApi third-party endpoint string
   * @param detail event detail value object
   */
  public static String validateConfiguredEventCore(
      LocalDateTime eventTime,
      LocalDateTime saleStartTime,
      Money price,
      int maxCapacity,
      boolean requireRealName,
      String thirdPartyAuthApi,
      EventDetail detail) {
    requireNonNull(eventTime, "eventTime");
    requireNonNull(saleStartTime, "saleStartTime");
    if (!saleStartTime.isBefore(eventTime)) {
      throw new ValidationException("saleStartTime must be strictly before eventTime");
    }
    Money validPrice = requireNonNull(price, "price");
    if (!validPrice.isPositive()) {
      throw new ValidationException("Ticket price must be strictly positive");
    }
    requirePositive(maxCapacity, "maxCapacity");
    String endpoint =
        normalizeHttpsEndpoint(thirdPartyAuthApi, requireRealName, "thirdPartyAuthApi");
    requireNonNull(detail, "detail").validateContent();
    return endpoint;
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
