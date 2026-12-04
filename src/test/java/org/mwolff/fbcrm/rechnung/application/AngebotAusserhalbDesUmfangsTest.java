package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Ein Angebotsdokument entsteht nur fuer Kunden in Deutschland und mit einem Steuersatz ueber 0 %
 * (#504, Kriterium 21; Plan #578, E11).
 */
class AngebotAusserhalbDesUmfangsTest {

  @Test
  void gruende_thenTheSentencesOfTheCriterion() {
    assertThat(AngebotAusserhalbDesUmfangs.AUSLAND)
        .isEqualTo("Ein Angebotsdokument entsteht nur für Kunden in Deutschland.");
    assertThat(AngebotAusserhalbDesUmfangs.OHNE_STEUER)
        .isEqualTo(
            "Ein Angebotsdokument entsteht nur mit einem Steuersatz über 0 % in den"
                + " Rechnungseinstellungen.");
  }

  @Test
  void kleinunternehmer_thenTheSentenceOfThePlan() {
    // #556 Kriterium 16, Plan #608, E12.
    assertThat(AngebotAusserhalbDesUmfangs.KLEINUNTERNEHMER)
        .isEqualTo("Im Kleinunternehmer-Betrieb entsteht kein Angebotsdokument.");
  }

  @Test
  void new_givenKleinunternehmer_thenTheMessageIsTheGrund() {
    assertThat(new AngebotAusserhalbDesUmfangs(AngebotAusserhalbDesUmfangs.KLEINUNTERNEHMER))
        .hasMessage("Im Kleinunternehmer-Betrieb entsteht kein Angebotsdokument.");
  }

  @Test
  void new_givenAusland_thenTheMessageIsTheGrund() {
    assertThat(new AngebotAusserhalbDesUmfangs(AngebotAusserhalbDesUmfangs.AUSLAND))
        .hasMessage("Ein Angebotsdokument entsteht nur für Kunden in Deutschland.");
  }

  @Test
  void new_givenOhneSteuer_thenTheMessageIsTheGrund() {
    assertThat(new AngebotAusserhalbDesUmfangs(AngebotAusserhalbDesUmfangs.OHNE_STEUER))
        .hasMessage(
            "Ein Angebotsdokument entsteht nur mit einem Steuersatz über 0 % in den"
                + " Rechnungseinstellungen.");
  }

  @Test
  void status_thenUnprocessableEntityLikeTheRechnung() {
    // When
    final ResponseStatus status =
        AngebotAusserhalbDesUmfangs.class.getAnnotation(ResponseStatus.class);

    // Then — wie RechnungAusserhalbDesUmfangs (E11): 422, die Meldung als detail.
    assertThat(status.code()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(status.reason()).isEmpty();
    assertThat(RechnungAusserhalbDesUmfangs.class.getAnnotation(ResponseStatus.class).code())
        .isEqualTo(status.code());
  }
}
