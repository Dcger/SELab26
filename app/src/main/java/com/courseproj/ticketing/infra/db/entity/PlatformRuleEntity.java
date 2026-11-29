package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Room SQLite table row storing the active global platform governance rule configuration (REQ-014).
 */
@Entity(tableName = "platform_rules")
public final class PlatformRuleEntity {
  public static final String ACTIVE_RULE_SLOT = "CURRENT_ACTIVE_RULE";

  @PrimaryKey @NonNull @ColumnInfo(name = "slot_id")
  public String slotId;

  @NonNull @ColumnInfo(name = "rule_id")
  public String ruleId;

  @NonNull @ColumnInfo(name = "commission_rate")
  public String commissionRate;

  @NonNull @ColumnInfo(name = "delay_penalty_rate")
  public String delayPenaltyRate;

  @NonNull @ColumnInfo(name = "cancel_penalty_rate")
  public String cancelPenaltyRate;

  @NonNull @ColumnInfo(name = "tiered_refund_rates_spec")
  public String tieredRefundRatesSpec;

  @NonNull @ColumnInfo(name = "updated_at")
  public String updatedAt;
}
