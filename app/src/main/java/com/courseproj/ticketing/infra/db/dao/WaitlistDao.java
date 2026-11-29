package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import com.courseproj.ticketing.infra.db.entity.WaitlistEntryEntity;
import java.util.List;

/**
 * Room DAO for FIFO prepaid waitlist queue records.
 */
@Dao
public interface WaitlistDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  void insert(WaitlistEntryEntity entity);

  @Update
  void update(WaitlistEntryEntity entity);

  @Query("SELECT * FROM waitlist_entries WHERE waitlist_id = :waitlistId LIMIT 1")
  WaitlistEntryEntity findById(String waitlistId);

  @Query("SELECT * FROM waitlist_entries WHERE order_id = :orderId LIMIT 1")
  WaitlistEntryEntity findByOrderId(String orderId);

  @Query(
      "SELECT * FROM waitlist_entries WHERE user_id = :userId AND event_id = :eventId "
          + "AND status = :waitingStatus LIMIT 1")
  WaitlistEntryEntity findActiveByUserAndEvent(String userId, String eventId, String waitingStatus);

  @Query(
      "SELECT * FROM waitlist_entries WHERE event_id = :eventId AND status = :waitingStatus "
          + "ORDER BY queue_number ASC")
  List<WaitlistEntryEntity> findActiveByEventOrdered(String eventId, String waitingStatus);

  @Query("SELECT * FROM waitlist_entries WHERE event_id = :eventId ORDER BY queue_number ASC")
  List<WaitlistEntryEntity> findAllByEventId(String eventId);
}
