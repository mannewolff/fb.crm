package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;

/**
 * Die Rechnung mit den Zeilen ihrer Maske (Plan #169, E5).
 *
 * <p>Drei Sichten auf dasselbe: Die Rechnung traegt, was sie abrechnet — Datum, Leistungszeitraum
 * und ihre Positionen mit Text, Menge und dem festgehaltenen Einzelpreis. Die Zeilen tragen den
 * Stand am Angebot, den die Maske daneben zeigt: angeboten, abgerechnet, offen. Dazu die Firma, an
 * die die Rechnung geht, und der Steuersatz, mit dem sie rechnet.
 *
 * <p>Die Firma steht nicht an der Rechnung, sondern an ihrem Angebot; der {@code steuersatz} kommt
 * aus zwei Quellen ({@link GeltenderSteuersatz}). Beides gehoert in die Ansicht und nicht in die
 * Schnittstelle: Netto, Steuer und Brutto rechnet die Rechnung daraus, und die Maske soll sie ohne
 * zweiten Aufruf zeigen koennen.
 *
 * @param rechnung die Rechnung selbst
 * @param firmaId Kennung der Firma, an die die Rechnung geht
 * @param firmaName Name dieser Firma
 * @param angebotTitel Titel des abgerechneten Angebots, oder {@code null} beim Angebot ohne Titel —
 *     die Seite der Rechnung nennt ihr Angebot damit (Issue #327)
 * @param steuersatz der Satz in Prozent, mit dem diese Rechnung rechnet
 * @param einstellungssatz der Satz der Rechnungseinstellungen in Prozent — damit rechnet die Maske,
 *     wenn sie ungespeichert auf „Mit Mehrwertsteuer" zurueckstellt (Plan #544, E3, E13)
 * @param kleinunternehmer ob in den Rechnungseinstellungen jetzt die Betriebsart Kleinunternehmer
 *     eingeschaltet ist — nur fuer den Entwurf von Belang (Plan #608, E5)
 * @param zeilen je Position des Angebots eine Zeile, in der Reihenfolge des Angebots
 * @param storno Grund und Verweis des Stornos, {@link Stornoangaben#KEINE} ohne Storno (Plan #514,
 *     E10, E11)
 */
public record Rechnungsansicht(
    Rechnung rechnung,
    long firmaId,
    String firmaName,
    @Nullable String angebotTitel,
    BigDecimal steuersatz,
    BigDecimal einstellungssatz,
    boolean kleinunternehmer,
    List<Abrechnungszeile> zeilen,
    Stornoangaben storno) {

  /** Nimmt die Zeilen als Kopie: Der Aufrufer darf seine Liste danach weiterverwenden. */
  public Rechnungsansicht {
    zeilen = List.copyOf(zeilen);
  }
}
