package org.mwolff.fbcrm.rechnung.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Zu der angefragten Kennung gibt es an dieser Rechnung keine Zahlungserinnerung (Plan #597, E13).
 *
 * <p>404 auch dann, wenn die Erinnerung zu einer anderen Rechnung gehoert: Die Kennung steht im
 * Pfad unter der Rechnung, und unter dieser Rechnung gibt es sie nicht.
 */
@ResponseStatus(code = HttpStatus.NOT_FOUND, reason = "Diese Zahlungserinnerung gibt es nicht.")
public final class ZahlungserinnerungNichtGefunden extends RuntimeException {}
