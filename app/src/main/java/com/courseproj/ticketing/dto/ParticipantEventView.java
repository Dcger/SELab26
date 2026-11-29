package com.courseproj.ticketing.dto;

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
  private final boolean requireRealName;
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
    this.eventId = eventId;
    this.title = title;
    this.eventTime = eventTime;
    this.saleStartTime = saleStartTime;
    this.price = price;
    this.remainingStatus = remainingStatus;
    this.requireRealName = requireRealName;
    this.detail = detail;
  }

  public String getEventId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getTitle() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getEventTime() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getSaleStartTime() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public Money getPrice() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public RemainingStatus getRemainingStatus() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public boolean isRequireRealName() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public EventDetail getDetail() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Exposes platform commission rate snapshot for transparent checkout display (REQ-014).
   *
   * @return commission rate snapshot
   */
  public BigDecimal getDisplayedCommissionRate() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
