package com.courseproj.ticketing.ui.client;

import android.app.Activity;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import androidx.appcompat.app.AlertDialog;
import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.dto.EventDraftCommand;
import com.courseproj.ticketing.dto.OrganizerStatsDto;
import com.courseproj.ticketing.model.Comment;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Money;
import com.courseproj.ticketing.model.PlatformRule;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.ui.common.UiKit;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/** Organizer dashboard view helper invoked by {@link ClientDashboardActivity}. */
final class OrganizerViewRenderer {
  private final Activity activity;
  private final String userId;
  private final LinearLayout root;
  private final Runnable onRefresh;

  OrganizerViewRenderer(Activity activity, String userId, LinearLayout root, Runnable onRefresh) {
    this.activity = activity;
    this.userId = userId;
    this.root = root;
    this.onRefresh = onRefresh;
  }

  void render() {
    AppContainer c = UiKit.container(activity);
    PlatformRule rule = c.settlementService().getCurrentRule();
    LinearLayout ruleBanner = UiKit.card(activity);
    ruleBanner.addView(UiKit.heading(activity, "当前平台费率与违约条款（提审时固化）"));
    ruleBanner.addView(
        UiKit.body(
            activity,
            "平台佣金: "
                + rule.getCommissionRate()
                + " | 推迟违约: "
                + rule.getDelayPenaltyRate()
                + " | 取消违约: "
                + rule.getCancelPenaltyRate()
                + "\n退票阶梯: "
                + rule.getTieredRefundRatesSpec()));
    ruleBanner.addView(UiKit.button(activity, "+ 新建活动草稿", v -> showDraftDialog(null)));
    root.addView(ruleBanner);

    List<Event> events = c.database().eventRepository().findByOrganizerId(userId);
    root.addView(UiKit.heading(activity, "我组织的活动 (" + events.size() + ")"));
    for (Event ev : events) {
      renderEventCard(c, ev);
    }
  }

  private void renderEventCard(AppContainer c, Event ev) {
    LinearLayout card = UiKit.card(activity);
    card.addView(UiKit.body(activity, "【" + ev.getTitle() + "】 (" + ev.getStatus() + ")"));
    card.addView(
        UiKit.body(
            activity,
            "票价: ¥"
                + ev.getPrice()
                + " | 已售/预占/容量: "
                + ev.getSoldCount()
                + "/"
                + ev.getReservedCount()
                + "/"
                + ev.getMaxCapacity()
                + "\n开演: "
                + UiKit.formatTime(ev.getEventTime())
                + " | 推迟次数: "
                + ev.getEventDelayCount()));

    if (ev.getStatus() == EventStatus.DRAFT || ev.getStatus() == EventStatus.REJECTED) {
      card.addView(UiKit.button(activity, "修改草稿 / 驳回重改", v -> showDraftDialog(ev)));
      card.addView(
          UiKit.button(
              activity,
              "提交平台审核（固化当前费率）",
              v -> runAction(() -> c.eventService().submitForAudit(userId, ev.getEventId()),
                  "已提交平台审核")));
      card.addView(
          UiKit.button(
              activity,
              "撤回/取消草稿",
              v -> runAction(() -> c.eventService().cancelEvent(userId, ev.getEventId(), c.now()),
                  "已撤回取消")));
    } else if (ev.getStatus() == EventStatus.PUBLISHED) {
      renderPublishedActions(c, card, ev);
    }
    if (ev.getStatus() == EventStatus.PUBLISHED || ev.getStatus() == EventStatus.FINISHED) {
      card.addView(
          UiKit.button(
              activity,
              "查看评论区（只读，无删评/发评权限）",
              v -> showReadOnlyComments(ev.getEventId(), ev.getTitle())));
    }
    if (ev.getMaxCapacity() > 0) {
      card.addView(UiKit.button(activity, "查看脱敏统计与收益", v -> showStats(ev.getEventId())));
    }
    root.addView(card);
  }

  private void renderPublishedActions(AppContainer c, LinearLayout card, Event ev) {
    card.addView(UiKit.button(activity, "免费扩容（可自定义座位数）", v -> showExpandDialog(ev)));
    card.addView(UiKit.button(activity, "推迟活动（可自定义小时数）", v -> showDelayDialog(ev)));
    card.addView(
        UiKit.button(
            activity,
            "测试违规修改已发布草稿/改价",
            v -> showDraftDialog(ev)));
    card.addView(
        UiKit.button(
            activity,
            "取消活动并全额退款（含候补）",
            v -> runAction(() -> c.eventService().cancelEvent(userId, ev.getEventId(), c.now()),
                "活动已取消并执行全额退款")));
    card.addView(UiKit.button(activity, "授权检票员账号", v -> showAssignInspectorDialog(ev)));
    card.addView(
        UiKit.button(
            activity,
            "推进至次日并执行到期批处理",
            v -> runNextDayCleanup(c, ev)));
  }

  private void showDraftDialog(Event existing) {
    ScrollView sv = new ScrollView(activity);
    LinearLayout box = new LinearLayout(activity);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = UiKit.dp(activity, 16);
    box.setPadding(pad, pad, pad, pad);
    sv.addView(box);

    EditText titleEt =
        UiKit.input(activity, "活动标题", existing == null ? "春季摇滚夜" : existing.getTitle());
    EditText priceEt =
        UiKit.input(
            activity,
            "票价（元，可填 0/-10 测拦截）",
            existing == null ? "150.00" : existing.getPrice().toString());
    EditText capEt =
        UiKit.input(
            activity,
            "总容量（可填 0 测拦截）",
            existing == null ? "20" : String.valueOf(existing.getMaxCapacity()));
    EditText startHrsEt = UiKit.input(activity, "距今多少小时后开演（如 120）", "120");
    EditText saleHrsEt = UiKit.input(activity, "距今多少小时后开售（如 -1 或 24）", "-1");
    EditText descEt =
        UiKit.input(
            activity,
            "活动图文简介",
            existing == null || existing.getDetail() == null
                ? "现场演出简介"
                : existing.getDetail().getDescription());
    EditText consentEt =
        UiKit.input(
            activity,
            "购票知情同意书（清空可测拦截）",
            existing == null || existing.getDetail() == null
                ? "本人同意退票手续费与入场检票规则"
                : existing.getDetail().getInformedConsentText());
    CheckBox realNameCb = new CheckBox(activity);
    realNameCb.setText("要求活动实名购票");
    realNameCb.setChecked(existing != null && existing.isRequireRealName());
    EditText apiEt =
        UiKit.input(
            activity,
            "第三方实名 HTTPS 端点",
            existing == null || existing.getThirdPartyAuthApi().isEmpty()
                ? "https://org-auth.mock/verify"
                : existing.getThirdPartyAuthApi());

    box.addView(titleEt);
    box.addView(priceEt);
    box.addView(capEt);
    box.addView(startHrsEt);
    box.addView(saleHrsEt);
    box.addView(descEt);
    box.addView(consentEt);
    box.addView(realNameCb);
    box.addView(apiEt);

    DraftFormFields fields =
        new DraftFormFields(
            titleEt, priceEt, capEt, startHrsEt, saleHrsEt, descEt, consentEt, realNameCb, apiEt);

    new AlertDialog.Builder(activity)
        .setTitle(existing == null ? "新建活动草稿" : "编辑活动 - " + existing.getStatus())
        .setView(sv)
        .setPositiveButton("保存", (d, w) -> saveDraftFromDialog(existing, fields))
        .setNegativeButton("取消", null)
        .show();
  }

  private record DraftFormFields(
      EditText title,
      EditText price,
      EditText cap,
      EditText startHrs,
      EditText saleHrs,
      EditText desc,
      EditText consent,
      CheckBox realName,
      EditText api) {}

  private void saveDraftFromDialog(Event existing, DraftFormFields f) {
    try {
      AppContainer c = UiKit.container(activity);
      LocalDateTime now = c.now();
      long eventHrs = Long.parseLong(UiKit.textOf(f.startHrs()));
      long saleHrs = Long.parseLong(UiKit.textOf(f.saleHrs()));
      int cap = Integer.parseInt(UiKit.textOf(f.cap()));
      boolean requireRealName = f.realName().isChecked();
      EventDraftCommand cmd =
          new EventDraftCommand(
              UiKit.textOf(f.title()),
              now.plusHours(eventHrs),
              now.plusHours(saleHrs),
              Money.of(UiKit.textOf(f.price())),
              cap,
              requireRealName,
              requireRealName ? UiKit.textOf(f.api()) : "",
              new EventDetail(
                  UiKit.textOf(f.desc()),
                  List.of("poster.png"),
                  "",
                  UiKit.textOf(f.consent()),
                  "主会场"));
      if (existing == null) {
        c.eventService().createDraft(userId, cmd);
        UiKit.toast(activity, "草稿创建成功");
      } else {
        c.eventService().updateDraft(userId, existing.getEventId(), cmd);
        UiKit.toast(activity, "草稿更新成功");
      }
      onRefresh.run();
    } catch (RuntimeException ex) {
      UiKit.alert(activity, "保存被拦截", ex.getMessage());
    }
  }

  private void showExpandDialog(Event ev) {
    EditText seatsEt = UiKit.input(activity, "追加座位数（可填 0/-5 测拦截）", "5");
    new AlertDialog.Builder(activity)
        .setTitle("免费扩容 - " + ev.getTitle())
        .setView(seatsEt)
        .setPositiveButton(
            "确认扩容",
            (d, w) -> runAction(() -> {
              int seats = Integer.parseInt(UiKit.textOf(seatsEt));
              AppContainer c = UiKit.container(activity);
              c.eventService().expandCapacity(userId, ev.getEventId(), seats, c.now());
            }, "扩容成功（免平台手续费）"))
        .setNegativeButton("取消", null)
        .show();
  }

  private void showDelayDialog(Event ev) {
    EditText hoursEt = UiKit.input(activity, "推迟小时数（正数如 168，填负数测拦截）", "168");
    new AlertDialog.Builder(activity)
        .setTitle("推迟活动 - " + ev.getTitle())
        .setView(hoursEt)
        .setPositiveButton(
            "确认推迟",
            (d, w) -> runAction(() -> {
              long hours = Long.parseLong(UiKit.textOf(hoursEt));
              AppContainer c = UiKit.container(activity);
              c.eventService()
                  .delayEvent(userId, ev.getEventId(), ev.getEventTime().plusHours(hours), c.now());
            }, "活动已推迟，已开启参与者免责全退通道"))
        .setNegativeButton("取消", null)
        .show();
  }

  private void showAssignInspectorDialog(Event ev) {
    EditText nameEt = UiKit.input(activity, "检票员用户名", AppContainer.DEMO_SCANNER_USER);
    new AlertDialog.Builder(activity)
        .setTitle("授权检票员 - " + ev.getTitle())
        .setView(nameEt)
        .setPositiveButton(
            "授权",
            (d, w) -> runAction(() -> {
              AppContainer c = UiKit.container(activity);
              String targetName = UiKit.textOf(nameEt);
              UserAccount account =
                  c.database()
                      .userRepository()
                      .findByUsername(targetName)
                      .orElseThrow(() -> new IllegalArgumentException("未找到账号: " + targetName));
              c.eventService().assignInspector(userId, ev.getEventId(), account.getUserId());
            }, "检票员授权成功"))
        .setNegativeButton("取消", null)
        .show();
  }

  private void runNextDayCleanup(AppContainer c, Event ev) {
    runAction(() -> {
      LocalDateTime target = ev.getEventTime().plusDays(1).toLocalDate().atTime(10, 0);
      if (c.now().isBefore(target)) {
        c.clock().advance(Duration.between(c.now(), target));
      }
      String summary = c.runDeadlineCleanup(ev.getEventId(), c.now());
      UiKit.alert(activity, "到期批处理完成（时钟已同步推进）", summary);
    }, "已完结场次并清理到期票与候补");
  }

  private void showReadOnlyComments(String eventId, String title) {
    List<Comment> list = UiKit.container(activity).commentService().listComments(eventId);
    StringBuilder sb = new StringBuilder();
    if (list.isEmpty()) {
      sb.append("暂无评论。");
    } else {
      for (Comment cm : list) {
        sb.append(cm.getAuthorUsername()).append(": ").append(cm.getContent()).append("\n");
      }
    }
    UiKit.alert(activity, "活动评论区（只读） - " + title, sb.toString());
  }

  private void showStats(String eventId) {
    try {
      AppContainer c = UiKit.container(activity);
      OrganizerStatsDto s =
          c.settlementService().viewDesensitizedStats(userId, eventId, c.now());
      UiKit.alert(
          activity,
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
      UiKit.alert(activity, "查询统计失败", ex.getMessage());
    }
  }

  private void runAction(Runnable action, String successMsg) {
    try {
      action.run();
      UiKit.toast(activity, successMsg);
      onRefresh.run();
    } catch (RuntimeException ex) {
      UiKit.alert(activity, "操作被拦截", ex.getMessage());
    }
  }
}
