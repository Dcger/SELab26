package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.checkedAddExact;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.requirePositive;
import static com.courseproj.ticketing.model.DomainPreconditions.validateConfiguredEventCore;
import static com.courseproj.ticketing.model.DomainPreconditions.validateFeeRates;

import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Core event aggregate root managing capacity, reservation counters, status, delay count,
 * point-in-time accrued penalties, and immutable rate snapshots.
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
  private boolean canceledFromPublished;
  private Money accruedPenalty;
  private boolean requireRealName;
  private String thirdPartyAuthApi;
  private BigDecimal commissionRateSnapshot;
  private BigDecimal delayPenaltyRateSnapshot;
  private BigDecimal cancelPenaltyRateSnapshot;
  private EventDetail detail;

  /**
   * Creates an unconfigured event aggregate in DRAFT state with zero counters and zero penalties.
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
    this.accruedPenalty = Money.ZERO;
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
    this.canceledFromPublished = snapshot.isCanceledFromPublished();
    this.accruedPenalty = snapshot.getAccruedPenalty();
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
   * Exports this {@link Event} into an immutable, validated {@link EventSnapshot} for persistence.
   *
   * @return validated EventSnapshot
   */
  public EventSnapshot toSnapshot() {
    return EventSnapshot.builder()
        .eventId(this.eventId)
        .organizerId(this.organizerId)
        .title(this.title)
        .eventTime(this.eventTime)
        .saleStartTime(this.saleStartTime)
        .price(this.price)
        .maxCapacity(this.maxCapacity)
        .soldCount(this.soldCount)
        .reservedCount(this.reservedCount)
        .status(this.status)
        .eventDelayCount(this.eventDelayCount)
        .canceledSoldCount(this.canceledSoldCount)
        .canceledFromPublished(this.canceledFromPublished)
        .accruedPenalty(this.accruedPenalty)
        .requireRealName(this.requireRealName)
        .thirdPartyAuthApi(this.thirdPartyAuthApi)
        .rateSnapshots(
            this.commissionRateSnapshot,
            this.delayPenaltyRateSnapshot,
            this.cancelPenaltyRateSnapshot)
        .detail(this.detail)
        .build();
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
   * event. Submitted/published events strictly reject snapshot overwrites.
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
   * Sole mandatory entry point for both initial submission and post-rejection resubmission into
   * {@link EventStatus#PENDING_REVIEW} (REQ-021 / Corner Case #14). Validates status, event
   * configuration, and active rule rates completely BEFORE mutating snapshots or status.
   *
   * @param activeRule current global platform rule
   */
  public void submitForReview(PlatformRule activeRule) {
    requireNonNull(activeRule, "activeRule");
    if (!canTransitTo(EventStatus.PENDING_REVIEW)) {
      throw new InvalidStateTransitionException(
          "Cannot submit event for review from status " + this.status);
    }
    BigDecimal commission = activeRule.getCommissionRate();
    BigDecimal delayRate = activeRule.getDelayPenaltyRate();
    BigDecimal cancelRate = activeRule.getCancelPenaltyRate();
    validateFeeRates(commission, delayRate, cancelRate);
    validateConfiguredEventCore(
        this.eventTime,
        this.saleStartTime,
        this.price,
        this.maxCapacity,
        this.requireRealName,
        this.thirdPartyAuthApi,
        this.detail);
    this.commissionRateSnapshot = commission;
    this.delayPenaltyRateSnapshot = delayRate;
    this.cancelPenaltyRateSnapshot = cancelRate;
    this.status = EventStatus.PENDING_REVIEW;
  }

  /**
   * Evaluates whether transitioning from current EventStatus to target is legal in the lifecycle
   * state graph (REQ-021). Note: entering {@code PENDING_REVIEW} requires calling
   * {@link #submitForReview(PlatformRule)}.
   *
   * @param target desired target status
   * @return true if allowed in state graph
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
   * Transitions event status after validating lifecycle rules. Direct transitions to
   * {@link EventStatus#PENDING_REVIEW} are rejected in favor of {@link #submitForReview} so current
   * platform rates are always locked on submission/resubmission. Canceling a PUBLISHED event
   * captures {@code canceledSoldCount} and accrues cancellation breach penalty; withdrawing an
   * unpublished draft/rejected event incurs zero breach penalty.
   *
   * @param target desired target status
   */
  public void transitStatus(EventStatus target) {
    if (!canTransitTo(target)) {
      throw new InvalidStateTransitionException(
          "Illegal event state transition from " + this.status + " to " + target);
    }
    if (target == EventStatus.PENDING_REVIEW) {
      throw new RuleViolationException(
          "Use submitForReview(activeRule) to enter PENDING_REVIEW and lock current rates");
    }
    if (target == EventStatus.PUBLISHED) {
      assertConfiguredInvariants();
    }
    if (target == EventStatus.CANCELED && this.status == EventStatus.PUBLISHED) {
      Money cancelFee = computeSingleCancellationPenalty();
      Money updatedPenalty = this.accruedPenalty.add(cancelFee);
      this.canceledSoldCount = this.soldCount;
      this.canceledFromPublished = true;
      this.accruedPenalty = updatedPenalty;
    }
    this.status = target;
  }

  private void assertConfiguredInvariants() {
    validateConfiguredEventCore(
        this.eventTime,
        this.saleStartTime,
        this.price,
        this.maxCapacity,
        this.requireRealName,
        this.thirdPartyAuthApi,
        this.detail);
    validateFeeRates(
        this.commissionRateSnapshot,
        this.delayPenaltyRateSnapshot,
        this.cancelPenaltyRateSnapshot);
  }

  /**
   * Atomically postpones a PUBLISHED event to a future start time, incrementing delay count and
   * accruing the point-in-time delay penalty (so subsequent free venue expansion does not
   * retroactively inflate past penalties, REQ-009 / REQ-011).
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
    int nextDelayCount = checkedAddExact(this.eventDelayCount, 1, "eventDelayCount");
    Money delayFee = computeSingleDelayPenalty();
    Money updatedPenalty = this.accruedPenalty.add(delayFee);
    this.eventTime = newEventTime;
    this.eventDelayCount = nextDelayCount;
    this.accruedPenalty = updatedPenalty;
  }

  /**
   * Expands venue capacity on a PUBLISHED event by a positive count free of charge (REQ-011).
   *
   * @param additionalSeats strictly positive number of seats to add
   */
  public void expandMaxCapacity(int additionalSeats) {
    assertPublishedForStockAllocation("expand capacity");
    requirePositive(additionalSeats, "additionalSeats");
    this.maxCapacity = checkedAddExact(this.maxCapacity, additionalSeats, "maxCapacity");
  }

  /**
   * Reserves 1 available seat for a PENDING BUY order on a PUBLISHED event.
   */
  public void reserveOneSeat() {
    assertPublishedForStockAllocation("reserve seat");
    if (availableStock() <= 0) {
      throw new RuleViolationException("No available stock to reserve");
    }
    this.reservedCount = checkedAddExact(this.reservedCount, 1, "reservedCount");
  }

  /**
   * Releases 1 reserved seat when a PENDING BUY order expires or closes across PUBLISHED,
   * CANCELED, or FINISHED states (ensuring late timeout sweeps after event completion succeed).
   */
  public void releaseOneReservedSeat() {
    if (this.status != EventStatus.PUBLISHED
        && this.status != EventStatus.CANCELED
        && this.status != EventStatus.FINISHED) {
      throw new InvalidStateTransitionException(
          "Cannot release reserved seat when event status is " + this.status);
    }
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
    int nextSold = checkedAddExact(this.soldCount, 1, "soldCount");
    this.reservedCount = this.reservedCount - 1;
    this.soldCount = nextSold;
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
    this.soldCount = checkedAddExact(this.soldCount, 1, "soldCount");
  }

  /**
   * Releases 1 sold seat upon ticket refund or event cancellation.
   */
  public void releaseOneSoldSeat() {
    if (this.status != EventStatus.PUBLISHED && this.status != EventStatus.CANCELED) {
      throw new InvalidStateTransitionException(
          "Cannot release sold seat when event status is " + this.status);
    }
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
   * Computes the current contractual target ticket pool ({@code price * maxCapacity}).
   *
   * @return total target ticket value
   */
  public Money calculateTargetTicketPool() {
    return this.price.multiplyCount(this.maxCapacity);
  }

  /**
   * Computes a single postponement breach penalty at the current capacity. When
   * {@code delayPenaltyRateSnapshot > 0}, enforces a minimum 0.01 yuan floor so micro-priced
   * events still record a positive breach fee.
   *
   * @return single delay penalty Money
   */
  public Money computeSingleDelayPenalty() {
    if (this.delayPenaltyRateSnapshot.compareTo(BigDecimal.ZERO) == 0) {
      return Money.ZERO;
    }
    Money raw = calculateTargetTicketPool().multiplyRate(this.delayPenaltyRateSnapshot);
    return raw.isPositive() ? raw : DomainConstants.MINIMUM_CURRENCY_UNIT;
  }

  /**
   * Computes a published-event cancellation breach penalty at the current capacity, guaranteeing
   * the resulting currency amount is strictly greater than {@link #computeSingleDelayPenalty()}
   * even on micro-priced pools (REQ-010).
   *
   * @return cancellation penalty Money strictly exceeding single delay penalty
   */
  public Money computeSingleCancellationPenalty() {
    Money singleDelay = computeSingleDelayPenalty();
    Money rawCancel = calculateTargetTicketPool().multiplyRate(this.cancelPenaltyRateSnapshot);
    if (rawCancel.compareTo(singleDelay) > 0) {
      return rawCancel;
    }
    return singleDelay.add(DomainConstants.MINIMUM_CURRENCY_UNIT);
  }

  /**
   * Returns cumulative breach penalties accrued across published postponements and published
   * cancellation (zero for unpublished draft withdrawals, unaffected by later free expansions).
   *
   * @return accrued breach penalty Money
   */
  public Money calculateTriggeredPenalty() {
    return this.accruedPenalty;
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

  public boolean isCanceledFromPublished() {
    return canceledFromPublished;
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
