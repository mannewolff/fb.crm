package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;

/**
 * Was die eigenen Angaben fuer eine Rechnung tragen muessen (Plan #461, E17) — und ebenso ihre
 * festgeschriebene Kopie, der Absender einer Stornorechnung (Plan #514, E5).
 */
class BelegpflichtangabenTest {

  private static EigeneAngaben mitBank(
      final @Nullable String iban,
      final @Nullable String kontoinhaber,
      final @Nullable String bisherigeBankverbindung) {
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    return new EigeneAngaben(
        voll.name(),
        voll.berufsbezeichnung(),
        voll.anschrift(),
        voll.email(),
        voll.telefon(),
        voll.webadresse(),
        voll.steuernummer(),
        voll.umsatzsteuerId(),
        iban,
        voll.bic(),
        kontoinhaber,
        bisherigeBankverbindung);
  }

  private static EigeneAngaben mitSteuer(
      final @Nullable String steuernummer, final @Nullable String umsatzsteuerId) {
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    return new EigeneAngaben(
        voll.name(),
        voll.berufsbezeichnung(),
        voll.anschrift(),
        voll.email(),
        voll.telefon(),
        voll.webadresse(),
        steuernummer,
        umsatzsteuerId,
        voll.iban(),
        voll.bic(),
        voll.kontoinhaber(),
        voll.bisherigeBankverbindung());
  }

  @Test
  void pruefe_givenVollstaendigeAngaben_thenNothingIsThrown() {
    assertThatCode(
            () ->
                Belegpflichtangaben.pruefe(
                    Rechnungsdoppel.eigeneAngaben(), Rechnungsdoppel.firma()))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_withoutIbanAndKontoinhaber_thenBothFieldsAreNamed() {
    // Given — der alte Freitext steht noch, zaehlt aber nicht mehr (E17).
    final EigeneAngaben eigene = mitBank(null, " ", "MLP Bank Heidelberg");

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(eigene, Rechnungsdoppel.firma()));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("iban", "kontoinhaber");
    assertThat(fehler.felder())
        .containsEntry("iban", List.of(Belegpflichtangaben.ANGABE_FEHLT))
        .doesNotContainKey("bankverbindung");
  }

  @Test
  void pruefe_withoutKontoinhaber_thenOnlyKontoinhaberIsNamed() {
    // Given
    final EigeneAngaben eigene = mitBank("DE02120300000000202051", null, null);

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(eigene, Rechnungsdoppel.firma()));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("kontoinhaber");
  }

  @ParameterizedTest
  @CsvSource(
      value = {"75/123/45678, NULL", "NULL, DE123456789"},
      nullValues = "NULL")
  void pruefe_withOneOfBothSteuerangaben_thenNothingIsThrown(
      final @Nullable String steuernummer, final @Nullable String umsatzsteuerId) {
    assertThatCode(
            () ->
                Belegpflichtangaben.pruefe(
                    mitSteuer(steuernummer, umsatzsteuerId), Rechnungsdoppel.firma()))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_withoutBothSteuerangaben_thenSteuernummerIsNamed() {
    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(mitSteuer(null, null), Rechnungsdoppel.firma()));

    // Then
    assertThat(fehler.felder())
        .containsOnlyKeys("steuernummer")
        .containsEntry("steuernummer", List.of(Belegpflichtangaben.STEUERANGABE_FEHLT));
  }

  /** Eine Kopie der eigenen Angaben mit allem, was eine E-Rechnung verlangt. */
  private static Belegabsender absender(
      final String name,
      final Anschrift anschrift,
      final @Nullable String steuernummer,
      final @Nullable String umsatzsteuerId,
      final @Nullable String iban,
      final @Nullable String kontoinhaber) {
    return new Belegabsender(
        name,
        "Softwarearchitekt",
        anschrift,
        "post@example.org",
        null,
        steuernummer,
        umsatzsteuerId,
        "MLP Bank Heidelberg",
        null,
        iban,
        "COBADEFFXXX",
        kontoinhaber);
  }

  private static Belegabsender vollerAbsender() {
    return absender(
        "Manfred Wolff",
        new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
        "75/123/45678",
        "DE123456789",
        "DE89370400440532013000",
        "Manfred Wolff Beratung");
  }

  @Test
  void pruefeAbsender_givenVollstaendigeAngaben_thenNothingIsThrown() {
    assertThatCode(() -> Belegpflichtangaben.pruefe(vollerAbsender())).doesNotThrowAnyException();
  }

  @Test
  void pruefeAbsender_withoutEveryAngabe_thenTheFelderAndMeldungenAreTheOnesOfTheEigenenAngaben() {
    // Given — dieselben Luecken einmal in den eigenen Angaben, einmal in ihrer Kopie.
    final Anschrift leer = new Anschrift(" ", null, "", null);
    final Belegabsender kopie = absender(" ", leer, null, " ", null, "");
    final EigeneAngaben eigene =
        new EigeneAngaben(null, null, leer, null, null, null, null, null, null, null, null, null);

    // When
    final PflichtangabenFehlen beiDerKopie =
        catchThrowableOfType(PflichtangabenFehlen.class, () -> Belegpflichtangaben.pruefe(kopie));
    final PflichtangabenFehlen beiDenEigenen =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(eigene, Rechnungsdoppel.firma()));

    // Then — dieselben Felder in derselben Reihenfolge mit denselben Meldungen; die Firma zaehlt
    // bei der Kopie nicht.
    assertThat(beiDerKopie.felder())
        .containsExactlyEntriesOf(beiDenEigenen.felder())
        .containsEntry("name", List.of(Belegpflichtangaben.ANGABE_FEHLT))
        .containsEntry("steuernummer", List.of(Belegpflichtangaben.STEUERANGABE_FEHLT));
    assertThat(beiDerKopie.felder().keySet())
        .containsExactly("name", "strasse", "plz", "ort", "iban", "kontoinhaber", "steuernummer");
  }

  @Test
  void pruefeAbsender_withOnlyTheBisherigeBankverbindung_thenIbanAndKontoinhaberAreNamed() {
    // Given — eine aeltere Rechnung trug die Bank nur als Freitext.
    final Belegabsender kopie =
        absender(
            "Manfred Wolff",
            new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
            "75/123/45678",
            null,
            null,
            null);

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(PflichtangabenFehlen.class, () -> Belegpflichtangaben.pruefe(kopie));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("iban", "kontoinhaber");
  }

  @ParameterizedTest
  @CsvSource(
      value = {"75/123/45678, NULL", "NULL, DE123456789"},
      nullValues = "NULL")
  void pruefeAbsender_withOneOfBothSteuerangaben_thenNothingIsThrown(
      final @Nullable String steuernummer, final @Nullable String umsatzsteuerId) {
    // Given
    final Belegabsender voll = vollerAbsender();
    final Belegabsender kopie =
        absender(
            voll.name(),
            voll.anschrift(),
            steuernummer,
            umsatzsteuerId,
            voll.iban(),
            voll.kontoinhaber());

    // Then
    assertThatCode(() -> Belegpflichtangaben.pruefe(kopie)).doesNotThrowAnyException();
  }
}
