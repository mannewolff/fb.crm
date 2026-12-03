package org.mwolff.fbcrm.rechnung.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Das Angebot traegt keine Position, und darum entsteht kein Angebotsdokument (#504, Kriterium 14;
 * Plan #578, E6, E14).
 *
 * <p>Das Gegenstueck zu {@link RechnungOhnePosition}: Ein Angebot ueber nichts verbrauchte eine
 * Nummer und naennte keine Leistung. Die Ansicht sperrt die Taste schon vorher; diese Abweisung ist
 * die Stelle, an der die Schnittstelle selbst nein sagt.
 *
 * <p>422 wie bei der Rechnung: Das Angebot ist im richtigen Zustand, nur sein Inhalt traegt den
 * Schritt nicht. Ein Feldfehler ist das nicht — die Meldung gehoert an das Angebot als Ganzes.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY, reason = AngebotOhnePosition.MELDUNG)
public final class AngebotOhnePosition extends RuntimeException {

  /** Die Meldung an der Schnittstelle — derselbe Satz, den die Ansicht neben der Taste zeigt. */
  public static final String MELDUNG = "Das Angebot braucht mindestens eine Position.";

  /** Die Abweisung; den Satz traegt {@link #MELDUNG}. */
  AngebotOhnePosition() {
    super(MELDUNG);
  }
}
