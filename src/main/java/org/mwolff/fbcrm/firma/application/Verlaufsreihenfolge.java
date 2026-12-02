package org.mwolff.fbcrm.firma.application;

import java.util.Comparator;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;

/**
 * Die eine Reihenfolge des Verlaufs: neuester zuerst (Plan #527, E13; fachliche Quelle #500,
 * Kriterium 6).
 *
 * <p>Gezaehlt wird der Zeitpunkt der Anlage absteigend; bei Gleichstand steht die hoehere Kennung
 * oben — der zuletzt gespeicherte Eintrag, und zwei Aufrufe liefern dieselbe Liste. Sortiert wird
 * in der Anwendungsschicht und nicht im Bestand, dieselbe Aufteilung wie bei der Reihenfolge der
 * Kommentare am Angebot (Plan #141, E8): Die Ordnung ist eine Aussage der Ansicht, keine
 * Eigenschaft der Zeilen.
 */
final class Verlaufsreihenfolge {

  /** Neuester zuerst, bei gleichem Zeitpunkt die hoehere Kennung. */
  static final Comparator<Verlaufseintrag> NEUESTE_ZUERST =
      Comparator.comparing(Verlaufseintrag::createdAt, Comparator.reverseOrder())
          .thenComparing(Verlaufseintrag::requireId, Comparator.reverseOrder());

  private Verlaufsreihenfolge() {}
}
