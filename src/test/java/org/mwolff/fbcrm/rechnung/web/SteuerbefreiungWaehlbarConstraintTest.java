package org.mwolff.fbcrm.rechnung.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Die Regel fuer die Wahl der Mehrwertsteuer am Entwurf: nur ein waehlbarer Grund oder keiner (Plan
 * #608, E6).
 */
class SteuerbefreiungWaehlbarConstraintTest {

  private final SteuerbefreiungWaehlbarConstraint.Validator validator =
      new SteuerbefreiungWaehlbarConstraint.Validator();

  @Test
  void isValid_givenNull_thenAccepts() {
    // When / Then — ohne Wahl wird mit Mehrwertsteuer gestellt.
    assertThat(validator.isValid(null, null)).isTrue();
  }

  @ParameterizedTest
  @EnumSource(
      value = Steuerbefreiung.class,
      names = {"GESCHAEFTSKUNDE_EU", "AUSSERHALB_EU", "BILDUNGSLEISTUNG"})
  void isValid_givenOneOfTheThreeReasons_thenAccepts(final Steuerbefreiung grund) {
    // When / Then
    assertThat(validator.isValid(grund, null)).isTrue();
  }

  @Test
  void isValid_givenKleinunternehmer_thenRefuses() {
    // When / Then — die Betriebsart ist kein Grund, den der Entwurf waehlt (E2).
    assertThat(validator.isValid(Steuerbefreiung.KLEINUNTERNEHMER, null)).isFalse();
  }
}
