package org.mwolff.fbcrm.wiedervorlage.application;

import java.util.Comparator;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Die eine Reihenfolge der faelligen Wiedervorlagen: die aelteste zuerst (Plan #568, E9; fachliche
 * Quelle #502, Kriterium 6).
 *
 * <p>Gezaehlt wird das Datum aufsteigend; bei gleichem Datum steht die zuerst gespeicherte oben.
 * „Zuerst gespeichert" meint den Zeitpunkt des jetzigen Stands ({@code updatedAt}), nicht die erste
 * Anlage der Zeile: Eine verschobene Wiedervorlage ist mit dem neuen Datum neu gespeichert, und
 * {@code createdAt} truege nach einem neuen Setzen den Zeitpunkt einer laengst erledigten (E4).
 * Zuletzt entscheidet die Kennung aufsteigend, damit zwei Aufrufe dieselbe Liste liefern.
 *
 * <p>Sortiert wird in der Anwendungsschicht und nicht im Bestand, dieselbe Aufteilung wie bei der
 * Reihenfolge des Verlaufs (Plan #527, E13): Die Ordnung ist eine Aussage der Ansicht, keine
 * Eigenschaft der Zeilen.
 */
final class Wiedervorlagenreihenfolge {

  /** Aelteste zuerst, bei gleichem Datum die zuerst gespeicherte, dann die kleinere Kennung. */
  static final Comparator<Wiedervorlage> AELTESTE_ZUERST =
      Comparator.comparing(Wiedervorlage::datum)
          .thenComparing(Wiedervorlage::updatedAt)
          .thenComparingLong(Wiedervorlage::requireId);

  private Wiedervorlagenreihenfolge() {}
}
