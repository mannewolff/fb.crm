package org.mwolff.fbcrm.rechnung.application;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Zu einer Rechnung, die nicht ueberfaellig ist, entsteht keine Zahlungserinnerung (#511, Kriterium
 * 1; Plan #597, E3).
 *
 * <p>409: Die Anfrage passt nicht zum Zustand der Rechnung, etwa weil sie noch nicht faellig, schon
 * bezahlt oder nachgetragen ist.
 */
@ResponseStatus(
    code = HttpStatus.CONFLICT,
    reason = "Für diese Rechnung entsteht keine Zahlungserinnerung, sie ist nicht überfällig.")
public final class RechnungNichtUeberfaellig extends RuntimeException {}
