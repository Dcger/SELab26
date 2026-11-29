package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Per-event financial settlement statement recording gross sales, commission, penalties, and net.
 */
public class EventSettlement {
  private final String settlementId;
  private final String eventId;
  private final String organizerId;
  private final Money grossSales;
  private final Money commissionAmount;
  private final Money penaltyAmount;
  private final Money netIncome;
  private final LocalDateTime settledAt;

  /**
   * Constructs an event settlement statement, enforcing {@code commissionAmount <= grossSales} and
   * computing exact {@code netIncome = grossSales - commissionAmount - penaltyAmount}.
   *
   * @param settlementId unique settlement statement identifier
   * @param eventId settled event identifier
   * @param organizerId beneficiary/liable organizer identifier
   * @param grossSales total non-refunded ticket revenue held in platform escrow (>= 0.00)
   * @param commissionAmount platform commission deducted (0.00 <= commissionAmount <= grossSales)
   * @param penaltyAmount cumulative delay and/or cancellation penalty owed to platform (>= 0.00)
   * @param settledAt settlement execution timestamp
   */
  public EventSettlement(
      String settlementId,
      String eventId,
      String organizerId,
      Money grossSales,
      Money commissionAmount,
      Money penaltyAmount,
      LocalDateTime settledAt) {
    this.settlementId = requireNonBlank(settlementId, "settlementId");
    this.eventId = requireNonBlank(eventId, "eventId");
    this.organizerId = requireNonBlank(organizerId, "organizerId");
    this.grossSales = requireNonNull(grossSales, "grossSales");
    this.commissionAmount = requireNonNull(commissionAmount, "commissionAmount");
    this.penaltyAmount = requireNonNull(penaltyAmount, "penaltyAmount");
    if (grossSales.isNegative() || commissionAmount.isNegative() || penaltyAmount.isNegative()) {
      throw new ValidationException("Gross sales, commission, and penalty must not be negative");
    }
    if (commissionAmount.compareTo(grossSales) > 0) {
      throw new ValidationException("commissionAmount cannot exceed grossSales");
    }
    this.settledAt = requireNonNull(settledAt, "settledAt");
    this.netIncome = grossSales.subtract(commissionAmount).subtract(penaltyAmount);
  }

  /**
   * Rehydrates a persisted {@link EventSettlement} record and verifies that the persisted
   * {@code netIncome} agrees with {@code grossSales - commissionAmount - penaltyAmount}.
   *
   * @param settlement base settlement components
   * @param persistedNetIncome persisted netIncome column value
   * @return validated EventSettlement
   */
  public static EventSettlement verifyPersistedNet(
      EventSettlement settlement, Money persistedNetIncome) {
    requireNonNull(settlement, "settlement");
    requireNonNull(persistedNetIncome, "persistedNetIncome");
    if (!persistedNetIncome.equals(settlement.netIncome)) {
      throw new ValidationException(
          "Persisted netIncome "
              + persistedNetIncome
              + " disagrees with calculated "
              + settlement.netIncome);
    }
    return settlement;
  }

  /**
   * Returns the pre-computed exact net income ({@code grossSales - commissionAmount -
   * penaltyAmount}).
   *
   * @return exact net income (may be negative when cancellation penalty exceeds zero gross sales)
   */
  public Money calculateNetIncome() {
    return this.netIncome;
  }

  public String getSettlementId() {
    return settlementId;
  }

  public String getEventId() {
    return eventId;
  }

  public String getOrganizerId() {
    return organizerId;
  }

  public Money getGrossSales() {
    return grossSales;
  }

  public Money getCommissionAmount() {
    return commissionAmount;
  }

  public Money getPenaltyAmount() {
    return penaltyAmount;
  }

  public Money getNetIncome() {
    return netIncome;
  }

  public LocalDateTime getSettledAt() {
    return settledAt;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof EventSettlement other)) {
      return false;
    }
    return Objects.equals(this.settlementId, other.settlementId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.settlementId);
  }
}
