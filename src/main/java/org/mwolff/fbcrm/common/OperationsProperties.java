package org.mwolff.fbcrm.common;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Der Betriebsschalter der Anwendung, gelesen aus {@code fbcrm.dev-mode}.
 *
 * <p>Der Default ist {@code false} und damit der strengere der beiden Faelle. Wer den
 * Entwicklungsmodus will, sagt es ausdruecklich — {@code docker-compose.yml} Z. 39 tut das, das
 * Produktions-Overlay setzt den Wert fest auf {@code false}. Ein Default von {@code true} liesse
 * eine Instanz ohne gesetzte Variable mit den unsicheren Vorgaben laufen; welche Folgen das haette,
 * steht in {@code config.StartupValidator}.
 *
 * <p>Gelesen wird er an zwei Stellen: von {@code config.StartupValidator} beim Start und von {@code
 * auth.application.RequestLoginCodeUseCase}, der einen Einmalcode nur im Entwicklungsbetrieb ins
 * Protokoll schreibt (Issue #617). Darum liegt er in {@code common} und nicht in {@code config}:
 * {@code config} haengt an {@code auth}, und {@code auth} darf nicht zurueck.
 *
 * @param devMode ob die Anwendung im Entwicklungsbetrieb laeuft (E27)
 */
@ConfigurationProperties(prefix = "fbcrm")
@Validated
public record OperationsProperties(@DefaultValue("false") boolean devMode) {}
