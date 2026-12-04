package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.AngebotseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotsnummernkreis;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Zeilenstand;

/**
 * Das Fortschreiben der Einstellungen zur Angebotsnummer (fachliche Quelle #504, Kriterien 16 und
 * 17; Plan #578, E4, E5, E14, E20).
 *
 * <p>Gebaut wie {@code RechnungseinstellungenPflegenUseCaseTest}: Die Nummer geht an den
 * Angebotsnummernkreis unter dem Zaehlerjahr des <b>eingereichten</b> Musters, davor stehen der
 * Vergleich des vorgelegten Stands und die Frage, ob ein Angebot die entstehende Nummer schon
 * traegt.
 */
@ExtendWith(MockitoExtension.class)
class AngebotseinstellungenPflegenUseCaseTest {

  private static final Instant JETZT = Instant.parse("2026-09-30T09:30:00Z");

  /** 31. Dezember, 23:30 UTC — in Europe/Berlin steht die Uhr schon im Folgejahr. */
  private static final Instant SILVESTERABEND = Instant.parse("2026-12-31T23:30:00Z");

  private static final long STAND = 3L;
  private static final long KONTO = 31L;
  private static final long ANNA = 30L;
  private static final Instant ANNAS_AENDERUNG = Instant.parse("2026-09-30T08:42:00Z");

  @Mock private AngebotseinstellungenRepository bestand;
  @Mock private Angebotsnummernkreis nummernkreis;
  @Mock private AngebotRepository angebote;

  @BeforeEach
  void richteDenBestandEin() {
    // Nachsichtig: Die abweisenden Faelle kommen nie zum Schreiben.
    lenient().when(bestand.sperre()).thenReturn(new Zeilenstand(STAND, ANNA, ANNAS_AENDERUNG));
    lenient()
        .when(bestand.speichere(any(), any(), anyLong(), anyLong()))
        .thenReturn(new Zeilenstand(STAND + 1, KONTO, JETZT));
  }

  private AngebotseinstellungenPflegenUseCase useCase(final Instant jetzt) {
    return new AngebotseinstellungenPflegenUseCase(
        bestand, nummernkreis, angebote, Clock.fixed(jetzt, ZoneOffset.UTC));
  }

  private static Angebotseinstellungen einstellungen(final String muster) {
    return new Angebotseinstellungen(new Nummernmuster(muster));
  }

  @Test
  void pflege_thenStoresTheSettingsWithTheTimeOfTheInjectedClock() {
    // Given
    final Angebotseinstellungen eingereicht = einstellungen("A{JJ}-{NNN}");

    // When
    useCase(JETZT).pflege(eingereicht, 4, STAND, KONTO);

    // Then
    verify(bestand).speichere(eingereicht, JETZT, STAND, KONTO);
  }

  @Test
  void pflege_thenAnswersWithTheNewStandAndTheRaisedVersion() {
    // Given
    final Angebotseinstellungen eingereicht = einstellungen("A{JJ}-{NNN}");

    // When
    final AngebotseinstellungenMitNummer neu = useCase(JETZT).pflege(eingereicht, 4, STAND, KONTO);

    // Then
    assertThat(neu).isEqualTo(new AngebotseinstellungenMitNummer(eingereicht, 4, STAND + 1));
  }

  @Test
  void pflege_thenLocksTheSettingsBeforeTheCheckAndTheCounter() {
    // When
    useCase(JETZT).pflege(einstellungen("AN-{JJJJ}-{NNNN}"), 4, STAND, KONTO);

    // Then — Issue #621: die Sperre vor der Frage nach der Nummer und vor dem Zaehler.
    final InOrder folge = inOrder(bestand, angebote, nummernkreis);
    folge.verify(bestand).sperre();
    folge.verify(angebote).nummerVergeben("AN-2026-0004");
    folge.verify(bestand).speichere(any(), any(), anyLong(), anyLong());
    folge.verify(nummernkreis).setze(2026, 4);
  }

  @Test
  void pflege_givenAnOutdatedStand_thenRefusesBeforeAnyRuleAndWritesNothing() {
    // When — Anna hat die Einstellungen inzwischen gespeichert.
    final AngebotseinstellungenGeaendert konflikt =
        catchThrowableOfType(
            AngebotseinstellungenGeaendert.class,
            () -> useCase(JETZT).pflege(einstellungen("AN-{JJJJ}-{NNNN}"), 4, STAND - 1, KONTO));

    // Then — Urheber, Handelnder und Zeitpunkt fuer die Meldung.
    assertThat(konflikt).isNotNull();
    assertThat(konflikt.urheberKonto()).hasValue(ANNA);
    assertThat(konflikt.handelndesKonto()).isEqualTo(KONTO);
    assertThat(konflikt.zeitpunkt()).hasValue(ANNAS_AENDERUNG);

    // Then — vor jeder Regel: nicht nach der Nummer gefragt, nichts geschrieben, kein Zaehler.
    verifyNoInteractions(angebote, nummernkreis);
    verify(bestand, never()).speichere(any(), any(), anyLong(), anyLong());
  }

  @Test
  void pflege_givenAStandThatNeverExisted_thenRefusesAsWell() {
    // When / Then
    assertThatThrownBy(
            () -> useCase(JETZT).pflege(einstellungen("AN-{JJJJ}-{NNNN}"), 4, STAND + 1, KONTO))
        .isInstanceOf(AngebotseinstellungenGeaendert.class);
    verify(bestand, never()).speichere(any(), any(), anyLong(), anyLong());
  }

  @Test
  void pflege_thenSetsTheCounterOfTheYearOfTheSubmittedPattern() {
    // When
    useCase(JETZT).pflege(einstellungen("AN-{JJJJ}-{NNNN}"), 4, STAND, KONTO);

    // Then
    verify(nummernkreis).setze(2026, 4);
  }

  @Test
  void pflege_givenAPatternWithoutAYear_thenSetsTheYearlessCounter() {
    // When
    useCase(JETZT).pflege(einstellungen("AN-{NNNN}"), 7, STAND, KONTO);

    // Then
    verify(nummernkreis).setze(Nummernmuster.OHNE_JAHR, 7);
  }

  @Test
  void pflege_givenTheTurnOfTheYearInTheBusinessZone_thenSetsTheCounterOfTheNewYear() {
    // When — Kriterium 16: das Jahr ist das des Tages in der Geschaeftszone.
    useCase(SILVESTERABEND).pflege(einstellungen("AN-{JJJJ}-{NNNN}"), 4, STAND, KONTO);

    // Then
    verify(nummernkreis).setze(2027, 4);
  }

  @Test
  void pflege_thenAsksTheAngeboteForTheNummerTheSubmittedPatternWouldForm() {
    // When — gefragt wird mit dem eingereichten Muster, nicht dem gespeicherten.
    useCase(JETZT).pflege(einstellungen("A{JJ}-{NNN}"), 4, STAND, KONTO);

    // Then
    verify(angebote).nummerVergeben("A26-004");
  }

  @Test
  void pflege_givenANummerAnExistingAngebotCarries_thenRefusesAndWritesNothing() {
    // Given — die 1 des laufenden Jahres traegt schon ein Angebot.
    when(angebote.nummerVergeben("AN-2026-0001")).thenReturn(true);

    // When
    final NaechsteAngebotsnummerSchonVergeben fehler =
        catchThrowableOfType(
            NaechsteAngebotsnummerSchonVergeben.class,
            () -> useCase(JETZT).pflege(einstellungen("AN-{JJJJ}-{NNNN}"), 1, STAND, KONTO));

    // Then — dieselbe Meldung im Rumpf und am Feld naechsteNummer.
    assertThat(fehler).hasMessage(NaechsteAngebotsnummerSchonVergeben.MELDUNG + "AN-2026-0001");
    assertThat(fehler.felder())
        .containsExactly(
            entry(
                NaechsteAngebotsnummerSchonVergeben.FELD,
                List.of(NaechsteAngebotsnummerSchonVergeben.MELDUNG + "AN-2026-0001")));
    assertThat(NaechsteAngebotsnummerSchonVergeben.FELD).isEqualTo("naechsteNummer");

    // Then — nichts gespeichert, kein Zaehler gesetzt.
    verify(bestand, never()).speichere(any(), any(), anyLong(), anyLong());
    verifyNoInteractions(nummernkreis);
  }
}
