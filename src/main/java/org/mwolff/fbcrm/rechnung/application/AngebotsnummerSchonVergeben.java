package org.mwolff.fbcrm.rechnung.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die gezogene Angebotsnummer traegt schon ein anderes Angebot (#504, Kriterium 5; Plan #578, E14).
 *
 * <p>Das Gegenstueck zu {@link RechnungsnummerSchonVergeben} fuer den Kreis der Angebote, mit
 * denselben zwei Wegen: die Vorabpruefung des Erzeugens, wenn der Zaehler von Hand zurueckgesetzt
 * wurde, und das Schreiben selbst, wenn der eindeutige Index der Angebotsnummer dagegenhaelt. Die
 * Meldung nennt die Nummer, weil der Anwender sie nicht eingegeben hat.
 *
 * <p>409 wie bei der Rechnung: Der Stand des Nummernkreises passt nicht zum Bestand.
 */
@ResponseStatus(code = HttpStatus.CONFLICT)
public final class AngebotsnummerSchonVergeben extends RuntimeException {

  /** Der Satz vor der Nummer; zusammen sind sie das {@code detail} der Antwort. */
  public static final String MELDUNG = "Diese Angebotsnummer ist schon vergeben: ";

  /**
   * Dieselbe Lage, von der Vorabpruefung des Erzeugens entdeckt.
   *
   * @param nummer die gezogene Angebotsnummer
   */
  AngebotsnummerSchonVergeben(final String nummer) {
    super(MELDUNG + nummer);
  }

  /**
   * Dieselbe Lage, von der Datenbank gemeldet.
   *
   * @param nummer die gezogene Angebotsnummer
   * @param ursache die Verletzung der Eindeutigkeit, die sie aufgedeckt hat
   */
  AngebotsnummerSchonVergeben(final String nummer, final Throwable ursache) {
    super(MELDUNG + nummer, ursache);
  }
}
