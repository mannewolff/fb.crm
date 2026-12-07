package org.mwolff.fbcrm.rechnung.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.auth.AuthProperties;
import org.mwolff.fbcrm.auth.Konten;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.auth.domain.Role;
import org.mwolff.fbcrm.auth.domain.SessionTokens;
import org.mwolff.fbcrm.auth.infrastructure.SessionTokenCodec;
import org.mwolff.fbcrm.auth.web.SecurityConfig;
import org.mwolff.fbcrm.auth.web.SessionCookieFactory;
import org.mwolff.fbcrm.auth.web.VerbotenAntwort;
import org.mwolff.fbcrm.common.OperationsProperties;
import org.mwolff.fbcrm.common.Urheber;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.common.web.BedingungskopfKonfiguration;
import org.mwolff.fbcrm.common.web.GlobalExceptionHandler;
import org.mwolff.fbcrm.mail.MailProperties;
import org.mwolff.fbcrm.rechnung.application.RechnungseinstellungenGeaendert;
import org.mwolff.fbcrm.rechnung.application.RechnungseinstellungenLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungseinstellungenMitNummer;
import org.mwolff.fbcrm.rechnung.application.RechnungseinstellungenPflegenUseCase;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * Die Uebersetzung zwischen Anwendungsfall und HTTP fuer die beiden Wege der Rechnungseinstellungen
 * (fachliche Quelle #159, Kriterien 5 und 7 bis 10).
 *
 * <p>Zwei Blickwinkel in einer Klasse, wie bei {@code EigeneAngabenControllerTest}: die Abbildung
 * direkt an den Methoden, und die Faelle, bei denen die <b>Form</b> der Antwort die Aussage ist —
 * Statuscodes und Feldfehler — ueber eine schlanke MockMvc-Strecke mit dem echten {@link
 * GlobalExceptionHandler}.
 *
 * <p>Der {@code PUT} legt den Stand vor (#411, Kriterium 4; Plan #415, E2, E3, E14): ohne {@code
 * If-Match} 428, auf veraltetem Stand 409 mit der Erweiterung {@code konflikt}, sonst 200 mit dem
 * neuen Stand samt erhoehter Version.
 */
@ExtendWith(MockitoExtension.class)
class RechnungseinstellungenControllerTest {

  private static final String PFAD = "/api/rechnung/einstellungen";
  private static final String GUELTIGES_MUSTER = "\"{NNNN}-{JJJJ}\"";

  /** Der Stand, den die Maske vorlegt (Plan #415, E2). */
  private static final long STAND = 3L;

  /** Derselbe Stand als starkes Etikett im Kopf {@code If-Match}. */
  private static final String VORGELEGT = "\"" + STAND + "\"";

  /** Das angemeldete Konto. */
  private static final long ANGEMELDET = 31L;

  /** Das Konto, das inzwischen geaendert hat. */
  private static final long ANNA = 30L;

  private static final Instant ANNAS_AENDERUNG = Instant.parse("2026-10-06T08:42:00Z");

  /** Das Geheimnis, mit dem die Sitzungen hinter der echten Zugangsregel signiert sind. */
  private static final String GEHEIMNIS = "geheimnis-mit-mindestens-32-zeichen-laenge";

  private static final String SITZUNGSCOOKIE = "fbcrm_session";
  private static final Instant JETZT = Instant.parse("2026-10-06T09:00:00Z");
  private static final Duration LAUFZEIT = Duration.ofDays(30);

  private static final Rechnungseinstellungen EINGEREICHT =
      new Rechnungseinstellungen(
          new Nummernmuster("R{JJ}-{NNNN}"), new BigDecimal("19.50"), 14, false);

  @Mock private RechnungseinstellungenLesenUseCase lesen;
  @Mock private RechnungseinstellungenPflegenUseCase pflegen;

  private RechnungseinstellungenController controller;
  private MockMvc mockMvc;

  @BeforeEach
  void baueDenController() {
    // Die Sitzung wie im Betrieb: die Kennung des Kontos als Principal (Plan #415, E14).
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                Long.valueOf(ANGEMELDET), null, List.of()));
    controller = new RechnungseinstellungenController(lesen, pflegen);
    mockMvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(
                new GlobalExceptionHandler(
                    konto ->
                        konto == ANNA ? Optional.of(new Urheber(ANNA, "Anna")) : Optional.empty()))
            .setCustomArgumentResolvers(
                new Bedingungskopf.Leser(), new AuthenticationPrincipalArgumentResolver())
            .build();
  }

  @AfterEach
  void raeumeDieSitzungAb() {
    SecurityContextHolder.clearContext();
  }

  private static RechnungseinstellungenMitNummer vorbelegt() {
    return new RechnungseinstellungenMitNummer(
        new Rechnungseinstellungen(
            new Nummernmuster("{NNNN}-{JJJJ}"), new BigDecimal("19.00"), 10, false),
        1,
        STAND);
  }

  /** Der Anwendungsfall nimmt jede gueltige Eingabe an und meldet den erhoehten Stand. */
  private void nimmtAn() {
    when(pflegen.pflege(any(), anyInt(), anyLong(), anyLong()))
        .thenReturn(new RechnungseinstellungenMitNummer(EINGEREICHT, 4, STAND + 1));
  }

  /**
   * Der Rumpf des {@code PUT}. Die Stuecke kommen als JSON-Schnipsel herein, damit ein Test auch
   * {@code null} und einen falsch getypten Wert einreichen kann.
   */
  private static String rumpf(
      final String muster, final String nummer, final String steuersatz, final String ziel) {
    return rumpf(muster, nummer, steuersatz, ziel, "false");
  }

  /**
   * Derselbe Rumpf mit dem Schalter der Betriebsart (Plan #608, E1); {@code null} laesst das Feld
   * ganz weg.
   */
  private static String rumpf(
      final String muster,
      final String nummer,
      final String steuersatz,
      final String ziel,
      final @Nullable String kleinunternehmer) {
    return "{\"nummerMuster\":"
        + muster
        + ",\"naechsteNummer\":"
        + nummer
        + ",\"steuersatz\":"
        + steuersatz
        + ",\"zahlungszielTage\":"
        + ziel
        + (kleinunternehmer == null ? "" : ",\"kleinunternehmer\":" + kleinunternehmer)
        + "}";
  }

  private void weiseAb(final String rumpf, final String feld) throws Exception {
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors." + feld).isArray());

    // Kriterium 10: bei einem Fehler geht nichts in den Bestand.
    verifyNoInteractions(pflegen);
  }

  private void weiseMusterAb(final String musterAlsJson) throws Exception {
    weiseAb(rumpf(musterAlsJson, "1", "\"19.00\"", "10"), "nummerMuster");
  }

  @Test
  void lesen_thenAnswersWithEveryValue() {
    // Given
    when(lesen.lese()).thenReturn(vorbelegt());

    // When
    final RechnungseinstellungenResponse antwort = controller.lesen();

    // Then — das Muster geht als Text hinaus, nicht als geschachteltes Objekt.
    assertThat(antwort)
        .isEqualTo(
            new RechnungseinstellungenResponse(
                "{NNNN}-{JJJJ}", 1, new BigDecimal("19.00"), 10, false, STAND));
  }

  @Test
  void lesen_thenCarriesTheTaxRateAsAJsonNumber() throws Exception {
    // Given — Kriterium 5. Der Steuersatz geht wie {@code summe} in den Angebots-Antworten als
    // Dezimalzahl hinaus; als Zeichenkette muesste das Frontend zwei Formen desselben Wertes
    // lesen.
    when(lesen.lese()).thenReturn(vorbelegt());

    // When
    final String inhalt =
        mockMvc
            .perform(get(PFAD))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.nummerMuster").value("{NNNN}-{JJJJ}"))
            .andExpect(jsonPath("$.naechsteNummer").value(1))
            .andExpect(jsonPath("$.zahlungszielTage").value(10))
            .andExpect(jsonPath("$.kleinunternehmer").value(false))
            .andExpect(jsonPath("$.version").value(STAND))
            .andReturn()
            .getResponse()
            .getContentAsString();

    // Then — ohne Anfuehrungszeichen um den Wert.
    assertThat(inhalt).contains("\"steuersatz\":19.00");
  }

  @Test
  void pflegen_thenPassesTheValuesStandAndKontoOn() {
    // Given
    nimmtAn();

    // When
    final RechnungseinstellungenResponse antwort =
        controller.pflegen(
            new Bedingungskopf(STAND),
            ANGEMELDET,
            new RechnungseinstellungenRequest(
                "R{JJ}-{NNNN}", 4, new BigDecimal("19.50"), 14, Boolean.FALSE));

    // Then — die Nummer geht getrennt mit; sie gehoert dem Nummernkreis (#175).
    verify(pflegen).pflege(EINGEREICHT, 4, STAND, ANGEMELDET);
    assertThat(antwort)
        .isEqualTo(
            new RechnungseinstellungenResponse(
                "R{JJ}-{NNNN}", 4, new BigDecimal("19.50"), 14, false, STAND + 1));
  }

  @Test
  void pflegen_withTheCurrentStand_thenAnswers200WithTheRaisedVersion() throws Exception {
    // Given — #411, Kriterium 8: auf dem aktuellen Stand merkt man vom Schutz nichts.
    nimmtAn();

    // When — der Steuersatz kommt als Dezimaltext aus der Maske.
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf("\"R{JJ}-{NNNN}\"", "4", "\"19.50\"", "14")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nummerMuster").value("R{JJ}-{NNNN}"))
        .andExpect(jsonPath("$.naechsteNummer").value(4))
        .andExpect(jsonPath("$.version").value(STAND + 1));

    // Then — Stand und Konto aus Kopf und Sitzung.
    verify(pflegen).pflege(EINGEREICHT, 4, STAND, ANGEMELDET);
  }

  @Test
  void pflegen_withoutIfMatch_thenAnswers428AndChangesNothing() throws Exception {
    // When / Then — E3: ohne vorgelegten Stand wird nicht geschrieben, auch nicht vorher
    // geprueft.
    mockMvc
        .perform(
            put(PFAD)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf("\"R{JJ}-{NNNN}\"", "4", "\"19.50\"", "14")))
        .andExpect(status().isPreconditionRequired())
        .andExpect(jsonPath("$.detail").value(Bedingungskopf.MELDUNG));
    verifyNoInteractions(pflegen, lesen);
  }

  @Test
  void pflegen_withAnOutdatedStand_thenAnswers409WithTheConflict() throws Exception {
    // Given — #411, Kriterium 4: Anna hat die Einstellungen inzwischen gespeichert.
    when(pflegen.pflege(EINGEREICHT, 4, STAND, ANGEMELDET))
        .thenThrow(new RechnungseinstellungenGeaendert(ANNA, ANGEMELDET, ANNAS_AENDERUNG));

    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf("\"R{JJ}-{NNNN}\"", "4", "\"19.50\"", "14")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Anna"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-10-06T08:42:00Z"))
        .andExpect(jsonPath("$.konflikt.eigenesFenster").value(false));
  }

  @ParameterizedTest
  @CsvSource({"1, 0.00, 0", "1, 100.00, 0", "1, 19.50, 14"})
  void pflegen_givenAnAcceptedBoundary_thenAnswersWith200(
      final String nummer, final String steuersatz, final String ziel) throws Exception {
    // Given
    nimmtAn();

    // When / Then — die Grenzen selbst sind gueltig: naechste Nummer 1, Steuersatz 0 und 100,
    // Zahlungsziel 0.
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf(GUELTIGES_MUSTER, nummer, "\"" + steuersatz + "\"", ziel)))
        .andExpect(status().isOk());
  }

  @ParameterizedTest
  @CsvSource({
    "0, 19.00, 10, naechsteNummer",
    "1, -0.01, 10, steuersatz",
    "1, 100.01, 10, steuersatz",
    "1, 19.555, 10, steuersatz",
    "1, 19.00, -1, zahlungszielTage"
  })
  void pflegen_givenARefusedNumber_thenAnswersWithTheFieldErrorOnThatField(
      final String nummer, final String steuersatz, final String ziel, final String feld)
      throws Exception {
    // When / Then — Kriterium 9: die Meldung haengt an dem Feld, das sie ausgeloest hat.
    weiseAb(rumpf(GUELTIGES_MUSTER, nummer, "\"" + steuersatz + "\"", ziel), feld);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "ohne-nummer-{JJJJ}", "{NNNN}-{NNNN}", "{JJJ}-{NNNN}"})
  void pflegen_givenARefusedPattern_thenAnswersWithTheFieldErrorOnThePattern(final String muster)
      throws Exception {
    // When / Then — Kriterium 8: die eigene Pruefregel befragt {@code Nummernmuster}, und der
    // Fehler kommt am Feld an. Ohne sie zerbraeche der Record-Konstruktor des Musters erst beim
    // Umsetzen und die Antwort waere ein 500.
    weiseMusterAb("\"" + muster + "\"");
  }

  @Test
  void pflegen_givenAPatternLongerThanTheColumn_thenAnswersWithTheFieldErrorOnThePattern()
      throws Exception {
    // Given — ein Zeichen mehr als {@code rechnung_einstellungen.nummer_muster} traegt.
    final String zuLang = "{NNNN}" + "a".repeat(Nummernmuster.MAX_LAENGE + 1 - "{NNNN}".length());
    assertThat(zuLang).hasSize(Nummernmuster.MAX_LAENGE + 1);

    // When / Then — die Grenze steht an der Schnittstelle; sonst antwortete die Anwendung mit
    // einem Datenbankfehler statt mit einer Meldung am Feld.
    weiseMusterAb("\"" + zuLang + "\"");
  }

  @Test
  void pflegen_givenNoPattern_thenAnswersWithTheFieldErrorOnThePattern() throws Exception {
    // When / Then — das Muster ist Pflicht (Kriterium 8): ein fehlendes Feld ist kein leeres
    // Muster, sondern gar keines, und beide bekommen dieselbe Meldung am Feld.
    weiseMusterAb("null");
  }

  @Test
  void lesen_givenTheKleinunternehmerSwitchOn_thenCarriesItAndStillTheTaxRate() throws Exception {
    // Given — Plan #608, E1: der Satz bleibt gespeichert und sichtbar (#556, Kriterium 2).
    when(lesen.lese())
        .thenReturn(
            new RechnungseinstellungenMitNummer(
                new Rechnungseinstellungen(
                    new Nummernmuster("{NNNN}-{JJJJ}"), new BigDecimal("19.00"), 10, true),
                1,
                STAND));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kleinunternehmer").value(true))
        .andExpect(jsonPath("$.steuersatz").value(19.00));
  }

  @Test
  void pflegen_withKleinunternehmerAsCLevel_thenAnswers200WithTheSwitchInTheAnswer()
      throws Exception {
    // Given — Plan #608, E16: hinter der echten Zugangsregel speichert ein C-Level den Schalter.
    final Rechnungseinstellungen eingeschaltet =
        new Rechnungseinstellungen(
            new Nummernmuster("R{JJ}-{NNNN}"), new BigDecimal("19.00"), 14, true);
    when(pflegen.pflege(eingeschaltet, 4, STAND, ANGEMELDET))
        .thenReturn(new RechnungseinstellungenMitNummer(eingeschaltet, 4, STAND + 1));

    // When / Then
    mitZugangsregel(Role.C_LEVEL)
        .perform(
            put(PFAD)
                .cookie(sitzung())
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf("\"R{JJ}-{NNNN}\"", "4", "\"19.00\"", "14", "true")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kleinunternehmer").value(true))
        .andExpect(jsonPath("$.steuersatz").value(19.00))
        .andExpect(jsonPath("$.version").value(STAND + 1));
    verify(pflegen).pflege(eingeschaltet, 4, STAND, ANGEMELDET);
  }

  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"EMPLOYEE", "READ_ONLY"})
  void pflegen_withKleinunternehmerAsAnotherRole_thenForbiddenAndNothingIsStored(final Role rolle)
      throws Exception {
    // When / Then — Plan #608, E16: keine neue Regel; der PUT steht nur C-Level offen.
    mitZugangsregel(rolle)
        .perform(
            put(PFAD)
                .cookie(sitzung())
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf("\"R{JJ}-{NNNN}\"", "4", "\"19.00\"", "14", "true")))
        .andExpect(status().isForbidden());
    verifyNoInteractions(pflegen);
  }

  @ParameterizedTest
  @EnumSource(
      value = Role.class,
      names = {"C_LEVEL", "READ_ONLY"})
  void lesen_asARoleThatSeesTheSettings_thenAnswersWithTheSwitch(final Role rolle)
      throws Exception {
    // Given — Plan #608, E16: wer nur lesen darf, sieht den Stand des Schalters. Die Zugangsregel
    // bleibt, wie sie ist: Employee erreicht die Einstellungen weiterhin gar nicht (Plan #414).
    when(lesen.lese()).thenReturn(vorbelegt());

    // When / Then
    mitZugangsregel(rolle)
        .perform(get(PFAD).cookie(sitzung()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kleinunternehmer").value(false))
        .andExpect(jsonPath("$.steuersatz").value(19.00));
  }

  @Test
  void pflegen_givenNoKleinunternehmer_thenAnswersWithTheFieldErrorOnTheSwitch() throws Exception {
    // When / Then — Plan #608, E1: das Feld ist Pflicht wie die uebrigen vier.
    weiseAb(rumpf(GUELTIGES_MUSTER, "1", "\"19.00\"", "10", null), "kleinunternehmer");
  }

  @Test
  void pflegen_givenKleinunternehmerNull_thenAnswersWithTheFieldErrorOnTheSwitch()
      throws Exception {
    // When / Then — ausdruecklich leer ist so wenig ein Wert wie gar keiner.
    weiseAb(rumpf(GUELTIGES_MUSTER, "1", "\"19.00\"", "10", "null"), "kleinunternehmer");
  }

  @Test
  void message_thenNamesThePlaceholders() {
    // When / Then — die Meldung soll sagen, woran es lag; ohne die Platzhalter muesste der
    // Benutzer raten.
    assertThat(NummernmusterConstraint.MELDUNG).contains("{NNNN}");
  }

  private static AuthProperties schalter() {
    return new AuthProperties(
        GEHEIMNIS,
        LAUFZEIT,
        SITZUNGSCOOKIE,
        true,
        10,
        Duration.ofMinutes(15),
        5,
        Duration.ofHours(1),
        10,
        Duration.ofHours(24),
        Duration.ofMinutes(10),
        5,
        List.of());
  }

  private static Clock uhr() {
    return Clock.fixed(JETZT, ZoneOffset.UTC);
  }

  /** Das Sitzungscookie des angemeldeten Kontos, signiert wie im Betrieb. */
  private static Cookie sitzung() {
    return new Cookie(
        SITZUNGSCOOKIE,
        new SessionTokenCodec(schalter(), uhr()).encode(ANGEMELDET, 0, JETZT, LAUFZEIT));
  }

  /*
   * Derselbe Controller hinter der echten Zugangsregel (SecurityConfig), wie in
   * RechnungControllerTest: Die Rolle kommt wie im Betrieb aus dem Konto der Sitzung. Dass die
   * Regel jeden schreibenden Weg erfasst, weist RollenZugangIT gegen den laufenden Server nach.
   */
  private MockMvc mitZugangsregel(final Role rolle) {
    SecurityContextHolder.clearContext();
    final AccountRepository konten = mock(AccountRepository.class);
    when(konten.findById(ANGEMELDET))
        .thenReturn(Optional.of(Konten.mit(ANGEMELDET, "anna@example.org", rolle, true, 0, JETZT)));
    final GenericWebApplicationContext kontext =
        new GenericWebApplicationContext(new MockServletContext());
    AnnotationConfigUtils.registerAnnotationConfigProcessors(kontext);
    kontext.registerBean(AuthProperties.class, RechnungseinstellungenControllerTest::schalter);
    kontext.registerBean(Clock.class, RechnungseinstellungenControllerTest::uhr);
    kontext.registerBean(SessionTokens.class, () -> new SessionTokenCodec(schalter(), uhr()));
    kontext.registerBean(AccountRepository.class, () -> konten);
    kontext.registerBean(SessionCookieFactory.class, SessionCookieFactory::new);
    kontext.registerBean(VerbotenAntwort.class, () -> new VerbotenAntwort(new ObjectMapper()));
    kontext.registerBean(
        MailProperties.class,
        () -> new MailProperties(false, "no-reply@fbcrm.local", "https://localhost"));
    kontext.registerBean(OperationsProperties.class, () -> new OperationsProperties(false));
    kontext.registerBean(ObjectMapper.class, () -> new ObjectMapper());
    kontext.registerBean(
        RechnungseinstellungenController.class,
        () -> new RechnungseinstellungenController(lesen, pflegen));
    kontext.registerBean(
        GlobalExceptionHandler.class, () -> new GlobalExceptionHandler(konto -> Optional.empty()));
    kontext.registerBean(BedingungskopfKonfiguration.class);
    kontext.registerBean(Webschicht.class);
    kontext.registerBean(SecurityConfig.class);
    kontext.refresh();
    return MockMvcBuilders.webAppContextSetup(kontext)
        .addFilters(kontext.getBean("springSecurityFilterChain", Filter.class))
        .build();
  }

  /** Spring MVC ohne Spring Boot — genug fuer Controller, Advice und Argumentaufloeser. */
  @Configuration
  @EnableWebMvc
  static class Webschicht {}
}
