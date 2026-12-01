package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.normalizeHttpsEndpoint;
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
public record EventSnapshot(
    String eventId, String organizerId, EventStatus status, Schedule schedule,
    Inventory inventory, Penalties penalties, FeeRates rates) {

  public record Schedule(
      String title, LocalDateTime eventTime, LocalDateTime saleStartTime, Money price,
      boolean requireRealName, String thirdPartyAuthApi, EventDetail detail) {
    public Schedule {
      title = requireNonBlank(title, "title");
      price = nonNegativeAmount(price, "price");
      thirdPartyAuthApi =
          normalizeHttpsEndpoint(thirdPartyAuthApi, requireRealName, "thirdPartyAuthApi");
    }

    boolean hasConfiguration() {
      return eventTime != null || saleStartTime != null || detail != null || !price.isZero()
          || requireRealName || !thirdPartyAuthApi.isEmpty();
    }
  }

  public record Inventory(int maxCapacity, int soldCount, int reservedCount) {
    public Inventory {
      requireNonNegative(maxCapacity, "maxCapacity");
      requireNonNegative(soldCount, "soldCount");
      requireNonNegative(reservedCount, "reservedCount");
      if ((long) soldCount + reservedCount > maxCapacity) {
        throw new ValidationException("Committed seats exceed maxCapacity");
      }
    }
  }

  public record Penalties(
      int eventDelayCount, int canceledSoldCount,
      boolean canceledFromPublished, Money accruedPenalty) {
    public Penalties {
      requireNonNegative(eventDelayCount, "eventDelayCount");
      requireNonNegative(canceledSoldCount, "canceledSoldCount");
      accruedPenalty = nonNegativeAmount(accruedPenalty, "accruedPenalty");
      if (eventDelayCount == 0 && !canceledFromPublished && !accruedPenalty.isZero()) {
        throw new ValidationException("Penalty requires a delay or a published cancellation");
      }
    }
  }

  public record FeeRates(BigDecimal commission, BigDecimal delay, BigDecimal cancel) {
    public FeeRates {
      validateFeeRates(commission, delay, cancel);
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof FeeRates rates && commission.compareTo(rates.commission) == 0
          && delay.compareTo(rates.delay) == 0 && cancel.compareTo(rates.cancel) == 0;
    }

    @Override
    public int hashCode() {
      return Objects.hash(commission.stripTrailingZeros(), delay.stripTrailingZeros(),
          cancel.stripTrailingZeros());
    }
  }

  public EventSnapshot {
    eventId = requireNonBlank(eventId, "eventId");
    organizerId = requireNonBlank(organizerId, "organizerId");
    requireNonNull(status, "status");
    requireNonNull(schedule, "schedule");
    requireNonNull(inventory, "inventory");
    requireNonNull(penalties, "penalties");
    requireNonNull(rates, "rates");
    boolean publishedCancellation =
        status == EventStatus.CANCELED && penalties.canceledFromPublished;
    validateActivity(status, inventory, penalties, publishedCancellation);
    if ((status != EventStatus.DRAFT && status != EventStatus.CANCELED) || publishedCancellation
        || schedule.hasConfiguration() || inventory.maxCapacity > 0) {
      validateConfiguredEventCore(schedule.eventTime, schedule.saleStartTime, schedule.price,
          inventory.maxCapacity, schedule.requireRealName, schedule.thirdPartyAuthApi,
          schedule.detail);
    }
  }

  private static void validateActivity(
      EventStatus status, Inventory inventory, Penalties penalties, boolean publishedCancellation) {
    if (penalties.canceledSoldCount > inventory.maxCapacity) {
      throw new ValidationException("Canceled sales exceed capacity");
    }
    if (publishedCancellation && inventory.soldCount > penalties.canceledSoldCount) {
      throw new ValidationException(
          "Remaining soldCount on canceled event cannot exceed canceledSoldCount");
    }
    boolean published = status == EventStatus.PUBLISHED || status == EventStatus.FINISHED;
    if (!published && !publishedCancellation
        && (inventory.soldCount != 0 || inventory.reservedCount != 0
            || penalties.eventDelayCount != 0)) {
      throw new ValidationException("Unpublished event cannot carry sales, reservations or delays");
    }
    if (!publishedCancellation
        && (penalties.canceledSoldCount != 0 || penalties.canceledFromPublished)) {
      throw new ValidationException("Cancellation markers require a published cancellation");
    }
  }

  private static Money nonNegativeAmount(Money amount, String name) {
    if (amount == null) {
      return Money.ZERO;
    }
    if (amount.isNegative()) {
      throw new ValidationException(name + " must not be negative");
    }
    return amount;
  }

  public static Builder builder() {
    return new Builder();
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
      return new EventSnapshot(
          eventId, organizerId, status,
          new Schedule(title, eventTime, saleStartTime, price, requireRealName, thirdPartyAuthApi,
              detail),
          new Inventory(maxCapacity, soldCount, reservedCount),
          new Penalties(eventDelayCount, canceledSoldCount, canceledFromPublished, accruedPenalty),
          new FeeRates(
              commissionRateSnapshot, delayPenaltyRateSnapshot, cancelPenaltyRateSnapshot));
    }
  }
}
