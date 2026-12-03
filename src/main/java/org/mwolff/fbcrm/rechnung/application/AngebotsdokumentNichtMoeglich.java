package org.mwolff.fbcrm.rechnung.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Fuer dieses Angebot entsteht kein Angebotsdokument: Es ist storniert oder ein internes Projekt
 * (#504, Kriterium 13; Plan #578, E14).
 *
 * <p>Eine eigene Ausnahme und nicht {@code AngebotStorniert}: Deren Meldung raet, zuerst das Storno
 * zurueckzunehmen, und passt nicht zum internen Projekt. Hier traegt jeder Fall seinen eigenen
 * Satz, und der Satz ist das {@code detail} der Antwort.
 *
 * <p>409 und nicht 422: Der Zustand des Angebots laesst den Schritt nicht zu, nicht sein Inhalt.
 */
@ResponseStatus(code = HttpStatus.CONFLICT)
public final class AngebotsdokumentNichtMoeglich extends RuntimeException {

  /** Der Satz fuer ein storniertes Angebot. */
  public static final String STORNIERT =
      "Für ein storniertes Angebot entsteht kein Angebotsdokument.";

  /** Der Satz fuer ein internes Projekt. */
  public static final String INTERN = "Für ein internes Projekt entsteht kein Angebotsdokument.";

  /**
   * Die Abweisung mit ihrem Satz.
   *
   * @param satz einer der Saetze {@link #STORNIERT} oder {@link #INTERN}
   */
  AngebotsdokumentNichtMoeglich(final String satz) {
    super(satz);
  }
}
