package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Die Meldung zu einem Grund, der nicht zum Land des Kunden passt (Plan #544, E8; #542, Kriterium
 * 5): Name des Grundes und deutscher Name des Landes.
 */
class SteuergrundPasstNichtZumLandTest {

  @ParameterizedTest
  @CsvSource(
      value = {
        "GESCHAEFTSKUNDE_EU, CH, Der Grund „Geschäftskunde im EU-Ausland“ passt nicht zum Land des"
            + " Kunden (Schweiz).",
        "AUSSERHALB_EU, FR, Der Grund „Kunde außerhalb der EU“ passt nicht zum Land des Kunden"
            + " (Frankreich).",
        "BILDUNGSLEISTUNG, ZZ, Der Grund „Steuerfreie Bildungsleistung“ passt nicht zum Land des"
            + " Kunden (ZZ).",
        "BILDUNGSLEISTUNG, NULL, Der Grund „Steuerfreie Bildungsleistung“ passt nicht zum Land des"
            + " Kunden (ohne Angabe)."
      },
      nullValues = "NULL")
  void meldung_namesTheGrundAndTheLand(
      final Steuerbefreiung grund, final @Nullable String land, final String meldung) {
    assertThat(new SteuergrundPasstNichtZumLand(grund, land)).hasMessage(meldung);
  }
}
