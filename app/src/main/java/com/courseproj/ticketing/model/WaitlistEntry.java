package com.courseproj.ticketing.model;

import java.time.LocalDateTime;

/**
 * FIFO queue entry for a prepaid sold-out waitlist registration (REQ-007).
 */
public class WaitlistEntry {
  private String waitlistId;
  private String orderId;
  private String userId;
  private String eventId;
  private int queueNumber;
  private WaitlistStatus status;
  private LocalDateTime createdAt;

  /**
   * Constructs a prepaid waitlist queue entry.
   *
   * @param waitlistId unique waitlist entry identifier
   * @param orderId associated paid order identifier
   * @param userId waiting participant identifier
   * @param eventId target sold-out event identifier
   * @param queueNumber strictly increasing per-event FIFO sequence number
   * @param status queue status
   * @param createdAt enqueue timestamp
   */
  public WaitlistEntry(
      String waitlistId,
      String orderId,
      String userId,
      String eventId,
      int queueNumber,
      WaitlistStatus status,
      LocalDateTime createdAt) {
    this.waitlistId = waitlistId;
    this.orderId = orderId;
    this.userId = userId;
    this.eventId = eventId;
    this.queueNumber = queueNumber;
    this.status = status;
    this.createdAt = createdAt;
  }

  public String getWaitlistId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getOrderId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getUserId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getEventId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public int getQueueNumber() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public WaitlistStatus getStatus() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getCreatedAt() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
