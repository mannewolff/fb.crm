package org.mwolff.fbcrm.angebot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsposition;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.common.Abrechnungsmodus;
import org.mwolff.fbcrm.common.Einheit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Der Bestand des Angebots gegen eine echte PostgreSQL-Instanz.
 *
 * <p>Gegenstand ist das Angebot als <b>eine</b> Einheit mit seinen Positionen: Anlegen, Aendern mit
 * umgestellter Reihenfolge und Lesen in genau dieser Reihenfolge (E24), dazu der Status als Text in
 * seiner Spalte.
 *
 * <p><b>Und die dauerhafte Kennung der Position</b> (Plan #169, E2): Umordnen und Umbenennen lassen
 * sie unveraendert, eine neue Position bekommt eine neue, und eine weggelassene ist geloescht. Nur
 * hier pruefbar, weil es an der echten Identitaetsspalte und an der aufgeschobenen Eindeutigkeit
 * von {@code angebot_position_reihenfolge} haengt: Der Tausch zweier Plaetze traegt einen
 * Zwischenstand, der sich widerspricht.
 *
 * <p>Die Konstanten dieser Klasse tragen keine Kennung — sie sind die eingereichte Sicht. Was
 * zurueckgelesen wird, traegt eine; Vergleiche dagegen lassen das Feld {@code id} darum aus.
 *
 * <p>Jeder Zug setzt seine Transaktionsgrenze selbst ueber {@link TransactionTemplate}: Der Adapter
 * schreibt die Positionszeilen im Zug des Aufrufers fort und hat keine eigene Grenze — sie gehoert
 * dem Anwendungsfall.
 */
class AngebotPersistenceIT extends AbstractIntegrationTest {

  private static final LocalDate ANGEBOTSDATUM = LocalDate.of(2026, 9, 20);
  private static final Instant ANGELEGT = Instant.parse("2026-09-20T08:00:00Z");
  private static final String TITEL = "Website-Relaunch";
  private static final String BESCHREIBUNG = "Neugestaltung der Website";
  private static final Angebotsposition KONZEPTION =
      new Angebotsposition(
          null,
          "Konzeption",
          Abrechnungsmodus.AUFWAND,
          new BigDecimal("2.50"),
          Einheit.PERSONENTAG,
          new BigDecimal("1000.01"),
          Year.of(2027),
          null);

  private static final Angebotsposition SCHULUNG =
      new Angebotsposition(
          null,
          "Schulungstag",
          Abrechnungsmodus.FESTPREIS,
          new BigDecimal("1.00"),
          Einheit.PAUSCHAL,
          new BigDecimal("1200.00"),
          Year.of(2026),
          null);

  private static final Angebotsposition BETREUUNG =
      new Angebotsposition(
          null,
          "Betreuung",
          Abrechnungsmodus.AUFWAND,
          new BigDecimal("8.00"),
          Einheit.STUNDE,
          new BigDecimal("95.00"),
          Year.of(2026),
          null);

  private final AngebotRepository repository;
  private final TransactionTemplate transaktion;
  private final JdbcTemplate jdbc;

  private long firmaId;
  private Long ansprechpartnerId;

  @Autowired
  AngebotPersistenceIT(
      final AngebotRepository repository,
      final TransactionTemplate transaktion,
      final JdbcTemplate jdbc) {
    this.repository = repository;
    this.transaktion = transaktion;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeFirmaUndAnsprechpartnerAn() {
    jdbc.execute(
        "TRUNCATE angebot_position, angebot, ansprechpartner, firma RESTART IDENTITY CASCADE");
    jdbc.update("INSERT INTO firma (name) VALUES ('Adler AG')");
    firmaId =
        jdbc.queryForObject("SELECT id FROM firma WHERE name = 'Adler AG'", Long.class).longValue();
    jdbc.update(
        "INSERT INTO ansprechpartner (firma_id, nachname) VALUES (?, 'Adler')",
        Long.valueOf(firmaId));
    ansprechpartnerId = jdbc.queryForObject("SELECT id FROM ansprechpartner", Long.class);
  }

  private Angebot angebot(final List<Angebotsposition> positionen) {
    return angebot(positionen, Angebotsstatus.ANGELEGT);
  }

  private Angebot angebot(final List<Angebotsposition> positionen, final Angebotsstatus status) {
    return new Angebot(
        null,
        firmaId,
        ansprechpartnerId,
        status.intern(),
        status,
        false,
        null,
        ANGEBOTSDATUM,
        TITEL,
        BESCHREIBUNG,
        positionen,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  private Angebot geschrieben(final Angebot angebot) {
    return transaktion.execute(status -> repository.save(angebot));
  }

  private Optional<Angebot> gelesen(final long id) {
    return transaktion.execute(status -> repository.findById(id));
  }

  /** Die Positionen des Angebots, so wie der Bestand sie fuehrt — samt ihren Kennungen. */
  private List<Angebotsposition> positionenVon(final long id) {
    return gelesen(id).orElseThrow().positionen();
  }

  /** Dasselbe Angebot mit einer neuen Positionsliste, geschrieben in einem eigenen Zug. */
  private Angebot geschriebenMit(final Angebot angebot, final List<Angebotsposition> positionen) {
    return geschrieben(
        angebot.geaendert(
            ANGEBOTSDATUM, null, ansprechpartnerId, TITEL, BESCHREIBUNG, positionen, ANGELEGT));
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

  private static Angebotsposition umbenannt(final Angebotsposition position, final String name) {
    return new Angebotsposition(
        position.id(),
        name,
        position.abrechnungsmodus(),
        position.menge(),
        position.einheit(),
        position.einzelpreis(),
        position.leistungsjahr(),
        position.leistungsmonat());
  }

  @Test
  void save_givenANewAngebot_thenReadsBackEveryFieldAndThePositionsInOrder() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION, SCHULUNG)));

    // When
    final Optional<Angebot> gelesen = gelesen(gespeichert.requireId());

    // Then
    assertThat(gelesen)
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.id()).isEqualTo(gespeichert.requireId());
              assertThat(angebot.firmaId()).isEqualTo(firmaId);
              assertThat(angebot.ansprechpartnerId()).isEqualTo(ansprechpartnerId);
              assertThat(angebot.intern()).isFalse();
              assertThat(angebot.status()).isEqualTo(Angebotsstatus.ANGELEGT);
              assertThat(angebot.angebotDatum()).isEqualTo(ANGEBOTSDATUM);
              assertThat(angebot.titel()).isEqualTo(TITEL);
              assertThat(angebot.beschreibung()).isEqualTo(BESCHREIBUNG);
              assertThat(angebot.createdAt()).isEqualTo(ANGELEGT);
              assertThat(angebot.updatedAt()).isEqualTo(ANGELEGT);
              assertThat(angebot.positionen())
                  .usingRecursiveFieldByFieldElementComparatorIgnoringFields("id")
                  .containsExactly(KONZEPTION, SCHULUNG);
            });
  }

  @Test
  void save_givenInternalWork_thenReadsBackTheFlagAndTheInternalStatus() {
    // Given — Issue #226: die Art geht in ihre eigene Spalte und kommt von dort zurueck.
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION), Angebotsstatus.LAEUFT));

    // When
    final Optional<Angebot> gelesen = gelesen(gespeichert.requireId());

    // Then
    assertThat(gelesen)
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.intern()).isTrue();
              assertThat(angebot.status()).isEqualTo(Angebotsstatus.LAEUFT);
            });
    assertThat(
            jdbc.queryForObject(
                "SELECT intern FROM angebot WHERE id = ?",
                Boolean.class,
                Long.valueOf(gespeichert.requireId())))
        .isTrue();
  }

  @Test
  void save_thenStoresThePlacesFromOneUpwards() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(SCHULUNG, KONZEPTION)));

    // When
    final List<Short> plaetze =
        jdbc.queryForList(
            "SELECT position FROM angebot_position WHERE angebot_id = ? ORDER BY position",
            Short.class,
            Long.valueOf(gespeichert.requireId()));

    // Then
    assertThat(plaetze).containsExactly((short) 1, (short) 2);
  }

  @Test
  void save_givenAChangedAngebot_thenStoresThePositionsInTheNewOrder() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION, SCHULUNG)));
    final List<Angebotsposition> gefuehrt = positionenVon(gespeichert.requireId());

    // When — dieselben Positionen, umgestellt, und eine dritte dazu.
    geschriebenMit(gespeichert, List.of(gefuehrt.get(1), BETREUUNG, gefuehrt.get(0)));

    // Then
    assertThat(positionenVon(gespeichert.requireId()))
        .usingRecursiveFieldByFieldElementComparatorIgnoringFields("id")
        .containsExactly(SCHULUNG, BETREUUNG, KONZEPTION);
  }

  @Test
  void save_givenAReorderedList_thenBothPositionsKeepTheirIds() {
    // Given — Plan #169, E2: Eine Rechnung soll sich auf eine Position berufen koennen, auch wenn
    // das Angebot danach umgeordnet wird.
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION, SCHULUNG)));
    final List<Angebotsposition> gefuehrt = positionenVon(gespeichert.requireId());

    // When — getauscht; der Zwischenstand traegt zweimal denselben Platz.
    geschriebenMit(gespeichert, List.of(gefuehrt.get(1), gefuehrt.get(0)));

    // Then
    assertThat(positionenVon(gespeichert.requireId()))
        .extracting(Angebotsposition::id, Angebotsposition::bezeichnung)
        .containsExactly(
            tuple(gefuehrt.get(1).id(), "Schulungstag"), tuple(gefuehrt.get(0).id(), "Konzeption"));
  }

  @Test
  void save_givenARenamedPosition_thenItKeepsItsId() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION, SCHULUNG)));
    final List<Angebotsposition> gefuehrt = positionenVon(gespeichert.requireId());

    // When
    geschriebenMit(
        gespeichert, List.of(umbenannt(gefuehrt.get(0), "Feinkonzept"), gefuehrt.get(1)));

    // Then
    assertThat(positionenVon(gespeichert.requireId()))
        .extracting(Angebotsposition::id, Angebotsposition::bezeichnung)
        .containsExactly(
            tuple(gefuehrt.get(0).id(), "Feinkonzept"),
            tuple(gefuehrt.get(1).id(), "Schulungstag"));
  }

  @Test
  void save_givenAnAddedPosition_thenItGetsANewIdAndTheOldOnesKeepTheirs() {
    // Given — ohne Kennung eingereicht heisst „neu".
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION, SCHULUNG)));
    final List<Angebotsposition> gefuehrt = positionenVon(gespeichert.requireId());

    // When
    geschriebenMit(gespeichert, List.of(gefuehrt.get(0), gefuehrt.get(1), BETREUUNG));

    // Then
    final List<Angebotsposition> danach = positionenVon(gespeichert.requireId());
    assertThat(danach)
        .extracting(Angebotsposition::id)
        .startsWith(gefuehrt.get(0).id(), gefuehrt.get(1).id())
        .hasSize(3)
        .doesNotHaveDuplicates();
    assertThat(danach.get(2).bezeichnung()).isEqualTo("Betreuung");
  }

  @Test
  void save_givenAnOmittedPosition_thenItsRowIsGone() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION, SCHULUNG)));
    final List<Angebotsposition> gefuehrt = positionenVon(gespeichert.requireId());

    // When — die zweite Position fehlt in der neuen Liste.
    geschriebenMit(gespeichert, List.of(gefuehrt.get(0)));

    // Then
    assertThat(positionenVon(gespeichert.requireId()))
        .extracting(Angebotsposition::id)
        .containsExactly(gefuehrt.get(0).id());
    assertThat(jdbc.queryForObject("SELECT count(*) FROM angebot_position", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void save_givenAChangedAngebot_thenLeavesNoOrphanedPositionRow() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION, SCHULUNG)));

    // When — alle bisherigen weggelassen, eine neue dazu.
    geschriebenMit(gespeichert, List.of(BETREUUNG));

    // Then
    assertThat(jdbc.queryForObject("SELECT count(*) FROM angebot_position", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void save_givenAStatusChange_thenStoresTheStatusAsText() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION)));

    // When
    geschrieben(gespeichert.statusWeiter(ANGELEGT).statusWeiter(ANGELEGT));

    // Then — als Text und nicht als Ordnungszahl, damit der CHECK der Migration ihn kennt.
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM angebot WHERE id = ?",
                String.class,
                Long.valueOf(gespeichert.requireId())))
        .isEqualTo("BESTELLT");
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(
            angebot -> assertThat(angebot.status()).isEqualTo(Angebotsstatus.BESTELLT));
  }

  @Test
  void save_givenNoContactAndNoText_thenReadsBackBothAbsent() {
    // Given — Ansprechpartner und Beschreibung sind optional.
    final Angebot gespeichert =
        geschrieben(
            angebot(List.of())
                .geaendert(ANGEBOTSDATUM, null, null, TITEL, null, List.of(), ANGELEGT));

    // Then
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.ansprechpartnerId()).isNull();
              assertThat(angebot.beschreibung()).isNull();
              assertThat(angebot.positionen()).isEmpty();
            });
  }

  @Test
  void save_givenAPositionWithABlankLabel_thenAccepted() {
    // Given — die fehlende Bezeichnung weist der Eingang der Maske ab, nicht die Datenbank.
    final Angebotsposition ohneBezeichnung =
        new Angebotsposition(
            null,
            "   ",
            Abrechnungsmodus.AUFWAND,
            new BigDecimal("1.00"),
            Einheit.STUNDE,
            new BigDecimal("0.00"),
            Year.of(2026),
            null);
    final Angebot gespeichert = geschrieben(angebot(List.of(ohneBezeichnung)));

    // Then
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(
            angebot ->
                assertThat(angebot.positionen())
                    .usingRecursiveFieldByFieldElementComparatorIgnoringFields("id")
                    .containsExactly(ohneBezeichnung));
  }

  @Test
  void save_thenStoresTheLeistungsjahrInItsColumnAndReadsItBackAsYear() {
    // Given — #302, Kriterium 4: die Konzeption liegt im Jahr nach dem Angebotsdatum.
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION, SCHULUNG)));

    // When
    final List<Short> spalte =
        jdbc.queryForList(
            "SELECT leistungsjahr FROM angebot_position WHERE angebot_id = ? ORDER BY position",
            Short.class,
            Long.valueOf(gespeichert.requireId()));

    // Then
    assertThat(spalte).containsExactly((short) 2027, (short) 2026);
    assertThat(positionenVon(gespeichert.requireId()))
        .extracting(Angebotsposition::leistungsjahr)
        .containsExactly(Year.of(2027), Year.of(2026));
  }

  @Test
  void save_thenStoresTheLeistungsmonatInItsColumnAndNullStaysNull() {
    // Given — #483: die Konzeption im Februar, die Schulung ohne Monat.
    final Angebotsposition imFebruar =
        new Angebotsposition(
            KONZEPTION.id(),
            KONZEPTION.bezeichnung(),
            KONZEPTION.abrechnungsmodus(),
            KONZEPTION.menge(),
            KONZEPTION.einheit(),
            KONZEPTION.einzelpreis(),
            KONZEPTION.leistungsjahr(),
            Month.FEBRUARY);
    final Angebot gespeichert = geschrieben(angebot(List.of(imFebruar, SCHULUNG)));

    // When
    final List<Short> spalte =
        jdbc.queryForList(
            "SELECT leistungsmonat FROM angebot_position WHERE angebot_id = ? ORDER BY position",
            Short.class,
            Long.valueOf(gespeichert.requireId()));

    // Then
    assertThat(spalte).containsExactly((short) 2, null);
    assertThat(positionenVon(gespeichert.requireId()))
        .extracting(Angebotsposition::leistungsmonat)
        .containsExactly(Month.FEBRUARY, null);
  }

  @Test
  void save_givenAMonthThatIsReset_thenTheSameRowCarriesNoMonth() {
    // Given — #483, Kriterium 2: ein gewaehlter Monat laesst sich zuruecksetzen.
    final Angebotsposition imMaerz =
        new Angebotsposition(
            KONZEPTION.id(),
            KONZEPTION.bezeichnung(),
            KONZEPTION.abrechnungsmodus(),
            KONZEPTION.menge(),
            KONZEPTION.einheit(),
            KONZEPTION.einzelpreis(),
            KONZEPTION.leistungsjahr(),
            Month.MARCH);
    final Angebot gespeichert = geschrieben(angebot(List.of(imMaerz)));
    final Angebotsposition gefuehrt = positionenVon(gespeichert.requireId()).getFirst();

    // When
    geschriebenMit(
        gespeichert,
        List.of(
            new Angebotsposition(
                gefuehrt.id(),
                gefuehrt.bezeichnung(),
                gefuehrt.abrechnungsmodus(),
                gefuehrt.menge(),
                gefuehrt.einheit(),
                gefuehrt.einzelpreis(),
                gefuehrt.leistungsjahr(),
                null)));

    // Then — dieselbe Kennung, kein Monat mehr.
    assertThat(gefuehrt.leistungsmonat()).isEqualTo(Month.MARCH);
    assertThat(positionenVon(gespeichert.requireId()))
        .extracting(Angebotsposition::id, Angebotsposition::leistungsmonat)
        .containsExactly(tuple(gefuehrt.id(), null));
  }

  @Test
  void save_givenAChangedLeistungsjahr_thenCarriesItOnInTheSameRow() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION)));
    final Angebotsposition gefuehrt = positionenVon(gespeichert.requireId()).getFirst();

    // When
    geschriebenMit(
        gespeichert,
        List.of(
            new Angebotsposition(
                gefuehrt.id(),
                gefuehrt.bezeichnung(),
                gefuehrt.abrechnungsmodus(),
                gefuehrt.menge(),
                gefuehrt.einheit(),
                gefuehrt.einzelpreis(),
                Year.of(2028),
                null)));

    // Then — dieselbe Kennung, das neue Jahr.
    assertThat(positionenVon(gespeichert.requireId()))
        .extracting(Angebotsposition::id, Angebotsposition::leistungsjahr)
        .containsExactly(tuple(gefuehrt.id(), Year.of(2028)));
  }

  @Test
  void findById_givenAnUnknownId_thenEmpty() {
    // When / Then
    assertThat(gelesen(4711L)).isEmpty();
  }

  @Test
  void save_givenAChangedTitle_thenStoresItInItsColumnAndReadsItBack() {
    // Given — Issue #316: der Titel wird geschrieben und danach fortgeschrieben.
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION)));

    // When
    geschrieben(mitTitel(gespeichert, "Betreuung 2027"));

    // Then
    assertThat(
            jdbc.queryForObject(
                "SELECT titel FROM angebot WHERE id = ?",
                String.class,
                Long.valueOf(gespeichert.requireId())))
        .isEqualTo("Betreuung 2027");
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(angebot -> assertThat(angebot.titel()).isEqualTo("Betreuung 2027"));
  }

  @Test
  void findById_givenARowWithoutTitle_thenReadsAnOfferWithoutTitle() {
    // Given — #314, Kriterium 4: so steht ein Angebot von vor V24 im Bestand, ohne Titel.
    jdbc.update(
        "INSERT INTO angebot (firma_id, status, angebot_datum) VALUES (?, 'ANGELEGT', ?)",
        Long.valueOf(firmaId),
        ANGEBOTSDATUM);
    final long id = jdbc.queryForObject("SELECT id FROM angebot", Long.class).longValue();

    // When / Then
    assertThat(gelesen(id)).hasValueSatisfying(angebot -> assertThat(angebot.titel()).isNull());
  }

  @Test
  void save_givenNoTitle_thenNullStaysNull() {
    // Given
    final Angebot gespeichert = geschrieben(mitTitel(angebot(List.of(KONZEPTION)), null));

    // When / Then
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(angebot -> assertThat(angebot.titel()).isNull());
  }

  @Test
  void save_givenAStornoWithAReason_thenBothSurviveARoundTripThroughTheDatabase() {
    // Given — Issue #333: storniert aus „bestellt", mit Grund.
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION), Angebotsstatus.BESTELLT));

    // When
    geschrieben(gespeichert.storniert("Auftrag zurueckgezogen", ANGELEGT));

    // Then — in den Spalten und frisch zurueckgelesen; der Status bleibt der von vorher (E1).
    assertThat(
            jdbc.queryForMap(
                "SELECT storniert, storno_grund, status FROM angebot WHERE id = ?",
                Long.valueOf(gespeichert.requireId())))
        .containsEntry("storniert", true)
        .containsEntry("storno_grund", "Auftrag zurueckgezogen")
        .containsEntry("status", "BESTELLT");
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.storniert()).isTrue();
              assertThat(angebot.stornoGrund()).isEqualTo("Auftrag zurueckgezogen");
              assertThat(angebot.status()).isEqualTo(Angebotsstatus.BESTELLT);
            });
  }

  @Test
  void save_givenAWithdrawnStorno_thenTheFlagAndTheReasonAreGone() {
    // Given — #330, Kriterium 9: nach der Ruecknahme ist der Grund nicht mehr zu sehen.
    final Angebot storniert =
        geschrieben(
            geschrieben(angebot(List.of(KONZEPTION), Angebotsstatus.ABGEGEBEN))
                .storniert("vom Kunden abgelehnt", ANGELEGT));

    // When
    geschrieben(storniert.stornoZurueckgenommen(ANGELEGT));

    // Then
    assertThat(gelesen(storniert.requireId()))
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.storniert()).isFalse();
              assertThat(angebot.stornoGrund()).isNull();
              assertThat(angebot.status()).isEqualTo(Angebotsstatus.ABGEGEBEN);
            });
  }

  @Test
  void save_givenANewAngebot_thenItIsNotStornoed() {
    // When
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION)));

    // Then
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(
            angebot -> {
              assertThat(angebot.storniert()).isFalse();
              assertThat(angebot.stornoGrund()).isNull();
            });
  }

  /** Stand, Zeitpunkt und Urheber der Zeile, wie die Datenbank sie fuehrt (Plan #415). */
  private Map<String, Object> standDerZeile(final long id) {
    return jdbc.queryForMap(
        "SELECT version, updated_at, geaendert_von FROM angebot WHERE id = ?", Long.valueOf(id));
  }

  private @Nullable String nummerDerZeile(final long id) {
    return jdbc.queryForObject(
        "SELECT nummer FROM angebot WHERE id = ?", String.class, Long.valueOf(id));
  }

  private boolean vergeben(final long id, final String nummer) {
    return Boolean.TRUE.equals(
        transaktion.execute(status -> Boolean.valueOf(repository.vergibNummer(id, nummer))));
  }

  private boolean nummerVergeben(final String nummer) {
    return Boolean.TRUE.equals(
        transaktion.execute(status -> Boolean.valueOf(repository.nummerVergeben(nummer))));
  }

  @Test
  void vergibNummer_thenSetsTheNummerAndLeavesStandZeitpunktAndUrheber() {
    // Given — Plan #578, E3: Die Nummer zaehlt nicht zum Stand, den der Schutz aus #411 prueft.
    final long id = geschrieben(angebot(List.of(KONZEPTION))).requireId();
    final Map<String, Object> vorher = standDerZeile(id);

    // When
    final boolean vergeben = vergeben(id, "AN-2026-0001");

    // Then
    assertThat(vergeben).isTrue();
    assertThat(standDerZeile(id)).isEqualTo(vorher);
    assertThat(gelesen(id))
        .hasValueSatisfying(
            angebot -> assertThat(angebot.angebotsnummer()).isEqualTo("AN-2026-0001"));
  }

  @Test
  void vergibNummer_givenTheAngebotAlreadyCarriesANummer_thenItKeepsIt() {
    // Given — #504, Kriterium 6: Ein Angebot behaelt seine Nummer.
    final long id = geschrieben(angebot(List.of(KONZEPTION))).requireId();
    vergeben(id, "AN-2026-0001");

    // When
    final boolean vergeben = vergeben(id, "AN-2026-0002");

    // Then
    assertThat(vergeben).isFalse();
    assertThat(nummerDerZeile(id)).isEqualTo("AN-2026-0001");
  }

  @Test
  void save_ofAMaskOpenedBeforeVergibNummer_thenSucceedsAndLeavesTheNummer() {
    // Given — #504, Kriterium 19: Die Maske wurde vor dem Erzeugen des Dokuments geoeffnet.
    final Angebot offen = geschrieben(angebot(List.of(KONZEPTION)));
    final long id = offen.requireId();
    vergeben(id, "AN-2026-0001");

    // When — das Speichern der Maske wird nicht abgewiesen
    geschrieben(
        offen.geaendert(
            ANGEBOTSDATUM, null, ansprechpartnerId, "Neuer Titel", null, List.of(), ANGELEGT));

    // Then — und laesst die inzwischen vergebene Nummer unberuehrt.
    assertThat(nummerDerZeile(id)).isEqualTo("AN-2026-0001");
    assertThat(gelesen(id))
        .hasValueSatisfying(angebot -> assertThat(angebot.titel()).isEqualTo("Neuer Titel"));
  }

  @Test
  void save_afterVergibNummer_thenTheReturnedAngebotCarriesTheNummer() {
    // Given — E3: das Angebot nach dem Vergeben gelesen und danach geaendert
    final long id = geschrieben(angebot(List.of(KONZEPTION))).requireId();
    vergeben(id, "AN-2026-0001");
    final Angebot gelesen = gelesen(id).orElseThrow();

    // When
    final Angebot gespeichert =
        geschrieben(
            gelesen.geaendert(
                ANGEBOTSDATUM, null, ansprechpartnerId, "Neuer Titel", null, List.of(), ANGELEGT));

    // Then
    assertThat(gespeichert.angebotsnummer()).isEqualTo("AN-2026-0001");
    assertThat(nummerDerZeile(id)).isEqualTo("AN-2026-0001");
  }

  @Test
  void nummerVergeben_thenAnswersRegardlessOfUpperAndLowerCase() {
    // Given
    final long id = geschrieben(angebot(List.of(KONZEPTION))).requireId();
    vergeben(id, "AN-2026-0001");

    // When / Then — E2: „AN-1" und „an-1" sind dieselbe Nummer.
    assertThat(nummerVergeben("an-2026-0001")).isTrue();
    assertThat(nummerVergeben("AN-2026-0002")).isFalse();
  }

  @Test
  void save_withGueltigBis_thenReadsItBack() {
    // Given
    final Angebot gespeichert = geschrieben(angebot(List.of(KONZEPTION)));
    final LocalDate gueltigBis = ANGEBOTSDATUM.plusDays(30);

    // When
    geschrieben(
        gespeichert.geaendert(
            ANGEBOTSDATUM, gueltigBis, ansprechpartnerId, TITEL, null, List.of(), ANGELEGT));

    // Then
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(angebot -> assertThat(angebot.gueltigBis()).isEqualTo(gueltigBis));
  }
}
