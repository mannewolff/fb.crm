package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.entry;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.firma.domain.Firma;

/**
 * Was ein Angebotsdokument an eigenen Angaben und an Angaben der Firma braucht (#504, Kriterium 15;
 * Plan #578, E12): Name und Anschrift auf beiden Seiten, keine Steuer- und keine Bankangaben.
 */
class AngebotspflichtangabenTest {

  /** Die eigenen Angaben ohne Steuer- und Bankangaben, sonst vollstaendig. */
  private static EigeneAngaben ohneSteuerUndBank() {
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    return new EigeneAngaben(
        voll.name(),
        voll.berufsbezeichnung(),
        voll.anschrift(),
        voll.email(),
        voll.telefon(),
        voll.webadresse(),
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Die eigenen Angaben mit leerem Feld unter dem angegebenen Namen. */
  private static EigeneAngaben eigeneOhne(final String feld) {
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    final Anschrift a = voll.anschrift();
    return new EigeneAngaben(
        "name".equals(feld) ? null : voll.name(),
        voll.berufsbezeichnung(),
        new Anschrift(
            "strasse".equals(feld) ? " " : a.strasse(),
            "plz".equals(feld) ? null : a.plz(),
            "ort".equals(feld) ? "" : a.ort(),
            a.land()),
        voll.email(),
        voll.telefon(),
        voll.webadresse(),
        voll.steuernummer(),
        voll.umsatzsteuerId(),
        voll.iban(),
        voll.bic(),
        voll.kontoinhaber(),
        voll.bisherigeBankverbindung());
  }

  /** Die Firma mit leerem Feld unter dem angegebenen Namen (ohne Praefix {@code firma.}). */
  private static Firma firmaOhne(final String feld) {
    final Firma voll = Rechnungsdoppel.firma();
    final Anschrift a = voll.anschrift();
    return new Firma(
        voll.id(),
        "name".equals(feld) ? " " : voll.name(),
        new Anschrift(
            "strasse".equals(feld) ? null : a.strasse(),
            "plz".equals(feld) ? " " : a.plz(),
            "ort".equals(feld) ? null : a.ort(),
            a.land()),
        voll.steuernummer(),
        voll.umsatzsteuerId(),
        voll.aktiv(),
        voll.createdAt(),
        voll.updatedAt(),
        voll.version(),
        voll.geaendertVon());
  }

  private static AngebotsangabenFehlen fehlerZu(final EigeneAngaben eigene, final Firma firma) {
    return catchThrowableOfType(
        AngebotsangabenFehlen.class, () -> Angebotspflichtangaben.pruefe(eigene, firma));
  }

  @Test
  void pruefe_givenVollstaendigeAngaben_thenNothingIsThrown() {
    assertThatCode(
            () ->
                Angebotspflichtangaben.pruefe(
                    Rechnungsdoppel.eigeneAngaben(), Rechnungsdoppel.firma()))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_withoutSteuerUndBankangaben_thenNothingIsThrown() {
    // Given — Kriterium 15: fehlende Steuer- oder Bankangaben verhindern das Dokument nicht.
    final EigeneAngaben eigene = ohneSteuerUndBank();

    // When / Then
    assertThatCode(() -> Angebotspflichtangaben.pruefe(eigene, Rechnungsdoppel.firma()))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_withoutFirmenort_thenExactlyFirmaOrtIsNamed() {
    // When
    final AngebotsangabenFehlen fehler =
        fehlerZu(Rechnungsdoppel.eigeneAngaben(), firmaOhne("ort"));

    // Then
    assertThat(fehler.felder())
        .containsExactly(entry("firma.ort", List.of(Angebotspflichtangaben.ANGABE_FEHLT)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"name", "strasse", "plz", "ort"})
  void pruefe_withoutEigeneAngabe_thenExactlyThisFieldIsNamed(final String feld) {
    // When
    final AngebotsangabenFehlen fehler = fehlerZu(eigeneOhne(feld), Rechnungsdoppel.firma());

    // Then
    assertThat(fehler.felder()).containsOnlyKeys(feld);
    assertThat(fehler.felder().get(feld)).containsExactly(Angebotspflichtangaben.ANGABE_FEHLT);
  }

  @ParameterizedTest
  @ValueSource(strings = {"name", "strasse", "plz", "ort"})
  void pruefe_withoutFirmenangabe_thenExactlyThisFieldIsNamed(final String feld) {
    // When
    final AngebotsangabenFehlen fehler = fehlerZu(Rechnungsdoppel.eigeneAngaben(), firmaOhne(feld));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("firma." + feld);
  }

  @Test
  void pruefe_withEverythingMissing_thenAllEightFieldsAreNamedInOrder() {
    // Given
    final EigeneAngaben leer =
        new EigeneAngaben(
            null,
            null,
            new Anschrift(null, null, null, null),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null);
    final Firma voll = Rechnungsdoppel.firma();
    final Firma firma =
        new Firma(
            voll.id(),
            "",
            new Anschrift(null, null, null, null),
            null,
            null,
            true,
            voll.createdAt(),
            voll.updatedAt(),
            0L,
            null);

    // When
    final AngebotsangabenFehlen fehler = fehlerZu(leer, firma);

    // Then
    assertThat(fehler.felder().keySet())
        .containsExactly(
            "name",
            "strasse",
            "plz",
            "ort",
            "firma.name",
            "firma.strasse",
            "firma.plz",
            "firma.ort");
  }

  @Test
  void angabeFehlt_thenTheSentenceOfTheAngebotsdokument() {
    assertThat(Angebotspflichtangaben.ANGABE_FEHLT)
        .isEqualTo("Diese Angabe ist für ein Angebotsdokument nötig.");
  }
}
