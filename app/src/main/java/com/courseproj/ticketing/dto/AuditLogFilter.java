package com.courseproj.ticketing.dto;

import com.courseproj.ticketing.model.AuditAction;
import java.time.LocalDateTime;

/**
 * Multi-condition query filter for platform administrator audit log inspection (REQ-016).
 */
public class AuditLogFilter {
  private final LocalDateTime fromTime;
  private final LocalDateTime toTime;
  private final String operatorId;
  private final AuditAction actionType;

  /**
   * Constructs an audit log query filter where null fields act as wildcards.
   *
   * @param fromTime inclusive start timestamp, or null
   * @param toTime inclusive end timestamp, or null
   * @param operatorId exact operator user ID filter, or null
   * @param actionType specific audit action filter, or null
   */
  public AuditLogFilter(
      LocalDateTime fromTime,
      LocalDateTime toTime,
      String operatorId,
      AuditAction actionType) {
    this.fromTime = fromTime;
    this.toTime = toTime;
    this.operatorId = operatorId;
    this.actionType = actionType;
  }

  public LocalDateTime getFromTime() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getToTime() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getOperatorId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public AuditAction getActionType() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
