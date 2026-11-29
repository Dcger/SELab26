package com.courseproj.ticketing.model;

import java.time.LocalDateTime;

/**
 * Append-only, immutable audit log entry recording critical operations and admin sensitive queries.
 */
public class AuditLog {
  private final String logId;
  private final String operatorId;
  private final UserRole operatorRole;
  private final AuditAction actionType;
  private final String targetObjectId;
  private final LocalDateTime timestamp;
  private final String result;

  /**
   * Constructs an immutable audit log record (REQ-016).
   *
   * @param logId globally unique audit entry identifier
   * @param operatorId acting user account identifier
   * @param operatorRole acting user's RBAC role
   * @param actionType categorized auditable operation or sensitive query
   * @param targetObjectId associated eventId, ticketId, orderId, or ruleId
   * @param timestamp exact occurrence timestamp
   * @param result desensitized summary of execution outcome
   */
  public AuditLog(
      String logId,
      String operatorId,
      UserRole operatorRole,
      AuditAction actionType,
      String targetObjectId,
      LocalDateTime timestamp,
      String result) {
    this.logId = logId;
    this.operatorId = operatorId;
    this.operatorRole = operatorRole;
    this.actionType = actionType;
    this.targetObjectId = targetObjectId;
    this.timestamp = timestamp;
    this.result = result;
  }

  public String getLogId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getOperatorId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public UserRole getOperatorRole() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public AuditAction getActionType() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getTargetObjectId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getTimestamp() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getResult() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
