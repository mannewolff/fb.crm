package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Welcher Steuersatz fuer eine Rechnung gilt (#160, Kriterium 14; Plan #544, E3; Plan #608, E4).
 *
 * <p>Vier Zweige: eine gestellte Rechnung mit ihrem festgeschriebenen Satz; ein Entwurf im
 * Kleinunternehmer-Betrieb mit 0, gleich ob ein Grund gewaehlt ist; ein Entwurf mit Grund mit 0;
 * sonst der Satz der Einstellungen.
 */
class GeltenderSteuersatzTest {

  private static final BigDecimal EINSTELLUNGSSATZ = new BigDecimal("19.00");
  private static final Instant JETZT = Instant.parse("2026-10-05T09:00:00Z");

  private static final Rechnungseinstellungen MIT_MEHRWERTSTEUER =
      new Rechnungseinstellungen(new Nummernmuster("R{JJ}-{NNNN}"), EINSTELLUNGSSATZ, 14, false);

  private static final Rechnungseinstellungen KLEINUNTERNEHMER =
      new Rechnungseinstellungen(new Nummernmuster("R{JJ}-{NNNN}"), EINSTELLUNGSSATZ, 14, true);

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
    final BigDecimal satz = GeltenderSteuersatz.fuer(entwurf, MIT_MEHRWERTSTEUER);

    // Then
    assertThat(satz).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(entwurf.brutto(satz)).isEqualByComparingTo(entwurf.netto());
  }

  @Test
  void fuer_anEntwurfWithoutAGrund_thenTheSatzOfTheEinstellungen() {
    // Given
    final Rechnung entwurf = Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("8.00")));

    // When / Then
    assertThat(GeltenderSteuersatz.fuer(entwurf, MIT_MEHRWERTSTEUER))
        .isEqualByComparingTo(EINSTELLUNGSSATZ);
  }

  @Test
  void fuer_anEntwurfWithoutAGrundAndTheSchalterOn_thenZero() {
    // Given — #556, Kriterium 3: im Kleinunternehmer-Betrieb rechnet jeder Entwurf ohne
    // Mehrwertsteuer, auch wenn die Einstellungen einen Satz gespeichert haben.
    final Rechnung entwurf = Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("8.00")));

    // When
    final BigDecimal satz = GeltenderSteuersatz.fuer(entwurf, KLEINUNTERNEHMER);

    // Then
    assertThat(satz).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(entwurf.brutto(satz)).isEqualByComparingTo(entwurf.netto());
  }

  @Test
  void fuer_anEntwurfWithAGrundAndTheSchalterOn_thenZeroAndTheGrundStays() {
    // Given — #556, Kriterium 4: der gewaehlte Grund bleibt gespeichert, wirkt aber nicht.
    final Rechnung entwurf = entwurfMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU);

    // When
    final BigDecimal satz = GeltenderSteuersatz.fuer(entwurf, KLEINUNTERNEHMER);

    // Then
    assertThat(satz).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(entwurf.steuerbefreiung()).isEqualTo(Steuerbefreiung.GESCHAEFTSKUNDE_EU);
  }

  @Test
  void fuer_aGestellteRechnung_thenItsOwnFestgeschriebenerSatz() {
    // Given — gestellt mit 7 Prozent, die Einstellungen sagen heute 19.
    final Rechnung gestellt =
        Rechnungsdoppel.gestellt(2L, "R26-0001", List.of(Rechnungsdoppel.beratung("8.00")));

    // When / Then
    assertThat(GeltenderSteuersatz.fuer(gestellt, MIT_MEHRWERTSTEUER)).isEqualByComparingTo("7.00");
  }

  @Test
  void fuer_aGestellteRechnungWithTheSchalterOn_thenStillItsOwnFestgeschriebenerSatz() {
    // Given — #556, Kriterium 9: ein spaeteres Einschalten beruehrt gestellte Rechnungen nicht.
    final Rechnung gestellt =
        Rechnungsdoppel.gestellt(2L, "R26-0001", List.of(Rechnungsdoppel.beratung("8.00")));

    // When / Then
    assertThat(GeltenderSteuersatz.fuer(gestellt, KLEINUNTERNEHMER)).isEqualByComparingTo("7.00");
  }
}
