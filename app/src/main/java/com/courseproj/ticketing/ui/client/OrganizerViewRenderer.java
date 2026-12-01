package com.courseproj.ticketing.ui.client;

import android.app.Activity;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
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
import com.courseproj.ticketing.ui.common.UiForms;
import com.courseproj.ticketing.ui.common.UiKit;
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

    List<Event> events = c.eventService().listOrganizerEvents(userId);
    root.addView(UiKit.heading(activity, "我组织的活动 (" + events.size() + ")"));
    for (Event ev : events) {
      renderEventCard(c, ev);
    }
  }

  private void renderEventCard(AppContainer c, Event ev) {
    LinearLayout card = UiKit.card(activity);
    card.addView(UiKit.body(activity, "【" + ev.getTitle() + "】 (" + ev.getStatus() + ")"));
    if (ev.getStatus() == EventStatus.PENDING_REVIEW
        && ev.getEventTime() != null
        && !ev.getEventTime().isAfter(c.now())) {
      card.addView(
          UiKit.warningBanner(activity, "已过开演时间：该待审申请已无法通过发布，建议主动撤回取消"));
    }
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
    card.addView(
        UiKit.button(
            activity,
            "查看活动完整详情",
            v -> UiKit.alert(activity, ev.getTitle(), UiForms.formatFullEventDetail(ev))));

    if (ev.getStatus() == EventStatus.DRAFT || ev.getStatus() == EventStatus.REJECTED) {
      card.addView(UiKit.button(activity, "修改草稿 / 驳回重改", v -> showDraftDialog(ev)));
      card.addView(
          UiKit.button(
              activity,
              "提交平台审核（固化当前费率）",
              v ->
                  runAction(
                      () -> c.eventService().submitForAudit(userId, ev.getEventId()),
                      "已提交平台审核")));
      card.addView(
          UiKit.button(
              activity,
              "撤回/取消草稿",
              v ->
                  runAction(
                      () -> c.eventService().cancelEvent(userId, ev.getEventId(), c.now()),
                      "已撤回取消")));
    } else if (ev.getStatus() == EventStatus.PENDING_REVIEW) {
      card.addView(
          UiKit.button(
              activity,
              "撤回待审申请（取消活动）",
              v ->
                  runAction(
                      () -> c.eventService().cancelEvent(userId, ev.getEventId(), c.now()),
                      "已撤回待审活动")));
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
    card.addView(UiKit.button(activity, "推迟活动（修改举办时间）", v -> showDelayDialog(ev)));
    card.addView(UiKit.button(activity, "测试违规修改已发布草稿/改价", v -> showDraftDialog(ev)));
    card.addView(
        UiKit.button(
            activity,
            "取消活动并全额退款（含候补）",
            v ->
                runAction(
                    () -> c.eventService().cancelEvent(userId, ev.getEventId(), c.now()),
                    "活动已取消并执行全额退款")));
    card.addView(UiKit.button(activity, "授权检票员账号", v -> showAssignInspectorDialog(ev)));
  }

  private void showDraftDialog(Event existing) {
    LocalDateTime now = UiKit.container(activity).now();
    LinearLayout box = UiForms.dialogBox(activity);
    DraftFormFields fields = buildDraftFormFields(existing, now, box);
    AlertDialog dialog =
        new AlertDialog.Builder(activity)
            .setTitle(existing == null ? "新建活动草稿" : "编辑活动 - " + existing.getStatus())
            .setView(UiForms.wrapScroll(activity, box))
            .setPositiveButton("保存", null)
            .setNegativeButton("取消", null)
            .create();
    dialog.setOnShowListener(
        di ->
            dialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      if (saveDraftFromDialog(existing, fields)) {
                        dialog.dismiss();
                      }
                    }));
    dialog.show();
  }

  private DraftFormFields buildDraftFormFields(
      Event existing, LocalDateTime now, LinearLayout box) {
    ScheduleInputs sched = buildScheduleInputs(existing, now);
    ContentInputs content = buildContentInputs(existing);
    UiForms.addField(box, "活动标题", sched.title());
    UiForms.addField(box, "门票单价（元）", sched.price());
    UiForms.addField(box, "总票量上限", sched.cap());
    UiForms.addField(box, "开演/举办时间（yyyy-MM-dd HH:mm）", sched.eventTime());
    UiForms.addField(box, "正式开售时间（须早于开演时间）", sched.saleStartTime());
    UiForms.addField(box, "活动文字详情介绍", content.desc());
    UiForms.addField(box, "宣传图片列表（每行一个 URL，可留空）", content.images());
    UiForms.addField(box, "宣传视频 URL（选填）", content.video());
    UiForms.addField(box, "座位分配说明", content.seat());
    UiForms.addField(box, "购票须知 / 知情同意书", content.consent());
    box.addView(content.realName());
    UiForms.addField(box, "第三方实名 HTTPS 端点（勾选实名时必填）", content.api());
    return new DraftFormFields(sched, content);
  }

  private ScheduleInputs buildScheduleInputs(Event existing, LocalDateTime now) {
    LocalDateTime baseMinute = now.withSecond(0).withNano(0);
    String eventTimeInit =
        existing == null
            ? UiForms.formatEditableDateTime(baseMinute.plusDays(5))
            : UiForms.formatEditableDateTime(existing.getEventTime());
    String saleTimeInit =
        existing == null
            ? UiForms.formatEditableDateTime(baseMinute)
            : UiForms.formatEditableDateTime(existing.getSaleStartTime());
    EditText titleEt =
        UiKit.input(activity, "请输入活动名称", existing == null ? "春季摇滚夜" : existing.getTitle());
    EditText priceEt =
        UiForms.signedDecimalInput(
            activity,
            "正数金额（可填 0/-10 测拦截）",
            existing == null ? "150.00" : existing.getPrice().toString());
    EditText capEt =
        UiForms.signedIntInput(
            activity,
            "正整数（可填 0 测拦截）",
            existing == null ? "20" : String.valueOf(existing.getMaxCapacity()));
    EditText eventTimeEt = UiKit.input(activity, "yyyy-MM-dd HH:mm", eventTimeInit);
    EditText saleTimeEt = UiKit.input(activity, "yyyy-MM-dd HH:mm", saleTimeInit);
    return new ScheduleInputs(titleEt, priceEt, capEt, eventTimeEt, saleTimeEt);
  }

  private ContentInputs buildContentInputs(Event existing) {
    EventDetail det = existing == null ? null : existing.getDetail();
    EditText descEt =
        UiKit.input(
            activity,
            "请输入节目/出演介绍",
            existing == null ? "现场演出图文视频详情介绍" : (det == null ? "" : det.getDescription()));
    String imgInit =
        existing == null
            ? "poster1.png\nposter2.png"
            : (det == null ? "" : UiForms.formatImageUrls(det.getImageUrls()));
    EditText imagesEt = UiForms.multilineInput(activity, "每行一个图片 URL（可留空）", imgInit);
    EditText videoEt =
        UiKit.input(activity, "选填视频链接", det == null ? "" : det.getVideoUrl());
    EditText seatEt =
        UiKit.input(
            activity,
            "请输入座位区域规则",
            existing == null ? "主会场分区座位" : (det == null ? "" : det.getSeatLayoutInfo()));
    EditText consentEt =
        UiKit.input(
            activity,
            "必填风险提示与退票须知（清空可测拦截）",
            existing == null
                ? "本人同意退票手续费与入场检票规则"
                : (det == null ? "" : det.getInformedConsentText()));
    CheckBox realNameCb =
        UiForms.checkBox(
            activity, "要求活动额外第三方实名认证", existing != null && existing.isRequireRealName());
    String apiInit = existing == null ? "" : existing.getThirdPartyAuthApi();
    EditText apiEt = UiKit.input(activity, "如 https://org-auth.mock/verify", apiInit);
    return new ContentInputs(descEt, imagesEt, videoEt, seatEt, consentEt, realNameCb, apiEt);
  }

  private record ScheduleInputs(
      EditText title,
      EditText price,
      EditText cap,
      EditText eventTime,
      EditText saleStartTime) {}

  private record ContentInputs(
      EditText desc,
      EditText images,
      EditText video,
      EditText seat,
      EditText consent,
      CheckBox realName,
      EditText api) {}

  private record DraftFormFields(ScheduleInputs schedule, ContentInputs content) {}

  private boolean saveDraftFromDialog(Event existing, DraftFormFields f) {
    try {
      AppContainer c = UiKit.container(activity);
      ScheduleInputs s = f.schedule();
      ContentInputs ct = f.content();
      LocalDateTime eventTime =
          UiForms.parseRequiredDateTime(UiKit.textOf(s.eventTime()), "开演时间");
      LocalDateTime saleStart =
          UiForms.parseRequiredDateTime(UiKit.textOf(s.saleStartTime()), "开售时间");
      int cap = UiForms.parseInt(s.cap(), "总票量上限");
      List<String> imgs = UiForms.parseImageUrls(UiKit.textOf(ct.images()));
      EventDraftCommand cmd =
          new EventDraftCommand(
              UiKit.textOf(s.title()),
              eventTime,
              saleStart,
              Money.of(UiForms.parseDecimal(s.price(), "门票单价").toPlainString()),
              cap,
              ct.realName().isChecked(),
              UiKit.textOf(ct.api()),
              new EventDetail(
                  UiKit.textOf(ct.desc()),
                  imgs,
                  UiKit.textOf(ct.video()),
                  UiKit.textOf(ct.consent()),
                  UiKit.textOf(ct.seat())));
      if (existing == null) {
        c.eventService().createDraft(userId, cmd);
        UiKit.toast(activity, "草稿创建成功");
      } else {
        c.eventService().updateDraft(userId, existing.getEventId(), cmd);
        UiKit.toast(activity, "草稿更新成功");
      }
      onRefresh.run();
      return true;
    } catch (RuntimeException ex) {
      UiKit.alert(activity, "保存被拦截", ex.getMessage());
      return false;
    }
  }

  private void showExpandDialog(Event ev) {
    LinearLayout box = UiForms.dialogBox(activity);
    EditText seatsEt = UiForms.signedIntInput(activity, "可填 0/-5 测拦截", "5");
    UiForms.addField(box, "追加放票座位数", seatsEt);
    new AlertDialog.Builder(activity)
        .setTitle("免费扩容 - " + ev.getTitle())
        .setView(box)
        .setPositiveButton(
            "确认扩容",
            (d, w) ->
                runAction(
                    () -> {
                      int seats = UiForms.parseInt(seatsEt, "追加座位数");
                      AppContainer c = UiKit.container(activity);
                      c.eventService().expandCapacity(userId, ev.getEventId(), seats, c.now());
                    },
                    "扩容成功（免平台手续费）"))
        .setNegativeButton("取消", null)
        .show();
  }

  private void showDelayDialog(Event ev) {
    LinearLayout box = UiForms.dialogBox(activity);
    box.addView(UiKit.body(activity, "原定开演: " + UiForms.formatEditableDateTime(ev.getEventTime())));
    EditText newTimeEt =
        UiKit.input(
            activity,
            "yyyy-MM-dd HH:mm（须晚于原开演且晚于当前时间）",
            UiForms.formatEditableDateTime(ev.getEventTime().plusDays(7)));
    UiForms.addField(box, "推迟后新开演时间", newTimeEt);
    new AlertDialog.Builder(activity)
        .setTitle("推迟活动 - " + ev.getTitle())
        .setView(box)
        .setPositiveButton(
            "确认推迟",
            (d, w) ->
                runAction(
                    () -> {
                      LocalDateTime nextTime =
                          UiForms.parseRequiredDateTime(UiKit.textOf(newTimeEt), "推迟后开演时间");
                      AppContainer c = UiKit.container(activity);
                      c.eventService().delayEvent(userId, ev.getEventId(), nextTime, c.now());
                    },
                    "活动已推迟，已开启参与者免责全退通道"))
        .setNegativeButton("取消", null)
        .show();
  }

  private void showAssignInspectorDialog(Event ev) {
    LinearLayout box = UiForms.dialogBox(activity);
    EditText nameEt = UiKit.input(activity, "请输入已注册检票员用户名", AppContainer.DEMO_SCANNER_USER);
    UiForms.addField(box, "检票员用户名", nameEt);
    new AlertDialog.Builder(activity)
        .setTitle("授权检票员 - " + ev.getTitle())
        .setView(box)
        .setPositiveButton(
            "授权",
            (d, w) ->
                runAction(
                    () -> {
                      AppContainer c = UiKit.container(activity);
                      c.eventService()
                          .assignInspectorByUsername(userId, ev.getEventId(), UiKit.textOf(nameEt));
                    },
                    "检票员授权成功"))
        .setNegativeButton("取消", null)
        .show();
  }

  private void showReadOnlyComments(String eventId, String title) {
    List<Comment> list = UiKit.container(activity).commentService().listComments(eventId);
    StringBuilder sb = new StringBuilder();
    if (list.isEmpty()) {
      sb.append("暂无评论。");
    } else {
      for (Comment cm : list) {
        sb.append("[").append(cm.getAuthorUsername()).append("] ").append(cm.getContent())
            .append("\n");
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
