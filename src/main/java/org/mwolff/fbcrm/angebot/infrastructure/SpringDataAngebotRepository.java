package org.mwolff.fbcrm.angebot.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring-Data-Zugriff auf {@code angebot}.
 *
 * <p>Gelesen wird ein Angebot ueber seine Kennung, ueber seine Firma oder ueber seinen Status,
 * geschrieben als Ganzes — bis auf die Angebotsnummer, die allein {@link #vergibNummer(long,
 * String)} schreibt (Plan #578, E3). Jede Abfrage bindet ihre Werte als Parameter und setzt nichts
 * zusammen (CLAUDE-security.md).
 */
interface SpringDataAngebotRepository extends JpaRepository<AngebotEntity, Long> {

  /**
   * Die Angebote einer Firma — die Abfrage trifft {@code angebot_firma_idx}.
   *
   * <p>Ohne {@code order by}: In welcher Reihenfolge die Ansicht sie zeigt, entscheidet Kriterium
   * 20 und damit die Anwendungsschicht (E25).
   *
   * @param firmaId Kennung der Firma
   */
  @Query("select a from AngebotEntity a where a.firmaId = :firmaId")
  List<AngebotEntity> findByFirma(@Param("firmaId") long firmaId);

  /**
   * Die Angebote in einem Status, fuer die Uebersicht mit Filter (Kriterium 8).
   *
   * <p>Ohne {@code order by} aus demselben Grund wie {@link #findByFirma(long)}.
   *
   * @param status der gesuchte Status
   */
  @Query("select a from AngebotEntity a where a.status = :status")
  List<AngebotEntity> findByStatus(@Param("status") Angebotsstatus status);

  /**
   * Sperrt die Zeile des Angebots und liest sie.
   *
   * <p>{@link LockModeType#PESSIMISTIC_WRITE} laesst Hibernate {@code SELECT … FOR UPDATE}
   * erzeugen: Die Zeile bleibt bis zum Ende der Transaktion des Aufrufers gesperrt. Dieselbe
   * Schreibweise wie an der Rechnung ({@code SpringDataRechnungRepository}).
   *
   * @param id Kennung des Angebots
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from AngebotEntity a where a.id = :id")
  Optional<AngebotEntity> sperreUndLies(@Param("id") long id);

  /**
   * Vergibt dem Angebot seine Nummer, sofern es noch keine traegt (Plan #578, E3).
   *
   * <p>Ein natives {@code UPDATE} allein auf {@code nummer}: {@code version}, {@code updated_at}
   * und {@code geaendert_von} bleiben, wie sie sind — die Nummer zaehlt nicht zu dem Stand, den der
   * Schutz aus #411 prueft (#504, Kriterium 19). Die Bedingung {@code nummer IS NULL} haelt, dass
   * ein Angebot seine Nummer behaelt (Kriterium 6): Traegt es schon eine, aendert der Aufruf
   * nichts. {@code clearAutomatically}, damit ein spaeteres Lesen im selben Zug die Nummer sieht
   * und nicht die zuvor geladene Zeile.
   *
   * @param id Kennung des Angebots
   * @param nummer die zu vergebende Angebotsnummer
   * @return die Zahl der geaenderten Zeilen — 1, wenn die Nummer vergeben wurde, sonst 0
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value = "UPDATE angebot SET nummer = :nummer WHERE id = :id AND nummer IS NULL",
      nativeQuery = true)
  int vergibNummer(@Param("id") long id, @Param("nummer") String nummer);

  /**
   * Ob ein Angebot diese Nummer schon traegt (Plan #578, E2).
   *
   * <p>Verglichen wird ueber {@code lower(…)} wie im eindeutigen Index {@code
   * angebot_nummer_lower_key}: „AN-1" und „an-1" sind dieselbe Nummer — wie bei der Rechnung.
   *
   * @param nummer die zu pruefende Angebotsnummer
   */
  @Query(
      """
      select count(a) > 0 from AngebotEntity a
      where lower(a.nummer) = lower(:nummer)
      """)
  boolean nummerVergeben(@Param("nummer") String nummer);
}
