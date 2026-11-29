package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.requirePositive;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import java.time.LocalDateTime;
import java.util.Objects;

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
   * @param queueNumber strictly increasing per-event FIFO sequence number (> 0)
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
    this.queueNumber = requirePositive(queueNumber, "queueNumber");
    this.status = requireNonNull(status, "status");
    this.createdAt = requireNonNull(createdAt, "createdAt");
  }

  /**
   * Transitions a WAITING entry to terminal target status ({@link WaitlistStatus#FULFILLED},
   * {@link WaitlistStatus#REFUNDED_UNFILLED}, or {@link WaitlistStatus#CANCELED_REFUNDED}).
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

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof WaitlistEntry other)) {
      return false;
    }
    return Objects.equals(this.waitlistId, other.waitlistId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.waitlistId);
  }
}
