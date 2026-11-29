package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.courseproj.ticketing.infra.db.entity.CommentEntity;
import java.util.List;

/**
 * Append-and-read Room DAO for immutable post-event participant comments (REQ-013).
 * Exposes zero update or delete operations.
 */
@Dao
public interface CommentDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  void insert(CommentEntity entity);

  @Query("SELECT * FROM comments WHERE comment_id = :commentId LIMIT 1")
  CommentEntity findById(String commentId);

  @Query(
      "SELECT * FROM comments WHERE event_id = :eventId ORDER BY created_at ASC, comment_id ASC")
  List<CommentEntity> findByEventId(String eventId);
}
