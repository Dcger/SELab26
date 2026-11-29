package com.courseproj.ticketing.model;

/**
 * Platform administrator entity responsible for rule governance, event review, and settlement.
 * Canonically aligns {@code adminId} with {@code userId}.
 */
public class PlatformAdmin extends UserAccount {
  private final String adminId;

  /**
   * Constructs a platform administrator account whose {@code adminId} equals {@code userId}.
   *
   * @param userId canonical account and administrator identifier
   * @param username login username
   * @param passwordHash hashed password
   * @param phone contact phone
   */
  public PlatformAdmin(
      String userId,
      String username,
      String passwordHash,
      String phone) {
    super(userId, username, passwordHash, phone, UserRole.ADMIN, true);
    this.adminId = getUserId();
  }

  public String getAdminId() {
    return adminId;
  }
}
