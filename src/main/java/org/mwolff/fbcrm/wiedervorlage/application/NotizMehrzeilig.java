package org.mwolff.fbcrm.wiedervorlage.application;

import java.util.List;
import java.util.Map;
import org.mwolff.fbcrm.common.Feldfehler;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die Notiz der Wiedervorlage enthaelt einen Zeilenumbruch (Plan #568, E11; fachliche Quelle #502,
 * Kriterium 3).
 *
 * <p>Geworfen wird sie in der Domaene — in {@code Wiedervorlage} selbst —, damit kein Weg an der
 * Regel vorbeifuehrt. Sie liegt trotzdem hier, weil {@code @ResponseStatus} eine Spring-Annotation
 * ist, die das Domaenenmodell nicht tragen darf (CLAUDE-java.md §6.1, {@code ArchitectureTest}).
 *
 * <p>400 wie die zu lange Notiz, die schon die Bean Validation am Request abweist: Beides ist eine
 * Eingabe in falscher Form. Ein {@link Feldfehler}, weil die Lage genau das Feld {@code notiz}
 * betrifft.
 */
@ResponseStatus(code = HttpStatus.BAD_REQUEST, reason = NotizMehrzeilig.MELDUNG)
public final class NotizMehrzeilig extends Feldfehler {

  /** Was der Anwender am Feld liest — derselbe Satz, den die Antwort als {@code detail} traegt. */
  public static final String MELDUNG = "Die Notiz ist einzeilig.";

  /** Das Feld, unter dem die Maske die Notiz fuehrt. */
  public static final String FELD = "notiz";

  @Override
  public Map<String, List<String>> felder() {
    return Map.of(FELD, List.of(MELDUNG));
  }
}
