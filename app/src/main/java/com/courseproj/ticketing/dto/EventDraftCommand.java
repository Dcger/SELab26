package com.courseproj.ticketing.dto;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireHttpsEndpoint;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.requirePositive;

import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import java.time.LocalDateTime;

/**
 * Validated command encapsulating parameters for creating or updating an event draft (REQ-003).
 * Uses static factories and {@link Builder} to avoid long parameter lists and serve as the single
 * source of truth for draft schedule/pricing/real-name validation.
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
    this.eventTime = requireNonNull(builder.eventTime, "eventTime");
    this.saleStartTime = requireNonNull(builder.saleStartTime, "saleStartTime");
    if (!this.saleStartTime.isBefore(this.eventTime)) {
      throw new ValidationException("saleStartTime must be strictly before eventTime");
    }
    Money candidatePrice = requireNonNull(builder.price, "price");
    if (!candidatePrice.isPositive()) {
      throw new ValidationException("Ticket price must be strictly positive");
    }
    this.price = candidatePrice;
    this.maxCapacity = requirePositive(builder.maxCapacity, "maxCapacity");
    this.requireRealName = builder.requireRealName;
    String rawEndpoint = optionalTrimmed(builder.thirdPartyAuthApi);
    if (this.requireRealName) {
      this.thirdPartyAuthApi = requireHttpsEndpoint(rawEndpoint, "thirdPartyAuthApi");
    } else if (!rawEndpoint.isEmpty()) {
      this.thirdPartyAuthApi = requireHttpsEndpoint(rawEndpoint, "thirdPartyAuthApi");
    } else {
      this.thirdPartyAuthApi = "";
    }
    this.detail = requireNonNull(builder.detail, "detail");
    this.detail.validateContent();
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
