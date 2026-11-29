package com.courseproj.ticketing.service;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.stripUnicodeWhitespace;

import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.ThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Inspector;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Organizer;
import com.courseproj.ticketing.model.Participant;
import com.courseproj.ticketing.model.PlatformAdmin;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.Collections;
import java.util.UUID;

/**
 * Authentication, public-security real-name registration, and RBAC authorization service
 * corresponding to UML {@code AuthService} (REQ-001 / REQ-002 / REQ-020).
 */
public class AuthService {
  private static final String HASH_SCHEME_PREFIX = "v1$";
  private static final String HASH_ALGORITHM = "SHA-256";

  private final TicketDatabase database;
  private final ThirdPartyAuthGateway authGateway;
  private final Clock clock;
  private final SecureRandom secureRandom = new SecureRandom();

  /**
   * Constructs an {@link AuthService} using the system default clock.
   *
   * @param database transactional persistence facade
   * @param authGateway external real-name verification gateway
   */
  public AuthService(TicketDatabase database, ThirdPartyAuthGateway authGateway) {
    this(database, authGateway, Clock.systemDefaultZone());
  }

  /**
   * Constructs an {@link AuthService} with an explicit reference clock.
   *
   * @param database transactional persistence facade
   * @param authGateway external real-name verification gateway
   * @param clock reference clock for registration and audit timestamps
   */
  public AuthService(TicketDatabase database, ThirdPartyAuthGateway authGateway, Clock clock) {
    this.database = requireNonNull(database, "database");
    this.authGateway = requireNonNull(authGateway, "authGateway");
    this.clock = requireNonNull(clock, "clock");
  }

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
    String cleanUsername = requireNonBlank(username, "username");
    String cleanPhone = requireNonBlank(phone, "phone");
    validateNonBlankPassword(rawPassword);
    UserRole checkedRole = requireNonNull(role, "role");

    if (database.userRepository().findByUsername(cleanUsername).isPresent()) {
      throw new ValidationException("Username already exists: " + cleanUsername);
    }

    boolean identityVerified =
        authGateway.verifyIdentity(
            DomainConstants.PUBLIC_SECURITY_AUTH_ENDPOINT, realNameAuthToken);
    if (!identityVerified) {
      throw new AuthenticationException(
          "Public security real-name verification rejected registration");
    }

    String saltedHash = hashPassword(rawPassword);
    LocalDateTime registeredAt = LocalDateTime.now(clock);
    return database
        .transactionManager()
        .executeInTransaction(
            () -> {
              if (database.userRepository().findByUsername(cleanUsername).isPresent()) {
                throw new ValidationException("Username already exists: " + cleanUsername);
              }
              String userId = DomainConstants.USER_ID_PREFIX + UUID.randomUUID();
              UserAccount account =
                  instantiateAccountByRole(
                      userId, cleanUsername, saltedHash, cleanPhone, checkedRole, registeredAt);
              database.userRepository().save(account);
              database
                  .auditLogRepository()
                  .append(
                      new AuditLog(
                          DomainConstants.AUDIT_LOG_ID_PREFIX + UUID.randomUUID(),
                          userId,
                          checkedRole,
                          AuditAction.USER_REGISTER,
                          userId,
                          registeredAt,
                          "Registered verified account with role " + checkedRole));
              return account;
            });
  }

  /**
   * Authenticates an existing user account by username and raw password.
   *
   * @param username login handle
   * @param rawPassword login password
   * @return authenticated UserAccount
   * @throws AuthenticationException if username does not exist, password does not match, or the
   *     account has not passed real-name verification
   */
  public UserAccount login(String username, String rawPassword) {
    String cleanUsername = optionalTrimmed(username);
    if (cleanUsername.isEmpty()
        || rawPassword == null
        || stripUnicodeWhitespace(rawPassword).isEmpty()) {
      throw new AuthenticationException("Invalid username or password");
    }
    UserAccount account =
        database
            .userRepository()
            .findByUsername(cleanUsername)
            .orElseThrow(() -> new AuthenticationException("Invalid username or password"));
    if (!verifyPassword(rawPassword, account.getPasswordHash())) {
      throw new AuthenticationException("Invalid username or password");
    }
    requireRealNameVerified(account);
    return account;
  }

  /**
   * Verifies that the acting user is non-null and holds the required RBAC role (REQ-001).
   *
   * @param actor acting user account
   * @param required expected UserRole
   * @throws AuthenticationException if actor is null or has not passed real-name verification
   * @throws PermissionDeniedException if actor's role differs from required
   */
  public void assertRole(UserAccount actor, UserRole required) {
    if (actor == null) {
      throw new AuthenticationException("Authentication required: actor is null");
    }
    requireRealNameVerified(actor);
    UserRole checkedRequired = requireNonNull(required, "required");
    if (!actor.hasRole(checkedRequired)) {
      throw new PermissionDeniedException(
          "User " + actor.getUserId() + " lacks required role " + checkedRequired);
    }
  }

  /**
   * Resolves an authenticated user account by ID, throwing {@link AuthenticationException} if
   * missing/blank/unknown or not real-name verified (REQ-002).
   *
   * @param userId acting user account ID
   * @return persisted UserAccount
   */
  public UserAccount requireAuthenticatedUser(String userId) {
    String cleanId = optionalTrimmed(userId);
    if (cleanId.isEmpty()) {
      throw new AuthenticationException("Authentication required: userId is missing");
    }
    UserAccount account =
        database
            .userRepository()
            .findById(cleanId)
            .orElseThrow(
                () -> new AuthenticationException("Authenticated user not found: " + cleanId));
    requireRealNameVerified(account);
    return account;
  }

  /**
   * Resolves an authenticated user by ID and enforces the required RBAC role.
   *
   * @param userId acting user account ID
   * @param required expected UserRole
   * @return persisted UserAccount matching required role
   */
  public UserAccount requireAuthenticatedRole(String userId, UserRole required) {
    UserAccount actor = requireAuthenticatedUser(userId);
    assertRole(actor, required);
    return actor;
  }

  /**
   * Hashes a raw non-blank password with a fresh cryptographic salt using SHA-256.
   *
   * @param rawPassword raw password string
   * @return salted hash formatted as {@code v1$<base64UrlSalt>$<base64UrlDigest>}
   */
  public String hashPassword(String rawPassword) {
    validateNonBlankPassword(rawPassword);
    byte[] salt = new byte[DomainConstants.PASSWORD_SALT_BYTES];
    secureRandom.nextBytes(salt);
    byte[] digest = computeSaltedDigest(salt, rawPassword);
    Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
    return HASH_SCHEME_PREFIX
        + encoder.encodeToString(salt)
        + "$"
        + encoder.encodeToString(digest);
  }

  private static boolean verifyPassword(String rawPassword, String storedHash) {
    if (storedHash == null || !storedHash.startsWith(HASH_SCHEME_PREFIX)) {
      return false;
    }
    String payload = storedHash.substring(HASH_SCHEME_PREFIX.length());
    String[] parts = payload.split("\\$", -1);
    if (parts.length != 2 || parts[0].isEmpty() || parts[1].isEmpty()) {
      return false;
    }
    try {
      Base64.Decoder decoder = Base64.getUrlDecoder();
      byte[] salt = decoder.decode(parts[0]);
      byte[] expectedDigest = decoder.decode(parts[1]);
      byte[] candidateDigest = computeSaltedDigest(salt, rawPassword);
      return MessageDigest.isEqual(expectedDigest, candidateDigest);
    } catch (IllegalArgumentException ex) {
      return false;
    }
  }

  private static byte[] computeSaltedDigest(byte[] salt, String rawPassword) {
    try {
      MessageDigest md = MessageDigest.getInstance(HASH_ALGORITHM);
      md.update(salt);
      return md.digest(rawPassword.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("Mandatory JDK SHA-256 algorithm unavailable", ex);
    }
  }

  private static void requireRealNameVerified(UserAccount account) {
    if (!account.isRealNameVerified()) {
      throw new AuthenticationException(
          "Account has not passed public security real-name verification: "
              + account.getUserId());
    }
  }

  private static void validateNonBlankPassword(String rawPassword) {
    if (rawPassword == null || stripUnicodeWhitespace(rawPassword).isEmpty()) {
      throw new ValidationException("rawPassword must not be null or blank");
    }
  }

  private static UserAccount instantiateAccountByRole(
      String userId,
      String username,
      String passwordHash,
      String phone,
      UserRole role,
      LocalDateTime registeredAt) {
    return switch (role) {
      case PARTICIPANT ->
          new Participant(userId, username, passwordHash, phone, true, registeredAt);
      case ORGANIZER ->
          new Organizer(userId, username, passwordHash, phone, true, 0, Money.ZERO);
      case INSPECTOR ->
          new Inspector(
              userId,
              username,
              passwordHash,
              phone,
              DomainConstants.DEFAULT_INSPECTOR_DEVICE_PREFIX + userId,
              Collections.emptyList());
      case ADMIN -> new PlatformAdmin(userId, username, passwordHash, phone);
    };
  }
}
