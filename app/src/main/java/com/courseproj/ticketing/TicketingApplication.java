package com.courseproj.ticketing;

import android.app.Application;
import com.courseproj.ticketing.di.AppContainer;

/** Application entry point for standalone ticketing app. */
public class TicketingApplication extends Application {
  private AppContainer appContainer;

  @Override
  public void onCreate() {
    super.onCreate();
    appContainer = new AppContainer(this);
    appContainer.seedDemoDataIfEmpty();
  }

  public AppContainer appContainer() {
    return appContainer;
  }
}
