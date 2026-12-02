package org.mwolff.fbcrm.wiedervorlage.web;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.wiedervorlage.application.FaelligeWiedervorlage;
import org.mwolff.fbcrm.wiedervorlage.application.FaelligeWiedervorlage.Benennung;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Eine Zeile der Karte „Wiedervorlagen" auf der Startseite (Plan #568, E7, E15; fachliche Quelle
 * #502, Kriterien 7 und 9).
 *
 * <p>Dieselben Angaben wie {@link WiedervorlageResponse}, dazu der Traeger: Mit Art und Kennung
 * fuehrt die Zeile zur Seite des Angebots oder der Firma und erledigt dort, mit der Version als
 * {@code If-Match}, ohne die Seite zu oeffnen.
 *
 * @param datum der Tag, an dem sie faellig wurde
 * @param notiz die Notiz, oder {@code null} ohne Notiz
 * @param gespeichertVon der aktuelle Anzeigename der Person, die zuletzt gespeichert hat
 * @param version der Stand der Wiedervorlage
 * @param traeger woran sie steht und wie er heisst
 */
public record FaelligeWiedervorlageResponse(
    LocalDate datum,
    @Nullable String notiz,
    String gespeichertVon,
    long version,
    Traegerangabe traeger) {

  /** Wie die Zeile ihren Traeger nennt; {@code art} unterscheidet Angebot und Firma. */
  public sealed interface Traegerangabe {

    /**
     * Die Art des Traegers, wie die Oberflaeche sie liest.
     *
     * @return {@code angebot} oder {@code firma}
     */
    String art();
  }

  /**
   * Ein Angebot mit Titel, Datum und Firma (Kriterium 7).
   *
   * @param art immer {@code angebot}
   * @param id Kennung des Angebots
   * @param titel der Titel, oder {@code null} bei einem Angebot ohne Titel
   * @param angebotDatum das Datum des Angebots
   * @param firmaName der Name der Firma, oder {@code null} bei einem internen Projekt
   * @param intern ob das Angebot ein internes Projekt ist
   */
  public record AngebotAngabe(
      String art,
      long id,
      @Nullable String titel,
      LocalDate angebotDatum,
      @Nullable String firmaName,
      boolean intern)
      implements Traegerangabe {}

  /**
   * Eine Firma mit ihrem Namen (Kriterium 7).
   *
   * @param art immer {@code firma}
   * @param id Kennung der Firma
   * @param firmaName der Name der Firma
   */
  public record FirmaAngabe(String art, long id, String firmaName) implements Traegerangabe {}

  /** Die Sicht der Oberflaeche auf eine faellige Wiedervorlage. */
  static FaelligeWiedervorlageResponse of(final FaelligeWiedervorlage faellige) {
    final Wiedervorlage wiedervorlage = faellige.wiedervorlage();
    return new FaelligeWiedervorlageResponse(
        wiedervorlage.datum(),
        wiedervorlage.notiz(),
        faellige.gespeichertVon(),
        wiedervorlage.version(),
        angabe(faellige.traeger()));
  }

  private static Traegerangabe angabe(final Benennung benennung) {
    return switch (benennung) {
      case Benennung.Angebot angebot ->
          new AngebotAngabe(
              "angebot",
              angebot.id(),
              angebot.titel(),
              angebot.angebotDatum(),
              angebot.firmaName(),
              angebot.intern());
      case Benennung.Firma firma -> new FirmaAngabe("firma", firma.id(), firma.firmaName());
    };
  }
}
