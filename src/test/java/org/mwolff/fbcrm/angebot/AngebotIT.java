package org.mwolff.fbcrm.angebot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Stand;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.angebot.web.AngebotPositionResponse;
import org.mwolff.fbcrm.angebot.web.AngebotResponse;
import org.mwolff.fbcrm.angebot.web.FirmaAngeboteResponse;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.Konten;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Der Lebensweg eines Angebots ueber HTTP, mit Sitzung und gegen eine echte PostgreSQL-Instanz:
 * anlegen, aendern, lesen, Status weiter und zurueck (Issue #127).
 *
 * <p>Drei Zusagen sind nur hier pruefbar, weil sie an der echten Transaktion und am echten Schema
 * haengen. Erstens E24: Nach einem {@code PUT} mit umgestellter Liste tragen die Positionszeilen
 * die Plaetze 1 bis n in der gesendeten Reihenfolge — das steht in der Spalte, nicht im Speicher.
 * Zweitens der Status: Er steht nach jedem Wechsel in der Spalte, und an den Enden antwortet der
 * Weg 409. Drittens die Wahl des Kunden (Issue #126): An einer stillgelegten Firma antwortet das
 * Anlegen 409, waehrend ein bestehendes Angebot sich weiterhin aendern laesst; ein Ansprechpartner
 * einer anderen Firma ist 422.
 *
 * <p><b>Dazu die Positionskennung ueber HTTP</b> (Plan #169, E2): Ein {@code PUT}, der sich auf
 * eine Position eines <i>anderen</i> Angebots beruft, antwortet 422, und die fremde Position bleibt
 * unberuehrt. Nur hier pruefbar, weil dazu zwei Angebote im echten Bestand stehen muessen.
 *
 * <p>Der Nachweis der Zugangsregel steht hier und nicht nur in {@code AccessRuleIT}: Ein neuer Pfad
 * unter {@code /api} ist ohne Sitzung verschlossen, und das gehoert zu jedem neuen Weg dazu.
 */
class AngebotIT extends AbstractIntegrationTest {

  private static final String MAIL = "manne@example.org";
  private static final Instant ANGELEGT = Instant.parse("2026-09-01T08:00:00Z");
  private static final String TITEL = "Website-Relaunch";

  private final TestRestTemplate rest;
  private final AccountRepository accounts;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;
  private final Clock clock;
  private final AngebotRepository angebote;
  private final PlatformTransactionManager transaktionen;
  private final ObjectMapper json;

  private HttpHeaders sitzung = new HttpHeaders();
  private long firmaId;
  private long ansprechpartnerId;
  private long fremderAnsprechpartnerId;

  @Autowired
  AngebotIT(
      final TestRestTemplate rest,
      final AccountRepository accounts,
      final SecretHasher hasher,
      final JdbcTemplate jdbc,
      final Clock clock,
      final AngebotRepository angebote,
      final PlatformTransactionManager transaktionen,
      final ObjectMapper json) {
    this.rest = rest;
    this.accounts = accounts;
    this.hasher = hasher;
    this.jdbc = jdbc;
    this.clock = clock;
    this.angebote = angebote;
    this.transaktionen = transaktionen;
    this.json = json;
  }

  @BeforeEach
  void leereDenBestandUndMeldeAn() {
    jdbc.execute(
        "TRUNCATE angebot_position, angebot, ansprechpartner, firma RESTART IDENTITY CASCADE");
    firmaId = firma("Adler AG");
    ansprechpartnerId = ansprechpartner(firmaId, "Adler");
    fremderAnsprechpartnerId = ansprechpartner(firma("Biber GmbH"), "Biber");
    leereKonten(jdbc);
    accounts.save(Konten.neu(MAIL, ANGELEGT));
    sitzung = Anmeldung.perCode(rest, jdbc, hasher, MAIL);
  }

  private long firma(final String name) {
    jdbc.update("INSERT INTO firma (name) VALUES (?)", name);
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT id FROM firma WHERE name = ?", Long.class, name))
        .longValue();
  }

  private long ansprechpartner(final long firma, final String nachname) {
    jdbc.update(
        "INSERT INTO ansprechpartner (firma_id, nachname) VALUES (?, ?)",
        Long.valueOf(firma),
        nachname);
    return Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT id FROM ansprechpartner WHERE nachname = ?", Long.class, nachname))
        .longValue();
  }

  private <T> ResponseEntity<T> ruf(
      final String pfad, final HttpMethod methode, final Object rumpf, final Class<T> typ) {
    return rest.exchange(pfad, methode, new HttpEntity<>(rumpf, sitzung), typ);
  }

  private static Map<String, Object> position(
      final String bezeichnung, final String modus, final String menge, final String einheit) {
    final Map<String, Object> felder = new LinkedHashMap<>();
    felder.put("bezeichnung", bezeichnung);
    felder.put("abrechnungsmodus", modus);
    felder.put("menge", menge);
    felder.put("einheit", einheit);
    felder.put("einzelpreis", "1000.01");
    return felder;
  }

  /** Dieselbe Position, aber mit einer Kennung: „schreib diese Zeile fort" (Plan #169, E2). */
  private static Map<String, Object> positionMitKennung(
      final long id, final String bezeichnung, final String modus, final String menge) {
    final Map<String, Object> felder = position(bezeichnung, modus, menge, "PERSONENTAG");
    felder.put("id", Long.valueOf(id));
    return felder;
  }

  private static Map<String, Object> rumpf(final List<Map<String, Object>> positionen) {
    final Map<String, Object> felder = new LinkedHashMap<>();
    felder.put("angebotDatum", "2026-09-25");
    felder.put("titel", TITEL);
    felder.put("ansprechpartnerId", null);
    felder.put("beschreibung", "Neugestaltung der Website");
    felder.put("positionen", positionen);
    return felder;
  }

  /** Derselbe Rumpf mit dem Kennzeichen der Art (Issue #227). */
  private static Map<String, Object> rumpf(
      final List<Map<String, Object>> positionen, final boolean intern) {
    final Map<String, Object> felder = rumpf(positionen);
    felder.put("intern", Boolean.valueOf(intern));
    return felder;
  }

  /** Eine Position, die nur ihre Bezeichnung nennt — so sieht die interne Arbeit aus (E7). */
  private static Map<String, Object> nurBezeichnung(final String bezeichnung) {
    final Map<String, Object> felder = new LinkedHashMap<>();
    felder.put("bezeichnung", bezeichnung);
    return felder;
  }

  /** Dieselbe Position mit ihrer Kennung: „schreib diese Zeile fort", ohne die vier Angaben. */
  private static Map<String, Object> positionMitNurBezeichnung(
      final long id, final String bezeichnung) {
    final Map<String, Object> felder = nurBezeichnung(bezeichnung);
    felder.put("id", Long.valueOf(id));
    return felder;
  }

  private <T> ResponseEntity<T> anlegenMit(final long ansprechpartner, final Class<T> typ) {
    return ruf(
        "/api/firmen/" + firmaId + "/angebote",
        HttpMethod.POST,
        Map.of("titel", TITEL, "ansprechpartnerId", Long.valueOf(ansprechpartner)),
        typ);
  }

  private AngebotResponse angebot() {
    return Objects.requireNonNull(
        ruf(
                "/api/firmen/" + firmaId + "/angebote",
                HttpMethod.POST,
                Map.of("titel", TITEL),
                AngebotResponse.class)
            .getBody());
  }

  private List<Long> positionskennungen(final long angebotId) {
    return jdbc.queryForList(
        "SELECT id FROM angebot_position WHERE angebot_id = ? ORDER BY position",
        Long.class,
        Long.valueOf(angebotId));
  }

  private List<String> bezeichnungenNachPlatz(final long angebotId) {
    return jdbc.queryForList(
        "SELECT bezeichnung FROM angebot_position WHERE angebot_id = ? ORDER BY position",
        String.class,
        Long.valueOf(angebotId));
  }

  @Test
  void anlegen_withTheInternalFlag_thenCreatesInternalWorkInTheDatabase() {
    // Given — Issue #226, Kriterien 1 und 2: ein Angebot fuer die eigene interne Arbeit.

    // When
    final ResponseEntity<AngebotResponse> antwort =
        ruf(
            "/api/firmen/" + firmaId + "/angebote",
            HttpMethod.POST,
            Map.of("titel", TITEL, "intern", true),
            AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final AngebotResponse angelegt = Objects.requireNonNull(antwort.getBody());
    assertThat(angelegt.intern()).isTrue();
    assertThat(angelegt.status()).isEqualTo(Angebotsstatus.LAEUFT);
    assertThat(
            jdbc.queryForObject(
                "SELECT intern FROM angebot WHERE id = ?",
                Boolean.class,
                Long.valueOf(angelegt.id())))
        .isTrue();
  }

  @Test
  void anlegen_withAnExplicitNullFlag_thenCreatesACustomerOffer() {
    // Given — ein {@code null} im Rumpf geht denselben Weg wie ein fehlendes Feld.
    final Map<String, Object> ohneArt = new LinkedHashMap<>();
    ohneArt.put("titel", TITEL);
    ohneArt.put("intern", null);

    // When
    final ResponseEntity<AngebotResponse> antwort =
        ruf(
            "/api/firmen/" + firmaId + "/angebote",
            HttpMethod.POST,
            ohneArt,
            AngebotResponse.class);

    // Then
    final AngebotResponse angelegt = Objects.requireNonNull(antwort.getBody());
    assertThat(angelegt.intern()).isFalse();
    assertThat(angelegt.status()).isEqualTo(Angebotsstatus.ANGELEGT);
  }

  @Test
  void anlegen_thenAnswersCreatedWithThePrefilledAngebot() {
    // Given — Angebotsdatum heute in der Geschaeftszone, Status ANGELEGT.
    final LocalDate heute = LocalDate.now(clock.withZone(Geschaeftszone.ZONE));

    // When
    final ResponseEntity<AngebotResponse> antwort =
        ruf(
            "/api/firmen/" + firmaId + "/angebote",
            HttpMethod.POST,
            Map.of("titel", TITEL),
            AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final AngebotResponse angelegt = Objects.requireNonNull(antwort.getBody());
    assertThat(angelegt.status()).isEqualTo(Angebotsstatus.ANGELEGT);
    assertThat(angelegt.intern()).isFalse();
    assertThat(angelegt.angebotDatum()).isEqualTo(heute);
    assertThat(angelegt.titel()).isEqualTo(TITEL);
    assertThat(angelegt.beschreibung()).isNull();
    assertThat(angelegt.positionen()).isEmpty();
  }

  @Test
  void titel_anlegenLesenAendernLesen_thenTheDatabaseCarriesItThroughout() {
    // Given — Issue #317: der Titel kommt beim Anlegen herein und ist beim Aendern aenderbar.
    final long angebotId = angebot().id();
    final AngebotResponse gelesen =
        Objects.requireNonNull(
            ruf("/api/angebote/" + angebotId, HttpMethod.GET, null, AngebotResponse.class)
                .getBody());
    final Map<String, Object> neuerTitel = rumpf(List.of());
    neuerTitel.put("titel", "Wartungsvertrag");

    // When
    final ResponseEntity<AngebotResponse> aendern =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(neuerTitel, Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);
    final AngebotResponse wiederGelesen =
        Objects.requireNonNull(
            ruf("/api/angebote/" + angebotId, HttpMethod.GET, null, AngebotResponse.class)
                .getBody());

    // Then
    assertThat(gelesen.titel()).isEqualTo(TITEL);
    assertThat(aendern.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(wiederGelesen.titel()).isEqualTo("Wartungsvertrag");
    assertThat(
            jdbc.queryForObject(
                "SELECT titel FROM angebot WHERE id = ?", String.class, Long.valueOf(angebotId)))
        .isEqualTo("Wartungsvertrag");
  }

  @Test
  void aendern_withAReorderedList_thenRenumbersThePositionsFromOne() {
    // Given — E24: die Plaetze entstehen aus der Reihenfolge der gesendeten Liste.
    final long angebotId = angebot().id();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(
                List.of(
                    position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"),
                    position("Schulungstag", "FESTPREIS", "1.00", "PAUSCHAL"))),
            Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        AngebotResponse.class);

    // When — dieselben Positionen, umgestellt.
    final ResponseEntity<AngebotResponse> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(
                    List.of(
                        position("Schulungstag", "FESTPREIS", "1.00", "PAUSCHAL"),
                        position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"))),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(bezeichnungenNachPlatz(angebotId)).containsExactly("Schulungstag", "Konzeption");
    assertThat(
            jdbc.queryForList(
                "SELECT position FROM angebot_position WHERE angebot_id = ? ORDER BY position",
                Integer.class,
                Long.valueOf(angebotId)))
        .containsExactly(Integer.valueOf(1), Integer.valueOf(2));
  }

  @Test
  void lesen_thenAnswersWithThePositionsInOrderAndTheCalculatedSumme() {
    // Given — Kriterium 5: 2,5 × 1.000,01 € = 2.500,03 €, plus 1 × 1.000,01 €.
    final long angebotId = angebot().id();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(
                List.of(
                    position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"),
                    position("Schulungstag", "FESTPREIS", "1.00", "PAUSCHAL"))),
            Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        AngebotResponse.class);

    // When
    final AngebotResponse gelesen =
        Objects.requireNonNull(
            ruf("/api/angebote/" + angebotId, HttpMethod.GET, null, AngebotResponse.class)
                .getBody());

    // Then
    assertThat(gelesen.positionen())
        .extracting(AngebotPositionResponse::bezeichnung)
        .containsExactly("Konzeption", "Schulungstag");
    assertThat(gelesen.summe()).isEqualByComparingTo(new BigDecimal("3500.04"));
    assertThat(gelesen.angebotDatum()).isEqualTo(LocalDate.of(2026, 9, 25));
    assertThat(gelesen.beschreibung()).isEqualTo("Neugestaltung der Website");
  }

  /** Schaltet den Status in die Richtung, auf dem aktuellen Stand des Angebots (Plan #415, E3). */
  private <T> ResponseEntity<T> schalte(
      final long angebotId, final String richtung, final Class<T> typ) {
    return rest.exchange(
        "/api/angebote/" + angebotId + "/status/" + richtung,
        HttpMethod.POST,
        new HttpEntity<>(null, Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        typ);
  }

  @Test
  void status_forwardThroughEveryStepAndBack_thenStoredAndBoundedByTheEnds() {
    // Given — Kriterium 4: frei weiter und zurueck, immer genau eine Stufe.
    final long angebotId = angebot().id();

    // When — viermal weiter bis ABGERECHNET, dann noch einmal.
    for (int schritt = 0; schritt < 4; schritt++) {
      assertThat(schalte(angebotId, "weiter", AngebotResponse.class).getStatusCode())
          .isEqualTo(HttpStatus.OK);
    }
    final ResponseEntity<String> ueberDasEnde = schalte(angebotId, "weiter", String.class);
    final ResponseEntity<AngebotResponse> zurueck =
        schalte(angebotId, "zurueck", AngebotResponse.class);

    // Then
    assertThat(ueberDasEnde.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(Objects.requireNonNull(zurueck.getBody()).status())
        .isEqualTo(Angebotsstatus.ERLEDIGT);
    assertThat(
            jdbc.queryForObject(
                "SELECT status FROM angebot WHERE id = ?", String.class, Long.valueOf(angebotId)))
        .isEqualTo("ERLEDIGT");
  }

  @Test
  void statusZurueck_ofACreatedAngebot_thenAnswers409() {
    // Given
    final long angebotId = angebot().id();

    // When
    final ResponseEntity<String> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId + "/status/zurueck",
            HttpMethod.POST,
            new HttpEntity<>(null, Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
  }

  @Test
  void aendern_inTheLastStatus_thenStillAllowed() {
    // Given — Kriterium 5: auch ein abgerechnetes Angebot bleibt aenderbar.
    final long angebotId = angebot().id();
    jdbc.update("UPDATE angebot SET status = 'ABGERECHNET' WHERE id = ?", Long.valueOf(angebotId));

    // When
    final ResponseEntity<AngebotResponse> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(List.of(position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"))),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(antwort.getBody()).status())
        .isEqualTo(Angebotsstatus.ABGERECHNET);
  }

  @Test
  void angebote_thenListsTheAngeboteOfTheFirmaNewestFirst() {
    // Given — Kriterium 7: gleiches Datum, also entscheidet die hoehere Kennung.
    final long aelterer = angebot().id();
    final long juengerer = angebot().id();

    // When
    final FirmaAngeboteResponse liste =
        Objects.requireNonNull(
            ruf(
                    "/api/firmen/" + firmaId + "/angebote",
                    HttpMethod.GET,
                    null,
                    FirmaAngeboteResponse.class)
                .getBody());

    // Then
    assertThat(liste.angebote())
        .extracting(zeile -> Long.valueOf(zeile.id()))
        .containsExactly(Long.valueOf(juengerer), Long.valueOf(aelterer));
  }

  @Test
  void anlegen_withAContactOfTheFirma_thenAnswersCreatedAndNamesFirmaAndContact() {
    // When
    final ResponseEntity<AngebotResponse> antwort =
        anlegenMit(ansprechpartnerId, AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final AngebotResponse angelegt = Objects.requireNonNull(antwort.getBody());
    assertThat(angelegt.firmaId()).isEqualTo(firmaId);
    assertThat(angelegt.firmaName()).isEqualTo("Adler AG");
    assertThat(angelegt.ansprechpartnerId()).isEqualTo(ansprechpartnerId);
    assertThat(angelegt.ansprechpartnerName()).isEqualTo("Adler");
  }

  @Test
  void anlegen_withAContactOfAnotherFirma_thenAnswers422() {
    // When — als Text gelesen: Das Problemdokument traegt ein Zahlenfeld „status".
    final ResponseEntity<String> antwort = anlegenMit(fremderAnsprechpartnerId, String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    // Die Maske zeigt die Meldung am Feld und nicht als Sammelmeldung (Issue #138).
    assertThat(antwort.getBody())
        .contains("\"fieldErrors\"")
        .contains("ansprechpartnerId")
        .contains("Dieser Ansprechpartner steht für das Angebot nicht zur Wahl.");
  }

  @Test
  void stilllegen_ofTheFirma_thenBlocksAnlegenButNotAendern() {
    // Given — an eine stillgelegte Firma geht kein neues Angebot; ein bestehendes bleibt pflegbar.
    final long angebotId = angebot().id();
    jdbc.update("UPDATE firma SET aktiv = false WHERE id = ?", Long.valueOf(firmaId));

    // When
    final ResponseEntity<String> anlegen =
        ruf(
            "/api/firmen/" + firmaId + "/angebote",
            HttpMethod.POST,
            Map.of("titel", TITEL),
            String.class);
    final ResponseEntity<AngebotResponse> aendern =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(List.of(position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"))),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);

    // Then
    assertThat(anlegen.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(aendern.getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  @Test
  void aendern_withAPositionOfAnotherAngebot_thenAnswers422AndLeavesItUntouched() {
    // Given — ein fremdes Angebot mit einer Position, und ein eigenes daneben.
    final long fremdesAngebot = angebot().id();
    rest.exchange(
        "/api/angebote/" + fremdesAngebot,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(List.of(position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"))),
            Stand.aktuell(sitzung, jdbc, "angebot", fremdesAngebot)),
        AngebotResponse.class);
    final long fremdePosition = positionskennungen(fremdesAngebot).get(0).longValue();
    final long eigenesAngebot = angebot().id();

    // When — das eigene Angebot beruft sich auf die fremde Position.
    final ResponseEntity<String> antwort =
        rest.exchange(
            "/api/angebote/" + eigenesAngebot,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(List.of(positionMitKennung(fremdePosition, "Geraubt", "AUFWAND", "1.00"))),
                Stand.aktuell(sitzung, jdbc, "angebot", eigenesAngebot)),
            String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    // Die Maske zeigt die Meldung am Feld der Positionsliste (Issue #138).
    assertThat(antwort.getBody())
        .contains("\"fieldErrors\"")
        .contains("positionen")
        .contains("Die eingereichten Positionen passen nicht zu diesem Angebot.");
    // Die fremde Position haengt unveraendert an ihrem Angebot — nichts wurde geschrieben.
    assertThat(
            jdbc.queryForMap(
                "SELECT angebot_id, position, bezeichnung FROM angebot_position WHERE id = ?",
                Long.valueOf(fremdePosition)))
        .containsEntry("angebot_id", Long.valueOf(fremdesAngebot))
        .containsEntry("position", Integer.valueOf(1))
        .containsEntry("bezeichnung", "Konzeption");
    assertThat(bezeichnungenNachPlatz(eigenesAngebot)).isEmpty();
  }

  @Test
  void aendern_resubmittingThePositionsWithTheirIds_thenTheyKeepThem() {
    // Given — die dauerhafte Kennung ueber HTTP: gelesen, zurueckgeschickt, unveraendert.
    final long angebotId = angebot().id();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(
                List.of(
                    position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"),
                    position("Schulungstag", "FESTPREIS", "1.00", "PAUSCHAL"))),
            Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        AngebotResponse.class);
    final List<Long> vorher = positionskennungen(angebotId);

    // When — umgestellt, aber mit ihren Kennungen.
    final ResponseEntity<AngebotResponse> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(
                    List.of(
                        positionMitKennung(
                            vorher.get(1).longValue(), "Schulungstag", "FESTPREIS", "1.00"),
                        positionMitKennung(
                            vorher.get(0).longValue(), "Feinkonzept", "AUFWAND", "2.50"))),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(antwort.getBody()).positionen())
        .extracting(AngebotPositionResponse::id, AngebotPositionResponse::bezeichnung)
        .containsExactly(tuple(vorher.get(1), "Schulungstag"), tuple(vorher.get(0), "Feinkonzept"));
    assertThat(bezeichnungenNachPlatz(angebotId)).containsExactly("Schulungstag", "Feinkonzept");
  }

  @Test
  void angebotswege_withoutASession_thenUnauthorized() {
    // Given — jeder neue Pfad unter /api ist ohne Sitzung verschlossen.
    sitzung = new HttpHeaders();

    // When / Then
    assertThat(
            ruf("/api/firmen/" + firmaId + "/angebote", HttpMethod.GET, null, String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(ruf("/api/angebote/1", HttpMethod.GET, null, String.class).getStatusCode())
        .isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void aendern_settingTheInternalFlag_thenSwitchesTheAngebotAndItsStatusInTheDatabase() {
    // Given — Issue #227, Kriterium 8 von #207: Aus dem Angebot ist keine Rechnung entstanden, also
    // laesst sich das Kennzeichen setzen. Die Position traegt nur noch ihre Bezeichnung.
    final long angebotId = angebot().id();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(List.of(position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"))),
            Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        AngebotResponse.class);
    final long positionId = positionskennungen(angebotId).get(0).longValue();

    // When
    final ResponseEntity<AngebotResponse> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(List.of(positionMitNurBezeichnung(positionId, "Konzeption")), true),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    final AngebotResponse umgestellt = Objects.requireNonNull(antwort.getBody());
    assertThat(umgestellt.intern()).isTrue();
    assertThat(umgestellt.status()).isEqualTo(Angebotsstatus.LAEUFT);
    // Kriterium 8: Menge, Einheit und Preis stehen weiter in der Spalte, obwohl der Rumpf sie nicht
    // genannt hat — nur hier pruefbar, weil sie dort und nicht im Speicher stehen.
    assertThat(jdbc.queryForMap("SELECT intern FROM angebot WHERE id = ?", Long.valueOf(angebotId)))
        .containsEntry("intern", true);
    assertThat(
            jdbc.queryForMap(
                "SELECT menge, einheit, einzelpreis FROM angebot_position WHERE id = ?",
                Long.valueOf(positionId)))
        .containsEntry("menge", new BigDecimal("2.50"))
        .containsEntry("einheit", "PERSONENTAG")
        .containsEntry("einzelpreis", new BigDecimal("1000.01"));
  }

  @Test
  void aendern_ofAnInternalAngebotWithoutTheInternField_thenSwitchesItBackToACustomerOffer() {
    // Given — ein fehlendes Feld gilt als extern; das Angebot steht intern.
    final long angebotId = angebot().id();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(List.of(nurBezeichnung("Umbau der Ablage")), true),
            Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        AngebotResponse.class);

    // When — derselbe Weg ohne das Feld, dafuer mit allen vier Angaben.
    final ResponseEntity<AngebotResponse> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(List.of(position("Umbau der Ablage", "AUFWAND", "3.00", "STUNDE"))),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    final AngebotResponse zurueck = Objects.requireNonNull(antwort.getBody());
    assertThat(zurueck.intern()).isFalse();
    assertThat(zurueck.status()).isEqualTo(Angebotsstatus.BESTELLT);
  }

  @Test
  void aendern_ofACustomerOfferWithoutMenge_thenAnswers422AtThatFieldAndWritesNothing() {
    // Given — E7: Menge, Einheit und Preis sind keine Pflichtfelder der Bean-Validation mehr; die
    // Pflicht entscheidet der Anwendungsfall nach der Zielart und antwortet 422 statt 400.
    final long angebotId = angebot().id();

    // When
    final ResponseEntity<String> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(List.of(nurBezeichnung("Konzeption"))),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody()).contains("positionen[0].menge");
    assertThat(bezeichnungenNachPlatz(angebotId)).isEmpty();
  }

  @Test
  void aendern_ofAnInternalAngebotWithANewPosition_thenPrefillsAufwandStundeAndZero() {
    // Given — E8: Die vier Spalten bleiben pflichtig, also bekommt eine neue interne Position
    // Werte,
    // die nichts behaupten. Nur hier pruefbar: Sie stehen danach so in der Spalte.
    final long angebotId = angebot().id();

    // When
    final ResponseEntity<AngebotResponse> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(List.of(nurBezeichnung("Umbau der Ablage")), true),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(
            jdbc.queryForMap(
                "SELECT abrechnungsmodus, menge, einheit, einzelpreis FROM angebot_position"
                    + " WHERE angebot_id = ?",
                Long.valueOf(angebotId)))
        .containsEntry("abrechnungsmodus", "AUFWAND")
        .containsEntry("menge", new BigDecimal("0.00"))
        .containsEntry("einheit", "STUNDE")
        .containsEntry("einzelpreis", new BigDecimal("0.00"));
  }

  /** Dieselbe Position mit einem mitgeschickten Leistungsjahr (Issue #305). */
  private static Map<String, Object> imJahr(final Map<String, Object> position, final int jahr) {
    position.put("leistungsjahr", Integer.valueOf(jahr));
    return position;
  }

  private AngebotResponse lies(final long angebotId) {
    return Objects.requireNonNull(
        ruf("/api/angebote/" + angebotId, HttpMethod.GET, null, AngebotResponse.class).getBody());
  }

  @Test
  void aendern_withALeistungsjahr_thenItGoesRoundTripAndCanBeChanged() {
    // Given — Issue #305: Das Angebotsdatum liegt 2026, die Position kommt mit 2027 — wie im
    // Anlass von #302.
    final long angebotId = angebot().id();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(
                List.of(imJahr(position("Aufwaende Mai 2027", "AUFWAND", "135", "STUNDE"), 2027))),
            Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        AngebotResponse.class);
    final AngebotResponse angelegt = lies(angebotId);

    // When — dieselbe Position, das Jahr geaendert.
    final long kennung = Objects.requireNonNull(angelegt.positionen().get(0).id()).longValue();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(
                List.of(
                    imJahr(
                        positionMitKennung(kennung, "Aufwaende Mai 2027", "AUFWAND", "135"),
                        2028))),
            Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        AngebotResponse.class);
    final AngebotResponse geaendert = lies(angebotId);

    // Then
    assertThat(angelegt.positionen())
        .extracting(AngebotPositionResponse::leistungsjahr)
        .containsExactly("2027");
    assertThat(geaendert.positionen())
        .extracting(AngebotPositionResponse::id, AngebotPositionResponse::leistungsjahr)
        .containsExactly(tuple(Long.valueOf(kennung), "2028"));
    assertThat(
            jdbc.queryForObject(
                "SELECT leistungsjahr FROM angebot_position WHERE angebot_id = ?",
                Integer.class,
                Long.valueOf(angebotId)))
        .isEqualTo(2028);
  }

  @Test
  void aendern_changingOnlyTheLeistungsmonat_thenTheStandOfTheAngebotMovesOn() {
    // Given — #411, Kriterium 1; Plan #415, E9: Das Angebot zaehlt als Ganzes. Eine Position ohne
    // Monat ist gespeichert.
    final long angebotId = angebot().id();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            rumpf(List.of(position("Aufwaende Februar 2027", "AUFWAND", "135", "PERSONENTAG"))),
            Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        AngebotResponse.class);
    final AngebotResponse angelegt = lies(angebotId);
    final long kennung = Objects.requireNonNull(angelegt.positionen().get(0).id()).longValue();
    final Long vorher =
        jdbc.queryForObject(
            "SELECT version FROM angebot WHERE id = ?", Long.class, Long.valueOf(angebotId));

    // When — dieselbe Position, nur der Monat kommt dazu (#483).
    final Map<String, Object> imFebruar =
        positionMitKennung(kennung, "Aufwaende Februar 2027", "AUFWAND", "135");
    imFebruar.put("leistungsmonat", Integer.valueOf(2));
    final ResponseEntity<AngebotResponse> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(List.of(imFebruar)), Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            AngebotResponse.class);

    // Then — der neue Stand steht an der Zeile, und der Monat ist geschrieben.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM angebot WHERE id = ?", Long.class, Long.valueOf(angebotId)))
        .isEqualTo(Objects.requireNonNull(vorher).longValue() + 1);
    assertThat(angelegt.positionen())
        .extracting(AngebotPositionResponse::leistungsmonat)
        .containsExactly((Integer) null);
    assertThat(lies(angebotId).positionen())
        .extracting(AngebotPositionResponse::id, AngebotPositionResponse::leistungsmonat)
        .containsExactly(tuple(Long.valueOf(kennung), Integer.valueOf(2)));
  }

  @Test
  void aendern_withALeistungsjahrOutsideTheBounds_thenAnswers400AndWritesNothing() {
    // Given — E10: Die Grenze steht an der Anfrage; die Datenbank sieht den Tippfehler nie.
    final long angebotId = angebot().id();

    // When
    final ResponseEntity<String> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(
                rumpf(
                    List.of(
                        imJahr(position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG"), 2100))),
                Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
            String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(antwort.getBody()).contains("positionen[0].leistungsjahr");
    assertThat(bezeichnungenNachPlatz(angebotId)).isEmpty();
  }

  /** Die Kopfzeilen einer Sitzung samt {@code If-Match} auf einen frei gewaehlten Stand (E2). */
  private static HttpHeaders aufStand(final HttpHeaders kopf, final long version) {
    final HttpHeaders mitStand = new HttpHeaders();
    mitStand.putAll(kopf);
    mitStand.setIfMatch("\"" + version + "\"");
    return mitStand;
  }

  private ResponseEntity<String> aendernAufStand(
      final HttpHeaders kopf, final long angebotId, final long version, final Object rumpf) {
    return rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(rumpf, aufStand(kopf, version)),
        String.class);
  }

  private long kontoZu(final String mail) {
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT id FROM account WHERE email = ?", Long.class, mail))
        .longValue();
  }

  @Test
  void aendern_givenZweitesSpeichernWirdAbgewiesen_thenBensChangeIsRejectedAndAnnasPriceStays()
      throws Exception {
    // Given — #411, Szenario „Zweites Speichern wird abgewiesen": Anna und Ben haben dasselbe
    // Angebot auf Stand 0 geoeffnet. Das angemeldete Konto des Tests ist Anna.
    jdbc.update("UPDATE account SET display_name = 'Anna' WHERE email = ?", MAIL);
    accounts.save(Konten.neu("ben@example.org", ANGELEGT));
    jdbc.update("UPDATE account SET display_name = 'Ben' WHERE email = 'ben@example.org'");
    final HttpHeaders ben = Anmeldung.perCode(rest, jdbc, hasher, "ben@example.org");
    final long angebotId = angebot().id();
    final Map<String, Object> annasPreis =
        rumpf(List.of(position("Konzeption", "AUFWAND", "2.50", "PERSONENTAG")));
    final Map<String, Object> bensTitel = rumpf(List.of());
    bensTitel.put("titel", "Bens Titel");

    // When — Anna speichert zuerst, Ben danach auf dem alten Stand.
    final ResponseEntity<String> anna = aendernAufStand(sitzung, angebotId, 0L, annasPreis);
    final ResponseEntity<String> abgewiesen = aendernAufStand(ben, angebotId, 0L, bensTitel);

    // Then — Bens Aenderung ist abgewiesen, nennt Anna und den Zeitpunkt, und Annas Preis bleibt.
    assertThat(anna.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(abgewiesen.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    final JsonNode konflikt = json.readTree(abgewiesen.getBody()).path("konflikt");
    assertThat(konflikt.path("art").asText()).isEqualTo("veraltet");
    assertThat(konflikt.path("geaendertVon").asText()).isEqualTo("Anna");
    assertThat(konflikt.path("eigenesFenster").asBoolean()).isFalse();
    assertThat(Instant.parse(konflikt.path("geaendertAm").asText()))
        .isEqualTo(
            Objects.requireNonNull(
                    jdbc.queryForObject(
                        "SELECT updated_at FROM angebot WHERE id = ?",
                        OffsetDateTime.class,
                        Long.valueOf(angebotId)))
                .toInstant());
    assertThat(bezeichnungenNachPlatz(angebotId)).containsExactly("Konzeption");
    assertThat(
            jdbc.queryForObject(
                "SELECT titel FROM angebot WHERE id = ?", String.class, Long.valueOf(angebotId)))
        .isEqualTo(TITEL);
    assertThat(
            jdbc.queryForObject(
                "SELECT geaendert_von FROM angebot WHERE id = ?",
                Long.class,
                Long.valueOf(angebotId)))
        .isEqualTo(kontoZu(MAIL));
  }

  @Test
  void aendern_givenZweiFensterDerselbenPerson_thenEigenesFenster() throws Exception {
    // Given — #411, Szenario „Zwei Fenster derselben Person": dieselbe Sitzung, zwei Fenster auf
    // Stand 0.
    final long angebotId = angebot().id();
    final Map<String, Object> ersteFenster =
        rumpf(List.of(position("Konzeption", "AUFWAND", "3.00", "PERSONENTAG")));
    final Map<String, Object> zweitesFenster = rumpf(List.of());
    zweitesFenster.put("titel", "Aus dem zweiten Fenster");

    // When
    final ResponseEntity<String> erstes = aendernAufStand(sitzung, angebotId, 0L, ersteFenster);
    final ResponseEntity<String> zweites = aendernAufStand(sitzung, angebotId, 0L, zweitesFenster);

    // Then — der Server entscheidet, dass es das eigene Fenster war (E15).
    assertThat(erstes.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(json.readTree(erstes.getBody()).path("version").asLong()).isEqualTo(1L);
    assertThat(zweites.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(json.readTree(zweites.getBody()).path("konflikt").path("eigenesFenster").asBoolean())
        .isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT titel FROM angebot WHERE id = ?", String.class, Long.valueOf(angebotId)))
        .isEqualTo(TITEL);
  }

  @Test
  void aendern_withoutIfMatch_thenAnswers428AndWritesNothing() {
    // Given — E3: Ohne vorgelegten Stand wird nicht geschrieben.
    final long angebotId = angebot().id();
    final Map<String, Object> neuerTitel = rumpf(List.of());
    neuerTitel.put("titel", "Ohne Stand");

    // When
    final ResponseEntity<String> antwort =
        ruf("/api/angebote/" + angebotId, HttpMethod.PUT, neuerTitel, String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.PRECONDITION_REQUIRED);
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM angebot WHERE id = ?", Long.class, Long.valueOf(angebotId)))
        .isZero();
  }

  @Test
  void save_givenTwoTransactionsOnTheSameRow_thenTheSecondFailsAndTheFirstStays() {
    // Given — E1: Der Vergleich im Anwendungsfall faengt den Regelfall; der Zaehler an der Zeile
    // faengt das Rennen dazwischen. Beide Transaktionen lesen Stand 0, die erste schreibt und
    // schliesst ab, die zweite schreibt danach auf dem alten Stand.
    final long angebotId = angebot().id();
    final long konto = kontoZu(MAIL);
    final TransactionTemplate zweite = new TransactionTemplate(transaktionen);
    final TransactionTemplate erste = new TransactionTemplate(transaktionen);
    erste.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

    // When / Then
    assertThatThrownBy(
            () ->
                zweite.executeWithoutResult(
                    aussen -> {
                      final Angebot gelesen = angebote.findById(angebotId).orElseThrow();
                      erste.executeWithoutResult(
                          innen -> angebote.save(mitTitel(angebotId, "Erste", konto)));
                      angebote.save(mitTitel(gelesen, "Zweite", konto));
                    }))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT titel FROM angebot WHERE id = ?", String.class, Long.valueOf(angebotId)))
        .isEqualTo("Erste");
    assertThat(
            jdbc.queryForObject(
                "SELECT version FROM angebot WHERE id = ?", Long.class, Long.valueOf(angebotId)))
        .isEqualTo(1L);
  }

  private Angebot mitTitel(final long angebotId, final String titel, final long konto) {
    return mitTitel(angebote.findById(angebotId).orElseThrow(), titel, konto);
  }

  private Angebot mitTitel(final Angebot angebot, final String titel, final long konto) {
    return angebot
        .geaendert(
            angebot.angebotDatum(),
            angebot.gueltigBis(),
            angebot.ansprechpartnerId(),
            titel,
            angebot.beschreibung(),
            angebot.positionen(),
            clock.instant())
        .durch(konto);
  }
}
