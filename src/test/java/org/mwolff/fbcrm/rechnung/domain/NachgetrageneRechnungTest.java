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
import org.mwolff.fbcrm.rechnung.application.RechnungszustandPasstNicht;

/**
 * Die nachgetragene Rechnung als Fachobjekt: ihre beiden Invarianten und ihre vier Uebergaenge
 * (Plan #259; fachliche Quelle #254).
 *
 * <p>Brutto liegt nie unter Netto (E9, Kriterium 3), und einen Entwurf gibt es bei ihr nicht (E6,
 * Kriterium 8) — beides weist schon der Konstruktor ab, damit kein Weg an der Regel vorbeifuehrt.
 * Am Zustand nimmt sie teil wie jede gestellte Rechnung: Sie fragt dieselbe Kantenregel wie die
 * Rechnung ({@link Rechnungszustand#ausgangswechselErlaubt}, E4).
 *
 * <p>Unveraenderlich: Jeder Uebergang liefert eine neue Instanz, und der Zeitpunkt kommt von aussen
 * (CLAUDE-java.md §6.2).
 */
class NachgetrageneRechnungTest {

  private static final long ID = 21L;
  private static final long FIRMA_ID = 4L;
  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 2, 15);
  private static final Instant ANGELEGT = Instant.parse("2026-10-06T08:00:00Z");
  private static final Instant SPAETER = Instant.parse("2026-10-07T09:15:00Z");
  private static final BigDecimal NETTO = new BigDecimal("1000.00");
  private static final BigDecimal BRUTTO = new BigDecimal("1190.00");
  private static final String SCHLUESSEL = "nachgetragen/21/original.pdf";
  private static final long VERSION = 5L;
  private static final long URHEBER = 7L;

  private static NachgetrageneRechnung rechnung(final Rechnungszustand zustand) {
    return new NachgetrageneRechnung(
        ID,
        FIRMA_ID,
        "RE-9",
        RECHNUNGSDATUM,
        NETTO,
        BRUTTO,
        zustand,
        SCHLUESSEL,
        ANGELEGT,
        ANGELEGT,
        VERSION,
        URHEBER);
  }

  private static NachgetrageneRechnung mitBetraegen(final String netto, final String brutto) {
    return new NachgetrageneRechnung(
        null,
        FIRMA_ID,
        "RE-9",
        RECHNUNGSDATUM,
        new BigDecimal(netto),
        new BigDecimal(brutto),
        Rechnungszustand.GESTELLT,
        null,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  @Test
  void konstruktor_givenBruttoBelowNetto_thenRejected() {
    // When / Then — E9: die Paarregel ist eine Invariante des Datensatzes.
    assertThatThrownBy(() -> mitBetraegen("100.00", "99.99"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Brutto");
  }

  @Test
  void konstruktor_givenBruttoEqualToNetto_thenAccepted() {
    // When / Then — Kriterium 3: Brutto gleich Netto ist zulaessig, auch in anderer Skalierung.
    assertThat(mitBetraegen("100.00", "100.0").brutto()).isEqualByComparingTo("100.00");
  }

  @Test
  void konstruktor_givenBruttoAboveNetto_thenKeepsBothAsEntered() {
    // When
    final NachgetrageneRechnung rechnung = mitBetraegen("100.00", "100.01");

    // Then — Kriterium 3: fb.crm rechnet nicht nach.
    assertThat(rechnung.netto()).isEqualByComparingTo("100.00");
    assertThat(rechnung.brutto()).isEqualByComparingTo("100.01");
  }

  @Test
  void konstruktor_givenEntwurf_thenRejected() {
    // When / Then — E6: einen Entwurf gibt es bei ihr nicht.
    assertThatThrownBy(() -> rechnung(Rechnungszustand.ENTWURF))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Entwurf");
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN"})
  void konstruktor_givenAGestellterZustand_thenAccepted(final Rechnungszustand zustand) {
    assertThat(rechnung(zustand).zustand()).isEqualTo(zustand);
  }

  @Test
  void durch_thenOnlyTheUrheberChanges() {
    // Given
    final NachgetrageneRechnung rechnung = rechnung(Rechnungszustand.GESTELLT);

    // When
    final NachgetrageneRechnung durch = rechnung.durch(9L);

    // Then — Plan #415, E14: der Stand zaehlt der Bestand, nicht der Urheber
    assertThat(durch.geaendertVon()).isEqualTo(9L);
    assertThat(durch).usingRecursiveComparison().ignoringFields("geaendertVon").isEqualTo(rechnung);
  }

  @Test
  void everyTransition_thenKeepsVersionAndUrheber() {
    // Given
    final NachgetrageneRechnung rechnung = rechnung(Rechnungszustand.GESTELLT);

    // When / Then — den Urheber setzt allein durch(), den Stand allein der Bestand
    assertThat(
            List.of(
                rechnung.geaendert(FIRMA_ID, "RE-1", RECHNUNGSDATUM, NETTO, BRUTTO, SPAETER),
                rechnung.mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), SPAETER),
                rechnung.mitDokument("neu.pdf", SPAETER),
                rechnung.ohneDokument(SPAETER)))
        .allSatisfy(
            neu -> {
              assertThat(neu.version()).isEqualTo(VERSION);
              assertThat(neu.geaendertVon()).isEqualTo(URHEBER);
            });
  }

  @Test
  void geloescht_inEveryState_thenCarriesTimeAndKontoAndKeepsEverythingElse() {
    // Given — Plan #415, E17: geloescht wird in jedem Zustand, die Zeile bleibt mit Kennzeichen
    for (final Rechnungszustand zustand :
        List.of(
            Rechnungszustand.GESTELLT, Rechnungszustand.BEZAHLT, Rechnungszustand.ABGESCHRIEBEN)) {
      final NachgetrageneRechnung rechnung = rechnung(zustand);

      // When
      final NachgetrageneRechnung geloescht = rechnung.geloescht(9L, SPAETER);

      // Then
      assertThat(geloescht.geloeschtAm()).isEqualTo(SPAETER);
      assertThat(geloescht.geloeschtVon()).isEqualTo(9L);
      assertThat(geloescht)
          .usingRecursiveComparison()
          .ignoringFields("geloeschtAm", "geloeschtVon")
          .isEqualTo(rechnung);
    }
  }

  @Test
  void neueRechnung_thenCarriesNoKennzeichen() {
    // When / Then — der Konstruktor ohne Kennzeichen baut eine lebende Rechnung
    assertThat(rechnung(Rechnungszustand.GESTELLT))
        .satisfies(
            rechnung -> assertThat(rechnung.geloeschtAm()).isNull(),
            rechnung -> assertThat(rechnung.geloeschtVon()).isNull());
  }

  @Test
  void everyTransition_thenKeepsTheKennzeichen() {
    // Given
    final NachgetrageneRechnung geloescht =
        rechnung(Rechnungszustand.GESTELLT).geloescht(9L, SPAETER);

    // When / Then — kein Uebergang hebt die Loeschung auf
    assertThat(
            List.of(
                geloescht.geaendert(FIRMA_ID, "RE-1", RECHNUNGSDATUM, NETTO, BRUTTO, SPAETER),
                geloescht.mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), SPAETER),
                geloescht.mitDokument("neu.pdf", SPAETER),
                geloescht.ohneDokument(SPAETER),
                geloescht.durch(3L)))
        .allSatisfy(
            neu -> {
              assertThat(neu.geloeschtAm()).isEqualTo(SPAETER);
              assertThat(neu.geloeschtVon()).isEqualTo(9L);
            });
  }

  @Test
  void requireId_givenAStoredRechnung_thenItsId() {
    assertThat(rechnung(Rechnungszustand.GESTELLT).requireId()).isEqualTo(ID);
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN"})
  void geaendert_inEveryState_thenTakesEveryNewValueAndKeepsTheRest(
      final Rechnungszustand zustand) {
    // Given — Kriterium 10: aenderbar in jedem Zustand, auch Kunde und Nummer.
    final NachgetrageneRechnung rechnung = rechnung(zustand);
    final LocalDate neuesDatum = LocalDate.of(2026, 3, 1);

    // When
    final NachgetrageneRechnung geaendert =
        rechnung.geaendert(
            5L, "RE-10", neuesDatum, new BigDecimal("50.00"), new BigDecimal("59.50"), SPAETER);

    // Then
    assertThat(geaendert)
        .satisfies(
            neu -> assertThat(neu.id()).isEqualTo(ID),
            neu -> assertThat(neu.firmaId()).isEqualTo(5L),
            neu -> assertThat(neu.nummer()).isEqualTo("RE-10"),
            neu -> assertThat(neu.rechnungDatum()).isEqualTo(neuesDatum),
            neu -> assertThat(neu.netto()).isEqualByComparingTo("50.00"),
            neu -> assertThat(neu.brutto()).isEqualByComparingTo("59.50"),
            neu -> assertThat(neu.zustand()).isEqualTo(zustand),
            neu -> assertThat(neu.pdfSchluessel()).isEqualTo(SCHLUESSEL),
            neu -> assertThat(neu.createdAt()).isEqualTo(ANGELEGT),
            neu -> assertThat(neu.updatedAt()).isEqualTo(SPAETER));
  }

  @Test
  void geaendert_givenBruttoBelowNetto_thenRejected() {
    // Given
    final NachgetrageneRechnung rechnung = rechnung(Rechnungszustand.GESTELLT);

    // When / Then — die Invariante gilt auch fuer den neuen Stand.
    assertThatThrownBy(
            () ->
                rechnung.geaendert(
                    FIRMA_ID,
                    "RE-9",
                    RECHNUNGSDATUM,
                    new BigDecimal("50.00"),
                    new BigDecimal("49.99"),
                    SPAETER))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void mitZustand_fromGestelltToBezahlt_thenBezahltAndKeepsEverythingElse() {
    // When
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);
    final NachgetrageneRechnung bezahlt =
        rechnung(Rechnungszustand.GESTELLT).mitZustand(Rechnungszustand.BEZAHLT, zahlung, SPAETER);

    // Then — nur Zustand, Zahlungsdatum und der Zeitpunkt der letzten Aenderung ruecken vor.
    assertThat(bezahlt)
        .isEqualTo(
            new NachgetrageneRechnung(
                ID,
                FIRMA_ID,
                "RE-9",
                RECHNUNGSDATUM,
                NETTO,
                BRUTTO,
                Rechnungszustand.BEZAHLT,
                SCHLUESSEL,
                ANGELEGT,
                SPAETER,
                VERSION,
                URHEBER,
                null,
                null,
                zahlung));
  }

  @Test
  void mitZustand_givenBezahltWithoutADate_thenRejected() {
    // Given — Plan #587, E7: BEZAHLT ohne Datum ist ein Programmierfehler.
    final NachgetrageneRechnung rechnung = rechnung(Rechnungszustand.GESTELLT);

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.BEZAHLT, null, SPAETER))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Zahlungsdatum");
  }

  @Test
  void mitZustand_givenBezahltWithADate_thenTheRechnungCarriesThePaymentDate() {
    // Given — Plan #587, E7.
    final LocalDate zahlung = LocalDate.of(2026, 3, 1);

    // When
    final NachgetrageneRechnung bezahlt =
        rechnung(Rechnungszustand.GESTELLT).mitZustand(Rechnungszustand.BEZAHLT, zahlung, SPAETER);

    // Then
    assertThat(bezahlt.bezahltAm()).isEqualTo(zahlung);
  }

  @Test
  void mitZustand_backToGestellt_thenThePaymentDateIsRemoved() {
    // Given — #507, Kriterium 14.
    final NachgetrageneRechnung bezahlt =
        rechnung(Rechnungszustand.GESTELLT)
            .mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 3, 1), SPAETER);

    // When / Then
    assertThat(bezahlt.mitZustand(Rechnungszustand.GESTELLT, null, SPAETER).bezahltAm()).isNull();
  }

  @Test
  void mitZustand_givenADateWithAbgeschrieben_thenRejected() {
    // Given
    final NachgetrageneRechnung rechnung = rechnung(Rechnungszustand.GESTELLT);
    final LocalDate zahlung = LocalDate.of(2026, 3, 1);

    // When / Then — kein stilles Verwerfen (E7).
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.ABGESCHRIEBEN, zahlung, SPAETER))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("BEZAHLT");
  }

  @Test
  void bezahlteRechnung_givenChangesDocumentAuthorAndDeletion_thenThePaymentDateStays() {
    // Given — geaendert laesst das Zahlungsdatum stehen; die uebrigen Kopien tragen es weiter.
    final LocalDate zahlung = LocalDate.of(2026, 3, 1);
    final NachgetrageneRechnung bezahlt =
        rechnung(Rechnungszustand.GESTELLT).mitZustand(Rechnungszustand.BEZAHLT, zahlung, SPAETER);

    // When / Then
    assertThat(
            List.of(
                bezahlt.geaendert(FIRMA_ID, "RE-10", RECHNUNGSDATUM, NETTO, BRUTTO, SPAETER),
                bezahlt.mitDokument(SCHLUESSEL, SPAETER),
                bezahlt.ohneDokument(SPAETER),
                bezahlt.durch(URHEBER),
                bezahlt.geloescht(URHEBER, SPAETER)))
        .extracting(NachgetrageneRechnung::bezahltAm)
        .containsOnly(zahlung);
  }

  @Test
  void neueRechnung_thenHasNoPaymentDate() {
    // Given / When / Then
    assertThat(rechnung(Rechnungszustand.BEZAHLT).bezahltAm()).isNull();
  }

  @Test
  void mitZustand_fromBezahltToGestellt_thenGestellt() {
    assertThat(
            rechnung(Rechnungszustand.BEZAHLT)
                .mitZustand(Rechnungszustand.GESTELLT, null, SPAETER)
                .zustand())
        .isEqualTo(Rechnungszustand.GESTELLT);
  }

  @Test
  void mitZustand_fromGestelltToAbgeschrieben_thenAbgeschrieben() {
    assertThat(
            rechnung(Rechnungszustand.GESTELLT)
                .mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, SPAETER)
                .zustand())
        .isEqualTo(Rechnungszustand.ABGESCHRIEBEN);
  }

  @Test
  void mitZustand_fromAbgeschriebenToGestellt_thenGestellt() {
    assertThat(
            rechnung(Rechnungszustand.ABGESCHRIEBEN)
                .mitZustand(Rechnungszustand.GESTELLT, null, SPAETER)
                .zustand())
        .isEqualTo(Rechnungszustand.GESTELLT);
  }

  @Test
  void mitZustand_fromBezahltToAbgeschrieben_thenRejected() {
    // Given — der direkte Weg zwischen den Ausgaengen fuehrt ueber „gestellt".
    final NachgetrageneRechnung rechnung = rechnung(Rechnungszustand.BEZAHLT);

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, SPAETER))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitZustand_fromAbgeschriebenToBezahlt_thenRejected() {
    // Given
    final NachgetrageneRechnung rechnung = rechnung(Rechnungszustand.ABGESCHRIEBEN);

    // When / Then
    assertThatThrownBy(
            () ->
                rechnung.mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), SPAETER))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN"})
  void mitZustand_givenTheSameState_thenRejected(final Rechnungszustand zustand) {
    // Given — Stillstand ist keine Kante.
    final NachgetrageneRechnung rechnung = rechnung(zustand);

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(zustand, null, SPAETER))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitZustand_towardsEntwurf_thenRejected() {
    // Given
    final NachgetrageneRechnung rechnung = rechnung(Rechnungszustand.GESTELLT);

    // When / Then
    assertThatThrownBy(() -> rechnung.mitZustand(Rechnungszustand.ENTWURF, null, SPAETER))
        .isInstanceOf(RechnungszustandPasstNicht.class);
  }

  @Test
  void mitDokument_thenCarriesTheNewKeyAndTheTime() {
    // Given
    final NachgetrageneRechnung ohne = rechnung(Rechnungszustand.BEZAHLT).ohneDokument(ANGELEGT);

    // When
    final NachgetrageneRechnung mit = ohne.mitDokument("nachgetragen/21/neu.pdf", SPAETER);

    // Then
    assertThat(mit)
        .isEqualTo(
            new NachgetrageneRechnung(
                ID,
                FIRMA_ID,
                "RE-9",
                RECHNUNGSDATUM,
                NETTO,
                BRUTTO,
                Rechnungszustand.BEZAHLT,
                "nachgetragen/21/neu.pdf",
                ANGELEGT,
                SPAETER,
                VERSION,
                URHEBER));
  }

  @Test
  void ohneDokument_thenDropsTheKeyAndKeepsEverythingElse() {
    // When
    final NachgetrageneRechnung ohne =
        rechnung(Rechnungszustand.ABGESCHRIEBEN).ohneDokument(SPAETER);

    // Then
    assertThat(ohne)
        .isEqualTo(
            new NachgetrageneRechnung(
                ID,
                FIRMA_ID,
                "RE-9",
                RECHNUNGSDATUM,
                NETTO,
                BRUTTO,
                Rechnungszustand.ABGESCHRIEBEN,
                null,
                ANGELEGT,
                SPAETER,
                VERSION,
                URHEBER));
  }
}
