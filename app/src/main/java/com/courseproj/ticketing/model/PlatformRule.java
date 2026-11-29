package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Global platform governance rule configuring commission, delay/cancel penalty, and refund tiers.
 */
public class PlatformRule {
  private String ruleId;
  private BigDecimal commissionRate;
  private BigDecimal delayPenaltyRate;
  private BigDecimal cancelPenaltyRate;
  private String tieredRefundRatesSpec;
  private LocalDateTime updatedAt;

  /**
   * Constructs a platform rule configuration snapshot.
   *
   * @param ruleId unique rule configuration identifier
   * @param commissionRate platform commission ratio in [0, 1) (e.g., 0.085 for 8.5%)
   * @param delayPenaltyRate organizer postponement penalty ratio (>= 0)
   * @param cancelPenaltyRate organizer cancellation penalty ratio (strictly > delayPenaltyRate)
   * @param tieredRefundRatesSpec tiered refund schedule spec (e.g., "168:0.05,48:0.20")
   * @param updatedAt timestamp of configuration update
   */
  public PlatformRule(
      String ruleId,
      BigDecimal commissionRate,
      BigDecimal delayPenaltyRate,
      BigDecimal cancelPenaltyRate,
      String tieredRefundRatesSpec,
      LocalDateTime updatedAt) {
    this.ruleId = ruleId;
    this.commissionRate = commissionRate;
    this.delayPenaltyRate = delayPenaltyRate;
    this.cancelPenaltyRate = cancelPenaltyRate;
    this.tieredRefundRatesSpec = tieredRefundRatesSpec;
    this.updatedAt = updatedAt;
  }

  /**
   * Validates non-negative rates and enforces {@code cancelPenaltyRate > delayPenaltyRate}.
   *
   * @return true if rule satisfies REQ-010 and REQ-014 invariants
   * @throws ValidationException if any rate is negative or cancelPenaltyRate <= delayPenaltyRate
   */
  public boolean validateRule() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Computes voluntary refund handling fee according to hours remaining or zero if freeRefund.
   *
   * @param paidAmount original ticket paid amount
   * @param hoursBeforeEvent full hours remaining until event start
   * @param freeRefund true when event was delayed or canceled (REQ-009 / REQ-010)
   * @return handling fee to deduct from refund (0.00 when freeRefund is true)
   */
  public Money calculateRefundFee(Money paidAmount, long hoursBeforeEvent, boolean freeRefund) {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getRuleId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public BigDecimal getCommissionRate() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public BigDecimal getDelayPenaltyRate() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public BigDecimal getCancelPenaltyRate() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getTieredRefundRatesSpec() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getUpdatedAt() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
