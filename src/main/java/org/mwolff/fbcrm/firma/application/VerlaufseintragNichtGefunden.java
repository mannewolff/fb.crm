package org.mwolff.fbcrm.firma.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Zu der angefragten Kennung gibt es an dieser Firma keinen Eintrag im Verlauf (Plan #527, E10).
 *
 * <p>Ein Eintrag einer <b>anderen</b> Firma fuehrt zur selben Antwort: Beide Kennungen stehen im
 * Pfad, und die angefragte Ressource ist der Eintrag unter dieser Firma — den gibt es dann nicht.
 * 404 und nicht 409, weil ein Konflikt verriete, dass die Kennung anderswo vergeben ist.
 */
@ResponseStatus(code = HttpStatus.NOT_FOUND, reason = "Diesen Eintrag gibt es nicht.")
public final class VerlaufseintragNichtGefunden extends RuntimeException {}
