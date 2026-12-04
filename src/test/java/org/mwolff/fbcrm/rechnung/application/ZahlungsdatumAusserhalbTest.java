package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die Datumsregel beim Markieren als bezahlt (#507, Kriterien 11, 12 und 14; Plan #587, E6).
 *
 * <p>Gegenstand sind die vier Meldungen am Feld {@code bezahltAm}, die beiden erlaubten Raender
 * (Rechnungsdatum und heute) und die Tagesgrenze nach deutscher Zeit: Die Uhr der Anwendung laeuft
 * in UTC, „heute" ist trotzdem der Kalendertag in Berlin.
 */
class ZahlungsdatumAusserhalbTest {

  /** 2026-10-20, 09:30 in Berlin (Sommerzeit, UTC+2). */
  private static final Clock UHR =
      Clock.fixed(Instant.parse("2026-10-20T07:30:00Z"), ZoneOffset.UTC);

  private static final LocalDate HEUTE = LocalDate.of(2026, 10, 20);
  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 9, 30);

  @Test
  void status_thenUnprocessableEntity() {
    // When
    final ResponseStatus status = ZahlungsdatumAusserhalb.class.getAnnotation(ResponseStatus.class);

    // Then
    assertThat(status.code()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
  }

  @Test
  void pruefe_givenBezahltWithoutADate_thenAskedForTheDate() {
    // When / Then — Kriterium 11: das Datum ist Pflicht.
    assertThatThrownBy(
            () ->
                ZahlungsdatumAusserhalb.pruefe(Rechnungszustand.BEZAHLT, null, RECHNUNGSDATUM, UHR))
        .isInstanceOfSatisfying(
            ZahlungsdatumAusserhalb.class,
            fehler -> {
              assertThat(fehler.getMessage()).isEqualTo(ZahlungsdatumAusserhalb.MELDUNG_FEHLT);
              assertThat(fehler.felder())
                  .containsExactlyEntriesOf(
                      Map.of("bezahltAm", List.of(ZahlungsdatumAusserhalb.MELDUNG_FEHLT)));
            });
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"BEZAHLT"},
      mode = EnumSource.Mode.EXCLUDE)
  void pruefe_givenADateWithAnotherTarget_thenOnlyWithBezahlt(final Rechnungszustand ziel) {
    // When / Then — E4: bei jedem anderen Ziel muss das Datum fehlen.
    assertThatThrownBy(() -> ZahlungsdatumAusserhalb.pruefe(ziel, HEUTE, RECHNUNGSDATUM, UHR))
        .isInstanceOfSatisfying(
            ZahlungsdatumAusserhalb.class,
            fehler ->
                assertThat(fehler.felder())
                    .containsExactlyEntriesOf(
                        Map.of(
                            "bezahltAm",
                            List.of(ZahlungsdatumAusserhalb.MELDUNG_NUR_BEI_BEZAHLT))));
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"BEZAHLT"},
      mode = EnumSource.Mode.EXCLUDE)
  void pruefe_givenAnotherTargetWithoutADate_thenAccepted(final Rechnungszustand ziel) {
    // When / Then — „Zurueck auf gestellt" und „abgeschrieben" kommen ohne Datum.
    assertThatCode(() -> ZahlungsdatumAusserhalb.pruefe(ziel, null, RECHNUNGSDATUM, UHR))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_givenADateBeforeTheRechnungsdatum_thenRejected() {
    // When / Then — Kriterium 12.
    assertThatThrownBy(
            () ->
                ZahlungsdatumAusserhalb.pruefe(
                    Rechnungszustand.BEZAHLT, RECHNUNGSDATUM.minusDays(1), RECHNUNGSDATUM, UHR))
        .isInstanceOfSatisfying(
            ZahlungsdatumAusserhalb.class,
            fehler ->
                assertThat(fehler.felder())
                    .containsExactlyEntriesOf(
                        Map.of(
                            "bezahltAm",
                            List.of(ZahlungsdatumAusserhalb.MELDUNG_VOR_RECHNUNGSDATUM))));
  }

  @Test
  void pruefe_givenTomorrow_thenRejectedAsFuture() {
    // When / Then — Kriterium 12.
    assertThatThrownBy(
            () ->
                ZahlungsdatumAusserhalb.pruefe(
                    Rechnungszustand.BEZAHLT, HEUTE.plusDays(1), RECHNUNGSDATUM, UHR))
        .isInstanceOfSatisfying(
            ZahlungsdatumAusserhalb.class,
            fehler ->
                assertThat(fehler.felder())
                    .containsExactlyEntriesOf(
                        Map.of("bezahltAm", List.of(ZahlungsdatumAusserhalb.MELDUNG_ZUKUNFT))));
  }

  @Test
  void pruefe_givenTheRechnungsdatumOrToday_thenBothEdgesAreAccepted() {
    // When / Then — Kriterium 12: der Tag des Rechnungsdatums und heute sind erlaubt.
    assertThatCode(
            () ->
                ZahlungsdatumAusserhalb.pruefe(
                    Rechnungszustand.BEZAHLT, RECHNUNGSDATUM, RECHNUNGSDATUM, UHR))
        .doesNotThrowAnyException();
    assertThatCode(
            () ->
                ZahlungsdatumAusserhalb.pruefe(
                    Rechnungszustand.BEZAHLT, HEUTE, RECHNUNGSDATUM, UHR))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_afterMidnightInBerlinButBeforeInUtc_thenTheBerlinDayCounts() {
    // Given — 22:30 UTC ist in Berlin schon 00:30 des 21. Oktober.
    final Clock kurzNachMitternacht =
        Clock.fixed(Instant.parse("2026-10-20T22:30:00Z"), ZoneOffset.UTC);

    // When / Then
    assertThatCode(
            () ->
                ZahlungsdatumAusserhalb.pruefe(
                    Rechnungszustand.BEZAHLT,
                    LocalDate.of(2026, 10, 21),
                    RECHNUNGSDATUM,
                    kurzNachMitternacht))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_beforeMidnightInBerlin_thenTheNextDayIsStillFuture() {
    // Given — 21:59 UTC ist in Berlin 23:59 des 20. Oktober.
    final Clock kurzVorMitternacht =
        Clock.fixed(Instant.parse("2026-10-20T21:59:00Z"), ZoneOffset.UTC);

    // When / Then
    assertThatThrownBy(
            () ->
                ZahlungsdatumAusserhalb.pruefe(
                    Rechnungszustand.BEZAHLT,
                    LocalDate.of(2026, 10, 21),
                    RECHNUNGSDATUM,
                    kurzVorMitternacht))
        .isInstanceOf(ZahlungsdatumAusserhalb.class)
        .hasMessage(ZahlungsdatumAusserhalb.MELDUNG_ZUKUNFT);
  }
}
