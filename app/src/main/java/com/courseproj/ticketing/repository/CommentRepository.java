package com.courseproj.ticketing.repository;

import com.courseproj.ticketing.model.Comment;
import java.util.List;

/**
 * Append-and-read repository contract for post-event comments forbidding organizer deletion.
 */
public interface CommentRepository {
  /**
   * Persists a validated post-event participant comment.
   *
   * @param comment comment entity
   */
  void save(Comment comment);

  /**
   * Lists all published comments for an event ordered chronologically.
   *
   * @param eventId event identifier
   * @return immutable list of comments
   */
  List<Comment> findByEventId(String eventId);
}
