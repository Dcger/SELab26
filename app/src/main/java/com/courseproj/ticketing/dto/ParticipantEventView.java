package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.RemainingStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Desensitized event storefront view strictly omitting exact remaining ticket counts (REQ-004).
 * Instantiated exclusively via {@link #fromEvent(Event)} to guarantee rate snapshot and status
 * fidelity.
 */
public final class ParticipantEventView {
  private final String eventId;
  private final String title;
  private final LocalDateTime eventTime;
  private final LocalDateTime saleStartTime;
  private final Money price;
  private final RemainingStatus remainingStatus;
  private final boolean delayed;
  private final boolean requireRealName;
  private final BigDecimal displayedCommissionRate;
  private final BigDecimal displayedCancelPenaltyRate;
  private final EventDetail detail;

  private ParticipantEventView(Event event) {
    EventStatus status = event.getStatus();
    if (status != EventStatus.PUBLISHED && status != EventStatus.FINISHED) {
      throw new InvalidStateTransitionException(
          "Cannot project unpublished or canceled event into participant view; status: " + status);
    }
    this.eventId = requireNonBlank(event.getEventId(), "eventId");
    this.title = requireNonBlank(event.getTitle(), "title");
    this.eventTime = requireNonNull(event.getEventTime(), "eventTime");
    this.saleStartTime = requireNonNull(event.getSaleStartTime(), "saleStartTime");
    Money candidatePrice = requireNonNull(event.getPrice(), "price");
    if (!candidatePrice.isPositive()) {
      throw new ValidationException("Participant view event price must be strictly positive");
    }
    this.price = candidatePrice;
    this.remainingStatus = requireNonNull(event.getRemainingStatus(), "remainingStatus");
    this.delayed = event.isDelayed();
    this.requireRealName = event.isRequireRealName();
    this.displayedCommissionRate =
        requireNonNull(event.getCommissionRateSnapshot(), "commissionRateSnapshot");
    this.displayedCancelPenaltyRate =
        requireNonNull(event.getCancelPenaltyRateSnapshot(), "cancelPenaltyRateSnapshot");
    this.detail = requireNonNull(event.getDetail(), "detail");
    this.detail.validateContent();
  }

  /**
   * Projects a {@code PUBLISHED} or {@code FINISHED} {@link Event} aggregate into a desensitized
   * participant storefront view. Exact stock numbers (maxCapacity, soldCount, reservedCount) are
   * strictly stripped, and unpublished/canceled events are rejected.
   *
   * @param event source event aggregate
   * @return desensitized ParticipantEventView
   */
  public static ParticipantEventView fromEvent(Event event) {
    return new ParticipantEventView(requireNonNull(event, "event"));
  }

  public String getEventId() {
    return eventId;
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

  public RemainingStatus getRemainingStatus() {
    return remainingStatus;
  }

  public boolean isDelayed() {
    return delayed;
  }

  public boolean isRequireRealName() {
    return requireRealName;
  }

  public EventDetail getDetail() {
    return detail;
  }

  /**
   * Exposes platform commission rate snapshot for transparent checkout display (REQ-014).
   *
   * @return commission rate snapshot
   */
  public BigDecimal getDisplayedCommissionRate() {
    return displayedCommissionRate;
  }

  /**
   * Exposes cancellation penalty rate snapshot for transparent checkout display (REQ-014).
   *
   * @return cancellation penalty rate snapshot
   */
  public BigDecimal getDisplayedCancelPenaltyRate() {
    return displayedCancelPenaltyRate;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof ParticipantEventView other)) {
      return false;
    }
    return this.delayed == other.delayed
        && this.requireRealName == other.requireRealName
        && Objects.equals(this.eventId, other.eventId)
        && Objects.equals(this.title, other.title)
        && Objects.equals(this.eventTime, other.eventTime)
        && Objects.equals(this.saleStartTime, other.saleStartTime)
        && Objects.equals(this.price, other.price)
        && this.remainingStatus == other.remainingStatus
        && this.displayedCommissionRate.compareTo(other.displayedCommissionRate) == 0
        && this.displayedCancelPenaltyRate.compareTo(other.displayedCancelPenaltyRate) == 0
        && Objects.equals(this.detail, other.detail);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        eventId,
        title,
        eventTime,
        saleStartTime,
        price,
        remainingStatus,
        delayed,
        requireRealName,
        displayedCommissionRate.stripTrailingZeros(),
        displayedCancelPenaltyRate.stripTrailingZeros(),
        detail);
  }
}
