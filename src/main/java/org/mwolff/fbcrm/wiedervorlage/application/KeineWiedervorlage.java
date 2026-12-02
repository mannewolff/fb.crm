package org.mwolff.fbcrm.wiedervorlage.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Am Traeger gab es nie eine Wiedervorlage, und doch soll eine geaendert oder erledigt werden (Plan
 * #568, E5).
 *
 * <p>404 und kein Konflikt: Es gibt nichts, das inzwischen geaendert oder erledigt wurde, und ein
 * Konflikt behauptete einen Stand, den es nie gab. Eine erledigte Wiedervorlage fuehrt nicht
 * hierher, sondern zu {@link WiedervorlageErledigt} — dort weiss die Zeile, wer wann erledigt hat.
 */
@ResponseStatus(code = HttpStatus.NOT_FOUND, reason = KeineWiedervorlage.MELDUNG)
public final class KeineWiedervorlage extends RuntimeException {

  /** Was die Antwort als {@code detail} traegt. */
  public static final String MELDUNG = "Hier ist keine Wiedervorlage gesetzt.";
}
