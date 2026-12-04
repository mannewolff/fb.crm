package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsposition;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.common.Abrechnungsmodus;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.firma.application.FirmaNichtGefunden;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungsposition;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Das Lesen eines Rechnungsentwurfs samt der Zeilen seiner Maske (Plan #169, E5, E6).
 *
 * <p>Gegenstand ist der Blick der Maske: Sie zeigt <b>jede</b> Position des Angebots — auch eine,
 * die der Entwurf nicht traegt, dann mit 0 —, und sie rechnet „bereits abgerechnet" ohne diesen
 * Entwurf. Die Ueberschreitung dagegen zaehlt die eingetragene Menge mit: Sie ist der Hinweis an
 * der Position, dass mehr abgerechnet wird als offen ist (#160, Kriterien 4, 7, 8).
 */
@ExtendWith(MockitoExtension.class)
class RechnungLesenUseCaseTest {

  private static final long ENTWURF = 2L;

  /** Die Stornorechnung zur stornierten Rechnung {@link #ENTWURF}. */
  private static final long STORNORECHNUNG = 3L;

  /** Die Ursprungsrechnung, wenn {@link #ENTWURF} selbst die Stornorechnung ist. */
  private static final long URSPRUNG = 1L;

  /*
   * Die gestellte Rechnung aus Rechnungsdoppel ist vom 30. September mit 10 Tagen Zahlungsziel: Sie
   * ist am 10. Oktober faellig. Die Uhr steht davor, damit die uebrigen Faelle nichts davon sehen.
   */
  private static final Clock VOR_DER_FAELLIGKEIT =
      Clock.fixed(Instant.parse("2026-10-05T08:00:00Z"), ZoneOffset.UTC);

  private static final LocalDate FAELLIG_AM = LocalDate.of(2026, 10, 10);

  @Mock private RechnungRepository rechnungen;
  @Mock private AngebotRepository angebote;
  @Mock private FirmaRepository firmen;
  @Mock private RechnungseinstellungenRepository einstellungen;

  private RechnungLesenUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase =
        new RechnungLesenUseCase(rechnungen, angebote, firmen, einstellungen, VOR_DER_FAELLIGKEIT);
  }

  @Test
  void lese_withAnUnknownRechnung_thenNotFound() {
    // Given
    when(rechnungen.findById(ENTWURF)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.lese(ENTWURF)).isInstanceOf(RechnungNichtGefunden.class);
  }

  @Test
  void lese_aDeletedEntwurf_thenNotFound() {
    // Given — Plan #415, E17: ein gekennzeichneter Entwurf ist fuer jeden Leseweg fort.
    when(rechnungen.findById(ENTWURF))
        .thenReturn(
            Optional.of(
                Rechnungsdoppel.geloescht(ENTWURF, 30L, Instant.parse("2026-10-05T08:42:00Z"))));

    // When / Then
    assertThatThrownBy(() -> useCase.lese(ENTWURF)).isInstanceOf(RechnungNichtGefunden.class);
  }

  @Test
  void lese_whenTheAngebotIsMissing_thenItIsAContradictionInTheBestand() {
    // Given — Angebote werden nie geloescht; fehlt das Angebot, stimmt der Bestand nicht.
    when(rechnungen.findById(ENTWURF))
        .thenReturn(
            Optional.of(
                Rechnungsdoppel.entwurf(ENTWURF, List.of(Rechnungsdoppel.beratung("40.00")))));
    when(angebote.findById(Rechnungsdoppel.ANGEBOT)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.lese(ENTWURF)).isInstanceOf(AngebotNichtGefunden.class);
  }

  @Test
  void lese_thenEveryPositionOfTheAngebotIsAZeileEvenWhenTheEntwurfDoesNotCarryIt() {
    // Given — der Entwurf traegt nur die Beratung, das Angebot hat zwei Positionen.
    gegebenerEntwurf(List.of(Rechnungsdoppel.beratung("40.00")), List.of());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.zeilen())
        .hasSize(2)
        .satisfies(
            zeilen -> assertThat(zeilen.get(0).jetzt()).isEqualByComparingTo("40"),
            zeilen -> assertThat(zeilen.get(1).jetzt()).isEqualByComparingTo("0"),
            zeilen ->
                assertThat(zeilen.get(1).position().id())
                    .isEqualTo(Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID)));
  }

  @Test
  void lese_thenAbgerechnetLeavesThisRechnungOut() {
    // Given — 80 aus einer gestellten Rechnung, 40 im eigenen Entwurf.
    gegebenerEntwurf(
        List.of(Rechnungsdoppel.beratung("40.00")),
        List.of(
            Rechnungsdoppel.gestellt(1L, "R26-0001", List.of(Rechnungsdoppel.beratung("80.00")))));

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.zeilen().getFirst())
        .satisfies(
            zeile -> assertThat(zeile.angeboten()).isEqualByComparingTo("160"),
            zeile -> assertThat(zeile.abgerechnet()).isEqualByComparingTo("80"),
            zeile -> assertThat(zeile.offen()).isEqualByComparingTo("80"),
            zeile -> assertThat(zeile.ueberschreitung()).isEqualByComparingTo("0"));
  }

  @Test
  void lese_whenThisEntwurfGoesBeyondTheRest_thenTheUeberschreitungCountsItsMenge() {
    // Given — 100 sind gestellt, der Entwurf traegt 80: zusammen 20 mehr als angeboten.
    gegebenerEntwurf(
        List.of(Rechnungsdoppel.beratung("80.00")),
        List.of(
            Rechnungsdoppel.gestellt(1L, "R26-0001", List.of(Rechnungsdoppel.beratung("100.00")))));

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.zeilen().getFirst().ueberschreitung()).isEqualByComparingTo("20");
  }

  @Test
  void lese_thenTheRechnungItselfComesAlong() {
    // Given
    gegebenerEntwurf(List.of(Rechnungsdoppel.beratung("40.00")), List.of());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.rechnung().requireId()).isEqualTo(ENTWURF);
  }

  @Test
  void lese_thenTheFirmaOfTheAngebotComesAlong() {
    // Given
    gegebenerEntwurf(List.of(Rechnungsdoppel.beratung("40.00")), List.of());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.firmaId()).isEqualTo(Rechnungsdoppel.FIRMA);
    assertThat(ansicht.firmaName()).isEqualTo(Rechnungsdoppel.FIRMENNAME);
  }

  @Test
  void lese_thenTheTitelOfTheReadAngebotComesAlongWithoutAFurtherRead() {
    // Given — Issue #327: die Seite der Rechnung nennt ihr Angebot beim Titel.
    gegebenerEntwurf(List.of(Rechnungsdoppel.beratung("40.00")), List.of());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then — der Titel kommt vom schon gelesenen Angebot, kein zweiter Zug in den Bestand.
    assertThat(ansicht.angebotTitel()).isEqualTo("Website-Relaunch");
    verify(angebote).findById(Rechnungsdoppel.ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void lese_whenTheFirmaIsMissing_thenItIsAContradictionInTheBestand() {
    // Given — Firmen werden nie geloescht; fehlt die Firma, stimmt der Bestand nicht.
    when(rechnungen.findById(ENTWURF))
        .thenReturn(
            Optional.of(
                Rechnungsdoppel.entwurf(ENTWURF, List.of(Rechnungsdoppel.beratung("40.00")))));
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot()));
    when(firmen.findById(Rechnungsdoppel.FIRMA)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.lese(ENTWURF)).isInstanceOf(FirmaNichtGefunden.class);
  }

  @Test
  void lese_forAnEntwurf_thenTheSteuersatzComesFromTheEinstellungen() {
    // Given — ein Entwurf traegt keinen eigenen Satz (Kriterium 14).
    gegebenerEntwurf(List.of(Rechnungsdoppel.beratung("40.00")), List.of());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.steuersatz()).isEqualByComparingTo("19.00");
    assertThat(ansicht.kleinunternehmer()).isFalse();
  }

  @Test
  void lese_forAnEntwurfInTheKleinunternehmerBetrieb_thenItRechnetWithZeroAndCarriesTheSchalter() {
    // Given — Plan #608, E4, E5: der Schalter ist an, die Einstellungen sagen 19 Prozent, und am
    // Entwurf ist ein Grund gewaehlt. Er bleibt, wirkt aber nicht.
    final Rechnung entwurf =
        Rechnungsdoppel.entwurf(ENTWURF, List.of(Rechnungsdoppel.beratung("40.00")));
    gegebeneRechnung(
        entwurf.geaendert(
            entwurf.rechnungDatum(),
            entwurf.leistungszeitraum(),
            entwurf.positionen(),
            Steuerbefreiung.BILDUNGSLEISTUNG,
            Rechnungsdoppel.ANGELEGT),
        List.of(),
        Rechnungsdoppel.angebot(),
        true);

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.kleinunternehmer()).isTrue();
    assertThat(ansicht.steuersatz()).isEqualByComparingTo("0");
    assertThat(ansicht.einstellungssatz()).isEqualByComparingTo("19.00");
    assertThat(ansicht.rechnung().steuerbefreiung()).isEqualTo(Steuerbefreiung.BILDUNGSLEISTUNG);
  }

  @Test
  void lese_forAGestellteRechnungInTheKleinunternehmerBetrieb_thenItKeepsItsOwnSteuersatz() {
    // Given — #556, Kriterium 9: das Einschalten beruehrt die mit 7 Prozent gestellte nicht.
    gegebeneRechnung(
        Rechnungsdoppel.gestellt(ENTWURF, "R26-0001", List.of(Rechnungsdoppel.beratung("40.00"))),
        List.of(),
        Rechnungsdoppel.angebot(),
        true);

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.steuersatz()).isEqualByComparingTo("7.00");
    assertThat(ansicht.kleinunternehmer()).isTrue();
  }

  @Test
  void lese_forAGestellteRechnung_thenItKeepsItsOwnSteuersatz() {
    // Given — die gestellte Rechnung wurde mit 7 Prozent festgeschrieben.
    gegebeneRechnung(
        Rechnungsdoppel.gestellt(ENTWURF, "R26-0001", List.of(Rechnungsdoppel.beratung("40.00"))),
        List.of(),
        Rechnungsdoppel.angebot());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.steuersatz()).isEqualByComparingTo("7.00");
  }

  @Test
  void lese_forAGestellteRechnung_thenTheEinstellungssatzComesAlongBesideItsOwnSatz() {
    // Given — Plan #544, E13: der Satz der Einstellungen gehoert zu jeder Antwort.
    gegebeneRechnung(
        Rechnungsdoppel.gestellt(ENTWURF, "R26-0001", List.of(Rechnungsdoppel.beratung("40.00"))),
        List.of(),
        Rechnungsdoppel.angebot());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.steuersatz()).isEqualByComparingTo("7.00");
    assertThat(ansicht.einstellungssatz()).isEqualByComparingTo("19.00");
  }

  @Test
  void lese_forAnEntwurfWithAGrund_thenItRechnetWithZeroAndCarriesTheEinstellungssatz() {
    // Given — Plan #544, E3: mit Grund rechnet der Entwurf mit 0; stellt die Maske ungespeichert
    // auf „Mit Mehrwertsteuer" zurueck, rechnet sie mit dem Einstellungssatz.
    final Rechnung entwurf =
        Rechnungsdoppel.entwurf(ENTWURF, List.of(Rechnungsdoppel.beratung("40.00")));
    gegebeneRechnung(
        entwurf.geaendert(
            entwurf.rechnungDatum(),
            entwurf.leistungszeitraum(),
            entwurf.positionen(),
            Steuerbefreiung.GESCHAEFTSKUNDE_EU,
            Rechnungsdoppel.ANGELEGT),
        List.of(),
        Rechnungsdoppel.angebot());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.steuersatz()).isEqualByComparingTo("0");
    assertThat(ansicht.einstellungssatz()).isEqualByComparingTo("19.00");
    assertThat(ansicht.rechnung().steuerbefreiung()).isEqualTo(Steuerbefreiung.GESCHAEFTSKUNDE_EU);
  }

  @Test
  void lese_whenTheAngebotWasRepriced_thenTheZeileShowsThePriceOfTheEntwurf() {
    // Given — der Entwurf haelt 100,00 fest, das Angebot steht inzwischen auf 120,00 (Frage 15).
    gegebeneRechnung(
        Rechnungsdoppel.entwurf(
            ENTWURF, List.of(Rechnungsdoppel.beratung("40.00", new BigDecimal("100.00")))),
        List.of(),
        Rechnungsdoppel.angebot(
            Angebotsstatus.BESTELLT,
            List.of(
                new Angebotsposition(
                    Long.valueOf(Rechnungsdoppel.BERATUNG_ID),
                    "Beratung, neu benannt",
                    Abrechnungsmodus.AUFWAND,
                    new BigDecimal("160.00"),
                    Einheit.STUNDE,
                    new BigDecimal("120.00"),
                    Year.of(2026),
                    null))));

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.zeilen().getFirst().einzelpreis()).isEqualByComparingTo("100.00");
    assertThat(ansicht.zeilen().getFirst().bezeichnung()).isEqualTo("Beratung");
  }

  @Test
  void lese_whenTheEntwurfDoesNotCarryThePosition_thenTextAndPriceComeFromTheAngebot() {
    // Given — die Pauschale steht nur im Angebot.
    gegebenerEntwurf(List.of(Rechnungsdoppel.beratung("40.00")), List.of());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.zeilen().get(1).bezeichnung()).isEqualTo("Schulungstag");
    assertThat(ansicht.zeilen().get(1).einzelpreis()).isEqualByComparingTo("1200.00");
  }

  @Test
  void lese_forAGestellteRechnung_thenTheFirmaNameComesFromTheCopy() {
    // Given — die Firma heisst heute anders als beim Stellen (Kriterium 14).
    gegebeneRechnung(
        Rechnungsdoppel.gestelltMitKopien(
            ENTWURF, "R26-0001", List.of(Rechnungsdoppel.beratung("40.00"))),
        List.of(),
        Rechnungsdoppel.angebot());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then — der Beleg zeigt den Namen, den der Kunde darauf gelesen hat.
    assertThat(ansicht.firmaName()).isEqualTo(Rechnungsdoppel.EMPFAENGER_KOPIE.firma());
    assertThat(ansicht.firmaId()).isEqualTo(Rechnungsdoppel.FIRMA);
  }

  @Test
  void lese_withoutStorno_thenGrundAndBothVerweiseAreNullAndNoStornorechnungIsSought() {
    // Given — eine gestellte Rechnung, die nicht storniert ist.
    gegebeneRechnung(
        Rechnungsdoppel.gestellt(ENTWURF, "R26-0001", List.of(Rechnungsdoppel.beratung("40.00"))),
        List.of(),
        Rechnungsdoppel.angebot());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then — kein Zug nach der Gegenrichtung, wo es keine geben kann.
    assertThat(ansicht.storno()).isEqualTo(new Stornoangaben(null, null, null));
    verify(rechnungen, never()).findStornorechnungZu(anyLong());
  }

  @Test
  void lese_aStornierteRechnung_thenItNamesItsStornorechnungAndItsGrund() {
    // Given — Plan #514, E10: die Gegenrichtung liest das Repository ueber findStornorechnungZu.
    final Rechnung ursprung = Rechnungsdoppel.storniert(ENTWURF, "R26-0001");
    final Rechnung storno = Rechnungsdoppel.stornorechnung(STORNORECHNUNG, ursprung, "R26-0002");
    gegebeneRechnung(ursprung, List.of(storno), Rechnungsdoppel.angebot());
    when(rechnungen.findStornorechnungZu(ENTWURF)).thenReturn(Optional.of(storno));

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.storno())
        .isEqualTo(
            new Stornoangaben(
                Rechnungsdoppel.RECHNUNGSSTORNOGRUND,
                new Rechnungsverweis(STORNORECHNUNG, "R26-0002", Rechnungsdoppel.STORNODATUM),
                null));
  }

  @Test
  void lese_aStornorechnung_thenItNamesItsUrsprungAndTheGrundOfTheUrsprung() {
    // Given — der Grund steht an der Ursprungsrechnung und gilt an beiden Seiten (E10, E11).
    final Rechnung ursprung = Rechnungsdoppel.storniert(URSPRUNG, "R26-0001");
    final Rechnung storno = Rechnungsdoppel.stornorechnung(ENTWURF, ursprung, "R26-0002");
    gegebeneRechnung(storno, List.of(ursprung), Rechnungsdoppel.angebot());
    when(rechnungen.findById(URSPRUNG)).thenReturn(Optional.of(ursprung));

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.storno())
        .isEqualTo(
            new Stornoangaben(
                Rechnungsdoppel.RECHNUNGSSTORNOGRUND,
                null,
                new Rechnungsverweis(URSPRUNG, "R26-0001", LocalDate.of(2026, 9, 30))));
    verify(rechnungen, never()).findStornorechnungZu(anyLong());
  }

  @Test
  void lese_forAGestellteRechnungBeforeItsDueDay_thenItCarriesTheFaelligkeitButIsNotOverdue() {
    // Given — Plan #587, E1, E3: 30. September plus 10 Tage, heute ist der 5. Oktober.
    gegebeneGestellte();

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.faelligAm()).isEqualTo(FAELLIG_AM);
    assertThat(ansicht.ueberfaellig()).isFalse();
    assertThat(ansicht.tageUeberfaellig()).isNull();
  }

  @Test
  void lese_onTheDueDayLateInTheEveningGermanTime_thenNotYetOverdue() {
    // Given — 21:30 UTC am 10. Oktober ist 23:30 deutscher Zeit, noch der Faelligkeitstag.
    gegebeneGestellte();
    final RechnungLesenUseCase spaetAbends =
        new RechnungLesenUseCase(
            rechnungen, angebote, firmen, einstellungen, uhr("2026-10-10T21:30:00Z"));

    // When
    final Rechnungsansicht ansicht = spaetAbends.lese(ENTWURF);

    // Then
    assertThat(ansicht.ueberfaellig()).isFalse();
    assertThat(ansicht.tageUeberfaellig()).isNull();
  }

  @Test
  void lese_afterMidnightGermanTimeAlthoughUtcIsStillOnTheDueDay_thenOverdueSinceOneDay() {
    // Given — #507, Kriterium 2: 22:30 UTC am 10. Oktober ist schon der 11. nach deutscher Zeit.
    gegebeneGestellte();
    final RechnungLesenUseCase nachMitternacht =
        new RechnungLesenUseCase(
            rechnungen, angebote, firmen, einstellungen, uhr("2026-10-10T22:30:00Z"));

    // When
    final Rechnungsansicht ansicht = nachMitternacht.lese(ENTWURF);

    // Then
    assertThat(ansicht.faelligAm()).isEqualTo(FAELLIG_AM);
    assertThat(ansicht.ueberfaellig()).isTrue();
    assertThat(ansicht.tageUeberfaellig()).isEqualTo(1L);
  }

  @Test
  void lese_forABezahlteRechnungLongAfterItsDueDay_thenNotOverdueAndItsBezahltAmComesAlong() {
    // Given — #507, Kriterien 3, 7 und 13: die Faelligkeit bleibt, ueberfaellig ist sie nie.
    final LocalDate bezahltAm = LocalDate.of(2026, 10, 20);
    gegebeneRechnung(
        Rechnungsdoppel.gestellt(ENTWURF, "R26-0001", List.of(Rechnungsdoppel.beratung("40.00")))
            .mitZustand(Rechnungszustand.BEZAHLT, bezahltAm, Rechnungsdoppel.ANGELEGT),
        List.of(),
        Rechnungsdoppel.angebot());
    final RechnungLesenUseCase spaeter =
        new RechnungLesenUseCase(
            rechnungen, angebote, firmen, einstellungen, uhr("2027-01-01T12:00:00Z"));

    // When
    final Rechnungsansicht ansicht = spaeter.lese(ENTWURF);

    // Then
    assertThat(ansicht.faelligAm()).isEqualTo(FAELLIG_AM);
    assertThat(ansicht.ueberfaellig()).isFalse();
    assertThat(ansicht.tageUeberfaellig()).isNull();
    assertThat(ansicht.rechnung().bezahltAm()).isEqualTo(bezahltAm);
  }

  @Test
  void lese_forAnEntwurf_thenNoFaelligkeit() {
    // Given — E9: ein Entwurf ist noch nicht draussen.
    gegebenerEntwurf(List.of(Rechnungsdoppel.beratung("40.00")), List.of());

    // When
    final Rechnungsansicht ansicht = useCase.lese(ENTWURF);

    // Then
    assertThat(ansicht.faelligAm()).isNull();
    assertThat(ansicht.ueberfaellig()).isFalse();
    assertThat(ansicht.tageUeberfaellig()).isNull();
  }

  private void gegebeneGestellte() {
    gegebeneRechnung(
        Rechnungsdoppel.gestellt(ENTWURF, "R26-0001", List.of(Rechnungsdoppel.beratung("40.00"))),
        List.of(),
        Rechnungsdoppel.angebot());
  }

  private static Clock uhr(final String zeitpunkt) {
    return Clock.fixed(Instant.parse(zeitpunkt), ZoneOffset.UTC);
  }

  private void gegebenerEntwurf(
      final List<Rechnungsposition> eigene, final List<Rechnung> weitere) {
    gegebeneRechnung(Rechnungsdoppel.entwurf(ENTWURF, eigene), weitere, Rechnungsdoppel.angebot());
  }

  /*
   * Firma und Einstellungen gehoeren zu jeder Antwort: Die Maske zeigt den Namen der Firma, und der
   * geltende Steuersatz kommt beim Entwurf aus den Einstellungen.
   */
  private void gegebeneRechnung(
      final Rechnung rechnung, final List<Rechnung> weitere, final Angebot angebot) {
    gegebeneRechnung(rechnung, weitere, angebot, false);
  }

  private void gegebeneRechnung(
      final Rechnung rechnung,
      final List<Rechnung> weitere,
      final Angebot angebot,
      final boolean kleinunternehmer) {
    when(rechnungen.findById(ENTWURF)).thenReturn(Optional.of(rechnung));
    when(angebote.findById(Rechnungsdoppel.ANGEBOT)).thenReturn(Optional.of(angebot));
    when(firmen.findById(Rechnungsdoppel.FIRMA))
        .thenReturn(
            Optional.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, Rechnungsdoppel.FIRMENNAME)));
    when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(
                new Nummernmuster("R{JJ}-{NNNN}"), new BigDecimal("19.00"), 10, kleinunternehmer));
    final List<Rechnung> alle = new ArrayList<>(weitere);
    alle.add(rechnung);
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.copyOf(alle));
  }
}
