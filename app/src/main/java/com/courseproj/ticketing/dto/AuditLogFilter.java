package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;

import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import java.time.LocalDateTime;

/**
 * Multi-condition query filter for platform administrator audit log inspection (REQ-016).
 */
public record AuditLogFilter(
    LocalDateTime fromTime,
    LocalDateTime toTime,
    String operatorId,
    AuditAction actionType) {

  public AuditLogFilter {
    if (fromTime != null && toTime != null && fromTime.isAfter(toTime)) {
      throw new ValidationException("fromTime must not be after toTime");
    }
    String cleanOperator = optionalTrimmed(operatorId);
    operatorId = cleanOperator.isEmpty() ? null : cleanOperator;
  }

  public static AuditLogFilter all() {
    return new AuditLogFilter(null, null, null, null);
  }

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
}
