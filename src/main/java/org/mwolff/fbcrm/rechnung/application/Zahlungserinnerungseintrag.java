package org.mwolff.fbcrm.rechnung.application;

import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;

/**
 * Eine abgelegte Zahlungserinnerung samt dem Namen, unter dem ihr Dokument hinausgeht (Plan #597,
 * E4, E10).
 *
 * <p>Der Name haengt an der Nummer der Rechnung, die die Erinnerung selbst nicht kennt; darum
 * entsteht er hier, nach derselben Regel wie beim Herunterladen ({@link
 * Zahlungserinnerungsdokument#dateiname}). Liste und Dokument nennen so denselben Namen.
 *
 * @param erinnerung die abgelegte Erinnerung
 * @param dateiname der Name ihres Dokuments
 */
public record Zahlungserinnerungseintrag(Zahlungserinnerung erinnerung, String dateiname) {

  /**
   * Der Eintrag zu einer Erinnerung an der Rechnung mit dieser Nummer.
   *
   * @param erinnerung die abgelegte Erinnerung
   * @param rechnungsnummer die Nummer der Rechnung, an der sie haengt
   * @return die Erinnerung mit dem Namen ihres Dokuments
   */
  static Zahlungserinnerungseintrag von(
      final Zahlungserinnerung erinnerung, final String rechnungsnummer) {
    return new Zahlungserinnerungseintrag(
        erinnerung, Zahlungserinnerungsdokument.dateiname(rechnungsnummer, erinnerung.datum()));
  }
}
