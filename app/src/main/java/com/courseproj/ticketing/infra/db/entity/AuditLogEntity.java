package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Append-only Room SQLite table row for immutable audit logs (REQ-016).
 * Stores zero real-name or national ID card columns.
 */
@Entity(
    tableName = "audit_logs",
    indices = {@Index("timestamp"), @Index("operator_id"), @Index("action_type")})
public final class AuditLogEntity {
  @PrimaryKey @NonNull @ColumnInfo(name = "log_id")
  public String logId;

  @NonNull @ColumnInfo(name = "operator_id")
  public String operatorId;

  @NonNull @ColumnInfo(name = "operator_role")
  public String operatorRole;

  @NonNull @ColumnInfo(name = "action_type")
  public String actionType;

  @NonNull @ColumnInfo(name = "target_object_id")
  public String targetObjectId;

  @NonNull @ColumnInfo(name = "timestamp")
  public String timestamp;

  @NonNull @ColumnInfo(name = "result")
  public String result;
}
