package com.courseproj.ticketing.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Centralized domain constants eliminating magic numbers across business rules.
 */
public final class DomainConstants {
  /** Remaining stock ratio boundary: strictly above 0.30 is AMPLE; <= 0.30 is TIGHT (REQ-004). */
  public static final BigDecimal AMPLE_STOCK_RATIO_THRESHOLD = new BigDecimal("0.30");

  /** Minimum hours before event start required for voluntary participant refund (REQ-008). */
  public static final long VOLUNTARY_REFUND_MIN_HOURS = 48L;

  /** Default pending order payment expiration window in minutes (sequence_diagram). */
  public static final long DEFAULT_ORDER_EXPIRATION_MINUTES = 15L;

  /** Standard currency scale for all monetary calculations. */
  public static final int MONEY_SCALE = 2;

  /** Upper bound (100%) for commission, penalty, and refund fee rates. */
  public static final BigDecimal MAX_RATE_BOUND = BigDecimal.ONE;

  /** Default platform rule identifier. */
  public static final String DEFAULT_RULE_ID = "GLOBAL_PLATFORM_RULE";

  /** Default platform commission rate (8.5%). */
  public static final BigDecimal DEFAULT_COMMISSION_RATE = new BigDecimal("0.085");

  /** Default organizer delay penalty rate (5.0%). */
  public static final BigDecimal DEFAULT_DELAY_PENALTY_RATE = new BigDecimal("0.050");

  /** Default organizer cancellation penalty rate (15.0%, strictly > delay penalty). */
  public static final BigDecimal DEFAULT_CANCEL_PENALTY_RATE = new BigDecimal("0.150");

  /**
   * Default mainstream tiered voluntary refund fee specification (hoursBefore:feeRate):
   * >= 168h (7d): 5%, >= 72h (3d): 10%, >= 48h (2d): 20% (REQ-008 / INT-03-L010).
   */
  public static final String DEFAULT_TIERED_REFUND_SPEC = "168:0.05,72:0.10,48:0.20";

  /** Public security real-name verification endpoint identifier (REQ-002). */
  public static final String PUBLIC_SECURITY_AUTH_ENDPOINT = "https://gov-auth.mock/verify";

  /** Platform public escrow account identifier (REQ-014). */
  public static final String PLATFORM_ESCROW_ACCOUNT_ID = "PLATFORM_PUBLIC_ESCROW";

  /** Deterministic bootstrap timestamp for initial default platform governance rule. */
  public static final LocalDateTime DEFAULT_RULE_BOOTSTRAP_TIME =
      LocalDateTime.of(2026, 1, 1, 0, 0);

  /** Default device ID prefix assigned to newly registered inspector accounts. */
  public static final String DEFAULT_INSPECTOR_DEVICE_PREFIX = "SCANNER-";

  /** Byte length of cryptographic random salt used for password hashing. */
  public static final int PASSWORD_SALT_BYTES = 16;

  /** Identifier prefix of registered user accounts. */
  public static final String USER_ID_PREFIX = "USR-";

  /** Identifier prefix of immutable audit log entries. */
  public static final String AUDIT_LOG_ID_PREFIX = "LOG-";

  /** Identifier prefix of event settlement statements. */
  public static final String SETTLEMENT_ID_PREFIX = "SET-";

  private DomainConstants() {
    throw new AssertionError("Utility constants class cannot be instantiated");
  }
}
