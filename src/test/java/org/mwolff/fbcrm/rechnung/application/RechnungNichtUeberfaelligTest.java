package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Zu einer Rechnung, die nicht ueberfaellig ist, entsteht keine Erinnerung: 409 (Plan #597, E3).
 */
class RechnungNichtUeberfaelligTest {

  @Test
  void status_thenConflictWithTheGrund() {
    // When
    final ResponseStatus status =
        RechnungNichtUeberfaellig.class.getAnnotation(ResponseStatus.class);

    // Then
    assertThat(status.code()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(status.reason())
        .isEqualTo(
            "Für diese Rechnung entsteht keine Zahlungserinnerung, sie ist nicht überfällig.");
  }
}
