package com.courseproj.ticketing.model;

/**
 * Booking mode determined atomically at order creation based on stock availability.
 */
public enum OrderMode {
  /** Normal ticket purchase with 1 reserved seat locked. */
  BUY,
  /** Sold-out waitlist registration requiring full prepayment without stock reservation. */
  WAITLIST
}
