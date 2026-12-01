package org.mwolff.fbcrm.rechnung.web;

import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Der Rumpf des Stornos einer Rechnung (Plan #514, E11; #509, Kriterien 2 und 11).
 *
 * <p>Wie beim Storno eines Angebots ({@code AngebotStornoRequest}): Der Grund ist freiwillig, ein
 * fehlendes Feld, {@code null} und ein ganz fehlender Rumpf heissen „ohne Grund". {@code @Size}
 * misst den <b>eingereichten</b> Text; die Domaene speichert ihn getrimmt.
 *
 * @param grund warum storniert wird, oder {@code null}
 */
public record RechnungStornoRequest(@Size(max = 2000) @Nullable String grund) {}
