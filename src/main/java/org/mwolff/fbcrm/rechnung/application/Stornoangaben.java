package org.mwolff.fbcrm.rechnung.application;

import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;

/**
 * Was eine Rechnung ueber ihr Storno sagt: den Grund und den Verweis auf die andere Seite (Plan
 * #514, E10, E11; #509, Kriterien 9 bis 11).
 *
 * <p>Der Verweis steht im Bestand nur an der Stornorechnung ({@link Rechnung#stornoZuId()}); die
 * Lesesicht fuehrt ihn in beide Richtungen. An der stornierten Rechnung steht {@code
 * stornorechnung}, an der Stornorechnung {@code ursprung} — nie beide. <b>Der Grund kommt an beiden
 * Seiten aus der Ursprungsrechnung</b>, denn nur dort ist er gespeichert.
 *
 * <p>Eine Stelle fuer Seite und Liste: Beide zeigen dasselbe, und eine zweite Regel liefe beim
 * ersten Nachziehen auseinander.
 *
 * @param grund der freiwillige Grund des Stornos, oder {@code null}
 * @param stornorechnung an der stornierten Rechnung der Verweis auf ihre Stornorechnung, sonst
 *     {@code null}
 * @param ursprung an der Stornorechnung der Verweis auf die Rechnung, die sie aufhebt, sonst {@code
 *     null}
 */
public record Stornoangaben(
    @Nullable String grund,
    @Nullable Rechnungsverweis stornorechnung,
    @Nullable Rechnungsverweis ursprung) {

  /** Eine Rechnung ohne Storno: kein Grund, kein Verweis. */
  public static final Stornoangaben KEINE = new Stornoangaben(null, null, null);

  /**
   * Die Angaben einer Rechnung zu ihrem Storno.
   *
   * @param rechnung die Rechnung, deren Angaben gefragt sind
   * @param gegenstueck an der stornierten Rechnung ihre Stornorechnung, an der Stornorechnung ihr
   *     Ursprung, sonst {@code null}
   */
  static Stornoangaben fuer(final Rechnung rechnung, final @Nullable Rechnung gegenstueck) {
    if (gegenstueck == null) {
      return new Stornoangaben(rechnung.stornoGrund(), null, null);
    }
    if (rechnung.zustand() == Rechnungszustand.STORNORECHNUNG) {
      return new Stornoangaben(gegenstueck.stornoGrund(), null, Rechnungsverweis.auf(gegenstueck));
    }
    return new Stornoangaben(rechnung.stornoGrund(), Rechnungsverweis.auf(gegenstueck), null);
  }
}
