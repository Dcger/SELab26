package com.courseproj.ticketing.ui.common;

import static com.courseproj.ticketing.model.DomainPreconditions.optionalTrimmed;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.CompoundButtonCompat;
import com.courseproj.ticketing.exception.ValidationException;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventDetail;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * High-contrast form widgets, permanent visible field labels, lossless date-time round-trip
 * formatters, and full event detail renderers.
 */
public final class UiForms {
  private static final DateTimeFormatter MINUTE_FMT =
      DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT);
  private static final DateTimeFormatter SECOND_FMT =
      DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);
  private static final DateTimeFormatter NANO_FMT =
      DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSSSSSSSS")
          .withResolverStyle(ResolverStyle.STRICT);

  private UiForms() {
    throw new UnsupportedOperationException("Utility class");
  }

  public static LinearLayout dialogBox(Context ctx) {
    LinearLayout box = new LinearLayout(ctx);
    box.setOrientation(LinearLayout.VERTICAL);
    box.setBackgroundColor(Color.WHITE);
    int pad = UiKit.dp(ctx, 16);
    box.setPadding(pad, pad, pad, pad);
    return box;
  }

  public static ScrollView wrapScroll(Context ctx, View child) {
    ScrollView sv = new ScrollView(ctx);
    sv.setFillViewport(true);
    sv.setBackgroundColor(Color.WHITE);
    sv.addView(
        child,
        new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    return sv;
  }

  /** Appends a permanent visible field label directly above an input or spinner control. */
  public static void addField(LinearLayout parent, String labelText, View control) {
    Context ctx = parent.getContext();
    TextView label = new TextView(ctx);
    label.setText(labelText);
    label.setTextSize(12.5f);
    label.setTypeface(Typeface.DEFAULT_BOLD);
    label.setTextColor(Color.parseColor("#475569"));
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = UiKit.dp(ctx, 6);
    lp.bottomMargin = UiKit.dp(ctx, 1);
    label.setLayoutParams(lp);
    parent.addView(label);
    parent.addView(control);
  }

  public static EditText signedIntInput(Context ctx, String hint, String initial) {
    EditText et = UiKit.input(ctx, hint, initial);
    et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
    et.setTextColor(UiKit.COLOR_TEXT_PRIMARY);
    et.setHintTextColor(UiKit.COLOR_TEXT_HINT);
    return et;
  }

  public static EditText signedDecimalInput(Context ctx, String hint, String initial) {
    EditText et = UiKit.input(ctx, hint, initial);
    et.setInputType(
        InputType.TYPE_CLASS_NUMBER
            | InputType.TYPE_NUMBER_FLAG_DECIMAL
            | InputType.TYPE_NUMBER_FLAG_SIGNED);
    et.setTextColor(UiKit.COLOR_TEXT_PRIMARY);
    et.setHintTextColor(UiKit.COLOR_TEXT_HINT);
    return et;
  }

  public static CheckBox checkBox(Context ctx, String label, boolean checked) {
    CheckBox cb = new CheckBox(ctx);
    cb.setText(label);
    cb.setChecked(checked);
    cb.setTextColor(UiKit.COLOR_TEXT_PRIMARY);
    cb.setTextSize(14f);
    CompoundButtonCompat.setButtonTintList(cb, ColorStateList.valueOf(UiKit.COLOR_PRIMARY));
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = UiKit.dp(ctx, 4);
    lp.bottomMargin = UiKit.dp(ctx, 4);
    cb.setLayoutParams(lp);
    return cb;
  }

  public static <T> Spinner spinner(Context ctx, T[] items) {
    return spinner(ctx, Arrays.asList(items));
  }

  public static <T> Spinner spinner(Context ctx, List<T> items) {
    Spinner sp = new Spinner(ctx);
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(UiKit.COLOR_INPUT_BG);
    bg.setCornerRadius(UiKit.dp(ctx, 6));
    bg.setStroke(UiKit.dp(ctx, 1), UiKit.COLOR_BORDER);
    sp.setBackground(bg);
    LinearLayout.LayoutParams lp =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    lp.topMargin = UiKit.dp(ctx, 2);
    lp.bottomMargin = UiKit.dp(ctx, 4);
    sp.setLayoutParams(lp);

    ArrayAdapter<T> adapter =
        new ArrayAdapter<T>(ctx, android.R.layout.simple_spinner_item, items) {
          @NonNull
          @Override
          public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            View view = super.getView(position, convertView, parent);
            styleSpinnerItem(ctx, view, false);
            return view;
          }

          @Override
          public View getDropDownView(
              int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            View view = super.getDropDownView(position, convertView, parent);
            styleSpinnerItem(ctx, view, true);
            return view;
          }
        };
    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    sp.setAdapter(adapter);
    return sp;
  }

  private static void styleSpinnerItem(Context ctx, View view, boolean dropdown) {
    if (view instanceof TextView tv) {
      tv.setTextColor(UiKit.COLOR_TEXT_PRIMARY);
      tv.setBackgroundColor(dropdown ? Color.WHITE : Color.TRANSPARENT);
      int padH = UiKit.dp(ctx, 10);
      int padV = UiKit.dp(ctx, dropdown ? 12 : 9);
      tv.setPadding(padH, padV, padH, padV);
    }
  }

  public static int parseInt(EditText et, String fieldLabel) {
    String raw = UiKit.textOf(et);
    if (raw.isEmpty()) {
      throw new ValidationException(fieldLabel + " 不能为空");
    }
    try {
      return Integer.parseInt(raw);
    } catch (NumberFormatException ex) {
      throw new ValidationException(fieldLabel + " 必须为有效整数: " + raw);
    }
  }

  public static BigDecimal parseDecimal(EditText et, String fieldLabel) {
    String raw = UiKit.textOf(et);
    if (raw.isEmpty()) {
      throw new ValidationException(fieldLabel + " 不能为空");
    }
    try {
      return new BigDecimal(raw);
    } catch (NumberFormatException ex) {
      throw new ValidationException(fieldLabel + " 必须为有效小数: " + raw);
    }
  }

  public static EditText multilineInput(Context ctx, String hint, String initial) {
    EditText et = UiKit.input(ctx, hint, initial);
    et.setSingleLine(false);
    et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    et.setMinLines(2);
    return et;
  }

  /** Formats image URLs one per line so URLs containing commas round-trip losslessly. */
  public static String formatImageUrls(List<String> urls) {
    return urls == null || urls.isEmpty() ? "" : String.join("\n", urls);
  }

  /** Parses newline-separated image URLs while preserving commas inside individual URLs. */
  public static List<String> parseImageUrls(String rawInput) {
    String raw = optionalTrimmed(rawInput);
    if (raw.isEmpty()) {
      return List.of();
    }
    List<String> out = new ArrayList<>();
    for (String line : raw.split("\\R")) {
      String cleaned = optionalTrimmed(line);
      if (!cleaned.isEmpty()) {
        out.add(cleaned);
      }
    }
    return List.copyOf(out);
  }

  /** Formats a timestamp without truncating non-zero seconds or nanoseconds on edit round-trips. */
  public static String formatEditableDateTime(LocalDateTime time) {
    if (time == null) {
      return "";
    }
    if (time.getNano() != 0) {
      return time.format(NANO_FMT);
    }
    if (time.getSecond() != 0) {
      return time.format(SECOND_FMT);
    }
    return time.format(MINUTE_FMT);
  }

  /** Parses a required timestamp formatted as {@code yyyy-MM-dd HH:mm[:ss[.SSSSSSSSS]]}. */
  public static LocalDateTime parseRequiredDateTime(String rawInput, String fieldLabel) {
    String raw = optionalTrimmed(rawInput);
    if (raw.isEmpty()) {
      throw new ValidationException(fieldLabel + " 不能为空");
    }
    try {
      if (raw.contains("T")) {
        return LocalDateTime.parse(raw);
      }
      if (raw.length() == 16 && raw.charAt(10) == ' ') {
        return LocalDateTime.parse(raw, MINUTE_FMT);
      }
      if (raw.length() == 19 && raw.charAt(10) == ' ') {
        return LocalDateTime.parse(raw, SECOND_FMT);
      }
      if (raw.length() > 19 && raw.charAt(10) == ' ' && !raw.substring(11).contains(" ")) {
        return LocalDateTime.parse(raw.substring(0, 10) + "T" + raw.substring(11));
      }
      throw new ValidationException(
          fieldLabel + " 格式错误（请填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd HH:mm:ss）: " + raw);
    } catch (DateTimeParseException ex) {
      throw new ValidationException(
          fieldLabel + " 格式错误（请填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd HH:mm:ss）: " + raw);
    }
  }

  public static LocalDateTime parseOptionalDateTime(
      String rawInput, String fieldLabel, boolean endOfDayWhenDateOnly) {
    String raw = optionalTrimmed(rawInput);
    if (raw.isEmpty()) {
      return null;
    }
    if (raw.length() == 10) {
      try {
        LocalDate d = LocalDate.parse(raw);
        return endOfDayWhenDateOnly ? d.atTime(LocalTime.MAX) : d.atStartOfDay();
      } catch (DateTimeParseException ex) {
        throw new ValidationException(fieldLabel + " 日期格式错误（请填 yyyy-MM-dd）: " + raw);
      }
    }
    return parseRequiredDateTime(raw, fieldLabel);
  }

  /** Formats complete event configuration, detail media, consent, and rate snapshots for review. */
  public static String formatFullEventDetail(Event ev) {
    EventDetail d = ev.getDetail();
    String detailBlock =
        d == null
            ? "\n详情配置: （未填写）"
            : "\n文字介绍: "
                + d.getDescription()
                + "\n宣传图片: "
                + (d.getImageUrls().isEmpty() ? "无" : d.getImageUrls())
                + "\n宣传视频: "
                + (d.getVideoUrl().isEmpty() ? "无" : d.getVideoUrl())
                + "\n座位分配说明: "
                + d.getSeatLayoutInfo()
                + "\n购票知情同意书: "
                + d.getInformedConsentText();
    return "活动ID: "
        + ev.getEventId()
        + "\n组织方ID: "
        + ev.getOrganizerId()
        + "\n状态: "
        + ev.getStatus()
        + "\n票价: ¥"
        + ev.getPrice()
        + " | 已售/预占/容量: "
        + ev.getSoldCount()
        + "/"
        + ev.getReservedCount()
        + "/"
        + ev.getMaxCapacity()
        + "\n开售时间: "
        + formatEditableDateTime(ev.getSaleStartTime())
        + "\n开演时间: "
        + formatEditableDateTime(ev.getEventTime())
        + "\n推迟次数: "
        + ev.getEventDelayCount()
        + " | 已计违约金: ¥"
        + ev.calculateTriggeredPenalty()
        + "\n要求活动实名: "
        + (ev.isRequireRealName() ? "是" : "否")
        + "\n第三方实名API: "
        + (ev.getThirdPartyAuthApi().isEmpty() ? "无" : ev.getThirdPartyAuthApi())
        + "\n费率快照: 佣金="
        + ev.getCommissionRateSnapshot()
        + " / 推迟违约="
        + ev.getDelayPenaltyRateSnapshot()
        + " / 取消违约="
        + ev.getCancelPenaltyRateSnapshot()
        + detailBlock;
  }
}
