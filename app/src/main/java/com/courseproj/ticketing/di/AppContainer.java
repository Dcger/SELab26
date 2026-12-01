package com.courseproj.ticketing.di;

import android.content.Context;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.RoomTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.infra.db.TicketingRoomDatabase;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.service.AuthService;
import com.courseproj.ticketing.service.CheckInService;
import com.courseproj.ticketing.service.CommentService;
import com.courseproj.ticketing.service.EventService;
import com.courseproj.ticketing.service.SettlementService;
import com.courseproj.ticketing.service.TicketOrderService;
import com.courseproj.ticketing.service.WaitlistService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Standalone application dependency container wiring Room SQLite repositories, rehydrated escrow
 * gateway, monotonic forward-adjustable test clock, business services, and self-healing demo seed.
 */
public class AppContainer {
  public static final String DEMO_ADMIN_USER = "admin";
  public static final String DEMO_ADMIN_PASS = "Admin123!";
  public static final String DEMO_ORG_USER = "org";
  public static final String DEMO_ORG_PASS = "Org123!";
  public static final String DEMO_BUYER_USER = "buyer";
  public static final String DEMO_BUYER_PASS = "Buyer123!";
  public static final String DEMO_BUYER2_USER = "buyer2";
  public static final String DEMO_BUYER2_PASS = "Buyer123!";
  public static final String DEMO_SCANNER_USER = "scanner";
  public static final String DEMO_SCANNER_PASS = "Scan123!";
  private static final String STATE_CLOCK_OFFSET = "clock_offset";
  private static final String STATE_DEMO_SEED_DONE = "demo_seed_complete";
  private static final String STATE_CAPTURED_PREFIX = "escrow_captured:";

  private final TicketDatabase db;
  private final MockThirdPartyAuthGateway authGateway;
  private final MockEscrowPaymentGateway paymentGateway;
  private final MutableAppClock clock;
  private final Runnable clearStorageAction;

  private final AuthService authService;
  private final EventService eventService;
  private final WaitlistService waitlistService;
  private final TicketOrderService ticketOrderService;
  private final SettlementService settlementService;
  private final CheckInService checkInService;
  private final CommentService commentService;
  private volatile String lastNonZeroSyncNotice = "";
  private volatile boolean skipNextRenderSync;
  private volatile long deadlineCleanupRunCount;

  public AppContainer(Context context) {
    this(createRoomBundle(context, new MutableAppClock()));
  }

  private record RoomBundle(TicketDatabase db, MutableAppClock clock, Runnable clearAction) {}

  private static RoomBundle createRoomBundle(Context context, MutableAppClock clock) {
    TicketingRoomDatabase roomDb =
        TicketingRoomDatabase.createPersistent(context, TicketingRoomDatabase.DEFAULT_DB_NAME);
    return new RoomBundle(RoomTicketDatabase.from(roomDb, clock), clock, roomDb::clearAllTables);
  }

  private AppContainer(RoomBundle bundle) {
    this(bundle.db(), bundle.clock(), bundle.clearAction());
  }

  /** Package/test constructor supporting JVM tests without Android Context. */
  public AppContainer(TicketDatabase db, MutableAppClock clock, Runnable clearStorageAction) {
    this.db = db;
    this.clock = clock;
    this.clearStorageAction = clearStorageAction;
    this.authGateway = new MockThirdPartyAuthGateway();
    this.paymentGateway = new MockEscrowPaymentGateway();

    this.authService = new AuthService(db, authGateway, clock);
    this.eventService = new EventService(db, authService, paymentGateway, clock);
    this.waitlistService = new WaitlistService(db, paymentGateway);
    this.ticketOrderService = new TicketOrderService(db, authService, authGateway, paymentGateway);
    this.settlementService = new SettlementService(db, authService, clock);
    this.checkInService = new CheckInService(db, authService);
    this.commentService = new CommentService(db, authService);
    rehydrateEscrowGateway();
    paymentGateway.setCapturedPaymentObserver(
        (orderId, txnId) -> db.putRuntimeValue(STATE_CAPTURED_PREFIX + orderId, txnId));
    restorePersistedClockOffset();
    this.clock.setOffsetSaver(next -> db.putRuntimeValue(STATE_CLOCK_OFFSET, next.toString()));
    this.clock.setOnAdvanceListener(() -> runAllDueDeadlineCleanups(this.clock.now()));
  }

  private void restorePersistedClockOffset() {
    db.findRuntimeValue(STATE_CLOCK_OFFSET)
        .ifPresent(
            raw -> {
              try {
                this.clock.restoreOffset(Duration.parse(raw));
              } catch (DateTimeParseException ex) {
                throw new ValidationException("Corrupted persisted clock_offset: " + raw, ex);
              }
            });
  }

  /**
   * Restores in-memory escrow sessions, bank-captured pending transactions, and retained
   * refund-fee balances from all persisted orders across process restarts.
   */
  public final void rehydrateEscrowGateway() {
    for (Order order : db.orderRepository().findAll()) {
      String capturedTxn =
          db.findRuntimeValue(STATE_CAPTURED_PREFIX + order.getOrderId()).orElse(null);
      paymentGateway.rehydrateOrderSession(order, capturedTxn);
    }
  }

  /** Computes a same-calendar-day show time guaranteed never to cross midnight. */
  public static LocalDateTime computeSameDayShowTime(LocalDateTime now) {
    LocalDateTime lateTonight = now.toLocalDate().atTime(23, 55);
    if (now.isBefore(lateTonight)) {
      return lateTonight;
    }
    LocalDateTime endOfDay = now.toLocalDate().atTime(23, 59, 59);
    if (now.isBefore(endOfDay)) {
      return endOfDay;
    }
    return now.toLocalDate().atTime(LocalTime.MAX);
  }

  /**
   * Seeds demo accounts, rules, events, and a sample ticket on first launch, automatically
   * recovering if a previous first-launch seed was interrupted halfway.
   */
  public void seedDemoDataIfEmpty() {
    if (isDemoSeedComplete()) {
      syncDueDeadlines();
      return;
    }
    if (hasAnyDemoUser()) {
      if (clearStorageAction != null) {
        clearStorageAction.run();
      }
      paymentGateway.clearAllSessions();
      clock.resetToSystemTime();
    }
    paymentGateway.executeAtomically(
        () -> {
          db.transactionManager()
              .runInTransaction(
                  () -> {
                    LocalDateTime now = clock.now();
                    UserAccount admin =
                        authService.register(
                            DEMO_ADMIN_USER,
                            "13600000001",
                            DEMO_ADMIN_PASS,
                            UserRole.ADMIN,
                            "PASS-ADMIN");
                    UserAccount org =
                        authService.register(
                            DEMO_ORG_USER,
                            "13900000001",
                            DEMO_ORG_PASS,
                            UserRole.ORGANIZER,
                            "PASS-ORG");
                    UserAccount buyer =
                        authService.register(
                            DEMO_BUYER_USER,
                            "13800000001",
                            DEMO_BUYER_PASS,
                            UserRole.PARTICIPANT,
                            "PASS-BUYER1");
                    authService.register(
                        DEMO_BUYER2_USER,
                        "13800000002",
                        DEMO_BUYER2_PASS,
                        UserRole.PARTICIPANT,
                        "PASS-BUYER2");
                    UserAccount scanner =
                        authService.register(
                            DEMO_SCANNER_USER,
                            "13700000001",
                            DEMO_SCANNER_PASS,
                            UserRole.INSPECTOR,
                            "PASS-SCAN");
                    settlementService.configureRules(
                        admin.getUserId(), PlatformRule.defaultRule(now));
                    seedSampleEvents(admin, org, buyer, scanner, now);
                    db.putRuntimeValue(STATE_DEMO_SEED_DONE, "true");
                  });
          return null;
        });
  }

  private boolean hasAnyDemoUser() {
    return db.userRepository().findByUsername(DEMO_ADMIN_USER).isPresent()
        || db.userRepository().findByUsername(DEMO_ORG_USER).isPresent()
        || db.userRepository().findByUsername(DEMO_BUYER_USER).isPresent()
        || db.userRepository().findByUsername(DEMO_BUYER2_USER).isPresent()
        || db.userRepository().findByUsername(DEMO_SCANNER_USER).isPresent();
  }

  private boolean isDemoSeedComplete() {
    boolean allDemoUsers =
        db.userRepository().findByUsername(DEMO_ADMIN_USER).isPresent()
            && db.userRepository().findByUsername(DEMO_ORG_USER).isPresent()
            && db.userRepository().findByUsername(DEMO_BUYER_USER).isPresent()
            && db.userRepository().findByUsername(DEMO_BUYER2_USER).isPresent()
            && db.userRepository().findByUsername(DEMO_SCANNER_USER).isPresent();
    if (!allDemoUsers) {
      return false;
    }
    if ("true".equals(db.findRuntimeValue(STATE_DEMO_SEED_DONE).orElse(""))) {
      return true;
    }
    if (hasCompletedLegacyDemoActivity()) {
      db.putRuntimeValue(STATE_DEMO_SEED_DONE, "true");
      return true;
    }
    return false;
  }

  private boolean hasCompletedLegacyDemoActivity() {
    return !db.orderRepository().findAll().isEmpty()
        || !db.eventRepository().findByStatus(EventStatus.PUBLISHED).isEmpty()
        || !db.eventRepository().findByStatus(EventStatus.FINISHED).isEmpty()
        || !db.eventRepository().findByStatus(EventStatus.CANCELED).isEmpty();
  }

  private void seedSampleEvents(
      UserAccount admin,
      UserAccount org,
      UserAccount buyer,
      UserAccount scanner,
      LocalDateTime now) {
    LocalDateTime sameDayShow = computeSameDayShowTime(now);
    LocalDateTime startOfToday = now.toLocalDate().atStartOfDay();
    Event todayShow =
        publishSample(
            org,
            admin,
            scanner,
            EventDraftCommand.standard(
                "校园草坪音乐节（今日可购可检票）",
                sameDayShow,
                startOfToday,
                Money.of("120.00"),
                10,
                new EventDetail(
                    "户外现场音乐演出，今日即可体验购票与扫码核验。",
                    List.of("poster_music.png"),
                    "https://media.mock/music.mp4",
                    "本人已知晓阶梯退票与检票规则。",
                    "南操场大舞台")));

    Order sampleOrder =
        ticketOrderService.submitOrder(buyer.getUserId(), todayShow.getEventId(), true, null, now);
    ticketOrderService.onPaymentSuccess(sampleOrder.getOrderId(), "TXN-DEMO-001", now);

    publishSample(
        org,
        admin,
        scanner,
        new EventDraftCommand(
            "交响乐新年专场（实名+限量2座）",
            now.plusDays(10),
            now.minusHours(1),
            Money.of("200.00"),
            2,
            true,
            "https://org-auth.mock/verify",
            new EventDetail(
                "实名制限量专场，满员后可测试预付款候补队列。",
                List.of("poster_symphony.png"),
                "",
                "同意实名制购票与退票手续费条款。",
                "大礼堂音乐厅")));

    publishSample(
        org,
        admin,
        scanner,
        EventDraftCommand.standard(
            "春季巡演标准场（10座测30%与退票）",
            now.plusDays(8),
            now.minusHours(1),
            Money.of("100.00"),
            10,
            new EventDetail(
                "标准10座场次，方便测试30%余票分界、阶梯退票与推迟免责退票。",
                List.of("poster_tour.png"),
                "",
                "本人同意阶梯退票与场次变更规则。",
                "体育馆 A 区")));

    Event pendingShow =
        eventService.createDraft(
            org.getUserId(),
            EventDraftCommand.standard(
                "人工智能前沿论坛（待管理员审核）",
                now.plusDays(15),
                now.plusDays(1),
                Money.of("88.00"),
                50,
                new EventDetail(
                    "待审核演示活动，可在管理员控制台执行通过或驳回。",
                    List.of("poster_ai.png"),
                    "",
                    "同意参会知情同意书。",
                    "报告厅 B101")));
    eventService.submitForAudit(org.getUserId(), pendingShow.getEventId());
  }

  private Event publishSample(
      UserAccount org, UserAccount admin, UserAccount scanner, EventDraftCommand command) {
    Event draft = eventService.createDraft(org.getUserId(), command);
    eventService.submitForAudit(org.getUserId(), draft.getEventId());
    Event published = eventService.auditEvent(admin.getUserId(), draft.getEventId(), true);
    eventService.assignInspector(org.getUserId(), published.getEventId(), scanner.getUserId());
    return published;
  }

  /** Resets database, escrow sessions, and simulated clock, then re-seeds demo data cleanly. */
  public void resetDemoData() {
    if (clearStorageAction != null) {
      clearStorageAction.run();
    }
    paymentGateway.clearAllSessions();
    clock.resetToSystemTime();
    skipNextRenderSync = false;
    lastNonZeroSyncNotice = "";
    db.putRuntimeValue(STATE_CLOCK_OFFSET, Duration.ZERO.toString());
    db.putRuntimeValue(STATE_DEMO_SEED_DONE, "false");
    seedDemoDataIfEmpty();
  }

  /**
   * Executes coordinated post-deadline cleanup for a single target event: sweeps expired pending
   * orders, refunds unfilled waitlists, and expires unchecked tickets / finishes the event.
   */
  public String runDeadlineCleanup(String eventId, LocalDateTime atTime) {
    int closedOrders = ticketOrderService.sweepExpiredOrders(atTime);
    int refundedWaitlist = waitlistService.refundUnfilledWaitlist(eventId, atTime);
    int expiredTickets = checkInService.expireUncheckedTickets(eventId, atTime);
    return "超时关单: "
        + closedOrders
        + " | 候补全退: "
        + refundedWaitlist
        + " | 缺席过期: "
        + expiredTickets;
  }

  /**
   * Executes coordinated post-deadline cleanup across all events whose check-in dates have passed
   * at {@code atTime}, and sweeps all expired pending orders. Automatically invoked whenever the
   * business clock advances or screens synchronize.
   */
  public String runAllDueDeadlineCleanups(LocalDateTime atTime) {
    deadlineCleanupRunCount++;
    int closedOrders =
        db.orderRepository().findExpiredPendingOrders(atTime).isEmpty()
            ? 0
            : ticketOrderService.sweepExpiredOrders(atTime);
    int refundedWaitlist = 0;
    int expiredTickets = 0;
    int finishedEvents = 0;
    List<Event> alreadyFinished = db.eventRepository().findByStatus(EventStatus.FINISHED);
    for (Event ev : db.eventRepository().findByStatus(EventStatus.PUBLISHED)) {
      if (ev.isCheckInClosed(atTime)) {
        refundedWaitlist += waitlistService.refundUnfilledWaitlist(ev.getEventId(), atTime);
        expiredTickets += checkInService.expireUncheckedTickets(ev.getEventId(), atTime);
        finishedEvents++;
      }
    }
    for (Event ev : alreadyFinished) {
      if (!db.waitlistRepository().findActiveQueueByEventOrdered(ev.getEventId()).isEmpty()) {
        refundedWaitlist += waitlistService.refundUnfilledWaitlist(ev.getEventId(), atTime);
      }
      if (ev.isCheckInClosed(atTime) && hasUnusedTicket(ev.getEventId())) {
        expiredTickets += checkInService.expireUncheckedTickets(ev.getEventId(), atTime);
      }
    }
    String summary =
        "已完结到期场次: "
            + finishedEvents
            + " | 超时关单: "
            + closedOrders
            + " | 候补全退: "
            + refundedWaitlist
            + " | 缺席过期: "
            + expiredTickets;
    lastNonZeroSyncNotice =
        (finishedEvents + closedOrders + refundedWaitlist + expiredTickets) > 0 ? summary : "";
    return summary;
  }

  private boolean hasUnusedTicket(String eventId) {
    return db.ticketRepository().findByEventId(eventId).stream()
        .anyMatch(t -> t.getStatus() == TicketStatus.UNUSED);
  }

  /** Synchronizes expired pending orders and due event deadlines against current clock time. */
  public String syncDueDeadlines() {
    skipNextRenderSync = false;
    return runAllDueDeadlineCleanups(clock.now());
  }

  /** Synchronizes due deadlines on UI render while skipping duplicate pass right after advance. */
  public String syncDueDeadlinesOnRender() {
    if (skipNextRenderSync) {
      skipNextRenderSync = false;
      return "";
    }
    return runAllDueDeadlineCleanups(clock.now());
  }

  /** Advances the business clock forward and returns any non-empty automatic cleanup notice. */
  public String advanceClockAndSync(Duration delta) {
    lastNonZeroSyncNotice = "";
    clock.advance(delta);
    if (!delta.isZero()) {
      skipNextRenderSync = true;
    }
    return lastNonZeroSyncNotice;
  }

  /** Returns cumulative count of due-deadline cleanup executions on this container. */
  public long deadlineCleanupRunCount() {
    return deadlineCleanupRunCount;
  }

  /** Lists active PENDING orders belonging to a participant across all event states. */
  public List<Order> listUserPendingOrders(String participantUserId) {
    return ticketOrderService.listParticipantPendingOrders(participantUserId);
  }

  public MutableAppClock clock() {
    return clock;
  }

  public LocalDateTime now() {
    return clock.now();
  }

  public MockThirdPartyAuthGateway authGateway() {
    return authGateway;
  }

  public MockEscrowPaymentGateway paymentGateway() {
    return paymentGateway;
  }

  public AuthService authService() {
    return authService;
  }

  public EventService eventService() {
    return eventService;
  }

  public TicketOrderService ticketOrderService() {
    return ticketOrderService;
  }

  public WaitlistService waitlistService() {
    return waitlistService;
  }

  public SettlementService settlementService() {
    return settlementService;
  }

  public CheckInService checkInService() {
    return checkInService;
  }

  public CommentService commentService() {
    return commentService;
  }
}
