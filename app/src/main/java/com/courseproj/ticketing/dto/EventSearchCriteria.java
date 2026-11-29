package com.courseproj.ticketing.dto;

import com.courseproj.ticketing.model.RemainingStatus;
import java.time.LocalDateTime;

/**
 * Multi-condition search and filter criteria for participant event browsing (REQ-004).
 */
public class EventSearchCriteria {
  private final String keyword;
  private final LocalDateTime startTimeFrom;
  private final LocalDateTime startTimeTo;
  private final RemainingStatus remainingStatusFilter;
  private final boolean includeUpcomingSales;

  /**
   * Constructs event search criteria.
   *
   * @param keyword optional title/description substring keyword
   * @param startTimeFrom optional earliest event time filter
   * @param startTimeTo optional latest event time filter
   * @param remainingStatusFilter optional availability tier filter
   * @param includeUpcomingSales whether to include published events whose saleStartTime is future
   */
  public EventSearchCriteria(
      String keyword,
      LocalDateTime startTimeFrom,
      LocalDateTime startTimeTo,
      RemainingStatus remainingStatusFilter,
      boolean includeUpcomingSales) {
    this.keyword = keyword;
    this.startTimeFrom = startTimeFrom;
    this.startTimeTo = startTimeTo;
    this.remainingStatusFilter = remainingStatusFilter;
    this.includeUpcomingSales = includeUpcomingSales;
  }

  public String getKeyword() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getStartTimeFrom() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getStartTimeTo() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public RemainingStatus getRemainingStatusFilter() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public boolean isIncludeUpcomingSales() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
