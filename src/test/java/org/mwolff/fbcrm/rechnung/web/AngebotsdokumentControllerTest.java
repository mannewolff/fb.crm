package org.mwolff.fbcrm.rechnung.web;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.application.AngebotGeaendert;
import org.mwolff.fbcrm.angebot.domain.Angebotsanlage;
import org.mwolff.fbcrm.angebot.domain.Vorschauart;
import org.mwolff.fbcrm.common.Urheber;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.common.web.GlobalExceptionHandler;
import org.mwolff.fbcrm.rechnung.application.Angebotsdokument;
import org.mwolff.fbcrm.rechnung.application.AngebotsdokumentUseCase;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Uebersetzung zwischen dem Erzeugen eines Angebotsdokuments und HTTP (fachliche Quelle #504,
 * Kriterien 1, 5 und 19; Plan #578, E14).
 *
 * <p>Ueber MockMvc mit dem echten {@link GlobalExceptionHandler}: Statuscode, Rumpf und der
 * fehlende Kopf {@code If-Match} sind hier die Aussage. Die Faelle des Anwendungsfalls stehen in
 * {@code AngebotsdokumentUseCaseTest}, das Zusammenspiel mit Zugangsregel und Datenbank in {@code
 * AngebotsdokumentIT}.
 */
@ExtendWith(MockitoExtension.class)
class AngebotsdokumentControllerTest {

  private static final String PFAD = "/api/angebote/7/dokument";
  private static final long STAND = 3L;
  private static final long ANGEMELDET = 31L;
  private static final long ANNA = 30L;
  private static final Instant ABGELEGT = Instant.parse("2026-11-02T09:15:00Z");

  @Mock private AngebotsdokumentUseCase useCase;

  private MockMvc mockMvc;

  @BeforeEach
  void baueDenController() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                Long.valueOf(ANGEMELDET), null, List.of()));
    mockMvc =
        MockMvcBuilders.standaloneSetup(new AngebotsdokumentController(useCase))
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

  @Test
  void erzeugen_thenCreatedWithTheAnlageAndTheNummer() throws Exception {
    // Given
    when(useCase.erzeuge(7L, STAND, ANGEMELDET))
        .thenReturn(
            new Angebotsdokument(
                new Angebotsanlage(
                    41L,
                    7L,
                    "Angebot-AN-2026-0007.pdf",
                    2_048L,
                    Vorschauart.PDF,
                    "angebot/7/x",
                    ABGELEGT),
                "AN-2026-0007"));

    // When / Then — keine Version und kein ETag: Der Stand des Angebots bleibt (E14).
    mockMvc
        .perform(post(PFAD).header(HttpHeaders.IF_MATCH, "\"" + STAND + "\""))
        .andExpect(status().isCreated())
        .andExpect(header().doesNotExist(HttpHeaders.ETAG))
        .andExpect(jsonPath("$.angebotsnummer").value("AN-2026-0007"))
        .andExpect(jsonPath("$.anlage.id").value(41))
        .andExpect(jsonPath("$.anlage.dateiName").value("Angebot-AN-2026-0007.pdf"))
        .andExpect(jsonPath("$.anlage.groesse").value(2_048))
        .andExpect(jsonPath("$.anlage.vorschauArt").value("PDF"))
        .andExpect(jsonPath("$.anlage.createdAt").exists())
        .andExpect(jsonPath("$.version").doesNotExist());
  }

  @Test
  void erzeugen_withoutIfMatch_thenPreconditionRequiredWithoutAskingTheUseCase() throws Exception {
    // When / Then
    mockMvc.perform(post(PFAD)).andExpect(status().isPreconditionRequired());
    verifyNoInteractions(useCase);
  }

  @Test
  void erzeugen_onAnOldStand_thenConflictNamingTheKollegin() throws Exception {
    // Given — Kriterium 19: wer wann geaendert hat.
    when(useCase.erzeuge(7L, STAND, ANGEMELDET))
        .thenThrow(new AngebotGeaendert(ANNA, ANGEMELDET, ABGELEGT));

    // When / Then
    mockMvc
        .perform(post(PFAD).header(HttpHeaders.IF_MATCH, "\"" + STAND + "\""))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Anna"));
  }
}
