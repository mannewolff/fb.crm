/**
 * Die Anwendungsschicht der Wiedervorlage (Plan #568).
 *
 * <p>Hier liegen die fachlichen Ausnahmen mit ihrem Statuscode: {@code @ResponseStatus} ist eine
 * Spring-Annotation, die das Domaenenmodell nicht tragen darf, auch wenn die Domaene die Ausnahme
 * wirft (CLAUDE-java.md §6.1). Der Anwendungsfall folgt mit seinem eigenen Paket.
 */
@NullMarked
package org.mwolff.fbcrm.wiedervorlage.application;

import org.jspecify.annotations.NullMarked;
