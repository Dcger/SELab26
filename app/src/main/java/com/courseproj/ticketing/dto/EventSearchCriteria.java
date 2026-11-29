package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;

import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.RemainingStatus;
import java.time.LocalDateTime;

/**
 * Multi-condition search and filter criteria for participant event browsing (REQ-004).
 */
public record EventSearchCriteria(
    String keyword,
    LocalDateTime startTimeFrom,
    LocalDateTime startTimeTo,
    RemainingStatus remainingStatusFilter,
    boolean includeUpcomingSales) {

  public EventSearchCriteria {
    if (startTimeFrom != null && startTimeTo != null && startTimeFrom.isAfter(startTimeTo)) {
      throw new ValidationException("startTimeFrom must not be after startTimeTo");
    }
    keyword = optionalTrimmed(keyword);
  }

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
}
