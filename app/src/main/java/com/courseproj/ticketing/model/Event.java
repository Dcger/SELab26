package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Core event aggregate root managing capacity, reservation counters, status, and rule snapshots.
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
  private boolean delayed;
  private boolean requireRealName;
  private String thirdPartyAuthApi;
  private BigDecimal commissionRateSnapshot;
  private BigDecimal delayPenaltyRateSnapshot;
  private BigDecimal cancelPenaltyRateSnapshot;
  private EventDetail detail;

  /**
   * Creates an event aggregate in DRAFT state with zero sold/reserved counters.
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
    this.commissionRateSnapshot = DomainConstants.DEFAULT_COMMISSION_RATE;
    this.delayPenaltyRateSnapshot = DomainConstants.DEFAULT_DELAY_PENALTY_RATE;
    this.cancelPenaltyRateSnapshot = DomainConstants.DEFAULT_CANCEL_PENALTY_RATE;
  }

  /**
   * Applies and validates editable draft configuration fields (REQ-003 / REQ-009).
   * Rejects price changes on PUBLISHED events and capacity reductions below committed seats.
   *
   * @param newTitle event title
   * @param newEventTime scheduled event start time
   * @param newSaleStartTime scheduled sale opening time
   * @param newPrice ticket price (> 0.00)
   * @param newMaxCapacity maximum ticket capacity (> 0)
   * @param newRequireRealName whether third-party real-name verification is required
   * @param newThirdPartyAuthApi third-party real-name API endpoint if required
   * @param newDetail presentation content and informed consent notice
   */
  public void applyDraftConfiguration(
      String newTitle,
      LocalDateTime newEventTime,
      LocalDateTime newSaleStartTime,
      Money newPrice,
      int newMaxCapacity,
      boolean newRequireRealName,
      String newThirdPartyAuthApi,
      EventDetail newDetail) {
    if (this.status != EventStatus.DRAFT && this.status != EventStatus.REJECTED) {
      throw new RuleViolationException(
          "Cannot modify full draft configuration in status " + this.status);
    }
    String cleanTitle = requireNonBlank(newTitle, "title");
    validateScheduleAndPricing(newEventTime, newSaleStartTime, newPrice, newMaxCapacity);
    if (newMaxCapacity < this.soldCount + this.reservedCount) {
      throw new RuleViolationException("Cannot reduce capacity below committed tickets");
    }
    String cleanAuthApi = newThirdPartyAuthApi == null ? "" : newThirdPartyAuthApi.trim();
    if (newRequireRealName && cleanAuthApi.isEmpty()) {
      throw new ValidationException("thirdPartyAuthApi is required when requireRealName is true");
    }
    if (newDetail == null) {
      throw new ValidationException("EventDetail must not be null");
    }
    newDetail.validateContent();
    this.title = cleanTitle;
    this.eventTime = newEventTime;
    this.saleStartTime = newSaleStartTime;
    this.price = newPrice;
    this.maxCapacity = newMaxCapacity;
    this.requireRealName = newRequireRealName;
    this.thirdPartyAuthApi = cleanAuthApi;
    this.detail = newDetail;
  }

  private static void validateScheduleAndPricing(
      LocalDateTime candidateEventTime,
      LocalDateTime candidateSaleStart,
      Money candidatePrice,
      int candidateCapacity) {
    if (candidateEventTime == null || candidateSaleStart == null) {
      throw new ValidationException("eventTime and saleStartTime must not be null");
    }
    if (candidateSaleStart.isAfter(candidateEventTime)) {
      throw new ValidationException("saleStartTime must not be after eventTime");
    }
    if (candidatePrice == null || !candidatePrice.isPositive()) {
      throw new ValidationException("Ticket price must be strictly positive");
    }
    if (candidateCapacity <= 0) {
      throw new ValidationException("maxCapacity must be strictly positive");
    }
  }

  /**
   * Locks platform commission and penalty rate snapshots onto this event upon review submission.
   *
   * @param commissionRate platform commission ratio snapshot
   * @param delayPenaltyRate delay penalty ratio snapshot
   * @param cancelPenaltyRate cancellation penalty ratio snapshot
   */
  public void lockRateSnapshots(
      BigDecimal commissionRate,
      BigDecimal delayPenaltyRate,
      BigDecimal cancelPenaltyRate) {
    if (commissionRate == null || delayPenaltyRate == null || cancelPenaltyRate == null) {
      throw new ValidationException("Rate snapshots must not be null");
    }
    this.commissionRateSnapshot = commissionRate;
    this.delayPenaltyRateSnapshot = delayPenaltyRate;
    this.cancelPenaltyRateSnapshot = cancelPenaltyRate;
  }

  /**
   * Restores persisted counters, status, and delayed flag when hydrating from storage.
   *
   * @param persistedSoldCount persisted sold ticket count
   * @param persistedReservedCount persisted reserved seat count
   * @param persistedStatus persisted event lifecycle status
   * @param persistedDelayed persisted delayed flag
   */
  public void restoreState(
      int persistedSoldCount,
      int persistedReservedCount,
      EventStatus persistedStatus,
      boolean persistedDelayed) {
    if (persistedSoldCount < 0 || persistedReservedCount < 0) {
      throw new ValidationException("Persisted ticket counters must not be negative");
    }
    if (persistedSoldCount + persistedReservedCount > this.maxCapacity && this.maxCapacity > 0) {
      throw new ValidationException("Persisted sold + reserved exceeds maxCapacity");
    }
    if (persistedStatus == null) {
      throw new ValidationException("Persisted status must not be null");
    }
    this.soldCount = persistedSoldCount;
    this.reservedCount = persistedReservedCount;
    this.status = persistedStatus;
    this.delayed = persistedDelayed;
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
      validateScheduleAndPricing(this.eventTime, this.saleStartTime, this.price, this.maxCapacity);
      if (this.detail == null) {
        throw new ValidationException("EventDetail must be configured before submission");
      }
      this.detail.validateContent();
    }
    this.status = target;
  }

  /**
   * Postpones a PUBLISHED event to a future start time without altering price (REQ-009).
   *
   * @param newEventTime new future start timestamp
   * @param now current reference timestamp
   */
  public void postponeTo(LocalDateTime newEventTime, LocalDateTime now) {
    if (this.status != EventStatus.PUBLISHED) {
      throw new InvalidStateTransitionException(
          "Only PUBLISHED events can be postponed; current: " + this.status);
    }
    if (newEventTime == null || now == null) {
      throw new ValidationException("newEventTime and now must not be null");
    }
    if (!newEventTime.isAfter(now)) {
      throw new ValidationException("Postponed eventTime must be strictly in the future");
    }
    if (!newEventTime.isAfter(this.eventTime)) {
      throw new ValidationException("Postponed eventTime must be later than original eventTime");
    }
    this.eventTime = newEventTime;
    this.delayed = true;
  }

  /**
   * Expands venue capacity on a PUBLISHED event by a positive count free of charge (REQ-011).
   *
   * @param additionalSeats strictly positive number of seats to add
   */
  public void expandMaxCapacity(int additionalSeats) {
    if (this.status != EventStatus.PUBLISHED) {
      throw new InvalidStateTransitionException(
          "Only PUBLISHED events can expand capacity; current: " + this.status);
    }
    if (additionalSeats <= 0) {
      throw new ValidationException("additionalSeats must be a positive integer");
    }
    this.maxCapacity = Math.addExact(this.maxCapacity, additionalSeats);
  }

  /**
   * Reserves 1 available seat for a PENDING BUY order.
   */
  public void reserveOneSeat() {
    if (availableStock() <= 0) {
      throw new RuleViolationException("No available stock to reserve");
    }
    this.reservedCount = this.reservedCount + 1;
  }

  /**
   * Releases 1 reserved seat when a PENDING BUY order expires or closes.
   */
  public void releaseOneReservedSeat() {
    if (this.reservedCount <= 0) {
      throw new RuleViolationException("No reserved seats to release");
    }
    this.reservedCount = this.reservedCount - 1;
  }

  /**
   * Converts 1 reserved seat into 1 sold seat upon confirmed BUY order payment.
   */
  public void confirmReservedSeatSold() {
    if (this.reservedCount <= 0) {
      throw new RuleViolationException("No reserved seat available to confirm sold");
    }
    this.reservedCount = this.reservedCount - 1;
    this.soldCount = this.soldCount + 1;
  }

  /**
   * Directly allocates 1 available seat as sold for automatic waitlist fulfillment.
   */
  public void allocateOneSeatForWaitlist() {
    if (availableStock() <= 0) {
      throw new RuleViolationException("No available stock for waitlist fulfillment");
    }
    this.soldCount = this.soldCount + 1;
  }

  /**
   * Releases 1 sold seat upon ticket refund or event cancellation.
   */
  public void releaseOneSoldSeat() {
    if (this.soldCount <= 0) {
      throw new RuleViolationException("No sold seats to release");
    }
    this.soldCount = this.soldCount - 1;
  }

  /**
   * Computes unreserved and unsold ticket stock: {@code maxCapacity - soldCount - reservedCount}.
   *
   * @return current available stock (>= 0)
   */
  public int availableStock() {
    int remaining = this.maxCapacity - this.soldCount - this.reservedCount;
    return Math.max(0, remaining);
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
    return delayed;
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
}
