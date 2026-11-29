package com.courseproj.ticketing.model;

import java.time.LocalDateTime;

/**
 * Per-event financial settlement statement recording gross sales, commission, penalties, and net.
 */
public class EventSettlement {
  private String settlementId;
  private String eventId;
  private String organizerId;
  private Money grossSales;
  private Money commissionAmount;
  private Money penaltyAmount;
  private Money netIncome;
  private LocalDateTime settledAt;

  /**
   * Constructs an event settlement statement.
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
    this.settlementId = settlementId;
    this.eventId = eventId;
    this.organizerId = organizerId;
    this.grossSales = grossSales;
    this.commissionAmount = commissionAmount;
    this.penaltyAmount = penaltyAmount;
    this.netIncome = netIncome;
    this.settledAt = settledAt;
  }

  /**
   * Computes {@code grossSales - commissionAmount - penaltyAmount}.
   *
   * @return exact net income using BigDecimal scale-2 arithmetic
   */
  public Money calculateNetIncome() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getSettlementId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getEventId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getOrganizerId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getGrossSales() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getCommissionAmount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getPenaltyAmount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getNetIncome() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getSettledAt() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
