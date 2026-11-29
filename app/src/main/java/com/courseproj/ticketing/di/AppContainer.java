package com.courseproj.ticketing.di;

import android.content.Context;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.gateway.MockEscrowPaymentGateway;
import com.courseproj.ticketing.gateway.MockThirdPartyAuthGateway;
import com.courseproj.ticketing.infra.db.RoomTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketDatabase;
import com.courseproj.ticketing.infra.db.TicketingRoomDatabase;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.service.AuthService;
import com.courseproj.ticketing.service.CheckInService;
import com.courseproj.ticketing.service.CommentService;
import com.courseproj.ticketing.service.EventService;
import com.courseproj.ticketing.service.SettlementService;
import com.courseproj.ticketing.service.TicketOrderService;
import com.courseproj.ticketing.service.WaitlistService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Standalone application dependency container wiring Room SQLite repositories, mock gateways,
 * services, and initial demo seed data for manual acceptance testing.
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

  private final TicketDatabase db;
  private final MockThirdPartyAuthGateway authGateway;
  private final MockEscrowPaymentGateway paymentGateway;
  private final Clock clock;

  private final AuthService authService;
  private final EventService eventService;
  private final WaitlistService waitlistService;
  private final TicketOrderService ticketOrderService;
  private final SettlementService settlementService;
  private final CheckInService checkInService;
  private final CommentService commentService;

  public AppContainer(Context context) {
    this.clock = Clock.systemDefaultZone();
    TicketingRoomDatabase roomDb =
        TicketingRoomDatabase.createPersistent(context, TicketingRoomDatabase.DEFAULT_DB_NAME);
    this.db = RoomTicketDatabase.from(roomDb, clock);
    this.authGateway = new MockThirdPartyAuthGateway();
    this.paymentGateway = new MockEscrowPaymentGateway();

    this.authService = new AuthService(db, authGateway, clock);
    this.eventService = new EventService(db, authService, paymentGateway, clock);
    this.waitlistService = new WaitlistService(db, paymentGateway);
    this.ticketOrderService = new TicketOrderService(db, authService, authGateway, paymentGateway);
    this.settlementService = new SettlementService(db, authService, clock);
    this.checkInService = new CheckInService(db, authService);
    this.commentService = new CommentService(db, authService);
  }

  /** Seeds idempotent demo accounts, events, and a sample ticket on first launch. */
  public void seedDemoDataIfEmpty() {
    if (db.userRepository().findByUsername(DEMO_ADMIN_USER).isPresent()) {
      return;
    }
    LocalDateTime now = LocalDateTime.now(clock);
    UserAccount admin =
        authService.register(
            DEMO_ADMIN_USER, "13600000001", DEMO_ADMIN_PASS, UserRole.ADMIN, "PASS-ADMIN");
    UserAccount org =
        authService.register(
            DEMO_ORG_USER, "13900000001", DEMO_ORG_PASS, UserRole.ORGANIZER, "PASS-ORG");
    UserAccount buyer =
        authService.register(
            DEMO_BUYER_USER, "13800000001", DEMO_BUYER_PASS, UserRole.PARTICIPANT, "PASS-BUYER1");
    authService.register(
        DEMO_BUYER2_USER, "13800000002", DEMO_BUYER2_PASS, UserRole.PARTICIPANT, "PASS-BUYER2");
    UserAccount scanner =
        authService.register(
            DEMO_SCANNER_USER, "13700000001", DEMO_SCANNER_PASS, UserRole.INSPECTOR, "PASS-SCAN");

    settlementService.configureRules(admin.getUserId(), PlatformRule.defaultRule(now));

    Event todayShow =
        eventService.createDraft(
            org.getUserId(),
            EventDraftCommand.standard(
                "校园草坪音乐节（今日可检票）",
                now.plusHours(3),
                now.minusHours(2),
                Money.of("120.00"),
                10,
                new EventDetail(
                    "户外现场音乐演出，今日即可体验购票与扫码核验。",
                    List.of("poster_music.png"),
                    "入场请出示电子票二维码",
                    "本人已知晓阶梯退票与检票规则。",
                    "南操场大舞台")));
    eventService.submitForAudit(org.getUserId(), todayShow.getEventId());
    eventService.auditEvent(admin.getUserId(), todayShow.getEventId(), true);
    eventService.assignInspector(org.getUserId(), todayShow.getEventId(), scanner.getUserId());

    Order sampleOrder =
        ticketOrderService.submitOrder(buyer.getUserId(), todayShow.getEventId(), true, null, now);
    ticketOrderService.onPaymentSuccess(sampleOrder.getOrderId(), "TXN-DEMO-001", now);

    Event realNameShow =
        eventService.createDraft(
            org.getUserId(),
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
                    "需持有效实名认证令牌购票",
                    "同意实名制购票与退票手续费条款。",
                    "大礼堂音乐厅")));
    eventService.submitForAudit(org.getUserId(), realNameShow.getEventId());
    eventService.auditEvent(admin.getUserId(), realNameShow.getEventId(), true);
    eventService.assignInspector(org.getUserId(), realNameShow.getEventId(), scanner.getUserId());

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
                    "审核通过后正式开售",
                    "同意参会知情同意书。",
                    "报告厅 B101")));
    eventService.submitForAudit(org.getUserId(), pendingShow.getEventId());
  }

  public TicketDatabase database() {
    return db;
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
