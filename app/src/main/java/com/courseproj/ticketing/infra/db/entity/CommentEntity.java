package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;
import java.util.Objects;

/**
 * Append-and-read Room SQLite table row for immutable post-event participant comments (REQ-013).
 */
@Entity(
    tableName = "comments",
    foreignKeys = {
      @ForeignKey(
          entity = EventEntity.class,
          parentColumns = "event_id",
          childColumns = "event_id",
          onDelete = ForeignKey.RESTRICT),
      @ForeignKey(
          entity = UserEntity.class,
          parentColumns = "user_id",
          childColumns = "user_id",
          onDelete = ForeignKey.RESTRICT)
    },
    indices = {@Index("event_id"), @Index("user_id")})
public final class CommentEntity {
  @PrimaryKey
  @NonNull
  @ColumnInfo(name = "comment_id")
  private final String commentId;

  @NonNull
  @ColumnInfo(name = "event_id")
  private final String eventId;

  @NonNull
  @ColumnInfo(name = "user_id")
  private final String userId;

  @NonNull
  @ColumnInfo(name = "author_username")
  private final String authorUsername;

  @NonNull
  @ColumnInfo(name = "content")
  private final String content;

  @NonNull
  @ColumnInfo(name = "created_at")
  private final String createdAt;

  public CommentEntity(
      @NonNull String commentId,
      @NonNull String eventId,
      @NonNull String userId,
      @NonNull String authorUsername,
      @NonNull String content,
      @NonNull String createdAt) {
    this.commentId = Objects.requireNonNull(commentId, "commentId");
    this.eventId = Objects.requireNonNull(eventId, "eventId");
    this.userId = Objects.requireNonNull(userId, "userId");
    this.authorUsername = Objects.requireNonNull(authorUsername, "authorUsername");
    this.content = Objects.requireNonNull(content, "content");
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
  }

  @NonNull
  public String getCommentId() {
    return commentId;
  }

  @NonNull
  public String getEventId() {
    return eventId;
  }

  @NonNull
  public String getUserId() {
    return userId;
  }

  @NonNull
  public String getAuthorUsername() {
    return authorUsername;
  }

  @NonNull
  public String getContent() {
    return content;
  }

  @NonNull
  public String getCreatedAt() {
    return createdAt;
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof CommentEntity other)) {
      return false;
    }
    return Objects.equals(commentId, other.commentId)
        && Objects.equals(eventId, other.eventId)
        && Objects.equals(userId, other.userId)
        && Objects.equals(authorUsername, other.authorUsername)
        && Objects.equals(content, other.content)
        && Objects.equals(createdAt, other.createdAt);
  }

  @Override
  public int hashCode() {
    return Objects.hash(commentId, eventId, userId, authorUsername, content, createdAt);
  }
}
