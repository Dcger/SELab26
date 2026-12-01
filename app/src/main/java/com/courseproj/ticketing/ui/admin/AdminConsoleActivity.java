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
    root.addView(ruleCard);

    renderPendingReviews(c);
    renderEventSection(c, EventStatus.FINISHED, "已完结活动（可执行结算）");
    renderEventSection(c, EventStatus.CANCELED, "已取消活动（可结算违约）");
    renderEventSection(c, EventStatus.PUBLISHED, "已发布活动（敏感统计与查票留痕）");
  }

  private void renderPendingReviews(AppContainer c) {
    List<Event> pending =
        c.eventService().listEventsByStatusForAdmin(userId, EventStatus.PENDING_REVIEW);
    root.addView(UiKit.heading(this, "待审核活动 (" + pending.size() + ")"));
    LocalDateTime now = c.now();
    for (Event ev : pending) {
      LinearLayout card = UiKit.card(this);
      boolean expired = ev.getEventTime() == null || !ev.getEventTime().isAfter(now);
      if (expired) {
        card.addView(
            UiKit.warningBanner(this, "已过开演时间：该场次无法审核通过发布，请执行驳回或等待组织方撤回"));
      }
      card.addView(
          UiKit.body(
              this,
              "【"
                  + ev.getTitle()
                  + "】 ¥"
                  + ev.getPrice()
                  + " / 容量 "
                  + ev.getMaxCapacity()
                  + "\n开售: "
                  + UiKit.formatTime(ev.getSaleStartTime())
                  + " | 开演: "
                  + UiKit.formatTime(ev.getEventTime())
                  + "\n快照: 佣金="
                  + ev.getCommissionRateSnapshot()
                  + " 推迟违约="
                  + ev.getDelayPenaltyRateSnapshot()
                  + " 取消违约="
                  + ev.getCancelPenaltyRateSnapshot()));
      card.addView(
          UiKit.button(
              this,
              "查看活动完整详情（自动留痕）",
              v -> viewEventDetailWithAudit(ev.getEventId())));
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
      card.addView(
          UiKit.button(
              this,
              "查看活动完整详情（自动留痕）",
              v -> viewEventDetailWithAudit(ev.getEventId())));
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

  private void showEditRuleDialog(PlatformRule current) {
    LinearLayout box = UiForms.dialogBox(this);
    EditText commEt =
        UiForms.signedDecimalInput(this, "如 0.085", current.getCommissionRate().toPlainString());
    EditText delayEt =
        UiForms.signedDecimalInput(this, "如 0.05", current.getDelayPenaltyRate().toPlainString());
    EditText cancelEt =
        UiForms.signedDecimalInput(this, "如 0.15", current.getCancelPenaltyRate().toPlainString());
    EditText tierEt =
        UiKit.input(this, "如 168:0.05,72:0.10,48:0.20", current.getTieredRefundRatesSpec());
    UiForms.addField(box, "平台佣金比例 [0, 1)", commEt);
    UiForms.addField(box, "活动推迟违约比例 [0, 1)", delayEt);
    UiForms.addField(box, "活动取消违约比例（须大于推迟比例）", cancelEt);
    UiForms.addField(box, "阶梯退票费率配置（小时:比例）", tierEt);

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

  private void viewEventDetailWithAudit(String eventId) {
    try {
      AppContainer c = UiKit.container(this);
      Event fresh = c.eventService().queryEventDetailForAdmin(userId, eventId, c.now());
      UiKit.alert(
          this,
          "活动详情（已写入敏感查询审计日志） - " + fresh.getTitle(),
          UiForms.formatFullEventDetail(fresh));
    } catch (RuntimeException ex) {
      UiKit.alert(this, "查看详情失败", ex.getMessage());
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
    EditText operatorEt = UiKit.input(this, "留空不限", "");
    EditText fromEt = UiKit.input(this, "选填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd", "");
    EditText toEt = UiKit.input(this, "选填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd", "");

    UiForms.addField(box, "操作类型", actionSpinner);
    UiForms.addField(box, "操作人 userId", operatorEt);
    box.addView(UiKit.button(this, "快捷填入当前管理员 userId", v -> operatorEt.setText(userId)));
    UiForms.addField(box, "起始时间", fromEt);
    UiForms.addField(box, "截止时间", toEt);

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
                LocalDateTime from =
                    UiForms.parseOptionalDateTime(UiKit.textOf(fromEt), "起始时间", false);
                LocalDateTime to = UiForms.parseOptionalDateTime(UiKit.textOf(toEt), "截止时间", true);
                showAuditLogs(new AuditLogFilter(from, to, op.isEmpty() ? null : op, action));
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
