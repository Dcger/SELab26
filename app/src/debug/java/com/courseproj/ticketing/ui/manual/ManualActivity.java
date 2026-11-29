package com.courseproj.ticketing.ui.manual;

import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.di.ManualSession;
import com.courseproj.ticketing.exception.TicketingException;
import com.courseproj.ticketing.infra.db.RoomTicketDatabase;
import com.courseproj.ticketing.infra.db.TicketingRoomDatabase;
import java.util.function.Supplier;

/** Interactive M6 acceptance session in an isolated Room database. */
public final class ManualActivity extends AppCompatActivity {
  private static ManualSession session;
  private static TicketingRoomDatabase room;
  private LinearLayout panel;
  private TextView feedback;

  @Override
  protected void onCreate(Bundle saved) {
    super.onCreate(saved);
    if (session == null) {
      resetSession();
    }
    home();
  }

  private void resetSession() {
    if (room != null) {
      room.close();
    }
    room = TicketingRoomDatabase.createInMemory(this);
    session = new ManualSession(RoomTicketDatabase.from(room));
  }

  private void page(String title) {
    setTitle(title);
    ScrollView scroll = new ScrollView(this);
    panel = new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    int pad = (int) (16 * getResources().getDisplayMetrics().density);
    panel.setPadding(pad, pad, pad, pad);
    scroll.addView(panel);
    setContentView(scroll);
    feedback = label("");
    feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  }

  private TextView label(String value) {
    TextView text = new TextView(this);
    text.setText(value);
    text.setTextSize(17);
    panel.addView(text);
    return text;
  }

  private void button(String text, Runnable action) {
    Button button = new Button(this);
    button.setText(text);
    button.setOnClickListener(view -> action.run());
    panel.addView(button);
  }

  private void action(String title, Supplier<String> operation) {
    button(title, () -> {
      try {
        feedback.setText(operation.get());
      } catch (TicketingException rejected) {
        feedback.setText(rejected.getMessage());
      }
    });
  }

  private void home() {
    page("M6 · 人工实测");
    label("海边音乐会   " + session.show + "\n实测时间   " + session.now());
    label("先由组织方授权，再到检票台核验。推进到次日可测试缺席、候补退款和评论。");
    button("组织方 · 授权与评论", this::organizer);
    button("检票员 · 输码核验", this::scanner);
    button("参与者 · 我的票与评论", this::participants);
    button("推进到次日并处理到期票", () -> {
      session.advanceToNextDay();
      home();
      feedback.setText("已处理到期票，可切换参与者查看结果");
    });
    button("重新开始演示", () -> new androidx.appcompat.app.AlertDialog.Builder(this)
        .setMessage("清空本次演示的核验和评论记录？")
        .setNegativeButton("返回", null)
        .setPositiveButton("重新开始", (dialog, which) -> {
          resetSession();
          home();
        }).show());
  }

  private void organizer() {
    page("组织方 · 海边音乐会");
    label(session.authorized() ? "检票员 gate 已授权" : "检票员 gate 尚未授权");
    button("授权 gate 检票", () -> {
      session.authorize();
      organizer();
    });
    showReviews();
    button("返回角色选择", this::home);
  }

  private void scanner() {
    page("检票台 · 海边音乐会");
    EditText code = new EditText(this);
    code.setSingleLine();
    code.setHint("输入或粘贴票码");
    panel.addView(code);
    button("填入本场测试码", () -> code.setText(session.ticket(session.buyer,
        session.mainEvent).getQrCode()));
    button("填入其他场次测试码", () -> code.setText(session.ticket(session.buyer,
        session.otherEvent).getQrCode()));
    action("核验", () -> {
      var result = session.scan(code.getText().toString());
      return result.valid() ? "有效（VALID）  座位 " + result.seatNumber() : "无效（INVALID）";
    });
    button("返回角色选择", this::home);
  }

  private void participants() {
    page("参与者 · 选择演示账号");
    button("alice · 本场持票人", () -> participant("alice", session.buyer));
    button("bob · 未到场持票人", () -> participant("bob", session.absent));
    button("carol · 候补人", () -> participant("carol", session.waiting));
    button("visitor · 未购票", () -> participant("visitor", session.visitor));
    button("返回角色选择", this::home);
  }

  private void participant(String name, String user) {
    page(name + " · 海边音乐会");
    for (var ticket : session.orders.listParticipantTickets(user)) {
      if (ticket.getEventId().equals(session.mainEvent)) {
        label("票状态   " + ticket.getStatus());
        if (ticket.getQrCode() != null) {
          label("票码   " + ticket.getQrCode()).setTextIsSelectable(true);
        }
        action("申请退票", () -> session.orders.refundTicket(user, ticket.getTicketId(),
            session.now()).getStatus().name());
      }
    }
    EditText content = new EditText(this);
    content.setHint("输入活动评价");
    panel.addView(content);
    action("发表评价", () -> {
      session.post(user, content.getText().toString());
      participant(name, user);
      return "评价已发布";
    });
    showReviews();
    button("返回角色选择", this::home);
  }

  private void showReviews() {
    var comments = session.reviews.listComments(session.mainEvent);
    if (comments.isEmpty()) {
      label("暂无评价");
    }
    for (var comment : comments) {
      label(comment.getAuthorUsername() + "  ·  " + comment.getContent());
    }
  }
}
