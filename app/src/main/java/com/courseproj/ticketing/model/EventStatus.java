package com.courseproj.ticketing.model;

/**
 * Lifecycle states of an event from draft creation through completion or cancellation (REQ-021).
 */
public enum EventStatus {
  /** Saved by organizer as editable draft; invisible to participants. */
  DRAFT,
  /** Submitted by organizer awaiting platform admin audit; invisible to participants. */
  PENDING_REVIEW,
  /** Approved by admin and publicly visible on storefront. */
  PUBLISHED,
  /** Rejected by admin; organizer may edit and resubmit. */
  REJECTED,
  /** Canceled by organizer; all paid tickets and waitlists refunded in full (REQ-010). */
  CANCELED,
  /** Event concluded; post-event comments and settlement unlocked. */
  FINISHED
}
