package com.courseproj.ticketing.ui.scanner;

import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.dto.CheckInResultDto;
import com.courseproj.ticketing.model.Event;
import com.courseproj.ticketing.ui.common.UiForms;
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
    String title = "现场检票终端 - " + (username == null ? "" : username);
    root = UiKit.createScreenRoot(this, title, true);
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
    int prevIdx = eventSpinner == null ? 0 : eventSpinner.getSelectedItemPosition();

    root.removeAllViews();
    UiKit.addClockBanner(this, root, this::render);

    LinearLayout card = UiKit.card(this);
    card.addView(UiKit.heading(this, "选择已授权场次"));
    List<String> labels = loadAuthorizedEventLabels();
    eventSpinner = UiForms.spinner(this, labels);
    if (prevIdx >= 0 && prevIdx < labels.size()) {
      eventSpinner.setSelection(prevIdx);
    }
    card.addView(eventSpinner);

    card.addView(UiKit.heading(this, "输入或粘贴门票二维码"));
    qrInput = UiKit.input(this, "粘贴二维码字符串", prevQr);
    card.addView(qrInput);
    card.addView(UiKit.button(this, "核验入场（单次有效，零隐私返回）", v -> performScan()));
    card.addView(UiKit.button(this, "填入本场待核验票码（授权范围内快捷测试）", v -> fillQr(false)));
    card.addView(UiKit.button(this, "填入另一已授权场次票码（测跨场隔离）", v -> fillQr(true)));
    card.addView(UiKit.button(this, "刷新授权场次", v -> render()));

    resultView = UiKit.body(this, prevRes);
    card.addView(resultView);
    root.addView(card);
  }

  private List<String> loadAuthorizedEventLabels() {
    AppContainer c = UiKit.container(this);
    eventIds.clear();
    List<String> labels = new ArrayList<>();
    for (Event ev : c.checkInService().listAuthorizedEvents(userId)) {
      eventIds.add(ev.getEventId());
      labels.add(
          ev.getTitle()
              + " ["
              + ev.getStatus()
              + " | "
              + UiKit.formatTime(ev.getEventTime())
              + "]");
    }
    if (labels.isEmpty()) {
      labels.add("（暂无授权场次，请先由组织方授权）");
    }
    return labels;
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
      String outcome =
          res.isValid()
              ? "核验通过 [VALID]\n票号: " + res.getTicketId() + "\n座位: " + res.getSeatNumber()
              : "核验拒绝 [" + res.getMessage() + "]（非当日/跨场次/重复扫码/伪造码）";
      resultView.setText(outcome);
    } catch (RuntimeException ex) {
      String intercepted = "异常拦截：" + ex.getMessage();
      resultView.setText(intercepted);
    }
  }

  private void fillQr(boolean fromOtherAuthorizedEvent) {
    if (eventIds.isEmpty()) {
      UiKit.toast(this, "当前检票员暂无授权场次");
      return;
    }
    String selectedEventId = eventIds.get(eventSpinner.getSelectedItemPosition());
    AppContainer c = UiKit.container(this);
    if (!fromOtherAuthorizedEvent) {
      Optional<String> qr = c.checkInService().sampleAuthorizedUnusedQr(userId, selectedEventId);
      if (qr.isPresent()) {
        qrInput.setText(qr.get());
        UiKit.toast(this, "已填入本场待核验票码");
      } else {
        UiKit.toast(this, "本场暂无 UNUSED 状态门票");
      }
      return;
    }
    for (String candidateEventId : eventIds) {
      if (!candidateEventId.equals(selectedEventId)) {
        Optional<String> qr = c.checkInService().sampleAuthorizedUnusedQr(userId, candidateEventId);
        if (qr.isPresent()) {
          qrInput.setText(qr.get());
          UiKit.toast(this, "已填入另一已授权场次的真实票码");
          return;
        }
      }
    }
    UiKit.toast(this, "其他已授权场次暂无 UNUSED 门票（可从参与者页复制票码粘贴测试）");
  }
}
