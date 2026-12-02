package org.mwolff.fbcrm.firma.application;

import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;

/**
 * Ein Eintrag im Verlauf mit den aktuellen Namen von Verfasser und Ansprechpartner (Plan #527, E6,
 * E7; fachliche Quelle #500, Kriterien 13 und 14).
 *
 * <p>Keiner der beiden Namen steht im Eintrag: Der Anwendungsfall holt sie beim Lesen, damit nach
 * einer Umbenennung auch die bisherigen Eintraege den neuen Namen zeigen. Dieser Record traegt
 * alles zusammen aus dem Anwendungsfall zur Schnittstelle.
 *
 * @param eintrag der Eintrag
 * @param verfasser der aktuelle Anzeigename des Kontos, das ihn geschrieben hat
 * @param ansprechpartner der genannte Ansprechpartner, oder {@code null}, wenn der Eintrag keinen
 *     nennt
 */
public record VerlaufseintragMitNamen(
    Verlaufseintrag eintrag, String verfasser, @Nullable GenannterAnsprechpartner ansprechpartner) {

  /**
   * Der Ansprechpartner, den ein Eintrag nennt, so wie die Ansicht ihn zeigt (E7).
   *
   * <p>{@code aktiv} traegt die Ansicht mit, weil ein inzwischen stillgelegter Ansprechpartner
   * weiter genannt und beim Aendern als stillgelegt gekennzeichnet wird (Kriterium 13).
   *
   * @param id Kennung des Ansprechpartners
   * @param name sein aktueller Name nach {@code Ansprechpartner.anzeigename()}
   * @param aktiv {@code false}, solange er stillgelegt ist
   */
  public record GenannterAnsprechpartner(long id, String name, boolean aktiv) {}
}
