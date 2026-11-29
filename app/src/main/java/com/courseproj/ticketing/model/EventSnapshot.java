package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireHttpsEndpoint;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNegative;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.requirePositive;
import static com.courseproj.ticketing.model.DomainPreconditions.validateFeeRates;

import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Validated immutable persistence snapshot for atomically rehydrating an {@link Event} without
 * temporal coupling or 32-bit integer addition overflow.
 */
public final class EventSnapshot {
  private final String eventId;
  private final String organizerId;
  private final String title;
  private final LocalDateTime eventTime;
  private final LocalDateTime saleStartTime;
  private final Money price;
  private final int maxCapacity;
  private final int soldCount;
  private final int reservedCount;
  private final EventStatus status;
  private final int eventDelayCount;
  private final int canceledSoldCount;
  private final boolean requireRealName;
  private final String thirdPartyAuthApi;
  private final BigDecimal commissionRateSnapshot;
  private final BigDecimal delayPenaltyRateSnapshot;
  private final BigDecimal cancelPenaltyRateSnapshot;
  private final EventDetail detail;

  private EventSnapshot(Builder builder) {
    this.eventId = requireNonBlank(builder.eventId, "eventId");
    this.organizerId = requireNonBlank(builder.organizerId, "organizerId");
    this.title = requireNonBlank(builder.title, "title");
    this.status = requireNonNull(builder.status, "status");
    this.maxCapacity = requireNonNegative(builder.maxCapacity, "maxCapacity");
    this.soldCount = requireNonNegative(builder.soldCount, "soldCount");
    this.reservedCount = requireNonNegative(builder.reservedCount, "reservedCount");
    long committed = (long) this.soldCount + (long) this.reservedCount;
    if (committed > (long) this.maxCapacity) {
      throw new ValidationException("Persisted soldCount + reservedCount exceeds maxCapacity");
    }
    this.eventDelayCount = requireNonNegative(builder.eventDelayCount, "eventDelayCount");
    this.canceledSoldCount = requireNonNegative(builder.canceledSoldCount, "canceledSoldCount");
    if (this.canceledSoldCount > this.maxCapacity) {
      throw new ValidationException("Persisted canceledSoldCount exceeds maxCapacity");
    }
    validateFeeRates(
        builder.commissionRateSnapshot,
        builder.delayPenaltyRateSnapshot,
        builder.cancelPenaltyRateSnapshot);
    this.commissionRateSnapshot = builder.commissionRateSnapshot;
    this.delayPenaltyRateSnapshot = builder.delayPenaltyRateSnapshot;
    this.cancelPenaltyRateSnapshot = builder.cancelPenaltyRateSnapshot;
    this.eventTime = builder.eventTime;
    this.saleStartTime = builder.saleStartTime;
    this.price = builder.price == null ? Money.ZERO : builder.price;
    this.requireRealName = builder.requireRealName;
    String rawAuth = optionalTrimmed(builder.thirdPartyAuthApi);
    if (this.requireRealName) {
      this.thirdPartyAuthApi = requireHttpsEndpoint(rawAuth, "thirdPartyAuthApi");
    } else {
      this.thirdPartyAuthApi = rawAuth.isEmpty() ? "" : requireHttpsEndpoint(rawAuth, "authApi");
    }
    this.detail = builder.detail;
    if (this.status != EventStatus.DRAFT || this.maxCapacity > 0) {
      verifyConfiguredState();
    }
  }

  private void verifyConfiguredState() {
    requirePositive(this.maxCapacity, "maxCapacity");
    requireNonNull(this.eventTime, "eventTime");
    requireNonNull(this.saleStartTime, "saleStartTime");
    if (!this.saleStartTime.isBefore(this.eventTime)) {
      throw new ValidationException("Persisted saleStartTime must be strictly before eventTime");
    }
    if (!this.price.isPositive()) {
      throw new ValidationException("Persisted price must be strictly positive");
    }
    requireNonNull(this.detail, "detail").validateContent();
  }

  /**
   * Returns a fluent builder for constructing a validated {@link EventSnapshot}.
   *
   * @return new Builder instance
   */
  public static Builder builder() {
    return new Builder();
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

  public int getEventDelayCount() {
    return eventDelayCount;
  }

  public int getCanceledSoldCount() {
    return canceledSoldCount;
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

  /** Fluent builder for {@link EventSnapshot}. */
  public static final class Builder {
    private String eventId;
    private String organizerId;
    private String title;
    private LocalDateTime eventTime;
    private LocalDateTime saleStartTime;
    private Money price = Money.ZERO;
    private int maxCapacity;
    private int soldCount;
    private int reservedCount;
    private EventStatus status = EventStatus.DRAFT;
    private int eventDelayCount;
    private int canceledSoldCount;
    private boolean requireRealName;
    private String thirdPartyAuthApi = "";
    private BigDecimal commissionRateSnapshot = DomainConstants.DEFAULT_COMMISSION_RATE;
    private BigDecimal delayPenaltyRateSnapshot = DomainConstants.DEFAULT_DELAY_PENALTY_RATE;
    private BigDecimal cancelPenaltyRateSnapshot = DomainConstants.DEFAULT_CANCEL_PENALTY_RATE;
    private EventDetail detail;

    private Builder() {}

    public Builder eventId(String value) {
      this.eventId = value;
      return this;
    }

    public Builder organizerId(String value) {
      this.organizerId = value;
      return this;
    }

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

    public Builder soldCount(int value) {
      this.soldCount = value;
      return this;
    }

    public Builder reservedCount(int value) {
      this.reservedCount = value;
      return this;
    }

    public Builder status(EventStatus value) {
      this.status = value;
      return this;
    }

    public Builder eventDelayCount(int value) {
      this.eventDelayCount = value;
      return this;
    }

    public Builder canceledSoldCount(int value) {
      this.canceledSoldCount = value;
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

    public Builder rateSnapshots(
        BigDecimal commission, BigDecimal delayPenalty, BigDecimal cancelPenalty) {
      this.commissionRateSnapshot = commission;
      this.delayPenaltyRateSnapshot = delayPenalty;
      this.cancelPenaltyRateSnapshot = cancelPenalty;
      return this;
    }

    public Builder detail(EventDetail value) {
      this.detail = value;
      return this;
    }

    public EventSnapshot build() {
      return new EventSnapshot(this);
    }
  }
}
