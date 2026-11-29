package com.courseproj.ticketing.dto;

import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.RemainingStatus;
import java.time.LocalDate;
import java.util.Map;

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
    this.eventId = eventId;
    this.maxCapacity = maxCapacity;
    this.activeParticipantCount = activeParticipantCount;
    this.remainingStatus = remainingStatus;
    this.salesCountByDate = salesCountByDate;
    this.grossTicketRevenue = grossTicketRevenue;
    this.estimatedOrSettledNetIncome = estimatedOrSettledNetIncome;
    this.organizerDelayCount = organizerDelayCount;
  }

  public String getEventId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public int getMaxCapacity() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public int getActiveParticipantCount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public RemainingStatus getRemainingStatus() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Map<LocalDate, Integer> getSalesCountByDate() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getGrossTicketRevenue() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getEstimatedOrSettledNetIncome() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public int getOrganizerDelayCount() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
