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

/** Fuer die Zahlungserinnerung fehlen Pflichtangaben: 422 mit Feldliste (Plan #597, E8). */
class ErinnerungsangabenFehlenTest {

  @Test
  void status_thenUnprocessableEntityWithTheGrund() {
    // When
    final ResponseStatus status =
        ErinnerungsangabenFehlen.class.getAnnotation(ResponseStatus.class);

    // Then
    assertThat(status.code()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(status.reason())
        .isEqualTo(ErinnerungsangabenFehlen.MELDUNG)
        .isEqualTo("Fuer die Zahlungserinnerung fehlen Pflichtangaben.");
  }

  @Test
  void new_thenItIsAFeldfehler() {
    assertThat(new ErinnerungsangabenFehlen(Map.of())).isInstanceOf(Feldfehler.class);
  }

  @Test
  void felder_thenACopyInTheGivenOrder() {
    // Given
    final Map<String, List<String>> felder = new LinkedHashMap<>();
    felder.put("strasse", List.of(Belegpflichtangaben.ERINNERUNGSANGABE_FEHLT));
    felder.put("iban", List.of(Belegpflichtangaben.ERINNERUNGSANGABE_FEHLT));

    // When
    final ErinnerungsangabenFehlen fehler = new ErinnerungsangabenFehlen(felder);
    felder.put("name", List.of(Belegpflichtangaben.ERINNERUNGSANGABE_FEHLT));

    // Then
    assertThat(fehler.felder().keySet()).containsExactly("strasse", "iban");
    assertThatThrownBy(() -> fehler.felder().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }
}
