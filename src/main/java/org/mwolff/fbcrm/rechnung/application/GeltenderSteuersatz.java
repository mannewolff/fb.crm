package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;

/**
 * Welcher Steuersatz fuer eine Rechnung gilt (#160, Kriterium 14).
 *
 * <p>Zwei Quellen, eine Regel: Eine gestellte Rechnung traegt ihren eigenen, beim Stellen
 * festgeschriebenen Satz und behaelt ihn, auch wenn die Einstellungen sich danach aendern; ein
 * Entwurf hat noch keinen und rechnet mit dem der aktuellen Einstellungen.
 *
 * <p>Die Regel steht an einer Stelle, weil drei Anwendungsfaelle sie brauchen — die Liste aller
 * Rechnungen, die einzelne Rechnung und der Abrechnungsstand eines Angebots. Drei Abschriften
 * liefen beim ersten Nachziehen auseinander, und dieselbe Rechnung nennte dann in Liste und Maske
 * verschiedene Betraege.
 *
 * <p><b>Ein Entwurf mit Grund rechnet mit 0</b> (Plan #544, E3): Wer am Entwurf einen Grund
 * gewaehlt hat, ohne Mehrwertsteuer zu stellen, sieht in Liste, Maske und Abrechnungsstand
 * denselben Betrag ohne Steuer, den das Stellen festschreibt (#542, Kriterium 2). Eine gestellte
 * Rechnung mit Grund traegt den Satz 0,00 ohnehin selbst.
 *
 * <p><b>Im Kleinunternehmer-Betrieb rechnet jeder Entwurf mit 0</b> (Plan #608, E4): Ist der
 * Schalter der Einstellungen an, gilt fuer den Entwurf kein Satz, gleich ob und welcher Grund an
 * ihm gewaehlt ist. Die Wahl bleibt am Entwurf gespeichert und wirkt nach dem Ausschalten wieder
 * (#556, Kriterium 4). Darum bekommt die Regel die Einstellungen und nicht nur ihren Satz.
 */
final class GeltenderSteuersatz {

  /** Der Satz eines Entwurfs, der ohne Mehrwertsteuer gestellt werden soll. */
  private static final BigDecimal OHNE_MEHRWERTSTEUER = new BigDecimal("0.00");

  private GeltenderSteuersatz() {}

  /**
   * Der Satz, mit dem diese Rechnung rechnet.
   *
   * @param rechnung die Rechnung
   * @param aktuelle die aktuellen Rechnungseinstellungen mit Satz und Schalter
   */
  static BigDecimal fuer(final Rechnung rechnung, final Rechnungseinstellungen aktuelle) {
    final @Nullable BigDecimal eigener = rechnung.steuersatz();
    if (eigener != null) {
      return eigener;
    }
    if (aktuelle.kleinunternehmer() || rechnung.steuerbefreiung() != null) {
      return OHNE_MEHRWERTSTEUER;
    }
    return aktuelle.steuersatz();
  }
}
