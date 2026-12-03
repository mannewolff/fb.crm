package org.mwolff.fbcrm.rechnung.application;

import java.util.regex.Pattern;

/**
 * Der Name, unter dem ein Beleg als Datei hinausgeht (Plan #578, E13).
 *
 * <p>{@code <Vorsatz><Nummer>.pdf} — der Name soll im Ordner des Freiberuflers und beim Kunden
 * sagen, welcher Beleg das ist. Rechnung und Angebot folgen derselben Regel (#504, Kriterium 8);
 * darum steht sie hier und nur hier.
 *
 * <p><b>Warum die Nummer dabei gesaeubert wird.</b> Welche Form eine Nummer hat, bestimmt das
 * Nummernmuster der Einstellungen, und das erlaubt freien Text zwischen den Platzhaltern — auch
 * {@code /}, etwa fuer „2026/3". Ein {@code /} im Dateinamen ist bei jedem Empfaenger ein
 * Pfadtrenner. Darum wird jedes Zeichen ausserhalb von Buchstaben, Ziffern, {@code -}, {@code _}
 * und {@code .} zu {@code -}.
 */
public final class Belegdateiname {

  /** Alles, was in einem Dateinamen nichts zu suchen hat — Pfadtrenner eingeschlossen. */
  private static final Pattern UNERWUENSCHT = Pattern.compile("[^A-Za-z0-9._-]");

  private Belegdateiname() {}

  /**
   * Der Dateiname zu einer Angebotsnummer: {@code Angebot-<Nummer>.pdf}.
   *
   * @param nummer die Angebotsnummer
   * @return der Dateiname
   */
  public static String angebot(final String nummer) {
    return fuer("Angebot-", nummer);
  }

  /**
   * Der Dateiname aus einem Vorsatz und der gesaeuberten Nummer.
   *
   * @param vorsatz was vor der Nummer steht, etwa {@code Rechnung-}
   * @param nummer die Nummer des Belegs
   * @return der Dateiname mit der Endung {@code .pdf}
   */
  public static String fuer(final String vorsatz, final String nummer) {
    return vorsatz + UNERWUENSCHT.matcher(nummer).replaceAll("-") + ".pdf";
  }
}
