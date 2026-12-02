package org.mwolff.fbcrm.wiedervorlage.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Die eingereichte Wiedervorlage — beim Setzen und beim Aendern derselbe Rumpf (Plan #568, E7, E11,
 * E12; fachliche Quelle #502, Kriterien 2 und 3).
 *
 * <p>{@code @NotNull} am Datum, ohne Grenze nach vorn oder hinten (E12). {@code @Size} misst die
 * <b>eingereichte</b> Notiz; den Rand schneidet das Fachobjekt ab, und dort wird auch ein
 * Zeilenumbruch abgewiesen (E11). Die Tabelle prueft die Grenze ein zweites Mal.
 *
 * <p>Kein Feld fuer den Traeger und keines fuer ein Konto: Der Traeger steht im Pfad, und wer
 * speichert, kommt aus der Sitzung, nicht aus dem Rumpf (Plan #414, A7).
 *
 * @param datum der Tag, an dem die Wiedervorlage faellig wird
 * @param notiz die Notiz, oder {@code null} ohne Notiz
 */
public record WiedervorlageRequest(
    @NotNull LocalDate datum, @Size(max = 200) @Nullable String notiz) {}
