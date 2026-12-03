package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Stand;
import org.mwolff.fbcrm.angebot.web.AngebotResponse;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.Konten;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.auth.domain.Role;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.rechnung.domain.Angebotsnummernkreis;
import org.mwolff.fbcrm.rechnung.domain.Nummernkreis;
import org.mwolff.fbcrm.rechnung.web.AngebotsdokumentResponse;
import org.mwolff.fbcrm.rechnung.web.AngebotseinstellungenResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Die Einstellungen und der Nummernkreis der Angebote gegen eine echte PostgreSQL-Instanz
 * (fachliche Quelle #504, Kriterien 16 bis 18; Plan #578, E4, E5, E14, E15).
 *
 * <p>Hier steht, was am Zusammenspiel von Schnittstelle, Zugangsregel, Transaktion und Schema
 * haengt: die Vorgabe der Migration, die Trennung von Angebots- und Rechnungskreis, der Zaehler je
 * Jahr samt Sperre, der Bearbeitungsstand der Zeile und die Rollen.
 *
 * <p>Ob ein geaendertes Muster erst fuer die naechste vergebene Nummer gilt (Kriterium 17, Satz 2),
 * steht im Paket des Erzeugens: Dafuer braucht es eine vergebene Nummer.
 */
class AngebotseinstellungenIT extends AbstractIntegrationTest {

  private static final String PFAD = "/api/angebot/einstellungen";
  private static final String C_LEVEL = "chefin@example.org";
  private static final String EMPLOYEE = "anna@example.org";
  private static final String READ_ONLY = "ben@example.org";
  private static final Instant ANGELEGT = Instant.parse("2026-09-01T08:00:00Z");
  private static final int JAHR = 2026;
  private static final int FOLGEJAHR = 2027;
  private static final Duration GEDULD = Duration.ofSeconds(30);

  private final TestRestTemplate rest;
  private final AccountRepository accounts;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;
  private final Angebotsnummernkreis angebotskreis;
  private final Nummernkreis rechnungskreis;
  private final TransactionTemplate transaktion;

  private HttpHeaders cLevel = new HttpHeaders();
  private HttpHeaders employee = new HttpHeaders();
  private HttpHeaders readOnly = new HttpHeaders();

  @Autowired
  AngebotseinstellungenIT(
      final TestRestTemplate rest,
      final AccountRepository accounts,
      final SecretHasher hasher,
      final JdbcTemplate jdbc,
      final Angebotsnummernkreis angebotskreis,
      final Nummernkreis rechnungskreis,
      final TransactionTemplate transaktion) {
    this.rest = rest;
    this.accounts = accounts;
    this.hasher = hasher;
    this.jdbc = jdbc;
    this.angebotskreis = angebotskreis;
    this.rechnungskreis = rechnungskreis;
    this.transaktion = transaktion;
  }

  @BeforeEach
  void stelleDenStandDerMigrationHerUndMeldeAn() {
    jdbc.execute(
        "TRUNCATE rechnung_position, rechnung, angebot_position, angebot, ansprechpartner, firma"
            + " RESTART IDENTITY CASCADE");
    jdbc.execute("DELETE FROM angebot_einstellungen");
    jdbc.execute("INSERT INTO angebot_einstellungen DEFAULT VALUES");
    jdbc.execute("DELETE FROM angebot_nummernkreis");
    jdbc.execute("DELETE FROM rechnung_einstellungen");
    jdbc.execute("INSERT INTO rechnung_einstellungen DEFAULT VALUES");
    jdbc.execute("DELETE FROM rechnung_nummernkreis");
    leereKonten(jdbc);
    accounts.save(Konten.mit(null, C_LEVEL, Role.C_LEVEL, true, 0, ANGELEGT));
    accounts.save(Konten.mit(null, EMPLOYEE, Role.EMPLOYEE, true, 0, ANGELEGT));
    accounts.save(Konten.mit(null, READ_ONLY, Role.READ_ONLY, true, 0, ANGELEGT));
    cLevel = Anmeldung.perCode(rest, jdbc, hasher, C_LEVEL);
    employee = Anmeldung.perCode(rest, jdbc, hasher, EMPLOYEE);
    readOnly = Anmeldung.perCode(rest, jdbc, hasher, READ_ONLY);
  }

  private <T> ResponseEntity<T> ruf(
      final HttpMethod methode, final Object rumpf, final Class<T> typ, final HttpHeaders kopf) {
    return rest.exchange(PFAD, methode, new HttpEntity<>(rumpf, kopf), typ);
  }

  private AngebotseinstellungenResponse lies() {
    return Objects.requireNonNull(
        ruf(HttpMethod.GET, null, AngebotseinstellungenResponse.class, cLevel).getBody());
  }

  /** Schreibt als {@code sitzung} auf dem aktuellen Stand der Zeile, wie die Maske. */
  private ResponseEntity<String> schreibe(
      final HttpHeaders sitzung, final String muster, final int nummer) {
    return ruf(
        HttpMethod.PUT,
        Map.of("nummerMuster", muster, "naechsteNummer", nummer),
        String.class,
        Stand.aktuell(sitzung, jdbc, "angebot_einstellungen", 1L));
  }

  private HttpHeaders aufStand(final long version) {
    final HttpHeaders kopf = new HttpHeaders();
    kopf.putAll(cLevel);
    kopf.setIfMatch("\"" + version + "\"");
    return kopf;
  }

  private int zieheAngebot(final int jahr) {
    return transaktion.execute(status -> Integer.valueOf(angebotskreis.ziehe(jahr))).intValue();
  }

  private int zieheRechnung(final int jahr) {
    return transaktion.execute(status -> Integer.valueOf(rechnungskreis.ziehe(jahr))).intValue();
  }

  private String zeile(final String tabelle) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT coalesce(string_agg(t::text, '|' ORDER BY t::text), '') FROM " + tabelle + " t",
            String.class));
  }

  private static int laufendesJahr() {
    return LocalDate.now(Geschaeftszone.ZONE).getYear();
  }

  /** Legt ein Angebot an, das genau diese Angebotsnummer traegt. */
  private void angebotMitNummer(final String nummer) {
    final Long firmaId =
        jdbc.queryForObject(
            "INSERT INTO firma (name) VALUES ('Adler AG') RETURNING id", Long.class);
    jdbc.update(
        """
        INSERT INTO angebot (firma_id, status, angebot_datum, nummer)
        VALUES (?, 'ANGELEGT', CURRENT_DATE, ?)
        """,
        firmaId,
        nummer);
  }

  @Test
  void lesen_givenTheFreshInstance_thenAnswersWithTheDefaultPatternAndNumberOne() {
    // When — Kriterium 16: ohne vorherige Einstellung.
    final AngebotseinstellungenResponse gelesen = lies();

    // Then
    assertThat(gelesen.nummerMuster()).isEqualTo("AN-{JJJJ}-{NNNN}");
    assertThat(gelesen.naechsteNummer()).isEqualTo(1);
    assertThat(gelesen.version()).isZero();
  }

  @Test
  void pflegen_thenTheNextReadAnswersWithTheStoredValuesAndARaisedVersion() {
    // When
    final ResponseEntity<String> antwort = schreibe(cLevel, "A{JJ}-{NNN}", 4);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    final AngebotseinstellungenResponse gelesen = lies();
    assertThat(gelesen.nummerMuster()).isEqualTo("A{JJ}-{NNN}");
    assertThat(gelesen.naechsteNummer()).isEqualTo(4);
    assertThat(gelesen.version()).isEqualTo(1L);
    assertThat(zieheAngebot(laufendesJahr())).isEqualTo(4);
  }

  @Test
  void ziehe_inTheAngebotCircle_thenTheRechnungCircleStaysAndViceVersa() {
    // Given — Kriterium 17: getrennte Kreise.
    zieheAngebot(JAHR);
    zieheAngebot(JAHR);

    // When / Then — die Rechnung beginnt unberuehrt bei 1 …
    assertThat(zieheRechnung(JAHR)).isEqualTo(1);
    assertThat(rechnungskreis.lies(JAHR)).isEqualTo(2);

    // … und das Ziehen der Rechnung verbraucht keine Angebotsnummer.
    zieheRechnung(JAHR);
    assertThat(angebotskreis.lies(JAHR)).isEqualTo(3);
    assertThat(zieheAngebot(JAHR)).isEqualTo(3);
  }

  @Test
  void pflegen_thenLeavesTheRechnungSettingsAndTheirCircle() {
    // Given — Kriterium 17: die Einstellungen des einen beruehren den anderen nicht.
    zieheRechnung(laufendesJahr());
    final String einstellungenVorher = zeile("rechnung_einstellungen");
    final String kreisVorher = zeile("rechnung_nummernkreis");

    // When
    assertThat(schreibe(cLevel, "AN-{NNNN}-{JJ}", 9).getStatusCode()).isEqualTo(HttpStatus.OK);

    // Then
    assertThat(zeile("rechnung_einstellungen")).isEqualTo(einstellungenVorher);
    assertThat(zeile("rechnung_nummernkreis")).isEqualTo(kreisVorher);
  }

  @Test
  void ziehe_overTheTurnOfTheYear_thenEachYearCountsOnItsOwn() {
    // Given — Kriterium 16: der Kreis zaehlt auch ueber den Jahreswechsel wie der der Rechnung.
    assertThat(zieheAngebot(JAHR)).isEqualTo(1);
    assertThat(zieheAngebot(JAHR)).isEqualTo(2);

    // When / Then — ein neues Jahr beginnt bei 1, das alte zaehlt weiter.
    assertThat(zieheAngebot(FOLGEJAHR)).isEqualTo(1);
    assertThat(zieheAngebot(JAHR)).isEqualTo(3);
    assertThat(zieheAngebot(FOLGEJAHR)).isEqualTo(2);
  }

  @Test
  void ziehe_twiceAtTheSameTime_thenTwoDifferentNumbers() throws Exception {
    // Given — Kriterium 5: keine Nummer doppelt, auch bei gleichzeitiger Vergabe.
    final CountDownLatch start = new CountDownLatch(1);

    // When
    final List<Integer> gezogen;
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      final Future<Integer> erster = pool.submit(() -> nachDemStartschuss(start));
      final Future<Integer> zweiter = pool.submit(() -> nachDemStartschuss(start));
      start.countDown();
      gezogen =
          List.of(
              erster.get(GEDULD.toSeconds(), TimeUnit.SECONDS),
              zweiter.get(GEDULD.toSeconds(), TimeUnit.SECONDS));
    }

    // Then
    assertThat(gezogen).containsExactlyInAnyOrder(Integer.valueOf(1), Integer.valueOf(2));
    assertThat(angebotskreis.lies(JAHR)).isEqualTo(3);
  }

  private Integer nachDemStartschuss(final CountDownLatch start) throws InterruptedException {
    start.await();
    return Integer.valueOf(zieheAngebot(JAHR));
  }

  @Test
  void pflegen_onAnOutdatedStand_thenAnswers409AndChangesNothing() {
    // Given — zwei Masken auf demselben Stand; die erste speichert.
    final long geoeffnet = lies().version();
    assertThat(
            ruf(
                    HttpMethod.PUT,
                    Map.of("nummerMuster", "A-{NNNN}", "naechsteNummer", 3),
                    String.class,
                    aufStand(geoeffnet))
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    final String einstellungenVorher = zeile("angebot_einstellungen");
    final String kreisVorher = zeile("angebot_nummernkreis");

    // When — die zweite speichert auf dem Stand, den sie geoeffnet hat.
    final ResponseEntity<String> antwort =
        ruf(
            HttpMethod.PUT,
            Map.of("nummerMuster", "B-{NNNN}", "naechsteNummer", 9),
            String.class,
            aufStand(geoeffnet));

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(antwort.getBody()).contains("\"konflikt\"").contains("veraltet");
    assertThat(zeile("angebot_einstellungen")).isEqualTo(einstellungenVorher);
    assertThat(zeile("angebot_nummernkreis")).isEqualTo(kreisVorher);
  }

  @Test
  void pflegen_asEmployee_thenForbiddenAndNothingChanges() {
    // Given — Kriterium 18; E15.
    final String vorher = zeile("angebot_einstellungen");

    // When / Then
    assertThat(schreibe(employee, "A-{NNNN}", 3).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(zeile("angebot_einstellungen")).isEqualTo(vorher);
    assertThat(zeile("angebot_nummernkreis")).isEmpty();
  }

  @Test
  void pflegen_asReadOnly_thenForbiddenAndNothingChanges() {
    // Given
    final String vorher = zeile("angebot_einstellungen");

    // When / Then
    assertThat(schreibe(readOnly, "A-{NNNN}", 3).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(zeile("angebot_einstellungen")).isEqualTo(vorher);
    assertThat(zeile("angebot_nummernkreis")).isEmpty();
  }

  @Test
  void lesen_asReadOnly_thenReadsThem() {
    // When / Then — Kriterium 18: ReadOnly liest die Einstellungen.
    assertThat(ruf(HttpMethod.GET, null, String.class, readOnly).getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  @Test
  void lesen_asEmployee_thenForbidden() {
    // When / Then — Kriterium 18: einem Employee steht die Administration nicht offen.
    assertThat(ruf(HttpMethod.GET, null, String.class, employee).getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  @Test
  void pflegen_givenANummerAnExistingAngebotCarries_thenAnswers422OnTheField() {
    // Given — die 1 des laufenden Jahres traegt schon ein Angebot, in anderer Schreibweise.
    angebotMitNummer("an-%d-0001".formatted(Integer.valueOf(laufendesJahr())));

    // When
    final ResponseEntity<String> antwort = schreibe(cLevel, "AN-{JJJJ}-{NNNN}", 1);

    // Then — abgewiesen am Feld, und nichts gespeichert.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody()).contains("\"fieldErrors\"").contains("\"naechsteNummer\"");
    assertThat(lies().version()).isZero();
    assertThat(zeile("angebot_nummernkreis")).isEmpty();
  }

  @Test
  void geaendertesMusterGiltErstFuerDieNaechsteNummer() {
    // Given — ein Angebot hat seine Nummer nach der Vorgabe bekommen (Kriterium 17, Satz 2).
    final long firmaId = dokumentfaehigeFirma();
    final long erstes = angebotMitPosition(firmaId);
    final long zweites = angebotMitPosition(firmaId);
    final String alte = "AN-%d-0001".formatted(Integer.valueOf(laufendesJahr()));
    assertThat(erzeugeDokument(erstes).angebotsnummer()).isEqualTo(alte);

    // When — Muster und naechste Nummer aendern sich.
    assertThat(schreibe(cLevel, "A{JJ}-{NNN}", 5).getStatusCode()).isEqualTo(HttpStatus.OK);

    // Then — die vergebene bleibt, das naechste Angebot bekommt die neue Form.
    final String neue = "A%02d-005".formatted(Integer.valueOf(laufendesJahr() % 100));
    assertThat(erzeugeDokument(zweites).angebotsnummer()).isEqualTo(neue);
    assertThat(erzeugeDokument(erstes).angebotsnummer()).isEqualTo(alte);
    assertThat(angebotsnummer(erstes)).isEqualTo(alte);
    assertThat(angebotsnummer(zweites)).isEqualTo(neue);
  }

  /** Eigene Angaben und eine Firma in Deutschland, mit allem, was ein Angebotsdokument braucht. */
  private long dokumentfaehigeFirma() {
    final Map<String, Object> eigene = new LinkedHashMap<>();
    eigene.put("name", "Manfred Wolff");
    eigene.put("strasse", "Am Deich 2");
    eigene.put("plz", "28199");
    eigene.put("ort", "Bremen");
    eigene.put("land", "DE");
    assertThat(
            rest.exchange(
                    "/api/eigene-angaben",
                    HttpMethod.PUT,
                    new HttpEntity<>(eigene, Stand.aktuell(cLevel, jdbc, "eigene_angaben", 1L)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    final Map<String, Object> firma = new LinkedHashMap<>();
    firma.put("name", "Adler AG");
    firma.put("strasse", "Hauptstrasse 1");
    firma.put("plz", "28195");
    firma.put("ort", "Bremen");
    firma.put("land", "DE");
    rest.exchange("/api/firmen", HttpMethod.POST, new HttpEntity<>(firma, employee), String.class);
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT id FROM firma WHERE name = 'Adler AG'", Long.class))
        .longValue();
  }

  /** Ein angelegtes Angebot mit einer Position. */
  private long angebotMitPosition(final long firmaId) {
    final long angebotId =
        Objects.requireNonNull(
                rest.exchange(
                        "/api/firmen/" + firmaId + "/angebote",
                        HttpMethod.POST,
                        new HttpEntity<>(Map.of("titel", "Website-Relaunch"), employee),
                        AngebotResponse.class)
                    .getBody())
            .id();
    final Map<String, Object> position = new LinkedHashMap<>();
    position.put("bezeichnung", "Beratung");
    position.put("abrechnungsmodus", "AUFWAND");
    position.put("menge", "10.00");
    position.put("einheit", "STUNDE");
    position.put("einzelpreis", "100.00");
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("angebotDatum", LocalDate.now(Geschaeftszone.ZONE).toString());
    rumpf.put("titel", "Website-Relaunch");
    rumpf.put("positionen", List.of(position));
    assertThat(
            rest.exchange(
                    "/api/angebote/" + angebotId,
                    HttpMethod.PUT,
                    new HttpEntity<>(rumpf, Stand.aktuell(employee, jdbc, "angebot", angebotId)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    return angebotId;
  }

  private AngebotsdokumentResponse erzeugeDokument(final long angebotId) {
    final ResponseEntity<AngebotsdokumentResponse> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId + "/dokument",
            HttpMethod.POST,
            new HttpEntity<>(null, Stand.aktuell(employee, jdbc, "angebot", angebotId)),
            AngebotsdokumentResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return Objects.requireNonNull(antwort.getBody());
  }

  private String angebotsnummer(final long angebotId) {
    return Objects.requireNonNull(
        jdbc.queryForObject(
            "SELECT nummer FROM angebot WHERE id = ?", String.class, Long.valueOf(angebotId)));
  }
}
