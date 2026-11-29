package com.courseproj.ticketing.ui.client;

import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.OrganizerStatsDto;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.ui.common.UiKit;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * Client UI module hosting participant storefront/ticket views and organizer management views
 * corresponding to UML {@code ClientUI}.
 */
public class ClientDashboardActivity extends AppCompatActivity {
  private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

  private String userId;
  private UserRole role;
  private String username;
  private LinearLayout root;
  private String searchKeyword = "";

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    userId = getIntent().getStringExtra(UiKit.EXTRA_USER_ID);
    role = UserRole.valueOf(getIntent().getStringExtra(UiKit.EXTRA_USER_ROLE));
    username = getIntent().getStringExtra(UiKit.EXTRA_USERNAME);
    setTitle((role == UserRole.PARTICIPANT ? "参与者主页 - " : "组织方工作台 - ") + username);
    root = UiKit.createScrollableRoot(this);
    refresh();
  }

  private void refresh() {
    root.removeAllViews();
    if (role == UserRole.PARTICIPANT) {
      renderParticipantView();
    } else {
      renderOrganizerView();
    }
  }

  private void renderParticipantView() {
    AppContainer c = UiKit.container(this);
    LinearLayout searchCard = UiKit.card(this);
    searchCard.addView(UiKit.heading(this, "活动搜索（余票脱敏）"));
    EditText kwEt = UiKit.input(this, "输入关键词搜索活动", searchKeyword);
    searchCard.addView(kwEt);
    searchCard.addView(
        UiKit.button(
            this,
            "搜索 / 刷新",
            v -> {
              searchKeyword = UiKit.textOf(kwEt);
              refresh();
            }));
    root.addView(searchCard);

    List<ParticipantEventView> events =
        c.eventService()
            .searchEventsForParticipant(
                new EventSearchCriteria(searchKeyword, null, null, null, true));
    root.addView(UiKit.heading(this, "可报名活动 (" + events.size() + ")"));
    for (ParticipantEventView ev : events) {
      LinearLayout card = UiKit.card(this);
      card.addView(UiKit.body(this, "【" + ev.getTitle() + "】"));
      card.addView(
          UiKit.body(
              this,
              "票价: ¥"
                  + ev.getPrice()
                  + " | 余票状态: "
                  + ev.getRemainingStatus()
                  + (ev.isDelayed() ? " | 已推迟(可免责全退)" : "")));
      card.addView(
          UiKit.body(
              this,
              "时间: "
                  + ev.getEventTime().format(TIME_FMT)
                  + " | 实名要求: "
                  + (ev.isRequireRealName() ? "是" : "否")));
      card.addView(
          UiKit.body(
              this,
              "规则快照: 佣金 "
                  + ev.getDisplayedCommissionRate()
                  + " / 取消违约 "
                  + ev.getDisplayedCancelPenaltyRate()));
      card.addView(UiKit.button(this, "购票 / 预付款候补", v -> showPurchaseDialog(ev)));
      card.addView(UiKit.button(this, "查看 / 发表评论", v -> showCommentsDialog(ev)));
      root.addView(card);
    }

    renderParticipantTickets(c);
  }

  private void renderParticipantTickets(AppContainer c) {
    List<Ticket> myTickets = c.ticketOrderService().listParticipantTickets(userId);
    root.addView(UiKit.heading(this, "我的门票 (" + myTickets.size() + ")"));
    for (Ticket t : myTickets) {
      LinearLayout card = UiKit.card(this);
      card.addView(
          UiKit.body(
              this,
              "票号: "
                  + t.getTicketId()
                  + "\n状态: "
                  + t.getStatus()
                  + " | 座位: "
                  + (t.getSeatNumber() == null ? "候补待分配" : t.getSeatNumber())
                  + " | 实付: ¥"
                  + t.getPaidAmount()));
      if (t.getQrCode() != null && t.getStatus() == TicketStatus.UNUSED) {
        card.addView(
            UiKit.button(
                this,
                "出示核验二维码",
                v ->
                    UiKit.showQrDialog(
                        this,
                        "电子票二维码（单次有效）",
                        t.getQrCode(),
                        "座位: " + t.getSeatNumber() + " | 状态: " + t.getStatus())));
      }
      if (t.getStatus() == TicketStatus.UNUSED || t.getStatus() == TicketStatus.WAITLISTING) {
        card.addView(UiKit.button(this, "申请退票", v -> performRefund(t.getTicketId())));
      }
      root.addView(card);
    }
  }

  private void showPurchaseDialog(ParticipantEventView ev) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = UiKit.dp(this, 16);
    box.setPadding(pad, pad, pad, pad);
    box.addView(UiKit.body(this, "知情同意书：" + ev.getDetail().getInformedConsentText()));
    CheckBox consentCb = new CheckBox(this);
    consentCb.setText("我已阅读并同意以上条款（不勾选可测拦截）");
    consentCb.setChecked(true);
    box.addView(consentCb);

    EditText tokenEt = UiKit.input(this, "活动实名令牌（填 INVALID 测拦截）", "PASS-EVENT");
    if (ev.isRequireRealName()) {
      box.addView(tokenEt);
    }

    new AlertDialog.Builder(this)
        .setTitle("购票确认 - " + ev.getTitle())
        .setView(box)
        .setPositiveButton(
            "下单并完成支付",
            (d, w) -> submitOrder(ev, consentCb.isChecked(), UiKit.textOf(tokenEt), true))
        .setNeutralButton(
            "仅下单不支付",
            (d, w) -> submitOrder(ev, consentCb.isChecked(), UiKit.textOf(tokenEt), false))
        .setNegativeButton("取消", null)
        .show();
  }

  private void submitOrder(
      ParticipantEventView ev, boolean consent, String token, boolean payImmediately) {
    try {
      AppContainer c = UiKit.container(this);
      LocalDateTime now = LocalDateTime.now();
      Order order =
          c.ticketOrderService()
              .submitOrder(
                  userId, ev.getEventId(), consent, ev.isRequireRealName() ? token : null, now);
      if (payImmediately) {
        c.ticketOrderService()
            .onPaymentSuccess(order.getOrderId(), "TXN-" + UUID.randomUUID(), now);
        UiKit.toast(this, "支付成功！模式：" + order.getMode());
      } else {
        UiKit.toast(this, "已生成待支付订单：" + order.getOrderId() + "（可在管理员台清扫超时）");
      }
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "下单/支付失败", ex.getMessage());
    }
  }

  private void performRefund(String ticketId) {
    try {
      Ticket refunded =
          UiKit.container(this).ticketOrderService().refundTicket(userId, ticketId,
              LocalDateTime.now());
      UiKit.toast(this, "退票成功，状态更新为：" + refunded.getStatus());
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "退票失败", ex.getMessage());
    }
  }

  private void showCommentsDialog(ParticipantEventView ev) {
    AppContainer c = UiKit.container(this);
    List<Comment> list = c.commentService().listComments(ev.getEventId());
    StringBuilder sb = new StringBuilder();
    if (list.isEmpty()) {
      sb.append("暂无评论。");
    } else {
      for (Comment cm : list) {
        sb.append(cm.getAuthorUsername())
            .append(": ")
            .append(cm.getContent())
            .append("\n");
      }
    }
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = UiKit.dp(this, 16);
    box.setPadding(pad, pad, pad, pad);
    box.addView(UiKit.body(this, sb.toString()));
    EditText contentEt = UiKit.input(this, "输入评价内容（需活动完结且持有效票）", "");
    box.addView(contentEt);

    new AlertDialog.Builder(this)
        .setTitle("活动评论 - " + ev.getTitle())
        .setView(box)
        .setPositiveButton(
            "发表评论",
            (d, w) -> {
              try {
                c.commentService()
                    .postComment(
                        userId, ev.getEventId(), UiKit.textOf(contentEt), LocalDateTime.now());
                UiKit.toast(this, "评论发表成功");
              } catch (RuntimeException ex) {
                UiKit.alert(this, "发评被拦截", ex.getMessage());
              }
            })
        .setNegativeButton("关闭", null)
        .show();
  }

  private void renderOrganizerView() {
    AppContainer c = UiKit.container(this);
    root.addView(UiKit.button(this, "+ 新建活动草稿", v -> showCreateDraftDialog()));
    root.addView(UiKit.button(this, "刷新列表", v -> refresh()));

    List<Event> events = c.database().eventRepository().findByOrganizerId(userId);
    root.addView(UiKit.heading(this, "我组织的活动 (" + events.size() + ")"));
    for (Event ev : events) {
      LinearLayout card = UiKit.card(this);
      card.addView(UiKit.body(this, "【" + ev.getTitle() + "】 (" + ev.getStatus() + ")"));
      card.addView(
          UiKit.body(
              this,
              "票价: ¥"
                  + ev.getPrice()
                  + " | 已售/预占/容量: "
                  + ev.getSoldCount()
                  + "/"
                  + ev.getReservedCount()
                  + "/"
                  + ev.getMaxCapacity()
                  + " | 推迟次数: "
                  + ev.getEventDelayCount()));
      if (ev.getStatus() == EventStatus.DRAFT || ev.getStatus() == EventStatus.REJECTED) {
        card.addView(
            UiKit.button(
                this,
                "提交平台审核（固化费率快照）",
                v -> runOrgAction(() -> c.eventService().submitForAudit(userId, ev.getEventId()),
                    "已提交审核")));
      }
      if (ev.getStatus() == EventStatus.PUBLISHED) {
        card.addView(
            UiKit.button(
                this,
                "免费扩容 +5 座",
                v -> runOrgAction(
                    () -> c.eventService().expandCapacity(userId, ev.getEventId(), 5,
                        LocalDateTime.now()),
                    "扩容成功")));
        card.addView(
            UiKit.button(
                this,
                "推迟活动 (+7天)",
                v -> runOrgAction(
                    () -> c.eventService().delayEvent(userId, ev.getEventId(),
                        ev.getEventTime().plusDays(7), LocalDateTime.now()),
                    "活动已推迟")));
        card.addView(
            UiKit.button(
                this,
                "取消活动并全额退款",
                v -> runOrgAction(
                    () -> c.eventService().cancelEvent(userId, ev.getEventId(),
                        LocalDateTime.now()),
                    "活动已取消并退款")));
        card.addView(
            UiKit.button(
                this,
                "授权演示检票员 (scanner)",
                v -> assignDemoInspector(ev.getEventId())));
        card.addView(
            UiKit.button(
                this,
                "模拟次日完结并过期未验票",
                v -> runOrgAction(
                    () -> c.checkInService().expireUncheckedTickets(ev.getEventId(),
                        ev.getEventTime().plusDays(1)),
                    "已完结活动并处理缺席票")));
      }
      if (ev.getMaxCapacity() > 0) {
        card.addView(UiKit.button(this, "查看脱敏统计与收益", v -> showStats(ev.getEventId())));
      }
      root.addView(card);
    }
  }

  private void showCreateDraftDialog() {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = UiKit.dp(this, 16);
    box.setPadding(pad, pad, pad, pad);
    EditText titleEt = UiKit.input(this, "活动标题", "春季摇滚夜");
    EditText priceEt = UiKit.input(this, "票价（元）", "150.00");
    EditText capEt = UiKit.input(this, "总容量", "20");
    CheckBox realNameCb = new CheckBox(this);
    realNameCb.setText("要求活动实名购票");
    box.addView(titleEt);
    box.addView(priceEt);
    box.addView(capEt);
    box.addView(realNameCb);

    new AlertDialog.Builder(this)
        .setTitle("新建活动草稿")
        .setView(box)
        .setPositiveButton(
            "创建",
            (d, w) -> {
              try {
                LocalDateTime now = LocalDateTime.now();
                boolean rn = realNameCb.isChecked();
                EventDraftCommand cmd =
                    new EventDraftCommand(
                        UiKit.textOf(titleEt),
                        now.plusDays(10),
                        now.minusMinutes(10),
                        Money.of(UiKit.textOf(priceEt)),
                        Integer.parseInt(UiKit.textOf(capEt)),
                        rn,
                        rn ? "https://org-auth.mock/verify" : null,
                        new EventDetail(
                            "现场活动简介",
                            List.of("poster.png"),
                            "请提前入场",
                            "同意退票与检票规则",
                            "主会场"));
                UiKit.container(this).eventService().createDraft(userId, cmd);
                UiKit.toast(this, "草稿创建成功");
                refresh();
              } catch (RuntimeException ex) {
                UiKit.alert(this, "创建失败", ex.getMessage());
              }
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private void assignDemoInspector(String eventId) {
    try {
      AppContainer c = UiKit.container(this);
      UserAccount scanner =
          c.database()
              .userRepository()
              .findByUsername(AppContainer.DEMO_SCANNER_USER)
              .orElseThrow();
      c.eventService().assignInspector(userId, eventId, scanner.getUserId());
      UiKit.toast(this, "已授权检票员 scanner");
    } catch (RuntimeException ex) {
      UiKit.alert(this, "授权失败", ex.getMessage());
    }
  }

  private void showStats(String eventId) {
    try {
      OrganizerStatsDto s =
          UiKit.container(this)
              .settlementService()
              .viewDesensitizedStats(userId, eventId, LocalDateTime.now());
      UiKit.alert(
          this,
          "脱敏统计（零购票人隐私）",
          "总容量: "
              + s.maxCapacity()
              + "\n有效持票人数: "
              + s.activeParticipantCount()
              + "\n余票档位: "
              + s.remainingStatus()
              + "\n按日销量: "
              + s.salesCountByDate()
              + "\n总票房: ¥"
              + s.grossTicketRevenue()
              + "\n预估/已结算净收益: ¥"
              + s.estimatedOrSettledNetIncome()
              + "\n组织方累计推迟次数: "
              + s.organizerDelayCount());
    } catch (RuntimeException ex) {
      UiKit.alert(this, "查询统计失败", ex.getMessage());
    }
  }

  private void runOrgAction(Runnable action, String successMsg) {
    try {
      action.run();
      UiKit.toast(this, successMsg);
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "操作失败", ex.getMessage());
    }
  }
}
