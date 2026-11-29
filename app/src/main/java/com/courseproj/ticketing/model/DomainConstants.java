package com.courseproj.ticketing.model;

import java.math.BigDecimal;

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

  /** Public security real-name verification endpoint identifier (REQ-002). */
  public static final String PUBLIC_SECURITY_AUTH_ENDPOINT = "https://gov-auth.mock/verify";

  /** Platform public escrow account identifier (REQ-014). */
  public static final String PLATFORM_ESCROW_ACCOUNT_ID = "PLATFORM_PUBLIC_ESCROW";

  private DomainConstants() {
    throw new UnsupportedOperationException("Utility constants class");
  }
}
