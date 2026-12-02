/**
 * Die Anwendungsschicht der Wiedervorlage (Plan #568).
 *
 * <p>Hier liegen die fachlichen Ausnahmen mit ihrem Statuscode: {@code @ResponseStatus} ist eine
 * Spring-Annotation, die das Domaenenmodell nicht tragen darf, auch wenn die Domaene die Ausnahme
 * wirft (CLAUDE-java.md §6.1). Der Anwendungsfall {@code WiedervorlageUseCase} liest, setzt,
 * aendert und erledigt die Wiedervorlage am Angebot und an der Firma.
 */
@NullMarked
package org.mwolff.fbcrm.wiedervorlage.application;

import org.jspecify.annotations.NullMarked;
