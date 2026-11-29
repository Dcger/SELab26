package com.courseproj.ticketing;

import android.app.Application;
import android.util.Log;
import com.courseproj.ticketing.di.AppContainer;

/** Application entry point for standalone ticketing app. */
public class TicketingApplication extends Application {
  private static final String TAG = "TicketingApp";
  private AppContainer appContainer;

  @Override
  public void onCreate() {
    super.onCreate();
    appContainer = new AppContainer(this);
    try {
      appContainer.seedDemoDataIfEmpty();
    } catch (RuntimeException ex) {
      Log.e(TAG, "Failed to seed initial demo data", ex);
    }
  }

  public AppContainer appContainer() {
    return appContainer;
  }
}
