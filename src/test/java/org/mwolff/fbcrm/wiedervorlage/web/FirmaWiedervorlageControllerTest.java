package org.mwolff.fbcrm.wiedervorlage.web;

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
 * Die Uebersetzung zwischen Anwendungsfall und HTTP fuer die Wiedervorlage an der Firma (Plan #568,
 * E5, E7, E12; fachliche Quelle #502).
 *
 * <p>Dieselben Wege wie am Angebot, nur unter {@code /api/firmen/{firmaId}/wiedervorlage} und mit
 * {@link Traeger.Firma} als Traeger. Geprueft werden die Abbildung des Pfads auf den Traeger und
 * die Statuscodes jedes Wegs; die Grenzen der Eingabe stehen ausfuehrlich in {@code
 * AngebotWiedervorlageControllerTest}, hier je Regel ein Fall.
 */
@ExtendWith(MockitoExtension.class)
class FirmaWiedervorlageControllerTest {

  private static final long FIRMA = 9L;
  private static final Traeger AN_DER_FIRMA = new Traeger.Firma(FIRMA);
  private static final long ANGEMELDET = 21L;
  private static final String GESPEICHERT_VON = "Anna Adler";
  private static final String PFAD = "/api/firmen/{firmaId}/wiedervorlage";
  private static final LocalDate DATUM = LocalDate.of(2027, 1, 11);
  private static final String NOTIZ = "Wegen Folgeauftrag anrufen.";
  private static final String RUMPF =
      "{\"datum\":\"2027-01-11\",\"notiz\":\"Wegen Folgeauftrag anrufen.\"}";
  private static final Instant ANGELEGT = Instant.parse("2026-11-30T08:00:00Z");
  private static final long STAND = 2L;
  private static final String VORGELEGT = "\"" + STAND + "\"";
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
        MockMvcBuilders.standaloneSetup(new FirmaWiedervorlageController(useCase))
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

  private static WiedervorlageMitNamen wiedervorlage() {
    return new WiedervorlageMitNamen(
        new Wiedervorlage(
            6L, AN_DER_FIRMA, DATUM, NOTIZ, ANGELEGT, ANGELEGT, STAND, ANGEMELDET, null, null),
        GESPEICHERT_VON);
  }

  @Test
  void lesen_thenAnswersWithTheWiedervorlageOfTheFirma() throws Exception {
    // Given — Kriterium 1
    when(useCase.lesen(AN_DER_FIRMA)).thenReturn(Optional.of(wiedervorlage()));

    // When / Then
    mockMvc
        .perform(get(PFAD, Long.valueOf(FIRMA)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.wiedervorlage.datum").value("2027-01-11"))
        .andExpect(jsonPath("$.wiedervorlage.notiz").value(NOTIZ))
        .andExpect(jsonPath("$.wiedervorlage.gespeichertVon").value(GESPEICHERT_VON))
        .andExpect(jsonPath("$.wiedervorlage.version").value(STAND));
  }

  @Test
  void lesen_withoutWiedervorlage_thenAnswersWithNull() throws Exception {
    // Given
    when(useCase.lesen(AN_DER_FIRMA)).thenReturn(Optional.empty());

    // When / Then
    mockMvc
        .perform(get(PFAD, Long.valueOf(FIRMA)))
        .andExpect(status().isOk())
        .andExpect(content().json("{\"wiedervorlage\":null}", JsonCompareMode.STRICT));
  }

  @Test
  void lesen_whenTheFirmaIsUnknown_thenAnswers404() throws Exception {
    // Given
    when(useCase.lesen(AN_DER_FIRMA)).thenThrow(new TraegerNichtGefunden());

    // When / Then
    mockMvc.perform(get(PFAD, Long.valueOf(FIRMA))).andExpect(status().isNotFound());
  }

  @Test
  void setzen_withoutIfMatch_thenAnswers201WithTheWiedervorlage() throws Exception {
    // Given — E5
    when(useCase.setzen(AN_DER_FIRMA, DATUM, NOTIZ, ANGEMELDET)).thenReturn(wiedervorlage());

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA)).contentType(MediaType.APPLICATION_JSON).content(RUMPF))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.datum").value("2027-01-11"))
        .andExpect(jsonPath("$.gespeichertVon").value(GESPEICHERT_VON))
        .andExpect(jsonPath("$.version").value(STAND));
  }

  @Test
  void setzen_withoutDatum_thenAnswers400WithAFieldError() throws Exception {
    // When / Then — Kriterium 2
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA)).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.datum").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void setzen_with201Characters_thenAnswers400WithAFieldError() throws Exception {
    // When / Then — Kriterium 3
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"datum\":\"2027-01-11\",\"notiz\":\"" + "x".repeat(201) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.notiz").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void setzen_withALineBreak_thenAnswers400WithAFieldErrorAtNotiz() throws Exception {
    // Given — Kriterium 3
    when(useCase.setzen(AN_DER_FIRMA, DATUM, "a\nb", ANGEMELDET)).thenThrow(new NotizMehrzeilig());

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"datum\":\"2027-01-11\",\"notiz\":\"a\\nb\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.notiz[0]").value(NotizMehrzeilig.MELDUNG));
  }

  @Test
  void setzen_whenOneIsAlreadySet_thenAnswers409() throws Exception {
    // Given — Kriterium 13, letzter Satz
    when(useCase.setzen(AN_DER_FIRMA, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new WiedervorlageInzwischenGesetzt(BERT, ANGEMELDET, VORHIN));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA)).contentType(MediaType.APPLICATION_JSON).content(RUMPF))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Bert"));
  }

  @Test
  void setzen_whenTheFirmaIsUnknown_thenAnswers404() throws Exception {
    // Given
    when(useCase.setzen(AN_DER_FIRMA, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new TraegerNichtGefunden());

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA)).contentType(MediaType.APPLICATION_JSON).content(RUMPF))
        .andExpect(status().isNotFound());
  }

  @Test
  void aendern_thenAnswers200WithTheChangedWiedervorlage() throws Exception {
    // Given — Kriterium 4
    when(useCase.aendern(AN_DER_FIRMA, STAND, DATUM, NOTIZ, ANGEMELDET))
        .thenReturn(wiedervorlage());

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(FIRMA))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.notiz").value(NOTIZ))
        .andExpect(jsonPath("$.version").value(STAND));
  }

  @Test
  void aendern_withoutIfMatch_thenAnswers428AndChangesNothing() throws Exception {
    // When / Then — E5
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(FIRMA)).contentType(MediaType.APPLICATION_JSON).content(RUMPF))
        .andExpect(status().isPreconditionRequired());
    verifyNoInteractions(useCase);
  }

  @Test
  void aendern_whenThereWasNeverAWiedervorlage_thenAnswers404() throws Exception {
    // Given — E5
    when(useCase.aendern(AN_DER_FIRMA, STAND, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new KeineWiedervorlage());

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(FIRMA))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isNotFound());
  }

  @Test
  void aendern_withAnOutdatedStand_thenAnswers409() throws Exception {
    // Given — Kriterium 13
    when(useCase.aendern(AN_DER_FIRMA, STAND, DATUM, NOTIZ, ANGEMELDET))
        .thenThrow(new WiedervorlageGeaendert(BERT, ANGEMELDET, VORHIN));

    // When / Then
    mockMvc
        .perform(
            put(PFAD, Long.valueOf(FIRMA))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"));
  }

  @Test
  void erledigen_thenAnswers204AndPassesStandAndAccount() throws Exception {
    // When / Then — Kriterium 5
    mockMvc
        .perform(delete(PFAD, Long.valueOf(FIRMA)).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNoContent());
    verify(useCase).erledigen(AN_DER_FIRMA, STAND, ANGEMELDET);
  }

  @Test
  void erledigen_withoutIfMatch_thenAnswers428AndChangesNothing() throws Exception {
    // When / Then — E5
    mockMvc.perform(delete(PFAD, Long.valueOf(FIRMA))).andExpect(status().isPreconditionRequired());
    verifyNoInteractions(useCase);
  }

  @Test
  void erledigen_whenTheFirmaIsUnknown_thenAnswers404() throws Exception {
    // Given
    doThrow(new TraegerNichtGefunden()).when(useCase).erledigen(AN_DER_FIRMA, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(delete(PFAD, Long.valueOf(FIRMA)).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNotFound());
  }

  @Test
  void erledigen_aDoneWiedervorlage_thenAnswers409AsDone() throws Exception {
    // Given — Kriterien 13 und 14
    doThrow(new WiedervorlageErledigt(BERT, ANGEMELDET, VORHIN))
        .when(useCase)
        .erledigen(AN_DER_FIRMA, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(delete(PFAD, Long.valueOf(FIRMA)).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("erledigt"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Bert"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-11-30T09:12:00Z"));
  }
}
