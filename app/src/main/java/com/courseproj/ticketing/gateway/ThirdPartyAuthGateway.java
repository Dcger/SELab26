package com.courseproj.ticketing.gateway;

import com.courseproj.ticketing.exception.AuthenticationException;

/**
 * External real-name authentication gateway contract (Public Security / Organizer API, REQ-002).
 * Implementations must transmit credentials securely and return only a boolean verification flag
 * without persisting real names or national ID numbers locally (REQ-020).
 */
public interface ThirdPartyAuthGateway {
  /**
   * Verifies a user's real-name authorization token against the designated external API endpoint.
   *
   * @param apiEndpoint target public security or organizer-configured verification endpoint
   * @param authToken ephemeral user real-name verification token/payload
   * @return true if external identity verification succeeds, false if mismatched
   * @throws AuthenticationException if external API times out or is unreachable
   */
  boolean verifyIdentity(String apiEndpoint, String authToken);
}
