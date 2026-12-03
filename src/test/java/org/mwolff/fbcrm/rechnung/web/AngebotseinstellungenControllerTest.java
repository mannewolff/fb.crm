package org.mwolff.fbcrm.rechnung.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.common.Urheber;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.common.web.GlobalExceptionHandler;
import org.mwolff.fbcrm.rechnung.application.AngebotseinstellungenGeaendert;
import org.mwolff.fbcrm.rechnung.application.AngebotseinstellungenLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.AngebotseinstellungenMitNummer;
import org.mwolff.fbcrm.rechnung.application.AngebotseinstellungenPflegenUseCase;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Uebersetzung zwischen Anwendungsfall und HTTP fuer die Einstellungen zur Angebotsnummer
 * (fachliche Quelle #504, Kriterien 16 und 17; Plan #578, E14).
 *
 * <p>Wie {@code RechnungseinstellungenControllerTest}: die Abbildung direkt an den Methoden und die
 * Faelle, in denen Statuscode und Feldfehler die Aussage sind, ueber MockMvc mit dem echten {@link
 * GlobalExceptionHandler}.
 */
@ExtendWith(MockitoExtension.class)
class AngebotseinstellungenControllerTest {

  private static final String PFAD = "/api/angebot/einstellungen";
  private static final long STAND = 3L;
  private static final String VORGELEGT = "\"" + STAND + "\"";
  private static final long ANGEMELDET = 31L;
  private static final long ANNA = 30L;
  private static final Instant ANNAS_AENDERUNG = Instant.parse("2026-10-06T08:42:00Z");

  private static final Angebotseinstellungen EINGEREICHT =
      new Angebotseinstellungen(new Nummernmuster("A{JJ}-{NNN}"));

  @Mock private AngebotseinstellungenLesenUseCase lesen;
  @Mock private AngebotseinstellungenPflegenUseCase pflegen;

  private AngebotseinstellungenController controller;
  private MockMvc mockMvc;

  @BeforeEach
  void baueDenController() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                Long.valueOf(ANGEMELDET), null, List.of()));
    controller = new AngebotseinstellungenController(lesen, pflegen);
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

  private static String rumpf(final String muster, final String nummer) {
    return "{\"nummerMuster\":" + muster + ",\"naechsteNummer\":" + nummer + "}";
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
    verifyNoInteractions(pflegen);
  }

  @Test
  void lesen_thenAnswersWithEveryValue() throws Exception {
    // Given — Kriterium 16: die Vorgabe auf einer frischen Instanz.
    when(lesen.lese())
        .thenReturn(
            new AngebotseinstellungenMitNummer(
                new Angebotseinstellungen(new Nummernmuster("AN-{JJJJ}-{NNNN}")), 1, STAND));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nummerMuster").value("AN-{JJJJ}-{NNNN}"))
        .andExpect(jsonPath("$.naechsteNummer").value(1))
        .andExpect(jsonPath("$.version").value(STAND));
  }

  @Test
  void pflegen_thenPassesTheValuesStandAndKontoOn() {
    // Given
    when(pflegen.pflege(EINGEREICHT, 4, STAND, ANGEMELDET))
        .thenReturn(new AngebotseinstellungenMitNummer(EINGEREICHT, 4, STAND + 1));

    // When
    final AngebotseinstellungenResponse antwort =
        controller.pflegen(
            new Bedingungskopf(STAND),
            ANGEMELDET,
            new AngebotseinstellungenRequest("A{JJ}-{NNN}", 4));

    // Then
    assertThat(antwort).isEqualTo(new AngebotseinstellungenResponse("A{JJ}-{NNN}", 4, STAND + 1));
  }

  @Test
  void pflegen_withTheCurrentStand_thenAnswers200WithTheRaisedVersion() throws Exception {
    // Given
    when(pflegen.pflege(any(), anyInt(), anyLong(), anyLong()))
        .thenReturn(new AngebotseinstellungenMitNummer(EINGEREICHT, 4, STAND + 1));

    // When
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf("\"A{JJ}-{NNN}\"", "4")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nummerMuster").value("A{JJ}-{NNN}"))
        .andExpect(jsonPath("$.naechsteNummer").value(4))
        .andExpect(jsonPath("$.version").value(STAND + 1));

    // Then
    verify(pflegen).pflege(EINGEREICHT, 4, STAND, ANGEMELDET);
  }

  @Test
  void pflegen_withoutIfMatch_thenAnswers428AndChangesNothing() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf("\"A{JJ}-{NNN}\"", "4")))
        .andExpect(status().isPreconditionRequired());
    verifyNoInteractions(pflegen, lesen);
  }

  @Test
  void pflegen_withAnOutdatedStand_thenAnswers409WithTheConflict() throws Exception {
    // Given
    when(pflegen.pflege(EINGEREICHT, 4, STAND, ANGEMELDET))
        .thenThrow(new AngebotseinstellungenGeaendert(ANNA, ANGEMELDET, ANNAS_AENDERUNG));

    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpf("\"A{JJ}-{NNN}\"", "4")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Anna"));
  }

  @Test
  void pflegen_givenNextNumberZero_thenAnswersWithTheFieldErrorOnThatField() throws Exception {
    // When / Then — die naechste Nummer beginnt bei 1, wie bei der Rechnung.
    weiseAb(rumpf("\"AN-{JJJJ}-{NNNN}\"", "0"), "naechsteNummer");
  }

  @Test
  void pflegen_givenNoNextNumber_thenAnswersWithTheFieldErrorOnThatField() throws Exception {
    // When / Then
    weiseAb(rumpf("\"AN-{JJJJ}-{NNNN}\"", "null"), "naechsteNummer");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "AN-{JJJJ}", "{NNNN}-{NNNN}", "AN {NNNN}"})
  void pflegen_givenARefusedPattern_thenAnswersWithTheFieldErrorOnThePattern(final String muster)
      throws Exception {
    // When / Then — Kriterium 16: dieselben Regeln wie fuer das Muster der Rechnungsnummer.
    weiseAb(rumpf("\"" + muster + "\"", "1"), "nummerMuster");
  }
}
