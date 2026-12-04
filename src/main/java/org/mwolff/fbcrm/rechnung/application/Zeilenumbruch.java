package org.mwolff.fbcrm.rechnung.application;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Der Umbruch eines Textes auf eine Breite in Punkten (Plan #363, E7; Plan #578, E8; Issue #623).
 *
 * <p>Gemessen wird mit den {@link Zeichenbreiten} des Schnitts, in dem der Text gesetzt wird — mit
 * den Breiten, die der Drucker auf das Blatt bringt. Eine Zeile reicht so nie ueber ihre Breite
 * hinaus, auch nicht aus breiten Zeichen wie „W“ oder aus fetter Schrift, und schmale Zeichen
 * verschenken keinen Platz. Nach dieser Messung brechen die Spalte „Position" der {@link
 * Positionstabelle} und der Lauftext eines Angebots — Titel und Beschreibung — um.
 */
final class Zeilenumbruch {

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
   * @param schrift der Schnitt, in dem er gesetzt wird
   * @param groesse die Schriftgroesse, in der er gesetzt wird
   * @return die Zeilen in ihrer Reihenfolge
   */
  static List<String> inAbsaetzen(
      final String text, final int breite, final Schrift schrift, final int groesse) {
    final List<String> zeilen = new ArrayList<>();
    for (final String absatz : ZEILENENDE.split(text.stripTrailing(), -1)) {
      zeilen.addAll(
          umbrochen(STEUERZEICHEN.matcher(absatz).replaceAll(" "), breite, schrift, groesse));
    }
    return zeilen;
  }

  /**
   * Bricht einen Text ohne Zeilenenden an seinen Wortgrenzen um; ein Wort, das allein schon zu
   * breit ist, wird hart getrennt, und zwar nie innerhalb eines Zeichens.
   *
   * @param text der Text
   * @param breite die Breite in Punkten
   * @param schrift der Schnitt, in dem er gesetzt wird
   * @param groesse die Schriftgroesse, in der er gesetzt wird
   * @return die Zeilen in ihrer Reihenfolge, mindestens eine
   */
  static List<String> umbrochen(
      final String text, final int breite, final Schrift schrift, final int groesse) {
    final Messung messung = new Messung(breite, schrift, groesse);
    final long leerzeichen = messung.von(' ');
    final List<String> zeilen = new ArrayList<>();
    final StringBuilder zeile = new StringBuilder();
    long belegt = 0;
    for (final String wort : WORTGRENZE.split(text, -1)) {
      for (final String stueck : zerlegt(wort, messung)) {
        final long stueckbreite = messung.von(stueck);
        if (!zeile.isEmpty() && messung.ueberschritten(belegt + leerzeichen + stueckbreite)) {
          zeilen.add(zeile.toString());
          zeile.setLength(0);
          belegt = 0;
        }
        if (!zeile.isEmpty()) {
          zeile.append(' ');
          belegt += leerzeichen;
        }
        zeile.append(stueck);
        belegt += stueckbreite;
      }
    }
    zeilen.add(zeile.toString());
    return zeilen;
  }

  /**
   * Ein Wort, das allein schon breiter ist als die Zeile, wird hart getrennt; jedes Stueck nimmt so
   * viele Zeichen auf, wie in die Zeile passen, mindestens eines.
   */
  private static List<String> zerlegt(final String wort, final Messung messung) {
    final List<String> stuecke = new ArrayList<>();
    final StringBuilder stueck = new StringBuilder();
    long belegt = 0;
    for (final int zeichen : wort.codePoints().toArray()) {
      final long zeichenbreite = messung.von(zeichen);
      if (!stueck.isEmpty() && messung.ueberschritten(belegt + zeichenbreite)) {
        stuecke.add(stueck.toString());
        stueck.setLength(0);
        belegt = 0;
      }
      stueck.appendCodePoint(zeichen);
      belegt += zeichenbreite;
    }
    if (!stueck.isEmpty()) {
      stuecke.add(stueck.toString());
    }
    return stuecke;
  }

  /**
   * Misst in Schrifteinheiten mal Schriftgroesse; so bleibt jeder Vergleich mit der Breite eine
   * Rechnung in ganzen Zahlen, ohne Rundung.
   *
   * @param grenze die Breite der Zeile in derselben Einheit
   * @param schrift der Schnitt
   * @param groesse die Schriftgroesse
   */
  private record Messung(long grenze, Schrift schrift, int groesse) {

    Messung(final int breite, final Schrift schrift, final int groesse) {
      this((long) breite * Zeichenbreiten.EINHEITEN_JE_GROESSE, schrift, groesse);
    }

    long von(final String text) {
      return Zeichenbreiten.einheiten(text, schrift) * groesse;
    }

    long von(final int zeichen) {
      return (long) Zeichenbreiten.einheiten(zeichen, schrift) * groesse;
    }

    boolean ueberschritten(final long breite) {
      return breite > grenze;
    }
  }
}
