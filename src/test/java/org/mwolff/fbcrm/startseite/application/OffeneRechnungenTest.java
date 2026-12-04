package org.mwolff.fbcrm.startseite.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.rechnung.application.OffeneRechnung;

/**
 * Die Kennzahl „Offene Rechnungen" mit ihrer Zeile „davon ueberfaellig" (Plan #587, E12; #507,
 * Kriterium 8).
 *
 * <p>{@code ueberfaelligNetto} ist die Summe der Netto-Betraege der ueberfaelligen Rechnungen, 0,00
 * ohne eine solche — wie {@code netto} nach {@code Geldrechnung} auf den Cent. Betrag und Anzahl
 * aller offenen Rechnungen bleiben, wie sie sind.
 */
class OffeneRechnungenTest {

  private static OffeneRechnung offen(
      final String nummer,
      final String netto,
      final @Nullable LocalDate faelligAm,
      final boolean ueberfaellig) {
    return new OffeneRechnung(
        false,
        1L,
        nummer,
        "Adler AG",
        LocalDate.of(2026, 10, 1),
        new BigDecimal(netto),
        faelligAm,
        ueberfaellig);
  }

  @Test
  void aus_withUeberfaellige_thenUeberfaelligNettoIsTheSumOfOnlyThem() {
    // Given — zwei ueberfaellige ueber 360,00 € und 0,50 €, eine noch nicht faellige ueber 140,00 €
    // und ein Nachtrag ohne Faelligkeit ueber 100,00 €.
    final List<OffeneRechnung> offene =
        List.of(
            offen("R26-0001", "360.00", LocalDate.of(2026, 10, 11), true),
            offen("R26-0002", "0.50", LocalDate.of(2026, 10, 12), true),
            offen("R26-0003", "140.00", LocalDate.of(2026, 10, 30), false),
            offen("AR-1", "100.00", null, false));

    // When
    final OffeneRechnungen kennzahl = OffeneRechnungen.aus(offene);

    // Then — „davon ueberfaellig" zaehlt nur die beiden; Betrag und Anzahl zaehlen alle.
    assertThat(kennzahl.ueberfaelligNetto()).isEqualTo(new BigDecimal("360.50"));
    assertThat(kennzahl.netto()).isEqualTo(new BigDecimal("600.50"));
    assertThat(kennzahl.anzahl()).isEqualTo(4);
    assertThat(kennzahl.rechnungen()).isEqualTo(offene);
  }

  @Test
  void aus_withoutUeberfaellige_thenUeberfaelligNettoIsZeroWithCent() {
    // Given — offen, aber nichts ueberfaellig.
    final List<OffeneRechnung> offene =
        List.of(offen("R26-0003", "140.00", LocalDate.of(2026, 10, 30), false));

    // When
    final OffeneRechnungen kennzahl = OffeneRechnungen.aus(offene);

    // Then — 0,00 und nicht nichts: Die Zeile steht immer da.
    assertThat(kennzahl.ueberfaelligNetto()).isEqualTo(new BigDecimal("0.00"));
    assertThat(kennzahl.netto()).isEqualTo(new BigDecimal("140.00"));
  }

  @Test
  void aus_withoutAnyOffene_thenEverythingIsZero() {
    // When
    final OffeneRechnungen kennzahl = OffeneRechnungen.aus(List.of());

    // Then
    assertThat(kennzahl.ueberfaelligNetto()).isEqualTo(new BigDecimal("0.00"));
    assertThat(kennzahl.netto()).isEqualTo(new BigDecimal("0.00"));
    assertThat(kennzahl.anzahl()).isZero();
    assertThat(kennzahl.rechnungen()).isEmpty();
  }
}
