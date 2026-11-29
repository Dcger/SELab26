package com.courseproj.ticketing.repository;

import com.courseproj.ticketing.model.Inspector;
import com.courseproj.ticketing.model.Organizer;
import com.courseproj.ticketing.model.UserAccount;
import java.util.Optional;

/**
 * Repository contract for user accounts and organizer/inspector role profiles (REQ-015).
 */
public interface UserRepository {
  /**
   * Persists or updates a user account record (without real name or ID card fields).
   *
   * @param account user account entity
   */
  void save(UserAccount account);

  /**
   * Finds a user account by unique user identifier.
   *
   * @param userId target user identifier
   * @return optional matching account
   */
  Optional<UserAccount> findById(String userId);

  /**
   * Finds a user account by login username.
   *
   * @param username unique login handle
   * @return optional matching account
   */
  Optional<UserAccount> findByUsername(String username);

  /**
   * Finds an organizer profile by organizerId or userId.
   *
   * @param organizerId target organizer identifier
   * @return optional organizer entity
   */
  Optional<Organizer> findOrganizerById(String organizerId);

  /**
   * Finds an inspector profile by inspectorId or userId.
   *
   * @param inspectorId target inspector identifier
   * @return optional inspector entity
   */
  Optional<Inspector> findInspectorById(String inspectorId);
}
