package org.mwolff.fbcrm.rechnung.application;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Der geschaetzte Umbruch eines Textes auf eine Breite in Punkten (Plan #363, E7; Plan #578, E8).
 *
 * <p>Wie breit ein Text wirklich ist, weiss nur der Drucker — er hat die Schrift. Der Satz rechnet
 * deshalb mit einer mittleren Zeichenbreite von {@value #ZEICHENBREITE_ZAEHLER}/{@value
 * #ZEICHENBREITE_NENNER} der Schriftgroesse und bricht lieber eine Silbe zu frueh um als eine zu
 * spaet. Nach dieser einen Schaetzung brechen die Spalte „Position" der {@link Positionstabelle}
 * und der Lauftext eines Angebots — Titel und Beschreibung — um.
 */
final class Zeilenumbruch {

  /** Zaehler der geschaetzten mittleren Zeichenbreite, gemessen an der Schriftgroesse. */
  private static final int ZEICHENBREITE_ZAEHLER = 11;

  /** Nenner der geschaetzten mittleren Zeichenbreite. */
  private static final int ZEICHENBREITE_NENNER = 20;

  /** Die Wortgrenze, an der umbrochen wird. */
  private static final Pattern WORTGRENZE = Pattern.compile(" ");

  /** Jede Art von Zeilenende; an ihm teilt sich ein Lauftext in Absaetze. */
  private static final Pattern ZEILENENDE = Pattern.compile("\\R");

  /** Ein Steuerzeichen, das nach dem Teilen noch im Absatz steht, etwa ein Tabulator. */
  private static final Pattern STEUERZEICHEN = Pattern.compile("\\p{Cc}");

  private Zeilenumbruch() {}

  /**
   * Bricht einen Lauftext in Absaetzen um (Plan #578, E8): An seinen Zeilenenden teilt er sich in
   * Absaetze, jeder bricht fuer sich um, und ein leerer Absatz bleibt eine leere Zeile; Leerraum
   * und Zeilenenden am Schluss setzen keine. Kein Steuerzeichen bleibt stehen — ein Tabulator wird
   * zum Leerzeichen —, denn der Drucker setzte es als Fragezeichen.
   *
   * @param text der Text mit seinen Zeilenenden
   * @param breite die Breite in Punkten
   * @param groesse die Schriftgroesse, in der er gesetzt wird
   * @return die Zeilen in ihrer Reihenfolge
   */
  static List<String> inAbsaetzen(final String text, final int breite, final int groesse) {
    final List<String> zeilen = new ArrayList<>();
    for (final String absatz : ZEILENENDE.split(text.stripTrailing(), -1)) {
      zeilen.addAll(umbrochen(STEUERZEICHEN.matcher(absatz).replaceAll(" "), breite, groesse));
    }
    return zeilen;
  }

  /**
   * Bricht einen Text ohne Zeilenenden an seinen Wortgrenzen um; ein Wort, das allein schon zu
   * breit ist, wird hart getrennt.
   *
   * @param text der Text
   * @param breite die Breite in Punkten
   * @param groesse die Schriftgroesse, in der er gesetzt wird
   * @return die Zeilen in ihrer Reihenfolge, mindestens eine
   */
  static List<String> umbrochen(final String text, final int breite, final int groesse) {
    final int hoechstens = breite * ZEICHENBREITE_NENNER / (groesse * ZEICHENBREITE_ZAEHLER);
    final List<String> zeilen = new ArrayList<>();
    final StringBuilder zeile = new StringBuilder();
    for (final String wort : WORTGRENZE.split(text, -1)) {
      for (final String stueck : zerlegt(wort, hoechstens)) {
        if (!zeile.isEmpty() && zeile.length() + 1 + stueck.length() > hoechstens) {
          zeilen.add(zeile.toString());
          zeile.setLength(0);
        }
        if (!zeile.isEmpty()) {
          zeile.append(' ');
        }
        zeile.append(stueck);
      }
    }
    zeilen.add(zeile.toString());
    return zeilen;
  }

  /** Ein Wort, das allein schon breiter ist als die Zeile, wird hart getrennt. */
  private static List<String> zerlegt(final String wort, final int hoechstens) {
    final List<String> stuecke = new ArrayList<>();
    for (int anfang = 0; anfang < wort.length(); anfang += hoechstens) {
      stuecke.add(wort.substring(anfang, Math.min(anfang + hoechstens, wort.length())));
    }
    return stuecke;
  }
}
