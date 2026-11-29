package com.courseproj.ticketing.infra.db.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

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
  @PrimaryKey @NonNull @ColumnInfo(name = "comment_id")
  public String commentId;

  @NonNull @ColumnInfo(name = "event_id")
  public String eventId;

  @NonNull @ColumnInfo(name = "user_id")
  public String userId;

  @NonNull @ColumnInfo(name = "author_username")
  public String authorUsername;

  @NonNull @ColumnInfo(name = "content")
  public String content;

  @NonNull @ColumnInfo(name = "created_at")
  public String createdAt;
}
