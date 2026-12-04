package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Die {@link Zeichenbreiten} gegen die Schriftdateien, die der Drucker einbettet (Issue #623).
 *
 * <p>Gemessen wird mit {@link Druckbreite}, also mit PDFBox und den Dateien unter {@code beleg/}.
 * In 1000 Punkten ist eine Einheit der Tabelle genau ein Punkt: Die Tabelle muss dort jede Breite
 * genau treffen.
 */
class ZeichenbreitenTest {

  /** Eine Groesse, in der eine Schrifteinheit genau einen Punkt breit ist. */
  private static final int EINHEIT = Zeichenbreiten.EINHEITEN_JE_GROESSE;

  /** Was eine Gleitkommarechnung von PDFBox an einer ganzen Breite abweichen darf. */
  private static final double RUNDUNG = 0.01;

  @ParameterizedTest
  @EnumSource(Schrift.class)
  void einheiten_givenEveryCharacterOfTheBeleg_thenTheyMatchTheFontFile(final Schrift schrift) {
    // Given
    final List<String> zeichen = winAnsiZeichen();

    // When / Then — alle druckbaren Zeichen der Kodierung, vom Leerzeichen bis zum „ÿ“.
    assertThat(zeichen).hasSize(218);
    assertThat(zeichen)
        .allSatisfy(
            einzeln ->
                assertThat((double) Zeichenbreiten.einheiten(einzeln, schrift))
                    .as("Breite von U+%04X", einzeln.codePointAt(0))
                    .isCloseTo(Druckbreite.punkte(einzeln, schrift, EINHEIT), within(RUNDUNG)));
  }

  @Test
  void einheiten_givenBoldAndRegular_thenTheBoldWIsMeasuredInItsOwnSchnitt() {
    // When / Then — „b“ ist fett breiter als normal; die Tabelle kennt beide Schnitte.
    assertThat(Zeichenbreiten.einheiten("b", Schrift.NORMAL)).isEqualTo(556);
    assertThat(Zeichenbreiten.einheiten("b", Schrift.FETT)).isEqualTo(611);
  }

  @Test
  void einheiten_givenAText_thenItIsTheSumOfItsCharacters() {
    // When / Then
    assertThat(Zeichenbreiten.einheiten("Wi €", Schrift.NORMAL)).isEqualTo(944 + 222 + 278 + 556);
    assertThat(Zeichenbreiten.einheiten("", Schrift.NORMAL)).isZero();
  }

  @ParameterizedTest
  @EnumSource(Schrift.class)
  void einheiten_givenACharacterTheDruckerDoesNotWrite_thenItIsAsWideAsTheQuestionMark(
      final Schrift schrift) {
    // Given — das Fragezeichen, das der Drucker an ihre Stelle setzt.
    final int fragezeichen = Zeichenbreiten.einheiten('?', schrift);

    // When / Then — Emoji, chinesisches Zeichen, Tabulator, Steuerzeichen aus C1, DEL.
    assertThat(Zeichenbreiten.einheiten(0x1F600, schrift)).isEqualTo(fragezeichen);
    assertThat(Zeichenbreiten.einheiten(0x4E2D, schrift)).isEqualTo(fragezeichen);
    assertThat(Zeichenbreiten.einheiten('\t', schrift)).isEqualTo(fragezeichen);
    assertThat(Zeichenbreiten.einheiten(0x81, schrift)).isEqualTo(fragezeichen);
    assertThat(Zeichenbreiten.einheiten(0x7F, schrift)).isEqualTo(fragezeichen);
    assertThat(Zeichenbreiten.einheiten("😀", schrift)).isEqualTo(fragezeichen);
  }

  /** Jedes Zeichen, das die WinAnsi-Kodierung kennt und der Drucker schreibt. */
  private static List<String> winAnsiZeichen() {
    final CharsetDecoder dekodierer = Charset.forName("windows-1252").newDecoder();
    final List<String> zeichen = new ArrayList<>();
    for (int kode = 0x20; kode <= 0xFF; kode++) {
      try {
        final String einzeln =
            dekodierer.decode(ByteBuffer.wrap(new byte[] {(byte) kode})).toString();
        if (!Character.isISOControl(einzeln.codePointAt(0))) {
          zeichen.add(einzeln);
        }
      } catch (final CharacterCodingException unbelegt) {
        // 0x81, 0x8D, 0x8F, 0x90 und 0x9D sind in der Kodierung nicht belegt.
      }
    }
    return zeichen;
  }
}
