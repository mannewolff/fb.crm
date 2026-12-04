package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.common.Iban;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Kaeufer;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Position;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Verkaeufer;
import org.mwolff.fbcrm.rechnung.application.RechnungDruckdaten.Druckposition;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Die Uebersetzung einer gestellten Rechnung in das, was auf ihrem Beleg steht (Plan #169, E7,
 * E10).
 *
 * <p>Gegenstand ist, dass jede Angabe des Dokuments aus der <b>festgeschriebenen</b> Rechnung kommt
 * und nicht aus den Einstellungen von jetzt: der Steuersatz, das Zahlungsziel und die beiden Kopien
 * von Empfaenger und Absender (#160, Kriterium 14). Netto, Steuer und Brutto rechnet die Rechnung;
 * sie gehen als fertige Zahlen hinein, damit auf dem Beleg die Zahl steht, mit der gerechnet wurde.
 *
 * <p>Dasselbe gilt fuer die Daten der E-Rechnung (Plan #461, E19): Sie entstehen aus derselben
 * festgeschriebenen Rechnung, mit der Faelligkeit als Datum und dem gedruckten Zahlungssatz (E8).
 *
 * <p>Die Stornorechnung bekommt ihre Ursprungsrechnung mit (Plan #514, E8): Aus ihr entsteht der
 * {@link Stornobezug}, und ihre E-Rechnung traegt weder Faelligkeit noch Zahlungsbedingung (E7).
 */
class RechnungsbelegTest {

  private static final Instant GESTELLT_AM = Instant.parse("2026-09-30T10:00:00Z");
  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 9, 30);
  private static final BigDecimal SIEBEN = new BigDecimal("7.00");

  private static final Belegempfaenger EMPFAENGER =
      new Belegempfaenger(
          "Adler AG", new Anschrift("Hauptstrasse 1", "28195", "Bremen", "DE"), null, null);

  private static final Belegabsender ABSENDER =
      new Belegabsender(
          "Manfred Wolff",
          "Softwarearchitekt",
          new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
          "post@example.org",
          "0421 123456",
          "75/123/45678",
          "DE123456789",
          "DE02 1203 0000 0000 2020 51",
          "https://example.org",
          null,
          null,
          null);

  /** Der Kunde einer Rechnung, die als E-Rechnung gestellt wird: mit Laenderkuerzel. */
  private static final Belegempfaenger EMPFAENGER_MIT_LAND =
      new Belegempfaenger(
          "Adler AG",
          new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Deutschland"),
          "Frau Adler",
          "DE");

  /** Die eigenen Angaben mit den Bankfeldern, die eine E-Rechnung braucht. */
  private static final Belegabsender ABSENDER_MIT_BANK =
      new Belegabsender(
          "Manfred Wolff",
          "Softwarearchitekt",
          new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
          "post@example.org",
          "0421 123456",
          "75/123/45678",
          "DE123456789",
          null,
          "https://example.org",
          "DE89370400440532013000",
          "COBADEFFXXX",
          "Manfred Wolff Beratung");

  private static Rechnung gestellt() {
    return gestellt(14, EMPFAENGER, ABSENDER);
  }

  private static Rechnung gestellt(
      final int zahlungszielTage, final Belegempfaenger empfaenger, final Belegabsender absender) {
    return Rechnungsdoppel.entwurf(
            2L, List.of(Rechnungsdoppel.beratung("80.00"), Rechnungsdoppel.pauschale("1")))
        .gestellt("0001-2026", SIEBEN, zahlungszielTage, empfaenger, absender, GESTELLT_AM);
  }

  private static ERechnungsdaten erechnungsdaten(final int zahlungszielTage) {
    return Rechnungsbeleg.erechnungsdaten(
        gestellt(zahlungszielTage, EMPFAENGER_MIT_LAND, ABSENDER_MIT_BANK), null);
  }

  /** Das Datum der Stornorechnung, einen Monat nach der Ursprungsrechnung. */
  private static final LocalDate STORNODATUM = LocalDate.of(2026, 10, 30);

  /** Die Stornorechnung zur gestellten Rechnung, als E-Rechnung mit Land und Bankfeldern. */
  private static Rechnung stornorechnung(final Rechnung ursprung) {
    return Rechnung.stornorechnungZu(
        ursprung,
        "0002-2026",
        STORNODATUM,
        EMPFAENGER_MIT_LAND,
        ABSENDER_MIT_BANK,
        Instant.parse("2026-10-30T09:00:00Z"));
  }

  @Test
  void druckdaten_thenEveryAngabeComesFromTheFrozenRechnung() {
    // When
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(gestellt(), null);

    // Then
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.nummer()).isEqualTo("0001-2026"),
            beleg -> assertThat(beleg.rechnungDatum()).isEqualTo(RECHNUNGSDATUM),
            beleg -> assertThat(beleg.leistungszeitraum()).isEqualTo(Rechnungsdoppel.ZEITRAUM),
            beleg -> assertThat(beleg.empfaenger()).isEqualTo(EMPFAENGER),
            beleg -> assertThat(beleg.absender()).isEqualTo(ABSENDER),
            beleg -> assertThat(beleg.zahlungszielTage()).isEqualTo(14));
  }

  @Test
  void druckdaten_thenTheSummenAreTheOnesTheRechnungCalculated() {
    // When — 80 Stunden zu 100,00 € und eine Pauschale zu 1.200,00 €, 7 Prozent.
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(gestellt(), null);

    // Then
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.netto()).isEqualByComparingTo("9200.00"),
            beleg -> assertThat(beleg.steuersatz()).isEqualByComparingTo(SIEBEN),
            beleg -> assertThat(beleg.steuer()).isEqualByComparingTo("644.00"),
            beleg -> assertThat(beleg.brutto()).isEqualByComparingTo("9844.00"));
  }

  @Test
  void druckdaten_thenEveryPositionBecomesAZeileInItsOrder() {
    // When
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(gestellt(), null);

    // Then — der Gesamtpreis ist der gerundete Betrag der Position und nichts Nachgerechnetes.
    assertThat(daten.positionen())
        .extracting(
            Druckposition::anzahl,
            Druckposition::einheit,
            Druckposition::text,
            Druckposition::einzelpreis,
            Druckposition::gesamtpreis)
        .containsExactly(
            tuple(
                new BigDecimal("80.00"),
                Einheit.STUNDE,
                "Beratung",
                new BigDecimal("100.00"),
                new BigDecimal("8000.00")),
            tuple(
                new BigDecimal("1"),
                Einheit.PAUSCHAL,
                "Schulungstag",
                new BigDecimal("1200.00"),
                new BigDecimal("1200.00")));
  }

  @Test
  void erechnungsdaten_thenEveryAngabeComesFromTheFrozenRechnung() {
    // When
    final ERechnungsdaten daten = erechnungsdaten(14);

    // Then
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.nummer()).isEqualTo("0001-2026"),
            beleg -> assertThat(beleg.rechnungDatum()).isEqualTo(RECHNUNGSDATUM),
            beleg -> assertThat(beleg.leistungszeitraum()).isEqualTo(Rechnungsdoppel.ZEITRAUM));
  }

  @Test
  void erechnungsdaten_thenTheVerkaeuferIsTheCopyOfTheEigenenAngaben() {
    // When
    final Verkaeufer verkaeufer = erechnungsdaten(14).verkaeufer();

    // Then — die IBAN in der elektronischen Form, wie sie in der Kopie steht.
    assertThat(verkaeufer)
        .isEqualTo(
            new Verkaeufer(
                "Manfred Wolff",
                new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
                "75/123/45678",
                "DE123456789",
                new Iban("DE89370400440532013000"),
                "COBADEFFXXX",
                "Manfred Wolff Beratung"));
  }

  @Test
  void erechnungsdaten_thenTheKaeuferCarriesTheLandKuerzelOfTheCopy() {
    // When
    final Kaeufer kaeufer = erechnungsdaten(14).kaeufer();

    // Then
    assertThat(kaeufer)
        .isEqualTo(
            new Kaeufer(
                "Adler AG",
                new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Deutschland"),
                "DE",
                null));
  }

  @Test
  void erechnungsdaten_thenTheFaelligkeitIsTheRechnungsdatumPlusTheZahlungsziel() {
    // When
    final ERechnungsdaten daten = erechnungsdaten(14);

    // Then — die Zahlungsbedingung ist der Satz, der gedruckt wird (E8).
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.faelligkeit()).isEqualTo(LocalDate.of(2026, 10, 14)),
            beleg ->
                assertThat(beleg.zahlungsbedingung())
                    .isEqualTo("Bitte überweisen Sie den Betrag innerhalb von 14 Tagen"));
  }

  @Test
  void erechnungsdaten_whenSofortFaellig_thenTheFaelligkeitIsTheRechnungsdatum() {
    // When
    final ERechnungsdaten daten = erechnungsdaten(0);

    // Then
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.faelligkeit()).isEqualTo(RECHNUNGSDATUM),
            beleg ->
                assertThat(beleg.zahlungsbedingung())
                    .isEqualTo("Bitte überweisen Sie den Betrag sofort"));
  }

  @Test
  void erechnungsdaten_thenTheSummenAreTheOnesTheRechnungCalculated() {
    // When — 80 Stunden zu 100,00 € und eine Pauschale zu 1.200,00 €, 7 Prozent.
    final ERechnungsdaten daten = erechnungsdaten(14);

    // Then
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.netto()).isEqualByComparingTo("9200.00"),
            beleg -> assertThat(beleg.steuersatz()).isEqualByComparingTo(SIEBEN),
            beleg -> assertThat(beleg.steuer()).isEqualByComparingTo("644.00"),
            beleg -> assertThat(beleg.brutto()).isEqualByComparingTo("9844.00"));
  }

  @Test
  void erechnungsdaten_thenEveryPositionIsCarriedOverInItsOrder() {
    // When
    final ERechnungsdaten daten = erechnungsdaten(14);

    // Then
    assertThat(daten.positionen())
        .containsExactly(
            new Position(
                "Beratung",
                new BigDecimal("80.00"),
                Einheit.STUNDE,
                new BigDecimal("100.00"),
                new BigDecimal("8000.00")),
            new Position(
                "Schulungstag",
                new BigDecimal("1"),
                Einheit.PAUSCHAL,
                new BigDecimal("1200.00"),
                new BigDecimal("1200.00")));
  }

  @Test
  void druckdaten_withoutUrsprung_thenThereIsNoStornobezug() {
    // When
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(gestellt(), null);

    // Then — eine gewoehnliche Rechnung bleibt, wie sie war.
    assertThat(daten.stornobezug()).isNull();
  }

  @Test
  void druckdaten_givenAUrsprung_thenTheStornobezugNamesItsNummerAndDatum() {
    // Given
    final Rechnung ursprung = gestellt();
    final Rechnung storno = stornorechnung(ursprung);

    // When
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(storno, ursprung);

    // Then — Nummer und Datum der Stornorechnung sind ihre eigenen, der Bezug der des Ursprungs.
    assertThat(storno.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(daten)
        .satisfies(
            beleg ->
                assertThat(beleg.stornobezug())
                    .isEqualTo(new Stornobezug("0001-2026", RECHNUNGSDATUM)),
            beleg -> assertThat(beleg.nummer()).isEqualTo("0002-2026"),
            beleg -> assertThat(beleg.rechnungDatum()).isEqualTo(STORNODATUM));
  }

  @Test
  void druckdaten_givenAStornorechnung_thenMengenAndBetraegeAreNegativeAndThePreisPositive() {
    // Given
    final Rechnung ursprung = gestellt();

    // When
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(stornorechnung(ursprung), ursprung);

    // Then — das Vorzeichen setzt die Domaene; der Beleg traegt es nur weiter.
    assertThat(daten.positionen())
        .extracting(Druckposition::anzahl, Druckposition::einzelpreis, Druckposition::gesamtpreis)
        .containsExactly(
            tuple(new BigDecimal("-80.00"), new BigDecimal("100.00"), new BigDecimal("-8000.00")),
            tuple(new BigDecimal("-1"), new BigDecimal("1200.00"), new BigDecimal("-1200.00")));
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.netto()).isEqualByComparingTo("-9200.00"),
            beleg -> assertThat(beleg.steuer()).isEqualByComparingTo("-644.00"),
            beleg -> assertThat(beleg.brutto()).isEqualByComparingTo("-9844.00"));
  }

  @Test
  void erechnungsdaten_withoutUrsprung_thenThereIsNoStornobezug() {
    // When
    final ERechnungsdaten daten = erechnungsdaten(14);

    // Then
    assertThat(daten.stornobezug()).isNull();
  }

  @Test
  void erechnungsdaten_givenAUrsprung_thenStornobezugAndNeitherFaelligkeitNorZahlungsbedingung() {
    // Given
    final Rechnung ursprung = gestellt(14, EMPFAENGER_MIT_LAND, ABSENDER_MIT_BANK);

    // When
    final ERechnungsdaten daten =
        Rechnungsbeleg.erechnungsdaten(stornorechnung(ursprung), ursprung);

    // Then — eine Stornorechnung hat nichts zu zahlen (Plan #514, E7).
    assertThat(daten)
        .satisfies(
            beleg ->
                assertThat(beleg.stornobezug())
                    .isEqualTo(new Stornobezug("0001-2026", RECHNUNGSDATUM)),
            beleg -> assertThat(beleg.nummer()).isEqualTo("0002-2026"),
            beleg -> assertThat(beleg.faelligkeit()).isNull(),
            beleg -> assertThat(beleg.zahlungsbedingung()).isNull(),
            beleg -> assertThat(beleg.brutto()).isEqualByComparingTo("-9844.00"));
  }

  // --- Rechnung ohne Mehrwertsteuer (Plan #544, E15; #542, Kriterien 3, 4 und 12) ---

  /** Ein Kunde in Oesterreich mit seiner USt-IdNr. in der Kopie. */
  private static final Belegempfaenger EMPFAENGER_IN_OESTERREICH =
      new Belegempfaenger(
          "Alpen GmbH",
          new Anschrift("Ringstrasse 1", "1010", "Wien", "Österreich"),
          null,
          "AT",
          "ATU12345678");

  /** Eine Rechnung, die mit diesem Grund — oder ohne, bei {@code null} — gestellt ist. */
  private static Rechnung gestelltMit(final @Nullable Steuerbefreiung grund) {
    return gestelltMit(grund, ABSENDER);
  }

  private static Rechnung gestelltMit(
      final @Nullable Steuerbefreiung grund, final Belegabsender absender) {
    // Der Grund als wirksamer Wert beim Stellen: so auch die nicht waehlbare Betriebsart (#608,
    // E2).
    return Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("80.00")))
        .geaendert(RECHNUNGSDATUM, null, List.of(Rechnungsdoppel.beratung("80.00")), GESTELLT_AM)
        .gestellt("0001-2026", SIEBEN, 14, EMPFAENGER_IN_OESTERREICH, absender, GESTELLT_AM, grund);
  }

  @Test
  void druckdaten_withoutSteuerbefreiung_thenNeitherHinweisNorUmsatzsteuerIds() {
    // When — auch wenn beide Kopien eine USt-IdNr. tragen.
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(gestelltMit(null), null);

    // Then
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.steuerhinweis()).isNull(),
            beleg -> assertThat(beleg.kundenUmsatzsteuerId()).isNull(),
            beleg -> assertThat(beleg.eigeneUmsatzsteuerIdBeimHinweis()).isNull());
  }

  @Test
  void druckdaten_givenGeschaeftskundeEu_thenHinweisAndBothUmsatzsteuerIds() {
    // When
    final RechnungDruckdaten daten =
        Rechnungsbeleg.druckdaten(gestelltMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU), null);

    // Then — der Kunde aus seiner Kopie, die eigene aus den Absenderangaben.
    assertThat(daten)
        .satisfies(
            beleg ->
                assertThat(beleg.steuerhinweis())
                    .isEqualTo("Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)"),
            beleg -> assertThat(beleg.kundenUmsatzsteuerId()).isEqualTo("ATU12345678"),
            beleg -> assertThat(beleg.eigeneUmsatzsteuerIdBeimHinweis()).isEqualTo("DE123456789"));
  }

  @ParameterizedTest
  @EnumSource(
      value = Steuerbefreiung.class,
      names = {"AUSSERHALB_EU", "BILDUNGSLEISTUNG"})
  void druckdaten_givenAnotherGrund_thenTheHinweisButNoUmsatzsteuerIds(
      final Steuerbefreiung grund) {
    // When
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(gestelltMit(grund), null);

    // Then — der Hinweis, den das Stellen festgeschrieben hat.
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.steuerhinweis()).isEqualTo(grund.hinweis()),
            beleg -> assertThat(beleg.kundenUmsatzsteuerId()).isNull(),
            beleg -> assertThat(beleg.eigeneUmsatzsteuerIdBeimHinweis()).isNull());
  }

  @ParameterizedTest
  @EnumSource(Steuerbefreiung.class)
  void erechnungsdaten_givenAGrund_thenGrundHinweisAndTheKaeuferUstIdStandInIt(
      final Steuerbefreiung grund) {
    // When
    final ERechnungsdaten daten =
        Rechnungsbeleg.erechnungsdaten(gestelltMit(grund, ABSENDER_MIT_BANK), null);

    // Then (E10) — welche Kategorie daraus wird, entscheidet der Schreiber.
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.steuerbefreiung()).isEqualTo(grund),
            beleg -> assertThat(beleg.steuerhinweis()).isEqualTo(grund.hinweis()),
            beleg -> assertThat(beleg.kaeufer().umsatzsteuerId()).isEqualTo("ATU12345678"),
            beleg -> assertThat(beleg.steuersatz()).isEqualByComparingTo("0.00"),
            beleg -> assertThat(beleg.steuer()).isEqualByComparingTo("0.00"),
            beleg -> assertThat(beleg.brutto()).isEqualByComparingTo("8000.00"));
  }

  @Test
  void erechnungsdaten_withoutGrund_thenNeitherGrundNorHinweis() {
    // When
    final ERechnungsdaten daten =
        Rechnungsbeleg.erechnungsdaten(gestelltMit(null, ABSENDER_MIT_BANK), null);

    // Then
    assertThat(daten)
        .satisfies(
            beleg -> assertThat(beleg.steuerbefreiung()).isNull(),
            beleg -> assertThat(beleg.steuerhinweis()).isNull(),
            beleg -> assertThat(beleg.steuersatz()).isEqualByComparingTo(SIEBEN));
  }
}
