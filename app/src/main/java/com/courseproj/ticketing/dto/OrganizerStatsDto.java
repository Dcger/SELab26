package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNegative;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.requirePositive;

import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.RemainingStatus;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * Desensitized event statistics view for organizers containing daily aggregates without PII.
 */
public class OrganizerStatsDto {
  private final String eventId;
  private final int maxCapacity;
  private final int activeParticipantCount;
  private final RemainingStatus remainingStatus;
  private final Map<LocalDate, Integer> salesCountByDate;
  private final Money grossTicketRevenue;
  private final Money estimatedOrSettledNetIncome;
  private final int organizerDelayCount;

  /**
   * Constructs desensitized statistics summary for an organizer's event (REQ-015 / REQ-020).
   *
   * @param eventId event identifier
   * @param maxCapacity configured maximum capacity
   * @param activeParticipantCount total valid registered ticket holders
   * @param remainingStatus current remaining capacity tier
   * @param salesCountByDate aggregated ticket sales grouped by purchase calendar date
   * @param grossTicketRevenue total active ticket revenue in escrow
   * @param estimatedOrSettledNetIncome net organizer income after commission and penalties
   * @param organizerDelayCount organizer postponement count
   */
  public OrganizerStatsDto(
      String eventId,
      int maxCapacity,
      int activeParticipantCount,
      RemainingStatus remainingStatus,
      Map<LocalDate, Integer> salesCountByDate,
      Money grossTicketRevenue,
      Money estimatedOrSettledNetIncome,
      int organizerDelayCount) {
    this.eventId = requireNonBlank(eventId, "eventId");
    this.maxCapacity = requirePositive(maxCapacity, "maxCapacity");
    this.activeParticipantCount =
        requireNonNegative(activeParticipantCount, "activeParticipantCount");
    this.remainingStatus = requireNonNull(remainingStatus, "remainingStatus");
    Map<LocalDate, Integer> sortedCopy = new TreeMap<>();
    if (salesCountByDate != null) {
      sortedCopy.putAll(salesCountByDate);
    }
    this.salesCountByDate = Collections.unmodifiableMap(sortedCopy);
    this.grossTicketRevenue = requireNonNull(grossTicketRevenue, "grossTicketRevenue");
    this.estimatedOrSettledNetIncome =
        requireNonNull(estimatedOrSettledNetIncome, "estimatedOrSettledNetIncome");
    this.organizerDelayCount = requireNonNegative(organizerDelayCount, "organizerDelayCount");
  }

  public String getEventId() {
    return eventId;
  }

  public int getMaxCapacity() {
    return maxCapacity;
  }

  public int getActiveParticipantCount() {
    return activeParticipantCount;
  }

  public RemainingStatus getRemainingStatus() {
    return remainingStatus;
  }

  public Map<LocalDate, Integer> getSalesCountByDate() {
    return salesCountByDate;
  }

  public Money getGrossTicketRevenue() {
    return grossTicketRevenue;
  }

  public Money getEstimatedOrSettledNetIncome() {
    return estimatedOrSettledNetIncome;
  }

  public int getOrganizerDelayCount() {
    return organizerDelayCount;
  }
}
