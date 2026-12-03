package org.mwolff.fbcrm.rechnung.application;

import java.util.List;
import java.util.Map;
import org.mwolff.fbcrm.common.Feldfehler;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die eingereichte naechste Nummer ergaebe eine Angebotsnummer, die ein Angebot schon traegt (Plan
 * #578, E14).
 *
 * <p>Das Gegenstueck zu {@link NaechsteNummerSchonVergeben} fuer den Kreis der Angebote: 422 am
 * Feld {@code naechsteNummer}, und die Meldung nennt die Nummer, die mit Muster und Zahl
 * entstuende. Gefragt wird ohne Ruecksicht auf Gross- und Kleinschreibung, wie der eindeutige Index
 * der Angebotsnummer zaehlt.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY)
public final class NaechsteAngebotsnummerSchonVergeben extends Feldfehler {

  /** Der Satz vor der Nummer; zusammen sind sie das {@code detail} der Antwort. */
  public static final String MELDUNG =
      "Mit dieser Nummer entstünde eine schon vergebene Angebotsnummer: ";

  /** Das Feld, unter dem die Maske die naechste laufende Nummer fuehrt. */
  public static final String FELD = "naechsteNummer";

  private final String nummer;

  /**
   * @param nummer die Angebotsnummer, die aus Muster und eingereichter Zahl entstuende
   */
  NaechsteAngebotsnummerSchonVergeben(final String nummer) {
    super(MELDUNG + nummer);
    this.nummer = nummer;
  }

  @Override
  public Map<String, List<String>> felder() {
    return Map.of(FELD, List.of(MELDUNG + nummer));
  }
}
