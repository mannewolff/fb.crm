package org.mwolff.fbcrm.wiedervorlage.web;

import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageMitNamen;

/**
 * Die Wiedervorlage an einem Angebot oder einer Firma, oder keine (Plan #568, E7; fachliche Quelle
 * #502, Kriterium 1).
 *
 * <p>Ein Objekt mit einem Feld und kein nackter Wert: {@code null} heisst „nichts vorgemerkt" und
 * steht ausdruecklich in der Antwort, statt dass ein leerer Rumpf es bedeuten muesste.
 *
 * @param wiedervorlage die Wiedervorlage, oder {@code null}, wenn keine gesetzt ist
 */
public record WiedervorlageLesenResponse(@Nullable WiedervorlageResponse wiedervorlage) {

  /** Die Sicht der Oberflaeche auf das Ergebnis des Lesens. */
  static WiedervorlageLesenResponse of(final Optional<WiedervorlageMitNamen> gelesen) {
    return new WiedervorlageLesenResponse(gelesen.map(WiedervorlageResponse::of).orElse(null));
  }
}
