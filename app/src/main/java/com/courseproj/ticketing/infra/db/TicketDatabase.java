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
  TransactionManager transactionManager();

  UserRepository userRepository();

  EventRepository eventRepository();

  OrderRepository orderRepository();

  TicketRepository ticketRepository();

  WaitlistRepository waitlistRepository();

  CommentRepository commentRepository();

  SettlementRepository settlementRepository();

  AuditLogRepository auditLogRepository();
}
