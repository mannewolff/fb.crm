package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * Das abgelegte Dokument einer Zahlungserinnerung, wie es hinausgeht (Plan #597, E10, E13; #511,
 * Kriterium 7).
 *
 * <p>Der Name entsteht aus dem Wort „Zahlungserinnerung", der Rechnungsnummer und dem Datum der
 * Erinnerung; die Nummer wird nach derselben Regel gesaeubert wie bei Rechnung und Angebot.
 */
class ZahlungserinnerungsdokumentTest {

  private static final LocalDate ERINNERT = LocalDate.of(2026, 11, 18);
  private static final byte[] INHALT = "%PDF-1.7 Erinnerung".getBytes(StandardCharsets.US_ASCII);

  @Test
  void von_aNummerAndADatum_thenTheDateinameCarriesBothInTheFormOfTheBeispiel() {
    // When
    final Zahlungserinnerungsdokument dokument =
        Zahlungserinnerungsdokument.von("RE-2026-0042", ERINNERT, INHALT.clone());

    // Then — das Beispiel aus #511, Kriterium 7
    assertThat(dokument.dateiname()).isEqualTo("Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf");
  }

  @Test
  void von_aNummerWithSonderzeichen_thenTheyBecomeHyphens() {
    // When — ein Nummernmuster mit Schraegstrich und Leerzeichen
    final Zahlungserinnerungsdokument dokument =
        Zahlungserinnerungsdokument.von("RE/2026 42", ERINNERT, INHALT.clone());

    // Then — kein Pfadtrenner im Namen
    assertThat(dokument.dateiname()).isEqualTo("Zahlungserinnerung-RE-2026-42-2026-11-18.pdf");
  }

  @Test
  void von_aSingleDigitMonthAndDay_thenTheDatumIsZeroPadded() {
    // When
    final Zahlungserinnerungsdokument dokument =
        Zahlungserinnerungsdokument.von("RE-1", LocalDate.of(2027, 1, 5), INHALT.clone());

    // Then
    assertThat(dokument.dateiname()).isEqualTo("Zahlungserinnerung-RE-1-2027-01-05.pdf");
  }

  @Test
  void von_theBytes_thenGroesseAndInhaltAreTheAbgelegten() throws IOException {
    // When
    final Zahlungserinnerungsdokument dokument =
        Zahlungserinnerungsdokument.von("RE-2026-0042", ERINNERT, INHALT.clone());

    // Then — Byte fuer Byte, die Groesse nennt dieselbe Zahl
    assertThat(dokument.groesse()).isEqualTo(INHALT.length);
    try (InputStream strom = dokument.inhalt()) {
      assertThat(strom.readAllBytes()).isEqualTo(INHALT);
    }
  }
}
