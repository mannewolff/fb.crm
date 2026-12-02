package org.mwolff.fbcrm.wiedervorlage.web;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageMitNamen;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Eine Wiedervorlage, wie die Seite eines Angebots oder einer Firma sie zeigt (Plan #568, E7, E10;
 * fachliche Quelle #502, Kriterien 1, 4 und 16).
 *
 * <p>Wer zuletzt gespeichert hat, steht mit dem <b>aktuellen</b> Namen darin, nicht als Kennung.
 * Der Vermerk des Erledigens steht in keiner Antwort (Kriterium 14).
 *
 * @param datum der Tag, an dem sie faellig wird
 * @param notiz die Notiz, oder {@code null} ohne Notiz
 * @param gespeichertVon der aktuelle Anzeigename der Person, die zuletzt gesetzt oder geaendert hat
 * @param version der Stand der Wiedervorlage; die Ansicht legt ihn beim Aendern und Erledigen als
 *     {@code If-Match} wieder vor
 */
public record WiedervorlageResponse(
    LocalDate datum, @Nullable String notiz, String gespeichertVon, long version) {

  /** Die Sicht der Oberflaeche auf eine Wiedervorlage. */
  static WiedervorlageResponse of(final WiedervorlageMitNamen mitNamen) {
    final Wiedervorlage wiedervorlage = mitNamen.wiedervorlage();
    return new WiedervorlageResponse(
        wiedervorlage.datum(),
        wiedervorlage.notiz(),
        mitNamen.gespeichertVon(),
        wiedervorlage.version());
  }
}
