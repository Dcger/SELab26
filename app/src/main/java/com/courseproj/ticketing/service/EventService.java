package com.courseproj.ticketing.service;

import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.exception.InvalidStateTransitionException;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.Event;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Event lifecycle, review workflow, capacity expansion, delay/cancellation, and desensitized
 * storefront query service corresponding to UML {@code EventService}.
 */
public class EventService {
  /**
   * Creates a new editable event draft owned by the acting organizer (REQ-003 / REQ-021).
   *
   * @param organizerUserId acting organizer user ID
   * @param command validated event configuration and detail payload
   * @return persisted DRAFT Event
   * @throws PermissionDeniedException if caller is not an ORGANIZER
   * @throws ValidationException if mandatory fields are blank, price/capacity <= 0, or
   *     saleStartTime > eventTime
   */
  public Event createDraft(String organizerUserId, EventDraftCommand command) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Updates an existing DRAFT or REJECTED event; strictly forbids changing price of a PUBLISHED
   * event or shrinking capacity below sold/reserved counts (REQ-009 / REQ-011).
   *
   * @param organizerUserId acting organizer user ID
   * @param eventId target event ID
   * @param command updated draft fields
   * @return updated Event in DRAFT status
   * @throws PermissionDeniedException if caller does not own the event
   * @throws RuleViolationException if event is already PUBLISHED (price modification forbidden)
   * @throws ValidationException if updated fields are invalid
   */
  public Event updateDraft(String organizerUserId, String eventId, EventDraftCommand command) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Submits a DRAFT or REJECTED event for platform review and snapshots current platform rates.
   *
   * @param organizerUserId acting organizer user ID
   * @param eventId target event ID
   * @return updated Event in PENDING_REVIEW status
   * @throws PermissionDeniedException if caller is not the owning organizer
   * @throws InvalidStateTransitionException if event is not in DRAFT or REJECTED state
   */
  public Event submitForAudit(String organizerUserId, String eventId) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Approves (PUBLISHED) or rejects (REJECTED) a PENDING_REVIEW event (REQ-021).
   *
   * @param adminUserId acting platform administrator user ID
   * @param eventId target event ID
   * @param approved true to publish, false to reject
   * @return updated Event
   * @throws PermissionDeniedException if caller is not an ADMIN
   * @throws InvalidStateTransitionException if event is not in PENDING_REVIEW state
   */
  public Event auditEvent(String adminUserId, String eventId, boolean approved) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Searches PUBLISHED events and converts them into desensitized participant views (REQ-004).
   * Non-published events (DRAFT / PENDING_REVIEW / REJECTED) are strictly excluded.
   *
   * @param criteria keyword, time window, and availability filter
   * @return desensitized event views omitting exact remaining ticket counts
   */
  public List<ParticipantEventView> searchEventsForParticipant(EventSearchCriteria criteria) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Postpones a PUBLISHED event's start time, increments organizer delayCount, records delay
   * penalty liability, and unlocks unconditional 100% fee-free refunds (REQ-009).
   *
   * @param organizerUserId acting organizer user ID
   * @param eventId target event ID
   * @param newEventTime postponed event start timestamp (must be in the future)
   * @param now current reference timestamp
   * @return updated Event marked as delayed
   * @throws PermissionDeniedException if caller is not the owning organizer
   * @throws InvalidStateTransitionException if event is CANCELED, FINISHED, or unpublished
   * @throws ValidationException if newEventTime is not after now
   */
  public Event delayEvent(
      String organizerUserId, String eventId, LocalDateTime newEventTime, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Cancels an unheld event, transitions status to CANCELED, triggers 100% full refunds for all
   * UNUSED tickets and WAITING waitlist entries, and records cancellation penalty (REQ-010).
   *
   * @param organizerUserId acting organizer user ID
   * @param eventId target event ID
   * @param now current reference timestamp
   * @return canceled Event
   * @throws PermissionDeniedException if caller is not the owning organizer
   * @throws InvalidStateTransitionException if event is already CANCELED or FINISHED
   */
  public Event cancelEvent(String organizerUserId, String eventId, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Expands venue capacity free of charge and immediately auto-fills queued waitlist entries
   * before exposing remaining stock on storefront (REQ-011).
   *
   * @param organizerUserId acting organizer user ID
   * @param eventId target event ID
   * @param additionalSeats positive number of seats to add (> 0)
   * @param now current reference timestamp
   * @return updated Event with expanded capacity
   * @throws PermissionDeniedException if caller is not the owning organizer
   * @throws ValidationException if additionalSeats <= 0
   * @throws InvalidStateTransitionException if event is not PUBLISHED
   */
  public Event expandCapacity(
      String organizerUserId, String eventId, int additionalSeats, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Grants on-site QR check-in permission for the specified event to an inspector account.
   *
   * @param organizerUserId acting organizer user ID
   * @param eventId target event ID
   * @param inspectorUserId target inspector user ID
   * @throws PermissionDeniedException if caller is not the owning organizer
   * @throws ValidationException if target user is not an INSPECTOR
   */
  public void assignInspector(String organizerUserId, String eventId, String inspectorUserId) {
    throw new UnsupportedOperationException("Contract stub");
  }
}
