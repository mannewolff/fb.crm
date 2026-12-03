package org.mwolff.fbcrm.rechnung.web;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;

/**
 * Die Eingaben des Bereichs „Angebot" unter Administration (fachliche Quelle #504, Kriterium 16;
 * Plan #578, E14).
 *
 * <p>Beide Werte sind Pflicht. Das Muster prueft dieselbe Regel wie das der Rechnungsnummer ({@link
 * NummernmusterConstraint}), die naechste Nummer beginnt bei 1.
 *
 * @param nummerMuster Schreibweise der Angebotsnummer
 * @param naechsteNummer die naechste laufende Nummer, ab 1
 */
public record AngebotseinstellungenRequest(
    @NummernmusterConstraint String nummerMuster, @NotNull @Min(1) Integer naechsteNummer) {

  /** Die Einstellungen in der Sprache der Fachschicht — ohne die Nummer, die dem Kreis gehoert. */
  Angebotseinstellungen einstellungen() {
    return new Angebotseinstellungen(new Nummernmuster(nummerMuster));
  }
}
