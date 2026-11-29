package com.courseproj.ticketing.ui.admin;

import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.dto.AuditLogFilter;
import com.courseproj.ticketing.model.AuditLog;
import com.courseproj.ticketing.model.DomainConstants;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventSettlement;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.ui.common.UiKit;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Platform administrator console UI module for rule governance, event review, fund settlement, and
 * audit log querying corresponding to UML {@code AdminConsoleUI}.
 */
public class AdminConsoleActivity extends AppCompatActivity {
  private String userId;
  private LinearLayout root;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    userId = getIntent().getStringExtra(UiKit.EXTRA_USER_ID);
    String username = getIntent().getStringExtra(UiKit.EXTRA_USERNAME);
    setTitle("平台管理后台 - " + username);
    root = UiKit.createScrollableRoot(this);
    refresh();
  }

  private void refresh() {
    root.removeAllViews();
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
    ruleCard.addView(UiKit.button(this, "修改全局费率规则", v -> showEditRuleDialog(rule)));
    ruleCard.addView(UiKit.button(this, "查看不可篡改审计日志", v -> showAuditLogs()));
    ruleCard.addView(
        UiKit.button(
            this,
            "清扫超时未支付订单",
            v -> {
              int closed =
                  c.ticketOrderService().sweepExpiredOrders(LocalDateTime.now().plusMinutes(20));
              UiKit.toast(this, "已关单数量: " + closed);
              refresh();
            }));
    root.addView(ruleCard);

    List<Event> pending = c.database().eventRepository().findByStatus(EventStatus.PENDING_REVIEW);
    root.addView(UiKit.heading(this, "待审核活动 (" + pending.size() + ")"));
    for (Event ev : pending) {
      LinearLayout card = UiKit.card(this);
      card.addView(
          UiKit.body(
              this,
              "【" + ev.getTitle() + "】 ¥" + ev.getPrice() + " / 容量 " + ev.getMaxCapacity()));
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

    renderSettlementSection(c, EventStatus.FINISHED, "已完结活动（可结算）");
    renderSettlementSection(c, EventStatus.CANCELED, "已取消活动（可结算违约）");
    renderSettlementSection(c, EventStatus.PUBLISHED, "已发布活动（可敏感查票留痕）");
  }

  private void renderSettlementSection(AppContainer c, EventStatus status, String heading) {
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
                  + ") 已售:"
                  + ev.getSoldCount()
                  + "/"
                  + ev.getMaxCapacity()));
      if (status == EventStatus.FINISHED || status == EventStatus.CANCELED) {
        card.addView(UiKit.button(this, "执行场次资金结算", v -> settleEvent(ev.getEventId())));
      }
      card.addView(UiKit.button(this, "敏感查票（自动写审计日志）", v -> inspectTickets(ev.getEventId())));
      root.addView(card);
    }
  }

  private void showEditRuleDialog(PlatformRule current) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = UiKit.dp(this, 16);
    box.setPadding(pad, pad, pad, pad);
    EditText commEt =
        UiKit.input(this, "佣金比例（如 0.10）", current.getCommissionRate().toPlainString());
    EditText delayEt =
        UiKit.input(this, "推迟违约比例（如 0.05）", current.getDelayPenaltyRate().toPlainString());
    EditText cancelEt =
        UiKit.input(this, "取消违约比例（须大于推迟比例）", current.getCancelPenaltyRate().toPlainString());
    box.addView(commEt);
    box.addView(delayEt);
    box.addView(cancelEt);

    new AlertDialog.Builder(this)
        .setTitle("配置全局规则")
        .setView(box)
        .setPositiveButton(
            "保存",
            (d, w) -> {
              try {
                PlatformRule next =
                    new PlatformRule(
                        "RULE-" + UUID.randomUUID().toString().substring(0, 8),
                        new BigDecimal(UiKit.textOf(commEt)),
                        new BigDecimal(UiKit.textOf(delayEt)),
                        new BigDecimal(UiKit.textOf(cancelEt)),
                        DomainConstants.DEFAULT_TIERED_REFUND_SPEC,
                        LocalDateTime.now());
                UiKit.container(this).settlementService().configureRules(userId, next);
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
      EventSettlement s =
          UiKit.container(this)
              .settlementService()
              .settleEventFunds(userId, eventId, LocalDateTime.now());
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

  private void inspectTickets(String eventId) {
    try {
      List<Ticket> tickets =
          UiKit.container(this)
              .settlementService()
              .adminQueryEventTickets(userId, eventId, LocalDateTime.now());
      StringBuilder sb = new StringBuilder("共 " + tickets.size() + " 张票（已自动记入审计日志）：\n");
      for (Ticket t : tickets) {
        sb.append("- ")
            .append(t.getTicketId())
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

  private void showAuditLogs() {
    try {
      List<AuditLog> logs =
          UiKit.container(this).settlementService().queryAuditLogs(userId, AuditLogFilter.all());
      StringBuilder sb = new StringBuilder("共 " + logs.size() + " 条不可篡改审计日志：\n\n");
      for (AuditLog log : logs) {
        sb.append("[")
            .append(log.getActionType())
            .append("] ")
            .append(log.getOperatorRole())
            .append(" -> ")
            .append(log.getTargetObjectId())
            .append("\n  ")
            .append(log.getResult())
            .append("\n");
      }
      UiKit.alert(this, "不可篡改审计日志", sb.toString());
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
      UiKit.alert(this, "操作失败", ex.getMessage());
    }
  }
}
