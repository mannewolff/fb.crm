package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.entry;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Was die eigenen Angaben fuer eine Rechnung tragen muessen (Plan #461, E17) — und ebenso ihre
 * festgeschriebene Kopie, der Absender einer Stornorechnung (Plan #514, E5).
 *
 * <p>Beim Grund „Geschaeftskunde im EU-Ausland" kommen beide USt-IdNr. hinzu, die eigene und die
 * des Kunden (Plan #544, E9; #542, Kriterium 4); die anderen Gruende aendern nichts.
 */
class BelegpflichtangabenTest {

  /** Die USt-IdNr. eines Kunden in Frankreich. */
  private static final String KUNDEN_UST_ID = "FR12345678901";

  /** Die Firma mit vollstaendiger Anschrift und der angegebenen USt-IdNr. */
  private static Firma firmaMitUstId(final @Nullable String umsatzsteuerId) {
    final Firma ohne = Rechnungsdoppel.firma();
    return new Firma(
        ohne.id(),
        ohne.name(),
        ohne.anschrift(),
        ohne.steuernummer(),
        umsatzsteuerId,
        ohne.aktiv(),
        ohne.createdAt(),
        ohne.updatedAt(),
        ohne.version(),
        ohne.geaendertVon());
  }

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
                    Rechnungsdoppel.eigeneAngaben(), Rechnungsdoppel.firma(), null))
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
            () -> Belegpflichtangaben.pruefe(eigene, Rechnungsdoppel.firma(), null));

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
            () -> Belegpflichtangaben.pruefe(eigene, Rechnungsdoppel.firma(), null));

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
                    mitSteuer(steuernummer, umsatzsteuerId), Rechnungsdoppel.firma(), null))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_withoutBothSteuerangaben_thenSteuernummerIsNamed() {
    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(mitSteuer(null, null), Rechnungsdoppel.firma(), null));

    // Then
    assertThat(fehler.felder())
        .containsOnlyKeys("steuernummer")
        .containsEntry("steuernummer", List.of(Belegpflichtangaben.STEUERANGABE_FEHLT));
  }

  @Test
  void pruefe_givenTheEuGrundWithBothUstIds_thenNothingIsThrown() {
    assertThatCode(
            () ->
                Belegpflichtangaben.pruefe(
                    Rechnungsdoppel.eigeneAngaben(),
                    firmaMitUstId(KUNDEN_UST_ID),
                    Steuerbefreiung.GESCHAEFTSKUNDE_EU))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_givenTheEuGrundWithoutBothSteuerangaben_thenOnlyTheUmsatzsteuerIdIsNamed() {
    // When — die Oder-Meldung unter steuernummer entfaellt beim EU-Grund (E9).
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () ->
                Belegpflichtangaben.pruefe(
                    mitSteuer(null, null),
                    firmaMitUstId(KUNDEN_UST_ID),
                    Steuerbefreiung.GESCHAEFTSKUNDE_EU));

    // Then
    assertThat(fehler.felder())
        .containsOnlyKeys("umsatzsteuerId")
        .containsEntry("umsatzsteuerId", List.of(Belegpflichtangaben.ANGABE_FEHLT));
  }

  @Test
  void pruefe_givenTheEuGrundWithOnlyTheSteuernummer_thenTheUmsatzsteuerIdIsNamed() {
    // When — die Steuernummer allein genuegt beim EU-Grund nicht (#542, Kriterium 4).
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () ->
                Belegpflichtangaben.pruefe(
                    mitSteuer("75/123/45678", " "),
                    firmaMitUstId(KUNDEN_UST_ID),
                    Steuerbefreiung.GESCHAEFTSKUNDE_EU));

    // Then
    assertThat(fehler.felder())
        .containsOnlyKeys("umsatzsteuerId")
        .containsEntry("umsatzsteuerId", List.of(Belegpflichtangaben.ANGABE_FEHLT));
  }

  @Test
  void pruefe_givenTheEuGrundWithOnlyTheOwnUmsatzsteuerId_thenNothingIsThrown() {
    assertThatCode(
            () ->
                Belegpflichtangaben.pruefe(
                    mitSteuer(null, "DE123456789"),
                    firmaMitUstId(KUNDEN_UST_ID),
                    Steuerbefreiung.GESCHAEFTSKUNDE_EU))
        .doesNotThrowAnyException();
  }

  @ParameterizedTest
  @CsvSource(
      value = {"NULL", "' '"},
      nullValues = "NULL")
  void pruefe_givenTheEuGrundWithoutTheUstIdOfTheKunde_thenFirmaUmsatzsteuerIdIsNamed(
      final @Nullable String kundenUstId) {
    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () ->
                Belegpflichtangaben.pruefe(
                    Rechnungsdoppel.eigeneAngaben(),
                    firmaMitUstId(kundenUstId),
                    Steuerbefreiung.GESCHAEFTSKUNDE_EU));

    // Then
    assertThat(fehler.felder())
        .containsOnlyKeys("firma.umsatzsteuerId")
        .containsEntry("firma.umsatzsteuerId", List.of(Belegpflichtangaben.ANGABE_FEHLT));
  }

  @Test
  void pruefe_givenTheEuGrundWithoutAnything_thenBothUstIdsAreNamedInTheOrderOfTheMask() {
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
    final Firma ohneAlles =
        new Firma(
            Long.valueOf(Rechnungsdoppel.FIRMA),
            " ",
            new Anschrift(null, null, null, "FR"),
            null,
            null,
            true,
            Rechnungsdoppel.ANGELEGT,
            Rechnungsdoppel.ANGELEGT,
            0L,
            null);

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(leer, ohneAlles, Steuerbefreiung.GESCHAEFTSKUNDE_EU));

    // Then — die eigene USt-IdNr. steht, wo sonst die Oder-Meldung stand; die des Kunden zuletzt.
    assertThat(fehler.felder().keySet())
        .containsExactly(
            "name",
            "strasse",
            "plz",
            "ort",
            "iban",
            "kontoinhaber",
            "umsatzsteuerId",
            "firma.name",
            "firma.strasse",
            "firma.plz",
            "firma.ort",
            "firma.umsatzsteuerId");
  }

  @ParameterizedTest
  @EnumSource(
      value = Steuerbefreiung.class,
      names = {"AUSSERHALB_EU", "BILDUNGSLEISTUNG"})
  void pruefe_givenAnotherGrundWithOnlyTheSteuernummerAndNoKundenUstId_thenNothingIsThrown(
      final Steuerbefreiung grund) {
    assertThatCode(
            () ->
                Belegpflichtangaben.pruefe(
                    mitSteuer("75/123/45678", null), firmaMitUstId(null), grund))
        .doesNotThrowAnyException();
  }

  @ParameterizedTest
  @EnumSource(
      value = Steuerbefreiung.class,
      names = {"AUSSERHALB_EU", "BILDUNGSLEISTUNG"})
  void pruefe_givenAnotherGrundWithoutBothSteuerangaben_thenTheOderMeldungStays(
      final Steuerbefreiung grund) {
    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(mitSteuer(null, null), firmaMitUstId(null), grund));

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
    assertThatCode(() -> Belegpflichtangaben.pruefe(vollerAbsender(), null))
        .doesNotThrowAnyException();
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
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> Belegpflichtangaben.pruefe(kopie, null));
    final PflichtangabenFehlen beiDenEigenen =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(eigene, Rechnungsdoppel.firma(), null));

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
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> Belegpflichtangaben.pruefe(kopie, null));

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
    assertThatCode(() -> Belegpflichtangaben.pruefe(kopie, null)).doesNotThrowAnyException();
  }

  // --- Kopie beim Grund (Plan #544, E9) -----------------------------------------------------

  @Test
  void pruefeAbsender_givenTheEuGrundWithTheOwnUmsatzsteuerId_thenNothingIsThrown() {
    assertThatCode(
            () -> Belegpflichtangaben.pruefe(vollerAbsender(), Steuerbefreiung.GESCHAEFTSKUNDE_EU))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefeAbsender_givenTheEuGrundWithOnlyTheSteuernummer_thenOnlyTheUmsatzsteuerIdIsNamed() {
    // Given — die Steuernummer allein genuegt beim EU-Grund nicht.
    final Belegabsender kopie = kopieMitSteuer("75/123/45678", " ");

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(kopie, Steuerbefreiung.GESCHAEFTSKUNDE_EU));

    // Then — allein die USt-IdNr., ohne Oder-Meldung; die Firma zaehlt bei der Kopie nicht.
    assertThat(fehler.felder())
        .containsOnlyKeys("umsatzsteuerId")
        .containsEntry("umsatzsteuerId", List.of(Belegpflichtangaben.ANGABE_FEHLT));
  }

  @Test
  void pruefeAbsender_givenTheEuGrundWithoutBothSteuerangaben_thenOnlyTheUmsatzsteuerIdIsNamed() {
    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () ->
                Belegpflichtangaben.pruefe(
                    kopieMitSteuer(null, null), Steuerbefreiung.GESCHAEFTSKUNDE_EU));

    // Then
    assertThat(fehler.felder())
        .containsOnlyKeys("umsatzsteuerId")
        .containsEntry("umsatzsteuerId", List.of(Belegpflichtangaben.ANGABE_FEHLT));
  }

  @ParameterizedTest
  @EnumSource(
      value = Steuerbefreiung.class,
      names = {"AUSSERHALB_EU", "BILDUNGSLEISTUNG"})
  void pruefeAbsender_givenAnotherGrundWithOnlyTheSteuernummer_thenNothingIsThrown(
      final Steuerbefreiung grund) {
    assertThatCode(() -> Belegpflichtangaben.pruefe(kopieMitSteuer("75/123/45678", null), grund))
        .doesNotThrowAnyException();
  }

  @ParameterizedTest
  @EnumSource(
      value = Steuerbefreiung.class,
      names = {"AUSSERHALB_EU", "BILDUNGSLEISTUNG"})
  void pruefeAbsender_givenAnotherGrundWithoutBothSteuerangaben_thenTheOderMeldungStays(
      final Steuerbefreiung grund) {
    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class,
            () -> Belegpflichtangaben.pruefe(kopieMitSteuer(null, null), grund));

    // Then
    assertThat(fehler.felder())
        .containsOnlyKeys("steuernummer")
        .containsEntry("steuernummer", List.of(Belegpflichtangaben.STEUERANGABE_FEHLT));
  }

  /** Die volle Kopie mit frei gewaehlten Steuerangaben. */
  private static Belegabsender kopieMitSteuer(
      final @Nullable String steuernummer, final @Nullable String umsatzsteuerId) {
    final Belegabsender voll = vollerAbsender();
    return absender(
        voll.name(),
        voll.anschrift(),
        steuernummer,
        umsatzsteuerId,
        voll.iban(),
        voll.kontoinhaber());
  }

  @Test
  void pruefeFuerErinnerung_givenVollstaendigeAngaben_thenNothingIsThrown() {
    assertThatCode(() -> Belegpflichtangaben.pruefeFuerErinnerung(Rechnungsdoppel.eigeneAngaben()))
        .doesNotThrowAnyException();
  }

  @Test
  void
      pruefeFuerErinnerung_withoutNameStrasseAndIban_thenExactlyTheseThreeWithTheMeldungOfTheErinnerung() {
    // Given — eine leere Strasse zaehlt wie eine fehlende.
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    final EigeneAngaben eigene =
        new EigeneAngaben(
            null,
            voll.berufsbezeichnung(),
            new Anschrift("", "28199", "Bremen", "DE"),
            voll.email(),
            voll.telefon(),
            voll.webadresse(),
            voll.steuernummer(),
            voll.umsatzsteuerId(),
            null,
            voll.bic(),
            voll.kontoinhaber(),
            voll.bisherigeBankverbindung());

    // When
    final ErinnerungsangabenFehlen fehler =
        catchThrowableOfType(
            ErinnerungsangabenFehlen.class, () -> Belegpflichtangaben.pruefeFuerErinnerung(eigene));

    // Then
    final List<String> meldung = List.of("Diese Angabe ist fuer eine Zahlungserinnerung noetig.");
    assertThat(Belegpflichtangaben.ERINNERUNGSANGABE_FEHLT).isEqualTo(meldung.getFirst());
    assertThat(fehler.felder())
        .containsExactly(entry("name", meldung), entry("strasse", meldung), entry("iban", meldung));
  }

  @Test
  void pruefeFuerErinnerung_withoutEveryAngabe_thenAllSixInTheOrderOfTheMask() {
    // Given
    final EigeneAngaben leer =
        new EigeneAngaben(
            " ",
            null,
            new Anschrift(null, null, null, "DE"),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            "MLP Bank Heidelberg");

    // When
    final ErinnerungsangabenFehlen fehler =
        catchThrowableOfType(
            ErinnerungsangabenFehlen.class, () -> Belegpflichtangaben.pruefeFuerErinnerung(leer));

    // Then — ohne Steuerangabe; der alte Freitext der Bankverbindung zaehlt nicht.
    assertThat(fehler.felder().keySet())
        .containsExactly("name", "strasse", "plz", "ort", "iban", "kontoinhaber");
  }

  @Test
  void pruefeFuerErinnerung_withoutSteuernummerAndUmsatzsteuerId_thenNothingIsThrown() {
    assertThatCode(() -> Belegpflichtangaben.pruefeFuerErinnerung(mitSteuer(null, null)))
        .doesNotThrowAnyException();
  }
}
