package org.mwolff.fbcrm.rechnung.application;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.mwolff.fbcrm.common.Feldfehler;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Fuer das Angebotsdokument fehlen Pflichtangaben — alle fehlenden auf einmal (#504, Kriterium 15;
 * Plan #578, E12).
 *
 * <p>Das Gegenstueck zu {@link PflichtangabenFehlen} fuer das Angebotsdokument, mit eigenem Grund:
 * {@link PflichtangabenFehlen} traegt fest den Satz des Stellens in {@code @ResponseStatus}. Die
 * Felder gehen als {@link Feldfehler} hinaus, unter denselben Namen wie bei der Rechnung, damit die
 * Oberflaeche Feldliste und Meldung wie dort liest.
 *
 * <p>422: Die Anfrage ist wohlgeformt, aber es fehlt etwas, das der Anwender beisteuern muss.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY, reason = AngebotsangabenFehlen.MELDUNG)
public final class AngebotsangabenFehlen extends Feldfehler {

  /** Was der Anwender liest — derselbe Satz, den die Antwort als {@code detail} traegt. */
  public static final String MELDUNG = "Fuer das Angebotsdokument fehlen Pflichtangaben.";

  private final Map<String, List<String>> fehlende;

  /**
   * Die Ausnahme zu den fehlenden Feldern, als unveraenderliche Kopie in der uebergebenen
   * Reihenfolge.
   *
   * @param felder je fehlendem Feld seine Meldung, in der Reihenfolge der Pruefung
   */
  AngebotsangabenFehlen(final Map<String, List<String>> felder) {
    super();
    this.fehlende = Collections.unmodifiableMap(new LinkedHashMap<>(felder));
  }

  @Override
  public Map<String, List<String>> felder() {
    return fehlende;
  }
}
