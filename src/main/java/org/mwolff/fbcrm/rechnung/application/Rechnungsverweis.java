package org.mwolff.fbcrm.rechnung.application;

import java.time.LocalDate;
import java.util.Objects;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;

/**
 * Der Verweis von einer Rechnung auf die andere Seite ihres Stornos: Kennung, Nummer und Datum
 * (Plan #514, E11; #509, Kriterien 9 und 10).
 *
 * <p>Die Kennung ist der Griff, mit dem die Oberflaeche zur anderen Rechnung fuehrt; Nummer und
 * Datum sind das, was sie davon nennt. Beide Seiten eines Stornos sind gestellt und tragen darum
 * eine Nummer.
 *
 * @param id Kennung der anderen Rechnung
 * @param nummer ihre Nummer
 * @param datum ihr Rechnungsdatum
 */
public record Rechnungsverweis(long id, String nummer, LocalDate datum) {

  /**
   * Der Verweis auf eine gespeicherte, gestellte Rechnung.
   *
   * @param rechnung die Rechnung, auf die verwiesen wird
   * @throws NullPointerException wenn die Rechnung keine Nummer traegt — ein Entwurf hat an einem
   *     Storno keinen Platz
   */
  static Rechnungsverweis auf(final Rechnung rechnung) {
    return new Rechnungsverweis(
        rechnung.requireId(), Objects.requireNonNull(rechnung.nummer()), rechnung.rechnungDatum());
  }
}
