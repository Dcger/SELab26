package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import java.time.LocalDateTime;

/**
 * Electronic ticket (registration record) enforcing globally unique ID and strict state machine.
 */
public class Ticket {
  private String ticketId;
  private String orderId;
  private String eventId;
  private String userId;
  private String seatNumber;
  private String qrCode;
  private LocalDateTime purchaseTime;
  private Money paidAmount;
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
    this.ticketId = ticketId;
    this.orderId = orderId;
    this.eventId = eventId;
    this.userId = userId;
    this.paidAmount = paidAmount;
    this.purchaseTime = purchaseTime;
    this.status = status;
  }

  /**
   * Assigns seat number and unique single-use verification QR code payload upon issuance.
   *
   * @param seatNumber allocated venue seat label
   * @param qrCode globally unique verification QR token
   */
  public void assignSeatAndQrCode(String seatNumber, String qrCode) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Evaluates whether transitioning from current status to target status is legal under REQ-006.
   *
   * @param target desired next status
   * @return true if legal, false for any reverse or terminal-outward transition
   */
  public boolean canTransitTo(TicketStatus target) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Transitions ticket to target status after verifying state machine legality.
   *
   * @param target desired next status
   * @throws InvalidStateTransitionException if {@code !canTransitTo(target)}
   */
  public void transitState(TicketStatus target) {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getTicketId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getOrderId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getEventId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getUserId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getSeatNumber() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getQrCode() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getPurchaseTime() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getPaidAmount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public TicketStatus getStatus() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
