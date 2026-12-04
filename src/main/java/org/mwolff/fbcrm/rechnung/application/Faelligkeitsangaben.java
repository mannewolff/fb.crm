package org.mwolff.fbcrm.rechnung.application;

import java.time.Clock;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.rechnung.domain.Faelligkeit;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;

/**
 * Was die Antworten zur Faelligkeit einer Rechnung tragen, fuer einen bestimmten Tag (Plan #587,
 * E1, E3, E9).
 *
 * <p>Die eine Stelle, an der aus der {@link Faelligkeit} und „heute" die drei Angaben werden — die
 * Seite der Rechnung und die Uebersicht lesen dieselben, die Oberflaeche rechnet nichts. Die Tage
 * stehen nur da, solange die Rechnung ueberfaellig ist.
 *
 * @param faelligAm der Tag der Faelligkeit, oder {@code null} bei Entwurf und Stornorechnung
 * @param ueberfaellig ob die Rechnung an diesem Tag ueberfaellig ist
 * @param tageUeberfaellig seit wie vielen Tagen, oder {@code null}, solange sie es nicht ist
 */
record Faelligkeitsangaben(
    @Nullable LocalDate faelligAm, boolean ueberfaellig, @Nullable Long tageUeberfaellig) {

  /**
   * Die Angaben zu heute nach deutscher Zeit an der Uhr der Anwendung ({@link
   * Geschaeftszone#heute(Clock)}).
   *
   * @param rechnung die Rechnung
   * @param clock die Uhr der Anwendung
   */
  static Faelligkeitsangaben fuer(final Rechnung rechnung, final Clock clock) {
    return fuer(rechnung, Geschaeftszone.heute(clock));
  }

  /**
   * Die Angaben zu einem gegebenen Tag — fuer die Liste, die „heute" einmal fuer alle Zeilen
   * bestimmt.
   *
   * @param rechnung die Rechnung
   * @param heute der heutige Tag nach deutscher Zeit
   */
  static Faelligkeitsangaben fuer(final Rechnung rechnung, final LocalDate heute) {
    final @Nullable Faelligkeit faelligkeit = Faelligkeit.von(rechnung);
    if (faelligkeit == null) {
      return new Faelligkeitsangaben(null, false, null);
    }
    final boolean ueberfaellig = faelligkeit.ueberfaellig(rechnung.zustand(), heute);
    return new Faelligkeitsangaben(
        faelligkeit.am(), ueberfaellig, ueberfaellig ? faelligkeit.tageUeberfaellig(heute) : null);
  }
}
