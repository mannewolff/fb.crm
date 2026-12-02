package org.mwolff.fbcrm.firma.web;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.firma.application.VerlaufseintragMitNamen;
import org.mwolff.fbcrm.firma.application.VerlaufseintragMitNamen.GenannterAnsprechpartner;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;

/**
 * Ein Eintrag im Verlauf, wie die Ansicht ihn zeigt (Plan #527, E6, E7, E10; fachliche Quelle #500,
 * Kriterien 4, 5, 13 und 14).
 *
 * <p>{@code updatedAt} steht in keiner Antwort, weil der Eintrag seinen Zeitpunkt der Anlage zeigt
 * (Kriterium 5). Verfasser und Ansprechpartner stehen mit ihren <b>aktuellen</b> Namen darin, nicht
 * nur als Kennung; der Zeitpunkt geht als {@code Instant} heraus, die Ortszeit setzt die
 * Oberflaeche.
 *
 * @param id Kennung des Eintrags — die Oberflaeche braucht sie zum Aendern und Loeschen
 * @param text der Text, bereinigt
 * @param createdAt Zeitpunkt der Anlage
 * @param verfasser der aktuelle Anzeigename des Kontos, das den Eintrag geschrieben hat
 * @param ansprechpartner der genannte Ansprechpartner, oder {@code null}
 * @param version der Stand des Eintrags; die Ansicht legt ihn beim Aendern und Loeschen als {@code
 *     If-Match} wieder vor
 */
public record FirmaVerlaufseintragResponse(
    long id,
    String text,
    Instant createdAt,
    String verfasser,
    @Nullable Ansprechpartner ansprechpartner,
    long version) {

  /**
   * Der genannte Ansprechpartner; {@code aktiv} kennzeichnet beim Aendern einen inzwischen
   * stillgelegten (Kriterium 13).
   *
   * @param id Kennung des Ansprechpartners
   * @param name sein aktueller Name
   * @param aktiv {@code false}, solange er stillgelegt ist
   */
  public record Ansprechpartner(long id, String name, boolean aktiv) {}

  /** Die Sicht der Oberflaeche auf einen Eintrag. */
  static FirmaVerlaufseintragResponse of(final VerlaufseintragMitNamen mitNamen) {
    final Verlaufseintrag eintrag = mitNamen.eintrag();
    final @Nullable GenannterAnsprechpartner person = mitNamen.ansprechpartner();
    return new FirmaVerlaufseintragResponse(
        eintrag.requireId(),
        eintrag.text(),
        eintrag.createdAt(),
        mitNamen.verfasser(),
        person == null ? null : new Ansprechpartner(person.id(), person.name(), person.aktiv()),
        eintrag.version());
  }
}
