package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNegative;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.requirePositive;

import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.RemainingStatus;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Desensitized event statistics view for organizers containing daily aggregates without PII.
 */
public final class OrganizerStatsDto {
  private final String eventId;
  private final int maxCapacity;
  private final int activeParticipantCount;
  private final RemainingStatus remainingStatus;
  private final Map<LocalDate, Integer> salesCountByDate;
  private final Money grossTicketRevenue;
  private final Money estimatedOrSettledNetIncome;
  private final int organizerDelayCount;

  private OrganizerStatsDto(Builder builder) {
    this.eventId = requireNonBlank(builder.eventId, "eventId");
    this.maxCapacity = requirePositive(builder.maxCapacity, "maxCapacity");
    this.activeParticipantCount =
        requireNonNegative(builder.activeParticipantCount, "activeParticipantCount");
    if (this.activeParticipantCount > this.maxCapacity) {
      throw new ValidationException("activeParticipantCount cannot exceed maxCapacity");
    }
    this.remainingStatus = requireNonNull(builder.remainingStatus, "remainingStatus");
    Money candidateGross = requireNonNull(builder.grossTicketRevenue, "grossTicketRevenue");
    if (candidateGross.isNegative()) {
      throw new ValidationException("grossTicketRevenue must not be negative");
    }
    this.grossTicketRevenue = candidateGross;
    this.estimatedOrSettledNetIncome =
        requireNonNull(builder.estimatedOrSettledNetIncome, "estimatedOrSettledNetIncome");
    this.organizerDelayCount =
        requireNonNegative(builder.organizerDelayCount, "organizerDelayCount");
    this.salesCountByDate = sanitizeDailySales(builder.salesCountByDate);
  }

  private static Map<LocalDate, Integer> sanitizeDailySales(Map<LocalDate, Integer> rawMap) {
    Map<LocalDate, Integer> sortedCopy = new TreeMap<>();
    if (rawMap != null) {
      for (Map.Entry<LocalDate, Integer> entry : rawMap.entrySet()) {
        LocalDate dateKey = requireNonNull(entry.getKey(), "salesDateKey");
        Integer countVal = requireNonNull(entry.getValue(), "dailySalesCount");
        requireNonNegative(countVal, "dailySalesCount");
        sortedCopy.put(dateKey, countVal);
      }
    }
    return Collections.unmodifiableMap(sortedCopy);
  }

  /**
   * Returns a fluent builder for constructing a desensitized {@link OrganizerStatsDto}.
   *
   * @return new Builder instance
   */
  public static Builder builder() {
    return new Builder();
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

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof OrganizerStatsDto other)) {
      return false;
    }
    return this.maxCapacity == other.maxCapacity
        && this.activeParticipantCount == other.activeParticipantCount
        && this.organizerDelayCount == other.organizerDelayCount
        && Objects.equals(this.eventId, other.eventId)
        && this.remainingStatus == other.remainingStatus
        && Objects.equals(this.salesCountByDate, other.salesCountByDate)
        && Objects.equals(this.grossTicketRevenue, other.grossTicketRevenue)
        && Objects.equals(this.estimatedOrSettledNetIncome, other.estimatedOrSettledNetIncome);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        eventId,
        maxCapacity,
        activeParticipantCount,
        remainingStatus,
        salesCountByDate,
        grossTicketRevenue,
        estimatedOrSettledNetIncome,
        organizerDelayCount);
  }

  /** Fluent builder for {@link OrganizerStatsDto}. */
  public static final class Builder {
    private String eventId;
    private int maxCapacity;
    private int activeParticipantCount;
    private RemainingStatus remainingStatus;
    private Map<LocalDate, Integer> salesCountByDate;
    private Money grossTicketRevenue;
    private Money estimatedOrSettledNetIncome;
    private int organizerDelayCount;

    private Builder() {}

    public Builder eventId(String value) {
      this.eventId = value;
      return this;
    }

    public Builder maxCapacity(int value) {
      this.maxCapacity = value;
      return this;
    }

    public Builder activeParticipantCount(int value) {
      this.activeParticipantCount = value;
      return this;
    }

    public Builder remainingStatus(RemainingStatus value) {
      this.remainingStatus = value;
      return this;
    }

    public Builder salesCountByDate(Map<LocalDate, Integer> value) {
      this.salesCountByDate = value;
      return this;
    }

    public Builder grossTicketRevenue(Money value) {
      this.grossTicketRevenue = value;
      return this;
    }

    public Builder estimatedOrSettledNetIncome(Money value) {
      this.estimatedOrSettledNetIncome = value;
      return this;
    }

    public Builder organizerDelayCount(int value) {
      this.organizerDelayCount = value;
      return this;
    }

    public OrganizerStatsDto build() {
      return new OrganizerStatsDto(this);
    }
  }
}
