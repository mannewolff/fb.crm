package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Eine Erinnerung, die es an dieser Rechnung nicht gibt: 404 (Plan #597, E13). */
class ZahlungserinnerungNichtGefundenTest {

  @Test
  void status_thenNotFoundWithTheGrund() {
    // When
    final ResponseStatus status =
        ZahlungserinnerungNichtGefunden.class.getAnnotation(ResponseStatus.class);

    // Then
    assertThat(status.code()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(status.reason()).isEqualTo("Diese Zahlungserinnerung gibt es nicht.");
  }
}
