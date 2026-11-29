package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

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
  @PrimaryKey @NonNull @ColumnInfo(name = "event_id")
  public String eventId;

  @NonNull @ColumnInfo(name = "organizer_id")
  public String organizerId;

  @NonNull @ColumnInfo(name = "title")
  public String title;

  @ColumnInfo(name = "event_time")
  public String eventTime;

  @ColumnInfo(name = "sale_start_time")
  public String saleStartTime;

  @NonNull @ColumnInfo(name = "price")
  public String price;

  @NonNull @ColumnInfo(name = "status")
  public String status;

  @ColumnInfo(name = "max_capacity")
  public int maxCapacity;

  @ColumnInfo(name = "sold_count")
  public int soldCount;

  @ColumnInfo(name = "reserved_count")
  public int reservedCount;

  @ColumnInfo(name = "event_delay_count")
  public int eventDelayCount;

  @ColumnInfo(name = "canceled_sold_count")
  public int canceledSoldCount;

  @ColumnInfo(name = "canceled_from_published")
  public boolean canceledFromPublished;

  @ColumnInfo(name = "require_real_name")
  public boolean requireRealName;

  @NonNull @ColumnInfo(name = "third_party_auth_api")
  public String thirdPartyAuthApi;

  @NonNull @ColumnInfo(name = "commission_rate_snapshot")
  public String commissionRateSnapshot;

  @NonNull @ColumnInfo(name = "delay_penalty_rate_snapshot")
  public String delayPenaltyRateSnapshot;

  @NonNull @ColumnInfo(name = "cancel_penalty_rate_snapshot")
  public String cancelPenaltyRateSnapshot;

  @NonNull @ColumnInfo(name = "accrued_penalty")
  public String accruedPenalty;

  @ColumnInfo(name = "has_detail")
  public boolean hasDetail;

  @ColumnInfo(name = "detail_description")
  public String description;

  @ColumnInfo(name = "detail_image_urls")
  public String encodedImageUrls;

  @ColumnInfo(name = "detail_video_url")
  public String videoUrl;

  @ColumnInfo(name = "detail_informed_consent")
  public String informedConsentText;

  @ColumnInfo(name = "detail_seat_layout")
  public String seatLayoutInfo;
}
