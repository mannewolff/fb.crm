package org.mwolff.fbcrm.wiedervorlage.application;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Eine faellige Wiedervorlage fuer die Karte „Wiedervorlagen" der Startseite: mit dem aktuellen
 * Namen der Person, die sie zuletzt gespeichert hat, und der Benennung ihres Traegers (Plan #568,
 * E15; fachliche Quelle #502, Kriterien 7 und 16).
 *
 * <p>Die Namen stehen nicht in der Zeile der Wiedervorlage: Der Anwendungsfall holt sie beim Lesen
 * in je einem Zug fuer Angebote, Firmen und Konten.
 *
 * @param wiedervorlage die Wiedervorlage
 * @param gespeichertVon der aktuelle Anzeigename des Kontos aus {@code geaendertVon}
 * @param traeger wie der Traeger heisst, an dem sie steht
 */
public record FaelligeWiedervorlage(
    Wiedervorlage wiedervorlage, String gespeichertVon, Benennung traeger) {

  /**
   * Wie der Traeger einer faelligen Wiedervorlage heisst. Versiegelt wie {@link
   * org.mwolff.fbcrm.wiedervorlage.domain.Traeger}: Die Art ergibt sich aus dem Typ.
   */
  public sealed interface Benennung {

    /**
     * Die Kennung des Angebots oder der Firma.
     *
     * @return die technische Id des Traegers
     */
    long id();

    /**
     * Ein Angebot mit Titel und Firma (Kriterium 7).
     *
     * @param id Kennung des Angebots
     * @param titel der Titel, oder {@code null} bei einem Angebot von vor #316 — die Oberflaeche
     *     benennt es dann nach seinem Datum
     * @param angebotDatum das Datum des Angebots
     * @param firmaName der Name seiner Firma, oder {@code null} bei einem internen Projekt
     * @param intern ob das Angebot ein internes Projekt ist
     */
    record Angebot(
        long id,
        @Nullable String titel,
        LocalDate angebotDatum,
        @Nullable String firmaName,
        boolean intern)
        implements Benennung {}

    /**
     * Eine Firma mit ihrem Namen (Kriterium 7).
     *
     * @param id Kennung der Firma
     * @param firmaName der Name der Firma
     */
    record Firma(long id, String firmaName) implements Benennung {}
  }
}
