package org.mwolff.fbcrm.rechnung.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.rechnung.application.RechnungszustandPasstNicht;

/**
 * Die Rechnung als Fachobjekt: ihre Betraege und ihre vier Zustaende.
 *
 * <p>Nichts Gerechnetes wird gespeichert (E5 am Angebot, E3 des Plans #169). {@link
 * Rechnung#netto()} ist die Summe der gerundeten Positionsbetraege, die Steuer entsteht aus dieser
 * Summe und nicht je Position, und das Brutto ist beides zusammen.
 *
 * <p>Unveraenderlich: Jeder Uebergang liefert eine neue Rechnung, und der Zeitpunkt kommt von
 * aussen (CLAUDE-java.md §6.2). Aendern geht nur im Entwurf, gestellt wird nur ein Entwurf, und
 * einen Dokumentschluessel traegt jede gestellte Rechnung — dieselbe Grenze, die der CHECK der
 * Migration in der Datenbank zieht.
 *
 * <p>Nach dem Stellen kommt der Ausgang der Forderung dazu (Issue #253): {@link
 * Rechnung#mitZustand(Rechnungszustand, java.time.LocalDate, java.time.Instant)} kennt genau drei
 * Kanten — von {@code GESTELLT} nach {@code BEZAHLT} oder {@code ABGESCHRIEBEN} und von beiden
 * zurueck. Alles andere wird abgewiesen, und <b>nichts Festgeschriebenes</b> aendert sich dabei:
 * Nummer, Steuersatz, Zahlungsziel, Zeitpunkt des Stellens, Dokument, Kopien und Positionen
 * bleiben, wie sie sind.
 *
 * <p>Mit dem Storno (Plan #514, E1, E10 und E13) kommen zwei Wege dazu: {@link
 * Rechnung#storniert(String, Instant)} fuehrt eine gestellte Rechnung nach {@code STORNIERT}, und
 * {@link Rechnung#stornorechnungZu} baut die Stornorechnung mit negierten Mengen — die einzige
 * Stelle, die das Vorzeichen setzt.
 */
class RechnungTest {

  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 9, 30);
  private static final Instant ANGELEGT = Instant.parse("2026-09-30T08:00:00Z");
  private static final Instant GESTELLT_AM = Instant.parse("2026-10-01T09:15:00Z");
  private static final String ZEITRAUM = "September 2026";
  private static final BigDecimal NEUNZEHN = new BigDecimal("19.00");

  private static final Rechnungsposition BERATUNG =
      new Rechnungsposition(
          7L, "Beratung", new BigDecimal("3.00"), Einheit.STUNDE, new BigDecimal("120.00"));

  private static final Rechnungsposition HALBER_CENT =
      new Rechnungsposition(
          8L, "Konzeption", new BigDecimal("2.50"), Einheit.PERSONENTAG, new BigDecimal("99.99"));

  /* Ergaenzt HALBER_CENT auf 250,50 netto: Die Steuer dazu liegt mit 47,595 genau auf dem halben Cent. */
  private static final Rechnungsposition AUF_DEN_HALBEN_CENT =
      new Rechnungsposition(
          9L, "Reisekosten", new BigDecimal("1.00"), Einheit.PAUSCHAL, new BigDecimal("0.52"));

  private static final Instant STORNIERT_AM = Instant.parse("2026-11-30T10:00:00Z");
  private static final LocalDate STORNODATUM = LocalDate.of(2026, 11, 30);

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

  private static Rechnung entwurf(final List<Rechnungsposition> positionen) {
    return new Rechnung(
        11L,
        3L,
        Rechnungszustand.ENTWURF,
        RECHNUNGSDATUM,
        ZEITRAUM,
        positionen,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  private static Rechnung gestellt() {
    return entwurf(List.of(BERATUNG))
        .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM);
  }

  @Test
  void netto_thenTheSumOfTheRoundedPositionAmounts() {
    // Given — 3 Stunden zu 120,00.
    final Rechnung rechnung = entwurf(List.of(BERATUNG));

    // When / Then
    assertThat(rechnung.netto()).isEqualByComparingTo("360.00").hasScaleOf(2);
  }

  @Test
  void netto_givenNoPositions_thenZero() {
    // Given
    final Rechnung rechnung = entwurf(List.of());

    // When / Then
    assertThat(rechnung.netto()).isEqualByComparingTo("0.00").hasScaleOf(2);
  }

  @Test
  void steuer_given19Percent_thenTheTaxOnTheNetSum() {
    // Given
    final Rechnung rechnung = entwurf(List.of(BERATUNG));

    // When / Then — 360,00 zu 19 Prozent.
    assertThat(rechnung.steuer(NEUNZEHN)).isEqualByComparingTo("68.40").hasScaleOf(2);
  }

  @Test
  void brutto_given19Percent_thenNetPlusTax() {
    // Given
    final Rechnung rechnung = entwurf(List.of(BERATUNG));

    // When / Then
    assertThat(rechnung.brutto(NEUNZEHN)).isEqualByComparingTo("428.40").hasScaleOf(2);
  }

  @Test
  void steuer_givenTwoPositions_thenComputedFromTheNetSumAndNotPerPosition() {
    // Given — zweimal 2,5 mal 99,99: je Position 249,98, zusammen 499,96.
    final Rechnung rechnung = entwurf(List.of(HALBER_CENT, HALBER_CENT));

    // When / Then — 499,96 zu 19 Prozent sind 94,9924 und damit 94,99; je Position gerechnet
    // waeren es zweimal 47,50 und damit 95,00.
    assertThat(rechnung.steuer(NEUNZEHN)).isEqualByComparingTo("94.99");
  }

  @Test
  void netto_givenTwoHalfCentPositions_thenEachAmountIsRoundedBeforeAdding() {
    // Given
    final Rechnung rechnung = entwurf(List.of(HALBER_CENT, HALBER_CENT));

    // When / Then
    assertThat(rechnung.netto()).isEqualByComparingTo("499.96");
  }

  @Test
  void geaendert_givenADraft_thenCarriesTheNewDateTimeframeAndPositions() {
    // Given
    final Rechnung rechnung = entwurf(List.of(BERATUNG));
    final LocalDate neuesDatum = LocalDate.of(2026, 10, 2);
    final Instant zeitpunkt = Instant.parse("2026-10-02T11:00:00Z");

    // When
    final Rechnung geaendert =
        rechnung.geaendert(neuesDatum, "Oktober 2026", List.of(HALBER_CENT), zeitpunkt);

    // Then
    assertThat(geaendert)
        .satisfies(
            neu -> assertThat(neu.rechnungDatum()).isEqualTo(neuesDatum),
            neu -> assertThat(neu.leistungszeitraum()).isEqualTo("Oktober 2026"),
            neu -> assertThat(neu.positionen()).containsExactly(HALBER_CENT),
            neu -> assertThat(neu.updatedAt()).isEqualTo(zeitpunkt),
            neu -> assertThat(neu.createdAt()).isEqualTo(ANGELEGT),
            neu -> assertThat(neu.zustand()).isEqualTo(Rechnungszustand.ENTWURF));
  }

  @Test
  void geaendert_givenAnIssuedRechnung_thenRejected() {
    // Given
    final Rechnung rechnung = gestellt();

    final List<Rechnungsposition> positionen = List.of(HALBER_CENT);

    // When / Then
    assertThatThrownBy(() -> rechnung.geaendert(RECHNUNGSDATUM, ZEITRAUM, positionen, GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void gestellt_thenLeavesPositionsAndDateUntouched() {
    // Given
    final Rechnung rechnung = entwurf(List.of(BERATUNG, HALBER_CENT));

    // When
    final Rechnung neu =
        rechnung.gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM);

    // Then
    assertThat(neu)
        .satisfies(
            gestellt -> assertThat(gestellt.positionen()).containsExactly(BERATUNG, HALBER_CENT),
            gestellt -> assertThat(gestellt.rechnungDatum()).isEqualTo(RECHNUNGSDATUM),
            gestellt -> assertThat(gestellt.leistungszeitraum()).isEqualTo(ZEITRAUM),
            gestellt -> assertThat(gestellt.id()).isEqualTo(11L),
            gestellt -> assertThat(gestellt.angebotId()).isEqualTo(3L),
            gestellt -> assertThat(gestellt.createdAt()).isEqualTo(ANGELEGT));
  }

  @Test
  void gestellt_thenCarriesNumberTaxRatePaymentTermCopiesAndMoment() {
    // When
    final Rechnung neu = gestellt();

    // Then
    assertThat(neu)
        .satisfies(
            r -> assertThat(r.zustand()).isEqualTo(Rechnungszustand.GESTELLT),
            r -> assertThat(r.nummer()).isEqualTo("R26-0004"),
            r -> assertThat(r.steuersatz()).isEqualByComparingTo(NEUNZEHN),
            r -> assertThat(r.zahlungszielTage()).isEqualTo(10),
            r -> assertThat(r.gestelltAm()).isEqualTo(GESTELLT_AM),
            r -> assertThat(r.updatedAt()).isEqualTo(GESTELLT_AM),
            r -> assertThat(r.empfaenger()).isEqualTo(EMPFAENGER),
            r -> assertThat(r.absender()).isEqualTo(ABSENDER),
            r -> assertThat(r.pdfSchluessel()).isNull());
  }

  @Test
  void gestellt_givenAnAlreadyIssuedRechnung_thenRejected() {
    // Given — eine zweite Nummer auf derselben Rechnung waere ein Loch im Nummernkreis.
    final Rechnung rechnung = gestellt();

    // When / Then
    assertThatThrownBy(
            () -> rechnung.gestellt("R26-0005", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitDokument_givenAnIssuedRechnung_thenCarriesTheKeyAndKeepsTheRest() {
    // Given
    final Rechnung rechnung = gestellt();

    // When
    final Rechnung mitPdf = rechnung.mitDokument("rechnung/11/abc.pdf");

    // Then
    assertThat(mitPdf)
        .satisfies(
            r -> assertThat(r.pdfSchluessel()).isEqualTo("rechnung/11/abc.pdf"),
            r -> assertThat(r.nummer()).isEqualTo("R26-0004"),
            r -> assertThat(r.zustand()).isEqualTo(Rechnungszustand.GESTELLT),
            r -> assertThat(r.gestelltAm()).isEqualTo(GESTELLT_AM),
            r -> assertThat(r.steuersatz()).isEqualByComparingTo(NEUNZEHN),
            r -> assertThat(r.zahlungszielTage()).isEqualTo(10),
            r -> assertThat(r.empfaenger()).isEqualTo(EMPFAENGER),
            r -> assertThat(r.absender()).isEqualTo(ABSENDER),
            r -> assertThat(r.positionen()).containsExactly(BERATUNG),
            r -> assertThat(r.leistungszeitraum()).isEqualTo(ZEITRAUM),
            r -> assertThat(r.createdAt()).isEqualTo(ANGELEGT),
            r -> assertThat(r.updatedAt()).isEqualTo(GESTELLT_AM));
  }

  @Test
  void mitDokument_givenADraft_thenRejected() {
    // Given — ein Entwurf traegt kein Dokument; das haelt auch der CHECK der Migration.
    final Rechnung rechnung = entwurf(List.of(BERATUNG));

    // When / Then
    assertThatThrownBy(() -> rechnung.mitDokument("rechnung/11/abc.pdf"))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void positionen_whenTheCallerChangesItsListAfterwards_thenTheRechnungIsUnaffected() {
    // Given
    final List<Rechnungsposition> eingereicht = new java.util.ArrayList<>(List.of(BERATUNG));
    final Rechnung rechnung = entwurf(eingereicht);

    // When
    eingereicht.add(HALBER_CENT);

    // Then
    assertThat(rechnung.positionen()).containsExactly(BERATUNG);
  }

  @Test
  void mitZustand_givenAGestellteRechnung_thenBecomesBezahltAndKeepsEverythingFixed() {
    // Given
    final Rechnung rechnung = gestellt().mitDokument("rechnung/11/abc.pdf");
    final Instant bezahltAm = Instant.parse("2026-10-20T07:00:00Z");

    // When
    final Rechnung bezahlt =
        rechnung.mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), bezahltAm);

    // Then — der Zustand sagt nur, wie die Forderung ausgegangen ist.
    assertThat(bezahlt)
        .satisfies(
            r -> assertThat(r.zustand()).isEqualTo(Rechnungszustand.BEZAHLT),
            r -> assertThat(r.nummer()).isEqualTo("R26-0004"),
            r -> assertThat(r.steuersatz()).isEqualByComparingTo(NEUNZEHN),
            r -> assertThat(r.zahlungszielTage()).isEqualTo(10),
            r -> assertThat(r.gestelltAm()).isEqualTo(GESTELLT_AM),
            r -> assertThat(r.pdfSchluessel()).isEqualTo("rechnung/11/abc.pdf"),
            r -> assertThat(r.empfaenger()).isEqualTo(EMPFAENGER),
            r -> assertThat(r.absender()).isEqualTo(ABSENDER),
            r -> assertThat(r.positionen()).containsExactly(BERATUNG),
            r -> assertThat(r.rechnungDatum()).isEqualTo(RECHNUNGSDATUM),
            r -> assertThat(r.leistungszeitraum()).isEqualTo(ZEITRAUM),
            r -> assertThat(r.id()).isEqualTo(11L),
            r -> assertThat(r.createdAt()).isEqualTo(ANGELEGT),
            r -> assertThat(r.updatedAt()).isEqualTo(bezahltAm),
            r -> assertThat(r.bezahltAm()).isEqualTo(LocalDate.of(2026, 10, 12)));
  }

  @Test
  void mitZustand_givenAGestellteRechnung_thenBecomesAbgeschrieben() {
    // Given — Insolvenz ist der Grund, nicht ein eigener Zustand (Issue #253).
    final Rechnung rechnung = gestellt();

    // When
    final Rechnung abgeschrieben =
        rechnung.mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, GESTELLT_AM);

    // Then
    assertThat(abgeschrieben.zustand()).isEqualTo(Rechnungszustand.ABGESCHRIEBEN);
  }

  @Test
  void mitZustand_givenABezahlteRechnung_thenBackToGestellt() {
    // Given — ein Fehlklick darf nicht dauerhaft falsch stehen bleiben.
    final Rechnung rechnung =
        gestellt().mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM);

    // When
    final Rechnung zurueck = rechnung.mitZustand(Rechnungszustand.GESTELLT, null, GESTELLT_AM);

    // Then
    assertThat(zurueck.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
  }

  @Test
  void mitZustand_givenAnAbgeschriebeneRechnung_thenBackToGestellt() {
    // Given
    final Rechnung rechnung =
        gestellt().mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, GESTELLT_AM);

    // When
    final Rechnung zurueck = rechnung.mitZustand(Rechnungszustand.GESTELLT, null, GESTELLT_AM);

    // Then
    assertThat(zurueck.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
  }

  @Test
  void mitZustand_fromBezahltToAbgeschrieben_thenRejected() {
    // Given — der Weg zwischen den Ausgaengen fuehrt ueber „Gestellt"; so bleibt die Regel bei
    // drei Kanten.
    final Rechnung rechnung =
        gestellt().mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM);

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitZustand_fromAbgeschriebenToBezahlt_thenRejected() {
    // Given
    final Rechnung rechnung =
        gestellt().mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, GESTELLT_AM);

    // When / Then
    assertThatThrownBy(
            () ->
                rechnung.mitZustand(
                    Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitZustand_fromGestelltToGestellt_thenRejected() {
    // Given — ein Stillstand ist keine der drei Kanten.
    final Rechnung rechnung = gestellt();

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.GESTELLT, null, GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitZustand_givenADraft_thenRejected() {
    // Given — von ENTWURF aus fuehrt kein Weg; gestellt wird ueber `gestellt`, mit Nummer.
    final Rechnung rechnung = entwurf(List.of(BERATUNG));

    // When / Then
    assertThatThrownBy(
            () ->
                rechnung.mitZustand(
                    Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitZustand_towardsEntwurf_thenRejected() {
    // Given — nach ENTWURF fuehrt kein Weg: Die Festschreibung wird nicht zurueckgenommen.
    final Rechnung rechnung = gestellt();

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.ENTWURF, null, GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitZustand_givenBezahltWithADate_thenTheRechnungCarriesThePaymentDate() {
    // Given — Plan #587, E7: das Datum kommt mit dem Ausgang.
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);

    // When
    final Rechnung bezahlt = gestellt().mitZustand(Rechnungszustand.BEZAHLT, zahlung, GESTELLT_AM);

    // Then
    assertThat(bezahlt.bezahltAm()).isEqualTo(zahlung);
  }

  @Test
  void mitZustand_givenBezahltWithoutADate_thenRejected() {
    // Given — Plan #587, E7: BEZAHLT ohne Datum ist ein Programmierfehler; der Anwendungsfall hat
    // ihn vorher als Rueckfrage abgewiesen.
    final Rechnung rechnung = gestellt();

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.BEZAHLT, null, GESTELLT_AM))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Zahlungsdatum");
  }

  @Test
  void mitZustand_backToGestellt_thenThePaymentDateIsRemoved() {
    // Given — #507, Kriterium 14.
    final Rechnung bezahlt =
        gestellt().mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM);

    // When
    final Rechnung zurueck = bezahlt.mitZustand(Rechnungszustand.GESTELLT, null, STORNIERT_AM);

    // Then
    assertThat(zurueck.bezahltAm()).isNull();
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"ABGESCHRIEBEN"})
  void mitZustand_givenADateWithAnotherTarget_thenRejected(final Rechnungszustand ziel) {
    // Given — ein Datum ohne BEZAHLT wird nicht still verworfen (E7).
    final Rechnung rechnung = gestellt();
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(ziel, zahlung, GESTELLT_AM))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("BEZAHLT");
  }

  @Test
  void mitZustand_givenADateBackToGestellt_thenRejected() {
    // Given
    final Rechnung rechnung =
        gestellt().mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM);
    final LocalDate zahlung = LocalDate.of(2026, 10, 13);

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.GESTELLT, zahlung, GESTELLT_AM))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void mitZustand_givenAForbiddenEdgeWithADate_thenTheEdgeRuleWins() {
    // Given — die Kantenregel geht vor; ein Entwurf wird nicht bezahlt, mit oder ohne Datum.
    final Rechnung rechnung = entwurf(List.of(BERATUNG));
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.BEZAHLT, zahlung, GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void bezahlteRechnung_givenDocumentAndAuthor_thenThePaymentDateStays() {
    // Given — alle Kopien tragen das Zahlungsdatum weiter.
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);
    final Rechnung bezahlt = gestellt().mitZustand(Rechnungszustand.BEZAHLT, zahlung, GESTELLT_AM);

    // When
    final Rechnung weiter = bezahlt.mitDokument("rechnung/11/abc.pdf").durch(42L);

    // Then
    assertThat(weiter.bezahltAm()).isEqualTo(zahlung);
  }

  @Test
  void entwurf_thenHasNoPaymentDate() {
    // Given / When / Then
    assertThat(entwurf(List.of(BERATUNG)).bezahltAm()).isNull();
    assertThat(gestellt().bezahltAm()).isNull();
  }

  @Test
  void storniert_thenNoPaymentDate() {
    // Given / When
    final Rechnung storniert = gestellt().storniert("Doppelt gestellt", STORNIERT_AM);

    // Then
    assertThat(storniert.bezahltAm()).isNull();
  }

  @Test
  void stornorechnungZu_thenNoPaymentDate() {
    // Given / When
    final Rechnung storno =
        Rechnung.stornorechnungZu(
            gestellt(), "R26-0005", STORNODATUM, EMPFAENGER, ABSENDER, STORNIERT_AM);

    // Then
    assertThat(storno.bezahltAm()).isNull();
  }

  @Test
  void mitDokument_givenABezahlteRechnung_thenAccepted() {
    // Given — eine bezahlte Rechnung ist weiterhin gestellt (istGestellt).
    final Rechnung rechnung =
        gestellt().mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM);

    // When
    final Rechnung mitPdf = rechnung.mitDokument("rechnung/11/abc.pdf");

    // Then
    assertThat(mitPdf.pdfSchluessel()).isEqualTo("rechnung/11/abc.pdf");
  }

  @Test
  void geaendert_givenABezahlteRechnung_thenRejected() {
    // Given — bezahlt heisst festgeschrieben wie gestellt.
    final Rechnung rechnung =
        gestellt().mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM);
    final List<Rechnungsposition> positionen = List.of(HALBER_CENT);

    // When / Then
    assertThatThrownBy(() -> rechnung.geaendert(RECHNUNGSDATUM, ZEITRAUM, positionen, GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void entwurf_thenIsNotDeleted() {
    // Given / When — so entsteht jede Rechnung.
    final Rechnung rechnung = entwurf(List.of(BERATUNG));

    // Then
    assertThat(rechnung)
        .satisfies(
            neu -> assertThat(neu.geloeschtAm()).isNull(),
            neu -> assertThat(neu.geloeschtVon()).isNull());
  }

  @Test
  void geloescht_givenADraft_thenCarriesTheMarkAndDropsThePositions() {
    // Given — Plan #415, E17.
    final Rechnung rechnung = entwurf(List.of(BERATUNG)).durch(30L);
    final Instant zeitpunkt = Instant.parse("2026-10-05T08:42:00Z");

    // When
    final Rechnung geloescht = rechnung.geloescht(31L, zeitpunkt);

    // Then — die Zeile bleibt mit Kennzeichen, die Positionen fallen weg, alles andere bleibt.
    assertThat(geloescht)
        .satisfies(
            neu -> assertThat(neu.geloeschtAm()).isEqualTo(zeitpunkt),
            neu -> assertThat(neu.geloeschtVon()).isEqualTo(31L),
            neu -> assertThat(neu.positionen()).isEmpty(),
            neu -> assertThat(neu.id()).isEqualTo(11L),
            neu -> assertThat(neu.zustand()).isEqualTo(Rechnungszustand.ENTWURF),
            neu -> assertThat(neu.updatedAt()).isEqualTo(ANGELEGT),
            neu -> assertThat(neu.geaendertVon()).isEqualTo(30L),
            neu -> assertThat(neu.version()).isZero());
  }

  @Test
  void geloescht_givenAnIssuedRechnung_thenRejected() {
    // Given — eine gestellte Rechnung risse ein Loch in den Nummernkreis.
    final Rechnung rechnung = gestellt();
    final Instant zeitpunkt = Instant.parse("2026-10-05T08:42:00Z");

    // When / Then
    assertThatThrownBy(() -> rechnung.geloescht(31L, zeitpunkt))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void uebergaenge_thenKeepTheMarkOfTheDeletion() {
    // Given — jeder Uebergang reicht das Kennzeichen weiter; keiner hebt es still auf.
    final Instant zeitpunkt = Instant.parse("2026-10-05T08:42:00Z");
    final Rechnung geloescht = entwurf(List.of(BERATUNG)).geloescht(31L, zeitpunkt);

    // When
    final Rechnung geaendert =
        geloescht.geaendert(RECHNUNGSDATUM, ZEITRAUM, List.of(BERATUNG), GESTELLT_AM).durch(30L);
    final Rechnung gestellt =
        geloescht
            .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM)
            .mitDokument("rechnung/11/abc.pdf")
            .mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM);

    // Then
    assertThat(List.of(geaendert, gestellt))
        .allSatisfy(
            neu -> {
              assertThat(neu.geloeschtAm()).isEqualTo(zeitpunkt);
              assertThat(neu.geloeschtVon()).isEqualTo(31L);
            });
  }

  @Test
  void konstruktor_withSeventeenValues_thenNeitherStornoReferenceNorReason() {
    // When
    final Rechnung rechnung = gestellt();

    // Then — so lebt jede Rechnung, bis sie storniert wird.
    assertThat(rechnung.stornoZuId()).isNull();
    assertThat(rechnung.stornoGrund()).isNull();
  }

  @Test
  void storniert_givenAGestellteRechnung_thenStorniertWithReasonAndKeepsEverythingFixed() {
    // Given
    final Rechnung rechnung = gestellt().mitDokument("rechnung/11/abc.pdf");

    // When
    final Rechnung storniert = rechnung.storniert("Falscher Kunde", STORNIERT_AM);

    // Then — Nummer, Kopien, Positionen und Dokument bleiben; nur Zustand, Grund und Zeitpunkt.
    assertThat(storniert)
        .satisfies(
            r -> assertThat(r.zustand()).isEqualTo(Rechnungszustand.STORNIERT),
            r -> assertThat(r.stornoGrund()).isEqualTo("Falscher Kunde"),
            r -> assertThat(r.stornoZuId()).isNull(),
            r -> assertThat(r.nummer()).isEqualTo("R26-0004"),
            r -> assertThat(r.steuersatz()).isEqualByComparingTo(NEUNZEHN),
            r -> assertThat(r.zahlungszielTage()).isEqualTo(10),
            r -> assertThat(r.gestelltAm()).isEqualTo(GESTELLT_AM),
            r -> assertThat(r.pdfSchluessel()).isEqualTo("rechnung/11/abc.pdf"),
            r -> assertThat(r.empfaenger()).isEqualTo(EMPFAENGER),
            r -> assertThat(r.absender()).isEqualTo(ABSENDER),
            r -> assertThat(r.positionen()).containsExactly(BERATUNG),
            r -> assertThat(r.rechnungDatum()).isEqualTo(RECHNUNGSDATUM),
            r -> assertThat(r.id()).isEqualTo(11L),
            r -> assertThat(r.createdAt()).isEqualTo(ANGELEGT),
            r -> assertThat(r.updatedAt()).isEqualTo(STORNIERT_AM));
  }

  @Test
  void storniert_givenAReasonWithSpaceAtTheEdge_thenTheReasonIsStripped() {
    // When
    final Rechnung storniert = gestellt().storniert("  Falscher Kunde \n", STORNIERT_AM);

    // Then
    assertThat(storniert.stornoGrund()).isEqualTo("Falscher Kunde");
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "   ", " \t\n\r\f\u000B"})
  void storniert_givenNoOrABlankReason_thenTheReasonIsNull(final String grund) {
    // When — ein leerer Grund ist kein Grund (Plan #514, E10).
    final Rechnung storniert = gestellt().storniert(grund, STORNIERT_AM);

    // Then
    assertThat(storniert.zustand()).isEqualTo(Rechnungszustand.STORNIERT);
    assertThat(storniert.stornoGrund()).isNull();
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"BEZAHLT", "ABGESCHRIEBEN"})
  void storniert_givenABezahlteOrAbgeschriebeneRechnung_thenRejected(
      final Rechnungszustand zustand) {
    // Given — erst „Zurueck auf gestellt" (#509, Geklaerter Stand 2).
    final Rechnung rechnung = gestellt().mitZustand(zustand, zahlungsdatumZu(zustand), GESTELLT_AM);

    // When / Then
    assertThatThrownBy(() -> rechnung.storniert(null, STORNIERT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void storniert_givenADraft_thenRejected() {
    // Given
    final Rechnung entwurf = entwurf(List.of(BERATUNG));

    // When / Then
    assertThatThrownBy(() -> entwurf.storniert(null, STORNIERT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void storniert_givenAnAlreadyStornierteRechnung_thenRejected() {
    // Given
    final Rechnung storniert = gestellt().storniert(null, STORNIERT_AM);

    // When / Then
    assertThatThrownBy(() -> storniert.storniert("noch einmal", STORNIERT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void storniert_givenAStornorechnung_thenRejected() {
    // Given
    final Rechnung stornorechnung = stornorechnungZu(gestellt());

    // When / Then
    assertThatThrownBy(() -> stornorechnung.storniert(null, STORNIERT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN"})
  void mitZustand_fromAStornierteRechnung_thenRejected(final Rechnungszustand ziel) {
    // Given — das Storno laesst sich nicht zuruecknehmen (#509, Kriterium 9).
    final Rechnung storniert = gestellt().storniert(null, STORNIERT_AM);

    // When / Then
    assertThatThrownBy(() -> storniert.mitZustand(ziel, null, STORNIERT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitZustand_towardsStorniert_thenRejected() {
    // Given — storniert wird nur ueber `storniert`, mit Grund und Stornorechnung.
    final Rechnung rechnung = gestellt();

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.STORNIERT, null, STORNIERT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void stornorechnungZu_thenNegatedCopiesOfThePositionsWithTheSamePrice() {
    // Given
    final Rechnung ursprung =
        entwurf(List.of(BERATUNG, HALBER_CENT))
            .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM);

    // When
    final Rechnung stornorechnung = stornorechnungZu(ursprung);

    // Then — dieselbe Angebotsposition, Bezeichnung, Einheit und derselbe Preis; nur die Menge
    // traegt das Minus (Plan #514, E1).
    assertThat(stornorechnung.positionen())
        .containsExactly(
            new Rechnungsposition(
                7L, "Beratung", new BigDecimal("-3.00"), Einheit.STUNDE, new BigDecimal("120.00")),
            new Rechnungsposition(
                8L,
                "Konzeption",
                new BigDecimal("-2.50"),
                Einheit.PERSONENTAG,
                new BigDecimal("99.99")));
  }

  @Test
  void stornorechnungZu_thenCarriesTheFixedValuesOfTheOriginAndItsOwnNumberDateAndCopies() {
    // Given
    final Rechnung ursprung = gestellt().mitDokument("rechnung/11/abc.pdf");
    final Belegempfaenger empfaenger =
        new Belegempfaenger(
            "Adler AG", new Anschrift("Hauptstrasse 1", "28195", "Bremen", "DE"), null, "DE");

    // When
    final Rechnung stornorechnung =
        Rechnung.stornorechnungZu(
            ursprung, "R26-0017", STORNODATUM, empfaenger, ABSENDER, STORNIERT_AM);

    // Then — Steuersatz, Zahlungsziel und Leistungszeitraum vom Ursprung (E13), Nummer, Datum und
    // Zeitpunkt von heute; das Dokument entsteht erst danach.
    assertThat(stornorechnung)
        .satisfies(
            r -> assertThat(r.id()).isNull(),
            r -> assertThat(r.angebotId()).isEqualTo(3L),
            r -> assertThat(r.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG),
            r -> assertThat(r.stornoZuId()).isEqualTo(11L),
            r -> assertThat(r.stornoGrund()).isNull(),
            r -> assertThat(r.nummer()).isEqualTo("R26-0017"),
            r -> assertThat(r.rechnungDatum()).isEqualTo(STORNODATUM),
            r -> assertThat(r.leistungszeitraum()).isEqualTo(ZEITRAUM),
            r -> assertThat(r.steuersatz()).isEqualByComparingTo(NEUNZEHN),
            r -> assertThat(r.zahlungszielTage()).isEqualTo(10),
            r -> assertThat(r.gestelltAm()).isEqualTo(STORNIERT_AM),
            r -> assertThat(r.pdfSchluessel()).isNull(),
            r -> assertThat(r.empfaenger()).isEqualTo(empfaenger),
            r -> assertThat(r.absender()).isEqualTo(ABSENDER),
            r -> assertThat(r.createdAt()).isEqualTo(STORNIERT_AM),
            r -> assertThat(r.updatedAt()).isEqualTo(STORNIERT_AM),
            r -> assertThat(r.version()).isZero(),
            r -> assertThat(r.geaendertVon()).isNull(),
            r -> assertThat(r.geloeschtAm()).isNull(),
            r -> assertThat(r.geloeschtVon()).isNull());
  }

  @Test
  void stornorechnungZu_givenAmountsOnTheHalfCent_thenExactlyTheNegatedSumsOfTheOrigin() {
    // Given — 2,5 mal 99,99 sind 249,975, dazu 0,52: netto 250,50, Steuer 47,595. Beide liegen
    // genau auf dem halben Cent; kaufmaennisch gerundet geht das Minus vom Nullpunkt weg.
    final Rechnung ursprung =
        entwurf(List.of(HALBER_CENT, AUF_DEN_HALBEN_CENT))
            .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM);

    // When
    final Rechnung stornorechnung = stornorechnungZu(ursprung);

    // Then
    assertThat(ursprung.netto()).isEqualByComparingTo("250.50");
    assertThat(ursprung.steuer(NEUNZEHN)).isEqualByComparingTo("47.60");
    assertThat(stornorechnung.netto()).isEqualTo(ursprung.netto().negate());
    assertThat(stornorechnung.steuer(NEUNZEHN)).isEqualTo(ursprung.steuer(NEUNZEHN).negate());
    assertThat(stornorechnung.brutto(NEUNZEHN)).isEqualTo(ursprung.brutto(NEUNZEHN).negate());
    assertThat(stornorechnung.brutto(NEUNZEHN)).isEqualByComparingTo("-298.10");
  }

  @Test
  void stornorechnungZu_givenAnAlreadyStornierteRechnung_thenAccepted() {
    // Given — der Anwendungsfall darf erst stornieren und dann die Stornorechnung bauen.
    final Rechnung storniert = gestellt().storniert("Falscher Kunde", STORNIERT_AM);

    // When
    final Rechnung stornorechnung = stornorechnungZu(storniert);

    // Then
    assertThat(stornorechnung.stornoZuId()).isEqualTo(11L);
    assertThat(stornorechnung.stornoGrund()).isNull();
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"BEZAHLT", "ABGESCHRIEBEN"})
  void stornorechnungZu_givenABezahlteOrAbgeschriebeneRechnung_thenRejected(
      final Rechnungszustand zustand) {
    // Given
    final Rechnung ursprung = gestellt().mitZustand(zustand, zahlungsdatumZu(zustand), GESTELLT_AM);

    // When / Then
    assertThatThrownBy(() -> stornorechnungZu(ursprung))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void stornorechnungZu_givenADraft_thenRejected() {
    // Given — ein Entwurf hat weder Nummer noch Steuersatz.
    final Rechnung entwurf = entwurf(List.of(BERATUNG));

    // When / Then
    assertThatThrownBy(() -> stornorechnungZu(entwurf))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void stornorechnungZu_givenAStornorechnung_thenRejected() {
    // Given — eine Stornorechnung storniert man nicht (#509, Kriterium 10).
    final Rechnung stornorechnung = stornorechnungZu(gestellt()).mitDokument("s.pdf");
    final Rechnung gespeichert =
        new Rechnung(
            12L,
            stornorechnung.angebotId(),
            stornorechnung.zustand(),
            stornorechnung.rechnungDatum(),
            stornorechnung.leistungszeitraum(),
            stornorechnung.positionen(),
            stornorechnung.nummer(),
            stornorechnung.steuersatz(),
            stornorechnung.zahlungszielTage(),
            stornorechnung.gestelltAm(),
            stornorechnung.pdfSchluessel(),
            stornorechnung.empfaenger(),
            stornorechnung.absender(),
            stornorechnung.createdAt(),
            stornorechnung.updatedAt(),
            stornorechnung.version(),
            null,
            null,
            null,
            stornorechnung.stornoZuId(),
            null,
            null,
            null,
            null);

    // When / Then
    assertThatThrownBy(() -> stornorechnungZu(gespeichert))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void uebergaenge_thenKeepTheStornoReferenceAndTheReason() {
    // Given
    final Rechnung storniert = gestellt().storniert("Falscher Kunde", STORNIERT_AM);
    final Rechnung stornorechnung = stornorechnungZu(storniert);

    // When — das Dokument kommt nach, das Konto wird vermerkt.
    final Rechnung stornierteMitKonto = storniert.mitDokument("rechnung/11/abc.pdf").durch(30L);
    final Rechnung stornorechnungMitDokument =
        stornorechnung.mitDokument("rechnung/12/storno.pdf").durch(30L);

    // Then
    assertThat(stornierteMitKonto.stornoGrund()).isEqualTo("Falscher Kunde");
    assertThat(stornorechnungMitDokument.stornoZuId()).isEqualTo(11L);
    assertThat(stornorechnungMitDokument.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(stornorechnungMitDokument.pdfSchluessel()).isEqualTo("rechnung/12/storno.pdf");
  }

  @Test
  void uebergaenge_givenAStornoReference_thenEveryOtherTransitionKeepsIt() {
    // Given — eine Rechnung, die Verweis und Grund traegt, auch wenn das fachlich nicht vorkommt:
    // Jeder Uebergang reicht beide weiter, keiner hebt sie still auf.
    final Rechnung mitVerweis =
        new Rechnung(
            11L,
            3L,
            Rechnungszustand.ENTWURF,
            RECHNUNGSDATUM,
            ZEITRAUM,
            List.of(BERATUNG),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            ANGELEGT,
            ANGELEGT,
            0L,
            null,
            null,
            null,
            5L,
            "Grund",
            null,
            null,
            null);

    // When
    final List<Rechnung> uebergaenge =
        List.of(
            mitVerweis.geaendert(RECHNUNGSDATUM, ZEITRAUM, List.of(BERATUNG), GESTELLT_AM),
            mitVerweis.gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM),
            mitVerweis
                .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM)
                .mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM),
            mitVerweis.geloescht(31L, GESTELLT_AM));

    // Then
    assertThat(uebergaenge)
        .allSatisfy(
            neu -> {
              assertThat(neu.stornoZuId()).isEqualTo(5L);
              assertThat(neu.stornoGrund()).isEqualTo("Grund");
            });
  }

  private static Rechnung stornorechnungZu(final Rechnung ursprung) {
    return Rechnung.stornorechnungZu(
        ursprung, "R26-0017", STORNODATUM, EMPFAENGER, ABSENDER, STORNIERT_AM);
  }

  /* Ein Entwurf, an dem der genannte Grund gewaehlt ist (Plan #544, E1). */
  private static Rechnung entwurfOhneMehrwertsteuer(final Steuerbefreiung grund) {
    return entwurf(List.of(BERATUNG))
        .geaendert(RECHNUNGSDATUM, ZEITRAUM, List.of(BERATUNG), grund, ANGELEGT);
  }

  @Test
  void konstruktor_withSeventeenValues_thenWithMehrwertsteuer() {
    // When
    final Rechnung rechnung = entwurf(List.of(BERATUNG));

    // Then — Kriterium 12: ohne Wahl steht jede Rechnung auf „Mit Mehrwertsteuer".
    assertThat(rechnung.steuerbefreiung()).isNull();
    assertThat(rechnung.steuerhinweis()).isNull();
  }

  @Test
  void geaendert_givenAReasonOnADraft_thenTheDraftCarriesTheChoiceAndNoNoteYet() {
    // Given
    final Instant zeitpunkt = Instant.parse("2026-10-02T11:00:00Z");

    // When
    final Rechnung geaendert =
        entwurf(List.of(BERATUNG))
            .geaendert(
                RECHNUNGSDATUM,
                ZEITRAUM,
                List.of(BERATUNG),
                Steuerbefreiung.AUSSERHALB_EU,
                zeitpunkt);

    // Then — der Hinweis entsteht erst beim Stellen (E4).
    assertThat(geaendert.steuerbefreiung()).isEqualTo(Steuerbefreiung.AUSSERHALB_EU);
    assertThat(geaendert.steuerhinweis()).isNull();
    assertThat(geaendert.zustand()).isEqualTo(Rechnungszustand.ENTWURF);
    assertThat(geaendert.updatedAt()).isEqualTo(zeitpunkt);
  }

  @Test
  void geaendert_givenNoReason_thenBackToMitMehrwertsteuer() {
    // When — die Wahl laesst sich im Entwurf auch wieder zuruecknehmen (Kriterium 1).
    final Rechnung geaendert =
        entwurfOhneMehrwertsteuer(Steuerbefreiung.BILDUNGSLEISTUNG)
            .geaendert(RECHNUNGSDATUM, ZEITRAUM, List.of(BERATUNG), null, GESTELLT_AM);

    // Then
    assertThat(geaendert.steuerbefreiung()).isNull();
  }

  @Test
  void geaendert_withoutAChoice_thenKeepsTheChosenReason() {
    // When — der bisherige Weg ohne Wahl laesst die Wahl, wie sie ist.
    final Rechnung geaendert =
        entwurfOhneMehrwertsteuer(Steuerbefreiung.GESCHAEFTSKUNDE_EU)
            .geaendert(RECHNUNGSDATUM, "Oktober 2026", List.of(BERATUNG), GESTELLT_AM);

    // Then
    assertThat(geaendert.steuerbefreiung()).isEqualTo(Steuerbefreiung.GESCHAEFTSKUNDE_EU);
    assertThat(geaendert.leistungszeitraum()).isEqualTo("Oktober 2026");
  }

  @Test
  void geaendert_givenAReasonOnAnIssuedRechnung_thenRejected() {
    // Given
    final Rechnung rechnung = gestellt();
    final List<Rechnungsposition> positionen = List.of(BERATUNG);

    // When / Then — mit dem Stellen ist die Wahl festgeschrieben (Kriterium 8).
    assertThatThrownBy(
            () ->
                rechnung.geaendert(
                    RECHNUNGSDATUM,
                    ZEITRAUM,
                    positionen,
                    Steuerbefreiung.AUSSERHALB_EU,
                    GESTELLT_AM))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @ParameterizedTest
  @EnumSource(
      value = Steuerbefreiung.class,
      mode = EnumSource.Mode.EXCLUDE,
      names = "KLEINUNTERNEHMER")
  void gestellt_givenAReason_thenFixesTheRateZeroAndTheNoteOfTheReason(
      final Steuerbefreiung grund) {
    // When — der Satz der Einstellungen geht hinein, festgeschrieben wird 0,00 (E2).
    final Rechnung gestellt =
        entwurfOhneMehrwertsteuer(grund)
            .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM);

    // Then
    assertThat(gestellt.steuerbefreiung()).isEqualTo(grund);
    assertThat(gestellt.steuerhinweis()).isEqualTo(grund.hinweis());
    assertThat(gestellt.steuersatz()).isEqualByComparingTo("0.00").hasScaleOf(2);
    assertThat(gestellt.steuer(gestellt.steuersatz())).isEqualByComparingTo("0.00");
    assertThat(gestellt.brutto(gestellt.steuersatz())).isEqualByComparingTo(gestellt.netto());
  }

  @Test
  void gestellt_givenNoReason_thenFixesTheRateOfTheSettingsAndNoNote() {
    // When
    final Rechnung gestellt = gestellt();

    // Then — Kriterium 12: mit Mehrwertsteuer wie bisher.
    assertThat(gestellt.steuerbefreiung()).isNull();
    assertThat(gestellt.steuerhinweis()).isNull();
    assertThat(gestellt.steuersatz()).isEqualByComparingTo(NEUNZEHN);
  }

  @Test
  void stornorechnungZu_givenAReason_thenCarriesReasonAndNoteOfTheOrigin() {
    // Given
    final Rechnung ursprung =
        entwurfOhneMehrwertsteuer(Steuerbefreiung.GESCHAEFTSKUNDE_EU)
            .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM)
            .storniert(null, STORNIERT_AM);

    // When — E11: die Stornorechnung zaehlt in der Zeile ihres Grundes.
    final Rechnung stornorechnung = stornorechnungZu(ursprung);

    // Then
    assertThat(stornorechnung.steuerbefreiung()).isEqualTo(Steuerbefreiung.GESCHAEFTSKUNDE_EU);
    assertThat(stornorechnung.steuerhinweis()).isEqualTo(ursprung.steuerhinweis());
    assertThat(stornorechnung.steuersatz()).isEqualByComparingTo("0.00");
  }

  @Test
  void stornorechnungZu_givenNoReason_thenNeitherReasonNorNote() {
    // When
    final Rechnung stornorechnung = stornorechnungZu(gestellt());

    // Then
    assertThat(stornorechnung.steuerbefreiung()).isNull();
    assertThat(stornorechnung.steuerhinweis()).isNull();
  }

  @Test
  void uebergaenge_thenKeepTheReasonAndTheNote() {
    // Given — Grund und Hinweis sind festgeschrieben; kein Uebergang hebt sie still auf.
    final Rechnung gestellt =
        entwurfOhneMehrwertsteuer(Steuerbefreiung.AUSSERHALB_EU)
            .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM);
    final String hinweis = Steuerbefreiung.AUSSERHALB_EU.hinweis();

    // When
    final List<Rechnung> uebergaenge =
        List.of(
            gestellt.mitDokument("rechnung/11/abc.pdf"),
            gestellt.mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), STORNIERT_AM),
            gestellt.storniert("Falscher Kunde", STORNIERT_AM),
            gestellt.durch(30L));

    // Then
    assertThat(uebergaenge)
        .allSatisfy(
            neu -> {
              assertThat(neu.steuerbefreiung()).isEqualTo(Steuerbefreiung.AUSSERHALB_EU);
              assertThat(neu.steuerhinweis()).isEqualTo(hinweis);
            });
  }

  @Test
  void geloescht_givenADraftWithAReason_thenKeepsTheChoice() {
    // When
    final Rechnung geloescht =
        entwurfOhneMehrwertsteuer(Steuerbefreiung.BILDUNGSLEISTUNG).geloescht(31L, GESTELLT_AM);

    // Then
    assertThat(geloescht.steuerbefreiung()).isEqualTo(Steuerbefreiung.BILDUNGSLEISTUNG);
  }

  @Test
  void geaendert_givenKleinunternehmer_thenRejectedAsNoSelectableReason() {
    // Given
    final Rechnung entwurf = entwurf(List.of(BERATUNG));
    final List<Rechnungsposition> positionen = List.of(BERATUNG);

    // When / Then — Plan #608, E6: die Betriebsart ist kein Grund, den der Entwurf waehlt.
    assertThatThrownBy(
            () ->
                entwurf.geaendert(
                    RECHNUNGSDATUM,
                    ZEITRAUM,
                    positionen,
                    Steuerbefreiung.KLEINUNTERNEHMER,
                    GESTELLT_AM))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void gestellt_givenKleinunternehmerAsTheEffectiveValue_thenFixesItInsteadOfTheChoice() {
    // When — Plan #608, E2: der wirksame Wert ersetzt die Wahl des Entwurfs (#556, Kriterium 4).
    final Rechnung gestellt =
        entwurfOhneMehrwertsteuer(Steuerbefreiung.BILDUNGSLEISTUNG)
            .gestellt(
                "R26-0004",
                NEUNZEHN,
                10,
                EMPFAENGER,
                ABSENDER,
                GESTELLT_AM,
                Steuerbefreiung.KLEINUNTERNEHMER);

    // Then — Satz 0,00 und der Hinweis nach § 19 UStG, kein Grund.
    assertThat(gestellt.steuerbefreiung()).isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER);
    assertThat(gestellt.steuerhinweis())
        .isEqualTo("Gemäß § 19 UStG wird keine Umsatzsteuer berechnet (Kleinunternehmer).");
    assertThat(gestellt.steuersatz()).isEqualByComparingTo("0.00").hasScaleOf(2);
    assertThat(gestellt.brutto(gestellt.steuersatz())).isEqualByComparingTo(gestellt.netto());
    assertThat(gestellt.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(gestellt.nummer()).isEqualTo("R26-0004");
  }

  @Test
  void gestellt_givenNoEffectiveValue_thenWithMehrwertsteuerDespiteTheChoice() {
    // When — ohne wirksamen Wert gilt der Satz der Einstellungen, auch wenn der Entwurf waehlte.
    final Rechnung gestellt =
        entwurfOhneMehrwertsteuer(Steuerbefreiung.AUSSERHALB_EU)
            .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM, null);

    // Then
    assertThat(gestellt.steuerbefreiung()).isNull();
    assertThat(gestellt.steuerhinweis()).isNull();
    assertThat(gestellt.steuersatz()).isEqualByComparingTo(NEUNZEHN);
  }

  @Test
  void stornorechnungZu_givenKleinunternehmer_thenCarriesItAndTheNoteOfTheOrigin() {
    // Given
    final Rechnung ursprung =
        entwurf(List.of(BERATUNG))
            .gestellt(
                "R26-0004",
                NEUNZEHN,
                10,
                EMPFAENGER,
                ABSENDER,
                GESTELLT_AM,
                Steuerbefreiung.KLEINUNTERNEHMER)
            .storniert(null, STORNIERT_AM);

    // When — #556, Kriterium 12: die Stornorechnung folgt ihrer urspruenglichen Rechnung.
    final Rechnung stornorechnung = stornorechnungZu(ursprung);

    // Then
    assertThat(stornorechnung.steuerbefreiung()).isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER);
    assertThat(stornorechnung.steuerhinweis())
        .isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER.hinweis());
    assertThat(stornorechnung.steuersatz()).isEqualByComparingTo("0.00");
  }

  /**
   * Das Zahlungsdatum, das ein Wechsel nach {@code ziel} braucht: eines bei BEZAHLT, sonst keines.
   */
  private static LocalDate zahlungsdatumZu(final Rechnungszustand ziel) {
    return ziel == Rechnungszustand.BEZAHLT ? LocalDate.of(2026, 10, 12) : null;
  }
}
