package org.mwolff.fbcrm.auth.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.Konten;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * Anmelden per Code, abmelden und das eigene Konto ueber HTTP (K8, K9, E9, Kriterium 3, 9, E5, E7).
 *
 * <p>Der wichtigste Nachweis steht in {@code login_givenAnUnknownAddress…}: Die Antwort auf eine
 * unbekannte Adresse und die auf einen falschen Code duerfen sich in nichts unterscheiden — nicht
 * im Status, nicht im Rumpf, nicht in den Kopfzeilen (Kriterium 3).
 *
 * <p>Der Code wird hier hinterlegt statt angefordert ({@code Anmeldung}); den Weg ueber Mail und
 * Protokoll weisen {@code AnmeldungPerCodeIT} und {@code NoTokenInLogTest} nach.
 */
class AuthControllerIT extends AbstractIntegrationTest {

  static final String MAIL = "manne@example.org";
  static final String FALSCH = "999999";

  private final TestRestTemplate rest;
  private final AccountRepository accounts;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  @Autowired
  AuthControllerIT(
      final TestRestTemplate rest,
      final AccountRepository accounts,
      final SecretHasher hasher,
      final JdbcTemplate jdbc) {
    this.rest = rest;
    this.accounts = accounts;
    this.hasher = hasher;
    this.jdbc = jdbc;
  }

  static ResponseEntity<String> melde(
      final TestRestTemplate rest, final String email, final String code) {
    return rest.postForEntity(
        "/api/auth/login", Map.of("email", email, "code", code), String.class);
  }

  @BeforeEach
  void legeDasAdminKontoAn() {
    jdbc.execute("TRUNCATE login_code RESTART IDENTITY");
    leereKonten(jdbc);
    final Instant jetzt = Instant.parse("2026-09-18T10:00:00Z");
    accounts.save(Konten.neu(MAIL, jetzt));
  }

  private String code() {
    return Anmeldung.hinterlegeCode(jdbc, hasher, MAIL);
  }

  private ResponseEntity<String> anmeldung() {
    return melde(rest, MAIL, code());
  }

  /** Ein falscher Code zur Adresse des Kontos — zu der ein richtiger hinterlegt ist. */
  private ResponseEntity<String> falscherCode() {
    code();
    return melde(rest, MAIL, FALSCH);
  }

  private String sessionCookie() {
    final String gesetzt =
        String.valueOf(anmeldung().getHeaders().getFirst(HttpHeaders.SET_COOKIE));
    return gesetzt.substring(0, gesetzt.indexOf(';'));
  }

  private ResponseEntity<String> mitCookie(final String pfad, final HttpMethod methode) {
    return mitCookie(pfad, methode, sessionCookie());
  }

  private ResponseEntity<String> mitCookie(
      final String pfad, final HttpMethod methode, final String cookie) {
    final HttpHeaders kopf = new HttpHeaders();
    kopf.add(HttpHeaders.COOKIE, cookie);
    return rest.exchange(pfad, methode, new HttpEntity<>(kopf), String.class);
  }

  private int generation() {
    return accounts.findByEmail(MAIL).orElseThrow().sessionGeneration();
  }

  @Test
  void login_givenTheRightCode_thenAnswersOk() {
    // When
    final ResponseEntity<String> antwort = anmeldung();

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  @Test
  void login_givenTheRightCode_thenSetsAHardenedSessionCookie() {
    // When
    final ResponseEntity<String> antwort = anmeldung();

    // Then — K8, E4 und CLAUDE-security.md in einer Kopfzeile.
    assertThat(antwort.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
        .contains("fbcrm_session=")
        .contains("HttpOnly")
        .contains("Secure")
        .contains("SameSite=Strict")
        .contains("Path=/")
        .contains("Max-Age=2592000");
  }

  @Test
  void login_givenTheRightCode_thenAnswersWithTheAccount() {
    // When
    final ResponseEntity<String> antwort = anmeldung();

    // Then
    assertThat(antwort.getBody()).contains("\"displayName\":\"Manne\"").contains(MAIL);
  }

  @Test
  void login_givenTheRightCode_thenNeverLeaksAHash() {
    // When
    final ResponseEntity<String> antwort = anmeldung();

    // Then
    assertThat(antwort.getBody()).doesNotContain("Hash").doesNotContain("$argon2");
  }

  @Test
  void login_givenAWrongCode_thenAnswersUnauthorized() {
    // When
    final ResponseEntity<String> antwort = falscherCode();

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void login_givenAnUnknownAddress_thenAnswersExactlyLikeAWrongCode() {
    // Given
    final ResponseEntity<String> falsch = falscherCode();

    // When
    final ResponseEntity<String> unbekannteAdresse = melde(rest, "fremd@example.org", FALSCH);

    // Then — Kriterium 3: Status und Rumpf sind nicht unterscheidbar.
    assertThat(unbekannteAdresse.getStatusCode()).isEqualTo(falsch.getStatusCode());
    assertThat(unbekannteAdresse.getBody()).isEqualTo(falsch.getBody());
  }

  @Test
  void login_givenAnUnknownAddress_thenCarriesTheSameHeadersAsAWrongCode() {
    // Given
    final ResponseEntity<String> falsch = falscherCode();

    // When
    final ResponseEntity<String> unbekannteAdresse = melde(rest, "fremd@example.org", FALSCH);

    // Then — Kriterium 3: auch keine Kopfzeile verraet den Unterschied.
    assertThat(ohneTransportangaben(unbekannteAdresse)).isEqualTo(ohneTransportangaben(falsch));
  }

  @Test
  void login_givenAFailedAttempt_thenSetsNoCookieAtAll() {
    // When
    final ResponseEntity<String> antwort = falscherCode();

    // Then
    assertThat(antwort.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
  }

  @Test
  void login_givenAnAddressThatIsNoAddress_thenAnswersBadRequest() {
    // When — die Form prueft Bean Validation, nicht der Anwendungsfall.
    final ResponseEntity<String> antwort = melde(rest, "keine-adresse", FALSCH);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void me_givenTheSessionCookie_thenAnswersWithTheAccount() {
    // When
    final ResponseEntity<String> antwort = mitCookie("/api/auth/me", HttpMethod.GET);

    // Then
    assertThat(antwort.getBody()).contains("\"displayName\":\"Manne\"");
  }

  @Test
  void logout_givenTheSessionCookie_thenInvalidatesTheCookie() {
    // When
    final ResponseEntity<String> antwort = mitCookie("/api/auth/logout", HttpMethod.POST);

    // Then — K9: leerer Wert, Max-Age=0.
    assertThat(antwort.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
        .startsWith("fbcrm_session=;")
        .contains("Max-Age=0");
  }

  @Test
  void logout_givenTheSessionCookie_thenAnswersWithoutContent() {
    // When
    final ResponseEntity<String> antwort = mitCookie("/api/auth/logout", HttpMethod.POST);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
  }

  @Test
  void logout_givenTheSessionCookie_thenIncrementsTheSessionGeneration() {
    // Given
    final String cookie = sessionCookie();
    final int vorher = generation();

    // When
    mitCookie("/api/auth/logout", HttpMethod.POST, cookie);

    // Then — E7: jedes vorher ausgestellte Token traegt jetzt eine veraltete Generation.
    assertThat(generation()).isEqualTo(vorher + 1);
  }

  @Test
  void logout_givenTheSessionCookie_thenThePreviousTokenIsRejectedImmediately() {
    // Given
    final String cookie = sessionCookie();
    mitCookie("/api/auth/logout", HttpMethod.POST, cookie);

    // When — wer das Cookie aufbewahrt hat, kommt damit nicht mehr hinein (Kriterium 9).
    final ResponseEntity<String> antwort = mitCookie("/api/auth/me", HttpMethod.GET, cookie);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void logout_givenTheSessionCookie_thenSetsOnlyTheInvalidatingCookie() {
    // When — E6: der Filter verlaengert das Abmelden nicht.
    final ResponseEntity<String> antwort = mitCookie("/api/auth/logout", HttpMethod.POST);

    // Then
    assertThat(antwort.getHeaders().get(HttpHeaders.SET_COOKIE))
        .singleElement()
        .asString()
        .contains("Max-Age=0");
  }

  @Test
  void me_givenTheSessionCookie_thenRenewsTheCookieForTheFullLifetime() {
    // When — Kriterium 9, E5: jede Nutzung verlaengert die Sitzung.
    final ResponseEntity<String> antwort = mitCookie("/api/auth/me", HttpMethod.GET);

    // Then
    assertThat(antwort.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
        .startsWith("fbcrm_session=")
        .contains("HttpOnly")
        .contains("SameSite=Strict")
        .contains("Max-Age=2592000");
  }

  /**
   * Die Kopfzeilen der Antwort ohne das, was der Webserver je Verbindung setzt und die Anwendung
   * nicht bestimmt: den Zeitstempel und die Angaben zur Verbindung. Ob Tomcat eine Verbindung offen
   * haelt oder schliesst, haengt davon ab, wie viele Anfragen schon ueber sie liefen — zwei gleiche
   * Antworten tragen darum einmal {@code Connection: close} und einmal {@code keep-alive} mit
   * {@code Keep-Alive}.
   */
  private static HttpHeaders ohneTransportangaben(final ResponseEntity<String> antwort) {
    final HttpHeaders kopf = new HttpHeaders();
    kopf.putAll(antwort.getHeaders());
    kopf.remove(HttpHeaders.DATE);
    kopf.remove(HttpHeaders.CONNECTION);
    kopf.remove("Keep-Alive");
    return kopf;
  }

  /**
   * Die Zaehlbremse (E9) mit eigener, niedriger Schwelle.
   *
   * <p>Eigene Schalter heissen eigener Anwendungskontext — und damit ein eigener Zaehler. Liefe der
   * Nachweis in derselben Bremse wie die uebrigen Proben, haengte sein Ausgang an der Reihenfolge
   * der Testmethoden.
   */
  @Nested
  @TestPropertySource(properties = "fbcrm.auth.login-max-attempts=2")
  class Zaehlbremse {

    private final TestRestTemplate gebremst;

    /**
     * Ein eigener Client ueber den HTTP-Client des JDK, der eine 429 nicht von selbst wiederholt.
     *
     * <p>Der Apache-Client hinter {@link TestRestTemplate} wiederholt eine Antwort 429 einmal und
     * wartet dafuer, was {@code Retry-After} sagt — seit E14 des Plans #395 also 900 Sekunden je
     * Probe. Geprueft wird hier die erste Antwort der Bremse, nicht die nach dem Warten.
     */
    @Autowired
    Zaehlbremse(final TestRestTemplate kontext) {
      this.gebremst =
          new TestRestTemplate(
              new RestTemplateBuilder()
                  .rootUri(kontext.getRootUri())
                  .requestFactoryBuilder(ClientHttpRequestFactoryBuilder.jdk()));
    }

    @Test
    void login_givenMoreFailuresThanTheThreshold_thenAnswersTooManyRequests() {
      // Given
      IntStream.range(0, 2).forEach(unbenutzt -> melde(gebremst, MAIL, FALSCH));

      // When
      final ResponseEntity<String> antwort = melde(gebremst, MAIL, FALSCH);

      // Then
      assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void login_givenMoreFailuresThanTheThreshold_thenEvenTheRightCodeIsRefused() {
      // Given — die Bremse greift vor der Pruefung, sonst waere sie keine.
      IntStream.range(0, 2).forEach(unbenutzt -> melde(gebremst, MAIL, FALSCH));

      // When
      final ResponseEntity<String> antwort = melde(gebremst, MAIL, code());

      // Then
      assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void login_givenMoreFailuresThanTheThreshold_thenNamesTheWaitInMessageAndHeader() {
      // Given — E14: Meldung und Retry-After entstehen im GlobalExceptionHandler, nicht mehr aus
      // einem festen @ResponseStatus.
      IntStream.range(0, 2).forEach(unbenutzt -> melde(gebremst, MAIL, FALSCH));

      // When
      final ResponseEntity<String> antwort = melde(gebremst, MAIL, FALSCH);

      // Then — die Fehlversuche liegen Sekunden zurueck; aufgerundet bleiben 15 Minuten.
      assertThat(antwort.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("900");
      assertThat(antwort.getBody()).contains("Bitte in 15 Minuten erneut versuchen.");
    }
  }
}
