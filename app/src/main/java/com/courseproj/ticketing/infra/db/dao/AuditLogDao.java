package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.courseproj.ticketing.infra.db.entity.AuditLogEntity;
import java.util.List;

/**
 * Strictly append-only Room DAO for immutable audit logs (REQ-016).
 * Exposes zero update or delete operations by design.
 */
@Dao
public interface AuditLogDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  void insert(AuditLogEntity entity);

  @Query("SELECT * FROM audit_logs WHERE log_id = :logId LIMIT 1")
  AuditLogEntity findById(String logId);

  @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC, log_id DESC")
  List<AuditLogEntity> findAllDesc();
}
