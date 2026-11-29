package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Embedded;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import java.util.Objects;

/**
 * Room SQLite table row for active and historical event aggregates (REQ-003 / REQ-015).
 */
@Entity(
    tableName = "events",
    foreignKeys = {
      @ForeignKey(
          entity = UserEntity.class,
          parentColumns = "user_id",
          childColumns = "organizer_id",
          onDelete = ForeignKey.RESTRICT)
    },
    indices = {@Index("organizer_id"), @Index("status")})
public final class EventEntity {
  /** Schedule, pricing, and lifecycle status columns. */
  public static final class ScheduleColumns {
    @NonNull
    @ColumnInfo(name = "title")
    private final String title;

    @ColumnInfo(name = "event_time")
    private final String eventTime;

    @ColumnInfo(name = "sale_start_time")
    private final String saleStartTime;

    @NonNull
    @ColumnInfo(name = "price")
    private final String price;

    @NonNull
    @ColumnInfo(name = "status")
    private final String status;

    public ScheduleColumns(
        @NonNull String title,
        String eventTime,
        String saleStartTime,
        @NonNull String price,
        @NonNull String status) {
      this.title = Objects.requireNonNull(title, "title");
      this.eventTime = eventTime;
      this.saleStartTime = saleStartTime;
      this.price = Objects.requireNonNull(price, "price");
      this.status = Objects.requireNonNull(status, "status");
    }

    @NonNull
    public String getTitle() {
      return title;
    }

    public String getEventTime() {
      return eventTime;
    }

    public String getSaleStartTime() {
      return saleStartTime;
    }

    @NonNull
    public String getPrice() {
      return price;
    }

    @NonNull
    public String getStatus() {
      return status;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof ScheduleColumns other)) {
        return false;
      }
      return Objects.equals(title, other.title)
          && Objects.equals(eventTime, other.eventTime)
          && Objects.equals(saleStartTime, other.saleStartTime)
          && Objects.equals(price, other.price)
          && Objects.equals(status, other.status);
    }

    @Override
    public int hashCode() {
      return Objects.hash(title, eventTime, saleStartTime, price, status);
    }
  }

  /** Seat inventory, delay, and cancellation counters. */
  public static final class InventoryColumns {
    @ColumnInfo(name = "max_capacity")
    private final int maxCapacity;

    @ColumnInfo(name = "sold_count")
    private final int soldCount;

    @ColumnInfo(name = "reserved_count")
    private final int reservedCount;

    @ColumnInfo(name = "event_delay_count")
    private final int eventDelayCount;

    @ColumnInfo(name = "canceled_sold_count")
    private final int canceledSoldCount;

    @ColumnInfo(name = "canceled_from_published")
    private final boolean canceledFromPublished;

    public InventoryColumns(
        int maxCapacity,
        int soldCount,
        int reservedCount,
        int eventDelayCount,
        int canceledSoldCount,
        boolean canceledFromPublished) {
      this.maxCapacity = maxCapacity;
      this.soldCount = soldCount;
      this.reservedCount = reservedCount;
      this.eventDelayCount = eventDelayCount;
      this.canceledSoldCount = canceledSoldCount;
      this.canceledFromPublished = canceledFromPublished;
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

    public int getEventDelayCount() {
      return eventDelayCount;
    }

    public int getCanceledSoldCount() {
      return canceledSoldCount;
    }

    public boolean isCanceledFromPublished() {
      return canceledFromPublished;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof InventoryColumns other)) {
        return false;
      }
      return maxCapacity == other.maxCapacity
          && soldCount == other.soldCount
          && reservedCount == other.reservedCount
          && eventDelayCount == other.eventDelayCount
          && canceledSoldCount == other.canceledSoldCount
          && canceledFromPublished == other.canceledFromPublished;
    }

    @Override
    public int hashCode() {
      return Objects.hash(
          maxCapacity,
          soldCount,
          reservedCount,
          eventDelayCount,
          canceledSoldCount,
          canceledFromPublished);
    }
  }

  /** Real-name policy, rate snapshots, and accrued breach penalty columns. */
  public static final class GovernanceColumns {
    @ColumnInfo(name = "require_real_name")
    private final boolean requireRealName;

    @NonNull
    @ColumnInfo(name = "third_party_auth_api")
    private final String thirdPartyAuthApi;

    @NonNull
    @ColumnInfo(name = "commission_rate_snapshot")
    private final String commissionRateSnapshot;

    @NonNull
    @ColumnInfo(name = "delay_penalty_rate_snapshot")
    private final String delayPenaltyRateSnapshot;

    @NonNull
    @ColumnInfo(name = "cancel_penalty_rate_snapshot")
    private final String cancelPenaltyRateSnapshot;

    @NonNull
    @ColumnInfo(name = "accrued_penalty")
    private final String accruedPenalty;

    public GovernanceColumns(
        boolean requireRealName,
        @NonNull String thirdPartyAuthApi,
        @NonNull String commissionRateSnapshot,
        @NonNull String delayPenaltyRateSnapshot,
        @NonNull String cancelPenaltyRateSnapshot,
        @NonNull String accruedPenalty) {
      this.requireRealName = requireRealName;
      this.thirdPartyAuthApi = Objects.requireNonNull(thirdPartyAuthApi, "thirdPartyAuthApi");
      this.commissionRateSnapshot =
          Objects.requireNonNull(commissionRateSnapshot, "commissionRateSnapshot");
      this.delayPenaltyRateSnapshot =
          Objects.requireNonNull(delayPenaltyRateSnapshot, "delayPenaltyRateSnapshot");
      this.cancelPenaltyRateSnapshot =
          Objects.requireNonNull(cancelPenaltyRateSnapshot, "cancelPenaltyRateSnapshot");
      this.accruedPenalty = Objects.requireNonNull(accruedPenalty, "accruedPenalty");
    }

    public boolean isRequireRealName() {
      return requireRealName;
    }

    @NonNull
    public String getThirdPartyAuthApi() {
      return thirdPartyAuthApi;
    }

    @NonNull
    public String getCommissionRateSnapshot() {
      return commissionRateSnapshot;
    }

    @NonNull
    public String getDelayPenaltyRateSnapshot() {
      return delayPenaltyRateSnapshot;
    }

    @NonNull
    public String getCancelPenaltyRateSnapshot() {
      return cancelPenaltyRateSnapshot;
    }

    @NonNull
    public String getAccruedPenalty() {
      return accruedPenalty;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof GovernanceColumns other)) {
        return false;
      }
      return requireRealName == other.requireRealName
          && Objects.equals(thirdPartyAuthApi, other.thirdPartyAuthApi)
          && Objects.equals(commissionRateSnapshot, other.commissionRateSnapshot)
          && Objects.equals(delayPenaltyRateSnapshot, other.delayPenaltyRateSnapshot)
          && Objects.equals(cancelPenaltyRateSnapshot, other.cancelPenaltyRateSnapshot)
          && Objects.equals(accruedPenalty, other.accruedPenalty);
    }

    @Override
    public int hashCode() {
      return Objects.hash(
          requireRealName,
          thirdPartyAuthApi,
          commissionRateSnapshot,
          delayPenaltyRateSnapshot,
          cancelPenaltyRateSnapshot,
          accruedPenalty);
    }
  }

  /** Embedded EventDetail columns (present flag + rich media and consent fields). */
  public static final class DetailColumns {
    @ColumnInfo(name = "has_detail")
    private final boolean hasDetail;

    @ColumnInfo(name = "detail_description")
    private final String description;

    @ColumnInfo(name = "detail_image_urls")
    private final String encodedImageUrls;

    @ColumnInfo(name = "detail_video_url")
    private final String videoUrl;

    @ColumnInfo(name = "detail_informed_consent")
    private final String informedConsentText;

    @ColumnInfo(name = "detail_seat_layout")
    private final String seatLayoutInfo;

    public DetailColumns(
        boolean hasDetail,
        String description,
        String encodedImageUrls,
        String videoUrl,
        String informedConsentText,
        String seatLayoutInfo) {
      this.hasDetail = hasDetail;
      this.description = description;
      this.encodedImageUrls = encodedImageUrls;
      this.videoUrl = videoUrl;
      this.informedConsentText = informedConsentText;
      this.seatLayoutInfo = seatLayoutInfo;
    }

    public boolean isHasDetail() {
      return hasDetail;
    }

    public String getDescription() {
      return description;
    }

    public String getEncodedImageUrls() {
      return encodedImageUrls;
    }

    public String getVideoUrl() {
      return videoUrl;
    }

    public String getInformedConsentText() {
      return informedConsentText;
    }

    public String getSeatLayoutInfo() {
      return seatLayoutInfo;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      }
      if (!(obj instanceof DetailColumns other)) {
        return false;
      }
      return hasDetail == other.hasDetail
          && Objects.equals(description, other.description)
          && Objects.equals(encodedImageUrls, other.encodedImageUrls)
          && Objects.equals(videoUrl, other.videoUrl)
          && Objects.equals(informedConsentText, other.informedConsentText)
          && Objects.equals(seatLayoutInfo, other.seatLayoutInfo);
    }

    @Override
    public int hashCode() {
      return Objects.hash(
          hasDetail,
          description,
          encodedImageUrls,
          videoUrl,
          informedConsentText,
          seatLayoutInfo);
    }
  }

  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "event_id")
  private final String eventId;

  @NonNull
  @ColumnInfo(name = "organizer_id")
  private final String organizerId;

  @NonNull
  @Embedded
  private final ScheduleColumns schedule;

  @NonNull
  @Embedded
  private final InventoryColumns inventory;

  @NonNull
  @Embedded
  private final GovernanceColumns governance;

  @NonNull
  @Embedded
  private final DetailColumns detail;

  public EventEntity(
      @NonNull String eventId,
      @NonNull String organizerId,
      @NonNull ScheduleColumns schedule,
      @NonNull InventoryColumns inventory,
      @NonNull GovernanceColumns governance,
      @NonNull DetailColumns detail) {
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.organizerId = Objects.requireNonNull(organizerId, "organizerId");
    this.schedule = Objects.requireNonNull(schedule, "schedule");
    this.inventory = Objects.requireNonNull(inventory, "inventory");
    this.governance = Objects.requireNonNull(governance, "governance");
    this.detail = Objects.requireNonNull(detail, "detail");
  }

  @NonNull
  public String getEventId() {
    return eventId;
  }

  @NonNull
  public String getOrganizerId() {
    return organizerId;
  }

  @NonNull
  public ScheduleColumns getSchedule() {
    return schedule;
  }

  @NonNull
  public InventoryColumns getInventory() {
    return inventory;
  }

  @NonNull
  public GovernanceColumns getGovernance() {
    return governance;
  }

  @NonNull
  public DetailColumns getDetail() {
    return detail;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof EventEntity other)) {
      return false;
    }
    return Objects.equals(eventId, other.eventId)
        && Objects.equals(organizerId, other.organizerId)
        && Objects.equals(schedule, other.schedule)
        && Objects.equals(inventory, other.inventory)
        && Objects.equals(governance, other.governance)
        && Objects.equals(detail, other.detail);
  }

  @Override
  public int hashCode() {
    return Objects.hash(eventId, organizerId, schedule, inventory, governance, detail);
  }
}
