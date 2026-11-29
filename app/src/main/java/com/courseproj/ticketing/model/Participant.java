package com.courseproj.ticketing.model;

import java.time.LocalDateTime;

/**
 * Event participant (ticket buyer) domain entity corresponding to UML Participant class.
 */
public class Participant extends UserAccount {
  private LocalDateTime registeredAt;

  /**
   * Constructs a participant account.
   *
   * @param userId unique user identifier
   * @param username login username
   * @param passwordHash hashed password
   * @param phone phone number
   * @param realNameVerified whether public security real-name verification passed
   * @param registeredAt registration timestamp
   */
  public Participant(
      String userId,
      String username,
      String passwordHash,
      String phone,
      boolean realNameVerified,
      LocalDateTime registeredAt) {
    super(userId, username, passwordHash, phone, UserRole.PARTICIPANT, realNameVerified);
    this.registeredAt = registeredAt;
  }

  public LocalDateTime getRegisteredAt() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
