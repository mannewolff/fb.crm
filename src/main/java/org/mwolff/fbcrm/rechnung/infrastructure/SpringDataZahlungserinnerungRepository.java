package org.mwolff.fbcrm.rechnung.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring-Data-Zugriff auf {@code rechnung_zahlungserinnerung} (Plan #597, E1, E11).
 *
 * <p>Jede Abfrage bindet ihre Werte als Parameter und setzt nichts zusammen (CLAUDE-security.md).
 * Die Liste je Rechnung und die letzte je Rechnung laufen entlang des Index {@code
 * rechnung_zahlungserinnerung_rechnung_idx}.
 */
interface SpringDataZahlungserinnerungRepository
    extends JpaRepository<ZahlungserinnerungEntity, Long> {

  /**
   * Die Erinnerungen einer Rechnung, die neueste zuerst.
   *
   * <p>Bei gleichem Zeitpunkt entscheidet die Kennung, damit die Reihenfolge feststeht.
   *
   * @param rechnungId Kennung der Rechnung
   */
  @Query(
      """
      select z from ZahlungserinnerungEntity z
      where z.rechnungId = :rechnungId
      order by z.erstelltAm desc, z.id desc
      """)
  List<ZahlungserinnerungEntity> findeZu(@Param("rechnungId") long rechnungId);

  /**
   * Die Erinnerung zu einem Schluessel der Anfrage.
   *
   * @param anfrageId der Schluessel der Anfrage
   */
  Optional<ZahlungserinnerungEntity> findByAnfrageId(UUID anfrageId);

  /**
   * Eine Erinnerung, nur an dieser Rechnung.
   *
   * @param id Kennung der Erinnerung
   * @param rechnungId Kennung der Rechnung
   */
  Optional<ZahlungserinnerungEntity> findByIdAndRechnungId(long id, long rechnungId);

  /** Der juengste Zeitpunkt je Rechnung — eine Abfrage ueber alle Rechnungen (E11). */
  @Query(
      """
      select z.rechnungId as rechnungId, max(z.erstelltAm) as letzteAm
      from ZahlungserinnerungEntity z
      group by z.rechnungId
      """)
  List<LetzteJeRechnung> letzteJeRechnung();

  /** Eine Zeile der Gruppierung: eine Rechnung und der Zeitpunkt ihrer letzten Erinnerung. */
  interface LetzteJeRechnung {

    /** Kennung der Rechnung. */
    long getRechnungId();

    /** Zeitpunkt der letzten Erinnerung. */
    Instant getLetzteAm();
  }
}
