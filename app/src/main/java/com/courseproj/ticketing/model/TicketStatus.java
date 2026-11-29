package com.courseproj.ticketing.model;

/**
 * Six mandatory ticket/registration lifecycle states forbidding reverse transitions (REQ-006).
 */
public enum TicketStatus {
  /** Prepaid and queued on waitlist awaiting seat allocation. */
  WAITLISTING,
  /** Valid issued ticket awaiting single on-site QR check-in. */
  UNUSED,
  /** Verified once at check-in gate; cannot refund or re-enter. */
  CHECKED_IN,
  /** Refunded due to voluntary refund, event delay refund, or event cancellation. */
  REFUNDED,
  /** Waitlist entry unfilled by deadline and refunded 100%. */
  WAITLIST_REFUNDED,
  /** Participant absent past check-in deadline; non-refundable and non-verifiable. */
  EXPIRED
}
