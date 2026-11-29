package com.courseproj.ticketing.repository;

import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventStatus;
import java.util.List;
import java.util.Optional;

/**
 * Repository contract for historical and active event records (REQ-015).
 */
public interface EventRepository {
  /**
   * Saves a newly created or updated event aggregate.
   *
   * @param event event aggregate including EventDetail
   */
  void save(Event event);

  /**
   * Finds an event by its unique identifier.
   *
   * @param eventId target event identifier
   * @return optional matching event
   */
  Optional<Event> findById(String eventId);

  /**
   * Lists all events created by a given organizer across all statuses.
   *
   * @param organizerId organizer identifier
   * @return list of organizer events
   */
  List<Event> findByOrganizerId(String organizerId);

  /**
   * Lists events matching a specific lifecycle status (e.g., PENDING_REVIEW for admin audit).
   *
   * @param status target lifecycle status
   * @return matching events
   */
  List<Event> findByStatus(EventStatus status);

  /**
   * Searches published events matching participant multi-condition criteria (REQ-004).
   *
   * @param criteria search filter specification
   * @return list of matching PUBLISHED events
   */
  List<Event> searchPublished(EventSearchCriteria criteria);
}
