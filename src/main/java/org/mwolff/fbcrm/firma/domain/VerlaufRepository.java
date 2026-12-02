package org.mwolff.fbcrm.firma.domain;

import java.util.List;
import java.util.Optional;

/**
 * Port auf den Bestand des Verlaufs an der Firma; die Umsetzung liegt in {@code
 * firma.infrastructure} (Plan #527).
 *
 * <p>Jeder Eintrag traegt seine eigene Kennung und wird einzeln angelegt, geaendert und geloescht.
 * Geloescht wird mit Kennzeichen (E4): {@link #save(Verlaufseintrag)} schreibt es wie jede andere
 * Aenderung. Die Liste laesst gekennzeichnete Eintraege aus; {@link #findById} liefert sie dagegen
 * mit, damit der Anwendungsfall Urheber und Zeitpunkt der Loeschung nennen kann.
 */
public interface VerlaufRepository {

  /**
   * Alle nicht geloeschten Eintraege einer Firma (E4).
   *
   * <p>Ohne zugesagte Reihenfolge, wie bei den Kommentaren am Angebot: Welche Ordnung die Ansicht
   * zeigt, entscheidet die Anwendungsschicht.
   *
   * @param firmaId Kennung der Firma
   */
  List<Verlaufseintrag> findByFirma(long firmaId);

  /**
   * Der Eintrag zu einer technischen Id, oder leer — auch ein geloeschter, samt Kennzeichen.
   *
   * <p>Ob er zu der Firma gehoert, nach der gefragt wurde, prueft der Anwendungsfall — der Port
   * kennt nur die Kennung.
   */
  Optional<Verlaufseintrag> findById(long id);

  /**
   * Legt den Eintrag an oder schreibt ihn fort und liefert ihn mit gesetzter Id und dem neuen Stand
   * zurueck (E5).
   *
   * <p>Beruht der Eintrag auf einem Stand, den die Zeile nicht mehr traegt, scheitert das
   * Schreiben, statt still zu ueberschreiben.
   */
  Verlaufseintrag save(Verlaufseintrag eintrag);
}
