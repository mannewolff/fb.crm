package org.mwolff.fbcrm.rechnung.application;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import org.jspecify.annotations.Nullable;

/**
 * Was ein Angebotsdokument ueber die Angaben eines Belegs hinaus traegt (Plan #578, E8).
 *
 * <p>Steht er in {@link RechnungDruckdaten}, setzen beide Layouts ein Angebot statt einer Rechnung:
 * die Ueberschrift „Angebot &lt;Nummer&gt;", darunter „Gültig bis", die Anrede, den Titel fett und
 * die Beschreibung, ohne Einleitungssatz und ohne Satz zum Zahlungsziel. Die Nummer traegt er nicht
 * selbst — sie steht im Nummernfeld der Druckdaten, und eine zweite koennte von ihr abweichen.
 *
 * @param gueltigBis bis wann das Angebot gilt, oder {@code null}
 * @param titel der Titel des Angebots
 * @param beschreibung der Text des Angebots mit seinen Zeilenumbruechen, oder {@code null}
 */
public record Angebotskopf(
    @Nullable LocalDate gueltigBis, String titel, @Nullable String beschreibung) {

  /** Das Datum, wie es auf dem Beleg steht: „30.11.2026". */
  private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("dd.MM.yyyy");

  /**
   * Die Zeile unter der Ueberschrift: „Gültig bis: 30.11.2026".
   *
   * @return die Zeile, oder {@code null}, wenn kein Datum eingetragen ist
   */
  @Nullable String gueltigBisZeile() {
    if (gueltigBis == null) {
      return null;
    }
    return "Gültig bis: " + DATUM.format(gueltigBis);
  }

  /**
   * Die Beschreibung, wenn sie etwas zu setzen hat.
   *
   * @return die Beschreibung, oder {@code null}, wenn sie fehlt oder nur aus Leerraum besteht
   */
  @Nullable String gesetzteBeschreibung() {
    if (beschreibung == null || beschreibung.isBlank()) {
      return null;
    }
    return beschreibung;
  }
}
