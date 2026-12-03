package org.mwolff.fbcrm.rechnung.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.function.Function;
import java.util.function.Predicate;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;

/**
 * Die Pruefung einer selbst gesetzten naechsten Nummer, bevor sie gespeichert wird — geteilt von
 * den Einstellungen der Rechnung und denen des Angebots (#160, Kriterium 19; Plan #578, E20).
 *
 * <p>Beide Wege stellen dieselbe Frage: Welche Nummer entstuende mit dem eingereichten Muster und
 * der eingereichten Zahl im laufenden Jahr der Geschaeftszone, und traegt ein Beleg sie schon?
 * Verschieden sind nur der Bestand, der antwortet, und die Ausnahme, mit der abgewiesen wird. Als
 * zwei Kopien liefe die Regel — etwa die Wahl des Zaehlerjahrs — irgendwann auseinander.
 */
final class Nummernvorgabe {

  private Nummernvorgabe() {}

  /**
   * Das laufende Kalenderjahr in {@code common.Geschaeftszone} — nicht das der UTC-Uhr (E12).
   *
   * @param clock die injizierte Uhr
   */
  static int laufendesJahr(final Clock clock) {
    return LocalDate.now(clock.withZone(Geschaeftszone.ZONE)).getYear();
  }

  /**
   * Weist ab, wenn die eingereichte Nummer eine vergebene ergaebe, und nennt sonst das Zaehlerjahr,
   * unter dem sie zu setzen ist.
   *
   * <p>Gefragt wird mit dem Zaehlerjahr und nicht mit dem Kalenderjahr: Traegt das Muster ein Jahr,
   * sind beide gleich; traegt es keines, steht in der Nummer ohnehin keines.
   *
   * @param muster das eingereichte Muster
   * @param naechsteNummer die eingereichte naechste laufende Nummer
   * @param clock die injizierte Uhr
   * @param vergeben ob ein Beleg die Nummer schon traegt
   * @param abweisung die Ausnahme zur Nummer, die entstuende
   * @return das Zaehlerjahr des eingereichten Musters
   */
  static int pruefe(
      final Nummernmuster muster,
      final int naechsteNummer,
      final Clock clock,
      final Predicate<String> vergeben,
      final Function<String, ? extends RuntimeException> abweisung) {
    final int zaehlerjahr = muster.zaehlerjahr(laufendesJahr(clock));
    final String wuerdeEntstehen = muster.rechnungsnummer(naechsteNummer, zaehlerjahr);
    if (vergeben.test(wuerdeEntstehen)) {
      throw abweisung.apply(wuerdeEntstehen);
    }
    return zaehlerjahr;
  }
}
