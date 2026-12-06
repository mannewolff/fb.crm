package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.firma.application.FirmaNichtGefunden;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.rechnung.domain.NachgetrageneRechnung;
import org.mwolff.fbcrm.rechnung.domain.NachgetrageneRechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.ZahlungserinnerungRepository;

/**
 * Die Liste aller Rechnungen (#160, Kriterium 1).
 *
 * <p>Gegenstand sind die Reihenfolge — neueste zuerst, bei gleichem Datum die hoehere Kennung —,
 * der Name der Firma an jeder Zeile und der Bruttobetrag. Der Steuersatz kommt dabei aus zwei
 * Quellen: Ein Entwurf hat noch keinen und rechnet mit dem der aktuellen Einstellungen, eine
 * gestellte Rechnung mit ihrem eigenen, festgeschriebenen (Kriterium 14).
 *
 * <p>Daneben stehen die nachgetragenen Rechnungen in derselben Liste (Plan #259, E18 und E19; #254,
 * Kriterien 6 und 7): nach der Gesamtordnung einsortiert, mit dem Brutto wie erfasst, und die
 * Firmennamen beider Arten kommen in <b>einem</b> Aufruf.
 */
@ExtendWith(MockitoExtension.class)
class RechnungenUebersichtUseCaseTest {

  private static final long ZWEITES_ANGEBOT = 12L;
  private static final long ZWEITE_FIRMA = 6L;

  /* Vor jeder Faelligkeit der Faelle: Die gestellte vom 30. September ist am 10. Oktober faellig. */
  private static final Clock VOR_DER_FAELLIGKEIT =
      Clock.fixed(Instant.parse("2026-10-05T08:00:00Z"), ZoneOffset.UTC);

  @Mock private RechnungRepository rechnungen;
  @Mock private NachgetrageneRechnungRepository nachtraege;
  @Mock private AngebotRepository angebote;
  @Mock private FirmaRepository firmen;
  @Mock private RechnungseinstellungenRepository einstellungen;
  @Mock private ZahlungserinnerungRepository erinnerungen;

  @Captor private ArgumentCaptor<Collection<Long>> gefragteFirmen;

  private RechnungenUebersichtUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase =
        new RechnungenUebersichtUseCase(
            rechnungen,
            nachtraege,
            angebote,
            firmen,
            einstellungen,
            erinnerungen,
            VOR_DER_FAELLIGKEIT);
  }

  private void gegebeneEinstellungen(final String steuersatz) {
    gegebeneEinstellungen(steuersatz, false);
  }

  private void gegebeneEinstellungen(final String steuersatz, final boolean kleinunternehmer) {
    when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(
                new Nummernmuster("R{JJ}-{NNNN}"),
                new BigDecimal(steuersatz),
                10,
                kleinunternehmer));
  }

  @Test
  void rechnungen_thenNewestFirstAndAtTheSameDatumTheHigherId() {
    // Given — zwei Rechnungen am selben Tag, eine spaetere davor.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LocalDate.of(2026, 9, 30)),
                Rechnungsdoppel.gestellt(
                    3L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0003",
                    List.of(Rechnungsdoppel.beratung("10.00")),
                    LocalDate.of(2026, 9, 30)),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("20.00")),
                    LocalDate.of(2026, 10, 5))));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then
    assertThat(zeilen).extracting(Rechnungslistenzeile::id).containsExactly(2L, 3L, 1L);
  }

  @Test
  void rechnungen_withAStorno_thenUrsprungAndStornorechnungNameEachOtherAndCarryTheGrund() {
    // Given — Plan #514, E10: der Verweis steht nur an der Stornorechnung; die Gegenrichtung
    // ergibt sich aus derselben Liste, ohne weiteren Zug in den Bestand.
    final Rechnung ursprung = Rechnungsdoppel.storniert(1L, "R26-0001");
    final Rechnung storno = Rechnungsdoppel.stornorechnung(2L, ursprung, "R26-0002");
    final Rechnung unberuehrt =
        Rechnungsdoppel.gestellt(3L, "R26-0003", List.of(Rechnungsdoppel.beratung("5.00")));
    when(rechnungen.findAlle()).thenReturn(List.of(ursprung, storno, unberuehrt));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then — die Stornorechnung ist eine eigene Zeile mit negativem Betrag (Kriterium 10).
    assertThat(zeilen).extracting(Rechnungslistenzeile::id).containsExactly(2L, 3L, 1L);
    assertThat(zeilen.get(0).zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(zeilen.get(0).brutto()).isEqualByComparingTo("-1070.00");
    assertThat(zeilen.get(0).storno())
        .isEqualTo(
            new Stornoangaben(
                Rechnungsdoppel.RECHNUNGSSTORNOGRUND,
                null,
                new Rechnungsverweis(1L, "R26-0001", LocalDate.of(2026, 9, 30))));
    assertThat(zeilen.get(1).storno()).isEqualTo(Stornoangaben.KEINE);
    assertThat(zeilen.get(2).zustand()).isEqualTo(Rechnungszustand.STORNIERT);
    assertThat(zeilen.get(2).storno())
        .isEqualTo(
            new Stornoangaben(
                Rechnungsdoppel.RECHNUNGSSTORNOGRUND,
                new Rechnungsverweis(2L, "R26-0002", Rechnungsdoppel.STORNODATUM),
                null));
    verify(rechnungen, never()).findStornorechnungZu(anyLong());
  }

  @Test
  void rechnungen_withAStornoWhoseUrsprungIsNotInTheList_thenTheStornoNamesNoUrsprung() {
    // Given — die Stornorechnung verweist auf eine Kennung, die die Liste nicht enthaelt.
    final Rechnung ursprung = Rechnungsdoppel.storniert(1L, "R26-0001");
    final Rechnung storno = Rechnungsdoppel.stornorechnung(2L, ursprung, "R26-0002");
    when(rechnungen.findAlle()).thenReturn(List.of(storno));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then — die Zeile entsteht, nur ohne Verweis auf den Ursprung.
    assertThat(zeilen).extracting(Rechnungslistenzeile::id).containsExactly(2L);
    assertThat(zeilen.get(0).storno().ursprung()).isNull();
    assertThat(zeilen.get(0).storno().stornorechnung()).isNull();
  }

  @Test
  void rechnungen_thenEachZeileCarriesTheIdAndNameOfItsFirma() {
    // Given — zwei Angebote an zwei Firmen.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LocalDate.of(2026, 9, 30)),
                Rechnungsdoppel.entwurf(
                    2L, ZWEITES_ANGEBOT, List.of(Rechnungsdoppel.beratung("10.00")))));
    when(angebote.findAlle(Optional.empty()))
        .thenReturn(
            List.of(
                Rechnungsdoppel.angebot(),
                new Angebot(
                    Long.valueOf(ZWEITES_ANGEBOT),
                    ZWEITE_FIRMA,
                    null,
                    false,
                    Angebotsstatus.BESTELLT,
                    false,
                    null,
                    Rechnungsdoppel.ANGEBOTSDATUM,
                    "Website-Relaunch",
                    null,
                    List.of(Rechnungsdoppel.BERATUNG),
                    Rechnungsdoppel.ANGELEGT,
                    Rechnungsdoppel.ANGELEGT,
                    0L,
                    null)));
    when(firmen.findAllById(any()))
        .thenReturn(
            List.of(
                Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG"),
                Rechnungsdoppel.firma(ZWEITE_FIRMA, "Biber GmbH")));
    gegebeneEinstellungen("19.00");

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then
    assertThat(zeilen)
        .extracting(
            Rechnungslistenzeile::id,
            Rechnungslistenzeile::firmaId,
            Rechnungslistenzeile::firmaName)
        .containsExactlyInAnyOrder(
            tuple(1L, Rechnungsdoppel.FIRMA, "Adler AG"), tuple(2L, ZWEITE_FIRMA, "Biber GmbH"));
    verify(firmen).findAllById(gefragteFirmen.capture());
    assertThat(gefragteFirmen.getValue())
        .containsExactlyInAnyOrder(Rechnungsdoppel.FIRMA, ZWEITE_FIRMA);
  }

  @Test
  void rechnungen_forAnEntwurf_thenTheBruttoUsesTheSteuersatzOfTheEinstellungen() {
    // Given — 80 Stunden zu 100,00 € netto, 19 Prozent aus den Einstellungen.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("80.00")))));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then
    assertThat(zeilen)
        .singleElement()
        .extracting(Rechnungslistenzeile::brutto)
        .isEqualTo(new BigDecimal("9520.00"));
  }

  @Test
  void rechnungen_forAnEntwurfInTheKleinunternehmerBetrieb_thenTheBruttoIsTheNetto() {
    // Given — Plan #608, E4: der Schalter ist an, die Einstellungen sagen weiter 19 Prozent.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("80.00")))));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00", true);

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then
    assertThat(zeilen)
        .singleElement()
        .extracting(Rechnungslistenzeile::brutto)
        .isEqualTo(new BigDecimal("8000.00"));
  }

  @Test
  void rechnungen_forAGestellteRechnung_thenTheBruttoUsesItsOwnSteuersatz() {
    // Given — die gestellte Rechnung traegt 7 Prozent, die Einstellungen stehen auf 19.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L, "R26-0001", List.of(Rechnungsdoppel.beratung("80.00")))));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then
    assertThat(zeilen)
        .singleElement()
        .extracting(Rechnungslistenzeile::brutto)
        .isEqualTo(new BigDecimal("8560.00"));
  }

  @Test
  void rechnungen_withBothArten_thenOneListInTheGesamtordnungAndOneCallForTheFirmen() {
    // Given — eine geschriebene und zwei nachgetragene Rechnungen, eine davon an eine zweite Firma.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    3L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0003",
                    List.of(Rechnungsdoppel.beratung("10.00")),
                    LocalDate.of(2026, 9, 30))));
    final var anZweiteFirma =
        new NachgetrageneRechnung(
            Long.valueOf(3L),
            ZWEITE_FIRMA,
            "AR-3",
            LocalDate.of(2026, 9, 30),
            new BigDecimal("50.00"),
            new BigDecimal("59.50"),
            Rechnungszustand.BEZAHLT,
            null,
            Rechnungsdoppel.ANGELEGT,
            Rechnungsdoppel.ANGELEGT,
            0L,
            null);
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                anZweiteFirma,
                Rechnungsdoppel.nachgetragen(
                    1L, "AR-1", LocalDate.of(2026, 10, 2), "100.00", "119.00", null)));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(
            List.of(
                Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG"),
                Rechnungsdoppel.firma(ZWEITE_FIRMA, "Biber GmbH")));
    gegebeneEinstellungen("19.00");

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then — neueste zuerst; am 30. September die geschriebene vor der nachgetragenen.
    assertThat(zeilen)
        .extracting(
            Rechnungslistenzeile::nachgetragen,
            Rechnungslistenzeile::id,
            Rechnungslistenzeile::firmaName,
            Rechnungslistenzeile::brutto,
            Rechnungslistenzeile::zustand)
        .containsExactly(
            tuple(true, 1L, "Adler AG", new BigDecimal("119.00"), Rechnungszustand.GESTELLT),
            tuple(false, 3L, "Adler AG", new BigDecimal("1070.00"), Rechnungszustand.GESTELLT),
            tuple(true, 3L, "Biber GmbH", new BigDecimal("59.50"), Rechnungszustand.BEZAHLT));
    verify(firmen, times(1)).findAllById(gefragteFirmen.capture());
    assertThat(gefragteFirmen.getValue())
        .containsExactlyInAnyOrder(Rechnungsdoppel.FIRMA, ZWEITE_FIRMA);
  }

  @Test
  void rechnungen_afterMidnightGermanTime_thenTheGestellteIsOverdueAndTheNachgetragenNever() {
    // Given — Plan #587, E3: 22:30 UTC am 10. Oktober ist der 11. nach deutscher Zeit; die
    // gestellte vom 30. September mit 10 Tagen ist am 10. faellig. Die nachgetragene ist alt und
    // offen, hat aber nie eine Faelligkeit (#507, Kriterium 10).
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    3L, "R26-0003", List.of(Rechnungsdoppel.beratung("10.00")))));
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                    1L, "AR-1", LocalDate.of(2025, 1, 2), "100.00", "119.00", null)));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");
    final RechnungenUebersichtUseCase nachMitternacht =
        new RechnungenUebersichtUseCase(
            rechnungen,
            nachtraege,
            angebote,
            firmen,
            einstellungen,
            erinnerungen,
            Clock.fixed(Instant.parse("2026-10-10T22:30:00Z"), ZoneOffset.UTC));

    // When
    final List<Rechnungslistenzeile> zeilen = nachMitternacht.rechnungen();

    // Then
    assertThat(zeilen)
        .extracting(
            Rechnungslistenzeile::nachgetragen,
            Rechnungslistenzeile::faelligAm,
            Rechnungslistenzeile::ueberfaellig)
        .containsExactly(tuple(false, LocalDate.of(2026, 10, 10), true), tuple(true, null, false));
  }

  @Test
  void rechnungen_onTheDueDayLateInTheEveningGermanTime_thenNotYetOverdue() {
    // Given — 21:30 UTC am 10. Oktober ist 23:30 deutscher Zeit, noch der Faelligkeitstag.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    3L, "R26-0003", List.of(Rechnungsdoppel.beratung("10.00")))));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");
    final RechnungenUebersichtUseCase spaetAbends =
        new RechnungenUebersichtUseCase(
            rechnungen,
            nachtraege,
            angebote,
            firmen,
            einstellungen,
            erinnerungen,
            Clock.fixed(Instant.parse("2026-10-10T21:30:00Z"), ZoneOffset.UTC));

    // When / Then
    assertThat(spaetAbends.rechnungen().getFirst().ueberfaellig()).isFalse();
  }

  @Test
  void rechnungen_forNachgetragene_thenDokumentFollowsThePdfSchluesselAndNotTheZustand() {
    // Given — eine abgeschriebene mit Original, eine gestellte ohne; keine geschriebene Rechnung.
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                        1L, "AR-1", LocalDate.of(2026, 9, 1), "10.00", "10.00", "nachtrag/1.pdf")
                    .mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.nachgetragen(
                    2L, "AR-2", LocalDate.of(2026, 9, 2), "10.00", "10.00", null)));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of());
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then
    assertThat(zeilen)
        .extracting(Rechnungslistenzeile::id, Rechnungslistenzeile::hatDokument)
        .containsExactly(tuple(2L, false), tuple(1L, true));
    verify(firmen, times(1)).findAllById(any());
  }

  @Test
  void rechnungen_whenTheFirmaOfANachtragIsMissing_thenItIsAContradictionInTheBestand() {
    // Given
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                    1L, "AR-1", LocalDate.of(2026, 9, 1), "10.00", "10.00", null)));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of());
    when(firmen.findAllById(any())).thenReturn(List.of());
    gegebeneEinstellungen("19.00");

    // When / Then
    assertThatThrownBy(() -> useCase.rechnungen()).isInstanceOf(FirmaNichtGefunden.class);
  }

  @Test
  void rechnungen_whenThereAreNone_thenAnswersEmptyWithoutAskingFurther() {
    // Given — weder geschriebene noch nachgetragene.
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle()).thenReturn(List.of());

    // When
    final List<Rechnungslistenzeile> zeilen = useCase.rechnungen();

    // Then
    assertThat(zeilen).isEmpty();
    verifyNoInteractions(angebote, firmen, einstellungen);
  }

  @Test
  void rechnungen_whenTheAngebotOfARechnungIsMissing_thenItIsAContradictionInTheBestand() {
    // Given
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("10.00")))));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of());

    // When / Then
    assertThatThrownBy(() -> useCase.rechnungen()).isInstanceOf(AngebotNichtGefunden.class);
  }

  @Test
  void rechnungen_whenTheFirmaOfAnAngebotIsMissing_thenItIsAContradictionInTheBestand() {
    // Given — Firmen werden nie geloescht; fehlt der Name, stimmt der Bestand nicht.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("10.00")))));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any())).thenReturn(List.of());
    gegebeneEinstellungen("19.00");

    // When / Then
    assertThatThrownBy(() -> useCase.rechnungen()).isInstanceOf(FirmaNichtGefunden.class);
  }

  /* Nach der Faelligkeit: Die gestellte vom 30. September ist am 10. Oktober faellig. */
  private static final Clock NACH_DER_FAELLIGKEIT =
      Clock.fixed(Instant.parse("2026-10-20T08:00:00Z"), ZoneOffset.UTC);

  private List<Rechnungslistenzeile> nachDerFaelligkeit(final Rechnung rechnung) {
    when(rechnungen.findAlle()).thenReturn(List.of(rechnung));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");
    return new RechnungenUebersichtUseCase(
            rechnungen,
            nachtraege,
            angebote,
            firmen,
            einstellungen,
            erinnerungen,
            NACH_DER_FAELLIGKEIT)
        .rechnungen();
  }

  private static Rechnung ueberfaellige() {
    return Rechnungsdoppel.gestellt(3L, "R26-0003", List.of(Rechnungsdoppel.beratung("10.00")));
  }

  @Test
  void rechnungen_forAnOverdueRechnungWithTwoErinnerungen_thenErinnertAmIsTheDayOfTheLast() {
    // Given — E11: die Abfrage liefert je Rechnung schon den juengsten Zeitpunkt.
    when(erinnerungen.letzteJeRechnung())
        .thenReturn(Map.of(3L, Instant.parse("2026-10-15T09:00:00Z")));

    // When
    final List<Rechnungslistenzeile> zeilen = nachDerFaelligkeit(ueberfaellige());

    // Then
    assertThat(zeilen.getFirst().ueberfaellig()).isTrue();
    assertThat(zeilen.getFirst().erinnertAm()).isEqualTo(LocalDate.of(2026, 10, 15));
  }

  @Test
  void rechnungen_forAnOverdueRechnungWithoutErinnerung_thenErinnertAmIsNull() {
    // Given — eine Erinnerung nur an einer anderen Rechnung.
    when(erinnerungen.letzteJeRechnung())
        .thenReturn(Map.of(99L, Instant.parse("2026-10-15T09:00:00Z")));

    // When / Then
    assertThat(nachDerFaelligkeit(ueberfaellige()).getFirst().erinnertAm()).isNull();
  }

  @Test
  void rechnungen_forABezahlteRechnungWithAnEarlierErinnerung_thenErinnertAmIsNull() {
    // Given — #511, Kriterium 12: nicht ueberfaellig, auch wenn frueher erinnert wurde.
    when(erinnerungen.letzteJeRechnung())
        .thenReturn(Map.of(3L, Instant.parse("2026-10-15T09:00:00Z")));
    final Rechnung bezahlt =
        ueberfaellige()
            .mitZustand(
                Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 18), Rechnungsdoppel.ANGELEGT);

    // When
    final Rechnungslistenzeile zeile = nachDerFaelligkeit(bezahlt).getFirst();

    // Then
    assertThat(zeile.ueberfaellig()).isFalse();
    assertThat(zeile.erinnertAm()).isNull();
  }

  @Test
  void rechnungen_forANachgetrageneRechnung_thenErinnertAmIsNull() {
    // Given — dieselbe Kennung im anderen Raum: Nachgetragene tragen nie eines (E11).
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                    3L, "AR-3", LocalDate.of(2025, 1, 2), "100.00", "119.00", null)));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of());
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");
    when(erinnerungen.letzteJeRechnung())
        .thenReturn(Map.of(3L, Instant.parse("2026-10-15T09:00:00Z")));

    // When
    final List<Rechnungslistenzeile> zeilen =
        new RechnungenUebersichtUseCase(
                rechnungen,
                nachtraege,
                angebote,
                firmen,
                einstellungen,
                erinnerungen,
                NACH_DER_FAELLIGKEIT)
            .rechnungen();

    // Then
    assertThat(zeilen.getFirst().erinnertAm()).isNull();
  }

  @Test
  void rechnungen_forAnErinnerungAt2330Utc_thenErinnertAmIsTheNextDayInGermanTime() {
    // Given — 23:30 UTC am 15. Oktober ist der 16. nach deutscher Zeit.
    when(erinnerungen.letzteJeRechnung())
        .thenReturn(Map.of(3L, Instant.parse("2026-10-15T23:30:00Z")));

    // When / Then
    assertThat(nachDerFaelligkeit(ueberfaellige()).getFirst().erinnertAm())
        .isEqualTo(LocalDate.of(2026, 10, 16));
  }

  @Test
  void rechnungen_withSeveralRechnungen_thenLetzteJeRechnungIsReadExactlyOnce() {
    // Given — E11: eine Abfrage fuer alle Zeilen, keine je Zeile.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                ueberfaellige(),
                Rechnungsdoppel.gestellt(
                    4L, "R26-0004", List.of(Rechnungsdoppel.beratung("20.00")))));
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(any()))
        .thenReturn(List.of(Rechnungsdoppel.firma(Rechnungsdoppel.FIRMA, "Adler AG")));
    gegebeneEinstellungen("19.00");

    // When
    new RechnungenUebersichtUseCase(
            rechnungen,
            nachtraege,
            angebote,
            firmen,
            einstellungen,
            erinnerungen,
            NACH_DER_FAELLIGKEIT)
        .rechnungen();

    // Then
    verify(erinnerungen, times(1)).letzteJeRechnung();
  }
}
