package org.mwolff.fbcrm.rechnung.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring-Data-Zugriff auf {@code angebot_einstellungen}; eine Zeile mit fester Kennung.
 *
 * <p>{@link LockModeType#PESSIMISTIC_WRITE} laesst Hibernate {@code SELECT … FOR UPDATE} erzeugen:
 * Die Zeile bleibt bis zum Ende der Transaktion des Aufrufers gesperrt (Issue #621).
 */
interface SpringDataAngebotseinstellungenRepository
    extends JpaRepository<AngebotseinstellungenEntity, Short> {

  /** Sperrt die Zeile und liest sie. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select e from AngebotseinstellungenEntity e where e.id = :id")
  Optional<AngebotseinstellungenEntity> sperreUndLies(@Param("id") Short id);
}
