package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.RemainingStatus;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Desensitized event storefront view strictly omitting exact remaining ticket counts (REQ-004).
 */
public class ParticipantEventView {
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

  /**
   * Constructs a participant-safe event view containing only desensitized availability status.
   *
   * @param eventId event identifier
   * @param title event title
   * @param eventTime scheduled event start time
   * @param saleStartTime scheduled sale opening time
   * @param price fixed ticket price
   * @param remainingStatus desensitized AMPLE / TIGHT / SOLD_OUT label
   * @param requireRealName whether real-name verification is required upon purchase/waitlist
   * @param detail presentation content and informed consent text
   */
  public ParticipantEventView(
      String eventId,
      String title,
      LocalDateTime eventTime,
      LocalDateTime saleStartTime,
      Money price,
      RemainingStatus remainingStatus,
      boolean requireRealName,
      EventDetail detail) {
    validateCoreFields(eventId, title, eventTime, saleStartTime, price, remainingStatus, detail);
    this.eventId = eventId.trim();
    this.title = title.trim();
    this.eventTime = eventTime;
    this.saleStartTime = saleStartTime;
    this.price = price;
    this.remainingStatus = remainingStatus;
    this.delayed = false;
    this.requireRealName = requireRealName;
    this.displayedCommissionRate = DomainConstants.DEFAULT_COMMISSION_RATE;
    this.displayedCancelPenaltyRate = DomainConstants.DEFAULT_CANCEL_PENALTY_RATE;
    this.detail = detail;
  }

  private ParticipantEventView(Event event) {
    RemainingStatus computedStatus = event.getRemainingStatus();
    validateCoreFields(
        event.getEventId(),
        event.getTitle(),
        event.getEventTime(),
        event.getSaleStartTime(),
        event.getPrice(),
        computedStatus,
        event.getDetail());
    this.eventId = event.getEventId();
    this.title = event.getTitle();
    this.eventTime = event.getEventTime();
    this.saleStartTime = event.getSaleStartTime();
    this.price = event.getPrice();
    this.remainingStatus = computedStatus;
    this.delayed = event.isDelayed();
    this.requireRealName = event.isRequireRealName();
    this.displayedCommissionRate = event.getCommissionRateSnapshot();
    this.displayedCancelPenaltyRate = event.getCancelPenaltyRateSnapshot();
    this.detail = event.getDetail();
  }

  private static void validateCoreFields(
      String eventId,
      String title,
      LocalDateTime eventTime,
      LocalDateTime saleStartTime,
      Money price,
      RemainingStatus remainingStatus,
      EventDetail detail) {
    requireNonBlank(eventId, "eventId");
    requireNonBlank(title, "title");
    requireNonNull(eventTime, "eventTime");
    requireNonNull(saleStartTime, "saleStartTime");
    requireNonNull(price, "price");
    requireNonNull(remainingStatus, "remainingStatus");
    requireNonNull(detail, "detail");
  }

  /**
   * Projects an {@link Event} aggregate into a desensitized participant storefront view.
   * Exact stock numbers (maxCapacity, soldCount, reservedCount) are strictly stripped.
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
}
