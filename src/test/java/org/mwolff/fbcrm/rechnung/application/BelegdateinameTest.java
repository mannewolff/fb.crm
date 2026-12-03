package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Der Name, unter dem ein Beleg als Datei hinausgeht, und die Saeuberung seiner Nummer (Plan #578,
 * E13).
 *
 * <p>Die Nummer kommt aus einem Muster der Einstellungen und darf freien Text tragen; was davon in
 * einem Dateinamen nichts zu suchen hat, wird zu {@code -}. Rechnung und Angebot folgen derselben
 * Regel (#504, Kriterium 8).
 */
class BelegdateinameTest {

  @Test
  void angebot_givenTheNummerDesMusters_thenHeisstDieDateiAngebotMitDerNummer() {
    // When / Then
    assertThat(Belegdateiname.angebot("AN-2026-0007")).isEqualTo("Angebot-AN-2026-0007.pdf");
  }

  @Test
  void angebot_givenSchraegstrichLeerzeichenUndUmlaut_thenWerdenSieZuBindestrichen() {
    // Given — ein Muster darf freien Text tragen, auch einen Pfadtrenner.

    // When / Then
    assertThat(Belegdateiname.angebot("AN 2026/7 Jänner"))
        .isEqualTo("Angebot-AN-2026-7-J-nner.pdf");
  }

  @Test
  void angebot_givenUnterstrichUndPunkt_thenBleibenSie() {
    // When / Then
    assertThat(Belegdateiname.angebot("AN_2026.7")).isEqualTo("Angebot-AN_2026.7.pdf");
  }

  @Test
  void fuer_givenEinenVorsatz_thenStehtErVorDerGesaeubertenNummer() {
    // When / Then
    assertThat(Belegdateiname.fuer("Rechnung-", "2026/3")).isEqualTo("Rechnung-2026-3.pdf");
  }
}
