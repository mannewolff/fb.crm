package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Der {@link Zeilenumbruch}, gemessen an der Breite, mit der der Drucker die Zeilen setzt (Issue
 * #623).
 *
 * <p>Die Breiten prueft {@link Druckbreite} mit den Schriftdateien, nicht mit der Tabelle des
 * Satzes. Wo eine Grenze genau getroffen werden soll, setzt der Test in 1000 Punkten: Dann ist eine
 * Einheit der Schriftbreite genau ein Punkt, und die Breite eines Textes ist die Summe seiner
 * Zeichen, wie sie im PDF steht — „W“ 944, das Leerzeichen 278.
 */
class ZeilenumbruchTest {

  /** Die Breite des Satzspiegels der Kupferwolke, von 71 bis 503. */
  private static final int SATZSPIEGEL = 432;

  /** Die Groesse des Lauftexts. */
  private static final int GROESSE_TEXT = 11;

  /** Eine Groesse, in der eine Schrifteinheit genau einen Punkt breit ist. */
  private static final int EINHEIT = Zeichenbreiten.EINHEITEN_JE_GROESSE;

  /** Ein „W“ fett in {@link #EINHEIT}. */
  private static final int W_FETT = 944;

  /** Ein Leerzeichen in {@link #EINHEIT}, in beiden Schnitten. */
  private static final int LEERZEICHEN = 278;

  @ParameterizedTest
  @EnumSource(Schrift.class)
  void umbrochen_givenWideCharacters_thenNoLineIsWiderThanTheSatzspiegel(final Schrift schrift) {
    // Given — der Fund aus Issue #623: 71 „W“ passten nach der Schaetzung auf eine Zeile, fett in
    // 11 Punkten sind sie rund 737 Punkte breit.
    final String titel = "W".repeat(71);

    // When
    final List<String> zeilen = Zeilenumbruch.umbrochen(titel, SATZSPIEGEL, schrift, GROESSE_TEXT);

    // Then
    assertThat(zeilen)
        .hasSize(2)
        .allSatisfy(
            zeile ->
                assertThat(Druckbreite.punkte(zeile, schrift, GROESSE_TEXT))
                    .isLessThanOrEqualTo(SATZSPIEGEL));
    assertThat(String.join("", zeilen)).isEqualTo(titel);
  }

  @Test
  void umbrochen_givenWideWordsInBold_thenEachLineHoldsAsManyAsFit() {
    // Given — „WWWW“ fett in 11 Punkten ist rund 41,5 Punkte breit, mit Leerzeichen 44,6.
    final String titel = "WWWW ".repeat(30).strip();

    // When
    final List<String> zeilen =
        Zeilenumbruch.umbrochen(titel, SATZSPIEGEL, Schrift.FETT, GROESSE_TEXT);

    // Then — keine Zeile zu breit, und das naechste Wort haette nicht mehr hineingepasst.
    assertThat(zeilen).hasSize(4);
    assertThat(zeilen.subList(0, 3))
        .allSatisfy(
            zeile -> {
              assertThat(Druckbreite.punkte(zeile, Schrift.FETT, GROESSE_TEXT))
                  .isLessThanOrEqualTo(SATZSPIEGEL);
              assertThat(Druckbreite.punkte(zeile + " WWWW", Schrift.FETT, GROESSE_TEXT))
                  .isGreaterThan(SATZSPIEGEL);
            });
    assertThat(String.join(" ", zeilen)).isEqualTo(titel);
  }

  @Test
  void umbrochen_givenNarrowCharacters_thenTheLineIsFilledBeyondTheFormerEstimate() {
    // Given — „i“ ist schmal: Die fruehere Schaetzung liess 71 Zeichen je Zeile zu.
    final String text = "ii ".repeat(60).strip();

    // When
    final List<String> zeilen =
        Zeilenumbruch.umbrochen(text, SATZSPIEGEL, Schrift.NORMAL, GROESSE_TEXT);

    // Then
    assertThat(zeilen.getFirst().length()).isGreaterThan(71);
    assertThat(Druckbreite.punkte(zeilen.getFirst(), Schrift.NORMAL, GROESSE_TEXT))
        .isLessThanOrEqualTo(SATZSPIEGEL);
    assertThat(Druckbreite.punkte(zeilen.getFirst() + " ii", Schrift.NORMAL, GROESSE_TEXT))
        .isGreaterThan(SATZSPIEGEL);
  }

  @Test
  void umbrochen_givenTwoWordsFillingTheWidthExactly_thenTheyStayOnOneLine() {
    // When
    final List<String> zeilen =
        Zeilenumbruch.umbrochen("W W", W_FETT + LEERZEICHEN + W_FETT, Schrift.FETT, EINHEIT);

    // Then
    assertThat(zeilen).containsExactly("W W");
  }

  @Test
  void umbrochen_givenTwoWordsOnePointTooWide_thenTheSecondOneBreaks() {
    // When
    final List<String> zeilen =
        Zeilenumbruch.umbrochen("W W", W_FETT + LEERZEICHEN + W_FETT - 1, Schrift.FETT, EINHEIT);

    // Then
    assertThat(zeilen).containsExactly("W", "W");
  }

  @Test
  void umbrochen_givenAWordFillingTheWidthExactly_thenItStaysWhole() {
    // When
    final List<String> zeilen = Zeilenumbruch.umbrochen("WW", 2 * W_FETT, Schrift.FETT, EINHEIT);

    // Then
    assertThat(zeilen).containsExactly("WW");
  }

  @Test
  void umbrochen_givenAWordOnePointTooWide_thenItIsSeparatedHard() {
    // When
    final List<String> zeilen =
        Zeilenumbruch.umbrochen("WWW W", 2 * W_FETT - 1, Schrift.FETT, EINHEIT);

    // Then — ein Stueck je Zeichen; das letzte Wort schliesst nicht an das letzte Stueck an.
    assertThat(zeilen).containsExactly("W", "W", "W", "W");
  }

  @Test
  void umbrochen_givenAWordAfterAHardSeparatedOne_thenItJoinsTheLastPieceIfItFits() {
    // When
    final List<String> zeilen =
        Zeilenumbruch.umbrochen("WWW W", 3 * W_FETT - 1, Schrift.FETT, EINHEIT);

    // Then — „WW“ und „W W“: Das Wort nach der Trennung haengt am Rest des getrennten.
    assertThat(zeilen).containsExactly("WW", "W W");
  }

  @Test
  void umbrochen_givenALongWord_thenEveryPieceStartsWithAnEmptyLine() {
    // When
    final List<String> zeilen = Zeilenumbruch.umbrochen("WWWWW", 2 * W_FETT, Schrift.FETT, EINHEIT);

    // Then — jedes Stueck misst von vorn, nicht ab dem Ende des vorigen.
    assertThat(zeilen).containsExactly("WW", "WW", "W");
  }

  @Test
  void umbrochen_givenTwoSpacesBetweenWords_thenOneSpaceRemains() {
    // When / Then — wie bisher: Ein leeres Wort setzt nichts.
    assertThat(Zeilenumbruch.umbrochen("W  W", SATZSPIEGEL, Schrift.FETT, GROESSE_TEXT))
        .containsExactly("W W");
  }

  @Test
  void umbrochen_givenACharacterWiderThanTheLine_thenItStandsAloneOnItsLine() {
    // When
    final List<String> zeilen = Zeilenumbruch.umbrochen("WW", 1, Schrift.FETT, EINHEIT);

    // Then — mindestens ein Zeichen je Stueck, sonst kaeme der Umbruch nie zum Ende.
    assertThat(zeilen).containsExactly("W", "W");
  }

  @Test
  void umbrochen_givenACharacterWiderThanTheLineAfterAWord_thenNoLineEndsWithASpace() {
    // Given — „i“ und Leerzeichen passen in 600 Punkte, das „W“ mit seinen 944 allein schon nicht.

    // When
    final List<String> zeilen = Zeilenumbruch.umbrochen("i W", 600, Schrift.NORMAL, EINHEIT);

    // Then
    assertThat(zeilen).containsExactly("i", "W");
  }

  @Test
  void umbrochen_givenCharactersOutsideTheBelegsVorrat_thenTheyAreMeasuredAsQuestionMarks() {
    // Given — zwei Emoji; der Drucker setzt fuer jedes ein Fragezeichen.
    final String text = "😀😀";
    final int fragezeichen = (int) Math.round(Druckbreite.punkte("?", Schrift.FETT, EINHEIT));

    // When
    final List<String> passend =
        Zeilenumbruch.umbrochen(text, 2 * fragezeichen, Schrift.FETT, EINHEIT);
    final List<String> zuSchmal =
        Zeilenumbruch.umbrochen(text, 2 * fragezeichen - 1, Schrift.FETT, EINHEIT);

    // Then — getrennt wird zwischen den Zeichen, nie mitten in einem.
    assertThat(passend).containsExactly(text);
    assertThat(zuSchmal).containsExactly("😀", "😀");
  }

  @Test
  void umbrochen_givenAnEmptyText_thenOneEmptyLine() {
    // When / Then
    assertThat(Zeilenumbruch.umbrochen("", SATZSPIEGEL, Schrift.NORMAL, GROESSE_TEXT))
        .containsExactly("");
  }

  @Test
  void inAbsaetzen_givenWideCharactersInBold_thenEveryParagraphBreaksByTheBoldWidths() {
    // Given
    final String text = "W".repeat(71) + "\n\n" + "W".repeat(10);

    // When
    final List<String> zeilen =
        Zeilenumbruch.inAbsaetzen(text, SATZSPIEGEL, Schrift.FETT, GROESSE_TEXT);

    // Then
    assertThat(zeilen).hasSize(4).contains("", "W".repeat(10));
    assertThat(zeilen)
        .allSatisfy(
            zeile ->
                assertThat(Druckbreite.punkte(zeile, Schrift.FETT, GROESSE_TEXT))
                    .isLessThanOrEqualTo(SATZSPIEGEL));
  }
}
