package com.courseproj.ticketing.ui.common;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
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
import com.courseproj.ticketing.TicketingApplication;
import com.courseproj.ticketing.di.AppContainer;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Minimal UI helpers shared by thin Android activities to avoid duplicating layout boilerplate. */
public final class UiKit {
  public static final String EXTRA_USER_ID = "extra_user_id";
  public static final String EXTRA_USER_ROLE = "extra_user_role";
  public static final String EXTRA_USERNAME = "extra_username";
  public static final DateTimeFormatter TIME_FMT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

  private UiKit() {
    throw new UnsupportedOperationException("Utility class");
  }

  public static AppContainer container(Activity activity) {
    return ((TicketingApplication) activity.getApplication()).appContainer();
  }

  public static int dp(Context ctx, int value) {
    return Math.round(value * ctx.getResources().getDisplayMetrics().density);
  }

  public static LinearLayout createScrollableRoot(Activity activity) {
    ScrollView scroll = new ScrollView(activity);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(Color.parseColor("#F5F6FA"));
    LinearLayout root = new LinearLayout(activity);
    root.setOrientation(LinearLayout.VERTICAL);
    int pad = dp(activity, 14);
    root.setPadding(pad, pad, pad, pad);
    scroll.addView(
        root,
        new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    activity.setContentView(scroll);
    return root;
  }

  public static TextView heading(Context ctx, String text) {
    TextView tv = new TextView(ctx);
    tv.setText(text);
    tv.setTextSize(17f);
    tv.setTypeface(Typeface.DEFAULT_BOLD);
    tv.setTextColor(Color.parseColor("#1E293B"));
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
    tv.setTextColor(Color.parseColor("#334155"));
    tv.setPadding(0, dp(ctx, 2), 0, dp(ctx, 2));
    return tv;
  }

  public static LinearLayout card(Context ctx) {
    LinearLayout box = new LinearLayout(ctx);
    box.setOrientation(LinearLayout.VERTICAL);
    int pad = dp(ctx, 12);
    box.setPadding(pad, pad, pad, pad);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(Color.WHITE);
    bg.setCornerRadius(dp(ctx, 8));
    bg.setStroke(dp(ctx, 1), Color.parseColor("#CBD5E1"));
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
    if (initial != null) {
      et.setText(initial);
    }
    return et;
  }

  public static EditText passwordInput(Context ctx, String hint, String initial) {
    EditText et = input(ctx, hint, initial);
    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    return et;
  }

  public static Button button(Context ctx, String label, View.OnClickListener listener) {
    Button btn = new Button(ctx);
    btn.setText(label);
    btn.setAllCaps(false);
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
    btn.setOnClickListener(listener);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    lp.rightMargin = dp(ctx, 4);
    btn.setLayoutParams(lp);
    return btn;
  }

  /** Renders a compact time-control banner shared across screens for manual time-window testing. */
  public static void addClockBanner(Activity activity, LinearLayout parent, Runnable onChanged) {
    AppContainer c = container(activity);
    LinearLayout box = card(activity);
    String mode = c.clock().isSimulated() ? " [模拟推进中]" : " [系统时间]";
    box.addView(body(activity, "系统时钟: " + formatTime(c.now()) + mode));
    LinearLayout row = row(activity);
    row.addView(
        compactButton(
            activity,
            "+16分",
            v -> {
              c.clock().advance(Duration.ofMinutes(16));
              onChanged.run();
            }));
    row.addView(
        compactButton(
            activity,
            "+1天",
            v -> {
              c.clock().advance(Duration.ofDays(1));
              onChanged.run();
            }));
    row.addView(
        compactButton(
            activity,
            "+7天",
            v -> {
              c.clock().advance(Duration.ofDays(7));
              onChanged.run();
            }));
    row.addView(
        compactButton(
            activity,
            "重置时间",
            v -> {
              c.clock().resetToSystemTime();
              onChanged.run();
            }));
    box.addView(row);
    parent.addView(box);
  }

  public static String formatTime(LocalDateTime time) {
    return time == null ? "-" : time.format(TIME_FMT);
  }

  public static void toast(Context ctx, String message) {
    Toast.makeText(ctx, message, Toast.LENGTH_LONG).show();
  }

  public static void alert(Context ctx, String title, String message) {
    new AlertDialog.Builder(ctx)
        .setTitle(title)
        .setMessage(message)
        .setPositiveButton("确定", null)
        .show();
  }

  public static void showQrDialog(Context ctx, String title, String qrPayload, String summary) {
    LinearLayout box = new LinearLayout(ctx);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setGravity(Gravity.CENTER_HORIZONTAL);
    int pad = dp(ctx, 16);
    box.setPadding(pad, pad, pad, pad);

    Bitmap bmp = QrCodeRenderer.renderQrBitmap(qrPayload, 520);
    ImageView iv = new ImageView(ctx);
    iv.setImageBitmap(bmp);
    box.addView(iv, new LinearLayout.LayoutParams(dp(ctx, 220), dp(ctx, 220)));
    box.addView(body(ctx, summary));
    box.addView(body(ctx, "票码: " + qrPayload));

    new AlertDialog.Builder(ctx)
        .setTitle(title)
        .setView(box)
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
    return et.getText() == null ? "" : et.getText().toString().trim();
  }
}
