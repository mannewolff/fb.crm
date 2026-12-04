package org.mwolff.fbcrm.rechnung.application;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Briefbogen;
import org.mwolff.fbcrm.rechnung.domain.BriefbogenRepository;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierblatt;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierspeicher;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicherAusfall;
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
 * Das Storno einer gestellten Rechnung (Plan #514, E4, E5, E6, E9, E13; #509).
 *
 * <p>Gegenstand ist die <b>Reihenfolge</b> nach E4: Alles, was abweisen kann — der Stand der
 * Rechnung, ihr Zustand, das Angebot, die Pflichtangaben —, liegt vor dem Zug aus dem Nummernkreis;
 * erst die Stornorechnung, dann ihr Dokument, dann der Ursprung auf „Storniert", zum Schluss das
 * Angebot. Das Zurueckrollen selbst leistet die Transaktion; hier steht, dass nach einem Fehler
 * nichts mehr geschrieben wird, was danach kaeme.
 *
 * <p>Daneben die Kopien: Der Absender ist der des Ursprungs, eine Bank nur als Freitext weicht der
 * heutigen IBAN, und bei faelliger E-Rechnung ergaenzt fb.crm nur die fehlende Pflichtangabe aus
 * den heutigen eigenen Angaben (E5). Der Empfaenger ist der des Ursprungs, ein fehlendes Kuerzel
 * wird aus dem Laendernamen abgeleitet und entscheidet mit dem Steuersatz, ob eine E-Rechnung oder
 * ein gewoehnliches PDF entsteht (E6, E13).
 */
@ExtendWith(MockitoExtension.class)
class RechnungStornierenUseCaseTest {

  private static final long URSPRUNG = 6L;
  private static final long STORNO = 8L;
  private static final String URSPRUNGSNUMMER = "0001-2026";
  private static final String STORNONUMMER = "0002-2026";
  private static final Instant JETZT = Instant.parse("2026-10-15T09:00:00Z");
  private static final LocalDate HEUTE = LocalDate.of(2026, 10, 15);
  private static final String MUSTER = "{NNNN}-{JJJJ}";
  private static final byte[] PDF = "%PDF-1.7 Stornorechnung".getBytes(UTF_8);
  private static final byte[] CII = "<rsm:CrossIndustryInvoice/>".getBytes(UTF_8);
  private static final String SCHLUESSEL = "rechnung/8/beleg.pdf";
  private static final String GRUND = "falscher Empfänger";

  /** Der Stand, auf dem Manfred die Rechnung geoeffnet hat. */
  private static final long GELESEN = 0L;

  /** Das handelnde Konto. */
  private static final long MANFRED = 31L;

  /** Das Konto, das inzwischen geaendert hat. */
  private static final long ANNA = 30L;

  private static final Instant ANNAS_AENDERUNG = Instant.parse("2026-10-15T08:42:00Z");

  /** Die IBAN der heutigen eigenen Angaben. */
  private static final String HEUTIGE_IBAN = "DE02120300000000202051";

  private static final Randmasse VORGABE = new Randmasse(250, 200, 985, 200, 200, 200);

  private static final Briefbogen OHNE_BRIEFPAPIER = new Briefbogen(null, true, true, VORGABE);

  private static final Briefbogen MIT_BRIEFPAPIER =
      new Briefbogen(
          new Briefpapierblatt("briefpapier/kopf.pdf", "kopf.pdf", 4_321L, 1), true, true, VORGABE);

  private static final byte[] BRIEFPAPIER = "%PDF-1.7 Briefpapier".getBytes(UTF_8);

  @Mock private RechnungRepository rechnungen;
  @Mock private AngebotRepository angebote;
  @Mock private EigeneAngabenRepository eigeneAngaben;
  @Mock private RechnungseinstellungenRepository einstellungen;
  @Mock private Nummernkreis nummernkreis;
  @Mock private Rechnungsnummern rechnungsnummern;
  @Mock private Belegdrucker drucker;
  @Mock private ERechnungsschreiber schreiber;
  @Mock private DokumentSpeicher dokumente;
  @Mock private BriefbogenRepository briefboegen;
  @Mock private Briefpapierspeicher briefpapier;

  @Captor private ArgumentCaptor<Rechnung> geschrieben;
  @Captor private ArgumentCaptor<ERechnungsdaten> erechnung;
  @Captor private ArgumentCaptor<Angebot> fortgeschrieben;

  private RechnungStornierenUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase = mitUhr(Clock.fixed(JETZT, ZoneOffset.UTC));
  }

  private RechnungStornierenUseCase mitUhr(final Clock clock) {
    return new RechnungStornierenUseCase(
        rechnungen,
        angebote,
        eigeneAngaben,
        einstellungen,
        nummernkreis,
        rechnungsnummern,
        drucker,
        schreiber,
        dokumente,
        briefboegen,
        briefpapier,
        clock);
  }

  // --- Bausteine ----------------------------------------------------------------------------

  /** Die gestellte Rechnung ueber 10 Stunden Beratung mit den Kopien aus dem Rechnungsdoppel. */
  private static Rechnung ursprung() {
    return mitKopien(Rechnungsdoppel.EMPFAENGER_KOPIE, Rechnungsdoppel.ABSENDER_KOPIE);
  }

  /** Dieselbe Rechnung mit frei gewaehlten Kopien. */
  private static Rechnung mitKopien(
      final Belegempfaenger empfaenger, final Belegabsender absender) {
    return Rechnungsdoppel.entwurf(URSPRUNG, List.of(Rechnungsdoppel.beratung("10.00")))
        .gestellt(URSPRUNGSNUMMER, new BigDecimal("19.00"), 14, empfaenger, absender, JETZT);
  }

  /** Dieselbe Rechnung mit frei gewaehltem Steuersatz. */
  private static Rechnung mitSteuersatz(final String satz) {
    return Rechnungsdoppel.entwurf(URSPRUNG, List.of(Rechnungsdoppel.beratung("10.00")))
        .gestellt(
            URSPRUNGSNUMMER,
            new BigDecimal(satz),
            14,
            Rechnungsdoppel.EMPFAENGER_KOPIE,
            vollerAbsender(),
            JETZT);
  }

  /** Ein Empfaenger ohne Kuerzel mit dem damaligen Freitext als Land (vor V39). */
  private static Belegempfaenger empfaengerIn(final @Nullable String land) {
    return new Belegempfaenger(
        "Adler Aktiengesellschaft",
        new Anschrift("Hauptstrasse 1", "28195", "Bremen", land),
        null,
        null);
  }

  /** Ein Absender, der alle Pflichtangaben einer E-Rechnung schon traegt — mit eigener IBAN. */
  private static Belegabsender vollerAbsender() {
    return new Belegabsender(
        "Manfred Wolff",
        "Softwarearchitekt",
        new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
        "post@example.org",
        "0421 999999",
        "75/123/45678",
        null,
        null,
        "https://example.org",
        "DE89370400440532013000",
        "COBADEFFXXX",
        "Manfred Wolff damals");
  }

  /** Die heutigen eigenen Angaben ohne Bankverbindung und ohne Steuerangaben. */
  private static EigeneAngaben ohneBankUndSteuer() {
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

  /** Das Angebot ueber 10 Stunden Beratung im genannten Status. */
  private static Angebot angebotUeber10Stunden(final Angebotsstatus status) {
    return Rechnungsdoppel.angebot(status, List.of(Rechnungsdoppel.beratungUeber("10.00")));
  }

  private void ursprungLiegt(final Rechnung rechnung) {
    when(rechnungen.findByIdMitSperre(URSPRUNG)).thenReturn(Optional.of(rechnung));
  }

  private void angebotLiegt(final Angebot angebot) {
    when(angebote.findByIdMitSperre(Rechnungsdoppel.ANGEBOT)).thenReturn(Optional.of(angebot));
  }

  private void nummerWirdGezogen() {
    nummerWirdGezogen(false);
  }

  /** Dieselbe Nummer mit dem Schalter der Betriebsart Kleinunternehmer (Plan #608, E10). */
  private void nummerWirdGezogen(final boolean kleinunternehmer) {
    when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(
                new Nummernmuster(MUSTER), new BigDecimal("19.00"), 14, kleinunternehmer));
    when(nummernkreis.ziehe(anyInt())).thenReturn(2);
  }

  /** Speichern gelingt; die Stornorechnung bekommt ihre Kennung beim ersten Schreiben. */
  private void speichernGelingt() {
    when(rechnungen.saveAndFlush(any())).thenAnswer(aufruf -> mitKennung(aufruf.getArgument(0)));
    // Wer am Dokument scheitert, kommt nicht mehr zum Schreiben danach — darum nachsichtig.
    lenient().when(rechnungen.save(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
  }

  private void eRechnungGelingt() {
    when(briefboegen.lies()).thenReturn(OHNE_BRIEFPAPIER);
    when(schreiber.cii(any())).thenReturn(CII);
    when(drucker.druckeERechnung(any(), any(), eq(CII))).thenReturn(PDF);
    when(dokumente.lege(STORNO, PDF)).thenReturn(SCHLUESSEL);
  }

  private void gewoehnlichesPdfGelingt() {
    when(briefboegen.lies()).thenReturn(OHNE_BRIEFPAPIER);
    when(drucker.drucke(any(), isNull())).thenReturn(PDF);
    when(dokumente.lege(STORNO, PDF)).thenReturn(SCHLUESSEL);
  }

  /**
   * Der ganze Weg bis zum Dokument: Rechnung, Angebot, heutige Angaben, Nummer, Speichern; das
   * Angebot traegt danach nur den Ursprung und die Stornorechnung.
   */
  private void bisZumDokument(final Rechnung rechnung, final EigeneAngaben heute) {
    bisZumDokument(rechnung, heute, angebotUeber10Stunden(Angebotsstatus.BESTELLT));
  }

  /** Derselbe Weg mit einem frei gewaehlten Angebot. */
  private void bisZumDokument(
      final Rechnung rechnung, final EigeneAngaben heute, final Angebot angebot) {
    bisZumDokument(rechnung, heute, angebot, false);
  }

  /** Derselbe Weg mit dem Schalter der Betriebsart, wie er beim Stornieren steht. */
  private void bisZumDokument(
      final Rechnung rechnung,
      final EigeneAngaben heute,
      final Angebot angebot,
      final boolean kleinunternehmer) {
    ursprungLiegt(rechnung);
    angebotLiegt(angebot);
    when(eigeneAngaben.lies()).thenReturn(heute);
    nummerWirdGezogen(kleinunternehmer);
    speichernGelingt();
  }

  private void danachTraegtDasAngebot(final Rechnung... rechnungenDesAngebots) {
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(List.of(rechnungenDesAngebots));
  }

  /** Die Stornorechnung, wie sie mit {@code saveAndFlush} geschrieben wurde. */
  private Rechnung dieStornorechnung() {
    verify(rechnungen).saveAndFlush(geschrieben.capture());
    return geschrieben.getValue();
  }

  /** Die Rechnung, die als Kopie mit Kennung zurueckkommt — wie der Bestand sie liefert. */
  private static Rechnung mitKennung(final Rechnung neu) {
    return new Rechnung(
        Long.valueOf(STORNO),
        neu.angebotId(),
        neu.zustand(),
        neu.rechnungDatum(),
        neu.leistungszeitraum(),
        neu.positionen(),
        neu.nummer(),
        neu.steuersatz(),
        neu.zahlungszielTage(),
        neu.gestelltAm(),
        neu.pdfSchluessel(),
        neu.empfaenger(),
        neu.absender(),
        neu.createdAt(),
        neu.updatedAt(),
        neu.version(),
        neu.geaendertVon(),
        neu.geloeschtAm(),
        neu.geloeschtVon(),
        neu.stornoZuId(),
        neu.stornoGrund(),
        neu.steuerbefreiung(),
        neu.steuerhinweis(),
        null);
  }

  /** Der Weg mit E-Rechnung, ohne Angebotssprung. */
  private Rechnung storniereGelingt() {
    bisZumDokument(ursprung(), Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot(ursprung());
    return useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);
  }

  // --- Abweisungen vor der Nummer -----------------------------------------------------------

  @Test
  void storniere_withAnUnknownRechnung_thenNotFound() {
    // Given
    when(rechnungen.findByIdMitSperre(URSPRUNG)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED))
        .isInstanceOf(RechnungNichtGefunden.class);
    verifyNoInteractions(nummernkreis, rechnungsnummern, drucker, dokumente, angebote);
  }

  @Test
  @DisplayName("Szenario: Stornieren, nachdem eine Kollegin bezahlt markiert hat")
  void storniere_givenAnOutdatedStand_thenConflictNamesAnnaAndNoNummerIsDrawn() {
    // Given — Manfred hat die Rechnung auf Stand 0 geoeffnet; Anna hat sie inzwischen als bezahlt
    // markiert, sie steht auf Stand 1.
    ursprungLiegt(
        Rechnungsdoppel.aufStand(
            ursprung()
                .mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), ANNAS_AENDERUNG),
            1L,
            ANNA,
            ANNAS_AENDERUNG));

    // When / Then — der Konflikt kommt vor dem Zustand und nennt Anna und die Uhrzeit.
    assertThatThrownBy(() -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED))
        .asInstanceOf(InstanceOfAssertFactories.type(RechnungGeaendert.class))
        .satisfies(
            konflikt -> assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET),
            konflikt -> assertThat(konflikt.urheberKonto()).hasValue(ANNA),
            konflikt -> assertThat(konflikt.handelndesKonto()).isEqualTo(MANFRED),
            konflikt -> assertThat(konflikt.zeitpunkt()).hasValue(ANNAS_AENDERUNG));

    // Then — keine Nummer gezogen, nichts geschrieben, kein Dokument.
    verify(rechnungsnummern, never()).vergeben(any());
    verifyNoInteractions(
        nummernkreis, einstellungen, eigeneAngaben, drucker, dokumente, briefboegen, angebote);
    verify(rechnungen, never()).saveAndFlush(any());
    verify(rechnungen, never()).save(any());
  }

  @ParameterizedTest
  @EnumSource(
      value = Rechnungszustand.class,
      names = {"ENTWURF", "BEZAHLT", "ABGESCHRIEBEN", "STORNIERT", "STORNORECHNUNG"})
  void storniere_givenAnyZustandButGestellt_thenConflictWithoutANummer(
      final Rechnungszustand zustand) {
    // Given — nur eine Rechnung im Zustand „Gestellt" laesst sich stornieren (#509, Stand 2).
    ursprungLiegt(imZustand(zustand));

    // When / Then
    assertThatThrownBy(() -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED))
        .isInstanceOf(RechnungszustandPasstNicht.class);
    verifyNoInteractions(nummernkreis, rechnungsnummern, drucker, dokumente, angebote);
  }

  /** Eine Rechnung im genannten Zustand auf dem gelesenen Stand. */
  private static Rechnung imZustand(final Rechnungszustand zustand) {
    return switch (zustand) {
      case ENTWURF -> Rechnungsdoppel.entwurf(URSPRUNG, List.of(Rechnungsdoppel.beratung("10")));
      case STORNIERT -> ursprung().storniert(GRUND, JETZT);
      case STORNORECHNUNG ->
          Rechnung.stornorechnungZu(
              ursprung(),
              STORNONUMMER,
              HEUTE,
              Rechnungsdoppel.EMPFAENGER_KOPIE,
              Rechnungsdoppel.ABSENDER_KOPIE,
              JETZT);
      default -> ursprung().mitZustand(zustand, zahlungsdatumZu(zustand), JETZT);
    };
  }

  @Test
  void storniere_whenTheAngebotIsMissing_thenItIsAContradictionInTheBestand() {
    // Given — Angebote werden nie geloescht.
    ursprungLiegt(ursprung());
    when(angebote.findByIdMitSperre(Rechnungsdoppel.ANGEBOT)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED))
        .isInstanceOf(AngebotNichtGefunden.class);
    verifyNoInteractions(nummernkreis, rechnungsnummern, drucker, dokumente);
  }

  @Test
  void storniere_givenAMissingPflichtangabeAlsoMissingToday_thenNamedAndNoNummerIsDrawn() {
    // Given — #509, Kriterium 23: Der Kopie fehlen Steuernummer und USt-IdNr., und die heutigen
    // eigenen Angaben tragen sie auch nicht.
    ursprungLiegt(mitKopien(Rechnungsdoppel.EMPFAENGER_KOPIE, ohneSteuerangaben()));
    angebotLiegt(angebotUeber10Stunden(Angebotsstatus.ABGERECHNET));
    when(eigeneAngaben.lies()).thenReturn(ohneBankUndSteuer());

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED));

    // Then — dieselbe Meldung wie beim Stellen, und keine Nummer ist verbraucht.
    assertThat(fehler.felder()).containsOnlyKeys("steuernummer");
    assertThat(fehler.felder().get("steuernummer"))
        .containsExactly(Belegpflichtangaben.STEUERANGABE_FEHLT);
    verify(rechnungsnummern, never()).vergeben(any());
    verifyNoInteractions(nummernkreis, drucker, dokumente);
    verify(rechnungen, never()).saveAndFlush(any());
    verify(rechnungen, never()).save(any());
    verify(angebote, never()).save(any());
  }

  /** Der volle Absender, nur ohne Steuernummer und USt-IdNr. */
  private static Belegabsender ohneSteuerangaben() {
    final Belegabsender voll = vollerAbsender();
    return new Belegabsender(
        voll.name(),
        voll.berufsbezeichnung(),
        voll.anschrift(),
        voll.email(),
        voll.telefon(),
        null,
        null,
        voll.bankverbindung(),
        voll.webadresse(),
        voll.iban(),
        voll.bic(),
        voll.kontoinhaber());
  }

  // --- Absender nach E5 ---------------------------------------------------------------------

  @Test
  void storniere_givenAMissingPflichtangabe_thenOnlyItComesFromTheEigenenAngabenOfToday() {
    // Given — der Kopie fehlen Strasse und Steuerangaben; heute sind beide hinterlegt.
    final Belegabsender ohneStrasse =
        new Belegabsender(
            "Manfred Wolff",
            "Softwarearchitekt",
            new Anschrift(" ", "28199", "Bremen", "DE"),
            "post@example.org",
            "0421 999999",
            null,
            null,
            null,
            "https://example.org",
            "DE89370400440532013000",
            "COBADEFFXXX",
            "Manfred Wolff damals");
    bisZumDokument(
        mitKopien(Rechnungsdoppel.EMPFAENGER_KOPIE, ohneStrasse), Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — Strasse und Steuerangaben von heute, alles andere aus der Kopie.
    assertThat(dieStornorechnung().absender())
        .satisfies(
            absender -> assertThat(absender.anschrift().strasse()).isEqualTo("Am Deich 2"),
            absender -> assertThat(absender.anschrift().plz()).isEqualTo("28199"),
            absender -> assertThat(absender.steuernummer()).isEqualTo("75/123/45678"),
            absender -> assertThat(absender.umsatzsteuerId()).isEqualTo("DE123456789"),
            absender -> assertThat(absender.telefon()).isEqualTo("0421 999999"),
            absender -> assertThat(absender.iban()).isEqualTo("DE89370400440532013000"),
            absender -> assertThat(absender.bic()).isEqualTo("COBADEFFXXX"),
            absender -> assertThat(absender.kontoinhaber()).isEqualTo("Manfred Wolff damals"));
  }

  @Test
  void storniere_givenAnEmptyNameAndMissingBank_thenTheyComeFromTheEigenenAngabenOfToday() {
    // Given — eine Kopie ohne Namen, ohne Bank und ohne Ort; heute ist alles hinterlegt.
    final Belegabsender duenn =
        new Belegabsender(
            " ",
            null,
            new Anschrift("Am Deich 2", null, null, null),
            null,
            null,
            "75/123/45678",
            null,
            null,
            null,
            null,
            null,
            null);
    bisZumDokument(
        mitKopien(Rechnungsdoppel.EMPFAENGER_KOPIE, duenn), Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — jede fehlende Pflichtangabe einzeln; die BIC ist keine und bleibt leer.
    assertThat(dieStornorechnung().absender())
        .satisfies(
            absender -> assertThat(absender.name()).isEqualTo("Manfred Wolff"),
            absender -> assertThat(absender.anschrift().plz()).isEqualTo("28199"),
            absender -> assertThat(absender.anschrift().ort()).isEqualTo("Bremen"),
            absender -> assertThat(absender.anschrift().land()).isNull(),
            absender -> assertThat(absender.iban()).isEqualTo(HEUTIGE_IBAN),
            absender -> assertThat(absender.kontoinhaber()).isEqualTo("Manfred Wolff"),
            absender -> assertThat(absender.bic()).isNull(),
            absender -> assertThat(absender.steuernummer()).isEqualTo("75/123/45678"),
            absender -> assertThat(absender.umsatzsteuerId()).isNull());
  }

  @Test
  void storniere_givenOnlyAnUmsatzsteuerIdAtTheCopy_thenTheSteuernummerOfTodayIsNotAdded() {
    // Given — die Kopie traegt nur die USt-IdNr.; heute sind Steuernummer und USt-IdNr. hinterlegt.
    final Belegabsender voll = vollerAbsender();
    final Belegabsender nurUstId =
        new Belegabsender(
            voll.name(),
            voll.berufsbezeichnung(),
            voll.anschrift(),
            voll.email(),
            voll.telefon(),
            null,
            "DE999999999",
            voll.bankverbindung(),
            voll.webadresse(),
            voll.iban(),
            voll.bic(),
            voll.kontoinhaber());
    bisZumDokument(
        mitKopien(Rechnungsdoppel.EMPFAENGER_KOPIE, nurUstId), Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — eine Steuerangabe genuegt: Die Kopie bleibt, wie sie festgeschrieben wurde.
    assertThat(dieStornorechnung().absender())
        .satisfies(
            absender -> assertThat(absender.steuernummer()).isNull(),
            absender -> assertThat(absender.umsatzsteuerId()).isEqualTo("DE999999999"));
  }

  @Test
  void storniere_givenABankOnlyAsFreitext_thenTheIbanOfTodayReplacesIt() {
    // Given / When — die Kopie traegt die Bank nur als Freitext (vor den Bankfeldern).
    storniereGelingt();

    // Then — IBAN, BIC und Kontoinhaber von heute, der Freitext entfaellt (E5).
    assertThat(dieStornorechnung().absender())
        .satisfies(
            absender -> assertThat(absender.iban()).isEqualTo(HEUTIGE_IBAN),
            absender -> assertThat(absender.bic()).isEqualTo("BYLADEM1001"),
            absender -> assertThat(absender.kontoinhaber()).isEqualTo("Manfred Wolff"),
            absender -> assertThat(absender.bankverbindung()).isNull(),
            absender -> assertThat(absender.name()).isEqualTo("Manfred Wolff"),
            absender -> assertThat(absender.telefon()).isEqualTo("0421 123456"));
  }

  @Test
  void storniere_givenAnIbanAndAFreitextAtTheCopy_thenTheIbanOfTheCopyStays() {
    // Given — die Kopie traegt schon eine IBAN; der Freitext daneben aendert daran nichts.
    final Belegabsender voll = vollerAbsender();
    final Belegabsender mitBeidem =
        new Belegabsender(
            voll.name(),
            voll.berufsbezeichnung(),
            voll.anschrift(),
            voll.email(),
            voll.telefon(),
            voll.steuernummer(),
            voll.umsatzsteuerId(),
            "Commerzbank Bremen",
            voll.webadresse(),
            voll.iban(),
            voll.bic(),
            voll.kontoinhaber());
    bisZumDokument(
        mitKopien(Rechnungsdoppel.EMPFAENGER_KOPIE, mitBeidem), Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    assertThat(dieStornorechnung().absender()).isEqualTo(mitBeidem);
  }

  @Test
  void storniere_givenAFreitextBankWithoutEInvoiceAndWithoutIbanToday_thenTheFreitextStays() {
    // Given — Kunde in Oesterreich, also keine E-Rechnung; heute ist keine IBAN hinterlegt.
    bisZumDokument(
        mitKopien(empfaengerIn("Österreich"), Rechnungsdoppel.ABSENDER_KOPIE), ohneBankUndSteuer());
    gewoehnlichesPdfGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — der alte Freitext bleibt, ohne Pruefung der Pflichtangaben.
    assertThat(dieStornorechnung().absender()).isEqualTo(Rechnungsdoppel.ABSENDER_KOPIE);
  }

  @Test
  void storniere_givenAFullAbsender_thenTheCopyOfTheUrsprungIsTakenUnchanged() {
    // Given — der Ursprung traegt schon alle Angaben; die heutigen sind andere.
    bisZumDokument(
        mitKopien(Rechnungsdoppel.EMPFAENGER_KOPIE, vollerAbsender()),
        Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    assertThat(dieStornorechnung().absender()).isEqualTo(vollerAbsender());
  }

  // --- Empfaenger und Art des Dokuments nach E6 und E13 ---------------------------------------

  @Test
  void storniere_givenAnOldRechnungToOesterreich_thenAtIsDerivedAndAnOrdinaryPdfIsPrinted() {
    // Given — eine Rechnung vor V39: Land als Freitext, kein Kuerzel.
    final Rechnung ursprung = mitKopien(empfaengerIn("Österreich"), Rechnungsdoppel.ABSENDER_KOPIE);
    bisZumDokument(ursprung, Rechnungsdoppel.eigeneAngaben());
    gewoehnlichesPdfGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — das Kuerzel steht in der Kopie der Stornorechnung; ohne E-Rechnung.
    assertThat(dieStornorechnung().empfaenger())
        .isEqualTo(
            new Belegempfaenger(
                "Adler Aktiengesellschaft",
                new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Österreich"),
                null,
                "AT"));
    verify(drucker).drucke(any(), isNull());
    verify(drucker, never()).druckeERechnung(any(), any(), any());
    verifyNoInteractions(schreiber);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "Ostereich", "Deutschland"})
  void storniere_givenALandWithoutAMatch_thenItCountsAsDeAndAnEInvoiceIsPrinted(
      final @Nullable String land) {
    // Given — leer oder nicht zuordenbar gilt nach #460, Kriterium 10, als Deutschland.
    final Rechnung ursprung = mitKopien(empfaengerIn(land), Rechnungsdoppel.ABSENDER_KOPIE);
    bisZumDokument(ursprung, Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — DE in der Kopie der Stornorechnung, und die E-Rechnung nennt es.
    assertThat(dieStornorechnung().empfaenger())
        .satisfies(
            empfaenger -> assertThat(empfaenger.landKuerzel()).isEqualTo("DE"),
            empfaenger -> assertThat(empfaenger.anschrift().land()).isEqualTo(land));
    verify(schreiber).cii(erechnung.capture());
    assertThat(erechnung.getValue().kaeufer().landKuerzel()).isEqualTo("DE");
    verify(drucker, never()).drucke(any(), any());
  }

  @Test
  void storniere_givenAnOldRechnung_thenTheUrsprungKeepsItsEmpfaengerUnchanged() {
    // Given
    final Rechnung ursprung = mitKopien(empfaengerIn("Österreich"), vollerAbsender());
    bisZumDokument(ursprung, Rechnungsdoppel.eigeneAngaben());
    gewoehnlichesPdfGelingt();
    danachTraegtDasAngebot();

    // When
    final Rechnung storniert = useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — das abgeleitete Kuerzel steht nur an der Stornorechnung.
    assertThat(storniert.empfaenger()).isEqualTo(empfaengerIn("Österreich"));
  }

  @Test
  void storniere_givenAKuerzelAtTheCopy_thenItIsTakenAsItIs() {
    // Given — eine neue Rechnung traegt das Kuerzel; der gedruckte Name zaehlt dann nicht.
    final Belegempfaenger schweiz =
        new Belegempfaenger(
            "Adler AG",
            new Anschrift("Bahnhofstr. 1", "8001", "Zürich", "Deutschland"),
            null,
            "CH");
    bisZumDokument(mitKopien(schweiz, vollerAbsender()), Rechnungsdoppel.eigeneAngaben());
    gewoehnlichesPdfGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    assertThat(dieStornorechnung().empfaenger()).isEqualTo(schweiz);
    verifyNoInteractions(schreiber);
  }

  @Test
  void storniere_givenASteuersatzOfZero_thenAnOrdinaryPdfIsPrintedWithoutPflichtpruefung() {
    // Given — 0 % Steuer: keine E-Rechnung (#509, Kriterium 7), auch ohne Bank von heute.
    bisZumDokument(mitSteuersatz("0.00"), ohneBankUndSteuer());
    gewoehnlichesPdfGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    verify(drucker).drucke(any(), isNull());
    verify(drucker, never()).druckeERechnung(any(), any(), any());
    verifyNoInteractions(schreiber);
  }

  @Test
  void storniere_givenAPositiveSteuersatzInDeutschland_thenAnEInvoiceWithTheStornobezug() {
    // Given / When
    storniereGelingt();

    // Then — die E-Rechnung nennt Nummer und Datum des Ursprungs und hat keine Faelligkeit.
    verify(schreiber).cii(erechnung.capture());
    assertThat(erechnung.getValue())
        .satisfies(
            daten -> assertThat(daten.nummer()).isEqualTo(STORNONUMMER),
            daten -> assertThat(daten.rechnungDatum()).isEqualTo(HEUTE),
            daten ->
                assertThat(daten.stornobezug())
                    .isEqualTo(new Stornobezug(URSPRUNGSNUMMER, LocalDate.of(2026, 9, 30))),
            daten -> assertThat(daten.faelligkeit()).isNull(),
            daten -> assertThat(daten.brutto()).isEqualByComparingTo("-1190.00"));
    verify(drucker).druckeERechnung(any(), isNull(), eq(CII));
  }

  // --- Stornorechnung zu einer Rechnung mit Grund (Plan #544, E9, E11) -----------------------

  /** Die gestellte Rechnung ohne Mehrwertsteuer aus dem genannten Grund. */
  private static Rechnung mitGrund(
      final Steuerbefreiung grund, final Belegempfaenger empfaenger, final Belegabsender absender) {
    final Rechnung entwurf =
        Rechnungsdoppel.entwurf(URSPRUNG, List.of(Rechnungsdoppel.beratung("10.00")));
    // Der Grund als wirksamer Wert beim Stellen: so auch die nicht waehlbare Betriebsart (#608,
    // E2).
    return entwurf.gestellt(
        URSPRUNGSNUMMER, new BigDecimal("19.00"), 14, empfaenger, absender, JETZT, grund);
  }

  /** Ein Empfaenger in dem Land, zu dem der Grund passt — beim EU-Grund mit seiner USt-IdNr. */
  private static Belegempfaenger empfaengerFuer(final Steuerbefreiung grund) {
    final Anschrift anschrift = new Anschrift("Hauptstrasse 1", "1010", "Wien", "Österreich");
    return switch (grund) {
      case GESCHAEFTSKUNDE_EU ->
          new Belegempfaenger("Adler GmbH", anschrift, null, "AT", "ATU12345678");
      case AUSSERHALB_EU -> new Belegempfaenger("Adler AG", anschrift, null, "CH", null);
      case BILDUNGSLEISTUNG, KLEINUNTERNEHMER ->
          new Belegempfaenger(
              "Volkshochschule Bremen",
              new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Deutschland"),
              null,
              "DE",
              null);
    };
  }

  /** Der volle Absender mit frei gewaehlten Steuerangaben. */
  private static Belegabsender mitSteuer(
      final @Nullable String steuernummer, final @Nullable String umsatzsteuerId) {
    final Belegabsender voll = vollerAbsender();
    return new Belegabsender(
        voll.name(),
        voll.berufsbezeichnung(),
        voll.anschrift(),
        voll.email(),
        voll.telefon(),
        steuernummer,
        umsatzsteuerId,
        voll.bankverbindung(),
        voll.webadresse(),
        voll.iban(),
        voll.bic(),
        voll.kontoinhaber());
  }

  /** Die heutigen eigenen Angaben mit frei gewaehlter USt-IdNr. */
  private static EigeneAngaben heuteMitUstId(final @Nullable String umsatzsteuerId) {
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    return new EigeneAngaben(
        voll.name(),
        voll.berufsbezeichnung(),
        voll.anschrift(),
        voll.email(),
        voll.telefon(),
        voll.webadresse(),
        voll.steuernummer(),
        umsatzsteuerId,
        voll.iban(),
        voll.bic(),
        voll.kontoinhaber(),
        voll.bisherigeBankverbindung());
  }

  @ParameterizedTest
  @EnumSource(Steuerbefreiung.class)
  void storniere_givenAGrund_thenAnEInvoiceWithGrundAndHinweisAndWithoutMehrwertsteuer(
      final Steuerbefreiung grund) {
    // Given — #542, Kriterium 10: auch ins Ausland und mit 0,00 % eine E-Rechnung.
    bisZumDokument(
        mitGrund(grund, empfaengerFuer(grund), mitSteuer("75/123/45678", "DE123456789")),
        Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — Grund, Hinweis und der Satz 0,00 stehen an der Stornorechnung und in ihren Daten.
    assertThat(dieStornorechnung())
        .satisfies(
            storno -> assertThat(storno.steuerbefreiung()).isEqualTo(grund),
            storno -> assertThat(storno.steuerhinweis()).isEqualTo(grund.hinweis()),
            storno -> assertThat(storno.steuersatz()).isEqualByComparingTo("0.00"),
            storno -> assertThat(storno.empfaenger()).isEqualTo(empfaengerFuer(grund)));
    verify(schreiber).cii(erechnung.capture());
    assertThat(erechnung.getValue())
        .satisfies(
            daten -> assertThat(daten.steuerbefreiung()).isEqualTo(grund),
            daten -> assertThat(daten.steuerhinweis()).isEqualTo(grund.hinweis()),
            daten -> assertThat(daten.brutto()).isEqualByComparingTo("-1000.00"));
    verify(drucker).druckeERechnung(any(), isNull(), eq(CII));
    verify(drucker, never()).drucke(any(), any());
  }

  // --- Stornorechnung nach einem Wechsel der Betriebsart (Plan #608, E10) ---------------------

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void storniere_aKleinunternehmerRechnung_thenAnEInvoiceWithTheHinweisWhateverTheSchalter(
      final boolean kleinunternehmer) {
    // Given — #556, Kriterium 12: die Stornorechnung folgt ihrer Ursprungsrechnung, gleich wie der
    // Schalter beim Stornieren steht; die Ausnahme fuer ein gewoehnliches PDF gilt nie.
    final Steuerbefreiung betriebsart = Steuerbefreiung.KLEINUNTERNEHMER;
    bisZumDokument(
        mitGrund(betriebsart, empfaengerFuer(betriebsart), mitSteuer("75/123/45678", null)),
        Rechnungsdoppel.eigeneAngaben(),
        angebotUeber10Stunden(Angebotsstatus.BESTELLT),
        kleinunternehmer);
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    assertThat(dieStornorechnung())
        .satisfies(
            storno -> assertThat(storno.steuerbefreiung()).isEqualTo(betriebsart),
            storno -> assertThat(storno.steuerhinweis()).isEqualTo(betriebsart.hinweis()),
            storno -> assertThat(storno.steuersatz()).isEqualByComparingTo("0.00"),
            storno -> assertThat(storno.netto()).isEqualByComparingTo("-1000.00"));
    verify(schreiber).cii(erechnung.capture());
    assertThat(erechnung.getValue().steuerhinweis()).isEqualTo(betriebsart.hinweis());
    verify(drucker).druckeERechnung(any(), isNull(), eq(CII));
    verify(drucker, never()).drucke(any(), any());
  }

  @Test
  void storniere_aRechnungWithMehrwertsteuerWhileTheSchalterIsOn_thenItsSatzWithMinus() {
    // Given — #556, Kriterium 12 und Szenario „Storno nach dem Wechsel": gestellt mit 19 %,
    // inzwischen ist der Kleinunternehmer eingeschaltet.
    bisZumDokument(
        ursprung(),
        Rechnungsdoppel.eigeneAngaben(),
        angebotUeber10Stunden(Angebotsstatus.BESTELLT),
        true);
    eRechnungGelingt();
    danachTraegtDasAngebot(ursprung());

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — 19 % Mehrwertsteuer mit Minus und kein Hinweis auf § 19 UStG.
    assertThat(dieStornorechnung())
        .satisfies(
            storno -> assertThat(storno.steuersatz()).isEqualByComparingTo("19.00"),
            storno -> assertThat(storno.steuerbefreiung()).isNull(),
            storno -> assertThat(storno.steuerhinweis()).isNull(),
            storno ->
                assertThat(storno.steuer(new BigDecimal("19.00"))).isEqualByComparingTo("-190.00"));
    verify(schreiber).cii(erechnung.capture());
    assertThat(erechnung.getValue())
        .satisfies(
            daten -> assertThat(daten.steuerhinweis()).isNull(),
            daten -> assertThat(daten.brutto()).isEqualByComparingTo("-1190.00"));
  }

  @Test
  void storniere_givenTheEuGrundWithoutTheOwnUmsatzsteuerIdAlsoToday_thenItIsNamed() {
    // Given — E9: die Steuernummer allein genuegt beim EU-Grund nicht, und heute fehlt sie auch.
    final Steuerbefreiung grund = Steuerbefreiung.GESCHAEFTSKUNDE_EU;
    ursprungLiegt(mitGrund(grund, empfaengerFuer(grund), mitSteuer("75/123/45678", null)));
    angebotLiegt(angebotUeber10Stunden(Angebotsstatus.ABGERECHNET));
    when(eigeneAngaben.lies()).thenReturn(heuteMitUstId(" "));

    // When
    final PflichtangabenFehlen fehler =
        catchThrowableOfType(
            PflichtangabenFehlen.class, () -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED));

    // Then — allein die USt-IdNr. ohne Oder-Meldung, und keine Nummer ist verbraucht.
    assertThat(fehler.felder())
        .containsOnlyKeys("umsatzsteuerId")
        .containsEntry("umsatzsteuerId", List.of(Belegpflichtangaben.ANGABE_FEHLT));
    verifyNoInteractions(nummernkreis, drucker, dokumente);
    verify(rechnungen, never()).saveAndFlush(any());
    verify(rechnungen, never()).save(any());
  }

  @Test
  void storniere_givenTheEuGrundWithoutTheOwnUmsatzsteuerId_thenOnlyItComesFromToday() {
    // Given — E5: eine fehlende Pflichtangabe kommt einzeln aus den heutigen eigenen Angaben.
    final Steuerbefreiung grund = Steuerbefreiung.GESCHAEFTSKUNDE_EU;
    bisZumDokument(
        mitGrund(grund, empfaengerFuer(grund), mitSteuer("75/123/45678", null)),
        heuteMitUstId("DE555555555"));
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — die Steuernummer der Kopie bleibt.
    assertThat(dieStornorechnung().absender()).isEqualTo(mitSteuer("75/123/45678", "DE555555555"));
  }

  @ParameterizedTest
  @EnumSource(
      value = Steuerbefreiung.class,
      names = {"AUSSERHALB_EU", "BILDUNGSLEISTUNG"})
  void storniere_givenAnotherGrundWithOnlyTheSteuernummer_thenTheCopyStaysUnchanged(
      final Steuerbefreiung grund) {
    // Given — ohne EU-Grund genuegt die Steuernummer; die USt-IdNr. von heute kommt nicht hinzu.
    bisZumDokument(
        mitGrund(grund, empfaengerFuer(grund), mitSteuer("75/123/45678", null)),
        heuteMitUstId("DE555555555"));
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    assertThat(dieStornorechnung().absender()).isEqualTo(mitSteuer("75/123/45678", null));
  }

  @Test
  void storniere_givenNoGrundToTheAuslandWithAPositiveSatz_thenAnOrdinaryPdfWithMehrwertsteuer() {
    // Given — eine aeltere Rechnung ohne Grund in die Schweiz: es bleibt beim gewoehnlichen PDF.
    bisZumDokument(
        mitKopien(empfaengerFuer(Steuerbefreiung.AUSSERHALB_EU), vollerAbsender()),
        Rechnungsdoppel.eigeneAngaben());
    gewoehnlichesPdfGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    assertThat(dieStornorechnung())
        .satisfies(
            storno -> assertThat(storno.steuerbefreiung()).isNull(),
            storno -> assertThat(storno.steuerhinweis()).isNull(),
            storno -> assertThat(storno.steuersatz()).isEqualByComparingTo("19.00"));
    verify(drucker).drucke(any(), isNull());
    verifyNoInteractions(schreiber);
  }

  @Test
  void storniere_withABriefpapier_thenItLiesUnderTheStornorechnung() {
    // Given
    bisZumDokument(ursprung(), Rechnungsdoppel.eigeneAngaben());
    when(briefboegen.lies()).thenReturn(MIT_BRIEFPAPIER);
    when(briefpapier.lies("briefpapier/kopf.pdf")).thenReturn(BRIEFPAPIER);
    when(schreiber.cii(any())).thenReturn(CII);
    when(drucker.druckeERechnung(any(), eq(BRIEFPAPIER), eq(CII))).thenReturn(PDF);
    when(dokumente.lege(STORNO, PDF)).thenReturn(SCHLUESSEL);
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    verify(drucker).druckeERechnung(any(), eq(BRIEFPAPIER), eq(CII));
  }

  @Test
  void storniere_withABriefpapierAndWithoutEInvoice_thenItLiesUnderTheOrdinaryPdf() {
    // Given
    bisZumDokument(mitSteuersatz("0.00"), Rechnungsdoppel.eigeneAngaben());
    when(briefboegen.lies()).thenReturn(MIT_BRIEFPAPIER);
    when(briefpapier.lies("briefpapier/kopf.pdf")).thenReturn(BRIEFPAPIER);
    when(drucker.drucke(any(), eq(BRIEFPAPIER))).thenReturn(PDF);
    when(dokumente.lege(STORNO, PDF)).thenReturn(SCHLUESSEL);
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    verify(drucker).drucke(any(), eq(BRIEFPAPIER));
  }

  // --- Nummer, Stornorechnung, Ursprung -------------------------------------------------------

  @Test
  void storniere_thenTheStornorechnungCarriesTheNextNummerTodayAndTheMinus() {
    // Given / When
    storniereGelingt();

    // Then
    assertThat(dieStornorechnung())
        .satisfies(
            storno -> assertThat(storno.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG),
            storno -> assertThat(storno.nummer()).isEqualTo(STORNONUMMER),
            storno -> assertThat(storno.rechnungDatum()).isEqualTo(HEUTE),
            storno -> assertThat(storno.gestelltAm()).isEqualTo(JETZT),
            storno -> assertThat(storno.stornoZuId()).isEqualTo(URSPRUNG),
            storno -> assertThat(storno.steuersatz()).isEqualByComparingTo("19.00"),
            storno -> assertThat(storno.zahlungszielTage()).isEqualTo(14),
            storno -> assertThat(storno.geaendertVon()).isEqualTo(MANFRED),
            storno -> assertThat(storno.netto()).isEqualByComparingTo("-1000.00"));
  }

  @Test
  void storniere_thenTheStornorechnungIsSavedWithItsDokument() {
    // Given / When
    storniereGelingt();

    // Then
    verify(rechnungen)
        .save(
            argThat(
                rechnung ->
                    rechnung.zustand() == Rechnungszustand.STORNORECHNUNG
                        && SCHLUESSEL.equals(rechnung.pdfSchluessel())));
  }

  @Test
  void storniere_thenTheUrsprungIsStorniertWithTheGrundAndTheStornierenden() {
    // Given / When
    final Rechnung storniert = storniereGelingt();

    // Then
    assertThat(storniert)
        .satisfies(
            rechnung -> assertThat(rechnung.id()).isEqualTo(URSPRUNG),
            rechnung -> assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.STORNIERT),
            rechnung -> assertThat(rechnung.stornoGrund()).isEqualTo(GRUND),
            rechnung -> assertThat(rechnung.updatedAt()).isEqualTo(JETZT),
            rechnung -> assertThat(rechnung.geaendertVon()).isEqualTo(MANFRED),
            rechnung -> assertThat(rechnung.nummer()).isEqualTo(URSPRUNGSNUMMER));
    verify(rechnungen).save(storniert);
  }

  @Test
  void storniere_withoutAGrund_thenTheUrsprungCarriesNone() {
    // Given
    bisZumDokument(ursprung(), Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When / Then
    assertThat(useCase.storniere(URSPRUNG, null, GELESEN, MANFRED).stornoGrund()).isNull();
  }

  @Test
  void storniere_thenTheNummerIsDrawnFromTheZaehlerjahrOfTodayInBerlin() {
    // Given — kurz vor Mitternacht UTC ist in Berlin schon der 1. Januar 2027; der Ursprung ist
    // vom 30.09.2026.
    useCase = mitUhr(Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneOffset.UTC));
    bisZumDokument(ursprung(), Rechnungsdoppel.eigeneAngaben());
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    verify(nummernkreis).ziehe(2027);
    assertThat(dieStornorechnung())
        .satisfies(
            storno -> assertThat(storno.rechnungDatum()).isEqualTo(LocalDate.of(2027, 1, 1)),
            storno -> assertThat(storno.nummer()).isEqualTo("0002-2027"));
  }

  @Test
  void storniere_whenTheNummerIsAlreadyTaken_thenNothingIsWrittenOrPrinted() {
    // Given — eine nachgetragene Rechnung traegt die naechste Nummer schon (#509, Kriterium 4).
    ursprungLiegt(ursprung());
    angebotLiegt(angebotUeber10Stunden(Angebotsstatus.ABGERECHNET));
    when(eigeneAngaben.lies()).thenReturn(Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen();
    when(rechnungsnummern.vergeben(STORNONUMMER)).thenReturn(true);

    // When / Then
    assertThatThrownBy(() -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED))
        .isInstanceOf(RechnungsnummerSchonVergeben.class);
    verify(rechnungen, never()).saveAndFlush(any());
    verify(rechnungen, never()).save(any());
    verifyNoInteractions(drucker, dokumente);
    verify(angebote, never()).save(any());
  }

  @Test
  void storniere_whenTheUniqueConstraintStrikes_thenTheNummerIsNamedAsTaken() {
    // Given — eine gleichzeitig gestellte Rechnung war schneller.
    ursprungLiegt(ursprung());
    angebotLiegt(angebotUeber10Stunden(Angebotsstatus.ABGERECHNET));
    when(eigeneAngaben.lies()).thenReturn(Rechnungsdoppel.eigeneAngaben());
    nummerWirdGezogen();
    when(rechnungen.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("unique"));

    // When / Then
    assertThatThrownBy(() -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED))
        .isInstanceOf(RechnungsnummerSchonVergeben.class)
        .hasCauseInstanceOf(DataIntegrityViolationException.class);
    verify(rechnungen, never()).save(any());
    verifyNoInteractions(drucker, dokumente);
  }

  @Test
  void storniere_whenTheAblageFails_thenTheUrsprungStaysGestelltAndTheAngebotUntouched() {
    // Given — #509, Kriterium 4: Laesst sich das Dokument nicht ablegen, rollt alles zurueck.
    bisZumDokument(ursprung(), Rechnungsdoppel.eigeneAngaben());
    when(briefboegen.lies()).thenReturn(OHNE_BRIEFPAPIER);
    when(schreiber.cii(any())).thenReturn(CII);
    when(drucker.druckeERechnung(any(), any(), eq(CII))).thenReturn(PDF);
    when(dokumente.lege(STORNO, PDF))
        .thenThrow(new DokumentSpeicherAusfall("Speicher weg", new IllegalStateException()));

    // When / Then
    assertThatThrownBy(() -> useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED))
        .isInstanceOf(DokumentSpeicherAusfall.class);
    verify(rechnungen, never()).save(any());
    verify(angebote, never()).save(any());
  }

  @Test
  void storniere_thenTheStepsRunInTheOrderOfE4() {
    // Given
    bisZumDokument(
        ursprung(),
        Rechnungsdoppel.eigeneAngaben(),
        angebotUeber10Stunden(Angebotsstatus.ABGERECHNET));
    eRechnungGelingt();
    danachTraegtDasAngebot(ursprung());

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    final InOrder reihenfolge =
        inOrder(rechnungen, angebote, nummernkreis, rechnungsnummern, drucker, dokumente);
    reihenfolge.verify(rechnungen).findByIdMitSperre(URSPRUNG);
    reihenfolge.verify(angebote).findByIdMitSperre(Rechnungsdoppel.ANGEBOT);
    reihenfolge.verify(nummernkreis).ziehe(2026);
    reihenfolge.verify(rechnungsnummern).vergeben(STORNONUMMER);
    reihenfolge.verify(rechnungen).saveAndFlush(any());
    reihenfolge.verify(drucker).druckeERechnung(any(), any(), any());
    reihenfolge.verify(dokumente).lege(STORNO, PDF);
    reihenfolge
        .verify(rechnungen)
        .save(argThat(rechnung -> rechnung.zustand() == Rechnungszustand.STORNORECHNUNG));
    reihenfolge
        .verify(rechnungen)
        .save(argThat(rechnung -> rechnung.zustand() == Rechnungszustand.STORNIERT));
    reihenfolge.verify(rechnungen).findByAngebot(Rechnungsdoppel.ANGEBOT);
    reihenfolge.verify(angebote).save(any());
  }

  // --- Angebot nach E9 ------------------------------------------------------------------------

  @Test
  @DisplayName("Die Mengen sind wieder offen: Abgerechnet wird Erledigt")
  void storniere_givenAnAbgerechnetesAngebotWithOpenMengenAfterwards_thenItIsErledigt() {
    // Given — 10 Stunden angeboten, die einzige Rechnung rechnete sie ab. Der Bestand liefert sie
    // noch auf dem alten Stand; sie zaehlt trotzdem nicht mehr.
    bisZumDokument(
        ursprung(),
        Rechnungsdoppel.eigeneAngaben(),
        Rechnungsdoppel.aufStand(angebotUeber10Stunden(Angebotsstatus.ABGERECHNET), 5L, ANNA));
    eRechnungGelingt();
    danachTraegtDasAngebot(ursprung(), Rechnungsdoppel.stornorechnung(STORNO, ursprung(), "x"));

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — „Erledigt", mit Manfred als Urheber; der Stand des Angebots weist nicht ab.
    verify(angebote).save(fortgeschrieben.capture());
    assertThat(fortgeschrieben.getValue())
        .satisfies(
            angebot -> assertThat(angebot.status()).isEqualTo(Angebotsstatus.ERLEDIGT),
            angebot -> assertThat(angebot.version()).isEqualTo(5L),
            angebot -> assertThat(angebot.geaendertVon()).isEqualTo(MANFRED));
  }

  @Test
  void storniere_givenAnAbgerechnetesAngebotStillFullyBilled_thenItStaysAbgerechnet() {
    // Given — eine zweite gestellte Rechnung deckt die 10 Stunden weiter ab.
    bisZumDokument(
        ursprung(),
        Rechnungsdoppel.eigeneAngaben(),
        angebotUeber10Stunden(Angebotsstatus.ABGERECHNET));
    eRechnungGelingt();
    danachTraegtDasAngebot(
        ursprung(),
        Rechnungsdoppel.gestellt(9L, "0003-2026", List.of(Rechnungsdoppel.beratung("10.00"))));

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    verify(angebote, never()).save(any());
  }

  @Test
  void storniere_givenAnEntwurfCoveringTheMengen_thenItDoesNotCountAndTheAngebotIsErledigt() {
    // Given — ein Entwurf belegt die Mengen, ist aber nicht gestellt (Manne, 2026-09-30).
    bisZumDokument(
        ursprung(),
        Rechnungsdoppel.eigeneAngaben(),
        angebotUeber10Stunden(Angebotsstatus.ABGERECHNET));
    eRechnungGelingt();
    danachTraegtDasAngebot(
        ursprung(), Rechnungsdoppel.entwurf(9L, List.of(Rechnungsdoppel.beratung("10.00"))));

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    verify(angebote).save(fortgeschrieben.capture());
    assertThat(fortgeschrieben.getValue().status()).isEqualTo(Angebotsstatus.ERLEDIGT);
  }

  @Test
  void storniere_givenAStorniertesAngebot_thenItStaysUnchanged() {
    // Given — am stornierten Angebot steht die Statuskette still (#330, E2).
    bisZumDokument(
        ursprung(),
        Rechnungsdoppel.eigeneAngaben(),
        Rechnungsdoppel.storniert(List.of(Rechnungsdoppel.beratungUeber("10"))));
    eRechnungGelingt();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    verify(angebote, never()).save(any());
  }

  @Test
  void storniere_givenAnAngebotInAnotherStatus_thenItStaysUnchanged() {
    // Given — „Bestellt" mit wieder offener Menge: der Status bleibt (#509, Kriterium 15).
    storniereGelingt();

    // Then
    verify(angebote, never()).save(any());
  }

  // --- Gezielte Stellen des Mutationsgates (#564) ---------------------------------------------

  @Test
  void storniere_withoutABriefpapier_thenTheElementsComeFromTheRechnungslayout() {
    // Given
    bisZumDokument(mitSteuersatz("0.00"), Rechnungsdoppel.eigeneAngaben());
    gewoehnlichesPdfGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — die Elemente des gewoehnlichen Layouts, nicht die des Briefbogens.
    final Rechnung storno = dieStornorechnung();
    verify(drucker)
        .drucke(
            eq(Rechnungslayout.setze(Rechnungsbeleg.druckdaten(storno, mitSteuersatz("0.00")))),
            isNull());
  }

  @Test
  void storniere_withABriefpapier_thenTheElementsComeFromTheBriefbogenlayout() {
    // Given
    bisZumDokument(mitSteuersatz("0.00"), Rechnungsdoppel.eigeneAngaben());
    when(briefboegen.lies()).thenReturn(MIT_BRIEFPAPIER);
    when(briefpapier.lies("briefpapier/kopf.pdf")).thenReturn(BRIEFPAPIER);
    when(drucker.drucke(any(), eq(BRIEFPAPIER))).thenReturn(PDF);
    when(dokumente.lege(STORNO, PDF)).thenReturn(SCHLUESSEL);
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then — die Elemente des Briefbogens, nicht die des gewoehnlichen Layouts.
    final Rechnung storno = dieStornorechnung();
    verify(drucker)
        .drucke(
            eq(
                Briefbogenlayout.setze(
                    Rechnungsbeleg.druckdaten(storno, mitSteuersatz("0.00")), MIT_BRIEFPAPIER)),
            eq(BRIEFPAPIER));
  }

  @Test
  void storniere_givenAStorniertesAngebot_thenTheRechnungenOfTheAngebotAreNotRead() {
    // Given — die Statuskette steht still; der Abrechnungsstand wird gar nicht erst gerechnet.
    bisZumDokument(
        ursprung(),
        Rechnungsdoppel.eigeneAngaben(),
        Rechnungsdoppel.storniert(List.of(Rechnungsdoppel.beratungUeber("10"))));
    eRechnungGelingt();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    verify(rechnungen, never()).findByAngebot(anyLong());
  }

  @Test
  void storniere_withoutEInvoice_thenAMissingPflichtangabeIsNotAddedFromToday() {
    // Given — ein gewoehnliches PDF: die Kopie bleibt ohne Steuerangaben, auch wenn heute welche
    // hinterlegt sind (E5 ergaenzt nur bei faelliger E-Rechnung).
    final Rechnung ohneSteuer =
        Rechnungsdoppel.entwurf(URSPRUNG, List.of(Rechnungsdoppel.beratung("10.00")))
            .gestellt(
                URSPRUNGSNUMMER,
                new BigDecimal("0.00"),
                14,
                Rechnungsdoppel.EMPFAENGER_KOPIE,
                ohneSteuerangaben(),
                JETZT);
    bisZumDokument(ohneSteuer, Rechnungsdoppel.eigeneAngaben());
    gewoehnlichesPdfGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    assertThat(dieStornorechnung().absender()).isEqualTo(ohneSteuerangaben());
  }

  @Test
  void storniere_givenANameAtTheCopy_thenTheNameOfTodayDoesNotReplaceIt() {
    // Given — heute heisst der Absender anders; die Kopie traegt ihren Namen schon.
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    bisZumDokument(
        mitKopien(Rechnungsdoppel.EMPFAENGER_KOPIE, vollerAbsender()),
        new EigeneAngaben(
            "Wolff Beratung GmbH",
            voll.berufsbezeichnung(),
            voll.anschrift(),
            voll.email(),
            voll.telefon(),
            voll.webadresse(),
            voll.steuernummer(),
            voll.umsatzsteuerId(),
            voll.iban(),
            voll.bic(),
            voll.kontoinhaber(),
            voll.bisherigeBankverbindung()));
    eRechnungGelingt();
    danachTraegtDasAngebot();

    // When
    useCase.storniere(URSPRUNG, GRUND, GELESEN, MANFRED);

    // Then
    assertThat(dieStornorechnung().absender().name()).isEqualTo("Manfred Wolff");
  }

  /**
   * Das Zahlungsdatum, das ein Wechsel nach {@code ziel} braucht: eines bei BEZAHLT, sonst keines.
   */
  private static LocalDate zahlungsdatumZu(final Rechnungszustand ziel) {
    return ziel == Rechnungszustand.BEZAHLT ? LocalDate.of(2026, 10, 12) : null;
  }
}
