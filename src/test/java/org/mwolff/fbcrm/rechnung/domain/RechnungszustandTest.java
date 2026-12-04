package org.mwolff.fbcrm.rechnung.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Die sechs Zustaende einer Rechnung und die drei Fragen, die sie beantworten (Issue #253, #284;
 * Plan #514, E2 und E3).
 *
 * <p>Gegenstand ist {@link Rechnungszustand#istGestellt()}: Bezahlt und Abgeschrieben sind
 * weiterhin gestellte Rechnungen — sie behalten Nummer, Dokument und ihre abgerechneten Mengen, und
 * jede Pruefung, die bisher auf {@code == GESTELLT} stand, fragt diese Methode. Ohne sie gaeben
 * bezahlte Rechnungen ihre Positionsmengen frei und verschwaenden aus der Monatsabrechnung.
 *
 * <p>Daneben {@link Rechnungszustand#istOffen()}: Offen ist allein {@code GESTELLT} — die Frage der
 * Startseite nach dem, worauf noch Geld fehlt (Issue #284). Beide Fragen zusammen unterscheiden
 * „ist draussen" von „ist bezahlt".
 *
 * <p>Neu mit dem Storno {@link Rechnungszustand#belegtMengen()}: Die stornierte Rechnung und die
 * Stornorechnung zaehlen im Umsatz, belegen aber keine Mengen am Angebot mehr (Plan #514, E3).
 *
 * <p>Dazu die Kantenregel {@link Rechnungszustand#ausgangswechselErlaubt}, die die Rechnung und die
 * nachgetragene Rechnung gleichermassen fragen (Plan #259, E4).
 */
class RechnungszustandTest {

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN", "STORNIERT", "STORNORECHNUNG"})
  void istGestellt_givenEveryStateButEntwurf_thenTrue(final Rechnungszustand zustand) {
    assertThat(zustand.istGestellt()).isTrue();
  }

  @Test
  void istGestellt_givenEntwurf_thenFalse() {
    assertThat(Rechnungszustand.ENTWURF.istGestellt()).isFalse();
  }

  @Test
  void istOffen_givenGestellt_thenTrue() {
    assertThat(Rechnungszustand.GESTELLT.istOffen()).isTrue();
  }

  /**
   * Die Gegenseite von {@link Rechnungszustand#istOffen()}, aufgezaehlt und nicht negiert: Der
   * Entwurf ist noch nicht draussen, die bezahlte Forderung ist erledigt, und die abgeschriebene
   * kommt nicht mehr herein (Issue #284).
   */
  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"ENTWURF", "BEZAHLT", "ABGESCHRIEBEN", "STORNIERT", "STORNORECHNUNG"})
  void istOffen_givenEveryOtherState_thenFalse(final Rechnungszustand zustand) {
    assertThat(zustand.istOffen()).isFalse();
  }

  /**
   * Belegen die Positionen der Rechnung Mengen am Angebot? Alle ausser den beiden des Stornos (Plan
   * #514, E3) — auch der Entwurf, damit ein zweiter Entwurf nichts doppelt abrechnet.
   */
  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"ENTWURF", "GESTELLT", "BEZAHLT", "ABGESCHRIEBEN"})
  void belegtMengen_givenEveryStateButTheTwoOfTheStorno_thenTrue(final Rechnungszustand zustand) {
    assertThat(zustand.belegtMengen()).isTrue();
  }

  /**
   * Die stornierte Rechnung und die Stornorechnung geben ihre Mengen frei (#509, Kriterium 13):
   * Nach dem Storno einer Rechnung ueber 10 Tage sind genau diese 10 wieder offen.
   */
  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"STORNIERT", "STORNORECHNUNG"})
  void belegtMengen_givenTheTwoStatesOfTheStorno_thenFalse(final Rechnungszustand zustand) {
    assertThat(zustand.belegtMengen()).isFalse();
  }

  /**
   * Die Kantenregel aus Issue #253, an einer Stelle fuer beide Aggregate (Plan #259, E4).
   *
   * <p>Alle sechzehn Paare der vier Zustaende vor dem Storno: Genau die vier Richtungen zwischen
   * {@code GESTELLT} und einem Ausgang sind erlaubt; Stillstand, der direkte Weg zwischen den
   * Ausgaengen und jeder Weg von oder zum Entwurf nicht.
   */
  @ParameterizedTest(name = "{0} -> {1}: {2}")
  @CsvSource({
    "GESTELLT, BEZAHLT, true",
    "GESTELLT, ABGESCHRIEBEN, true",
    "BEZAHLT, GESTELLT, true",
    "ABGESCHRIEBEN, GESTELLT, true",
    "GESTELLT, GESTELLT, false",
    "BEZAHLT, BEZAHLT, false",
    "ABGESCHRIEBEN, ABGESCHRIEBEN, false",
    "BEZAHLT, ABGESCHRIEBEN, false",
    "ABGESCHRIEBEN, BEZAHLT, false",
    "ENTWURF, ENTWURF, false",
    "ENTWURF, GESTELLT, false",
    "ENTWURF, BEZAHLT, false",
    "ENTWURF, ABGESCHRIEBEN, false",
    "GESTELLT, ENTWURF, false",
    "BEZAHLT, ENTWURF, false",
    "ABGESCHRIEBEN, ENTWURF, false"
  })
  void ausgangswechselErlaubt_givenEveryPair_thenOnlyTheFourDirectionsViaGestellt(
      final Rechnungszustand von, final Rechnungszustand nach, final boolean erlaubt) {
    assertThat(Rechnungszustand.ausgangswechselErlaubt(von, nach)).isEqualTo(erlaubt);
  }

  /**
   * Keine Kante fuehrt zu oder von einem der beiden Zustaende des Stornos (Plan #514, E2): Weder
   * {@code PUT /zustand} noch die nachgetragene Rechnung erreicht oder verlaesst sie. Gegen jeden
   * Zustand in beide Richtungen, den Stillstand eingeschlossen.
   */
  @ParameterizedTest(name = "{0} <-> {1}")
  @MethodSource("jedesPaarMitStorno")
  void ausgangswechselErlaubt_givenAStateOfTheStorno_thenRejectedInBothDirections(
      final Rechnungszustand storno, final Rechnungszustand anderer) {
    assertThat(Rechnungszustand.ausgangswechselErlaubt(storno, anderer)).isFalse();
    assertThat(Rechnungszustand.ausgangswechselErlaubt(anderer, storno)).isFalse();
  }

  private static Stream<Arguments> jedesPaarMitStorno() {
    return Stream.of(Rechnungszustand.STORNIERT, Rechnungszustand.STORNORECHNUNG)
        .flatMap(
            storno ->
                Arrays.stream(Rechnungszustand.values())
                    .map(anderer -> Arguments.of(storno, anderer)));
  }

  @Test
  void values_thenSixStatesInTheOrderOfTheirCourse() {
    // Then — die vier bisherigen in der Reihenfolge von `RECHNUNGSZUSTAENDE` im Frontend, die
    // beiden des Stornos dahinter (Plan #514, E2).
    assertThat(Rechnungszustand.values())
        .containsExactly(
            Rechnungszustand.ENTWURF,
            Rechnungszustand.GESTELLT,
            Rechnungszustand.BEZAHLT,
            Rechnungszustand.ABGESCHRIEBEN,
            Rechnungszustand.STORNIERT,
            Rechnungszustand.STORNORECHNUNG);
  }

  @Test
  void zahlungsdatum_givenBezahlt_thenTheDate() {
    // Given
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);

    // When / Then — Plan #587, E7.
    assertThat(Rechnungszustand.zahlungsdatum(Rechnungszustand.BEZAHLT, zahlung))
        .isEqualTo(zahlung);
  }

  @Test
  void zahlungsdatum_givenBezahltWithoutADate_thenRejected() {
    // When / Then — Plan #587, E7: BEZAHLT ohne Datum ist ein Programmierfehler, den der
    // Anwendungsfall vorher als Rueckfrage abweist.
    assertThatThrownBy(() -> Rechnungszustand.zahlungsdatum(Rechnungszustand.BEZAHLT, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Zahlungsdatum");
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"BEZAHLT"},
      mode = EnumSource.Mode.EXCLUDE)
  void zahlungsdatum_givenAnotherTargetWithoutADate_thenNone(final Rechnungszustand ziel) {
    // When / Then
    assertThat(Rechnungszustand.zahlungsdatum(ziel, null)).isNull();
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"BEZAHLT"},
      mode = EnumSource.Mode.EXCLUDE)
  void zahlungsdatum_givenAnotherTargetWithADate_thenRejected(final Rechnungszustand ziel) {
    // Given
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);

    // When / Then
    assertThatThrownBy(() -> Rechnungszustand.zahlungsdatum(ziel, zahlung))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Ein Zahlungsdatum gibt es nur bei BEZAHLT, nicht bei " + ziel);
  }
}
