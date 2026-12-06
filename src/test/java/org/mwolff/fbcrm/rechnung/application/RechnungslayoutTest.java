package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.rechnung.application.RechnungDruckdaten.Druckposition;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.infrastructure.EchterDrucker;

/**
 * Der Satz der Rechnung gegen die verbindliche Vorlage {@code docs/vorlage-rechnung.pdf}.
 *
 * <p>Geprueft wird die Folge der Druckelemente: welcher Block ueber welchem steht, welche Wortlaute
 * im Klartext vorkommen, wie Zahl, Betrag und Satz geschrieben sind, was ohne die freiwilligen
 * Angaben wegfaellt und wo eine lange Rechnung umbricht. Wie das Ergebnis auf Papier aussieht, ist
 * nicht Gegenstand — dafuer steht die manuelle Pruefung am erzeugten Dokument.
 */
class RechnungslayoutTest {

  private static final Belegabsender ABSENDER =
      new Belegabsender(
          "Max Mustermann",
          "AGILE COACH · SOFTWARE ENGINEER · KI-PRAKTIKER",
          new Anschrift("Muster Str. 34a", "28197", "Bremen", null),
          "info@mmuster.org",
          "0173 0000 000",
          "12/345/67890",
          "DE 01010101010",
          "MLP Bank Heidelberg · IBAN DE00 xxxx xxxx xxxx xxxx xx",
          "mmuster.org",
          null,
          null,
          null);

  private static final Belegempfaenger EMPFAENGER =
      new Belegempfaenger(
          "Franz Mustermann GmbH",
          new Anschrift("Muster-Str. 24", "28217", "Bremen", null),
          null,
          null);

  /** Drei Positionen: eine in Stunden, eine in Personentagen, eine Pauschale. */
  private static final List<Druckposition> POSITIONEN =
      List.of(
          position("3", Einheit.STUNDE, "KI Beratung am 15.09.2026", "120.00", "360.00"),
          position("2.5", Einheit.PERSONENTAG, "Workshop", "480.00", "1200.00"),
          position("1", Einheit.PAUSCHAL, "Reisekosten", "200.00", "200.00"));

  private static Druckposition position(
      final String anzahl,
      final Einheit einheit,
      final String text,
      final String einzelpreis,
      final String gesamtpreis) {
    return new Druckposition(
        new BigDecimal(anzahl),
        einheit,
        text,
        new BigDecimal(einzelpreis),
        new BigDecimal(gesamtpreis));
  }

  private static RechnungDruckdaten daten(
      final Belegabsender absender,
      final Belegempfaenger empfaenger,
      final List<Druckposition> positionen,
      final String steuersatz,
      final int zahlungszielTage) {
    return new RechnungDruckdaten(
        absender,
        empfaenger,
        "0003-2026",
        LocalDate.of(2026, 9, 28),
        "September 2026",
        positionen,
        new BigDecimal("1760.00"),
        new BigDecimal(steuersatz),
        new BigDecimal("334.40"),
        new BigDecimal("2094.40"),
        zahlungszielTage,
        null);
  }

  static RechnungDruckdaten vorlageDaten() {
    return daten(ABSENDER, EMPFAENGER, POSITIONEN, "19", 10);
  }

  /** Derselbe Beleg ohne jede freiwillige Angabe: nur die beiden Namen und die Positionen. */
  static RechnungDruckdaten knappeDaten() {
    final Belegabsender knapp =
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
    final Belegempfaenger knappeFirma =
        new Belegempfaenger(
            "Franz Mustermann GmbH", new Anschrift(null, null, null, null), null, null);
    return daten(knapp, knappeFirma, POSITIONEN, "19", 10);
  }

  /** Das Pruefbild aus den Testmitteln; die Datei liegt neben den uebrigen Testressourcen. */
  private static String pruefbild(final String name) throws IOException {
    try (InputStream quelle =
        RechnungslayoutTest.class.getResourceAsStream("/rechnung/" + name + ".txt")) {
      return new String(
          Objects.requireNonNull(quelle, "Pruefbild fehlt: " + name).readAllBytes(),
          StandardCharsets.UTF_8);
    }
  }

  private static List<Druckelement.Linie> linien(final List<Druckelement> elemente) {
    return elemente.stream()
        .filter(Druckelement.Linie.class::isInstance)
        .map(Druckelement.Linie.class::cast)
        .toList();
  }

  private static List<Druckelement.Text> texte(final List<Druckelement> elemente) {
    return elemente.stream()
        .filter(Druckelement.Text.class::isInstance)
        .map(Druckelement.Text.class::cast)
        .toList();
  }

  private static Druckelement.Text text(
      final List<Druckelement> elemente, final Predicate<Druckelement.Text> merkmal) {
    return texte(elemente).stream()
        .filter(merkmal)
        .findFirst()
        .orElseThrow(() -> new AssertionError("Kein Text mit diesem Merkmal gesetzt."));
  }

  private static Druckelement.Text text(final List<Druckelement> elemente, final String inhalt) {
    return text(elemente, gesetzt -> gesetzt.text().equals(inhalt));
  }

  private static List<String> inhalte(final List<Druckelement> elemente) {
    return texte(elemente).stream().map(Druckelement.Text::text).toList();
  }

  private static List<Integer> seiten(final List<Druckelement> elemente) {
    return elemente.stream().map(Druckelement::seite).distinct().sorted().toList();
  }

  /** Die Grundlinien der genannten Texte in der Reihenfolge, in der sie uebergeben wurden. */
  private static List<Integer> grundlinien(
      final List<Druckelement> elemente, final String... inhalte) {
    final List<Integer> hoehen = new ArrayList<>();
    for (final String inhalt : inhalte) {
      hoehen.add(text(elemente, inhalt).y());
    }
    return hoehen;
  }

  @Test
  void setze_givenDieAngabenDerVorlage_thenTheFolgeStimmtMitDemPruefbildUeberein()
      throws IOException {
    // Given — das Pruefbild in rechnung/satz-vorlage.txt ist der vollstaendige Vertrag des Satzes:
    // jedes Element, jedes Mass, jede Farbe, in der Reihenfolge des Satzes. Es steht hier, weil
    // einzelne Zusicherungen nur benennen koennen, woran jemand gedacht hat — eine verschobene
    // Grundlinie, eine fehlende Linie oder ein gekehrtes Vorzeichen fallen nur so auf.
    //
    // Aendert sich das Layout absichtlich, wird die Datei bewusst nachgezogen; der Unterschied im
    // Diff ist dann die Liste dessen, was sich bewegt hat, und am Dokument selbst abzunehmen.

    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(vorlageDaten());

    // Then
    assertThat(Satzbild.von(elemente)).isEqualTo(pruefbild("satz-vorlage"));
  }

  @Test
  void setze_givenKeineEinzigeFreiwilligeAngabe_thenTheFolgeStimmtMitDemPruefbildUeberein()
      throws IOException {
    // Given — das zweite Pruefbild: Derselbe Beleg, aber Berufsbezeichnung, Webadresse, Telefon,
    // E-Mail, Bankverbindung und jede Zeile beider Anschriften fehlen. Es haelt fest, dass eine
    // fehlende Zeile keine Hoehe verbraucht und dass aus einer leeren Verbindung keine Zeile mit
    // Trennern entsteht.

    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(knappeDaten());

    // Then
    assertThat(Satzbild.von(elemente)).isEqualTo(pruefbild("satz-ohne-freiwillige-angaben"));
  }

  @Test
  void setze_givenDieAngabenDerVorlage_thenTheBloeckeStehenVonObenNachUnten() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(vorlageDaten());

    // Then — die Folge des Aufbaus, von oben nach unten wie in docs/vorlage-rechnung.pdf.
    assertThat(
            grundlinien(
                elemente,
                "AGILE COACH · SOFTWARE ENGINEER · KI-PRAKTIKER",
                "mmuster.org",
                "Max Mustermann · Muster Str. 34a · 28197 Bremen",
                "Franz Mustermann GmbH",
                "Muster-Str. 24",
                "28217 Bremen",
                "Rechnung 0003-2026",
                "Sehr geehrte Damen und Herren,",
                "Für meine Leistungen im September 2026 stelle ich Ihnen in Rechnung",
                "Anzahl",
                "Stunden KI Beratung am 15.09.2026",
                "Reisekosten",
                "Gesamtbetrag netto",
                "+ 19% Mehrwertsteuer",
                "Gesamtbetrag brutto",
                "Bitte überweisen Sie den Betrag innerhalb von 10 Tagen",
                "Mit freundlichen Grüßen",
                "Max Mustermann · mmuster.org"))
        .isSortedAccordingTo(java.util.Comparator.reverseOrder());
  }

  @Test
  void setze_givenDieAngabenDerVorlage_thenTheErsteFlaecheIstDerRandstreifen() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(vorlageDaten());

    // Then — der farbige Streifen liegt links, ueber die ganze Hoehe, und wird zuerst gesetzt.
    final Druckelement.Flaeche streifen =
        elemente.stream()
            .filter(Druckelement.Flaeche.class::isInstance)
            .map(Druckelement.Flaeche.class::cast)
            .findFirst()
            .orElseThrow();
    assertThat(streifen.x()).isZero();
    assertThat(streifen.y()).isZero();
    assertThat(streifen.breite()).isEqualTo(20);
    assertThat(streifen.hoehe()).isEqualTo(842);
    assertThat(streifen.farbe()).isEqualTo(new Farbe(47, 140, 151));
  }

  @Test
  void setze_givenDieAngabenDerVorlage_thenTheWortlauteStehenImKlartext() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(vorlageDaten());

    // Then — die festen Saetze der Vorlage, Wort fuer Wort.
    assertThat(inhalte(elemente))
        .contains(
            "Rechnung 0003-2026",
            "Sehr geehrte Damen und Herren,",
            "Für meine Leistungen im September 2026 stelle ich Ihnen in Rechnung",
            "Bitte überweisen Sie den Betrag innerhalb von 10 Tagen",
            "Mit freundlichen Grüßen",
            "Bremen, 28.09.2026");
    assertThat(text(elemente, "Rechnung 0003-2026").schrift()).isEqualTo(Schrift.FETT);
  }

  @Test
  void setze_givenZahlungszielVonNullTagen_thenTheBetragIstSofortZuUeberweisen() {
    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(daten(ABSENDER, EMPFAENGER, POSITIONEN, "19", 0));

    // Then — „innerhalb von 0 Tagen" ergaebe keinen Sinn (#159 nennt 0 Tage „sofort faellig").
    assertThat(inhalte(elemente)).contains("Bitte überweisen Sie den Betrag sofort");
  }

  @Test
  void setze_givenPositionenInAllenEinheiten_thenTheEinheitStehtVorDemText() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(vorlageDaten());

    // Then — bei PAUSCHAL steht nur der Text.
    assertThat(inhalte(elemente))
        .contains("Stunden KI Beratung am 15.09.2026", "Personentage Workshop", "Reisekosten");
  }

  @Test
  void setze_givenMengenUndBetraege_thenTheyAreGeschriebenWieInDerVorlage() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(vorlageDaten());

    // Then — Anzahl ohne Nachnullen, Betraege mit Tausenderpunkt und Eurozeichen.
    assertThat(inhalte(elemente)).contains("3", "2,5", "120,00 €", "1.200,00 €");
    assertThat(text(elemente, "120,00 €").ausrichtung()).isEqualTo(Ausrichtung.RECHTS);
    assertThat(text(elemente, "1.200,00 €").ausrichtung()).isEqualTo(Ausrichtung.RECHTS);
    assertThat(text(elemente, "3").ausrichtung()).isEqualTo(Ausrichtung.RECHTS);
  }

  @Test
  void setze_givenSteuersatzMitNachkommastelle_thenTheSatzStehtOhneNachnullen() {
    // When
    final List<Druckelement> ganz = Rechnungslayout.setze(vorlageDaten());
    final List<Druckelement> halb =
        Rechnungslayout.setze(daten(ABSENDER, EMPFAENGER, POSITIONEN, "19.5", 10));

    // Then
    assertThat(inhalte(ganz)).contains("+ 19% Mehrwertsteuer");
    assertThat(inhalte(halb)).contains("+ 19,5% Mehrwertsteuer");
  }

  @Test
  void setze_givenKeineUmsatzsteuerId_thenTheFussNenntDieSteuernummer() {
    // Given
    final Belegabsender ohneId =
        new Belegabsender(
            ABSENDER.name(),
            ABSENDER.berufsbezeichnung(),
            ABSENDER.anschrift(),
            ABSENDER.email(),
            ABSENDER.telefon(),
            "12/345/67890",
            null,
            ABSENDER.bankverbindung(),
            ABSENDER.webadresse(),
            null,
            null,
            null);

    // When
    final List<Druckelement> mitId = Rechnungslayout.setze(vorlageDaten());
    final List<Druckelement> ohne =
        Rechnungslayout.setze(daten(ohneId, EMPFAENGER, POSITIONEN, "19", 10));

    // Then
    assertThat(inhalte(mitId)).contains("USt-IdNr. DE 01010101010");
    assertThat(inhalte(ohne)).contains("Steuernummer 12/345/67890");
    assertThat(inhalte(ohne)).noneMatch(zeile -> zeile.startsWith("USt-IdNr."));
  }

  @Test
  void setze_givenIbanUndKontoinhaber_thenTheFussTraegtDieBankzeileAusDenFeldern() {
    // Given — eine Rechnung nach den Bankfeldern: kein Freitext mehr (Plan #461, E16).
    final Belegabsender mitFeldern =
        new Belegabsender(
            ABSENDER.name(),
            ABSENDER.berufsbezeichnung(),
            ABSENDER.anschrift(),
            ABSENDER.email(),
            ABSENDER.telefon(),
            ABSENDER.steuernummer(),
            ABSENDER.umsatzsteuerId(),
            null,
            ABSENDER.webadresse(),
            "DE89370400440532013000",
            "COBADEFFXXX",
            "Max Mustermann");

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(daten(mitFeldern, EMPFAENGER, POSITIONEN, "19", 10));

    // Then
    assertThat(inhalte(elemente))
        .contains(
            "Bankverbindung: Max Mustermann · IBAN DE89 3704 0044 0532 0130 00 · BIC COBADEFFXXX")
        .noneMatch(zeile -> zeile.contains("MLP Bank"));
  }

  @Test
  void setze_givenKeineBerufsbezeichnungUndKeineWebadresse_thenTheirZeilenFallWegOhneLuecke() {
    // Given — nur der Name und die Anschrift; alles Freiwillige fehlt.

    // When
    final List<Druckelement> voll = Rechnungslayout.setze(vorlageDaten());
    final List<Druckelement> elemente = Rechnungslayout.setze(knappeDaten());

    // Then — der Name rueckt an die Stelle der Berufsbezeichnung, keine leere Zeile bleibt.
    assertThat(inhalte(elemente))
        .doesNotContain("mmuster.org", "AGILE COACH · SOFTWARE ENGINEER · KI-PRAKTIKER");
    final Druckelement.Text name = text(elemente, gesetzt -> gesetzt.groesse() == 26);
    assertThat(name.y())
        .isEqualTo(text(voll, "AGILE COACH · SOFTWARE ENGINEER · KI-PRAKTIKER").y());
    // Ort und Datum ohne eigenen Ort: nur das Datum.
    assertThat(inhalte(elemente)).contains("28.09.2026").doesNotContain("Bremen, 28.09.2026");
    // Unter dem Gruss steht der Name, keine Unterschrift.
    assertThat(inhalte(voll)).noneMatch(zeile -> zeile.contains("Unterschrift"));
    assertThat(inhalte(elemente)).noneMatch(zeile -> zeile.contains("Unterschrift"));
  }

  @Test
  void setze_givenKeinLeistungszeitraum_thenTheEinleitungNenntKeinen() {
    // Given
    final RechnungDruckdaten ohneZeitraum =
        new RechnungDruckdaten(
            ABSENDER,
            EMPFAENGER,
            "0003-2026",
            LocalDate.of(2026, 9, 28),
            null,
            POSITIONEN,
            new BigDecimal("1760.00"),
            new BigDecimal("19"),
            new BigDecimal("334.40"),
            new BigDecimal("2094.40"),
            10,
            null);

    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(ohneZeitraum);

    // Then
    assertThat(inhalte(elemente)).contains("Für meine Leistungen stelle ich Ihnen in Rechnung");
  }

  @Test
  void setze_givenTheGanzeAnschriftMitLand_thenTheLandStehtAlsEigeneZeile() {
    // Given
    final Belegempfaenger imAusland =
        new Belegempfaenger(
            "Franz Mustermann GmbH",
            new Anschrift("Muster-Str. 24", null, "Wien", "Österreich"),
            null,
            null);

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(daten(ABSENDER, imAusland, POSITIONEN, "19", 10));

    // Then — ohne Postleitzahl bleibt der Ort allein stehen.
    assertThat(inhalte(elemente)).contains("Wien", "Österreich");
  }

  @Test
  void setze_givenTheAnschriftOhneOrt_thenTheZeileTraegtNurDiePostleitzahl() {
    // Given
    final Belegempfaenger ohneOrt =
        new Belegempfaenger(
            "Franz Mustermann GmbH", new Anschrift(null, "28217", null, null), null, null);

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(daten(ABSENDER, ohneOrt, POSITIONEN, "19", 10));

    // Then
    assertThat(inhalte(elemente)).contains("28217");
  }

  @Test
  void setze_givenTheLangenPositionstext_thenItBrichtInDerSpalteUm() {
    // Given — ein Satz, der breiter ist als die Spalte, und ein Wort, das es allein schon ist.
    final List<Druckposition> lang =
        List.of(
            position(
                "1",
                Einheit.PAUSCHAL,
                "Begleitung der Einfuehrung eines Vorgangsverwaltungssystems"
                    + " Donaudampfschifffahrtsgesellschaftskapitaenspatentpruefungsordnung",
                "200.00",
                "200.00"));

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(daten(ABSENDER, EMPFAENGER, lang, "19", 10));

    // Then — der Text steht in mehreren Zeilen, keine breiter als die Spalte zwischen ihren
    // Innenabstaenden (235 - 2 * 4 Punkte), gemessen mit der Schrift, die der Drucker einbettet;
    // nichts geht verloren.
    final List<String> zeilen =
        texte(elemente).stream()
            .filter(gesetzt -> gesetzt.groesse() == 10)
            .filter(gesetzt -> gesetzt.ausrichtung() == Ausrichtung.LINKS)
            .map(Druckelement.Text::text)
            .filter(zeile -> !"Position".equals(zeile))
            .filter(zeile -> !"Anzahl".equals(zeile))
            .filter(zeile -> !"Einzelpreis".equals(zeile))
            .filter(zeile -> !"Gesamtpreis".equals(zeile))
            .toList();
    assertThat(zeilen)
        .hasSizeGreaterThan(3)
        .allSatisfy(
            zeile ->
                assertThat(Druckbreite.punkte(zeile, Schrift.NORMAL, 10))
                    .isLessThanOrEqualTo(SPALTE_POSITION));
    assertThat(String.join("", zeilen).replace(" ", ""))
        .isEqualTo(lang.get(0).text().replace(" ", ""));
  }

  @Test
  void setze_givenSechzigPositionen_thenMehrereSeitenMitRandstreifenUndFuss() {
    // Given
    final List<Druckposition> viele =
        IntStream.rangeClosed(1, 60)
            .mapToObj(
                nummer -> position("1", Einheit.STUNDE, "Leistung " + nummer, "120.00", "120.00"))
            .toList();

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(daten(ABSENDER, EMPFAENGER, viele, "19", 10));

    // Then — mehrere Seiten, jede mit Randstreifen und Fuss.
    final List<Integer> seiten = seiten(elemente);
    assertThat(seiten).hasSizeGreaterThan(1);
    for (final Integer seite : seiten) {
      assertThat(elemente)
          .anyMatch(
              element ->
                  element instanceof Druckelement.Flaeche flaeche
                      && flaeche.seite() == seite
                      && flaeche.x() == 0);
      assertThat(texte(elemente))
          .anyMatch(
              gesetzt ->
                  gesetzt.seite() == seite
                      && gesetzt.text().equals("Max Mustermann · mmuster.org"));
    }

    // Then — kein Text unterhalb des Fusses, keiner ausserhalb des Blattes.
    assertThat(texte(elemente))
        .allSatisfy(
            gesetzt -> {
              assertThat(gesetzt.y()).isBetween(37, 842);
              assertThat(gesetzt.x()).isBetween(0, 595);
            });
    assertThat(elemente)
        .allSatisfy(element -> assertThat(element.seite()).isBetween(1, seiten.size()));
  }

  /**
   * Die Zeilen der Spalte „Position" in ihrer Reihenfolge, ohne den Spaltenkopf.
   *
   * <p>Der Kopf „Position" steht an derselben Spaltenkante wie die Texte darunter; er wird an
   * seiner Grundlinie erkannt, die er mit den drei uebrigen Koepfen teilt.
   */
  private static List<String> positionszeilen(final List<Druckelement> elemente) {
    final int kopfzeile = text(elemente, "Gesamtpreis").y();
    return texte(elemente).stream()
        .filter(gesetzt -> gesetzt.ausrichtung() == Ausrichtung.LINKS)
        .filter(gesetzt -> gesetzt.x() == 140)
        .filter(gesetzt -> gesetzt.y() != kopfzeile)
        .map(Druckelement.Text::text)
        .toList();
  }

  /** Der Beleg mit so vielen einzeiligen Positionen, jede mit ihrer Nummer im Text. */
  private static List<Druckelement> mitPositionen(final int anzahl) {
    final List<Druckposition> viele =
        IntStream.rangeClosed(1, anzahl)
            .mapToObj(
                nummer -> position("1", Einheit.STUNDE, "Leistung " + nummer, "120.00", "120.00"))
            .toList();
    return Rechnungslayout.setze(daten(ABSENDER, EMPFAENGER, viele, "19", 10));
  }

  /** Die Seite, auf der die Position mit dieser Nummer steht. */
  private static int seiteDerPosition(final List<Druckelement> elemente, final int nummer) {
    return text(elemente, "Stunden Leistung " + nummer).seite();
  }

  @Test
  void setze_givenSiebzehnPositionen_thenTheyAllStillFitOnTheErsteSeite() {
    // Given — die Masse sagen genau, wo die Grenze liegt: Die Tabelle beginnt unter ihrer Kopfzeile
    // auf 449, jede Zeile verbraucht 16, und unter 120 faengt die Tabelle nicht mehr an. Die letzte
    // Position legt ausserdem die 50 des Summenblocks zurueck, damit er ihr folgen kann. Siebzehn
    // Positionen sind die letzte Anzahl, die damit auf eine Seite geht.

    // When
    final List<Druckelement> elemente = mitPositionen(17);

    // Then
    assertThat(seiteDerPosition(elemente, 17)).isEqualTo(1);
  }

  @Test
  void setze_givenAchtzehnPositionen_thenOnlyTheLetzteGoesToTheZweiteSeite() {
    // Given — eine Position mehr als siebzehn. Sie allein passte noch; mit der Rueckstellung fuer
    // den Summenblock passt sie nicht. Ohne diese Rueckstellung stuende sie noch auf Seite eins.

    // When
    final List<Druckelement> elemente = mitPositionen(18);

    // Then
    assertThat(seiteDerPosition(elemente, 17)).isEqualTo(1);
    assertThat(seiteDerPosition(elemente, 18)).isEqualTo(2);
    assertThat(text(elemente, "Gesamtbetrag netto").seite()).isEqualTo(2);

    // Then — der Rahmen der Tabelle wird vor dem Umbruch geschlossen: fuenf Senkrechte von der
    // letzten Linie der Seite bis zu ihrer obersten. Ohne sie endete die Tabelle auf Seite eins
    // offen.
    assertThat(linien(elemente))
        .filteredOn(linie -> linie.seite() == 1 && linie.vonX() == linie.bisX())
        .extracting(Druckelement.Linie::vonX, Druckelement.Linie::vonY, Druckelement.Linie::bisY)
        .containsExactly(
            tuple(71, 177, 467),
            tuple(136, 177, 467),
            tuple(371, 177, 467),
            tuple(436, 177, 467),
            tuple(503, 177, 467));

    // Then — und auf der neuen Seite faengt die Tabelle mit ihrer obersten Linie wieder an.
    assertThat(linien(elemente))
        .filteredOn(linie -> linie.seite() == 2 && linie.vonY() == linie.bisY())
        .first()
        .extracting(Druckelement.Linie::vonX, Druckelement.Linie::bisX, Druckelement.Linie::vonY)
        .containsExactly(71, 503, 780);
  }

  @Test
  void setze_givenZweiundzwanzigPositionen_thenTheUmbruchFaelltVorDieEinundzwanzigste() {
    // Given — hier ist die einundzwanzigste nicht die letzte und legt darum nichts zurueck. Sie
    // bricht erst eine Zeile spaeter um als die letzte es taete; faellt die Unterscheidung weg,
    // wandert der Umbruch an eine andere Position.

    // When
    final List<Druckelement> elemente = mitPositionen(22);

    // Then
    assertThat(seiteDerPosition(elemente, 20)).isEqualTo(1);
    assertThat(seiteDerPosition(elemente, 21)).isEqualTo(2);
    assertThat(seiteDerPosition(elemente, 22)).isEqualTo(2);
  }

  @Test
  void setze_givenZwoelfPositionen_thenTheSchlussStillFitsUnderTheTabelle() {
    // Given — die Tabelle endet hoch genug: Nach ihr bleiben 40 Punkte Abstand, der Schluss braucht
    // 58, und unter 100 geht er nicht mehr. Bei zwoelf Positionen reicht es gerade.

    // When
    final List<Druckelement> elemente = mitPositionen(12);

    // Then
    assertThat(text(elemente, "Mit freundlichen Grüßen").seite()).isEqualTo(1);
  }

  @Test
  void setze_givenDreizehnPositionen_thenTheSchlussGoesToTheNaechsteSeite() {
    // Given — eine Position mehr, und der Schluss passt nicht mehr unter die Tabelle. Er wandert
    // ganz auf die naechste Seite und beginnt dort oben; zerrissen wird er nicht.

    // When
    final List<Druckelement> elemente = mitPositionen(13);

    // Then — die Tabelle steht noch ganz auf Seite eins, der Schluss nicht mehr.
    assertThat(seiteDerPosition(elemente, 13)).isEqualTo(1);
    assertThat(text(elemente, "Gesamtbetrag netto").seite()).isEqualTo(1);
    final Druckelement.Text gruss = text(elemente, "Mit freundlichen Grüßen");
    assertThat(gruss.seite()).isEqualTo(2);
    assertThat(text(elemente, "Bitte überweisen Sie den Betrag innerhalb von 10 Tagen").y())
        .isEqualTo(780);
  }

  @Test
  void setze_givenAPositionstextAsWideAsTheSpalteTraegt_thenItStaysOnOneZeile() {
    // Given — „A“ und „B“ sind in 10 Punkten je 6,67 Punkte breit, das Leerzeichen 2,78: So
    // gefuellt ist die Spalte randvoll, ein Zeichen mehr passte nicht.
    final String randvoll = "A".repeat(16) + " " + "B".repeat(17);
    assertThat(Druckbreite.punkte(randvoll, Schrift.NORMAL, 10))
        .isLessThanOrEqualTo(SPALTE_POSITION);
    assertThat(Druckbreite.punkte(randvoll + "B", Schrift.NORMAL, 10))
        .isGreaterThan(SPALTE_POSITION);

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(
            daten(
                ABSENDER,
                EMPFAENGER,
                List.of(position("1", Einheit.PAUSCHAL, randvoll, "200.00", "200.00")),
                "19",
                10));

    // Then
    assertThat(positionszeilen(elemente)).containsExactly(randvoll);
  }

  @Test
  void setze_givenAPositionstextOneZeichenTooWide_thenItBrichtNachDemErstenWortUm() {
    // Given — ein Zeichen mehr als die Spalte traegt. Das Leerzeichen zwischen den Woertern zaehlt
    // mit; ohne es waere auch dieser Text noch einzeilig.
    final String zuBreit = "A".repeat(16) + " " + "B".repeat(18);
    assertThat(Druckbreite.punkte(zuBreit, Schrift.NORMAL, 10)).isGreaterThan(SPALTE_POSITION);
    assertThat(Druckbreite.punkte(zuBreit.replace(" ", ""), Schrift.NORMAL, 10))
        .isLessThanOrEqualTo(SPALTE_POSITION);

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(
            daten(
                ABSENDER,
                EMPFAENGER,
                List.of(position("1", Einheit.PAUSCHAL, zuBreit, "200.00", "200.00")),
                "19",
                10));

    // Then
    assertThat(positionszeilen(elemente)).containsExactly("A".repeat(16), "B".repeat(18));
  }

  @Test
  void setze_givenASingleWortAsWideAsTheSpalteTraegt_thenItIsNeitherSplitNorPrecededByALeerzeile() {
    // Given — ein Wort, das die Spalte fuellt: „C“ ist in 10 Punkten 7,22 Punkte breit, ein
    // weiteres passte nicht. Es wird nicht hart getrennt, und vor ihm steht keine leere Zeile: Die
    // erste Zeile faengt nicht mit einem Umbruch an.
    final String randvoll = "C".repeat(31);
    assertThat(Druckbreite.punkte(randvoll + "C", Schrift.NORMAL, 10))
        .isGreaterThan(SPALTE_POSITION);

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(
            daten(
                ABSENDER,
                EMPFAENGER,
                List.of(position("1", Einheit.PAUSCHAL, randvoll, "200.00", "200.00")),
                "19",
                10));

    // Then — eine Zeile, und keine zweite; eine Pauschale traegt ihre Einheit nicht im Text.
    assertThat(positionszeilen(elemente)).containsExactly(randvoll);
  }

  @Test
  void setze_givenTheSummenblockPasstNichtMehr_thenItBleibtBeiSeinerLetztenZeile() {
    // Given — so viele Positionen, dass die letzte genau an der Seitengrenze steht.
    for (int anzahl = 15; anzahl <= 45; anzahl++) {
      final int zahl = anzahl;
      final List<Druckposition> viele =
          IntStream.rangeClosed(1, zahl)
              .mapToObj(
                  nummer -> position("1", Einheit.STUNDE, "Leistung " + nummer, "120.00", "120.00"))
              .toList();

      // When
      final List<Druckelement> elemente =
          Rechnungslayout.setze(daten(ABSENDER, EMPFAENGER, viele, "19", 10));

      // Then — die letzte Position und der Summenblock stehen auf derselben Seite.
      final Druckelement.Text letzte = text(elemente, "Stunden Leistung " + zahl);
      assertThat(text(elemente, "Gesamtbetrag netto").seite()).isEqualTo(letzte.seite());
    }
  }

  /** Die Stornorechnung zur Rechnung der Vorlage: dieselben Positionen mit Minus und ihr Bezug. */
  private static RechnungDruckdaten stornodaten() {
    return new RechnungDruckdaten(
        ABSENDER,
        EMPFAENGER,
        "0004-2026",
        LocalDate.of(2026, 10, 30),
        "September 2026",
        List.of(
            position("-3", Einheit.STUNDE, "KI Beratung am 15.09.2026", "120.00", "-360.00"),
            position("-2.5", Einheit.PERSONENTAG, "Workshop", "480.00", "-1200.00"),
            position("-1", Einheit.PAUSCHAL, "Reisekosten", "200.00", "-200.00")),
        new BigDecimal("-1760.00"),
        new BigDecimal("19"),
        new BigDecimal("-334.40"),
        new BigDecimal("-2094.40"),
        10,
        new Stornobezug("0003-2026", LocalDate.of(2026, 9, 28)));
  }

  @Test
  void setze_givenAStornobezug_thenTitelUndBezugszeileStehenUeberDerAnrede() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(stornodaten());

    // Then — der Titel an seiner Stelle, die Bezugszeile eine Zeile darunter, die Anrede um diese
    // Zeile tiefer als auf der Rechnung.
    assertThat(text(elemente, "Stornorechnung 0004-2026"))
        .extracting(Druckelement.Text::y, Druckelement.Text::schrift)
        .containsExactly(550, Schrift.FETT);
    assertThat(text(elemente, "zu Rechnung 0003-2026 vom 28.09.2026"))
        .extracting(Druckelement.Text::x, Druckelement.Text::y, Druckelement.Text::schrift)
        .containsExactly(71, 537, Schrift.NORMAL);
    assertThat(text(elemente, "Sehr geehrte Damen und Herren,").y()).isEqualTo(510);
    assertThat(inhalte(elemente)).doesNotContain("Rechnung 0004-2026");
  }

  @Test
  void setze_givenAStornobezug_thenWederEinleitungssatzNochZahlungsziel() {
    // When
    final List<Druckelement> storno = Rechnungslayout.setze(stornodaten());
    final List<Druckelement> rechnung = Rechnungslayout.setze(vorlageDaten());

    // Then — die Tabelle steht wie auf der Rechnung, und der Gruss rueckt an die Stelle des
    // Satzes zum Zahlungsziel; der Name folgt ihm im gewohnten Abstand.
    assertThat(inhalte(storno))
        .noneMatch(inhalt -> inhalt.startsWith("Für meine Leistungen"))
        .noneMatch(inhalt -> inhalt.startsWith("Bitte überweisen"));
    assertThat(text(storno, "Mit freundlichen Grüßen").y())
        .isEqualTo(text(rechnung, "Bitte überweisen Sie den Betrag innerhalb von 10 Tagen").y());
    assertThat(text(storno, "Mit freundlichen Grüßen").y() - 16)
        .isEqualTo(
            text(
                    storno,
                    gesetzt -> gesetzt.text().equals("Max Mustermann") && gesetzt.groesse() == 11)
                .y());
  }

  @Test
  void setze_givenAStornobezug_thenMengenUndBetraegeStehenMitBindestrichMinus() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(stornodaten());

    // Then — Mengen, Gesamtpreise und Summen negativ, der Einzelpreis positiv.
    assertThat(inhalte(elemente))
        .contains(
            "-3",
            "-2,5",
            "-1",
            "120,00 €",
            "-360,00 €",
            "-1.200,00 €",
            "-1.760,00 €",
            "-334,40 €",
            "-2.094,40 €");
    assertThat(text(elemente, "-2.094,40 €").ausrichtung()).isEqualTo(Ausrichtung.RECHTS);
  }

  @Test
  void setze_givenAStornobezugAndTheSchlussPasstNichtMehr_thenGrussUndNameGoToTheNaechsteSeite() {
    // Given — dreizehn Positionen: Auf der Rechnung wandert der Schluss damit auf Seite zwei. Der
    // Schluss der Stornorechnung ist um den Satz zum Zahlungsziel kuerzer und passt noch.
    final List<Druckposition> dreizehn =
        IntStream.rangeClosed(1, 13)
            .mapToObj(
                nummer -> position("-1", Einheit.STUNDE, "Leistung " + nummer, "120.00", "-120.00"))
            .toList();
    final RechnungDruckdaten storno = stornodaten();
    final RechnungDruckdaten daten =
        new RechnungDruckdaten(
            storno.absender(),
            storno.empfaenger(),
            storno.nummer(),
            storno.rechnungDatum(),
            storno.leistungszeitraum(),
            dreizehn,
            storno.netto(),
            storno.steuersatz(),
            storno.steuer(),
            storno.brutto(),
            storno.zahlungszielTage(),
            storno.stornobezug());

    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(daten);

    // Then
    assertThat(text(elemente, "Mit freundlichen Grüßen").seite()).isEqualTo(1);
  }

  @Test
  void setze_withoutStornobezug_thenTitelEinleitungUndZahlungszielBleiben() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(vorlageDaten());

    // Then
    assertThat(inhalte(elemente))
        .noneMatch(inhalt -> inhalt.startsWith("Stornorechnung") || inhalt.startsWith("zu "));
    assertThat(text(elemente, "Sehr geehrte Damen und Herren,").y()).isEqualTo(523);
  }

  // --- Rechnung ohne Mehrwertsteuer (Plan #544, E15; #542, Kriterien 3 und 4) ---

  /** Ein Kunde in Oesterreich mit seiner USt-IdNr. in der Kopie. */
  private static final Belegempfaenger IN_OESTERREICH =
      new Belegempfaenger(
          "Alpen GmbH",
          new Anschrift("Ringstrasse 1", "1010", "Wien", "Österreich"),
          null,
          "AT",
          "ATU12345678");

  private static final String HINWEIS_EU =
      "Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)";

  /** Der Beleg der Vorlage ohne Mehrwertsteuer, mit Hinweis und den gedruckten USt-IdNrn. */
  private static RechnungDruckdaten ohneMehrwertsteuer(
      final String hinweis,
      final @Nullable String kundenUmsatzsteuerId,
      final @Nullable String eigeneUmsatzsteuerId) {
    return new RechnungDruckdaten(
        ABSENDER,
        IN_OESTERREICH,
        "0003-2026",
        LocalDate.of(2026, 9, 28),
        "September 2026",
        POSITIONEN,
        new BigDecimal("1760.00"),
        new BigDecimal("0.00"),
        new BigDecimal("0.00"),
        new BigDecimal("1760.00"),
        10,
        null,
        hinweis,
        kundenUmsatzsteuerId,
        eigeneUmsatzsteuerId);
  }

  @Test
  void setze_givenTheUmsatzsteuerIdDesKunden_thenStehtSieUnterSeinerAnschrift() {
    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(ohneMehrwertsteuer(HINWEIS_EU, "ATU12345678", "DE 01010101010"));

    // Then — die naechste Zeile unter dem Land, im Schnitt der Anschrift.
    assertThat(texte(elemente))
        .extracting(
            Druckelement.Text::text,
            Druckelement.Text::x,
            Druckelement.Text::y,
            Druckelement.Text::groesse)
        .containsSubsequence(
            tuple("Alpen GmbH", 71, 639, 11),
            tuple("Ringstrasse 1", 71, 626, 11),
            tuple("1010 Wien", 71, 603, 11),
            tuple("Österreich", 71, 590, 11),
            tuple("USt-IdNr.: ATU12345678", 71, 577, 11));
  }

  @Test
  void setze_givenAHinweisMitEigenerUmsatzsteuerId_thenStehenBeideUnterDemGesamtbetrag() {
    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(ohneMehrwertsteuer(HINWEIS_EU, "ATU12345678", "DE 01010101010"));

    // Then — eine Summenzeile statt drei, der Hinweis und die eigene USt-IdNr. direkt darunter:
    // die Summenzeile unter der dritten Position bei 401, der Doppelstrich bei 383.
    assertThat(inhalte(elemente))
        .containsSubsequence("Gesamtbetrag", "1.760,00 €", HINWEIS_EU, "USt-IdNr.: DE 01010101010")
        .doesNotContain("Gesamtbetrag netto", "Gesamtbetrag brutto");
    assertThat(grundlinien(elemente, "Gesamtbetrag", HINWEIS_EU, "USt-IdNr.: DE 01010101010"))
        .containsExactly(390, 372, 356);
  }

  @Test
  void setze_givenAHinweisOhneUmsatzsteuerIds_thenStehtKeineZeileUStIdNr() {
    // When — ein anderer Grund: Die Kopie des Kunden traegt ihre Nummer, gedruckt wird sie nicht.
    final List<Druckelement> elemente =
        Rechnungslayout.setze(
            ohneMehrwertsteuer("Nicht im Inland steuerbare Leistung", null, null));

    // Then — die Steuerzeile im Fuss bleibt, wie sie ist.
    assertThat(inhalte(elemente))
        .contains("Nicht im Inland steuerbare Leistung", "USt-IdNr. DE 01010101010")
        .noneMatch(inhalt -> inhalt.startsWith("USt-IdNr.:"));
  }

  @Test
  void setze_withoutHinweis_thenStehtKeineZeileUStIdNrUnterDerAnschrift() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(vorlageDaten());

    // Then
    assertThat(inhalte(elemente)).noneMatch(inhalt -> inhalt.startsWith("USt-IdNr.:"));
  }

  // --- Das Angebot (Plan #578, E8, E9; #504, Kriterien 2 bis 4) ---

  private static final String TITEL = "Einführung KI-Werkzeuge";

  /** Ein Titel mit 200 Zeichen, der Hoechstlaenge am Angebot. */
  private static final String LANGER_TITEL = "Beratung ".repeat(22) + "KI";

  /** Die Breite der Spalte „Position" zwischen ihren Innenabstaenden: 235 - 2 * 4 Punkte. */
  private static final double SPALTE_POSITION = 227;

  /** Das Angebot AN-2026-0007 vom 02.11.2026 mit den Positionen der Vorlage. */
  private static RechnungDruckdaten angebotsdaten(
      final Belegempfaenger empfaenger,
      final @Nullable LocalDate gueltigBis,
      final String titel,
      final @Nullable String beschreibung) {
    return new RechnungDruckdaten(
        ABSENDER,
        empfaenger,
        "AN-2026-0007",
        LocalDate.of(2026, 11, 2),
        null,
        POSITIONEN,
        new BigDecimal("1760.00"),
        new BigDecimal("19"),
        new BigDecimal("334.40"),
        new BigDecimal("2094.40"),
        0,
        null,
        null,
        null,
        null,
        new Angebotskopf(gueltigBis, titel, beschreibung));
  }

  private static RechnungDruckdaten angebotsdaten(
      final @Nullable LocalDate gueltigBis,
      final String titel,
      final @Nullable String beschreibung) {
    return angebotsdaten(EMPFAENGER, gueltigBis, titel, beschreibung);
  }

  /**
   * Die Zeichen der ersten Seite, wie sie im PDF stehen, je Grundlinie zu einer Zeile gefasst — von
   * oben nach unten, in jeder Zeile von links nach rechts.
   */
  private static List<List<TextPosition>> gedruckteZeilen(final byte[] pdf) throws IOException {
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      final Zeichenleser leser = new Zeichenleser();
      leser.setStartPage(1);
      leser.setEndPage(1);
      leser.getText(dokument);
      final Map<Float, List<TextPosition>> zeilen = new TreeMap<>();
      leser.gelesen.forEach(
          zeichen ->
              zeilen
                  .computeIfAbsent(zeichen.getYDirAdj(), grundlinie -> new ArrayList<>())
                  .add(zeichen));
      return zeilen.values().stream()
          .map(
              zeile ->
                  zeile.stream()
                      .sorted(Comparator.comparingDouble(TextPosition::getXDirAdj))
                      .toList())
          .toList();
    }
  }

  private static String zeilentext(final List<TextPosition> zeile) {
    return zeile.stream().map(TextPosition::getUnicode).collect(Collectors.joining());
  }

  /** Sammelt jedes gezeichnete Zeichen, auch den Leerraum zwischen den Woertern. */
  private static final class Zeichenleser extends PDFTextStripper {

    private final List<TextPosition> gelesen = new ArrayList<>();

    @Override
    protected void processTextPosition(final TextPosition zeichen) {
      gelesen.add(zeichen);
      super.processTextPosition(zeichen);
    }
  }

  /** Die geschaetzte Breite einer Zeile in Groesse 11, nach der Regel der Positionstabelle. */
  @Test
  void setze_givenAngebotskopfMitGueltigBis_thenNenntDasDokumentNummerUndBeideDaten() {
    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(
            angebotsdaten(LocalDate.of(2026, 11, 30), TITEL, "Workshop und Begleitung."));

    // Then — die Ueberschrift an der Stelle des Rechnungstitels, „Gültig bis" eine Zeile
    // darunter, die Anrede um diese Zeile tiefer, Ort und Datum mit dem Angebotsdatum.
    assertThat(text(elemente, "Angebot AN-2026-0007"))
        .extracting(Druckelement.Text::y, Druckelement.Text::schrift)
        .containsExactly(550, Schrift.FETT);
    assertThat(text(elemente, "Gültig bis: 30.11.2026"))
        .extracting(Druckelement.Text::x, Druckelement.Text::y, Druckelement.Text::schrift)
        .containsExactly(71, 537, Schrift.NORMAL);
    assertThat(text(elemente, "Bremen, 02.11.2026").y()).isEqualTo(604);
    assertThat(text(elemente, "Sehr geehrte Damen und Herren,").y()).isEqualTo(510);
    assertThat(inhalte(elemente)).noneMatch(inhalt -> inhalt.startsWith("Rechnung "));
  }

  @Test
  void setze_givenAngebotskopf_thenFolgenTitelFettUndBeschreibungUndDieTabelleDarunter() {
    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(
            angebotsdaten(LocalDate.of(2026, 11, 30), TITEL, "Workshop und Begleitung."));

    // Then — der Titel im Abstand des Einleitungssatzes unter der Anrede, nach einer Leerzeile
    // die Beschreibung, die obere Linie der Tabelle 32 Punkte darunter bei 428.
    assertThat(text(elemente, TITEL))
        .extracting(Druckelement.Text::y, Druckelement.Text::schrift, Druckelement.Text::groesse)
        .containsExactly(486, Schrift.FETT, 11);
    assertThat(text(elemente, "Workshop und Begleitung."))
        .extracting(Druckelement.Text::y, Druckelement.Text::schrift, Druckelement.Text::farbe)
        .containsExactly(460, Schrift.NORMAL, new Farbe(36, 53, 57));
    assertThat(text(elemente, "Anzahl").y()).isEqualTo(415);
  }

  @Test
  void setze_givenAngebotskopfOhneGueltigBis_thenFehltDieZeileUndDieAnredeBleibtOben() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(angebotsdaten(null, TITEL, null));

    // Then — ohne Beschreibung beginnt die Tabelle 32 Punkte unter dem Titel.
    assertThat(inhalte(elemente)).noneMatch(inhalt -> inhalt.startsWith("Gültig bis"));
    assertThat(grundlinien(elemente, "Sehr geehrte Damen und Herren,", TITEL))
        .containsExactly(523, 499);
    assertThat(text(elemente, "Anzahl").y()).isEqualTo(454);
  }

  @Test
  void setze_givenEineLeereBeschreibung_thenStehtSieWieKeine() {
    // When
    final List<Druckelement> leer = Rechnungslayout.setze(angebotsdaten(null, TITEL, " "));
    final List<Druckelement> ohne = Rechnungslayout.setze(angebotsdaten(null, TITEL, null));

    // Then
    assertThat(leer).isEqualTo(ohne);
  }

  @Test
  void setze_givenEineBeschreibungMitZweiAbsaetzenUndLeerzeile_thenStehenBeideOhneErsatzzeichen() {
    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(
            angebotsdaten(null, TITEL, "Erster Absatz.\r\n\r\nZweiter Absatz.\n"));

    // Then — die Leerzeile bleibt eine leere Zeile, kein Steuerzeichen und kein Fragezeichen.
    assertThat(grundlinien(elemente, TITEL, "Erster Absatz.", "Zweiter Absatz."))
        .containsExactly(499, 473, 447);
    assertThat(inhalte(elemente))
        .noneMatch(inhalt -> inhalt.contains("?"))
        .noneMatch(inhalt -> inhalt.codePoints().anyMatch(Character::isISOControl));
  }

  @Test
  void setze_givenEinenTitelMit200Zeichen_thenStehtJedeZeileImSatzspiegel() {
    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(angebotsdaten(null, LANGER_TITEL, null));

    // Then — der Titel bricht in fetten Zeilen um, keine reicht ueber die Tabellenkante 503.
    final List<Druckelement.Text> titelzeilen =
        texte(elemente).stream().filter(gesetzt -> gesetzt.text().startsWith("Beratung")).toList();
    assertThat(titelzeilen)
        .hasSizeGreaterThan(1)
        .allMatch(zeile -> zeile.schrift() == Schrift.FETT);
    assertThat(titelzeilen)
        .allSatisfy(
            zeile -> assertThat(zeile.x() + Druckbreite.punkte(zeile)).isLessThanOrEqualTo(503));
    assertThat(String.join(" ", titelzeilen.stream().map(Druckelement.Text::text).toList()))
        .isEqualTo(LANGER_TITEL);
  }

  @Test
  void drucke_givenEinenTitelMit200Zeichen_thenStehtJedesGedruckteZeichenImSatzspiegel()
      throws IOException {
    // Given — der gesetzte Titel, gedruckt vom echten Drucker mit den eingebetteten Schriften.
    final byte[] pdf =
        EchterDrucker.pdfBox()
            .drucke(Rechnungslayout.setze(angebotsdaten(null, LANGER_TITEL, null)), null);

    // When — die Zeichen, wie ein Aussenstehender sie aus dem PDF liest, je Grundlinie eine Zeile;
    // weder der Satz noch seine Tabelle der Zeichenbreiten rechnet hier mit (Issue #625).
    final List<List<TextPosition>> titelzeilen =
        gedruckteZeilen(pdf).stream()
            .filter(zeile -> zeilentext(zeile).startsWith("Beratung"))
            .toList();

    // Then — mehrere Zeilen, zusammen genau der Titel, und jedes Zeichen steht zwischen der linken
    // Kante 71 und der Tabellenkante 503.
    assertThat(titelzeilen).hasSizeGreaterThan(1);
    assertThat(String.join(" ", titelzeilen.stream().map(RechnungslayoutTest::zeilentext).toList()))
        .isEqualTo(LANGER_TITEL);
    assertThat(titelzeilen.stream().flatMap(List::stream).toList())
        .allSatisfy(
            zeichen -> {
              assertThat(zeichen.getXDirAdj()).isGreaterThanOrEqualTo(71f);
              assertThat(zeichen.getXDirAdj() + zeichen.getWidthDirAdj()).isLessThanOrEqualTo(503f);
            });
  }

  @Test
  void setze_givenEinenTitelAusBreitenZeichen_thenReichtKeineZeileUeberDieTabellenkante() {
    // Given — der Fund aus Issue #623: 71 „W“ standen fett auf einer Zeile von rund 737 Punkten.
    final String titel = "W".repeat(71);

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(angebotsdaten(null, titel, "W".repeat(71)));

    // Then — Titel und Beschreibung, gemessen mit der Schrift, die der Drucker einbettet.
    final List<Druckelement.Text> zeilen =
        texte(elemente).stream().filter(gesetzt -> gesetzt.text().startsWith("W")).toList();
    assertThat(zeilen).hasSize(4);
    assertThat(zeilen)
        .allSatisfy(
            zeile -> assertThat(zeile.x() + Druckbreite.punkte(zeile)).isLessThanOrEqualTo(503));
    assertThat(zeilen)
        .extracting(Druckelement.Text::schrift)
        .containsExactly(Schrift.FETT, Schrift.FETT, Schrift.NORMAL, Schrift.NORMAL);
  }

  @Test
  void setze_givenEinenLangenTitel_thenRueckenDieFolgendenBloeckeUmSeineZeilen() {
    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(angebotsdaten(null, LANGER_TITEL, null));

    // Then — drei Zeilen Titel ab 499: die Tabelle beginnt zwei Zeilen tiefer als bei einem
    // einzeiligen.
    assertThat(text(elemente, "Anzahl").y()).isEqualTo(454 - 2 * 13);
  }

  @Test
  void setze_givenAngebotskopf_thenWederEinleitungssatzNochZahlungszielAberGrussUndName() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(angebotsdaten(null, TITEL, null));

    // Then
    assertThat(inhalte(elemente))
        .noneMatch(inhalt -> inhalt.startsWith("Für meine Leistungen"))
        .noneMatch(inhalt -> inhalt.startsWith("Bitte überweisen"))
        .containsSubsequence("Gesamtbetrag brutto", "Mit freundlichen Grüßen", "Max Mustermann");
    assertThat(text(elemente, "Mit freundlichen Grüßen").y() - 16)
        .isEqualTo(
            text(
                    elemente,
                    gesetzt -> gesetzt.text().equals("Max Mustermann") && gesetzt.groesse() == 11)
                .y());
  }

  @Test
  void setze_givenEineBeschreibungUeberDieErsteSeite_thenBeginntDieTabelleUnterIhrAufSeiteZwei() {
    // Given — vierzig Absaetze
    final String beschreibung =
        String.join(
            "\n", IntStream.rangeClosed(1, 40).mapToObj(nummer -> "Absatz " + nummer).toList());

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(angebotsdaten(null, TITEL, beschreibung));

    // Then — Seite zwei beginnt mit dem Randstreifen, die Tabelle steht unter dem letzten Absatz.
    assertThat(text(elemente, "Absatz 1").seite()).isEqualTo(1);
    assertThat(text(elemente, "Absatz 40").seite()).isEqualTo(2);
    assertThat(elemente)
        .filteredOn(element -> element.seite() == 2)
        .first()
        .isInstanceOf(Druckelement.Flaeche.class);
    assertThat(text(elemente, "Anzahl")).extracting(Druckelement.Text::seite).isEqualTo(2);
    assertThat(text(elemente, "Anzahl").y()).isLessThan(text(elemente, "Absatz 40").y());
  }

  @Test
  void setze_givenAngebotskopfUndAnsprechpartner_thenStehtZHdUnterDerFirma() {
    // Given
    final Belegempfaenger mitPerson =
        new Belegempfaenger(
            "Franz Mustermann GmbH",
            new Anschrift("Muster-Str. 24", "28217", "Bremen", null),
            "Frau Anna Huber",
            null);

    // When
    final List<Druckelement> elemente =
        Rechnungslayout.setze(angebotsdaten(mitPerson, null, TITEL, null));

    // Then
    assertThat(
            grundlinien(
                elemente, "Franz Mustermann GmbH", "z. Hd. Frau Anna Huber", "Muster-Str. 24"))
        .containsExactly(639, 626, 613);
  }

  // --- Die Zahlungserinnerung (Plan #597, E5, E6, E9; #511, Kriterien 3, 4 und 6) ---

  private static final Erinnerungsbezug ERINNERUNG =
      Erinnerungsbezug.von(
          "RE-2026-0042",
          LocalDate.of(2026, 10, 1),
          LocalDate.of(2026, 10, 15),
          new BigDecimal("1190.00"),
          LocalDate.of(2026, 11, 18));

  /** Die Zahlungserinnerung vom 18.11.2026 zur Rechnung RE-2026-0042. */
  private static RechnungDruckdaten erinnerungsdaten() {
    return RechnungDruckdaten.zahlungserinnerung(
        ABSENDER, EMPFAENGER, LocalDate.of(2026, 11, 18), ERINNERUNG);
  }

  /** Die Zeilen zwischen Anrede und Gruss: der umbrochene Text der Erinnerung. */
  private static List<Druckelement.Text> erinnerungszeilen(final List<Druckelement> elemente) {
    final List<Druckelement.Text> texte = texte(elemente);
    final List<String> inhalte = inhalte(elemente);
    return texte.subList(
        inhalte.indexOf("Sehr geehrte Damen und Herren,") + 1,
        inhalte.indexOf("Mit freundlichen Grüßen"));
  }

  @Test
  void setze_givenEineErinnerung_thenStehenTitelAnredeTextGrussUndNameUntereinander() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(erinnerungsdaten());

    // Then — Titel an der Stelle des Rechnungstitels, Ort und Datum mit dem Datum der Erinnerung,
    // der Text ab der Zeile des Einleitungssatzes, der Gruss im Abstand des Zahlungsziels unter
    // seiner letzten Zeile, der Name darunter.
    assertThat(text(elemente, "Zahlungserinnerung"))
        .extracting(Druckelement.Text::x, Druckelement.Text::y, Druckelement.Text::schrift)
        .containsExactly(71, 550, Schrift.FETT);
    assertThat(text(elemente, "Bremen, 18.11.2026").y()).isEqualTo(604);
    assertThat(text(elemente, "Sehr geehrte Damen und Herren,").y()).isEqualTo(523);
    final List<Druckelement.Text> zeilen = erinnerungszeilen(elemente);
    assertThat(zeilen).hasSizeGreaterThan(1);
    assertThat(zeilen)
        .extracting(Druckelement.Text::y)
        .containsExactlyElementsOf(
            IntStream.range(0, zeilen.size()).mapToObj(stelle -> 499 - 13 * stelle).toList());
    final int gruss = text(elemente, "Mit freundlichen Grüßen").y();
    assertThat(gruss).isEqualTo(zeilen.getLast().y() - 42);
    assertThat(
            text(
                    elemente,
                    gesetzt -> gesetzt.text().equals("Max Mustermann") && gesetzt.groesse() == 11)
                .y())
        .isEqualTo(gruss - 16);
  }

  @Test
  void setze_givenEineErinnerung_thenStehtDerTextVollstaendigUndJedeZeileImSatzspiegel() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(erinnerungsdaten());

    // Then — gemessen mit der Schrift, die der Drucker einbettet, zwischen 71 und der Kante 503.
    final List<Druckelement.Text> zeilen = erinnerungszeilen(elemente);
    assertThat(String.join(" ", zeilen.stream().map(Druckelement.Text::text).toList()))
        .isEqualTo(Belegschreibweisen.erinnerungstext(ERINNERUNG));
    assertThat(zeilen)
        .allSatisfy(
            zeile -> {
              assertThat(zeile.x()).isEqualTo(71);
              assertThat(zeile.schrift()).isEqualTo(Schrift.NORMAL);
              assertThat(zeile.x() + Druckbreite.punkte(zeile)).isLessThanOrEqualTo(503);
            });
  }

  @Test
  void drucke_givenEineErinnerung_thenNenntDerExtrahierteTextTitelUndDenGanzenText()
      throws IOException {
    // Given
    final byte[] pdf =
        EchterDrucker.pdfBox().drucke(Rechnungslayout.setze(erinnerungsdaten()), null);

    // When — der Text, wie ein Aussenstehender ihn aus dem PDF liest.
    final String gelesen;
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      gelesen = new PDFTextStripper().getText(dokument).replaceAll("\\s+", " ");
    }

    // Then
    assertThat(gelesen)
        .contains("Zahlungserinnerung")
        .contains(Belegschreibweisen.erinnerungstext(ERINNERUNG))
        .contains("Sehr geehrte Damen und Herren,")
        .contains("Mit freundlichen Grüßen");
  }

  @Test
  void setze_givenEineErinnerung_thenWederTabelleNochSummenNochEinleitungNochZahlungsziel() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(erinnerungsdaten());

    // Then — nur die Linien von Kopf, Absenderzeile und Fuss; keine Zeile der Tabelle.
    assertThat(inhalte(elemente))
        .noneMatch(inhalt -> inhalt.startsWith("Rechnung "))
        .noneMatch(inhalt -> inhalt.equals("Anzahl") || inhalt.equals("Position"))
        .noneMatch(inhalt -> inhalt.startsWith("Gesamtbetrag"))
        .noneMatch(inhalt -> inhalt.contains("Mehrwertsteuer"))
        .noneMatch(inhalt -> inhalt.startsWith("Für meine Leistungen"))
        .noneMatch(inhalt -> inhalt.startsWith("Bitte überweisen Sie den Betrag innerhalb"))
        .noneMatch(inhalt -> inhalt.equals("Bitte überweisen Sie den Betrag sofort"));
    assertThat(linien(elemente)).extracting(Druckelement.Linie::vonY).containsExactly(686, 656, 69);
    assertThat(seiten(elemente)).containsExactly(1);
  }

  @Test
  void setze_givenEineErinnerung_thenTraegtDerFussSteuerUndBankzeileUndDerTextKeineIban() {
    // When
    final List<Druckelement> elemente = Rechnungslayout.setze(erinnerungsdaten());

    // Then — die Bankverbindung steht allein im Fuss unter seiner Linie bei 69.
    assertThat(inhalte(elemente))
        .contains(
            "USt-IdNr. DE 01010101010",
            "Bankverbindung: MLP Bank Heidelberg · IBAN DE00 xxxx xxxx xxxx xxxx xx");
    assertThat(texte(elemente))
        .filteredOn(gesetzt -> gesetzt.text().contains("IBAN"))
        .isNotEmpty()
        .allSatisfy(gesetzt -> assertThat(gesetzt.y()).isLessThan(69));
  }

  @Test
  void setze_givenEineErinnerung_thenStehenAbsenderzeileUndEmpfaengerWieAufDerRechnung() {
    // When
    final List<Druckelement> erinnerung = Rechnungslayout.setze(erinnerungsdaten());
    final List<Druckelement> rechnung = Rechnungslayout.setze(vorlageDaten());

    // Then — Kopf, Absenderzeile und Anschrift ueber dem Titel stehen gleich; nur Ort und Datum
    // bei 604 tragen das Datum der Erinnerung.
    final Predicate<Druckelement.Text> ueberDemTitel =
        gesetzt -> gesetzt.y() > 550 && gesetzt.y() != 604;
    assertThat(texte(erinnerung).stream().filter(ueberDemTitel).toList())
        .isNotEmpty()
        .isEqualTo(texte(rechnung).stream().filter(ueberDemTitel).toList());
  }
}
