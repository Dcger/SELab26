package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.validateFeeRates;

import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Global platform governance rule configuring commission, delay/cancel penalty, and refund tiers.
 */
public class PlatformRule {
  private final String ruleId;
  private final BigDecimal commissionRate;
  private final BigDecimal delayPenaltyRate;
  private final BigDecimal cancelPenaltyRate;
  private final String tieredRefundRatesSpec;
  private final LocalDateTime updatedAt;
  private final List<RefundTier> parsedTiers;

  /**
   * Constructs and validates an immutable platform rule configuration snapshot.
   *
   * @param ruleId unique rule configuration identifier
   * @param commissionRate platform commission ratio in [0, 1) (e.g., 0.085 for 8.5%)
   * @param delayPenaltyRate organizer postponement penalty ratio in [0, 1)
   * @param cancelPenaltyRate organizer cancellation penalty ratio in (delayPenaltyRate, 1]
   * @param tieredRefundRatesSpec tiered refund schedule spec (e.g., "168:0.05,72:0.10,48:0.20")
   * @param updatedAt timestamp of configuration update
   */
  public PlatformRule(
      String ruleId,
      BigDecimal commissionRate,
      BigDecimal delayPenaltyRate,
      BigDecimal cancelPenaltyRate,
      String tieredRefundRatesSpec,
      LocalDateTime updatedAt) {
    this.ruleId = requireNonBlank(ruleId, "ruleId");
    this.updatedAt = requireNonNull(updatedAt, "updatedAt");
    validateFeeRates(commissionRate, delayPenaltyRate, cancelPenaltyRate);
    this.commissionRate = commissionRate;
    this.delayPenaltyRate = delayPenaltyRate;
    this.cancelPenaltyRate = cancelPenaltyRate;
    String rawSpec = requireNonBlank(tieredRefundRatesSpec, "tieredRefundRatesSpec");
    this.parsedTiers = parseTierSpec(rawSpec);
    this.tieredRefundRatesSpec =
        this.parsedTiers.stream()
            .map(tier -> tier.minHours() + ":" + tier.feeRate().toPlainString())
            .collect(Collectors.joining(","));
  }

  /**
   * Creates the default initial platform rule from centralized {@link DomainConstants}.
   *
   * @param now creation timestamp
   * @return default valid PlatformRule
   */
  public static PlatformRule defaultRule(LocalDateTime now) {
    return new PlatformRule(
        DomainConstants.DEFAULT_RULE_ID,
        DomainConstants.DEFAULT_COMMISSION_RATE,
        DomainConstants.DEFAULT_DELAY_PENALTY_RATE,
        DomainConstants.DEFAULT_CANCEL_PENALTY_RATE,
        DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
        now);
  }

  /**
   * Confirms rule invariants (validated eagerly upon immutable construction).
   *
   * @return true
   */
  public final boolean validateRule() {
    return true;
  }

  private static List<RefundTier> parseTierSpec(String spec) {
    String[] segments = spec.split(",", -1);
    List<RefundTier> tiers = new ArrayList<>();
    for (String segment : segments) {
      String cleanSegment = requireNonBlank(segment, "refundTierSegment");
      String[] parts = cleanSegment.split(":", -1);
      if (parts.length != 2) {
        throw new ValidationException("Malformed refund tier entry: " + cleanSegment);
      }
      String hoursText = requireNonBlank(parts[0], "tierMinHours");
      String rateText = requireNonBlank(parts[1], "tierFeeRate");
      try {
        long minHours = Long.parseLong(hoursText);
        BigDecimal rate = new BigDecimal(rateText);
        if (minHours < DomainConstants.VOLUNTARY_REFUND_MIN_HOURS) {
          throw new ValidationException(
              "Refund tier minHours cannot be less than "
                  + DomainConstants.VOLUNTARY_REFUND_MIN_HOURS);
        }
        if (rate.compareTo(BigDecimal.ZERO) < 0
            || rate.compareTo(DomainConstants.MAX_RATE_BOUND) > 0) {
          throw new ValidationException("Refund tier fee rate must be in [0, 1]");
        }
        tiers.add(new RefundTier(minHours, rate));
      } catch (NumberFormatException ex) {
        throw new ValidationException("Invalid numeric value in refund tier: " + cleanSegment);
      }
    }
    if (tiers.isEmpty()) {
      throw new ValidationException("tieredRefundRatesSpec must contain at least one tier");
    }
    tiers.sort(Comparator.comparingLong(RefundTier::minHours).reversed());
    verifyTierMonotonicityAndFloor(tiers);
    return List.copyOf(tiers);
  }

  private static void verifyTierMonotonicityAndFloor(List<RefundTier> sortedDesc) {
    RefundTier floorTier = sortedDesc.get(sortedDesc.size() - 1);
    if (floorTier.minHours() != DomainConstants.VOLUNTARY_REFUND_MIN_HOURS) {
      throw new ValidationException(
          "Lowest voluntary refund tier must cover exactly "
              + DomainConstants.VOLUNTARY_REFUND_MIN_HOURS
              + " hours");
    }
    for (int i = 1; i < sortedDesc.size(); i++) {
      RefundTier farther = sortedDesc.get(i - 1);
      RefundTier closer = sortedDesc.get(i);
      if (farther.minHours() == closer.minHours()) {
        throw new ValidationException("Duplicate minHours in tieredRefundRatesSpec");
      }
      if (closer.feeRate().compareTo(farther.feeRate()) <= 0) {
        throw new ValidationException(
            "Closer-to-event refund tier must have a strictly higher fee rate than a farther tier");
      }
    }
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
    requireNonNull(paidAmount, "paidAmount");
    if (paidAmount.isNegative()) {
      throw new ValidationException("paidAmount must not be negative");
    }
    if (freeRefund) {
      return Money.ZERO;
    }
    if (hoursBeforeEvent < DomainConstants.VOLUNTARY_REFUND_MIN_HOURS) {
      throw new RuleViolationException(
          "Voluntary refund is forbidden when less than "
              + DomainConstants.VOLUNTARY_REFUND_MIN_HOURS
              + " hours remain before event start");
    }
    for (RefundTier tier : parsedTiers) {
      if (hoursBeforeEvent >= tier.minHours()) {
        return paidAmount.multiplyRate(tier.feeRate());
      }
    }
    throw new RuleViolationException("No matching refund fee tier found");
  }

  public String getRuleId() {
    return ruleId;
  }

  public BigDecimal getCommissionRate() {
    return commissionRate;
  }

  public BigDecimal getDelayPenaltyRate() {
    return delayPenaltyRate;
  }

  public BigDecimal getCancelPenaltyRate() {
    return cancelPenaltyRate;
  }

  public String getTieredRefundRatesSpec() {
    return tieredRefundRatesSpec;
  }

  public LocalDateTime getUpdatedAt() {
    return updatedAt;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof PlatformRule other)) {
      return false;
    }
    return Objects.equals(this.ruleId, other.ruleId)
        && this.commissionRate.compareTo(other.commissionRate) == 0
        && this.delayPenaltyRate.compareTo(other.delayPenaltyRate) == 0
        && this.cancelPenaltyRate.compareTo(other.cancelPenaltyRate) == 0
        && Objects.equals(this.parsedTiers, other.parsedTiers)
        && Objects.equals(this.updatedAt, other.updatedAt);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        ruleId,
        commissionRate.stripTrailingZeros(),
        delayPenaltyRate.stripTrailingZeros(),
        cancelPenaltyRate.stripTrailingZeros(),
        parsedTiers,
        updatedAt);
  }

  private record RefundTier(long minHours, BigDecimal feeRate) {
    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof RefundTier other)) {
        return false;
      }
      return this.minHours == other.minHours && this.feeRate.compareTo(other.feeRate) == 0;
    }

    @Override
    public int hashCode() {
      return Objects.hash(this.minHours, this.feeRate.stripTrailingZeros());
    }
  }
}
