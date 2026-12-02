package org.mwolff.fbcrm.firma.infrastructure;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring-Data-Zugriff auf {@code firma_verlauf} (Plan #527).
 *
 * <p>Gelesen wird je Firma — die Abfrage trifft damit {@code firma_verlauf_firma_idx}. Ein {@code
 * order by} steht bewusst nicht darin: Die Reihenfolge der Ansicht setzt die Anwendungsschicht, wie
 * bei den Kommentaren am Angebot. Die Kennung geht als gebundener Parameter in die Abfrage.
 */
interface SpringDataFirmaVerlaufRepository extends JpaRepository<FirmaVerlaufEntity, Long> {

  /**
   * Die nicht geloeschten Eintraege einer Firma, in keiner zugesagten Reihenfolge (E4).
   *
   * @param firmaId Kennung der Firma
   */
  @Query(
      """
      select v from FirmaVerlaufEntity v
      where v.firmaId = :firmaId
        and v.geloeschtAm is null
      """)
  List<FirmaVerlaufEntity> findByFirma(@Param("firmaId") long firmaId);
}
