package org.mwolff.fbcrm.rechnung.web;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.application.Rechnungsverweis;

/**
 * Der Verweis auf die andere Seite eines Stornos, wie Seite und Liste ihn nennen (Plan #514, E11).
 *
 * @param id Kennung der anderen Rechnung — der Griff, mit dem die Oberflaeche zu ihr fuehrt
 * @param nummer ihre Nummer
 * @param datum ihr Rechnungsdatum
 */
public record RechnungsverweisResponse(long id, String nummer, LocalDate datum) {

  /** Die Sicht der Oberflaeche auf einen Verweis, oder {@code null} ohne Verweis. */
  static @Nullable RechnungsverweisResponse of(final @Nullable Rechnungsverweis verweis) {
    return verweis == null
        ? null
        : new RechnungsverweisResponse(verweis.id(), verweis.nummer(), verweis.datum());
  }
}
