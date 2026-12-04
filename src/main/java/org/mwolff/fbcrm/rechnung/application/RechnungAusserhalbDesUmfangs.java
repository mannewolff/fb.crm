package org.mwolff.fbcrm.rechnung.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die Rechnung „Mit Mehrwertsteuer" liegt ausserhalb dessen, was fb.crm als E-Rechnung stellt
 * (#460, Kriterium 13; Plan #461, E18; #542, Kriterium 6).
 *
 * <p>Mit Mehrwertsteuer abgedeckt ist nur das Inland mit einem Steuersatz ueber 0 %. Fuer einen
 * Kunden im Ausland oder eine steuerfreie Leistung waehlt man am Entwurf einen Grund (Plan #544,
 * E8); mit Grund gilt diese Abweisung nicht. Im Kleinunternehmer-Betrieb zaehlt allein das Land
 * (Plan #608, E7). Ein gewoehnliches Dokument als Ersatz entsteht nicht: Die Rechnung bleibt ein
 * Entwurf, und die Meldung nennt den Grund.
 *
 * <p>422 wie {@link RechnungOhnePosition}: Die Rechnung ist im richtigen Zustand, nur ihr Inhalt
 * traegt den Schritt nicht. Die Meldung ist das {@code detail} der Antwort.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY)
public final class RechnungAusserhalbDesUmfangs extends RuntimeException {

  /** Der Satz vor dem Grund; zusammen sind sie das {@code detail} der Antwort. */
  public static final String MELDUNG = "Diese Rechnung kann fb.crm nicht als E-Rechnung stellen: ";

  /**
   * Der Grund, wenn der Kunde nicht in Deutschland sitzt; er verweist auf die Auswahl
   * „Mehrwertsteuer" am Entwurf (#542, Kriterium 6).
   */
  public static final String AUSLAND =
      "Der Kunde sitzt nicht in Deutschland. Für einen Kunden außerhalb Deutschlands unter"
          + " „Mehrwertsteuer“ einen Grund wählen.";

  /**
   * Der Grund, wenn der Kunde im Kleinunternehmer-Betrieb nicht in Deutschland sitzt (Plan #608,
   * E7; #556, Kriterium 7). Er verweist auf keine Auswahl: In dieser Betriebsart gibt es keine.
   */
  public static final String AUSLAND_KLEINUNTERNEHMER =
      "Der Kunde sitzt nicht in Deutschland. Im Kleinunternehmer-Betrieb stellt fb.crm Rechnungen"
          + " nur an Kunden in Deutschland.";

  /** Der Grund, wenn der Steuersatz 0 % betraegt. */
  public static final String OHNE_STEUER = "Der Steuersatz beträgt 0 %.";

  /**
   * Die Abweisung mit ihrem Grund.
   *
   * @param grund einer der Saetze {@link #AUSLAND}, {@link #AUSLAND_KLEINUNTERNEHMER} oder {@link
   *     #OHNE_STEUER}
   */
  RechnungAusserhalbDesUmfangs(final String grund) {
    super(MELDUNG + grund);
  }
}
