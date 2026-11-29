package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

/**
 * Desensitized QR check-in verification response strictly omitting buyer identity and phone.
 */
public record CheckInResultDto(
    boolean valid,
    String ticketId,
    String seatNumber,
    String message) {
  public static final String VALID_MESSAGE = "VALID";

  public CheckInResultDto {
    if (valid) {
      ticketId = requireNonBlank(ticketId, "ticketId");
      seatNumber = requireNonBlank(seatNumber, "seatNumber");
    } else {
      String cleanTicket = optionalTrimmed(ticketId);
      String cleanSeat = optionalTrimmed(seatNumber);
      ticketId = cleanTicket.isEmpty() ? null : cleanTicket;
      seatNumber = cleanSeat.isEmpty() ? null : cleanSeat;
    }
    message = requireNonBlank(message, "message");
  }

  public static CheckInResultDto valid(String ticketId, String seatNumber) {
    return new CheckInResultDto(true, ticketId, seatNumber, VALID_MESSAGE);
  }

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
