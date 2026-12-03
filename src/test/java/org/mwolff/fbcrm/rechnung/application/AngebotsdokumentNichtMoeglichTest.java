package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Fuer ein storniertes Angebot und fuer ein internes Projekt entsteht kein Angebotsdokument (#504,
 * Kriterium 13; Plan #578, E14).
 */
class AngebotsdokumentNichtMoeglichTest {

  @Test
  void saetze_thenOneSentencePerCase() {
    assertThat(AngebotsdokumentNichtMoeglich.STORNIERT)
        .isEqualTo("Für ein storniertes Angebot entsteht kein Angebotsdokument.");
    assertThat(AngebotsdokumentNichtMoeglich.INTERN)
        .isEqualTo("Für ein internes Projekt entsteht kein Angebotsdokument.");
  }

  @Test
  void new_givenStorniert_thenTheMessageIsItsSentence() {
    assertThat(new AngebotsdokumentNichtMoeglich(AngebotsdokumentNichtMoeglich.STORNIERT))
        .hasMessage("Für ein storniertes Angebot entsteht kein Angebotsdokument.");
  }

  @Test
  void new_givenIntern_thenTheMessageIsItsSentence() {
    assertThat(new AngebotsdokumentNichtMoeglich(AngebotsdokumentNichtMoeglich.INTERN))
        .hasMessage("Für ein internes Projekt entsteht kein Angebotsdokument.");
  }

  @Test
  void status_thenConflict() {
    // When
    final ResponseStatus status =
        AngebotsdokumentNichtMoeglich.class.getAnnotation(ResponseStatus.class);

    // Then
    assertThat(status.code()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(status.reason()).isEmpty();
  }
}
