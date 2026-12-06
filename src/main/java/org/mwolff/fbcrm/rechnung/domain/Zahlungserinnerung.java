package org.mwolff.fbcrm.rechnung.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.common.Identifiable;

/**
 * Eine abgelegte Zahlungserinnerung an einer Rechnung (Plan #597, E1, E2, E13; fachliche Quelle
 * #511).
 *
 * <p>Gespeichert ist nur, was sich nicht rechnen laesst: wann und von wem sie erzeugt wurde, wo ihr
 * PDF liegt und unter welchem Schluessel die Oberflaeche sie angefragt hat. Das Datum der
 * Erinnerung ist der Kalendertag von {@code erstelltAm} nach deutscher Zeit (#511, Kriterium 3);
 * auch die Zahlungsfrist entsteht daraus und wird nicht gespeichert (E1).
 *
 * <p>Unveraenderlich (E13): Es gibt keinen Schritt, der eine Erinnerung aendert, und der Bestand
 * kennt nur Anlegen und Lesen.
 *
 * @param id technische Id — {@code null}, solange die Erinnerung nicht abgelegt ist
 * @param rechnungId Kennung der Rechnung, an der die Erinnerung haengt
 * @param erstelltAm Zeitpunkt des Erzeugens
 * @param erstelltVon Kennung des Kontos, das sie erzeugt hat
 * @param pdfSchluessel Schluessel des abgelegten PDFs im Objektspeicher
 * @param anfrageId der Schluessel der Anfrage, mit der die Oberflaeche sie erzeugt hat (E2)
 */
public record Zahlungserinnerung(
    @Nullable Long id,
    long rechnungId,
    Instant erstelltAm,
    long erstelltVon,
    String pdfSchluessel,
    UUID anfrageId)
    implements Identifiable {

  /**
   * Das Datum der Erinnerung: der Kalendertag von {@link #erstelltAm()} in {@link
   * Geschaeftszone#ZONE}.
   *
   * @return der Tag nach deutscher Zeit, an dem die Erinnerung erzeugt wurde
   */
  public LocalDate datum() {
    return LocalDate.ofInstant(erstelltAm, Geschaeftszone.ZONE);
  }
}
