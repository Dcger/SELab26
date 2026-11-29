package com.courseproj.ticketing.model;

/**
 * Payment lifecycle status of a purchase or waitlist order (sequence_diagram).
 */
public enum OrderStatus {
  /** Created and awaiting escrow payment before expiresAt. */
  PENDING,
  /** Escrow payment confirmed within validity window. */
  PAID,
  /** Closed due to payment failure, cancellation, or expiration. */
  CLOSED,
  /** Payment refunded back to participant. */
  REFUNDED
}
