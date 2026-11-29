package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.courseproj.ticketing.infra.db.entity.EventSettlementEntity;
import com.courseproj.ticketing.infra.db.entity.PlatformRuleEntity;

/**
 * Room DAO for active platform rules and immutable per-event financial settlement statements.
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
}
