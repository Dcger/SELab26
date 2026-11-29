package com.courseproj.ticketing.repository;

import java.util.function.Supplier;

/**
 * Atomic transaction and concurrency lock coordinator ensuring zero overselling and consistency.
 */
public interface TransactionManager {
  /**
   * Executes a value-returning block atomically under an exclusive lock and DB transaction.
   *
   * @param <T> return value type
   * @param action transactional unit of work
   * @return value produced by action upon commit
   */
  <T> T executeInTransaction(Supplier<T> action);

  /**
   * Executes a void business block atomically under an exclusive lock and DB transaction.
   *
   * @param action transactional unit of work
   */
  void runInTransaction(Runnable action);
}
