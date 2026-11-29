package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;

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
   * Constructs an event settlement statement and verifies arithmetic consistency.
   *
   * @param settlementId unique settlement statement identifier
   * @param eventId settled event identifier
   * @param organizerId beneficiary/liable organizer identifier
   * @param grossSales total non-refunded ticket revenue held in platform escrow
   * @param commissionAmount platform commission deducted according to event snapshot
   * @param penaltyAmount cumulative delay and/or cancellation penalty owed to platform
   * @param netIncome final net payout (or negative payable balance) for organizer
   * @param settledAt settlement execution timestamp
   */
  public EventSettlement(
      String settlementId,
      String eventId,
      String organizerId,
      Money grossSales,
      Money commissionAmount,
      Money penaltyAmount,
      Money netIncome,
      LocalDateTime settledAt) {
    this.settlementId = requireNonBlank(settlementId, "settlementId");
    this.eventId = requireNonBlank(eventId, "eventId");
    this.organizerId = requireNonBlank(organizerId, "organizerId");
    requireNonNull(grossSales, "grossSales");
    requireNonNull(commissionAmount, "commissionAmount");
    requireNonNull(penaltyAmount, "penaltyAmount");
    if (grossSales.isNegative() || commissionAmount.isNegative() || penaltyAmount.isNegative()) {
      throw new ValidationException("Gross sales, commission, and penalty must not be negative");
    }
    this.settledAt = requireNonNull(settledAt, "settledAt");
    this.grossSales = grossSales;
    this.commissionAmount = commissionAmount;
    this.penaltyAmount = penaltyAmount;
    Money expectedNet = grossSales.subtract(commissionAmount).subtract(penaltyAmount);
    if (netIncome != null && !netIncome.equals(expectedNet)) {
      throw new ValidationException(
          "Provided netIncome " + netIncome + " disagrees with calculated " + expectedNet);
    }
    this.netIncome = expectedNet;
  }

  /**
   * Computes {@code grossSales - commissionAmount - penaltyAmount}.
   *
   * @return exact net income using BigDecimal scale-2 arithmetic
   */
  public Money calculateNetIncome() {
    return this.grossSales.subtract(this.commissionAmount).subtract(this.penaltyAmount);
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
}
