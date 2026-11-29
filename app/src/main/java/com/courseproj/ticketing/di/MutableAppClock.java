package com.courseproj.ticketing.di;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe adjustable application clock defaulting to system wall-clock time while allowing
 * manual acceptance testers to advance simulated time across timeouts, event days, and deadlines.
 */
public final class MutableAppClock extends Clock {
  private final ZoneId zone;
  private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);

  public MutableAppClock() {
    this(ZoneId.systemDefault());
  }

  public MutableAppClock(ZoneId zone) {
    this.zone = zone;
  }

  @Override
  public ZoneId getZone() {
    return zone;
  }

  @Override
  public Clock withZone(ZoneId targetZone) {
    MutableAppClock copy = new MutableAppClock(targetZone);
    copy.offset.set(this.offset.get());
    return copy;
  }

  @Override
  public Instant instant() {
    return Instant.now().plus(offset.get());
  }

  public LocalDateTime now() {
    return LocalDateTime.now(this);
  }

  public void advance(Duration delta) {
    offset.updateAndGet(current -> current.plus(delta));
  }

  public void resetToSystemTime() {
    offset.set(Duration.ZERO);
  }

  public boolean isSimulated() {
    return !offset.get().isZero();
  }
}
