package com.courseproj.ticketing.service;

import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.WaitlistEntry;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Sold-out prepaid waitlist FIFO queue, automatic seat fulfillment, and deadline auto-refund
 * service corresponding to UML {@code WaitlistService} (REQ-007 / REQ-011).
 */
public class WaitlistService {
  /**
   * Idempotently enqueues a paid WAITLIST order into the event's FIFO queue and creates a
   * corresponding WAITLISTING ticket record.
   *
   * @param paidWaitlistOrder confirmed paid order in WAITLIST mode
   * @param now enqueue timestamp
   * @return persisted WaitlistEntry with assigned queueNumber
   */
  public WaitlistEntry enqueueWaitlist(Order paidWaitlistOrder, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Automatically fulfills up to {@code availableSeats} FIFO waitlist entries upon ticket refund
   * or venue expansion, converting their tickets to UNUSED with unique seat and QR code without
   * exposing transient stock to external buyers (Corner Case #3).
   *
   * @param eventId target event ID
   * @param availableSeats number of newly released or expanded seats
   * @param now fulfillment timestamp
   * @return list of newly fulfilled UNUSED tickets
   */
  public List<Ticket> triggerAutoFill(String eventId, int availableSeats, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Refunds 100% of prepaid funds to all still-unfilled WAITING entries after check-in closes
   * and transitions their tickets to WAITLIST_REFUNDED (REQ-006 / REQ-007).
   *
   * @param eventId target event ID past check-in deadline
   * @param now settlement timestamp
   * @return count of unfilled waitlist entries refunded
   */
  public int refundUnfilledWaitlist(String eventId, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }
}
