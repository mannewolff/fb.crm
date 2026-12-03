package org.mwolff.fbcrm.rechnung.application;

import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;

/**
 * Was der Bereich „Angebot" unter Administration auf einmal zeigt: Muster, naechste laufende Nummer
 * und den Stand der Zeile (fachliche Quelle #504, Kriterium 16; Plan #578, E14).
 *
 * <p>Wie {@link RechnungseinstellungenMitNummer}: Die Nummer ist die des Zaehlerjahrs zum
 * gespeicherten Muster im laufenden Jahr der Geschaeftszone; die Version ist die der Zeile der
 * Einstellungen, der Zaehler ist durch sie mit geschuetzt.
 *
 * @param einstellungen die gespeicherten Einstellungen
 * @param naechsteNummer der Stand des zugehoerigen Zaehlers, ab 1
 * @param version der Stand der Einstellungen, wie ihn {@code If-Match} vorlegt
 */
public record AngebotseinstellungenMitNummer(
    Angebotseinstellungen einstellungen, int naechsteNummer, long version) {}
