package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;

import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.RemainingStatus;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Multi-condition search and filter criteria for participant event browsing (REQ-004).
 */
public final class EventSearchCriteria {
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
    if (startTimeFrom != null && startTimeTo != null && startTimeFrom.isAfter(startTimeTo)) {
      throw new ValidationException("startTimeFrom must not be after startTimeTo");
    }
    this.keyword = optionalTrimmed(keyword);
    this.startTimeFrom = startTimeFrom;
    this.startTimeTo = startTimeTo;
    this.remainingStatusFilter = remainingStatusFilter;
    this.includeUpcomingSales = includeUpcomingSales;
  }

  /**
   * Creates an unfiltered storefront criteria including both active and upcoming sales.
   *
   * @return default storefront search criteria
   */
  public static EventSearchCriteria allPublished() {
    return new EventSearchCriteria("", null, null, null, true);
  }

  public String getKeyword() {
    return keyword;
  }

  public LocalDateTime getStartTimeFrom() {
    return startTimeFrom;
  }

  public LocalDateTime getStartTimeTo() {
    return startTimeTo;
  }

  public RemainingStatus getRemainingStatusFilter() {
    return remainingStatusFilter;
  }

  public boolean isIncludeUpcomingSales() {
    return includeUpcomingSales;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof EventSearchCriteria other)) {
      return false;
    }
    return this.includeUpcomingSales == other.includeUpcomingSales
        && Objects.equals(this.keyword, other.keyword)
        && Objects.equals(this.startTimeFrom, other.startTimeFrom)
        && Objects.equals(this.startTimeTo, other.startTimeTo)
        && this.remainingStatusFilter == other.remainingStatusFilter;
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        keyword, startTimeFrom, startTimeTo, remainingStatusFilter, includeUpcomingSales);
  }
}
