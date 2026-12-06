package org.mwolff.fbcrm.rechnung.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;

/**
 * Ein Eintrag der Karte „Zahlungserinnerungen" (Plan #597, E4; #511, Kriterien 2, 7 und 8).
 *
 * @param id Kennung der Erinnerung — der Griff fuer ihr Dokument
 * @param erstelltAm Zeitpunkt des Erzeugens; daraus zeigt die Seite Datum und Uhrzeit
 * @param datum das Datum der Erinnerung, der Kalendertag nach deutscher Zeit
 * @param dateiname der Name, unter dem ihr Dokument hinausgeht
 */
public record ZahlungserinnerungResponse(
    long id, Instant erstelltAm, LocalDate datum, String dateiname) {

  /**
   * Die Sicht der Oberflaeche auf eine abgelegte Erinnerung.
   *
   * @param erinnerung die abgelegte Erinnerung — sie traegt immer eine Kennung
   * @param dateiname der Name ihres Dokuments
   */
  static ZahlungserinnerungResponse of(
      final Zahlungserinnerung erinnerung, final String dateiname) {
    return new ZahlungserinnerungResponse(
        Objects.requireNonNull(erinnerung.id()),
        erinnerung.erstelltAm(),
        erinnerung.datum(),
        dateiname);
  }
}
