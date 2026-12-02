package org.mwolff.fbcrm.firma.application;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;

/**
 * Der Eintrag im Verlauf wurde inzwischen geloescht; Aendern und Loeschen werden abgewiesen, und es
 * entsteht nichts neu (Plan #527, E4; fachliche Quelle #500, Kriterium 10).
 *
 * <p>Urheber und Zeitpunkt stammen aus dem Kennzeichen an der Zeile. Statt 404 antwortet der Weg
 * 409 mit {@code konflikt.art = "gelöscht"}, damit die Meldung beides nennen kann.
 */
public final class VerlaufseintragGeloescht extends Bearbeitungskonflikt {

  /**
   * Der Konflikt mit allem, was die Meldung nennt.
   *
   * @param urheberKonto wer den Eintrag geloescht hat, oder {@code null}, wenn die Zeile es nicht
   *     weiss
   * @param handelndesKonto wer gerade abgewiesen wird
   * @param zeitpunkt wann der Eintrag geloescht wurde
   */
  public VerlaufseintragGeloescht(
      final @Nullable Long urheberKonto, final long handelndesKonto, final Instant zeitpunkt) {
    super(Art.GELOESCHT, urheberKonto, handelndesKonto, zeitpunkt);
  }
}
