package org.mwolff.fbcrm.rechnung.application;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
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
import java.util.UUID;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngabenRepository;
import org.mwolff.fbcrm.rechnung.domain.Briefbogen;
import org.mwolff.fbcrm.rechnung.domain.BriefbogenRepository;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierblatt;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierspeicher;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicherAusfall;
import org.mwolff.fbcrm.rechnung.domain.Randmasse;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;
import org.mwolff.fbcrm.rechnung.domain.ZahlungserinnerungRepository;

/**
 * Das Erzeugen einer Zahlungserinnerung (Plan #597, E2, E3, E6 bis E9, E14; #511, Kriterien 1, 3
 * bis 10, 15 und 16).
 *
 * <p>Gegenstand ist die <b>Reihenfolge</b> nach E3: Rechnung mit Sperre lesen, Schluessel suchen,
 * Stand pruefen, Ueberfaelligkeit pruefen, eigene Angaben pruefen, erst dann den Absender bauen,
 * drucken, ablegen, die Zeile schreiben. Jede Abweisung kommt vor dem Druck, und nach einem
 * gescheiterten Druck oder einer gescheiterten Ablage entsteht keine Zeile. Die Rechnung selbst
 * wird in keinem Fall geschrieben (Kriterium 10).
 *
 * <p>Daneben das Dokument: Absender aus den eigenen Angaben von heute, Empfaenger aus der Kopie der
 * Rechnung, Datum von heute nach deutscher Zeit, Bruttobetrag des festgeschriebenen Steuersatzes
 * und die Frist sieben Kalendertage danach — auf dem hinterlegten Briefpapier oder in der
 * Gestaltung von fb.crm.
 */
@ExtendWith(MockitoExtension.class)
class ZahlungserinnerungErzeugenUseCaseTest {

  private static final long RECHNUNG = 6L;
  private static final long ANDERE_RECHNUNG = 7L;
  private static final long ERINNERUNG = 40L;
  private static final String NUMMER = "RE-2026-0042";

  /** Rechnungsdatum aus dem Rechnungsdoppel; mit 14 Tagen Zahlungsziel faellig am 14.10.2026. */
  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 9, 30);

  private static final LocalDate FAELLIG = LocalDate.of(2026, 10, 14);

  /** 18.11.2026, 10:00 Uhr deutscher Zeit. */
  private static final Instant JETZT = Instant.parse("2026-11-18T09:00:00Z");

  private static final LocalDate HEUTE = LocalDate.of(2026, 11, 18);
  private static final LocalDate FRIST = LocalDate.of(2026, 11, 25);
  private static final Instant GESTELLT_AM = Instant.parse("2026-09-30T10:00:00Z");

  /** Der Schluessel, unter dem die Oberflaeche erzeugt (E2). */
  private static final UUID ANFRAGE = UUID.fromString("7b0e3c1e-7f4a-4d7e-9a43-0c1f6d2b8e51");

  private static final byte[] PDF = "%PDF-1.7 Zahlungserinnerung".getBytes(UTF_8);
  private static final String SCHLUESSEL = "rechnung/6/erinnerung.pdf";

  /** Der Stand, auf dem Manfred die Rechnung geoeffnet hat. */
  private static final long GELESEN = 0L;

  /** Das handelnde Konto. */
  private static final long MANFRED = 31L;

  /** Das Konto, das inzwischen geaendert hat. */
  private static final long ANNA = 30L;

  private static final Instant ANNAS_AENDERUNG = Instant.parse("2026-11-18T08:42:00Z");

  private static final Randmasse VORGABE = new Randmasse(250, 200, 985, 200, 200, 200);

  private static final Briefbogen OHNE_BRIEFPAPIER = new Briefbogen(null, true, true, VORGABE);

  private static final Briefbogen MIT_BRIEFPAPIER =
      new Briefbogen(
          new Briefpapierblatt("briefpapier/kopf.pdf", "kopf.pdf", 4_321L, 1), true, true, VORGABE);

  private static final byte[] BRIEFPAPIER = "%PDF-1.7 Briefpapier".getBytes(UTF_8);

  @Mock private RechnungRepository rechnungen;
  @Mock private ZahlungserinnerungRepository erinnerungen;
  @Mock private EigeneAngabenRepository eigeneAngaben;
  @Mock private Belegdrucker drucker;
  @Mock private DokumentSpeicher dokumente;
  @Mock private BriefbogenRepository briefboegen;
  @Mock private Briefpapierspeicher briefpapier;

  @Captor private ArgumentCaptor<Zahlungserinnerung> abgelegt;
  @Captor private ArgumentCaptor<List<Druckelement>> gesetzt;

  private ZahlungserinnerungErzeugenUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase = mitUhr(Clock.fixed(JETZT, ZoneOffset.UTC));
  }

  private ZahlungserinnerungErzeugenUseCase mitUhr(final Clock clock) {
    return new ZahlungserinnerungErzeugenUseCase(
        rechnungen,
        erinnerungen,
        eigeneAngaben,
        drucker,
        dokumente,
        briefboegen,
        briefpapier,
        clock);
  }

  // --- Bausteine ----------------------------------------------------------------------------

  /** Die gestellte Rechnung ueber 10 Stunden Beratung zu 19 %, also 1.190,00 € brutto. */
  private static Rechnung gestellt() {
    return Rechnungsdoppel.entwurf(RECHNUNG, List.of(Rechnungsdoppel.beratung("10.00")))
        .gestellt(
            NUMMER,
            new BigDecimal("19.00"),
            14,
            Rechnungsdoppel.EMPFAENGER_KOPIE,
            Rechnungsdoppel.ABSENDER_KOPIE,
            GESTELLT_AM);
  }

  private void rechnungLiegt(final Rechnung rechnung) {
    when(rechnungen.findByIdMitSperre(RECHNUNG)).thenReturn(Optional.of(rechnung));
  }

  private void keineErinnerungZurAnfrage() {
    when(erinnerungen.findeZuAnfrage(ANFRAGE)).thenReturn(Optional.empty());
  }

  private void eigeneAngabenSind(final EigeneAngaben angaben) {
    when(eigeneAngaben.lies()).thenReturn(angaben);
  }

  private void druckOhneBriefpapier() {
    when(briefboegen.lies()).thenReturn(OHNE_BRIEFPAPIER);
    when(drucker.drucke(any(), isNull())).thenReturn(PDF.clone());
  }

  private void ablageGelingt() {
    when(dokumente.lege(RECHNUNG, PDF)).thenReturn(SCHLUESSEL);
    when(erinnerungen.lege(any()))
        .thenAnswer(
            aufruf -> {
              final Zahlungserinnerung neu = aufruf.getArgument(0);
              return new Zahlungserinnerung(
                  Long.valueOf(ERINNERUNG),
                  neu.rechnungId(),
                  neu.erstelltAm(),
                  neu.erstelltVon(),
                  neu.pdfSchluessel(),
                  neu.anfrageId());
            });
  }

  /** Die Erinnerung, wie sie schon unter einem Schluessel abgelegt ist. */
  private static Zahlungserinnerung vorhanden(final long rechnungId) {
    return new Zahlungserinnerung(
        Long.valueOf(ERINNERUNG), rechnungId, ANNAS_AENDERUNG, ANNA, SCHLUESSEL, ANFRAGE);
  }

  /** Die Druckdaten, die eine Erinnerung zu {@link #gestellt()} an einem Tag tragen muss. */
  private static RechnungDruckdaten erwartet(
      final LocalDate datum, final LocalDate frist, final EigeneAngaben angaben) {
    return RechnungDruckdaten.zahlungserinnerung(
        HeutigerAbsender.aus(angaben),
        Rechnungsdoppel.EMPFAENGER_KOPIE,
        datum,
        new Erinnerungsbezug(NUMMER, RECHNUNGSDATUM, FAELLIG, new BigDecimal("1190.00"), frist));
  }

  /** Eigene Angaben ohne Namen — sonst vollstaendig. */
  private static EigeneAngaben ohneName() {
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    return new EigeneAngaben(
        null,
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
        voll.bisherigeBankverbindung());
  }

  /** Eigene Angaben mit neuer Anschrift — der Absender von heute, nicht der Kopie (E7). */
  private static EigeneAngaben umgezogen() {
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    return new EigeneAngaben(
        voll.name(),
        voll.berufsbezeichnung(),
        new Anschrift("Neuer Weg 9", "28201", "Bremen", "DE"),
        voll.email(),
        voll.telefon(),
        voll.webadresse(),
        voll.steuernummer(),
        voll.umsatzsteuerId(),
        "DE89370400440532013000",
        voll.bic(),
        voll.kontoinhaber(),
        voll.bisherigeBankverbindung());
  }

  /** Nach einer Abweisung ist weder gedruckt noch abgelegt noch geschrieben. */
  private void nichtsEntstanden() {
    verifyNoInteractions(drucker, dokumente, briefboegen, briefpapier);
    verify(erinnerungen, never()).lege(any());
  }

  // --- Der Weg ohne Abweisung ---------------------------------------------------------------

  @Test
  void erzeuge_anUeberfaelligeRechnung_thenTheErinnerungIsAbgelegtWithItsZeitKontoAndSchluessel() {
    // Given
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(Rechnungsdoppel.eigeneAngaben());
    druckOhneBriefpapier();
    ablageGelingt();

    // When
    final ZahlungserinnerungErzeugenUseCase.Erzeugt ergebnis =
        useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then — die Zeile traegt Rechnung, Uhrzeit, Konto, Schluessel der Ablage und der Anfrage
    verify(erinnerungen).lege(abgelegt.capture());
    assertThat(abgelegt.getValue())
        .isEqualTo(new Zahlungserinnerung(null, RECHNUNG, JETZT, MANFRED, SCHLUESSEL, ANFRAGE));
    assertThat(ergebnis.wiederholt()).isFalse();
    assertThat(ergebnis.erinnerung().id()).isEqualTo(ERINNERUNG);
    assertThat(ergebnis.erinnerung().erstelltAm()).isEqualTo(JETZT);
    assertThat(ergebnis.dateiname()).isEqualTo("Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf");
  }

  @Test
  void erzeuge_anUeberfaelligeRechnung_thenTheDocumentNamesRechnungBetragAndFristOfSevenDays() {
    // Given — 18.11.2026; die Frist ist der 25.11.2026 (Kriterium 5)
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(Rechnungsdoppel.eigeneAngaben());
    druckOhneBriefpapier();
    ablageGelingt();

    // When
    useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then — genau der Satz einer Erinnerung in der Gestaltung von fb.crm, ein gewoehnliches PDF
    verify(drucker).drucke(gesetzt.capture(), isNull());
    assertThat(gesetzt.getValue())
        .isEqualTo(Rechnungslayout.setze(erwartet(HEUTE, FRIST, Rechnungsdoppel.eigeneAngaben())));
    assertThat(Satzbild.von(gesetzt.getValue())).contains("25.11.2026").contains(NUMMER);
    verify(drucker, never()).druckeERechnung(any(), any(), any());
  }

  @Test
  void erzeuge_eigeneAngabenChangedSinceTheStellen_thenTheAbsenderIsTheOneOfToday() {
    // Given — Anschrift und Bank sind seit dem Stellen neu (Kriterium 3, Kriterium 6)
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(umgezogen());
    druckOhneBriefpapier();
    ablageGelingt();

    // When
    useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then
    verify(drucker).drucke(gesetzt.capture(), isNull());
    assertThat(gesetzt.getValue())
        .isEqualTo(Rechnungslayout.setze(erwartet(HEUTE, FRIST, umgezogen())));
  }

  @Test
  void erzeuge_withBriefpapier_thenTheBriefbogenlayoutOnTheBriefpapier() {
    // Given — E6: die Einstellungen des Briefbogens, wie sie beim Erzeugen gelten
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(Rechnungsdoppel.eigeneAngaben());
    when(briefboegen.lies()).thenReturn(MIT_BRIEFPAPIER);
    when(briefpapier.lies("briefpapier/kopf.pdf")).thenReturn(BRIEFPAPIER.clone());
    when(drucker.drucke(any(), eq(BRIEFPAPIER))).thenReturn(PDF.clone());
    ablageGelingt();

    // When
    useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then
    verify(drucker).drucke(gesetzt.capture(), eq(BRIEFPAPIER));
    assertThat(gesetzt.getValue())
        .isEqualTo(
            Briefbogenlayout.setze(
                erwartet(HEUTE, FRIST, Rechnungsdoppel.eigeneAngaben()), MIT_BRIEFPAPIER));
  }

  @Test
  void erzeuge_lateInTheEveningUtc_thenHeuteIsTheGermanDayForUeberfaelligkeitDatumAndFrist() {
    // Given — 22:30 UTC am Faelligkeitstag ist in Deutschland schon der 15.10.2026 (E14)
    final Instant spaet = Instant.parse("2026-10-14T22:30:00Z");
    useCase = mitUhr(Clock.fixed(spaet, ZoneOffset.UTC));
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(Rechnungsdoppel.eigeneAngaben());
    druckOhneBriefpapier();
    ablageGelingt();

    // When
    final ZahlungserinnerungErzeugenUseCase.Erzeugt ergebnis =
        useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then — ueberfaellig, Datum 15.10., Frist 22.10.; die Zeile traegt den Zeitpunkt der Uhr
    verify(drucker).drucke(gesetzt.capture(), isNull());
    assertThat(gesetzt.getValue())
        .isEqualTo(
            Rechnungslayout.setze(
                erwartet(
                    LocalDate.of(2026, 10, 15),
                    LocalDate.of(2026, 10, 22),
                    Rechnungsdoppel.eigeneAngaben())));
    assertThat(ergebnis.erinnerung().erstelltAm()).isEqualTo(spaet);
    assertThat(ergebnis.erinnerung().datum()).isEqualTo(LocalDate.of(2026, 10, 15));
  }

  @Test
  void erzeuge_anyWay_thenTheRechnungIsNeverWritten() {
    // Given
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(Rechnungsdoppel.eigeneAngaben());
    druckOhneBriefpapier();
    ablageGelingt();

    // When
    useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then — Kriterium 10: nur gelesen, mit Sperre
    verify(rechnungen).findByIdMitSperre(RECHNUNG);
    verifyNoMoreInteractions(rechnungen);
  }

  @Test
  void erzeuge_anUeberfaelligeRechnung_thenTheStepsRunInTheOrderOfE3() {
    // Given
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(Rechnungsdoppel.eigeneAngaben());
    druckOhneBriefpapier();
    ablageGelingt();

    // When
    useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then
    final InOrder reihenfolge =
        inOrder(rechnungen, erinnerungen, eigeneAngaben, drucker, dokumente);
    reihenfolge.verify(rechnungen).findByIdMitSperre(RECHNUNG);
    reihenfolge.verify(erinnerungen).findeZuAnfrage(ANFRAGE);
    reihenfolge.verify(eigeneAngaben).lies();
    reihenfolge.verify(drucker).drucke(any(), isNull());
    reihenfolge.verify(dokumente).lege(RECHNUNG, PDF);
    reihenfolge.verify(erinnerungen).lege(any());
  }

  // --- Wiederholung mit demselben Schluessel (E2) -------------------------------------------

  @Test
  void erzeuge_theSameAnfrageAgain_thenTheAbgelegteErinnerungWithoutSecondDruckOrZeile() {
    // Given — der erste Klick hat schon abgelegt
    rechnungLiegt(gestellt());
    when(erinnerungen.findeZuAnfrage(ANFRAGE)).thenReturn(Optional.of(vorhanden(RECHNUNG)));

    // When
    final ZahlungserinnerungErzeugenUseCase.Erzeugt ergebnis =
        useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then — dieselbe Erinnerung, als Wiederholung gekennzeichnet; kein zweiter Druck
    assertThat(ergebnis.erinnerung()).isEqualTo(vorhanden(RECHNUNG));
    assertThat(ergebnis.wiederholt()).isTrue();
    assertThat(ergebnis.dateiname()).isEqualTo("Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf");
    nichtsEntstanden();
    verifyNoInteractions(eigeneAngaben);
  }

  @Test
  void erzeuge_theSameAnfrageAfterAnotherChange_thenStillTheAbgelegteErinnerung() {
    // Given — die Wiederholung kommt vor dem Stand: auch auf altem Stand keine Abweisung
    rechnungLiegt(Rechnungsdoppel.aufStand(gestellt(), 1L, ANNA, ANNAS_AENDERUNG));
    when(erinnerungen.findeZuAnfrage(ANFRAGE)).thenReturn(Optional.of(vorhanden(RECHNUNG)));

    // When
    final ZahlungserinnerungErzeugenUseCase.Erzeugt ergebnis =
        useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED);

    // Then
    assertThat(ergebnis.wiederholt()).isTrue();
    nichtsEntstanden();
  }

  @Test
  void erzeuge_anAnfrageOfAnotherRechnung_thenAnfrageGehoertZuAndererRechnung() {
    // Given
    rechnungLiegt(gestellt());
    when(erinnerungen.findeZuAnfrage(ANFRAGE)).thenReturn(Optional.of(vorhanden(ANDERE_RECHNUNG)));

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .isInstanceOf(AnfrageGehoertZuAndererRechnung.class);
    nichtsEntstanden();
    verifyNoInteractions(eigeneAngaben);
  }

  // --- Abweisungen in der Reihenfolge von E3 ------------------------------------------------

  @Test
  void erzeuge_anUnknownRechnung_thenRechnungNichtGefundenBeforeTheAnfrageIsLookedUp() {
    // Given
    when(rechnungen.findByIdMitSperre(RECHNUNG)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .isInstanceOf(RechnungNichtGefunden.class);
    verifyNoInteractions(erinnerungen, eigeneAngaben, drucker, dokumente);
  }

  @Test
  void erzeuge_aGeloeschteRechnung_thenRechnungGeloescht() {
    // Given
    when(rechnungen.findByIdMitSperre(RECHNUNG))
        .thenReturn(Optional.of(Rechnungsdoppel.geloescht(RECHNUNG, ANNA, ANNAS_AENDERUNG)));
    keineErinnerungZurAnfrage();

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .asInstanceOf(InstanceOfAssertFactories.type(RechnungGeloescht.class))
        .satisfies(
            konflikt -> assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.GELOESCHT),
            konflikt -> assertThat(konflikt.urheberKonto()).hasValue(ANNA));
    nichtsEntstanden();
    verifyNoInteractions(eigeneAngaben);
  }

  @Test
  void erzeuge_onAnOldStandAfterBezahlt_thenRechnungGeaendertWithUrheberAndZeit() {
    // Given — Kriterium 15: Anna hat die Rechnung inzwischen als bezahlt markiert, Stand 1
    rechnungLiegt(
        Rechnungsdoppel.aufStand(
            gestellt()
                .mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 11, 17), ANNAS_AENDERUNG),
            1L,
            ANNA,
            ANNAS_AENDERUNG));
    keineErinnerungZurAnfrage();

    // When / Then — der Stand kommt vor der Ueberfaelligkeit und nennt Anna und die Uhrzeit
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .asInstanceOf(InstanceOfAssertFactories.type(RechnungGeaendert.class))
        .satisfies(
            konflikt -> assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET),
            konflikt -> assertThat(konflikt.urheberKonto()).hasValue(ANNA),
            konflikt -> assertThat(konflikt.handelndesKonto()).isEqualTo(MANFRED),
            konflikt -> assertThat(konflikt.zeitpunkt()).hasValue(ANNAS_AENDERUNG));
    nichtsEntstanden();
    verifyNoInteractions(eigeneAngaben);
  }

  @Test
  void erzeuge_onTheFaelligkeitstag_thenRechnungNichtUeberfaellig() {
    // Given — am 14.10.2026 ist die Rechnung faellig, aber noch nicht ueberfaellig (Kriterium 1)
    useCase = mitUhr(Clock.fixed(Instant.parse("2026-10-14T10:00:00Z"), ZoneOffset.UTC));
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .isInstanceOf(RechnungNichtUeberfaellig.class);
    nichtsEntstanden();
    verifyNoInteractions(eigeneAngaben);
  }

  @Test
  void erzeuge_aBezahlteRechnungOnTheCurrentStand_thenRechnungNichtUeberfaellig() {
    // Given — bezahlt ist nicht offen, auch lange nach der Faelligkeit
    rechnungLiegt(
        gestellt()
            .mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 11, 17), ANNAS_AENDERUNG));
    keineErinnerungZurAnfrage();

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .isInstanceOf(RechnungNichtUeberfaellig.class);
    nichtsEntstanden();
  }

  @Test
  void erzeuge_aEntwurf_thenRechnungNichtUeberfaelligBecauseItHasNoFaelligkeit() {
    // Given — ein Entwurf traegt keine Faelligkeit
    rechnungLiegt(Rechnungsdoppel.entwurf(RECHNUNG, List.of(Rechnungsdoppel.beratung("10.00"))));
    keineErinnerungZurAnfrage();

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .isInstanceOf(RechnungNichtUeberfaellig.class);
    nichtsEntstanden();
  }

  @Test
  void erzeuge_withoutName_thenErinnerungsangabenFehlenAndTheAbsenderIsNeverBuilt() {
    // Given — ohne Namen schlueg der Bau des Absenders mit einer NullPointerException fehl (E8)
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(ohneName());

    // When / Then — 422 mit dem fehlenden Feld, nicht 500
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .asInstanceOf(InstanceOfAssertFactories.type(ErinnerungsangabenFehlen.class))
        .satisfies(fehlen -> assertThat(fehlen.felder()).containsOnlyKeys("name"));
    nichtsEntstanden();
  }

  // --- Druck oder Ablage scheitert (Kriterium 16) -------------------------------------------

  @Test
  void erzeuge_theAblageFails_thenNoZeile() {
    // Given
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(Rechnungsdoppel.eigeneAngaben());
    druckOhneBriefpapier();
    when(dokumente.lege(RECHNUNG, PDF))
        .thenThrow(new DokumentSpeicherAusfall("MinIO weg", new IllegalStateException("weg")));

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .isInstanceOf(DokumentSpeicherAusfall.class);
    verify(erinnerungen, never()).lege(any());
    verify(rechnungen).findByIdMitSperre(RECHNUNG);
    verifyNoMoreInteractions(rechnungen);
  }

  @Test
  void erzeuge_theDruckFails_thenNothingIsAbgelegt() {
    // Given
    rechnungLiegt(gestellt());
    keineErinnerungZurAnfrage();
    eigeneAngabenSind(Rechnungsdoppel.eigeneAngaben());
    when(briefboegen.lies()).thenReturn(OHNE_BRIEFPAPIER);
    when(drucker.drucke(any(), isNull())).thenThrow(new IllegalStateException("PDFBox"));

    // When / Then
    assertThatThrownBy(() -> useCase.erzeuge(RECHNUNG, GELESEN, ANFRAGE, MANFRED))
        .isInstanceOf(IllegalStateException.class);
    verify(dokumente, never()).lege(anyLong(), any());
    verify(erinnerungen, never()).lege(any());
  }
}
