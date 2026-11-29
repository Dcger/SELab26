package com.courseproj.ticketing.di;

import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.service.AuthService;
import com.courseproj.ticketing.service.CheckInService;
import com.courseproj.ticketing.service.CommentService;
import com.courseproj.ticketing.service.EventService;
import com.courseproj.ticketing.service.TicketOrderService;
import com.courseproj.ticketing.service.WaitlistService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Repeatable debug fixture. All sales, expiry, authorization and reviews use the app services. */
public final class ManualSession {
  public final CheckInService gate;
  public final CommentService reviews;
  public final TicketOrderService orders;
  public final String owner;
  public final String inspector;
  public final String visitor;
  public final String buyer;
  public final String absent;
  public final String waiting;
  public final String mainEvent;
  public final String otherEvent;
  public final LocalDateTime show;
  private final EventService events;
  private final WaitlistService queue;
  private final TicketDatabase db;
  private final String admin;
  private LocalDateTime now;

  public ManualSession(TicketDatabase db) {
    this.db = db;
    show = LocalDateTime.now().toLocalDate().atTime(19, 0);
    now = show.minusHours(1);
    var identity = new MockThirdPartyAuthGateway();
    var auth = new AuthService(db, identity, Clock.systemDefaultZone());
    var payments = new MockEscrowPaymentGateway();
    events = new EventService(db, auth, payments);
    orders = new TicketOrderService(db, auth, identity, payments);
    queue = new WaitlistService(db, payments);
    gate = new CheckInService(db, auth);
    reviews = new CommentService(db, auth);
    owner = account(auth, "organizer", UserRole.ORGANIZER);
    inspector = account(auth, "gate", UserRole.INSPECTOR);
    admin = account(auth, "admin", UserRole.ADMIN);
    buyer = account(auth, "alice", UserRole.PARTICIPANT);
    absent = account(auth, "bob", UserRole.PARTICIPANT);
    waiting = account(auth, "carol", UserRole.PARTICIPANT);
    visitor = account(auth, "visitor", UserRole.PARTICIPANT);
    mainEvent = publish("海边音乐会");
    otherEvent = publish("午后放映");
    purchase(buyer, mainEvent);
    purchase(absent, mainEvent);
    purchase(waiting, mainEvent);
    purchase(buyer, otherEvent);
  }

  private static String account(AuthService auth, String name, UserRole role) {
    return auth.register(name, "13800000000", "DemoPass1", role, "PASS-" + name).getUserId();
  }

  private String publish(String title) {
    var detail = new EventDetail(title, List.of(), null, "同意入场须知", "自由座");
    var draft = EventDraftCommand.standard(title, show, show.minusDays(1), Money.of("20"), 2, detail);
    String id = events.createDraft(owner, draft).getEventId();
    events.submitForAudit(owner, id);
    events.auditEvent(admin, id, true);
    return id;
  }

  private void purchase(String participant, String event) {
    var order = orders.submitOrder(participant, event, true, null, now);
    orders.onPaymentSuccess(order.getOrderId(), UUID.randomUUID().toString(), now);
  }

  public Ticket ticket(String user, String event) {
    return orders.listParticipantTickets(user).stream().filter(t -> t.getEventId().equals(event))
        .findFirst().orElseThrow(() -> new IllegalStateException("演示票不存在"));
  }

  public void authorize() {
    events.assignInspector(owner, mainEvent, inspector);
  }

  public CheckInResultDto scan(String code) {
    return gate.scanAndVerify(inspector, mainEvent, code, now);
  }

  public LocalDateTime now() {
    return now;
  }

  public void advanceToNextDay() {
    LocalDateTime next = show.plusDays(1).toLocalDate().atStartOfDay();
    queue.refundUnfilledWaitlist(mainEvent, next);
    gate.expireUncheckedTickets(mainEvent, next);
    now = next;
  }

  public Comment post(String actor, String text) {
    return reviews.postComment(actor, mainEvent, text, now);
  }

  public boolean authorized() {
    return db.userRepository().findInspectorById(inspector).orElseThrow().isAuthorizedFor(mainEvent);
  }
}
