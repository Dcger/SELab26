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
 * Electronic ticket (registration record) enforcing globally unique ID, credential integrity, and
 * strict 6-state lifecycle transitions (REQ-006 / REQ-017).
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
  private Money refundedAmount;
  private TicketStatus status;

  private Ticket(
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

  private Ticket(PersistedState state) {
    this(
        state.ticketId,
        state.orderId,
        state.eventId,
        state.userId,
        state.paidAmount,
        state.purchaseTime,
        state.status);
    String cleanSeat = optionalTrimmed(state.seatNumber);
    String cleanQr = optionalTrimmed(state.qrCode);
    if (cleanSeat.isEmpty() != cleanQr.isEmpty()) {
      throw new ValidationException("seatNumber and qrCode must either both be present or empty");
    }
    if (requiresIssuedCredentials(this.status) && cleanSeat.isEmpty()) {
      throw new ValidationException(
          "Ticket in status " + this.status + " must carry non-blank seatNumber and qrCode");
    }
    if (forbidsIssuedCredentials(this.status) && !cleanSeat.isEmpty()) {
      throw new ValidationException(
          "Ticket in status " + this.status + " must not carry seatNumber or qrCode");
    }
    this.seatNumber = cleanSeat.isEmpty() ? null : cleanSeat;
    this.qrCode = cleanQr.isEmpty() ? null : cleanQr;
    this.refundedAmount = resolvePersistedRefund(this.status, state.refundedAmount);
  }

  private Money resolvePersistedRefund(TicketStatus targetStatus, Money candidate) {
    if (isRefundTerminal(targetStatus)) {
      Money effective = candidate == null ? this.paidAmount : candidate;
      if (effective.isNegative() || effective.compareTo(this.paidAmount) > 0) {
        throw new ValidationException("Persisted ticket refundedAmount must be in [0, paidAmount]");
      }
      if (this.seatNumber == null && !effective.equals(this.paidAmount)) {
        throw new ValidationException(
            "Waitlist/unissued refunded ticket must carry full paidAmount as refundedAmount");
      }
      return effective;
    }
    if (candidate != null && !candidate.isZero()) {
      throw new ValidationException(
          "Ticket in status " + targetStatus + " must not carry a positive refundedAmount");
    }
    return null;
  }

  private static boolean isRefundTerminal(TicketStatus targetStatus) {
    return targetStatus == TicketStatus.REFUNDED || targetStatus == TicketStatus.WAITLIST_REFUNDED;
  }

  /**
   * Creates a new prepaid {@link TicketStatus#WAITLISTING} registration record without seat or QR
   * credentials yet (REQ-007).
   *
   * @param ticketId globally unique ticket identifier
   * @param orderId originating paid waitlist order identifier
   * @param eventId target sold-out event identifier
   * @param userId participant identifier
   * @param paidAmount prepaid escrow amount (> 0.00)
   * @param purchaseTime registration timestamp
   * @return WAITLISTING Ticket
   */
  public static Ticket createWaitlisting(
      String ticketId,
      String orderId,
      String eventId,
      String userId,
      Money paidAmount,
      LocalDateTime purchaseTime) {
    return new Ticket(
        ticketId, orderId, eventId, userId, paidAmount, purchaseTime, TicketStatus.WAITLISTING);
  }

  /**
   * Creates a newly issued {@link TicketStatus#UNUSED} ticket bound to a confirmed PAID order with
   * allocated seat number and unique verification QR code (REQ-005).
   *
   * @param ticketId globally unique ticket identifier
   * @param paidOrder confirmed PAID order
   * @param seatNumber allocated venue seat label
   * @param qrCode globally unique single-use QR token
   * @param purchaseTime issuance timestamp
   * @return issued UNUSED Ticket
   */
  public static Ticket issueForPaidOrder(
      String ticketId,
      Order paidOrder,
      String seatNumber,
      String qrCode,
      LocalDateTime purchaseTime) {
    requireNonNull(paidOrder, "paidOrder");
    if (paidOrder.getStatus() != OrderStatus.PAID) {
      throw new InvalidStateTransitionException(
          "Cannot issue UNUSED ticket for order in status " + paidOrder.getStatus());
    }
    String cleanSeat = requireNonBlank(seatNumber, "seatNumber");
    String cleanQr = requireNonBlank(qrCode, "qrCode");
    Ticket ticket =
        new Ticket(
            ticketId,
            paidOrder.getOrderId(),
            paidOrder.getEventId(),
            paidOrder.getUserId(),
            paidOrder.getAmount(),
            purchaseTime,
            TicketStatus.UNUSED);
    ticket.seatNumber = cleanSeat;
    ticket.qrCode = cleanQr;
    return ticket;
  }

  /**
   * Atomically rehydrates a persisted {@link Ticket} record while enforcing status-specific
   * seatNumber and qrCode invariants.
   *
   * @param state persisted ticket fields
   * @return validated rehydrated Ticket
   */
  public static Ticket rehydrate(PersistedState state) {
    return new Ticket(requireNonNull(state, "persistedState"));
  }

  /**
   * Exports this ticket into a {@link PersistedState} carrier for persistence.
   *
   * @return validated PersistedState
   */
  public PersistedState toPersistedState() {
    return PersistedState.builder()
        .ticketId(this.ticketId)
        .orderId(this.orderId)
        .eventId(this.eventId)
        .userId(this.userId)
        .seatNumber(this.seatNumber)
        .qrCode(this.qrCode)
        .purchaseTime(this.purchaseTime)
        .paidAmount(this.paidAmount)
        .refundedAmount(isRefundTerminal(this.status) ? this.refundedAmount : null)
        .status(this.status)
        .build();
  }

  private static boolean requiresIssuedCredentials(TicketStatus candidateStatus) {
    return candidateStatus == TicketStatus.UNUSED
        || candidateStatus == TicketStatus.CHECKED_IN
        || candidateStatus == TicketStatus.EXPIRED;
  }

  private static boolean forbidsIssuedCredentials(TicketStatus candidateStatus) {
    return candidateStatus == TicketStatus.WAITLISTING
        || candidateStatus == TicketStatus.WAITLIST_REFUNDED;
  }

  /**
   * Atomically fulfills a {@link TicketStatus#WAITLISTING} ticket by assigning its seat number and
   * unique QR code and transitioning it to {@link TicketStatus#UNUSED} (REQ-007). Leaves ticket
   * completely unchanged if any parameter is invalid.
   *
   * @param allocatedSeatNumber allocated venue seat label
   * @param uniqueQrCode globally unique verification QR token
   */
  public void fulfillFromWaitlist(String allocatedSeatNumber, String uniqueQrCode) {
    assignSeatAndQrCode(allocatedSeatNumber, uniqueQrCode);
  }

  /**
   * Atomically assigns seat number and unique single-use verification QR code to a
   * {@link TicketStatus#WAITLISTING} ticket and transitions it to {@link TicketStatus#UNUSED},
   * ensuring the resulting ticket is immediately persistable and rehydratable.
   *
   * @param allocatedSeatNumber allocated venue seat label
   * @param uniqueQrCode globally unique verification QR token
   */
  public void assignSeatAndQrCode(String allocatedSeatNumber, String uniqueQrCode) {
    if (this.status != TicketStatus.WAITLISTING) {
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
    this.status = TicketStatus.UNUSED;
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
   * EXPIRED, and forbidding credentials on WAITLIST_REFUNDED).
   *
   * @param target desired next status
   * @throws InvalidStateTransitionException if {@code !canTransitTo(target)}
   * @throws RuleViolationException if credential invariants for target are violated
   */
  public void transitState(TicketStatus target) {
    if (!canTransitTo(target)) {
      throw new InvalidStateTransitionException(
          "Illegal ticket state transition from " + this.status + " to " + target);
    }
    if (target == TicketStatus.UNUSED) {
      throw new RuleViolationException(
          "Use assignSeatAndQrCode or fulfillFromWaitlist to enter UNUSED with credentials");
    }
    if (requiresIssuedCredentials(target) && (this.seatNumber == null || this.qrCode == null)) {
      throw new RuleViolationException(
          "Ticket " + this.ticketId + " requires assigned seatNumber and qrCode before " + target);
    }
    if (forbidsIssuedCredentials(target) && (this.seatNumber != null || this.qrCode != null)) {
      throw new RuleViolationException(
          "Ticket " + this.ticketId + " with assigned seat/QR cannot transition to " + target);
    }
    if (isRefundTerminal(target)) {
      this.refundedAmount = this.paidAmount;
    }
    this.status = target;
  }

  /**
   * Transitions an {@link TicketStatus#UNUSED} ticket to {@link TicketStatus#REFUNDED} while
   * recording the exact net amount returned to the buyer (after any voluntary handling fee).
   *
   * @param actualRefundedAmount net refunded amount within {@code [0, paidAmount]}
   */
  public void recordRefund(Money actualRefundedAmount) {
    if (this.status != TicketStatus.UNUSED) {
      throw new InvalidStateTransitionException(
          "Only UNUSED tickets can record voluntary refund; current: " + this.status);
    }
    Money checked = requireNonNull(actualRefundedAmount, "actualRefundedAmount");
    if (checked.isNegative() || checked.compareTo(this.paidAmount) > 0) {
      throw new ValidationException(
          "actualRefundedAmount must be within [0, " + this.paidAmount + "]");
    }
    this.refundedAmount = checked;
    this.status = TicketStatus.REFUNDED;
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

  public Money getRefundedAmount() {
    return refundedAmount;
  }

  public Money getRefundFee() {
    return refundedAmount == null ? Money.ZERO : paidAmount.subtract(refundedAmount);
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

  /** Persistence hydration carrier for {@link Ticket}. */
  public static final class PersistedState {
    private final String ticketId;
    private final String orderId;
    private final String eventId;
    private final String userId;
    private final String seatNumber;
    private final String qrCode;
    private final LocalDateTime purchaseTime;
    private final Money paidAmount;
    private final Money refundedAmount;
    private final TicketStatus status;

    private PersistedState(Builder builder) {
      this.ticketId = builder.ticketId;
      this.orderId = builder.orderId;
      this.eventId = builder.eventId;
      this.userId = builder.userId;
      this.seatNumber = builder.seatNumber;
      this.qrCode = builder.qrCode;
      this.purchaseTime = builder.purchaseTime;
      this.paidAmount = builder.paidAmount;
      this.refundedAmount = builder.refundedAmount;
      this.status = builder.status;
    }

    public static Builder builder() {
      return new Builder();
    }

    /** Fluent builder for {@link PersistedState}. */
    public static final class Builder {
      private String ticketId;
      private String orderId;
      private String eventId;
      private String userId;
      private String seatNumber;
      private String qrCode;
      private LocalDateTime purchaseTime;
      private Money paidAmount;
      private Money refundedAmount;
      private TicketStatus status;

      private Builder() {}

      public Builder ticketId(String value) {
        this.ticketId = value;
        return this;
      }

      public Builder orderId(String value) {
        this.orderId = value;
        return this;
      }

      public Builder eventId(String value) {
        this.eventId = value;
        return this;
      }

      public Builder userId(String value) {
        this.userId = value;
        return this;
      }

      public Builder seatNumber(String value) {
        this.seatNumber = value;
        return this;
      }

      public Builder qrCode(String value) {
        this.qrCode = value;
        return this;
      }

      public Builder purchaseTime(LocalDateTime value) {
        this.purchaseTime = value;
        return this;
      }

      public Builder paidAmount(Money value) {
        this.paidAmount = value;
        return this;
      }

      public Builder refundedAmount(Money value) {
        this.refundedAmount = value;
        return this;
      }

      public Builder status(TicketStatus value) {
        this.status = value;
        return this;
      }

      public PersistedState build() {
        return new PersistedState(this);
      }
    }
  }
}
