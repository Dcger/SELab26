package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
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
   * @param paidAmount amount paid into platform escrow
   * @param purchaseTime purchase or registration timestamp
   * @param status initial lifecycle status (WAITLISTING or UNUSED)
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
    if (paidAmount == null || !paidAmount.isPositive()) {
      throw new ValidationException("paidAmount must be strictly positive");
    }
    if (purchaseTime == null || status == null) {
      throw new ValidationException("purchaseTime and status must not be null");
    }
    this.paidAmount = paidAmount;
    this.purchaseTime = purchaseTime;
    this.status = status;
  }

  /**
   * Assigns seat number and unique single-use verification QR code payload upon issuance.
   *
   * @param allocatedSeatNumber allocated venue seat label
   * @param uniqueQrCode globally unique verification QR token
   */
  public void assignSeatAndQrCode(String allocatedSeatNumber, String uniqueQrCode) {
    this.seatNumber = requireNonBlank(allocatedSeatNumber, "seatNumber");
    this.qrCode = requireNonBlank(uniqueQrCode, "qrCode");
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
   * Transitions ticket to target status after verifying state machine legality.
   *
   * @param target desired next status
   * @throws InvalidStateTransitionException if {@code !canTransitTo(target)}
   */
  public void transitState(TicketStatus target) {
    if (!canTransitTo(target)) {
      throw new InvalidStateTransitionException(
          "Illegal ticket state transition from " + this.status + " to " + target);
    }
    this.status = target;
  }

  /**
   * Checks whether this ticket confers post-event comment eligibility (valid non-refunded ticket).
   *
   * @return true if status is UNUSED, CHECKED_IN, or EXPIRED
   */
  public boolean isValidPurchaseForComment() {
    return this.status == TicketStatus.UNUSED
        || this.status == TicketStatus.CHECKED_IN
        || this.status == TicketStatus.EXPIRED;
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
