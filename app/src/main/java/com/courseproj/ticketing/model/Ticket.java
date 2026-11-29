package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Electronic ticket (registration record) enforcing globally unique ID and strict state machine.
 */
public class Ticket {
  private final String ticketId;
  private final String orderId;
  private final String eventId;
  private final String userId;
  private String seatNumber;
  private String qrCode;
  private final LocalDateTime purchaseTime;
  private final Money paidAmount;
  private TicketStatus status;

  /**
   * Constructs a ticket registration record with initial metadata.
   *
   * @param ticketId globally unique ticket identifier (REQ-017)
   * @param orderId originating order identifier
   * @param eventId associated event identifier
   * @param userId ticket holder participant identifier
   * @param paidAmount amount paid into platform escrow (> 0.00)
   * @param purchaseTime purchase or registration timestamp
   * @param status initial lifecycle status
   */
  public Ticket(
      String ticketId,
      String orderId,
      String eventId,
      String userId,
      Money paidAmount,
      LocalDateTime purchaseTime,
      TicketStatus status) {
    this.ticketId = requireNonBlank(ticketId, "ticketId");
    this.orderId = requireNonBlank(orderId, "orderId");
    this.eventId = requireNonBlank(eventId, "eventId");
    this.userId = requireNonBlank(userId, "userId");
    Money candidatePaid = requireNonNull(paidAmount, "paidAmount");
    if (!candidatePaid.isPositive()) {
      throw new ValidationException("paidAmount must be strictly positive");
    }
    this.paidAmount = candidatePaid;
    this.purchaseTime = requireNonNull(purchaseTime, "purchaseTime");
    this.status = requireNonNull(status, "status");
  }

  /**
   * Rehydrates a persisted {@link Ticket} record while enforcing seat/QR presence invariants for
   * issued ticket states.
   *
   * @param ticketId globally unique ticket identifier
   * @param orderId originating order identifier
   * @param eventId associated event identifier
   * @param userId holder participant identifier
   * @param paidAmount paid escrow amount
   * @param purchaseTime purchase timestamp
   * @param status persisted status
   * @param persistedSeatAndQr optional {@code "seat|qr"} pair or use {@link #rehydrateIssued}
   * @return rehydrated Ticket
   */
  public static Ticket rehydrateIssued(
      String ticketId,
      String orderId,
      String eventId,
      String userId,
      Money paidAmount,
      LocalDateTime purchaseTime,
      TicketStatus status) {
    return new Ticket(ticketId, orderId, eventId, userId, paidAmount, purchaseTime, status);
  }

  /**
   * Restores seatNumber and qrCode during database hydration, validating non-blank credentials
   * when status requires an issued ticket.
   *
   * @param persistedSeatNumber persisted seat number (nullable only for WAITLISTING /
   *     WAITLIST_REFUNDED / REFUNDED-from-waitlist)
   * @param persistedQrCode persisted QR code (paired with seatNumber)
   */
  public void restoreIssuanceCredentials(String persistedSeatNumber, String persistedQrCode) {
    if (this.seatNumber != null || this.qrCode != null) {
      throw new RuleViolationException("Ticket issuance credentials are already initialized");
    }
    String cleanSeat = optionalTrimmed(persistedSeatNumber);
    String cleanQr = optionalTrimmed(persistedQrCode);
    if (cleanSeat.isEmpty() != cleanQr.isEmpty()) {
      throw new ValidationException("seatNumber and qrCode must either both be present or empty");
    }
    if (requiresIssuedCredentials(this.status) && cleanSeat.isEmpty()) {
      throw new ValidationException(
          "Ticket in status " + this.status + " must have seatNumber and qrCode");
    }
    if (!cleanSeat.isEmpty()) {
      this.seatNumber = cleanSeat;
      this.qrCode = cleanQr;
    }
  }

  private static boolean requiresIssuedCredentials(TicketStatus candidateStatus) {
    return candidateStatus == TicketStatus.UNUSED
        || candidateStatus == TicketStatus.CHECKED_IN
        || candidateStatus == TicketStatus.EXPIRED;
  }

  /**
   * Atomically assigns seat number and unique single-use verification QR code payload upon
   * issuance. Strictly rejects terminal states, duplicate assignment, and partial updates.
   *
   * @param allocatedSeatNumber allocated venue seat label
   * @param uniqueQrCode globally unique verification QR token
   */
  public void assignSeatAndQrCode(String allocatedSeatNumber, String uniqueQrCode) {
    if (this.status != TicketStatus.WAITLISTING && this.status != TicketStatus.UNUSED) {
      throw new InvalidStateTransitionException(
          "Cannot assign seat and QR code when ticket status is " + this.status);
    }
    if (this.seatNumber != null || this.qrCode != null) {
      throw new RuleViolationException(
          "Seat and QR code are already assigned to ticket " + this.ticketId);
    }
    String cleanSeat = requireNonBlank(allocatedSeatNumber, "seatNumber");
    String cleanQr = requireNonBlank(uniqueQrCode, "qrCode");
    this.seatNumber = cleanSeat;
    this.qrCode = cleanQr;
  }

  /**
   * Evaluates whether transitioning from current status to target status is legal under REQ-006.
   * Allowed transitions:
   * - WAITLISTING -> UNUSED, WAITLIST_REFUNDED, REFUNDED
   * - UNUSED -> CHECKED_IN, REFUNDED, EXPIRED
   * All reverse and post-terminal transitions are strictly forbidden.
   *
   * @param target desired next status
   * @return true if legal, false for any reverse or terminal-outward transition
   */
  public boolean canTransitTo(TicketStatus target) {
    if (target == null || target == this.status) {
      return false;
    }
    return switch (this.status) {
      case WAITLISTING -> target == TicketStatus.UNUSED
          || target == TicketStatus.WAITLIST_REFUNDED
          || target == TicketStatus.REFUNDED;
      case UNUSED -> target == TicketStatus.CHECKED_IN
          || target == TicketStatus.REFUNDED
          || target == TicketStatus.EXPIRED;
      case CHECKED_IN, REFUNDED, WAITLIST_REFUNDED, EXPIRED -> false;
      default -> false;
    };
  }

  /**
   * Transitions ticket to target status after verifying state machine legality and credential
   * readiness (requiring assigned seatNumber and qrCode before entering UNUSED, CHECKED_IN, or
   * EXPIRED).
   *
   * @param target desired next status
   * @throws InvalidStateTransitionException if {@code !canTransitTo(target)}
   * @throws RuleViolationException if target requires issued credentials that are missing
   */
  public void transitState(TicketStatus target) {
    if (!canTransitTo(target)) {
      throw new InvalidStateTransitionException(
          "Illegal ticket state transition from " + this.status + " to " + target);
    }
    if (requiresIssuedCredentials(target) && (this.seatNumber == null || this.qrCode == null)) {
      throw new RuleViolationException(
          "Ticket " + this.ticketId + " requires assigned seatNumber and qrCode before " + target);
    }
    this.status = target;
  }

  /**
   * Checks whether this ticket confers post-event comment eligibility (valid non-refunded ticket).
   *
   * @return true if status is UNUSED, CHECKED_IN, or EXPIRED
   */
  public boolean isValidPurchaseForComment() {
    return requiresIssuedCredentials(this.status);
  }

  public String getTicketId() {
    return ticketId;
  }

  public String getOrderId() {
    return orderId;
  }

  public String getEventId() {
    return eventId;
  }

  public String getUserId() {
    return userId;
  }

  public String getSeatNumber() {
    return seatNumber;
  }

  public String getQrCode() {
    return qrCode;
  }

  public LocalDateTime getPurchaseTime() {
    return purchaseTime;
  }

  public Money getPaidAmount() {
    return paidAmount;
  }

  public TicketStatus getStatus() {
    return status;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof Ticket other)) {
      return false;
    }
    return Objects.equals(this.ticketId, other.ticketId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.ticketId);
  }
}
