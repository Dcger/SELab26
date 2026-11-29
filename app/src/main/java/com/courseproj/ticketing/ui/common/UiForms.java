package com.courseproj.ticketing.ui.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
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
import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;

/**
 * High-contrast form widgets (numeric inputs, checkboxes, spinners, scrollable dialog containers)
 * and user-friendly input parsers translating malformed text into {@link ValidationException}.
 */
public final class UiForms {
  private static final DateTimeFormatter MINUTE_FMT =
      DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");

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
    lp.topMargin = UiKit.dp(ctx, 4);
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

  public static long parseLong(EditText et, String fieldLabel) {
    String raw = UiKit.textOf(et);
    if (raw.isEmpty()) {
      throw new ValidationException(fieldLabel + " 不能为空");
    }
    try {
      return Long.parseLong(raw);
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

  public static LocalDateTime plusHoursSafe(LocalDateTime base, long hours, String fieldLabel) {
    try {
      return base.plusHours(hours);
    } catch (DateTimeException | ArithmeticException ex) {
      throw new ValidationException(fieldLabel + " 超出合法日期范围: " + hours);
    }
  }

  /**
   * Parses an optional timestamp formatted as {@code yyyy-MM-dd HH:mm} or {@code yyyy-MM-dd}
   * (expanding date-only bounds to {@code 00:00} for start or {@code 23:59:59} for end).
   */
  public static LocalDateTime parseOptionalDateTime(
      String rawInput, String fieldLabel, boolean endOfDayWhenDateOnly) {
    String raw = rawInput == null ? "" : rawInput.trim();
    if (raw.isEmpty()) {
      return null;
    }
    try {
      if (raw.length() == 10) {
        LocalDate d = LocalDate.parse(raw);
        return endOfDayWhenDateOnly ? d.atTime(23, 59, 59) : d.atStartOfDay();
      }
      return LocalDateTime.parse(raw, MINUTE_FMT);
    } catch (DateTimeParseException ex) {
      throw new ValidationException(
          fieldLabel + " 格式错误（请填 yyyy-MM-dd HH:mm 或 yyyy-MM-dd）: " + raw);
    }
  }
}
