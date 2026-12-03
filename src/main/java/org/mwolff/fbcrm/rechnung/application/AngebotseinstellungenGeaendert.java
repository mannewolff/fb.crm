package org.mwolff.fbcrm.rechnung.application;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.rechnung.domain.Zeilenstand;

/**
 * Die Einstellungen zur Angebotsnummer wurden seit dem Oeffnen geaendert, und das Speichern beruht
 * auf dem alten Stand (fachliche Quelle #504, Kriterium 16; Plan #578, E14).
 *
 * <p>Wie {@link RechnungseinstellungenGeaendert}: 409 mit der Erweiterung {@code konflikt} legt
 * {@link Bearbeitungskonflikt} fest. Ein eigener Typ, weil beide Einstellungen einen eigenen
 * Bearbeitungsstand haben (Kriterium 17).
 */
public final class AngebotseinstellungenGeaendert extends Bearbeitungskonflikt {

  /**
   * Der Konflikt mit allem, was die Meldung nennt.
   *
   * @param urheberKonto wer zuletzt geaendert hat, oder {@code null}, wenn die Zeile es nicht weiss
   * @param handelndesKonto wer gerade abgewiesen wird
   * @param zeitpunkt wann zuletzt geaendert wurde
   */
  public AngebotseinstellungenGeaendert(
      final @Nullable Long urheberKonto, final long handelndesKonto, final Instant zeitpunkt) {
    super(Art.VERALTET, urheberKonto, handelndesKonto, zeitpunkt);
  }

  /**
   * Weist das Speichern ab, wenn die Zeile einen anderen Stand traegt als den vorgelegten.
   *
   * @param stand der Stand der Zeile
   * @param version der vorgelegte Stand aus {@code If-Match}
   * @param konto Kennung des handelnden Kontos
   * @throws AngebotseinstellungenGeaendert wenn die Zeile inzwischen einen anderen Stand hat
   */
  static void pruefe(final Zeilenstand stand, final long version, final long konto) {
    Bearbeitungskonflikt.pruefe(
        version,
        stand.version(),
        () -> new AngebotseinstellungenGeaendert(stand.geaendertVon(), konto, stand.geaendertAm()));
  }
}
