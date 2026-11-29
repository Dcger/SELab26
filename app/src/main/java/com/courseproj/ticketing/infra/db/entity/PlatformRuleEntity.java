package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;
import java.util.Objects;

/**
 * Room SQLite table row storing the active global platform governance rule configuration (REQ-014).
 */
@Entity(tableName = "platform_rules")
public final class PlatformRuleEntity {
  /** Singleton primary-key slot identifier holding the active platform governance rule. */
  public static final String ACTIVE_RULE_SLOT = "CURRENT_ACTIVE_RULE";

  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "slot_id")
  private final String slotId;

  @NonNull
  @ColumnInfo(name = "rule_id")
  private final String ruleId;

  @NonNull
  @ColumnInfo(name = "commission_rate")
  private final String commissionRate;

  @NonNull
  @ColumnInfo(name = "delay_penalty_rate")
  private final String delayPenaltyRate;

  @NonNull
  @ColumnInfo(name = "cancel_penalty_rate")
  private final String cancelPenaltyRate;

  @NonNull
  @ColumnInfo(name = "tiered_refund_rates_spec")
  private final String tieredRefundRatesSpec;

  @NonNull
  @ColumnInfo(name = "updated_at")
  private final String updatedAt;

  public PlatformRuleEntity(
      @NonNull String slotId,
      @NonNull String ruleId,
      @NonNull String commissionRate,
      @NonNull String delayPenaltyRate,
      @NonNull String cancelPenaltyRate,
      @NonNull String tieredRefundRatesSpec,
      @NonNull String updatedAt) {
    this.slotId = Objects.requireNonNull(slotId, "slotId");
    this.ruleId = Objects.requireNonNull(ruleId, "ruleId");
    this.commissionRate = Objects.requireNonNull(commissionRate, "commissionRate");
    this.delayPenaltyRate = Objects.requireNonNull(delayPenaltyRate, "delayPenaltyRate");
    this.cancelPenaltyRate = Objects.requireNonNull(cancelPenaltyRate, "cancelPenaltyRate");
    this.tieredRefundRatesSpec =
        Objects.requireNonNull(tieredRefundRatesSpec, "tieredRefundRatesSpec");
    this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
  }

  @NonNull
  public String getSlotId() {
    return slotId;
  }

  @NonNull
  public String getRuleId() {
    return ruleId;
  }

  @NonNull
  public String getCommissionRate() {
    return commissionRate;
  }

  @NonNull
  public String getDelayPenaltyRate() {
    return delayPenaltyRate;
  }

  @NonNull
  public String getCancelPenaltyRate() {
    return cancelPenaltyRate;
  }

  @NonNull
  public String getTieredRefundRatesSpec() {
    return tieredRefundRatesSpec;
  }

  @NonNull
  public String getUpdatedAt() {
    return updatedAt;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof PlatformRuleEntity other)) {
      return false;
    }
    return Objects.equals(slotId, other.slotId)
        && Objects.equals(ruleId, other.ruleId)
        && Objects.equals(commissionRate, other.commissionRate)
        && Objects.equals(delayPenaltyRate, other.delayPenaltyRate)
        && Objects.equals(cancelPenaltyRate, other.cancelPenaltyRate)
        && Objects.equals(tieredRefundRatesSpec, other.tieredRefundRatesSpec)
        && Objects.equals(updatedAt, other.updatedAt);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        slotId,
        ruleId,
        commissionRate,
        delayPenaltyRate,
        cancelPenaltyRate,
        tieredRefundRatesSpec,
        updatedAt);
  }
}
