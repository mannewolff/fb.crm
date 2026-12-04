package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.common.Geldrechnung;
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
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Was die Rechnung anderen Modulen ueber ihre gestellten Rechnungen sagt (Plan #208, E5).
 *
 * <p>Gegenstand sind zwei Auskuenfte aus <b>einem</b> Durchlauf: je Monat die Abrechnung aus Netto,
 * Brutto und Anzahl der in ihm gestellten Rechnungen (#206, Kriterium 7; Plan #274, E4) und die
 * abgerechneten Mengen je Angebotsposition ueber alle Monate (Kriterium 5). Ein Monat ohne
 * gestellte Rechnung steht nicht in der Karte. Ein Entwurf zaehlt in keine von beiden (Kriterium 6
 * der fachlichen Quelle, Antwort 6) — eine <b>bezahlte oder abgeschriebene</b> dagegen in beide:
 * Sie ist draussen, und ihr Ausgang aendert daran nichts (Issue #253).
 *
 * <p>Ueber den Monat entscheidet allein das Rechnungsdatum und nicht der Zeitpunkt des Stellens
 * (Antwort 4), und Brutto entsteht je Rechnung mit ihrem festgeschriebenen Satz — auf denselben
 * Cent wie in der Rechnungsliste (Kriterium 9).
 *
 * <p>Eine <b>nachgetragene</b> Rechnung zaehlt in die Abrechnung des Monats ihres Rechnungsdatums
 * mit Netto und Brutto wie erfasst; die Mengen je Angebotsposition beruehrt sie nicht, denn sie
 * gehoert zu keinem Angebot (Plan #259, E20; #254, Kriterien 9 und 11).
 *
 * <p>Dazu, <b>wie viel davon noch offen ist</b> (Issue #284): Eine gestellte Rechnung traegt ihr
 * Netto und eine 1 in die offenen Felder, eine bezahlte und eine abgeschriebene nichts — und das an
 * beiden Aggregaten gleich, der geschriebenen Rechnung wie dem Nachtrag. „Abgerechnet" bleibt davon
 * unberuehrt: Es zaehlt den Umsatz nach Rechnungsdatum und nicht den Zahlungseingang.
 *
 * <p>Und als dritte Antwort <b>die offenen Rechnungen selbst</b> (Issue #285): dieselbe Auswahl wie
 * beim offenen Betrag, aber als Zeilen mit Art, Kennung, Nummer, Firmenname, Rechnungsdatum und
 * Netto, aelteste zuerst. Der Firmenname kommt bei der geschriebenen Rechnung ueber ihr Angebot und
 * bei der nachgetragenen von ihr selbst; fehlt eines von beidem im Bestand, ist das ein Widerspruch
 * und keine leere Zeile. Ohne eine offene Rechnung wird nach Angeboten und Firmen gar nicht
 * gefragt.
 *
 * <p>Jede offene Zeile traegt ihre <b>Faelligkeit</b> und ob sie an dem gefragten Tag
 * <b>ueberfaellig</b> ist (Plan #587, E12; #507, Kriterien 9 und 10): Die ueberfaelligen stehen
 * oben, die aelteste Faelligkeit zuerst, bei gleicher Faelligkeit nach Rechnungsdatum; darunter die
 * uebrigen in der bisherigen Reihenfolge. Ein Nachtrag hat keine Faelligkeit und ist nie
 * ueberfaellig. {@code OffenePosten} bleibt ohne eigene Testklasse und wird hier geprueft.
 *
 * <p>Die <b>zweite Tuer</b> (Plan #288, E4) nennt die gestellten Rechnungen einzeln: je Rechnung
 * Rechnungsdatum, Netto, Brutto, Steuersatz, Zustand und Firma. Sie waehlt dieselben Rechnungen wie
 * die Abrechnung je Monat und rechnet sie mit denselben Betraegen; darum trifft ihre Summe ueber
 * ein Jahr den Cent der Monate dieses Jahres (E5). Ein Nachtrag traegt keinen Satz, und es wird
 * keiner aus seinen Betraegen abgeleitet.
 */
@ExtendWith(MockitoExtension.class)
class RechnungsauskunftTest {

  private static final YearMonth SEPTEMBER = YearMonth.of(2026, 9);
  private static final YearMonth OKTOBER = YearMonth.of(2026, 10);

  private static final LocalDate ERSTER_SEPTEMBER = LocalDate.of(2026, 9, 1);
  private static final LocalDate LETZTER_SEPTEMBER = LocalDate.of(2026, 9, 30);
  private static final LocalDate ERSTER_OKTOBER = LocalDate.of(2026, 10, 1);
  private static final LocalDate LETZTER_DEZEMBER_VORJAHR = LocalDate.of(2025, 12, 31);

  /**
   * Der heutige Tag der meisten Faelle: der 11. September, an dem die frueheste Rechnung dieser
   * Tests (1. September, Zahlungsziel 10 Tage) faellig wird. Ueberfaellig ist an ihm noch keine —
   * die Faelle zur Faelligkeit (Plan #587, E12) nennen ihren Tag selbst.
   */
  private static final LocalDate HEUTE = LocalDate.of(2026, 9, 11);

  /** Der heutige Tag der Faelle zur Ueberfaelligkeit (Plan #587, E12; #507, Kriterium 9). */
  private static final LocalDate EINUNDZWANZIGSTER_OKTOBER = LocalDate.of(2026, 10, 21);

  /** Eine zweite Firma — die eines Nachtrags, der an keinem Angebot haengt. */
  private static final long BIRKE = 6L;

  private static final String BIRKE_NAME = "Birke GmbH";

  @Mock private RechnungRepository rechnungen;
  @Mock private NachgetrageneRechnungRepository nachtraege;
  @Mock private RechnungseinstellungenRepository einstellungen;
  @Mock private AngebotRepository angebote;
  @Mock private FirmaRepository firmen;

  private Rechnungsauskunft auskunft;

  @BeforeEach
  void baueDieAuskunft() {
    auskunft = new Rechnungsauskunft(rechnungen, nachtraege, einstellungen, angebote, firmen);
  }

  /** Das Angebot der Rechnungen und die Firma dahinter — der Weg zum Namen (Issue #285). */
  private void gegebenesAngebotMitFirma() {
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(Set.of(Long.valueOf(Rechnungsdoppel.FIRMA))))
        .thenReturn(List.of(Rechnungsdoppel.firma()));
  }

  /** Der Satz der aktuellen Einstellungen — er gilt nur, wo eine Rechnung keinen eigenen traegt. */
  private void gegebenerAktuellerSatz(final String steuersatz) {
    gegebenerAktuellerSatz(steuersatz, false);
  }

  /** Derselbe Satz, dazu der Schalter der Betriebsart Kleinunternehmer (Plan #608, E1). */
  private void gegebenerAktuellerSatz(final String steuersatz, final boolean kleinunternehmer) {
    when(einstellungen.lies())
        .thenReturn(
            new Rechnungseinstellungen(
                new Nummernmuster("R{JJ}-{NNNN}"),
                new BigDecimal(steuersatz),
                10,
                kleinunternehmer));
  }

  @Test
  void gestellte_thenReadsFindAlleExactlyOnce() {
    // Given — zwei gestellte Rechnungen, beide im Monat.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.pauschale("1")),
                    ERSTER_SEPTEMBER)));

    // When
    auskunft.gestellte(HEUTE);

    // Then — ein Durchlauf durch dieselben Daten, nicht zwei (Plan #208, E5).
    verify(rechnungen, times(1)).findAlle();
  }

  @Test
  void gestellte_withTheFirstAndTheLastDayOfTheMonth_thenBothBelongToIt() {
    // Given — 1. und 30. September, dazu der 1. Oktober.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("10.00")),
                    ERSTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("20.00")),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                    3L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0003",
                    List.of(Rechnungsdoppel.beratung("40.00")),
                    ERSTER_OKTOBER)));

    // When
    final Map<YearMonth, Monatsabrechnung> jeMonat = auskunft.gestellte(HEUTE).jeMonat();

    // Then — im September 30 Stunden zu 100,00 €, zwei Rechnungen; der Oktober steht fuer sich.
    assertThat(jeMonat).containsOnlyKeys(SEPTEMBER, OKTOBER);
    assertThat(jeMonat.get(SEPTEMBER).netto()).isEqualByComparingTo("3000.00");
    assertThat(jeMonat.get(SEPTEMBER).anzahl()).isEqualTo(2);
    assertThat(jeMonat.get(OKTOBER).netto()).isEqualByComparingTo("4000.00");
    assertThat(jeMonat.get(OKTOBER).anzahl()).isEqualTo(1);
  }

  @Test
  void gestellte_withRechnungenInTwoMonate_thenTheMengenCountOverBoth() {
    // Given — eine Rechnung im September, eine im Oktober, beide auf dieselbe Position.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("30.00")),
                    ERSTER_OKTOBER)));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — jeder Monat traegt seine Rechnung, die Mengen zaehlen ueber beide.
    assertThat(gestellte.jeMonat().get(SEPTEMBER).netto()).isEqualByComparingTo("8000.00");
    assertThat(gestellte.jeMonat().get(SEPTEMBER).anzahl()).isEqualTo(1);
    assertThat(gestellte.jeMonat().get(OKTOBER).netto()).isEqualByComparingTo("3000.00");
    assertThat(gestellte.jeMonat().get(OKTOBER).anzahl()).isEqualTo(1);
    assertThat(gestellte.mengenJePosition())
        .containsOnly(
            Map.entry(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("110.00")));
  }

  @Test
  void gestellte_withSeveralRechnungenOnThePositions_thenTheMengenAreAddedUp() {
    // Given — zwei Rechnungen auf die Beratung, eine davon zusaetzlich auf die Pauschale.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("20.50"), Rechnungsdoppel.pauschale("0.50")),
                    LETZTER_SEPTEMBER)));

    // When
    final Map<Long, BigDecimal> mengen = auskunft.gestellte(HEUTE).mengenJePosition();

    // Then
    assertThat(mengen.get(Long.valueOf(Rechnungsdoppel.BERATUNG_ID)))
        .isEqualByComparingTo("100.50");
    assertThat(mengen.get(Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID))).isEqualByComparingTo("0.50");
  }

  @Test
  void gestellte_withAnEntwurfOnTheSamePositions_thenItChangesNeitherAnswer() {
    // Given — eine gestellte Rechnung und ein Entwurf ueber dieselbe Position im selben Monat.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("50.00")))));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — der Entwurf zaehlt nirgends mit (#206, Antwort 6).
    assertThat(gestellte.jeMonat()).containsOnlyKeys(SEPTEMBER);
    assertThat(gestellte.jeMonat().get(SEPTEMBER).netto()).isEqualByComparingTo("8000.00");
    assertThat(gestellte.jeMonat().get(SEPTEMBER).anzahl()).isEqualTo(1);
    assertThat(gestellte.mengenJePosition())
        .containsOnly(
            Map.entry(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("80.00")));
  }

  @Test
  void abgerechneteMengen_withAnEntwurf_thenItCountsWhereGestellteLeavesItOut() {
    // Given — eine gestellte Rechnung und ein Entwurf ueber dieselbe Position.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("50.00")))));

    // When
    final Map<Long, BigDecimal> abgerechnet = auskunft.abgerechneteMengen();
    final Map<Long, BigDecimal> gestellt = auskunft.gestellte(HEUTE).mengenJePosition();

    // Then — der Forecast zaehlt wie der Abrechnungsstand, nicht wie der Umsatz (#302, Kriterium
    // 3).
    assertThat(abgerechnet)
        .containsOnly(
            Map.entry(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("130.00")));
    assertThat(gestellt)
        .containsOnly(
            Map.entry(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("80.00")));
  }

  /**
   * Die stornierte Rechnung und ihre Stornorechnung zaehlen im Umsatz ihres Monats, belegen aber
   * keine Mengen (Plan #514, E3; #509, Kriterien 13 und 16): Nach dem Storno sind die 10 Tage
   * wieder offen. Monat, Anzahl und Offenes bleiben bei {@code istGestellt} und {@code istOffen}.
   */
  @Test
  void gestellte_withAStornierteRechnungAndItsStornorechnung_thenNeitherCountsInTheMengen() {
    // Given — eine Rechnung ueber 10 Tage, storniert; dazu eine gestellte ueber die Pauschale.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    final Rechnung ursprung =
        Rechnungsdoppel.gestellt(
            1L,
            Rechnungsdoppel.ANGEBOT,
            "R26-0001",
            List.of(Rechnungsdoppel.beratung("10.00")),
            LETZTER_SEPTEMBER);
    final Rechnung storniert = ursprung.storniert(null, Rechnungsdoppel.ANGELEGT);
    final Rechnung stornorechnung =
        Rechnung.stornorechnungZu(
            storniert,
            "R26-0003",
            ERSTER_OKTOBER,
            Rechnungsdoppel.EMPFAENGER_KOPIE,
            Rechnungsdoppel.ABSENDER_KOPIE,
            Rechnungsdoppel.ANGELEGT);
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                storniert,
                stornorechnung,
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.pauschale("1")),
                    ERSTER_OKTOBER)));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — die Beratung belegt keine Menge mehr, weder mit Plus noch mit Minus.
    assertThat(gestellte.mengenJePosition())
        .containsOnly(Map.entry(Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID), new BigDecimal("1")));
    // Und der Umsatz: die stornierte im September, die Stornorechnung mit Minus im Oktober, keine
    // von beiden offen.
    assertThat(gestellte.jeMonat().get(SEPTEMBER).netto()).isEqualByComparingTo("1000.00");
    assertThat(gestellte.jeMonat().get(SEPTEMBER).anzahl()).isEqualTo(1);
    assertThat(gestellte.jeMonat().get(SEPTEMBER).offenAnzahl()).isZero();
    assertThat(gestellte.jeMonat().get(OKTOBER).netto()).isEqualByComparingTo("200.00");
    assertThat(gestellte.jeMonat().get(OKTOBER).anzahl()).isEqualTo(2);
    assertThat(gestellte.jeMonat().get(OKTOBER).offenAnzahl()).isEqualTo(1);
    assertThat(gestellte.offene()).hasSize(1);
  }

  @Test
  void abgerechneteMengen_withAStornierteRechnungAndItsStornorechnung_thenNeitherCounts() {
    // Given — der Forecast fragt dieselbe Summierung wie der Abrechnungsstand.
    final Rechnung storniert =
        Rechnungsdoppel.gestellt(
                1L,
                Rechnungsdoppel.ANGEBOT,
                "R26-0001",
                List.of(Rechnungsdoppel.beratung("10.00")),
                LETZTER_SEPTEMBER)
            .storniert(null, Rechnungsdoppel.ANGELEGT);
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                storniert,
                Rechnung.stornorechnungZu(
                    storniert,
                    "R26-0002",
                    ERSTER_OKTOBER,
                    Rechnungsdoppel.EMPFAENGER_KOPIE,
                    Rechnungsdoppel.ABSENDER_KOPIE,
                    Rechnungsdoppel.ANGELEGT)));

    // When / Then
    assertThat(auskunft.abgerechneteMengen()).isEmpty();
  }

  @Test
  void abgerechneteMengen_withTheSamePositionOnTwoRechnungen_thenTheMengenAreSummed() {
    // Given — eine bezahlte und eine gestellte Rechnung auf dieselbe Position, dazu eine Pauschale.
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                        1L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0001",
                        List.of(Rechnungsdoppel.beratung("80.00")),
                        LETZTER_SEPTEMBER)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("20.50"), Rechnungsdoppel.pauschale("0.5")),
                    ERSTER_OKTOBER)));

    // When
    final Map<Long, BigDecimal> abgerechnet = auskunft.abgerechneteMengen();

    // Then — ohne Steuersatz, Angebot oder Firma: Die Tuer fragt nur nach Mengen.
    assertThat(abgerechnet)
        .containsOnly(
            Map.entry(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("100.50")),
            Map.entry(Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID), new BigDecimal("0.5")));
    verifyNoInteractions(nachtraege, einstellungen, angebote, firmen);
  }

  @Test
  void gestellte_thenTheMonatIsTheRechnungsdatumAndNotTheZeitpunktOfStellen() {
    // Given — gestellt am 20. September (Rechnungsdoppel.ANGELEGT), Rechnungsdatum 1. Oktober.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    ERSTER_OKTOBER)));

    // When
    final Map<YearMonth, Monatsabrechnung> jeMonat = auskunft.gestellte(HEUTE).jeMonat();

    // Then — sie steht im Oktober und nicht im September.
    assertThat(jeMonat).containsOnlyKeys(OKTOBER);
    assertThat(jeMonat.get(OKTOBER).anzahl()).isEqualTo(1);
  }

  @Test
  void gestellte_thenBruttoUsesTheFestgeschriebenenSatzOfEachRechnung() {
    // Given — die Rechnung traegt 7 %, die Einstellungen nennen inzwischen 19 %.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LETZTER_SEPTEMBER)));

    // When
    final Monatsabrechnung imMonat = auskunft.gestellte(HEUTE).jeMonat().get(SEPTEMBER);

    // Then — 8.000,00 € zu 7 % ergeben 8.560,00 € und nicht 9.520,00 € (#206, Kriterium 9).
    assertThat(imMonat.netto()).isEqualByComparingTo("8000.00");
    assertThat(imMonat.brutto()).isEqualByComparingTo("8560.00");
  }

  @Test
  void gestellte_thenBruttoIsTheSumOfTheRoundedBruttoOfEachRechnung() {
    // Given — zwei Rechnungen ueber je 0,50 € netto zu 7 %: je Rechnung 0,035 € Steuer.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("1.00", new BigDecimal("0.50"))),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("1.00", new BigDecimal("0.50"))),
                    LETZTER_SEPTEMBER)));

    // When
    final Monatsabrechnung imMonat = auskunft.gestellte(HEUTE).jeMonat().get(SEPTEMBER);

    // Then — je Rechnung 0,54 €, zusammen 1,08 €; aus 1,00 € netto gerechnet waeren es 1,07 €.
    assertThat(imMonat.netto()).isEqualByComparingTo("1.00");
    assertThat(imMonat.brutto()).isEqualByComparingTo("1.08");
  }

  @Test
  void gestellte_withoutAnyRechnung_thenZeroAndAnEmptyMap() {
    // Given — es gibt keine Rechnung.
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle()).thenReturn(List.of());

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then
    assertThat(gestellte.jeMonat()).isEmpty();
    assertThat(gestellte.mengenJePosition()).isEmpty();
  }

  @Test
  void gestellte_withOnlyAnEntwurf_thenItsMonatIsInNoKey() {
    // Given — ein einziger Entwurf mit Rechnungsdatum 30. September (#273, Kriterium 3).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(Rechnungsdoppel.entwurf(1L, List.of(Rechnungsdoppel.beratung("50.00")))));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — kein Monatsschluessel, auch nicht der September seines Rechnungsdatums.
    assertThat(gestellte.jeMonat()).isEmpty();
    assertThat(gestellte.mengenJePosition()).isEmpty();
  }

  @Test
  void gestellte_thenTheMapsAreCopiesAndTheCallerCannotChangeThem() {
    // Given — die Abbildungen und die Liste aus dem kompakten Konstruktor.
    final Map<YearMonth, Monatsabrechnung> monate = new HashMap<>();
    monate.put(
        SEPTEMBER,
        new Monatsabrechnung(
            new BigDecimal("0.00"), new BigDecimal("0.00"), 0, new BigDecimal("0.00"), 0));
    final Map<Long, BigDecimal> eigene = new HashMap<>();
    eigene.put(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("80.00"));
    final List<OffeneRechnung> offene = new ArrayList<>();
    offene.add(offeneZeile(1L, "R26-0001", ERSTER_OKTOBER));
    final Gestellte gestellte = new Gestellte(monate, eigene, offene);

    // When — der Aufrufer veraendert seine Abbildungen und seine Liste weiter.
    monate.put(OKTOBER, new Monatsabrechnung(BigDecimal.ONE, BigDecimal.ONE, 1, BigDecimal.ONE, 1));
    eigene.put(Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID), BigDecimal.ONE);
    offene.add(offeneZeile(2L, "R26-0002", ERSTER_OKTOBER));

    // Then
    assertThat(gestellte.jeMonat()).containsOnlyKeys(SEPTEMBER);
    assertThat(gestellte.mengenJePosition()).hasSize(1);
    assertThat(gestellte.offene()).hasSize(1);
    assertThatThrownBy(() -> gestellte.jeMonat().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> gestellte.mengenJePosition().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> gestellte.offene().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  /** Eine Zeile, wie der kompakte Konstruktor sie bekommt — ohne eine Rechnung dahinter. */
  private static OffeneRechnung offeneZeile(
      final long id, final String nummer, final LocalDate datum) {
    return new OffeneRechnung(
        false,
        id,
        nummer,
        Rechnungsdoppel.FIRMENNAME,
        datum,
        new BigDecimal("360.00"),
        null,
        false);
  }

  @Test
  void gestellte_withAGestellteRechnung_thenItsNettoAndOneStandAsOffen() {
    // Given — eine gestellte, nicht bezahlte Rechnung ueber 360,00 € netto (Issue #284).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("100.00", new BigDecimal("3.60"))),
                    ERSTER_OKTOBER)));

    // When
    final Monatsabrechnung imMonat = auskunft.gestellte(HEUTE).jeMonat().get(OKTOBER);

    // Then — dasselbe Netto steht in beiden Feldern: Was gestellt und nicht bezahlt ist, ist offen.
    assertThat(imMonat.netto()).isEqualByComparingTo("360.00");
    assertThat(imMonat.offenNetto()).isEqualByComparingTo("360.00");
    assertThat(imMonat.offenAnzahl()).isEqualTo(1);
  }

  @Test
  void gestellte_withABezahlteRechnung_thenItCountsButIsNoLongerOffen() {
    // Given — dieselbe Rechnung, inzwischen bezahlt (Issue #284).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                        1L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0001",
                        List.of(Rechnungsdoppel.beratung("100.00", new BigDecimal("3.60"))),
                        ERSTER_OKTOBER)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT)));

    // When
    final Monatsabrechnung imMonat = auskunft.gestellte(HEUTE).jeMonat().get(OKTOBER);

    // Then — „Abgerechnet" bleibt unveraendert, das Offene ist weg.
    assertThat(imMonat.netto()).isEqualByComparingTo("360.00");
    assertThat(imMonat.anzahl()).isEqualTo(1);
    assertThat(imMonat.offenNetto()).isEqualByComparingTo("0.00");
    assertThat(imMonat.offenAnzahl()).isZero();
  }

  @Test
  void gestellte_withAnAbgeschriebeneRechnung_thenItCountsButIsNoLongerOffen() {
    // Given — dieselbe Rechnung, abgeschrieben: Sie kommt nicht mehr herein (Issue #284).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                        1L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0001",
                        List.of(Rechnungsdoppel.beratung("100.00", new BigDecimal("3.60"))),
                        ERSTER_OKTOBER)
                    .mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, Rechnungsdoppel.ANGELEGT)));

    // When
    final Monatsabrechnung imMonat = auskunft.gestellte(HEUTE).jeMonat().get(OKTOBER);

    // Then — sie zaehlt im Umsatz des Monats und steht nicht als offener Posten da.
    assertThat(imMonat.netto()).isEqualByComparingTo("360.00");
    assertThat(imMonat.anzahl()).isEqualTo(1);
    assertThat(imMonat.offenNetto()).isEqualByComparingTo("0.00");
    assertThat(imMonat.offenAnzahl()).isZero();
  }

  @Test
  void gestellte_withAnEntwurf_thenItIsNeitherAbgerechnetNorOffen() {
    // Given — ein Entwurf allein: Er ist nicht draussen und darum auch nichts Offenes (Issue #284).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(Rechnungsdoppel.entwurf(1L, List.of(Rechnungsdoppel.beratung("50.00")))));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — kein Monatsschluessel, also auch kein offener Posten.
    assertThat(gestellte.jeMonat()).isEmpty();
  }

  @Test
  void gestellte_withANachgetrageneRechnung_thenItIsOffenLikeAWrittenOne() {
    // Given — zwei Nachtraege im Oktober, einer gestellt und einer bezahlt (Issue #284).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(1L, "AR-1", ERSTER_OKTOBER, "360.00", "428.40", null),
                Rechnungsdoppel.nachgetragen(2L, "AR-2", ERSTER_OKTOBER, "500.00", "595.00", null)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT)));

    // When
    final Monatsabrechnung imMonat = auskunft.gestellte(HEUTE).jeMonat().get(OKTOBER);

    // Then — beide zaehlen in „Abgerechnet", offen ist allein der gestellte Nachtrag.
    assertThat(imMonat.netto()).isEqualByComparingTo("860.00");
    assertThat(imMonat.anzahl()).isEqualTo(2);
    assertThat(imMonat.offenNetto()).isEqualByComparingTo("360.00");
    assertThat(imMonat.offenAnzahl()).isEqualTo(1);
  }

  @Test
  void gestellte_withAnAbgeschriebeneNachgetrageneRechnung_thenItIsNotOffen() {
    // Given — ein abgeschriebener Nachtrag; der Ausgang zaehlt an beiden Aggregaten gleich.
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(1L, "AR-1", ERSTER_OKTOBER, "360.00", "428.40", null)
                    .mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, Rechnungsdoppel.ANGELEGT)));

    // When
    final Monatsabrechnung imMonat = auskunft.gestellte(HEUTE).jeMonat().get(OKTOBER);

    // Then
    assertThat(imMonat.netto()).isEqualByComparingTo("360.00");
    assertThat(imMonat.offenNetto()).isEqualByComparingTo("0.00");
    assertThat(imMonat.offenAnzahl()).isZero();
  }

  @Test
  void gestellte_withABezahlteAndAnAbgeschriebeneRechnung_thenBothStillCount() {
    // Given — eine bezahlte und eine abgeschriebene Rechnung, beide im Monat (Issue #253).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                        1L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0001",
                        List.of(Rechnungsdoppel.beratung("80.00")),
                        LETZTER_SEPTEMBER)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.gestellt(
                        2L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0002",
                        List.of(Rechnungsdoppel.pauschale("1")),
                        ERSTER_SEPTEMBER)
                    .mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, Rechnungsdoppel.ANGELEGT)));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — beide zaehlen in der Abrechnung des Monats und behalten ihre Positionsmengen: 8.000,00
    // aus 80 Stunden zu 100,00 und 1.200,00 aus der Pauschale.
    assertThat(gestellte.jeMonat().get(SEPTEMBER).netto()).isEqualByComparingTo("9200.00");
    assertThat(gestellte.jeMonat().get(SEPTEMBER).anzahl()).isEqualTo(2);
    assertThat(gestellte.mengenJePosition())
        .containsOnly(
            Map.entry(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("80.00")),
            Map.entry(Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID), new BigDecimal("1")));
  }

  @Test
  void gestellte_withNachgetragene_thenEachAddsItsBetraegeAndOneToItsMonatButNoMengen() {
    // Given — eine geschriebene Rechnung und zwei nachgetragene, eine davon im Oktober.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LETZTER_SEPTEMBER)));
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                        1L, "AR-1", ERSTER_SEPTEMBER, "1000.00", "1190.01", null)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.nachgetragen(
                    2L, "AR-2", ERSTER_OKTOBER, "500.00", "595.00", null)));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — im September 8.000,00 + 1.000,00 netto, 8.560,00 + 1.190,01 brutto wie erfasst, zwei
    // Rechnungen; der Nachtrag vom Oktober steht im Oktober. Offen ist im September allein die
    // geschriebene Rechnung — der Nachtrag ist bezahlt. Die Mengen bleiben die der geschriebenen.
    assertThat(gestellte.jeMonat())
        .containsOnly(
            Map.entry(
                SEPTEMBER,
                new Monatsabrechnung(
                    new BigDecimal("9000.00"),
                    new BigDecimal("9750.01"),
                    2,
                    new BigDecimal("8000.00"),
                    1)),
            Map.entry(
                OKTOBER,
                new Monatsabrechnung(
                    new BigDecimal("500.00"),
                    new BigDecimal("595.00"),
                    1,
                    new BigDecimal("500.00"),
                    1)));
    assertThat(gestellte.mengenJePosition())
        .containsOnly(
            Map.entry(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("80.00")));
    verify(nachtraege, times(1)).findAlle();
  }

  @Test
  void gestellte_withOnlyANachgetragene_thenItsMonatIsTheOnlyKey() {
    // Given — nur eine nachgetragene Rechnung, und die im Oktober.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                    2L, "AR-2", ERSTER_OKTOBER, "500.00", "595.00", null)));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then
    assertThat(gestellte.jeMonat())
        .containsOnly(
            Map.entry(
                OKTOBER,
                new Monatsabrechnung(
                    new BigDecimal("500.00"),
                    new BigDecimal("595.00"),
                    1,
                    new BigDecimal("500.00"),
                    1)));
    assertThat(gestellte.mengenJePosition()).isEmpty();
  }

  @Test
  void gestellte_withAnOffeneRechnung_thenItStandsAsALineWithItsEckdaten() {
    // Given — eine gestellte, nicht bezahlte Rechnung ueber 360,00 € netto (Issue #285).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    7L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0007",
                    List.of(Rechnungsdoppel.beratung("100.00", new BigDecimal("3.60"))),
                    ERSTER_OKTOBER)));

    // When
    final List<OffeneRechnung> offene = auskunft.gestellte(HEUTE).offene();

    // Then — Art, Kennung, Nummer, Firmenname, Rechnungsdatum und Netto; der Name kommt ueber das
    // Angebot, denn an der geschriebenen Rechnung haengt keine Firma.
    assertThat(offene)
        .containsExactly(
            new OffeneRechnung(
                false,
                7L,
                "R26-0007",
                Rechnungsdoppel.FIRMENNAME,
                ERSTER_OKTOBER,
                new BigDecimal("360.00"),
                LocalDate.of(2026, 10, 11),
                false));
  }

  @Test
  void gestellte_withABezahlteOrAbgeschriebeneOrEntwurf_thenNoneOfThemIsOffen() {
    // Given — bezahlt, abgeschrieben und Entwurf: keine davon wartet auf Geld (Issue #285).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                        1L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0001",
                        List.of(Rechnungsdoppel.beratung("80.00")),
                        ERSTER_OKTOBER)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.gestellt(
                        2L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0002",
                        List.of(Rechnungsdoppel.beratung("80.00")),
                        ERSTER_OKTOBER)
                    .mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.entwurf(3L, List.of(Rechnungsdoppel.beratung("50.00")))));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — die Liste bleibt leer, und nach Angeboten und Firmen wird gar nicht gefragt.
    assertThat(gestellte.offene()).isEmpty();
    verifyNoInteractions(angebote, firmen);
  }

  @Test
  void gestellte_withAnOffeneNachgetrageneRechnung_thenItStandsThereAsNachgetragen() {
    // Given — ein gestellter und ein bezahlter Nachtrag (Issue #285).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(3L, "AR-1", ERSTER_OKTOBER, "360.00", "428.40", null),
                Rechnungsdoppel.nachgetragen(4L, "AR-2", ERSTER_OKTOBER, "500.00", "595.00", null)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT)));

    // When
    final List<OffeneRechnung> offene = auskunft.gestellte(HEUTE).offene();

    // Then — nur der gestellte, als nachgetragen gekennzeichnet und mit dem Namen seiner Firma;
    // die haengt bei ihm an der Rechnung selbst und nicht an einem Angebot.
    assertThat(offene)
        .containsExactly(
            new OffeneRechnung(
                true,
                3L,
                "AR-1",
                Rechnungsdoppel.FIRMENNAME,
                ERSTER_OKTOBER,
                new BigDecimal("360.00"),
                null,
                false));
  }

  @Test
  void gestellte_withOffeneOfBothArten_thenTheOldestStandsFirstAndTheNummerBreaksTheTie() {
    // Given — vier offene Rechnungen: zwei am 1. September, eine am 30. September, eine im Oktober.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0009",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_OKTOBER)));
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                    1L, "AR-5", LETZTER_SEPTEMBER, "100.00", "119.00", null),
                Rechnungsdoppel.nachgetragen(
                    2L, "AR-1", ERSTER_SEPTEMBER, "100.00", "119.00", null)));

    // When
    final List<OffeneRechnung> offene = auskunft.gestellte(HEUTE).offene();

    // Then — aeltestes Datum zuerst; am 1. September entscheidet die Nummer, nicht die Art und
    // nicht die Kennung (AR-1 vor R26-0009). Danach der 30. September, dann der Oktober.
    assertThat(offene)
        .extracting(OffeneRechnung::nummer)
        .containsExactly("AR-1", "R26-0009", "AR-5", "R26-0002");
  }

  @Test
  void gestellte_withUeberfaelligeOffene_thenTheyStandOnTopWithTheOldestFaelligkeitFirst() {
    // Given — heute ist der 21. Oktober; das Zahlungsziel ist 10 Tage (Plan #587, E12; #507,
    // Kriterien 9 und 10). Vier offene Rechnungen:
    //   R26-0001 vom 1. Oktober, faellig am 11. — seit zehn Tagen ueberfaellig,
    //   R26-0002 vom 9. Oktober, faellig am 19. — seit zwei Tagen ueberfaellig,
    //   R26-0003 vom 11. Oktober, faellig heute — noch nicht ueberfaellig,
    //   AR-1, nachgetragen vom 1. September — offen, aber ohne Faelligkeit und nie ueberfaellig.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    3L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0003",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    LocalDate.of(2026, 10, 11)),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    LocalDate.of(2026, 10, 9)),
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_OKTOBER)));
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                    9L, "AR-1", ERSTER_SEPTEMBER, "100.00", "119.00", null)));

    // When
    final List<OffeneRechnung> offene = auskunft.gestellte(EINUNDZWANZIGSTER_OKTOBER).offene();

    // Then — die beiden ueberfaelligen oben, die aelteste Faelligkeit zuerst; darunter die
    // uebrigen in der bisherigen Reihenfolge (Rechnungsdatum, dann Nummer). Der Nachtrag ist der
    // aelteste und steht trotzdem nicht oben: Er ist nie ueberfaellig.
    assertThat(offene)
        .extracting(OffeneRechnung::nummer, OffeneRechnung::faelligAm, OffeneRechnung::ueberfaellig)
        .containsExactly(
            tuple("R26-0001", LocalDate.of(2026, 10, 11), true),
            tuple("R26-0002", LocalDate.of(2026, 10, 19), true),
            tuple("AR-1", null, false),
            tuple("R26-0003", EINUNDZWANZIGSTER_OKTOBER, false));
  }

  @Test
  void gestellte_withAnOldNachgetrageneRechnung_thenItIsOffenButNeverUeberfaellig() {
    // Given — ein Nachtrag vom Dezember des Vorjahres, heute der 21. Oktober (#507, Kriterium 10).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                    1L, "AR-1", LETZTER_DEZEMBER_VORJAHR, "360.00", "428.40", null)));

    // When
    final List<OffeneRechnung> offene = auskunft.gestellte(EINUNDZWANZIGSTER_OKTOBER).offene();

    // Then — offen, ohne Faelligkeit und nicht ueberfaellig, gleich wie alt.
    assertThat(offene)
        .containsExactly(
            new OffeneRechnung(
                true,
                1L,
                "AR-1",
                Rechnungsdoppel.FIRMENNAME,
                LETZTER_DEZEMBER_VORJAHR,
                new BigDecimal("360.00"),
                null,
                false));
  }

  @Test
  void gestellte_withTwoUeberfaelligeOnTheSameFaelligkeit_thenTheOlderRechnungsdatumComesFirst() {
    // Given — beide am 11. Oktober faellig: R26-0005 vom 1. Oktober mit 10 Tagen, R26-0004 vom
    // 4. Oktober mit 7 Tagen (#507, Kriterium 9). Die Nummer allein ergaebe die umgekehrte Folge.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    4L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0004",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    LocalDate.of(2026, 10, 4),
                    7),
                Rechnungsdoppel.gestellt(
                    5L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0005",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_OKTOBER,
                    10)));

    // When
    final List<OffeneRechnung> offene = auskunft.gestellte(EINUNDZWANZIGSTER_OKTOBER).offene();

    // Then — dieselbe Faelligkeit, das aeltere Rechnungsdatum zuerst.
    assertThat(offene)
        .extracting(OffeneRechnung::nummer, OffeneRechnung::faelligAm, OffeneRechnung::ueberfaellig)
        .containsExactly(
            tuple("R26-0005", LocalDate.of(2026, 10, 11), true),
            tuple("R26-0004", LocalDate.of(2026, 10, 11), true));
  }

  @Test
  void gestellte_onTheFaelligkeitstag_thenTheRechnungIsNotYetUeberfaellig() {
    // Given — R26-0001 vom 1. Oktober ist am 11. faellig (#507, Kriterium 2).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_OKTOBER)));

    // When
    final OffeneRechnung amTag = auskunft.gestellte(LocalDate.of(2026, 10, 11)).offene().get(0);
    final OffeneRechnung amTagDanach =
        auskunft.gestellte(LocalDate.of(2026, 10, 12)).offene().get(0);

    // Then — am Faelligkeitstag nicht, am Tag danach schon.
    assertThat(amTag.ueberfaellig()).isFalse();
    assertThat(amTagDanach.ueberfaellig()).isTrue();
  }

  @Test
  void gestellte_withoutAnyOffene_thenNeitherAngeboteNorFirmenAreAsked() {
    // Given — gar keine Rechnung: zwei Abfragen fuer eine leere Liste zahlte jeder Aufruf der
    // Startseite mit (Issue #285).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle()).thenReturn(List.of());

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then
    assertThat(gestellte.offene()).isEmpty();
    verifyNoInteractions(angebote, firmen);
  }

  @Test
  void gestellte_whenTheAngebotOfAnOffeneRechnungIsMissing_thenAngebotNichtGefunden() {
    // Given — die offene Rechnung verweist auf ein Angebot, das es nicht gibt. Angebote werden
    // nicht geloescht; das waere ein Widerspruch im Bestand und keine Zeile ohne Firma.
    gegebenerAktuellerSatz("19.00");
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of());
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    ERSTER_OKTOBER)));

    // When / Then
    assertThatThrownBy(() -> auskunft.gestellte(HEUTE)).isInstanceOf(AngebotNichtGefunden.class);
  }

  @Test
  void gestellte_whenTheFirmaOfAnOffeneRechnungIsMissing_thenFirmaNichtGefunden() {
    // Given — das Angebot steht da, seine Firma nicht. Firmen werden ebenso nicht geloescht.
    gegebenerAktuellerSatz("19.00");
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(Set.of(Long.valueOf(Rechnungsdoppel.FIRMA)))).thenReturn(List.of());
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    ERSTER_OKTOBER)));

    // When / Then
    assertThatThrownBy(() -> auskunft.gestellte(HEUTE)).isInstanceOf(FirmaNichtGefunden.class);
  }

  @Test
  void gestellte_whenTheFirmaOfAnOffeneNachgetrageneRechnungIsMissing_thenFirmaNichtGefunden() {
    // Given — ein offener Nachtrag ohne seine Firma; bei ihm haengt sie an der Rechnung selbst.
    gegebenerAktuellerSatz("19.00");
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of());
    when(firmen.findAllById(Set.of(Long.valueOf(Rechnungsdoppel.FIRMA)))).thenReturn(List.of());
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.nachgetragen(
                    1L, "AR-1", ERSTER_OKTOBER, "360.00", "428.40", null)));

    // When / Then
    assertThatThrownBy(() -> auskunft.gestellte(HEUTE)).isInstanceOf(FirmaNichtGefunden.class);
  }

  @Test
  void gestellte_withTwoOffeneRechnungenOfTheSameFirma_thenItIsAskedForOnlyOnce() {
    // Given — zwei offene Rechnungen derselben Firma: Je Zeile nachzufragen waere die
    // Abfrage-Lawine, die diese Tuer gerade vermeidet (Issue #285).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_OKTOBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_OKTOBER)));

    // When
    final List<OffeneRechnung> offene = auskunft.gestellte(HEUTE).offene();

    // Then — beide Zeilen tragen den Namen, gefragt wurde einmal.
    assertThat(offene)
        .extracting(OffeneRechnung::firmaName)
        .containsOnly(Rechnungsdoppel.FIRMENNAME);
    verify(angebote, times(1)).findAlle(Optional.empty());
    verify(firmen, times(1)).findAllById(Set.of(Long.valueOf(Rechnungsdoppel.FIRMA)));
  }

  /** Ein gestellter Nachtrag an die Birke, mit Netto und Brutto wie erfasst. */
  private static NachgetrageneRechnung nachtragAnBirke(
      final long id, final LocalDate datum, final String netto, final String brutto) {
    return new NachgetrageneRechnung(
        Long.valueOf(id),
        BIRKE,
        "AR-" + id,
        datum,
        new BigDecimal(netto),
        new BigDecimal(brutto),
        Rechnungszustand.GESTELLT,
        null,
        Rechnungsdoppel.ANGELEGT,
        Rechnungsdoppel.ANGELEGT,
        0L,
        null);
  }

  /** Das Angebot der Rechnungen, dazu die Adler AG und die Birke — beide Wege zum Namen. */
  private void gegebenesAngebotUndZweiFirmen() {
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(Set.of(Long.valueOf(Rechnungsdoppel.FIRMA), Long.valueOf(BIRKE))))
        .thenReturn(List.of(Rechnungsdoppel.firma(), Rechnungsdoppel.firma(BIRKE, BIRKE_NAME)));
  }

  @Test
  void gestellteRechnungen_thenOneLinePerGestellteAndNoneForTheEntwurf() {
    // Given — gestellt, bezahlt, abgeschrieben und ein Entwurf, alle zu 7 % festgeschrieben bis auf
    // den Entwurf; die Einstellungen nennen inzwischen 19 %.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                        2L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0002",
                        List.of(Rechnungsdoppel.pauschale("1")),
                        ERSTER_SEPTEMBER)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.gestellt(
                        3L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0003",
                        List.of(Rechnungsdoppel.beratung("10.00")),
                        ERSTER_OKTOBER)
                    .mitZustand(Rechnungszustand.ABGESCHRIEBEN, null, Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.entwurf(4L, List.of(Rechnungsdoppel.beratung("50.00")))));

    // When
    final List<GestellteRechnung> zeilen = auskunft.gestellteRechnungen();

    // Then — je gestellte Rechnung eine Zeile mit ihrem festgeschriebenen Satz; der Entwurf fehlt.
    final BigDecimal sieben = new BigDecimal("7.00");
    assertThat(zeilen)
        .containsExactlyInAnyOrder(
            new GestellteRechnung(
                LETZTER_SEPTEMBER,
                new BigDecimal("8000.00"),
                new BigDecimal("8560.00"),
                sieben,
                Rechnungszustand.GESTELLT,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME),
            new GestellteRechnung(
                ERSTER_SEPTEMBER,
                new BigDecimal("1200.00"),
                new BigDecimal("1284.00"),
                sieben,
                Rechnungszustand.BEZAHLT,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME),
            new GestellteRechnung(
                ERSTER_OKTOBER,
                new BigDecimal("1000.00"),
                new BigDecimal("1070.00"),
                sieben,
                Rechnungszustand.ABGESCHRIEBEN,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME));
  }

  @Test
  void gestellteRechnungen_withANachtrag_thenNoSatzAndTheBetraegeAsErfasst() {
    // Given — ein Nachtrag an die Birke, 1.000,00 € netto und 1.190,01 € brutto: Aus keinem Satz
    // entstuende dieses Brutto, und es wird auch keiner daraus abgeleitet (E5).
    gegebenerAktuellerSatz("19.00");
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(Set.of(Long.valueOf(BIRKE))))
        .thenReturn(List.of(Rechnungsdoppel.firma(BIRKE, BIRKE_NAME)));
    when(rechnungen.findAlle()).thenReturn(List.of());
    when(nachtraege.findAlle())
        .thenReturn(List.of(nachtragAnBirke(9L, ERSTER_OKTOBER, "1000.00", "1190.01")));

    // When
    final List<GestellteRechnung> zeilen = auskunft.gestellteRechnungen();

    // Then — die Firma haengt am Nachtrag selbst und nicht an einem Angebot.
    assertThat(zeilen)
        .containsExactly(
            new GestellteRechnung(
                ERSTER_OKTOBER,
                new BigDecimal("1000.00"),
                new BigDecimal("1190.01"),
                null,
                Rechnungszustand.GESTELLT,
                BIRKE,
                BIRKE_NAME));
    assertThat(zeilen.getFirst().steuersatz()).isNull();
  }

  @Test
  void gestellteRechnungen_withSeveralRechnungen_thenAngeboteAndFirmenAreAskedOnce() {
    // Given — zwei geschriebene Rechnungen der Adler AG und zwei Nachtraege an die Birke.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotUndZweiFirmen();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_OKTOBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("1.00")),
                    ERSTER_OKTOBER)));
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                nachtragAnBirke(1L, ERSTER_OKTOBER, "100.00", "119.00"),
                nachtragAnBirke(2L, ERSTER_OKTOBER, "100.00", "119.00")));

    // When
    final List<GestellteRechnung> zeilen = auskunft.gestellteRechnungen();

    // Then — vier Zeilen mit dem Namen ihrer Firma, gefragt wurde je einmal und nicht je Zeile.
    assertThat(zeilen)
        .extracting(GestellteRechnung::firmaName)
        .containsExactlyInAnyOrder(
            Rechnungsdoppel.FIRMENNAME, Rechnungsdoppel.FIRMENNAME, BIRKE_NAME, BIRKE_NAME);
    verify(angebote, times(1)).findAlle(Optional.empty());
    verify(firmen, times(1))
        .findAllById(Set.of(Long.valueOf(Rechnungsdoppel.FIRMA), Long.valueOf(BIRKE)));
  }

  @Test
  void gestellteRechnungen_withoutAnyGestellte_thenEmptyAndNeitherAngeboteNorFirmenAreAsked() {
    // Given — nur ein Entwurf.
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(Rechnungsdoppel.entwurf(1L, List.of(Rechnungsdoppel.beratung("50.00")))));

    // When / Then
    assertThat(auskunft.gestellteRechnungen()).isEmpty();
    verifyNoInteractions(angebote, firmen);
  }

  @Test
  void gestellteRechnungen_whenTheAngebotIsMissing_thenAngebotNichtGefunden() {
    // Given — die Rechnung verweist auf ein Angebot, das es nicht gibt: ein Widerspruch im Bestand.
    gegebenerAktuellerSatz("19.00");
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of());
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                        1L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0001",
                        List.of(Rechnungsdoppel.beratung("80.00")),
                        ERSTER_OKTOBER)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT)));

    // When / Then
    assertThatThrownBy(() -> auskunft.gestellteRechnungen())
        .isInstanceOf(AngebotNichtGefunden.class);
  }

  @Test
  void gestellteRechnungen_whenTheFirmaIsMissing_thenFirmaNichtGefunden() {
    // Given — das Angebot steht da, seine Firma nicht.
    gegebenerAktuellerSatz("19.00");
    when(angebote.findAlle(Optional.empty())).thenReturn(List.of(Rechnungsdoppel.angebot()));
    when(firmen.findAllById(Set.of(Long.valueOf(Rechnungsdoppel.FIRMA)))).thenReturn(List.of());
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("80.00")),
                    ERSTER_OKTOBER)));

    // When / Then
    assertThatThrownBy(() -> auskunft.gestellteRechnungen()).isInstanceOf(FirmaNichtGefunden.class);
  }

  @Test
  void gestellteRechnungen_overAYear_thenNettoAndBruttoMatchTheMonateOfGestellteToTheCent() {
    // Given — Rechnungen ueber 0,50 € netto zu 7 % (je Rechnung 0,035 € Steuer), dazu bezahlte,
    // ein Nachtrag mit krummem Brutto und eine Rechnung des Vorjahres, die nicht mitzaehlen darf.
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotUndZweiFirmen();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("1.00", new BigDecimal("0.50"))),
                    ERSTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("1.00", new BigDecimal("0.50"))),
                    LETZTER_SEPTEMBER),
                Rechnungsdoppel.gestellt(
                        3L,
                        Rechnungsdoppel.ANGEBOT,
                        "R26-0003",
                        List.of(Rechnungsdoppel.beratung("3.33")),
                        ERSTER_OKTOBER)
                    .mitZustand(
                        Rechnungszustand.BEZAHLT,
                        LocalDate.of(2026, 10, 12),
                        Rechnungsdoppel.ANGELEGT),
                Rechnungsdoppel.gestellt(
                    4L,
                    Rechnungsdoppel.ANGEBOT,
                    "R25-0009",
                    List.of(Rechnungsdoppel.beratung("7.00")),
                    LETZTER_DEZEMBER_VORJAHR),
                Rechnungsdoppel.entwurf(5L, List.of(Rechnungsdoppel.beratung("50.00")))));
    when(nachtraege.findAlle())
        .thenReturn(
            List.of(
                nachtragAnBirke(1L, ERSTER_OKTOBER, "1000.00", "1190.01"),
                nachtragAnBirke(2L, LETZTER_DEZEMBER_VORJAHR, "10.00", "11.90")));
    final Year jahr = Year.of(2026);

    // When
    final List<GestellteRechnung> imJahr =
        auskunft.gestellteRechnungen().stream()
            .filter(zeile -> Year.from(zeile.rechnungDatum()).equals(jahr))
            .toList();
    final Map<YearMonth, Monatsabrechnung> jeMonat = auskunft.gestellte(HEUTE).jeMonat();
    final Monatsabrechnung ueberDieMonate =
        Monatsabrechnung.summe(
            Stream.iterate(jahr.atMonth(1), monat -> monat.plusMonths(1))
                .limit(12)
                .filter(jeMonat::containsKey)
                .map(jeMonat::get));

    // Then — auf den Cent dieselbe Zahl, denn beide addieren die je Rechnung gerundeten Betraege.
    assertThat(imJahr).hasSize(ueberDieMonate.anzahl());
    assertThat(Geldrechnung.summe(imJahr.stream().map(GestellteRechnung::netto)))
        .isEqualTo(ueberDieMonate.netto())
        .isEqualTo(new BigDecimal("1334.00"));
    assertThat(Geldrechnung.summe(imJahr.stream().map(GestellteRechnung::brutto)))
        .isEqualTo(ueberDieMonate.brutto())
        .isEqualTo(new BigDecimal("1547.40"));
  }

  /* Ursprung ueber 10 Tage Beratung zu 7 % am gegebenen Tag, storniert, samt Stornorechnung. */
  private static List<Rechnung> stornoPaar(
      final LocalDate ursprungDatum, final LocalDate stornoDatum) {
    final Rechnung storniert =
        Rechnungsdoppel.gestellt(
                1L,
                Rechnungsdoppel.ANGEBOT,
                "R26-0001",
                List.of(Rechnungsdoppel.beratung("10.00")),
                ursprungDatum)
            .storniert("Falscher Kunde", Rechnungsdoppel.ANGELEGT);
    return List.of(
        storniert,
        Rechnung.stornorechnungZu(
            storniert,
            "R26-0002",
            stornoDatum,
            Rechnungsdoppel.EMPFAENGER_KOPIE,
            Rechnungsdoppel.ABSENDER_KOPIE,
            Rechnungsdoppel.ANGELEGT));
  }

  @Test
  void gestellte_withUrsprungAndStornorechnungInTheSameMonat_thenTheyCancelOutAndCountTwice() {
    // Given — Ursprung und Stornorechnung beide im Oktober (Plan #514, E2; #509, Kriterium 16).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle()).thenReturn(stornoPaar(ERSTER_OKTOBER, ERSTER_OKTOBER.plusDays(5)));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — die Betraege heben sich auf, gezaehlt werden zwei Rechnungen, offen ist keine; ohne
    //         offene Rechnung wird nach Angeboten und Firmen gar nicht gefragt.
    assertThat(gestellte.jeMonat())
        .containsOnly(
            Map.entry(
                OKTOBER,
                new Monatsabrechnung(
                    new BigDecimal("0.00"), new BigDecimal("0.00"), 2, new BigDecimal("0.00"), 0)));
    assertThat(gestellte.offene()).isEmpty();
    assertThat(gestellte.mengenJePosition()).isEmpty();
    verifyNoInteractions(angebote, firmen);
  }

  @Test
  void gestellte_withAStornorechnungAloneInItsMonat_thenThatMonatCarriesTheMinus() {
    // Given — Ursprung im September, Stornorechnung im Oktober, sonst nichts (#509, Kriterien 16
    //         und 17).
    gegebenerAktuellerSatz("19.00");
    when(rechnungen.findAlle()).thenReturn(stornoPaar(LETZTER_SEPTEMBER, ERSTER_OKTOBER));

    // When
    final Gestellte gestellte = auskunft.gestellte(HEUTE);

    // Then — der September behaelt sein Plus, der Oktober traegt das Minus; in „Offen" keine.
    assertThat(gestellte.jeMonat().get(SEPTEMBER))
        .isEqualTo(
            new Monatsabrechnung(
                new BigDecimal("1000.00"),
                new BigDecimal("1070.00"),
                1,
                new BigDecimal("0.00"),
                0));
    assertThat(gestellte.jeMonat().get(OKTOBER))
        .isEqualTo(
            new Monatsabrechnung(
                new BigDecimal("-1000.00"),
                new BigDecimal("-1070.00"),
                1,
                new BigDecimal("0.00"),
                0));
    assertThat(gestellte.offene()).isEmpty();
  }

  @Test
  void gestellteRechnungen_withAStorno_thenBothStandAsLinesAndTheStornorechnungWithMinus() {
    // Given — Ursprung im September, Stornorechnung im Oktober (#509, Kriterium 18).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle()).thenReturn(stornoPaar(LETZTER_SEPTEMBER, ERSTER_OKTOBER));

    // When
    final List<GestellteRechnung> zeilen = auskunft.gestellteRechnungen();

    // Then — beide als Zeile, jede mit ihrem Zustand und dem festgeschriebenen Satz des Ursprungs.
    final BigDecimal sieben = new BigDecimal("7.00");
    assertThat(zeilen)
        .containsExactlyInAnyOrder(
            new GestellteRechnung(
                LETZTER_SEPTEMBER,
                new BigDecimal("1000.00"),
                new BigDecimal("1070.00"),
                sieben,
                Rechnungszustand.STORNIERT,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME),
            new GestellteRechnung(
                ERSTER_OKTOBER,
                new BigDecimal("-1000.00"),
                new BigDecimal("-1070.00"),
                sieben,
                Rechnungszustand.STORNORECHNUNG,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME));
  }

  /* Eine gestellte Rechnung mit Grund (Plan #544, E2): Das Stellen schreibt den Satz 0,00 fest. */
  private static Rechnung mitGrund(
      final long id, final String nummer, final Steuerbefreiung grund) {
    final Rechnung entwurf =
        Rechnungsdoppel.entwurf(id, List.of(Rechnungsdoppel.beratung("10.00")));
    return entwurf
        .geaendert(
            ERSTER_OKTOBER,
            entwurf.leistungszeitraum(),
            entwurf.positionen(),
            grund,
            Rechnungsdoppel.ANGELEGT)
        .gestellt(
            nummer,
            new BigDecimal("19.00"),
            10,
            Rechnungsdoppel.EMPFAENGER_KOPIE,
            Rechnungsdoppel.ABSENDER_KOPIE,
            Rechnungsdoppel.ANGELEGT);
  }

  /* Eine im Kleinunternehmer-Betrieb gestellte Rechnung ueber 10 Stunden (Plan #608, E2). */
  private static Rechnung imKleinunternehmerBetrieb(final long id, final String nummer) {
    final Rechnung entwurf =
        Rechnungsdoppel.entwurf(id, List.of(Rechnungsdoppel.beratung("10.00")));
    return entwurf
        .geaendert(
            ERSTER_OKTOBER,
            entwurf.leistungszeitraum(),
            entwurf.positionen(),
            null,
            Rechnungsdoppel.ANGELEGT)
        .gestellt(
            nummer,
            new BigDecimal("19.00"),
            10,
            Rechnungsdoppel.EMPFAENGER_KOPIE,
            Rechnungsdoppel.ABSENDER_KOPIE,
            Rechnungsdoppel.ANGELEGT,
            Steuerbefreiung.KLEINUNTERNEHMER);
  }

  @Test
  void
      gestellteRechnungen_inTheKleinunternehmerBetrieb_thenBruttoEqualsNettoAndOldOnesKeepTheirs() {
    // Given — der Schalter ist an (#556, Kriterien 9 und 14): die im Kleinunternehmer-Betrieb
    //         gestellte Rechnung zaehlt mit brutto gleich netto, die mit 7 % gestellte bleibt.
    gegebenerAktuellerSatz("19.00", true);
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                imKleinunternehmerBetrieb(1L, "R26-0001"),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("10.00")),
                    ERSTER_OKTOBER)));

    // When
    final List<GestellteRechnung> zeilen = auskunft.gestellteRechnungen();

    // Then
    assertThat(zeilen)
        .containsExactlyInAnyOrder(
            new GestellteRechnung(
                ERSTER_OKTOBER,
                new BigDecimal("1000.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("0.00"),
                Rechnungszustand.GESTELLT,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME,
                Steuerbefreiung.KLEINUNTERNEHMER),
            new GestellteRechnung(
                ERSTER_OKTOBER,
                new BigDecimal("1000.00"),
                new BigDecimal("1070.00"),
                new BigDecimal("7.00"),
                Rechnungszustand.GESTELLT,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME));
  }

  @Test
  void gestellte_inTheKleinunternehmerBetrieb_thenTheMonatCountsBruttoEqualToNetto() {
    // Given — #556, Kriterium 14: die Startseite zaehlt sie wie jede gestellte Rechnung.
    gegebenerAktuellerSatz("19.00", true);
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle()).thenReturn(List.of(imKleinunternehmerBetrieb(1L, "R26-0001")));

    // When
    final Monatsabrechnung imMonat =
        auskunft.gestellte(HEUTE).jeMonat().get(YearMonth.from(ERSTER_OKTOBER));

    // Then
    assertThat(imMonat.netto()).isEqualByComparingTo("1000.00");
    assertThat(imMonat.brutto()).isEqualByComparingTo("1000.00");
  }

  @Test
  void gestellteRechnungen_withAGrund_thenTheLineCarriesItAndBruttoEqualsNetto() {
    // Given — eine Rechnung „Kunde ausserhalb der EU" neben einer mit Mehrwertsteuer (#542,
    //         Kriterium 11; Plan #544, E2, E12).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                mitGrund(1L, "R26-0001", Steuerbefreiung.AUSSERHALB_EU),
                Rechnungsdoppel.gestellt(
                    2L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0002",
                    List.of(Rechnungsdoppel.beratung("10.00")),
                    ERSTER_OKTOBER)));

    // When
    final List<GestellteRechnung> zeilen = auskunft.gestellteRechnungen();

    // Then — die Zeile mit Grund traegt ihn, den Satz 0,00 und brutto gleich netto; die andere
    //        keinen Grund.
    assertThat(zeilen)
        .containsExactlyInAnyOrder(
            new GestellteRechnung(
                ERSTER_OKTOBER,
                new BigDecimal("1000.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("0.00"),
                Rechnungszustand.GESTELLT,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME,
                Steuerbefreiung.AUSSERHALB_EU),
            new GestellteRechnung(
                ERSTER_OKTOBER,
                new BigDecimal("1000.00"),
                new BigDecimal("1070.00"),
                new BigDecimal("7.00"),
                Rechnungszustand.GESTELLT,
                Rechnungsdoppel.FIRMA,
                Rechnungsdoppel.FIRMENNAME));
  }

  @Test
  void gestellteRechnungen_withTheStornoOfARechnungWithGrund_thenBothLinesCarryTheGrund() {
    // Given — die Stornorechnung uebernimmt den Grund ihres Ursprungs (#542, Kriterium 10).
    gegebenerAktuellerSatz("19.00");
    gegebenesAngebotMitFirma();
    final Rechnung storniert =
        mitGrund(1L, "R26-0001", Steuerbefreiung.AUSSERHALB_EU)
            .storniert("Falscher Kunde", Rechnungsdoppel.ANGELEGT);
    when(rechnungen.findAlle())
        .thenReturn(
            List.of(
                storniert,
                Rechnung.stornorechnungZu(
                    storniert,
                    "R26-0002",
                    ERSTER_OKTOBER.plusDays(5),
                    Rechnungsdoppel.EMPFAENGER_KOPIE,
                    Rechnungsdoppel.ABSENDER_KOPIE,
                    Rechnungsdoppel.ANGELEGT)));

    // When
    final List<GestellteRechnung> zeilen = auskunft.gestellteRechnungen();

    // Then — beide mit Grund, die Stornorechnung mit Minus und ohne Steuer.
    assertThat(zeilen)
        .extracting(
            GestellteRechnung::netto,
            GestellteRechnung::brutto,
            GestellteRechnung::zustand,
            GestellteRechnung::grund)
        .containsExactlyInAnyOrder(
            tuple(
                new BigDecimal("1000.00"),
                new BigDecimal("1000.00"),
                Rechnungszustand.STORNIERT,
                Steuerbefreiung.AUSSERHALB_EU),
            tuple(
                new BigDecimal("-1000.00"),
                new BigDecimal("-1000.00"),
                Rechnungszustand.STORNORECHNUNG,
                Steuerbefreiung.AUSSERHALB_EU));
  }
}
