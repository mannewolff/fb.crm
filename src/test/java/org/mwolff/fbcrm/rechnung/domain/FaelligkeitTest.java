package org.mwolff.fbcrm.rechnung.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;

/**
 * Die Faelligkeit einer Rechnung: Rechnungsdatum plus festgeschriebenes Zahlungsziel (Plan #587,
 * E1, E9; #507, Kriterien 1 bis 3 und 7).
 *
 * <p>Gerechnet, nie gespeichert. Eine Faelligkeit tragen „Gestellt", „Bezahlt", „Abgeschrieben" und
 * „Storniert"; Entwurf und Stornorechnung nicht. Ueberfaellig ist nur eine offene Rechnung, und
 * erst am Tag nach der Faelligkeit.
 */
class FaelligkeitTest {

  private static final LocalDate ERSTER_MAERZ = LocalDate.of(2026, 3, 1);
  private static final LocalDate FUENFZEHNTER_MAERZ = LocalDate.of(2026, 3, 15);
  private static final Instant JETZT = Instant.parse("2026-03-01T09:00:00Z");

  private static final Rechnungsposition BERATUNG =
      new Rechnungsposition(
          7L, "Beratung", new BigDecimal("3.00"), Einheit.STUNDE, new BigDecimal("120.00"));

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

  @Test
  void von_withZahlungszielOf14Days_thenItIsDueFourteenDaysAfterTheRechnungsdatum() {
    // Given — Kriterium 1: Rechnungsdatum 1. Maerz, Zahlungsziel 14 Tage.
    final Rechnung rechnung = gestellt(ERSTER_MAERZ, 14);

    // When
    final @Nullable Faelligkeit faelligkeit = Faelligkeit.von(rechnung);

    // Then
    assertThat(faelligkeit).isEqualTo(new Faelligkeit(FUENFZEHNTER_MAERZ));
  }

  @Test
  void von_withZahlungszielOfZeroDays_thenItIsDueOnTheRechnungsdatumAndNotOverdueThatDay() {
    // Given — Kriterium 1: bei 0 Tagen ist die Faelligkeit das Rechnungsdatum.
    final Rechnung rechnung = gestellt(ERSTER_MAERZ, 0);

    // When
    final Faelligkeit faelligkeit = faelligkeitVon(rechnung);

    // Then
    assertThat(faelligkeit.am()).isEqualTo(ERSTER_MAERZ);
    assertThat(faelligkeit.ueberfaellig(Rechnungszustand.GESTELLT, ERSTER_MAERZ)).isFalse();
  }

  @Test
  void ueberfaellig_onTheDueDayItself_thenNotOverdue() {
    // Given — Kriterium 2: am Faelligkeitstag selbst nicht.
    final Faelligkeit faelligkeit = new Faelligkeit(FUENFZEHNTER_MAERZ);

    // When / Then
    assertThat(faelligkeit.ueberfaellig(Rechnungszustand.GESTELLT, FUENFZEHNTER_MAERZ)).isFalse();
  }

  @Test
  void ueberfaellig_beforeTheDueDay_thenNotOverdue() {
    // Given
    final Faelligkeit faelligkeit = new Faelligkeit(FUENFZEHNTER_MAERZ);

    // When / Then
    assertThat(faelligkeit.ueberfaellig(Rechnungszustand.GESTELLT, ERSTER_MAERZ)).isFalse();
  }

  @Test
  void ueberfaellig_onTheDayAfter_thenOverdueSinceOneDay() {
    // Given — Kriterium 7: am Tag nach der Faelligkeit „seit 1 Tag".
    final Faelligkeit faelligkeit = new Faelligkeit(FUENFZEHNTER_MAERZ);
    final LocalDate heute = FUENFZEHNTER_MAERZ.plusDays(1);

    // When / Then
    assertThat(faelligkeit.ueberfaellig(Rechnungszustand.GESTELLT, heute)).isTrue();
    assertThat(faelligkeit.tageUeberfaellig(heute)).isEqualTo(1L);
  }

  @Test
  void tageUeberfaellig_countsTheCalendarDaysFromTheDueDayToToday() {
    // Given — ueber den Monatswechsel: 15. Maerz bis 2. April sind 18 Tage.
    final Faelligkeit faelligkeit = new Faelligkeit(FUENFZEHNTER_MAERZ);

    // When / Then
    assertThat(faelligkeit.tageUeberfaellig(LocalDate.of(2026, 4, 2))).isEqualTo(18L);
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"BEZAHLT", "ABGESCHRIEBEN", "STORNIERT"})
  void ueberfaellig_forAClosedRechnung_thenNeverOverdueHoweverOld(final Rechnungszustand zustand) {
    // Given — Kriterium 3 und E9: nur eine offene Rechnung kann ueberfaellig sein.
    final Faelligkeit faelligkeit = new Faelligkeit(FUENFZEHNTER_MAERZ);

    // When / Then
    assertThat(faelligkeit.ueberfaellig(zustand, LocalDate.of(2030, 1, 1))).isFalse();
  }

  @Test
  void von_forAnEntwurf_thenNoFaelligkeit() {
    // Given — ein Entwurf ist noch nicht draussen.
    final Rechnung entwurf = entwurf(ERSTER_MAERZ);

    // When / Then
    assertThat(Faelligkeit.von(entwurf)).isNull();
  }

  @Test
  void von_forAStornorechnung_thenNoFaelligkeitAlthoughItCarriesTheZahlungsziel() {
    // Given — E9; #509, Kriterium 19: die Stornorechnung erbt das Zahlungsziel ihres Ursprungs,
    // traegt aber keine Faelligkeit.
    final Rechnung ursprung = gestellt(ERSTER_MAERZ, 14).storniert(null, JETZT);
    final Rechnung storno =
        Rechnung.stornorechnungZu(
            ursprung, "R26-0002", FUENFZEHNTER_MAERZ, EMPFAENGER, ABSENDER, JETZT);

    // When / Then
    assertThat(storno.zahlungszielTage()).isEqualTo(14);
    assertThat(Faelligkeit.von(storno)).isNull();
  }

  @Test
  void von_forAStornierteRechnung_thenItKeepsItsFaelligkeit() {
    // Given — E9: die stornierte traegt eine Faelligkeit, ist aber nie ueberfaellig.
    final Rechnung storniert = gestellt(ERSTER_MAERZ, 14).storniert(null, JETZT);

    // When
    final Faelligkeit faelligkeit = faelligkeitVon(storniert);

    // Then
    assertThat(faelligkeit.am()).isEqualTo(FUENFZEHNTER_MAERZ);
    assertThat(faelligkeit.ueberfaellig(storniert.zustand(), LocalDate.of(2030, 1, 1))).isFalse();
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"BEZAHLT", "ABGESCHRIEBEN"})
  void von_forABezahlteOrAbgeschriebeneRechnung_thenItKeepsItsFaelligkeit(
      final Rechnungszustand zustand) {
    // Given — Kriterium 7: die Faelligkeit steht in jedem Zustand der gestellten Rechnung.
    final Rechnung rechnung =
        gestellt(ERSTER_MAERZ, 14)
            .mitZustand(zustand, zustand == Rechnungszustand.BEZAHLT ? ERSTER_MAERZ : null, JETZT);

    // When / Then
    assertThat(Faelligkeit.von(rechnung)).isEqualTo(new Faelligkeit(FUENFZEHNTER_MAERZ));
  }

  @Test
  void von_forAGestellteRechnungWithoutZahlungsziel_thenNoFaelligkeit() {
    // Given — der CHECK rechnung_gestellt schliesst das in der Datenbank aus; ohne Ziel wird keine
    // Frist erfunden.
    final Rechnung ohneZiel = gestellt(ERSTER_MAERZ, null);

    // When / Then
    assertThat(Faelligkeit.von(ohneZiel)).isNull();
  }

  private static Faelligkeit faelligkeitVon(final Rechnung rechnung) {
    final @Nullable Faelligkeit faelligkeit = Faelligkeit.von(rechnung);
    assertThat(faelligkeit).isNotNull();
    return Objects.requireNonNull(faelligkeit);
  }

  private static Rechnung entwurf(final LocalDate rechnungDatum) {
    return rechnung(Rechnungszustand.ENTWURF, rechnungDatum, null, null);
  }

  private static Rechnung gestellt(
      final LocalDate rechnungDatum, final @Nullable Integer zahlungszielTage) {
    return rechnung(Rechnungszustand.GESTELLT, rechnungDatum, "R26-0001", zahlungszielTage);
  }

  private static Rechnung rechnung(
      final Rechnungszustand zustand,
      final LocalDate rechnungDatum,
      final @Nullable String nummer,
      final @Nullable Integer zahlungszielTage) {
    final boolean gestellt = zustand.istGestellt();
    return new Rechnung(
        1L,
        3L,
        zustand,
        rechnungDatum,
        "Maerz 2026",
        List.of(BERATUNG),
        nummer,
        gestellt ? new BigDecimal("19.00") : null,
        zahlungszielTage,
        gestellt ? JETZT : null,
        null,
        gestellt ? EMPFAENGER : null,
        gestellt ? ABSENDER : null,
        JETZT,
        JETZT,
        0L,
        null);
  }
}
