package org.mwolff.fbcrm.rechnung.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der Schluessel einer Anfrage gehoert schon zu einer Zahlungserinnerung einer anderen Rechnung
 * (Plan #597, E2).
 *
 * <p>409: Derselbe Schluessel darf nur die Wiederholung derselben Absicht kennzeichnen; an einer
 * anderen Rechnung waere er ein Widerspruch, den die Seite mit der Meldung des Servers zeigt.
 */
@ResponseStatus(
    code = HttpStatus.CONFLICT,
    reason = "Diese Anfrage gehört zu einer anderen Rechnung.")
public final class AnfrageGehoertZuAndererRechnung extends RuntimeException {}
