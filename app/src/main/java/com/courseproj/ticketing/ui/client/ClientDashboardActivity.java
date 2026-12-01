package com.courseproj.ticketing.ui.client;

import android.os.Bundle;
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
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.Order;
import com.courseproj.ticketing.model.RemainingStatus;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.model.WaitlistEntry;
import com.courseproj.ticketing.ui.common.UiForms;
import com.courseproj.ticketing.ui.common.UiKit;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Client UI module hosting participant storefront/ticket/comment views and delegating organizer
 * workflows to {@link OrganizerViewRenderer}, corresponding to UML {@code ClientUI}.
 */
public class ClientDashboardActivity extends AppCompatActivity {
  private static final String[] STATUS_LABELS = {
    "全部余票状态", "AMPLE(充裕)", "TIGHT(紧张)", "SOLD_OUT(无票)"
  };

  private String userId;
  private UserRole role;
  private LinearLayout root;
  private String searchKeyword = "";
  private String startFromText = "";
  private String startToText = "";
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
    String title =
        (role == UserRole.PARTICIPANT ? "参与者主页 - " : "组织方工作台 - ")
            + (username == null ? "" : username);
    root = UiKit.createScreenRoot(this, title, true);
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
    searchCard.addView(UiKit.heading(this, "活动多条件搜索（余票脱敏）"));
    EditText kwEt = UiKit.input(this, "留空不限，匹配标题或简介", searchKeyword);
    EditText fromEt = UiKit.input(this, "选填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd", startFromText);
    EditText toEt = UiKit.input(this, "选填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd", startToText);
    Spinner statusSpinner = UiForms.spinner(this, STATUS_LABELS);
    statusSpinner.setSelection(selectedStatusIndex);
    CheckBox upcomingCb = UiForms.checkBox(this, "包含即将开售活动", includeUpcoming);
    UiForms.addField(searchCard, "搜索关键词", kwEt);
    UiForms.addField(searchCard, "开演起始时间", fromEt);
    UiForms.addField(searchCard, "开演截止时间", toEt);
    UiForms.addField(searchCard, "余票状态筛选", statusSpinner);
    searchCard.addView(upcomingCb);
    searchCard.addView(
        UiKit.button(
            this,
            "按条件搜索 / 刷新",
            v -> {
              try {
                String kw = UiKit.textOf(kwEt);
                String fromRaw = UiKit.textOf(fromEt);
                String toRaw = UiKit.textOf(toEt);
                int statusIdx = statusSpinner.getSelectedItemPosition();
                boolean upcoming = upcomingCb.isChecked();
                buildValidatedCriteria(
                    kw, fromRaw, toRaw, mapStatusIndex(statusIdx), upcoming);
                searchKeyword = kw;
                startFromText = fromRaw;
                startToText = toRaw;
                selectedStatusIndex = statusIdx;
                includeUpcoming = upcoming;
                refresh();
              } catch (RuntimeException ex) {
                UiKit.alert(this, "筛选条件错误", ex.getMessage());
              }
            }));
    root.addView(searchCard);
  }

  public static EventSearchCriteria buildValidatedCriteria(
      String keyword,
      String fromRaw,
      String toRaw,
      RemainingStatus statusFilter,
      boolean includeUpcoming) {
    LocalDateTime from = UiForms.parseOptionalDateTime(fromRaw, "开演起始时间", false);
    LocalDateTime to = UiForms.parseOptionalDateTime(toRaw, "开演截止时间", true);
    return new EventSearchCriteria(keyword, from, to, statusFilter, includeUpcoming);
  }

  private static RemainingStatus mapStatusIndex(int index) {
    if (index == 1) {
      return RemainingStatus.AMPLE;
    }
    if (index == 2) {
      return RemainingStatus.TIGHT;
    }
    if (index == 3) {
      return RemainingStatus.SOLD_OUT;
    }
    return null;
  }

  private RemainingStatus selectedRemainingFilter() {
    return mapStatusIndex(selectedStatusIndex);
  }

  private void renderPublishedEvents(AppContainer c) {
    List<ParticipantEventView> events = queryPublishedSafely(c);
    root.addView(UiKit.heading(this, "已发布活动 (" + events.size() + ")"));
    if (events.isEmpty()) {
      LinearLayout emptyCard = UiKit.card(this);
      emptyCard.addView(UiKit.body(this, "暂无匹配的已发布活动。"));
      root.addView(emptyCard);
      return;
    }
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

  private List<ParticipantEventView> queryPublishedSafely(AppContainer c) {
    try {
      return c.eventService()
          .searchEventsForParticipant(
              buildValidatedCriteria(
                  searchKeyword,
                  startFromText,
                  startToText,
                  selectedRemainingFilter(),
                  includeUpcoming));
    } catch (RuntimeException ex) {
      UiKit.alert(this, "筛选条件错误", ex.getMessage());
      return Collections.emptyList();
    }
  }

  private void renderPendingOrders(AppContainer c) {
    List<Order> pending = c.ticketOrderService().listParticipantPendingOrders(userId);
    if (pending.isEmpty()) {
      return;
    }
    root.addView(UiKit.heading(this, "我的待支付订单 (" + pending.size() + ")"));
    for (Order o : pending) {
      LinearLayout card = UiKit.card(this);
      String title = c.eventService().findEventTitle(o.getEventId()).orElse(o.getEventId());
      card.addView(
          UiKit.body(
              this,
              "【"
                  + title
                  + "】\n订单: "
                  + o.getOrderId().substring(0, Math.min(8, o.getOrderId().length()))
                  + " | 模式: "
                  + o.getMode()
                  + " | 金额: ¥"
                  + o.getAmount()
                  + "\n截止支付: "
                  + UiKit.formatTime(o.getExpiresAt())));
      card.addView(UiKit.button(this, "完成托管支付", v -> completePendingPayment(o.getOrderId())));
      card.addView(UiKit.button(this, "取消/关闭待支付订单", v -> cancelPendingOrder(o.getOrderId())));
      root.addView(card);
    }
  }

  private void renderParticipantTickets(AppContainer c) {
    List<Ticket> myTickets = c.ticketOrderService().listParticipantTickets(userId);
    root.addView(UiKit.heading(this, "我的门票与候补 (" + myTickets.size() + ")"));
    for (Ticket t : myTickets) {
      LinearLayout card = UiKit.card(this);
      String eventTitle = c.eventService().findEventTitle(t.getEventId()).orElse(t.getEventId());
      String extraLine = formatTicketExtraLine(c, t);
      card.addView(
          UiKit.body(
              this,
              "【"
                  + eventTitle
                  + "】\n状态: "
                  + t.getStatus()
                  + " | 座位: "
                  + (t.getSeatNumber() == null ? "待分配" : t.getSeatNumber())
                  + " | 原付: ¥"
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

  private String formatTicketExtraLine(AppContainer c, Ticket t) {
    if (t.getStatus() == TicketStatus.WAITLISTING) {
      Optional<WaitlistEntry> wl =
          c.ticketOrderService().findParticipantActiveWaitlist(userId, t.getEventId());
      return wl.map(e -> "\n候补排队序号: #" + e.getQueueNumber() + "（有退票/扩容将自动递补，到期未成全额退费）")
          .orElse("\n候补队列等待中");
    }
    if (t.getStatus() == TicketStatus.REFUNDED
        || t.getStatus() == TicketStatus.WAITLIST_REFUNDED) {
      return "\n退票明细: 原付 ¥"
          + t.getPaidAmount()
          + " | 扣除手续费 ¥"
          + t.getRefundFee()
          + " | 实际原路退回 ¥"
          + t.getRefundedAmount();
    }
    return "";
  }

  private void renderFinishedEventsForComments(AppContainer c) {
    List<ParticipantEventView> finished = c.eventService().listFinishedEventsForParticipant();
    if (finished.isEmpty()) {
      return;
    }
    root.addView(UiKit.heading(this, "已完结活动（可查看与发表评价）(" + finished.size() + ")"));
    for (ParticipantEventView ev : finished) {
      LinearLayout card = UiKit.card(this);
      card.addView(
          UiKit.body(
              this,
              "【" + ev.getTitle() + "】 已完结 | 举办时间: " + UiKit.formatTime(ev.getEventTime())));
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
    LinearLayout box = UiForms.dialogBox(this);
    box.addView(
        UiKit.body(
            this,
            "平台规则公示：佣金费率 "
                + ev.getDisplayedCommissionRate()
                + " | 组织方取消赔偿费率 "
                + ev.getDisplayedCancelPenaltyRate()
                + "\n知情同意书："
                + ev.getDetail().getInformedConsentText()));
    CheckBox consentCb =
        UiForms.checkBox(this, "我已阅读并同意以上条款（须主动勾选方可下单）", false);
    box.addView(consentCb);

    EditText tokenEt = UiKit.input(this, "填 INVALID/TIMEOUT 可测拦截", "PASS-EVENT");
    if (ev.isRequireRealName()) {
      UiForms.addField(box, "活动第三方实名核验令牌", tokenEt);
    }

    new AlertDialog.Builder(this)
        .setTitle("购票确认 - " + ev.getTitle())
        .setView(UiForms.wrapScroll(this, box))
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
      refresh();
      UiKit.alert(
          this,
          "退票成功（款项原路退回）",
          "原付票款: ¥"
              + refunded.getPaidAmount()
              + "\n扣除手续费: ¥"
              + refunded.getRefundFee()
              + "\n实际原路退回: ¥"
              + refunded.getRefundedAmount());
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
        sb.append("[").append(cm.getAuthorUsername()).append("] ").append(cm.getContent())
            .append("\n");
      }
    }
    LinearLayout box = UiForms.dialogBox(this);
    box.addView(UiKit.body(this, sb.toString()));
    EditText contentEt = UiKit.input(this, "需活动已完结且持有有效门票", "");
    UiForms.addField(box, "发表新评价", contentEt);

    new AlertDialog.Builder(this)
        .setTitle("评论区 - " + title)
        .setView(UiForms.wrapScroll(this, box))
        .setPositiveButton(
            "发表评论",
            (d, w) -> {
              try {
                c.commentService().postComment(userId, eventId, UiKit.textOf(contentEt), c.now());
                UiKit.toast(this, "评论发表成功");
                refresh();
              } catch (RuntimeException ex) {
                UiKit.alert(this, "发评被拦截", ex.getMessage());
              }
            })
        .setNegativeButton("关闭", null)
        .show();
  }
}
