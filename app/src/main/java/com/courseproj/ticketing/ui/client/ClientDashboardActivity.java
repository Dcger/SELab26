package com.courseproj.ticketing.ui.client;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.dto.EventSearchCriteria;
import com.courseproj.ticketing.dto.ParticipantEventView;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.RemainingStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.ui.common.UiKit;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Client UI module hosting participant storefront/ticket/comment views and delegating organizer
 * workflows to {@link OrganizerViewRenderer}, corresponding to UML {@code ClientUI}.
 */
public class ClientDashboardActivity extends AppCompatActivity {
  private static final String[] STATUS_LABELS = {"全部余票状态", "AMPLE(充裕)", "TIGHT(紧张)",
      "SOLD_OUT(无票)"};

  private String userId;
  private UserRole role;
  private LinearLayout root;
  private String searchKeyword = "";
  private int selectedStatusIndex;
  private boolean includeUpcoming = true;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    userId = getIntent().getStringExtra(UiKit.EXTRA_USER_ID);
    String roleRaw = getIntent().getStringExtra(UiKit.EXTRA_USER_ROLE);
    String username = getIntent().getStringExtra(UiKit.EXTRA_USERNAME);
    if (userId == null || roleRaw == null) {
      finish();
      return;
    }
    role = UserRole.valueOf(roleRaw);
    setTitle((role == UserRole.PARTICIPANT ? "参与者主页 - " : "组织方工作台 - ") + username);
    root = UiKit.createScrollableRoot(this);
    refresh();
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (root != null) {
      refresh();
    }
  }

  private void refresh() {
    root.removeAllViews();
    UiKit.addClockBanner(this, root, this::refresh);
    if (role == UserRole.PARTICIPANT) {
      renderParticipantView();
    } else {
      new OrganizerViewRenderer(this, userId, root, this::refresh).render();
    }
  }

  private void renderParticipantView() {
    AppContainer c = UiKit.container(this);
    renderSearchCard();
    renderPublishedEvents(c);
    renderPendingOrders(c);
    renderParticipantTickets(c);
    renderFinishedEventsForComments(c);
  }

  private void renderSearchCard() {
    LinearLayout searchCard = UiKit.card(this);
    searchCard.addView(UiKit.heading(this, "活动搜索（余票脱敏）"));
    EditText kwEt = UiKit.input(this, "输入关键词搜索活动", searchKeyword);
    Spinner statusSpinner = new Spinner(this);
    statusSpinner.setAdapter(
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, STATUS_LABELS));
    statusSpinner.setSelection(selectedStatusIndex);
    CheckBox upcomingCb = new CheckBox(this);
    upcomingCb.setText("包含即将开售活动");
    upcomingCb.setChecked(includeUpcoming);
    searchCard.addView(kwEt);
    searchCard.addView(statusSpinner);
    searchCard.addView(upcomingCb);
    searchCard.addView(
        UiKit.button(
            this,
            "搜索 / 刷新",
            v -> {
              searchKeyword = UiKit.textOf(kwEt);
              selectedStatusIndex = statusSpinner.getSelectedItemPosition();
              includeUpcoming = upcomingCb.isChecked();
              refresh();
            }));
    root.addView(searchCard);
  }

  private RemainingStatus selectedRemainingFilter() {
    if (selectedStatusIndex == 1) {
      return RemainingStatus.AMPLE;
    }
    if (selectedStatusIndex == 2) {
      return RemainingStatus.TIGHT;
    }
    if (selectedStatusIndex == 3) {
      return RemainingStatus.SOLD_OUT;
    }
    return null;
  }

  private void renderPublishedEvents(AppContainer c) {
    List<ParticipantEventView> events =
        c.eventService()
            .searchEventsForParticipant(
                new EventSearchCriteria(
                    searchKeyword, null, null, selectedRemainingFilter(), includeUpcoming));
    root.addView(UiKit.heading(this, "已发布活动 (" + events.size() + ")"));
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
                  + (ev.isDelayed() ? " | 已推迟(免责全退)" : "")));
      card.addView(
          UiKit.body(
              this,
              "开演: "
                  + UiKit.formatTime(ev.getEventTime())
                  + " | 开售: "
                  + UiKit.formatTime(ev.getSaleStartTime())
                  + " | 实名: "
                  + (ev.isRequireRealName() ? "是" : "否")));
      card.addView(UiKit.button(this, "查看活动详情与规则", v -> showEventDetail(ev)));
      card.addView(UiKit.button(this, "购票 / 预付款候补", v -> showPurchaseDialog(ev)));
      card.addView(
          UiKit.button(this, "评论区", v -> showCommentsDialog(ev.getEventId(), ev.getTitle())));
      root.addView(card);
    }
  }

  private void renderPendingOrders(AppContainer c) {
    List<Order> pending = c.listUserPendingOrders(userId);
    if (pending.isEmpty()) {
      return;
    }
    root.addView(UiKit.heading(this, "我的待支付订单 (" + pending.size() + ")"));
    for (Order o : pending) {
      LinearLayout card = UiKit.card(this);
      card.addView(
          UiKit.body(
              this,
              "订单: "
                  + o.getOrderId().substring(0, Math.min(8, o.getOrderId().length()))
                  + " | 模式: "
                  + o.getMode()
                  + " | 金额: ¥"
                  + o.getAmount()
                  + "\n截止支付: "
                  + UiKit.formatTime(o.getExpiresAt())));
      card.addView(
          UiKit.button(
              this,
              "完成托管支付",
              v -> completePendingPayment(o.getOrderId())));
      card.addView(
          UiKit.button(
              this,
              "取消/关闭待支付订单",
              v -> cancelPendingOrder(o.getOrderId())));
      root.addView(card);
    }
  }

  private void renderParticipantTickets(AppContainer c) {
    List<Ticket> myTickets = c.ticketOrderService().listParticipantTickets(userId);
    root.addView(UiKit.heading(this, "我的门票与候补 (" + myTickets.size() + ")"));
    for (Ticket t : myTickets) {
      LinearLayout card = UiKit.card(this);
      String eventTitle =
          c.database()
              .eventRepository()
              .findById(t.getEventId())
              .map(Event::getTitle)
              .orElse(t.getEventId());
      String extraLine = "";
      if (t.getStatus() == TicketStatus.WAITLISTING) {
        Optional<WaitlistEntry> wl = c.findActiveWaitlistEntry(userId, t.getEventId());
        extraLine =
            wl.map(e -> "\n候补排队序号: #" + e.getQueueNumber() + "（有退票/扩容将自动递补，到期未成全额退费）")
                .orElse("\n候补队列等待中");
      }
      card.addView(
          UiKit.body(
              this,
              "【"
                  + eventTitle
                  + "】\n状态: "
                  + t.getStatus()
                  + " | 座位: "
                  + (t.getSeatNumber() == null ? "待分配" : t.getSeatNumber())
                  + " | 实付: ¥"
                  + t.getPaidAmount()
                  + extraLine));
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
        card.addView(UiKit.button(this, "申请退票", v -> performRefund(t.getTicketId())));
      }
      card.addView(
          UiKit.button(this, "查看 / 发表评论", v -> showCommentsDialog(t.getEventId(), eventTitle)));
      root.addView(card);
    }
  }

  private void renderFinishedEventsForComments(AppContainer c) {
    List<Event> finished = c.database().eventRepository().findByStatus(EventStatus.FINISHED);
    if (finished.isEmpty()) {
      return;
    }
    root.addView(UiKit.heading(this, "已完结活动（可查看与发表评价）(" + finished.size() + ")"));
    for (Event ev : finished) {
      LinearLayout card = UiKit.card(this);
      card.addView(
          UiKit.body(
              this,
              "【" + ev.getTitle() + "】 已完结 | 原定: " + UiKit.formatTime(ev.getEventTime())));
      card.addView(
          UiKit.button(
              this, "打开事后评论区", v -> showCommentsDialog(ev.getEventId(), ev.getTitle())));
      root.addView(card);
    }
  }

  private void showEventDetail(ParticipantEventView ev) {
    EventDetail d = ev.getDetail();
    UiKit.alert(
        this,
        ev.getTitle(),
        "简介: "
            + d.getDescription()
            + "\n图片: "
            + d.getImageUrls()
            + "\n视频: "
            + (d.getVideoUrl().isEmpty() ? "无" : d.getVideoUrl())
            + "\n座位说明: "
            + d.getSeatLayoutInfo()
            + "\n开售时间: "
            + UiKit.formatTime(ev.getSaleStartTime())
            + "\n举办时间: "
            + UiKit.formatTime(ev.getEventTime())
            + "\n平台快照: 佣金 "
            + ev.getDisplayedCommissionRate()
            + " / 取消违约 "
            + ev.getDisplayedCancelPenaltyRate()
            + "\n知情同意书: "
            + d.getInformedConsentText());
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

    EditText tokenEt = UiKit.input(this, "活动实名令牌（填 INVALID/TIMEOUT 测拦截）", "PASS-EVENT");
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
            "仅下单不支付（测超时）",
            (d, w) -> submitOrder(ev, consentCb.isChecked(), UiKit.textOf(tokenEt), false))
        .setNegativeButton("取消", null)
        .show();
  }

  private void submitOrder(
      ParticipantEventView ev, boolean consent, String token, boolean payImmediately) {
    try {
      AppContainer c = UiKit.container(this);
      LocalDateTime now = c.now();
      Order order =
          c.ticketOrderService()
              .submitOrder(
                  userId, ev.getEventId(), consent, ev.isRequireRealName() ? token : null, now);
      if (payImmediately) {
        c.ticketOrderService()
            .onPaymentSuccess(order.getOrderId(), "TXN-" + UUID.randomUUID(), now);
        UiKit.toast(this, "支付成功！模式：" + order.getMode());
      } else {
        UiKit.toast(this, "已生成待支付订单，截止 " + UiKit.formatTime(order.getExpiresAt()));
      }
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "下单/支付失败", ex.getMessage());
    }
  }

  private void completePendingPayment(String orderId) {
    try {
      AppContainer c = UiKit.container(this);
      c.ticketOrderService().onPaymentSuccess(orderId, "TXN-" + UUID.randomUUID(), c.now());
      UiKit.toast(this, "支付回调处理完成");
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "支付失败", ex.getMessage());
    }
  }

  private void cancelPendingOrder(String orderId) {
    try {
      AppContainer c = UiKit.container(this);
      boolean closed = c.ticketOrderService().closeExpiredOrFailedOrder(orderId, c.now());
      UiKit.toast(this, closed ? "已关闭订单并释放预占" : "订单已支付或已关闭");
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "关单失败", ex.getMessage());
    }
  }

  private void performRefund(String ticketId) {
    try {
      AppContainer c = UiKit.container(this);
      Ticket refunded = c.ticketOrderService().refundTicket(userId, ticketId, c.now());
      UiKit.toast(this, "退票成功，状态：" + refunded.getStatus());
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "退票被拦截", ex.getMessage());
    }
  }

  private void showCommentsDialog(String eventId, String title) {
    AppContainer c = UiKit.container(this);
    List<Comment> list = c.commentService().listComments(eventId);
    StringBuilder sb = new StringBuilder();
    if (list.isEmpty()) {
      sb.append("暂无评论。");
    } else {
      for (Comment cm : list) {
        sb.append(cm.getAuthorUsername()).append(": ").append(cm.getContent()).append("\n");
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
        .setTitle("评论区 - " + title)
        .setView(box)
        .setPositiveButton(
            "发表评论",
            (d, w) -> {
              try {
                c.commentService().postComment(userId, eventId, UiKit.textOf(contentEt), c.now());
                UiKit.toast(this, "评论发表成功");
              } catch (RuntimeException ex) {
                UiKit.alert(this, "发评被拦截", ex.getMessage());
              }
            })
        .setNegativeButton("关闭", null)
        .show();
  }
}
