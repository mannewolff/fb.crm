package org.mwolff.fbcrm.wiedervorlage.web;

import java.util.List;
import org.mwolff.fbcrm.wiedervorlage.application.FaelligeWiedervorlage;

/**
 * Die faelligen Wiedervorlagen fuer die Karte der Startseite (Plan #568, E7; fachliche Quelle #502,
 * Kriterien 6 und 8).
 *
 * <p>Ein Objekt mit einer Liste und kein nacktes Array, wie beim Verlauf. Die Reihenfolge ist die
 * des Anwendungsfalls, die aelteste zuerst; eine leere Liste heisst „nichts faellig".
 *
 * @param wiedervorlagen die faelligen Wiedervorlagen, die aelteste zuerst
 */
public record FaelligeWiedervorlagenResponse(List<FaelligeWiedervorlageResponse> wiedervorlagen) {

  /** Die Sicht der Oberflaeche auf die faelligen Wiedervorlagen. */
  static FaelligeWiedervorlagenResponse of(final List<FaelligeWiedervorlage> faellige) {
    return new FaelligeWiedervorlagenResponse(
        faellige.stream().map(FaelligeWiedervorlageResponse::of).toList());
  }
}
