package com.courseproj.ticketing.ui.scanner;

import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.model.EventStatus;
import com.courseproj.ticketing.model.Inspector;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.ui.common.UiKit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * On-site inspector terminal UI module for single-use QR verification corresponding to UML
 * {@code ScannerUI} (REQ-012).
 */
public class ScannerTerminalActivity extends AppCompatActivity {
  private String userId;
  private LinearLayout root;
  private Spinner eventSpinner;
  private EditText qrInput;
  private TextView resultView;
  private final List<String> eventIds = new ArrayList<>();

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    userId = getIntent().getStringExtra(UiKit.EXTRA_USER_ID);
    String username = getIntent().getStringExtra(UiKit.EXTRA_USERNAME);
    if (userId == null) {
      finish();
      return;
    }
    setTitle("现场检票终端 - " + username);
    root = UiKit.createScrollableRoot(this);
    render();
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (root != null) {
      render();
    }
  }

  private void render() {
    String prevQr = qrInput == null ? "" : UiKit.textOf(qrInput);
    String prevRes = resultView == null ? "等待检票..." : resultView.getText().toString();
    root.removeAllViews();
    UiKit.addClockBanner(this, root, this::render);

    LinearLayout card = UiKit.card(this);
    card.addView(UiKit.heading(this, "选择已授权场次"));
    eventSpinner = new Spinner(this);
    card.addView(eventSpinner);

    card.addView(UiKit.heading(this, "输入或粘贴门票二维码"));
    qrInput = UiKit.input(this, "粘贴二维码字符串", prevQr);
    card.addView(qrInput);
    card.addView(UiKit.button(this, "核验入场（单次有效，零隐私返回）", v -> performScan()));
    card.addView(UiKit.button(this, "填入本场待核验票码（测试快捷）", v -> fillQr(false)));
    card.addView(UiKit.button(this, "填入其他场次票码（测跨场隔离）", v -> fillQr(true)));
    card.addView(UiKit.button(this, "刷新授权场次", v -> render()));

    resultView = UiKit.body(this, prevRes);
    card.addView(resultView);
    root.addView(card);
    loadAuthorizedEvents();
  }

  private void loadAuthorizedEvents() {
    AppContainer c = UiKit.container(this);
    eventIds.clear();
    List<String> labels = new ArrayList<>();
    Optional<Inspector> insp = c.database().userRepository().findInspectorById(userId);
    if (insp.isPresent()) {
      for (String eid : insp.get().getAuthorizedEventIds()) {
        Optional<Event> ev = c.database().eventRepository().findById(eid);
        if (ev.isPresent()) {
          eventIds.add(eid);
          labels.add(
              ev.get().getTitle()
                  + " ["
                  + ev.get().getStatus()
                  + " | "
                  + UiKit.formatTime(ev.get().getEventTime())
                  + "]");
        }
      }
    }
    if (labels.isEmpty()) {
      labels.add("（暂无授权场次，请先由组织方授权）");
    }
    eventSpinner.setAdapter(
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
  }

  private void performScan() {
    if (eventIds.isEmpty()) {
      UiKit.alert(this, "无法核验", "当前检票员未获得任何场次授权");
      return;
    }
    String selectedEventId = eventIds.get(eventSpinner.getSelectedItemPosition());
    AppContainer c = UiKit.container(this);
    try {
      CheckInResultDto res =
          c.checkInService().scanAndVerify(userId, selectedEventId, UiKit.textOf(qrInput), c.now());
      String text =
          res.isValid()
              ? "核验通过 [VALID]\n票号: " + res.getTicketId() + "\n座位: " + res.getSeatNumber()
              : "核验拒绝 [" + res.getMessage() + "]（非当日/跨场次/重复扫码/伪造码）";
      resultView.setText(text);
    } catch (RuntimeException ex) {
      resultView.setText("异常拦截: " + ex.getMessage());
    }
  }

  private void fillQr(boolean fromOtherEvent) {
    if (eventIds.isEmpty()) {
      return;
    }
    String selectedEventId = eventIds.get(eventSpinner.getSelectedItemPosition());
    AppContainer c = UiKit.container(this);
    if (!fromOtherEvent) {
      if (fillUnusedFromEvent(c, selectedEventId)) {
        return;
      }
      UiKit.toast(this, "本场暂无 UNUSED 状态门票");
      return;
    }
    for (Event ev : c.database().eventRepository().findByStatus(EventStatus.PUBLISHED)) {
      if (!ev.getEventId().equals(selectedEventId) && fillUnusedFromEvent(c, ev.getEventId())) {
        return;
      }
    }
    UiKit.toast(this, "其他场次暂无 UNUSED 状态门票");
  }

  private boolean fillUnusedFromEvent(AppContainer c, String eventId) {
    for (Ticket t : c.database().ticketRepository().findByEventId(eventId)) {
      if (t.getStatus() == TicketStatus.UNUSED && t.getQrCode() != null) {
        qrInput.setText(t.getQrCode());
        UiKit.toast(this, "已填入票码（座位 " + t.getSeatNumber() + "）");
        return true;
      }
    }
    return false;
  }
}
