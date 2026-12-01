package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * Key-value persistence row storing standalone runtime metadata (simulated clock offset, demo seed
 * completion marker, and bank-captured pending escrow transaction references).
 */
@Entity(tableName = "runtime_state")
public final class RuntimeStateEntity {
  @PrimaryKey @NonNull @ColumnInfo(name = "state_key")
  public String stateKey;

  @NonNull @ColumnInfo(name = "state_value")
  public String stateValue;

  public RuntimeStateEntity(@NonNull String stateKey, @NonNull String stateValue) {
    this.stateKey = stateKey;
    this.stateValue = stateValue;
  }
}
