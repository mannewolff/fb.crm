package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;

/**
 * Eine Zeile der gemischten Rechnungsliste (Plan #259, E18; #254, Kriterien 6 und 7).
 *
 * <p>Gegenstand sind die beiden Wege in die Zeile: aus einer von fb.crm geschriebenen Rechnung und
 * aus einer nachgetragenen. Beide tragen die Art und ob ein Dokument hinterlegt ist — fuer beide
 * Arten genau dann, wenn ein {@code pdfSchluessel} da ist.
 */
class RechnungslistenzeileTest {

  private static final LocalDate DATUM = LocalDate.of(2026, 9, 30);

  @Test
  void vonRechnung_thenCarriesItsAngabenAndIsNotNachgetragen() {
    // Given — eine gestellte Rechnung ohne archiviertes Dokument.
    final var rechnung =
        Rechnungsdoppel.gestellt(
            4L, Rechnungsdoppel.ANGEBOT, "R26-0004", List.of(Rechnungsdoppel.beratung("1")), DATUM);

    // When
    final Rechnungslistenzeile zeile =
        Rechnungslistenzeile.vonRechnung(
            rechnung, Rechnungsdoppel.FIRMA, "Adler AG", new BigDecimal("107.00"), null);

    // Then
    assertThat(zeile)
        .isEqualTo(
            new Rechnungslistenzeile(
                false,
                4L,
                "R26-0004",
                Rechnungsdoppel.FIRMA,
                "Adler AG",
                DATUM,
                new BigDecimal("107.00"),
                Rechnungszustand.GESTELLT,
                false,
                Stornoangaben.KEINE));
  }

  @Test
  void vonRechnung_withoutStorno_thenGrundAndBothVerweiseAreNull() {
    // Given
    final var rechnung = Rechnungsdoppel.gestellt(4L, "R26-0004", List.of());

    // When
    final Stornoangaben storno =
        Rechnungslistenzeile.vonRechnung(
                rechnung, Rechnungsdoppel.FIRMA, "Adler AG", BigDecimal.ONE, null)
            .storno();

    // Then
    assertThat(storno.grund()).isNull();
    assertThat(storno.stornorechnung()).isNull();
    assertThat(storno.ursprung()).isNull();
  }

  @Test
  void vonRechnung_forAStornierteRechnung_thenItNamesItsStornorechnungAndItsGrund() {
    // Given — Plan #514, E10: der Verweis steht nur an der Stornorechnung.
    final Rechnung ursprung = Rechnungsdoppel.storniert(4L, "R26-0004");
    final Rechnung storno = Rechnungsdoppel.stornorechnung(5L, ursprung, "R26-0005");

    // When
    final Rechnungslistenzeile zeile =
        Rechnungslistenzeile.vonRechnung(
            ursprung, Rechnungsdoppel.FIRMA, "Adler AG", new BigDecimal("1070.00"), storno);

    // Then
    assertThat(zeile.zustand()).isEqualTo(Rechnungszustand.STORNIERT);
    assertThat(zeile.storno())
        .isEqualTo(
            new Stornoangaben(
                Rechnungsdoppel.RECHNUNGSSTORNOGRUND,
                new Rechnungsverweis(5L, "R26-0005", Rechnungsdoppel.STORNODATUM),
                null));
  }

  @Test
  void vonRechnung_forAStornierteRechnungWithoutItsStornorechnung_thenTheGrundStillComesAlong() {
    // Given — die Gegenseite fehlt; der Grund steht an der Rechnung selbst und geht nicht verloren.
    final Rechnung ursprung = Rechnungsdoppel.storniert(4L, "R26-0004");

    // When
    final Stornoangaben storno =
        Rechnungslistenzeile.vonRechnung(
                ursprung, Rechnungsdoppel.FIRMA, "Adler AG", BigDecimal.ONE, null)
            .storno();

    // Then
    assertThat(storno)
        .isEqualTo(new Stornoangaben(Rechnungsdoppel.RECHNUNGSSTORNOGRUND, null, null));
  }

  @Test
  void vonRechnung_forAStornorechnung_thenItNamesItsUrsprungAndTheGrundOfTheUrsprung() {
    // Given — der Grund steht an der Ursprungsrechnung und gilt an beiden Seiten (E10, E11).
    final Rechnung ursprung = Rechnungsdoppel.storniert(4L, "R26-0004");
    final Rechnung storno = Rechnungsdoppel.stornorechnung(5L, ursprung, "R26-0005");

    // When
    final Rechnungslistenzeile zeile =
        Rechnungslistenzeile.vonRechnung(
            storno, Rechnungsdoppel.FIRMA, "Adler AG", new BigDecimal("-1070.00"), ursprung);

    // Then
    assertThat(zeile.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(zeile.brutto()).isEqualByComparingTo("-1070.00");
    assertThat(zeile.storno())
        .isEqualTo(
            new Stornoangaben(
                Rechnungsdoppel.RECHNUNGSSTORNOGRUND,
                null,
                new Rechnungsverweis(4L, "R26-0004", LocalDate.of(2026, 9, 30))));
  }

  @Test
  void vonRechnung_withAnArchiviertesDokument_thenHatDokument() {
    // Given
    final var rechnung =
        Rechnungsdoppel.gestellt(4L, "R26-0004", List.of(Rechnungsdoppel.beratung("1")))
            .mitDokument("rechnung/4.pdf");

    // When / Then
    assertThat(
            Rechnungslistenzeile.vonRechnung(
                    rechnung, Rechnungsdoppel.FIRMA, "Adler AG", BigDecimal.ONE, null)
                .hatDokument())
        .isTrue();
  }

  @Test
  void vonRechnung_forAnEntwurf_thenTheNummerIsMissing() {
    // Given
    final var entwurf = Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("1")));

    // When
    final Rechnungslistenzeile zeile =
        Rechnungslistenzeile.vonRechnung(
            entwurf, Rechnungsdoppel.FIRMA, "Adler AG", BigDecimal.ONE, null);

    // Then
    assertThat(zeile.nummer()).isNull();
    assertThat(zeile.zustand()).isEqualTo(Rechnungszustand.ENTWURF);
  }

  @Test
  void vonNachtrag_thenCarriesTheBruttoAsErfasstAndIsNachgetragen() {
    // Given — eine nachgetragene Rechnung ohne Original.
    final var nachtrag = Rechnungsdoppel.nachgetragen(4L, "AR-17", DATUM, "100.00", "119.00", null);

    // When
    final Rechnungslistenzeile zeile = Rechnungslistenzeile.vonNachtrag(nachtrag, "Adler AG");

    // Then
    assertThat(zeile)
        .isEqualTo(
            new Rechnungslistenzeile(
                true,
                4L,
                "AR-17",
                Rechnungsdoppel.FIRMA,
                "Adler AG",
                DATUM,
                new BigDecimal("119.00"),
                Rechnungszustand.GESTELLT,
                false,
                Stornoangaben.KEINE));
  }

  @Test
  void vonNachtrag_withAnOriginal_thenHatDokument() {
    // Given
    final var nachtrag =
        Rechnungsdoppel.nachgetragen(4L, "AR-17", DATUM, "100.00", "119.00", "nachtrag/4.pdf");

    // When / Then
    assertThat(Rechnungslistenzeile.vonNachtrag(nachtrag, "Adler AG").hatDokument()).isTrue();
  }
}
