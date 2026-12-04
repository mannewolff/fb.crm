package org.mwolff.fbcrm.rechnung.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungsposition;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Die Uebersetzung zwischen Rechnung und Zeilen — in beide Richtungen.
 *
 * <p>Der Adapter steht hier gegen gemockte Spring-Data-Schnittstellen, damit die Abbildung selbst
 * geprueft ist und nicht nur ihr Zusammenspiel mit der Datenbank ({@code RechnungPersistenceIT}).
 * Gegenstand ist vor allem: Die Plaetze der Positionen entstehen lueckenlos ab 1 aus der
 * Reihenfolge der Liste (E24), die Positionszeilen werden ueber ihre Angebotsposition
 * fortgeschrieben statt ersetzt, und die beiden Kopien gehen ueber ihre Einzelspalten hin und
 * unveraendert zurueck.
 */
@ExtendWith(MockitoExtension.class)
class JpaRechnungRepositoryTest {

  private static final long RECHNUNG_ID = 11L;
  private static final long ANGEBOT_ID = 3L;
  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 9, 30);
  private static final Instant ANGELEGT = Instant.parse("2026-09-30T08:00:00Z");
  private static final Instant GEAENDERT = Instant.parse("2026-10-01T09:15:00Z");
  private static final String ZEITRAUM = "September 2026";
  private static final BigDecimal NEUNZEHN = new BigDecimal("19.00");
  private static final long STORNO_ID = 12L;
  private static final LocalDate STORNODATUM = LocalDate.of(2026, 11, 30);
  private static final Instant STORNIERT_AM = Instant.parse("2026-11-30T10:00:00Z");

  private static final Rechnungsposition BERATUNG =
      new Rechnungsposition(
          7L, "Beratung", new BigDecimal("3.00"), Einheit.STUNDE, new BigDecimal("120.00"));

  private static final Rechnungsposition KONZEPTION =
      new Rechnungsposition(
          8L, "Konzeption", new BigDecimal("2.50"), Einheit.PERSONENTAG, new BigDecimal("999.00"));

  private static final Belegempfaenger EMPFAENGER =
      new Belegempfaenger(
          "Adler AG",
          new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Deutschland"),
          null,
          "DE");

  private static final Belegabsender ABSENDER =
      new Belegabsender(
          "Manfred Wolff",
          "Softwarearchitekt",
          new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
          "post@example.org",
          "0421 123456",
          "75/123/45678",
          "DE123456789",
          "DE02 1203 0000 0000 2020 51",
          "https://example.org",
          "DE02120300000000202051",
          "BYLADEM1001",
          "Manfred Wolff");

  @Mock private SpringDataRechnungRepository rechnungen;

  @Mock private SpringDataRechnungPositionRepository positionen;

  @Captor private ArgumentCaptor<RechnungEntity> gespeicherte;

  @Captor private ArgumentCaptor<List<RechnungPositionEntity>> gespeichertePositionen;

  @Captor private ArgumentCaptor<Collection<RechnungPositionEntity>> geloeschtePositionen;

  @InjectMocks private JpaRechnungRepository repository;

  private static Rechnung entwurf(final List<Rechnungsposition> positionen) {
    return entwurf(RECHNUNG_ID, positionen);
  }

  private static Rechnung entwurf(final long id, final List<Rechnungsposition> positionen) {
    return new Rechnung(
        id,
        ANGEBOT_ID,
        Rechnungszustand.ENTWURF,
        RECHNUNGSDATUM,
        ZEITRAUM,
        positionen,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  private static Rechnung gestellt(final List<Rechnungsposition> positionen) {
    return entwurf(positionen)
        .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GEAENDERT)
        .mitDokument("rechnung/11/abc.pdf");
  }

  private static RechnungEntity entwurfszeile() {
    return entwurfszeile(RECHNUNG_ID);
  }

  /* Die Positionen gehoeren nicht zur Zeile; sie liegen in eigenen Zeilen. */
  private static RechnungEntity entwurfszeile(final long id) {
    return RechnungEntity.aus(entwurf(id, List.of()));
  }

  private static RechnungPositionEntity positionszeile(
      final short platz, final Rechnungsposition position) {
    return positionszeile(RECHNUNG_ID, platz, position);
  }

  private static RechnungPositionEntity positionszeile(
      final long rechnungId, final short platz, final Rechnungsposition position) {
    return RechnungPositionEntity.aus(position, rechnungId, platz);
  }

  /**
   * Die Rechnung wird geschrieben, und sie hat noch keine Positionszeile.
   *
   * <p>{@code saveAll} gibt die uebergebenen Zeilen zurueck: Der Adapter uebersetzt sie danach
   * zurueck, und genau diese Uebersetzung ist hier der Gegenstand.
   */
  private void erwarteSchreibenDerZeile(final RechnungEntity zeile) {
    erwarteSchreibenDerZeile(zeile, List.of());
  }

  /** Dasselbe, aber die Rechnung traegt die genannten Positionszeilen schon. */
  private void erwarteSchreibenDerZeile(
      final RechnungEntity zeile, final List<RechnungPositionEntity> vorhandene) {
    when(rechnungen.save(any(RechnungEntity.class))).thenReturn(zeile);
    when(positionen.findByRechnung(RECHNUNG_ID)).thenReturn(vorhandene);
    when(positionen.saveAll(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
  }

  /* Ein Entwurf auf Stand 4, zuletzt geaendert von Konto 30 (Plan #415, E1, E14). */
  private static Rechnung aufStand(final List<Rechnungsposition> positionen) {
    final Rechnung entwurf = entwurf(positionen);
    return new Rechnung(
            entwurf.id(),
            entwurf.angebotId(),
            entwurf.zustand(),
            entwurf.rechnungDatum(),
            entwurf.leistungszeitraum(),
            entwurf.positionen(),
            entwurf.nummer(),
            entwurf.steuersatz(),
            entwurf.zahlungszielTage(),
            entwurf.gestelltAm(),
            entwurf.pdfSchluessel(),
            entwurf.empfaenger(),
            entwurf.absender(),
            entwurf.createdAt(),
            entwurf.updatedAt(),
            4L,
            null)
        .durch(30L);
  }

  @Test
  void save_thenWritesTheStandAndTheUrheberIntoTheRow() {
    // Given — E1: Der Stand reist mit in die Zeile; nur so erkennt Hibernate eine Zeile, die auf
    // einem alten Stand beruht.
    erwarteSchreibenDerZeile(entwurfszeile());

    // When
    repository.save(aufStand(List.of(BERATUNG)));

    // Then
    verify(rechnungen).save(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getVersion()).isEqualTo(4L),
            zeile -> assertThat(zeile.getGeaendertVon()).isEqualTo(30L));
  }

  @Test
  void findById_thenTranslatesTheStandAndTheUrheberBack() {
    // Given — E2: Die Leseantwort gibt den Stand heraus, den die Maske wieder vorlegt.
    when(rechnungen.findById(RECHNUNG_ID))
        .thenReturn(Optional.of(RechnungEntity.aus(aufStand(List.of()))));
    when(positionen.findByRechnung(RECHNUNG_ID)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(RECHNUNG_ID))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.version()).isEqualTo(4L);
              assertThat(rechnung.geaendertVon()).isEqualTo(30L);
            });
  }

  @Test
  void save_givenADraft_thenWritesEveryFieldIntoTheRow() {
    // Given
    erwarteSchreibenDerZeile(entwurfszeile());

    // When
    repository.save(entwurf(List.of(BERATUNG)));

    // Then
    verify(rechnungen).save(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getId()).isEqualTo(RECHNUNG_ID),
            zeile -> assertThat(zeile.getAngebotId()).isEqualTo(ANGEBOT_ID),
            zeile -> assertThat(zeile.getZustand()).isEqualTo(Rechnungszustand.ENTWURF),
            zeile -> assertThat(zeile.getRechnungDatum()).isEqualTo(RECHNUNGSDATUM),
            zeile -> assertThat(zeile.getLeistungszeitraum()).isEqualTo(ZEITRAUM),
            zeile -> assertThat(zeile.getNummer()).isNull(),
            zeile -> assertThat(zeile.getSteuersatz()).isNull(),
            zeile -> assertThat(zeile.getZahlungszielTage()).isNull(),
            zeile -> assertThat(zeile.getGestelltAm()).isNull(),
            zeile -> assertThat(zeile.getPdfSchluessel()).isNull(),
            zeile -> assertThat(zeile.getEmpfaenger()).isNull(),
            zeile -> assertThat(zeile.getAbsender()).isNull(),
            zeile -> assertThat(zeile.getCreatedAt()).isEqualTo(ANGELEGT),
            zeile -> assertThat(zeile.getUpdatedAt()).isEqualTo(ANGELEGT));
  }

  @Test
  void save_givenAnIssuedRechnung_thenWritesTheFrozenFieldsAndBothCopies() {
    // Given
    erwarteSchreibenDerZeile(entwurfszeile());

    // When
    repository.save(gestellt(List.of(BERATUNG)));

    // Then — die Kopien gehen ueber ihre Einzelspalten und kommen unveraendert zurueck.
    verify(rechnungen).save(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getZustand()).isEqualTo(Rechnungszustand.GESTELLT),
            zeile -> assertThat(zeile.getNummer()).isEqualTo("R26-0004"),
            zeile -> assertThat(zeile.getSteuersatz()).isEqualByComparingTo(NEUNZEHN),
            zeile -> assertThat(zeile.getZahlungszielTage()).isEqualTo(10),
            zeile -> assertThat(zeile.getGestelltAm()).isEqualTo(GEAENDERT),
            zeile -> assertThat(zeile.getPdfSchluessel()).isEqualTo("rechnung/11/abc.pdf"),
            zeile -> assertThat(zeile.getEmpfaenger()).isEqualTo(EMPFAENGER),
            zeile -> assertThat(zeile.getAbsender()).isEqualTo(ABSENDER));
  }

  @Test
  void save_thenNumbersThePositionsFromOneInTheOrderOfTheList() {
    // Given — E24: die Reihenfolge der Liste ist die Reihenfolge im Bestand.
    erwarteSchreibenDerZeile(entwurfszeile());

    // When
    repository.save(entwurf(List.of(KONZEPTION, BERATUNG)));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .extracting(
            RechnungPositionEntity::getPosition, RechnungPositionEntity::getAngebotPositionId)
        .containsExactly(tuple((short) 1, 8L), tuple((short) 2, 7L));
  }

  @Test
  void save_thenWritesEveryFieldOfAPositionRow() {
    // Given
    erwarteSchreibenDerZeile(entwurfszeile());

    // When
    repository.save(entwurf(List.of(BERATUNG)));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .singleElement()
        .satisfies(
            zeile -> assertThat(zeile.getRechnungId()).isEqualTo(RECHNUNG_ID),
            zeile -> assertThat(zeile.getAngebotPositionId()).isEqualTo(7L),
            zeile -> assertThat(zeile.getBezeichnung()).isEqualTo("Beratung"),
            zeile -> assertThat(zeile.getMenge()).isEqualByComparingTo("3.00"),
            zeile -> assertThat(zeile.getEinheit()).isEqualTo(Einheit.STUNDE),
            zeile -> assertThat(zeile.getEinzelpreis()).isEqualByComparingTo("120.00"));
  }

  @Test
  void save_givenAPositionOfAKnownAngebotsposition_thenCarriesItsRowForward() {
    // Given — die Zeile zur Angebotsposition 7 gibt es schon.
    final RechnungPositionEntity vorhanden = positionszeile((short) 2, BERATUNG);
    erwarteSchreibenDerZeile(entwurfszeile(), List.of(vorhanden));
    final Rechnungsposition weniger =
        new Rechnungsposition(
            7L, "Beratung gekuerzt", BigDecimal.ONE, Einheit.STUNDE, new BigDecimal("130.00"));

    // When
    repository.save(entwurf(List.of(weniger)));

    // Then — dieselbe Zeile, neuer Stand, neuer Platz; nichts wird geloescht.
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .singleElement()
        .satisfies(
            zeile -> assertThat(zeile).isSameAs(vorhanden),
            zeile -> assertThat(zeile.getPosition()).isEqualTo((short) 1),
            zeile -> assertThat(zeile.getBezeichnung()).isEqualTo("Beratung gekuerzt"),
            zeile -> assertThat(zeile.getMenge()).isEqualByComparingTo("1"),
            zeile -> assertThat(zeile.getEinzelpreis()).isEqualByComparingTo("130.00"));
    verify(positionen).deleteAll(geloeschtePositionen.capture());
    assertThat(geloeschtePositionen.getValue()).isEmpty();
  }

  @Test
  void save_givenAnOmittedPosition_thenItsRowIsDeleted() {
    // Given
    final RechnungPositionEntity beratung = positionszeile((short) 1, BERATUNG);
    final RechnungPositionEntity konzeption = positionszeile((short) 2, KONZEPTION);
    erwarteSchreibenDerZeile(entwurfszeile(), List.of(beratung, konzeption));

    // When — die Position zur Angebotsposition 8 fehlt in der neuen Liste.
    repository.save(entwurf(List.of(BERATUNG)));

    // Then
    verify(positionen).deleteAll(geloeschtePositionen.capture());
    assertThat(geloeschtePositionen.getValue()).containsExactly(konzeption);
  }

  @Test
  void save_givenADraftRow_thenReadsItBackWithoutCopies() {
    // Given
    erwarteSchreibenDerZeile(entwurfszeile());

    // When
    final Rechnung gelesen = repository.save(entwurf(List.of(BERATUNG)));

    // Then
    assertThat(gelesen)
        .satisfies(
            rechnung -> assertThat(rechnung.id()).isEqualTo(RECHNUNG_ID),
            rechnung -> assertThat(rechnung.angebotId()).isEqualTo(ANGEBOT_ID),
            rechnung -> assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.ENTWURF),
            rechnung -> assertThat(rechnung.rechnungDatum()).isEqualTo(RECHNUNGSDATUM),
            rechnung -> assertThat(rechnung.leistungszeitraum()).isEqualTo(ZEITRAUM),
            rechnung -> assertThat(rechnung.nummer()).isNull(),
            rechnung -> assertThat(rechnung.steuersatz()).isNull(),
            rechnung -> assertThat(rechnung.zahlungszielTage()).isNull(),
            rechnung -> assertThat(rechnung.gestelltAm()).isNull(),
            rechnung -> assertThat(rechnung.pdfSchluessel()).isNull(),
            rechnung -> assertThat(rechnung.empfaenger()).isNull(),
            rechnung -> assertThat(rechnung.absender()).isNull(),
            rechnung -> assertThat(rechnung.createdAt()).isEqualTo(ANGELEGT),
            rechnung -> assertThat(rechnung.updatedAt()).isEqualTo(ANGELEGT),
            rechnung -> assertThat(rechnung.positionen()).containsExactly(BERATUNG));
  }

  @Test
  void findById_givenAnIssuedRow_thenReadsBothCopiesBack() {
    // Given
    final RechnungEntity zeile = RechnungEntity.aus(gestellt(List.of()));
    when(rechnungen.findById(RECHNUNG_ID)).thenReturn(Optional.of(zeile));
    when(positionen.findByRechnung(RECHNUNG_ID))
        .thenReturn(List.of(positionszeile((short) 1, BERATUNG)));

    // When
    final Optional<Rechnung> gelesen = repository.findById(RECHNUNG_ID);

    // Then
    assertThat(gelesen)
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
              assertThat(rechnung.nummer()).isEqualTo("R26-0004");
              assertThat(rechnung.steuersatz()).isEqualByComparingTo(NEUNZEHN);
              assertThat(rechnung.zahlungszielTage()).isEqualTo(10);
              assertThat(rechnung.gestelltAm()).isEqualTo(GEAENDERT);
              assertThat(rechnung.pdfSchluessel()).isEqualTo("rechnung/11/abc.pdf");
              assertThat(rechnung.empfaenger()).isEqualTo(EMPFAENGER);
              assertThat(rechnung.absender()).isEqualTo(ABSENDER);
              assertThat(rechnung.positionen()).containsExactly(BERATUNG);
            });
  }

  @Test
  void findByIdMitSperre_thenReadsTheLockedRowWithItsPositions() {
    // Given — der Lesepfad des Stellens: dieselbe Abbildung, nur mit Sperre auf der Zeile.
    when(rechnungen.sperreUndLies(RECHNUNG_ID)).thenReturn(Optional.of(entwurfszeile()));
    when(positionen.findByRechnung(RECHNUNG_ID))
        .thenReturn(List.of(positionszeile((short) 1, BERATUNG)));

    // When / Then
    assertThat(repository.findByIdMitSperre(RECHNUNG_ID))
        .get()
        .satisfies(
            rechnung -> assertThat(rechnung.requireId()).isEqualTo(RECHNUNG_ID),
            rechnung -> assertThat(rechnung.positionen()).containsExactly(BERATUNG));
  }

  @Test
  void findByIdMitSperre_givenAnUnknownId_thenEmpty() {
    // Given
    when(rechnungen.sperreUndLies(RECHNUNG_ID)).thenReturn(Optional.empty());

    // When / Then — keine zweite Abfrage nach Positionen einer Rechnung, die es nicht gibt.
    assertThat(repository.findByIdMitSperre(RECHNUNG_ID)).isEmpty();
    verify(positionen, never()).findByRechnung(anyLong());
  }

  @Test
  void saveAndFlush_thenTheRowGoesToTheDatabaseAtOnce() {
    // Given — nur so faellt eine Verletzung von UNIQUE auf, solange daraus noch ein 409 wird.
    when(rechnungen.saveAndFlush(any(RechnungEntity.class))).thenReturn(entwurfszeile());
    when(positionen.findByRechnung(RECHNUNG_ID)).thenReturn(List.of());
    when(positionen.saveAll(any())).thenAnswer(aufruf -> aufruf.getArgument(0));

    // When
    repository.saveAndFlush(gestellt(List.of(BERATUNG)));

    // Then
    verify(rechnungen).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().getNummer()).isEqualTo("R26-0004");
    verify(rechnungen, never()).save(any(RechnungEntity.class));
  }

  @Test
  void saveAndFlush_thenReturnsTheWrittenRechnungWithItsPositions() {
    // Given — der Anwendungsfall arbeitet mit dem Rueckgabewert weiter: Er haengt das Dokument
    // daran und liefert ihn als Antwort aus.
    when(rechnungen.saveAndFlush(any(RechnungEntity.class))).thenReturn(entwurfszeile());
    when(positionen.findByRechnung(RECHNUNG_ID)).thenReturn(List.of());
    when(positionen.saveAll(any())).thenAnswer(aufruf -> aufruf.getArgument(0));

    // When / Then
    assertThat(repository.saveAndFlush(gestellt(List.of(BERATUNG))))
        .satisfies(
            rechnung -> assertThat(rechnung.requireId()).isEqualTo(RECHNUNG_ID),
            rechnung -> assertThat(rechnung.positionen()).containsExactly(BERATUNG));
  }

  @Test
  void saveAndFlush_thenNumbersThePositionsLikeSave() {
    // Given — beide Schreibwege gehen durch dieselbe Fortschreibung der Positionszeilen (E24).
    when(rechnungen.saveAndFlush(any(RechnungEntity.class))).thenReturn(entwurfszeile());
    when(positionen.findByRechnung(RECHNUNG_ID)).thenReturn(List.of());
    when(positionen.saveAll(any())).thenAnswer(aufruf -> aufruf.getArgument(0));

    // When
    repository.saveAndFlush(gestellt(List.of(KONZEPTION, BERATUNG)));

    // Then
    verify(positionen).saveAll(gespeichertePositionen.capture());
    assertThat(gespeichertePositionen.getValue())
        .extracting(RechnungPositionEntity::getPosition)
        .containsExactly((short) 1, (short) 2);
  }

  @Test
  void findById_givenAnUnknownId_thenEmpty() {
    // Given
    when(rechnungen.findById(4711L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(repository.findById(4711L)).isEmpty();
    verify(positionen, never()).findByRechnung(anyLong());
  }

  @Test
  void findByAngebot_thenAssignsThePositionsToTheirRechnung() {
    // Given — die Positionen aller Rechnungen kommen in EINER zweiten Abfrage.
    final RechnungEntity zweite = entwurfszeile(12L);
    when(rechnungen.findByAngebot(ANGEBOT_ID)).thenReturn(List.of(entwurfszeile(), zweite));
    when(positionen.findByRechnungen(List.of(RECHNUNG_ID, 12L)))
        .thenReturn(
            List.of(
                positionszeile(RECHNUNG_ID, (short) 1, BERATUNG),
                positionszeile(12L, (short) 1, KONZEPTION)));

    // When
    final List<Rechnung> gelesen = repository.findByAngebot(ANGEBOT_ID);

    // Then
    assertThat(gelesen)
        .extracting(Rechnung::id, Rechnung::positionen)
        .containsExactly(tuple(RECHNUNG_ID, List.of(BERATUNG)), tuple(12L, List.of(KONZEPTION)));
  }

  @Test
  void findByAngebot_givenNoRechnung_thenEmptyAndNoSecondQuery() {
    // Given — eine Abfrage mit leerer IN-Liste waere kein gueltiges SQL.
    when(rechnungen.findByAngebot(ANGEBOT_ID)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findByAngebot(ANGEBOT_ID)).isEmpty();
    verify(positionen, never()).findByRechnungen(any());
  }

  @Test
  void findAlle_thenLoadsEveryRechnungWithItsPositions() {
    // Given
    when(rechnungen.findLebende()).thenReturn(List.of(entwurfszeile()));
    when(positionen.findByRechnungen(List.of(RECHNUNG_ID)))
        .thenReturn(List.of(positionszeile(RECHNUNG_ID, (short) 1, BERATUNG)));

    // When / Then
    assertThat(repository.findAlle())
        .singleElement()
        .satisfies(rechnung -> assertThat(rechnung.positionen()).containsExactly(BERATUNG));
  }

  @Test
  void findAlle_givenARechnungWithoutPositions_thenItIsReadWithAnEmptyList() {
    // Given
    when(rechnungen.findLebende()).thenReturn(List.of(entwurfszeile()));
    when(positionen.findByRechnungen(List.of(RECHNUNG_ID))).thenReturn(List.of());

    // When / Then
    assertThat(repository.findAlle())
        .singleElement()
        .satisfies(rechnung -> assertThat(rechnung.positionen()).isEmpty());
  }

  @Test
  void save_givenADeletedEntwurf_thenMarksTheRowAndDeletesItsPositionRows() {
    // Given — Plan #415, E17: die Zeile bleibt mit Kennzeichen, die Positionszeilen gehen hart.
    final Instant geloeschtAm = Instant.parse("2026-10-05T08:42:00Z");
    final RechnungPositionEntity beratung = positionszeile((short) 1, BERATUNG);
    erwarteSchreibenDerZeile(entwurfszeile(), List.of(beratung));

    // When
    repository.save(entwurf(List.of(BERATUNG)).geloescht(31L, geloeschtAm));

    // Then
    verify(rechnungen).save(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getGeloeschtAm()).isEqualTo(geloeschtAm),
            zeile -> assertThat(zeile.getGeloeschtVon()).isEqualTo(31L));
    verify(positionen).deleteAll(geloeschtePositionen.capture());
    assertThat(geloeschtePositionen.getValue()).containsExactly(beratung);
  }

  @Test
  void findById_givenADeletedRow_thenReadsTheMarkBack() {
    // Given — der Zugriff ueber die Kennung liefert die gekennzeichnete Zeile mit (E16).
    final Instant geloeschtAm = Instant.parse("2026-10-05T08:42:00Z");
    when(rechnungen.findById(RECHNUNG_ID))
        .thenReturn(
            Optional.of(RechnungEntity.aus(entwurf(List.of()).geloescht(31L, geloeschtAm))));
    when(positionen.findByRechnung(RECHNUNG_ID)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(RECHNUNG_ID))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.geloeschtAm()).isEqualTo(geloeschtAm);
              assertThat(rechnung.geloeschtVon()).isEqualTo(31L);
            });
  }

  /* Die Stornorechnung zur gestellten Rechnung, mit eigener Kennung — wie nach dem Schreiben. */
  private static Rechnung stornorechnung() {
    final Rechnung neu =
        Rechnung.stornorechnungZu(
                gestellt(List.of(BERATUNG)),
                "R26-0017",
                STORNODATUM,
                EMPFAENGER,
                ABSENDER,
                STORNIERT_AM)
            .mitDokument("rechnung/12/storno.pdf");
    return new Rechnung(
        STORNO_ID,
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

  @Test
  void rechnungszeile_givenAStornierteRechnung_thenCarriesTheReasonAndNoReference() {
    // When — Plan #514, E10: der Grund steht an der stornierten Rechnung.
    final RechnungEntity zeile =
        RechnungEntity.aus(gestellt(List.of(BERATUNG)).storniert("Falscher Kunde", STORNIERT_AM));

    // Then
    assertThat(zeile.getZustand()).isEqualTo(Rechnungszustand.STORNIERT);
    assertThat(zeile.getStornoGrund()).isEqualTo("Falscher Kunde");
    assertThat(zeile.getStornoZuId()).isNull();
  }

  @Test
  void rechnungszeile_givenAStornorechnung_thenCarriesTheReferenceAndNoReason() {
    // When — der Verweis steht nur an der Stornorechnung.
    final RechnungEntity zeile = RechnungEntity.aus(stornorechnung());

    // Then
    assertThat(zeile.getZustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(zeile.getStornoZuId()).isEqualTo(RECHNUNG_ID);
    assertThat(zeile.getStornoGrund()).isNull();
  }

  @Test
  void findById_givenAStornierteRow_thenReadsTheReasonBack() {
    // Given
    when(rechnungen.findById(RECHNUNG_ID))
        .thenReturn(
            Optional.of(
                RechnungEntity.aus(gestellt(List.of()).storniert("Falscher Kunde", STORNIERT_AM))));
    when(positionen.findByRechnung(RECHNUNG_ID))
        .thenReturn(List.of(positionszeile((short) 1, BERATUNG)));

    // When / Then
    assertThat(repository.findById(RECHNUNG_ID))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.STORNIERT);
              assertThat(rechnung.stornoGrund()).isEqualTo("Falscher Kunde");
              assertThat(rechnung.stornoZuId()).isNull();
            });
  }

  @Test
  void rechnungszeile_givenABezahlteRechnungWithADate_thenCarriesThePaymentDate() {
    // Given — Plan #587, E2.
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);

    // When
    final RechnungEntity zeile =
        RechnungEntity.aus(
            gestellt(List.of(BERATUNG)).mitZustand(Rechnungszustand.BEZAHLT, zahlung, GEAENDERT));

    // Then
    assertThat(zeile.getBezahltAm()).isEqualTo(zahlung);
  }

  @Test
  void findById_givenABezahlteRowWithADate_thenReadsThePaymentDateBack() {
    // Given
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);
    when(rechnungen.findById(RECHNUNG_ID))
        .thenReturn(
            Optional.of(
                RechnungEntity.aus(
                    gestellt(List.of()).mitZustand(Rechnungszustand.BEZAHLT, zahlung, GEAENDERT))));
    when(positionen.findByRechnung(RECHNUNG_ID)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(RECHNUNG_ID))
        .hasValueSatisfying(rechnung -> assertThat(rechnung.bezahltAm()).isEqualTo(zahlung));
  }

  @Test
  void findStornorechnungZu_thenReadsTheStornorechnungWithItsNegativePositions() {
    // Given — die Gegenrichtung des Verweises liest der Bestand (Plan #514, E10).
    final Rechnung stornorechnung = stornorechnung();
    when(rechnungen.findStornorechnungZu(RECHNUNG_ID))
        .thenReturn(Optional.of(RechnungEntity.aus(stornorechnung)));
    when(positionen.findByRechnung(STORNO_ID))
        .thenReturn(
            List.of(positionszeile(STORNO_ID, (short) 1, stornorechnung.positionen().get(0))));

    // When / Then
    assertThat(repository.findStornorechnungZu(RECHNUNG_ID))
        .hasValueSatisfying(
            gelesen -> {
              assertThat(gelesen.requireId()).isEqualTo(STORNO_ID);
              assertThat(gelesen.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
              assertThat(gelesen.stornoZuId()).isEqualTo(RECHNUNG_ID);
              assertThat(gelesen.stornoGrund()).isNull();
              assertThat(gelesen.nummer()).isEqualTo("R26-0017");
              assertThat(gelesen.rechnungDatum()).isEqualTo(STORNODATUM);
              assertThat(gelesen.positionen())
                  .containsExactly(
                      new Rechnungsposition(
                          7L,
                          "Beratung",
                          new BigDecimal("-3.00"),
                          Einheit.STUNDE,
                          new BigDecimal("120.00")));
            });
  }

  @Test
  void findStornorechnungZu_givenNoStorno_thenEmpty() {
    // Given
    when(rechnungen.findStornorechnungZu(RECHNUNG_ID)).thenReturn(Optional.empty());

    // When / Then
    assertThat(repository.findStornorechnungZu(RECHNUNG_ID)).isEmpty();
    verifyNoInteractions(positionen);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void existiertNummer_thenPassesTheAnswerOn(final boolean vergeben) {
    // Given
    when(rechnungen.existiertNummer("R26-0004")).thenReturn(vergeben);

    // When / Then
    assertThat(repository.existiertNummer("R26-0004")).isEqualTo(vergeben);
  }

  /**
   * Jedes Feld der Rechnung kommt ueber {@link RechnungEntity#aus} an seiner Spalte an (Issue
   * #241).
   *
   * <p>Gegenstand ist die Abbildung selbst und nicht der Weg durch den Adapter: Seit die Zeile sich
   * aus dem Fachobjekt bildet, waere eine vertauschte oder vergessene Zuweisung nur hier zu sehen.
   * Gelaufen gegen eine <b>gestellte</b> Rechnung, damit kein Feld leer bleibt.
   */
  @Test
  void rechnungszeile_thenCarriesEveryFieldOfTheRechnung() {
    // Given
    final Rechnung rechnung = gestellt(List.of(BERATUNG));

    // When
    final RechnungEntity zeile = RechnungEntity.aus(rechnung);

    // Then
    assertThat(zeile)
        .satisfies(
            gelesen -> assertThat(gelesen.getId()).isEqualTo(RECHNUNG_ID),
            gelesen -> assertThat(gelesen.getAngebotId()).isEqualTo(ANGEBOT_ID),
            gelesen -> assertThat(gelesen.getZustand()).isEqualTo(Rechnungszustand.GESTELLT),
            gelesen -> assertThat(gelesen.getRechnungDatum()).isEqualTo(RECHNUNGSDATUM),
            gelesen -> assertThat(gelesen.getLeistungszeitraum()).isEqualTo(ZEITRAUM),
            gelesen -> assertThat(gelesen.getNummer()).isEqualTo("R26-0004"),
            gelesen -> assertThat(gelesen.getSteuersatz()).isEqualByComparingTo(NEUNZEHN),
            gelesen -> assertThat(gelesen.getZahlungszielTage()).isEqualTo(10),
            gelesen -> assertThat(gelesen.getGestelltAm()).isEqualTo(GEAENDERT),
            gelesen -> assertThat(gelesen.getPdfSchluessel()).isEqualTo("rechnung/11/abc.pdf"),
            gelesen -> assertThat(gelesen.getEmpfaenger()).isEqualTo(EMPFAENGER),
            gelesen -> assertThat(gelesen.getAbsender()).isEqualTo(ABSENDER),
            gelesen -> assertThat(gelesen.getCreatedAt()).isEqualTo(ANGELEGT),
            gelesen -> assertThat(gelesen.getUpdatedAt()).isEqualTo(GEAENDERT));
  }

  /** Dasselbe fuer die Positionszeile — samt Rechnung und Platz, die nicht am Fachobjekt stehen. */
  @Test
  void positionszeile_thenCarriesEveryFieldOfThePosition() {
    // When
    final RechnungPositionEntity zeile =
        RechnungPositionEntity.aus(BERATUNG, RECHNUNG_ID, (short) 4);

    // Then
    assertThat(zeile)
        .satisfies(
            gelesen -> assertThat(gelesen.getRechnungId()).isEqualTo(RECHNUNG_ID),
            gelesen ->
                assertThat(gelesen.getAngebotPositionId()).isEqualTo(BERATUNG.angebotPositionId()),
            gelesen -> assertThat(gelesen.getPosition()).isEqualTo((short) 4),
            gelesen -> assertThat(gelesen.getBezeichnung()).isEqualTo(BERATUNG.bezeichnung()),
            gelesen -> assertThat(gelesen.getMenge()).isEqualByComparingTo(BERATUNG.menge()),
            gelesen -> assertThat(gelesen.getEinheit()).isEqualTo(BERATUNG.einheit()),
            gelesen ->
                assertThat(gelesen.getEinzelpreis()).isEqualByComparingTo(BERATUNG.einzelpreis()));
  }

  /* Gestellt ohne Mehrwertsteuer an einen Kunden in Oesterreich, mit dessen USt-IdNr. (Plan #544). */
  private static Rechnung gestelltOhneMehrwertsteuer() {
    final Belegempfaenger wien =
        new Belegempfaenger(
            "Donau GmbH",
            new Anschrift("Ring 1", "1010", "Wien", "Österreich"),
            null,
            "AT",
            "ATU12345678");
    return entwurf(List.of(BERATUNG))
        .geaendert(
            RECHNUNGSDATUM,
            ZEITRAUM,
            List.of(BERATUNG),
            Steuerbefreiung.GESCHAEFTSKUNDE_EU,
            ANGELEGT)
        .gestellt("R26-0004", NEUNZEHN, 10, wien, ABSENDER, GEAENDERT)
        .mitDokument("rechnung/11/abc.pdf");
  }

  @Test
  void rechnungszeile_givenAReason_thenCarriesReasonNoteAndTheVatIdOfTheRecipient() {
    // When — E1, E4, E5: die drei neuen Spalten aus V43.
    final RechnungEntity zeile = RechnungEntity.aus(gestelltOhneMehrwertsteuer());

    // Then
    assertThat(zeile.getSteuerbefreiung()).isEqualTo(Steuerbefreiung.GESCHAEFTSKUNDE_EU);
    assertThat(zeile.getSteuerhinweis())
        .isEqualTo("Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)");
    assertThat(zeile.getSteuersatz()).isEqualByComparingTo("0.00");
    assertThat(zeile.getEmpfaenger())
        .isNotNull()
        .extracting(Belegempfaenger::umsatzsteuerId)
        .isEqualTo("ATU12345678");
  }

  @Test
  void rechnungszeile_givenNoReason_thenNeitherReasonNorNote() {
    // When
    final RechnungEntity zeile = RechnungEntity.aus(gestellt(List.of(BERATUNG)));

    // Then — Kriterium 12: mit Mehrwertsteuer wie bisher, und ohne USt-IdNr. des Kunden.
    assertThat(zeile.getSteuerbefreiung()).isNull();
    assertThat(zeile.getSteuerhinweis()).isNull();
    assertThat(zeile.getEmpfaenger())
        .isNotNull()
        .extracting(Belegempfaenger::umsatzsteuerId)
        .isNull();
  }

  @Test
  void findById_givenARowWithAReason_thenReadsReasonNoteAndTheVatIdBack() {
    // Given
    final Rechnung gestellt = gestelltOhneMehrwertsteuer();
    when(rechnungen.findById(RECHNUNG_ID)).thenReturn(Optional.of(RechnungEntity.aus(gestellt)));
    when(positionen.findByRechnung(RECHNUNG_ID))
        .thenReturn(List.of(positionszeile((short) 1, BERATUNG)));

    // When / Then
    assertThat(repository.findById(RECHNUNG_ID))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.steuerbefreiung()).isEqualTo(Steuerbefreiung.GESCHAEFTSKUNDE_EU);
              assertThat(rechnung.steuerhinweis()).isEqualTo(gestellt.steuerhinweis());
              assertThat(rechnung.empfaenger()).isEqualTo(gestellt.empfaenger());
            });
  }

  @Test
  void findById_givenADraftWithAReason_thenReadsTheChoiceBack() {
    // Given — im Entwurf steht die Wahl schon, der Hinweis noch nicht.
    final Rechnung entwurf =
        entwurf(List.of(BERATUNG))
            .geaendert(
                RECHNUNGSDATUM,
                ZEITRAUM,
                List.of(BERATUNG),
                Steuerbefreiung.AUSSERHALB_EU,
                ANGELEGT);
    when(rechnungen.findById(RECHNUNG_ID)).thenReturn(Optional.of(RechnungEntity.aus(entwurf)));
    when(positionen.findByRechnung(RECHNUNG_ID)).thenReturn(List.of());

    // When / Then
    assertThat(repository.findById(RECHNUNG_ID))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.steuerbefreiung()).isEqualTo(Steuerbefreiung.AUSSERHALB_EU);
              assertThat(rechnung.steuerhinweis()).isNull();
              assertThat(rechnung.empfaenger()).isNull();
            });
  }
}
