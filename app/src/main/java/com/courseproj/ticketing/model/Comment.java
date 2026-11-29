package com.courseproj.ticketing.model;

import static com.courseproj.ticketing.model.DomainPreconditions.requireNonBlank;
import static com.courseproj.ticketing.model.DomainPreconditions.requireNonNull;

import com.courseproj.ticketing.exception.ValidationException;
import java.time.LocalDateTime;
import java.util.Objects;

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
   * Constructs a normalized post-event comment entity rejecting ASCII and Unicode-only whitespace.
   *
   * @param commentId unique comment identifier
   * @param eventId reviewed event identifier
   * @param userId commenting participant identifier
   * @param authorUsername display handle of the participant
   * @param content review body text (stripped of leading/trailing Unicode whitespace)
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
    this.content = requireNonBlank(content, "content");
    this.createdAt = requireNonNull(createdAt, "createdAt");
  }

  /**
   * Validates that comment content is non-null and contains non-whitespace characters.
   *
   * @return true if valid
   * @throws ValidationException if content is null or blank
   */
  public final boolean validateNotEmpty() {
    requireNonBlank(this.content, "content");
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

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof Comment other)) {
      return false;
    }
    return Objects.equals(this.commentId, other.commentId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.commentId);
  }
}
