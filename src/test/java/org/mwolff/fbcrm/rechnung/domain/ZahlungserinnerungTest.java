package org.mwolff.fbcrm.rechnung.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Das Datum einer Zahlungserinnerung (Plan #597, E1; #511, Kriterium 3).
 *
 * <p>Gespeichert ist nur der Zeitpunkt des Erzeugens in UTC. Das Datum der Erinnerung ist der
 * Kalendertag nach deutscher Zeit — zwischen 22:00 bzw. 23:00 UTC und Mitternacht ist das schon der
 * naechste Tag.
 */
class ZahlungserinnerungTest {

  private static final UUID ANFRAGE = UUID.fromString("3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b");

  private static Zahlungserinnerung erzeugtAm(final String zeitpunkt) {
    return new Zahlungserinnerung(
        null, 42L, Instant.parse(zeitpunkt), 7L, "rechnung/42/erinnerung.pdf", ANFRAGE);
  }

  @Test
  void datum_givenLateEveningUtcInNovember_thenItIsAlreadyTheNextDayInGermany() {
    // When
    final LocalDate datum = erzeugtAm("2026-11-17T23:30:00Z").datum();

    // Then
    assertThat(datum).isEqualTo(LocalDate.of(2026, 11, 18));
  }

  @Test
  void datum_givenTheLastMinuteBeforeMidnightInGermany_thenItIsStillTheSameDay() {
    // When — 22:59 UTC ist im November 23:59 in Berlin.
    final LocalDate datum = erzeugtAm("2026-11-17T22:59:00Z").datum();

    // Then
    assertThat(datum).isEqualTo(LocalDate.of(2026, 11, 17));
  }

  @Test
  void datum_givenSummerTime_thenTheBorderIsTwoHoursEarlier() {
    // When — 22:00 UTC ist im Juli schon Mitternacht in Berlin.
    final LocalDate datum = erzeugtAm("2026-07-14T22:00:00Z").datum();

    // Then
    assertThat(datum).isEqualTo(LocalDate.of(2026, 7, 15));
  }

  @Test
  void requireId_givenAStoredReminder_thenReturnsItsId() {
    // Given
    final Zahlungserinnerung gespeichert =
        new Zahlungserinnerung(
            5L, 42L, Instant.parse("2026-11-18T09:00:00Z"), 7L, "rechnung/42/a.pdf", ANFRAGE);

    // When / Then
    assertThat(gespeichert.requireId()).isEqualTo(5L);
  }
}
