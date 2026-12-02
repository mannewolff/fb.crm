package org.mwolff.fbcrm.wiedervorlage.application;

import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Eine Wiedervorlage mit dem aktuellen Namen der Person, die sie zuletzt gespeichert hat (Plan
 * #568, E10; fachliche Quelle #502, Kriterium 16).
 *
 * <p>Der Name steht nicht in der Zeile: Der Anwendungsfall holt ihn beim Lesen, damit nach einer
 * Umbenennung oder Stilllegung des Kontos der aktuelle Name erscheint.
 *
 * @param wiedervorlage die Wiedervorlage
 * @param gespeichertVon der aktuelle Anzeigename des Kontos aus {@code geaendertVon}
 */
public record WiedervorlageMitNamen(Wiedervorlage wiedervorlage, String gespeichertVon) {}
