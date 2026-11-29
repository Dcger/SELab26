package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.normalizeHttpsEndpoint;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.validateConfiguredEventCore;

import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Validated command encapsulating parameters for creating or updating an event draft (REQ-003).
 * Uses static factories and {@link Builder} to avoid long parameter lists and delegate to shared
 * {@link com.courseproj.ticketing.model.DomainPreconditions} guards.
 */
public final class EventDraftCommand {
  private final String title;
  private final LocalDateTime eventTime;
  private final LocalDateTime saleStartTime;
  private final Money price;
  private final int maxCapacity;
  private final boolean requireRealName;
  private final String thirdPartyAuthApi;
  private final EventDetail detail;

  private EventDraftCommand(Builder builder) {
    this.title = requireNonBlank(builder.title, "title");
    validateConfiguredEventCore(
        builder.eventTime,
        builder.saleStartTime,
        builder.price,
        builder.maxCapacity,
        builder.requireRealName,
        builder.thirdPartyAuthApi,
        builder.detail);
    this.eventTime = builder.eventTime;
    this.saleStartTime = builder.saleStartTime;
    this.price = builder.price;
    this.maxCapacity = builder.maxCapacity;
    this.requireRealName = builder.requireRealName;
    this.thirdPartyAuthApi =
        normalizeHttpsEndpoint(
            builder.thirdPartyAuthApi, builder.requireRealName, "thirdPartyAuthApi");
    this.detail = builder.detail;
  }

  /**
   * Creates a standard event draft command without additional third-party real-name verification.
   *
   * @param title event title
   * @param eventTime scheduled event start time
   * @param saleStartTime scheduled sale opening time (strictly before eventTime)
   * @param price ticket price (> 0.00)
   * @param maxCapacity maximum ticket capacity (> 0)
   * @param detail rich media description, seat layout, and informed consent text
   * @return validated EventDraftCommand
   */
  public static EventDraftCommand standard(
      String title,
      LocalDateTime eventTime,
      LocalDateTime saleStartTime,
      Money price,
      int maxCapacity,
      EventDetail detail) {
    return builder()
        .title(title)
        .eventTime(eventTime)
        .saleStartTime(saleStartTime)
        .price(price)
        .maxCapacity(maxCapacity)
        .requireRealName(false)
        .detail(detail)
        .build();
  }

  /**
   * Creates an event draft command requiring buyer real-name verification via an HTTPS endpoint.
   *
   * @param title event title
   * @param eventTime scheduled event start time
   * @param saleStartTime scheduled sale opening time (strictly before eventTime)
   * @param price ticket price (> 0.00)
   * @param maxCapacity maximum ticket capacity (> 0)
   * @param thirdPartyAuthApi HTTPS third-party real-name verification endpoint
   * @param detail rich media description, seat layout, and informed consent text
   * @return validated EventDraftCommand
   */
  public static EventDraftCommand withRealName(
      String title,
      LocalDateTime eventTime,
      LocalDateTime saleStartTime,
      Money price,
      int maxCapacity,
      String thirdPartyAuthApi,
      EventDetail detail) {
    return builder()
        .title(title)
        .eventTime(eventTime)
        .saleStartTime(saleStartTime)
        .price(price)
        .maxCapacity(maxCapacity)
        .requireRealName(true)
        .thirdPartyAuthApi(thirdPartyAuthApi)
        .detail(detail)
        .build();
  }

  /**
   * Returns a fluent builder for constructing an {@link EventDraftCommand}.
   *
   * @return new Builder instance
   */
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

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof EventDraftCommand other)) {
      return false;
    }
    return this.maxCapacity == other.maxCapacity
        && this.requireRealName == other.requireRealName
        && Objects.equals(this.title, other.title)
        && Objects.equals(this.eventTime, other.eventTime)
        && Objects.equals(this.saleStartTime, other.saleStartTime)
        && Objects.equals(this.price, other.price)
        && Objects.equals(this.thirdPartyAuthApi, other.thirdPartyAuthApi)
        && Objects.equals(this.detail, other.detail);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        title,
        eventTime,
        saleStartTime,
        price,
        maxCapacity,
        requireRealName,
        thirdPartyAuthApi,
        detail);
  }

  /** Fluent builder for {@link EventDraftCommand}. */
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
      return new EventDraftCommand(this);
    }
  }
}
