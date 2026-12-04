package org.mwolff.fbcrm.rechnung.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Das Angebot liegt ausserhalb dessen, wofuer fb.crm ein Angebotsdokument erzeugt (#504, Kriterium
 * 21; Plan #578, E11).
 *
 * <p>Ein Angebotsdokument entsteht nur ausserhalb des Kleinunternehmer-Betriebs (#556, Kriterium
 * 16), fuer einen Kunden in Deutschland und mit einem Steuersatz ueber 0 % in den
 * Rechnungseinstellungen. Anders als bei der Rechnung gibt es keinen Grund, ohne Mehrwertsteuer zu
 * erzeugen: Das Nicht-Ziel „kein Angebotsdokument fuer Kunden ausserhalb Deutschlands" schliesst
 * ihn aus. Der Anwendungsfall des Erzeugens prueft das vor den Pflichtangaben ({@link
 * Angebotspflichtangaben}).
 *
 * <p>Die Gruende sind Konstanten wie bei {@link RechnungAusserhalbDesUmfangs}, damit ein weiterer
 * Grund (#556) nur eine Konstante ergaenzt. Jeder Grund ist ein ganzer Satz und zugleich das {@code
 * detail} der Antwort.
 *
 * <p>422 wie {@link RechnungAusserhalbDesUmfangs}: Das Angebot ist im richtigen Zustand, nur sein
 * Inhalt traegt den Schritt nicht.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY)
public final class AngebotAusserhalbDesUmfangs extends RuntimeException {

  /**
   * Der Grund, wenn der Kleinunternehmer-Betrieb eingeschaltet ist (#556, Kriterium 16; Plan #608,
   * E12). Er geht Land und Steuersatz vor.
   */
  public static final String KLEINUNTERNEHMER =
      "Im Kleinunternehmer-Betrieb entsteht kein Angebotsdokument.";

  /** Der Grund, wenn die Firma des Angebots nicht in Deutschland sitzt. */
  public static final String AUSLAND =
      "Ein Angebotsdokument entsteht nur für Kunden in Deutschland.";

  /** Der Grund, wenn der Steuersatz der Rechnungseinstellungen 0 % betraegt. */
  public static final String OHNE_STEUER =
      "Ein Angebotsdokument entsteht nur mit einem Steuersatz über 0 % in den"
          + " Rechnungseinstellungen.";

  /**
   * Die Abweisung mit ihrem Grund.
   *
   * @param grund einer der Saetze {@link #KLEINUNTERNEHMER}, {@link #AUSLAND} oder {@link
   *     #OHNE_STEUER}
   */
  AngebotAusserhalbDesUmfangs(final String grund) {
    super(grund);
  }
}
