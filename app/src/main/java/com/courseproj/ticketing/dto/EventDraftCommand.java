package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.validateConfiguredEventCore;

import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import java.time.LocalDateTime;

/**
 * Validated command encapsulating parameters for creating or updating an event draft (REQ-003).
 * Uses static factories and {@link Builder} to avoid long parameter lists and delegate to shared
 * {@link com.courseproj.ticketing.model.DomainPreconditions} guards.
 */
public record EventDraftCommand(
    String title,
    LocalDateTime eventTime,
    LocalDateTime saleStartTime,
    Money price,
    int maxCapacity,
    boolean requireRealName,
    String thirdPartyAuthApi,
    EventDetail detail) {

  public EventDraftCommand {
    title = requireNonBlank(title, "title");
    thirdPartyAuthApi = validateConfiguredEventCore(
        eventTime,
        saleStartTime,
        price,
        maxCapacity,
        requireRealName,
        thirdPartyAuthApi,
        detail);
  }

  public static EventDraftCommand standard(
      String title,
      LocalDateTime eventTime,
      LocalDateTime saleStartTime,
      Money price,
      int maxCapacity,
      EventDetail detail) {
    return new EventDraftCommand(
        title, eventTime, saleStartTime, price, maxCapacity, false, "", detail);
  }

  public static EventDraftCommand withRealName(
      String title,
      LocalDateTime eventTime,
      LocalDateTime saleStartTime,
      Money price,
      int maxCapacity,
      String thirdPartyAuthApi,
      EventDetail detail) {
    return new EventDraftCommand(
        title, eventTime, saleStartTime, price, maxCapacity, true, thirdPartyAuthApi, detail);
  }

  public static Builder builder() {
    return new Builder();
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

  public static final class Builder {
    private String title;
    private LocalDateTime eventTime;
    private LocalDateTime saleStartTime;
    private Money price;
    private int maxCapacity;
    private boolean requireRealName;
    private String thirdPartyAuthApi;
    private EventDetail detail;

    private Builder() {}

    public Builder title(String value) {
      this.title = value;
      return this;
    }

    public Builder eventTime(LocalDateTime value) {
      this.eventTime = value;
      return this;
    }

    public Builder saleStartTime(LocalDateTime value) {
      this.saleStartTime = value;
      return this;
    }

    public Builder price(Money value) {
      this.price = value;
      return this;
    }

    public Builder maxCapacity(int value) {
      this.maxCapacity = value;
      return this;
    }

    public Builder requireRealName(boolean value) {
      this.requireRealName = value;
      return this;
    }

    public Builder thirdPartyAuthApi(String value) {
      this.thirdPartyAuthApi = value;
      return this;
    }

    public Builder detail(EventDetail value) {
      this.detail = value;
      return this;
    }

    public EventDraftCommand build() {
      return new EventDraftCommand(
          title,
          eventTime,
          saleStartTime,
          price,
          maxCapacity,
          requireRealName,
          thirdPartyAuthApi,
          detail);
    }
  }
}
