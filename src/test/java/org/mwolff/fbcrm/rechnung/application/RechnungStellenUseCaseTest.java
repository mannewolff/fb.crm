package org.mwolff.fbcrm.rechnung.application;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngabenRepository;
import org.mwolff.fbcrm.firma.application.FirmaNichtGefunden;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Briefbogen;
import org.mwolff.fbcrm.rechnung.domain.BriefbogenRepository;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierblatt;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierspeicher;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.Nummernkreis;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Randmasse;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Das Stellen einer Rechnung: Nummer, Festschreibung, Dokument (#160, Kriterien 5, 13 bis 16, 18
 * und 27; Plan #169, E7).
 *
 * <p>Gegenstand ist vor allem die <b>Reihenfolge</b> der Schritte, denn an ihr haengt die
 * Lueckenlosigkeit des Nummernkreises: Erst wird die gestellte Rechnung geschrieben, dann entsteht
 * ihr Dokument. Ein Druck, der vorher liefe und scheiterte, verbrauchte eine Nummer, die nirgends
 * steht. Umgekehrt wird gar nicht gedruckt, wenn die Nummer schon vergeben ist — das Objekt im
 * Speicher waere eine Waise.
 *
 * <p>Daneben die Abweisungen, die alle <b>vor</b> dem Zug aus dem Nummernkreis liegen, und der
 * Sprung des Angebots auf „abgerechnet", der nur mit gestellten Rechnungen rechnet: Ein Entwurf
 * kann noch geloescht werden, und dann waere das Angebot zu frueh abgerechnet (Manne, 2026-09-30).
 *
 * <p>Beim Schritt „Dokument" waehlt der Anwendungsfall den Satz (Plan #363, E3, E7, E18): Mit
 * hinterlegtem Briefpapier setzt {@link Briefbogenlayout} und das Briefpapier geht als Untergrund
 * an den Drucker, ohne setzt {@link Rechnungslayout} wie bisher und der Untergrund ist {@code
 * null}.
 *
 * <p>Zuerst aber der Stand des Entwurfs (#411, Kriterium 5; Plan #415, E10, E14): Wer auf einem
 * alten Stand stellt, wird abgewiesen, bevor eine Nummer gezogen wird. Es zaehlt allein der Entwurf
 * — Einstellungen, Eigene Angaben, Briefbogen und das Angebot gelten, wie sie sind.
 */
@ExtendWith(MockitoExtension.class)
class RechnungStellenUseCaseTest {

  private static final long ENTWURF = 2L;
  private static final Instant JETZT = Instant.parse("2026-09-30T10:00:00Z");
  private static final BigDecimal STEUERSATZ = new BigDecimal("19.00");
  private static final int ZAHLUNGSZIEL = 14;
  private static final String MUSTER_MIT_JAHR = "{NNNN}-{JJJJ}";
  private static final String MUSTER_OHNE_JAHR = "R-{NNN}";
  private static final String NUMMER = "0001-2026";
  private static final byte[] PDF = "%PDF-1.7 Rechnung".getBytes(UTF_8);
  private static final byte[] CII = "<rsm:CrossIndustryInvoice/>".getBytes(UTF_8);
  private static final String SCHLUESSEL = "rechnung/2/beleg.pdf";

  /** Der Stand, auf dem Manfred den Entwurf geoeffnet hat — der des frischen Entwurfs. */
  private static final long GELESEN = 0L;

  /** Das handelnde Konto. */
  private static final long MANFRED = 31L;

  /** Das Konto, das inzwischen geaendert hat. */
  private static final long ANNA = 30L;

  private static final Instant ANNAS_AENDERUNG = Instant.parse("2026-09-30T09:42:00Z");

  /** Die IBAN, die Anna inzwischen in den Eigenen Angaben hinterlegt hat. */
  private static final String NEUE_IBAN = "DE89370400440532013000";

  /** Die Raender aus Kriterium 15 in Zehntel-Millimetern. */
  private static final Randmasse VORGABE = new Randmasse(250, 200, 985, 200, 200, 200);

  private static final Briefbogen OHNE_BRIEFPAPIER = new Briefbogen(null, true, true, VORGABE);

  private static final Briefbogen MIT_BRIEFPAPIER =
      new Briefbogen(
          new Briefpapierblatt("briefpapier/kopf.pdf", "kopf.pdf", 4_321L, 1), true, true, VORGABE);

  private static final byte[] BRIEFPAPIER = "%PDF-1.7 Briefpapier".getBytes(UTF_8);

  private static final Anschrift LEER = new Anschrift(null, null, null, null);

  private static final EigeneAngaben OHNE_ANGABEN =
      new EigeneAngaben(null, null, LEER, null, null, null, null, null, null, null, null, null);

  @Mock private RechnungRepository rechnungen;
  @Mock private AngebotRepository angebote;
  @Mock private FirmaRepository firmen;
  @Mock private EigeneAngabenRepository eigeneAngaben;
  @Mock private RechnungseinstellungenRepository einstellungen;
  @Mock private Nummernkreis nummernkreis;
  @Mock private Rechnungsnummern rechnungsnummern;
  @Mock private Belegdrucker drucker;
  @Mock private ERechnungsschreiber schreiber;
  @Mock private DokumentSpeicher dokumente;
  @Mock private BriefbogenRepository briefboegen;
  @Mock private Briefpapierspeicher briefpapier;

  @Captor private ArgumentCaptor<Rechnung> festgeschrieben;
  @Captor private ArgumentCaptor<List<Druckelement>> gesetzt;
  @Captor private ArgumentCaptor<Angebot> fortgeschrieben;

  private RechnungStellenUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase =
        new RechnungStellenUseCase(
            rechnungen,
            angebote,
            firmen,
            eigeneAngaben,
            einstellungen,
            nummernkreis,
            rechnungsnummern,
            drucker,
            schreiber,
            dokumente,
            briefboegen,
            briefpapier,
            Clock.fixed(JETZT, ZoneOffset.UTC));
  }

  /** Die beiden Lagen, in denen genau eine der zwei Steuerangaben steht (Kriterium 13). */
  private static Stream<EigeneAngaben> eineVonBeidenSteuerangaben() {
    return Stream.of(mitSteuerangaben("75/123/45678", null), mitSteuerangaben(null, "DE123456789"));
  }

  private static EigeneAngaben mitSteuerangaben(
      final String steuernummer, final String umsatzsteuerId) {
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

  /** Ohne IBAN und Kontoinhaber; der bisherige Freitext steht noch, zaehlt aber nicht (E17). */
  private static EigeneAngaben ohneBankverbindung() {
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
        null,
        voll.bic(),
        null,
        "MLP Bank Heidelberg");
  }

  /** Das bestellte Angebot mit nur der Beratung: 160 Stunden zu 100,00 €. */
  private static Angebot angebotMitBeratung() {
    return Rechnungsdoppel.angebot(Angebotsstatus.BESTELLT, List.of(Rechnungsdoppel.BERATUNG));
  }

  private static Rechnung entwurfUeber(final String menge) {
    return Rechnungsdoppel.entwurf(ENTWURF, List.of(Rechnungsdoppel.beratung(menge)));
  }

  private static Rechnung gestelltUeber(final String menge) {
    return Rechnungsdoppel.gestellt(ENTWURF, NUMMER, List.of(Rechnungsdoppel.beratung(menge)));
  }

  private void entwurfLiegt(final Rechnung entwurf) {
    when(rechnungen.findByIdMitSperre(ENTWURF)).thenReturn(Optional.of(entwurf));
  }

  private void angabenSind(final Firma firma, final EigeneAngaben eigene) {
    when(angebote.findByIdMitSperre(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(angebotMitBeratung()));
    when(firmen.findById(Rechnungsdoppel.FIRMA)).thenReturn(Optional.of(firma));
    when(eigeneAngaben.lies()).thenReturn(eigene);
    // Gelesen werden die Einstellungen schon vor den Pflichtangaben (Plan #461, E18); wer bis zum
    // Nummernkreis kommt, legt sie mit nummerWirdGezogen neu fest.
    lenient()
        .when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(
                new Nummernmuster(MUSTER_MIT_JAHR), STEUERSATZ, ZAHLUNGSZIEL, false));
  }

  private void nummerWirdGezogen(final String muster, final int laufend) {
    when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(new Nummernmuster(muster), STEUERSATZ, ZAHLUNGSZIEL, false));
    when(nummernkreis.ziehe(anyInt())).thenReturn(laufend);
  }

  private void schreibenUndDruckenGelingen() {
    schreibenUndDruckenGelingen(OHNE_BRIEFPAPIER);
  }

  private void schreibenUndDruckenGelingen(final Briefbogen bogen) {
    when(briefboegen.lies()).thenReturn(bogen);
    when(rechnungen.saveAndFlush(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
    when(rechnungen.save(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
    when(schreiber.cii(any())).thenReturn(CII);
    when(drucker.druckeERechnung(any(), any(), eq(CII))).thenReturn(PDF);
    when(dokumente.lege(ENTWURF, PDF)).thenReturn(SCHLUESSEL);
  }

  /**
   * Der ganze Weg: ein stellbarer Entwurf, vollstaendige Angaben, freie Nummer.
   *
   * @param entwurf der Entwurf, der gestellt wird
   * @param danach die Rechnungen, die das Angebot nach dem Festschreiben traegt
   */
  private Rechnung derWegGelingt(final Rechnung entwurf, final List<Rechnung> danach) {
    return derWegGelingt(entwurf, danach, OHNE_BRIEFPAPIER);
  }

  /**
   * Der ganze Weg auf einem bestimmten Briefbogen.
   *
   * @param bogen der Briefbogen, wie der Bestand ihn im Augenblick des Drucks liefert
   */
  private Rechnung derWegGelingt(
      final Rechnung entwurf, final List<Rechnung> danach, final Briefbogen bogen) {
    entwurfLiegt(entwurf);
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    schreibenUndDruckenGelingen(bogen);
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(danach);
    return useCase.stelle(ENTWURF, GELESEN, MANFRED);
  }

  @Test
  void stelle_withAnUnknownRechnung_thenNotFound() {
    // Given
    when(rechnungen.findByIdMitSperre(ENTWURF)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungNichtGefunden.class);
    verifyNoInteractions(nummernkreis, drucker, dokumente);
  }

  @Test
  void stelle_atAnAlreadyGestellteRechnung_thenConflict() {
    // Given — eine zweite Nummer auf derselben Rechnung risse ein Loch in den Nummernkreis.
    entwurfLiegt(gestelltUeber("80.00"));

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungszustandPasstNicht.class);
    verifyNoInteractions(nummernkreis, drucker, dokumente);
  }

  @Test
  void stelle_withoutAPosition_thenUnprocessable() {
    // Given — ein Entwurf ueber nichts ist keine Rechnung (Kriterium 5).
    entwurfLiegt(Rechnungsdoppel.entwurf(ENTWURF, List.of()));

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungOhnePosition.class);
    verifyNoInteractions(nummernkreis, drucker, dokumente);
  }

  @Test
  void stelle_whenTheAngebotIsMissing_thenItIsAContradictionInTheBestand() {
    // Given — Angebote werden nie geloescht.
    entwurfLiegt(entwurfUeber("80.00"));
    when(angebote.findByIdMitSperre(Rechnungsdoppel.ANGEBOT)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(AngebotNichtGefunden.class);
  }

  @Test
  void stelle_whenTheFirmaIsMissing_thenItIsAContradictionInTheBestand() {
    // Given — Firmen werden nie geloescht, nur stillgelegt.
    entwurfLiegt(entwurfUeber("80.00"));
    when(angebote.findByIdMitSperre(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(angebotMitBeratung()));
    when(firmen.findById(Rechnungsdoppel.FIRMA)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(FirmaNichtGefunden.class);
  }

  @Test
  void stelle_withoutIbanAndKontoinhaber_thenBothFieldsAreNamed() {
    // Given — ohne Bankverbindung kann der Kunde nicht zahlen (#460, Kriterium 12).
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), ohneBankverbindung());

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> useCase.stelle(ENTWURF, GELESEN, MANFRED));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("iban", "kontoinhaber");
    verifyNoInteractions(nummernkreis, drucker, dokumente);
  }

  @Test
  void stelle_withoutSteuernummerAndUmsatzsteuerId_thenTheSteuernummerIsNamed() {
    // Given — eine von beiden muss auf dem Beleg stehen; welche, bleibt frei.
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), mitSteuerangaben(null, null));

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> useCase.stelle(ENTWURF, GELESEN, MANFRED));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("steuernummer");
  }

  @ParameterizedTest
  @MethodSource("eineVonBeidenSteuerangaben")
  void stelle_withOnlyOneOfTheSteuerangaben_thenTheRechnungIsIssued(final EigeneAngaben eigene) {
    // Given
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), eigene);
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When / Then
    assertThat(useCase.stelle(ENTWURF, GELESEN, MANFRED).nummer()).isEqualTo(NUMMER);
  }

  @Test
  void stelle_withoutAnyPflichtangabe_thenEveryMissingFieldIsNamedAtOnce() {
    // Given — alles fehlt: die eigenen Angaben und die Angaben der Firma.
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(
        new Firma(
            Long.valueOf(Rechnungsdoppel.FIRMA),
            " ",
            new Anschrift(null, null, null, "DE"),
            null,
            null,
            true,
            Rechnungsdoppel.ANGELEGT,
            Rechnungsdoppel.ANGELEGT,
            0L,
            null),
        OHNE_ANGABEN);

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> useCase.stelle(ENTWURF, GELESEN, MANFRED));

    // Then — eine Antwort nennt alle Felder, nicht nur das erste.
    assertThat(fehler.felder())
        .containsOnlyKeys(
            "name",
            "strasse",
            "plz",
            "ort",
            "iban",
            "kontoinhaber",
            "steuernummer",
            "firma.name",
            "firma.strasse",
            "firma.plz",
            "firma.ort");
  }

  @Test
  void stelle_givenAKundeOutsideDeutschland_thenOutOfScopeWithoutANummer() {
    // Given — „Mit Mehrwertsteuer" stellt fb.crm nur im Inland; die Meldung verweist auf die
    // Auswahl (#542, Kriterium 6; Plan #544, E8).
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(firmaIn("AT"), Rechnungsdoppel.eigeneAngaben());

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungAusserhalbDesUmfangs.class)
        .hasMessage(
            "Diese Rechnung kann fb.crm nicht als E-Rechnung stellen: "
                + "Der Kunde sitzt nicht in Deutschland. Für einen Kunden außerhalb Deutschlands"
                + " unter „Mehrwertsteuer“ einen Grund wählen.");
    verifyNoInteractions(nummernkreis, rechnungsnummern, drucker, dokumente, briefboegen);
    verify(rechnungen, never()).saveAndFlush(any());
    verify(rechnungen, never()).save(any());
    verify(angebote, never()).save(any());
  }

  @Test
  void stelle_givenASteuersatzOfZero_thenOutOfScopeWithoutANummer() {
    // Given — steuerfreie Leistungen deckt fb.crm nicht ab (#460, Kriterium 13).
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(
                new Nummernmuster(MUSTER_MIT_JAHR), new BigDecimal("0.00"), ZAHLUNGSZIEL, false));

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungAusserhalbDesUmfangs.class)
        .hasMessage(
            "Diese Rechnung kann fb.crm nicht als E-Rechnung stellen: "
                + "Der Steuersatz beträgt 0 %.");
    verifyNoInteractions(nummernkreis, rechnungsnummern, drucker, dokumente, briefboegen);
    verify(rechnungen, never()).saveAndFlush(any());
    verify(rechnungen, never()).save(any());
  }

  @Test
  void stelle_givenAKundeOutsideDeutschlandAndMissingPflichtangaben_thenOutOfScopeComesFirst() {
    // Given — wer im Ausland abrechnet, soll nicht erst Angaben nachtragen (Plan #461, E18).
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(firmaIn("AT"), OHNE_ANGABEN);

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungAusserhalbDesUmfangs.class);
    verifyNoInteractions(nummernkreis);
  }

  @Test
  void stelle_givenAKundeInDeutschlandWithASteuersatzAboveZero_thenTheEinstellungenAreReadOnce() {
    // Given / When
    derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")));

    // Then — gelesen vor der Pruefung, weitergereicht an die Festschreibung (E18).
    verify(einstellungen).lies();
  }

  /** Die Firma mit vollstaendiger Anschrift in einem anderen Land. */
  private static Firma firmaIn(final String land) {
    return firmaIn(land, null);
  }

  /** Die Firma mit vollstaendiger Anschrift in einem Land und mit der angegebenen USt-IdNr. */
  private static Firma firmaIn(final String land, final @Nullable String umsatzsteuerId) {
    final Firma inland = Rechnungsdoppel.firma();
    final Anschrift anschrift = inland.anschrift();
    return new Firma(
        inland.id(),
        inland.name(),
        new Anschrift(anschrift.strasse(), anschrift.plz(), anschrift.ort(), land),
        null,
        umsatzsteuerId,
        true,
        Rechnungsdoppel.ANGELEGT,
        Rechnungsdoppel.ANGELEGT,
        0L,
        null);
  }

  /** Der Entwurf ueber 80 Stunden mit dem gewaehlten Grund (Plan #544, E1). */
  private static Rechnung entwurfMit(final Steuerbefreiung grund) {
    final Rechnung ohne = entwurfUeber("80.00");
    return ohne.geaendert(
        ohne.rechnungDatum(), ohne.leistungszeitraum(), ohne.positionen(), grund, ohne.updatedAt());
  }

  /** Der Einstellungssatz, wie ihn die Maske der Rechnungseinstellungen fuehrt. */
  private void einstellungssatzIst(final String steuersatz) {
    when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(
                new Nummernmuster(MUSTER_MIT_JAHR),
                new BigDecimal(steuersatz),
                ZAHLUNGSZIEL,
                false));
  }

  /** Grund und Land, die nicht zueinander passen (#542, Kriterien 5 und 16). */
  private static Stream<Arguments> unpassendeGruende() {
    return Stream.of(
        Arguments.of(Steuerbefreiung.GESCHAEFTSKUNDE_EU, "DE", "Deutschland"),
        Arguments.of(Steuerbefreiung.GESCHAEFTSKUNDE_EU, "CH", "Schweiz"),
        Arguments.of(Steuerbefreiung.AUSSERHALB_EU, "FR", "Frankreich"),
        Arguments.of(Steuerbefreiung.AUSSERHALB_EU, "DE", "Deutschland"),
        Arguments.of(Steuerbefreiung.BILDUNGSLEISTUNG, "AT", "Österreich"));
  }

  @ParameterizedTest
  @MethodSource("unpassendeGruende")
  void stelle_givenAGrundThatDoesNotFitTheLand_thenRejectedWithoutANummer(
      final Steuerbefreiung grund, final String land, final String landName) {
    // Given
    entwurfLiegt(entwurfMit(grund));
    angabenSind(firmaIn(land, "XX123"), Rechnungsdoppel.eigeneAngaben());

    // When / Then — die Meldung nennt den Grund mit Namen und das Land (Plan #544, E8).
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(SteuergrundPasstNichtZumLand.class)
        .hasMessage(
            "Der Grund „"
                + grund.anzeigename()
                + "“ passt nicht zum Land des Kunden ("
                + landName
                + ").");
    verifyNoInteractions(nummernkreis, rechnungsnummern, drucker, dokumente, briefboegen);
    verify(rechnungen, never()).saveAndFlush(any());
    verify(rechnungen, never()).save(any());
    verify(angebote, never()).save(any());
  }

  @Test
  void stelle_givenAGrundAndAKundeWithoutLand_thenRejectedWithoutANummer() {
    // Given — ohne Land passt kein Grund, auch nicht „Kunde außerhalb der EU".
    entwurfLiegt(entwurfMit(Steuerbefreiung.AUSSERHALB_EU));
    final Firma ohneLand = firmaIn("CH");
    angabenSind(
        new Firma(
            ohneLand.id(),
            ohneLand.name(),
            new Anschrift("Hauptstrasse 1", "28195", "Bremen", null),
            null,
            null,
            true,
            Rechnungsdoppel.ANGELEGT,
            Rechnungsdoppel.ANGELEGT,
            0L,
            null),
        Rechnungsdoppel.eigeneAngaben());

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(SteuergrundPasstNichtZumLand.class);
    verifyNoInteractions(nummernkreis);
  }

  @Test
  void stelle_givenAGrundThatDoesNotFitTheLandAndMissingPflichtangaben_thenTheLandComesFirst() {
    // Given — #542, Kriterium 5: die Landmeldung kommt vor der Liste fehlender Angaben.
    entwurfLiegt(entwurfMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU));
    angabenSind(firmaIn("CH"), OHNE_ANGABEN);

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(SteuergrundPasstNichtZumLand.class);
    verifyNoInteractions(nummernkreis);
  }

  @Test
  void stelle_givenTheEuGrundWithoutTheUstIdOfTheKunde_thenItIsNamedWithoutANummer() {
    // Given — #542, Kriterium 4.
    entwurfLiegt(entwurfMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU));
    angabenSind(firmaIn("FR"), Rechnungsdoppel.eigeneAngaben());

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> useCase.stelle(ENTWURF, GELESEN, MANFRED));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("firma.umsatzsteuerId");
    verifyNoInteractions(nummernkreis, rechnungsnummern, drucker, dokumente, briefboegen);
    verify(rechnungen, never()).saveAndFlush(any());
  }

  @Test
  void stelle_givenTheEuGrundWithOnlyTheSteuernummer_thenTheOwnUmsatzsteuerIdIsNamed() {
    // Given — beim EU-Grund genuegt die Steuernummer allein nicht (Plan #544, E9).
    entwurfLiegt(entwurfMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU));
    angabenSind(firmaIn("FR", "FR12345678901"), mitSteuerangaben("75/123/45678", null));

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> useCase.stelle(ENTWURF, GELESEN, MANFRED));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("umsatzsteuerId");
    verifyNoInteractions(nummernkreis);
  }

  /** Grund, Land und Einstellungssatz, mit denen ohne Mehrwertsteuer gestellt wird. */
  private static Stream<Arguments> passendeGruende() {
    return Stream.of(
        Arguments.of(Steuerbefreiung.GESCHAEFTSKUNDE_EU, "FR", "19.00"),
        Arguments.of(Steuerbefreiung.AUSSERHALB_EU, "CH", "19.00"),
        Arguments.of(Steuerbefreiung.BILDUNGSLEISTUNG, "DE", "19.00"),
        Arguments.of(Steuerbefreiung.BILDUNGSLEISTUNG, "DE", "0.00"),
        Arguments.of(Steuerbefreiung.AUSSERHALB_EU, "US", "0.00"));
  }

  @ParameterizedTest
  @MethodSource("passendeGruende")
  void stelle_givenAFittingGrund_thenGestelltWithSatzZeroAndTheHinweisWhateverTheEinstellungen(
      final Steuerbefreiung grund, final String land, final String einstellungssatz) {
    // Given — mit Grund spielt der Satz der Einstellungen keine Rolle (Plan #544, E8).
    entwurfLiegt(entwurfMit(grund));
    angabenSind(firmaIn(land, "XX123"), Rechnungsdoppel.eigeneAngaben());
    einstellungssatzIst(einstellungssatz);
    when(nummernkreis.ziehe(anyInt())).thenReturn(1);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then — Satz 0,00 und der Hinweis des Grundes sind festgeschrieben.
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    assertThat(festgeschrieben.getValue())
        .satisfies(
            rechnung -> assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.GESTELLT),
            rechnung -> assertThat(rechnung.nummer()).isEqualTo(NUMMER),
            rechnung -> assertThat(rechnung.steuersatz()).isEqualByComparingTo(BigDecimal.ZERO),
            rechnung -> assertThat(rechnung.steuerbefreiung()).isEqualTo(grund),
            rechnung -> assertThat(rechnung.steuerhinweis()).isEqualTo(grund.hinweis()));
  }

  /** Der Schalter der Betriebsart ist an; der Satz bleibt gespeichert (Plan #608, E1). */
  private void kleinunternehmerMitSatz(final String steuersatz) {
    when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(
                new Nummernmuster(MUSTER_MIT_JAHR),
                new BigDecimal(steuersatz),
                ZAHLUNGSZIEL,
                true));
  }

  /** Der Entwurf ueber 80 Stunden, ohne Grund oder mit dem gewaehlten. */
  private static Rechnung entwurfMitWahl(final @Nullable Steuerbefreiung wahl) {
    return wahl == null ? entwurfUeber("80.00") : entwurfMit(wahl);
  }

  /** Jede Wahl am Entwurf: ohne Grund und jeder waehlbare Grund (#556, Kriterium 4). */
  private static Stream<Arguments> jedeWahl() {
    return Stream.of(
        Arguments.of((Steuerbefreiung) null),
        Arguments.of(Steuerbefreiung.GESCHAEFTSKUNDE_EU),
        Arguments.of(Steuerbefreiung.AUSSERHALB_EU),
        Arguments.of(Steuerbefreiung.BILDUNGSLEISTUNG));
  }

  @ParameterizedTest
  @MethodSource("jedeWahl")
  void stelle_inTheKleinunternehmerBetriebGivenAKundeInOesterreich_thenOutOfScopeWithoutANummer(
      final @Nullable Steuerbefreiung wahl) {
    // Given — #556, Kriterium 7; Plan #608, E7: allein das Land zaehlt, gleich welche Wahl.
    entwurfLiegt(entwurfMitWahl(wahl));
    angabenSind(firmaIn("AT", "ATU12345678"), Rechnungsdoppel.eigeneAngaben());
    kleinunternehmerMitSatz("19.00");

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungAusserhalbDesUmfangs.class)
        .hasMessage(
            "Diese Rechnung kann fb.crm nicht als E-Rechnung stellen: "
                + "Der Kunde sitzt nicht in Deutschland. Im Kleinunternehmer-Betrieb stellt fb.crm"
                + " Rechnungen nur an Kunden in Deutschland.");
    verifyNoInteractions(nummernkreis, rechnungsnummern, drucker, dokumente, briefboegen);
    verify(rechnungen, never()).saveAndFlush(any());
    verify(rechnungen, never()).save(any());
    verify(angebote, never()).save(any());
  }

  @Test
  void stelle_inTheKleinunternehmerBetriebGivenAKundeWithoutLand_thenOutOfScope() {
    // Given
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(
        new Firma(
            Rechnungsdoppel.firma().id(),
            Rechnungsdoppel.FIRMENNAME,
            new Anschrift("Hauptstrasse 1", "28195", "Bremen", null),
            null,
            null,
            true,
            Rechnungsdoppel.ANGELEGT,
            Rechnungsdoppel.ANGELEGT,
            0L,
            null),
        Rechnungsdoppel.eigeneAngaben());
    kleinunternehmerMitSatz("19.00");

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungAusserhalbDesUmfangs.class)
        .hasMessageEndingWith(RechnungAusserhalbDesUmfangs.AUSLAND_KLEINUNTERNEHMER);
    verifyNoInteractions(nummernkreis);
  }

  @Test
  void stelle_inTheKleinunternehmerBetriebAbroadAndMissingPflichtangaben_thenTheLandComesFirst() {
    // Given — #556, Kriterium 7: die Meldung kommt vor der Liste fehlender Angaben.
    entwurfLiegt(entwurfMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU));
    angabenSind(firmaIn("AT"), OHNE_ANGABEN);
    kleinunternehmerMitSatz("19.00");

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungAusserhalbDesUmfangs.class)
        .hasMessageEndingWith(RechnungAusserhalbDesUmfangs.AUSLAND_KLEINUNTERNEHMER);
    verifyNoInteractions(nummernkreis);
  }

  @Test
  void
      stelle_inTheKleinunternehmerBetriebInDeutschlandWithMissingPflichtangaben_thenTheyAreNamed() {
    // Given — im Inland greift die Pruefung der Pflichtangaben wie sonst.
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), ohneBankverbindung());
    kleinunternehmerMitSatz("19.00");

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> useCase.stelle(ENTWURF, GELESEN, MANFRED));

    // Then
    assertThat(fehler.felder()).containsOnlyKeys("iban", "kontoinhaber");
    verifyNoInteractions(nummernkreis);
  }

  @ParameterizedTest
  @MethodSource("jedeWahl")
  void stelle_inTheKleinunternehmerBetrieb_thenKleinunternehmerSatzZeroAndTheHinweisAreFest(
      final @Nullable Steuerbefreiung wahl) {
    // Given — #556, Kriterien 4 und 9; Plan #608, E7: die Wahl des Entwurfs wirkt nicht, der
    // wirksame Wert ist die Betriebsart.
    entwurfLiegt(entwurfMitWahl(wahl));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    kleinunternehmerMitSatz("19.00");
    when(nummernkreis.ziehe(anyInt())).thenReturn(1);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    assertThat(festgeschrieben.getValue())
        .satisfies(
            rechnung -> assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.GESTELLT),
            rechnung -> assertThat(rechnung.nummer()).isEqualTo(NUMMER),
            rechnung -> assertThat(rechnung.steuersatz()).isEqualByComparingTo("0.00"),
            rechnung ->
                assertThat(rechnung.steuerbefreiung()).isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER),
            rechnung ->
                assertThat(rechnung.steuerhinweis())
                    .isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER.hinweis())
                    .isEqualTo(
                        "Gemäß § 19 UStG wird keine Umsatzsteuer berechnet (Kleinunternehmer)."));
  }

  @Test
  void stelle_inTheKleinunternehmerBetriebWithASteuersatzOfZero_thenNotRejected() {
    // Given — #556, Kriterium 6: die Meldung „Der Steuersatz beträgt 0 %." kommt nicht.
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    kleinunternehmerMitSatz("0.00");
    when(nummernkreis.ziehe(anyInt())).thenReturn(1);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    final Rechnung gestellt = useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then
    assertThat(gestellt.steuerbefreiung()).isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER);
    assertThat(gestellt.steuersatz()).isEqualByComparingTo("0.00");
  }

  @Test
  void stelle_inTheKleinunternehmerBetriebWithTheEuGrund_thenNoEuPflichtangabenAreDemanded() {
    // Given — Plan #608, E7: die Pflichtangaben pruefen mit dem wirksamen Wert. Der Kunde hat
    // keine USt-IdNr., und die eigenen Angaben tragen nur die Steuernummer; mit dem EU-Grund
    // fehlten beide.
    entwurfLiegt(entwurfMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU));
    angabenSind(Rechnungsdoppel.firma(), mitSteuerangaben("75/123/45678", null));
    kleinunternehmerMitSatz("19.00");
    when(nummernkreis.ziehe(anyInt())).thenReturn(1);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    final Rechnung gestellt = useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then
    assertThat(gestellt.steuerbefreiung()).isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER);
  }

  @Test
  void stelle_givenTheEuGrund_thenTheEmpfaengerCarriesTheUstIdOfTheKunde() {
    // Given
    entwurfLiegt(entwurfMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU));
    angabenSind(firmaIn("FR", "FR12345678901"), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then — die Kopie haelt Anschrift, Land und USt-IdNr. des Kunden (#542, Kriterium 8).
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    assertThat(festgeschrieben.getValue().empfaenger())
        .isEqualTo(
            new Belegempfaenger(
                Rechnungsdoppel.FIRMENNAME,
                new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Frankreich"),
                null,
                "FR",
                "FR12345678901"));
  }

  @Test
  void stelle_withMehrwertsteuer_thenTheEmpfaengerCarriesTheUstIdOfTheKundeAsWell() {
    // Given — kopiert wird immer, gedruckt nur beim EU-Grund (Plan #544, E5).
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(firmaIn("DE", "DE987654321"), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    assertThat(festgeschrieben.getValue())
        .satisfies(
            rechnung -> assertThat(rechnung.steuersatz()).isEqualByComparingTo(STEUERSATZ),
            rechnung -> assertThat(rechnung.steuerhinweis()).isNull(),
            rechnung ->
                assertThat(rechnung.empfaenger())
                    .extracting(Belegempfaenger::umsatzsteuerId)
                    .isEqualTo("DE987654321"));
  }

  @Test
  void stelle_thenTheNummerIsDrawnFromTheZaehlerjahrOfTheRechnungDatum() {
    // Given — Kriterium 16: das Jahr des Rechnungsdatums zaehlt, nicht das von heute.
    derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")));

    // Then
    verify(nummernkreis).ziehe(LocalDate.of(2026, 9, 30).getYear());
  }

  @Test
  void stelle_givenAMusterWithoutAJahr_thenOneContinuousKreisCounts() {
    // Given — ohne Jahres-Platzhalter laeuft ein einziger Kreis unter OHNE_JAHR.
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_OHNE_JAHR, 3);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    final Rechnung gestellt = useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then
    verify(nummernkreis).ziehe(Nummernmuster.OHNE_JAHR);
    assertThat(gestellt.nummer()).isEqualTo("R-003");
  }

  @Test
  void stelle_whenTheNummerIsAlreadyTaken_thenConflictBeforeAnyDocument() {
    // Given — ein zurueckgesetzter Zaehler trifft eine Nummer, die schon steht (Kriterium 18).
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    when(rechnungsnummern.vergeben(NUMMER)).thenReturn(true);

    // When / Then — kein Dokument, keine Waise im Speicher.
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungsnummerSchonVergeben.class)
        .hasMessageContaining(NUMMER);
    verifyNoInteractions(drucker, dokumente);
    verify(rechnungen, never()).saveAndFlush(any());
  }

  @Test
  void stelle_whenOnlyANachgetrageneRechnungCarriesTheNummer_thenConflictWithoutWriting() {
    // Given — #254, Kriterium 5: die gezogene Nummer traegt allein eine nachgetragene Rechnung.
    // Gefragt wird ueber beide Bestaende; still uebergangen wird sie nicht.
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    when(rechnungsnummern.vergeben(NUMMER)).thenReturn(true);

    // When / Then — dieselbe Meldung wie heute, und der Zaehler wird kein zweites Mal gezogen.
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungsnummerSchonVergeben.class)
        .hasMessageContaining(NUMMER);
    verify(nummernkreis).ziehe(anyInt());
    verify(rechnungen, never()).saveAndFlush(any());
    verifyNoInteractions(drucker, dokumente);

    // Then — die Frage stellt allein der Dienst, nicht mehr das Repository der Rechnungen.
    verify(rechnungen, never()).existiertNummer(any());
  }

  @Test
  void stelle_whenWritingViolatesTheUniqueNummer_thenConflict() {
    // Given — zwischen Frage und Antwort kann eine zweite Sitzung dieselbe Nummer schreiben.
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    when(rechnungen.saveAndFlush(any()))
        .thenThrow(new DataIntegrityViolationException("rechnung_nummer_key"));

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungsnummerSchonVergeben.class)
        .hasMessageContaining(NUMMER);
    verifyNoInteractions(drucker, dokumente);
  }

  @Test
  void stelle_thenNothingIsPrintedBeforeTheGestellteRechnungIsWritten() {
    // Given / When
    derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")));

    // Then — scheitert der Druck, ist keine Nummer verbraucht.
    final InOrder reihenfolge = inOrder(rechnungen, drucker, dokumente);
    reihenfolge.verify(rechnungen).saveAndFlush(any());
    reihenfolge.verify(drucker).druckeERechnung(any(), isNull(), eq(CII));
    reihenfolge.verify(dokumente).lege(anyLong(), any());
    reihenfolge.verify(rechnungen).save(any());
  }

  @Test
  void stelle_thenTheRechnungCarriesTheEinstellungenAndBothCopies() {
    // Given / When
    derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")));

    // Then — Kriterium 14: Satz, Ziel und die beiden Kopien stehen ab jetzt an der Rechnung.
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    assertThat(festgeschrieben.getValue())
        .satisfies(
            rechnung -> assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.GESTELLT),
            rechnung -> assertThat(rechnung.nummer()).isEqualTo(NUMMER),
            rechnung -> assertThat(rechnung.steuersatz()).isEqualByComparingTo(STEUERSATZ),
            rechnung -> assertThat(rechnung.zahlungszielTage()).isEqualTo(ZAHLUNGSZIEL),
            rechnung -> assertThat(rechnung.gestelltAm()).isEqualTo(JETZT),
            rechnung ->
                assertThat(rechnung.empfaenger())
                    .isEqualTo(
                        new Belegempfaenger(
                            Rechnungsdoppel.FIRMENNAME,
                            new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Deutschland"),
                            null,
                            "DE")),
            rechnung ->
                assertThat(rechnung.absender())
                    .isEqualTo(
                        new Belegabsender(
                            "Manfred Wolff",
                            "Softwarearchitekt",
                            Rechnungsdoppel.eigeneAngaben().anschrift(),
                            "post@example.org",
                            "0421 123456",
                            "75/123/45678",
                            "DE123456789",
                            null,
                            "https://example.org",
                            "DE02120300000000202051",
                            "BYLADEM1001",
                            "Manfred Wolff")));
  }

  @Test
  void stelle_thenTheRechnungCarriesTheKeyOfItsDocument() {
    // Given / When
    final Rechnung gestellt = derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")));

    // Then
    assertThat(gestellt.pdfSchluessel()).isEqualTo(SCHLUESSEL);
  }

  @Test
  void stelle_whenNothingIsOpenInGestellteRechnungen_thenTheAngebotIsAbgerechnet() {
    // Given — die gestellten Rechnungen decken die angebotenen 160 Stunden (Kriterium 27).
    derWegGelingt(entwurfUeber("160.00"), List.of(gestelltUeber("160.00")));

    // Then
    verify(angebote).save(fortgeschrieben.capture());
    assertThat(fortgeschrieben.getValue().status()).isEqualTo(Angebotsstatus.ABGERECHNET);
  }

  @Test
  void stelle_whenOnlyAnEntwurfCarriesTheRest_thenTheAngebotKeepsItsStatus() {
    // Given — 80 gestellt, 80 im zweiten Entwurf: Entwuerfe zaehlen fuer den Sprung nicht mit.
    derWegGelingt(
        entwurfUeber("80.00"),
        List.of(
            gestelltUeber("80.00"),
            Rechnungsdoppel.entwurf(9L, List.of(Rechnungsdoppel.beratung("80.00")))));

    // Then
    verify(angebote, never()).save(any());
  }

  @Test
  void stelle_theLastRechnungAtAStorniertesAngebot_thenTheAngebotIsNotAbgerechnet() {
    // Given — die gestellten Rechnungen decken die 160 Stunden, aber das Angebot ist storniert:
    // Solange es storniert ist, steht die Statuskette still (Plan #332, E2).
    entwurfLiegt(entwurfUeber("160.00"));
    when(angebote.findByIdMitSperre(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.storniert(List.of(Rechnungsdoppel.BERATUNG))));
    when(firmen.findById(Rechnungsdoppel.FIRMA)).thenReturn(Optional.of(Rechnungsdoppel.firma()));
    when(eigeneAngaben.lies()).thenReturn(Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    schreibenUndDruckenGelingen();
    // lenient: Am stornierten Angebot fragt der Anwendungsfall die gestellten Rechnungen gar nicht
    // erst ab. Liefe er doch in die Rechnung, faende er nichts offen und wollte abrechnen (#346).
    lenient()
        .when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("160.00")));

    // When
    final Rechnung gestellt = useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then — gestellt ist sie, nur der Sprung auf „abgerechnet" unterbleibt.
    assertThat(gestellt.nummer()).isEqualTo(NUMMER);
    verify(angebote, never()).save(any());
    verify(rechnungen, never()).findByAngebot(anyLong());
  }

  @Test
  void stelle_thenTheStepsKeepTheirOrder() {
    // Given / When — Sperre, Nummer, Festschreibung, Dokument, Angebot; die Abweisungen davor
    // zeigen die Laeufe oben, die den Nummernkreis gar nicht erst beruehren.
    derWegGelingt(entwurfUeber("160.00"), List.of(gestelltUeber("160.00")));

    // Then — der Briefbogen wird erst im Schritt „Dokument" gelesen, nach der Festschreibung.
    final InOrder reihenfolge =
        inOrder(rechnungen, nummernkreis, schreiber, briefboegen, drucker, dokumente, angebote);
    reihenfolge.verify(rechnungen).findByIdMitSperre(ENTWURF);
    reihenfolge.verify(nummernkreis).ziehe(anyInt());
    reihenfolge.verify(rechnungen).saveAndFlush(any());
    reihenfolge.verify(schreiber).cii(any());
    reihenfolge.verify(briefboegen).lies();
    reihenfolge.verify(drucker).druckeERechnung(any(), any(), any());
    reihenfolge.verify(dokumente).lege(anyLong(), any());
    reihenfolge.verify(rechnungen).save(any());
    reihenfolge.verify(angebote).save(any());
  }

  @Test
  void stelle_givenBriefpapier_thenBriefbogenlayoutUndDerUntergrundGehenAnDenDrucker() {
    // Given — Szenario „Rechnung auf eigenem Briefpapier".
    when(briefpapier.lies("briefpapier/kopf.pdf")).thenReturn(BRIEFPAPIER);

    // When
    derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")), MIT_BRIEFPAPIER);

    // Then — gesetzt auf dem Briefbogen, das Briefpapier Byte fuer Byte als Untergrund.
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    verify(drucker).druckeERechnung(gesetzt.capture(), eq(BRIEFPAPIER), eq(CII));
    assertThat(gesetzt.getValue())
        .isEqualTo(
            Briefbogenlayout.setze(
                Rechnungsbeleg.druckdaten(festgeschrieben.getValue(), null), MIT_BRIEFPAPIER));
  }

  @Test
  void stelle_givenKeinBriefpapier_thenRechnungslayoutUndNullGehenAnDenDrucker() {
    // Given / When — Szenario „Ohne Briefpapier": Schalter und Raender wirken nicht.
    derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")), OHNE_BRIEFPAPIER);

    // Then — der Satz der Kupferwolke wie bisher, kein Untergrund, kein Griff in den Speicher.
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    verify(drucker).druckeERechnung(gesetzt.capture(), isNull(), eq(CII));
    assertThat(gesetzt.getValue())
        .isEqualTo(
            Rechnungslayout.setze(Rechnungsbeleg.druckdaten(festgeschrieben.getValue(), null)));
    verifyNoInteractions(briefpapier);
  }

  /**
   * Die beiden Briefboegen, auf denen das Dokument entsteht: Kupferwolke und eigenes Briefpapier.
   */
  private static Stream<Briefbogen> beideLayouts() {
    return Stream.of(OHNE_BRIEFPAPIER, MIT_BRIEFPAPIER);
  }

  @ParameterizedTest
  @MethodSource("beideLayouts")
  void stelle_givenTheEuGrund_thenTheGedrucktenElementeCarryTheHinweisAndBothUstIds(
      final Briefbogen bogen) {
    // Given — Issue #559: Der festgeschriebene Hinweis und die USt-IdNr. des Kunden muessen auf dem
    // Dokument stehen, das abgelegt wird, nicht nur an der Rechnung. lenient: Ohne Briefpapier
    // greift der Anwendungsfall nicht in den Speicher.
    lenient().when(briefpapier.lies("briefpapier/kopf.pdf")).thenReturn(BRIEFPAPIER);
    entwurfLiegt(entwurfMit(Steuerbefreiung.GESCHAEFTSKUNDE_EU));
    angabenSind(firmaIn("FR", "FR12345678901"), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    schreibenUndDruckenGelingen(bogen);
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then — die Elemente, die an den Drucker gehen, tragen Hinweis, Kunden- und eigene USt-IdNr.;
    // eine Mehrwertsteuerzeile gibt es nicht (Plan #544, E15; #542, Kriterium 4).
    verify(drucker).druckeERechnung(gesetzt.capture(), any(), eq(CII));
    assertThat(gedruckteTexte(gesetzt.getValue()))
        .contains(
            Steuerbefreiung.GESCHAEFTSKUNDE_EU.hinweis(),
            "USt-IdNr.: FR12345678901",
            "USt-IdNr.: DE123456789")
        .noneMatch(text -> text.contains("Mehrwertsteuer"));
  }

  /** Die Texte der gesetzten Elemente in ihrer Reihenfolge. */
  private static List<String> gedruckteTexte(final List<Druckelement> elemente) {
    return elemente.stream()
        .filter(Druckelement.Text.class::isInstance)
        .map(Druckelement.Text.class::cast)
        .map(Druckelement.Text::text)
        .toList();
  }

  @Test
  void stelle_thenTheERechnungIsWrittenFromTheFestgeschriebeneRechnung() {
    // Given / When — Plan #461, E19: die XML aus derselben festgeschriebenen Rechnung wie der Satz.
    derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")));

    // Then
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    verify(schreiber).cii(Rechnungsbeleg.erechnungsdaten(festgeschrieben.getValue(), null));
  }

  @Test
  void stelle_thenTheDocumentIsAnERechnungAndNeverAnOrdinaryPdf() {
    // Given / When — #460, Kriterium 4: das Dokument der gestellten Rechnung ist die E-Rechnung.
    derWegGelingt(entwurfUeber("80.00"), List.of(gestelltUeber("80.00")));

    // Then — ein gewoehnliches Dokument entsteht nicht.
    verify(drucker, never()).drucke(any(), any());
    verify(dokumente).lege(ENTWURF, PDF);
  }

  @Test
  void stelle_whenTheERechnungCannotBeWritten_thenNothingIsPrintedOrStored() {
    // Given — scheitert die XML, rollt die Transaktion zurueck; gedruckt und abgelegt wird nichts.
    entwurfLiegt(entwurfUeber("80.00"));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    when(rechnungen.saveAndFlush(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
    when(schreiber.cii(any())).thenThrow(new IllegalStateException("XML kaputt"));

    // When / Then
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(IllegalStateException.class);
    verifyNoInteractions(drucker, dokumente);
    verify(rechnungen, never()).save(any());
  }

  @Test
  @DisplayName("Szenario: Rechnung auf veraltetem Stand stellen")
  void stelle_givenAnOutdatedEntwurf_thenNothingIsGestelltAndAnnaIsNamed() {
    // Given — Manfred hat den Entwurf auf Stand 0 geoeffnet; Anna hat inzwischen eine Menge
    // geaendert, der Entwurf steht auf Stand 1.
    entwurfLiegt(Rechnungsdoppel.aufStand(entwurfUeber("60.00"), 1L, ANNA, ANNAS_AENDERUNG));

    // When / Then — abgewiesen mit Annas Namen und dem Zeitpunkt ihrer Aenderung.
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .asInstanceOf(InstanceOfAssertFactories.type(RechnungGeaendert.class))
        .satisfies(
            konflikt -> assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET),
            konflikt -> assertThat(konflikt.urheberKonto()).hasValue(ANNA),
            konflikt -> assertThat(konflikt.handelndesKonto()).isEqualTo(MANFRED),
            konflikt -> assertThat(konflikt.zeitpunkt()).hasValue(ANNAS_AENDERUNG));

    // Then — nichts gestellt, der Nummernkreis bleibt auf seinem Stand, kein Dokument entsteht.
    verify(rechnungen).findByIdMitSperre(ENTWURF);
    verifyNoMoreInteractions(rechnungen);
    verifyNoInteractions(
        nummernkreis, rechnungsnummern, einstellungen, drucker, dokumente, briefboegen, angebote);
  }

  @Test
  void stelle_givenAnOutdatedStandOfAnAlreadyGestellteRechnung_thenTheConflictComesFirst() {
    // Given — Anna hat den Entwurf in einem anderen Fenster schon gestellt.
    entwurfLiegt(Rechnungsdoppel.aufStand(gestelltUeber("80.00"), 2L, ANNA, ANNAS_AENDERUNG));

    // When / Then — die Meldung nennt die fremde Aenderung, nicht den Zustand.
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .isInstanceOf(RechnungGeaendert.class);
    verifyNoInteractions(nummernkreis, drucker, dokumente);
  }

  @Test
  void stelle_givenADeletedEntwurf_thenNothingIsGestelltAndTheDeletionIsNamed() {
    // Given — #411, Kriterium 6: Anna hat den Entwurf inzwischen geloescht.
    entwurfLiegt(Rechnungsdoppel.geloescht(ENTWURF, ANNA, ANNAS_AENDERUNG));

    // When / Then — abgewiesen mit Annas Namen und dem Zeitpunkt der Loeschung.
    assertThatThrownBy(() -> useCase.stelle(ENTWURF, GELESEN, MANFRED))
        .asInstanceOf(InstanceOfAssertFactories.type(RechnungGeloescht.class))
        .satisfies(
            konflikt -> assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.GELOESCHT),
            konflikt -> assertThat(konflikt.urheberKonto()).hasValue(ANNA),
            konflikt -> assertThat(konflikt.handelndesKonto()).isEqualTo(MANFRED),
            konflikt -> assertThat(konflikt.zeitpunkt()).hasValue(ANNAS_AENDERUNG));

    // Then — keine Nummer gezogen, kein Dokument, nichts geschrieben.
    verify(rechnungen).findByIdMitSperre(ENTWURF);
    verifyNoMoreInteractions(rechnungen);
    verifyNoInteractions(
        nummernkreis, rechnungsnummern, einstellungen, drucker, dokumente, briefboegen, angebote);
  }

  @Test
  void stelle_givenTheCurrentStand_thenTheGestellteRechnungCarriesTheStellenden() {
    // Given — Anna hat den Entwurf geaendert, Manfred hat danach geoeffnet und legt Stand 1 vor.
    entwurfLiegt(Rechnungsdoppel.aufStand(entwurfUeber("80.00"), 1L, ANNA, ANNAS_AENDERUNG));
    angabenSind(Rechnungsdoppel.firma(), Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen(MUSTER_MIT_JAHR, 1);
    schreibenUndDruckenGelingen();
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("80.00")));

    // When
    useCase.stelle(ENTWURF, 1L, MANFRED);

    // Then — festgeschrieben auf dem vorgelegten Stand; erhoeht wird er erst im Bestand.
    verify(rechnungen).saveAndFlush(festgeschrieben.capture());
    assertThat(festgeschrieben.getValue())
        .satisfies(
            rechnung -> assertThat(rechnung.version()).isEqualTo(1L),
            rechnung -> assertThat(rechnung.geaendertVon()).isEqualTo(MANFRED));
  }

  @Test
  void stelle_whenAngebotAndAngabenChangedMeanwhile_thenTheyDoNotReject() {
    // Given — #411, Kriterium 5: Seit Manfred den Entwurf geoeffnet hat, hat Anna das Angebot
    // geaendert (Stand 5) und Einstellungen, Eigene Angaben und Briefbogen neu gefasst. Sie gelten,
    // wie sie im Augenblick des Stellens sind; vorgelegt wird allein der Stand des Entwurfs.
    entwurfLiegt(entwurfUeber("160.00"));
    when(angebote.findByIdMitSperre(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.aufStand(angebotMitBeratung(), 5L, ANNA)));
    when(firmen.findById(Rechnungsdoppel.FIRMA)).thenReturn(Optional.of(Rechnungsdoppel.firma()));
    when(eigeneAngaben.lies()).thenReturn(mitNeuerBankverbindung());
    nummerWirdGezogen(MUSTER_OHNE_JAHR, 7);
    schreibenUndDruckenGelingen(MIT_BRIEFPAPIER);
    when(briefpapier.lies("briefpapier/kopf.pdf")).thenReturn(BRIEFPAPIER);
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(gestelltUeber("160.00")));

    // When
    final Rechnung gestellt = useCase.stelle(ENTWURF, GELESEN, MANFRED);

    // Then — gestellt mit den Angaben von jetzt, und das Angebot traegt den Stellenden.
    assertThat(gestellt.nummer()).isEqualTo("R-007");
    assertThat(gestellt.absender())
        .satisfies(absender -> assertThat(absender.iban()).isEqualTo(NEUE_IBAN));
    verify(angebote).save(fortgeschrieben.capture());
    assertThat(fortgeschrieben.getValue())
        .satisfies(
            angebot -> assertThat(angebot.status()).isEqualTo(Angebotsstatus.ABGERECHNET),
            angebot -> assertThat(angebot.version()).isEqualTo(5L),
            angebot -> assertThat(angebot.geaendertVon()).isEqualTo(MANFRED));
  }

  @Test
  void stelle_thenTheAngebotIsReadWithItsRowLocked() {
    // Given / When
    derWegGelingt(entwurfUeber("160.00"), List.of(gestelltUeber("160.00")));

    // Then — sperrend gelesen, damit kein Zaehler des Angebots das Stellen abweist (E10).
    verify(angebote).findByIdMitSperre(Rechnungsdoppel.ANGEBOT);
    verify(angebote, never()).findById(anyLong());
  }

  /** Neu gefasste Eigene Angaben: dieselben, nur mit einer neuen Bankverbindung. */
  private static EigeneAngaben mitNeuerBankverbindung() {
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
        NEUE_IBAN,
        voll.bic(),
        voll.kontoinhaber(),
        null);
  }
}
