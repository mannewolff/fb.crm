package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Welcher Steuersatz fuer eine Rechnung gilt (#160, Kriterium 14; Plan #544, E3).
 *
 * <p>Drei Faelle: Ein Entwurf mit Grund rechnet ohne Mehrwertsteuer, also mit 0; ein Entwurf ohne
 * Grund mit dem Satz der Einstellungen; eine gestellte Rechnung mit ihrem festgeschriebenen Satz.
 */
class GeltenderSteuersatzTest {

  private static final BigDecimal EINSTELLUNGSSATZ = new BigDecimal("19.00");
  private static final Instant JETZT = Instant.parse("2026-10-05T09:00:00Z");

  private static Rechnung entwurfMit(final Steuerbefreiung grund) {
    final Rechnung entwurf = Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("8.00")));
    return entwurf.geaendert(
        LocalDate.of(2026, 10, 5), entwurf.leistungszeitraum(), entwurf.positionen(), grund, JETZT);
  }

  @Test
  void fuer_anEntwurfWithAGrund_thenZero() {
    // Given — #542, Kriterium 2: der Entwurf rechnet ohne Mehrwertsteuer.
    final Rechnung entwurf = entwurfMit(Steuerbefreiung.AUSSERHALB_EU);

    // When
    final BigDecimal satz = GeltenderSteuersatz.fuer(entwurf, EINSTELLUNGSSATZ);

    // Then
    assertThat(satz).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(entwurf.brutto(satz)).isEqualByComparingTo(entwurf.netto());
  }

  @Test
  void fuer_anEntwurfWithoutAGrund_thenTheSatzOfTheEinstellungen() {
    // Given
    final Rechnung entwurf = Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("8.00")));

    // When / Then
    assertThat(GeltenderSteuersatz.fuer(entwurf, EINSTELLUNGSSATZ))
        .isEqualByComparingTo(EINSTELLUNGSSATZ);
  }

  @Test
  void fuer_aGestellteRechnung_thenItsOwnFestgeschriebenerSatz() {
    // Given — gestellt mit 7 Prozent, die Einstellungen sagen heute 19.
    final Rechnung gestellt =
        Rechnungsdoppel.gestellt(2L, "R26-0001", List.of(Rechnungsdoppel.beratung("8.00")));

    // When / Then
    assertThat(GeltenderSteuersatz.fuer(gestellt, EINSTELLUNGSSATZ)).isEqualByComparingTo("7.00");
  }
}
