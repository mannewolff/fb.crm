package org.mwolff.fbcrm.wiedervorlage.application;

import java.time.Instant;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;

/**
 * Die Wiedervorlage wurde seit dem Oeffnen gespeichert, und das Aendern oder Erledigen beruht auf
 * dem alten Stand (Plan #568, E5; fachliche Quelle #502, Kriterium 13).
 *
 * <p>Die Wiedervorlage traegt ihre eigene Version, getrennt von Angebot und Firma (Kriterium 15).
 * Status und Abbildung nach 409 legt {@link Bearbeitungskonflikt} fest.
 */
public final class WiedervorlageGeaendert extends Bearbeitungskonflikt {

  /**
   * Der Konflikt mit allem, was die Meldung nennt.
   *
   * @param urheberKonto wer die Wiedervorlage zuletzt gesetzt oder geaendert hat
   * @param handelndesKonto wer gerade abgewiesen wird
   * @param zeitpunkt wann sie zuletzt gespeichert wurde
   */
  public WiedervorlageGeaendert(
      final long urheberKonto, final long handelndesKonto, final Instant zeitpunkt) {
    super(Art.VERALTET, urheberKonto, handelndesKonto, zeitpunkt);
  }
}
