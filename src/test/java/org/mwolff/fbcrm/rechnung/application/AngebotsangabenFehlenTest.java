package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.common.Feldfehler;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Fuer das Angebotsdokument fehlen Pflichtangaben: 422 mit Feldliste (Plan #578, E12). */
class AngebotsangabenFehlenTest {

  @Test
  void status_thenUnprocessableEntityWithTheGrund() {
    // When
    final ResponseStatus status = AngebotsangabenFehlen.class.getAnnotation(ResponseStatus.class);

    // Then
    assertThat(status.code()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(status.reason())
        .isEqualTo(AngebotsangabenFehlen.MELDUNG)
        .isEqualTo("Fuer das Angebotsdokument fehlen Pflichtangaben.");
  }

  @Test
  void new_thenItIsAFeldfehler() {
    assertThat(new AngebotsangabenFehlen(Map.of())).isInstanceOf(Feldfehler.class);
  }

  @Test
  void felder_thenACopyInTheGivenOrder() {
    // Given
    final Map<String, List<String>> felder = new LinkedHashMap<>();
    felder.put("ort", List.of(Angebotspflichtangaben.ANGABE_FEHLT));
    felder.put("firma.name", List.of(Angebotspflichtangaben.ANGABE_FEHLT));

    // When
    final AngebotsangabenFehlen fehler = new AngebotsangabenFehlen(felder);
    felder.put("firma.ort", List.of(Angebotspflichtangaben.ANGABE_FEHLT));

    // Then
    assertThat(fehler.felder().keySet()).containsExactly("ort", "firma.name");
    assertThatThrownBy(() -> fehler.felder().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }
}
