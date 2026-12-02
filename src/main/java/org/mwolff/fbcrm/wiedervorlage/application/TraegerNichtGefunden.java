package org.mwolff.fbcrm.wiedervorlage.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Das Angebot oder die Firma, an dem die Wiedervorlage stehen soll, gibt es nicht (Plan #568, E5,
 * E14).
 *
 * <p>Geprueft wird nur, dass es den Traeger gibt, nie sein Zustand: Ein storniertes Angebot, eine
 * stillgelegte Firma und ein internes Projekt tragen die Wiedervorlage weiter (Kriterien 1 und 12
 * der Quelle). 404, weil die Kennung im Pfad schlicht keine Ressource trifft.
 */
@ResponseStatus(code = HttpStatus.NOT_FOUND, reason = TraegerNichtGefunden.MELDUNG)
public final class TraegerNichtGefunden extends RuntimeException {

  /** Was die Antwort als {@code detail} traegt. */
  public static final String MELDUNG = "Dieses Angebot oder diese Firma gibt es nicht.";
}
