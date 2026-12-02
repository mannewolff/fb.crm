package org.mwolff.fbcrm.wiedervorlage.application;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;

/**
 * Die Wiedervorlage wurde inzwischen erledigt; Aendern und Erledigen werden abgewiesen (Plan #568,
 * E6; fachliche Quelle #502, Kriterien 13 und 14).
 *
 * <p>Urheber und Zeitpunkt stammen aus dem Vermerk des Erledigens an der Zeile. Die Art {@code
 * erledigt} geht der Version vor: Wer an einer erledigten Wiedervorlage arbeitet, soll davon
 * erfahren und nicht von einem Stand, den es nicht mehr gibt.
 */
public final class WiedervorlageErledigt extends Bearbeitungskonflikt {

  /**
   * Der Konflikt mit allem, was die Meldung nennt.
   *
   * @param erledigtVon wer erledigt hat, oder {@code null}, wenn die Zeile es nicht weiss
   * @param handelndesKonto wer gerade abgewiesen wird
   * @param erledigtAm wann erledigt wurde
   */
  public WiedervorlageErledigt(
      final @Nullable Long erledigtVon, final long handelndesKonto, final Instant erledigtAm) {
    super(Art.ERLEDIGT, erledigtVon, handelndesKonto, erledigtAm);
  }
}
