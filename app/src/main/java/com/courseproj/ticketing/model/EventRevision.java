package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import java.util.Objects;

/** Validates changes between two independently loaded versions of the same event. */
public final class EventRevision {
  private EventRevision() {}

  public static void validate(Event prev, Event next) {
    if (!prev.getOrganizerId().equals(next.getOrganizerId())) {
      throw new RuleViolationException(
          "Cannot transfer ownership of existing event " + next.getEventId());
    }
    if (prev.getStatus() != next.getStatus() && !prev.canTransitTo(next.getStatus())) {
      throw new InvalidStateTransitionException(
          "Illegal persisted event transition from "
              + prev.getStatus()
              + " to "
              + next.getStatus());
    }
    if (prev.getStatus() == EventStatus.DRAFT || prev.getStatus() == EventStatus.REJECTED) {
      return;
    }
    verifyFrozenPresentationPriceAndRates(prev, next);
    switch (prev.getStatus()) {
      case PENDING_REVIEW -> verifyPendingReviewFrozen(prev, next);
      case PUBLISHED -> verifyFromPublishedTransition(prev, next);
      case FINISHED -> verifyFinishedFrozen(prev, next);
      case CANCELED -> verifyCanceledFrozen(prev, next);
      default -> throw new RuleViolationException("Unsupported event status " + prev.getStatus());
    }
  }

  private static void verifyPendingReviewFrozen(Event prev, Event next) {
    if (next.getMaxCapacity() != prev.getMaxCapacity()
        || !Objects.equals(prev.getEventTime(), next.getEventTime())
        || !next.calculateTriggeredPenalty().equals(prev.calculateTriggeredPenalty())) {
      throw new RuleViolationException(
          "Submitted PENDING_REVIEW event cannot alter capacity, eventTime, or penalty");
    }
  }

  private static void verifyFromPublishedTransition(Event prev, Event next) {
    switch (next.getStatus()) {
      case PUBLISHED -> verifyPublishedInPlaceProgression(prev, next);
      case CANCELED -> verifyPublishedToCanceled(prev, next);
      case FINISHED -> verifyFinishedFrozen(prev, next);
      default ->
          throw new InvalidStateTransitionException(
              "Illegal transition out of PUBLISHED to " + next.getStatus());
    }
  }

  private static void verifyPublishedInPlaceProgression(Event prev, Event next) {
    if (next.getMaxCapacity() < prev.getMaxCapacity()) {
      throw new RuleViolationException("Cannot shrink maxCapacity of PUBLISHED event");
    }
    if (next.getEventTime().isBefore(prev.getEventTime())) {
      throw new RuleViolationException("Cannot move PUBLISHED eventTime earlier");
    }
    if (next.getEventTime().isAfter(prev.getEventTime())) {
      Money minPenalty = prev.calculateTriggeredPenalty().add(prev.computeSingleDelayPenalty());
      if (next.getEventDelayCount() <= prev.getEventDelayCount()
          || next.calculateTriggeredPenalty().compareTo(minPenalty) < 0) {
        throw new RuleViolationException(
            "Postponing PUBLISHED event requires incrementing delayCount and accruing penalty");
      }
    } else if (next.getEventDelayCount() != prev.getEventDelayCount()
        || !next.calculateTriggeredPenalty().equals(prev.calculateTriggeredPenalty())) {
      throw new RuleViolationException(
          "PUBLISHED delayCount and penalty cannot change when eventTime is unchanged");
    }
  }

  private static void verifyPublishedToCanceled(Event prev, Event next) {
    Money expectedPenalty =
        prev.calculateTriggeredPenalty().add(prev.computeSingleCancellationPenalty());
    boolean validCancel =
        next.isCanceledFromPublished()
            && next.getMaxCapacity() == prev.getMaxCapacity()
            && Objects.equals(prev.getEventTime(), next.getEventTime())
            && next.getEventDelayCount() == prev.getEventDelayCount()
            && next.getCanceledSoldCount() == prev.getSoldCount()
            && next.getSoldCount() <= prev.getSoldCount()
            && next.getReservedCount() <= prev.getReservedCount()
            && next.calculateTriggeredPenalty().equals(expectedPenalty);
    if (!validCancel) {
      throw new RuleViolationException(
          "PUBLISHED -> CANCELED must record canceledFromPublished, canceledSoldCount, and "
              + "cancellation penalty");
    }
  }

  private static void verifyFinishedFrozen(Event prev, Event next) {
    if (!hasIdenticalScheduleCapacityAndPenalties(prev, next)
        || next.getSoldCount() != prev.getSoldCount()
        || next.getReservedCount() > prev.getReservedCount()) {
      throw new RuleViolationException(
          "FINISHED event is immutable except releasing expired reservedCount");
    }
  }

  private static void verifyCanceledFrozen(Event prev, Event next) {
    boolean validReleaseOnly =
        hasIdenticalScheduleCapacityAndPenalties(prev, next)
            && next.isCanceledFromPublished() == prev.isCanceledFromPublished()
            && next.getCanceledSoldCount() == prev.getCanceledSoldCount()
            && next.getSoldCount() <= prev.getSoldCount()
            && next.getReservedCount() <= prev.getReservedCount();
    if (!validReleaseOnly) {
      throw new RuleViolationException(
          "CANCELED event is immutable except releasing refunded soldCount/reservedCount");
    }
  }

  private static boolean hasIdenticalScheduleCapacityAndPenalties(Event prev, Event next) {
    return next.getMaxCapacity() == prev.getMaxCapacity()
        && Objects.equals(prev.getEventTime(), next.getEventTime())
        && next.getEventDelayCount() == prev.getEventDelayCount()
        && next.calculateTriggeredPenalty().equals(prev.calculateTriggeredPenalty());
  }

  private static void verifyFrozenPresentationPriceAndRates(Event prev, Event next) {
    boolean samePresentationAndPrice =
        Objects.equals(prev.getTitle(), next.getTitle())
            && Objects.equals(prev.getSaleStartTime(), next.getSaleStartTime())
            && prev.getPrice().equals(next.getPrice())
            && prev.isRequireRealName() == next.isRequireRealName()
            && Objects.equals(prev.getThirdPartyAuthApi(), next.getThirdPartyAuthApi())
            && Objects.equals(prev.getDetail(), next.getDetail());
    if (!samePresentationAndPrice || !hasSameRateSnapshots(prev, next)) {
      throw new RuleViolationException(
          "Locked event presentation, price, real-name policy, and rate snapshots are immutable");
    }
  }

  private static boolean hasSameRateSnapshots(Event prev, Event next) {
    return prev.getCommissionRateSnapshot().compareTo(next.getCommissionRateSnapshot()) == 0
        && prev.getDelayPenaltyRateSnapshot().compareTo(next.getDelayPenaltyRateSnapshot()) == 0
        && prev.getCancelPenaltyRateSnapshot().compareTo(next.getCancelPenaltyRateSnapshot()) == 0;
  }
}
