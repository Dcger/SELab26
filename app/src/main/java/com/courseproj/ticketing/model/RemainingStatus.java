package com.courseproj.ticketing.model;

/**
 * Desensitized remaining ticket availability status shown to participants (REQ-004).
 */
public enum RemainingStatus {
  /** Available tickets strictly exceed 30% of max capacity (> 30%). */
  AMPLE,
  /** Available tickets are greater than 0 and at most 30% of max capacity (<= 30%). */
  TIGHT,
  /** Available tickets equal 0; waitlist booking may be initiated. */
  SOLD_OUT
}
