package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.requirePositive;

import com.courseproj.ticketing.exception.ValidationException;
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
   * Constructs and validates an event draft creation/update command.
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
    this.title = requireNonBlank(title, "title");
    this.eventTime = requireNonNull(eventTime, "eventTime");
    this.saleStartTime = requireNonNull(saleStartTime, "saleStartTime");
    if (saleStartTime.isAfter(eventTime)) {
      throw new ValidationException("saleStartTime must not be after eventTime");
    }
    if (price == null || !price.isPositive()) {
      throw new ValidationException("Ticket price must be strictly positive");
    }
    this.price = price;
    this.maxCapacity = requirePositive(maxCapacity, "maxCapacity");
    String cleanAuthApi = thirdPartyAuthApi == null ? "" : thirdPartyAuthApi.trim();
    if (requireRealName && cleanAuthApi.isEmpty()) {
      throw new ValidationException("thirdPartyAuthApi is required when requireRealName is true");
    }
    this.requireRealName = requireRealName;
    this.thirdPartyAuthApi = cleanAuthApi;
    this.detail = requireNonNull(detail, "detail");
    this.detail.validateContent();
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

  public boolean isRequireRealName() {
    return requireRealName;
  }

  public String getThirdPartyAuthApi() {
    return thirdPartyAuthApi;
  }

  public EventDetail getDetail() {
    return detail;
  }
}
