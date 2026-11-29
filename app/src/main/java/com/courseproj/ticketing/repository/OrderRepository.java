package com.courseproj.ticketing.repository;

import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Repository contract for purchase and waitlist orders supporting idempotency and expiry scans.
 */
public interface OrderRepository {
  /**
   * Persists a new or updated order record.
   *
   * @param order order entity
   */
  void save(Order order);

  /**
   * Finds an order by unique orderId.
   *
   * @param orderId order identifier
   * @return optional matching order
   */
  Optional<Order> findById(String orderId);

  /**
   * Finds any active PENDING order held by the user for the specified event (anti-duplicate check).
   *
   * @param userId participant identifier
   * @param eventId event identifier
   * @return optional active pending order
   */
  Optional<Order> findPendingOrderByUserAndEvent(String userId, String eventId);

  /**
   * Lists all orders for an event matching a given status.
   *
   * @param eventId event identifier
   * @param status target order status
   * @return matching orders
   */
  List<Order> findByEventAndStatus(String eventId, OrderStatus status);

  /**
   * Lists all PENDING orders whose expiresAt is at or before the reference timestamp.
   *
   * @param now current timestamp
   * @return expired pending orders requiring closure and stock release
   */
  List<Order> findExpiredPendingOrders(LocalDateTime now);

  /**
   * Lists all orders belonging to a participant matching the target status across all events.
   *
   * @param userId participant identifier
   * @param status target order status
   * @return matching orders ordered by creation time
   */
  List<Order> findByUserAndStatus(String userId, OrderStatus status);

  /**
   * Lists all persisted orders in creation order for gateway session rehydration on startup.
   *
   * @return all persisted orders
   */
  List<Order> findAll();
}
