package org.mwolff.fbcrm.wiedervorlage;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.angebot.web.AngebotResponse;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.mwolff.fbcrm.firma.web.FirmaResponse;
import org.mwolff.fbcrm.wiedervorlage.web.WiedervorlageLesenResponse;
import org.mwolff.fbcrm.wiedervorlage.web.WiedervorlageResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Die Wiedervorlage ueber HTTP, mit Sitzungen mehrerer Konten und gegen eine echte
 * PostgreSQL-Instanz (Issue #574; Plan #568, E4, E5, E6, E8, E13, E14, E16; fachliche Quelle #502).
 *
 * <p>Hier stehen die sechs Szenarien der fachlichen Quelle auf der Seite des Servers und die
 * Grenzfaelle der Kriterien, die erst im Zusammenspiel von Zugangsregel, Anwendungsfall und
 * Datenbank sichtbar werden: das interne Angebot (Kriterium 1), das abgewiesene zweite Setzen und
 * das neue Setzen nach dem Erledigen (Kriterien 4, 13 und 14), das Erledigen ohne Rueckfrage
 * (Kriterien 5 und 14), die Grenze der faelligen Liste (Kriterium 8), das Verschieben (Kriterium
 * 10), Storno und Stilllegung (Kriterium 12), die getrennten Staende (Kriterium 15) und der
 * aktuelle Name der Person (Kriterium 16).
 *
 * <p>Jedes Konto meldet sich mit eigener Sitzung an; die Rolle steht in der Zeile des Kontos. Die
 * Zeilen und Zeitpunkte werden ueber {@link JdbcTemplate} gelesen, damit ein abgewiesener Aufruf
 * nachweislich nichts geaendert hat.
 *
 * <p><b>„Heute" schickt der Test</b> (E8): Die faellige Liste rechnet mit dem Kalendertag, den die
 * Anfrage als {@code bis} nennt, nicht mit der Uhr des Servers. Der Test legt ihn als festen Tag
 * fest und rechnet alle Daten von dort aus; so haengt kein Fall an Datum oder Zone der Maschine.
 */
class WiedervorlageIT extends AbstractIntegrationTest {

  /** Der Kalendertag der Person, wie die Oberflaeche ihn als {@code bis} schickte. */
  private static final LocalDate HEUTE = LocalDate.of(2026, 12, 2);

  private static final String NACHFASSEN = "Nachfassen, ob der Einkauf freigegeben hat";

  private static final String VERALTET = "\"art\":\"veraltet\"";

  private static final String ERLEDIGT = "\"art\":\"erledigt\"";

  private final TestRestTemplate rest;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  private HttpHeaders sitzung = new HttpHeaders();
  private long firmaId;
  private long angebotId;

  @Autowired
  WiedervorlageIT(final TestRestTemplate rest, final SecretHasher hasher, final JdbcTemplate jdbc) {
    this.rest = rest;
    this.hasher = hasher;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereDenBestandUndMeldeAn() {
    jdbc.execute(
        "TRUNCATE wiedervorlage, firma_verlauf, angebot_kommentar, angebot_position, angebot,"
            + " ansprechpartner, firma RESTART IDENTITY CASCADE");
    leereKonten(jdbc);
    konto("ich@example.org", "Ich", "EMPLOYEE");
    sitzung = anmelden("ich@example.org");
    firmaId =
        Objects.requireNonNull(
                ruf("/api/firmen", HttpMethod.POST, firmaRumpf("Adler AG"), FirmaResponse.class)
                    .getBody())
            .id();
    angebotId = angebot("Website-Relaunch", false).id();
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

  private static Map<String, Object> firmaRumpf(final String name) {
    return Map.of("name", name, "land", "DE");
  }

  private AngebotResponse angebot(final String titel, final boolean intern) {
    return Objects.requireNonNull(
        ruf(
                "/api/firmen/" + firmaId + "/angebote",
                HttpMethod.POST,
                Map.of("titel", titel, "intern", Boolean.valueOf(intern)),
                AngebotResponse.class)
            .getBody());
  }

  private AngebotResponse angebotLesen() {
    return Objects.requireNonNull(
        ruf("/api/angebote/" + angebotId, HttpMethod.GET, null, AngebotResponse.class).getBody());
  }

  private FirmaResponse firmaLesen() {
    return Objects.requireNonNull(
        ruf("/api/firmen/" + firmaId, HttpMethod.GET, null, FirmaResponse.class).getBody());
  }

  private static String amAngebot(final long id) {
    return "/api/angebote/" + id + "/wiedervorlage";
  }

  private String amAngebot() {
    return amAngebot(angebotId);
  }

  private String anDerFirma() {
    return "/api/firmen/" + firmaId + "/wiedervorlage";
  }

  private static Map<String, Object> rumpf(final LocalDate datum, final @Nullable String notiz) {
    final Map<String, Object> rumpf = new HashMap<>();
    rumpf.put("datum", datum.toString());
    rumpf.put("notiz", notiz);
    return rumpf;
  }

  private ResponseEntity<WiedervorlageResponse> setze(
      final String pfad, final LocalDate datum, final @Nullable String notiz) {
    return ruf(pfad, HttpMethod.POST, rumpf(datum, notiz), WiedervorlageResponse.class);
  }

  private WiedervorlageResponse gesetzt(
      final String pfad, final LocalDate datum, final @Nullable String notiz) {
    final ResponseEntity<WiedervorlageResponse> antwort = setze(pfad, datum, notiz);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return Objects.requireNonNull(antwort.getBody());
  }

  private ResponseEntity<WiedervorlageResponse> aendere(
      final String pfad, final long version, final LocalDate datum, final @Nullable String notiz) {
    return aufStand(
        version, pfad, HttpMethod.PUT, rumpf(datum, notiz), WiedervorlageResponse.class);
  }

  private WiedervorlageResponse geaendert(
      final String pfad, final long version, final LocalDate datum, final @Nullable String notiz) {
    final ResponseEntity<WiedervorlageResponse> antwort = aendere(pfad, version, datum, notiz);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
  }

  private ResponseEntity<String> erledige(final String pfad, final long version) {
    return aufStand(version, pfad, HttpMethod.DELETE, null, String.class);
  }

  private void erledigt(final String pfad, final long version) {
    assertThat(erledige(pfad, version).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
  }

  /** Die Wiedervorlage, wie die Seite sie liest, oder {@code null}. */
  private @Nullable WiedervorlageResponse gelesen(final String pfad) {
    final ResponseEntity<WiedervorlageLesenResponse> antwort =
        ruf(pfad, HttpMethod.GET, null, WiedervorlageLesenResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody()).wiedervorlage();
  }

  private WiedervorlageResponse vorhanden(final String pfad) {
    return Objects.requireNonNull(gelesen(pfad), "keine Wiedervorlage an " + pfad);
  }

  /** Die Zeilen der Karte der Startseite fuer den genannten Kalendertag. */
  private List<JsonNode> faellig(final LocalDate bis) {
    final ResponseEntity<JsonNode> antwort =
        ruf("/api/wiedervorlagen/faellig?bis=" + bis, HttpMethod.GET, null, JsonNode.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    final List<JsonNode> zeilen = new ArrayList<>();
    Objects.requireNonNull(antwort.getBody()).get("wiedervorlagen").forEach(zeilen::add);
    return zeilen;
  }

  private static String traeger(final JsonNode zeile) {
    final JsonNode traeger = zeile.get("traeger");
    return traeger.get("art").asText() + ":" + traeger.get("id").asLong();
  }

  private String angebotsTraeger() {
    return "angebot:" + angebotId;
  }

  private String firmenTraeger() {
    return "firma:" + firmaId;
  }

  private List<String> traegerFaellig(final LocalDate bis) {
    return faellig(bis).stream().map(WiedervorlageIT::traeger).toList();
  }

  private String zeitpunkt(final String spalte, final String bedingung, final long id) {
    return Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT " + spalte + " FROM wiedervorlage WHERE " + bedingung + " = ?",
                OffsetDateTime.class,
                Long.valueOf(id)))
        .toInstant()
        .toString();
  }

  private long zeilen() {
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT count(*) FROM wiedervorlage", Long.class))
        .longValue();
  }

  // ---------------------------------------------------------------- Szenarien

  @Test
  @DisplayName("Szenario: Ein Angebot zum Nachfassen vormerken")
  void szenarioAngebotZumNachfassenVormerken() {
    // Given — ich bin Employee, das Angebot ist abgegeben und hat keine Wiedervorlage.
    final ResponseEntity<AngebotResponse> abgegeben =
        aufStand(
            angebotLesen().version(),
            "/api/angebote/" + angebotId + "/status/weiter",
            HttpMethod.POST,
            null,
            AngebotResponse.class);
    assertThat(abgegeben.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(abgegeben.getBody()).status())
        .isEqualTo(Angebotsstatus.ABGEGEBEN);
    assertThat(gelesen(amAngebot())).isNull();

    // When — ich setze eine Wiedervorlage in einer Woche.
    final ResponseEntity<WiedervorlageResponse> antwort =
        setze(amAngebot(), HEUTE.plusWeeks(1), NACHFASSEN);

    // Then — die Seite zeigt Datum, Notiz und meinen Namen.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final WiedervorlageResponse seite = vorhanden(amAngebot());
    assertThat(seite.datum()).isEqualTo(HEUTE.plusWeeks(1));
    assertThat(seite.notiz()).isEqualTo(NACHFASSEN);
    assertThat(seite.gespeichertVon()).isEqualTo("Ich");
    assertThat(seite).isEqualTo(antwort.getBody());

    // And — die Karte der Startseite zeigt sie heute nicht.
    assertThat(faellig(HEUTE)).isEmpty();
  }

  @Test
  @DisplayName("Szenario: Die Wiedervorlage wird fällig")
  void szenarioDieWiedervorlageWirdFaellig() {
    // Given — die Kollegin hat an der Firma eine Wiedervorlage mit dem heutigen Datum gesetzt.
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    gesetzt(anDerFirma(), HEUTE, "Wegen Folgeauftrag anrufen");
    sitzung = meine;

    // When — ich oeffne die Startseite.
    final List<JsonNode> zeilen = faellig(HEUTE);

    // Then — die Zeile nennt Firma, Notiz und die Kollegin.
    assertThat(zeilen).hasSize(1);
    final JsonNode zeile = zeilen.getFirst();
    assertThat(zeile.get("datum").asText()).isEqualTo(HEUTE.toString());
    assertThat(zeile.get("notiz").asText()).isEqualTo("Wegen Folgeauftrag anrufen");
    assertThat(zeile.get("gespeichertVon").asText()).isEqualTo("Kati");
    assertThat(zeile.get("traeger").get("firmaName").asText()).isEqualTo("Adler AG");

    // And — der Traeger fuehrt zur Seite der Firma.
    assertThat(traeger(zeile)).isEqualTo(firmenTraeger());
  }

  @Test
  @DisplayName("Szenario: Erledigen von der Startseite aus")
  void szenarioErledigenVonDerStartseiteAus() {
    // Given — zwei faellige: von gestern an der Firma, von vor zehn Tagen am Angebot.
    gesetzt(anDerFirma(), HEUTE.minusDays(1), "Firma von gestern");
    gesetzt(amAngebot(), HEUTE.minusDays(10), "Angebot von vor zehn Tagen");
    final List<JsonNode> vorher = faellig(HEUTE);
    assertThat(vorher)
        .extracting(WiedervorlageIT::traeger)
        .containsExactly(angebotsTraeger(), firmenTraeger());

    // When — ich erledige die von vor zehn Tagen auf dem Stand aus der Karte.
    final ResponseEntity<String> antwort =
        erledige(amAngebot(), vorher.getFirst().get("version").asLong());

    // Then — nur noch die von gestern steht in der Karte.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(traegerFaellig(HEUTE)).containsExactly(firmenTraeger());

    // And — die Seite des Angebots zeigt keine Wiedervorlage mehr.
    assertThat(gelesen(amAngebot())).isNull();
  }

  @Test
  @DisplayName("Szenario: Verschieben statt erledigen")
  void szenarioVerschiebenStattErledigen() {
    // Given — am Angebot steht eine ueberfaellige Wiedervorlage der Kollegin.
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    final WiedervorlageResponse ihre = gesetzt(amAngebot(), HEUTE.minusDays(3), NACHFASSEN);
    sitzung = meine;
    assertThat(traegerFaellig(HEUTE)).containsExactly(angebotsTraeger());

    // When — ich aendere ihr Datum auf den naechsten Monat.
    final ResponseEntity<WiedervorlageResponse> antwort =
        aendere(amAngebot(), ihre.version(), HEUTE.plusMonths(1), NACHFASSEN);

    // Then — sie steht nicht mehr in der Karte.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(faellig(HEUTE)).isEmpty();

    // And — die Seite zeigt das neue Datum und meinen Namen.
    final WiedervorlageResponse seite = vorhanden(amAngebot());
    assertThat(seite.datum()).isEqualTo(HEUTE.plusMonths(1));
    assertThat(seite.gespeichertVon()).isEqualTo("Ich");
  }

  @Test
  @DisplayName("Szenario: ReadOnly sieht nur")
  void szenarioReadOnlySiehtNur() {
    // Given — es gibt eine faellige Wiedervorlage am Angebot; ReadOnly meldet sich an.
    final WiedervorlageResponse vorhandene = gesetzt(amAngebot(), HEUTE, NACHFASSEN);
    konto("lea@example.org", "Lea", "READ_ONLY");
    sitzung = anmelden("lea@example.org");

    // When / Then — sie sieht sie in der Karte und auf der Seite des Angebots.
    assertThat(traegerFaellig(HEUTE)).containsExactly(angebotsTraeger());
    assertThat(gelesen(amAngebot())).isEqualTo(vorhandene);

    // And — jeder schreibende Versuch antwortet 403.
    assertThat(
            ruf(anDerFirma(), HttpMethod.POST, rumpf(HEUTE, "Von ReadOnly"), String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(
            aufStand(
                    vorhandene.version(),
                    amAngebot(),
                    HttpMethod.PUT,
                    rumpf(HEUTE.plusDays(5), "Von ReadOnly"),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(erledige(amAngebot(), vorhandene.version()).getStatusCode())
        .isEqualTo(HttpStatus.FORBIDDEN);

    // And — der Bestand ist unveraendert.
    assertThat(zeilen()).isEqualTo(1L);
    assertThat(gelesen(amAngebot())).isEqualTo(vorhandene);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM wiedervorlage WHERE geloescht_am IS NOT NULL", Long.class))
        .isZero();
  }

  @Test
  @DisplayName("Szenario: Erledigen, nachdem eine Kollegin verschoben hat")
  void szenarioErledigenNachdemEineKolleginVerschobenHat() {
    // Given — ich habe die Karte mit der faelligen Wiedervorlage am Angebot offen ...
    gesetzt(amAngebot(), HEUTE, NACHFASSEN);
    final long geoeffnet = faellig(HEUTE).getFirst().get("version").asLong();

    // ... und die Kollegin verschiebt sie danach in die Zukunft.
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    geaendert(amAngebot(), geoeffnet, HEUTE.plusDays(5), NACHFASSEN);
    sitzung = meine;
    final String geaendertAm =
        "\"geaendertAm\":\"" + zeitpunkt("updated_at", "angebot_id", angebotId) + "\"";

    // When — ich waehle in der Karte „Erledigt".
    final ResponseEntity<String> antwort = erledige(amAngebot(), geoeffnet);

    // Then — abgewiesen, die Meldung nennt die Kollegin und den Zeitpunkt.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(antwort.getBody())
        .contains(VERALTET)
        .contains("\"geaendertVon\":\"Kati\"")
        .contains(geaendertAm)
        .contains("\"eigenesFenster\":false");

    // And — die Wiedervorlage besteht mit dem Datum der Kollegin.
    final WiedervorlageResponse seite = vorhanden(amAngebot());
    assertThat(seite.datum()).isEqualTo(HEUTE.plusDays(5));
    assertThat(seite.gespeichertVon()).isEqualTo("Kati");

    // And — nach „Neu laden" steht sie nicht mehr in der Karte.
    assertThat(faellig(HEUTE)).isEmpty();
  }

  // ---------------------------------------------------------------- Grenzfaelle

  @Test
  void setzen_amInternenAngebot_thenGelingtUndDieZeileNenntKeineFirma() {
    // Given — Kriterium 1: ein internes Projekt.
    final AngebotResponse intern = angebot("Eigene Website", true);
    assertThat(intern.intern()).isTrue();

    // When
    final ResponseEntity<WiedervorlageResponse> antwort =
        setze(amAngebot(intern.id()), HEUTE, "Intern nachhalten");

    // Then — gesetzt und auf der Seite zu lesen.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(vorhanden(amAngebot(intern.id())).notiz()).isEqualTo("Intern nachhalten");

    // And — die Zeile der Karte nennt nur den Titel (Kriterium 7).
    final JsonNode traeger = faellig(HEUTE).getFirst().get("traeger");
    assertThat(traeger.get("id").asLong()).isEqualTo(intern.id());
    assertThat(traeger.get("titel").asText()).isEqualTo("Eigene Website");
    assertThat(traeger.get("intern").asBoolean()).isTrue();
    assertThat(traeger.get("firmaName").isNull()).isTrue();
  }

  @Test
  void setzen_nebenEinerOffenenUndNachDemErledigen_thenErstAbgewiesenDannGesetztOhneVermerk() {
    // Given — Kriterien 4 und 13: die Kollegin hat am Angebot schon eine Wiedervorlage gesetzt.
    final HttpHeaders meine = sitzung;
    final HttpHeaders ihre = kollegin();
    sitzung = ihre;
    final WiedervorlageResponse vorhandene = gesetzt(amAngebot(), HEUTE, "Von Kati");
    sitzung = meine;
    final String gesetztAm =
        "\"geaendertAm\":\"" + zeitpunkt("updated_at", "angebot_id", angebotId) + "\"";

    // When — ich setze daneben eine zweite.
    final ResponseEntity<String> daneben =
        ruf(amAngebot(), HttpMethod.POST, rumpf(HEUTE.plusDays(1), "Meine"), String.class);

    // Then — abgewiesen als „veraltet" mit ihrem Namen und Zeitpunkt; ihre bleibt stehen.
    assertThat(daneben.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(daneben.getBody())
        .contains(VERALTET)
        .contains("\"geaendertVon\":\"Kati\"")
        .contains(gesetztAm);
    assertThat(gelesen(amAngebot())).isEqualTo(vorhandene);
    assertThat(zeilen()).isEqualTo(1L);

    // When — sie erledigt ihre, und ich setze danach meine (Kriterium 14).
    sitzung = ihre;
    erledigt(amAngebot(), vorhandene.version());
    sitzung = meine;
    final ResponseEntity<WiedervorlageResponse> neu =
        setze(amAngebot(), HEUTE.plusDays(1), "Meine");

    // Then — gesetzt in derselben Zeile, der Vermerk des Erledigens ist geleert, die Version zaehlt
    // weiter.
    assertThat(neu.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final WiedervorlageResponse neuGesetzt = vorhanden(amAngebot());
    assertThat(neuGesetzt.notiz()).isEqualTo("Meine");
    assertThat(neuGesetzt.gespeichertVon()).isEqualTo("Ich");
    assertThat(neuGesetzt.version()).isGreaterThan(vorhandene.version());
    assertThat(zeilen()).isEqualTo(1L);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM wiedervorlage"
                    + " WHERE geloescht_am IS NULL AND geloescht_von IS NULL",
                Long.class))
        .isEqualTo(1L);
  }

  @Test
  void erledigen_ohneRueckfrageUndEinZweitesMal_thenWegUndDannAbgewiesenAlsErledigt() {
    // Given — Kriterien 5 und 14: die Kollegin hat an der Firma eine Wiedervorlage, und wir beide
    // haben sie auf demselben Stand offen.
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    final WiedervorlageResponse geoeffnet = gesetzt(anDerFirma(), HEUTE, "Rueckruf");

    // When — sie erledigt ohne Rueckfrage.
    final ResponseEntity<String> erstes = erledige(anDerFirma(), geoeffnet.version());

    // Then — weg.
    assertThat(erstes.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(gelesen(anDerFirma())).isNull();
    assertThat(faellig(HEUTE)).isEmpty();

    // When — ich erledige ein zweites Mal auf dem alten Stand.
    sitzung = meine;
    final ResponseEntity<String> zweites = erledige(anDerFirma(), geoeffnet.version());

    // Then — abgewiesen als „erledigt" mit ihrem Namen und dem Zeitpunkt des Erledigens.
    assertThat(zweites.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(zweites.getBody())
        .contains(ERLEDIGT)
        .contains("\"geaendertVon\":\"Kati\"")
        .contains("\"geaendertAm\":\"" + zeitpunkt("geloescht_am", "firma_id", firmaId) + "\"")
        .contains("\"eigenesFenster\":false");

    // And — auch Aendern auf dem alten Stand wird so abgewiesen.
    final ResponseEntity<WiedervorlageResponse> aendern =
        aendere(anDerFirma(), geoeffnet.version(), HEUTE.plusDays(2), null);
    assertThat(aendern.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
  }

  @Test
  void faellig_amTagBis_thenEnthaltenUndAmTagDanachNicht() {
    // Given — Kriterium 8: eine am Stichtag, eine am Tag danach.
    final LocalDate bis = HEUTE.plusDays(3);
    gesetzt(amAngebot(), bis, "Am Stichtag");
    gesetzt(anDerFirma(), bis.plusDays(1), "Am Tag danach");

    // When / Then — die Liste bis zum Stichtag nennt nur die erste.
    assertThat(traegerFaellig(bis)).containsExactly(angebotsTraeger());

    // And — einen Tag spaeter stehen beide darin, einen Tag frueher keine.
    assertThat(traegerFaellig(bis.plusDays(1))).containsExactly(angebotsTraeger(), firmenTraeger());
    assertThat(faellig(bis.minusDays(1))).isEmpty();
  }

  @Test
  void verschieben_aufMorgen_thenHeuteNichtUndMorgenWiederFaellig() {
    // Given — Kriterium 10: heute faellig.
    final WiedervorlageResponse faellige = gesetzt(amAngebot(), HEUTE, NACHFASSEN);
    assertThat(traegerFaellig(HEUTE)).containsExactly(angebotsTraeger());

    // When — auf morgen verschoben.
    geaendert(amAngebot(), faellige.version(), HEUTE.plusDays(1), NACHFASSEN);

    // Then — heute nicht, morgen wieder.
    assertThat(faellig(HEUTE)).isEmpty();
    assertThat(traegerFaellig(HEUTE.plusDays(1))).containsExactly(angebotsTraeger());
  }

  @Test
  void stornoUndStilllegung_thenBleibtFaelligUndSetzenAendernErledigenGelingen() {
    // Given — Kriterium 12: an Angebot und Firma steht je eine faellige Wiedervorlage.
    gesetzt(amAngebot(), HEUTE.minusDays(2), "Vor dem Storno");
    gesetzt(anDerFirma(), HEUTE.minusDays(1), "Vor der Stilllegung");

    // When — das Angebot wird storniert, die Firma stillgelegt.
    assertThat(
            aufStand(
                    angebotLesen().version(),
                    "/api/angebote/" + angebotId + "/storno",
                    HttpMethod.POST,
                    null,
                    AngebotResponse.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(
            aufStand(
                    firmaLesen().version(),
                    "/api/firmen/" + firmaId + "/stilllegen",
                    HttpMethod.POST,
                    null,
                    FirmaResponse.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(angebotLesen().storniert()).isTrue();
    assertThat(firmaLesen().aktiv()).isFalse();

    // Then — beide stehen weiter in der Karte.
    assertThat(traegerFaellig(HEUTE)).containsExactly(angebotsTraeger(), firmenTraeger());

    // And — aendern, erledigen und neu setzen gelingen an beiden.
    for (final String pfad : List.of(amAngebot(), anDerFirma())) {
      final WiedervorlageResponse geaendert =
          geaendert(pfad, vorhanden(pfad).version(), HEUTE, "Nach dem Storno geaendert");
      assertThat(geaendert.notiz()).isEqualTo("Nach dem Storno geaendert");
      erledigt(pfad, geaendert.version());
      assertThat(gelesen(pfad)).isNull();
      assertThat(setze(pfad, HEUTE.plusDays(7), "Neu gesetzt").getStatusCode())
          .isEqualTo(HttpStatus.CREATED);
      assertThat(vorhanden(pfad).notiz()).isEqualTo("Neu gesetzt");
    }
  }

  @Test
  void angebotUndFirmaSpeichern_nachSetzenAendernErledigen_thenGelingtAufDemGelesenenStand() {
    // Given — Kriterium 15: Angebot und Firma sind auf ihrem Stand geoeffnet.
    final AngebotResponse angebot = angebotLesen();
    final FirmaResponse firma = firmaLesen();

    // When — an beiden wird eine Wiedervorlage gesetzt, geaendert und erledigt.
    for (final String pfad : List.of(amAngebot(), anDerFirma())) {
      final WiedervorlageResponse gesetzt = gesetzt(pfad, HEUTE, "Gesetzt");
      final WiedervorlageResponse geaendert =
          geaendert(pfad, gesetzt.version(), HEUTE.plusDays(1), "Geaendert");
      erledigt(pfad, geaendert.version());
    }

    // Then — Angebot und Firma speichern auf dem zuvor gelesenen Stand.
    assertThat(angebotSpeichern(angebot, "Website-Relaunch, zweite Stufe").getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(
            aufStand(
                    firma.version(),
                    "/api/firmen/" + firmaId,
                    HttpMethod.PUT,
                    firmaRumpf("Adler AG & Co. KG"),
                    FirmaResponse.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  @Test
  void wiedervorlageAendern_nachSpeichernVonAngebotUndFirma_thenGelingtAufDemGelesenenStand() {
    // Given — Kriterium 15 umgekehrt: die Wiedervorlagen sind auf ihrem Stand geoeffnet.
    final WiedervorlageResponse amAngebot = gesetzt(amAngebot(), HEUTE, "Am Angebot");
    final WiedervorlageResponse anDerFirma = gesetzt(anDerFirma(), HEUTE, "An der Firma");

    // When — Angebot und Firma werden gespeichert.
    assertThat(angebotSpeichern(angebotLesen(), "Website-Relaunch, neu").getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(
            aufStand(
                    firmaLesen().version(),
                    "/api/firmen/" + firmaId,
                    HttpMethod.PUT,
                    firmaRumpf("Adler AG & Co. KG"),
                    FirmaResponse.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);

    // Then — die Wiedervorlagen aendern sich auf ihrem zuvor gelesenen Stand.
    assertThat(aendere(amAngebot(), amAngebot.version(), HEUTE, "Danach").getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(aendere(anDerFirma(), anDerFirma.version(), HEUTE, "Danach").getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  private ResponseEntity<AngebotResponse> angebotSpeichern(
      final AngebotResponse gelesen, final String titel) {
    final Map<String, Object> rumpf = new HashMap<>();
    rumpf.put("angebotDatum", gelesen.angebotDatum().toString());
    rumpf.put("titel", titel);
    rumpf.put("intern", Boolean.valueOf(gelesen.intern()));
    rumpf.put("positionen", List.of());
    return aufStand(
        gelesen.version(),
        "/api/angebote/" + gelesen.id(),
        HttpMethod.PUT,
        rumpf,
        AngebotResponse.class);
  }

  @Test
  void seiteUndListe_nachStilllegungUndUmbenennungDesKontos_thenZeigenDenAktuellenNamen() {
    // Given — Kriterium 16: die Kollegin hat am Angebot eine faellige Wiedervorlage gesetzt.
    final HttpHeaders meine = sitzung;
    sitzung = kollegin();
    gesetzt(amAngebot(), HEUTE, NACHFASSEN);
    sitzung = meine;

    // When — ihr Konto wird stillgelegt.
    jdbc.update("UPDATE account SET aktiv = false WHERE email = 'kati@example.org'");

    // Then — die Wiedervorlage bleibt mit ihrem Namen stehen.
    assertThat(vorhanden(amAngebot()).gespeichertVon()).isEqualTo("Kati");
    assertThat(faellig(HEUTE).getFirst().get("gespeichertVon").asText()).isEqualTo("Kati");

    // When — ihr Konto wird umbenannt.
    jdbc.update("UPDATE account SET display_name = 'Katharina' WHERE email = 'kati@example.org'");

    // Then — Seite und Liste zeigen den aktuellen Namen.
    assertThat(vorhanden(amAngebot()).gespeichertVon()).isEqualTo("Katharina");
    assertThat(faellig(HEUTE).getFirst().get("gespeichertVon").asText()).isEqualTo("Katharina");
  }
}
