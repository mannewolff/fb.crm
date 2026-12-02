package org.mwolff.fbcrm.wiedervorlage.application;

import java.time.Instant;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;

/**
 * Am Traeger steht inzwischen eine nicht erledigte Wiedervorlage, und das Setzen ersetzte sie (Plan
 * #568, E5; fachliche Quelle #502, Kriterien 4 und 13).
 *
 * <p>Zwei Wege fuehren hierher. Hat der Anwendungsfall die vorhandene Zeile gelesen, nennt die
 * Meldung deren Urheber und Zeitpunkt. Legen zwei Sitzungen zugleich die erste Wiedervorlage an,
 * haelt {@code UNIQUE} die zweite auf; dann weiss der Anwendungsfall nur, dass es die Zeile gibt,
 * nicht von wem — die Meldung bleibt ohne beides, wie beim Zweig fuer {@code
 * ObjectOptimisticLockingFailureException}.
 *
 * <p>Art „veraltet": Wer setzen wollte, hatte einen Stand ohne Wiedervorlage vor sich, und den gibt
 * es nicht mehr.
 */
public final class WiedervorlageInzwischenGesetzt extends Bearbeitungskonflikt {

  /**
   * Die vorhandene Wiedervorlage ist gelesen.
   *
   * @param urheberKonto wer sie zuletzt gesetzt oder geaendert hat
   * @param handelndesKonto wer gerade abgewiesen wird
   * @param zeitpunkt wann sie zuletzt gespeichert wurde
   */
  public WiedervorlageInzwischenGesetzt(
      final long urheberKonto, final long handelndesKonto, final Instant zeitpunkt) {
    super(Art.VERALTET, urheberKonto, handelndesKonto, zeitpunkt);
  }

  /**
   * Die Datenbank hat die zweite Anlage am selben Traeger abgewiesen.
   *
   * @param handelndesKonto wer gerade abgewiesen wird
   * @param ursache die Verletzung von {@code UNIQUE}, die das Rennen aufgedeckt hat
   */
  public WiedervorlageInzwischenGesetzt(final long handelndesKonto, final Throwable ursache) {
    super(Art.VERALTET, null, handelndesKonto, null);
    initCause(ursache);
  }
}
