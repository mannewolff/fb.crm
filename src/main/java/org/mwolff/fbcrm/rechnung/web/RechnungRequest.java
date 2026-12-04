package org.mwolff.fbcrm.rechnung.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.application.RechnungDaten;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Die Eingaben der Entwurfsmaske — die Rechnung als Ganzes (#160, Kriterien 4, 10).
 *
 * <p>Ein {@code PUT} mit Datum, Leistungszeitraum und der vollstaendigen Angabenliste, dieselbe
 * Form wie am Angebot: Hinzufuegen, Aendern und Loeschen einzelner Positionen fallen daraus heraus.
 * Was nicht in der Liste steht, steht danach nicht auf der Rechnung.
 *
 * <p><b>Kein Feld fuer Angebot, Zustand, Nummer und Steuersatz.</b> Das Angebot bleibt das, zu dem
 * der Entwurf angelegt wurde; die uebrigen drei entstehen erst mit dem Stellen (Kriterium 14).
 *
 * <p><b>Die Wahl der Mehrwertsteuer ist eine Angabe des Entwurfs</b> wie Datum und Zeitraum (Plan
 * #544, E13): {@code steuerbefreiung} traegt einen der festen Gruende, {@code null} oder ein
 * fehlendes Feld heisst „Mit Mehrwertsteuer". Was kein Grund der festen Liste ist, weist schon das
 * Lesen des Rumpfs mit 400 ab. Die Betriebsart Kleinunternehmer steht zwar in der Liste, ist aber
 * nicht waehlbar; sie weist {@link SteuerbefreiungWaehlbarConstraint} mit 400 am Feld ab (Plan
 * #608, E6). Wer waehlen darf, sagt die Zugangsregel des {@code PUT} (E14).
 *
 * <p>Der Leistungszeitraum ist Pflicht und hoechstens 100 Zeichen lang — dieselbe Grenze wie {@code
 * varchar(100)} in {@code V18__rechnung.sql}. Das Anlegen belegt ihn mit dem laufenden Monat vor;
 * ihn zu leeren waere ein Rueckschritt hinter diese Vorbelegung.
 *
 * @param rechnungDatum Datum der Rechnung
 * @param leistungszeitraum Zeitraum der Leistung als Text; nicht leer
 * @param positionen die vollstaendige Angabenliste, je Angebotsposition hoechstens eine
 * @param steuerbefreiung der Grund, ohne Mehrwertsteuer zu stellen, oder {@code null} fuer „Mit
 *     Mehrwertsteuer"
 */
public record RechnungRequest(
    @NotNull LocalDate rechnungDatum,
    @NotBlank(message = ZEITRAUM_FEHLT) @Size(max = 100) String leistungszeitraum,
    @NotNull @Valid List<RechnungPositionRequest> positionen,
    @SteuerbefreiungWaehlbarConstraint @Nullable Steuerbefreiung steuerbefreiung) {

  /** Die Meldung am Feld, wenn der Leistungszeitraum fehlt oder nur aus Leerzeichen besteht. */
  static final String ZEITRAUM_FEHLT = "Die Rechnung braucht einen Leistungszeitraum.";

  /**
   * Dieselben Angaben in der Sprache der Anwendungsschicht.
   *
   * @param version der vorgelegte Stand aus {@code If-Match} (Plan #415, E2)
   * @param konto Kennung des handelnden Kontos (E14)
   */
  RechnungDaten daten(final long version, final long konto) {
    return new RechnungDaten(
        rechnungDatum,
        leistungszeitraum,
        steuerbefreiung,
        positionen.stream().map(RechnungPositionRequest::angabe).toList(),
        version,
        konto);
  }
}
