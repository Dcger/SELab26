package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import java.time.LocalDateTime;
import java.util.Objects;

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
   * Constructs an immutable audit log record enforcing non-blank targetObjectId for traceability
   * (REQ-016 / Corner Case #15).
   *
   * @param logId globally unique audit entry identifier
   * @param operatorId acting user account identifier
   * @param operatorRole acting user's RBAC role
   * @param actionType categorized auditable operation or sensitive query
   * @param targetObjectId associated eventId, ticketId, orderId, userId, or ruleId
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
    this.logId = requireNonBlank(logId, "logId");
    this.operatorId = requireNonBlank(operatorId, "operatorId");
    this.operatorRole = requireNonNull(operatorRole, "operatorRole");
    this.actionType = requireNonNull(actionType, "actionType");
    if (this.actionType.requiresTargetObjectId()) {
      this.targetObjectId = requireNonBlank(targetObjectId, "targetObjectId");
    } else {
      this.targetObjectId = optionalTrimmed(targetObjectId);
    }
    this.timestamp = requireNonNull(timestamp, "timestamp");
    this.result = requireNonBlank(result, "result");
  }

  public String getLogId() {
    return logId;
  }

  public String getOperatorId() {
    return operatorId;
  }

  public UserRole getOperatorRole() {
    return operatorRole;
  }

  public AuditAction getActionType() {
    return actionType;
  }

  public String getTargetObjectId() {
    return targetObjectId;
  }

  public LocalDateTime getTimestamp() {
    return timestamp;
  }

  public String getResult() {
    return result;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof AuditLog other)) {
      return false;
    }
    return Objects.equals(this.logId, other.logId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.logId);
  }
}
