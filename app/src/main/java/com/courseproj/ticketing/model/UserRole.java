package com.courseproj.ticketing.model;

/**
 * Four strictly isolated user roles in the ticketing system (REQ-001).
 */
public enum UserRole {
  /** Event participant / ticket buyer. */
  PARTICIPANT,
  /** Event organizer / ticket seller. */
  ORGANIZER,
  /** On-site ticket inspector / turnstile scanner account. */
  INSPECTOR,
  /** Platform governance administrator. */
  ADMIN
}
