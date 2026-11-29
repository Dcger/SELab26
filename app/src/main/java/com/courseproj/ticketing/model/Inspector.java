package com.courseproj.ticketing.model;

import java.util.List;

/**
 * On-site ticket inspector / turnstile account scoped to explicitly authorized events (REQ-012).
 */
public class Inspector extends UserAccount {
  private String inspectorId;
  private String deviceId;
  private List<String> authorizedEventIds;

  /**
   * Constructs an inspector account.
   *
   * @param userId unique user identifier
   * @param inspectorId inspector credential identifier
   * @param username login username
   * @param passwordHash hashed password
   * @param phone contact phone
   * @param deviceId handheld scanner or automated gate identifier
   * @param authorizedEventIds list of event IDs this inspector is permitted to verify
   */
  public Inspector(
      String userId,
      String inspectorId,
      String username,
      String passwordHash,
      String phone,
      String deviceId,
      List<String> authorizedEventIds) {
    super(userId, username, passwordHash, phone, UserRole.INSPECTOR, true);
    this.inspectorId = inspectorId;
    this.deviceId = deviceId;
    this.authorizedEventIds = authorizedEventIds;
  }

  /**
   * Checks whether this inspector has been granted verification permission for the specified event.
   *
   * @param eventId target event identifier
   * @return true if authorized for the event
   */
  public boolean isAuthorizedFor(String eventId) {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getInspectorId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getDeviceId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public List<String> getAuthorizedEventIds() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
