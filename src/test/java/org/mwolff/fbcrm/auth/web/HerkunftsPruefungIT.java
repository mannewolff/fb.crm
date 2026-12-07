package org.mwolff.fbcrm.auth.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.angebot.web.AngebotResponse;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.Konten;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * Der Angriff aus Issue #635, gegen den laufenden Server nachgestellt.
 *
 * <p>Angreifer ist der Betreiber einer fremden HTTPS-Subdomain derselben registrierbaren Domain.
 * Besucht ein angemeldeter C-Level oder Employee seine Seite, schickt der Browser das Cookie mit
 * {@code SameSite=Strict} trotzdem mit: Zwei Subdomains derselben Domain sind dieselbe <i>Site</i>.
 * Die Seite bereitet einen Multipart-POST vor, der eine Datei ihrer Wahl an ein vorhandenes Angebot
 * haengt. Was der Browser dabei nicht verbergen kann, ist der Kopf {@code Origin} — und genau daran
 * weist {@link HerkunftsFilter} den Aufruf ab.
 *
 * <p>Die eigene Origin der Instanz ist die von {@code fbcrm.mail.base-url}, im Test die Vorgabe
 * {@code https://localhost}; die fremde Subdomain ist darum {@code https://angreifer.localhost}.
 * Die Probe mit der eigenen Origin daneben belegt, dass die Abwehr den echten Weg nicht sperrt.
 *
 * <p>Die Origin des Vite-Servers gilt nur im Entwicklungsbetrieb als eigene (Issue #641): Hier,
 * ohne {@code fbcrm.dev-mode}, wird sie abgewiesen; {@link Entwicklungsbetrieb} belegt die
 * Anmeldung von dort mit eingeschaltetem Schalter.
 */
class HerkunftsPruefungIT extends AbstractIntegrationTest {

  private static final String MAIL = "manne@example.org";
  private static final Instant ANGELEGT = Instant.parse("2026-09-01T08:00:00Z");
  private static final String FIRMA = "Adler AG";
  private static final String EIGENE_ORIGIN = "https://localhost";
  private static final String FREMDE_SUBDOMAIN = "https://angreifer.localhost";
  private static final String VITE = "http://localhost:5173";
  private static final byte[] DATEI =
      "%PDF-1.7\nuntergeschoben\n%%EOF\n".getBytes(StandardCharsets.UTF_8);

  private final TestRestTemplate rest;
  private final AccountRepository accounts;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  private HttpHeaders sitzung = new HttpHeaders();
  private long angebotId;

  @Autowired
  HerkunftsPruefungIT(
      final TestRestTemplate rest,
      final AccountRepository accounts,
      final SecretHasher hasher,
      final JdbcTemplate jdbc) {
    this.rest = rest;
    this.accounts = accounts;
    this.hasher = hasher;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void legeEinAngebotAnUndMeldeAn() {
    jdbc.execute(
        "TRUNCATE angebot_anlage, angebot_kommentar, angebot_position, angebot, ansprechpartner,"
            + " firma RESTART IDENTITY CASCADE");
    jdbc.update("INSERT INTO firma (name) VALUES (?)", FIRMA);
    final long firmaId =
        Objects.requireNonNull(
                jdbc.queryForObject("SELECT id FROM firma WHERE name = ?", Long.class, FIRMA))
            .longValue();
    leereKonten(jdbc);
    accounts.save(Konten.neu(MAIL, ANGELEGT));
    sitzung = Anmeldung.perCode(rest, jdbc, hasher, MAIL);
    angebotId =
        Objects.requireNonNull(
                rest.exchange(
                        "/api/firmen/" + firmaId + "/angebote",
                        HttpMethod.POST,
                        new HttpEntity<>(Map.of("titel", "Website-Relaunch"), sitzung),
                        AngebotResponse.class)
                    .getBody())
            .id();
  }

  private ResponseEntity<String> ladeHochVon(final String origin) {
    final MultiValueMap<String, Object> felder = new LinkedMultiValueMap<>();
    felder.add(
        "datei",
        new ByteArrayResource(DATEI) {
          @Override
          public String getFilename() {
            return "untergeschoben.pdf";
          }
        });
    final HttpHeaders kopf = new HttpHeaders();
    kopf.addAll(sitzung);
    kopf.setContentType(MediaType.MULTIPART_FORM_DATA);
    kopf.setOrigin(origin);
    return rest.exchange(
        "/api/angebote/" + angebotId + "/anlagen",
        HttpMethod.POST,
        new HttpEntity<>(felder, kopf),
        String.class);
  }

  private int anlagen() {
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT count(*) FROM angebot_anlage", Integer.class))
        .intValue();
  }

  @Test
  void upload_fromForeignSubdomainOfTheSameSite_thenForbiddenAndNothingAttached() {
    // When
    final ResponseEntity<String> antwort = ladeHochVon(FREMDE_SUBDOMAIN);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(antwort.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(antwort.getBody()).contains(HerkunftsFilter.FREMDE_HERKUNFT_DETAIL);
    assertThat(anlagen()).isZero();
  }

  @Test
  void upload_fromAnOpaqueOrigin_thenForbiddenAndNothingAttached() {
    // When — eine Seite in einer Sandbox schickt "null" statt ihrer Origin
    final ResponseEntity<String> antwort = ladeHochVon("null");

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(anlagen()).isZero();
  }

  @Test
  void upload_fromTheOwnOrigin_thenCreated() {
    // When
    final ResponseEntity<String> antwort = ladeHochVon(EIGENE_ORIGIN);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(anlagen()).isEqualTo(1);
  }

  @Test
  void delete_fromForeignSubdomain_thenForbiddenAndTheAttachmentStays() {
    // Given — eine Anlage, hochgeladen von der eigenen Origin
    assertThat(ladeHochVon(EIGENE_ORIGIN).getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final long anlageId =
        Objects.requireNonNull(jdbc.queryForObject("SELECT id FROM angebot_anlage", Long.class))
            .longValue();
    final HttpHeaders kopf = new HttpHeaders();
    kopf.addAll(sitzung);
    kopf.setOrigin(FREMDE_SUBDOMAIN);

    // When
    final ResponseEntity<String> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId + "/anlagen/" + anlageId,
            HttpMethod.DELETE,
            new HttpEntity<>(null, kopf),
            String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM angebot_anlage WHERE geloescht_am IS NULL", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void read_fromForeignSubdomain_thenUntouchedByTheCheck() {
    // Given — lesend bleibt die Herkunft ohne Belang; die Antwort liest die fremde Seite ohnehin
    // nicht, das verhindert die Same-Origin-Policy des Browsers.
    final HttpHeaders kopf = new HttpHeaders();
    kopf.addAll(sitzung);
    kopf.setOrigin(FREMDE_SUBDOMAIN);

    // When
    final ResponseEntity<String> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId + "/anlagen",
            HttpMethod.GET,
            new HttpEntity<>(null, kopf),
            String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  @Test
  void upload_fromViteOutsideDevMode_thenForbiddenAndNothingAttached() {
    // When — ohne Entwicklungsbetrieb ist der Vite-Server eine fremde Origin wie jede andere
    final ResponseEntity<String> antwort = ladeHochVon(VITE);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(anlagen()).isZero();
  }

  /**
   * Der Fund aus Issue #641: Wer die Oberflaeche vom Vite-Server laedt, meldet sich mit der Origin
   * {@code http://localhost:5173} an, waehrend {@code fbcrm.mail.base-url} bei der Vorgabe {@code
   * https://localhost} bleibt. Im Entwicklungsbetrieb geht der Aufruf durch.
   *
   * <p>Eigener Schalter heisst eigener Anwendungskontext, darum der eigene Client {@link #dev}.
   */
  @Nested
  @TestPropertySource(properties = "fbcrm.dev-mode=true")
  class Entwicklungsbetrieb {

    private final TestRestTemplate dev;

    @Autowired
    Entwicklungsbetrieb(final TestRestTemplate kontext) {
      this.dev = kontext;
    }

    private ResponseEntity<String> fordereCodeAnVon(final String origin) {
      final HttpHeaders kopf = new HttpHeaders();
      kopf.setContentType(MediaType.APPLICATION_JSON);
      kopf.setOrigin(origin);
      return dev.exchange(
          "/api/auth/code",
          HttpMethod.POST,
          new HttpEntity<>(Map.of("email", MAIL), kopf),
          String.class);
    }

    @Test
    void loginCode_fromViteInDevMode_thenAccepted() {
      // When
      final ResponseEntity<String> antwort = fordereCodeAnVon(VITE);

      // Then
      assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    }

    @Test
    void loginCode_fromTheOwnOriginInDevMode_thenAccepted() {
      // When
      final ResponseEntity<String> antwort = fordereCodeAnVon(EIGENE_ORIGIN);

      // Then
      assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    }

    @Test
    void loginCode_fromForeignSubdomainInDevMode_thenForbidden() {
      // When
      final ResponseEntity<String> antwort = fordereCodeAnVon(FREMDE_SUBDOMAIN);

      // Then
      assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
      assertThat(antwort.getBody()).contains(HerkunftsFilter.FREMDE_HERKUNFT_DETAIL);
    }
  }
}
