package com.courseproj.ticketing.infra.db;

import com.courseproj.ticketing.repository.AuditLogRepository;
import com.courseproj.ticketing.repository.CommentRepository;
import com.courseproj.ticketing.repository.EventRepository;
import com.courseproj.ticketing.repository.OrderRepository;
import com.courseproj.ticketing.repository.SettlementRepository;
import com.courseproj.ticketing.repository.TicketRepository;
import com.courseproj.ticketing.repository.TransactionManager;
import com.courseproj.ticketing.repository.UserRepository;
import com.courseproj.ticketing.repository.WaitlistRepository;

/**
 * Persistence facade contract corresponding to UML {@code TicketDatabase}, providing transactional
 * access to the four core interconnected data sections (events, users, organizers, tickets) and
 * governance tables (REQ-015).
 */
public interface TicketDatabase {
  /**
   * Returns the atomic lock and database transaction manager.
   *
   * @return transaction manager
   */
  TransactionManager transactionManager();

  /**
   * Returns the user and organizer/inspector profile repository.
   *
   * @return user repository
   */
  UserRepository userRepository();

  /**
   * Returns the event repository.
   *
   * @return event repository
   */
  EventRepository eventRepository();

  /**
   * Returns the order repository.
   *
   * @return order repository
   */
  OrderRepository orderRepository();

  /**
   * Returns the mutually exclusive ticket repository.
   *
   * @return ticket repository
   */
  TicketRepository ticketRepository();

  /**
   * Returns the FIFO waitlist repository.
   *
   * @return waitlist repository
   */
  WaitlistRepository waitlistRepository();

  /**
   * Returns the post-event comment repository.
   *
   * @return comment repository
   */
  CommentRepository commentRepository();

  /**
   * Returns the platform rule and settlement repository.
   *
   * @return settlement repository
   */
  SettlementRepository settlementRepository();

  /**
   * Returns the append-only audit log repository.
   *
   * @return audit log repository
   */
  AuditLogRepository auditLogRepository();
}
