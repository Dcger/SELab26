package com.courseproj.ticketing.di;

import com.courseproj.ticketing.exception.ValidationException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Thread-safe monotonic forward-adjustable application clock defaulting to system wall-clock time
 * while allowing manual acceptance testers to advance simulated time across timeouts, event days,
 * and post-event deadlines without backward causal rewind.
 */
public final class MutableAppClock extends Clock {
  private final ZoneId zone;
  private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);
  private volatile Runnable onAdvanceListener;
  private volatile Consumer<Duration> offsetSaver;

  public MutableAppClock() {
    this(ZoneId.systemDefault());
  }

  public MutableAppClock(ZoneId zone) {
    if (zone == null) {
      throw new ValidationException("zone must not be null");
    }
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

  /** Advances simulated time strictly forward (non-negative delta) and notifies sync hook. */
  public void advance(Duration delta) {
    if (delta == null || delta.isNegative()) {
      throw new ValidationException("Clock advance delta must be non-negative");
    }
    Duration committed = offset.updateAndGet(current -> checkedAddOffset(current, delta));
    Consumer<Duration> saver = offsetSaver;
    if (saver != null && !delta.isZero()) {
      saver.accept(committed);
    }
    Runnable listener = onAdvanceListener;
    if (listener != null && !delta.isZero()) {
      listener.run();
    }
  }

  private Duration checkedAddOffset(Duration base, Duration delta) {
    try {
      Duration candidate = base.plus(delta);
      LocalDateTime.ofInstant(Instant.now().plus(candidate), zone);
      return candidate;
    } catch (ArithmeticException | DateTimeException ex) {
      throw new ValidationException("Clock advance delta overflows representable date-time", ex);
    }
  }

  void restoreOffset(Duration persisted) {
    if (persisted == null || persisted.isNegative() || persisted.isZero()) {
      return;
    }
    offset.updateAndGet(
        current -> {
          Duration verified = checkedAddOffset(Duration.ZERO, persisted);
          return verified.compareTo(current) > 0 ? verified : current;
        });
  }

  void setOffsetSaver(Consumer<Duration> saver) {
    this.offsetSaver = saver;
  }

  void setOnAdvanceListener(Runnable listener) {
    this.onAdvanceListener = listener;
  }

  /** Package-private reset invoked exclusively alongside storage wipe in {@link AppContainer}. */
  void resetToSystemTime() {
    offset.set(Duration.ZERO);
  }

  public boolean isSimulated() {
    return !offset.get().isZero();
  }
}
