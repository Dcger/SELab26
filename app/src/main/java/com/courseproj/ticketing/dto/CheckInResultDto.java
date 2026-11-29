package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

/**
 * Desensitized QR check-in verification response strictly omitting buyer identity and phone.
 */
public class CheckInResultDto {
  private final boolean valid;
  private final String ticketId;
  private final String seatNumber;
  private final String message;

  /**
   * Constructs a single-scan verification outcome (REQ-012 / REQ-020).
   *
   * @param valid true only on first valid scan of an UNUSED ticket for the authorized event
   * @param ticketId matched ticket ID if recognized, or null
   * @param seatNumber allocated seat label if valid, or null
   * @param message desensitized turnstile status reason
   */
  public CheckInResultDto(boolean valid, String ticketId, String seatNumber, String message) {
    this.valid = valid;
    this.ticketId = ticketId == null || ticketId.trim().isEmpty() ? null : ticketId.trim();
    this.seatNumber = seatNumber == null || seatNumber.trim().isEmpty() ? null : seatNumber.trim();
    this.message = requireNonBlank(message, "message");
  }

  /**
   * Factory helper creating a VALID check-in response.
   *
   * @param ticketId verified ticket ID
   * @param seatNumber allocated seat label
   * @return valid CheckInResultDto
   */
  public static CheckInResultDto valid(String ticketId, String seatNumber) {
    return new CheckInResultDto(true, ticketId, seatNumber, "VALID");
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
}
