package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import com.courseproj.ticketing.infra.db.entity.OrderEntity;
import java.util.List;

/**
 * Room DAO for purchase and waitlist payment orders.
 */
@Dao
public interface OrderDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  void insert(OrderEntity entity);

  @Update
  void update(OrderEntity entity);

  @Query("SELECT * FROM orders WHERE order_id = :orderId LIMIT 1")
  OrderEntity findById(String orderId);

  @Query("SELECT * FROM orders WHERE transaction_id = :transactionId LIMIT 1")
  OrderEntity findByTransactionId(String transactionId);

  @Query(
      "SELECT * FROM orders WHERE user_id = :userId AND event_id = :eventId "
          + "AND status = :pendingStatus LIMIT 1")
  OrderEntity findByUserEventAndStatus(String userId, String eventId, String pendingStatus);

  @Query(
      "SELECT * FROM orders WHERE event_id = :eventId AND status = :status "
          + "ORDER BY created_at ASC, order_id ASC")
  List<OrderEntity> findByEventAndStatus(String eventId, String status);

  @Query("SELECT * FROM orders WHERE status = :pendingStatus ORDER BY expires_at ASC, order_id ASC")
  List<OrderEntity> findAllByStatus(String pendingStatus);

  @Query(
      "SELECT * FROM orders WHERE user_id = :userId AND status = :status "
          + "ORDER BY created_at ASC, order_id ASC")
  List<OrderEntity> findByUserAndStatus(String userId, String status);

  @Query("SELECT * FROM orders ORDER BY created_at ASC, order_id ASC")
  List<OrderEntity> findAll();
}
