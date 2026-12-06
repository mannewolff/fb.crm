package org.mwolff.fbcrm.rechnung.domain;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Port auf den Bestand der Zahlungserinnerungen; die Umsetzung liegt in {@code
 * rechnung.infrastructure} (Plan #597, E1, E13).
 *
 * <p><b>Nur Anlegen und Lesen</b> (E13; #511, Kriterium 9): Eine abgelegte Erinnerung laesst sich
 * weder aendern noch loeschen, darum fehlt jeder Weg dazu. Die Datenbank haelt sie zusaetzlich mit
 * {@code ON DELETE RESTRICT} an ihrer Rechnung.
 */
public interface ZahlungserinnerungRepository {

  /**
   * Legt eine neue Erinnerung ab.
   *
   * <p>Ein zweiter Eintrag mit derselben {@code anfrageId} scheitert an {@code UNIQUE} (E2) und
   * steigt als Ausnahme auf.
   *
   * @param erinnerung die Erinnerung ohne Kennung
   * @return die abgelegte Erinnerung mit gesetzter Kennung
   */
  Zahlungserinnerung lege(Zahlungserinnerung erinnerung);

  /**
   * Alle Erinnerungen einer Rechnung, die neueste zuerst (#511, Kriterium 8).
   *
   * @param rechnungId Kennung der Rechnung
   * @return die Erinnerungen, leer ohne Erinnerung
   */
  List<Zahlungserinnerung> findeZu(long rechnungId);

  /**
   * Die Erinnerung, die unter diesem Schluessel angefragt wurde, gleich an welcher Rechnung (E2).
   *
   * @param anfrageId der Schluessel der Anfrage
   * @return die Erinnerung, oder leer
   */
  Optional<Zahlungserinnerung> findeZuAnfrage(UUID anfrageId);

  /**
   * Eine Erinnerung, nur wenn sie an dieser Rechnung haengt.
   *
   * @param rechnungId Kennung der Rechnung
   * @param erinnerungId Kennung der Erinnerung
   * @return die Erinnerung, oder leer — auch wenn sie zu einer anderen Rechnung gehoert
   */
  Optional<Zahlungserinnerung> findeEine(long rechnungId, long erinnerungId);

  /**
   * Der Zeitpunkt der letzten Erinnerung je Rechnung, in einer Abfrage (E11).
   *
   * @return je Rechnung mit mindestens einer Erinnerung der juengste Zeitpunkt des Erzeugens
   */
  Map<Long, Instant> letzteJeRechnung();
}
