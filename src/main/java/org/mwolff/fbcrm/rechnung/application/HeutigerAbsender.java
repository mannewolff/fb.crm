package org.mwolff.fbcrm.rechnung.application;

import java.util.Objects;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;

/**
 * Der Absender eines Belegs aus den eigenen Angaben, wie sie heute gelten (Plan #597, E7).
 *
 * <p>Eine Stelle fuer das Stellen der Rechnung, das Angebotsdokument und die Zahlungserinnerung —
 * die Umformung stand zuvor privat im Anwendungsfall des Stellens und wird hier geteilt statt
 * abgeschrieben.
 */
final class HeutigerAbsender {

  private HeutigerAbsender() {}

  /**
   * Der Absender aus den eigenen Angaben.
   *
   * <p>Der Name ist an den eigenen Angaben {@code @Nullable}, weil sie nach und nach entstehen; auf
   * einem Beleg steht er fest. Dass er da ist, prueft der Aufrufer unmittelbar davor — beim Stellen
   * {@link Belegpflichtangaben#pruefe}, bei der Zahlungserinnerung {@link
   * Belegpflichtangaben#pruefeFuerErinnerung}, beim Angebotsdokument Angebotspflichtangaben (Plan
   * #578, E12).
   *
   * @param eigene die eigenen Angaben, wie sie jetzt gelten
   * @return der Absender, wie er auf dem Beleg steht
   * @throws NullPointerException wenn der Name fehlt
   */
  static Belegabsender aus(final EigeneAngaben eigene) {
    return new Belegabsender(
        Objects.requireNonNull(eigene.name()),
        eigene.berufsbezeichnung(),
        eigene.anschrift(),
        eigene.email(),
        eigene.telefon(),
        eigene.steuernummer(),
        eigene.umsatzsteuerId(),
        // Die Bankzeile entsteht aus den Feldern; der alte Freitext bleibt alten Rechnungen (E16).
        null,
        eigene.webadresse(),
        eigene.iban(),
        eigene.bic(),
        eigene.kontoinhaber());
  }
}
