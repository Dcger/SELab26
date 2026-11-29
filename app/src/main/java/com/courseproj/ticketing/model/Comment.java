package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;

/**
 * Immutable post-event participant review publicly readable and protected against deletion.
 */
public class Comment {
  private final String commentId;
  private final String eventId;
  private final String userId;
  private final String authorUsername;
  private final String content;
  private final LocalDateTime createdAt;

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
    this.commentId = requireNonBlank(commentId, "commentId");
    this.eventId = requireNonBlank(eventId, "eventId");
    this.userId = requireNonBlank(userId, "userId");
    this.authorUsername = requireNonBlank(authorUsername, "authorUsername");
    this.createdAt = requireNonNull(createdAt, "createdAt");
    this.content = content;
    validateNotEmpty();
  }

  /**
   * Validates that comment content is non-null and contains non-whitespace characters.
   *
   * @return true if valid
   * @throws ValidationException if content is null or blank
   */
  public final boolean validateNotEmpty() {
    if (this.content == null || this.content.trim().isEmpty()) {
      throw new ValidationException("Comment content must not be blank");
    }
    return true;
  }

  public String getCommentId() {
    return commentId;
  }

  public String getEventId() {
    return eventId;
  }

  public String getUserId() {
    return userId;
  }

  public String getAuthorUsername() {
    return authorUsername;
  }

  public String getContent() {
    return content;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
