package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.normalizeHttpsEndpoint;
import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNegative;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;
import static com.courseproj.ticketing.model.DomainPreconditions.validateConfiguredEventCore;
import static com.courseproj.ticketing.model.DomainPreconditions.validateFeeRates;

import com.courseproj.ticketing.exception.ValidationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Validated immutable persistence snapshot for atomically rehydrating an {@link Event} without
 * temporal coupling, cross-status dirty counters, or 32-bit integer addition overflow.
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
  private final boolean canceledFromPublished;
  private final Money accruedPenalty;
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
    this.price = builder.price == null ? Money.ZERO : builder.price;
    if (this.price.isNegative()) {
      throw new ValidationException("Persisted event price must not be negative");
    }
    this.accruedPenalty = builder.accruedPenalty == null ? Money.ZERO : builder.accruedPenalty;
    if (this.accruedPenalty.isNegative()) {
      throw new ValidationException("Persisted accruedPenalty must not be negative");
    }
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
    this.canceledFromPublished = builder.canceledFromPublished;
    validateFeeRates(
        builder.commissionRateSnapshot,
        builder.delayPenaltyRateSnapshot,
        builder.cancelPenaltyRateSnapshot);
    this.commissionRateSnapshot = builder.commissionRateSnapshot;
    this.delayPenaltyRateSnapshot = builder.delayPenaltyRateSnapshot;
    this.cancelPenaltyRateSnapshot = builder.cancelPenaltyRateSnapshot;
    this.eventTime = builder.eventTime;
    this.saleStartTime = builder.saleStartTime;
    this.requireRealName = builder.requireRealName;
    this.thirdPartyAuthApi =
        normalizeHttpsEndpoint(
            builder.thirdPartyAuthApi, this.requireRealName, "thirdPartyAuthApi");
    this.detail = builder.detail;
    verifyCrossStatusInvariants(optionalTrimmed(builder.thirdPartyAuthApi));
  }

  private void verifyCrossStatusInvariants(String rawAuthInput) {
    if (isNeverPublishedState()) {
      verifyZeroPublishedActivity();
    }
    if (this.status == EventStatus.PUBLISHED || this.status == EventStatus.FINISHED) {
      verifyNoCancellationMarkers();
    }
    if (this.eventDelayCount == 0 && !this.canceledFromPublished && !this.accruedPenalty.isZero()) {
      throw new ValidationException(
          "accruedPenalty must be zero when event was neither delayed nor canceled after publish");
    }
    if (requiresFullConfiguration(rawAuthInput)) {
      validateConfiguredEventCore(
          this.eventTime,
          this.saleStartTime,
          this.price,
          this.maxCapacity,
          this.requireRealName,
          this.thirdPartyAuthApi,
          this.detail);
    }
  }

  private boolean isNeverPublishedState() {
    return this.status == EventStatus.DRAFT
        || this.status == EventStatus.PENDING_REVIEW
        || this.status == EventStatus.REJECTED
        || (this.status == EventStatus.CANCELED && !this.canceledFromPublished);
  }

  private void verifyZeroPublishedActivity() {
    boolean hasCounters =
        this.soldCount != 0
            || this.reservedCount != 0
            || this.eventDelayCount != 0
            || this.canceledSoldCount != 0;
    if (hasCounters || this.canceledFromPublished || !this.accruedPenalty.isZero()) {
      throw new ValidationException(
          "Unpublished event in status "
              + this.status
              + " cannot carry sold/reserved/delay/cancellation counters or penalties");
    }
  }

  private void verifyNoCancellationMarkers() {
    if (this.canceledSoldCount != 0 || this.canceledFromPublished) {
      throw new ValidationException(
          "Non-canceled event in status " + this.status + " cannot carry cancellation markers");
    }
  }

  private boolean requiresFullConfiguration(String rawAuthInput) {
    if (this.status != EventStatus.DRAFT && this.status != EventStatus.CANCELED) {
      return true;
    }
    return this.canceledFromPublished || hasAnyConfiguredAttribute(rawAuthInput);
  }

  private boolean hasAnyConfiguredAttribute(String rawAuthInput) {
    boolean hasScheduleOrDetail =
        this.eventTime != null || this.saleStartTime != null || this.detail != null;
    boolean hasPricingOrAuth =
        this.maxCapacity > 0
            || !this.price.isZero()
            || this.requireRealName
            || !rawAuthInput.isEmpty();
    return hasScheduleOrDetail || hasPricingOrAuth;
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

  public boolean isCanceledFromPublished() {
    return canceledFromPublished;
  }

  public Money getAccruedPenalty() {
    return accruedPenalty;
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

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof EventSnapshot other)) {
      return false;
    }
    return hasSameMetadata(other) && hasSameCounters(other) && hasSameRatesAndDetail(other);
  }

  private boolean hasSameMetadata(EventSnapshot other) {
    return Objects.equals(this.eventId, other.eventId)
        && Objects.equals(this.organizerId, other.organizerId)
        && Objects.equals(this.title, other.title)
        && Objects.equals(this.eventTime, other.eventTime)
        && Objects.equals(this.saleStartTime, other.saleStartTime)
        && Objects.equals(this.price, other.price)
        && this.status == other.status;
  }

  private boolean hasSameCounters(EventSnapshot other) {
    return this.maxCapacity == other.maxCapacity
        && this.soldCount == other.soldCount
        && this.reservedCount == other.reservedCount
        && this.eventDelayCount == other.eventDelayCount
        && this.canceledSoldCount == other.canceledSoldCount
        && this.canceledFromPublished == other.canceledFromPublished
        && Objects.equals(this.accruedPenalty, other.accruedPenalty);
  }

  private boolean hasSameRatesAndDetail(EventSnapshot other) {
    return this.requireRealName == other.requireRealName
        && Objects.equals(this.thirdPartyAuthApi, other.thirdPartyAuthApi)
        && this.commissionRateSnapshot.compareTo(other.commissionRateSnapshot) == 0
        && this.delayPenaltyRateSnapshot.compareTo(other.delayPenaltyRateSnapshot) == 0
        && this.cancelPenaltyRateSnapshot.compareTo(other.cancelPenaltyRateSnapshot) == 0
        && Objects.equals(this.detail, other.detail);
  }

  @Override
  public int hashCode() {
    return Objects.hash(
        eventId,
        organizerId,
        title,
        eventTime,
        saleStartTime,
        price,
        maxCapacity,
        soldCount,
        reservedCount,
        status,
        eventDelayCount,
        canceledSoldCount,
        canceledFromPublished,
        accruedPenalty,
        requireRealName,
        thirdPartyAuthApi,
        commissionRateSnapshot.stripTrailingZeros(),
        delayPenaltyRateSnapshot.stripTrailingZeros(),
        cancelPenaltyRateSnapshot.stripTrailingZeros(),
        detail);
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
    private boolean canceledFromPublished;
    private Money accruedPenalty = Money.ZERO;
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

    public Builder canceledFromPublished(boolean value) {
      this.canceledFromPublished = value;
      return this;
    }

    public Builder accruedPenalty(Money value) {
      this.accruedPenalty = value;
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
