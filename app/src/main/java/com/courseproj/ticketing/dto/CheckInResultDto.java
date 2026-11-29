package com.courseproj.ticketing.dto;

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
    this.ticketId = ticketId;
    this.seatNumber = seatNumber;
    this.message = message;
  }

  public boolean isValid() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getTicketId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getSeatNumber() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getMessage() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
