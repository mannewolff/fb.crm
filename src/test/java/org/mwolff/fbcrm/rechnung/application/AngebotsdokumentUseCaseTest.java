package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.application.AngebotGeaendert;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.application.AngebotsanlageUseCase;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsanlage;
import org.mwolff.fbcrm.angebot.domain.Angebotsposition;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.angebot.domain.Vorschauart;
import org.mwolff.fbcrm.common.Abrechnungsmodus;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngabenRepository;
import org.mwolff.fbcrm.firma.application.FirmaNichtGefunden;
import org.mwolff.fbcrm.firma.domain.Ansprechpartner;
import org.mwolff.fbcrm.firma.domain.AnsprechpartnerRepository;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.AngebotseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotsnummernkreis;
import org.mwolff.fbcrm.rechnung.domain.Briefbogen;
import org.mwolff.fbcrm.rechnung.domain.BriefbogenRepository;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierblatt;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierspeicher;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Randmasse;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Das Erzeugen eines Angebotsdokuments ohne Datenbank (fachliche Quelle #504; Plan #578, E5, E6, E9
 * bis E12).
 *
 * <p>Hier steht die <b>Reihenfolge der Abweisungen</b> aus E6 — jede Abweisung vor der naechsten,
 * und keine kostet eine Nummer —, die Wahl des Jahres in der Geschaeftszone und was auf dem
 * Dokument steht. Sperre, Nebenlaeufigkeit und das Zurueckrollen zeigt {@code AngebotsdokumentIT}
 * gegen die echte Datenbank.
 */
@ExtendWith(MockitoExtension.class)
class AngebotsdokumentUseCaseTest {

  private static final long ANGEBOT = 7L;
  private static final long FIRMA = 3L;
  private static final long ANNA = 11L;
  private static final long STAND = 4L;
  private static final long KONTO = 21L;
  private static final long KOLLEGIN = 22L;
  private static final Instant GEAENDERT = Instant.parse("2026-11-02T09:15:00Z");

  /** Kurz vor Mitternacht UTC am Silvesterabend — in Berlin ist es schon 2027 (E5). */
  private static final Instant SILVESTER = Instant.parse("2026-12-31T23:30:00Z");

  private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1'};

  private static final Randmasse VORGABE = new Randmasse(250, 200, 985, 200, 200, 200);

  @Mock private AngebotRepository angebote;
  @Mock private FirmaRepository firmen;
  @Mock private AnsprechpartnerRepository ansprechpartner;
  @Mock private EigeneAngabenRepository eigeneAngaben;
  @Mock private RechnungseinstellungenRepository rechnungseinstellungen;
  @Mock private AngebotseinstellungenRepository angebotseinstellungen;
  @Mock private Angebotsnummernkreis nummernkreis;
  @Mock private BriefbogenRepository briefboegen;
  @Mock private Briefpapierspeicher briefpapier;
  @Mock private AngebotsanlageUseCase anlagen;

  private final Mitschrift drucker = new Mitschrift();

  private AngebotsdokumentUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase =
        new AngebotsdokumentUseCase(
            angebote,
            firmen,
            ansprechpartner,
            eigeneAngaben,
            rechnungseinstellungen,
            angebotseinstellungen,
            nummernkreis,
            drucker,
            briefboegen,
            briefpapier,
            anlagen,
            Clock.fixed(SILVESTER, ZoneOffset.UTC));
  }

  // ---------------------------------------------------------------- Bausteine

  private static Angebotsposition position(
      final String bezeichnung, final String menge, final String einzelpreis) {
    return new Angebotsposition(
        null,
        bezeichnung,
        Abrechnungsmodus.AUFWAND,
        new BigDecimal(menge),
        Einheit.STUNDE,
        new BigDecimal(einzelpreis),
        Year.of(2026),
        null);
  }

  private static final List<Angebotsposition> ZWEI_POSITIONEN =
      List.of(position("Konzeption", "10.00", "100.00"), position("Umsetzung", "2.50", "100.00"));

  private static Angebot angebot(
      final Angebotsstatus status,
      final boolean storniert,
      final @Nullable String nummer,
      final @Nullable Long ansprechpartnerId,
      final List<Angebotsposition> positionen) {
    return new Angebot(
        ANGEBOT,
        FIRMA,
        ansprechpartnerId,
        status.intern(),
        status,
        storniert,
        null,
        LocalDate.of(2026, 11, 2),
        nummer,
        LocalDate.of(2026, 11, 30),
        "Website-Relaunch",
        "Neugestaltung der Website",
        positionen,
        GEAENDERT,
        GEAENDERT,
        STAND,
        Long.valueOf(KOLLEGIN));
  }

  private static Angebot offen() {
    return angebot(Angebotsstatus.ANGELEGT, false, null, null, ZWEI_POSITIONEN);
  }

  private static Firma firma(final @Nullable String ort, final String land) {
    return new Firma(
        FIRMA,
        "Adler AG",
        new Anschrift("Hauptstrasse 1", "28195", ort, land),
        null,
        null,
        true,
        GEAENDERT,
        GEAENDERT,
        0L,
        null);
  }

  private static EigeneAngaben eigene() {
    return new EigeneAngaben(
        "Manfred Wolff",
        "Softwarearchitekt",
        new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
        "post@example.org",
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  private static Rechnungseinstellungen satz(final String steuersatz) {
    return satz(steuersatz, false);
  }

  private static Rechnungseinstellungen satz(
      final String steuersatz, final boolean kleinunternehmer) {
    return new Rechnungseinstellungen(
        new Nummernmuster("{NNNN}-{JJJJ}"), new BigDecimal(steuersatz), 14, kleinunternehmer);
  }

  private void liegtVor(final Angebot angebot) {
    when(angebote.findByIdMitSperre(ANGEBOT)).thenReturn(Optional.of(angebot));
  }

  private void geprueft(final Angebot angebot, final Firma firma, final String steuersatz) {
    geprueft(angebot, firma, satz(steuersatz));
  }

  private void geprueft(
      final Angebot angebot, final Firma firma, final Rechnungseinstellungen einstellungen) {
    liegtVor(angebot);
    when(firmen.findById(FIRMA)).thenReturn(Optional.of(firma));
    when(rechnungseinstellungen.lies()).thenReturn(einstellungen);
  }

  private void bereit(final Angebot angebot) {
    geprueft(angebot, firma("Bremen", "DE"), "19.00");
    when(eigeneAngaben.lies()).thenReturn(eigene());
    when(briefboegen.lies()).thenReturn(new Briefbogen(null, true, true, VORGABE));
    when(anlagen.ladeHoch(eq(ANGEBOT), anyString(), any(InputStream.class), anyLong()))
        .thenAnswer(
            aufruf ->
                new Angebotsanlage(
                    99L,
                    ANGEBOT,
                    aufruf.getArgument(1),
                    aufruf.getArgument(3),
                    Vorschauart.PDF,
                    "angebot/7/x",
                    SILVESTER));
  }

  private void ziehtSieben() {
    when(angebotseinstellungen.lies())
        .thenReturn(new Angebotseinstellungen(new Nummernmuster("AN-{JJJJ}-{NNNN}")));
    when(nummernkreis.ziehe(2027)).thenReturn(7);
  }

  private void keineNummerVerbraucht() {
    verifyNoInteractions(nummernkreis, anlagen);
    verify(angebote, never()).vergibNummer(anyLong(), anyString());
    assertThat(drucker.elemente).isEmpty();
  }

  // ---------------------------------------------------------------- Abweisungen in Reihenfolge

  @Test
  void erzeuge_withAnUnknownAngebot_thenNotFound() {
    // Given
    when(angebote.findByIdMitSperre(ANGEBOT)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotNichtGefunden.class);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_onAnOldStandOfAStorniertesAngebot_thenTheKonfliktComesFirst() {
    // Given — Kriterium 19 vor Kriterium 13: der Stand zuerst, dann der Zustand.
    liegtVor(angebot(Angebotsstatus.ANGELEGT, true, null, null, List.of()));

    // When / Then — die Meldung nennt die Kollegin und ihren Zeitpunkt.
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND - 1, KONTO))
        .isInstanceOfSatisfying(
            AngebotGeaendert.class,
            konflikt -> {
              assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET);
              assertThat(konflikt.urheberKonto()).hasValue(KOLLEGIN);
              assertThat(konflikt.handelndesKonto()).isEqualTo(KONTO);
              assertThat(konflikt.zeitpunkt()).hasValue(GEAENDERT);
            });
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_atAStorniertesAngebotOhnePosition_thenStorniertBeforeOhnePosition() {
    // Given
    liegtVor(angebot(Angebotsstatus.ANGELEGT, true, null, null, List.of()));

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotsdokumentNichtMoeglich.class)
        .hasMessage(AngebotsdokumentNichtMoeglich.STORNIERT);
    verifyNoInteractions(firmen);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_atAnInternesAngebotOhnePosition_thenInternBeforeOhnePosition() {
    // Given
    liegtVor(angebot(Angebotsstatus.LAEUFT, false, "AN-2026-0001", null, List.of()));

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotsdokumentNichtMoeglich.class)
        .hasMessage(AngebotsdokumentNichtMoeglich.INTERN);
    verifyNoInteractions(firmen);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_ohnePosition_thenAbgewiesenBeforeTheUmfang() {
    // Given — Kriterium 14; die Firma wird gar nicht erst gelesen.
    liegtVor(angebot(Angebotsstatus.ANGELEGT, false, null, null, List.of()));

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotOhnePosition.class)
        .hasMessage(AngebotOhnePosition.MELDUNG);
    verifyNoInteractions(firmen);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_withAnUnknownFirma_thenNotFound() {
    // Given
    liegtVor(offen());
    when(firmen.findById(FIRMA)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(FirmaNichtGefunden.class);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_asKleinunternehmerInOesterreichOhneOrtWithNullProzent_thenKleinunternehmerFirst() {
    // Given — #556 Kriterium 16 (Plan #608, E12): der Kleinunternehmer-Betrieb ist die erste
    // Umfangspruefung, vor Ausland, vor 0 % und vor den fehlenden Angaben.
    geprueft(offen(), firma(null, "AT"), satz("0.00", true));

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotAusserhalbDesUmfangs.class)
        .hasMessage(AngebotAusserhalbDesUmfangs.KLEINUNTERNEHMER);
    verifyNoInteractions(eigeneAngaben, angebotseinstellungen);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_asKleinunternehmerForAFirmaInDeutschland_thenNoDokumentAndNoNummer() {
    // Given — alles andere wuerde tragen: Deutschland, 19 % gespeichert, alle Angaben da.
    geprueft(offen(), firma("Bremen", "DE"), satz("19.00", true));

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotAusserhalbDesUmfangs.class)
        .hasMessage(AngebotAusserhalbDesUmfangs.KLEINUNTERNEHMER);
    verifyNoInteractions(eigeneAngaben, angebotseinstellungen);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_forAFirmaInOesterreichOhneOrt_thenTheUmfangComesBeforeThePflichtangaben() {
    // Given — Kriterium 21: die Meldung zum Umfang vor der Liste fehlender Angaben.
    geprueft(offen(), firma(null, "AT"), "19.00");

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotAusserhalbDesUmfangs.class)
        .hasMessage(AngebotAusserhalbDesUmfangs.AUSLAND);
    verifyNoInteractions(eigeneAngaben);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_withAFirmaOhneLand_thenAusserhalbDesUmfangs() {
    // Given
    geprueft(offen(), firma("Bremen", null), "19.00");

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotAusserhalbDesUmfangs.class)
        .hasMessage(AngebotAusserhalbDesUmfangs.AUSLAND);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_withNullProzentAndAFehlendenOrt_thenOhneSteuerBeforeThePflichtangaben() {
    // Given
    geprueft(offen(), firma(null, "DE"), "0.00");

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotAusserhalbDesUmfangs.class)
        .hasMessage(AngebotAusserhalbDesUmfangs.OHNE_STEUER);
    verifyNoInteractions(eigeneAngaben);
    keineNummerVerbraucht();
  }

  @Test
  void erzeuge_withAFehlendenOrtDerFirma_thenThePflichtangabenNameTheFeld() {
    // Given — Kriterium 15.
    geprueft(offen(), firma(" ", "DE"), "19.00");
    when(eigeneAngaben.lies()).thenReturn(eigene());

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOfSatisfying(
            AngebotsangabenFehlen.class,
            fehlen -> assertThat(fehlen.felder()).containsOnlyKeys("firma.ort"));
    keineNummerVerbraucht();
  }

  // ---------------------------------------------------------------- Nummer

  @Test
  void erzeuge_zumErstenMal_thenDrawsTheNummerOfTheYearInTheGeschaeftszone() {
    // Given — um 23:30 UTC am 31.12.2026 ist in Berlin schon der 1.1.2027 (E5).
    bereit(offen());
    ziehtSieben();

    // When
    final Angebotsdokument dokument = useCase.erzeuge(ANGEBOT, STAND, KONTO);

    // Then
    assertThat(dokument.angebotsnummer()).isEqualTo("AN-2027-0007");
    assertThat(dokument.anlage().dateiName()).isEqualTo("Angebot-AN-2027-0007.pdf");
    assertThat(dokument.anlage().groesse()).isEqualTo(PDF.length);
    verify(angebote).nummerVergeben("AN-2027-0007");
  }

  @Test
  void erzeuge_zumErstenMal_thenLegtAbBeforeTheNummerIsWritten() throws IOException {
    // Given
    bereit(offen());
    ziehtSieben();

    // When
    useCase.erzeuge(ANGEBOT, STAND, KONTO);

    // Then — erst das Ablegen mit dem gedruckten PDF, dann die Nummer (E6, E7).
    final InOrder folge = inOrder(nummernkreis, anlagen, angebote);
    folge.verify(nummernkreis).ziehe(2027);
    final ArgumentCaptor<InputStream> inhalt = ArgumentCaptor.forClass(InputStream.class);
    folge
        .verify(anlagen)
        .ladeHoch(
            eq(ANGEBOT), eq("Angebot-AN-2027-0007.pdf"), inhalt.capture(), eq((long) PDF.length));
    folge.verify(angebote).vergibNummer(ANGEBOT, "AN-2027-0007");
    assertThat(inhalt.getValue().readAllBytes()).isEqualTo(PDF);
  }

  @Test
  void erzeuge_zumErstenMal_thenLocksTheSettingsBeforeReadingThePatternAndDrawing() {
    // Given
    bereit(offen());
    ziehtSieben();

    // When
    useCase.erzeuge(ANGEBOT, STAND, KONTO);

    // Then — Issue #621: erst die Sperre der Einstellungen, dann Muster und Zug.
    final InOrder folge = inOrder(angebotseinstellungen, nummernkreis);
    folge.verify(angebotseinstellungen).sperre();
    folge.verify(angebotseinstellungen).lies();
    folge.verify(nummernkreis).ziehe(2027);
  }

  @Test
  void erzeuge_withANummerThatIsAlreadyVergeben_thenNothingIsPrintedOrAbgelegt() {
    // Given — der Zaehler wurde von Hand auf eine vergebene Nummer zurueckgesetzt.
    geprueft(offen(), firma("Bremen", "DE"), "19.00");
    when(eigeneAngaben.lies()).thenReturn(eigene());
    ziehtSieben();
    when(angebote.nummerVergeben("AN-2027-0007")).thenReturn(true);

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotsnummerSchonVergeben.class)
        .hasMessage(AngebotsnummerSchonVergeben.MELDUNG + "AN-2027-0007");
    verifyNoInteractions(anlagen);
    verify(angebote, never()).vergibNummer(anyLong(), anyString());
    assertThat(drucker.elemente).isEmpty();
  }

  @Test
  void erzeuge_whenTheIndexHaeltDagegen_thenSchonVergebenWithTheCause() {
    // Given
    bereit(offen());
    ziehtSieben();
    final DataIntegrityViolationException index = new DataIntegrityViolationException("doppelt");
    when(angebote.vergibNummer(ANGEBOT, "AN-2027-0007")).thenThrow(index);

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(ANGEBOT, STAND, KONTO))
        .isInstanceOf(AngebotsnummerSchonVergeben.class)
        .hasMessage(AngebotsnummerSchonVergeben.MELDUNG + "AN-2027-0007")
        .hasCause(index);
  }

  @Test
  void erzeuge_withAVorhandenenNummer_thenKeepsItAndDrawsNone() {
    // Given — Kriterium 6, auch an einem abgerechneten Angebot (Kriterium 13).
    bereit(angebot(Angebotsstatus.ABGERECHNET, false, "AN-2026-0003", null, ZWEI_POSITIONEN));

    // When
    final Angebotsdokument dokument = useCase.erzeuge(ANGEBOT, STAND, KONTO);

    // Then
    assertThat(dokument.angebotsnummer()).isEqualTo("AN-2026-0003");
    assertThat(dokument.anlage().dateiName()).isEqualTo("Angebot-AN-2026-0003.pdf");
    verifyNoInteractions(nummernkreis, angebotseinstellungen);
    verify(angebote, never()).nummerVergeben(anyString());
    verify(angebote, never()).vergibNummer(anyLong(), anyString());
    assertThat(drucker.texte()).contains("Angebot AN-2026-0003");
  }

  // ---------------------------------------------------------------- Inhalt

  @Test
  void erzeuge_thenTheDokumentNamesKopfPositionenUndSummen() {
    // Given — 10 h und 2,5 h zu 100 €: netto 1.250,00 €, 19 % Steuer 237,50 €, brutto 1.487,50 €.
    bereit(offen());
    ziehtSieben();

    // When
    useCase.erzeuge(ANGEBOT, STAND, KONTO);

    // Then — ohne Briefpapier in der Gestaltung von fb.crm.
    assertThat(drucker.briefpapier).isNull();
    assertThat(drucker.texte())
        .contains(
            "Angebot AN-2027-0007",
            "Gültig bis: 30.11.2026",
            "Website-Relaunch",
            "Neugestaltung der Website",
            "Adler AG",
            "Manfred Wolff",
            "+ 19% Mehrwertsteuer",
            "1.250,00 €",
            "237,50 €",
            "1.487,50 €")
        .containsSubsequence("Stunden Konzeption", "Stunden Umsetzung")
        .noneMatch(text -> text.startsWith("z. Hd."))
        .noneMatch(text -> text.contains("2026 –") || text.contains("Leistungszeitraum"));
    verifyNoInteractions(ansprechpartner, briefpapier);
  }

  @Test
  void erzeuge_withAGewaehltenAnsprechpartner_thenTheEmpfaengerNamesHim() {
    // Given — E9: der Name aus dem Bestand der Ansprechpartner.
    bereit(angebot(Angebotsstatus.BESTELLT, false, null, ANNA, ZWEI_POSITIONEN));
    ziehtSieben();
    when(ansprechpartner.findById(ANNA))
        .thenReturn(
            Optional.of(
                new Ansprechpartner(
                    ANNA, FIRMA, "Anna", "Huber", null, null, null, null, true, GEAENDERT,
                    GEAENDERT, 0L, null)));

    // When
    useCase.erzeuge(ANGEBOT, STAND, KONTO);

    // Then
    assertThat(drucker.texte()).contains("z. Hd. Anna Huber");
  }

  @Test
  void erzeuge_withAnAnsprechpartnerThatIsGone_thenNoZuHaendenZeile() {
    // Given
    bereit(angebot(Angebotsstatus.ANGELEGT, false, null, ANNA, ZWEI_POSITIONEN));
    ziehtSieben();
    when(ansprechpartner.findById(ANNA)).thenReturn(Optional.empty());

    // When
    useCase.erzeuge(ANGEBOT, STAND, KONTO);

    // Then
    assertThat(drucker.texte()).noneMatch(text -> text.startsWith("z. Hd."));
  }

  @Test
  void erzeuge_withHinterlegtemBriefpapier_thenPrintsOnIt() {
    // Given — Kriterium 4: dasselbe Briefpapier wie beim Rechnungsdokument.
    bereit(offen());
    ziehtSieben();
    final byte[] papier = {1, 2, 3};
    when(briefboegen.lies())
        .thenReturn(
            new Briefbogen(
                new Briefpapierblatt("briefpapier/kopf.pdf", "kopf.pdf", 3L, 1),
                true,
                true,
                VORGABE));
    when(briefpapier.lies("briefpapier/kopf.pdf")).thenReturn(papier);

    // When
    useCase.erzeuge(ANGEBOT, STAND, KONTO);

    // Then
    assertThat(drucker.briefpapier).isEqualTo(papier);
    assertThat(drucker.texte()).contains("Angebot AN-2027-0007", "Website-Relaunch");
  }

  /** Ein Drucker, der mitschreibt, was er setzen soll, und ein festes PDF zurueckgibt. */
  private static final class Mitschrift implements Belegdrucker {

    private final List<Druckelement> elemente = new ArrayList<>();
    private byte @Nullable [] briefpapier;

    @Override
    public byte[] drucke(final List<Druckelement> elemente, final byte @Nullable [] briefpapier) {
      this.elemente.addAll(elemente);
      this.briefpapier = briefpapier;
      return PDF.clone();
    }

    /** Ein Angebotsdokument ist keine E-Rechnung; kommt der Aufruf hier an, ist das falsch. */
    @Override
    public byte[] druckeERechnung(
        final List<Druckelement> elemente, final byte @Nullable [] briefpapier, final byte[] cii) {
      throw new AssertionError("Ein Angebotsdokument ist keine E-Rechnung.");
    }

    List<String> texte() {
      return elemente.stream()
          .filter(Druckelement.Text.class::isInstance)
          .map(element -> ((Druckelement.Text) element).text())
          .toList();
    }
  }
}
