package org.mwolff.fbcrm.wiedervorlage.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.fbcrm.wiedervorlage.application.NotizMehrzeilig;

/**
 * Die Wiedervorlage als Fachobjekt (Plan #568, E3, E4, E11).
 *
 * <p>Gegenstand sind die Notizregel — Rand faellt weg, ein leerer Rest ist keine Notiz, ein
 * Zeilenumbruch wird abgewiesen — und die Schritte {@code neu}, {@code gesetzt}, {@code geaendert}
 * und {@code erledigt} samt dem, was sie stehen lassen.
 */
class WiedervorlageTest {

  private static final Instant ANGELEGT = Instant.parse("2026-12-01T08:00:00Z");
  private static final Instant SPAETER = Instant.parse("2026-12-02T09:15:00Z");
  private static final Instant ERLEDIGT = Instant.parse("2026-12-03T10:00:00Z");
  private static final LocalDate DATUM = LocalDate.parse("2026-12-15");
  private static final LocalDate NEUES_DATUM = LocalDate.parse("2027-01-10");
  private static final Traeger ANGEBOT = new Traeger.Angebot(11L);
  private static final long ANNA = 3L;
  private static final long BEN = 4L;
  private static final String NOTIZ = "Angebot nachfassen";

  private static Wiedervorlage gespeichert() {
    return new Wiedervorlage(7L, ANGEBOT, DATUM, NOTIZ, ANGELEGT, ANGELEGT, 2L, ANNA, null, null);
  }

  private static Wiedervorlage erledigt() {
    return new Wiedervorlage(
        7L, ANGEBOT, DATUM, NOTIZ, ANGELEGT, ANGELEGT, 3L, ANNA, ERLEDIGT, BEN);
  }

  @Test
  void neu_thenStartsAtVersionZeroWithTheKontoAndNotErledigt() {
    // When
    final Wiedervorlage frisch = Wiedervorlage.neu(ANGEBOT, DATUM, NOTIZ, ANNA, ANGELEGT);

    // Then
    assertThat(frisch)
        .isEqualTo(
            new Wiedervorlage(
                null, ANGEBOT, DATUM, NOTIZ, ANGELEGT, ANGELEGT, 0L, ANNA, null, null));
    assertThat(frisch.istErledigt()).isFalse();
  }

  @Test
  void neu_givenAFirma_thenCarriesIt() {
    // Given
    final Traeger firma = new Traeger.Firma(21L);

    // When
    final Wiedervorlage frisch = Wiedervorlage.neu(firma, DATUM, null, ANNA, ANGELEGT);

    // Then
    assertThat(frisch.traeger()).isEqualTo(firma);
    assertThat(frisch.notiz()).isNull();
  }

  @Test
  void neu_givenANotizWithSurroundingWhitespace_thenTheMarginFallsAway() {
    // When — E11: strip() schneidet jeden Leerraum am Rand ab.
    final Wiedervorlage frisch =
        Wiedervorlage.neu(ANGEBOT, DATUM, " \t Angebot nachfassen  ", ANNA, ANGELEGT);

    // Then
    assertThat(frisch.notiz()).isEqualTo(NOTIZ);
  }

  /** Kriterium 3: Eine Notiz nur aus Leerraum gilt als keine Notiz — auch nur aus Umbruechen. */
  @ParameterizedTest
  @ValueSource(strings = {"", "   ", "\t", " \n ", "\r\n"})
  void neu_givenANotizOfWhitespaceOnly_thenNoNotiz(final String leerraum) {
    // When
    final Wiedervorlage frisch = Wiedervorlage.neu(ANGEBOT, DATUM, leerraum, ANNA, ANGELEGT);

    // Then
    assertThat(frisch.notiz()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"erste Zeile\nzweite Zeile", "erste Zeile\rzweite Zeile"})
  void neu_givenALineBreakInsideTheNotiz_thenNotizMehrzeilig(final String mehrzeilig) {
    // When / Then — E11: am Feld notiz, mit dem Satz der Oberflaeche.
    assertThatThrownBy(() -> Wiedervorlage.neu(ANGEBOT, DATUM, mehrzeilig, ANNA, ANGELEGT))
        .isInstanceOfSatisfying(
            NotizMehrzeilig.class,
            fehler ->
                assertThat(fehler.felder())
                    .isEqualTo(Map.of("notiz", List.of("Die Notiz ist einzeilig."))));
  }

  @Test
  void gesetzt_givenAnErledigteWiedervorlage_thenClearsTheVermerkAndKeepsTheVersion() {
    // When — E4: dieselbe Zeile, neues Datum und neue Notiz, der Vermerk faellt weg.
    final Wiedervorlage neu = erledigt().gesetzt(NEUES_DATUM, " Folgeauftrag ", BEN, SPAETER);

    // Then
    assertThat(neu)
        .isEqualTo(
            new Wiedervorlage(
                7L, ANGEBOT, NEUES_DATUM, "Folgeauftrag", ANGELEGT, SPAETER, 3L, BEN, null, null));
    assertThat(neu.istErledigt()).isFalse();
  }

  @Test
  void gesetzt_givenALineBreak_thenNotizMehrzeilig() {
    // Given
    final Wiedervorlage vorher = erledigt();

    // When / Then
    assertThatThrownBy(() -> vorher.gesetzt(NEUES_DATUM, "a\nb", BEN, SPAETER))
        .isInstanceOf(NotizMehrzeilig.class);
  }

  @Test
  void geaendert_thenChangesDatumNotizKontoAndUpdatedAtOnly() {
    // When
    final Wiedervorlage neu = gespeichert().geaendert(NEUES_DATUM, "  ", BEN, SPAETER);

    // Then — Kennung, Traeger, Anlage und Version bleiben; die leere Notiz wird null.
    assertThat(neu)
        .isEqualTo(
            new Wiedervorlage(
                7L, ANGEBOT, NEUES_DATUM, null, ANGELEGT, SPAETER, 2L, BEN, null, null));
  }

  @Test
  void geaendert_givenAnErledigteWiedervorlage_thenLeavesTheVermerkStanding() {
    // When — ob das Aendern einer erledigten erlaubt ist, entscheidet der Anwendungsfall.
    final Wiedervorlage neu = erledigt().geaendert(NEUES_DATUM, NOTIZ, ANNA, SPAETER);

    // Then
    assertThat(neu.erledigtAm()).isEqualTo(ERLEDIGT);
    assertThat(neu.erledigtVon()).isEqualTo(BEN);
  }

  @Test
  void geaendert_givenALineBreak_thenNotizMehrzeilig() {
    // Given
    final Wiedervorlage vorher = gespeichert();

    // When / Then
    assertThatThrownBy(() -> vorher.geaendert(NEUES_DATUM, "a\rb", BEN, SPAETER))
        .isInstanceOf(NotizMehrzeilig.class);
  }

  @Test
  void erledigt_thenSetsKontoAndZeitpunktAndLeavesTheRest() {
    // When — E3: Kriterium 14 verlangt, wer wann erledigt hat.
    final Wiedervorlage fertig = gespeichert().erledigt(BEN, ERLEDIGT);

    // Then
    assertThat(fertig)
        .isEqualTo(
            new Wiedervorlage(
                7L, ANGEBOT, DATUM, NOTIZ, ANGELEGT, ANGELEGT, 2L, ANNA, ERLEDIGT, BEN));
    assertThat(fertig.istErledigt()).isTrue();
  }

  @Test
  void istErledigt_givenAnOpenWiedervorlage_thenFalse() {
    // When / Then
    assertThat(gespeichert().istErledigt()).isFalse();
  }

  @Test
  void requireId_givenAnUnsavedWiedervorlage_thenFails() {
    // Given
    final Wiedervorlage frisch = Wiedervorlage.neu(ANGEBOT, DATUM, null, ANNA, ANGELEGT);

    // When / Then
    assertThatThrownBy(frisch::requireId).isInstanceOf(IllegalStateException.class);
  }
}
