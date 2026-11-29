package com.courseproj.ticketing.model;

/**
 * Queue status of a prepaid waitlist entry (REQ-007).
 */
public enum WaitlistStatus {
  /** Actively queued awaiting released or expanded inventory. */
  WAITING,
  /** Automatically fulfilled and converted into an UNUSED ticket. */
  FULFILLED,
  /** Unfilled by check-in deadline and automatically refunded in full. */
  REFUNDED_UNFILLED,
  /** Event canceled and automatically refunded in full. */
  CANCELED_REFUNDED
}
