package org.mwolff.fbcrm.firma.web;

import java.util.List;
import org.mwolff.fbcrm.firma.application.VerlaufseintragMitNamen;

/**
 * Der Verlauf einer Firma (Plan #527, E10; fachliche Quelle #500, Kriterien 1 und 6).
 *
 * <p>Ein Objekt mit einer Liste und kein nacktes Array, wie bei den Kommentaren am Angebot. Eine
 * leere Liste heisst „noch nichts festgehalten" (Kriterium 1).
 *
 * @param eintraege die Eintraege, neuester zuerst
 */
public record FirmaVerlaufResponse(List<FirmaVerlaufseintragResponse> eintraege) {

  /** Die Sicht der Oberflaeche auf den Verlauf einer Firma. */
  static FirmaVerlaufResponse of(final List<VerlaufseintragMitNamen> eintraege) {
    return new FirmaVerlaufResponse(
        eintraege.stream().map(FirmaVerlaufseintragResponse::of).toList());
  }
}
