package com.courseproj.ticketing.service;

import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.Comment;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Post-event participant comment publication and read service strictly preventing organizer
 * comment deletion or official-identity impersonation (REQ-001 / REQ-013).
 */
public class CommentService {
  /**
   * Publishes a post-event review authored by a valid ticket-holding participant after the event
   * has concluded. Rejects organizers, non-buyers, refunded/unfilled users, and pre-event posts.
   *
   * @param userId acting user ID (must be PARTICIPANT with valid UNUSED/CHECKED_IN/EXPIRED ticket)
   * @param eventId target concluded event ID
   * @param content non-blank review content
   * @param now submission timestamp
   * @return persisted Comment
   * @throws PermissionDeniedException if caller is an ORGANIZER/ADMIN/INSPECTOR (impersonation)
   * @throws RuleViolationException if event has not ended or user lacks a valid non-refunded ticket
   * @throws ValidationException if content is null or blank
   */
  public Comment postComment(
      String userId, String eventId, String content, LocalDateTime now) {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Lists all public comments for an event (readable by participants, organizers, and admins).
   *
   * @param eventId target event ID
   * @return chronological list of comments
   */
  public List<Comment> listComments(String eventId) {
    throw new UnsupportedOperationException("Contract stub");
  }
}
