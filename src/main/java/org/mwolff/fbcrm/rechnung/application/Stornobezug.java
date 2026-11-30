package org.mwolff.fbcrm.rechnung.application;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Worauf sich eine Stornorechnung bezieht: Nummer und Datum der Rechnung, die sie aufhebt (Plan
 * #514, E8).
 *
 * <p>Der Bezug ist das einzige Signal des Stornos fuer Druck und E-Rechnung: Steht er in {@link
 * RechnungDruckdaten} oder {@link ERechnungsdaten}, ist der Beleg eine Stornorechnung. Er steht
 * fuer sich und nicht in einem der beiden Records, weil beide ihn tragen und die E-Rechnung so
 * nicht von den Druckdaten abhaengt.
 *
 * <p>Die Zeile, die den Bezug nennt, steht hier und nur hier: Beide Layouts drucken sie unter dem
 * Titel, und die E-Rechnung fuehrt sie im Hinweis (BT-22, E7). Ein zweiter Wortlaut wuerde an einer
 * Stelle altern.
 *
 * @param nummer die Nummer der Ursprungsrechnung (BT-25)
 * @param datum das Datum der Ursprungsrechnung (BT-26)
 */
public record Stornobezug(String nummer, LocalDate datum) {

  /** Das Datum, wie es auf dem Beleg steht: „30.09.2026". */
  private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("dd.MM.yyyy");

  /**
   * Die Zeile unter dem Titel: „zu Rechnung 0001-2026 vom 30.09.2026".
   *
   * @return die Zeile, die die Ursprungsrechnung nennt
   */
  public String zeile() {
    return "zu Rechnung " + nummer + " vom " + DATUM.format(datum);
  }
}
