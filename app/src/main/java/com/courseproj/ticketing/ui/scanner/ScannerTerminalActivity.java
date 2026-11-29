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
import com.courseproj.ticketing.model.Inspector;
import com.courseproj.ticketing.model.Ticket;
import com.courseproj.ticketing.model.TicketStatus;
import com.courseproj.ticketing.ui.common.UiKit;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * On-site inspector terminal UI module for single-use QR verification corresponding to UML
 * {@code ScannerUI} (REQ-012).
 */
public class ScannerTerminalActivity extends AppCompatActivity {
  private String userId;
  private Spinner eventSpinner;
  private EditText qrInput;
  private TextView resultView;
  private final List<String> eventIds = new ArrayList<>();

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    userId = getIntent().getStringExtra(UiKit.EXTRA_USER_ID);
    String username = getIntent().getStringExtra(UiKit.EXTRA_USERNAME);
    setTitle("现场检票终端 - " + username);

    LinearLayout root = UiKit.createScrollableRoot(this);
    LinearLayout card = UiKit.card(this);
    card.addView(UiKit.heading(this, "选择已授权场次"));
    eventSpinner = new Spinner(this);
    card.addView(eventSpinner);

    card.addView(UiKit.heading(this, "输入或粘贴门票二维码"));
    qrInput = UiKit.input(this, "粘贴二维码字符串", "");
    card.addView(qrInput);
    card.addView(UiKit.button(this, "核验入场（单次有效，零隐私返回）", v -> performScan()));
    card.addView(UiKit.button(this, "填入本场首张待核验票码（测试快捷）", v -> fillFirstUnusedQr()));
    card.addView(UiKit.button(this, "刷新授权场次", v -> loadAuthorizedEvents()));

    resultView = UiKit.body(this, "等待检票...");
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
          labels.add(ev.get().getTitle() + " [" + ev.get().getStatus() + "]");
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
    try {
      CheckInResultDto res =
          UiKit.container(this)
              .checkInService()
              .scanAndVerify(userId, selectedEventId, UiKit.textOf(qrInput), LocalDateTime.now());
      String text =
          res.isValid()
              ? "核验通过 [VALID]\n票号: " + res.getTicketId() + "\n座位: " + res.getSeatNumber()
              : "核验拒绝 [" + res.getMessage() + "]（已拒入场或重复扫码）";
      resultView.setText(text);
    } catch (RuntimeException ex) {
      resultView.setText("异常拦截: " + ex.getMessage());
    }
  }

  private void fillFirstUnusedQr() {
    if (eventIds.isEmpty()) {
      return;
    }
    String selectedEventId = eventIds.get(eventSpinner.getSelectedItemPosition());
    List<Ticket> tickets =
        UiKit.container(this).database().ticketRepository().findByEventId(selectedEventId);
    for (Ticket t : tickets) {
      if (t.getStatus() == TicketStatus.UNUSED && t.getQrCode() != null) {
        qrInput.setText(t.getQrCode());
        UiKit.toast(this, "已填入待核验票码: " + t.getSeatNumber());
        return;
      }
    }
    UiKit.toast(this, "本场暂无 UNUSED 状态门票");
  }
}
