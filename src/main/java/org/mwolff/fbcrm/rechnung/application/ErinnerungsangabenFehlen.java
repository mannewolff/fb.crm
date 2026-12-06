package org.mwolff.fbcrm.rechnung.application;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.mwolff.fbcrm.common.Feldfehler;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Fuer die Zahlungserinnerung fehlen Pflichtangaben — alle fehlenden auf einmal (#511, Kriterium
 * 16; Plan #597, E8).
 *
 * <p>Eine eigene Ausnahme neben {@link PflichtangabenFehlen}, weil jene fest den Grund des Stellens
 * traegt. Die Felder gehen wie dort als {@link Feldfehler} hinaus, damit die Seite jede fehlende
 * Angabe in einer Liste nennen kann. 422 aus demselben Grund wie dort: Es fehlt etwas, das der
 * Anwender beisteuern muss.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY, reason = ErinnerungsangabenFehlen.MELDUNG)
public final class ErinnerungsangabenFehlen extends Feldfehler {

  /** Was der Anwender liest — derselbe Satz, den die Antwort als {@code detail} traegt. */
  public static final String MELDUNG = "Fuer die Zahlungserinnerung fehlen Pflichtangaben.";

  private final Map<String, List<String>> fehlende;

  /**
   * Die Ausnahme zu den fehlenden Feldern, als Kopie in der uebergebenen Reihenfolge.
   *
   * @param felder je fehlendem Feld seine Meldung, in der Reihenfolge der Pruefung
   */
  ErinnerungsangabenFehlen(final Map<String, List<String>> felder) {
    super();
    this.fehlende = Collections.unmodifiableMap(new LinkedHashMap<>(felder));
  }

  @Override
  public Map<String, List<String>> felder() {
    return fehlende;
  }
}
