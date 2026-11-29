package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;

import com.courseproj.ticketing.exception.ValidationException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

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
   * Constructs a normalized event detail value object owned by an {@link Event}.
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
    this.description = optionalTrimmed(description);
    List<String> copiedUrls = new ArrayList<>();
    if (imageUrls != null) {
      for (String url : imageUrls) {
        String cleanedUrl = optionalTrimmed(url);
        if (!cleanedUrl.isEmpty()) {
          copiedUrls.add(cleanedUrl);
        }
      }
    }
    this.imageUrls = Collections.unmodifiableList(copiedUrls);
    this.videoUrl = optionalTrimmed(videoUrl);
    this.informedConsentText = optionalTrimmed(informedConsentText);
    this.seatLayoutInfo = optionalTrimmed(seatLayoutInfo);
  }

  /**
   * Validates that required description, seating info, and informed consent text are non-blank
   * (rejecting both ASCII and Unicode-only whitespace such as U+3000).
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

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof EventDetail other)) {
      return false;
    }
    return Objects.equals(this.description, other.description)
        && Objects.equals(this.imageUrls, other.imageUrls)
        && Objects.equals(this.videoUrl, other.videoUrl)
        && Objects.equals(this.informedConsentText, other.informedConsentText)
        && Objects.equals(this.seatLayoutInfo, other.seatLayoutInfo);
  }

  @Override
  public int hashCode() {
    return Objects.hash(description, imageUrls, videoUrl, informedConsentText, seatLayoutInfo);
  }
}
