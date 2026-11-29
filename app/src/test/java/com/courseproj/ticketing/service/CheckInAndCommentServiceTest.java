package com.courseproj.ticketing.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.PermissionDeniedException;
import com.courseproj.ticketing.exception.RuleViolationException;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.InMemoryTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for M6 {@link CheckInService} and {@link CommentService} (AC-09, AC-10, AC-21, AC-25,
 * AC-26, Corner #12, #13).
 */
public class CheckInAndCommentServiceTest {
  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 10, 0);
  private static final LocalDateTime EVENT_TIME = LocalDateTime.of(2026, 12, 10, 19, 0);
  private static final Clock FIXED_CLOCK =
      Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

  private TicketDatabase db;
  private AuthService auth;
  private EventService eventService;
  private TicketOrderService orderService;
  private CheckInService checkInService;
  private CommentService commentService;

  private String adminId;
  private String orgId;
  private String buyerId;
  private String otherBuyerId;
  private String inspectorId;
  private String unauthorizedInspectorId;

  @Before
  public void setUp() {
    db = new InMemoryTicketDatabase(FIXED_CLOCK);
    MockThirdPartyAuthGateway authGw = new MockThirdPartyAuthGateway();
    MockEscrowPaymentGateway payGw = new MockEscrowPaymentGateway();
    auth = new AuthService(db, authGw, FIXED_CLOCK);
    eventService = new EventService(db, auth, payGw, FIXED_CLOCK);
    orderService = new TicketOrderService(db, auth, authGw, payGw);
    checkInService = new CheckInService(db, auth);
    commentService = new CommentService(db, auth);

    adminId = auth.register("adm", "13600000001", "Pass1!", UserRole.ADMIN, "OK").getUserId();
    orgId = auth.register("org", "13900000001", "Pass1!", UserRole.ORGANIZER, "OK").getUserId();
    buyerId = auth.register("p1", "13800000001", "Pass1!", UserRole.PARTICIPANT, "OK").getUserId();
    otherBuyerId =
        auth.register("p2", "13800000002", "Pass1!", UserRole.PARTICIPANT, "OK").getUserId();
    inspectorId =
        auth.register("gate1", "13700000001", "Pass1!", UserRole.INSPECTOR, "OK").getUserId();
    unauthorizedInspectorId =
        auth.register("gate2", "13700000002", "Pass1!", UserRole.INSPECTOR, "OK").getUserId();
  }

  @Test
  public void scanEnforcesAuthDateCrossEventAndDoubleGateConcurrency_ac09_corner13()
      throws Exception {
    Event evtA = createAndPublishEvent("Concert A", 5);
    Event evtB = createAndPublishEvent("Concert B", 5);
    eventService.assignInspector(orgId, evtA.getEventId(), inspectorId);

    Ticket ticketA = buyAndPayTicket(buyerId, evtA.getEventId(), "TXN-A");
    Ticket ticketB = buyAndPayTicket(otherBuyerId, evtB.getEventId(), "TXN-B");

    assertThrows(
        PermissionDeniedException.class,
        () ->
            checkInService.scanAndVerify(
                unauthorizedInspectorId, evtA.getEventId(), ticketA.getQrCode(), EVENT_TIME));
    assertThrows(
        PermissionDeniedException.class,
        () -> checkInService.scanAndVerify(buyerId, evtA.getEventId(), ticketA.getQrCode(),
            EVENT_TIME));

    CheckInResultDto wrongDate =
        checkInService.scanAndVerify(
            inspectorId, evtA.getEventId(), ticketA.getQrCode(), EVENT_TIME.minusDays(1));
    assertFalse(wrongDate.isValid());
    assertNull(wrongDate.getTicketId());
    assertEquals(
        TicketStatus.UNUSED,
        db.ticketRepository().findById(ticketA.getTicketId()).orElseThrow().getStatus());

    CheckInResultDto crossEvent =
        checkInService.scanAndVerify(
            inspectorId, evtA.getEventId(), ticketB.getQrCode(), EVENT_TIME);
    assertFalse(crossEvent.isValid());
    assertEquals(
        TicketStatus.UNUSED,
        db.ticketRepository().findById(ticketB.getTicketId()).orElseThrow().getStatus());

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      Future<CheckInResultDto> f1 =
          pool.submit(
              () -> {
                ready.countDown();
                start.await();
                return checkInService.scanAndVerify(
                    inspectorId, evtA.getEventId(), ticketA.getQrCode(), EVENT_TIME);
              });
      Future<CheckInResultDto> f2 =
          pool.submit(
              () -> {
                ready.countDown();
                start.await();
                return checkInService.scanAndVerify(
                    inspectorId, evtA.getEventId(), ticketA.getQrCode(), EVENT_TIME);
              });
      ready.await();
      start.countDown();
      CheckInResultDto r1 = f1.get();
      CheckInResultDto r2 = f2.get();
      assertEquals(1, (r1.isValid() ? 1 : 0) + (r2.isValid() ? 1 : 0));
      CheckInResultDto winner = r1.isValid() ? r1 : r2;
      assertEquals(ticketA.getTicketId(), winner.getTicketId());
      assertEquals(ticketA.getSeatNumber(), winner.getSeatNumber());
      assertEquals(CheckInResultDto.VALID_MESSAGE, winner.getMessage());
    } finally {
      pool.shutdownNow();
    }

    assertEquals(
        TicketStatus.CHECKED_IN,
        db.ticketRepository().findById(ticketA.getTicketId()).orElseThrow().getStatus());
    assertFalse(
        checkInService
            .scanAndVerify(inspectorId, evtA.getEventId(), ticketA.getQrCode(), EVENT_TIME)
            .isValid());
    assertFalse(
        db.auditLogRepository()
            .query(new AuditLogFilter(null, null, inspectorId, AuditAction.TICKET_CHECK_IN))
            .isEmpty());
  }

  @Test
  public void expireUncheckedTicketsTransitionsAbsentTicketsAndFinishesEvent_ac21() {
    Event evt = createAndPublishEvent("Drama Show", 5);
    eventService.assignInspector(orgId, evt.getEventId(), inspectorId);
    Ticket checked = buyAndPayTicket(buyerId, evt.getEventId(), "TXN-C1");
    Ticket absent = buyAndPayTicket(otherBuyerId, evt.getEventId(), "TXN-C2");

    assertTrue(
        checkInService
            .scanAndVerify(inspectorId, evt.getEventId(), checked.getQrCode(), EVENT_TIME)
            .isValid());

    assertEquals(0, checkInService.expireUncheckedTickets(evt.getEventId(), EVENT_TIME));
    assertEquals(
        EventStatus.PUBLISHED,
        db.eventRepository().findById(evt.getEventId()).orElseThrow().getStatus());

    int expiredCount =
        checkInService.expireUncheckedTickets(evt.getEventId(), EVENT_TIME.plusDays(1));
    assertEquals(1, expiredCount);
    assertEquals(
        TicketStatus.CHECKED_IN,
        db.ticketRepository().findById(checked.getTicketId()).orElseThrow().getStatus());
    assertEquals(
        TicketStatus.EXPIRED,
        db.ticketRepository().findById(absent.getTicketId()).orElseThrow().getStatus());
    assertEquals(
        EventStatus.FINISHED,
        db.eventRepository().findById(evt.getEventId()).orElseThrow().getStatus());
  }

  @Test
  public void commentsRequireFinishedEventValidTicketNonBlankAndNoDelete_ac10_ac25_ac26() {
    Event evt = createAndPublishEvent("Jazz Night", 5);
    eventService.assignInspector(orgId, evt.getEventId(), inspectorId);
    Ticket checked = buyAndPayTicket(buyerId, evt.getEventId(), "TXN-J1");
    Ticket refunded = buyAndPayTicket(otherBuyerId, evt.getEventId(), "TXN-J2");
    orderService.refundTicket(otherBuyerId, refunded.getTicketId(), NOW.plusHours(1));

    assertThrows(
        RuleViolationException.class,
        () -> commentService.postComment(buyerId, evt.getEventId(), "Too early", EVENT_TIME));

    checkInService.scanAndVerify(inspectorId, evt.getEventId(), checked.getQrCode(), EVENT_TIME);
    checkInService.expireUncheckedTickets(evt.getEventId(), EVENT_TIME.plusDays(1));

    LocalDateTime afterShow = EVENT_TIME.plusDays(1);
    assertThrows(
        RuleViolationException.class,
        () -> commentService.postComment(otherBuyerId, evt.getEventId(), "Refunded", afterShow));
    assertThrows(
        PermissionDeniedException.class,
        () -> commentService.postComment(orgId, evt.getEventId(), "Fake official", afterShow));
    assertThrows(
        ValidationException.class,
        () -> commentService.postComment(buyerId, evt.getEventId(), "  \u3000 ", afterShow));

    Comment posted =
        commentService.postComment(buyerId, evt.getEventId(), "Great acoustics!", afterShow);
    assertEquals("p1", posted.getAuthorUsername());
    List<Comment> all = commentService.listComments(evt.getEventId());
    assertEquals(1, all.size());
    assertEquals("Great acoustics!", all.get(0).getContent());

    for (Method m : CommentService.class.getDeclaredMethods()) {
      String lower = m.getName().toLowerCase();
      assertFalse(lower.contains("delete"));
      assertFalse(lower.contains("remove"));
    }
  }

  private Event createAndPublishEvent(String title, int capacity) {
    Event draft =
        eventService.createDraft(
            orgId,
            EventDraftCommand.standard(
                title,
                EVENT_TIME,
                NOW.minusHours(1),
                Money.of("120.00"),
                capacity,
                new EventDetail("Live", List.of("poster.png"), "", "Consent text", "Main Hall")));
    eventService.submitForAudit(orgId, draft.getEventId());
    return eventService.auditEvent(adminId, draft.getEventId(), true);
  }

  private Ticket buyAndPayTicket(String participantId, String eventId, String txnId) {
    Order order = orderService.submitOrder(participantId, eventId, true, null, NOW);
    orderService.onPaymentSuccess(order.getOrderId(), txnId, NOW.plusMinutes(1));
    return db.ticketRepository().findByOrderId(order.getOrderId()).orElseThrow();
  }
}
