package org.mwolff.fbcrm.wiedervorlage.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring-Data-Zugriff auf {@code wiedervorlage} (Plan #568).
 *
 * <p>Je Traeger gibt es hoechstens eine Zeile (E2); die Suche trifft die Indizes der beiden {@code
 * UNIQUE}-Regeln. Die Abfrage nach Datum trifft {@code wiedervorlage_datum_idx}. Ein {@code order
 * by} steht bewusst nicht darin: Die Reihenfolge der Startseite setzt die Anwendungsschicht. Alle
 * Werte gehen als gebundene Parameter in die Abfragen.
 */
interface SpringDataWiedervorlageRepository extends JpaRepository<WiedervorlageEntity, Long> {

  /**
   * Die Zeile eines Angebots, auch eine erledigte.
   *
   * @param angebotId Kennung des Angebots
   */
  @Query("select w from WiedervorlageEntity w where w.angebotId = :angebotId")
  Optional<WiedervorlageEntity> findByAngebot(@Param("angebotId") long angebotId);

  /**
   * Die Zeile einer Firma, auch eine erledigte.
   *
   * @param firmaId Kennung der Firma
   */
  @Query("select w from WiedervorlageEntity w where w.firmaId = :firmaId")
  Optional<WiedervorlageEntity> findByFirma(@Param("firmaId") long firmaId);

  /**
   * Alle Zeilen mit Datum bis einschliesslich {@code bis}, auch erledigte.
   *
   * @param bis der letzte Tag
   */
  @Query("select w from WiedervorlageEntity w where w.datum <= :bis")
  List<WiedervorlageEntity> findDatumBis(@Param("bis") LocalDate bis);
}
