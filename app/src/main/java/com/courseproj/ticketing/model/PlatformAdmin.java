package com.courseproj.ticketing.model;

/**
 * Platform administrator entity responsible for rule governance, event review, and settlement.
 */
public class PlatformAdmin extends UserAccount {
  private String adminId;

  /**
   * Constructs a platform administrator account.
   *
   * @param userId unique user identifier
   * @param adminId administrator identifier
   * @param username login username
   * @param passwordHash hashed password
   * @param phone contact phone
   */
  public PlatformAdmin(
      String userId,
      String adminId,
      String username,
      String passwordHash,
      String phone) {
    super(userId, username, passwordHash, phone, UserRole.ADMIN, true);
    this.adminId = adminId;
  }

  public String getAdminId() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
