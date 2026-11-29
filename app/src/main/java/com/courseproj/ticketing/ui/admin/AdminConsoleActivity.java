package com.courseproj.ticketing.ui.admin;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.dto.OrganizerStatsDto;
import com.courseproj.ticketing.model.AuditAction;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.ui.common.UiKit;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Platform administrator console UI module for rule governance, event review, fund settlement, and
 * auditable queries corresponding to UML {@code AdminConsoleUI}.
 */
public class AdminConsoleActivity extends AppCompatActivity {
  private String userId;
  private LinearLayout root;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    userId = getIntent().getStringExtra(UiKit.EXTRA_USER_ID);
    String username = getIntent().getStringExtra(UiKit.EXTRA_USERNAME);
    if (userId == null) {
      finish();
      return;
    }
    setTitle("平台管理后台 - " + username);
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
    AppContainer c = UiKit.container(this);

    PlatformRule rule = c.settlementService().getCurrentRule();
    LinearLayout ruleCard = UiKit.card(this);
    ruleCard.addView(UiKit.heading(this, "全局费率规则"));
    ruleCard.addView(
        UiKit.body(
            this,
            "佣金: "
                + rule.getCommissionRate()
                + " | 推迟违约: "
                + rule.getDelayPenaltyRate()
                + " | 取消违约: "
                + rule.getCancelPenaltyRate()
                + "\n退票阶梯: "
                + rule.getTieredRefundRatesSpec()));
    ruleCard.addView(UiKit.button(this, "修改全局费率与退票阶梯", v -> showEditRuleDialog(rule)));
    ruleCard.addView(UiKit.button(this, "检索不可篡改审计日志", v -> showAuditFilterDialog()));
    ruleCard.addView(
        UiKit.button(
            this,
            "按当前时钟清扫超时待支付订单",
            v -> {
              int closed = c.ticketOrderService().sweepExpiredOrders(c.now());
              UiKit.toast(this, "已关单数量: " + closed + "（可先点上方 +16分 触发超时）");
              refresh();
            }));
    root.addView(ruleCard);

    renderPendingReviews(c);
    renderEventSection(c, EventStatus.FINISHED, "已完结活动（可执行结算）");
    renderEventSection(c, EventStatus.CANCELED, "已取消活动（可结算违约）");
    renderEventSection(c, EventStatus.PUBLISHED, "已发布活动（到期清理 / 敏感查询）");
  }

  private void renderPendingReviews(AppContainer c) {
    List<Event> pending = c.database().eventRepository().findByStatus(EventStatus.PENDING_REVIEW);
    root.addView(UiKit.heading(this, "待审核活动 (" + pending.size() + ")"));
    for (Event ev : pending) {
      LinearLayout card = UiKit.card(this);
      card.addView(
          UiKit.body(
              this,
              "【"
                  + ev.getTitle()
                  + "】 ¥"
                  + ev.getPrice()
                  + " / 容量 "
                  + ev.getMaxCapacity()
                  + "\n快照: 佣金="
                  + ev.getCommissionRateSnapshot()
                  + " 取消违约="
                  + ev.getCancelPenaltyRateSnapshot()));
      card.addView(
          UiKit.button(
              this,
              "审核通过并发布",
              v -> runAdminAction(() -> c.eventService().auditEvent(userId, ev.getEventId(), true),
                  "已审核通过")));
      card.addView(
          UiKit.button(
              this,
              "驳回申请",
              v -> runAdminAction(() -> c.eventService().auditEvent(userId, ev.getEventId(), false),
                  "已驳回")));
      root.addView(card);
    }
  }

  private void renderEventSection(AppContainer c, EventStatus status, String heading) {
    List<Event> events = c.database().eventRepository().findByStatus(status);
    if (events.isEmpty()) {
      return;
    }
    root.addView(UiKit.heading(this, heading + " (" + events.size() + ")"));
    for (Event ev : events) {
      LinearLayout card = UiKit.card(this);
      card.addView(
          UiKit.body(
              this,
              "【"
                  + ev.getTitle()
                  + "】("
                  + ev.getStatus()
                  + ") 已售/预占/容量: "
                  + ev.getSoldCount()
                  + "/"
                  + ev.getReservedCount()
                  + "/"
                  + ev.getMaxCapacity()));
      if (status == EventStatus.PUBLISHED || status == EventStatus.FINISHED) {
        card.addView(
            UiKit.button(
                this,
                "执行到期批处理（关单+候补全退+过期未验票）",
                v -> runCleanup(c, ev)));
      }
      if (status == EventStatus.FINISHED || status == EventStatus.CANCELED) {
        card.addView(UiKit.button(this, "执行场次资金结算", v -> settleEvent(ev.getEventId())));
      }
      if (ev.getMaxCapacity() > 0) {
        card.addView(
            UiKit.button(this, "查看脱敏统计（自动留痕）", v -> viewStatsWithAudit(ev.getEventId())));
      }
      card.addView(UiKit.button(this, "敏感查票（自动留痕）", v -> inspectTickets(ev.getEventId())));
      root.addView(card);
    }
  }

  private void runCleanup(AppContainer c, Event ev) {
    runAdminAction(() -> {
      LocalDateTime target = ev.getEventTime().plusDays(1).toLocalDate().atTime(10, 0);
      if (c.now().isBefore(target)) {
        c.clock().advance(Duration.between(c.now(), target));
      }
      String summary = c.runDeadlineCleanup(ev.getEventId(), c.now());
      UiKit.alert(this, "到期批处理完成", summary);
    }, "到期批处理完成");
  }

  private void showEditRuleDialog(PlatformRule current) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = UiKit.dp(this, 16);
    box.setPadding(pad, pad, pad, pad);
    EditText commEt =
        UiKit.input(this, "佣金比例（如 0.085）", current.getCommissionRate().toPlainString());
    EditText delayEt =
        UiKit.input(this, "推迟违约比例（如 0.05）", current.getDelayPenaltyRate().toPlainString());
    EditText cancelEt =
        UiKit.input(
            this, "取消违约比例（须大于推迟比例）", current.getCancelPenaltyRate().toPlainString());
    EditText tierEt = UiKit.input(this, "阶梯退票配置", current.getTieredRefundRatesSpec());
    box.addView(commEt);
    box.addView(delayEt);
    box.addView(cancelEt);
    box.addView(tierEt);

    new AlertDialog.Builder(this)
        .setTitle("配置全局规则")
        .setView(box)
        .setPositiveButton(
            "保存",
            (d, w) -> {
              try {
                AppContainer c = UiKit.container(this);
                PlatformRule next =
                    new PlatformRule(
                        "RULE-" + UUID.randomUUID().toString().substring(0, 8),
                        new BigDecimal(UiKit.textOf(commEt)),
                        new BigDecimal(UiKit.textOf(delayEt)),
                        new BigDecimal(UiKit.textOf(cancelEt)),
                        UiKit.textOf(tierEt),
                        c.now());
                c.settlementService().configureRules(userId, next);
                UiKit.toast(this, "全局规则已更新");
                refresh();
              } catch (RuntimeException ex) {
                UiKit.alert(this, "规则校验失败", ex.getMessage());
              }
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private void settleEvent(String eventId) {
    try {
      AppContainer c = UiKit.container(this);
      EventSettlement s = c.settlementService().settleEventFunds(userId, eventId, c.now());
      UiKit.alert(
          this,
          "资金结算完成",
          "总票房: ¥"
              + s.getGrossSales()
              + "\n平台佣金: ¥"
              + s.getCommissionAmount()
              + "\n违约赔偿: ¥"
              + s.getPenaltyAmount()
              + "\n组织方净收入: ¥"
              + s.getNetIncome());
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "结算失败", ex.getMessage());
    }
  }

  private void viewStatsWithAudit(String eventId) {
    try {
      AppContainer c = UiKit.container(this);
      OrganizerStatsDto s = c.settlementService().viewDesensitizedStats(userId, eventId, c.now());
      UiKit.alert(
          this,
          "脱敏统计（已自动写入敏感查询审计日志）",
          "总容量: "
              + s.maxCapacity()
              + "\n有效持票: "
              + s.activeParticipantCount()
              + "\n余票状态: "
              + s.remainingStatus()
              + "\n按日销量: "
              + s.salesCountByDate()
              + "\n总票房: ¥"
              + s.grossTicketRevenue()
              + "\n预估/结算净收益: ¥"
              + s.estimatedOrSettledNetIncome());
    } catch (RuntimeException ex) {
      UiKit.alert(this, "查询统计失败", ex.getMessage());
    }
  }

  private void inspectTickets(String eventId) {
    try {
      AppContainer c = UiKit.container(this);
      List<Ticket> tickets = c.settlementService().adminQueryEventTickets(userId, eventId, c.now());
      StringBuilder sb = new StringBuilder("共 " + tickets.size() + " 张票（已自动记入审计日志）：\n");
      for (Ticket t : tickets) {
        sb.append("- ")
            .append(t.getTicketId().substring(0, Math.min(8, t.getTicketId().length())))
            .append(" | ")
            .append(t.getStatus())
            .append(" | ")
            .append(t.getSeatNumber())
            .append("\n");
      }
      UiKit.alert(this, "管理员票务核查", sb.toString());
    } catch (RuntimeException ex) {
      UiKit.alert(this, "查票失败", ex.getMessage());
    }
  }

  private void showAuditFilterDialog() {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = UiKit.dp(this, 16);
    box.setPadding(pad, pad, pad, pad);

    List<String> actionLabels = new ArrayList<>();
    actionLabels.add("全部操作类型");
    for (AuditAction action : AuditAction.values()) {
      actionLabels.add(action.name());
    }
    Spinner actionSpinner = new Spinner(this);
    actionSpinner.setAdapter(
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, actionLabels));
    EditText operatorEt = UiKit.input(this, "按操作人 userId 筛选（留空不限）", "");
    box.addView(actionSpinner);
    box.addView(operatorEt);

    new AlertDialog.Builder(this)
        .setTitle("审计日志多条件筛选")
        .setView(box)
        .setPositiveButton(
            "查询",
            (d, w) -> {
              int idx = actionSpinner.getSelectedItemPosition();
              AuditAction action = idx == 0 ? null : AuditAction.values()[idx - 1];
              String op = UiKit.textOf(operatorEt);
              showAuditLogs(new AuditLogFilter(null, null, op.isEmpty() ? null : op, action));
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private void showAuditLogs(AuditLogFilter filter) {
    try {
      List<AuditLog> logs =
          UiKit.container(this).settlementService().queryAuditLogs(userId, filter);
      StringBuilder sb = new StringBuilder("共 " + logs.size() + " 条不可篡改审计日志：\n\n");
      for (AuditLog log : logs) {
        sb.append("[")
            .append(log.getActionType())
            .append("] ")
            .append(UiKit.formatTime(log.getTimestamp()))
            .append(" | ")
            .append(log.getOperatorRole())
            .append("\n  obj=")
            .append(log.getTargetObjectId())
            .append(" -> ")
            .append(log.getResult())
            .append("\n");
      }
      UiKit.alert(this, "不可篡改审计日志（零删改）", sb.toString());
    } catch (RuntimeException ex) {
      UiKit.alert(this, "查询失败", ex.getMessage());
    }
  }

  private void runAdminAction(Runnable action, String successMsg) {
    try {
      action.run();
      UiKit.toast(this, successMsg);
      refresh();
    } catch (RuntimeException ex) {
      UiKit.alert(this, "操作被拦截", ex.getMessage());
    }
  }
}
