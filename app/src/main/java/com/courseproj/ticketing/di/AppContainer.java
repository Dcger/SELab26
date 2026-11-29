package com.courseproj.ticketing.di;

import com.courseproj.ticketing.service.AuthService;
import com.courseproj.ticketing.service.CheckInService;
import com.courseproj.ticketing.service.CommentService;
import com.courseproj.ticketing.service.EventService;
import com.courseproj.ticketing.service.SettlementService;
import com.courseproj.ticketing.service.TicketOrderService;
import com.courseproj.ticketing.service.WaitlistService;

/**
 * Standalone application dependency container wiring repositories, gateways, and business services.
 */
public class AppContainer {
  /**
   * Provides the authentication and RBAC service.
   *
   * @return AuthService instance
   */
  public AuthService authService() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Provides the event lifecycle management service.
   *
   * @return EventService instance
   */
  public EventService eventService() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Provides the concurrent order and ticket refund service.
   *
   * @return TicketOrderService instance
   */
  public TicketOrderService ticketOrderService() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Provides the prepaid waitlist and auto-fulfillment service.
   *
   * @return WaitlistService instance
   */
  public WaitlistService waitlistService() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Provides the single-use QR check-in verification service.
   *
   * @return CheckInService instance
   */
  public CheckInService checkInService() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Provides the post-event comment service.
   *
   * @return CommentService instance
   */
  public CommentService commentService() {
    throw new UnsupportedOperationException("Contract stub");
  }

  /**
   * Provides the platform rule governance, settlement, and audit query service.
   *
   * @return SettlementService instance
   */
  public SettlementService settlementService() {
    throw new UnsupportedOperationException("Contract stub");
  }
}
