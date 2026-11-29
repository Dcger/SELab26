package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * On-site ticket inspector / turnstile account scoped to explicitly authorized events (REQ-012).
 */
public class Inspector extends UserAccount {
  private final String inspectorId;
  private final String deviceId;
  private final Set<String> authorizedEventIds;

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
    this.inspectorId = requireNonBlank(inspectorId, "inspectorId");
    this.deviceId = requireNonBlank(deviceId, "deviceId");
    this.authorizedEventIds = new LinkedHashSet<>();
    if (authorizedEventIds != null) {
      for (String eventId : authorizedEventIds) {
        this.authorizedEventIds.add(requireNonBlank(eventId, "authorizedEventId"));
      }
    }
  }

  /**
   * Grants on-site check-in verification permission for the specified event idempotently.
   *
   * @param eventId target event identifier
   */
  public void grantEventAuthorization(String eventId) {
    this.authorizedEventIds.add(requireNonBlank(eventId, "eventId"));
  }

  /**
   * Checks whether this inspector has been granted verification permission for the specified event.
   *
   * @param eventId target event identifier
   * @return true if authorized for the event
   */
  public boolean isAuthorizedFor(String eventId) {
    if (eventId == null || eventId.trim().isEmpty()) {
      return false;
    }
    return this.authorizedEventIds.contains(eventId.trim());
  }

  public String getInspectorId() {
    return inspectorId;
  }

  public String getDeviceId() {
    return deviceId;
  }

  public List<String> getAuthorizedEventIds() {
    return Collections.unmodifiableList(new ArrayList<>(authorizedEventIds));
  }
}
