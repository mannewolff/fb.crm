package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.arbeitszeit.application.Arbeitszeitauskunft;
import org.mwolff.fbcrm.arbeitszeit.domain.Zeiteintrag;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;

/**
 * Der Abrechnungsstand eines Angebots (#160, Kriterium 26).
 *
 * <p>Gegenstand sind die beiden Haelften der Antwort: je Position des Angebots angeboten,
 * abgerechnet, offen und Ueberschreitung — Entwuerfe zaehlen dabei mit (Kriterium 6) — und die
 * Rechnungen dieses Angebots mit ihrem Bruttobetrag, neueste zuerst.
 *
 * <p>Dazu die <b>Gesamtsumme</b> der angefallenen Stunden ueber alle Positionen (Issue #231,
 * Kriterium 6 von #207; Plan #218, E9, E10): Sie entsteht aus denselben Zeilen und nicht aus einem
 * zweiten Zug in den Bestand, und sie entsteht im Server und nicht in der Ansicht.
 *
 * <p>Dazu kommen die beiden Angaben aus der Arbeitszeit (Issue #193, Kriterien 7, 8, 11; Plan #194,
 * A6, A12): ob die Position Stunden traegt und wie viele insgesamt angefallen sind. Die erste
 * haengt <b>nicht am Status des Angebots</b> — der Endstand des Beispiels aus #193 steht an einem
 * Angebot, das beim Stellen der Novemberrechnung selbst auf „abgerechnet" gesprungen ist, und muss
 * die 22 angefallenen Stunden auf 20 angebotene weiter zeigen. Die zweite ist an einer
 * Festpreisposition 0,00, auch wenn die Auskunft dort etwas melden wuerde: Was buchbar ist, steht
 * in {@code Buchbarkeit} und nur dort.
 *
 * <p>Und ob die Taste „Rechnung schreiben" steht: {@code schreibbar} (Plan #332, E9). Am
 * stornierten Angebot haengt sie an den nicht abgerechneten Stunden und nicht an der offenen Menge
 * (#330, Kriterium 7, zweiter Satz) — die Spalte „Offen" zeigt dort trotzdem weiter den offenen
 * Rest (E10).
 */
@ExtendWith(MockitoExtension.class)
class AbrechnungsstandUseCaseTest {

  /** Die beiden Personen aus dem Szenario von Plan #426. */
  private static final long ANNA = 21L;

  private static final long BEN = 22L;

  @Mock private AngebotRepository angebote;
  @Mock private RechnungRepository rechnungen;
  @Mock private RechnungseinstellungenRepository einstellungen;
  @Mock private Arbeitszeitauskunft arbeitszeit;

  private AbrechnungsstandUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase = new AbrechnungsstandUseCase(angebote, rechnungen, einstellungen, arbeitszeit);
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
  void zu_withAnUnknownAngebot_thenNotFound() {
    // Given
    when(angebote.findById(Rechnungsdoppel.ANGEBOT)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.zu(Rechnungsdoppel.ANGEBOT))
        .isInstanceOf(AngebotNichtGefunden.class);
    verifyNoInteractions(rechnungen, einstellungen, arbeitszeit);
  }

  @Test
  void zu_thenEveryPositionOfTheAngebotCarriesItsStand() {
    // Given — 100 gestellt und 80 im Entwurf auf 160 angebotene Stunden.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot()));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L, "R26-0001", List.of(Rechnungsdoppel.beratung("100.00"))),
                Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("80.00")))));
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then — die Beratung ist um 20 ueberschritten, die Pauschale ist ganz offen.
    assertThat(abrechnung.positionen())
        .hasSize(2)
        .satisfies(
            zeilen -> assertThat(zeilen.getFirst().stand().angeboten()).isEqualByComparingTo("160"),
            zeilen ->
                assertThat(zeilen.getFirst().stand().abgerechnet()).isEqualByComparingTo("180"),
            zeilen -> assertThat(zeilen.getFirst().stand().offen()).isEqualByComparingTo("0"),
            zeilen ->
                assertThat(zeilen.getFirst().stand().ueberschreitung()).isEqualByComparingTo("20"),
            zeilen -> assertThat(zeilen.get(1).stand().offen()).isEqualByComparingTo("1"));
  }

  @Test
  void zu_thenTheRechnungenComeNewestFirstWithTheirBruttoBetrag() {
    // Given — ein Entwurf ohne eigenen Satz und eine gestellte Rechnung mit ihren 7 Prozent.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot()));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("100.00")),
                    LocalDate.of(2026, 9, 20)),
                Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("80.00")))));
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then — der Entwurf vom 30.09. steht vorn und rechnet mit 19, die gestellte mit ihren 7.
    assertThat(abrechnung.rechnungen())
        .hasSize(2)
        .satisfies(
            zeilen -> assertThat(zeilen.getFirst().rechnung().requireId()).isEqualTo(2L),
            zeilen -> assertThat(zeilen.getFirst().brutto()).isEqualByComparingTo("9520.00"),
            zeilen -> assertThat(zeilen.get(1).rechnung().requireId()).isEqualTo(1L),
            zeilen -> assertThat(zeilen.get(1).brutto()).isEqualByComparingTo("10700.00"));
  }

  @Test
  void zu_inTheKleinunternehmerBetrieb_thenTheEntwurfRechnetWithZeroAndTheGestellteKeepsItsSatz() {
    // Given — Plan #608, E4: der Schalter ist an; der Entwurf rechnet ohne Mehrwertsteuer, die mit
    // 7 Prozent gestellte Rechnung bleibt, wie sie ist (#556, Kriterium 9).
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot()));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L,
                    Rechnungsdoppel.ANGEBOT,
                    "R26-0001",
                    List.of(Rechnungsdoppel.beratung("100.00")),
                    LocalDate.of(2026, 9, 20)),
                Rechnungsdoppel.entwurf(2L, List.of(Rechnungsdoppel.beratung("80.00")))));
    gegebeneEinstellungen("19.00", true);

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then
    assertThat(abrechnung.rechnungen())
        .hasSize(2)
        .satisfies(
            zeilen -> assertThat(zeilen.getFirst().brutto()).isEqualByComparingTo("8000.00"),
            zeilen -> assertThat(zeilen.get(1).brutto()).isEqualByComparingTo("10700.00"));
  }

  @Test
  void zu_withoutARechnung_thenTheListIsEmptyAndEverythingIsOffen() {
    // Given
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot()));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then
    assertThat(abrechnung.rechnungen()).isEmpty();
    assertThat(abrechnung.positionen().getFirst().stand().offen()).isEqualByComparingTo("160");
  }

  @Test
  void zu_atAnAbgerechnetesAngebot_thenThePositionStaysBuchbarAndKeepsItsAngefalleneStunden() {
    // Given — der Endstand des Beispiels aus #193: 20 Stunden angeboten, im Oktober 10 und im
    // November 10 abgerechnet, 22 insgesamt angefallen. Das Stellen der Novemberrechnung hat das
    // Angebot selbst auf „abgerechnet" gesetzt, weil nichts mehr offen war.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            Optional.of(
                Rechnungsdoppel.angebot(
                    Angebotsstatus.ABGERECHNET,
                    List.of(Rechnungsdoppel.beratungUeber("20.00"), Rechnungsdoppel.PAUSCHALE))));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L, "R26-0001", List.of(Rechnungsdoppel.beratung("10.00"))),
                Rechnungsdoppel.gestellt(
                    2L, "R26-0002", List.of(Rechnungsdoppel.beratung("10.00")))));
    when(arbeitszeit.angefallen(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            Map.of(
                Long.valueOf(Rechnungsdoppel.BERATUNG_ID),
                new BigDecimal("22.00"),
                Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID),
                new BigDecimal("0.00")));
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then — angeboten 20, angefallen 22, abgerechnet 20, und buchbar trotz „abgerechnet".
    assertThat(abrechnung.positionen().getFirst())
        .satisfies(
            zeile -> assertThat(zeile.buchbar()).isTrue(),
            zeile -> assertThat(zeile.angefallen()).isEqualByComparingTo("22.00"),
            zeile -> assertThat(zeile.stand().angeboten()).isEqualByComparingTo("20.00"),
            zeile -> assertThat(zeile.stand().abgerechnet()).isEqualByComparingTo("20.00"));
  }

  @Test
  void zu_atAFestpreisposition_thenItIsNotBuchbarAndCarriesNoStunden() {
    // Given — die Auskunft meldet auch zur Pauschale eine Zahl; buchbar ist sie dennoch nicht,
    // und dann stehen an ihr keine angefallenen Stunden.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot()));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    when(arbeitszeit.angefallen(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Map.of(Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID), new BigDecimal("5.00")));
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then
    assertThat(abrechnung.positionen().get(1))
        .satisfies(
            zeile -> assertThat(zeile.buchbar()).isFalse(),
            zeile -> assertThat(zeile.angefallen()).isEqualByComparingTo("0"));
  }

  @Test
  void zu_atAnInternesAngebot_thenAngefallenIsTheSumOfBothPositionen() {
    // Given — die interne Arbeit laeuft, und jede ihrer Positionen traegt Stunden (Issue #229).
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot(Angebotsstatus.LAEUFT)));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    when(arbeitszeit.angefallen(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            Map.of(
                Long.valueOf(Rechnungsdoppel.BERATUNG_ID),
                new BigDecimal("12.50"),
                Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID),
                new BigDecimal("3.25")));
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then — die Summe beider Zeilen, und je Position weiter ihre eigene Zahl.
    assertThat(abrechnung.angefallen()).isEqualByComparingTo("15.75");
    assertThat(abrechnung.positionen())
        .satisfies(
            zeilen -> assertThat(zeilen.getFirst().angefallen()).isEqualByComparingTo("12.50"),
            zeilen -> assertThat(zeilen.get(1).angefallen()).isEqualByComparingTo("3.25"));
  }

  @Test
  void zu_atAnExternesAngebot_thenOnlyTheBuchbarePositionCountsTowardsTheSumme() {
    // Given — die Auskunft meldet auch zur Pauschale eine Zahl; buchbar ist am Kundenangebot nur
    // die Beratung, und dann zaehlt nur sie.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot()));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    when(arbeitszeit.angefallen(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            Map.of(
                Long.valueOf(Rechnungsdoppel.BERATUNG_ID),
                new BigDecimal("8.00"),
                Long.valueOf(Rechnungsdoppel.PAUSCHALE_ID),
                new BigDecimal("5.00")));
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then — 8,00 und nicht 13,00; die Pauschale steht mit 0 in ihrer Zeile.
    assertThat(abrechnung.angefallen()).isEqualByComparingTo("8.00");
    assertThat(abrechnung.positionen().get(1).angefallen()).isEqualByComparingTo("0");
  }

  @Test
  void zu_atAnAngebotWithoutPositionen_thenAngefallenIsZero() {
    // Given
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot(Angebotsstatus.LAEUFT, List.of())));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then — kein null und keine Ausnahme, sondern 0.
    assertThat(abrechnung.positionen()).isEmpty();
    assertThat(abrechnung.angefallen()).isEqualByComparingTo("0");
  }

  @Test
  void zu_atAnAngebotThatIsNotStorniertWithAnOffeneMenge_thenSchreibbar() {
    // Given — bestellt, nichts abgerechnet, keine Stunde erfasst: es zaehlt die offene Menge.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot()));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    gegebeneEinstellungen("19.00");

    // When / Then
    assertThat(useCase.zu(Rechnungsdoppel.ANGEBOT).schreibbar()).isTrue();
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      names = {"ANGELEGT", "ABGEGEBEN", "LAEUFT", "ABGESCHLOSSEN"})
  void zu_atAnAngebotOutsideTheAbrechenbarenStatus_thenNotSchreibbar(final Angebotsstatus status) {
    // Given — alles offen, aber vor „bestellt" oder interne Arbeit: daraus entsteht keine Rechnung.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Optional.of(Rechnungsdoppel.angebot(status)));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    gegebeneEinstellungen("19.00");

    // When / Then
    assertThat(useCase.zu(Rechnungsdoppel.ANGEBOT).schreibbar()).isFalse();
  }

  @Test
  void zu_atAStorniertesAngebotWithoutNichtAbgerechneteStunden_thenNotSchreibbarButStillOffen() {
    // Given — 8 Stunden angeboten, keine erfasst, storniert.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            Optional.of(Rechnungsdoppel.storniert(List.of(Rechnungsdoppel.beratungUeber("8.00")))));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then — keine Taste, aber „Offen" zeigt weiter die 8 nie abgerufenen Stunden (E10).
    assertThat(abrechnung.schreibbar()).isFalse();
    assertThat(abrechnung.positionen().getFirst().stand().offen()).isEqualByComparingTo("8.00");
  }

  @Test
  void zu_atAStorniertesAngebotWithThreeNichtAbgerechneteStunden_thenSchreibbar() {
    // Given — das Szenario „Rest eines Auftrags wird nicht abgerufen": 8 angeboten, 3 erfasst.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            Optional.of(Rechnungsdoppel.storniert(List.of(Rechnungsdoppel.beratungUeber("8.00")))));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT)).thenReturn(List.of());
    when(arbeitszeit.angefallen(Rechnungsdoppel.ANGEBOT))
        .thenReturn(Map.of(Long.valueOf(Rechnungsdoppel.BERATUNG_ID), new BigDecimal("3.00")));
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then
    assertThat(abrechnung.schreibbar()).isTrue();
    assertThat(abrechnung.positionen().getFirst().stand().offen()).isEqualByComparingTo("8.00");
  }

  /**
   * Die Stunden zweier Personen auf die Beratung, so wie die Zeiterfassung sie ueber alle Personen
   * zusammenzaehlt (Plan #426, E15): Anna 10, Ben 6. Dass die Auskunft wirklich summiert, weist
   * {@code ArbeitszeitauskunftTest} nach; hier zaehlt, was der Anwendungsfall daraus macht.
   */
  private static Map<Long, BigDecimal> stundenVonAnnaUndBen() {
    final LocalDate tag = LocalDate.of(2026, 11, 12);
    final Instant erfasst = Instant.parse("2026-11-12T18:00:00Z");
    final List<Zeiteintrag> eintraege =
        List.of(
            new Zeiteintrag(
                1L,
                ANNA,
                Rechnungsdoppel.BERATUNG_ID,
                tag,
                LocalTime.of(8, 0),
                LocalTime.of(18, 0),
                erfasst,
                erfasst),
            new Zeiteintrag(
                2L,
                BEN,
                Rechnungsdoppel.BERATUNG_ID,
                tag,
                LocalTime.of(9, 0),
                LocalTime.of(15, 0),
                erfasst,
                erfasst));
    return Map.of(
        Long.valueOf(Rechnungsdoppel.BERATUNG_ID),
        Zeiteintrag.stundenAus(eintraege.stream().mapToLong(Zeiteintrag::minuten).sum()));
  }

  @Test
  void zu_withHoursOfTwoPersonen_thenTheStandCountsBoth() {
    // Given — Anna 10 und Ben 6 Stunden auf 20 angebotene, 10 davon bereits gestellt.
    when(angebote.findById(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            Optional.of(
                Rechnungsdoppel.angebot(
                    Angebotsstatus.BESTELLT, List.of(Rechnungsdoppel.beratungUeber("20.00")))));
    when(rechnungen.findByAngebot(Rechnungsdoppel.ANGEBOT))
        .thenReturn(
            List.of(
                Rechnungsdoppel.gestellt(
                    1L, "R26-0001", List.of(Rechnungsdoppel.beratung("10.00")))));
    when(arbeitszeit.angefallen(Rechnungsdoppel.ANGEBOT)).thenReturn(stundenVonAnnaUndBen());
    gegebeneEinstellungen("19.00");

    // When
    final Angebotsabrechnung abrechnung = useCase.zu(Rechnungsdoppel.ANGEBOT);

    // Then — angefallen sind 16 Stunden beider Personen, an der Zeile wie in der Gesamtsumme.
    assertThat(abrechnung.positionen().getFirst().angefallen()).isEqualByComparingTo("16.00");
    assertThat(abrechnung.angefallen()).isEqualByComparingTo("16.00");
  }
}
