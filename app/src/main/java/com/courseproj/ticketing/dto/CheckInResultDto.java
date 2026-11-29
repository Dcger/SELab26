package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import java.util.Objects;

/**
 * Desensitized QR check-in verification response strictly omitting buyer identity and phone.
 */
public final class CheckInResultDto {
  /** Standard message constant for successful single-use check-in verification. */
  public static final String VALID_MESSAGE = "VALID";

  private final boolean valid;
  private final String ticketId;
  private final String seatNumber;
  private final String message;

  /**
   * Constructs a single-scan verification outcome (REQ-012 / REQ-020).
   * When {@code valid == true}, both {@code ticketId} and {@code seatNumber} are mandatory.
   *
   * @param valid true only on first valid scan of an UNUSED ticket for the authorized event
   * @param ticketId matched ticket ID (mandatory when valid is true)
   * @param seatNumber allocated seat label (mandatory when valid is true)
   * @param message desensitized turnstile status reason
   */
  public CheckInResultDto(boolean valid, String ticketId, String seatNumber, String message) {
    this.valid = valid;
    if (valid) {
      this.ticketId = requireNonBlank(ticketId, "ticketId");
      this.seatNumber = requireNonBlank(seatNumber, "seatNumber");
    } else {
      String cleanTicket = optionalTrimmed(ticketId);
      String cleanSeat = optionalTrimmed(seatNumber);
      this.ticketId = cleanTicket.isEmpty() ? null : cleanTicket;
      this.seatNumber = cleanSeat.isEmpty() ? null : cleanSeat;
    }
    this.message = requireNonBlank(message, "message");
  }

  /**
   * Factory helper creating a VALID check-in response requiring non-blank ticketId and seatNumber.
   *
   * @param ticketId verified ticket ID
   * @param seatNumber allocated seat label
   * @return valid CheckInResultDto
   */
  public static CheckInResultDto valid(String ticketId, String seatNumber) {
    return new CheckInResultDto(true, ticketId, seatNumber, VALID_MESSAGE);
  }

  /**
   * Factory helper creating an INVALID check-in response without exposing PII.
   *
   * @param reason desensitized rejection reason
   * @return invalid CheckInResultDto
   */
  public static CheckInResultDto invalid(String reason) {
    return new CheckInResultDto(false, null, null, reason);
  }

  public boolean isValid() {
    return valid;
  }

  public String getTicketId() {
    return ticketId;
  }

  public String getSeatNumber() {
    return seatNumber;
  }

  public String getMessage() {
    return message;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof CheckInResultDto other)) {
      return false;
    }
    return this.valid == other.valid
        && Objects.equals(this.ticketId, other.ticketId)
        && Objects.equals(this.seatNumber, other.seatNumber)
        && Objects.equals(this.message, other.message);
  }

  @Override
  public int hashCode() {
    return Objects.hash(valid, ticketId, seatNumber, message);
  }
}
