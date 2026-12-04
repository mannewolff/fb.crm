package org.mwolff.fbcrm.rechnung.web;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.application.Rechnungsansicht;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Eine Rechnung mit den Zeilen ihrer Maske (#160, Kriterien 3 bis 10).
 *
 * <p>{@code netto}, {@code steuer} und {@code brutto} kommen gerechnet und stehen in keiner Spalte
 * (E5): Netto ist die Summe der gerundeten Positionsbetraege, die Steuer entsteht aus dieser Summe
 * und nicht je Position. Der {@code steuersatz} ist der, der fuer diese Rechnung gilt — beim
 * Entwurf der der aktuellen Einstellungen, bei der gestellten Rechnung ihr eigener (Kriterium 14).
 *
 * <p>Die {@code nummer} fehlt beim Entwurf; sie entsteht erst mit dem Stellen. Ebenso das {@code
 * zahlungszielTage} und die beiden Kopien {@code empfaenger} und {@code absender} — sie werden mit
 * dem Stellen festgeschrieben (Kriterium 14).
 *
 * <p><b>Die Wahl der Mehrwertsteuer</b> (Plan #544, E3, E13): {@code steuerbefreiung} ist der Grund
 * oder {@code null} fuer „Mit Mehrwertsteuer". Der {@code steuerhinweis} ist an der gestellten
 * Rechnung der festgeschriebene, am Entwurf der Hinweis des gewaehlten Grundes, damit die Maske ihn
 * zeigen kann, ohne ihn selbst zu fuehren. Mit Grund rechnet schon der Entwurf mit Satz 0, brutto
 * ist dann gleich netto. {@code einstellungssatzInHundertsteln} ist der Satz der
 * Rechnungseinstellungen als ganze Zahl in Hundertstel-Prozent — 19,00 Prozent sind 1900 —: Stellt
 * die Maske ungespeichert auf „Mit Mehrwertsteuer" zurueck, rechnet sie damit statt mit 0. {@code
 * kleinunternehmer} ist der Schalter der Betriebsart (Plan #608, E5): Ist er an, rechnet der
 * Entwurf mit 0, gleich welche Wahl er traegt.
 *
 * <p><b>Faelligkeit und Zahlungsdatum</b> (Plan #587, E1, E3): {@code faelligAm}, {@code
 * ueberfaellig} und {@code tageUeberfaellig} rechnet der Server an seiner Uhr nach deutscher Zeit;
 * die Oberflaeche rechnet nichts. {@code tageUeberfaellig} ist {@code null}, solange die Rechnung
 * nicht ueberfaellig ist. Beide Daten gehen in der Form {@code JJJJ-MM-TT} hinaus.
 *
 * <p>Die Zustaende {@code STORNIERT} und {@code STORNORECHNUNG} gehen wie jeder andere als Text
 * hinaus; die Betraege der Stornorechnung tragen ein fuehrendes Minus (Plan #514, E11).
 *
 * <p><b>Der {@code firmaName} einer gestellten Rechnung kommt aus der Kopie</b> und nicht von der
 * Firma von heute; entschieden wird das in {@code RechnungLesenUseCase}, das hier die fertige
 * Ansicht liefert. Die {@code firmaId} bleibt die der Firma — sie ist der Griff, mit dem die
 * Oberflaeche zu ihr springt, und eine Kopie hat keinen.
 *
 * @param id Kennung der Rechnung
 * @param angebotId Kennung des Angebots, das abgerechnet wird
 * @param angebotTitel Titel dieses Angebots, oder {@code null} beim Angebot ohne Titel (Issue #327)
 * @param firmaId Kennung der Firma, an die die Rechnung geht
 * @param firmaName Name dieser Firma
 * @param rechnungDatum Datum der Rechnung
 * @param leistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
 * @param zustand Entwurf oder gestellt
 * @param nummer die Rechnungsnummer, oder {@code null} im Entwurf
 * @param steuersatz der geltende Steuersatz in Prozent
 * @param netto die Netto-Summe, gerechnet
 * @param steuer die Steuer auf die Netto-Summe, gerechnet
 * @param brutto die Brutto-Summe, gerechnet
 * @param zahlungszielTage das festgeschriebene Zahlungsziel in Tagen, oder {@code null} im Entwurf
 * @param empfaenger Kopie des Empfaengers, oder {@code null} im Entwurf
 * @param absender Kopie der eigenen Angaben, oder {@code null} im Entwurf
 * @param zeilen je Position des Angebots eine Zeile, in der Reihenfolge des Angebots
 * @param version der Stand der Rechnung, den die Oberflaeche beim naechsten schreibenden Schritt
 *     mit {@code If-Match} vorlegt (Plan #415, E2)
 * @param stornoGrund der freiwillige Grund des Stornos, an beiden Seiten aus der Ursprungsrechnung,
 *     sonst {@code null} (Plan #514, E10, E11)
 * @param stornorechnung an der stornierten Rechnung der Verweis auf ihre Stornorechnung, sonst
 *     {@code null}
 * @param ursprung an der Stornorechnung der Verweis auf die Rechnung, die sie aufhebt, sonst {@code
 *     null}
 * @param steuerbefreiung der Grund, ohne Mehrwertsteuer zu stellen, oder {@code null} fuer „Mit
 *     Mehrwertsteuer"
 * @param steuerhinweis der Hinweis des Grundes, oder {@code null} ohne Grund
 * @param einstellungssatzInHundertsteln der Satz der Rechnungseinstellungen in ganzen
 *     Hundertstel-Prozent
 * @param kleinunternehmer ob in den Rechnungseinstellungen jetzt die Betriebsart Kleinunternehmer
 *     eingeschaltet ist; immer gesetzt, von Belang nur am Entwurf — die gestellte Rechnung nennt
 *     ihren Stand in {@code steuerbefreiung} (Plan #608, E5)
 * @param faelligAm der Tag der Faelligkeit, oder {@code null} bei Entwurf und Stornorechnung (Plan
 *     #587, E1, E9)
 * @param ueberfaellig ob die Rechnung heute nach deutscher Zeit ueberfaellig ist (E3)
 * @param tageUeberfaellig seit wie vielen Tagen sie ueberfaellig ist, oder {@code null}, solange
 *     sie es nicht ist
 * @param bezahltAm der Tag, an dem das Geld kam, oder {@code null} (Plan #587, E7)
 */
public record RechnungResponse(
    long id,
    long angebotId,
    @Nullable String angebotTitel,
    long firmaId,
    String firmaName,
    LocalDate rechnungDatum,
    @Nullable String leistungszeitraum,
    Rechnungszustand zustand,
    @Nullable String nummer,
    BigDecimal steuersatz,
    BigDecimal netto,
    BigDecimal steuer,
    BigDecimal brutto,
    @Nullable Integer zahlungszielTage,
    @Nullable BelegempfaengerResponse empfaenger,
    @Nullable BelegabsenderResponse absender,
    List<RechnungZeileResponse> zeilen,
    long version,
    @Nullable String stornoGrund,
    @Nullable RechnungsverweisResponse stornorechnung,
    @Nullable RechnungsverweisResponse ursprung,
    @Nullable Steuerbefreiung steuerbefreiung,
    @Nullable String steuerhinweis,
    int einstellungssatzInHundertsteln,
    boolean kleinunternehmer,
    @Nullable LocalDate faelligAm,
    boolean ueberfaellig,
    @Nullable Long tageUeberfaellig,
    @Nullable LocalDate bezahltAm) {

  /** Prozent zu Hundertstel-Prozent: zwei Stellen nach rechts. */
  private static final int HUNDERTSTEL = 2;

  /** Die Sicht der Oberflaeche auf eine Rechnung. */
  static RechnungResponse of(final Rechnungsansicht ansicht) {
    final Rechnung rechnung = ansicht.rechnung();
    final BigDecimal satz = ansicht.steuersatz();
    return new RechnungResponse(
        rechnung.requireId(),
        rechnung.angebotId(),
        ansicht.angebotTitel(),
        ansicht.firmaId(),
        ansicht.firmaName(),
        rechnung.rechnungDatum(),
        rechnung.leistungszeitraum(),
        rechnung.zustand(),
        rechnung.nummer(),
        satz,
        rechnung.netto(),
        rechnung.steuer(satz),
        rechnung.brutto(satz),
        rechnung.zahlungszielTage(),
        BelegempfaengerResponse.of(rechnung.empfaenger()),
        BelegabsenderResponse.of(rechnung.absender()),
        ansicht.zeilen().stream().map(RechnungZeileResponse::of).toList(),
        rechnung.version(),
        ansicht.storno().grund(),
        RechnungsverweisResponse.of(ansicht.storno().stornorechnung()),
        RechnungsverweisResponse.of(ansicht.storno().ursprung()),
        rechnung.steuerbefreiung(),
        steuerhinweis(rechnung),
        ansicht
            .einstellungssatz()
            .setScale(HUNDERTSTEL, RoundingMode.UNNECESSARY)
            .movePointRight(HUNDERTSTEL)
            .intValueExact(),
        ansicht.kleinunternehmer(),
        ansicht.faelligAm(),
        ansicht.ueberfaellig(),
        ansicht.tageUeberfaellig(),
        rechnung.bezahltAm());
  }

  /*
   * Festgeschrieben schlaegt gewaehlt: Die gestellte Rechnung traegt den Hinweis, den das Stellen
   * festgeschrieben hat; der Entwurf zeigt den des gewaehlten Grundes.
   */
  private static @Nullable String steuerhinweis(final Rechnung rechnung) {
    final @Nullable String festgeschrieben = rechnung.steuerhinweis();
    if (festgeschrieben != null) {
      return festgeschrieben;
    }
    final @Nullable Steuerbefreiung grund = rechnung.steuerbefreiung();
    return grund == null ? null : grund.hinweis();
  }
}
