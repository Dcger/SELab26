package com.courseproj.ticketing.exception;

/**
 * Thrown when an authenticated user attempts an action outside their assigned role or scope.
 */
public class PermissionDeniedException extends TicketingException {
  /**
   * Creates an RBAC or scope authorization exception.
   *
   * @param message explanation of the forbidden role or resource access
   */
  public PermissionDeniedException(String message) {
    super(message);
  }
}
