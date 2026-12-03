package org.mwolff.fbcrm.rechnung.web;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.angebot.domain.Angebotsanlage;
import org.mwolff.fbcrm.angebot.domain.Vorschauart;
import org.mwolff.fbcrm.rechnung.application.Angebotsdokument;

/**
 * Was das Erzeugen eines Angebotsdokuments zurueckgibt (fachliche Quelle #504, Kriterien 1 und 5;
 * Plan #578, E14): die neue Anlage und die Angebotsnummer.
 *
 * <p>Die Anlage traegt dieselben Felder wie eine Zeile der Karte „Anlagen", damit die Ansicht sie
 * ohne zweiten Aufruf zeigen kann. Eine Version des Angebots traegt die Antwort nicht: Das Erzeugen
 * aendert den Stand des Angebots nicht, und die Ansicht behaelt ihren.
 *
 * @param anlage die neu abgelegte Anlage
 * @param angebotsnummer die Nummer des Angebots, wie sie vergeben ist
 */
public record AngebotsdokumentResponse(Anlage anlage, String angebotsnummer) {

  /** Die Sicht der Oberflaeche auf das Ergebnis des Erzeugens. */
  static AngebotsdokumentResponse of(final Angebotsdokument dokument) {
    final Angebotsanlage anlage = dokument.anlage();
    return new AngebotsdokumentResponse(
        new Anlage(
            anlage.requireId(),
            anlage.dateiName(),
            anlage.groesse(),
            anlage.vorschauArt(),
            anlage.createdAt()),
        dokument.angebotsnummer());
  }

  /**
   * Die Anlage, wie sie die Karte „Anlagen" fuehrt.
   *
   * @param id Kennung der Anlage
   * @param dateiName Dateiname, aus der Angebotsnummer gebildet
   * @param groesse Groesse in Byte
   * @param vorschauArt die erkannte Art fuer die Vorschau
   * @param createdAt Zeitpunkt des Ablegens
   */
  public record Anlage(
      long id,
      String dateiName,
      long groesse,
      @Nullable Vorschauart vorschauArt,
      Instant createdAt) {}
}
