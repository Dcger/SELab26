package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;

/**
 * FIFO queue entry for a prepaid sold-out waitlist registration (REQ-007).
 */
public class WaitlistEntry {
  private final String waitlistId;
  private final String orderId;
  private final String userId;
  private final String eventId;
  private final int queueNumber;
  private WaitlistStatus status;
  private final LocalDateTime createdAt;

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
    this.waitlistId = requireNonBlank(waitlistId, "waitlistId");
    this.orderId = requireNonBlank(orderId, "orderId");
    this.userId = requireNonBlank(userId, "userId");
    this.eventId = requireNonBlank(eventId, "eventId");
    if (queueNumber <= 0) {
      throw new ValidationException("queueNumber must be positive");
    }
    if (status == null || createdAt == null) {
      throw new ValidationException("status and createdAt must not be null");
    }
    this.queueNumber = queueNumber;
    this.status = status;
    this.createdAt = createdAt;
  }

  /**
   * Transitions a WAITING entry to terminal target status (FULFILLED or REFUNDED).
   *
   * @param target target terminal WaitlistStatus
   */
  public void transitTo(WaitlistStatus target) {
    if (target == null
        || this.status != WaitlistStatus.WAITING
        || target == WaitlistStatus.WAITING) {
      throw new InvalidStateTransitionException(
          "Illegal waitlist transition from " + this.status + " to " + target);
    }
    this.status = target;
  }

  public String getWaitlistId() {
    return waitlistId;
  }

  public String getOrderId() {
    return orderId;
  }

  public String getUserId() {
    return userId;
  }

  public String getEventId() {
    return eventId;
  }

  public int getQueueNumber() {
    return queueNumber;
  }

  public WaitlistStatus getStatus() {
    return status;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
