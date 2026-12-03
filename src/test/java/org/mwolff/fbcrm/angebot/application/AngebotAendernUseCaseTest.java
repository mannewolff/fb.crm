package org.mwolff.fbcrm.angebot.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsposition;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.common.Abrechnungsmodus;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.firma.domain.Ansprechpartner;
import org.mwolff.fbcrm.firma.domain.AnsprechpartnerRepository;

/**
 * Das Aendern eines Angebots (Issue #127, Kriterium 5).
 *
 * <p>Das Angebot wird als Ganzes geschrieben (E8): Datum, Ansprechpartner, Beschreibung, das
 * Kennzeichen seiner Art und die vollstaendige Positionsliste in der gewuenschten Reihenfolge — in
 * jedem Status.
 *
 * <p>Der zweite Gegenstand sind die Positionskennungen (Plan #169, E2). Eine Position mit Kennung
 * sagt „dieselbe Position wie vorher"; gueltig sind darum nur die Kennungen der Positionen des
 * geladenen Angebots, und jede hoechstens einmal. Eine fremde und eine doppelte Kennung sind {@link
 * PositionenNichtWaehlbar}, und am Bestand kommt kein {@code save} an — die Pruefung laeuft vor dem
 * Schreiben.
 *
 * <p>Der dritte Gegenstand ist die Bindung berechneter Positionen (#160, Kriterium 28): Eine
 * Position, die in einer Rechnung steht, darf nicht entfallen und weder ihre Einheit noch ihre
 * Abrechnungsart wechseln — sonst verloere die Rechnung ihren Bezug. Text, Menge, Preis und die
 * Reihenfolge bleiben frei. Welche Positionen das sind, sagt {@link Positionsverwendung}; hier
 * antwortet darauf ein Doppel, damit das Angebot nichts vom Modul {@code rechnung} wissen muss.
 *
 * <p>Der vierte Gegenstand ist die Wahl des Ansprechpartners: Ein <em>neu</em> gewaehlter muss zur
 * Firma gehoeren und aktiv sein. Der bereits gespeicherte bleibt waehlbar, auch wenn er inzwischen
 * stillgelegt ist — sonst liesse sich ein Angebot nach dem Stilllegen seines Ansprechpartners gar
 * nicht mehr speichern. Eine abgewiesene Wahl schreibt nichts; den Nachweis fuehrt {@code
 * verifyNoMoreInteractions} nach dem einen Lesezugriff.
 *
 * <p><b>Der fuenfte Gegenstand ist das Kennzeichen der Art</b> (Issue #227, Kriterium 8 von #207).
 * Es laesst sich setzen und entfernen, solange aus dem Angebot keine Rechnung entstanden ist; das
 * sagt der Port {@link Rechnungsbindung}, auf den hier ebenfalls ein Doppel antwortet. Mit dem
 * Kennzeichen wandert der Status in die Reihe der neuen Art, und die Pflicht von Menge, Einheit und
 * Preis haengt an der <em>Ziel</em>art: Ein Angebot an einen Kunden braucht alle vier Angaben, die
 * interne Arbeit keine davon (E7, E8).
 *
 * <p><b>Der sechste Gegenstand ist die erfasste Arbeitszeit</b> (Issue #228). Wird ein internes
 * Angebot zu einem an einen Kunden, muss eine Position mit erfasster Zeit nach Aufwand in Stunden
 * abrechnen — sonst stuende die Zeit an einer Position, die sie nach den Regeln der Zeiterfassung
 * nicht tragen darf. Welche Positionen Zeit tragen, sagt der Port {@link Zeitbindung}, auf den hier
 * ein drittes Doppel antwortet; gefragt wird allein bei diesem einen Wechsel.
 */
@ExtendWith(MockitoExtension.class)
class AngebotAendernUseCaseTest {

  private static final long ANGEBOT = 11L;
  private static final long ANDERE_PERSON = 9L;
  private static final Instant JETZT = Instant.parse("2026-09-28T09:30:00Z");
  private static final LocalDate NEUES_DATUM = LocalDate.of(2026, 9, 25);
  private static final String NEUER_TEXT = "Ueberarbeitete Beschreibung";
  private static final String NEUER_TITEL = "Wartungsvertrag";

  /** Der Stand, auf dem eine Aenderung beruht — das Angebot so, wie es geladen wurde (E1). */
  private static final long GELESEN = 0L;

  /** Das Konto, das gerade speichert (Plan #415, E14). */
  private static final long BEN = 31L;

  /** Das Konto, das vorher gespeichert hat. */
  private static final Long ANNA = Long.valueOf(30L);

  /** Wann Anna gespeichert hat — 10:42 Uhr in Berlin (#411, Szenario). */
  private static final Instant ANNAS_SPEICHERN = Instant.parse("2026-09-28T08:42:00Z");

  /** Die Bezeichnung, mit der eine neue Position eingereicht wird. */
  private static final String NEUE_ARBEIT = "Umbau der Ablage";

  /** Das Angebotsdatum aus dem Szenario „Gültig bis vor dem Angebotsdatum" (#504, Kriterium 9). */
  private static final LocalDate ZWEITER_NOVEMBER = LocalDate.of(2026, 11, 2);

  @Mock private AngebotRepository angebote;
  @Mock private AnsprechpartnerRepository personen;

  private final Verwendungsdoppel verwendung = new Verwendungsdoppel();
  private final Bindungsdoppel bindung = new Bindungsdoppel();
  private final Zeitbindungsdoppel zeitbindung = new Zeitbindungsdoppel();

  private AngebotAendernUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase =
        new AngebotAendernUseCase(
            angebote,
            new Ansprechpartnerwahl(personen),
            verwendung,
            bindung,
            zeitbindung,
            Clock.fixed(JETZT, ZoneOffset.UTC));
  }

  /*
   * Ein Doppel statt eines Mocks: Der Port wird nur auf den Erfolgspfaden gefragt, ein
   * vorgestelltes when(...) waere in jedem Abweisungstest eine ungenutzte Stubbung. Die Karte je
   * Angebot haelt zugleich fest, dass nach DIESEM Angebot gefragt wird — nach einem anderen
   * gefragt, kaeme die leere Menge zurueck und die Bindung griffe nicht.
   */
  private static final class Verwendungsdoppel implements Positionsverwendung {

    private final Map<Long, Set<Long>> jeAngebot = new HashMap<>();

    @Override
    public Set<Long> verwendeteKennungen(final long angebotId) {
      return jeAngebot.getOrDefault(Long.valueOf(angebotId), Set.of());
    }
  }

  /*
   * Dasselbe fuer die Rechnungsbindung, und aus demselben Grund ein Doppel: Gefragt wird nur beim
   * Artwechsel. Das Doppel merkt sich jede Frage — nur so laesst sich zeigen, dass eine Aenderung
   * ohne Artwechsel den Port gar nicht bemueht (Issue #227).
   */
  private static final class Bindungsdoppel implements Rechnungsbindung {

    private final Set<Long> mitRechnung = new HashSet<>();
    private final List<Long> gefragt = new ArrayList<>();

    @Override
    public boolean rechnungVorhanden(final long angebotId) {
      gefragt.add(Long.valueOf(angebotId));
      return mitRechnung.contains(Long.valueOf(angebotId));
    }
  }

  /*
   * Dasselbe fuer die Zeitbindung (Issue #228), und wieder ein Doppel: Gefragt wird nur beim
   * Wechsel von der internen Arbeit zum Angebot an einen Kunden. Das Doppel merkt sich jede Frage
   * samt der Kennungen — nur so laesst sich zeigen, dass die uebrigen Wechsel den Port gar nicht
   * bemuehen, und dass nach den eingereichten Kennungen gefragt wird. Ebenso merkt es sich, fuer
   * welche entfallenden Positionen geloeschte Zeit abgeraeumt werden soll (Plan #415, E17).
   */
  private static final class Zeitbindungsdoppel implements Zeitbindung {

    private final Set<Long> bebucht = new HashSet<>();
    private final List<Set<Long>> gefragt = new ArrayList<>();
    private final List<Set<Long>> freigegeben = new ArrayList<>();

    @Override
    public void entferneGeloeschte(final Set<Long> angebotPositionIds) {
      freigegeben.add(Set.copyOf(angebotPositionIds));
    }

    @Override
    public Set<Long> mitZeit(final Set<Long> angebotPositionIds) {
      gefragt.add(Set.copyOf(angebotPositionIds));
      final Set<Long> treffer = new HashSet<>(angebotPositionIds);
      treffer.retainAll(bebucht);
      return treffer;
    }
  }

  private void inEinerRechnung(final Long... kennungen) {
    verwendung.jeAngebot.put(Long.valueOf(ANGEBOT), Set.of(kennungen));
  }

  private void mitRechnung() {
    bindung.mitRechnung.add(Long.valueOf(ANGEBOT));
  }

  private void mitErfassterZeit(final Long... kennungen) {
    zeitbindung.bebucht.addAll(Arrays.asList(kennungen));
  }

  private static Positionsangabe mitEinheit(final Positionsangabe angabe, final Einheit einheit) {
    return new Positionsangabe(
        angabe.id(),
        angabe.bezeichnung(),
        angabe.abrechnungsmodus(),
        angabe.menge(),
        einheit,
        angabe.einzelpreis(),
        angabe.leistungsjahr(),
        angabe.leistungsmonat());
  }

  private static Positionsangabe mitModus(
      final Positionsangabe angabe, final Abrechnungsmodus modus) {
    return new Positionsangabe(
        angabe.id(),
        angabe.bezeichnung(),
        modus,
        angabe.menge(),
        angabe.einheit(),
        angabe.einzelpreis(),
        angabe.leistungsjahr(),
        angabe.leistungsmonat());
  }

  private static Positionsangabe mitKennung(final Positionsangabe angabe, final @Nullable Long id) {
    return new Positionsangabe(
        id,
        angabe.bezeichnung(),
        angabe.abrechnungsmodus(),
        angabe.menge(),
        angabe.einheit(),
        angabe.einzelpreis(),
        angabe.leistungsjahr(),
        angabe.leistungsmonat());
  }

  private static Positionsangabe ohneKennung(final Positionsangabe angabe) {
    return mitKennung(angabe, null);
  }

  /** Die gespeicherten Positionen als die Angaben, die die Maske zu ihnen einreicht. */
  private static List<Positionsangabe> angaben(final Angebotsposition... positionen) {
    return Arrays.stream(positionen).map(Angebotsdoppel::angabe).toList();
  }

  private static AngebotDaten daten(
      final @Nullable Long ansprechpartnerId, final List<Positionsangabe> positionen) {
    return daten(ansprechpartnerId, false, positionen);
  }

  private static AngebotDaten daten(
      final @Nullable Long ansprechpartnerId,
      final boolean intern,
      final List<Positionsangabe> positionen) {
    return new AngebotDaten(
        NEUES_DATUM,
        null,
        ansprechpartnerId,
        NEUER_TITEL,
        NEUER_TEXT,
        intern,
        positionen,
        GELESEN,
        BEN);
  }

  /** Dieselben Angaben auf einem frei gewaehlten Stand und von einem frei gewaehlten Konto. */
  private static AngebotDaten daten(final long version, final long konto) {
    final AngebotDaten vorlage = daten(null, angaben(Angebotsdoppel.KONZEPTION));
    return new AngebotDaten(
        vorlage.angebotDatum(),
        vorlage.gueltigBis(),
        vorlage.ansprechpartnerId(),
        vorlage.titel(),
        vorlage.beschreibung(),
        vorlage.intern(),
        vorlage.positionen(),
        version,
        konto);
  }

  /**
   * Dasselbe Angebot auf einem anderen Stand, zuletzt geaendert von {@code urheber} um {@code am}.
   */
  private static Angebot aufStand(
      final Angebot angebot, final long version, final @Nullable Long urheber, final Instant am) {
    return new Angebot(
        angebot.id(),
        angebot.firmaId(),
        angebot.ansprechpartnerId(),
        angebot.intern(),
        angebot.status(),
        angebot.storniert(),
        angebot.stornoGrund(),
        angebot.angebotDatum(),
        angebot.titel(),
        angebot.beschreibung(),
        angebot.positionen(),
        angebot.createdAt(),
        am,
        version,
        urheber);
  }

  private static Ansprechpartner person(final long id, final long firmaId, final boolean aktiv) {
    return new Ansprechpartner(
        Long.valueOf(id),
        firmaId,
        "Eva",
        "Adler",
        null,
        null,
        null,
        null,
        aktiv,
        Angebotsdoppel.ANGELEGT,
        Angebotsdoppel.ANGELEGT,
        0L,
        null);
  }

  /** Dieselbe Position mit einem anderen Leistungsjahr. */
  private static Angebotsposition imJahr(final Angebotsposition position, final int jahr) {
    return new Angebotsposition(
        position.id(),
        position.bezeichnung(),
        position.abrechnungsmodus(),
        position.menge(),
        position.einheit(),
        position.einzelpreis(),
        Year.of(jahr),
        position.leistungsmonat());
  }

  /** Dasselbe Angebot mit anderen gespeicherten Positionen. */
  private static Angebot mitPositionen(
      final Angebot angebot, final Angebotsposition... positionen) {
    return new Angebot(
        angebot.id(),
        angebot.firmaId(),
        angebot.ansprechpartnerId(),
        angebot.intern(),
        angebot.status(),
        false,
        null,
        angebot.angebotDatum(),
        angebot.titel(),
        angebot.beschreibung(),
        List.of(positionen),
        angebot.createdAt(),
        angebot.updatedAt(),
        angebot.version(),
        angebot.geaendertVon());
  }

  private void angebotIst(final Angebot angebot) {
    when(angebote.findById(ANGEBOT)).thenReturn(Optional.of(angebot));
  }

  private Angebot aendere(final AngebotDaten daten) {
    when(angebote.save(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
    return useCase.aendere(ANGEBOT, daten);
  }

  @Test
  void aendere_givenZweitesSpeichernWirdAbgewiesen_thenKonfliktMitUrheberUndZeitpunkt() {
    // Given — #411, Szenario „Zweites Speichern wird abgewiesen": Ben hat das Angebot auf Stand 0
    // geoeffnet, Anna hat es um 10:42 Uhr gespeichert und damit auf Stand 1 gehoben.
    angebotIst(aufStand(Angebotsdoppel.angebot(ANGEBOT), 1L, ANNA, ANNAS_SPEICHERN));

    // When / Then — abgewiesen, mit Urheber, Abgewiesenem und Zeitpunkt; geschrieben wird nichts.
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, daten(GELESEN, BEN)))
        .asInstanceOf(InstanceOfAssertFactories.type(AngebotGeaendert.class))
        .satisfies(
            konflikt -> assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET),
            konflikt -> assertThat(konflikt.urheberKonto()).hasValue(ANNA.longValue()),
            konflikt -> assertThat(konflikt.handelndesKonto()).isEqualTo(BEN),
            konflikt -> assertThat(konflikt.zeitpunkt()).hasValue(ANNAS_SPEICHERN));
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
    verifyNoInteractions(personen);
  }

  @Test
  void aendere_givenAStandThatNeverExisted_thenRejectsItAsWell() {
    // Given — E12: Abgewiesen wird jede Abweichung, auch ein Stand, der juenger ist als der
    // gespeicherte; den hat der Handelnde ebenso wenig gesehen.
    angebotIst(aufStand(Angebotsdoppel.angebot(ANGEBOT), 1L, ANNA, ANNAS_SPEICHERN));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, daten(2L, BEN)))
        .isInstanceOf(AngebotGeaendert.class);
  }

  @Test
  void aendere_givenAnOutdatedStandOfACancelledAngebot_thenTheStandComesFirst() {
    // Given — der Stand vor jeder fachlichen Pruefung: Wer auf einem alten Stand speichert,
    // erfaehrt
    // zuerst, dass ein anderer geaendert hat, und nicht das Storno, das der andere gesetzt hat.
    angebotIst(
        aufStand(
            Angebotsdoppel.angebot(ANGEBOT).storniert(null, ANNAS_SPEICHERN),
            1L,
            ANNA,
            ANNAS_SPEICHERN));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, daten(GELESEN, BEN)))
        .isInstanceOf(AngebotGeaendert.class);
  }

  @Test
  void aendere_givenAnAngebotWithoutKnownUrheber_thenTheConflictNamesNone() {
    // Given — ein Angebot von vor V33 weiss nicht, wer es zuletzt geaendert hat.
    angebotIst(aufStand(Angebotsdoppel.angebot(ANGEBOT), 1L, null, ANNAS_SPEICHERN));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, daten(GELESEN, BEN)))
        .asInstanceOf(InstanceOfAssertFactories.type(AngebotGeaendert.class))
        .satisfies(konflikt -> assertThat(konflikt.urheberKonto()).isEmpty());
  }

  @Test
  void aendere_givenTheCurrentStand_thenWritesWithTheStandAndTheActingAccount() {
    // Given — Kriterium 8: Solange der geladene Stand aktuell ist, merkt man vom Schutz nichts.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(
            aufStand(Angebotsdoppel.angebot(ANGEBOT), 1L, ANNA, ANNAS_SPEICHERN)));

    // When
    final Angebot geaendert = aendere(daten(1L, BEN));

    // Then — der Stand reist unveraendert zum Bestand, der ihn beim Schreiben erhoeht; Ben steht
    // als Urheber daran.
    assertThat(geaendert)
        .satisfies(
            a -> assertThat(a.version()).isEqualTo(1L),
            a -> assertThat(a.geaendertVon()).isEqualTo(BEN),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT),
            a -> assertThat(a.titel()).isEqualTo(NEUER_TITEL));
  }

  @ParameterizedTest
  @EnumSource(Angebotsstatus.class)
  void aendere_givenAnyStatus_thenWritesTheNewValues(final Angebotsstatus status) {
    // Given — Kriterium 5: das Angebot bleibt in jedem Status aenderbar.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, status)));

    // When — dieselbe Art wie bisher: das Kennzeichen wechselt nicht.
    final Angebot geaendert =
        aendere(daten(null, status.intern(), angaben(Angebotsdoppel.KONZEPTION)));

    // Then
    assertThat(geaendert)
        .satisfies(
            a -> assertThat(a.status()).isEqualTo(status),
            a -> assertThat(a.intern()).isEqualTo(status.intern()),
            a -> assertThat(a.angebotDatum()).isEqualTo(NEUES_DATUM),
            a -> assertThat(a.beschreibung()).isEqualTo(NEUER_TEXT),
            a -> assertThat(a.ansprechpartnerId()).isNull(),
            a -> assertThat(a.positionen()).containsExactly(Angebotsdoppel.KONZEPTION));
    verifyNoInteractions(personen);
  }

  @Test
  void aendere_thenTakesTheSubmittedOrderOfPositionen() {
    // Given — E8: die Liste ist die Reihenfolge.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));

    // When
    final Angebot geaendert =
        aendere(daten(null, angaben(Angebotsdoppel.SCHULUNG, Angebotsdoppel.KONZEPTION)));

    // Then
    assertThat(geaendert.positionen())
        .containsExactly(Angebotsdoppel.SCHULUNG, Angebotsdoppel.KONZEPTION);
  }

  @Test
  void aendere_thenKeepsIdentityAndStampsTheChange() {
    // Given — Kennung, Firma und Anlagezeitpunkt bleiben.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));

    // When
    final Angebot geaendert = aendere(daten(null, List.of()));

    // Then
    assertThat(geaendert.requireId()).isEqualTo(ANGEBOT);
    assertThat(geaendert.firmaId()).isEqualTo(Angebotsdoppel.FIRMA);
    assertThat(geaendert.createdAt()).isEqualTo(Angebotsdoppel.ANGELEGT);
    assertThat(geaendert.updatedAt()).isEqualTo(JETZT);
  }

  @Test
  void aendere_withANewActiveContactOfTheFirma_thenCarriesIt() {
    // Given
    angebotIst(Angebotsdoppel.angebot(ANGEBOT));
    when(personen.findById(ANDERE_PERSON))
        .thenReturn(Optional.of(person(ANDERE_PERSON, Angebotsdoppel.FIRMA, true)));

    // When
    final Angebot geaendert = aendere(daten(ANDERE_PERSON, List.of()));

    // Then
    assertThat(geaendert.ansprechpartnerId()).isEqualTo(ANDERE_PERSON);
  }

  @Test
  void aendere_keepingTheStoredContactThatIsNowStillgelegt_thenAllowed() {
    // Given — der gespeicherte Ansprechpartner wurde nach der Anlage stillgelegt.
    angebotIst(Angebotsdoppel.angebot(ANGEBOT));
    when(personen.findById(Angebotsdoppel.ANSPRECHPARTNER))
        .thenReturn(
            Optional.of(person(Angebotsdoppel.ANSPRECHPARTNER, Angebotsdoppel.FIRMA, false)));

    // When
    final Angebot geaendert = aendere(daten(Angebotsdoppel.ANSPRECHPARTNER, List.of()));

    // Then
    assertThat(geaendert.ansprechpartnerId()).isEqualTo(Angebotsdoppel.ANSPRECHPARTNER);
  }

  @Test
  void aendere_withANewStillgelegterContact_thenRejectsAndWritesNothing() {
    // Given
    angebotIst(Angebotsdoppel.angebot(ANGEBOT));
    when(personen.findById(ANDERE_PERSON))
        .thenReturn(Optional.of(person(ANDERE_PERSON, Angebotsdoppel.FIRMA, false)));

    final AngebotDaten aenderung = daten(ANDERE_PERSON, List.of());

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(AnsprechpartnerNichtWaehlbar.class);
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_withAContactOfAnotherFirma_thenRejectsAndWritesNothing() {
    // Given
    angebotIst(Angebotsdoppel.angebot(ANGEBOT));
    when(personen.findById(ANDERE_PERSON))
        .thenReturn(Optional.of(person(ANDERE_PERSON, Angebotsdoppel.FREMDE_FIRMA, true)));

    final AngebotDaten aenderung = daten(ANDERE_PERSON, List.of());

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(AnsprechpartnerNichtWaehlbar.class);
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_keepingTheStoredContactButItBelongsToAnotherFirma_thenRejects() {
    // Given — auch der unveraenderte muss zur Firma gehoeren; nur das Stilllegen ist ihm erlaubt.
    angebotIst(Angebotsdoppel.angebot(ANGEBOT));
    when(personen.findById(Angebotsdoppel.ANSPRECHPARTNER))
        .thenReturn(
            Optional.of(person(Angebotsdoppel.ANSPRECHPARTNER, Angebotsdoppel.FREMDE_FIRMA, true)));

    final AngebotDaten aenderung = daten(Angebotsdoppel.ANSPRECHPARTNER, List.of());

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(AnsprechpartnerNichtWaehlbar.class);
  }

  @Test
  void aendere_withAnUnknownContact_thenRejects() {
    // Given
    angebotIst(Angebotsdoppel.angebot(ANGEBOT));
    when(personen.findById(ANDERE_PERSON)).thenReturn(Optional.empty());

    final AngebotDaten aenderung = daten(ANDERE_PERSON, List.of());

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(AnsprechpartnerNichtWaehlbar.class);
  }

  @Test
  void aendere_keepingThePositionIdsOfTheAngebot_thenWritesThem() {
    // Given — Plan #169, E2: Die Kennungen des geladenen Angebots gehen durch und bleiben dran.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));

    // When — dieselben Positionen, umgestellt.
    final Angebot geaendert =
        aendere(daten(null, angaben(Angebotsdoppel.SCHULUNG, Angebotsdoppel.KONZEPTION)));

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::id)
        .containsExactly(Angebotsdoppel.SCHULUNG_ID, Angebotsdoppel.KONZEPTION_ID);
  }

  @Test
  void aendere_withAPositionWithoutAnId_thenTreatsItAsNew() {
    // Given — die Kennung ist freiwillig; ohne sie ist die Position neu.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final Positionsangabe neue = ohneKennung(Angebotsdoppel.KONZEPTION_ANGABE);

    // When
    final Angebot geaendert = aendere(daten(null, List.of(neue)));

    // Then
    assertThat(geaendert.positionen())
        .singleElement()
        .satisfies(
            position -> assertThat(position.id()).isNull(),
            position ->
                assertThat(position.bezeichnung())
                    .isEqualTo(Angebotsdoppel.KONZEPTION.bezeichnung()));
  }

  @Test
  void aendere_withAPositionIdOfAnotherAngebot_thenRejectsAndWritesNothing() {
    // Given — eine Kennung, die zu keiner Position dieses Angebots gehoert.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final Positionsangabe fremde =
        mitKennung(Angebotsdoppel.KONZEPTION_ANGABE, Angebotsdoppel.FREMDE_POSITION);

    final AngebotDaten aenderung = daten(null, List.of(fremde));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(PositionenNichtWaehlbar.class);
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_withTheSamePositionIdTwice_thenRejectsAndWritesNothing() {
    // Given — zwei Positionen koennen nicht dieselbe Zeile fortschreiben.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final List<Positionsangabe> doppelt =
        List.of(
            Angebotsdoppel.KONZEPTION_ANGABE,
            mitKennung(Angebotsdoppel.SCHULUNG_ANGABE, Angebotsdoppel.KONZEPTION_ID));

    final AngebotDaten aenderung = daten(null, doppelt);

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(PositionenNichtWaehlbar.class);
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_droppingAPositionThatIsInARechnung_thenRejectsAndWritesNothing() {
    // Given — #160, Kriterium 28: Die berechnete Position verloere sonst ihren Bezug.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    inEinerRechnung(Angebotsdoppel.KONZEPTION_ID);

    final AngebotDaten aenderung = daten(null, angaben(Angebotsdoppel.SCHULUNG));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(PositionInRechnungVerwendet.class)
        .hasMessageContaining(Angebotsdoppel.KONZEPTION.bezeichnung())
        .asInstanceOf(InstanceOfAssertFactories.type(PositionInRechnungVerwendet.class))
        .extracting(PositionInRechnungVerwendet::felder)
        .satisfies(
            felder ->
                assertThat(felder)
                    .containsOnlyKeys(PositionInRechnungVerwendet.FELD)
                    .hasEntrySatisfying(
                        PositionInRechnungVerwendet.FELD,
                        meldungen ->
                            assertThat(meldungen)
                                .singleElement()
                                .asString()
                                .contains(Angebotsdoppel.KONZEPTION.bezeichnung())));
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_changingTheEinheitOfAPositionInARechnung_thenRejectsAndWritesNothing() {
    // Given — die Einheit steht so auf der Rechnung; sie zu wechseln aenderte deren Aussage.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    inEinerRechnung(Angebotsdoppel.KONZEPTION_ID);
    final List<Positionsangabe> umgestellt =
        List.of(
            mitEinheit(Angebotsdoppel.KONZEPTION_ANGABE, Einheit.STUNDE),
            Angebotsdoppel.SCHULUNG_ANGABE);

    final AngebotDaten aenderung = daten(null, umgestellt);

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(PositionInRechnungVerwendet.class)
        .hasMessageContaining(Angebotsdoppel.KONZEPTION.bezeichnung());
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_changingTheAbrechnungsmodusOfAPositionInARechnung_thenRejectsAndWritesNothing() {
    // Given — dasselbe fuer die Abrechnungsart: Aufwand und Festpreis sind nicht dasselbe.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    inEinerRechnung(Angebotsdoppel.KONZEPTION_ID);
    final List<Positionsangabe> umgestellt =
        List.of(
            mitModus(Angebotsdoppel.KONZEPTION_ANGABE, Abrechnungsmodus.FESTPREIS),
            Angebotsdoppel.SCHULUNG_ANGABE);

    final AngebotDaten aenderung = daten(null, umgestellt);

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(PositionInRechnungVerwendet.class)
        .hasMessageContaining(Angebotsdoppel.KONZEPTION.bezeichnung());
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_changingTextMengeAndPreisOfAPositionInARechnung_thenWrites() {
    // Given — Text, Menge und Preis bleiben frei; die Rechnung haelt ihre eigenen Werte fest.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    inEinerRechnung(Angebotsdoppel.KONZEPTION_ID);
    final Positionsangabe neuGefasst =
        new Positionsangabe(
            Angebotsdoppel.KONZEPTION_ID,
            "Konzeption und Abstimmung",
            Angebotsdoppel.KONZEPTION.abrechnungsmodus(),
            new BigDecimal("4.00"),
            Angebotsdoppel.KONZEPTION.einheit(),
            new BigDecimal("999.00"),
            null,
            null);

    // When — und zugleich umgeordnet: die Reihenfolge ist ebenfalls frei.
    final Angebot geaendert =
        aendere(daten(null, List.of(Angebotsdoppel.SCHULUNG_ANGABE, neuGefasst)));

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::bezeichnung, Angebotsposition::einzelpreis)
        .containsExactly(
            tuple(Angebotsdoppel.SCHULUNG.bezeichnung(), Angebotsdoppel.SCHULUNG.einzelpreis()),
            tuple("Konzeption und Abstimmung", new BigDecimal("999.00")));
  }

  @Test
  void aendere_droppingAPositionThatIsInNoRechnung_thenWrites() {
    // Given — nur die erste Position steht in einer Rechnung; die zweite ist frei.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    inEinerRechnung(Angebotsdoppel.KONZEPTION_ID);

    // When
    final Angebot geaendert = aendere(daten(null, angaben(Angebotsdoppel.KONZEPTION)));

    // Then
    assertThat(geaendert.positionen()).containsExactly(Angebotsdoppel.KONZEPTION);
  }

  @Test
  void aendere_droppingAPosition_thenFreesExactlyThatPositionFromDeletedTime() {
    // Given — Plan #415, E17: Ein geloeschter Zeiteintrag zeigt weiter auf die Schulung; ohne
    // Freigabe scheiterte das Entfernen am Fremdschluessel.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));

    // When
    aendere(daten(null, angaben(Angebotsdoppel.KONZEPTION)));

    // Then
    assertThat(zeitbindung.freigegeben).containsExactly(Set.of(Angebotsdoppel.SCHULUNG_ID));
  }

  @Test
  void aendere_keepingEveryPositionAndAddingANewOne_thenFreesNothing() {
    // Given — wer keine Position entfernt, bemueht die Zeiterfassung nicht.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final List<Positionsangabe> alleUndEineNeue =
        new ArrayList<>(angaben(Angebotsdoppel.SCHULUNG, Angebotsdoppel.KONZEPTION));
    alleUndEineNeue.add(ohneKennung(Angebotsdoppel.KONZEPTION_ANGABE));

    // When
    aendere(daten(null, alleUndEineNeue));

    // Then
    assertThat(zeitbindung.freigegeben).isEmpty();
  }

  @Test
  void aendere_droppingAPositionButRejected_thenFreesNothing() {
    // Given — eine abgewiesene Aenderung hinterlaesst nichts, auch keine abgeraeumte Zeit.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    inEinerRechnung(Angebotsdoppel.KONZEPTION_ID);
    final AngebotDaten aenderung = daten(null, angaben(Angebotsdoppel.SCHULUNG));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(PositionInRechnungVerwendet.class);
    assertThat(zeitbindung.freigegeben).isEmpty();
  }

  @Test
  void aendere_whenTheAngebotIsUnknown_thenRejects() {
    // Given
    when(angebote.findById(ANGEBOT)).thenReturn(Optional.empty());

    final AngebotDaten aenderung = daten(null, List.of());

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(AngebotNichtGefunden.class);
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      names = {"ANGELEGT", "ABGEGEBEN", "BESTELLT"})
  void aendere_givenAStornoedAngebot_thenRejectsAndWritesNothing(final Angebotsstatus status) {
    // Given — #330, Kriterium 10; Issue #334: Positionen, Titel und Beschreibung bleiben.
    angebotIst(Angebotsdoppel.angebot(ANGEBOT, status).storniert("vom Kunden abgelehnt", JETZT));

    final AngebotDaten aenderung =
        daten(Angebotsdoppel.ANSPRECHPARTNER, angaben(Angebotsdoppel.KONZEPTION));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(AngebotStorniert.class);
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_givenAStornoedAngebotAndOtherwiseInvalidData_thenTheStornoComesFirst() {
    // Given — die Storno-Pruefung steht vor allen uebrigen: ein fremder Ansprechpartner, eine
    // fremde Positionskennung, eine gebundene Position, die fehlt, ein Artwechsel bei bestehender
    // Rechnung und eine unvollstaendige Position — jede fuer sich wiese die Aenderung ab.
    angebotIst(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.BESTELLT).storniert(null, JETZT));
    inEinerRechnung(Angebotsdoppel.SCHULUNG_ID);
    mitRechnung();
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);
    final Positionsangabe unvollstaendig =
        new Positionsangabe(
            Angebotsdoppel.FREMDE_POSITION, "Ohne Menge", null, null, null, null, null, null);

    final AngebotDaten aenderung = daten(ANDERE_PERSON, true, List.of(unvollstaendig));

    // When / Then — und keiner der Ports wird gefragt.
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(AngebotStorniert.class);
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
    verifyNoInteractions(personen);
    assertThat(bindung.gefragt).isEmpty();
    assertThat(zeitbindung.gefragt).isEmpty();
  }

  @ParameterizedTest
  @CsvSource({
    "ANGELEGT,LAEUFT",
    "ABGEGEBEN,LAEUFT",
    "BESTELLT,LAEUFT",
    "ERLEDIGT,ABGESCHLOSSEN",
    "ABGERECHNET,ABGESCHLOSSEN"
  })
  void aendere_settingTheInternalFlag_thenMovesTheStatusIntoTheInternalRow(
      final Angebotsstatus vorher, final Angebotsstatus nachher) {
    // Given — Issue #227, Kriterium 8 von #207. ABGERECHNET ist dabei erreichbar, ohne dass eine
    // Rechnung besteht: AngebotStatusUseCase.weiter schaltet dorthin von Hand (Review-Fund 1).
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, vorher)));

    // When
    final Angebot geaendert =
        aendere(daten(null, true, angaben(Angebotsdoppel.KONZEPTION, Angebotsdoppel.SCHULUNG)));

    // Then
    assertThat(geaendert.intern()).isTrue();
    assertThat(geaendert.status()).isEqualTo(nachher);
  }

  @ParameterizedTest
  @CsvSource({"LAEUFT,BESTELLT", "ABGESCHLOSSEN,ERLEDIGT"})
  void aendere_clearingTheInternalFlag_thenMovesTheStatusBackToTheCustomerRow(
      final Angebotsstatus vorher, final Angebotsstatus nachher) {
    // Given — der Weg zurueck: die interne Arbeit wird wieder ein Angebot an einen Kunden.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, vorher)));

    // When
    final Angebot geaendert =
        aendere(daten(null, false, angaben(Angebotsdoppel.KONZEPTION, Angebotsdoppel.SCHULUNG)));

    // Then
    assertThat(geaendert.intern()).isFalse();
    assertThat(geaendert.status()).isEqualTo(nachher);
  }

  @Test
  void aendere_thenWritesTheNewTitle() {
    // Given — Issue #317: der Titel ist auf dem Aenderungsweg aenderbar (#314, Kriterium 3).
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));

    // When
    final Angebot geaendert = aendere(daten(null, List.of()));

    // Then
    assertThat(geaendert.titel()).isEqualTo(NEUER_TITEL);
  }

  @Test
  void aendere_atAnAngebotWithoutTitle_thenItGetsTheTitle() {
    // Given — #314, Kriterium 4: ein Angebot von vor dem Titel bekommt ihn beim Aendern.
    angebotIst(
        Angebotsdoppel.ohneTitel(
            Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT))));

    // When
    final Angebot geaendert = aendere(daten(null, List.of()));

    // Then
    assertThat(geaendert.titel()).isEqualTo(NEUER_TITEL);
  }

  @Test
  void aendere_turningAnAngebotInternalAndBack_thenTheTitleSurvives() {
    // Given — der Artwechsel stellt das Angebot um, bevor die neuen Angaben es schreiben; der
    // Titel geht dabei nicht verloren.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final Angebot intern = aendere(daten(null, true, List.of()));

    // When
    angebotIst(intern);
    final Angebot zurueck = aendere(daten(null, false, List.of()));

    // Then
    assertThat(intern.titel()).isEqualTo(NEUER_TITEL);
    assertThat(zurueck.intern()).isFalse();
    assertThat(zurueck.titel()).isEqualTo(NEUER_TITEL);
  }

  @Test
  void aendere_settingTheInternalFlag_thenKeepsTheStoredMengeEinheitAndPreis() {
    // Given — Kriterium 8: Beim Wechsel nach innen bleiben die Werte gespeichert, obwohl die Maske
    // sie dann nicht mehr zeigt und darum auch nicht mehr sendet.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final Positionsangabe nurBezeichnung =
        new Positionsangabe(
            Angebotsdoppel.KONZEPTION_ID, "Konzeption", null, null, null, null, null, null);

    // When
    final Angebot geaendert = aendere(daten(null, true, List.of(nurBezeichnung)));

    // Then
    assertThat(geaendert.positionen()).containsExactly(Angebotsdoppel.KONZEPTION);
  }

  @Test
  void aendere_withANewPositionAtAnInternalAngebot_thenPrefillsAufwandStundeAndZero() {
    // Given — E8: Die vier Spalten bleiben pflichtig; eine neue interne Position bekommt darum
    // Werte, die nichts behaupten.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));
    final Positionsangabe neue =
        new Positionsangabe(null, NEUE_ARBEIT, null, null, null, null, null, null);

    // When
    final Angebot geaendert = aendere(daten(null, true, List.of(neue)));

    // Then
    assertThat(geaendert.positionen())
        .containsExactly(
            new Angebotsposition(
                null,
                NEUE_ARBEIT,
                Abrechnungsmodus.AUFWAND,
                BigDecimal.ZERO,
                Einheit.STUNDE,
                BigDecimal.ZERO,
                Year.of(2026),
                null));
  }

  @Test
  void aendere_changingTheArtWhileARechnungExists_thenRejectsAndWritesNothing() {
    // Given — Kriterium 8: Solange aus dem Angebot eine Rechnung entstanden ist, bleibt die Art,
    // wie sie ist. Der Entwurf zaehlt dabei wie die gestellte Rechnung; welche Rechnungen das sind,
    // unterscheidet RechnungsPositionsverwendungTest.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    mitRechnung();

    final AngebotDaten aenderung = daten(null, true, angaben(Angebotsdoppel.KONZEPTION));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(KennzeichenNichtAenderbar.class)
        .asInstanceOf(InstanceOfAssertFactories.type(KennzeichenNichtAenderbar.class))
        .extracting(KennzeichenNichtAenderbar::felder)
        .satisfies(
            felder ->
                assertThat(felder)
                    .containsExactly(
                        entry(
                            KennzeichenNichtAenderbar.FELD,
                            List.of(KennzeichenNichtAenderbar.MELDUNG))));
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_withARechnungButWithoutChangingTheArt_thenWritesAndNeverAsksTheBindung() {
    // Given — gefragt wird nur beim Artwechsel: Wer nur den Text aendert, soll die Rechnungen des
    // Angebots gar nicht erst lesen lassen.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    mitRechnung();

    // When
    final Angebot geaendert = aendere(daten(null, false, angaben(Angebotsdoppel.KONZEPTION)));

    // Then
    assertThat(geaendert.beschreibung()).isEqualTo(NEUER_TEXT);
    assertThat(bindung.gefragt).isEmpty();
  }

  private static Stream<Arguments> fehlendeAngaben() {
    return Stream.of(
        arguments(
            new Positionsangabe(
                null,
                NEUE_ARBEIT,
                Abrechnungsmodus.AUFWAND,
                null,
                Einheit.STUNDE,
                BigDecimal.TEN,
                null,
                null),
            "positionen[0].menge"),
        arguments(
            new Positionsangabe(
                null,
                NEUE_ARBEIT,
                Abrechnungsmodus.AUFWAND,
                BigDecimal.ONE,
                null,
                BigDecimal.TEN,
                null,
                null),
            "positionen[0].einheit"),
        arguments(
            new Positionsangabe(
                null,
                NEUE_ARBEIT,
                Abrechnungsmodus.AUFWAND,
                BigDecimal.ONE,
                Einheit.STUNDE,
                null,
                null,
                null),
            "positionen[0].einzelpreis"),
        arguments(
            new Positionsangabe(
                null,
                NEUE_ARBEIT,
                null,
                BigDecimal.ONE,
                Einheit.STUNDE,
                BigDecimal.TEN,
                null,
                null),
            "positionen[0].abrechnungsmodus"));
  }

  @ParameterizedTest
  @MethodSource("fehlendeAngaben")
  void aendere_clearingTheInternalFlagWithAnIncompletePosition_thenRejectsAtThatField(
      final Positionsangabe angabe, final String feld) {
    // Given — E7: Ein Angebot an einen Kunden braucht alle vier Angaben, und welche fehlt, sagt die
    // Antwort am Feld der Position.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));

    final AngebotDaten aenderung = daten(null, false, List.of(angabe));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(Positionsangaben.class)
        .asInstanceOf(InstanceOfAssertFactories.type(Positionsangaben.class))
        .extracting(Positionsangaben::felder)
        .satisfies(
            felder ->
                assertThat(felder)
                    .containsOnlyKeys(feld)
                    .containsEntry(feld, List.of(Positionsangaben.ANGABE_FEHLT)));
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_withAnIncompletePositionAtAnExternalAngebot_thenNamesEveryMissingField() {
    // Given — alle fehlenden Angaben auf einmal: Wer vier nachtragen muss, soll es in einem Gang
    // tun koennen. Die zweite Position zeigt, dass der Platz im Feldnamen steht.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final List<Positionsangabe> liste =
        List.of(
            Angebotsdoppel.KONZEPTION_ANGABE,
            new Positionsangabe(null, NEUE_ARBEIT, null, null, null, null, null, null));

    final AngebotDaten aenderung = daten(null, false, liste);

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(Positionsangaben.class)
        .asInstanceOf(InstanceOfAssertFactories.type(Positionsangaben.class))
        .extracting(Positionsangaben::felder)
        .satisfies(
            felder ->
                assertThat(felder)
                    .containsOnlyKeys(
                        "positionen[1].menge",
                        "positionen[1].einheit",
                        "positionen[1].einzelpreis",
                        "positionen[1].abrechnungsmodus"));
  }

  @Test
  void aendere_turningAnInternalAngebotExternalWithABookedPositionAtFestpreis_thenRejects() {
    // Given — Issue #228, Kriterium 8 von #207: Eine Position mit erfasster Arbeitszeit muss in
    // einem Angebot an einen Kunden nach Aufwand in Stunden abrechnen. FESTPREIS kennt keine
    // Stunden; die erfasste Zeit stuende dann an einer Position, die sie nicht tragen darf.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);

    final AngebotDaten aenderung =
        daten(
            null,
            false,
            List.of(mitModus(Angebotsdoppel.KONZEPTION_ANGABE, Abrechnungsmodus.FESTPREIS)));

    // When / Then — die Meldung nennt die Position beim Namen, und am Feld der Liste steht sie
    // auch.
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(Positionsangaben.class)
        .hasMessage(
            "Die Position „Konzeption“ trägt erfasste Arbeitszeit: In einem Angebot"
                + " an einen Kunden muss sie nach Aufwand in Stunden abrechnen.")
        .asInstanceOf(InstanceOfAssertFactories.type(Positionsangaben.class))
        .satisfies(
            fehler ->
                assertThat(fehler.felder())
                    .containsExactly(entry(Positionsangaben.FELD, List.of(fehler.getMessage()))));
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_turningAnInternalAngebotExternalWithABookedPositionInPersonentag_thenRejects() {
    // Given — AUFWAND allein genuegt nicht: Die erfasste Zeit sind Stunden, und eine Position, die
    // in Personentagen abrechnet, zeigte sie im Abrechnungsstand mit 0,00 Stunden.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);

    // KONZEPTION_ANGABE traegt AUFWAND in PERSONENTAG — unveraendert eingereicht.
    final AngebotDaten aenderung = daten(null, false, List.of(Angebotsdoppel.KONZEPTION_ANGABE));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(Positionsangaben.class)
        .hasMessageContaining("Konzeption");
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_turningAnInternalAngebotExternalWithABookedFestpreisInStunden_thenRejects() {
    // Given — STUNDE allein genuegt so wenig wie AUFWAND allein: Ein Festpreis in Stunden kennt
    // keine erfasste Zeit.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);

    final AngebotDaten aenderung =
        daten(
            null,
            false,
            List.of(
                mitEinheit(
                    mitModus(Angebotsdoppel.KONZEPTION_ANGABE, Abrechnungsmodus.FESTPREIS),
                    Einheit.STUNDE)));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .isInstanceOf(Positionsangaben.class)
        .hasMessageContaining("Konzeption");
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_turningAnInternalAngebotExternalWithABookedPositionInStunden_thenWrites() {
    // Given — nach Aufwand in Stunden traegt die Position ihre erfasste Zeit; der Wechsel geht
    // durch. Die zweite, unbebuchte Position rechnet daneben nach Festpreis ab und bleibt frei:
    // Gesperrt ist allein, was Zeit traegt.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);

    // When
    final Angebot geaendert =
        aendere(
            daten(
                null,
                false,
                List.of(
                    mitEinheit(Angebotsdoppel.KONZEPTION_ANGABE, Einheit.STUNDE),
                    Angebotsdoppel.SCHULUNG_ANGABE)));

    // Then — gefragt wurde mit den Kennungen beider eingereichten Positionen.
    assertThat(geaendert.intern()).isFalse();
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::abrechnungsmodus, Angebotsposition::einheit)
        .containsExactly(
            tuple(Abrechnungsmodus.AUFWAND, Einheit.STUNDE),
            tuple(Abrechnungsmodus.FESTPREIS, Einheit.PAUSCHAL));
    assertThat(zeitbindung.gefragt)
        .containsExactly(Set.of(Angebotsdoppel.KONZEPTION_ID, Angebotsdoppel.SCHULUNG_ID));
  }

  @Test
  void aendere_turningAnExternalAngebotInternalWithABookedPosition_thenWritesAndNeverAsks() {
    // Given — nur der Weg nach aussen ist gesperrt (E19): Wer ein Angebot an einen Kunden zur
    // internen Arbeit macht, nimmt seinen Positionen keine Abrechnung in Stunden weg.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);

    // When
    final Angebot geaendert = aendere(daten(null, true, angaben(Angebotsdoppel.KONZEPTION)));

    // Then
    assertThat(geaendert.intern()).isTrue();
    assertThat(zeitbindung.gefragt).isEmpty();
  }

  @Test
  void aendere_withoutChangingTheArt_thenNeverAsksTheZeitbindung() {
    // Given — gefragt wird allein beim Wechsel: Wer nur den Text eines Angebots an einen Kunden
    // aendert, soll die erfassten Zeiten seiner Positionen gar nicht erst lesen lassen.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);

    // When — dieselbe Art wie bisher, und die bebuchte Position rechnet nach Festpreis ab.
    final Angebot geaendert =
        aendere(
            daten(
                null,
                false,
                List.of(mitModus(Angebotsdoppel.KONZEPTION_ANGABE, Abrechnungsmodus.FESTPREIS))));

    // Then
    assertThat(geaendert.beschreibung()).isEqualTo(NEUER_TEXT);
    assertThat(zeitbindung.gefragt).isEmpty();
  }

  @Test
  void aendere_atAnInternalAngebotWithoutChangingTheArt_thenNeverAsksTheZeitbindung() {
    // Given — auch die interne Arbeit, die intern bleibt, laesst die erfassten Zeiten ungelesen:
    // Gesperrt ist allein der Weg nach aussen, selbst wenn die bebuchte Position dabei ohne Angaben
    // zu Abrechnungsart und Einheit eingereicht wird.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);
    final Positionsangabe umbenannt =
        new Positionsangabe(
            Angebotsdoppel.KONZEPTION_ID, "Umbau", null, null, null, null, null, null);

    // When
    final Angebot geaendert = aendere(daten(null, true, List.of(umbenannt)));

    // Then
    assertThat(geaendert.intern()).isTrue();
    assertThat(zeitbindung.gefragt).isEmpty();
  }

  @Test
  void aendere_turningAnInternalAngebotExternalWithANewPosition_thenAsksWithoutThatPosition() {
    // Given — eine Position ohne Kennung ist neu und kann darum keine Zeit tragen: Sie geht durch,
    // obwohl sie nach Festpreis abrechnet, und wird gar nicht erst gefragt.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));
    mitErfassterZeit(Angebotsdoppel.KONZEPTION_ID);

    final Positionsangabe neue =
        ohneKennung(mitModus(Angebotsdoppel.SCHULUNG_ANGABE, Abrechnungsmodus.FESTPREIS));

    // When
    final Angebot geaendert = aendere(daten(null, false, List.of(neue)));

    // Then
    assertThat(geaendert.positionen())
        .singleElement()
        .satisfies(position -> assertThat(position.id()).isNull());
    assertThat(zeitbindung.gefragt).containsExactly(Set.of());
  }

  @Test
  void aendere_atAnInternalAngebotWithoutChangingTheArt_thenKeepsTheStoredValues() {
    // Given — die Pflicht haengt an der Zielart, nicht am Wechsel: Auch wer ein internes Angebot
    // nur umbenennt, schickt Menge, Einheit und Preis nicht mit.
    angebotIst(
        Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT, Angebotsstatus.LAEUFT)));
    final Positionsangabe umbenannt =
        new Positionsangabe(
            Angebotsdoppel.KONZEPTION_ID, "Umbau", null, null, null, null, null, null);

    // When
    final Angebot geaendert = aendere(daten(null, true, List.of(umbenannt)));

    // Then
    assertThat(geaendert.positionen())
        .singleElement()
        .satisfies(
            position -> assertThat(position.bezeichnung()).isEqualTo("Umbau"),
            position -> assertThat(position.menge()).isEqualTo(Angebotsdoppel.KONZEPTION.menge()),
            position ->
                assertThat(position.einheit()).isEqualTo(Angebotsdoppel.KONZEPTION.einheit()),
            position ->
                assertThat(position.einzelpreis())
                    .isEqualTo(Angebotsdoppel.KONZEPTION.einzelpreis()));
  }

  @Test
  void aendere_withANewPosition_thenPrefillsTheYearOfTheAngebotsdatum() {
    // Given — #302, Kriterium 4 und E2: Eine neue Position ist mit dem Jahr des Angebotsdatums
    // vorbelegt. Das Datum der Einreichung zaehlt, nicht das bisher gespeicherte.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final AngebotDaten aenderung =
        new AngebotDaten(
            LocalDate.of(2027, 1, 15),
            null,
            null,
            NEUER_TITEL,
            NEUER_TEXT,
            false,
            List.of(ohneKennung(Angebotsdoppel.KONZEPTION_ANGABE)),
            GELESEN,
            BEN);

    // When
    final Angebot geaendert = aendere(aenderung);

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::leistungsjahr)
        .containsExactly(Year.of(2027));
  }

  @Test
  void aendere_changingTheAngebotsdatum_thenAStoredPositionKeepsItsYear() {
    // Given — Kriterium 4: Die Vorbelegung gilt nur beim Anlegen. Die Konzeption liegt 2027, das
    // Angebot wechselt auf ein Datum in 2026.
    angebotIst(
        mitPositionen(
            Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)),
            imJahr(Angebotsdoppel.KONZEPTION, 2027),
            Angebotsdoppel.SCHULUNG));

    // When
    final Angebot geaendert =
        aendere(daten(null, angaben(Angebotsdoppel.KONZEPTION, Angebotsdoppel.SCHULUNG)));

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::id, Angebotsposition::leistungsjahr)
        .containsExactly(
            tuple(Angebotsdoppel.KONZEPTION_ID, Year.of(2027)),
            tuple(Angebotsdoppel.SCHULUNG_ID, Year.of(2026)));
  }

  @Test
  void aendere_turningAnAngebotInternalAndBack_thenItsPositionsKeepTheirYear() {
    // Given — dieselbe Regel in allen drei Uebersetzern: Ein Angebot, das nach innen und zurueck
    // gestellt wird, findet sein Jahr wieder wie seine Zahlen (Kriterium 8 von #207).
    angebotIst(
        mitPositionen(
            Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)),
            imJahr(Angebotsdoppel.KONZEPTION, 2027)));
    final Positionsangabe nurBezeichnung =
        new Positionsangabe(
            Angebotsdoppel.KONZEPTION_ID, "Konzeption", null, null, null, null, null, null);
    final Angebot intern = aendere(daten(null, true, List.of(nurBezeichnung)));

    // When — zurueck nach aussen, mit allen vier Angaben.
    angebotIst(intern);
    final Angebot zurueck = aendere(daten(null, false, List.of(Angebotsdoppel.KONZEPTION_ANGABE)));

    // Then
    assertThat(intern.positionen())
        .extracting(Angebotsposition::leistungsjahr)
        .containsExactly(Year.of(2027));
    assertThat(zurueck.positionen())
        .extracting(Angebotsposition::leistungsjahr)
        .containsExactly(Year.of(2027));
  }

  /** Dieselbe Angabe mit einem mitgeschickten Leistungsjahr. */
  private static Positionsangabe mitJahr(final Positionsangabe angabe, final int jahr) {
    return new Positionsangabe(
        angabe.id(),
        angabe.bezeichnung(),
        angabe.abrechnungsmodus(),
        angabe.menge(),
        angabe.einheit(),
        angabe.einzelpreis(),
        Integer.valueOf(jahr),
        angabe.leistungsmonat());
  }

  @ParameterizedTest
  @CsvSource({"false", "true"})
  void aendere_withANewPositionCarryingAYear_thenTheYearBeatsThePrefill(final boolean intern) {
    // Given — Issue #305: Eine mitgeschickte Angabe gilt. Das Angebotsdatum liegt 2026, die neue
    // Position kommt mit 2027 — wie im Anlass von #302.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final Positionsangabe neue = mitJahr(ohneKennung(Angebotsdoppel.KONZEPTION_ANGABE), 2027);

    // When
    final Angebot geaendert = aendere(daten(null, intern, List.of(neue)));

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::leistungsjahr)
        .containsExactly(Year.of(2027));
  }

  @ParameterizedTest
  @CsvSource({"false", "true"})
  void aendere_withAStoredPositionCarryingAYear_thenTheYearBeatsTheStoredOne(final boolean intern) {
    // Given — Issue #305: Auch an einer gespeicherten Position schlaegt die mitgeschickte Angabe
    // das gespeicherte Jahr; ohne sie bliebe es bei 2027 (Regel aus #304).
    angebotIst(
        mitPositionen(
            Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)),
            imJahr(Angebotsdoppel.KONZEPTION, 2027)));
    final Positionsangabe geaenderteAngabe = mitJahr(Angebotsdoppel.KONZEPTION_ANGABE, 2028);

    // When
    final Angebot geaendert = aendere(daten(null, intern, List.of(geaenderteAngabe)));

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::id, Angebotsposition::leistungsjahr)
        .containsExactly(tuple(Angebotsdoppel.KONZEPTION_ID, Year.of(2028)));
  }

  /** Dieselbe Position mit einem Leistungsmonat (#483). */
  private static Angebotsposition imMonat(final Angebotsposition position, final Month monat) {
    return new Angebotsposition(
        position.id(),
        position.bezeichnung(),
        position.abrechnungsmodus(),
        position.menge(),
        position.einheit(),
        position.einzelpreis(),
        position.leistungsjahr(),
        monat);
  }

  /** Dieselbe Angabe mit einem eingereichten Leistungsmonat, oder ohne Monat bei {@code null}. */
  private static Positionsangabe mitMonat(
      final Positionsangabe angabe, final @Nullable Integer monat) {
    return new Positionsangabe(
        angabe.id(),
        angabe.bezeichnung(),
        angabe.abrechnungsmodus(),
        angabe.menge(),
        angabe.einheit(),
        angabe.einzelpreis(),
        angabe.leistungsjahr(),
        monat);
  }

  @Test
  @DisplayName("Szenario: Neue Position ohne Monat")
  void aendere_withANewPositionWithoutYearAndMonth_thenCarriesTheYearOfTheDateAndNoMonth() {
    // Given — #483, Kriterien 1 und 2: Das Angebot „KI-Workshop II" vom 15.10.2026 bekommt eine
    // neue Position; die Auswahl „Monat" bleibt auf „ohne Monat", ein Jahr kommt nicht mit.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final AngebotDaten aenderung =
        new AngebotDaten(
            LocalDate.of(2026, 10, 15),
            null,
            null,
            "KI-Workshop II",
            NEUER_TEXT,
            false,
            List.of(ohneKennung(Angebotsdoppel.KONZEPTION_ANGABE)),
            GELESEN,
            BEN);

    // When
    final Angebot geaendert = aendere(aenderung);

    // Then — das Jahr des Angebotsdatums und kein Monat: Anders als beim Jahr gibt es keine
    // Vorbelegung (Plan #484, A4).
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::leistungsjahr, Angebotsposition::leistungsmonat)
        .containsExactly(tuple(Year.of(2026), null));
  }

  @Test
  void aendere_withAMonthAtACustomerAngebot_thenThePositionCarriesIt() {
    // Given — #483, Kriterium 1: Februar gewaehlt an einer gespeicherten Position.
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final Positionsangabe februar = mitMonat(Angebotsdoppel.KONZEPTION_ANGABE, Integer.valueOf(2));

    // When
    final Angebot geaendert = aendere(daten(null, List.of(februar)));

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::id, Angebotsposition::leistungsmonat)
        .containsExactly(tuple(Angebotsdoppel.KONZEPTION_ID, Month.FEBRUARY));
  }

  @Test
  void aendere_withoutAMonthAtAPositionThatHadOne_thenResetsItToNoMonth() {
    // Given — #483, Kriterium 2: Ein gewaehlter Monat laesst sich auf „ohne Monat" zuruecksetzen.
    // Anders als beim Jahr behaelt die gespeicherte Position ihren Wert darum nicht.
    angebotIst(
        mitPositionen(
            Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)),
            imMonat(Angebotsdoppel.KONZEPTION, Month.FEBRUARY)));

    // When
    final Angebot geaendert =
        aendere(daten(null, List.of(mitMonat(Angebotsdoppel.KONZEPTION_ANGABE, null))));

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::id, Angebotsposition::leistungsmonat)
        .containsExactly(tuple(Angebotsdoppel.KONZEPTION_ID, null));
  }

  @Test
  void aendere_withANewPositionAtAnInternalAngebot_thenItCarriesNoMonth() {
    // Given — #483, Kriterium 1: Am internen Angebot gibt es keine Auswahl „Monat"; ein dennoch
    // eingereichter Monat bleibt draussen (Plan #484, A4).
    angebotIst(Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)));
    final Positionsangabe neue =
        mitMonat(ohneKennung(Angebotsdoppel.KONZEPTION_ANGABE), Integer.valueOf(5));

    // When
    final Angebot geaendert = aendere(daten(null, true, List.of(neue)));

    // Then
    assertThat(geaendert.positionen())
        .singleElement()
        .satisfies(position -> assertThat(position.leistungsmonat()).isNull());
  }

  @Test
  void aendere_withAStoredPositionAtAnInternalAngebot_thenItKeepsItsMonth() {
    // Given — Plan #484, A4: Eine vorhandene interne Position behaelt ihren Monat wie ihre Zahlen,
    // damit ein Angebot, das nach innen und zurueck gestellt wird, ihn wiederfindet. Die Angabe
    // schickt einen anderen Monat und wird uebergangen.
    angebotIst(
        mitPositionen(
            Angebotsdoppel.ohneAnsprechpartner(Angebotsdoppel.angebot(ANGEBOT)),
            imMonat(Angebotsdoppel.KONZEPTION, Month.FEBRUARY)));
    final Positionsangabe juni = mitMonat(Angebotsdoppel.KONZEPTION_ANGABE, Integer.valueOf(6));

    // When
    final Angebot geaendert = aendere(daten(null, true, List.of(juni)));

    // Then
    assertThat(geaendert.positionen())
        .extracting(Angebotsposition::id, Angebotsposition::leistungsmonat)
        .containsExactly(tuple(Angebotsdoppel.KONZEPTION_ID, Month.FEBRUARY));
  }

  /*
   * Das Angebot aus dem Doppel mit Angebotsdatum, Angebotsnummer und „Gueltig bis" (Plan #578, E2)
   * — ueber den vollen Konstruktor, den der Bestand beim Lesen nimmt.
   */
  private static Angebot gespeichert(
      final LocalDate datum, final @Nullable String nummer, final @Nullable LocalDate gueltigBis) {
    final Angebot angebot =
        Angebotsdoppel.angebot(ANGEBOT, Angebotsdoppel.FIRMA, Angebotsstatus.ANGELEGT, datum);
    return new Angebot(
        angebot.id(),
        angebot.firmaId(),
        angebot.ansprechpartnerId(),
        angebot.intern(),
        angebot.status(),
        angebot.storniert(),
        angebot.stornoGrund(),
        angebot.angebotDatum(),
        nummer,
        gueltigBis,
        angebot.titel(),
        angebot.beschreibung(),
        angebot.positionen(),
        angebot.createdAt(),
        angebot.updatedAt(),
        angebot.version(),
        angebot.geaendertVon());
  }

  /*
   * Die Angaben der Maske mit Angebotsdatum und „Gueltig bis" — ohne Ansprechpartner, damit die
   * Wahl hier keine Person nachschlaegt; die Positionen bleiben, wie sie waren.
   */
  private static AngebotDaten mitDaten(
      final LocalDate datum, final @Nullable LocalDate gueltigBis) {
    return new AngebotDaten(
        datum,
        gueltigBis,
        null,
        NEUER_TITEL,
        NEUER_TEXT,
        false,
        angaben(Angebotsdoppel.KONZEPTION, Angebotsdoppel.SCHULUNG),
        GELESEN,
        BEN);
  }

  @Test
  @DisplayName("Szenario: Gültig bis vor dem Angebotsdatum")
  void gueltigBisVorDemAngebotsdatum() {
    // Given — ein Angebot hat das Angebotsdatum 02.11.2026
    angebotIst(gespeichert(ZWEITER_NOVEMBER, null, null));

    // When — in der Maske „Angebot bearbeiten" steht als „Gültig bis" der 01.11.2026
    final AngebotDaten aenderung = mitDaten(ZWEITER_NOVEMBER, LocalDate.of(2026, 11, 1));

    // Then — nicht gespeichert, und die Meldung steht am Feld „Gültig bis"
    assertThatThrownBy(() -> useCase.aendere(ANGEBOT, aenderung))
        .asInstanceOf(InstanceOfAssertFactories.type(GueltigBisVorAngebotsdatum.class))
        .satisfies(
            fehler ->
                assertThat(fehler.felder())
                    .containsExactly(
                        entry(
                            GueltigBisVorAngebotsdatum.FELD,
                            List.of(GueltigBisVorAngebotsdatum.MELDUNG))));
    assertThat(GueltigBisVorAngebotsdatum.FELD).isEqualTo("gueltigBis");
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_givenOnlyTheAngebotsdatumMovesBehindGueltigBis_thenRejectsAndWritesNothing() {
    // Given — E16: Die Regel gilt auch, wenn nur das Angebotsdatum geaendert wird. „Gueltig bis"
    // steht unveraendert auf dem 10.11.2026.
    final LocalDate gueltigBis = LocalDate.of(2026, 11, 10);
    angebotIst(gespeichert(ZWEITER_NOVEMBER, null, gueltigBis));

    // When / Then
    assertThatThrownBy(
            () -> useCase.aendere(ANGEBOT, mitDaten(LocalDate.of(2026, 11, 11), gueltigBis)))
        .isInstanceOf(GueltigBisVorAngebotsdatum.class);
    verify(angebote).findById(ANGEBOT);
    verifyNoMoreInteractions(angebote);
  }

  @Test
  void aendere_givenGueltigBisOnTheAngebotsdatum_thenSavesItAndKeepsTheNummer() {
    // Given — ein Angebot mit vergebener Nummer
    angebotIst(gespeichert(ZWEITER_NOVEMBER, "AN-2026-0001", null));

    // When — derselbe Tag liegt nicht vor dem Angebotsdatum
    final Angebot geaendert = aendere(mitDaten(ZWEITER_NOVEMBER, ZWEITER_NOVEMBER));

    // Then — „Gueltig bis" steht, die Nummer bleibt (E3)
    assertThat(geaendert.gueltigBis()).isEqualTo(ZWEITER_NOVEMBER);
    assertThat(geaendert.angebotsnummer()).isEqualTo("AN-2026-0001");
  }

  @Test
  void aendere_givenNoGueltigBis_thenClearsIt() {
    // Given — #504, Kriterium 9: „Gueltig bis" laesst sich wieder leeren.
    angebotIst(gespeichert(ZWEITER_NOVEMBER, null, LocalDate.of(2026, 12, 1)));

    // When
    final Angebot geaendert = aendere(mitDaten(ZWEITER_NOVEMBER, null));

    // Then
    assertThat(geaendert.gueltigBis()).isNull();
  }

  @Test
  void aendere_givenAStornoedAngebotAndGueltigBisBeforeTheDate_thenTheStornoComesFirst() {
    // Given — #504, Kriterium 11: Am stornierten Angebot ist „Gueltig bis" gesperrt wie der Titel.
    angebotIst(gespeichert(ZWEITER_NOVEMBER, null, null).storniert(null, JETZT));

    // When / Then
    assertThatThrownBy(
            () -> useCase.aendere(ANGEBOT, mitDaten(ZWEITER_NOVEMBER, LocalDate.of(2026, 11, 1))))
        .isInstanceOf(AngebotStorniert.class);
  }

  @Test
  void gueltigBisVorAngebotsdatum_thenCarriesTheSentenceOfTheMask() {
    // When / Then — der Satz, den die Maske am Feld zeigt.
    assertThat(GueltigBisVorAngebotsdatum.MELDUNG)
        .isEqualTo("„Gültig bis“ darf nicht vor dem Angebotsdatum liegen.");
  }
}
