package com.courseproj.ticketing.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Core event aggregate root managing capacity, reservation counters, status, and rule snapshots.
 */
public class Event {
  private String eventId;
  private String organizerId;
  private String title;
  private LocalDateTime eventTime;
  private LocalDateTime saleStartTime;
  private Money price;
  private int maxCapacity;
  private int soldCount;
  private int reservedCount;
  private EventStatus status;
  private boolean delayed;
  private boolean requireRealName;
  private String thirdPartyAuthApi;
  private BigDecimal commissionRateSnapshot;
  private BigDecimal delayPenaltyRateSnapshot;
  private BigDecimal cancelPenaltyRateSnapshot;
  private EventDetail detail;

  /**
   * Creates an empty or mutable event aggregate to be populated via builder/factory methods.
   *
   * @param eventId globally unique event identifier
   * @param organizerId owning organizer identifier
   * @param title event title
   */
  public Event(String eventId, String organizerId, String title) {
    this.eventId = eventId;
    this.organizerId = organizerId;
    this.title = title;
  }

  /**
   * Computes unreserved and unsold ticket stock: {@code maxCapacity - soldCount - reservedCount}.
   *
   * @return current available stock (>= 0)
   */
  public int availableStock() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Computes desensitized remaining availability label (>30% AMPLE, <=30% TIGHT, 0 SOLD_OUT).
   *
   * @return desensitized availability enum (REQ-004)
   */
  public RemainingStatus getRemainingStatus() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Checks whether this event is PUBLISHED, past saleStartTime, and before eventTime.
   *
   * @param now current reference timestamp
   * @return true if open for purchase or waitlist booking
   */
  public boolean checkSaleAvailable(LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getEventId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getOrganizerId() {
    throw new UnsupportedOperationException("Contract stub");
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

  public int getSoldCount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public int getReservedCount() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public EventStatus getStatus() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public boolean isDelayed() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public boolean isRequireRealName() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getThirdPartyAuthApi() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public BigDecimal getCommissionRateSnapshot() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public BigDecimal getDelayPenaltyRateSnapshot() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public BigDecimal getCancelPenaltyRateSnapshot() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public EventDetail getDetail() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
