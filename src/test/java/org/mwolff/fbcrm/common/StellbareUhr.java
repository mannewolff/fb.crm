package org.mwolff.fbcrm.common;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

/**
 * Eine Uhr fuer Integrationstests, die wie die Uhr der Anwendung laeuft (mikrosekundengenau), bis
 * sie auf einen festen Zeitpunkt gestellt wird (Issue #561; Plan #587, E16).
 *
 * <p>Sie ersetzt die Bean {@code clock} aus {@code TimeConfig} ueber {@code @TestBean(name =
 * "clock", methodName = "org.mwolff.fbcrm.common.StellbareUhr#stellbareUhr")}. Weil jede Klasse
 * dieselbe Fabrik nennt, teilen sie sich den Anwendungskontext. Ein Fall, der die Uhr stellt,
 * laesst sie danach wieder laufen.
 *
 * <p>Eine Fassung in anderer Zone ({@link #withZone}) teilt den festen Zeitpunkt mit ihr. Die
 * Anfragen laufen in den Threads des Servers, darum steht er in einer {@link AtomicReference}.
 *
 * <p>Eine einzige Fassung fuer alle Tests: Eine zweite Abschrift liefe auseinander (Gate P13).
 */
public final class StellbareUhr extends Clock {

  private static final Clock LAUFEND = Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));

  private final ZoneId zone;
  private final AtomicReference<@Nullable Instant> fest;

  /** Eine laufende Uhr in UTC. */
  public StellbareUhr() {
    this(ZoneOffset.UTC, new AtomicReference<>());
  }

  private StellbareUhr(final ZoneId zone, final AtomicReference<@Nullable Instant> fest) {
    this.zone = zone;
    this.fest = fest;
  }

  /** Die Fabrik der Bean {@code clock} fuer {@code @TestBean}. */
  public static Clock stellbareUhr() {
    return new StellbareUhr();
  }

  /** Haelt die Uhr auf dem genannten Zeitpunkt an. */
  public void stelleAuf(final Instant zeitpunkt) {
    fest.set(zeitpunkt);
  }

  /** Laesst die Uhr wieder mit der Zeit laufen. */
  public void laufeWeiter() {
    fest.set(null);
  }

  @Override
  public ZoneId getZone() {
    return zone;
  }

  @Override
  public Clock withZone(final ZoneId andere) {
    return new StellbareUhr(andere, fest);
  }

  @Override
  public Instant instant() {
    final @Nullable Instant angehalten = fest.get();
    return angehalten == null ? LAUFEND.instant() : angehalten;
  }
}
