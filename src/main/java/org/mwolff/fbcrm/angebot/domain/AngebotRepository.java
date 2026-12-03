package org.mwolff.fbcrm.angebot.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Port auf den Bestand der Angebote; die Umsetzung liegt in {@code angebot.infrastructure}.
 *
 * <p>Das Angebot ist mit seinen Positionen <b>eine</b> Einheit: Gelesen wird es mit ihnen in ihrer
 * Reihenfolge, geschrieben wird es mit der vollstaendigen Liste, und die Plaetze vergibt der
 * Adapter lueckenlos ab 1 aus der Reihenfolge der Liste (E24). Einzelne Positionen anzulegen, zu
 * aendern oder zu verschieben gibt es deshalb nicht.
 */
public interface AngebotRepository {

  /** Das Angebot zu einer technischen Id samt seinen Positionen, oder leer. */
  Optional<Angebot> findById(long id);

  /**
   * Das Angebot zu einer technischen Id samt seinen Positionen, mit <b>Sperre</b> auf seiner Zeile,
   * oder leer.
   *
   * <p>Fuer das Stellen einer Rechnung, das das Angebot im selben Zug auf „abgerechnet"
   * fortschreibt (Plan #415, E10): Die Sperre haelt bis zum Ende der Transaktion des Aufrufers, und
   * kein anderer Schritt schreibt das Angebot zwischen Lesen und Fortschreiben. Ohne sie wiese der
   * Zaehler der Zeile das Stellen ab, sobald jemand das Angebot inzwischen geaendert hat — dabei
   * ist das Angebot beim Stellen kein Grund fuer eine Abweisung (#411, Kriterium 5).
   *
   * <p>Nicht der Standardweg, aus demselben Grund wie an der Rechnung: Jedes Lesen zu sperren
   * machte aus jeder Ansicht einen Engpass.
   *
   * @param id Kennung des Angebots
   */
  Optional<Angebot> findByIdMitSperre(long id);

  /**
   * Alle Angebote einer Firma, jedes mit seinen Positionen.
   *
   * <p>Ohne zugesagte Reihenfolge: Welche Ordnung die Ansicht zeigt, entscheidet die
   * Anwendungsschicht — der Bestand liefert den Inhalt, nicht die Darstellung.
   *
   * @param firmaId Kennung der Firma
   */
  List<Angebot> findByFirma(long firmaId);

  /**
   * Alle Angebote, wahlweise nur die in einem Status, jedes mit seinen Positionen (Kriterium 8).
   *
   * <p>Ohne zugesagte Reihenfolge, aus demselben Grund wie {@link #findByFirma(long)}.
   *
   * @param status der gesuchte Status, oder leer fuer alle
   */
  List<Angebot> findAlle(Optional<Angebotsstatus> status);

  /**
   * Die Angebote zu mehreren Kennungen, jedes mit seinen Positionen, ohne zugesagte Reihenfolge;
   * unbekannte Kennungen fehlen einfach. Eine leere Menge fragt nichts.
   *
   * <p>Fuer Ansichten, die viele Angebote nur benennen, etwa die faelligen Wiedervorlagen der
   * Startseite (Plan #568, E15): ein Zug statt einer Anfrage je Zeile.
   *
   * @param ids die Kennungen
   */
  List<Angebot> findAllById(Collection<Long> ids);

  /**
   * Legt das Angebot an oder schreibt es fort und liefert es mit gesetzter Id zurueck.
   *
   * <p>Ein Loeschen gibt es nicht: Ein Angebot, aus dem nichts wird, bleibt liegen (Issue #127).
   */
  Angebot save(Angebot angebot);

  /**
   * Vergibt dem Angebot seine Angebotsnummer, sofern es noch keine traegt (Plan #578, E3).
   *
   * <p>Der einzige Weg, auf dem die Nummer in den Bestand kommt: {@link #save(Angebot)} schreibt
   * sie nicht. Das Vergeben aendert weder den Stand des Angebots noch Zeitpunkt und Urheber der
   * letzten Aenderung — eine offene Maske bleibt speicherbar (#504, Kriterium 19).
   *
   * @param id Kennung des Angebots
   * @param nummer die zu vergebende Angebotsnummer
   * @return {@code true}, wenn die Nummer vergeben wurde; {@code false}, wenn das Angebot schon
   *     eine traegt — dann bleibt sie (Kriterium 6)
   */
  boolean vergibNummer(long id, String nummer);

  /**
   * Ob ein Angebot diese Angebotsnummer schon traegt, ohne Ruecksicht auf Gross- und
   * Kleinschreibung (Plan #578, E2).
   *
   * @param nummer die zu pruefende Angebotsnummer
   */
  boolean nummerVergeben(String nummer);
}
