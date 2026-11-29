package com.courseproj.ticketing.gateway;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireHttpsEndpoint;

import com.courseproj.ticketing.exception.AuthenticationException;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Privacy-preserving standalone simulation of external real-name verification APIs (Public
 * Security & Organizer endpoints, REQ-002 / REQ-020).
 *
 * <p>Validates HTTPS endpoint integrity, simulates success, mismatch rejection, and network
 * timeout/outage, and retains zero real-name or national ID card payloads in memory or storage.
 */
public class MockThirdPartyAuthGateway implements ThirdPartyAuthGateway {
  /** Token value simulating an upstream API timeout or network failure. */
  public static final String TIMEOUT_TOKEN_MARKER = "TIMEOUT";

  /** Token prefix simulating an external identity mismatch rejection. */
  public static final String INVALID_TOKEN_PREFIX = "INVALID";

  /** Secondary token prefix simulating failed identity verification. */
  public static final String FAILED_TOKEN_PREFIX = "FAIL";

  private final Set<String> unreachableEndpoints = ConcurrentHashMap.newKeySet();

  /**
   * Marks an HTTPS verification endpoint as temporarily unreachable for outage testing.
   *
   * @param apiEndpoint target HTTPS endpoint URI
   */
  public void markEndpointUnreachable(String apiEndpoint) {
    unreachableEndpoints.add(requireHttpsEndpoint(apiEndpoint, "apiEndpoint"));
  }

  /**
   * Restores normal reachability for a previously marked HTTPS verification endpoint.
   *
   * @param apiEndpoint target HTTPS endpoint URI
   */
  public void restoreEndpoint(String apiEndpoint) {
    unreachableEndpoints.remove(requireHttpsEndpoint(apiEndpoint, "apiEndpoint"));
  }

  @Override
  public boolean verifyIdentity(String apiEndpoint, String authToken) {
    String cleanEndpoint = requireHttpsEndpoint(apiEndpoint, "apiEndpoint");
    if (unreachableEndpoints.contains(cleanEndpoint)) {
      throw new AuthenticationException(
          "External real-name authentication endpoint is unreachable: " + cleanEndpoint);
    }
    String cleanToken = optionalTrimmed(authToken);
    if (cleanToken.isEmpty()) {
      return false;
    }
    String upperToken = cleanToken.toUpperCase(Locale.ROOT);
    if (TIMEOUT_TOKEN_MARKER.equals(upperToken)) {
      throw new AuthenticationException(
          "External real-name authentication timed out against " + cleanEndpoint);
    }
    return !upperToken.startsWith(INVALID_TOKEN_PREFIX)
        && !upperToken.startsWith(FAILED_TOKEN_PREFIX);
  }
}
