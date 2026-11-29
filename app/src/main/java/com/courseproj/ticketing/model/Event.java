package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireHttpsEndpoint;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.requirePositive;
import static com.courseproj.ticketing.model.DomainPreconditions.validateFeeRates;

import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Core event aggregate root managing capacity, reservation counters, status, delay count, and
 * immutable rate snapshots.
 */
public class Event {
  private final String eventId;
  private final String organizerId;
  private String title;
  private LocalDateTime eventTime;
  private LocalDateTime saleStartTime;
  private Money price;
  private int maxCapacity;
  private int soldCount;
  private int reservedCount;
  private EventStatus status;
  private int eventDelayCount;
  private int canceledSoldCount;
  private boolean requireRealName;
  private String thirdPartyAuthApi;
  private BigDecimal commissionRateSnapshot;
  private BigDecimal delayPenaltyRateSnapshot;
  private BigDecimal cancelPenaltyRateSnapshot;
  private EventDetail detail;

  /**
   * Creates an unconfigured event aggregate in DRAFT state with zero counters.
   *
   * @param eventId globally unique event identifier
   * @param organizerId owning organizer identifier
   * @param title event title
   */
  public Event(String eventId, String organizerId, String title) {
    this.eventId = requireNonBlank(eventId, "eventId");
    this.organizerId = requireNonBlank(organizerId, "organizerId");
    this.title = requireNonBlank(title, "title");
    this.price = Money.ZERO;
    this.status = EventStatus.DRAFT;
    this.thirdPartyAuthApi = "";
    this.commissionRateSnapshot = DomainConstants.DEFAULT_COMMISSION_RATE;
    this.delayPenaltyRateSnapshot = DomainConstants.DEFAULT_DELAY_PENALTY_RATE;
    this.cancelPenaltyRateSnapshot = DomainConstants.DEFAULT_CANCEL_PENALTY_RATE;
  }

  private Event(EventSnapshot snapshot) {
    this.eventId = snapshot.getEventId();
    this.organizerId = snapshot.getOrganizerId();
    this.title = snapshot.getTitle();
    this.eventTime = snapshot.getEventTime();
    this.saleStartTime = snapshot.getSaleStartTime();
    this.price = snapshot.getPrice();
    this.maxCapacity = snapshot.getMaxCapacity();
    this.soldCount = snapshot.getSoldCount();
    this.reservedCount = snapshot.getReservedCount();
    this.status = snapshot.getStatus();
    this.eventDelayCount = snapshot.getEventDelayCount();
    this.canceledSoldCount = snapshot.getCanceledSoldCount();
    this.requireRealName = snapshot.isRequireRealName();
    this.thirdPartyAuthApi = snapshot.getThirdPartyAuthApi();
    this.commissionRateSnapshot = snapshot.getCommissionRateSnapshot();
    this.delayPenaltyRateSnapshot = snapshot.getDelayPenaltyRateSnapshot();
    this.cancelPenaltyRateSnapshot = snapshot.getCancelPenaltyRateSnapshot();
    this.detail = snapshot.getDetail();
  }

  /**
   * Atomically rehydrates a persisted {@link Event} record from a validated {@link EventSnapshot}.
   *
   * @param snapshot validated persistence snapshot
   * @return rehydrated Event aggregate
   */
  public static Event rehydrate(EventSnapshot snapshot) {
    return new Event(requireNonNull(snapshot, "snapshot"));
  }

  /**
   * Applies a validated {@link EventDraftCommand} to a DRAFT or REJECTED event (REQ-003 / REQ-009).
   * Rejects edits once submitted or published, preventing published price tampering.
   *
   * @param command validated draft configuration command
   */
  public void applyDraft(EventDraftCommand command) {
    requireNonNull(command, "command");
    if (this.status != EventStatus.DRAFT && this.status != EventStatus.REJECTED) {
      throw new RuleViolationException(
          "Cannot modify draft configuration in status " + this.status);
    }
    long committedSeats = (long) this.soldCount + (long) this.reservedCount;
    if ((long) command.getMaxCapacity() < committedSeats) {
      throw new RuleViolationException("Cannot reduce capacity below committed tickets");
    }
    this.title = command.getTitle();
    this.eventTime = command.getEventTime();
    this.saleStartTime = command.getSaleStartTime();
    this.price = command.getPrice();
    this.maxCapacity = command.getMaxCapacity();
    this.requireRealName = command.isRequireRealName();
    this.thirdPartyAuthApi = command.getThirdPartyAuthApi();
    this.detail = command.getDetail();
  }

  /**
   * Validates and locks platform commission and penalty rate snapshots onto a DRAFT or REJECTED
   * event prior to review submission. Published/submitted events reject snapshot overwrites.
   *
   * @param commissionRate platform commission ratio in [0, 1)
   * @param delayPenaltyRate delay penalty ratio in [0, 1)
   * @param cancelPenaltyRate cancellation penalty ratio in (delayPenaltyRate, 1]
   */
  public void lockRateSnapshots(
      BigDecimal commissionRate,
      BigDecimal delayPenaltyRate,
      BigDecimal cancelPenaltyRate) {
    if (this.status != EventStatus.DRAFT && this.status != EventStatus.REJECTED) {
      throw new InvalidStateTransitionException(
          "Rate snapshots are immutable once submitted; current status: " + this.status);
    }
    validateFeeRates(commissionRate, delayPenaltyRate, cancelPenaltyRate);
    this.commissionRateSnapshot = commissionRate;
    this.delayPenaltyRateSnapshot = delayPenaltyRate;
    this.cancelPenaltyRateSnapshot = cancelPenaltyRate;
  }

  /**
   * Atomically locks the active platform rule snapshots and transitions a DRAFT or REJECTED event
   * into {@link EventStatus#PENDING_REVIEW} (REQ-021 / Corner Case #14).
   *
   * @param activeRule current global platform rule
   */
  public void submitForReview(PlatformRule activeRule) {
    requireNonNull(activeRule, "activeRule");
    lockRateSnapshots(
        activeRule.getCommissionRate(),
        activeRule.getDelayPenaltyRate(),
        activeRule.getCancelPenaltyRate());
    transitStatus(EventStatus.PENDING_REVIEW);
  }

  /**
   * Evaluates whether transitioning from current EventStatus to target is legal (REQ-021).
   *
   * @param target desired target status
   * @return true if allowed
   */
  public boolean canTransitTo(EventStatus target) {
    if (target == null || target == this.status) {
      return false;
    }
    return switch (this.status) {
      case DRAFT -> target == EventStatus.PENDING_REVIEW || target == EventStatus.CANCELED;
      case PENDING_REVIEW -> target == EventStatus.PUBLISHED
          || target == EventStatus.REJECTED
          || target == EventStatus.CANCELED;
      case REJECTED -> target == EventStatus.DRAFT
          || target == EventStatus.PENDING_REVIEW
          || target == EventStatus.CANCELED;
      case PUBLISHED -> target == EventStatus.CANCELED || target == EventStatus.FINISHED;
      case CANCELED, FINISHED -> false;
      default -> false;
    };
  }

  /**
   * Transitions event status after validating lifecycle rules and draft completeness.
   * Captures {@code canceledSoldCount} when canceling a PUBLISHED event.
   *
   * @param target desired target status
   * @throws InvalidStateTransitionException if illegal transition
   */
  public void transitStatus(EventStatus target) {
    if (!canTransitTo(target)) {
      throw new InvalidStateTransitionException(
          "Illegal event state transition from " + this.status + " to " + target);
    }
    if (target == EventStatus.PENDING_REVIEW || target == EventStatus.PUBLISHED) {
      assertConfiguredInvariants();
    }
    if (target == EventStatus.CANCELED && this.status == EventStatus.PUBLISHED) {
      this.canceledSoldCount = this.soldCount;
    }
    this.status = target;
  }

  private void assertConfiguredInvariants() {
    requireNonNull(this.eventTime, "eventTime");
    requireNonNull(this.saleStartTime, "saleStartTime");
    if (!this.saleStartTime.isBefore(this.eventTime)) {
      throw new ValidationException("saleStartTime must be strictly before eventTime");
    }
    if (this.price == null || !this.price.isPositive()) {
      throw new ValidationException("Ticket price must be strictly positive");
    }
    requirePositive(this.maxCapacity, "maxCapacity");
    if (this.requireRealName) {
      requireHttpsEndpoint(this.thirdPartyAuthApi, "thirdPartyAuthApi");
    }
    requireNonNull(this.detail, "detail").validateContent();
    validateFeeRates(
        this.commissionRateSnapshot,
        this.delayPenaltyRateSnapshot,
        this.cancelPenaltyRateSnapshot);
  }

  /**
   * Postpones a PUBLISHED event to a future start time without altering price, incrementing this
   * event's delay count (REQ-009).
   *
   * @param newEventTime new future start timestamp
   * @param now current reference timestamp
   */
  public void postponeTo(LocalDateTime newEventTime, LocalDateTime now) {
    if (this.status != EventStatus.PUBLISHED) {
      throw new InvalidStateTransitionException(
          "Only PUBLISHED events can be postponed; current: " + this.status);
    }
    requireNonNull(newEventTime, "newEventTime");
    requireNonNull(now, "now");
    requireNonNull(this.eventTime, "eventTime");
    if (!newEventTime.isAfter(now)) {
      throw new ValidationException("Postponed eventTime must be strictly in the future");
    }
    if (!newEventTime.isAfter(this.eventTime)) {
      throw new ValidationException("Postponed eventTime must be later than original eventTime");
    }
    this.eventTime = newEventTime;
    this.eventDelayCount = Math.addExact(this.eventDelayCount, 1);
  }

  /**
   * Expands venue capacity on a PUBLISHED event by a positive count free of charge (REQ-011).
   *
   * @param additionalSeats strictly positive number of seats to add
   */
  public void expandMaxCapacity(int additionalSeats) {
    assertPublishedForStockAllocation("expand capacity");
    requirePositive(additionalSeats, "additionalSeats");
    this.maxCapacity = Math.addExact(this.maxCapacity, additionalSeats);
  }

  /**
   * Reserves 1 available seat for a PENDING BUY order on a PUBLISHED event.
   */
  public void reserveOneSeat() {
    assertPublishedForStockAllocation("reserve seat");
    if (availableStock() <= 0) {
      throw new RuleViolationException("No available stock to reserve");
    }
    this.reservedCount = Math.addExact(this.reservedCount, 1);
  }

  /**
   * Releases 1 reserved seat when a PENDING BUY order expires or closes on a PUBLISHED or CANCELED
   * event.
   */
  public void releaseOneReservedSeat() {
    assertPublishedOrCanceledForRelease("release reserved seat");
    if (this.reservedCount <= 0) {
      throw new RuleViolationException("No reserved seats to release");
    }
    this.reservedCount = this.reservedCount - 1;
  }

  /**
   * Converts 1 reserved seat into 1 sold seat upon confirmed BUY order payment on a PUBLISHED
   * event.
   */
  public void confirmReservedSeatSold() {
    assertPublishedForStockAllocation("confirm reserved seat sold");
    if (this.reservedCount <= 0) {
      throw new RuleViolationException("No reserved seat available to confirm sold");
    }
    this.reservedCount = this.reservedCount - 1;
    this.soldCount = Math.addExact(this.soldCount, 1);
  }

  /**
   * Directly allocates 1 available seat as sold for automatic waitlist fulfillment on a PUBLISHED
   * event.
   */
  public void allocateOneSeatForWaitlist() {
    assertPublishedForStockAllocation("allocate waitlist seat");
    if (availableStock() <= 0) {
      throw new RuleViolationException("No available stock for waitlist fulfillment");
    }
    this.soldCount = Math.addExact(this.soldCount, 1);
  }

  /**
   * Releases 1 sold seat upon ticket refund or event cancellation.
   */
  public void releaseOneSoldSeat() {
    assertPublishedOrCanceledForRelease("release sold seat");
    if (this.soldCount <= 0) {
      throw new RuleViolationException("No sold seats to release");
    }
    this.soldCount = this.soldCount - 1;
  }

  private void assertPublishedForStockAllocation(String operation) {
    if (this.status != EventStatus.PUBLISHED) {
      throw new InvalidStateTransitionException(
          "Cannot " + operation + " when event status is " + this.status);
    }
  }

  private void assertPublishedOrCanceledForRelease(String operation) {
    if (this.status != EventStatus.PUBLISHED && this.status != EventStatus.CANCELED) {
      throw new InvalidStateTransitionException(
          "Cannot " + operation + " when event status is " + this.status);
    }
  }

  /**
   * Computes unreserved and unsold ticket stock: {@code maxCapacity - soldCount - reservedCount}.
   *
   * @return exact available stock (>= 0)
   */
  public int availableStock() {
    long remaining = (long) this.maxCapacity - (long) this.soldCount - (long) this.reservedCount;
    if (remaining < 0L || remaining > Integer.MAX_VALUE) {
      throw new ValidationException("Corrupted event stock state");
    }
    return (int) remaining;
  }

  /**
   * Computes desensitized remaining availability label (>30% AMPLE, <=30% TIGHT, 0 SOLD_OUT)
   * using exact cross-multiplication without floating-point division drift (REQ-004).
   *
   * @return desensitized availability enum
   */
  public RemainingStatus getRemainingStatus() {
    int available = availableStock();
    if (available <= 0 || this.maxCapacity <= 0) {
      return RemainingStatus.SOLD_OUT;
    }
    BigDecimal availableDecimal = BigDecimal.valueOf(available);
    BigDecimal thresholdSeats =
        BigDecimal.valueOf(this.maxCapacity).multiply(DomainConstants.AMPLE_STOCK_RATIO_THRESHOLD);
    if (availableDecimal.compareTo(thresholdSeats) > 0) {
      return RemainingStatus.AMPLE;
    }
    return RemainingStatus.TIGHT;
  }

  /**
   * Checks whether this event is PUBLISHED, at or past saleStartTime, and strictly before
   * eventTime.
   *
   * @param now current reference timestamp
   * @return true if open for purchase or waitlist booking
   */
  public boolean checkSaleAvailable(LocalDateTime now) {
    if (now == null || this.status != EventStatus.PUBLISHED) {
      return false;
    }
    if (this.saleStartTime == null || this.eventTime == null) {
      return false;
    }
    return !now.isBefore(this.saleStartTime) && now.isBefore(this.eventTime);
  }

  /**
   * Computes the contractual target ticket pool ({@code price * maxCapacity}) used as the breach
   * penalty base so cancellation penalty remains deterministic even after 100% buyer refunds.
   *
   * @return total target ticket value
   */
  public Money calculateTargetTicketPool() {
    return this.price.multiplyCount(this.maxCapacity);
  }

  /**
   * Computes cumulative breach penalty owed by the organizer from locked snapshots across all
   * postponements and/or final cancellation (REQ-009 / REQ-010 / REQ-014 / Corner Case #8).
   *
   * @return total penalty Money
   */
  public Money calculateTriggeredPenalty() {
    Money pool = calculateTargetTicketPool();
    Money delayPenalty =
        pool.multiplyRate(this.delayPenaltyRateSnapshot).multiplyCount(this.eventDelayCount);
    if (this.status == EventStatus.CANCELED) {
      Money cancelPenalty = pool.multiplyRate(this.cancelPenaltyRateSnapshot);
      return delayPenalty.add(cancelPenalty);
    }
    return delayPenalty;
  }

  public String getEventId() {
    return eventId;
  }

  public String getOrganizerId() {
    return organizerId;
  }

  public String getTitle() {
    return title;
  }

  public LocalDateTime getEventTime() {
    return eventTime;
  }

  public LocalDateTime getSaleStartTime() {
    return saleStartTime;
  }

  public Money getPrice() {
    return price;
  }

  public int getMaxCapacity() {
    return maxCapacity;
  }

  public int getSoldCount() {
    return soldCount;
  }

  public int getReservedCount() {
    return reservedCount;
  }

  public EventStatus getStatus() {
    return status;
  }

  public boolean isDelayed() {
    return eventDelayCount > 0;
  }

  public int getEventDelayCount() {
    return eventDelayCount;
  }

  public int getCanceledSoldCount() {
    return canceledSoldCount;
  }

  public boolean isRequireRealName() {
    return requireRealName;
  }

  public String getThirdPartyAuthApi() {
    return thirdPartyAuthApi;
  }

  public BigDecimal getCommissionRateSnapshot() {
    return commissionRateSnapshot;
  }

  public BigDecimal getDelayPenaltyRateSnapshot() {
    return delayPenaltyRateSnapshot;
  }

  public BigDecimal getCancelPenaltyRateSnapshot() {
    return cancelPenaltyRateSnapshot;
  }

  public EventDetail getDetail() {
    return detail;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof Event other)) {
      return false;
    }
    return Objects.equals(this.eventId, other.eventId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.eventId);
  }
}
