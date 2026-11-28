package com.courseproj.ticketing.ui.auth;

import android.os.Bundle;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.courseproj.ticketing.R;

/** Entry activity hosting role-based login and quick role switcher. */
public class MainActivity extends AppCompatActivity {
  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    TextView placeholder = new TextView(this);
    placeholder.setText(R.string.app_name);
    setContentView(placeholder);
  }
}
