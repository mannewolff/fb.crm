package org.mwolff.fbcrm.rechnung.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import org.mwolff.fbcrm.rechnung.application.AnfrageGehoertZuAndererRechnung;
import org.mwolff.fbcrm.rechnung.application.ErinnerungsangabenFehlen;
import org.mwolff.fbcrm.rechnung.application.RechnungGeaendert;
import org.mwolff.fbcrm.rechnung.application.RechnungNichtGefunden;
import org.mwolff.fbcrm.rechnung.application.RechnungNichtUeberfaellig;
import org.mwolff.fbcrm.rechnung.application.ZahlungserinnerungErzeugenUseCase;
import org.mwolff.fbcrm.rechnung.application.ZahlungserinnerungErzeugenUseCase.Erzeugt;
import org.mwolff.fbcrm.rechnung.application.ZahlungserinnerungNichtGefunden;
import org.mwolff.fbcrm.rechnung.application.ZahlungserinnerungenLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.Zahlungserinnerungsdokument;
import org.mwolff.fbcrm.rechnung.application.Zahlungserinnerungseintrag;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * Die drei Wege der Zahlungserinnerung an der Schnittstelle (Plan #597, E2, E4, E13; #511,
 * Kriterien 2, 7 bis 9, 14 bis 16).
 *
 * <p>Gegenstand ist die Uebersetzung zwischen Anwendungsfall und HTTP: 201 beim ersten und 200 beim
 * wiederholten Schluessel, 400 ohne oder mit unlesbarem {@code Idempotency-Key}, die Statuscodes
 * der fachlichen Abweisungen, die vier Felder eines Eintrags und die strengen Kopfzeilen des
 * Dokuments. Dass ReadOnly erzeugen nicht darf, aber lesen, prueft der Test hinter der echten
 * Zugangsregel ({@code SecurityConfig}).
 */
@ExtendWith(MockitoExtension.class)
class ZahlungserinnerungControllerTest {

  private static final String PFAD =
      "/api/rechnungen/" + Webdoppel.RECHNUNG + "/zahlungserinnerungen";

  /** Der Stand der Rechnung, den die Seite vorlegt. */
  private static final long STAND = 3L;

  private static final String VORGELEGT = "\"" + STAND + "\"";

  /** Der Kopf mit dem Schluessel je Absicht (E2). */
  private static final String SCHLUESSELKOPF = "Idempotency-Key";

  private static final UUID ANFRAGE = UUID.fromString("7b0e3c1e-7f4a-4d7e-9a43-0c1f6d2b8e51");

  private static final long ERINNERUNG = 40L;
  private static final long ANGEMELDET = 31L;
  private static final long ANNA = 30L;
  private static final Instant ANNAS_AENDERUNG = Instant.parse("2026-11-18T08:42:00Z");

  /** 18.11.2026, 00:30 Uhr deutscher Zeit — in UTC noch der 17. */
  private static final Instant ERSTELLT = Instant.parse("2026-11-17T23:30:00Z");

  private static final String DATEINAME = "Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf";

  private static final String GEHEIMNIS = "geheimnis-mit-mindestens-32-zeichen-laenge";
  private static final String SITZUNGSCOOKIE = "fbcrm_session";
  private static final Instant JETZT = Instant.parse("2026-11-18T09:00:00Z");
  private static final Duration LAUFZEIT = Duration.ofDays(30);

  @Mock private ZahlungserinnerungErzeugenUseCase erzeugen;
  @Mock private ZahlungserinnerungenLesenUseCase lesen;

  private MockMvc mockMvc;

  @BeforeEach
  void baueDenController() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                Long.valueOf(ANGEMELDET), null, List.of()));
    mockMvc =
        MockMvcBuilders.standaloneSetup(new ZahlungserinnerungController(erzeugen, lesen))
            .setControllerAdvice(
                new GlobalExceptionHandler(
                    konto ->
                        konto == ANNA ? Optional.of(new Urheber(ANNA, "Anna")) : Optional.empty()))
            .setCustomArgumentResolvers(
                new Bedingungskopf.Leser(), new AuthenticationPrincipalArgumentResolver())
            .setMessageConverters(Webdoppel.wandlerWieImBetrieb())
            .build();
  }

  @AfterEach
  void raeumeDieSitzungAb() {
    SecurityContextHolder.clearContext();
  }

  private static Zahlungserinnerung erinnerung(final long id, final Instant erstellt) {
    return new Zahlungserinnerung(
        Long.valueOf(id), Webdoppel.RECHNUNG, erstellt, ANGEMELDET, "rechnung/7/e.pdf", ANFRAGE);
  }

  private static MockHttpServletRequestBuilder erzeugeAnfrage() {
    return post(PFAD)
        .header(HttpHeaders.IF_MATCH, VORGELEGT)
        .header(SCHLUESSELKOPF, ANFRAGE.toString());
  }

  private void erzeugenLiefert(final boolean wiederholt) {
    when(erzeugen.erzeuge(Webdoppel.RECHNUNG, STAND, ANFRAGE, ANGEMELDET))
        .thenReturn(new Erzeugt(erinnerung(ERINNERUNG, ERSTELLT), wiederholt, DATEINAME));
  }

  // --- Erzeugen --------------------------------------------------------------------------------

  @Test
  void erzeugen_theFirstTime_thenCreatedWithTheEintrag() throws Exception {
    // Given
    erzeugenLiefert(false);

    // When / Then — Stand, Schluessel und Konto der Sitzung gehen an den Anwendungsfall
    mockMvc
        .perform(erzeugeAnfrage())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(ERINNERUNG))
        .andExpect(jsonPath("$.erstelltAm").value("2026-11-17T23:30:00Z"))
        .andExpect(jsonPath("$.datum").value("2026-11-18"))
        .andExpect(jsonPath("$.dateiname").value(DATEINAME));
  }

  @Test
  void erzeugen_withTheSameSchluesselAgain_thenOkWithTheSameEintrag() throws Exception {
    // Given — E2: der wiederholte Klick bekommt die abgelegte Erinnerung
    erzeugenLiefert(true);

    // When / Then
    mockMvc
        .perform(erzeugeAnfrage())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(ERINNERUNG));
  }

  @Test
  void erzeugen_withoutIdempotencyKey_thenBadRequestAndNothingIsCreated() throws Exception {
    // When / Then — E2: der Schluessel ist Pflicht
    mockMvc
        .perform(post(PFAD).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(erzeugen);
  }

  @Test
  void erzeugen_withAnUnreadableIdempotencyKey_thenBadRequestAndNothingIsCreated()
      throws Exception {
    // When / Then
    mockMvc
        .perform(
            post(PFAD).header(HttpHeaders.IF_MATCH, VORGELEGT).header(SCHLUESSELKOPF, "kein-uuid"))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(erzeugen);
  }

  @Test
  void erzeugen_withoutIfMatch_thenPreconditionRequiredAndNothingIsCreated() throws Exception {
    // When / Then
    mockMvc
        .perform(post(PFAD).header(SCHLUESSELKOPF, ANFRAGE.toString()))
        .andExpect(status().isPreconditionRequired());
    verifyNoInteractions(erzeugen);
  }

  @Test
  void erzeugen_onAnOutdatedStand_thenConflictWithUrheberAndTime() throws Exception {
    // Given — Kriterium 15: Anna hat die Rechnung inzwischen geaendert (#411)
    when(erzeugen.erzeuge(Webdoppel.RECHNUNG, STAND, ANFRAGE, ANGEMELDET))
        .thenThrow(new RechnungGeaendert(ANNA, ANGEMELDET, ANNAS_AENDERUNG));

    // When / Then
    mockMvc
        .perform(erzeugeAnfrage())
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Anna"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-11-18T08:42:00Z"))
        .andExpect(jsonPath("$.konflikt.eigenesFenster").value(false));
  }

  @Test
  void erzeugen_atARechnungThatIsNotUeberfaellig_thenConflict() throws Exception {
    // Given
    when(erzeugen.erzeuge(Webdoppel.RECHNUNG, STAND, ANFRAGE, ANGEMELDET))
        .thenThrow(new RechnungNichtUeberfaellig());

    // When / Then
    mockMvc
        .perform(erzeugeAnfrage())
        .andExpect(status().isConflict())
        .andExpect(
            jsonPath("$.detail")
                .value(
                    "Für diese Rechnung entsteht keine Zahlungserinnerung,"
                        + " sie ist nicht überfällig."));
  }

  @Test
  void erzeugen_withASchluesselOfAnotherRechnung_thenConflict() throws Exception {
    // Given — E2
    when(erzeugen.erzeuge(Webdoppel.RECHNUNG, STAND, ANFRAGE, ANGEMELDET))
        .thenThrow(new AnfrageGehoertZuAndererRechnung());

    // When / Then
    mockMvc
        .perform(erzeugeAnfrage())
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("Diese Anfrage gehört zu einer anderen Rechnung."));
  }

  @Test
  void erzeugen_withMissingEigeneAngaben_thenUnprocessableWithTheFields() throws Exception {
    // Given — Kriterium 16: jede fehlende Angabe in einer Liste. Der Konstruktor gehoert der
    // Anwendungsschicht; die Schnittstelle liest nur Status, Text und Felder.
    final Map<String, List<String>> felder = new LinkedHashMap<>();
    felder.put("name", List.of("fehlt"));
    felder.put("iban", List.of("fehlt"));
    final ErinnerungsangabenFehlen fehlen = mock(ErinnerungsangabenFehlen.class);
    when(fehlen.felder()).thenReturn(felder);
    when(erzeugen.erzeuge(Webdoppel.RECHNUNG, STAND, ANFRAGE, ANGEMELDET)).thenThrow(fehlen);

    // When / Then
    mockMvc
        .perform(erzeugeAnfrage())
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.detail").value(ErinnerungsangabenFehlen.MELDUNG))
        .andExpect(jsonPath("$.fieldErrors.name[0]").value("fehlt"))
        .andExpect(jsonPath("$.fieldErrors.iban[0]").value("fehlt"));
  }

  // --- Liste -----------------------------------------------------------------------------------

  @Test
  void liste_thenTheEintraegeWithTheirFourFieldsInTheOrderOfTheUseCase() throws Exception {
    // Given — der Anwendungsfall liefert die neueste zuerst
    when(lesen.liste(Webdoppel.RECHNUNG))
        .thenReturn(
            List.of(
                new Zahlungserinnerungseintrag(
                    erinnerung(41L, Instant.parse("2026-11-18T10:15:00Z")), DATEINAME),
                new Zahlungserinnerungseintrag(erinnerung(ERINNERUNG, ERSTELLT), DATEINAME)));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].id").value(41))
        .andExpect(jsonPath("$[0].erstelltAm").value("2026-11-18T10:15:00Z"))
        .andExpect(jsonPath("$[0].datum").value("2026-11-18"))
        .andExpect(jsonPath("$[0].dateiname").value(DATEINAME))
        .andExpect(jsonPath("$[1].id").value(ERINNERUNG))
        .andExpect(jsonPath("$[1].erstelltAm").value("2026-11-17T23:30:00Z"))
        .andExpect(jsonPath("$[1].datum").value("2026-11-18"));
  }

  @Test
  void liste_withoutErinnerung_thenAnEmptyList() throws Exception {
    // Given
    when(lesen.liste(Webdoppel.RECHNUNG)).thenReturn(List.of());

    // When / Then
    mockMvc.perform(get(PFAD)).andExpect(status().isOk()).andExpect(content().json("[]"));
  }

  @Test
  void liste_withAnUnknownRechnung_thenNotFound() throws Exception {
    // Given
    when(lesen.liste(Webdoppel.RECHNUNG)).thenThrow(new RechnungNichtGefunden());

    // When / Then
    mockMvc.perform(get(PFAD)).andExpect(status().isNotFound());
  }

  // --- Dokument --------------------------------------------------------------------------------

  @Test
  void dokument_thenThePdfAsAttachmentWithTheSandbox() throws Exception {
    // Given — Fund 3 der Pruefung: attachment und Sandbox wie beim Rechnungsdokument, nie inline
    when(lesen.dokument(Webdoppel.RECHNUNG, ERINNERUNG))
        .thenReturn(
            Zahlungserinnerungsdokument.von(
                "RE-2026-0042", LocalDate.of(2026, 11, 18), Webdoppel.PDF.clone()));

    // When / Then
    mockMvc
        .perform(get(PFAD + "/" + ERINNERUNG + "/dokument"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_PDF))
        .andExpect(content().bytes(Webdoppel.PDF.clone()))
        .andExpect(
            header()
                .string(
                    HttpHeaders.CONTENT_DISPOSITION,
                    "attachment; filename=\"" + DATEINAME + "\"; filename*=UTF-8''" + DATEINAME))
        .andExpect(header().string("Content-Security-Policy", "sandbox"))
        .andExpect(
            header().string(HttpHeaders.CONTENT_LENGTH, String.valueOf(Webdoppel.PDF.length)));
  }

  @Test
  void dokument_ofAnErinnerungOfAnotherRechnung_thenNotFound() throws Exception {
    // Given
    when(lesen.dokument(Webdoppel.RECHNUNG, ERINNERUNG))
        .thenThrow(new ZahlungserinnerungNichtGefunden());

    // When / Then
    mockMvc.perform(get(PFAD + "/" + ERINNERUNG + "/dokument")).andExpect(status().isNotFound());
  }

  @Test
  void dokument_withAnUnknownRechnung_thenNotFound() throws Exception {
    // Given
    when(lesen.dokument(Webdoppel.RECHNUNG, ERINNERUNG)).thenThrow(new RechnungNichtGefunden());

    // When / Then
    mockMvc.perform(get(PFAD + "/" + ERINNERUNG + "/dokument")).andExpect(status().isNotFound());
  }

  // --- Kein Aendern, kein Loeschen (Kriterium 9) --------------------------------------------

  @Test
  void controller_thenHasNoMappingToChangeOrDelete() {
    // Kriterium 9, E13: Eine abgelegte Erinnerung laesst sich weder aendern noch loeschen.
    final boolean schreibt =
        Arrays.stream(ZahlungserinnerungController.class.getDeclaredMethods())
            .anyMatch(ZahlungserinnerungControllerTest::aendertOderLoescht);
    assertThat(schreibt).isFalse();
  }

  private static boolean aendertOderLoescht(final Method methode) {
    return methode.isAnnotationPresent(PutMapping.class)
        || methode.isAnnotationPresent(DeleteMapping.class)
        || methode.isAnnotationPresent(PatchMapping.class);
  }

  // --- Rollen hinter der echten Zugangsregel (Kriterium 14) ---------------------------------

  @Test
  void erzeugen_asReadOnly_thenForbiddenAndNothingIsCreated() throws Exception {
    // Given
    final MockMvc mitRegel = mitZugangsregel(Role.READ_ONLY);

    // When / Then
    mitRegel.perform(erzeugeAnfrage().cookie(sitzung())).andExpect(status().isForbidden());
    verifyNoInteractions(erzeugen);
  }

  @Test
  void erzeugen_asEmployee_thenCreated() throws Exception {
    // Given
    final MockMvc mitRegel = mitZugangsregel(Role.EMPLOYEE);
    erzeugenLiefert(false);

    // When / Then
    mitRegel.perform(erzeugeAnfrage().cookie(sitzung())).andExpect(status().isCreated());
  }

  @Test
  void liste_asReadOnly_thenOk() throws Exception {
    // Given
    final MockMvc mitRegel = mitZugangsregel(Role.READ_ONLY);
    when(lesen.liste(Webdoppel.RECHNUNG)).thenReturn(List.of());

    // When / Then
    mitRegel.perform(get(PFAD).cookie(sitzung())).andExpect(status().isOk());
  }

  @Test
  void dokument_asReadOnly_thenOk() throws Exception {
    // Given
    final MockMvc mitRegel = mitZugangsregel(Role.READ_ONLY);
    when(lesen.dokument(anyLong(), anyLong()))
        .thenReturn(
            Zahlungserinnerungsdokument.von(
                "RE-2026-0042", LocalDate.of(2026, 11, 18), Webdoppel.PDF.clone()));

    // When / Then
    mitRegel
        .perform(get(PFAD + "/" + ERINNERUNG + "/dokument").cookie(sitzung()))
        .andExpect(status().isOk());
    verify(lesen).dokument(Webdoppel.RECHNUNG, ERINNERUNG);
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
   * RechnungControllerTest: Die Rolle kommt aus dem Konto der Sitzung.
   */
  private MockMvc mitZugangsregel(final Role rolle) {
    final AccountRepository konten = mock(AccountRepository.class);
    when(konten.findById(ANGEMELDET))
        .thenReturn(Optional.of(Konten.mit(ANGEMELDET, "anna@example.org", rolle, true, 0, JETZT)));
    final GenericWebApplicationContext kontext =
        new GenericWebApplicationContext(new MockServletContext());
    AnnotationConfigUtils.registerAnnotationConfigProcessors(kontext);
    kontext.registerBean(AuthProperties.class, ZahlungserinnerungControllerTest::schalter);
    kontext.registerBean(Clock.class, ZahlungserinnerungControllerTest::uhr);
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
        ZahlungserinnerungController.class,
        () -> new ZahlungserinnerungController(erzeugen, lesen));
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
