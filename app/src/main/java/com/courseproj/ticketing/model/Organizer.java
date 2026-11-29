package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNegative;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

/**
 * Event organizer (ticket seller) domain entity tracking cumulative delay count and settled income.
 */
public class Organizer extends UserAccount {
  private final String organizerId;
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
    this.organizerId = requireNonBlank(organizerId, "organizerId");
    this.delayCount = requireNonNegative(delayCount, "delayCount");
    this.totalSettledIncome = requireNonNull(totalSettledIncome, "totalSettledIncome");
  }

  /**
   * Increments the organizer delay counter by one upon postponing a published event.
   */
  public void recordDelay() {
    this.delayCount = this.delayCount + 1;
  }

  /**
   * Adds newly settled net event income to cumulative organizer total.
   *
   * @param netIncome settled net amount for an event
   */
  public void addSettledIncome(Money netIncome) {
    this.totalSettledIncome = this.totalSettledIncome.add(requireNonNull(netIncome, "netIncome"));
  }

  public String getOrganizerId() {
    return organizerId;
  }

  public int getDelayCount() {
    return delayCount;
  }

  public Money getTotalSettledIncome() {
    return totalSettledIncome;
  }
}
