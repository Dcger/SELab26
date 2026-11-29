package com.courseproj.ticketing.ui.admin;

import android.os.Bundle;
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
import com.courseproj.ticketing.ui.common.UiForms;
import com.courseproj.ticketing.ui.common.UiKit;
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
    String title = "平台管理后台 - " + (username == null ? "" : username);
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
    AppContainer c = UiKit.container(this);

    PlatformRule rule = c.settlementService().getCurrentRule();
    LinearLayout ruleCard = UiKit.card(this);
    ruleCard.addView(UiKit.heading(this, "全局费率规则与平台托管公户"));
    ruleCard.addView(
        UiKit.body(
            this,
            "当前管理员ID: "
                + userId
                + "\n公有托管账户("
                + c.paymentGateway().getEscrowAccountId()
                + ")余额: ¥"
                + c.paymentGateway().getEscrowBalance()
                + "\n佣金: "
                + rule.getCommissionRate()
                + " | 推迟违约: "
                + rule.getDelayPenaltyRate()
                + " | 取消违约: "
                + rule.getCancelPenaltyRate()
                + "\n退票阶梯: "
                + rule.getTieredRefundRatesSpec()));
    ruleCard.addView(UiKit.button(this, "修改全局费率与退票阶梯", v -> showEditRuleDialog(rule)));
    ruleCard.addView(UiKit.button(this, "多条件检索不可篡改审计日志", v -> showAuditFilterDialog()));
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
    List<Event> pending =
        c.eventService().listEventsByStatusForAdmin(userId, EventStatus.PENDING_REVIEW);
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
                  + " | 开演: "
                  + UiKit.formatTime(ev.getEventTime())
                  + "\n快照: 佣金="
                  + ev.getCommissionRateSnapshot()
                  + " 取消违约="
                  + ev.getCancelPenaltyRateSnapshot()));
      card.addView(
          UiKit.button(
              this,
              "审核通过并发布",
              v ->
                  runAdminAction(
                      () -> c.eventService().auditEvent(userId, ev.getEventId(), true), "已审核通过")));
      card.addView(
          UiKit.button(
              this,
              "驳回申请",
              v ->
                  runAdminAction(
                      () -> c.eventService().auditEvent(userId, ev.getEventId(), false), "已驳回")));
      root.addView(card);
    }
  }

  private void renderEventSection(AppContainer c, EventStatus status, String heading) {
    List<Event> events = c.eventService().listEventsByStatusForAdmin(userId, status);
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
                "推进至次日并执行到期批处理",
                v -> confirmAndRunCleanup(c, ev)));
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

  private void confirmAndRunCleanup(AppContainer c, Event ev) {
    LocalDateTime target = ev.getEventTime().plusDays(1).toLocalDate().atTime(10, 0);
    new AlertDialog.Builder(this)
        .setTitle("执行到期批处理")
        .setMessage(
            "将共享业务时钟推进至 "
                + UiKit.formatTime(target)
                + " 并协调完成所有已到期场次的超时关单、候补全退与缺席票过期完结？")
        .setPositiveButton(
            "确认执行",
            (d, w) ->
                runAdminAction(
                    () -> {
                      if (c.now().isBefore(target)) {
                        c.clock().advance(Duration.between(c.now(), target));
                      }
                      String summary = c.runAllDueDeadlineCleanups(c.now());
                      UiKit.alert(this, "到期批处理完成", summary);
                    },
                    "到期批处理完成"))
        .setNegativeButton("取消", null)
        .show();
  }

  private void showEditRuleDialog(PlatformRule current) {
    LinearLayout box = UiForms.dialogBox(this);
    EditText commEt =
        UiForms.signedDecimalInput(
            this, "佣金比例（如 0.085）", current.getCommissionRate().toPlainString());
    EditText delayEt =
        UiForms.signedDecimalInput(
            this, "推迟违约比例（如 0.05）", current.getDelayPenaltyRate().toPlainString());
    EditText cancelEt =
        UiForms.signedDecimalInput(
            this, "取消违约比例（须大于推迟比例）", current.getCancelPenaltyRate().toPlainString());
    EditText tierEt = UiKit.input(this, "阶梯退票配置", current.getTieredRefundRatesSpec());
    box.addView(commEt);
    box.addView(delayEt);
    box.addView(cancelEt);
    box.addView(tierEt);

    new AlertDialog.Builder(this)
        .setTitle("配置全局规则")
        .setView(UiForms.wrapScroll(this, box))
        .setPositiveButton(
            "保存",
            (d, w) -> {
              try {
                AppContainer c = UiKit.container(this);
                PlatformRule next =
                    new PlatformRule(
                        "RULE-" + UUID.randomUUID().toString().substring(0, 8),
                        UiForms.parseDecimal(commEt, "佣金比例"),
                        UiForms.parseDecimal(delayEt, "推迟违约比例"),
                        UiForms.parseDecimal(cancelEt, "取消违约比例"),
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
        String seatLabel = t.getSeatNumber() == null ? "待分配/无座" : t.getSeatNumber();
        sb.append("- ")
            .append(t.getTicketId().substring(0, Math.min(8, t.getTicketId().length())))
            .append(" | ")
            .append(t.getStatus())
            .append(" | ")
            .append(seatLabel)
            .append("\n");
      }
      UiKit.alert(this, "管理员票务核查", sb.toString());
    } catch (RuntimeException ex) {
      UiKit.alert(this, "查票失败", ex.getMessage());
    }
  }

  private void showAuditFilterDialog() {
    LinearLayout box = UiForms.dialogBox(this);
    List<String> actionLabels = new ArrayList<>();
    actionLabels.add("全部操作类型");
    for (AuditAction action : AuditAction.values()) {
      actionLabels.add(action.name());
    }
    Spinner actionSpinner = UiForms.spinner(this, actionLabels);
    EditText operatorEt = UiKit.input(this, "按操作人 userId 筛选（留空不限）", "");
    EditText fromEt =
        UiKit.input(this, "起始时间（选填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd）", "");
    EditText toEt =
        UiKit.input(this, "截止时间（选填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd）", "");

    box.addView(UiKit.body(this, "组合条件检索（操作类型 + 操作人ID + 时间范围）："));
    box.addView(actionSpinner);
    box.addView(operatorEt);
    box.addView(UiKit.button(this, "快捷填入当前管理员 userId", v -> operatorEt.setText(userId)));
    box.addView(fromEt);
    box.addView(toEt);

    new AlertDialog.Builder(this)
        .setTitle("审计日志多条件筛选")
        .setView(UiForms.wrapScroll(this, box))
        .setPositiveButton(
            "查询",
            (d, w) -> {
              try {
                int idx = actionSpinner.getSelectedItemPosition();
                AuditAction action = idx == 0 ? null : AuditAction.values()[idx - 1];
                String op = UiKit.textOf(operatorEt);
                LocalDateTime from = UiForms.parseOptionalDateTime(UiKit.textOf(fromEt), "起始时间",
                    false);
                LocalDateTime to = UiForms.parseOptionalDateTime(UiKit.textOf(toEt), "截止时间", true);
                showAuditLogs(
                    new AuditLogFilter(from, to, op.isEmpty() ? null : op, action));
              } catch (RuntimeException ex) {
                UiKit.alert(this, "筛选参数错误", ex.getMessage());
              }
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
            .append("\n  op=")
            .append(log.getOperatorRole())
            .append(" (")
            .append(log.getOperatorId())
            .append(")\n  obj=")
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
