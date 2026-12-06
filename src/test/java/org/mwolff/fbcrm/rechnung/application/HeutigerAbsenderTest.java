package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;

/** Der Absender aus den eigenen Angaben, wie sie heute gelten (Plan #597, E7). */
class HeutigerAbsenderTest {

  @Test
  void aus_givenVollstaendigeAngaben_thenEveryFieldIsTakenOver() {
    // Given
    final EigeneAngaben eigene =
        new EigeneAngaben(
            "Manfred Wolff",
            "Softwarearchitekt",
            new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
            "post@example.org",
            "0421 123456",
            "https://example.org",
            "75/123/45678",
            "DE123456789",
            "DE02120300000000202051",
            "BYLADEM1001",
            "M. Wolff",
            "MLP Bank Heidelberg");

    // When
    final Belegabsender absender = HeutigerAbsender.aus(eigene);

    // Then — der alte Freitext der Bankverbindung geht nicht mit (Plan #461, E16).
    assertThat(absender)
        .isEqualTo(
            new Belegabsender(
                "Manfred Wolff",
                "Softwarearchitekt",
                new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
                "post@example.org",
                "0421 123456",
                "75/123/45678",
                "DE123456789",
                null,
                "https://example.org",
                "DE02120300000000202051",
                "BYLADEM1001",
                "M. Wolff"));
  }

  @Test
  void aus_withoutName_thenNullPointerException() {
    // Given
    final EigeneAngaben voll = Rechnungsdoppel.eigeneAngaben();
    final EigeneAngaben ohneName =
        new EigeneAngaben(
            null,
            voll.berufsbezeichnung(),
            voll.anschrift(),
            voll.email(),
            voll.telefon(),
            voll.webadresse(),
            voll.steuernummer(),
            voll.umsatzsteuerId(),
            voll.iban(),
            voll.bic(),
            voll.kontoinhaber(),
            voll.bisherigeBankverbindung());

    // When / Then
    assertThatThrownBy(() -> HeutigerAbsender.aus(ohneName))
        .isInstanceOf(NullPointerException.class);
  }
}
