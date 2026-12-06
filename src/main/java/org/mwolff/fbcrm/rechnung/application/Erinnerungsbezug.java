package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Was eine Zahlungserinnerung von ihrer Rechnung nennt, und bis wann gezahlt werden soll (Plan
 * #597, E5, E9).
 *
 * <p>Steht er in {@link RechnungDruckdaten}, setzen beide Layouts eine Zahlungserinnerung statt
 * einer Rechnung: den Titel „Zahlungserinnerung", die Anrede, den festen Text aus {@link
 * Belegschreibweisen#erinnerungstext}, den Gruss und den Namen — ohne Positionen, Summen,
 * Einleitungssatz und Satz zum Zahlungsziel. Der Bruttobetrag kommt fertig gerechnet herein; der
 * Satz schreibt ihn nur, wie das Rechnungsdokument ihn schreibt.
 *
 * @param rechnungsnummer die Nummer der Rechnung
 * @param rechnungsdatum das Datum der Rechnung
 * @param faelligkeit der Tag, an dem die Rechnung faellig war
 * @param brutto der offene Bruttobetrag der Rechnung
 * @param zahlungsfrist der Tag, bis zu dem gezahlt werden soll
 */
public record Erinnerungsbezug(
    String rechnungsnummer,
    LocalDate rechnungsdatum,
    LocalDate faelligkeit,
    BigDecimal brutto,
    LocalDate zahlungsfrist) {

  /** Die feste Frist in Kalendertagen nach dem Datum der Erinnerung (#511, Kriterium 5). */
  static final int FRIST_TAGE = 7;

  /**
   * Der Bezug einer Erinnerung vom genannten Tag. Die Frist liegt 7 Kalendertage danach, ohne
   * Ruecksicht auf Wochenende oder Feiertag (#511, Kriterium 5).
   *
   * @param rechnungsnummer die Nummer der Rechnung
   * @param rechnungsdatum das Datum der Rechnung
   * @param faelligkeit der Tag, an dem die Rechnung faellig war
   * @param brutto der offene Bruttobetrag der Rechnung
   * @param erinnerungsdatum das Datum der Erinnerung
   * @return der Bezug samt Zahlungsfrist
   */
  public static Erinnerungsbezug von(
      final String rechnungsnummer,
      final LocalDate rechnungsdatum,
      final LocalDate faelligkeit,
      final BigDecimal brutto,
      final LocalDate erinnerungsdatum) {
    return new Erinnerungsbezug(
        rechnungsnummer,
        rechnungsdatum,
        faelligkeit,
        brutto,
        erinnerungsdatum.plusDays(FRIST_TAGE));
  }
}
