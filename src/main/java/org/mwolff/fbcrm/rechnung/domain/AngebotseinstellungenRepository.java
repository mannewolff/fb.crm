package org.mwolff.fbcrm.rechnung.domain;

import java.time.Instant;

/**
 * Port auf den Bestand der Einstellungen zur Angebotsnummer; die Umsetzung liegt in {@code
 * rechnung.infrastructure}.
 *
 * <p>Wie bei {@link RechnungseinstellungenRepository} ohne {@code Optional}: Die Migration {@code
 * V45__angebotsdokument.sql} legt die eine Zeile mit der Vorgabe {@code AN-{JJJJ}-{NNNN}} an.
 */
public interface AngebotseinstellungenRepository {

  /** Die Einstellungen; auf einer frischen Instanz die Vorgabe der Migration. */
  Angebotseinstellungen lies();

  /** Der Stand der Zeile: Version, Urheber und Zeitpunkt der letzten Aenderung. */
  Zeilenstand stand();

  /**
   * Sperrt die eine Zeile bis zum Ende der Transaktion des Aufrufers und nennt ihren Stand.
   *
   * <p>Die gemeinsame Sperre von Einstellungen und Nummernvergabe (Issue #621): Wer eine
   * Angebotsnummer zieht, und wer den Zaehler von Hand setzt, nimmt zuerst diese Sperre und erst
   * danach die der Jahreszeile im {@link Angebotsnummernkreis}. So prueft das Speichern der
   * Einstellungen erst, wenn eine laufende Vergabe festgeschrieben ist, und sieht deren Nummer.
   * Danach gelesene Werte ({@link #lies()}, {@link #stand()}) sind die der gesperrten Zeile.
   *
   * @return der Stand der gesperrten Zeile
   */
  Zeilenstand sperre();

  /**
   * Schreibt die Einstellungen fort, nur wenn die Zeile noch den Stand {@code version} traegt.
   *
   * @param einstellungen die neuen Einstellungen, bereits geprueft
   * @param geaendertAm Zeitpunkt der Aenderung
   * @param version der Stand, auf dem die Aenderung beruht
   * @param konto Kennung des handelnden Kontos
   * @return der neue Stand der Zeile
   */
  Zeilenstand speichere(
      Angebotseinstellungen einstellungen, Instant geaendertAm, long version, long konto);
}
