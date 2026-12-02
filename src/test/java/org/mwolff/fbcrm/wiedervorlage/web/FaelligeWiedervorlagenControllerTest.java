package org.mwolff.fbcrm.wiedervorlage.web;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.common.web.GlobalExceptionHandler;
import org.mwolff.fbcrm.wiedervorlage.application.FaelligeWiedervorlage;
import org.mwolff.fbcrm.wiedervorlage.application.FaelligeWiedervorlage.Benennung;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageUseCase;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Die Uebersetzung der faelligen Wiedervorlagen nach HTTP (Plan #568, E7, E8; fachliche Quelle
 * #502, Kriterien 6 bis 8).
 *
 * <p>Gegenstand: {@code bis} ist Pflicht, ein fehlendes und ein ungueltiges {@code bis} sind 400
 * ueber die vorhandene Wandlung (E8); die Form einer Zeile fuer ein Angebot, ein internes Angebot
 * und eine Firma (E7); die Reihenfolge des Anwendungsfalls bleibt stehen.
 */
@ExtendWith(MockitoExtension.class)
class FaelligeWiedervorlagenControllerTest {

  private static final String PFAD = "/api/wiedervorlagen/faellig";
  private static final LocalDate HEUTE = LocalDate.of(2026, 12, 2);
  private static final Instant ANGELEGT = Instant.parse("2026-11-30T08:00:00Z");
  private static final long KONTO = 21L;

  @Mock private WiedervorlageUseCase useCase;

  private MockMvc mockMvc;

  @BeforeEach
  void baueDenController() {
    mockMvc =
        MockMvcBuilders.standaloneSetup(new FaelligeWiedervorlagenController(useCase))
            .setControllerAdvice(new GlobalExceptionHandler(konto -> Optional.empty()))
            // Wie Spring Boot: ein Datum geht als JJJJ-MM-TT hinaus, nicht als Zahlenliste.
            .setMessageConverters(
                new MappingJackson2HttpMessageConverter(
                    Jackson2ObjectMapperBuilder.json()
                        .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                        .build()))
            .build();
  }

  private static FaelligeWiedervorlage zeile(
      final long id,
      final Traeger traeger,
      final LocalDate datum,
      final @Nullable String notiz,
      final Benennung benennung) {
    return new FaelligeWiedervorlage(
        new Wiedervorlage(id, traeger, datum, notiz, ANGELEGT, ANGELEGT, 4L, KONTO, null, null),
        "Anna Adler",
        benennung);
  }

  @Test
  void faellige_thenAnswersWithEveryRowAndItsTraeger() throws Exception {
    // Given — Kriterium 7: Angebot mit Titel und Firma, internes Projekt, Firma.
    when(useCase.faellige(HEUTE))
        .thenReturn(
            List.of(
                zeile(
                    1L,
                    new Traeger.Angebot(7L),
                    LocalDate.of(2026, 11, 20),
                    "Nachfassen.",
                    new Benennung.Angebot(
                        7L, "Relaunch", LocalDate.of(2026, 10, 1), "Adler GmbH", false)),
                zeile(
                    2L,
                    new Traeger.Angebot(8L),
                    LocalDate.of(2026, 11, 25),
                    null,
                    new Benennung.Angebot(8L, null, LocalDate.of(2026, 9, 3), null, true)),
                zeile(
                    3L,
                    new Traeger.Firma(9L),
                    HEUTE,
                    "Anrufen.",
                    new Benennung.Firma(9L, "Bauer KG"))));

    // When / Then
    mockMvc
        .perform(get(PFAD).param("bis", "2026-12-02"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.wiedervorlagen.length()").value(3))
        .andExpect(jsonPath("$.wiedervorlagen[0].datum").value("2026-11-20"))
        .andExpect(jsonPath("$.wiedervorlagen[0].notiz").value("Nachfassen."))
        .andExpect(jsonPath("$.wiedervorlagen[0].gespeichertVon").value("Anna Adler"))
        .andExpect(jsonPath("$.wiedervorlagen[0].version").value(4))
        .andExpect(jsonPath("$.wiedervorlagen[0].traeger.art").value("angebot"))
        .andExpect(jsonPath("$.wiedervorlagen[0].traeger.id").value(7))
        .andExpect(jsonPath("$.wiedervorlagen[0].traeger.titel").value("Relaunch"))
        .andExpect(jsonPath("$.wiedervorlagen[0].traeger.angebotDatum").value("2026-10-01"))
        .andExpect(jsonPath("$.wiedervorlagen[0].traeger.firmaName").value("Adler GmbH"))
        .andExpect(jsonPath("$.wiedervorlagen[0].traeger.intern").value(false))
        .andExpect(jsonPath("$.wiedervorlagen[1].notiz").isEmpty())
        .andExpect(jsonPath("$.wiedervorlagen[1].traeger.art").value("angebot"))
        .andExpect(jsonPath("$.wiedervorlagen[1].traeger.id").value(8))
        .andExpect(jsonPath("$.wiedervorlagen[1].traeger.titel").isEmpty())
        .andExpect(jsonPath("$.wiedervorlagen[1].traeger.firmaName").isEmpty())
        .andExpect(jsonPath("$.wiedervorlagen[1].traeger.intern").value(true))
        .andExpect(jsonPath("$.wiedervorlagen[2].datum").value("2026-12-02"))
        .andExpect(jsonPath("$.wiedervorlagen[2].traeger.art").value("firma"))
        .andExpect(jsonPath("$.wiedervorlagen[2].traeger.id").value(9))
        .andExpect(jsonPath("$.wiedervorlagen[2].traeger.firmaName").value("Bauer KG"))
        .andExpect(jsonPath("$.wiedervorlagen[2].traeger.titel").doesNotExist())
        .andExpect(jsonPath("$.wiedervorlagen[2].traeger.angebotDatum").doesNotExist())
        .andExpect(jsonPath("$.wiedervorlagen[2].traeger.intern").doesNotExist());
  }

  @Test
  void faellige_withNothingDue_thenAnswersWithAnEmptyList() throws Exception {
    // Given — Kriterium 8: gibt es nichts Faelliges, ist die Liste leer.
    when(useCase.faellige(HEUTE)).thenReturn(List.of());

    // When / Then
    mockMvc
        .perform(get(PFAD).param("bis", "2026-12-02"))
        .andExpect(status().isOk())
        .andExpect(content().json("{\"wiedervorlagen\":[]}", JsonCompareMode.STRICT));
  }

  @Test
  void faellige_withoutBis_thenAnswers400() throws Exception {
    // When / Then — E8: bis ist Pflicht.
    mockMvc.perform(get(PFAD)).andExpect(status().isBadRequest());
    verifyNoInteractions(useCase);
  }

  @Test
  void faellige_withAnInvalidBis_thenAnswers400() throws Exception {
    // When / Then — E8: die vorhandene Wandlung weist ab.
    mockMvc
        .perform(get(PFAD).param("bis", "2026-13-45"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value(GlobalExceptionHandler.UNGUELTIGER_PARAMETER));
    verifyNoInteractions(useCase);
  }

  @Test
  void faellige_withAGermanDate_thenAnswers400() throws Exception {
    // When / Then — E8: nur JJJJ-MM-TT, keine Schreibweise nach Gebietsschema.
    mockMvc.perform(get(PFAD).param("bis", "02.12.2026")).andExpect(status().isBadRequest());
    verifyNoInteractions(useCase);
  }
}
