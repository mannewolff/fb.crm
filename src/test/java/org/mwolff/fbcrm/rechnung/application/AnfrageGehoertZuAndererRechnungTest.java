package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Der Schluessel einer Anfrage gehoert schon zu einer anderen Rechnung: 409 (Plan #597, E2). */
class AnfrageGehoertZuAndererRechnungTest {

  @Test
  void status_thenConflictWithTheGrund() {
    // When
    final ResponseStatus status =
        AnfrageGehoertZuAndererRechnung.class.getAnnotation(ResponseStatus.class);

    // Then
    assertThat(status.code()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(status.reason()).isEqualTo("Diese Anfrage gehört zu einer anderen Rechnung.");
  }
}
