package org.mwolff.fbcrm.rechnung.web;

import org.mwolff.fbcrm.rechnung.application.AngebotseinstellungenMitNummer;

/**
 * Die Einstellungen zur Angebotsnummer (fachliche Quelle #504, Kriterium 16; Plan #578, E14).
 *
 * <p>Wie {@link RechnungseinstellungenResponse}: das Muster als Text, die naechste Nummer daneben,
 * obwohl sie aus dem Nummernkreis kommt, und die Version fuer {@code If-Match}. Eine fertige
 * Vorschau der naechsten Angebotsnummer traegt die Antwort nicht — die Rechnung hat keine, die
 * Maske rechnet sie aus Muster und Nummer selbst ({@code frontend/src/lib/nummernmuster.ts}).
 *
 * @param nummerMuster Schreibweise der Angebotsnummer
 * @param naechsteNummer die naechste laufende Nummer
 * @param version der Stand der Einstellungen, den die Maske beim Speichern vorlegt
 */
public record AngebotseinstellungenResponse(String nummerMuster, int naechsteNummer, long version) {

  /** Die Sicht der Oberflaeche auf die Einstellungen. */
  static AngebotseinstellungenResponse of(final AngebotseinstellungenMitNummer stand) {
    return new AngebotseinstellungenResponse(
        stand.einstellungen().nummerMuster().text(), stand.naechsteNummer(), stand.version());
  }
}
