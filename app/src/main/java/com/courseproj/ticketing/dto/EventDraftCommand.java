package com.courseproj.ticketing.dto;

import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import java.time.LocalDateTime;

/**
 * Command object encapsulating parameters for creating or updating an event draft (REQ-003).
 */
public class EventDraftCommand {
  private final String title;
  private final LocalDateTime eventTime;
  private final LocalDateTime saleStartTime;
  private final Money price;
  private final int maxCapacity;
  private final boolean requireRealName;
  private final String thirdPartyAuthApi;
  private final EventDetail detail;

  /**
   * Constructs an event draft creation/update command.
   *
   * @param title event title
   * @param eventTime scheduled event start date-time
   * @param saleStartTime ticket sale opening date-time (must be <= eventTime)
   * @param price ticket price (> 0.00)
   * @param maxCapacity maximum ticket capacity (> 0)
   * @param requireRealName whether buyer must pass additional real-name API check
   * @param thirdPartyAuthApi organizer-supplied third-party verification endpoint
   * @param detail rich media description, seat layout, and informed consent text
   */
  public EventDraftCommand(
      String title,
      LocalDateTime eventTime,
      LocalDateTime saleStartTime,
      Money price,
      int maxCapacity,
      boolean requireRealName,
      String thirdPartyAuthApi,
      EventDetail detail) {
    this.title = title;
    this.eventTime = eventTime;
    this.saleStartTime = saleStartTime;
    this.price = price;
    this.maxCapacity = maxCapacity;
    this.requireRealName = requireRealName;
    this.thirdPartyAuthApi = thirdPartyAuthApi;
    this.detail = detail;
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

  public int getMaxCapacity() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public boolean isRequireRealName() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getThirdPartyAuthApi() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public EventDetail getDetail() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
