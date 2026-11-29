package com.courseproj.ticketing.model;

/**
 * Auditable business mutation and sensitive admin query action types (REQ-016).
 */
public enum AuditAction {
  /** New account registered after public security real-name verification. */
  USER_REGISTER,
  /** Event draft created by organizer. */
  EVENT_CREATE,
  /** Event submitted by organizer for platform review. */
  EVENT_SUBMIT,
  /** Event approved or rejected by platform admin. */
  EVENT_AUDIT,
  /** Event time delayed by organizer triggering penalty and free-refund channel. */
  EVENT_DELAY,
  /** Event canceled by organizer triggering full refunds and cancellation penalty. */
  EVENT_CANCEL,
  /** Event capacity expanded by organizer without fee. */
  EVENT_EXPAND,
  /** Inspector permission granted by organizer. */
  INSPECTOR_ASSIGN,
  /** Global commission, penalty, or tiered refund rules updated by admin. */
  RULE_CONFIG,
  /** Order paid and ticket issued or late-payment auto-refunded. */
  ORDER_PAYMENT,
  /** Ticket refunded to participant. */
  TICKET_REFUND,
  /** Prepaid waitlist entry queued, auto-filled, or deadline-refunded. */
  WAITLIST_PROCESS,
  /** On-site ticket QR verification executed. */
  TICKET_CHECK_IN,
  /** Event funds settled by platform admin. */
  SETTLEMENT_EXECUTE,
  /** Platform admin queried user ticket records, event details, or organizer income. */
  ADMIN_QUERY_SENSITIVE;

  /**
   * Indicates whether audit entries of this action type must carry a non-blank targetObjectId
   * for traceability (REQ-016).
   *
   * @return true for all object-scoped auditable actions
   */
  public boolean requiresTargetObjectId() {
    return true;
  }
}
