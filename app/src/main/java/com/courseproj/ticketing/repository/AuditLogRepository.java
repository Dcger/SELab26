package com.courseproj.ticketing.repository;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.model.AuditLog;
import java.util.List;

/**
 * Strictly append-only repository contract for audit logs (REQ-016).
 * Update and delete operations are intentionally omitted by design to guarantee immutability.
 */
public interface AuditLogRepository {
  /**
   * Appends a new immutable audit log entry.
   *
   * @param log audit log record
   */
  void append(AuditLog log);

  /**
   * Queries audit logs matching multi-condition filter criteria ordered by timestamp descending.
   *
   * @param filter optional time-range, operatorId, and actionType filter
   * @return matching immutable audit log entries
   */
  List<AuditLog> query(AuditLogFilter filter);
}
