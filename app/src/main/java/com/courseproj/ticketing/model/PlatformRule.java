package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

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
   * Constructs and validates a platform rule configuration snapshot.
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
    this.ruleId = requireNonBlank(ruleId, "ruleId");
    this.updatedAt = requireNonNull(updatedAt, "updatedAt");
    this.commissionRate = commissionRate;
    this.delayPenaltyRate = delayPenaltyRate;
    this.cancelPenaltyRate = cancelPenaltyRate;
    this.tieredRefundRatesSpec = tieredRefundRatesSpec;
    this.parsedTiers = validateAndParseTiers();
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
   * Validates non-negative rates, {@code cancelPenaltyRate > delayPenaltyRate}, and valid tiers.
   *
   * @return true if rule satisfies REQ-010 and REQ-014 invariants
   * @throws ValidationException if any rate is negative or cancelPenaltyRate <= delayPenaltyRate
   */
  public final boolean validateRule() {
    validateAndParseTiers();
    return true;
  }

  private List<RefundTier> validateAndParseTiers() {
    if (commissionRate == null || delayPenaltyRate == null || cancelPenaltyRate == null) {
      throw new ValidationException("Commission and penalty rates must not be null");
    }
    if (commissionRate.compareTo(BigDecimal.ZERO) < 0
        || commissionRate.compareTo(DomainConstants.MAX_RATE_BOUND) >= 0) {
      throw new ValidationException("commissionRate must be in [0, 1)");
    }
    if (delayPenaltyRate.compareTo(BigDecimal.ZERO) < 0
        || delayPenaltyRate.compareTo(DomainConstants.MAX_RATE_BOUND) > 0) {
      throw new ValidationException("delayPenaltyRate must be in [0, 1]");
    }
    if (cancelPenaltyRate.compareTo(DomainConstants.MAX_RATE_BOUND) > 0) {
      throw new ValidationException("cancelPenaltyRate must not exceed 1.00");
    }
    if (cancelPenaltyRate.compareTo(delayPenaltyRate) <= 0) {
      throw new ValidationException(
          "Cancellation penalty rate must be strictly greater than delay penalty rate");
    }
    return parseTierSpec(tieredRefundRatesSpec);
  }

  private static List<RefundTier> parseTierSpec(String spec) {
    if (spec == null || spec.trim().isEmpty()) {
      throw new ValidationException("tieredRefundRatesSpec must not be blank");
    }
    String[] segments = spec.trim().split(",");
    List<RefundTier> tiers = new ArrayList<>();
    for (String segment : segments) {
      String[] parts = segment.trim().split(":");
      if (parts.length != 2) {
        throw new ValidationException("Malformed refund tier entry: " + segment);
      }
      try {
        long minHours = Long.parseLong(parts[0].trim());
        BigDecimal rate = new BigDecimal(parts[1].trim());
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
        throw new ValidationException("Invalid numeric value in refund tier: " + segment);
      }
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
      if (closer.feeRate().compareTo(farther.feeRate()) < 0) {
        throw new ValidationException(
            "Closer-to-event refund tier cannot have a lower fee rate than a farther tier");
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
    if (paidAmount == null || paidAmount.isNegative()) {
      throw new ValidationException("paidAmount must be non-null and non-negative");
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

  private record RefundTier(long minHours, BigDecimal feeRate) {}
}
