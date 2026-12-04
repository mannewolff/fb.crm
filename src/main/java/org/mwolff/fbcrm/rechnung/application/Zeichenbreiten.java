package org.mwolff.fbcrm.rechnung.application;

import java.nio.charset.Charset;

/**
 * Die Breiten der Zeichen, mit denen der Drucker den Beleg schreibt (Issue #623).
 *
 * <p>Der Drucker setzt mit Liberation Sans Regular und Bold (Plan #461, E2) und schreibt nur die
 * Zeichen der WinAnsi-Kodierung; jedes andere Zeichen, auch ein Steuerzeichen, steht als
 * Fragezeichen auf dem Blatt. Die Tabelle traegt fuer beide Schnitte die Vorschubbreite jedes
 * dieser Zeichen aus den eingebetteten Schriftdateien unter {@code beleg/}, so wie sie im PDF
 * steht: in ganzen Tausendsteln der Schriftgroesse, auf die die Schriftdatei mit ihren 2048
 * Einheiten gerundet wird. Unterschneidung kennt der Drucker nicht; die Breite eines Textes ist
 * darum die Summe seiner Zeichen.
 *
 * <p>Der Satz rechnet ohne PDFBox und ohne Schriftdatei: Er bleibt eine reine Rechnung, deren
 * Ergebnis ein Test genau benennen kann. Dass die Tabelle zu den Dateien passt, prueft {@code
 * ZeichenbreitenTest} Zeichen fuer Zeichen gegen die Schriften, die der Drucker laedt.
 */
final class Zeichenbreiten {

  /** Die Einheiten je Schriftgroesse: Ein Zeichen von 1000 Einheiten ist so breit wie hoch. */
  static final int EINHEITEN_JE_GROESSE = 1000;

  /** Der Zeichenvorrat des Belegs. */
  private static final Charset WIN_ANSI = Charset.forName("windows-1252");

  /** Das erste Zeichen der Tabelle, das Leerzeichen; davor stehen nur Steuerzeichen. */
  private static final int ERSTES_ZEICHEN = 0x20;

  /** Steht auf dem Blatt fuer jedes Zeichen, das der Drucker nicht schreiben kann. */
  private static final int ERSATZZEICHEN = '?';

  /*
   * Je WinAnsi-Kode ab 0x20 die Breite. Eine 0 steht dort, wo die Kodierung kein druckbares Zeichen
   * kennt (0x7F, 0x81, 0x8D, 0x8F, 0x90, 0x9D); dorthin fuehrt kein Zeichen, es wird zum
   * Fragezeichen.
   */

  /** Liberation Sans Regular. */
  private static final int[] NORMAL = {
    278, 278, 355, 556, 556, 889, 667, 191, // 0x20
    333, 333, 389, 584, 278, 333, 278, 278, // 0x28
    556, 556, 556, 556, 556, 556, 556, 556, // 0x30
    556, 556, 278, 278, 584, 584, 584, 556, // 0x38
    1015, 667, 667, 722, 722, 667, 611, 778, // 0x40
    722, 278, 500, 667, 556, 833, 722, 778, // 0x48
    667, 778, 722, 667, 611, 722, 667, 944, // 0x50
    667, 667, 611, 278, 278, 278, 469, 556, // 0x58
    333, 556, 556, 500, 556, 556, 278, 556, // 0x60
    556, 222, 222, 500, 222, 833, 556, 556, // 0x68
    556, 556, 333, 500, 278, 556, 500, 722, // 0x70
    500, 500, 500, 334, 260, 334, 584, 0, // 0x78
    556, 0, 222, 556, 333, 1000, 556, 556, // 0x80
    333, 1000, 667, 333, 1000, 0, 611, 0, // 0x88
    0, 222, 222, 333, 333, 350, 556, 1000, // 0x90
    333, 1000, 500, 333, 944, 0, 500, 667, // 0x98
    278, 333, 556, 556, 556, 556, 260, 556, // 0xA0
    333, 737, 370, 556, 584, 333, 737, 552, // 0xA8
    400, 549, 333, 333, 333, 576, 537, 333, // 0xB0
    333, 333, 365, 556, 834, 834, 834, 611, // 0xB8
    667, 667, 667, 667, 667, 667, 1000, 722, // 0xC0
    667, 667, 667, 667, 278, 278, 278, 278, // 0xC8
    722, 722, 778, 778, 778, 778, 778, 584, // 0xD0
    778, 722, 722, 722, 722, 667, 667, 611, // 0xD8
    556, 556, 556, 556, 556, 556, 889, 500, // 0xE0
    556, 556, 556, 556, 278, 278, 278, 278, // 0xE8
    556, 556, 556, 556, 556, 556, 556, 549, // 0xF0
    611, 556, 556, 556, 556, 500, 556, 500, // 0xF8
  };

  /** Liberation Sans Bold. */
  private static final int[] FETT = {
    278, 333, 474, 556, 556, 889, 722, 238, // 0x20
    333, 333, 389, 584, 278, 333, 278, 278, // 0x28
    556, 556, 556, 556, 556, 556, 556, 556, // 0x30
    556, 556, 333, 333, 584, 584, 584, 611, // 0x38
    975, 722, 722, 722, 722, 667, 611, 778, // 0x40
    722, 278, 556, 722, 611, 833, 722, 778, // 0x48
    667, 778, 722, 667, 611, 722, 667, 944, // 0x50
    667, 667, 611, 333, 278, 333, 584, 556, // 0x58
    333, 556, 611, 556, 611, 556, 333, 611, // 0x60
    611, 278, 278, 556, 278, 889, 611, 611, // 0x68
    611, 611, 389, 556, 333, 611, 556, 778, // 0x70
    556, 556, 500, 389, 280, 389, 584, 0, // 0x78
    556, 0, 278, 556, 500, 1000, 556, 556, // 0x80
    333, 1000, 667, 333, 1000, 0, 611, 0, // 0x88
    0, 278, 278, 500, 500, 350, 556, 1000, // 0x90
    333, 1000, 556, 333, 944, 0, 500, 667, // 0x98
    278, 333, 556, 556, 556, 556, 280, 556, // 0xA0
    333, 737, 370, 556, 584, 333, 737, 552, // 0xA8
    400, 549, 333, 333, 333, 576, 556, 333, // 0xB0
    333, 333, 365, 556, 834, 834, 834, 611, // 0xB8
    722, 722, 722, 722, 722, 722, 1000, 722, // 0xC0
    667, 667, 667, 667, 278, 278, 278, 278, // 0xC8
    722, 722, 778, 778, 778, 778, 778, 584, // 0xD0
    778, 722, 722, 722, 722, 667, 667, 611, // 0xD8
    556, 556, 556, 556, 556, 556, 889, 556, // 0xE0
    556, 556, 556, 556, 278, 278, 278, 278, // 0xE8
    611, 611, 611, 611, 611, 611, 611, 549, // 0xF0
    611, 611, 611, 611, 611, 556, 611, 556, // 0xF8
  };

  private Zeichenbreiten() {}

  /**
   * Die Breite eines Textes in Schrifteinheiten, so wie der Drucker ihn setzt.
   *
   * @param text der Text
   * @param schrift der Schnitt, in dem er gesetzt wird
   * @return die Summe der Breiten seiner Zeichen; mit der Schriftgroesse multipliziert und durch
   *     {@link #EINHEITEN_JE_GROESSE} geteilt ist sie die Breite in Punkten
   */
  static long einheiten(final String text, final Schrift schrift) {
    return text.codePoints().mapToLong(zeichen -> einheiten(zeichen, schrift)).sum();
  }

  /**
   * Die Breite eines Zeichens in Schrifteinheiten; ein Zeichen, das der Drucker nicht schreibt, ist
   * so breit wie das Fragezeichen, das an seiner Stelle steht.
   *
   * @param zeichen der Unicode-Codepunkt
   * @param schrift der Schnitt
   * @return die Vorschubbreite
   */
  static int einheiten(final int zeichen, final Schrift schrift) {
    final int[] breiten =
        switch (schrift) {
          case NORMAL -> NORMAL;
          case FETT -> FETT;
        };
    return breiten[kode(zeichen) - ERSTES_ZEICHEN];
  }

  /*
   * Ein Zeichen, das windows-1252 nicht kennt, kodiert getBytes als Fragezeichen; ein Steuerzeichen
   * kennt die Kodierung, der Drucker schreibt es aber ebenfalls als Fragezeichen (WinAnsiText).
   */
  private static int kode(final int zeichen) {
    if (Character.isISOControl(zeichen)) {
      return ERSATZZEICHEN;
    }
    return Character.toString(zeichen).getBytes(WIN_ANSI)[0] & 0xFF;
  }
}
