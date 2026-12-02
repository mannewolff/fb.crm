package org.mwolff.fbcrm.jahresabschluss.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.rechnung.application.GestellteRechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;

/**
 * Der Anteil je Kunde, wenn die Einnahmen netto des Jahres nicht positiv sind (Plan #514, E17).
 *
 * <p>Eine Stornorechnung zaehlt mit Minus im Jahr ihres Datums (#509, Kriterium 18). Liegen die
 * Einnahmen netto eines Jahres dadurch bei 0 oder darunter, sagt eine Quote nichts: Der Anteil ist
 * dann {@code null}, und die Ansicht zeigt den Strich wie beim Nenner 0. Bei positiven Einnahmen
 * bleibt die Rechnung ueber {@link Quote} unveraendert, und ein Kunde mit Minus traegt einen
 * negativen Anteil. Gruppierung und Reihenfolge prueft {@code JahresabschlussUseCaseTest}.
 */
class KundenblickTest {

  private static GestellteRechnung rechnung(
      final long firmaId,
      final String firmaName,
      final String netto,
      final Rechnungszustand zustand) {
    return new GestellteRechnung(
        LocalDate.of(2025, 6, 1),
        new BigDecimal(netto),
        new BigDecimal(netto),
        new BigDecimal("0.00"),
        zustand,
        firmaId,
        firmaName);
  }

  @Test
  void zeilen_whenTheEinnahmenNettoAreZero_thenEveryAnteilIsNull() {
    // Given — Ursprung und Stornorechnung im selben Jahr heben sich auf.
    final List<GestellteRechnung> rechnungen =
        List.of(
            rechnung(1L, "Adler AG", "1000.00", Rechnungszustand.STORNIERT),
            rechnung(1L, "Adler AG", "-1000.00", Rechnungszustand.STORNORECHNUNG));

    // When
    final List<Kundenzeile> zeilen = Kundenblick.zeilen(rechnungen, new BigDecimal("0.00"));

    // Then
    assertThat(zeilen).containsExactly(new Kundenzeile("Adler AG", new BigDecimal("0.00"), null));
  }

  @Test
  void zeilen_whenTheEinnahmenNettoAreZeroAcrossTwoFirmen_thenNoFirmaGetsAnAnteil() {
    // Given — die Stornorechnung an Birke hebt die Rechnung an Adler im Jahr auf.
    final List<GestellteRechnung> rechnungen =
        List.of(
            rechnung(1L, "Adler AG", "500.00", Rechnungszustand.GESTELLT),
            rechnung(2L, "Birke GmbH", "-500.00", Rechnungszustand.STORNORECHNUNG));

    // When
    final List<Kundenzeile> zeilen = Kundenblick.zeilen(rechnungen, new BigDecimal("0.00"));

    // Then — auch Firmen mit Betrag ungleich 0 tragen keinen Anteil.
    assertThat(zeilen)
        .extracting(Kundenzeile::firmaName, Kundenzeile::anteil)
        .containsExactly(tuple("Adler AG", null), tuple("Birke GmbH", null));
  }

  @Test
  void zeilen_whenTheEinnahmenNettoAreNegative_thenEveryAnteilIsNull() {
    // Given — im Jahr steht nur die Stornorechnung zu einer Rechnung des Vorjahres, dazu eine
    //         kleinere Rechnung an eine zweite Firma.
    final List<GestellteRechnung> rechnungen =
        List.of(
            rechnung(1L, "Adler AG", "-1000.00", Rechnungszustand.STORNORECHNUNG),
            rechnung(2L, "Birke GmbH", "200.00", Rechnungszustand.GESTELLT));

    // When
    final List<Kundenzeile> zeilen = Kundenblick.zeilen(rechnungen, new BigDecimal("-800.00"));

    // Then — ohne die Regel staenden dort −25,0 % und 125,0 %.
    assertThat(zeilen)
        .extracting(Kundenzeile::firmaName, Kundenzeile::netto, Kundenzeile::anteil)
        .containsExactly(
            tuple("Birke GmbH", new BigDecimal("200.00"), null),
            tuple("Adler AG", new BigDecimal("-1000.00"), null));
  }

  @Test
  void zeilen_whenTheEinnahmenNettoArePositive_thenAKundeInTheMinusHasANegativeAnteil() {
    // Given — Birke hat eine Stornorechnung zu einer Rechnung des Vorjahres.
    final List<GestellteRechnung> rechnungen =
        List.of(
            rechnung(1L, "Adler AG", "1200.00", Rechnungszustand.BEZAHLT),
            rechnung(2L, "Birke GmbH", "-200.00", Rechnungszustand.STORNORECHNUNG));

    // When
    final List<Kundenzeile> zeilen = Kundenblick.zeilen(rechnungen, new BigDecimal("1000.00"));

    // Then — 1.200 von 1.000 sind 120,0 %, −200 von 1.000 sind −20,0 %.
    assertThat(zeilen)
        .containsExactly(
            new Kundenzeile("Adler AG", new BigDecimal("1200.00"), new BigDecimal("120.0")),
            new Kundenzeile("Birke GmbH", new BigDecimal("-200.00"), new BigDecimal("-20.0")));
  }

  @Test
  void zeilen_whenTheEinnahmenNettoAreJustAboveZero_thenTheAnteilIsComputed() {
    // Given — ein Cent Einnahmen: die Grenze liegt bei „nicht ueber 0", nicht darunter.
    final List<GestellteRechnung> rechnungen =
        List.of(rechnung(1L, "Adler AG", "0.01", Rechnungszustand.GESTELLT));

    // When / Then
    assertThat(Kundenblick.zeilen(rechnungen, new BigDecimal("0.01")))
        .containsExactly(
            new Kundenzeile("Adler AG", new BigDecimal("0.01"), new BigDecimal("100.0")));
  }
}
