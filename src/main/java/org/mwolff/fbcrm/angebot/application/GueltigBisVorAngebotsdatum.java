package org.mwolff.fbcrm.angebot.application;

import java.util.List;
import java.util.Map;
import org.mwolff.fbcrm.common.Feldfehler;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * „Gueltig bis" liegt vor dem Angebotsdatum (Plan #578, E16; #504, Kriterium 9).
 *
 * <p>Die Regel gilt bei Aenderung jedes der beiden Daten: Wer nur das Angebotsdatum hinter ein
 * eingetragenes „Gueltig bis" schiebt, bekommt dieselbe Meldung. Derselbe Tag ist erlaubt.
 *
 * <p>422 und ein {@link Feldfehler} aus demselben Grund wie bei {@link
 * AnsprechpartnerNichtWaehlbar} (Issue #138): Die Lage betrifft genau ein Feld der Maske, und die
 * Maske liest Feldmeldungen aus {@code fieldErrors}. Abgewiesen wird <b>vor</b> dem Fachobjekt: Ein
 * abgewiesenes Aendern hinterlaesst nichts, und der Anwender liest einen Satz statt der {@link
 * IllegalArgumentException}, die der Konstruktor von {@code Angebot} als letzte Wache wirft.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY, reason = GueltigBisVorAngebotsdatum.MELDUNG)
public final class GueltigBisVorAngebotsdatum extends Feldfehler {

  /** Was der Anwender am Feld liest — derselbe Satz, den die Antwort als {@code detail} traegt. */
  public static final String MELDUNG = "„Gültig bis“ darf nicht vor dem Angebotsdatum liegen.";

  /** Das Feld, unter dem die Maske „Gueltig bis" fuehrt. */
  public static final String FELD = "gueltigBis";

  @Override
  public Map<String, List<String>> felder() {
    return Map.of(FELD, List.of(MELDUNG));
  }
}
