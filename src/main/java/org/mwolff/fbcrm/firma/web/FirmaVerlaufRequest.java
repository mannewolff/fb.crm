package org.mwolff.fbcrm.firma.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Der eingereichte Eintrag im Verlauf — beim Schreiben und beim Aendern derselbe Rumpf (Plan #527,
 * E10; fachliche Quelle #500, Kriterien 2, 4 und 7).
 *
 * <p>{@code @NotBlank} weist einen leeren Text und einen Text aus Leerraum ab, {@code @Size} misst
 * den <b>eingereichten</b> Text (E14, wie bei den Kommentaren am Angebot); den Rand schneidet der
 * Anwendungsfall ab, und die Tabelle prueft die Grenze ein zweites Mal am gespeicherten Text.
 *
 * <p>Kein Feld fuer die Firma und keines fuer einen Verfasser: Die Firma steht im Pfad, und der
 * Verfasser kommt aus der Sitzung, nicht aus dem Rumpf (Plan #414, A7).
 *
 * @param text der Text des Eintrags
 * @param ansprechpartnerId Kennung des genannten Ansprechpartners, oder {@code null} ohne Angabe
 */
public record FirmaVerlaufRequest(
    @NotBlank @Size(max = 2000) String text, @Nullable Long ansprechpartnerId) {}
