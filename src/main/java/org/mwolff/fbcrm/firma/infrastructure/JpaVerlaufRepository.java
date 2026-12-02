package org.mwolff.fbcrm.firma.infrastructure;

import java.util.List;
import java.util.Optional;
import org.mwolff.fbcrm.firma.domain.VerlaufRepository;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;
import org.springframework.stereotype.Repository;

/**
 * Setzt den Port {@link VerlaufRepository} auf JPA um und uebersetzt in beide Richtungen (Plan
 * #527).
 *
 * <p>Jeder Eintrag ist eine Zeile fuer sich: Anlegen, Fortschreiben und Loeschen gehen einzeln.
 * Geloescht wird mit Kennzeichen an der Zeile (E4); die Liste laesst gekennzeichnete Zeilen aus.
 */
@Repository
class JpaVerlaufRepository implements VerlaufRepository {

  private final SpringDataFirmaVerlaufRepository zeilen;

  JpaVerlaufRepository(final SpringDataFirmaVerlaufRepository zeilen) {
    this.zeilen = zeilen;
  }

  @Override
  public List<Verlaufseintrag> findByFirma(final long firmaId) {
    return zeilen.findByFirma(firmaId).stream().map(JpaVerlaufRepository::toDomain).toList();
  }

  @Override
  public Optional<Verlaufseintrag> findById(final long id) {
    return zeilen.findById(id).map(JpaVerlaufRepository::toDomain);
  }

  /*
   * saveAndFlush statt save, wie am Kommentar des Angebots (E5): Den Zaehler version erhoeht
   * Hibernate erst beim Schreiben der Zeile, und die Antwort soll den neuen Stand tragen, den die
   * Ansicht beim naechsten Aendern vorlegt.
   */
  @Override
  public Verlaufseintrag save(final Verlaufseintrag eintrag) {
    return toDomain(zeilen.saveAndFlush(new FirmaVerlaufEntity(eintrag)));
  }

  private static Verlaufseintrag toDomain(final FirmaVerlaufEntity zeile) {
    return new Verlaufseintrag(
        zeile.getId(),
        zeile.getFirmaId(),
        zeile.getVerfasserId(),
        zeile.getAnsprechpartnerId(),
        zeile.getText(),
        zeile.getCreatedAt(),
        zeile.getUpdatedAt(),
        zeile.getVersion(),
        zeile.getGeaendertVon(),
        zeile.getGeloeschtAm(),
        zeile.getGeloeschtVon());
  }
}
