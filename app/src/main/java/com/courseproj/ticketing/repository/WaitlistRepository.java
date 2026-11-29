package com.courseproj.ticketing.repository;

import com.courseproj.ticketing.model.WaitlistEntry;
import java.util.List;
import java.util.Optional;

/**
 * Repository contract for FIFO prepaid waitlist queues (REQ-007).
 */
public interface WaitlistRepository {
  /**
   * Saves a newly enqueued or status-updated waitlist entry.
   *
   * @param entry waitlist queue record
   */
  void save(WaitlistEntry entry);

  /**
   * Finds a waitlist entry by orderId to ensure idempotent enqueueing.
   *
   * @param orderId associated paid waitlist order identifier
   * @return optional existing waitlist entry
   */
  Optional<WaitlistEntry> findByOrderId(String orderId);

  /**
   * Checks whether a participant already holds an active WAITING entry for the given event.
   *
   * @param userId participant identifier
   * @param eventId event identifier
   * @return optional active waitlist entry
   */
  Optional<WaitlistEntry> findActiveByUserAndEvent(String userId, String eventId);

  /**
   * Lists all active WAITING entries for an event ordered strictly by ascending queueNumber.
   *
   * @param eventId event identifier
   * @return FIFO-ordered active waitlist entries
   */
  List<WaitlistEntry> findActiveQueueByEventOrdered(String eventId);

  /**
   * Computes the next monotonic queue sequence number for an event.
   *
   * @param eventId event identifier
   * @return next 1-based FIFO queue number
   */
  int nextQueueNumber(String eventId);
}
