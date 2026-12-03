package org.mwolff.fbcrm.angebot.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.Column;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.Angebotsposition;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.common.Abrechnungsmodus;
import org.mwolff.fbcrm.common.Einheit;
import org.springframework.data.jpa.repository.Query;

/**
 * Die Uebersetzung zwischen Angebot und Zeilen — in beide Richtungen.
 *
 * <p>Der Adapter steht hier gegen gemockte Spring-Data-Repositories, damit die Abbildung selbst
 * geprueft ist und nicht nur ihr Zusammenspiel mit der Datenbank ({@code AngebotPersistenceIT}).
 * Gegenstand ist vor allem: Die Plaetze der Positionen entstehen lueckenlos ab 1 aus der
 * Reihenfolge der Liste (E24), und der Status geht unveraendert hin und zurueck.
 *
 * <p><b>Dazu das Fortschreiben der Positionszeilen</b> (Plan #169, E2): Eine eingereichte Position
 * mit bekannter Kennung uebernimmt den neuen Stand in ihrer Zeile, eine ohne Kennung wird
 * eingefuegt, und die Zeilen des Angebots, die die neue Liste nicht mehr nennt, werden geloescht.
 * Eine Kennung ausserhalb der Zeilen dieses Angebots ist hier ein Programmierfehler und wirft; die
 * fachliche Abweisung mit 422 liegt im Anwendungsfall und laeuft vorher.
 */
@ExtendWith(MockitoExtension.class)
class JpaAngebotRepositoryTest {

  private static final LocalDate ANGEBOTSDATUM = LocalDate.of(2026, 9, 20);
  private static final Instant ANGELEGT = Instant.parse("2026-09-20T08:00:00Z");
  private static final Instant GEAENDERT = Instant.parse("2026-09-27T10:30:00Z");
  private static final String TITEL = "Website-Relaunch";
  private static final String BESCHREIBUNG = "Neugestaltung der Website";

  /** Eine vergebene Angebotsnummer (Plan #578, E2). */
  private static final String NUMMER = "AN-2026-0001";

  /** Ein „Gueltig bis" dreissig Tage nach dem Angebotsdatum. */
  private static final LocalDate GUELTIG_BIS = ANGEBOTSDATUM.plusDays(30);

  /**
   * Das Leistungsjahr der ersten Position — bewusst nicht das Jahr des Angebotsdatums: Die Spalte
   * soll ihren eigenen Wert tragen und nicht zufaellig mit dem Datum uebereinstimmen (#302,
   * Kriterium 4).
   */
  private static final Year LEISTUNGSJAHR = Year.of(2027);

  private static final Angebotsposition KONZEPTION =
      new Angebotsposition(
          null,
          "Konzeption",
          Abrechnungsmodus.AUFWAND,
          new BigDecimal("2.50"),
          Einheit.PERSONENTAG,
          new BigDecimal("1000.01"),
          LEISTUNGSJAHR,
          null);

  private static final Angebotsposition SCHULUNG =
      new Angebotsposition(
          null,
          "Schulungstag",
          Abrechnungsmodus.FESTPREIS,
          BigDecimal.ONE,
          Einheit.PAUSCHAL,
          new BigDecimal("1200.00"),
          Year.of(2026),
          null);

  /** Dieselbe Position wie {@link #KONZEPTION}, umbenannt — fuer das Fortschreiben einer Zeile. */
  private static final Angebotsposition UMBENANNT =
      new Angebotsposition(
          null,
          "Entwurf",
          Abrechnungsmodus.AUFWAND,
          new BigDecimal("2.50"),
          Einheit.PERSONENTAG,
          new BigDecimal("1000.01"),
          Year.of(2026),
          null);

  @Mock private SpringDataAngebotRepository angebote;

  @Mock private SpringDataAngebotPositionRepository positionen;

  @Captor private ArgumentCaptor<AngebotEntity> gespeicherte;

  @Captor private ArgumentCaptor<List<AngebotPositionEntity>> gespeichertePositionen;

  @Captor private ArgumentCaptor<Collection<AngebotPositionEntity>> geloeschtePositionen;

  @InjectMocks private JpaAngebotRepository repository;

  private static Angebot angebot(final List<Angebotsposition> positionen) {
    return angebot(positionen, Angebotsstatus.BESTELLT);
  }

  private static Angebot angebot(
      final List<Angebotsposition> positionen, final Angebotsstatus status) {
    return angebot(11L, positionen, status);
  }

  private static Angebot angebot(
      final long id, final List<Angebotsposition> positionen, final Angebotsstatus status) {
    return new Angebot(
        id,
        3L,
        8L,
        status.intern(),
        status,
        false,
        null,
        ANGEBOTSDATUM,
        TITEL,
        BESCHREIBUNG,
        positionen,
        ANGELEGT,
        GEAENDERT,
        0L,
        null);
  }

  /** Dasselbe Angebot mit einem anderen Titel — {@code null} fuer ein Angebot von vor #316. */
  private static Angebot mitTitel(final Angebot angebot, final @Nullable String titel) {
    return new Angebot(
        angebot.id(),
        angebot.firmaId(),
        angebot.ansprechpartnerId(),
        angebot.intern(),
        angebot.status(),
        angebot.storniert(),
        angebot.stornoGrund(),
        angebot.angebotDatum(),
        titel,
        angebot.beschreibung(),
        angebot.positionen(),
        angebot.createdAt(),
        angebot.updatedAt(),
        0L,
        null);
  }

  private static Angebotsposition mitKennung(
      final Angebotsposition position, final @Nullable Long id) {
    return new Angebotsposition(
        id,
        position.bezeichnung(),
        position.abrechnungsmodus(),
        position.menge(),
        position.einheit(),
        position.einzelpreis(),
        position.leistungsjahr(),
        position.leistungsmonat());
  }

  private static Angebotsposition mitJahr(final Angebotsposition position, final Year jahr) {
    return new Angebotsposition(
        position.id(),
        position.bezeichnung(),
        position.abrechnungsmodus(),
        position.menge(),
        position.einheit(),
        position.einzelpreis(),
        jahr,
        position.leistungsmonat());
  }

  private static Angebotsposition mitMonat(
      final Angebotsposition position, final @Nullable Month monat) {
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

  private static AngebotEntity zeile() {
    return zeile(11L);
  }

  private static AngebotEntity zeile(final long id) {
    return zeile(id, Angebotsstatus.BESTELLT);
  }

  /* Die Positionen gehoeren nicht zur Zeile; sie liegen in eigenen Zeilen. */
  private static AngebotEntity zeile(final long id, final Angebotsstatus status) {
    return AngebotEntity.aus(angebot(id, List.of(), status));
  }

  private static AngebotPositionEntity positionszeile(
      final short platz, final Angebotsposition position) {
    return positionszeile(11L, platz, position);
  }

  private static AngebotPositionEntity positionszeile(
      final long angebotId, final short platz, final Angebotsposition position) {
    return AngebotPositionEntity.aus(position, angebotId, platz);
  }

  /**
   * Das Angebot wird geschrieben, und das Angebot hat noch keine Positionszeile.
   *
   * <p>{@code saveAll} gibt die uebergebenen Zeilen zurueck: Der Adapter uebersetzt sie danach
   * zurueck, und genau diese Uebersetzung ist hier der Gegenstand.
   */
  private void erwarteSchreibenDerZeile(final AngebotEntity zeile) {
    erwarteSchreibenDerZeile(zeile, List.of());
  }

  /** Dasselbe, aber das Angebot traegt die genannten Positionszeilen schon. */
  private void erwarteSchreibenDerZeile(
      final AngebotEntity zeile, final List<AngebotPositionEntity> vorhandene) {
    when(angebote.saveAndFlush(any(AngebotEntity.class))).thenReturn(zeile);
    when(positionen.findByAngebot(11L)).thenReturn(vorhandene);
    when(positionen.saveAll(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
  }

  /** Dasselbe Angebot auf Stand 4, zuletzt geaendert von Konto 30 (Plan #415, E1, E14). */
  private static Angebot aufStand(final Angebot angebot) {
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
            angebot.updatedAt(),
            4L,
            null)
        .durch(30L);
  }

  @Test
  void save_thenWritesTheStandAndTheUrheberIntoTheRow() {
    // Given — E1: Der Stand reist mit in die Zeile; nur so erkennt Hibernate eine Zeile, die auf
    // einem alten Stand beruht.
    erwarteSchreibenDerZeile(zeile());

    // When
    repository.save(aufStand(angebot(List.of(KONZEPTION))));

    // Then
    verify(angebote).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getVersion()).isEqualTo(4L),
            zeile -> assertThat(zeile.getGeaendertVon()).isEqualTo(30L));
  }

  @Test
  void findById_thenTranslatesTheStandAndTheUrheberBack() {
    // Given — E2: Die Leseantwort gibt den Stand heraus, den die Maske wieder vorlegt.
    when(angebote.findById(11L))
        .thenReturn(Optional.of(AngebotEntity.aus(aufStand(angebot(List.of())))));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When
    final Optional<Angebot> gefunden = repository.findById(11L);

    // Then
    assertThat(gefunden)
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.version()).isEqualTo(4L);
              assertThat(angebot.geaendertVon()).isEqualTo(30L);
            });
  }

  @Test
  void findByIdMitSperre_thenReadsTheLockedRowWithItsPositions() {
    // Given — der Lesepfad des Stellens einer Rechnung (Plan #415, E10): dieselbe Abbildung, nur
    // mit Sperre auf der Zeile.
    when(angebote.sperreUndLies(11L))
        .thenReturn(Optional.of(AngebotEntity.aus(aufStand(angebot(List.of())))));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findByIdMitSperre(11L))
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.requireId()).isEqualTo(11L);
              assertThat(angebot.version()).isEqualTo(4L);
            });
    verify(angebote, never()).findById(anyLong());
  }

  @Test
  void findByIdMitSperre_givenAnUnknownId_thenEmpty() {
    // Given
    when(angebote.sperreUndLies(11L)).thenReturn(Optional.empty());

    // When / Then — keine zweite Abfrage nach Positionen eines Angebots, das es nicht gibt.
    assertThat(repository.findByIdMitSperre(11L)).isEmpty();
    verify(positionen, never()).findByAngebot(anyLong());
  }

  @Test
  void save_thenWritesEveryFieldIntoTheRow() {
    // Given
    erwarteSchreibenDerZeile(zeile());

    // When
    repository.save(angebot(List.of(KONZEPTION)));

    // Then
    verify(angebote).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getId()).isEqualTo(11L),
            zeile -> assertThat(zeile.getFirmaId()).isEqualTo(3L),
            zeile -> assertThat(zeile.getAnsprechpartnerId()).isEqualTo(8L),
            zeile -> assertThat(zeile.isIntern()).isFalse(),
            zeile -> assertThat(zeile.getStatus()).isEqualTo(Angebotsstatus.BESTELLT),
            zeile -> assertThat(zeile.getAngebotDatum()).isEqualTo(ANGEBOTSDATUM),
            zeile -> assertThat(zeile.getTitel()).isEqualTo(TITEL),
            zeile -> assertThat(zeile.getBeschreibung()).isEqualTo(BESCHREIBUNG),
            zeile -> assertThat(zeile.getCreatedAt()).isEqualTo(ANGELEGT),
            zeile -> assertThat(zeile.getUpdatedAt()).isEqualTo(GEAENDERT));
  }

  @Test
  void save_thenNumbersThePositionsFromOneInTheOrderOfTheList() {
    // Given — E24: die Reihenfolge der Liste ist die Reihenfolge im Bestand.
    erwarteSchreibenDerZeile(zeile());

    // When
    repository.save(angebot(List.of(SCHULUNG, KONZEPTION)));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .extracting(
            AngebotPositionEntity::getPosition,
            AngebotPositionEntity::getBezeichnung,
            AngebotPositionEntity::getAngebotId)
        .containsExactly(
            tuple((short) 1, "Schulungstag", 11L), tuple((short) 2, "Konzeption", 11L));
  }

  @Test
  void save_thenWritesEveryFieldOfAPositionIntoItsRow() {
    // Given
    erwarteSchreibenDerZeile(zeile());

    // When
    repository.save(angebot(List.of(KONZEPTION)));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .singleElement()
        .satisfies(
            zeile -> assertThat(zeile.getId()).isNull(),
            zeile -> assertThat(zeile.getBezeichnung()).isEqualTo("Konzeption"),
            zeile -> assertThat(zeile.getAbrechnungsmodus()).isEqualTo(Abrechnungsmodus.AUFWAND),
            zeile -> assertThat(zeile.getMenge()).isEqualTo(new BigDecimal("2.50")),
            zeile -> assertThat(zeile.getEinheit()).isEqualTo(Einheit.PERSONENTAG),
            zeile -> assertThat(zeile.getEinzelpreis()).isEqualTo(new BigDecimal("1000.01")),
            zeile -> assertThat(zeile.getLeistungsjahr()).isEqualTo((short) 2027));
  }

  @Test
  void save_givenAPositionWithAKnownId_thenCarriesItsNewLeistungsjahrOn() {
    // Given — #302, Kriterium 4: das Jahr der Leistung ist an jeder Position aenderbar, und die
    // vorhandene Zeile uebernimmt es wie jede andere Angabe.
    final AngebotPositionEntity vorhandene = positionszeile((short) 1, mitKennung(KONZEPTION, 71L));
    erwarteSchreibenDerZeile(zeile(), List.of(vorhandene));

    // When
    repository.save(angebot(List.of(mitJahr(mitKennung(KONZEPTION, 71L), Year.of(2028)))));

    // Then
    assertThat(vorhandene.getLeistungsjahr()).isEqualTo((short) 2028);
  }

  @Test
  void save_thenWritesTheLeistungsmonatAsItsNumber() {
    // Given — #483, Kriterium 1: der Februar als 2, wie in
    // V40__angebot_position_leistungsmonat.sql.
    erwarteSchreibenDerZeile(zeile());

    // When
    repository.save(angebot(List.of(mitMonat(KONZEPTION, Month.FEBRUARY))));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .singleElement()
        .satisfies(zeile -> assertThat(zeile.getLeistungsmonat()).isEqualTo((short) 2));
  }

  @Test
  void save_givenAPositionWithoutMonth_thenWritesNull() {
    // Given — #483, Kriterium 2: „ohne Monat" ist NULL in der Spalte.
    erwarteSchreibenDerZeile(zeile());

    // When
    repository.save(angebot(List.of(KONZEPTION)));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .singleElement()
        .satisfies(zeile -> assertThat(zeile.getLeistungsmonat()).isNull());
  }

  @Test
  void save_givenAPositionWithAKnownId_thenCarriesItsNewLeistungsmonatOn() {
    // Given — die vorhandene Zeile uebernimmt den Monat wie jede andere Angabe.
    final AngebotPositionEntity vorhandene = positionszeile((short) 1, mitKennung(KONZEPTION, 71L));
    erwarteSchreibenDerZeile(zeile(), List.of(vorhandene));

    // When
    repository.save(angebot(List.of(mitMonat(mitKennung(KONZEPTION, 71L), Month.MARCH))));

    // Then
    assertThat(vorhandene.getLeistungsmonat()).isEqualTo((short) 3);
  }

  @Test
  void save_givenAPositionWithAKnownIdAndNoMonthAnymore_thenClearsTheLeistungsmonat() {
    // Given — #483, Kriterium 2: Ein gewaehlter Monat laesst sich auf „ohne Monat" zuruecksetzen.
    final AngebotPositionEntity vorhandene =
        positionszeile((short) 1, mitMonat(mitKennung(KONZEPTION, 71L), Month.MARCH));
    erwarteSchreibenDerZeile(zeile(), List.of(vorhandene));

    // When
    repository.save(angebot(List.of(mitKennung(KONZEPTION, 71L))));

    // Then
    assertThat(vorhandene.getLeistungsmonat()).isNull();
  }

  @Test
  void findById_thenReadsTheLeistungsmonatOfAPositionAsMonth() {
    // Given — die Spalte ist ein smallint; am Fachobjekt steht der Monat als Month (Plan #484, A2).
    when(angebote.findById(11L)).thenReturn(Optional.of(zeile()));
    when(positionen.findByAngebot(11L))
        .thenReturn(
            List.of(
                positionszeile((short) 1, mitMonat(mitKennung(KONZEPTION, 71L), Month.FEBRUARY)),
                positionszeile((short) 2, mitKennung(SCHULUNG, 72L))));

    // When
    final Optional<Angebot> gefunden = repository.findById(11L);

    // Then — NULL bleibt „ohne Monat".
    assertThat(gefunden)
        .hasValueSatisfying(
            angebot ->
                assertThat(angebot.positionen())
                    .extracting(Angebotsposition::leistungsmonat)
                    .containsExactly(Month.FEBRUARY, null));
  }

  @Test
  void save_givenAPositionWithAKnownId_thenCarriesItsRowOnInsteadOfReplacingIt() {
    // Given — Plan #169, E2: die Zeile bleibt dieselbe und uebernimmt den neuen Stand.
    final AngebotPositionEntity vorhandene = positionszeile((short) 1, mitKennung(KONZEPTION, 71L));
    erwarteSchreibenDerZeile(zeile(), List.of(vorhandene));

    // When — dieselbe Position, umbenannt und auf den zweiten Platz gestellt.
    repository.save(angebot(List.of(SCHULUNG, mitKennung(UMBENANNT, 71L))));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .extracting(
            AngebotPositionEntity::getId,
            AngebotPositionEntity::getPosition,
            AngebotPositionEntity::getBezeichnung)
        .containsExactly(tuple(null, (short) 1, "Schulungstag"), tuple(71L, (short) 2, "Entwurf"));
    // Die vorhandene Zeile selbst ist fortgeschrieben und nicht durch eine neue ersetzt.
    assertThat(vorhandene.getPosition()).isEqualTo((short) 2);
    assertThat(vorhandene.getBezeichnung()).isEqualTo("Entwurf");
  }

  @Test
  void save_thenDeletesOnlyTheRowsTheNewListNoLongerNames() {
    // Given — die Positionen sind Teil des Angebots: Was die neue Liste nicht nennt, faellt weg.
    final AngebotPositionEntity bleibt = positionszeile((short) 1, mitKennung(KONZEPTION, 71L));
    final AngebotPositionEntity faelltWeg = positionszeile((short) 2, mitKennung(SCHULUNG, 72L));
    erwarteSchreibenDerZeile(zeile(), List.of(bleibt, faelltWeg));

    // When
    repository.save(angebot(List.of(mitKennung(KONZEPTION, 71L))));

    // Then
    verify(positionen).deleteAll(geloeschtePositionen.capture());
    assertThat(geloeschtePositionen.getValue()).containsExactly(faelltWeg);
  }

  @Test
  void save_givenAnIdOutsideTheRowsOfTheAngebot_thenThrowsAndWritesNoPositionRow() {
    // Given — nach der Pruefung im Anwendungsfall ist das ein Programmierfehler, kein
    // Eingabefehler.
    when(angebote.saveAndFlush(any(AngebotEntity.class))).thenReturn(zeile());
    when(positionen.findByAngebot(11L))
        .thenReturn(List.of(positionszeile((short) 1, mitKennung(KONZEPTION, 71L))));

    final Angebot fremdeKennung = angebot(List.of(mitKennung(SCHULUNG, 4711L)));

    // When / Then
    assertThatThrownBy(() -> repository.save(fremdeKennung))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("4711");
    verify(positionen, never()).saveAll(any());
    verify(positionen, never()).deleteAll(any());
  }

  @Test
  void save_givenNoPositions_thenWritesNoPositionRowAndDeletesTheOldOnes() {
    // Given
    final AngebotPositionEntity vorhandene = positionszeile((short) 1, mitKennung(KONZEPTION, 71L));
    erwarteSchreibenDerZeile(zeile(), List.of(vorhandene));

    // When
    repository.save(angebot(List.of()));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue()).isEmpty();
    verify(positionen).deleteAll(geloeschtePositionen.capture());
    assertThat(geloeschtePositionen.getValue()).containsExactly(vorhandene);
  }

  @Test
  void save_thenReturnsTheOfferWithTheGeneratedIdAndItsPositions() {
    // Given
    erwarteSchreibenDerZeile(zeile());

    // When
    final Angebot gesichert = repository.save(angebot(List.of(SCHULUNG, KONZEPTION)));

    // Then
    assertThat(gesichert)
        .satisfies(
            angebot -> assertThat(angebot.id()).isEqualTo(11L),
            angebot -> assertThat(angebot.positionen()).containsExactly(SCHULUNG, KONZEPTION));
  }

  @Test
  void findById_thenTranslatesTheRowAndItsPositions() {
    // Given
    when(angebote.findById(11L)).thenReturn(Optional.of(zeile()));
    when(positionen.findByAngebot(11L))
        .thenReturn(List.of(positionszeile((short) 1, mitKennung(KONZEPTION, 71L))));

    // When
    final Optional<Angebot> gefunden = repository.findById(11L);

    // Then — die Kennung der Zeile steht danach an der Position (Plan #169, E2).
    assertThat(gefunden).contains(angebot(List.of(mitKennung(KONZEPTION, 71L))));
  }

  @Test
  void findById_thenReadsTheLeistungsjahrOfAPositionAsYear() {
    // Given — die Spalte ist ein smallint; am Fachobjekt steht das Jahr als Year (E9).
    when(angebote.findById(11L)).thenReturn(Optional.of(zeile()));
    when(positionen.findByAngebot(11L))
        .thenReturn(List.of(positionszeile((short) 1, mitKennung(KONZEPTION, 71L))));

    // When
    final Optional<Angebot> gefunden = repository.findById(11L);

    // Then
    assertThat(gefunden)
        .hasValueSatisfying(
            angebot ->
                assertThat(angebot.positionen())
                    .extracting(Angebotsposition::leistungsjahr)
                    .containsExactly(Year.of(2027)));
  }

  @Test
  void save_givenAnInternalAngebot_thenWritesTheFlagAndTheInternalStatus() {
    // Given — Issue #226: die Art geht als eigene Spalte in die Zeile.
    erwarteSchreibenDerZeile(zeile(11L, Angebotsstatus.LAEUFT));

    // When
    repository.save(angebot(List.of(KONZEPTION), Angebotsstatus.LAEUFT));

    // Then
    verify(angebote).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.isIntern()).isTrue(),
            zeile -> assertThat(zeile.getStatus()).isEqualTo(Angebotsstatus.LAEUFT));
  }

  @Test
  void findById_givenAnInternalRow_thenTranslatesTheFlagAndTheStatusBack() {
    // Given
    when(angebote.findById(11L)).thenReturn(Optional.of(zeile(11L, Angebotsstatus.LAEUFT)));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When
    final Optional<Angebot> gefunden = repository.findById(11L);

    // Then
    assertThat(gefunden)
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.intern()).isTrue();
              assertThat(angebot.status()).isEqualTo(Angebotsstatus.LAEUFT);
            });
  }

  @Test
  void findById_givenARowOfACustomerOffer_thenTheFlagStaysUnset() {
    // Given
    when(angebote.findById(11L)).thenReturn(Optional.of(zeile()));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When
    final Optional<Angebot> gefunden = repository.findById(11L);

    // Then
    assertThat(gefunden).hasValueSatisfying(angebot -> assertThat(angebot.intern()).isFalse());
  }

  @Test
  void findById_thenKeepsTheOrderOfThePositionsAsRead() {
    // Given — gelesen wird nach Platz, und genau diese Folge steht danach am Angebot (E24).
    when(angebote.findById(11L)).thenReturn(Optional.of(zeile()));
    when(positionen.findByAngebot(11L))
        .thenReturn(
            List.of(positionszeile((short) 1, SCHULUNG), positionszeile((short) 2, KONZEPTION)));

    // When
    final Optional<Angebot> gefunden = repository.findById(11L);

    // Then
    assertThat(gefunden)
        .hasValueSatisfying(
            angebot -> assertThat(angebot.positionen()).containsExactly(SCHULUNG, KONZEPTION));
  }

  @Test
  void findById_givenAnUnknownId_thenEmpty() {
    // Given
    when(angebote.findById(11L)).thenReturn(Optional.empty());

    // When
    final Optional<Angebot> gefunden = repository.findById(11L);

    // Then
    assertThat(gefunden).isEmpty();
    verify(positionen, never()).findByAngebot(anyLong());
  }

  @Test
  void findByFirma_thenLoadsThePositionsOfEveryOfferInOneQuery() {
    // Given — E20: ein findByAngebot je Zeile waere die bekannte Abfrage-Lawine.
    when(angebote.findByFirma(3L)).thenReturn(List.of(zeile(11L), zeile(12L)));
    when(positionen.findByAngebote(List.of(11L, 12L)))
        .thenReturn(
            List.of(
                positionszeile(11L, (short) 1, SCHULUNG),
                positionszeile(11L, (short) 2, KONZEPTION),
                positionszeile(12L, (short) 1, KONZEPTION)));

    // When
    final List<Angebot> gefunden = repository.findByFirma(3L);

    // Then
    assertThat(gefunden)
        .extracting(Angebot::id, Angebot::positionen)
        .containsExactly(
            tuple(11L, List.of(SCHULUNG, KONZEPTION)), tuple(12L, List.of(KONZEPTION)));
    verify(positionen, never()).findByAngebot(anyLong());
  }

  @Test
  void findByFirma_givenAnOfferWithoutPositions_thenTranslatesItWithAnEmptyList() {
    // Given — ein frisch angelegtes Angebot hat noch keine Position.
    when(angebote.findByFirma(3L)).thenReturn(List.of(zeile(11L)));
    when(positionen.findByAngebote(List.of(11L))).thenReturn(List.of());

    // When
    final List<Angebot> gefunden = repository.findByFirma(3L);

    // Then
    assertThat(gefunden).singleElement().satisfies(a -> assertThat(a.positionen()).isEmpty());
  }

  @Test
  void findByFirma_givenAFirmaWithoutOffers_thenAsksNothingMore() {
    // Given — eine Abfrage mit leerer IN-Liste waere kein gueltiges SQL.
    when(angebote.findByFirma(3L)).thenReturn(List.of());

    // When
    final List<Angebot> gefunden = repository.findByFirma(3L);

    // Then
    assertThat(gefunden).isEmpty();
    verify(positionen, never()).findByAngebote(any());
  }

  @Test
  void findAlle_withoutAStatus_thenReadsEveryRowWithItsPositionsInOneQuery() {
    // Given
    when(angebote.findAll()).thenReturn(List.of(zeile(11L), zeile(12L)));
    when(positionen.findByAngebote(List.of(11L, 12L)))
        .thenReturn(
            List.of(
                positionszeile(11L, (short) 1, KONZEPTION),
                positionszeile(12L, (short) 1, SCHULUNG)));

    // When
    final List<Angebot> gefunden = repository.findAlle(Optional.empty());

    // Then
    assertThat(gefunden)
        .extracting(Angebot::id, Angebot::positionen)
        .containsExactly(tuple(11L, List.of(KONZEPTION)), tuple(12L, List.of(SCHULUNG)));
    verify(angebote, never()).findByStatus(any());
    verify(positionen, never()).findByAngebot(anyLong());
  }

  @Test
  void findAlle_withAStatus_thenAsksOnlyForThatStatus() {
    // Given
    when(angebote.findByStatus(Angebotsstatus.BESTELLT)).thenReturn(List.of(zeile(11L)));
    when(positionen.findByAngebote(List.of(11L))).thenReturn(List.of());

    // When
    final List<Angebot> gefunden = repository.findAlle(Optional.of(Angebotsstatus.BESTELLT));

    // Then
    assertThat(gefunden).extracting(Angebot::id).containsExactly(11L);
    verify(angebote, never()).findAll();
  }

  @Test
  void findAllById_thenReadsEveryRowWithItsPositionsInOneQuery() {
    // Given — Plan #568, E15: die Namen der Startseite in einem Zug, keine Anfrage je Zeile.
    when(angebote.findAllById(List.of(11L, 12L))).thenReturn(List.of(zeile(11L), zeile(12L)));
    when(positionen.findByAngebote(List.of(11L, 12L)))
        .thenReturn(
            List.of(
                positionszeile(11L, (short) 1, KONZEPTION),
                positionszeile(12L, (short) 1, SCHULUNG)));

    // When
    final List<Angebot> gefunden = repository.findAllById(List.of(11L, 12L));

    // Then
    assertThat(gefunden)
        .extracting(Angebot::id, Angebot::positionen)
        .containsExactly(tuple(11L, List.of(KONZEPTION)), tuple(12L, List.of(SCHULUNG)));
    verify(angebote, never()).findById(anyLong());
    verify(positionen, never()).findByAngebot(anyLong());
  }

  @Test
  void findAllById_givenAnUnknownId_thenItIsMissing() {
    // Given — eine unbekannte Kennung fehlt einfach, statt zu werfen.
    when(angebote.findAllById(List.of(11L, 99L))).thenReturn(List.of(zeile(11L)));
    when(positionen.findByAngebote(List.of(11L))).thenReturn(List.of());

    // When
    final List<Angebot> gefunden = repository.findAllById(List.of(11L, 99L));

    // Then
    assertThat(gefunden).extracting(Angebot::id).containsExactly(11L);
  }

  @Test
  void findAllById_givenNoIds_thenAsksNothing() {
    // When — eine Abfrage mit leerer IN-Liste waere kein gueltiges SQL.
    final List<Angebot> gefunden = repository.findAllById(List.of());

    // Then
    assertThat(gefunden).isEmpty();
    verify(angebote, never()).findAllById(any());
    verify(positionen, never()).findByAngebote(any());
  }

  /**
   * Jedes Feld des Angebots kommt ueber {@link AngebotEntity#aus} an seiner Spalte an (Issue #241).
   *
   * <p>Gegenstand ist die Abbildung selbst und nicht der Weg durch den Adapter: Seit die Zeile sich
   * aus dem Fachobjekt bildet, waere eine vertauschte oder vergessene Zuweisung nur hier zu sehen.
   */
  @Test
  void angebotszeile_thenCarriesEveryFieldOfTheAngebot() {
    // Given
    final Angebot angebot = angebot(List.of(KONZEPTION));

    // When
    final AngebotEntity zeile = AngebotEntity.aus(angebot);

    // Then
    assertThat(zeile)
        .satisfies(
            gelesen -> assertThat(gelesen.getId()).isEqualTo(11L),
            gelesen -> assertThat(gelesen.getFirmaId()).isEqualTo(3L),
            gelesen -> assertThat(gelesen.getAnsprechpartnerId()).isEqualTo(8L),
            gelesen -> assertThat(gelesen.isIntern()).isEqualTo(Angebotsstatus.BESTELLT.intern()),
            gelesen -> assertThat(gelesen.getStatus()).isEqualTo(Angebotsstatus.BESTELLT),
            gelesen -> assertThat(gelesen.getAngebotDatum()).isEqualTo(ANGEBOTSDATUM),
            gelesen -> assertThat(gelesen.getTitel()).isEqualTo(TITEL),
            gelesen -> assertThat(gelesen.getBeschreibung()).isEqualTo(BESCHREIBUNG),
            gelesen -> assertThat(gelesen.getCreatedAt()).isEqualTo(ANGELEGT),
            gelesen -> assertThat(gelesen.getUpdatedAt()).isEqualTo(GEAENDERT));
  }

  /** Dasselbe fuer die Positionszeile — samt Angebot und Platz, die nicht am Fachobjekt stehen. */
  @Test
  void positionszeile_thenCarriesEveryFieldOfThePosition() {
    // Given — eine Position mit Kennung: Sie wandert mit, damit Hibernate die Zeile wiedererkennt.
    final Angebotsposition position = mitKennung(KONZEPTION, 42L);

    // When
    final AngebotPositionEntity zeile = AngebotPositionEntity.aus(position, 11L, (short) 4);

    // Then
    assertThat(zeile)
        .satisfies(
            gelesen -> assertThat(gelesen.getId()).isEqualTo(42L),
            gelesen -> assertThat(gelesen.getAngebotId()).isEqualTo(11L),
            gelesen -> assertThat(gelesen.getPosition()).isEqualTo((short) 4),
            gelesen -> assertThat(gelesen.getBezeichnung()).isEqualTo(position.bezeichnung()),
            gelesen ->
                assertThat(gelesen.getAbrechnungsmodus()).isEqualTo(position.abrechnungsmodus()),
            gelesen -> assertThat(gelesen.getMenge()).isEqualByComparingTo(position.menge()),
            gelesen -> assertThat(gelesen.getEinheit()).isEqualTo(position.einheit()),
            gelesen ->
                assertThat(gelesen.getEinzelpreis()).isEqualByComparingTo(position.einzelpreis()),
            gelesen ->
                assertThat(gelesen.getLeistungsjahr())
                    .isEqualTo((short) position.leistungsjahr().getValue()),
            gelesen -> assertThat(gelesen.getLeistungsmonat()).isNull());
  }

  @Test
  void save_givenAChangedTitle_thenWritesTheNewTitleIntoTheRow() {
    // Given — Issue #316: ein gespeichertes Angebot bekommt einen neuen Titel und wird
    // fortgeschrieben.
    erwarteSchreibenDerZeile(zeile());

    // When
    repository.save(mitTitel(angebot(List.of()), "Betreuung 2027"));

    // Then
    verify(angebote).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().getTitel()).isEqualTo("Betreuung 2027");
  }

  @Test
  void save_givenNoTitle_thenWritesNullIntoTheRow() {
    // Given — #314, Kriterium 4: ein Angebot von vor dem Titel bleibt ohne.
    erwarteSchreibenDerZeile(AngebotEntity.aus(mitTitel(angebot(List.of()), null)));

    // When
    final Angebot gesichert = repository.save(mitTitel(angebot(List.of()), null));

    // Then
    verify(angebote).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().getTitel()).isNull();
    assertThat(gesichert.titel()).isNull();
  }

  @Test
  void findById_thenReadsTheTitleBack() {
    // Given
    when(angebote.findById(11L)).thenReturn(Optional.of(zeile()));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(11L))
        .hasValueSatisfying(angebot -> assertThat(angebot.titel()).isEqualTo(TITEL));
  }

  @Test
  void findById_givenARowWithoutTitle_thenTheTitleStaysNull() {
    // Given
    when(angebote.findById(11L))
        .thenReturn(Optional.of(AngebotEntity.aus(mitTitel(angebot(List.of()), null))));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(11L))
        .hasValueSatisfying(angebot -> assertThat(angebot.titel()).isNull());
  }

  @Test
  void angebotszeile_givenAStornoedAngebot_thenCarriesTheFlagAndTheReason() {
    // Given — Issue #333: beide Werte gehen in ihre Spalten.
    final Angebot storniert = angebot(List.of()).storniert("Auftrag zurueckgezogen", GEAENDERT);

    // When
    final AngebotEntity zeile = AngebotEntity.aus(storniert);

    // Then
    assertThat(zeile)
        .satisfies(
            gelesen -> assertThat(gelesen.isStorniert()).isTrue(),
            gelesen -> assertThat(gelesen.getStornoGrund()).isEqualTo("Auftrag zurueckgezogen"),
            gelesen -> assertThat(gelesen.getStatus()).isEqualTo(Angebotsstatus.BESTELLT));
  }

  @Test
  void angebotszeile_givenAnAngebotWithoutStorno_thenTheFlagIsUnsetAndTheReasonAbsent() {
    // When
    final AngebotEntity zeile = AngebotEntity.aus(angebot(List.of()));

    // Then
    assertThat(zeile.isStorniert()).isFalse();
    assertThat(zeile.getStornoGrund()).isNull();
  }

  @Test
  void save_givenAStornoedAngebot_thenWritesTheFlagAndTheReasonIntoTheRow() {
    // Given
    final Angebot storniert = angebot(List.of()).storniert("Auftrag zurueckgezogen", GEAENDERT);
    erwarteSchreibenDerZeile(AngebotEntity.aus(storniert));

    // When
    final Angebot gesichert = repository.save(storniert);

    // Then — hin in die Zeile und zurueck in das Angebot, das der Adapter liefert.
    verify(angebote).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().isStorniert()).isTrue();
    assertThat(gespeicherte.getValue().getStornoGrund()).isEqualTo("Auftrag zurueckgezogen");
    assertThat(gesichert.storniert()).isTrue();
    assertThat(gesichert.stornoGrund()).isEqualTo("Auftrag zurueckgezogen");
  }

  @Test
  void findById_givenAStornoedRow_thenTranslatesTheFlagAndTheReasonBack() {
    // Given — kein Weg zurueck darf ein Storno stillschweigend verlieren.
    when(angebote.findById(11L))
        .thenReturn(
            Optional.of(
                AngebotEntity.aus(
                    angebot(List.of()).storniert("vom Kunden abgelehnt", GEAENDERT))));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(11L))
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.storniert()).isTrue();
              assertThat(angebot.stornoGrund()).isEqualTo("vom Kunden abgelehnt");
              assertThat(angebot.status()).isEqualTo(Angebotsstatus.BESTELLT);
            });
  }

  @Test
  void findById_givenARowWithoutStorno_thenTheFlagStaysUnsetAndTheReasonAbsent() {
    // Given
    when(angebote.findById(11L)).thenReturn(Optional.of(zeile()));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(11L))
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.storniert()).isFalse();
              assertThat(angebot.stornoGrund()).isNull();
            });
  }

  /*
   * Dasselbe Angebot mit Angebotsnummer und „Gueltig bis" (Plan #578, E2) — ueber den vollen
   * Konstruktor, den der Bestand beim Lesen nimmt.
   */
  private static Angebot mitDokumentangaben(
      final Angebot angebot, final @Nullable String nummer, final @Nullable LocalDate gueltigBis) {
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

  @Test
  void nummer_isMappedReadOnly() throws NoSuchFieldException {
    // When — Plan #578, E3: Die Spalte steht ausserhalb des Schutzes aus #411. Weder das Anlegen
    // noch das Speichern der Maske schreibt sie; das tut allein vergibNummer.
    final Column spalte =
        AngebotEntity.class.getDeclaredField("nummer").getAnnotation(Column.class);

    // Then
    assertThat(spalte)
        .satisfies(
            s -> assertThat(s.name()).isEqualTo("nummer"),
            s -> assertThat(s.insertable()).isFalse(),
            s -> assertThat(s.updatable()).isFalse());
  }

  @Test
  void vergibNummer_thenWritesOnlyTheNummerWithoutChangingTheStand() throws NoSuchMethodException {
    // Given — E3: ein natives UPDATE allein auf die Nummer, ohne version, updated_at und
    // geaendert_von; die offene Maske eines anderen bleibt damit speicherbar (#504, Kriterium 19).
    when(angebote.vergibNummer(11L, NUMMER)).thenReturn(1);

    // When
    final boolean vergeben = repository.vergibNummer(11L, NUMMER);

    // Then — die Nummer steht, und die Zeile wurde nicht als Ganzes geschrieben.
    assertThat(vergeben).isTrue();
    verify(angebote).vergibNummer(11L, NUMMER);
    verify(angebote, never()).saveAndFlush(any());
    final Query abfrage =
        SpringDataAngebotRepository.class
            .getDeclaredMethod("vergibNummer", long.class, String.class)
            .getAnnotation(Query.class);
    assertThat(abfrage.nativeQuery()).isTrue();
    assertThat(abfrage.value())
        .containsIgnoringWhitespaces("UPDATE angebot SET nummer = :nummer")
        .containsIgnoringWhitespaces("WHERE id = :id AND nummer IS NULL")
        .doesNotContainIgnoringCase("version")
        .doesNotContainIgnoringCase("updated_at")
        .doesNotContainIgnoringCase("geaendert_von");
  }

  @Test
  void vergibNummer_givenTheAngebotAlreadyCarriesANummer_thenNoEffect() {
    // Given — die Bedingung „nummer IS NULL" trifft keine Zeile: Ein Angebot behaelt seine Nummer
    // (#504, Kriterium 6).
    when(angebote.vergibNummer(11L, "AN-2026-0002")).thenReturn(0);

    // When / Then
    assertThat(repository.vergibNummer(11L, "AN-2026-0002")).isFalse();
    verify(angebote, never()).saveAndFlush(any());
  }

  @Test
  void save_afterVergibNummer_thenTheReturnedAngebotCarriesTheNummerAndTheColumnIsNotWritten() {
    // Given — E3: Das Angebot traegt die vergebene Nummer, die Maske speichert danach eine
    // Aenderung. Die Zeile antwortet, wie saveAndFlush sie zurueckgibt.
    when(angebote.vergibNummer(11L, NUMMER)).thenReturn(1);
    repository.vergibNummer(11L, NUMMER);
    when(angebote.saveAndFlush(any(AngebotEntity.class)))
        .thenAnswer(aufruf -> aufruf.getArgument(0));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());
    when(positionen.saveAll(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
    final Angebot geaendert =
        mitDokumentangaben(angebot(List.of(KONZEPTION)), NUMMER, null)
            .geaendert(
                ANGEBOTSDATUM, null, 8L, "Neuer Titel", null, List.of(KONZEPTION), GEAENDERT);

    // When
    final Angebot gespeichert = repository.save(geaendert);

    // Then — die Antwort traegt die Nummer, und geschrieben wurde sie nur ueber vergibNummer: Die
    // Spalte der Zeile ist nur lesend abgebildet (siehe nummer_isMappedReadOnly).
    assertThat(gespeichert.angebotsnummer()).isEqualTo(NUMMER);
    assertThat(gespeichert.titel()).isEqualTo("Neuer Titel");
    verify(angebote).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().getNummer()).isEqualTo(NUMMER);
    verify(angebote).vergibNummer(11L, NUMMER);
  }

  @Test
  void save_thenWritesGueltigBisAndReadsItBack() {
    // Given — E2: „Gueltig bis" ist eine gewoehnliche Spalte.
    when(angebote.saveAndFlush(any(AngebotEntity.class)))
        .thenAnswer(aufruf -> aufruf.getArgument(0));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());
    when(positionen.saveAll(any())).thenAnswer(aufruf -> aufruf.getArgument(0));

    // When
    final Angebot gespeichert =
        repository.save(mitDokumentangaben(angebot(List.of()), null, GUELTIG_BIS));

    // Then
    verify(angebote).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().getGueltigBis()).isEqualTo(GUELTIG_BIS);
    assertThat(gespeichert.gueltigBis()).isEqualTo(GUELTIG_BIS);
    assertThat(gespeichert.angebotsnummer()).isNull();
  }

  @Test
  void findById_thenTranslatesNummerAndGueltigBisBack() {
    // Given
    when(angebote.findById(11L))
        .thenReturn(
            Optional.of(
                AngebotEntity.aus(mitDokumentangaben(angebot(List.of()), NUMMER, GUELTIG_BIS))));
    when(positionen.findByAngebot(11L)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(11L))
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.angebotsnummer()).isEqualTo(NUMMER);
              assertThat(angebot.gueltigBis()).isEqualTo(GUELTIG_BIS);
            });
  }

  @Test
  void nummerVergeben_thenAsksRegardlessOfUpperAndLowerCase() throws NoSuchMethodException {
    // Given — wie bei der Rechnungsnummer sind „AN-1" und „an-1" dieselbe Nummer (E2); der
    // Vergleich laeuft ueber lower(nummer) wie der Index angebot_nummer_lower_key.
    when(angebote.nummerVergeben("an-2026-0001")).thenReturn(true);
    when(angebote.nummerVergeben("AN-2026-0099")).thenReturn(false);

    // When / Then
    assertThat(repository.nummerVergeben("an-2026-0001")).isTrue();
    assertThat(repository.nummerVergeben("AN-2026-0099")).isFalse();
    final Query abfrage =
        SpringDataAngebotRepository.class
            .getDeclaredMethod("nummerVergeben", String.class)
            .getAnnotation(Query.class);
    assertThat(abfrage.value()).containsIgnoringWhitespaces("lower(a.nummer) = lower(:nummer)");
  }
}
