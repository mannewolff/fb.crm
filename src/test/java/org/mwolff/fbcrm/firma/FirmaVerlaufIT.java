package org.mwolff.fbcrm.firma;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.angebot.web.AngebotKommentareResponse;
import org.mwolff.fbcrm.angebot.web.AngebotResponse;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.mwolff.fbcrm.firma.web.AnsprechpartnerResponse;
import org.mwolff.fbcrm.firma.web.FirmaResponse;
import org.mwolff.fbcrm.firma.web.FirmaVerlaufResponse;
import org.mwolff.fbcrm.firma.web.FirmaVerlaufseintragResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;

/**
 * Der Verlauf an der Firma ueber HTTP, mit Sitzungen mehrerer Konten und gegen eine echte
 * PostgreSQL-Instanz (Issue #533; Plan #527, E5, E6, E7, E10, E11, E12; fachliche Quelle #500).
 *
 * <p>Hier stehen die fuenf Szenarien der fachlichen Quelle und die Kriterien, die erst im
 * Zusammenspiel von Datenbank, Sitzung und Konten pruefbar sind: der Fall „geloescht" beim Aendern
 * und Loeschen (Kriterium 10), getrennte Staende von Verlauf und Firma (Kriterium 11), der Verlauf
 * an einer stillgelegten Firma (Kriterium 12), der aktuelle Name des Ansprechpartners (Kriterium
 * 13) und der aktuelle Name des Verfassers (Kriterium 14).
 *
 * <p>Jedes Konto meldet sich mit eigener Sitzung an; die Rolle steht in der Zeile des Kontos. Die
 * Zeilen und Staende werden ueber {@link JdbcTemplate} gelesen, damit ein abgewiesener Aufruf
 * nachweislich nichts geaendert hat.
 *
 * <p><b>Die Uhr ist stellbar</b> ({@link StellbareUhr}, als Bean {@code clock} ueber {@link
 * TestBean}): Sie laeuft wie die Uhr der Anwendung, bis ein Fall sie auf einen festen Zeitpunkt
 * stellt. So entsteht der Eintrag der Kollegin „gestern" auf dem Weg, den auch die Anwendung nimmt,
 * statt nachtraeglich per SQL (Issue #561). Der eigene Anwendungskontext dieser Klasse ist der
 * Preis dafuer.
 */
class FirmaVerlaufIT extends AbstractIntegrationTest {

  private static final String TELEFONAT = "Am Telefon: Start erst im Januar, Angebot bis Freitag";

  /** Der feste Zeitpunkt, zu dem die Kollegin ihren Eintrag „gestern" geschrieben hat. */
  private static final Instant GESTERN = Instant.parse("2026-11-30T15:42:00Z");

  private static final String GELOESCHT = "\"art\":\"gelöscht\"";

  /** Die Uhr der Anwendung in diesem Kontext; ersetzt die Bean {@code clock} aus TimeConfig. */
  @TestBean(name = "clock", methodName = "stellbareUhr")
  private Clock uhr;

  private final TestRestTemplate rest;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  private HttpHeaders sitzung = new HttpHeaders();
  private long firmaId;
  private long anna;
  private long bernd;

  @Autowired
  FirmaVerlaufIT(final TestRestTemplate rest, final SecretHasher hasher, final JdbcTemplate jdbc) {
    this.rest = rest;
    this.hasher = hasher;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereDenBestandUndMeldeAn() {
    jdbc.execute(
        "TRUNCATE firma_verlauf, angebot_kommentar, angebot_position, angebot, ansprechpartner,"
            + " firma RESTART IDENTITY CASCADE");
    leereKonten(jdbc);
    konto("ich@example.org", "Ich", "EMPLOYEE");
    sitzung = anmelden("ich@example.org");
    firmaId =
        Objects.requireNonNull(
                ruf("/api/firmen", HttpMethod.POST, firmaRumpf("Adler AG"), FirmaResponse.class)
                    .getBody())
            .id();
    anna = ansprechpartner("Anna", "Adler");
    bernd = ansprechpartner("Bernd", "Berg");
  }

  // ---------------------------------------------------------------- Uhr

  /** Die Fabrik der Bean {@code clock} fuer diesen Kontext (siehe {@link TestBean}). */
  static Clock stellbareUhr() {
    return new StellbareUhr();
  }

  private StellbareUhr uhr() {
    return (StellbareUhr) uhr;
  }

  /**
   * Eine Uhr, die wie die Uhr der Anwendung laeuft (mikrosekundengenau), bis sie auf einen festen
   * Zeitpunkt gestellt wird. Eine Fassung in anderer Zone ({@link #withZone}) teilt den festen
   * Zeitpunkt mit ihr. Die Anfragen laufen in den Threads des Servers, darum steht er in einer
   * {@link AtomicReference}.
   */
  static final class StellbareUhr extends Clock {

    private static final Clock LAUFEND = Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));

    private final ZoneId zone;
    private final AtomicReference<@Nullable Instant> fest;

    StellbareUhr() {
      this(ZoneOffset.UTC, new AtomicReference<>());
    }

    private StellbareUhr(final ZoneId zone, final AtomicReference<@Nullable Instant> fest) {
      this.zone = zone;
      this.fest = fest;
    }

    /** Haelt die Uhr auf dem genannten Zeitpunkt an. */
    void stelleAuf(final Instant zeitpunkt) {
      fest.set(zeitpunkt);
    }

    /** Laesst die Uhr wieder mit der Zeit laufen. */
    void laufeWeiter() {
      fest.set(null);
    }

    @Override
    public ZoneId getZone() {
      return zone;
    }

    @Override
    public Clock withZone(final ZoneId andere) {
      return new StellbareUhr(andere, fest);
    }

    @Override
    public Instant instant() {
      final @Nullable Instant angehalten = fest.get();
      return angehalten == null ? LAUFEND.instant() : angehalten;
    }
  }

  // ---------------------------------------------------------------- Helfer

  private long konto(final String email, final String name, final String rolle) {
    return Objects.requireNonNull(
            jdbc.queryForObject(
                "INSERT INTO account (email, display_name, role) VALUES (?, ?, ?) RETURNING id",
                Long.class,
                email,
                name,
                rolle))
        .longValue();
  }

  private HttpHeaders anmelden(final String email) {
    return Anmeldung.perCode(rest, jdbc, hasher, email);
  }

  /** Legt die Kollegin als Employee an und liefert ihre Sitzung. */
  private HttpHeaders kollegin() {
    konto("kati@example.org", "Kati", "EMPLOYEE");
    return anmelden("kati@example.org");
  }

  private <T> ResponseEntity<T> ruf(
      final String pfad,
      final HttpMethod methode,
      final @Nullable Object rumpf,
      final Class<T> typ) {
    return rest.exchange(pfad, methode, new HttpEntity<>(rumpf, sitzung), typ);
  }

  /** Ein Aufruf auf dem genannten Stand, vorgelegt als {@code If-Match}. */
  private <T> ResponseEntity<T> aufStand(
      final long version,
      final String pfad,
      final HttpMethod methode,
      final @Nullable Object rumpf,
      final Class<T> typ) {
    final HttpHeaders kopf = new HttpHeaders();
    kopf.putAll(sitzung);
    kopf.setIfMatch("\"" + version + "\"");
    return rest.exchange(pfad, methode, new HttpEntity<>(rumpf, kopf), typ);
  }

  private long ansprechpartner(final String vorname, final String nachname) {
    return Objects.requireNonNull(
            ruf(
                    "/api/firmen/" + firmaId + "/ansprechpartner",
                    HttpMethod.POST,
                    Map.of("vorname", vorname, "nachname", nachname),
                    AnsprechpartnerResponse.class)
                .getBody())
        .id();
  }

  private FirmaResponse firma() {
    return Objects.requireNonNull(
        ruf("/api/firmen/" + firmaId, HttpMethod.GET, null, FirmaResponse.class).getBody());
  }

  private AnsprechpartnerResponse ansprechpartnerIn(
      final FirmaResponse firma, final long ansprechpartnerId) {
    return firma.ansprechpartner().stream()
        .filter(person -> person.id() == ansprechpartnerId)
        .findFirst()
        .orElseThrow();
  }

  private String verlauf() {
    return "/api/firmen/" + firmaId + "/verlauf";
  }

  private String eintrag(final long eintragId) {
    return verlauf() + "/" + eintragId;
  }

  private static Map<String, Object> rumpf(
      final String text, final @Nullable Long ansprechpartnerId) {
    final Map<String, Object> rumpf = new HashMap<>();
    rumpf.put("text", text);
    rumpf.put("ansprechpartnerId", ansprechpartnerId);
    return rumpf;
  }

  private ResponseEntity<FirmaVerlaufseintragResponse> schreibe(
      final String text, final @Nullable Long ansprechpartnerId) {
    return ruf(
        verlauf(),
        HttpMethod.POST,
        rumpf(text, ansprechpartnerId),
        FirmaVerlaufseintragResponse.class);
  }

  private FirmaVerlaufseintragResponse geschrieben(final String text) {
    return Objects.requireNonNull(schreibe(text, null).getBody());
  }

  private List<FirmaVerlaufseintragResponse> liste() {
    return Objects.requireNonNull(
            ruf(verlauf(), HttpMethod.GET, null, FirmaVerlaufResponse.class).getBody())
        .eintraege();
  }

  private long zeilen() {
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT count(*) FROM firma_verlauf", Long.class))
        .longValue();
  }

  private Instant zeitpunkt(final String spalte, final long eintragId) {
    return Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT " + spalte + " FROM firma_verlauf WHERE id = ?",
                OffsetDateTime.class,
                Long.valueOf(eintragId)))
        .toInstant();
  }

  private static Map<String, Object> firmaRumpf(final String name) {
    return Map.of("name", name, "land", "DE");
  }

  // ---------------------------------------------------------------- Szenarien

  @Test
  @DisplayName("Szenario: Ein Telefonat an der Firma festhalten")
  void szenarioTelefonatFesthalten() {
    // Given — ich bin Employee, die Firma hat zwei aktive Ansprechpartner, und es gibt schon einen
    // aelteren Eintrag.
    geschrieben("Erstkontakt per Mail");

    // When
    final ResponseEntity<FirmaVerlaufseintragResponse> antwort =
        schreibe(TELEFONAT, Long.valueOf(bernd));

    // Then — die Antwort traegt Verfasser, Zeitpunkt und Ansprechpartner.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final FirmaVerlaufseintragResponse neu = Objects.requireNonNull(antwort.getBody());
    assertThat(neu.text()).isEqualTo(TELEFONAT);
    assertThat(neu.verfasser()).isEqualTo("Ich");
    assertThat(neu.createdAt()).isEqualTo(zeitpunkt("created_at", neu.id()));
    assertThat(neu.ansprechpartner())
        .isEqualTo(new FirmaVerlaufseintragResponse.Ansprechpartner(bernd, "Bernd Berg", true));

    // And — die folgende Liste traegt ihn zuoberst, mit denselben Angaben.
    final List<FirmaVerlaufseintragResponse> eintraege = liste();
    assertThat(eintraege).hasSize(2);
    assertThat(eintraege.getFirst()).isEqualTo(neu);
  }

  @Test
  @DisplayName("Szenario: Nachlesen, was die Kollegin vereinbart hat")
  void szenarioNachlesenWasDieKolleginVereinbartHat() {
    // Given — die Firma hat ein Angebot, und die Kollegin hat gestern einen Eintrag geschrieben.
    final long angebotId =
        Objects.requireNonNull(
                ruf(
                        "/api/firmen/" + firmaId + "/angebote",
                        HttpMethod.POST,
                        Map.of("titel", "Website-Relaunch"),
                        AngebotResponse.class)
                    .getBody())
            .id();
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    uhr().stelleAuf(GESTERN);
    final long ihrer;
    try {
      ihrer = geschrieben("Rabatt von 5 % zugesagt").id();
    } finally {
      uhr().laufeWeiter();
    }
    sitzung = meine;

    // When — ich oeffne heute die Seite der Firma.
    final List<FirmaVerlaufseintragResponse> eintraege = liste();

    // Then — ihr Eintrag mit ihrem Namen und dem Zeitpunkt von gestern.
    assertThat(eintraege).hasSize(1);
    final FirmaVerlaufseintragResponse gelesen = eintraege.getFirst();
    assertThat(gelesen.id()).isEqualTo(ihrer);
    assertThat(gelesen.verfasser()).isEqualTo("Kati");
    assertThat(gelesen.createdAt()).isEqualTo(GESTERN);

    // And — bei den Kommentaren des Angebots steht er nicht.
    final ResponseEntity<AngebotKommentareResponse> kommentare =
        ruf(
            "/api/angebote/" + angebotId + "/kommentare",
            HttpMethod.GET,
            null,
            AngebotKommentareResponse.class);
    assertThat(kommentare.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(kommentare.getBody()).kommentare()).isEmpty();
  }

  @Test
  @DisplayName("Szenario: ReadOnly liest nur")
  void szenarioReadOnlyLiestNur() {
    // Given — die Firma hat zwei Eintraege; ReadOnly meldet sich an.
    final FirmaVerlaufseintragResponse erster = geschrieben("Erster");
    final FirmaVerlaufseintragResponse zweiter = geschrieben("Zweiter");
    konto("lea@example.org", "Lea", "READ_ONLY");
    sitzung = anmelden("lea@example.org");

    // When / Then — sie liest alle Eintraege.
    assertThat(liste())
        .extracting(FirmaVerlaufseintragResponse::text)
        .containsExactly("Zweiter", "Erster");

    // And — jeder schreibende Versuch antwortet 403.
    assertThat(schreibe("Von ReadOnly", null).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(
            aufStand(
                    erster.version(),
                    eintrag(erster.id()),
                    HttpMethod.PUT,
                    rumpf("Geaendert von ReadOnly", null),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(
            aufStand(
                    zweiter.version(), eintrag(zweiter.id()), HttpMethod.DELETE, null, String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);

    // And — es hat sich nichts geaendert.
    assertThat(zeilen()).isEqualTo(2L);
    assertThat(liste()).containsExactly(zweiter, erster);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM firma_verlauf WHERE geloescht_am IS NOT NULL", Long.class))
        .isZero();
  }

  @Test
  @DisplayName("Szenario: Zwei ändern denselben Eintrag")
  void szenarioZweiAendernDenselbenEintrag() {
    // Given — die Kollegin und ich haben denselben Eintrag offen; sie speichert zuerst.
    final FirmaVerlaufseintragResponse geoeffnet = geschrieben("Erster Stand");
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    final ResponseEntity<FirmaVerlaufseintragResponse> ihre =
        aufStand(
            geoeffnet.version(),
            eintrag(geoeffnet.id()),
            HttpMethod.PUT,
            rumpf("Katis Fassung", null),
            FirmaVerlaufseintragResponse.class);
    assertThat(ihre.getStatusCode()).isEqualTo(HttpStatus.OK);
    sitzung = meine;

    // When — ich speichere meine Fassung auf dem Stand, den ich beim Oeffnen sah.
    final ResponseEntity<String> antwort =
        aufStand(
            geoeffnet.version(),
            eintrag(geoeffnet.id()),
            HttpMethod.PUT,
            rumpf("Meine Fassung", null),
            String.class);

    // Then — abgewiesen, die Meldung nennt die Kollegin und den Zeitpunkt ihrer Aenderung.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(antwort.getBody())
        .contains("\"art\":\"veraltet\"")
        .contains("\"geaendertVon\":\"Kati\"")
        .contains("\"geaendertAm\":\"" + zeitpunkt("updated_at", geoeffnet.id()) + "\"")
        .contains("\"eigenesFenster\":false");

    // And — ihre Fassung bleibt stehen, und es entsteht nichts neu.
    assertThat(liste())
        .extracting(FirmaVerlaufseintragResponse::text)
        .containsExactly("Katis Fassung");
    assertThat(zeilen()).isEqualTo(1L);
  }

  @Test
  @DisplayName("Szenario: Eintrag trotz geöffneter Firma")
  void szenarioEintragTrotzGeoeffneterFirma() {
    // Given — die Kollegin hat „Firma bearbeiten" und einen Ansprechpartner offen.
    final HttpHeaders meine = sitzung;
    final HttpHeaders ihre = kollegin();
    sitzung = ihre;
    final FirmaResponse geoeffnet = firma();
    final AnsprechpartnerResponse person = ansprechpartnerIn(geoeffnet, anna);
    sitzung = meine;

    // When — ich schreibe einen Eintrag, der den Ansprechpartner nennt, und aendere ihn danach.
    final ResponseEntity<FirmaVerlaufseintragResponse> geschrieben =
        schreibe("Rueckruf vereinbart", Long.valueOf(anna));
    final FirmaVerlaufseintragResponse neu = Objects.requireNonNull(geschrieben.getBody());
    aufStand(
        neu.version(),
        eintrag(neu.id()),
        HttpMethod.PUT,
        rumpf("Rueckruf am Montag", Long.valueOf(anna)),
        FirmaVerlaufseintragResponse.class);

    // Then — mein Eintrag steht im Verlauf.
    assertThat(geschrieben.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(liste())
        .extracting(FirmaVerlaufseintragResponse::text)
        .containsExactly("Rueckruf am Montag");

    // And — die Kollegin speichert Firma und Ansprechpartner auf dem zuvor gelesenen Stand.
    sitzung = ihre;
    final ResponseEntity<FirmaResponse> firmaGespeichert =
        aufStand(
            geoeffnet.version(),
            "/api/firmen/" + firmaId,
            HttpMethod.PUT,
            firmaRumpf("Adler AG & Co. KG"),
            FirmaResponse.class);
    assertThat(firmaGespeichert.getStatusCode()).isEqualTo(HttpStatus.OK);
    final ResponseEntity<AnsprechpartnerResponse> personGespeichert =
        aufStand(
            person.version(),
            "/api/firmen/" + firmaId + "/ansprechpartner/" + anna,
            HttpMethod.PUT,
            Map.of("vorname", "Anna", "nachname", "Adler", "rolle", "Einkauf"),
            AnsprechpartnerResponse.class);
    assertThat(personGespeichert.getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  // ---------------------------------------------------------------- Grenzfaelle

  @Test
  void aendernUndLoeschen_einesGeloeschtenEintrags_thenAnswers409AsDeletedAndCreatesNothing() {
    // Given — Kriterium 10, Fall „geloescht": die Kollegin hat den Eintrag geloescht, waehrend ich
    // ihn offen hatte.
    final FirmaVerlaufseintragResponse geoeffnet = geschrieben("Erster Stand");
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    assertThat(
            aufStand(
                    geoeffnet.version(),
                    eintrag(geoeffnet.id()),
                    HttpMethod.DELETE,
                    null,
                    Void.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.NO_CONTENT);
    sitzung = meine;
    final String geloeschtAm = "\"geaendertAm\":\"" + zeitpunkt("geloescht_am", geoeffnet.id());

    // When — ich speichere, und ich loesche ein zweites Mal.
    final ResponseEntity<String> speichern =
        aufStand(
            geoeffnet.version(),
            eintrag(geoeffnet.id()),
            HttpMethod.PUT,
            rumpf("Meine Fassung", null),
            String.class);
    final ResponseEntity<String> loeschen =
        aufStand(
            geoeffnet.version(), eintrag(geoeffnet.id()), HttpMethod.DELETE, null, String.class);

    // Then — beide abgewiesen, mit Urheber und Zeitpunkt der Loeschung.
    assertThat(speichern.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(speichern.getBody())
        .contains(GELOESCHT)
        .contains("\"geaendertVon\":\"Kati\"")
        .contains(geloeschtAm);
    assertThat(loeschen.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(loeschen.getBody())
        .contains(GELOESCHT)
        .contains("\"geaendertVon\":\"Kati\"")
        .contains(geloeschtAm);

    // And — kein Eintrag ist neu entstanden, und der geloeschte traegt seinen alten Text.
    assertThat(liste()).isEmpty();
    assertThat(zeilen()).isEqualTo(1L);
    assertThat(
            jdbc.queryForObject(
                "SELECT text FROM firma_verlauf WHERE id = ?",
                String.class,
                Long.valueOf(geoeffnet.id())))
        .isEqualTo("Erster Stand");
  }

  @Test
  void schreibenAendernLoeschen_anEinerStillgelegtenFirma_thenSucceed() {
    // Given — Kriterium 12: die Firma ist stillgelegt.
    final FirmaResponse firma = firma();
    assertThat(
            aufStand(
                    firma.version(),
                    "/api/firmen/" + firmaId + "/stilllegen",
                    HttpMethod.POST,
                    null,
                    FirmaResponse.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(firma().aktiv()).isFalse();

    // When — schreiben, aendern, loeschen.
    final ResponseEntity<FirmaVerlaufseintragResponse> geschrieben =
        schreibe("Auch nach der Stilllegung", Long.valueOf(anna));
    final FirmaVerlaufseintragResponse neu = Objects.requireNonNull(geschrieben.getBody());
    final ResponseEntity<FirmaVerlaufseintragResponse> geaendert =
        aufStand(
            neu.version(),
            eintrag(neu.id()),
            HttpMethod.PUT,
            rumpf("Geaendert nach der Stilllegung", null),
            FirmaVerlaufseintragResponse.class);
    final List<FirmaVerlaufseintragResponse> nachDemAendern = liste();
    final ResponseEntity<Void> geloescht =
        aufStand(
            Objects.requireNonNull(geaendert.getBody()).version(),
            eintrag(neu.id()),
            HttpMethod.DELETE,
            null,
            Void.class);

    // Then — jeder Schritt gelingt.
    assertThat(geschrieben.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(geaendert.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(nachDemAendern)
        .extracting(FirmaVerlaufseintragResponse::text)
        .containsExactly("Geaendert nach der Stilllegung");
    assertThat(geloescht.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(liste()).isEmpty();
  }

  @Test
  void liste_nachUmbenennungUndStilllegungDesAnsprechpartners_thenNenntIhnMitAktuellemNamen() {
    // Given — Kriterium 13: zwei Eintraege nennen Anna.
    geschrieben("Ohne Ansprechpartner");
    schreibe("Mit Anna", Long.valueOf(anna));
    final AnsprechpartnerResponse person = ansprechpartnerIn(firma(), anna);

    // When — Anna heisst jetzt Anna Adler-Berg.
    final AnsprechpartnerResponse umbenannt =
        Objects.requireNonNull(
            aufStand(
                    person.version(),
                    "/api/firmen/" + firmaId + "/ansprechpartner/" + anna,
                    HttpMethod.PUT,
                    Map.of("vorname", "Anna", "nachname", "Adler-Berg"),
                    AnsprechpartnerResponse.class)
                .getBody());

    // Then — der Eintrag zeigt den neuen Namen.
    assertThat(liste().getFirst().ansprechpartner())
        .isEqualTo(new FirmaVerlaufseintragResponse.Ansprechpartner(anna, "Anna Adler-Berg", true));

    // When — Anna wird stillgelegt.
    assertThat(
            aufStand(
                    umbenannt.version(),
                    "/api/firmen/" + firmaId + "/ansprechpartner/" + anna + "/stilllegen",
                    HttpMethod.POST,
                    null,
                    AnsprechpartnerResponse.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);

    // Then — der Eintrag nennt sie weiter, als stillgelegt gekennzeichnet; der andere nennt
    // niemanden.
    final List<FirmaVerlaufseintragResponse> eintraege = liste();
    assertThat(eintraege)
        .extracting(FirmaVerlaufseintragResponse::ansprechpartner)
        .containsExactly(
            new FirmaVerlaufseintragResponse.Ansprechpartner(anna, "Anna Adler-Berg", false), null);
  }

  @Test
  void liste_nachStilllegungUndUmbenennungDesKontos_thenZeigtDenAktuellenNamenDesVerfassers() {
    // Given — Kriterium 14: die Kollegin hat einen Eintrag geschrieben.
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    final long ihrer = geschrieben("Von Kati").id();
    sitzung = meine;

    // When — ihr Konto wird stillgelegt und danach umbenannt.
    jdbc.update("UPDATE account SET aktiv = false WHERE email = 'kati@example.org'");
    final List<FirmaVerlaufseintragResponse> nachDemStilllegen = liste();
    jdbc.update("UPDATE account SET display_name = 'Katharina' WHERE email = 'kati@example.org'");
    final List<FirmaVerlaufseintragResponse> nachDerUmbenennung = liste();

    // Then — der Eintrag bleibt und zeigt jeweils den aktuellen Namen.
    assertThat(nachDemStilllegen)
        .extracting(FirmaVerlaufseintragResponse::verfasser)
        .containsExactly("Kati");
    assertThat(nachDerUmbenennung)
        .extracting(eintrag -> Long.valueOf(eintrag.id()), FirmaVerlaufseintragResponse::verfasser)
        .containsExactly(tuple(Long.valueOf(ihrer), "Katharina"));
  }
}
