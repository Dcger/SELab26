package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import java.util.Objects;

/**
 * Append-only Room SQLite table row for immutable audit logs (REQ-016).
 * Stores zero real-name or national ID card columns.
 */
@Entity(
    tableName = "audit_logs",
    indices = {@Index("timestamp"), @Index("operator_id"), @Index("action_type")})
public final class AuditLogEntity {
  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "log_id")
  private final String logId;

  @NonNull
  @ColumnInfo(name = "operator_id")
  private final String operatorId;

  @NonNull
  @ColumnInfo(name = "operator_role")
  private final String operatorRole;

  @NonNull
  @ColumnInfo(name = "action_type")
  private final String actionType;

  @NonNull
  @ColumnInfo(name = "target_object_id")
  private final String targetObjectId;

  @NonNull
  @ColumnInfo(name = "timestamp")
  private final String timestamp;

  @NonNull
  @ColumnInfo(name = "result")
  private final String result;

  public AuditLogEntity(
      @NonNull String logId,
      @NonNull String operatorId,
      @NonNull String operatorRole,
      @NonNull String actionType,
      @NonNull String targetObjectId,
      @NonNull String timestamp,
      @NonNull String result) {
    this.logId = Objects.requireNonNull(logId, "logId");
    this.operatorId = Objects.requireNonNull(operatorId, "operatorId");
    this.operatorRole = Objects.requireNonNull(operatorRole, "operatorRole");
    this.actionType = Objects.requireNonNull(actionType, "actionType");
    this.targetObjectId = Objects.requireNonNull(targetObjectId, "targetObjectId");
    this.timestamp = Objects.requireNonNull(timestamp, "timestamp");
    this.result = Objects.requireNonNull(result, "result");
  }

  @NonNull
  public String getLogId() {
    return logId;
  }

  @NonNull
  public String getOperatorId() {
    return operatorId;
  }

  @NonNull
  public String getOperatorRole() {
    return operatorRole;
  }

  @NonNull
  public String getActionType() {
    return actionType;
  }

  @NonNull
  public String getTargetObjectId() {
    return targetObjectId;
  }

  @NonNull
  public String getTimestamp() {
    return timestamp;
  }

  @NonNull
  public String getResult() {
    return result;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof AuditLogEntity other)) {
      return false;
    }
    return Objects.equals(logId, other.logId)
        && Objects.equals(operatorId, other.operatorId)
        && Objects.equals(operatorRole, other.operatorRole)
        && Objects.equals(actionType, other.actionType)
        && Objects.equals(targetObjectId, other.targetObjectId)
        && Objects.equals(timestamp, other.timestamp)
        && Objects.equals(result, other.result);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        logId, operatorId, operatorRole, actionType, targetObjectId, timestamp, result);
  }
}
