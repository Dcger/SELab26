package com.courseproj.ticketing.ui.common;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.courseproj.ticketing.TicketingApplication;
import com.courseproj.ticketing.di.AppContainer;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Shared Edge-to-Edge inset-aware layout and high-contrast light-theme widget builders for Android
 * API 26..35 screens.
 */
public final class UiKit {
  public static final String EXTRA_USER_ID = "extra_user_id";
  public static final String EXTRA_USER_ROLE = "extra_user_role";
  public static final String EXTRA_USERNAME = "extra_username";
  public static final DateTimeFormatter TIME_FMT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

  public static final int COLOR_PAGE_BG = Color.parseColor("#F5F6FA");
  public static final int COLOR_SURFACE = Color.WHITE;
  public static final int COLOR_INPUT_BG = Color.parseColor("#F8FAFC");
  public static final int COLOR_BORDER = Color.parseColor("#CBD5E1");
  public static final int COLOR_PRIMARY = Color.parseColor("#1565C0");
  public static final int COLOR_PRIMARY_DARK = Color.parseColor("#0D47A1");
  public static final int COLOR_TEXT_PRIMARY = Color.parseColor("#0F172A");
  public static final int COLOR_TEXT_BODY = Color.parseColor("#334155");
  public static final int COLOR_TEXT_HINT = Color.parseColor("#64748B");

  private static final int QR_RENDER_PX = 360;

  private UiKit() {
    throw new UnsupportedOperationException("Utility class");
  }

  public static AppContainer container(Activity activity) {
    return ((TicketingApplication) activity.getApplication()).appContainer();
  }

  public static int dp(Context ctx, int value) {
    return Math.round(value * ctx.getResources().getDisplayMetrics().density);
  }

  /**
   * Attaches an Android 15 Edge-to-Edge safe screen layout with a top app bar (inset below system
   * status bar / cutout) and a scrollable content container (inset above navigation bar / IME).
   */
  public static LinearLayout createScreenRoot(
      Activity activity, String screenTitle, boolean showSwitchAccount) {
    LinearLayout outer = new LinearLayout(activity);
    outer.setOrientation(LinearLayout.VERTICAL);
    outer.setBackgroundColor(COLOR_PAGE_BG);

    LinearLayout header = buildTopBar(activity, screenTitle, showSwitchAccount);
    outer.addView(
        header,
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    ScrollView scroll = new ScrollView(activity);
    scroll.setFillViewport(true);
    scroll.setClipToPadding(false);
    scroll.setBackgroundColor(COLOR_PAGE_BG);

    LinearLayout content = new LinearLayout(activity);
    content.setOrientation(LinearLayout.VERTICAL);
    int pad = dp(activity, 14);
    content.setPadding(pad, pad, pad, pad);
    scroll.addView(
        content,
        new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    ViewCompat.setOnApplyWindowInsetsListener(
        scroll,
        (v, windowInsets) -> {
          Insets bars =
              windowInsets.getInsets(
                  WindowInsetsCompat.Type.navigationBars()
                      | WindowInsetsCompat.Type.displayCutout()
                      | WindowInsetsCompat.Type.ime());
          content.setPadding(pad + bars.left, pad, pad + bars.right, pad + bars.bottom);
          return windowInsets;
        });

    outer.addView(
        scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    activity.setContentView(outer);

    WindowCompat.setDecorFitsSystemWindows(activity.getWindow(), false);
    View decorView = activity.getWindow().getDecorView();
    WindowInsetsControllerCompat controller =
        WindowCompat.getInsetsController(activity.getWindow(), decorView);
    controller.setAppearanceLightStatusBars(false);
    controller.setAppearanceLightNavigationBars(true);
    ViewCompat.requestApplyInsets(outer);
    return content;
  }

  private static LinearLayout buildTopBar(
      Activity activity, String screenTitle, boolean showSwitchAccount) {
    LinearLayout bar = new LinearLayout(activity);
    bar.setOrientation(LinearLayout.HORIZONTAL);
    bar.setGravity(Gravity.CENTER_VERTICAL);
    bar.setBackgroundColor(COLOR_PRIMARY);
    bar.setElevation(dp(activity, 4));
    int padH = dp(activity, 16);
    int padV = dp(activity, 12);
    bar.setPadding(padH, padV, padH, padV);

    TextView titleTv = new TextView(activity);
    titleTv.setText(screenTitle);
    titleTv.setTextSize(17f);
    titleTv.setTypeface(Typeface.DEFAULT_BOLD);
    titleTv.setTextColor(Color.WHITE);
    titleTv.setMaxLines(1);
    titleTv.setEllipsize(TextUtils.TruncateAt.END);
    bar.addView(
        titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    if (showSwitchAccount) {
      Button exitBtn = new Button(activity);
      exitBtn.setText("切换账号");
      exitBtn.setAllCaps(false);
      exitBtn.setTextSize(12f);
      exitBtn.setTextColor(Color.WHITE);
      exitBtn.setMinHeight(0);
      exitBtn.setMinimumHeight(0);
      int btnH = dp(activity, 10);
      int btnV = dp(activity, 5);
      exitBtn.setPadding(btnH, btnV, btnH, btnV);
      GradientDrawable pill = new GradientDrawable();
      pill.setColor(COLOR_PRIMARY_DARK);
      pill.setCornerRadius(dp(activity, 6));
      pill.setStroke(dp(activity, 1), Color.parseColor("#90CAF9"));
      exitBtn.setBackground(pill);
      exitBtn.setOnClickListener(v -> activity.finish());
      bar.addView(exitBtn);
    }

    ViewCompat.setOnApplyWindowInsetsListener(
        bar,
        (v, windowInsets) -> {
          Insets topInsets =
              windowInsets.getInsets(
                  WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout());
          v.setPadding(padH + topInsets.left, padV + topInsets.top, padH + topInsets.right, padV);
          return windowInsets;
        });
    return bar;
  }

  public static TextView heading(Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextSize(16.5f);
    tv.setTypeface(Typeface.DEFAULT_BOLD);
    tv.setTextColor(COLOR_TEXT_PRIMARY);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = dp(ctx, 8);
    lp.bottomMargin = dp(ctx, 4);
    tv.setLayoutParams(lp);
    return tv;
  }

  public static TextView body(Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextSize(14f);
    tv.setTextColor(COLOR_TEXT_BODY);
    tv.setPadding(0, dp(ctx, 2), 0, dp(ctx, 2));
    return tv;
  }

  public static TextView warningBanner(Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextSize(13.5f);
    tv.setTypeface(Typeface.DEFAULT_BOLD);
    tv.setTextColor(Color.parseColor("#B91C1C"));
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.parseColor("#FEF2F2"));
    bg.setCornerRadius(dp(ctx, 6));
    bg.setStroke(dp(ctx, 1), Color.parseColor("#FCA5A5"));
    tv.setBackground(bg);
    int padH = dp(ctx, 10);
    int padV = dp(ctx, 6);
    tv.setPadding(padH, padV, padH, padV);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = dp(ctx, 4);
    lp.bottomMargin = dp(ctx, 4);
    tv.setLayoutParams(lp);
    return tv;
  }

  public static LinearLayout card(Context ctx) {
    LinearLayout box = new LinearLayout(ctx);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = dp(ctx, 12);
    box.setPadding(pad, pad, pad, pad);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(COLOR_SURFACE);
    bg.setCornerRadius(dp(ctx, 8));
    bg.setStroke(dp(ctx, 1), COLOR_BORDER);
    box.setBackground(bg);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.bottomMargin = dp(ctx, 10);
    box.setLayoutParams(lp);
    return box;
  }

  public static LinearLayout row(Context ctx) {
    LinearLayout row = new LinearLayout(ctx);
    row.setOrientation(LinearLayout.HORIZONTAL);
    return row;
  }

  public static EditText input(Context ctx, String hint, String initial) {
    EditText et = new EditText(ctx);
    et.setHint(hint);
    et.setTextColor(COLOR_TEXT_PRIMARY);
    et.setHintTextColor(COLOR_TEXT_HINT);
    et.setTextSize(14.5f);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(COLOR_INPUT_BG);
    bg.setCornerRadius(dp(ctx, 6));
    bg.setStroke(dp(ctx, 1), COLOR_BORDER);
    et.setBackground(bg);
    int padH = dp(ctx, 10);
    int padV = dp(ctx, 9);
    et.setPadding(padH, padV, padH, padV);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = dp(ctx, 4);
    lp.bottomMargin = dp(ctx, 4);
    et.setLayoutParams(lp);
    if (initial != null) {
      et.setText(initial);
    }
    return et;
  }

  public static EditText passwordInput(Context ctx, String hint, String initial) {
    EditText et = input(ctx, hint, initial);
    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    et.setTypeface(Typeface.DEFAULT);
    et.setTextColor(COLOR_TEXT_PRIMARY);
    et.setHintTextColor(COLOR_TEXT_HINT);
    return et;
  }

  public static Button button(Context ctx, String label, View.OnClickListener listener) {
    Button btn = new Button(ctx);
    btn.setText(label);
    btn.setAllCaps(false);
    btn.setTextColor(Color.WHITE);
    ViewCompat.setBackgroundTintList(btn, ColorStateList.valueOf(COLOR_PRIMARY));
    btn.setOnClickListener(listener);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = dp(ctx, 4);
    btn.setLayoutParams(lp);
    return btn;
  }

  public static Button compactButton(Context ctx, String label, View.OnClickListener listener) {
    Button btn = new Button(ctx);
    btn.setText(label);
    btn.setAllCaps(false);
    btn.setTextSize(12f);
    btn.setTextColor(Color.WHITE);
    ViewCompat.setBackgroundTintList(btn, ColorStateList.valueOf(COLOR_PRIMARY));
    btn.setOnClickListener(listener);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.rightMargin = dp(ctx, 4);
    btn.setLayoutParams(lp);
    return btn;
  }

  /**
   * Synchronizes due deadlines on render and provides forward clock-advance buttons that
   * automatically sweep expired orders, refund unfilled waitlists, and finish due events.
   */
  public static void addClockBanner(Activity activity, LinearLayout parent, Runnable onChanged) {
    AppContainer c = container(activity);
    c.syncDueDeadlinesOnRender();
    LinearLayout box = card(activity);
    String mode = c.clock().isSimulated() ? " [模拟推进中]" : " [系统时间]";
    box.addView(body(activity, "业务时钟: " + formatTime(c.now()) + mode));
    LinearLayout row = row(activity);
    row.addView(
        compactButton(
            activity, "+16分", v -> stepClock(activity, c, Duration.ofMinutes(16), onChanged)));
    row.addView(
        compactButton(
            activity, "+1天", v -> stepClock(activity, c, Duration.ofDays(1), onChanged)));
    row.addView(
        compactButton(
            activity, "+3天", v -> stepClock(activity, c, Duration.ofDays(3), onChanged)));
    row.addView(
        compactButton(
            activity, "+7天", v -> stepClock(activity, c, Duration.ofDays(7), onChanged)));
    box.addView(row);
    box.addView(body(activity, "推进时钟会自动清扫超时订单、完结跨日场次、退回未成候补并标记缺席票过期。"));
    parent.addView(box);
  }

  private static void stepClock(
      Activity activity, AppContainer c, Duration delta, Runnable onChanged) {
    String notice = c.advanceClockAndSync(delta);
    if (!notice.isEmpty()) {
      toast(activity, "自动到期同步：" + notice);
    }
    onChanged.run();
  }

  public static String formatTime(LocalDateTime time) {
    return time == null ? "-" : time.format(TIME_FMT);
  }

  public static void toast(Context ctx, String message) {
    Toast.makeText(ctx, message, Toast.LENGTH_LONG).show();
  }

  public static void alert(Context ctx, String title, String message) {
    LinearLayout box = UiForms.dialogBox(ctx);
    box.addView(body(ctx, message == null ? "" : message));
    new AlertDialog.Builder(ctx)
        .setTitle(title)
        .setView(UiForms.wrapScroll(ctx, box))
        .setPositiveButton("确定", null)
        .show();
  }

  public static void showQrDialog(Context ctx, String title, String qrPayload, String summary) {
    LinearLayout box = UiForms.dialogBox(ctx);
    box.setGravity(Gravity.CENTER_HORIZONTAL);

    Bitmap bmp = QrCodeRenderer.renderQrBitmap(qrPayload, QR_RENDER_PX);
    ImageView iv = new ImageView(ctx);
    iv.setImageBitmap(bmp);
    box.addView(iv, new LinearLayout.LayoutParams(dp(ctx, 210), dp(ctx, 210)));
    box.addView(body(ctx, summary));
    box.addView(body(ctx, "票码: " + qrPayload));

    new AlertDialog.Builder(ctx)
        .setTitle(title)
        .setView(UiForms.wrapScroll(ctx, box))
        .setNeutralButton(
            "复制票码",
            (d, w) -> {
              ClipboardManager cm =
                  (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
              if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("ticket_qr", qrPayload));
                toast(ctx, "已复制票码，可粘贴至检票终端");
              }
            })
        .setPositiveButton("关闭", null)
        .show();
  }

  public static String textOf(EditText et) {
    return et == null || et.getText() == null ? "" : et.getText().toString().trim();
  }
}
