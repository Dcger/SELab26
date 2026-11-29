package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import java.util.Objects;

/**
 * Abstract base user account storing privacy-minimized credentials (username and phone only).
 * Never stores real name or national ID number in accordance with REQ-002 and REQ-020.
 */
public abstract class UserAccount {
  private final String userId;
  private final String username;
  private final String passwordHash;
  private final String phone;
  private final UserRole role;
  private final boolean realNameVerified;

  /**
   * Protected constructor for role-specific account subclasses.
   *
   * @param userId globally unique user identifier
   * @param username chosen login handle
   * @param passwordHash hashed login credential
   * @param phone user mobile phone number
   * @param role assigned RBAC role
   * @param realNameVerified boolean flag set after public security API verification
   */
  protected UserAccount(
      String userId,
      String username,
      String passwordHash,
      String phone,
      UserRole role,
      boolean realNameVerified) {
    this.userId = requireNonBlank(userId, "userId");
    this.username = requireNonBlank(username, "username");
    this.passwordHash = requireNonBlank(passwordHash, "passwordHash");
    this.phone = requireNonBlank(phone, "phone");
    this.role = requireNonNull(role, "role");
    this.realNameVerified = realNameVerified;
  }

  /**
   * Checks whether this account holds the expected RBAC role.
   *
   * @param expected required role
   * @return true if this account matches expected role
   */
  public boolean hasRole(UserRole expected) {
    return expected != null && this.role == expected;
  }

  public String getUserId() {
    return userId;
  }

  public String getUsername() {
    return username;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public String getPhone() {
    return phone;
  }

  public UserRole getRole() {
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
    if (!(obj instanceof UserAccount other)) {
      return false;
    }
    return Objects.equals(this.userId, other.userId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.userId);
  }
}
