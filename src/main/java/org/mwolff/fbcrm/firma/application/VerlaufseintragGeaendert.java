package org.mwolff.fbcrm.firma.application;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;

/**
 * Der Eintrag im Verlauf wurde seit dem Oeffnen geaendert, und das Aendern oder Loeschen beruht auf
 * dem alten Stand (Plan #527, E5; fachliche Quelle #500, Kriterium 10).
 *
 * <p>Der Eintrag traegt seine eigene Version, getrennt von der Firma und ihren Ansprechpartnern
 * (Kriterium 11). Status und Abbildung nach 409 legt {@link Bearbeitungskonflikt} fest.
 */
public final class VerlaufseintragGeaendert extends Bearbeitungskonflikt {

  /**
   * Der Konflikt mit allem, was die Meldung nennt.
   *
   * @param urheberKonto wer den Eintrag zuletzt geaendert hat, oder {@code null}, wenn die Zeile es
   *     nicht weiss
   * @param handelndesKonto wer gerade abgewiesen wird
   * @param zeitpunkt wann der Eintrag zuletzt geaendert wurde
   */
  public VerlaufseintragGeaendert(
      final @Nullable Long urheberKonto, final long handelndesKonto, final Instant zeitpunkt) {
    super(Art.VERALTET, urheberKonto, handelndesKonto, zeitpunkt);
  }
}
