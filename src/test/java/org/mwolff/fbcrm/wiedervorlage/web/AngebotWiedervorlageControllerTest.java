package org.mwolff.fbcrm.wiedervorlage.web;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.common.Urheber;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.common.web.GlobalExceptionHandler;
import org.mwolff.fbcrm.wiedervorlage.application.KeineWiedervorlage;
import org.mwolff.fbcrm.wiedervorlage.application.NotizMehrzeilig;
import org.mwolff.fbcrm.wiedervorlage.application.TraegerNichtGefunden;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageErledigt;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageGeaendert;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageInzwischenGesetzt;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageMitNamen;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageUseCase;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Uebersetzung zwischen Anwendungsfall und HTTP fuer die Wiedervorlage am Angebot (Plan #568,
 * E5, E7, E12; fachliche Quelle #502).
 *
 * <p>Dieselbe Strecke wie {@code FirmaVerlaufControllerTest}: {@code standaloneSetup} mit dem
 * echten {@link GlobalExceptionHandler}, damit Statuscodes, Konflikt mit Art, Urheber und Zeitpunkt
 * und die Feldfehler mitgeprueft werden. Die Sitzung steht als {@link SecurityContextHolder} mit
 * der Kennung des Kontos als Principal.
 *
 * <p>Gegenstand: {@code GET} mit und ohne Wiedervorlage, 201 beim Setzen ohne Kopf, 204 beim
 * Erledigen, 428 ohne {@code If-Match} bei {@code PUT} und {@code DELETE}, 400 ohne Datum und an
 * der Grenze von 200 Zeichen, 400 mit {@code fieldErrors.notiz} bei einem Zeilenumbruch, 409 fuer
 * die Konfliktarten und 404 fuer ein unbekanntes Angebot und eine fehlende Wiedervorlage.
 */
@ExtendWith(MockitoExtension.class)
class AngebotWiedervorlageControllerTest {

  private static final long ANGEBOT = 7L;
  private static final Traeger AM_ANGEBOT = new Traeger.Angebot(ANGEBOT);
  private static final long ANGEMELDET = 21L;
  private static final String GESPEICHERT_VON = "Anna Adler";
  private static final String PFAD = "/api/angebote/{angebotId}/wiedervorlage";
  private static final LocalDate DATUM = LocalDate.of(2026, 12, 15);
  private static final String NOTIZ = "Nachfassen.";
  private static final String RUMPF = "{\"datum\":\"2026-12-15\",\"notiz\":\"Nachfassen.\"}";
  private static final Instant ANGELEGT = Instant.parse("2026-11-30T08:00:00Z");

  /** Der Stand, den die Ansicht vorlegt. */
  private static final long STAND = 3L;

  private static final String VORGELEGT = "\"" + STAND + "\"";

  /** Das Konto, das vorher geaendert oder erledigt hat. */
  private static final long BERT = 30L;

  private static final Instant VORHIN = Instant.parse("2026-11-30T09:12:00Z");

  @Mock private WiedervorlageUseCase useCase;

  private MockMvc mockMvc;

  @BeforeEach
  void baueDenController() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                Long.valueOf(ANGEMELDET), null, List.of()));
    mockMvc =
        MockMvcBuilders.standaloneSetup(new AngebotWiedervorlageController(useCase))
            .setControllerAdvice(
                new GlobalExceptionHandler(
                    konto ->
                        konto == BERT ? Optional.of(new Urheber(BERT, "Bert")) : Optional.empty()))
            .setCustomArgumentResolvers(
                new Bedingungskopf.Leser(), new AuthenticationPrincipalArgumentResolver())
            // Wie Spring Boot: ein Datum geht als JJJJ-MM-TT hinaus, nicht als Zahlenliste.
            .setMessageConverters(
                new MappingJackson2HttpMessageConverter(
                    Jackson2ObjectMapperBuilder.json()
                        .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                        .build()))
            .build();
  }

  @AfterEach
  void raeumeDieSitzungAb() {
    SecurityContextHolder.clearContext();
  }

  private static WiedervorlageMitNamen wiedervorlage(
      final LocalDate datum, final @Nullable String notiz) {
    return new WiedervorlageMitNamen(
        new Wiedervorlage(
            5L, AM_ANGEBOT, datum, notiz, ANGELEGT, ANGELEGT, STAND + 1, ANGEMELDET, null, null),
        GESPEICHERT_VON);
  }

  private static String rumpfMitNotiz(final String notiz) {
    return "{\"datum\":\"2026-12-15\",\"notiz\":\"" + notiz + "\"}";
  }

  @Test
  void lesen_thenAnswersWithTheWiedervorlageTheNameAndTheVersion() throws Exception {
    // Given — Kriterium 1: Datum, Notiz und wer zuletzt gespeichert hat.
    when(useCase.lesen(AM_ANGEBOT)).thenReturn(Optional.of(wiedervorlage(DATUM, NOTIZ)));

    // When / Then
    mockMvc
        .perform(get(PFAD, Long.valueOf(ANGEBOT)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.wiedervorlage.datum").value("2026-12-15"))
        .andExpect(jsonPath("$.wiedervorlage.notiz").value(NOTIZ))
        .andExpect(jsonPath("$.wiedervorlage.gespeichertVon").value(GESPEICHERT_VON))
        .andExpect(jsonPath("$.wiedervorlage.version").value(STAND + 1))
        .andExpect(jsonPath("$.wiedervorlage.geaendertVon").doesNotExist())
        .andExpect(jsonPath("$.wiedervorlage.erledigtAm").doesNotExist());
  }

  @Test
  void lesen_withoutWiedervorlage_thenAnswersWithNull() throws Exception {
    // Given — Kriterium 1: ohne Wiedervorlage ist nichts vorgemerkt.
    when(useCase.lesen(AM_ANGEBOT)).thenReturn(Optional.empty());

    // When / Then
    mockMvc
        .perform(get(PFAD, Long.valueOf(ANGEBOT)))
        .andExpect(status().isOk())
        .andExpect(content().json("{\"wiedervorlage\":null}", JsonCompareMode.STRICT));
  }

  @Test
  void lesen_withoutNotiz_thenAnswersWithNotizNull() throws Exception {
    // Given — Kriterium 3: die Notiz ist freiwillig.
    when(useCase.lesen(AM_ANGEBOT)).thenReturn(Optional.of(wiedervorlage(DATUM, null)));

    // When / Then
    mockMvc
        .perform(get(PFAD, Long.valueOf(ANGEBOT)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.wiedervorlage.notiz").isEmpty());
  }

  @Test
  void lesen_whenTheAngebotIsUnknown_thenAnswers404() throws Exception {
    // Given
    when(useCase.lesen(AM_ANGEBOT)).thenThrow(new TraegerNichtGefunden());

    // When / Then
    mockMvc
        .perform(get(PFAD, Long.valueOf(ANGEBOT)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value(TraegerNichtGefunden.MELDUNG));
  }

  @Test
  void setzen_withoutIfMatch_thenAnswers201WithTheWiedervorlage() throws Exception {
    // Given — E5: Setzen nimmt keinen Kopf.
    when(useCase.setzen(AM_ANGEBOT, DATUM, NOTIZ, ANGEMELDET))
        .thenReturn(wiedervorlage(DATUM, NOTIZ));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.datum").value("2026-12-15"))
        .andExpect(jsonPath("$.notiz").value(NOTIZ))
        .andExpect(jsonPath("$.gespeichertVon").value(GESPEICHERT_VON))
        .andExpect(jsonPath("$.version").value(STAND + 1));
  }

  @Test
  void setzen_withADateInThePast_thenAnswers201() throws Exception {
    // Given — Kriterium 2, E12: keine Grenze nach hinten.
    final LocalDate frueher = LocalDate.of(2020, 1, 31);
    when(useCase.setzen(eq(AM_ANGEBOT), eq(frueher), isNull(), eq(ANGEMELDET)))
        .thenReturn(wiedervorlage(frueher, null));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"datum\":\"2020-01-31\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.datum").value("2020-01-31"))
        .andExpect(jsonPath("$.notiz").isEmpty());
  }

  @Test
  void setzen_withoutDatum_thenAnswers400WithAFieldError() throws Exception {
    // When / Then — Kriterium 2, E12
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notiz\":\"Nachfassen.\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.datum").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void setzen_withAnUnreadableDatum_thenAnswers400() throws Exception {
    // When / Then — ein Datum, das es nicht gibt, ist eine Eingabe in falscher Form.
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"datum\":\"2026-13-45\"}"))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(useCase);
  }

  @Test
  void setzen_with201Characters_thenAnswers400WithAFieldError() throws Exception {
    // When / Then — Kriterium 3, E11
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitNotiz("x".repeat(201))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.notiz").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void setzen_with200Characters_thenAnswers201() throws Exception {
    // Given — die Grenze selbst geht noch durch.
    final String gerade = "x".repeat(200);
    when(useCase.setzen(AM_ANGEBOT, DATUM, gerade, ANGEMELDET))
        .thenReturn(wiedervorlage(DATUM, gerade));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitNotiz(gerade)))
        .andExpect(status().isCreated());
  }

  @Test
  void setzen_withALineBreak_thenAnswers400WithAFieldErrorAtNotiz() throws Exception {
    // Given — Kriterium 3: die Notiz ist einzeilig; die Regel steht im Fachobjekt.
    when(useCase.setzen(AM_ANGEBOT, DATUM, "Erste\nZweite", ANGEMELDET))
        .thenThrow(new NotizMehrzeilig());

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitNotiz("Erste\\nZweite")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.notiz[0]").value(NotizMehrzeilig.MELDUNG));
  }

  @Test
  void setzen_withAnAccountInTheBody_thenTakesTheAccountFromTheSession() throws Exception {
    // Given — wer im Rumpf einen anderen nennt, speichert trotzdem unter eigenem Namen.
    when(useCase.setzen(AM_ANGEBOT, DATUM, NOTIZ, ANGEMELDET))
        .thenReturn(wiedervorlage(DATUM, NOTIZ));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"datum\":\"2026-12-15\",\"notiz\":\"Nachfassen.\",\"geaendertVon\":"
                        + BERT
                        + "}"))
        .andExpect(status().isCreated());
    verify(useCase).setzen(AM_ANGEBOT, DATUM, NOTIZ, ANGEMELDET);
  }

  @Test
  void setzen_whenTheAngebotIsUnknown_thenAnswers404() throws Exception {
    // Given
    when(useCase.setzen(AM_ANGEBOT, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new TraegerNichtGefunden());

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isNotFound());
  }

  @Test
  void setzen_whenOneIsAlreadySet_thenAnswers409AsOutdatedWithUrheberAndInstant() throws Exception {
    // Given — Kriterium 13, letzter Satz: die fremde wird nicht ersetzt.
    when(useCase.setzen(AM_ANGEBOT, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new WiedervorlageInzwischenGesetzt(BERT, ANGEMELDET, VORHIN));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Bert"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-11-30T09:12:00Z"))
        .andExpect(jsonPath("$.konflikt.eigenesFenster").value(false));
  }

  @Test
  void setzen_whenAnotherSessionSetItAtTheSameTime_thenAnswers409WithoutUrheber() throws Exception {
    // Given — E5: das Rennen um die erste Wiedervorlage.
    when(useCase.setzen(AM_ANGEBOT, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(
            new WiedervorlageInzwischenGesetzt(
                ANGEMELDET, new DataIntegrityViolationException("unique")));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(ANGEBOT))
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").doesNotExist())
        .andExpect(jsonPath("$.konflikt.geaendertAm").doesNotExist());
  }

  @Test
  void aendern_thenAnswers200WithTheChangedWiedervorlage() throws Exception {
    // Given — Kriterium 4
    when(useCase.aendern(AM_ANGEBOT, STAND, DATUM, NOTIZ, ANGEMELDET))
        .thenReturn(wiedervorlage(DATUM, NOTIZ));

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.datum").value("2026-12-15"))
        .andExpect(jsonPath("$.gespeichertVon").value(GESPEICHERT_VON))
        .andExpect(jsonPath("$.version").value(STAND + 1));
  }

  @Test
  void aendern_withoutIfMatch_thenAnswers428AndChangesNothing() throws Exception {
    // When / Then — E5
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT)).contentType(MediaType.APPLICATION_JSON).content(RUMPF))
        .andExpect(status().isPreconditionRequired())
        .andExpect(jsonPath("$.detail").value(Bedingungskopf.MELDUNG));
    verifyNoInteractions(useCase);
  }

  @Test
  void aendern_withoutDatum_thenAnswers400WithAFieldError() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"notiz\":\"Nachfassen.\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.datum").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void aendern_with201Characters_thenAnswers400WithAFieldError() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitNotiz("x".repeat(201))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.notiz").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void aendern_withALineBreak_thenAnswers400WithAFieldErrorAtNotiz() throws Exception {
    // Given
    when(useCase.aendern(AM_ANGEBOT, STAND, DATUM, "Erste\nZweite", ANGEMELDET))
        .thenThrow(new NotizMehrzeilig());

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitNotiz("Erste\\nZweite")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.notiz[0]").value(NotizMehrzeilig.MELDUNG));
  }

  @Test
  void aendern_whenThereWasNeverAWiedervorlage_thenAnswers404() throws Exception {
    // Given — E5
    when(useCase.aendern(AM_ANGEBOT, STAND, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new KeineWiedervorlage());

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value(KeineWiedervorlage.MELDUNG));
  }

  @Test
  void aendern_whenTheAngebotIsUnknown_thenAnswers404() throws Exception {
    // Given
    when(useCase.aendern(AM_ANGEBOT, STAND, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new TraegerNichtGefunden());

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isNotFound());
  }

  @Test
  void aendern_withAnOutdatedStand_thenAnswers409WithArtUrheberAndInstant() throws Exception {
    // Given — Kriterium 13: Bert hat die Wiedervorlage inzwischen geaendert.
    when(useCase.aendern(AM_ANGEBOT, STAND, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new WiedervorlageGeaendert(BERT, ANGEMELDET, VORHIN));

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Bert"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-11-30T09:12:00Z"))
        .andExpect(jsonPath("$.konflikt.eigenesFenster").value(false));
  }

  @Test
  void aendern_aDoneWiedervorlage_thenAnswers409AsDoneWithUrheberAndInstant() throws Exception {
    // Given — Kriterien 13 und 14, E6
    when(useCase.aendern(AM_ANGEBOT, STAND, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new WiedervorlageErledigt(BERT, ANGEMELDET, VORHIN));

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(ANGEBOT))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("erledigt"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Bert"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-11-30T09:12:00Z"));
  }

  @Test
  void erledigen_thenAnswers204AndPassesStandAndAccount() throws Exception {
    // When / Then — Kriterium 5
    mockMvc
        .perform(delete(PFAD, Long.valueOf(ANGEBOT)).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNoContent());
    verify(useCase).erledigen(AM_ANGEBOT, STAND, ANGEMELDET);
  }

  @Test
  void erledigen_withoutIfMatch_thenAnswers428AndChangesNothing() throws Exception {
    // When / Then — E5
    mockMvc
        .perform(delete(PFAD, Long.valueOf(ANGEBOT)))
        .andExpect(status().isPreconditionRequired());
    verifyNoInteractions(useCase);
  }

  @Test
  void erledigen_whenTheAngebotIsUnknown_thenAnswers404() throws Exception {
    // Given
    doThrow(new TraegerNichtGefunden()).when(useCase).erledigen(AM_ANGEBOT, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(delete(PFAD, Long.valueOf(ANGEBOT)).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNotFound());
  }

  @Test
  void erledigen_whenThereWasNeverAWiedervorlage_thenAnswers404() throws Exception {
    // Given
    doThrow(new KeineWiedervorlage()).when(useCase).erledigen(AM_ANGEBOT, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(delete(PFAD, Long.valueOf(ANGEBOT)).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNotFound());
  }

  @Test
  void erledigen_withAnOutdatedStand_thenAnswers409() throws Exception {
    // Given
    doThrow(new WiedervorlageGeaendert(BERT, ANGEMELDET, VORHIN))
        .when(useCase)
        .erledigen(AM_ANGEBOT, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(delete(PFAD, Long.valueOf(ANGEBOT)).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Bert"));
  }

  @Test
  void erledigen_aWiedervorlageDoneInAnotherWindow_thenAnswers409AsOwnWindow() throws Exception {
    // Given — Kriterium 13: war ich es selbst, sagt die Meldung das.
    doThrow(new WiedervorlageErledigt(ANGEMELDET, ANGEMELDET, VORHIN))
        .when(useCase)
        .erledigen(AM_ANGEBOT, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(delete(PFAD, Long.valueOf(ANGEBOT)).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("erledigt"))
        .andExpect(jsonPath("$.konflikt.eigenesFenster").value(true));
  }
}
