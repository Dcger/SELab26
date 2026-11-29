package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import com.courseproj.ticketing.infra.db.entity.EventEntity;
import java.util.List;

/**
 * Room DAO for active and historical event aggregates.
 */
@Dao
public interface EventDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  void insert(EventEntity entity);

  @Update
  void update(EventEntity entity);

  @Query("SELECT * FROM events WHERE event_id = :eventId LIMIT 1")
  EventEntity findById(String eventId);

  @Query("SELECT * FROM events WHERE organizer_id = :organizerId ORDER BY event_id ASC")
  List<EventEntity> findByOrganizerId(String organizerId);

  @Query(
      "SELECT * FROM events WHERE status = :status "
          + "ORDER BY CASE WHEN event_time IS NULL THEN 1 ELSE 0 END ASC, "
          + "event_time ASC, event_id ASC")
  List<EventEntity> findByStatus(String status);
}
