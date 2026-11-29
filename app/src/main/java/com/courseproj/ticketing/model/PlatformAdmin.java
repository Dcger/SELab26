package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

/**
 * Platform administrator entity responsible for rule governance, event review, and settlement.
 */
public class PlatformAdmin extends UserAccount {
  private final String adminId;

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
    this.adminId = requireNonBlank(adminId, "adminId");
  }

  public String getAdminId() {
    return adminId;
  }
}
