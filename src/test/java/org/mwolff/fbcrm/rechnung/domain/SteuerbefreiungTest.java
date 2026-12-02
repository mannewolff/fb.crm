package org.mwolff.fbcrm.rechnung.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Die drei Gruende, eine Rechnung ohne Mehrwertsteuer zu stellen (Plan #544, E6 und E7; fachliche
 * Quelle #542, Kriterien 3, 5 und 16).
 *
 * <p>Namen und Hinweise stehen hier woertlich: Sie sind vorlaeufig, bis die Steuerberatung sie
 * bestaetigt hat, und eine Aenderung soll genau eine Konstante und genau diesen Test treffen.
 */
class SteuerbefreiungTest {

  @ParameterizedTest(name = "{0} heisst „{1}\"")
  @CsvSource(
      delimiter = '|',
      value = {
        "GESCHAEFTSKUNDE_EU|Geschäftskunde im EU-Ausland",
        "AUSSERHALB_EU|Kunde außerhalb der EU",
        "BILDUNGSLEISTUNG|Steuerfreie Bildungsleistung"
      })
  void anzeigename_thenTheNameOfTheReasonVerbatim(final Steuerbefreiung grund, final String name) {
    // When / Then
    assertThat(grund.anzeigename()).isEqualTo(name);
  }

  @ParameterizedTest(name = "{0} druckt „{1}\"")
  @CsvSource(
      delimiter = '|',
      value = {
        "GESCHAEFTSKUNDE_EU|Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)",
        "AUSSERHALB_EU|Nicht im Inland steuerbare Leistung",
        "BILDUNGSLEISTUNG|Steuerfrei nach § 4 Nr. 21 UStG"
      })
  void hinweis_thenTheNoteOfTheReasonVerbatim(final Steuerbefreiung grund, final String hinweis) {
    // When / Then
    assertThat(grund.hinweis()).isEqualTo(hinweis);
  }

  @ParameterizedTest(name = "{0} gilt fuer DE: {1}, AT: {2}, FR: {3}, CH: {4}, US: {5}")
  @CsvSource({
    "GESCHAEFTSKUNDE_EU, false, true, true, false, false",
    "AUSSERHALB_EU, false, false, false, true, true",
    "BILDUNGSLEISTUNG, true, false, false, false, false"
  })
  void passtZu_thenOnlyTheCountriesOfTheReason(
      final Steuerbefreiung grund,
      final boolean de,
      final boolean at,
      final boolean fr,
      final boolean ch,
      final boolean us) {
    // When / Then — Kriterium 5: anderes EU-Land, ausserhalb der EU, Deutschland.
    assertThat(grund.passtZu("DE")).isEqualTo(de);
    assertThat(grund.passtZu("AT")).isEqualTo(at);
    assertThat(grund.passtZu("FR")).isEqualTo(fr);
    assertThat(grund.passtZu("CH")).isEqualTo(ch);
    assertThat(grund.passtZu("US")).isEqualTo(us);
  }

  @ParameterizedTest
  @EnumSource(Steuerbefreiung.class)
  void hinweis_thenFitsIntoTheColumnOfTheRechnung(final Steuerbefreiung grund) {
    // When / Then — die Spalte steuerhinweis fasst 200 Zeichen, steuerbefreiung den Namen in 30.
    assertThat(grund.hinweis()).hasSizeLessThanOrEqualTo(200);
    assertThat(grund.name()).hasSizeLessThanOrEqualTo(30);
  }
}
