package com.courseproj.ticketing.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.di.AppContainer;
import com.courseproj.ticketing.model.UserAccount;
import com.courseproj.ticketing.model.UserRole;
import com.courseproj.ticketing.ui.admin.AdminConsoleActivity;
import com.courseproj.ticketing.ui.client.ClientDashboardActivity;
import com.courseproj.ticketing.ui.common.UiForms;
import com.courseproj.ticketing.ui.common.UiKit;
import com.courseproj.ticketing.ui.scanner.ScannerTerminalActivity;

/** Entry activity hosting real-name registration, login, clock controls, and demo role switcher. */
public class MainActivity extends AppCompatActivity {
  private LinearLayout root;
  private EditText usernameInput;
  private EditText passwordInput;
  private String usernameDraft = AppContainer.DEMO_BUYER_USER;
  private String passwordDraft = AppContainer.DEMO_BUYER_PASS;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    root = UiKit.createScreenRoot(this, "活动票务与报名系统", false);
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (root != null) {
      render();
    }
  }

  private void render() {
    if (usernameInput != null) {
      usernameDraft = UiKit.textOf(usernameInput);
    }
    if (passwordInput != null) {
      passwordDraft = UiKit.textOf(passwordInput);
    }
    root.removeAllViews();
    UiKit.addClockBanner(this, root, this::render);

    LinearLayout loginCard = UiKit.card(this);
    loginCard.addView(UiKit.heading(this, "账号登录"));
    usernameInput = UiKit.input(this, "请输入用户名", usernameDraft);
    passwordInput = UiKit.passwordInput(this, "请输入密码", passwordDraft);
    UiForms.addField(loginCard, "用户名", usernameInput);
    UiForms.addField(loginCard, "登录密码", passwordInput);
    loginCard.addView(UiKit.button(this, "登录", v -> performLogin()));
    loginCard.addView(UiKit.button(this, "新用户注册（公安实名模拟）", v -> showRegisterDialog()));
    root.addView(loginCard);

    LinearLayout quickCard = UiKit.card(this);
    quickCard.addView(UiKit.heading(this, "演示账号一键切换"));
    quickCard.addView(
        UiKit.body(
            this,
            "已预置：今日音乐节(含buyer门票，当日可扫码)、实名2座场(测候补)、10座标准场(测30%与退票)、待审核论坛。"));
    quickCard.addView(
        UiKit.button(
            this,
            "参与者 (buyer)",
            v -> quickLogin(AppContainer.DEMO_BUYER_USER, AppContainer.DEMO_BUYER_PASS)));
    quickCard.addView(
        UiKit.button(
            this,
            "参与者 2 (buyer2)",
            v -> quickLogin(AppContainer.DEMO_BUYER2_USER, AppContainer.DEMO_BUYER2_PASS)));
    quickCard.addView(
        UiKit.button(
            this,
            "活动组织方 (org)",
            v -> quickLogin(AppContainer.DEMO_ORG_USER, AppContainer.DEMO_ORG_PASS)));
    quickCard.addView(
        UiKit.button(
            this,
            "现场检票员 (scanner)",
            v -> quickLogin(AppContainer.DEMO_SCANNER_USER, AppContainer.DEMO_SCANNER_PASS)));
    quickCard.addView(
        UiKit.button(
            this,
            "平台管理员 (admin)",
            v -> quickLogin(AppContainer.DEMO_ADMIN_USER, AppContainer.DEMO_ADMIN_PASS)));
    quickCard.addView(UiKit.button(this, "重置演示数据与时钟", v -> confirmReset()));
    root.addView(quickCard);
  }

  private void confirmReset() {
    new AlertDialog.Builder(this)
        .setTitle("重置演示数据")
        .setMessage("清空本地数据库、重置模拟时钟并重新初始化全部演示账号与场次？")
        .setPositiveButton(
            "确认重置",
            (d, w) -> {
              UiKit.container(this).resetDemoData();
              usernameInput = null;
              passwordInput = null;
              usernameDraft = AppContainer.DEMO_BUYER_USER;
              passwordDraft = AppContainer.DEMO_BUYER_PASS;
              UiKit.toast(this, "演示数据与业务时钟已重置");
              render();
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private void performLogin() {
    quickLogin(UiKit.textOf(usernameInput), UiKit.textOf(passwordInput));
  }

  private void quickLogin(String username, String password) {
    try {
      UserAccount account = UiKit.container(this).authService().login(username, password);
      routeToRoleHome(account);
    } catch (RuntimeException ex) {
      UiKit.alert(this, "登录失败", ex.getMessage());
    }
  }

  private void showRegisterDialog() {
    LinearLayout box = UiForms.dialogBox(this);
    EditText userEt = UiKit.input(this, "请输入唯一用户名", "");
    EditText phoneEt = UiKit.input(this, "请输入手机号", "13800009999");
    EditText passEt = UiKit.passwordInput(this, "请输入登录密码", "Pass123!");
    Spinner roleSpinner = UiForms.spinner(this, UserRole.values());
    EditText tokenEt = UiKit.input(this, "填 INVALID/TIMEOUT 可测拦截", "PASS-NEW");

    box.addView(UiKit.body(this, "通过公安实名接口核验注册（平台本地零姓名/身份证留存）："));
    UiForms.addField(box, "用户名", userEt);
    UiForms.addField(box, "手机号码", phoneEt);
    UiForms.addField(box, "登录密码", passEt);
    UiForms.addField(box, "账号角色", roleSpinner);
    UiForms.addField(box, "公安实名核验令牌", tokenEt);

    new AlertDialog.Builder(this)
        .setTitle("实名注册")
        .setView(UiForms.wrapScroll(this, box))
        .setPositiveButton(
            "注册并登录",
            (d, w) -> {
              try {
                UserRole role = (UserRole) roleSpinner.getSelectedItem();
                UserAccount created =
                    UiKit.container(this)
                        .authService()
                        .register(
                            UiKit.textOf(userEt),
                            UiKit.textOf(phoneEt),
                            UiKit.textOf(passEt),
                            role,
                            UiKit.textOf(tokenEt));
                usernameDraft = created.getUsername();
                passwordDraft = UiKit.textOf(passEt);
                usernameInput = null;
                passwordInput = null;
                UiKit.toast(this, "注册成功：" + created.getUsername());
                routeToRoleHome(created);
              } catch (RuntimeException ex) {
                UiKit.alert(this, "注册被拦截", ex.getMessage());
              }
            })
        .setNegativeButton("取消", null)
        .show();
  }

  private void routeToRoleHome(UserAccount account) {
    Class<?> target;
    if (account.getRole() == UserRole.INSPECTOR) {
      target = ScannerTerminalActivity.class;
    } else if (account.getRole() == UserRole.ADMIN) {
      target = AdminConsoleActivity.class;
    } else {
      target = ClientDashboardActivity.class;
    }
    Intent intent = new Intent(this, target);
    intent.putExtra(UiKit.EXTRA_USER_ID, account.getUserId());
    intent.putExtra(UiKit.EXTRA_USER_ROLE, account.getRole().name());
    intent.putExtra(UiKit.EXTRA_USERNAME, account.getUsername());
    startActivity(intent);
  }
}
