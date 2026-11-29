package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Embedded;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import java.util.Objects;

/**
 * Room SQLite table row for privacy-minimized user accounts and role profiles (REQ-002 / REQ-020).
 * Stores zero real-name or national ID card columns.
 */
@Entity(
    tableName = "users",
    indices = {@Index(value = {"username"}, unique = true)})
public final class UserEntity {
  /** Core credential and RBAC columns shared by all user accounts. */
  public static final class AccountColumns {
    @NonNull
    @ColumnInfo(name = "username")
    private final String username;

    @NonNull
    @ColumnInfo(name = "password_hash")
    private final String passwordHash;

    @NonNull
    @ColumnInfo(name = "phone")
    private final String phone;

    @NonNull
    @ColumnInfo(name = "role")
    private final String role;

    @ColumnInfo(name = "real_name_verified")
    private final boolean realNameVerified;

    public AccountColumns(
        @NonNull String username,
        @NonNull String passwordHash,
        @NonNull String phone,
        @NonNull String role,
        boolean realNameVerified) {
      this.username = Objects.requireNonNull(username, "username");
      this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
      this.phone = Objects.requireNonNull(phone, "phone");
      this.role = Objects.requireNonNull(role, "role");
      this.realNameVerified = realNameVerified;
    }

    @NonNull
    public String getUsername() {
      return username;
    }

    @NonNull
    public String getPasswordHash() {
      return passwordHash;
    }

    @NonNull
    public String getPhone() {
      return phone;
    }

    @NonNull
    public String getRole() {
      return role;
    }

    public boolean isRealNameVerified() {
      return realNameVerified;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof AccountColumns other)) {
        return false;
      }
      return realNameVerified == other.realNameVerified
          && Objects.equals(username, other.username)
          && Objects.equals(passwordHash, other.passwordHash)
          && Objects.equals(phone, other.phone)
          && Objects.equals(role, other.role);
    }

    @Override
    public int hashCode() {
      return Objects.hash(username, passwordHash, phone, role, realNameVerified);
    }
  }

  /** Role-specific profile columns for Participant, Organizer, and Inspector subclasses. */
  public static final class ProfileColumns {
    @ColumnInfo(name = "registered_at")
    private final String registeredAt;

    @ColumnInfo(name = "organizer_delay_count")
    private final int organizerDelayCount;

    @ColumnInfo(name = "organizer_settled_income")
    private final String organizerSettledIncome;

    @ColumnInfo(name = "inspector_device_id")
    private final String inspectorDeviceId;

    @ColumnInfo(name = "inspector_authorized_events")
    private final String inspectorAuthorizedEvents;

    public ProfileColumns(
        String registeredAt,
        int organizerDelayCount,
        String organizerSettledIncome,
        String inspectorDeviceId,
        String inspectorAuthorizedEvents) {
      this.registeredAt = registeredAt;
      this.organizerDelayCount = organizerDelayCount;
      this.organizerSettledIncome = organizerSettledIncome;
      this.inspectorDeviceId = inspectorDeviceId;
      this.inspectorAuthorizedEvents = inspectorAuthorizedEvents;
    }

    public String getRegisteredAt() {
      return registeredAt;
    }

    public int getOrganizerDelayCount() {
      return organizerDelayCount;
    }

    public String getOrganizerSettledIncome() {
      return organizerSettledIncome;
    }

    public String getInspectorDeviceId() {
      return inspectorDeviceId;
    }

    public String getInspectorAuthorizedEvents() {
      return inspectorAuthorizedEvents;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof ProfileColumns other)) {
        return false;
      }
      return organizerDelayCount == other.organizerDelayCount
          && Objects.equals(registeredAt, other.registeredAt)
          && Objects.equals(organizerSettledIncome, other.organizerSettledIncome)
          && Objects.equals(inspectorDeviceId, other.inspectorDeviceId)
          && Objects.equals(inspectorAuthorizedEvents, other.inspectorAuthorizedEvents);
    }

    @Override
    public int hashCode() {
      return Objects.hash(
          registeredAt,
          organizerDelayCount,
          organizerSettledIncome,
          inspectorDeviceId,
          inspectorAuthorizedEvents);
    }
  }

  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "user_id")
  private final String userId;

  @NonNull
  @Embedded
  private final AccountColumns account;

  @NonNull
  @Embedded
  private final ProfileColumns profile;

  public UserEntity(
      @NonNull String userId, @NonNull AccountColumns account, @NonNull ProfileColumns profile) {
    this.userId = Objects.requireNonNull(userId, "userId");
    this.account = Objects.requireNonNull(account, "account");
    this.profile = Objects.requireNonNull(profile, "profile");
  }

  @NonNull
  public String getUserId() {
    return userId;
  }

  @NonNull
  public AccountColumns getAccount() {
    return account;
  }

  @NonNull
  public ProfileColumns getProfile() {
    return profile;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof UserEntity other)) {
      return false;
    }
    return Objects.equals(userId, other.userId)
        && Objects.equals(account, other.account)
        && Objects.equals(profile, other.profile);
  }

  @Override
  public int hashCode() {
    return Objects.hash(userId, account, profile);
  }
}
