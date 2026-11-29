package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;

import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Multi-condition query filter for platform administrator audit log inspection (REQ-016).
 */
public final class AuditLogFilter {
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
    if (fromTime != null && toTime != null && fromTime.isAfter(toTime)) {
      throw new ValidationException("fromTime must not be after toTime");
    }
    this.fromTime = fromTime;
    this.toTime = toTime;
    String cleanOperator = optionalTrimmed(operatorId);
    this.operatorId = cleanOperator.isEmpty() ? null : cleanOperator;
    this.actionType = actionType;
  }

  /**
   * Returns a wildcard filter matching all audit logs.
   *
   * @return wildcard AuditLogFilter
   */
  public static AuditLogFilter all() {
    return new AuditLogFilter(null, null, null, null);
  }

  /**
   * Evaluates whether a given AuditLog entry satisfies all non-null predicates in this filter.
   *
   * @param log candidate audit log entry
   * @return true if matched
   */
  public boolean matches(AuditLog log) {
    if (log == null) {
      return false;
    }
    if (fromTime != null && log.getTimestamp().isBefore(fromTime)) {
      return false;
    }
    if (toTime != null && log.getTimestamp().isAfter(toTime)) {
      return false;
    }
    if (operatorId != null && !operatorId.equals(log.getOperatorId())) {
      return false;
    }
    return actionType == null || actionType == log.getActionType();
  }

  public LocalDateTime getFromTime() {
    return fromTime;
  }

  public LocalDateTime getToTime() {
    return toTime;
  }

  public String getOperatorId() {
    return operatorId;
  }

  public AuditAction getActionType() {
    return actionType;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof AuditLogFilter other)) {
      return false;
    }
    return Objects.equals(this.fromTime, other.fromTime)
        && Objects.equals(this.toTime, other.toTime)
        && Objects.equals(this.operatorId, other.operatorId)
        && this.actionType == other.actionType;
  }

  @Override
  public int hashCode() {
    return Objects.hash(fromTime, toTime, operatorId, actionType);
  }
}
