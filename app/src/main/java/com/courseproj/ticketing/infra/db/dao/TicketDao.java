package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import com.courseproj.ticketing.infra.db.entity.TicketEntity;
import java.util.List;

/**
 * Room DAO for mutually exclusive electronic ticket records.
 */
@Dao
public interface TicketDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  void insert(TicketEntity entity);

  @Update
  void update(TicketEntity entity);

  @Query("SELECT * FROM tickets WHERE ticket_id = :ticketId LIMIT 1")
  TicketEntity findById(String ticketId);

  @Query("SELECT * FROM tickets WHERE order_id = :orderId LIMIT 1")
  TicketEntity findByOrderId(String orderId);

  @Query("SELECT * FROM tickets WHERE qr_code = :qrCode LIMIT 1")
  TicketEntity findByQrCode(String qrCode);

  @Query("SELECT * FROM tickets WHERE user_id = :userId ORDER BY purchase_time ASC, ticket_id ASC")
  List<TicketEntity> findByUserId(String userId);

  @Query(
      "SELECT * FROM tickets WHERE event_id = :eventId ORDER BY purchase_time ASC, ticket_id ASC")
  List<TicketEntity> findByEventId(String eventId);
}
