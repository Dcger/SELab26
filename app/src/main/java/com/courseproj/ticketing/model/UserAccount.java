package com.courseproj.ticketing.model;

/**
 * Abstract base user account storing privacy-minimized credentials (username and phone only).
 * Never stores real name or national ID number in accordance with REQ-002 and REQ-020.
 */
public abstract class UserAccount {
  private String userId;
  private String username;
  private String passwordHash;
  private String phone;
  private UserRole role;
  private boolean realNameVerified;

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
    this.userId = userId;
    this.username = username;
    this.passwordHash = passwordHash;
    this.phone = phone;
    this.role = role;
    this.realNameVerified = realNameVerified;
  }

  /**
   * Checks whether this account holds the expected RBAC role.
   *
   * @param expected required role
   * @return true if this account matches expected role
   */
  public boolean hasRole(UserRole expected) {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getUserId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getUsername() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getPasswordHash() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getPhone() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public UserRole getRole() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public boolean isRealNameVerified() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
