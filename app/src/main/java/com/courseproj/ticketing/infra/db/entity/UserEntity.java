package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Room SQLite table row for privacy-minimized user accounts and role profiles (REQ-002 / REQ-020).
 * Stores zero real-name or national ID card columns.
 */
@Entity(
    tableName = "users",
    indices = {@Index(value = {"username"}, unique = true)})
public final class UserEntity {
  @PrimaryKey @NonNull @ColumnInfo(name = "user_id")
  public String userId;

  @NonNull @ColumnInfo(name = "username")
  public String username;

  @NonNull @ColumnInfo(name = "password_hash")
  public String passwordHash;

  @NonNull @ColumnInfo(name = "phone")
  public String phone;

  @NonNull @ColumnInfo(name = "role")
  public String role;

  @ColumnInfo(name = "real_name_verified")
  public boolean realNameVerified;

  @ColumnInfo(name = "registered_at")
  public String registeredAt;

  @ColumnInfo(name = "organizer_delay_count")
  public int organizerDelayCount;

  @ColumnInfo(name = "organizer_settled_income")
  public String organizerSettledIncome;

  @ColumnInfo(name = "inspector_device_id")
  public String inspectorDeviceId;

  @ColumnInfo(name = "inspector_authorized_events")
  public String inspectorAuthorizedEvents;
}
