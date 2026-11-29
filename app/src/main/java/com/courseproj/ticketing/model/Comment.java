package com.courseproj.ticketing.model;

import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;

/**
 * Immutable post-event participant review publicly readable and protected against deletion.
 */
public class Comment {
  private String commentId;
  private String eventId;
  private String userId;
  private String authorUsername;
  private String content;
  private LocalDateTime createdAt;

  /**
   * Constructs a post-event comment entity.
   *
   * @param commentId unique comment identifier
   * @param eventId reviewed event identifier
   * @param userId commenting participant identifier
   * @param authorUsername display handle of the participant
   * @param content review body text
   * @param createdAt submission timestamp
   */
  public Comment(
      String commentId,
      String eventId,
      String userId,
      String authorUsername,
      String content,
      LocalDateTime createdAt) {
    this.commentId = commentId;
    this.eventId = eventId;
    this.userId = userId;
    this.authorUsername = authorUsername;
    this.content = content;
    this.createdAt = createdAt;
  }

  /**
   * Validates that comment content is non-null and contains non-whitespace characters.
   *
   * @return true if valid
   * @throws ValidationException if content is null or blank
   */
  public boolean validateNotEmpty() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getCommentId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getEventId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getUserId() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getAuthorUsername() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public String getContent() {
    throw new UnsupportedOperationException("Contract stub");
  }

  public LocalDateTime getCreatedAt() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
