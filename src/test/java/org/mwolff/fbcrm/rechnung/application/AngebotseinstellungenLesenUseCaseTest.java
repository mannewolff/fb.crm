package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.AngebotseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotsnummernkreis;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Zeilenstand;

/**
 * Das Lesen der Einstellungen zur Angebotsnummer samt naechster Nummer (fachliche Quelle #504,
 * Kriterium 16).
 *
 * <p>Wie bei der Rechnung entscheidet der Anwendungsfall nur, <b>welches</b> Zaehlerjahr gefragt
 * ist: das des gespeicherten Musters im laufenden Jahr der Geschaeftszone.
 */
@ExtendWith(MockitoExtension.class)
class AngebotseinstellungenLesenUseCaseTest {

  /** 31. Dezember, 23:30 UTC — in Europe/Berlin steht die Uhr schon im Folgejahr. */
  private static final Instant SILVESTERABEND = Instant.parse("2026-12-31T23:30:00Z");

  @Mock private AngebotseinstellungenRepository bestand;
  @Mock private Angebotsnummernkreis nummernkreis;

  @BeforeEach
  void richteDenStandEin() {
    lenient()
        .when(bestand.stand())
        .thenReturn(new Zeilenstand(5L, 30L, Instant.parse("2026-09-29T08:00:00Z")));
  }

  private AngebotseinstellungenLesenUseCase useCase(final Instant jetzt) {
    return new AngebotseinstellungenLesenUseCase(
        bestand, nummernkreis, Clock.fixed(jetzt, ZoneOffset.UTC));
  }

  private static Angebotseinstellungen einstellungen(final String muster) {
    return new Angebotseinstellungen(new Nummernmuster(muster));
  }

  @Test
  void lese_thenAnswersWithTheStoredSettingsAndTheCounterOfTheirYear() {
    // Given
    final Angebotseinstellungen gespeichert = einstellungen("AN-{JJJJ}-{NNNN}");
    when(bestand.lies()).thenReturn(gespeichert);
    when(nummernkreis.lies(2026)).thenReturn(4);

    // When
    final AngebotseinstellungenMitNummer gelesen =
        useCase(Instant.parse("2026-09-30T09:30:00Z")).lese();

    // Then
    assertThat(gelesen).isEqualTo(new AngebotseinstellungenMitNummer(gespeichert, 4, 5L));
  }

  @Test
  void lese_givenAPatternWithoutAYear_thenAsksForTheYearlessCounter() {
    // Given
    when(bestand.lies()).thenReturn(einstellungen("AN-{NNNN}"));
    when(nummernkreis.lies(Nummernmuster.OHNE_JAHR)).thenReturn(7);

    // When
    final AngebotseinstellungenMitNummer gelesen =
        useCase(Instant.parse("2026-09-30T09:30:00Z")).lese();

    // Then
    assertThat(gelesen.naechsteNummer()).isEqualTo(7);
  }

  @Test
  void lese_givenTheTurnOfTheYearInTheBusinessZone_thenAsksForTheNewYear() {
    // Given
    when(bestand.lies()).thenReturn(einstellungen("AN-{JJJJ}-{NNNN}"));

    // When
    useCase(SILVESTERABEND).lese();

    // Then
    verify(nummernkreis).lies(2027);
  }
}
