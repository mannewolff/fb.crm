package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.rechnung.domain.NachgetrageneRechnung;
import org.mwolff.fbcrm.rechnung.domain.NachgetrageneRechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;

/**
 * Der Ausgang einer nachgetragenen Rechnung: bezahlt, abgeschrieben, zurueck auf gestellt (#254,
 * Kriterium 8; Plan #259, E4, E24).
 *
 * <p>Die Kantenregel steht in {@link Rechnungszustand#ausgangswechselErlaubt}; hier wird gezeigt,
 * dass der Anwendungsfall sie ueber das Aggregat erreicht, den Zeitpunkt aus der Uhr nimmt und bei
 * einer Abweisung nichts schreibt.
 */
@ExtendWith(MockitoExtension.class)
class NachtragZustandSetzenUseCaseTest {

  private static final long ID = 21L;
  private static final Instant ANGELEGT = Instant.parse("2026-03-02T08:00:00Z");
  private static final Instant JETZT = Instant.parse("2026-10-20T07:30:00Z");

  /** Heute nach deutscher Zeit, gemessen an {@link #JETZT}. */
  private static final LocalDate HEUTE = LocalDate.of(2026, 10, 20);

  /** Das Rechnungsdatum der gespeicherten Rechnung. */
  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 3, 1);

  /** Der Stand der gespeicherten Rechnung, den ein aktueller Aufruf vorlegt. */
  private static final long STAND = 3L;

  /** Wer die gespeicherte Rechnung zuletzt geaendert hat. */
  private static final long URHEBER = 7L;

  /** Wer gerade umstellt. */
  private static final long KONTO = 9L;

  @Mock private NachgetrageneRechnungRepository nachgetragene;

  @Captor private ArgumentCaptor<NachgetrageneRechnung> gespeicherte;

  private NachtragZustandSetzenUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase = new NachtragZustandSetzenUseCase(nachgetragene, Clock.fixed(JETZT, ZoneOffset.UTC));
    lenient().when(nachgetragene.save(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
  }

  private void rechnungSteht(final Rechnungszustand zustand) {
    when(nachgetragene.findById(ID))
        .thenReturn(
            Optional.of(
                new NachgetrageneRechnung(
                    ID,
                    4L,
                    "RE-1",
                    RECHNUNGSDATUM,
                    new BigDecimal("1000.00"),
                    new BigDecimal("1190.00"),
                    zustand,
                    null,
                    ANGELEGT,
                    ANGELEGT,
                    STAND,
                    URHEBER)));
  }

  /** Das Zahlungsdatum, das zum Ziel gehoert: heute bei BEZAHLT, sonst keines. */
  private static LocalDate datumZu(final Rechnungszustand ziel) {
    return ziel == Rechnungszustand.BEZAHLT ? HEUTE : null;
  }

  @ParameterizedTest
  @CsvSource({
    "GESTELLT, BEZAHLT",
    "GESTELLT, ABGESCHRIEBEN",
    "BEZAHLT, GESTELLT",
    "ABGESCHRIEBEN, GESTELLT"
  })
  void setze_alongAnAllowedEdge_thenWrittenWithTheMomentFromTheClock(
      final Rechnungszustand von, final Rechnungszustand nach) {
    // Given
    rechnungSteht(von);

    // When
    final NachgetrageneRechnung umgestellt = useCase.setze(ID, nach, datumZu(nach), STAND, KONTO);

    // Then
    verify(nachgetragene).save(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            r -> assertThat(r.id()).isEqualTo(ID),
            r -> assertThat(r.zustand()).isEqualTo(nach),
            r -> assertThat(r.nummer()).isEqualTo("RE-1"),
            r -> assertThat(r.createdAt()).isEqualTo(ANGELEGT),
            r -> assertThat(r.updatedAt()).isEqualTo(JETZT),
            r -> assertThat(r.version()).isEqualTo(STAND),
            r -> assertThat(r.geaendertVon()).isEqualTo(KONTO),
            r -> assertThat(r.bezahltAm()).isEqualTo(datumZu(nach)));
    assertThat(umgestellt).isEqualTo(gespeicherte.getValue());
  }

  @Test
  void setze_onAnOutdatedStand_thenNachtragGeaendertBeforeTheEdgeRule() {
    // Given — „bezahlt" auf „bezahlt" verletzte auch die Kantenregel; der Stand wird zuerst
    // gemeldet
    rechnungSteht(Rechnungszustand.BEZAHLT);

    // When / Then
    assertThatThrownBy(() -> useCase.setze(ID, Rechnungszustand.BEZAHLT, HEUTE, STAND - 1, KONTO))
        .isInstanceOfSatisfying(
            NachtragGeaendert.class,
            konflikt -> {
              assertThat(konflikt.urheberKonto()).hasValue(URHEBER);
              assertThat(konflikt.handelndesKonto()).isEqualTo(KONTO);
              assertThat(konflikt.zeitpunkt()).contains(ANGELEGT);
            });
    verify(nachgetragene, never()).save(any());
  }

  @ParameterizedTest
  @CsvSource({"BEZAHLT, ABGESCHRIEBEN", "ABGESCHRIEBEN, BEZAHLT"})
  void setze_directlyBetweenTheTwoOutcomes_thenRechnungszustandPasstNicht(
      final Rechnungszustand von, final Rechnungszustand nach) {
    // Given — der Weg fuehrt ueber „gestellt"
    rechnungSteht(von);

    // When / Then
    assertThatThrownBy(() -> useCase.setze(ID, nach, datumZu(nach), STAND, KONTO))
        .isInstanceOf(RechnungszustandPasstNicht.class);
    verify(nachgetragene, never()).save(any());
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN"})
  void setze_toTheCurrentZustand_thenRechnungszustandPasstNicht(final Rechnungszustand zustand) {
    // Given
    rechnungSteht(zustand);

    // When / Then
    assertThatThrownBy(() -> useCase.setze(ID, zustand, datumZu(zustand), STAND, KONTO))
        .isInstanceOf(RechnungszustandPasstNicht.class);
    verify(nachgetragene, never()).save(any());
  }

  @Test
  void setze_toEntwurf_thenRechnungszustandPasstNicht() {
    // Given — einen Entwurf gibt es bei der nachgetragenen Rechnung nicht (Kriterium 8)
    rechnungSteht(Rechnungszustand.GESTELLT);

    // When / Then
    assertThatThrownBy(() -> useCase.setze(ID, Rechnungszustand.ENTWURF, null, STAND, KONTO))
        .isInstanceOf(RechnungszustandPasstNicht.class);
    verify(nachgetragene, never()).save(any());
  }

  @Test
  void setze_withAnUnknownRechnung_thenNachtragNichtGefunden() {
    // Given
    when(nachgetragene.findById(ID)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.setze(ID, Rechnungszustand.BEZAHLT, HEUTE, STAND, KONTO))
        .isInstanceOf(NachtragNichtGefunden.class);
    verify(nachgetragene, never()).save(any());
  }

  @Test
  void setze_givenADeletedRechnung_thenNachtragGeloeschtAndWritesNothing() {
    // Given — #411, Kriterium 6: Anna (Konto 7) hat die Rechnung inzwischen geloescht.
    final Instant geloescht = Instant.parse("2026-10-05T08:42:00Z");
    when(nachgetragene.findById(ID))
        .thenReturn(
            Optional.of(
                new NachgetrageneRechnung(
                        ID,
                        4L,
                        "RE-1",
                        LocalDate.of(2026, 3, 1),
                        new BigDecimal("1000.00"),
                        new BigDecimal("1190.00"),
                        Rechnungszustand.GESTELLT,
                        null,
                        ANGELEGT,
                        ANGELEGT,
                        STAND,
                        URHEBER)
                    .geloescht(URHEBER, geloescht)));

    // When / Then
    assertThatThrownBy(() -> useCase.setze(ID, Rechnungszustand.BEZAHLT, HEUTE, STAND, KONTO))
        .isInstanceOfSatisfying(
            NachtragGeloescht.class,
            konflikt -> {
              assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.GELOESCHT);
              assertThat(konflikt.urheberKonto()).hasValue(URHEBER);
              assertThat(konflikt.handelndesKonto()).isEqualTo(KONTO);
              assertThat(konflikt.zeitpunkt()).contains(geloescht);
            });
    verify(nachgetragene, never()).save(any());
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"2026-10-21", "2026-02-28"})
  void setze_onAnOutdatedStandWithAMissingOrImpossibleDate_thenTheConflictAndNot422(
      final LocalDate bezahltAm) {
    // Given — #507, Kriterium 18; Plan #587, E5: erst die Version, nie zuerst das Datum.
    rechnungSteht(Rechnungszustand.GESTELLT);

    // When / Then
    assertThatThrownBy(
            () -> useCase.setze(ID, Rechnungszustand.BEZAHLT, bezahltAm, STAND - 1, KONTO))
        .isInstanceOf(NachtragGeaendert.class);
    verify(nachgetragene, never()).save(any());
  }

  @Test
  void setze_aForbiddenTransitionWithAnImpossibleDate_thenTheTransitionAndNot422() {
    // Given — Plan #587, E5: bezahlt nach bezahlt ist keine Kante; das zaehlt vor dem Datum.
    rechnungSteht(Rechnungszustand.BEZAHLT);

    // When / Then
    assertThatThrownBy(
            () -> useCase.setze(ID, Rechnungszustand.BEZAHLT, HEUTE.plusDays(1), STAND, KONTO))
        .isInstanceOf(RechnungszustandPasstNicht.class);
    verify(nachgetragene, never()).save(any());
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"2026-10-21", "2026-02-28"})
  void setze_toBezahltWithAMissingOrImpossibleDate_thenZahlungsdatumAusserhalbAndNothingWritten(
      final LocalDate bezahltAm) {
    // Given — Kriterien 11 und 12 gelten auch fuer die nachgetragene Rechnung.
    rechnungSteht(Rechnungszustand.GESTELLT);

    // When / Then
    assertThatThrownBy(() -> useCase.setze(ID, Rechnungszustand.BEZAHLT, bezahltAm, STAND, KONTO))
        .isInstanceOf(ZahlungsdatumAusserhalb.class);
    verify(nachgetragene, never()).save(any());
  }

  @Test
  void setze_backToGestelltWithADate_thenZahlungsdatumAusserhalbAndNothingWritten() {
    // Given — E4: bei jedem anderen Ziel muss das Datum fehlen.
    rechnungSteht(Rechnungszustand.BEZAHLT);

    // When / Then
    assertThatThrownBy(() -> useCase.setze(ID, Rechnungszustand.GESTELLT, HEUTE, STAND, KONTO))
        .isInstanceOf(ZahlungsdatumAusserhalb.class)
        .hasMessage(ZahlungsdatumAusserhalb.MELDUNG_NUR_BEI_BEZAHLT);
    verify(nachgetragene, never()).save(any());
  }

  @Test
  void setze_toBezahltOnTheRechnungsdatum_thenTheDateIsWritten() {
    // Given — der Rand „Rechnungsdatum".
    rechnungSteht(Rechnungszustand.GESTELLT);

    // When
    final NachgetrageneRechnung bezahlt =
        useCase.setze(ID, Rechnungszustand.BEZAHLT, RECHNUNGSDATUM, STAND, KONTO);

    // Then
    assertThat(bezahlt.bezahltAm()).isEqualTo(RECHNUNGSDATUM);
  }
}
