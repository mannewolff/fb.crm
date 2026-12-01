package org.mwolff.fbcrm.firma.application;

import java.util.List;
import java.util.Map;
import org.mwolff.fbcrm.common.Feldfehler;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der genannte Ansprechpartner steht fuer den Eintrag im Verlauf nicht zur Wahl (Plan #527, E9;
 * fachliche Quelle #500, Kriterien 4 und 13).
 *
 * <p>Derselbe Satz fuer eine unbekannte Kennung, einen Ansprechpartner einer anderen Firma und
 * einen stillgelegten: Keiner der drei Faelle verraet etwas ueber fremde Firmen.
 *
 * <p>422 und nicht 404: Die Kennung kommt im Rumpf und nicht im Pfad, und die Eingabe ist
 * wohlgeformt, aber fachlich nicht verarbeitbar. Ein {@link Feldfehler}, weil die Lage genau ein
 * Feld der Maske betrifft — {@code common.web.GlobalExceptionHandler} setzt die Feldliste zu Status
 * und Text aus {@code @ResponseStatus}, wie bei der Wahl am Angebot.
 */
@ResponseStatus(
    code = HttpStatus.UNPROCESSABLE_ENTITY,
    reason = VerlaufAnsprechpartnerNichtWaehlbar.MELDUNG)
public final class VerlaufAnsprechpartnerNichtWaehlbar extends Feldfehler {

  /** Was der Anwender am Feld liest — derselbe Satz, den die Antwort als {@code detail} traegt. */
  public static final String MELDUNG =
      "Dieser Ansprechpartner steht für den Eintrag nicht zur Wahl.";

  /** Das Feld, unter dem die Maske die Wahl des Ansprechpartners fuehrt. */
  public static final String FELD = "ansprechpartnerId";

  @Override
  public Map<String, List<String>> felder() {
    return Map.of(FELD, List.of(MELDUNG));
  }
}
