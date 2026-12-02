package org.mwolff.fbcrm.firma.web;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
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
import org.mwolff.fbcrm.firma.application.FirmaNichtGefunden;
import org.mwolff.fbcrm.firma.application.VerlaufAnsprechpartnerNichtWaehlbar;
import org.mwolff.fbcrm.firma.application.VerlaufUseCase;
import org.mwolff.fbcrm.firma.application.VerlaufseintragGeaendert;
import org.mwolff.fbcrm.firma.application.VerlaufseintragGeloescht;
import org.mwolff.fbcrm.firma.application.VerlaufseintragMitNamen;
import org.mwolff.fbcrm.firma.application.VerlaufseintragMitNamen.GenannterAnsprechpartner;
import org.mwolff.fbcrm.firma.application.VerlaufseintragNichtGefunden;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Uebersetzung zwischen Anwendungsfall und HTTP fuer den Verlauf an der Firma (Plan #527, E10;
 * fachliche Quelle #500).
 *
 * <p>Dieselbe Strecke wie {@code AngebotKommentareControllerTest}: {@code standaloneSetup} mit dem
 * echten {@link GlobalExceptionHandler}, damit die Statuscodes der Ausnahmen, der Konflikt mit Art,
 * Urheber und Zeitpunkt und die Feldfehler mitgeprueft werden. Die Sitzung steht als {@link
 * SecurityContextHolder} mit der Kennung des Kontos als Principal.
 *
 * <p>Gegenstand: 201 beim Schreiben ohne Kopf, 204 beim Loeschen, 428 ohne {@code If-Match} bei
 * {@code PUT} und {@code DELETE}, 400 an der Grenze von 2.000 Zeichen und bei leerem Text (E14),
 * 409 fuer geaendert und geloescht, 422 mit {@code fieldErrors.ansprechpartnerId} fuer einen nicht
 * waehlbaren Ansprechpartner, 404 fuer eine unbekannte Firma und einen fremden Eintrag — und dass
 * der Verfasser aus der Sitzung kommt und nicht aus dem Rumpf.
 */
@ExtendWith(MockitoExtension.class)
class FirmaVerlaufControllerTest {

  private static final long FIRMA = 7L;
  private static final long EINTRAG = 4L;
  private static final long ANGEMELDET = 21L;
  private static final long PERSON = 12L;
  private static final String VERFASSER = "Anna Adler";
  private static final String PFAD = "/api/firmen/{firmaId}/verlauf";
  private static final String PFAD_EINZELN = PFAD + "/{eintragId}";
  private static final Instant ANGELEGT = Instant.parse("2026-11-30T08:00:00Z");
  private static final String RUMPF = "{\"text\":\"Angerufen.\",\"ansprechpartnerId\":12}";
  private static final String RUMPF_OHNE_PERSON = "{\"text\":\"Angerufen.\"}";

  /** Der Stand, den die Ansicht vorlegt. */
  private static final long STAND = 3L;

  private static final String VORGELEGT = "\"" + STAND + "\"";

  /** Das Konto, das vorher geaendert oder geloescht hat. */
  private static final long BERT = 30L;

  private static final Instant VORHIN = Instant.parse("2026-11-30T09:12:00Z");

  @Mock private VerlaufUseCase useCase;

  private MockMvc mockMvc;

  @BeforeEach
  void baueDenController() {
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                Long.valueOf(ANGEMELDET), null, List.of()));
    mockMvc =
        MockMvcBuilders.standaloneSetup(new FirmaVerlaufController(useCase))
            .setControllerAdvice(
                new GlobalExceptionHandler(
                    konto ->
                        konto == BERT ? Optional.of(new Urheber(BERT, "Bert")) : Optional.empty()))
            .setCustomArgumentResolvers(
                new Bedingungskopf.Leser(), new AuthenticationPrincipalArgumentResolver())
            .build();
  }

  @AfterEach
  void raeumeDieSitzungAb() {
    SecurityContextHolder.clearContext();
  }

  private static VerlaufseintragMitNamen eintrag(
      final String inhalt, final @Nullable GenannterAnsprechpartner person) {
    return new VerlaufseintragMitNamen(
        new Verlaufseintrag(
            Long.valueOf(EINTRAG),
            FIRMA,
            ANGEMELDET,
            person == null ? null : Long.valueOf(person.id()),
            inhalt,
            ANGELEGT,
            ANGELEGT,
            STAND + 1,
            null,
            null,
            null),
        VERFASSER,
        person);
  }

  private static String rumpfMit(final String inhalt) {
    return "{\"text\":\"" + inhalt + "\"}";
  }

  @Test
  void liste_thenAnswersWithTheEintraegeTheirNamesAndTheirVersion() throws Exception {
    // Given — Kriterien 4, 5 und 13: Verfasser, Zeitpunkt und der genannte Ansprechpartner.
    when(useCase.liste(FIRMA))
        .thenReturn(
            List.of(
                eintrag("Angerufen.", new GenannterAnsprechpartner(PERSON, "Carla Cramer", false)),
                eintrag("Notiz.", null)));

    // When / Then
    mockMvc
        .perform(get(PFAD, Long.valueOf(FIRMA)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.eintraege[0].id").value(Long.valueOf(EINTRAG)))
        .andExpect(jsonPath("$.eintraege[0].text").value("Angerufen."))
        .andExpect(jsonPath("$.eintraege[0].createdAt").exists())
        .andExpect(jsonPath("$.eintraege[0].updatedAt").doesNotExist())
        .andExpect(jsonPath("$.eintraege[0].verfasser").value(VERFASSER))
        .andExpect(jsonPath("$.eintraege[0].verfasserId").doesNotExist())
        .andExpect(jsonPath("$.eintraege[0].ansprechpartner.id").value(Long.valueOf(PERSON)))
        .andExpect(jsonPath("$.eintraege[0].ansprechpartner.name").value("Carla Cramer"))
        .andExpect(jsonPath("$.eintraege[0].ansprechpartner.aktiv").value(false))
        .andExpect(jsonPath("$.eintraege[0].version").value(STAND + 1))
        .andExpect(jsonPath("$.eintraege[1].ansprechpartner").isEmpty());
  }

  @Test
  void liste_whenTheFirmaIsUnknown_thenAnswers404() throws Exception {
    // Given
    when(useCase.liste(FIRMA)).thenThrow(new FirmaNichtGefunden());

    // When / Then
    mockMvc.perform(get(PFAD, Long.valueOf(FIRMA))).andExpect(status().isNotFound());
  }

  @Test
  void schreiben_withoutIfMatch_thenAnswers201WithTheEintrag() throws Exception {
    // Given — Kriterium 10, letzter Satz: ein neuer Eintrag braucht keinen Kopf.
    when(useCase.schreibe(FIRMA, "Angerufen.", Long.valueOf(PERSON), ANGEMELDET))
        .thenReturn(
            eintrag("Angerufen.", new GenannterAnsprechpartner(PERSON, "Carla Cramer", true)));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA)).contentType(MediaType.APPLICATION_JSON).content(RUMPF))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(Long.valueOf(EINTRAG)))
        .andExpect(jsonPath("$.text").value("Angerufen."))
        .andExpect(jsonPath("$.verfasser").value(VERFASSER))
        .andExpect(jsonPath("$.ansprechpartner.name").value("Carla Cramer"))
        .andExpect(jsonPath("$.ansprechpartner.aktiv").value(true))
        .andExpect(jsonPath("$.version").value(STAND + 1));
  }

  @Test
  void schreiben_withoutAnsprechpartner_thenPassesNull() throws Exception {
    // Given — Kriterium 4: ohne Angabe nennt der Eintrag keinen Ansprechpartner.
    when(useCase.schreibe(eq(FIRMA), eq("Angerufen."), isNull(), eq(ANGEMELDET)))
        .thenReturn(eintrag("Angerufen.", null));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF_OHNE_PERSON))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.ansprechpartner").isEmpty());
  }

  @Test
  void schreiben_withAVerfasserInTheBody_thenTakesTheVerfasserFromTheSession() throws Exception {
    // Given — wer im Rumpf einen anderen nennt, schreibt trotzdem unter eigenem Namen.
    when(useCase.schreibe(eq(FIRMA), eq("Angerufen."), isNull(), eq(ANGEMELDET)))
        .thenReturn(eintrag("Angerufen.", null));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"Angerufen.\",\"verfasserId\":" + BERT + "}"))
        .andExpect(status().isCreated());
    verify(useCase).schreibe(FIRMA, "Angerufen.", null, ANGEMELDET);
  }

  @Test
  void schreiben_whenTheFirmaIsUnknown_thenAnswers404() throws Exception {
    // Given
    when(useCase.schreibe(FIRMA, "Angerufen.", Long.valueOf(PERSON), ANGEMELDET))
        .thenThrow(new FirmaNichtGefunden());

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA)).contentType(MediaType.APPLICATION_JSON).content(RUMPF))
        .andExpect(status().isNotFound());
  }

  @Test
  void schreiben_withAnEmptyText_thenAnswers400WithAFieldError() throws Exception {
    // When / Then — Kriterium 3
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.text").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void schreiben_withATextOfOnlyWhitespace_thenAnswers400WithAFieldError() throws Exception {
    // When / Then — Kriterium 3: nur Leerzeichen und Zeilenumbrueche gelten als leer.
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("  \\n \\t ")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.text").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void schreiben_with2001Characters_thenAnswers400WithAFieldError() throws Exception {
    // When / Then — E14: die Grenze gilt am eingereichten Text.
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("x".repeat(2001))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.text").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void schreiben_with2000Characters_thenAnswers201() throws Exception {
    // Given — die Grenze selbst geht noch durch.
    final String gerade = "x".repeat(2000);
    when(useCase.schreibe(eq(FIRMA), eq(gerade), isNull(), eq(ANGEMELDET)))
        .thenReturn(eintrag(gerade, null));

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit(gerade)))
        .andExpect(status().isCreated());
  }

  @Test
  void schreiben_withAnAnsprechpartnerNotToChoose_thenAnswers422WithAFieldError() throws Exception {
    // Given — Kriterien 4 und 13: unbekannt, fremd oder stillgelegt.
    when(useCase.schreibe(FIRMA, "Angerufen.", Long.valueOf(PERSON), ANGEMELDET))
        .thenThrow(new VerlaufAnsprechpartnerNichtWaehlbar());

    // When / Then
    mockMvc
        .perform(
            post(PFAD, Long.valueOf(FIRMA)).contentType(MediaType.APPLICATION_JSON).content(RUMPF))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(
            jsonPath("$.fieldErrors.ansprechpartnerId[0]")
                .value(VerlaufAnsprechpartnerNichtWaehlbar.MELDUNG));
  }

  @Test
  void aendern_thenAnswers200WithTheChangedEintrag() throws Exception {
    // Given — Kriterium 7
    when(useCase.aendere(FIRMA, EINTRAG, STAND, "Angerufen.", Long.valueOf(PERSON), ANGEMELDET))
        .thenReturn(
            eintrag("Angerufen.", new GenannterAnsprechpartner(PERSON, "Carla Cramer", true)));

    // When / Then
    mockMvc
        .perform(
            put(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.text").value("Angerufen."))
        .andExpect(jsonPath("$.createdAt").exists())
        .andExpect(jsonPath("$.verfasser").value(VERFASSER))
        .andExpect(jsonPath("$.ansprechpartner.id").value(Long.valueOf(PERSON)))
        .andExpect(jsonPath("$.version").value(STAND + 1));
  }

  @Test
  void aendern_withAnEmptyText_thenAnswers400WithAFieldError() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.text").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void aendern_with2001Characters_thenAnswers400WithAFieldError() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("x".repeat(2001))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.text").isNotEmpty());
    verifyNoInteractions(useCase);
  }

  @Test
  void aendern_withoutIfMatch_thenAnswers428AndChangesNothing() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isPreconditionRequired())
        .andExpect(jsonPath("$.detail").value(Bedingungskopf.MELDUNG));
    verifyNoInteractions(useCase);
  }

  @Test
  void aendern_whenTheEintragBelongsToAnotherFirma_thenAnswers404() throws Exception {
    // Given — E10: ein Eintrag einer anderen Firma ist hier unbekannt.
    when(useCase.aendere(FIRMA, EINTRAG, STAND, "Angerufen.", Long.valueOf(PERSON), ANGEMELDET))
        .thenThrow(new VerlaufseintragNichtGefunden());

    // When / Then
    mockMvc
        .perform(
            put(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isNotFound());
  }

  @Test
  void aendern_withAnAnsprechpartnerNotToChoose_thenAnswers422WithAFieldError() throws Exception {
    // Given
    when(useCase.aendere(FIRMA, EINTRAG, STAND, "Angerufen.", Long.valueOf(PERSON), ANGEMELDET))
        .thenThrow(new VerlaufAnsprechpartnerNichtWaehlbar());

    // When / Then
    mockMvc
        .perform(
            put(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.fieldErrors.ansprechpartnerId").isNotEmpty());
  }

  @Test
  void aendern_withAnOutdatedStand_thenAnswers409WithArtUrheberAndInstant() throws Exception {
    // Given — Kriterium 10: Bert hat den Eintrag inzwischen geaendert.
    when(useCase.aendere(FIRMA, EINTRAG, STAND, "Angerufen.", Long.valueOf(PERSON), ANGEMELDET))
        .thenThrow(new VerlaufseintragGeaendert(BERT, ANGEMELDET, VORHIN));

    // When / Then
    mockMvc
        .perform(
            put(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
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
  void aendern_aDeletedEintrag_thenAnswers409AsDeletedWithUrheberAndInstant() throws Exception {
    // Given — Kriterium 10, E4: 409 statt 404, damit die Meldung Urheber und Zeitpunkt nennt.
    when(useCase.aendere(FIRMA, EINTRAG, STAND, "Angerufen.", Long.valueOf(PERSON), ANGEMELDET))
        .thenThrow(new VerlaufseintragGeloescht(BERT, ANGEMELDET, VORHIN));

    // When / Then
    mockMvc
        .perform(
            put(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("gelöscht"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Bert"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-11-30T09:12:00Z"));
  }

  @Test
  void loeschen_thenAnswers204AndPassesStandAndAccount() throws Exception {
    // When / Then — Kriterium 8
    mockMvc
        .perform(
            delete(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNoContent());
    verify(useCase).loesche(FIRMA, EINTRAG, STAND, ANGEMELDET);
  }

  @Test
  void loeschen_withoutIfMatch_thenAnswers428AndDeletesNothing() throws Exception {
    // When / Then
    mockMvc
        .perform(delete(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG)))
        .andExpect(status().isPreconditionRequired());
    verifyNoInteractions(useCase);
  }

  @Test
  void loeschen_whenTheFirmaIsUnknown_thenAnswers404() throws Exception {
    // Given
    doThrow(new FirmaNichtGefunden()).when(useCase).loesche(FIRMA, EINTRAG, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(
            delete(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNotFound());
  }

  @Test
  void loeschen_withAnOutdatedStand_thenAnswers409() throws Exception {
    // Given
    doThrow(new VerlaufseintragGeaendert(BERT, ANGEMELDET, VORHIN))
        .when(useCase)
        .loesche(FIRMA, EINTRAG, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(
            delete(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Bert"));
  }

  @Test
  void loeschen_anEintragDeletedInAnotherWindow_thenAnswers409AsOwnWindow() throws Exception {
    // Given — Kriterium 10: war ich es selbst, sagt die Meldung das.
    doThrow(new VerlaufseintragGeloescht(ANGEMELDET, ANGEMELDET, VORHIN))
        .when(useCase)
        .loesche(FIRMA, EINTRAG, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(
            delete(PFAD_EINZELN, Long.valueOf(FIRMA), Long.valueOf(EINTRAG))
                .header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("gelöscht"))
        .andExpect(jsonPath("$.konflikt.eigenesFenster").value(true));
  }
}
