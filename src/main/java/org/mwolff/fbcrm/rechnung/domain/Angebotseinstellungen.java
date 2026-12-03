package org.mwolff.fbcrm.rechnung.domain;

/**
 * Die Einstellungen, mit denen eine Angebotsnummer entsteht (fachliche Quelle #504, Kriterien 16
 * und 17; Plan #578, E4).
 *
 * <p>Gebaut wie {@link Rechnungseinstellungen}: genau ein Satz je Instanz, an einer festen Zeile
 * der Tabelle {@code angebot_einstellungen} und getrennt von den Einstellungen der Rechnung. Die
 * naechste laufende Nummer steht nicht hier, sondern im {@link Angebotsnummernkreis}, der je
 * Zaehlerjahr zaehlt; Version und Urheber der Zeile traegt der {@link Zeilenstand}.
 *
 * <p>Das Muster folgt denselben Regeln wie das der Rechnungsnummer (Kriterium 16) — darum ist es
 * dasselbe Wertobjekt {@link Nummernmuster}.
 *
 * @param nummerMuster Schreibweise der Angebotsnummer
 */
public record Angebotseinstellungen(Nummernmuster nummerMuster) {}
