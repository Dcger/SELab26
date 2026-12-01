package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.PlatformRuleEntity;
import com.courseproj.ticketing.infra.db.entity.RuntimeStateEntity;

/**
 * Room DAO for active platform rules, immutable per-event financial settlement statements, and
 * standalone runtime state entries.
 */
@Dao
public interface SettlementDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  void upsertRule(PlatformRuleEntity entity);

  @Query("SELECT * FROM platform_rules WHERE slot_id = :slotId LIMIT 1")
  PlatformRuleEntity findRuleBySlot(String slotId);

  @Insert(onConflict = OnConflictStrategy.ABORT)
  void insertSettlement(EventSettlementEntity entity);

  @Query("SELECT * FROM event_settlements WHERE settlement_id = :settlementId LIMIT 1")
  EventSettlementEntity findSettlementById(String settlementId);

  @Query("SELECT * FROM event_settlements WHERE event_id = :eventId LIMIT 1")
  EventSettlementEntity findSettlementByEventId(String eventId);

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  void upsertRuntimeState(RuntimeStateEntity entity);

  @Query("SELECT state_value FROM runtime_state WHERE state_key = :stateKey LIMIT 1")
  String findRuntimeValue(String stateKey);
}
