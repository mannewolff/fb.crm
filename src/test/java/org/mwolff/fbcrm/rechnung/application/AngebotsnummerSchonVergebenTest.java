package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die gezogene Angebotsnummer traegt schon ein anderes Angebot: 409 wie bei der Rechnung (Plan
 * #578, E14).
 */
class AngebotsnummerSchonVergebenTest {

  @Test
  void new_givenNummer_thenTheMessageNamesIt() {
    assertThat(new AngebotsnummerSchonVergeben("AN-2026-0007"))
        .hasMessage("Diese Angebotsnummer ist schon vergeben: AN-2026-0007")
        .hasNoCause();
  }

  @Test
  void new_givenUrsache_thenItIsKept() {
    // Given
    final IllegalStateException ursache = new IllegalStateException("unique");

    // When / Then
    assertThat(new AngebotsnummerSchonVergeben("AN-2026-0007", ursache))
        .hasMessage(AngebotsnummerSchonVergeben.MELDUNG + "AN-2026-0007")
        .hasCause(ursache);
  }

  @Test
  void status_thenConflict() {
    assertThat(AngebotsnummerSchonVergeben.class.getAnnotation(ResponseStatus.class).code())
        .isEqualTo(HttpStatus.CONFLICT);
  }
}
