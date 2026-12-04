package org.mwolff.fbcrm.rechnung.application;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;

/**
 * Misst einen Text so, wie der Drucker ihn setzt: mit den eingebetteten Schriften des Belegs, ueber
 * PDFBox und ohne die Tabelle des Satzes (Issue #623).
 *
 * <p>Ein Layouttest, der die Breite einer Zeile mit derselben Rechnung prueft wie der Satz,
 * bestaetigt nur sich selbst. Diese Messung kennt die Tabelle von {@link Zeichenbreiten} nicht; sie
 * liest die Breiten aus den Schriftdateien, die der Drucker einbettet.
 */
final class Druckbreite {

  /** Ein PDF-Mass zaehlt die Breite in Tausendsteln der Schriftgroesse. */
  private static final double TAUSENDSTEL = 1000.0;

  private static final PDFont NORMAL = geladen("/beleg/LiberationSans-Regular.ttf");

  private static final PDFont FETT = geladen("/beleg/LiberationSans-Bold.ttf");

  private Druckbreite() {}

  /**
   * Die Breite eines Textes in Punkten.
   *
   * @param text der Text, in Zeichen, die der Drucker schreibt
   * @param schrift der Schnitt
   * @param groesse die Schriftgroesse in Punkten
   * @return die Breite, wie sie auf dem Blatt steht
   */
  static double punkte(final String text, final Schrift schrift, final int groesse) {
    try {
      return schrift(schrift).getStringWidth(text) / TAUSENDSTEL * groesse;
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * Die Breite einer gesetzten Zeile in Punkten.
   *
   * @param zeile die Zeile, wie der Satz sie dem Drucker uebergibt
   * @return die Breite, wie sie auf dem Blatt steht
   */
  static double punkte(final Druckelement.Text zeile) {
    return punkte(zeile.text(), zeile.schrift(), zeile.groesse());
  }

  private static PDFont schrift(final Schrift schrift) {
    return switch (schrift) {
      case NORMAL -> NORMAL;
      case FETT -> FETT;
    };
  }

  /*
   * Das Dokument bleibt offen, solange die Tests laufen: Eine geladene Schrift gehoert zu ihm, und
   * gemessen wird nur, nicht geschrieben.
   */
  @SuppressWarnings("PMD.CloseResource")
  private static PDFont geladen(final String datei) {
    try (InputStream strom =
        Objects.requireNonNull(Druckbreite.class.getResourceAsStream(datei), datei)) {
      return PDType0Font.load(new PDDocument(), strom, false);
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
