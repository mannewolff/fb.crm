package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ObjIntConsumer;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.rechnung.application.RechnungDruckdaten.Druckposition;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Die Positionstabelle fuer sich: Spaltenkoepfe, Positionszeilen mit Spaltenumbruch, Seitenwechsel
 * und Summenblock, gesetzt in einem eingestellten {@link Satzspiegel}.
 *
 * <p>Die Masse sind die der Kupferwolke, solange ein Test nicht ausdruecklich einen anderen
 * Satzspiegel braucht. Die Tabelle beginnt in jedem Test bei {@value #OBEN}: Ihre Kopfzeile reicht
 * bis 449, und von dort zaehlen die Positionen nach unten.
 */
class PositionstabelleTest {

  /** Die obere Linie der Tabelle in jedem Test. */
  private static final int OBEN = 467;

  /** Der Satzspiegel der Kupferwolke. */
  private static final Satzspiegel KUPFERWOLKE =
      new Satzspiegel(71, 136, 371, 436, 503, 120, 100, 780);

  private static final Farbe SCHWARZ = new Farbe(0, 0, 0);

  /** Was der Rueckruf auf ein neues Blatt legt, damit ein Test es wiederfindet. */
  private static final Farbe MARKE = new Farbe(1, 2, 3);

  private final List<Druckelement> elemente = new ArrayList<>();

  private final List<Integer> neueBlaetter = new ArrayList<>();

  private static Satzspiegel mitTabellenuntergrenze(final int untergrenze) {
    return new Satzspiegel(71, 136, 371, 436, 503, untergrenze, 100, 780);
  }

  private static Druckposition position(final Einheit einheit, final String text) {
    return new Druckposition(
        BigDecimal.ONE, einheit, text, new BigDecimal("120.00"), new BigDecimal("120.00"));
  }

  private static List<Druckposition> positionen(final int anzahl) {
    return IntStream.rangeClosed(1, anzahl)
        .mapToObj(nummer -> position(Einheit.STUNDE, "Leistung " + nummer))
        .toList();
  }

  private static final Belegabsender ABSENDER =
      new Belegabsender(
          "Max Mustermann",
          null,
          new Anschrift(null, null, null, null),
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null,
          null);

  private static final Belegempfaenger EMPFAENGER =
      new Belegempfaenger(
          "Franz Mustermann GmbH", new Anschrift(null, null, null, null), null, null);

  private static RechnungDruckdaten daten(final List<Druckposition> positionen) {
    return new RechnungDruckdaten(
        ABSENDER,
        EMPFAENGER,
        "0003-2026",
        LocalDate.of(2026, 9, 28),
        null,
        positionen,
        new BigDecimal("1760.00"),
        new BigDecimal("19"),
        new BigDecimal("334.40"),
        new BigDecimal("2094.40"),
        10,
        null);
  }

  /**
   * Eine Rechnung ohne Mehrwertsteuer mit ihrem Hinweis und, wenn genannt, der eigenen USt-IdNr.
   * beim Hinweis (Plan #544, E15).
   */
  private static RechnungDruckdaten ohneMehrwertsteuer(
      final List<Druckposition> positionen,
      final String hinweis,
      final @Nullable String eigeneUmsatzsteuerId) {
    return new RechnungDruckdaten(
        ABSENDER,
        EMPFAENGER,
        "0003-2026",
        LocalDate.of(2026, 9, 28),
        null,
        positionen,
        new BigDecimal("1760.00"),
        new BigDecimal("0.00"),
        new BigDecimal("0.00"),
        new BigDecimal("1760.00"),
        10,
        null,
        hinweis,
        null,
        eigeneUmsatzsteuerId);
  }

  /** Die Tabelle, deren Rueckruf jedes neue Blatt notiert und eine Marke darauf legt. */
  private Positionstabelle mitRueckruf(final Satzspiegel spiegel) {
    return new Positionstabelle(
        spiegel,
        elemente,
        blatt -> {
          neueBlaetter.add(blatt);
          elemente.add(new Druckelement.Flaeche(blatt, 0, 0, 1, 1, MARKE));
        });
  }

  /** Die Tabelle, auf deren neuem Blatt zuerst nichts entsteht — wie spaeter auf dem Briefbogen. */
  private Positionstabelle ohneRueckruf(final Satzspiegel spiegel) {
    return new Positionstabelle(spiegel, elemente, blatt -> {});
  }

  private List<Druckelement.Text> texte() {
    return elemente.stream()
        .filter(Druckelement.Text.class::isInstance)
        .map(Druckelement.Text.class::cast)
        .toList();
  }

  private Druckelement.Text text(final String inhalt) {
    return texte().stream()
        .filter(gesetzt -> gesetzt.text().equals(inhalt))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Nicht gesetzt: " + inhalt));
  }

  private List<Druckelement> aufSeite(final int seite) {
    return elemente.stream().filter(element -> element.seite() == seite).toList();
  }

  @Test
  void setze_givenEinePosition_thenTheSpaltenkoepfeStehenAnIhrenKantenInDerKopfzeile() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    tabelle.setze(daten(positionen(1)), OBEN);

    // Then — vier Punkte hinter der Kante, fuenf ueber der Linie unter der Kopfzeile.
    assertThat(texte())
        .extracting(
            Druckelement.Text::text,
            Druckelement.Text::x,
            Druckelement.Text::y,
            Druckelement.Text::ausrichtung)
        .startsWith(
            tuple("Anzahl", 75, 454, Ausrichtung.LINKS),
            tuple("Position", 140, 454, Ausrichtung.LINKS),
            tuple("Einzelpreis", 375, 454, Ausrichtung.LINKS),
            tuple("Gesamtpreis", 440, 454, Ausrichtung.LINKS));
  }

  @Test
  void setze_givenEinePosition_thenAnzahlUndPreiseStehenRechtsbuendigVorIhrerKante() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    tabelle.setze(daten(List.of(position(Einheit.PERSONENTAG, "Workshop"))), OBEN);

    // Then — die Einheit steht vor dem Text, die Zahlen an der rechten Kante ihrer Spalte.
    assertThat(texte())
        .extracting(
            Druckelement.Text::text,
            Druckelement.Text::x,
            Druckelement.Text::y,
            Druckelement.Text::ausrichtung)
        .contains(
            tuple("1", 132, 438, Ausrichtung.RECHTS),
            tuple("120,00 €", 432, 438, Ausrichtung.RECHTS),
            tuple("Personentage Workshop", 140, 438, Ausrichtung.LINKS));
  }

  @Test
  void setze_givenASchmalereSpaltePosition_thenTheTextBrichtAnIhrerBreiteUm() {
    // Given — die Spalte „Position" ist hier 115 statt 235 Punkte breit und traegt 19 Zeichen; im
    // Satzspiegel der Kupferwolke stuende derselbe Text auf einer Zeile.
    final Satzspiegel schmal = new Satzspiegel(71, 136, 251, 316, 383, 120, 100, 780);
    final Positionstabelle tabelle = mitRueckruf(schmal);

    // When
    tabelle.setze(daten(List.of(position(Einheit.PAUSCHAL, "Begleitung der Einfuehrung"))), OBEN);

    // Then
    assertThat(texte())
        .filteredOn(gesetzt -> gesetzt.x() == 140 && gesetzt.y() != 454)
        .extracting(Druckelement.Text::text, Druckelement.Text::y)
        .containsExactly(tuple("Begleitung der", 438), tuple("Einfuehrung", 422));
  }

  @Test
  void setze_givenEinePosition_thenTheSummenblockFolgtIhrUndTheUntersteLinieKommtZurueck() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final int unten = tabelle.setze(daten(positionen(1)), OBEN);

    // Then — drei Zeilen zu je 16 unter der Position bei 433, darunter der Doppelstrich.
    assertThat(texte())
        .extracting(
            Druckelement.Text::text,
            Druckelement.Text::x,
            Druckelement.Text::y,
            Druckelement.Text::ausrichtung)
        .endsWith(
            tuple("Gesamtbetrag netto", 367, 422, Ausrichtung.RECHTS),
            tuple("1.760,00 €", 499, 422, Ausrichtung.RECHTS),
            tuple("+ 19% Mehrwertsteuer", 367, 406, Ausrichtung.RECHTS),
            tuple("334,40 €", 499, 406, Ausrichtung.RECHTS),
            tuple("Gesamtbetrag brutto", 367, 390, Ausrichtung.RECHTS),
            tuple("2.094,40 €", 499, 390, Ausrichtung.RECHTS));
    assertThat(unten).isEqualTo(383);
  }

  @Test
  void setze_givenEinePosition_thenTheRahmenSchliesstMitDenSenkrechtenAnDenSpaltenkanten() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    tabelle.setze(daten(positionen(1)), OBEN);

    // Then — der Doppelstrich unter dem Brutto, dann die fuenf Senkrechten bis zur obersten Linie.
    assertThat(elemente.subList(elemente.size() - 6, elemente.size()))
        .containsExactly(
            new Druckelement.Linie(1, 71, 383, 503, 383, 1, SCHWARZ),
            new Druckelement.Linie(1, 71, 385, 71, 467, 1, SCHWARZ),
            new Druckelement.Linie(1, 136, 385, 136, 467, 1, SCHWARZ),
            new Druckelement.Linie(1, 371, 385, 371, 467, 1, SCHWARZ),
            new Druckelement.Linie(1, 436, 385, 436, 467, 1, SCHWARZ),
            new Druckelement.Linie(1, 503, 385, 503, 467, 1, SCHWARZ));
  }

  @Test
  void setze_givenRestGenauGleichDerTabellenuntergrenze_thenThePositionBleibtAufDerSeite() {
    // Given — von 449 an braucht die einzige Position 16 und der Summenblock dahinter 50: Es
    // bleiben genau 383. Eine Untergrenze von 383 wird damit gerade noch gehalten.
    final Positionstabelle tabelle = mitRueckruf(mitTabellenuntergrenze(383));

    // When
    tabelle.setze(daten(positionen(1)), OBEN);

    // Then
    assertThat(tabelle.seite()).isEqualTo(1);
    assertThat(neueBlaetter).isEmpty();
  }

  @Test
  void setze_givenRestEinenPunktUnterDerTabellenuntergrenze_thenThePositionGehtAufsNeueBlatt() {
    // Given — dieselbe Position, die Untergrenze einen Punkt hoeher: Der Rest von 383 haelt sie
    // nicht mehr.
    final Positionstabelle tabelle = mitRueckruf(mitTabellenuntergrenze(384));

    // When
    tabelle.setze(daten(positionen(1)), OBEN);

    // Then
    assertThat(tabelle.seite()).isEqualTo(2);
    assertThat(text("Stunden Leistung 1").seite()).isEqualTo(2);
  }

  @Test
  void setze_givenASeitenwechselMitRueckruf_thenEntstehtSeinElementZuerstAufDemNeuenBlatt() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(mitTabellenuntergrenze(384));

    // When
    tabelle.setze(daten(positionen(1)), OBEN);

    // Then — der Rueckruf hoert die neue Seite; danach beginnt der Rahmen oben auf ihr.
    assertThat(neueBlaetter).containsExactly(2);
    assertThat(aufSeite(2))
        .startsWith(
            new Druckelement.Flaeche(2, 0, 0, 1, 1, MARKE),
            new Druckelement.Linie(2, 71, 780, 503, 780, 1, SCHWARZ));
  }

  @Test
  void setze_givenASeitenwechselOhneRueckruf_thenBeginntDasNeueBlattMitDerOberstenLinie() {
    // Given
    final Positionstabelle tabelle = ohneRueckruf(mitTabellenuntergrenze(384));

    // When
    tabelle.setze(daten(positionen(1)), OBEN);

    // Then — auf Seite eins bleiben nur Kopfzeile und geschlossener Rahmen zurueck.
    assertThat(aufSeite(2))
        .first()
        .isEqualTo(new Druckelement.Linie(2, 71, 780, 503, 780, 1, SCHWARZ));
    assertThat(aufSeite(1))
        .filteredOn(Druckelement.Linie.class::isInstance)
        .map(Druckelement.Linie.class::cast)
        .filteredOn(linie -> linie.vonX() == linie.bisX())
        .extracting(Druckelement.Linie::vonY, Druckelement.Linie::bisY)
        .containsOnly(tuple(449, 467));
  }

  @ParameterizedTest
  @CsvSource({"1, 1", "18, 2", "58, 2", "59, 3"})
  void seite_givenSoVielePositionen_thenSindSoVieleSeitenBenutzt(
      final int anzahl, final int seiten) {
    // Given — auf Seite eins stehen bis zu 20 Positionen, auf jeder Folgeseite ab 780 bis zu 41;
    // die letzte legt dazu die 50 des Summenblocks zurueck.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    tabelle.setze(daten(positionen(anzahl)), OBEN);

    // Then
    assertThat(tabelle.seite()).isEqualTo(seiten);
  }

  @Test
  void seite_givenNochNichtsGesetzt_thenIstEsDieErsteSeite() {
    // When
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // Then
    assertThat(tabelle.seite()).isEqualTo(1);
  }

  @Test
  void platzFuer_givenRestGenauGleichDerInhaltsuntergrenze_thenBleibtDerBlockAufDerSeite() {
    // Given — von 200 an reicht der Block 100 tief und endet genau auf der Untergrenze 100.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final int anfang = tabelle.platzFuer(200, 100);

    // Then
    assertThat(anfang).isEqualTo(200);
    assertThat(tabelle.seite()).isEqualTo(1);
    assertThat(neueBlaetter).isEmpty();
  }

  @Test
  void platzFuer_givenRestEinenPunktUnterDerInhaltsuntergrenze_thenBeginntDerBlockOben() {
    // Given — ein Punkt tiefer, und der Block reichte unter die Untergrenze.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final int anfang = tabelle.platzFuer(199, 100);

    // Then — er beginnt auf der obersten Grundlinie des neuen Blattes.
    assertThat(anfang).isEqualTo(780);
    assertThat(tabelle.seite()).isEqualTo(2);
    assertThat(neueBlaetter).containsExactly(2);
  }

  @Test
  void platzFuer_givenEinenEigenenSatzspiegelFuerFolgeseiten_thenGiltErAbDemZweitenBlatt() {
    // Given — Folgeseiten beginnen bei 700 und enden bei 600; Seite eins traegt die Kupferwolke.
    final Satzspiegel folgeseiten = new Satzspiegel(71, 136, 371, 436, 503, 620, 600, 700);
    final Positionstabelle tabelle =
        new Positionstabelle(KUPFERWOLKE, folgeseiten, elemente, neueBlaetter::add);

    // When — der erste Block passt auf Seite eins nicht mehr, der zweite reichte auf dem neuen
    // Blatt unter dessen Untergrenze, obwohl er die der ersten Seite hielte.
    final int ersterAnfang = tabelle.platzFuer(199, 100);
    final int zweiterAnfang = tabelle.platzFuer(650, 100);

    // Then
    assertThat(ersterAnfang).isEqualTo(700);
    assertThat(zweiterAnfang).isEqualTo(700);
    assertThat(neueBlaetter).containsExactly(2, 3);
  }

  @Test
  void
      setze_givenEinenEigenenSatzspiegelFuerFolgeseiten_thenBrichtDieTabelleDortAnSeinerGrenzeUm() {
    // Given — auf Seite eins stehen 20 Positionen. Eine Folgeseite von 700 bis 600 haelt sechs
    // Zeilen, die letzte Position legt aber die 50 des Summenblocks dazu zurueck.
    final Satzspiegel folgeseiten = new Satzspiegel(71, 136, 371, 436, 503, 600, 100, 700);
    final Positionstabelle tabelle =
        new Positionstabelle(KUPFERWOLKE, folgeseiten, elemente, neueBlaetter::add);

    // When
    tabelle.setze(daten(positionen(24)), OBEN);

    // Then — Position 21 eroeffnet Seite zwei an ihrer oberen Kante; Position 24 fehlt dort der
    // Platz fuer sich und den Summenblock, sie steht auf Seite drei.
    assertThat(text("Stunden Leistung 21").seite()).isEqualTo(2);
    assertThat(text("Stunden Leistung 21").y()).isEqualTo(689);
    assertThat(text("Stunden Leistung 24").seite()).isEqualTo(3);
  }

  // --- Summenblock ohne Mehrwertsteuer (Plan #544, E15; #542, Kriterien 3 und 4) ---

  /** Der Hinweis beim Grund „Kunde außerhalb der EU". */
  private static final String HINWEIS = "Nicht im Inland steuerbare Leistung";

  /** Der Hinweis beim Grund „Geschäftskunde im EU-Ausland". */
  private static final String HINWEIS_EU =
      "Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)";

  @Test
  void setze_givenAHinweis_thenEineSummenzeileGesamtbetragUndDerHinweisDarunter() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final int unten = tabelle.setze(ohneMehrwertsteuer(positionen(1), HINWEIS, null), OBEN);

    // Then — eine Zeile zu 16 unter der Position bei 433, der Doppelstrich bei 415, darunter eine
    // Zeile fuer den Hinweis, rechtsbuendig unter dem Betrag.
    assertThat(texte())
        .extracting(
            Druckelement.Text::text,
            Druckelement.Text::x,
            Druckelement.Text::y,
            Druckelement.Text::ausrichtung)
        .endsWith(
            tuple("Stunden Leistung 1", 140, 438, Ausrichtung.LINKS),
            tuple("Gesamtbetrag", 367, 422, Ausrichtung.RECHTS),
            tuple("1.760,00 €", 499, 422, Ausrichtung.RECHTS),
            tuple(HINWEIS, 499, 404, Ausrichtung.RECHTS));
    assertThat(texte())
        .extracting(Druckelement.Text::text)
        .doesNotContain("Gesamtbetrag netto", "Gesamtbetrag brutto", "+ 0% Mehrwertsteuer");
    assertThat(unten).isEqualTo(399);
  }

  /**
   * Der schmalste Satzspiegel, den {@link Randgrenzen} zulaesst: Die Pruefung verlangt die Tabelle
   * in voller Spaltenbreite (65 + 235 + 65 + 67 = 432), schmaler wird sie auf keinem Briefbogen.
   * Die Kupferwolke steht genau in dieser Breite.
   */
  private static final Satzspiegel SCHMALSTER = KUPFERWOLKE;

  @ParameterizedTest
  @EnumSource(Steuerbefreiung.class)
  void setze_givenTheHinweisOfAGrundInTheNarrowestSatzspiegel_thenItFitsIntoTheWidth(
      final Steuerbefreiung grund) {
    // Given — Plan #608, E3: der Hinweis nach § 19 UStG ist mit 70 Zeichen der laengste.
    final Positionstabelle tabelle = mitRueckruf(SCHMALSTER);

    // When
    tabelle.setze(ohneMehrwertsteuer(positionen(1), grund.hinweis(), null), OBEN);

    // Then — eine Zeile, rechtsbuendig unter dem Betrag, und gemessen mit der Schrift, die der
    // Drucker einbettet, schmal genug fuer den Platz zwischen den beiden Innenabstaenden.
    final Druckelement.Text hinweis = text(grund.hinweis());
    assertThat(hinweis.x()).isEqualTo(SCHMALSTER.rechts() - 4);
    assertThat(hinweis.ausrichtung()).isEqualTo(Ausrichtung.RECHTS);
    assertThat(Druckbreite.punkte(hinweis))
        .isLessThanOrEqualTo(hinweis.x() - (SCHMALSTER.links() + 4));
  }

  @Test
  void setze_givenAHinweis_thenDerRahmenSchliesstUnterDemGesamtbetragMitDoppelstrich() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    tabelle.setze(ohneMehrwertsteuer(positionen(1), HINWEIS, null), OBEN);

    // Then — der Hinweis steht unter dem Rahmen, nicht in ihm.
    assertThat(elemente.subList(elemente.size() - 8, elemente.size() - 1))
        .containsExactly(
            new Druckelement.Linie(1, 71, 417, 503, 417, 1, SCHWARZ),
            new Druckelement.Linie(1, 71, 415, 503, 415, 1, SCHWARZ),
            new Druckelement.Linie(1, 71, 417, 71, 467, 1, SCHWARZ),
            new Druckelement.Linie(1, 136, 417, 136, 467, 1, SCHWARZ),
            new Druckelement.Linie(1, 371, 417, 371, 467, 1, SCHWARZ),
            new Druckelement.Linie(1, 436, 417, 436, 467, 1, SCHWARZ),
            new Druckelement.Linie(1, 503, 417, 503, 467, 1, SCHWARZ));
  }

  @Test
  void setze_givenAHinweisMitEigenerUmsatzsteuerId_thenStehtSieUnterDemHinweis() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final int unten =
        tabelle.setze(ohneMehrwertsteuer(positionen(1), HINWEIS_EU, "DE123456789"), OBEN);

    // Then
    assertThat(texte())
        .extracting(
            Druckelement.Text::text,
            Druckelement.Text::x,
            Druckelement.Text::y,
            Druckelement.Text::ausrichtung)
        .endsWith(
            tuple("Gesamtbetrag", 367, 422, Ausrichtung.RECHTS),
            tuple("1.760,00 €", 499, 422, Ausrichtung.RECHTS),
            tuple(HINWEIS_EU, 499, 404, Ausrichtung.RECHTS),
            tuple("USt-IdNr.: DE123456789", 499, 388, Ausrichtung.RECHTS));
    assertThat(unten).isEqualTo(383);
  }

  @Test
  void setze_givenAHinweisOhneEigeneUmsatzsteuerId_thenStehtKeineZeileUStIdNr() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    tabelle.setze(ohneMehrwertsteuer(positionen(1), HINWEIS, null), OBEN);

    // Then
    assertThat(texte())
        .extracting(Druckelement.Text::text)
        .noneMatch(text -> text.startsWith("USt-IdNr."));
  }

  @ParameterizedTest
  @CsvSource({"399, 1", "400, 2"})
  void setze_givenAHinweis_thenReserviertDieLetztePositionNurSummenzeileUndHinweis(
      final int untergrenze, final int seite) {
    // Given — von 449 an braucht die Position 16, Summenzeile und Doppelstrich 18 und der Hinweis
    // 16: Es bleiben 399. Ohne Hinweis waeren es die 50 der drei Summenzeilen.
    final Positionstabelle tabelle = mitRueckruf(mitTabellenuntergrenze(untergrenze));

    // When
    tabelle.setze(ohneMehrwertsteuer(positionen(1), HINWEIS, null), OBEN);

    // Then
    assertThat(text("Stunden Leistung 1").seite()).isEqualTo(seite);
    assertThat(text(HINWEIS).seite()).isEqualTo(seite);
  }

  @ParameterizedTest
  @CsvSource({"383, 1", "384, 2"})
  void setze_givenAHinweisMitEigenerUmsatzsteuerId_thenReserviertDieLetztePositionAuchIhreZeile(
      final int untergrenze, final int seite) {
    // Given — die Zeile der USt-IdNr. legt noch einmal 16 dazu: Es bleiben 383.
    final Positionstabelle tabelle = mitRueckruf(mitTabellenuntergrenze(untergrenze));

    // When
    tabelle.setze(ohneMehrwertsteuer(positionen(1), HINWEIS_EU, "DE123456789"), OBEN);

    // Then — Position, Summenblock, Hinweis und USt-IdNr. stehen zusammen auf einer Seite.
    assertThat(text("Stunden Leistung 1").seite()).isEqualTo(seite);
    assertThat(text(HINWEIS_EU).seite()).isEqualTo(seite);
    assertThat(text("USt-IdNr.: DE123456789").seite()).isEqualTo(seite);
  }

  // --- Textzeilen vor der Tabelle (Plan #578, E8) ---

  /** Der Zeilenabstand des Lauftexts auf beiden Layouts. */
  private static final int ZEILE = 13;

  /** Setzt eine Textzeile wie ein Layout: auf der laufenden Seite der Tabelle, am linken Rand. */
  private ObjIntConsumer<String> setzerFuer(final Positionstabelle tabelle) {
    return (zeile, grundlinie) ->
        elemente.add(
            new Druckelement.Text(
                tabelle.seite(),
                71,
                grundlinie,
                Schrift.NORMAL,
                11,
                SCHWARZ,
                Ausrichtung.LINKS,
                zeile));
  }

  private static List<String> zeilen(final int anzahl) {
    return IntStream.rangeClosed(1, anzahl).mapToObj(nummer -> "Absatz " + nummer).toList();
  }

  @Test
  void textzeilen_givenZeilenMitPlatz_thenStehenSieUntereinanderUndDieNaechsteGrundlinieKommt() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final int naechste = tabelle.textzeilen(zeilen(3), 500, ZEILE, setzerFuer(tabelle));

    // Then
    assertThat(texte())
        .extracting(Druckelement.Text::text, Druckelement.Text::seite, Druckelement.Text::y)
        .containsExactly(
            tuple("Absatz 1", 1, 500), tuple("Absatz 2", 1, 487), tuple("Absatz 3", 1, 474));
    assertThat(naechste).isEqualTo(461);
  }

  @Test
  void textzeilen_givenEineLeereZeile_thenBleibtSieLeerUndBelegtIhreHoehe() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final int naechste =
        tabelle.textzeilen(List.of("Oben", "", "Unten"), 500, ZEILE, setzerFuer(tabelle));

    // Then — kein leerer Text auf dem Blatt, die dritte Zeile zwei Zeilen tiefer.
    assertThat(texte())
        .extracting(Druckelement.Text::text, Druckelement.Text::y)
        .containsExactly(tuple("Oben", 500), tuple("Unten", 474));
    assertThat(naechste).isEqualTo(461);
  }

  @Test
  void textzeilen_givenGrundlinieGenauAufDerInhaltsuntergrenze_thenBleibtSieAufDerSeite() {
    // Given — die zweite Zeile faellt genau auf die Inhaltsuntergrenze 100.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    tabelle.textzeilen(zeilen(2), 113, ZEILE, setzerFuer(tabelle));

    // Then
    assertThat(text("Absatz 2")).extracting(Druckelement.Text::seite).isEqualTo(1);
    assertThat(neueBlaetter).isEmpty();
  }

  @Test
  void textzeilen_givenGrundlinieEinenPunktUnterDerInhaltsuntergrenze_thenGehtSieAufsNeueBlatt() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final int naechste = tabelle.textzeilen(zeilen(3), 112, ZEILE, setzerFuer(tabelle));

    // Then — der Rueckruf legt das neue Blatt an, die Zeile beginnt oben auf ihm.
    assertThat(neueBlaetter).containsExactly(2);
    assertThat(texte())
        .extracting(Druckelement.Text::text, Druckelement.Text::seite, Druckelement.Text::y)
        .containsExactly(
            tuple("Absatz 1", 1, 112), tuple("Absatz 2", 2, 780), tuple("Absatz 3", 2, 767));
    assertThat(naechste).isEqualTo(754);
  }

  @Test
  void textzeilen_givenEineBeschreibungUeberDieErsteSeite_thenBeginntDieTabelleUnterIhr() {
    // Given — vierzig Zeilen ab 467: neunundzwanzig passen bis 103 auf Seite eins, die uebrigen
    // elf stehen auf Seite zwei von 780 bis 650.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);
    final int naechste = tabelle.textzeilen(zeilen(40), OBEN, ZEILE, setzerFuer(tabelle));

    // When — die Tabelle 32 Punkte unter der letzten Zeile, wie unter dem Einleitungssatz.
    tabelle.setze(
        daten(positionen(1)), tabelle.tabellenbeginn(daten(positionen(1)), naechste - 19));

    // Then
    assertThat(text("Absatz 29")).extracting(Druckelement.Text::seite).isEqualTo(1);
    assertThat(text("Absatz 30"))
        .extracting(Druckelement.Text::seite, Druckelement.Text::y)
        .containsExactly(2, 780);
    assertThat(text("Absatz 40").y()).isEqualTo(650);
    assertThat(text("Anzahl"))
        .extracting(Druckelement.Text::seite, Druckelement.Text::y)
        .containsExactly(2, 605);
    assertThat(neueBlaetter).containsExactly(2);
  }

  @ParameterizedTest
  @CsvSource({
    // zwei Positionen: Kopfzeile 18 und die erste mit 16 — 154 haelt die Untergrenze 120 genau
    "2, Leistung, 154, 1, 154",
    "2, Leistung, 153, 2, 780",
    // eine einzige Position legt dazu die 50 des Summenblocks zurueck
    "1, Leistung, 204, 1, 204",
    "1, Leistung, 203, 2, 780",
  })
  void tabellenbeginn_givenSoVielPlatz_thenBeginntDieTabelleDortOderOben(
      final int anzahl, final String text, final int oben, final int seite, final int beginn) {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);
    final List<Druckposition> positionen =
        IntStream.rangeClosed(1, anzahl)
            .mapToObj(nummer -> position(Einheit.PAUSCHAL, text + " " + nummer))
            .toList();

    // When
    final int ergebnis = tabelle.tabellenbeginn(daten(positionen), oben);

    // Then
    assertThat(ergebnis).isEqualTo(beginn);
    assertThat(tabelle.seite()).isEqualTo(seite);
  }

  @Test
  void tabellenbeginn_givenEineZweizeiligeErstePosition_thenZaehlenBeideZeilen() {
    // Given — die erste Position bricht in der Spalte auf zwei Zeilen um: 18 und 32 ueber 120.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);
    final List<Druckposition> positionen =
        List.of(
            position(Einheit.PAUSCHAL, "Ein Positionstext, der in der Spalte Position umbricht"),
            position(Einheit.PAUSCHAL, "Kurz"));

    // When / Then
    assertThat(tabelle.tabellenbeginn(daten(positionen), 170)).isEqualTo(170);
    assertThat(tabelle.tabellenbeginn(daten(positionen), 169)).isEqualTo(780);
  }

  @Test
  void tabellenbeginn_givenKeinePosition_thenGenuegtPlatzFuerKopfzeileUndSummenblock() {
    // Given — 18 fuer die Kopfzeile und 50 fuer den Summenblock ueber 120.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When / Then
    assertThat(tabelle.tabellenbeginn(daten(List.of()), 188)).isEqualTo(188);
    assertThat(tabelle.seite()).isEqualTo(1);
    assertThat(tabelle.tabellenbeginn(daten(List.of()), 187)).isEqualTo(780);
  }

  @Test
  void tabellenbeginn_givenAHinweis_thenZaehltDerSummenblockOhneMehrwertsteuer() {
    // Given — eine Position, dahinter die Summenzeile „Gesamtbetrag" und der Hinweis: 18, 16 und
    // 34 ueber 120.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);
    final RechnungDruckdaten daten =
        ohneMehrwertsteuer(positionen(1), "Nicht im Inland steuerbare Leistung", null);

    // When / Then
    assertThat(tabelle.tabellenbeginn(daten, 188)).isEqualTo(188);
    assertThat(tabelle.seite()).isEqualTo(1);
    assertThat(tabelle.tabellenbeginn(daten, 187)).isEqualTo(780);
  }

  // --- Umbruch des Lauftexts im Satzspiegel ---

  @Test
  void zeilenImSatzspiegel_givenZweiAbsaetzeMitLeerzeile_thenBleibtDieLeerzeileEineLeereZeile() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final List<String> zeilen =
        tabelle.zeilenImSatzspiegel("Erster Absatz.\n\nZweiter Absatz.", Schrift.NORMAL, 11);

    // Then
    assertThat(zeilen).containsExactly("Erster Absatz.", "", "Zweiter Absatz.");
  }

  @Test
  void zeilenImSatzspiegel_givenWindowsZeilenendenUndTabulator_thenBleibtKeinSteuerzeichen() {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final List<String> zeilen =
        tabelle.zeilenImSatzspiegel("Eins\r\nZwei\tDrei\u0085Vier\n", Schrift.NORMAL, 11);

    // Then — ein Zeilenende am Schluss setzt keine leere Zeile mehr.
    assertThat(zeilen).containsExactly("Eins", "Zwei Drei", "Vier");
    assertThat(String.join("", zeilen).codePoints()).noneMatch(Character::isISOControl);
  }

  @ParameterizedTest
  @CsvSource({
    // die Breite der Tabelle 432; ein „x“ ist normal 500, fett 556 Tausendstel der Schriftgroesse
    // breit (Issue #623): In Groesse 11 fasst sie 78 normale oder 70 fette, in Groesse 10 fasst
    // sie 86 normale.
    "NORMAL, 11, 78, 1",
    "NORMAL, 11, 79, 2",
    "NORMAL, 10, 86, 1",
    "NORMAL, 10, 87, 2",
    "FETT, 11, 70, 1",
    "FETT, 11, 71, 2",
  })
  void zeilenImSatzspiegel_givenEinWortDieserLaenge_thenSoVieleZeilen(
      final Schrift schrift, final int groesse, final int laenge, final int anzahl) {
    // Given
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final List<String> zeilen = tabelle.zeilenImSatzspiegel("x".repeat(laenge), schrift, groesse);

    // Then
    assertThat(zeilen).hasSize(anzahl);
  }

  @Test
  void zeilenImSatzspiegel_givenMehrereWorte_thenBrichtErAnDerWortgrenzeUm() {
    // Given — 76 Zeichen und ein Wort mit zwei: zusammen knapp zu breit fuer die Zeile.
    final Positionstabelle tabelle = mitRueckruf(KUPFERWOLKE);

    // When
    final List<String> zeilen =
        tabelle.zeilenImSatzspiegel("y".repeat(76) + " zz", Schrift.NORMAL, 11);

    // Then
    assertThat(zeilen).containsExactly("y".repeat(76), "zz");
  }
}
