package com.courseproj.ticketing.simulation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.exception.AuthenticationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.OrderMode;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.RemainingStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.service.AuthService;
import com.courseproj.ticketing.service.CheckInService;
import com.courseproj.ticketing.service.CommentService;
import com.courseproj.ticketing.service.EventService;
import com.courseproj.ticketing.service.SettlementService;
import com.courseproj.ticketing.service.TicketOrderService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.Test;

/**
 * End-to-end multi-role simulation across M1-M6 exercising real-name auth, desensitized search,
 * waitlist auto-fill on refund, single-use check-in, post-event comments, and escrow settlement.
 */
public class CornerCaseSimulationTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 10, 0);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

  @Test
  public void fullFourRoleLifecycleSimulationPassesEndToEnd() {
    TicketDatabase db = new InMemoryTicketDatabase(FIXED_CLOCK);
    MockThirdPartyAuthGateway authGw = new MockThirdPartyAuthGateway();
    MockEscrowPaymentGateway payGw = new MockEscrowPaymentGateway();
    AuthService auth = new AuthService(db, authGw, FIXED_CLOCK);
    SettlementService settlement = new SettlementService(db, auth, FIXED_CLOCK);
    EventService events = new EventService(db, auth, payGw, FIXED_CLOCK);
    TicketOrderService orders = new TicketOrderService(db, auth, authGw, payGw);
    CheckInService checkIn = new CheckInService(db, auth);
    CommentService comments = new CommentService(db, auth);

    String adminId = auth.register("adm", "13600000001", "P1!", UserRole.ADMIN, "OK").getUserId();
    String orgId = auth.register("org", "13900000001", "P1!", UserRole.ORGANIZER, "OK").getUserId();
    String p1 = auth.register("u1", "13800000001", "P1!", UserRole.PARTICIPANT, "OK").getUserId();
    String p2 = auth.register("u2", "13800000002", "P1!", UserRole.PARTICIPANT, "OK").getUserId();
    String insp = auth.register("g1", "13700000001", "P1!", UserRole.INSPECTOR, "OK").getUserId();

    settlement.configureRules(adminId, PlatformRule.defaultRule(NOW));

    LocalDateTime showTime = NOW.plusDays(10);
    Event draft =
        events.createDraft(
            orgId,
            new EventDraftCommand(
                "Simulation Gala",
                showTime,
                NOW.minusHours(1),
                Money.of("100.00"),
                1,
                true,
                "https://org-auth.mock/verify",
                new EventDetail("Live", List.of("p.png"), "", "Consent", "Hall")));
    events.submitForAudit(orgId, draft.getEventId());
    events.auditEvent(adminId, draft.getEventId(), true);
    events.assignInspector(orgId, draft.getEventId(), insp);

    List<ParticipantEventView> views =
        events.searchEventsForParticipant(EventSearchCriteria.allPublished());
    assertEquals(1, views.size());
    assertEquals(RemainingStatus.AMPLE, views.get(0).getRemainingStatus());

    assertThrows(
        ValidationException.class,
        () -> orders.submitOrder(p1, draft.getEventId(), false, "PASS", NOW));
    assertThrows(
        AuthenticationException.class,
        () -> orders.submitOrder(p1, draft.getEventId(), true, "INVALID-ID", NOW));

    Order o1 = orders.submitOrder(p1, draft.getEventId(), true, "PASS-1", NOW);
    assertEquals(OrderMode.BUY, o1.getMode());
    orders.onPaymentSuccess(o1.getOrderId(), "TXN-1", NOW.plusMinutes(1));

    Order o2 = orders.submitOrder(p2, draft.getEventId(), true, "PASS-2", NOW.plusMinutes(2));
    assertEquals(OrderMode.WAITLIST, o2.getMode());
    orders.onPaymentSuccess(o2.getOrderId(), "TXN-2", NOW.plusMinutes(3));

    Ticket t1 = db.ticketRepository().findByOrderId(o1.getOrderId()).orElseThrow();
    orders.refundTicket(p1, t1.getTicketId(), NOW.plusHours(1));

    Ticket t2 = db.ticketRepository().findByOrderId(o2.getOrderId()).orElseThrow();
    assertEquals(TicketStatus.UNUSED, t2.getStatus());
    assertNotNull(t2.getQrCode());

    CheckInResultDto pass = checkIn.scanAndVerify(insp, draft.getEventId(), t2.getQrCode(),
        showTime);
    assertTrue(pass.isValid());
    assertFalse(checkIn.scanAndVerify(insp, draft.getEventId(), t2.getQrCode(), showTime)
        .isValid());

    checkIn.expireUncheckedTickets(draft.getEventId(), showTime.plusDays(1));
    assertEquals(
        EventStatus.FINISHED,
        db.eventRepository().findById(draft.getEventId()).orElseThrow().getStatus());

    Comment review =
        comments.postComment(p2, draft.getEventId(), "Smooth waitlist fill!", showTime.plusDays(1));
    assertEquals("u2", review.getAuthorUsername());

    EventSettlement settled =
        settlement.settleEventFunds(adminId, draft.getEventId(), showTime.plusDays(2));
    assertEquals(Money.of("100.00"), settled.getGrossSales());
    assertEquals(Money.of("8.50"), settled.getCommissionAmount());
    assertEquals(Money.of("91.50"), settled.getNetIncome());
    assertFalse(settlement.queryAuditLogs(adminId, AuditLogFilter.all()).isEmpty());
  }
}
