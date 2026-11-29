package com.courseproj.ticketing.repository;

import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.PlatformRule;
import java.util.Optional;

/**
 * Repository contract for global platform rules and per-event financial settlement statements.
 */
public interface SettlementRepository {
  /**
   * Saves the active global platform governance rule configuration.
   *
   * @param rule validated platform rule
   */
  void saveCurrentRule(PlatformRule rule);

  /**
   * Retrieves the currently active global platform rule configuration.
   *
   * @return active platform rule
   */
  PlatformRule getCurrentRule();

  /**
   * Persists a completed per-event settlement statement.
   *
   * @param settlement event settlement entity
   */
  void saveSettlement(EventSettlement settlement);

  /**
   * Finds an existing settlement statement for the given event.
   *
   * @param eventId event identifier
   * @return optional settlement statement
   */
  Optional<EventSettlement> findSettlementByEventId(String eventId);
}
