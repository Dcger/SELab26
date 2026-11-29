package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import com.courseproj.ticketing.exception.ValidationException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Rich event presentation content, seating rules, and mandatory informed consent notice (REQ-003).
 */
public class EventDetail {
  private final String description;
  private final List<String> imageUrls;
  private final String videoUrl;
  private final String informedConsentText;
  private final String seatLayoutInfo;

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
    List<String> copiedUrls = new ArrayList<>();
    if (imageUrls != null) {
      for (String url : imageUrls) {
        if (url != null && !url.trim().isEmpty()) {
          copiedUrls.add(url.trim());
        }
      }
    }
    this.imageUrls = Collections.unmodifiableList(copiedUrls);
    this.videoUrl = videoUrl == null ? "" : videoUrl.trim();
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
    requireNonBlank(description, "description");
    requireNonBlank(informedConsentText, "informedConsentText");
    requireNonBlank(seatLayoutInfo, "seatLayoutInfo");
    return true;
  }

  public String getDescription() {
    return description;
  }

  public List<String> getImageUrls() {
    return imageUrls;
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
}
