package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Die Grenze von der anderen Seite: An einer bezahlten nachgetragenen Rechnung rueckt das
 * Rechnungsdatum nicht hinter das Zahlungsdatum (#507, Kriterium 20; Plan #587, E8).
 */
class RechnungsdatumNachZahlungTest {

  private static final LocalDate ZAHLUNG = LocalDate.of(2026, 3, 10);

  @Test
  void status_thenUnprocessableEntity() {
    // When
    final ResponseStatus status =
        RechnungsdatumNachZahlung.class.getAnnotation(ResponseStatus.class);

    // Then
    assertThat(status.code()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(status.reason()).isEqualTo(RechnungsdatumNachZahlung.MELDUNG);
  }

  @Test
  void felder_thenTheMeldungStandsAtRechnungDatum() {
    // When / Then
    assertThat(new RechnungsdatumNachZahlung().felder())
        .containsExactlyEntriesOf(
            Map.of("rechnungDatum", List.of(RechnungsdatumNachZahlung.MELDUNG)));
    assertThat(RechnungsdatumNachZahlung.MELDUNG)
        .isEqualTo("Das Rechnungsdatum darf nicht nach dem Zahlungsdatum liegen.");
  }

  @Test
  void pruefe_givenADateAfterThePayment_thenRejected() {
    // When / Then
    assertThatThrownBy(() -> RechnungsdatumNachZahlung.pruefe(ZAHLUNG.plusDays(1), ZAHLUNG))
        .isInstanceOf(RechnungsdatumNachZahlung.class);
  }

  @Test
  void pruefe_givenThePaymentDayOrEarlier_thenAccepted() {
    // When / Then — der Tag der Zahlung selbst ist erlaubt.
    assertThatCode(() -> RechnungsdatumNachZahlung.pruefe(ZAHLUNG, ZAHLUNG))
        .doesNotThrowAnyException();
    assertThatCode(() -> RechnungsdatumNachZahlung.pruefe(ZAHLUNG.minusDays(1), ZAHLUNG))
        .doesNotThrowAnyException();
  }

  @Test
  void pruefe_withoutAPaymentDate_thenEveryDateIsAccepted() {
    // When / Then — ohne Zahlungsdatum gibt es keine Grenze (auch nicht bei Altbestand).
    assertThatCode(() -> RechnungsdatumNachZahlung.pruefe(ZAHLUNG.plusYears(1), null))
        .doesNotThrowAnyException();
  }
}
