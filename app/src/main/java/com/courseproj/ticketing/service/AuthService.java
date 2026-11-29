package com.courseproj.ticketing.service;

import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;

/**
 * Authentication, public-security real-name registration, and RBAC authorization service
 * corresponding to UML {@code AuthService}.
 */
public class AuthService {
  /**
   * Registers a new user account after verifying identity via the public security gateway.
   * Never persists real name or national ID card information locally (REQ-002 / REQ-020).
   *
   * @param username unique login handle
   * @param phone contact mobile phone number
   * @param rawPassword raw login password to hash
   * @param role target account role (PARTICIPANT, ORGANIZER, INSPECTOR, or ADMIN)
   * @param realNameAuthToken ephemeral real-name authorization token for external verification
   * @return newly created and persisted UserAccount subclass
   * @throws ValidationException if username/phone/password is blank or username already exists
   * @throws AuthenticationException if public security real-name verification fails or times out
   */
  public UserAccount register(
      String username,
      String phone,
      String rawPassword,
      UserRole role,
      String realNameAuthToken) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Authenticates an existing user account by username and raw password.
   *
   * @param username login handle
   * @param rawPassword login password
   * @return authenticated UserAccount
   * @throws AuthenticationException if username does not exist or password does not match
   */
  public UserAccount login(String username, String rawPassword) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Verifies that the acting user is non-null and holds the required RBAC role (REQ-001).
   *
   * @param actor acting user account
   * @param required expected UserRole
   * @throws AuthenticationException if actor is null (unauthenticated)
   * @throws PermissionDeniedException if actor's role differs from required
   */
  public void assertRole(UserAccount actor, UserRole required) {
    throw new UnsupportedOperationException("Contract stub");
  }
}
