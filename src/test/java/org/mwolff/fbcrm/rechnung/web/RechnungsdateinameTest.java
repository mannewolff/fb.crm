package org.mwolff.fbcrm.rechnung.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.rechnung.application.Rechnungsdokument;

/**
 * Der Name, unter dem das Dokument einer Rechnung beim Empfaenger landet (#160, Kriterium 24).
 *
 * <p>Gegenstand ist allein die Rechnungsnummer, denn nur sie ist frei: Ihr Muster steht in den
 * Einstellungen und darf zwischen den Platzhaltern beliebigen Text tragen. Geprueft wird deshalb
 * die uebliche Nummer und das, was ein Muster an Zeichen hineinbringen kann, die in einem
 * Dateinamen nichts zu suchen haben.
 *
 * <p>Die Stornorechnung geht unter {@code Stornorechnung-<Nummer>.pdf} hinaus (Plan #514, E14);
 * jede andere Rechnung, auch die nachgetragene, bleibt bei {@code Rechnung-<Nummer>.pdf}.
 */
class RechnungsdateinameTest {

  @Test
  void fuer_givenAPlainNummer_thenItCarriesItUnchanged() {
    // When / Then
    assertThat(Rechnungsdateiname.fuer("0001-2026")).isEqualTo("Rechnung-0001-2026.pdf");
  }

  @Test
  void fuer_givenASlashInTheNummer_thenItBecomesAHyphen() {
    // Given — „2026/3" ist mit dem Muster {JJJJ}/{N} eine gueltige Nummer; ein Schraegstrich im
    // Dateinamen ist bei jedem Empfaenger ein Pfadtrenner.

    // When / Then
    assertThat(Rechnungsdateiname.fuer("2026/3")).isEqualTo("Rechnung-2026-3.pdf");
  }

  @Test
  void fuer_givenSpacesAndAnUmlaut_thenBothBecomeHyphens() {
    // Given — ein Muster darf freien Text tragen, und der kann alles enthalten.

    // When / Then
    assertThat(Rechnungsdateiname.fuer("RE 7 Jänner")).isEqualTo("Rechnung-RE-7-J-nner.pdf");
  }

  @Test
  void fuer_givenAnUnderscoreAndADot_thenTheyStay() {
    // Given — Unterstrich und Punkt sind in einem Dateinamen harmlos.

    // When / Then
    assertThat(Rechnungsdateiname.fuer("2026_1.2")).isEqualTo("Rechnung-2026_1.2.pdf");
  }

  private static Rechnungsdokument dokument(final String nummer, final boolean stornorechnung) {
    return new Rechnungsdokument(nummer, stornorechnung, 0L, new ByteArrayInputStream(new byte[0]));
  }

  @Test
  void fuer_givenTheDokumentOfAStornorechnung_thenItIsCalledStornorechnung() {
    // When / Then — gesaeubert wird die Nummer wie bei jeder Rechnung.
    assertThat(Rechnungsdateiname.fuer(dokument("2026/4", true)))
        .isEqualTo("Stornorechnung-2026-4.pdf");
  }

  @Test
  void fuer_givenTheDokumentOfARechnung_thenItStaysRechnung() {
    // When / Then
    assertThat(Rechnungsdateiname.fuer(dokument("0001-2026", false)))
        .isEqualTo("Rechnung-0001-2026.pdf");
  }

  @Test
  void fuer_givenTheNummerOfANachtrag_thenItStaysRechnung() {
    // Given — die nachgetragene Rechnung kennt kein Dokument dieses Anwendungsfalls, nur ihre
    // Nummer; sie ist nie eine Stornorechnung.

    // When / Then
    assertThat(Rechnungsdateiname.fuer("N-2025-7")).isEqualTo("Rechnung-N-2025-7.pdf");
  }
}
