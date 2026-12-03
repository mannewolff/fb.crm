package org.mwolff.fbcrm.rechnung.domain;

/**
 * Port auf den Nummernkreis der Angebote; die Umsetzung liegt in {@code rechnung.infrastructure}
 * (fachliche Quelle #504, Kriterien 5, 16 und 17; Plan #578, E4, E5).
 *
 * <p>Ein eigener Kreis neben dem {@link Nummernkreis} der Rechnungen, in einer eigenen Tabelle
 * {@code angebot_nummernkreis}: Eine Angebotsnummer verbraucht keine Rechnungsnummer und umgekehrt.
 * Gezaehlt wird wie dort je Zaehlerjahr ({@link Nummernmuster#zaehlerjahr(int)}). Welches Jahr gilt
 * — das des Tages der Vergabe in {@code common.Geschaeftszone} —, entscheidet der Aufrufer; der
 * Zaehler kennt keine Uhr.
 */
public interface Angebotsnummernkreis {

  /**
   * Der Zaehlerstand eines Zaehlerjahrs, ohne ihn zu verbrauchen; ohne Zeile 1.
   *
   * @param zaehlerjahr das Zaehlerjahr des Musters
   */
  int lies(int zaehlerjahr);

  /**
   * Setzt den Zaehlerstand eines Zaehlerjahrs und legt die Zeile an, wenn sie fehlt.
   *
   * @param zaehlerjahr das Zaehlerjahr des Musters
   * @param naechsteNummer die naechste laufende Nummer, ab 1
   */
  void setze(int zaehlerjahr, int naechsteNummer);

  /**
   * Zieht die naechste Nummer eines Zaehlerjahrs und schreibt den Zaehler fort.
   *
   * <p><b>Zusage:</b> lueckenlos ab 1 und keine Nummer doppelt. Der Zug laeuft in der Transaktion
   * des Aufrufers und sperrt die Jahreszeile bis zu deren Ende; ein zurueckgerollter Zug gibt die
   * Nummer wieder frei.
   *
   * @param zaehlerjahr das Zaehlerjahr des Musters
   */
  int ziehe(int zaehlerjahr);
}
