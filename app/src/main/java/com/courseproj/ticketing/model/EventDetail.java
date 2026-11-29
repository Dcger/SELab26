package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.ValidationException;
import java.util.List;

/**
 * Rich event presentation content, seating rules, and mandatory informed consent notice (REQ-003).
 */
public class EventDetail {
  private String description;
  private List<String> imageUrls;
  private String videoUrl;
  private String informedConsentText;
  private String seatLayoutInfo;

  /**
   * Constructs an event detail value composition owned by an {@link Event}.
   *
   * @param description program and performer introduction text
   * @param imageUrls zero or more poster/gallery image URIs
   * @param videoUrl optional promotional video URI
   * @param informedConsentText mandatory buyer risk and consent notice text
   * @param seatLayoutInfo venue zone/seat allocation specification
   */
  public EventDetail(
      String description,
      List<String> imageUrls,
      String videoUrl,
      String informedConsentText,
      String seatLayoutInfo) {
    this.description = description;
    this.imageUrls = imageUrls;
    this.videoUrl = videoUrl;
    this.informedConsentText = informedConsentText;
    this.seatLayoutInfo = seatLayoutInfo;
  }

  /**
   * Validates that required description, seating info, and informed consent text are non-blank.
   *
   * @return true if valid
   * @throws ValidationException if any mandatory field is missing or blank
   */
  public boolean validateContent() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getDescription() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public List<String> getImageUrls() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getVideoUrl() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getInformedConsentText() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getSeatLayoutInfo() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
