package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Was eine Zahlungserinnerung von ihrer Rechnung nennt, und bis wann gezahlt werden soll. */
class ErinnerungsbezugTest {

  private static Erinnerungsbezug am(final LocalDate erinnerungsdatum) {
    return Erinnerungsbezug.von(
        "RE-2026-0042",
        LocalDate.of(2026, 10, 1),
        LocalDate.of(2026, 10, 15),
        new BigDecimal("1190.00"),
        erinnerungsdatum);
  }

  @Test
  void von_givenDasDatumDerErinnerung_thenIstDieFristSiebenKalendertageDanach() {
    // When
    final Erinnerungsbezug bezug = am(LocalDate.of(2026, 11, 18));

    // Then — die Angaben der Rechnung bleiben, wie sie sind (#511, Kriterium 5).
    assertThat(bezug.zahlungsfrist()).isEqualTo(LocalDate.of(2026, 11, 25));
    assertThat(bezug.rechnungsnummer()).isEqualTo("RE-2026-0042");
    assertThat(bezug.rechnungsdatum()).isEqualTo(LocalDate.of(2026, 10, 1));
    assertThat(bezug.faelligkeit()).isEqualTo(LocalDate.of(2026, 10, 15));
    assertThat(bezug.brutto()).isEqualByComparingTo("1190.00");
  }

  @Test
  void von_givenEineFristAufEinemSamstag_thenBleibtSieDort() {
    // Given — der 21.11.2026 ist ein Samstag, die Frist faellt auf den naechsten.
    final LocalDate samstag = LocalDate.of(2026, 11, 21);
    assertThat(samstag.getDayOfWeek()).isEqualTo(DayOfWeek.SATURDAY);

    // When
    final Erinnerungsbezug bezug = am(samstag);

    // Then — kein Verschieben auf den Montag (#511, Kriterium 5).
    assertThat(bezug.zahlungsfrist()).isEqualTo(LocalDate.of(2026, 11, 28));
    assertThat(bezug.zahlungsfrist().getDayOfWeek()).isEqualTo(DayOfWeek.SATURDAY);
  }

  @Test
  void von_givenEinDatumKurzVorMonatsende_thenLaeuftDieFristInDenNaechstenMonat() {
    // When
    final Erinnerungsbezug bezug = am(LocalDate.of(2026, 11, 28));

    // Then
    assertThat(bezug.zahlungsfrist()).isEqualTo(LocalDate.of(2026, 12, 5));
  }
}
