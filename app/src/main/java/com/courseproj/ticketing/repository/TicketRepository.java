package com.courseproj.ticketing.repository;

import com.courseproj.ticketing.model.Ticket;
import java.util.List;
import java.util.Optional;

/**
 * Repository contract for mutually exclusive ticket records (REQ-015 / REQ-017).
 */
public interface TicketRepository {
  /**
   * Persists a newly issued or state-updated ticket record.
   *
   * @param ticket ticket entity with globally unique ticketId
   */
  void save(Ticket ticket);

  /**
   * Finds a ticket by unique ticketId.
   *
   * @param ticketId ticket identifier
   * @return optional matching ticket
   */
  Optional<Ticket> findById(String ticketId);

  /**
   * Finds a ticket by originating orderId (for idempotent payment confirmation).
   *
   * @param orderId order identifier
   * @return optional matching ticket
   */
  Optional<Ticket> findByOrderId(String orderId);

  /**
   * Finds a ticket by its unique verification QR code token (REQ-012).
   *
   * @param qrCode scanned QR code payload
   * @return optional matching ticket
   */
  Optional<Ticket> findByQrCode(String qrCode);

  /**
   * Lists all tickets belonging to a participant across events.
   *
   * @param userId participant identifier
   * @return participant's tickets
   */
  List<Ticket> findByUserId(String userId);

  /**
   * Lists all tickets associated with an event across lifecycle statuses.
   *
   * @param eventId event identifier
   * @return event tickets
   */
  List<Ticket> findByEventId(String eventId);
}
