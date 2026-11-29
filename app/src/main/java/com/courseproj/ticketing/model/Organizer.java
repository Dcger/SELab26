package com.courseproj.ticketing.model;

/**
 * Event organizer (ticket seller) domain entity tracking cumulative delay count and settled income.
 */
public class Organizer extends UserAccount {
  private String organizerId;
  private int delayCount;
  private Money totalSettledIncome;

  /**
   * Constructs an organizer account.
   *
   * @param userId unique user identifier
   * @param organizerId unique organizer profile identifier
   * @param username login username
   * @param passwordHash hashed password
   * @param phone contact phone
   * @param realNameVerified whether real-name check passed
   * @param delayCount cumulative count of event postponements (REQ-009)
   * @param totalSettledIncome cumulative net income settled across events (REQ-015)
   */
  public Organizer(
      String userId,
      String organizerId,
      String username,
      String passwordHash,
      String phone,
      boolean realNameVerified,
      int delayCount,
      Money totalSettledIncome) {
    super(userId, username, passwordHash, phone, UserRole.ORGANIZER, realNameVerified);
    this.organizerId = organizerId;
    this.delayCount = delayCount;
    this.totalSettledIncome = totalSettledIncome;
  }

  /**
   * Increments the organizer delay counter by one upon postponing a published event.
   */
  public void recordDelay() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Adds newly settled net event income to cumulative organizer total.
   *
   * @param netIncome settled net amount for an event
   */
  public void addSettledIncome(Money netIncome) {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getOrganizerId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public int getDelayCount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getTotalSettledIncome() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
