package org.mwolff.fbcrm.rechnung.infrastructure;

import java.time.Instant;
import java.util.NoSuchElementException;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.AngebotseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Zeilenstand;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Setzt den Port {@link AngebotseinstellungenRepository} auf JPA um (Plan #578, E4).
 *
 * <p>Wie {@link JpaRechnungseinstellungenRepository}: Fehlt die Zeile, ist das Schema kaputt — eine
 * {@link NoSuchElementException} und keine fachliche Ausnahme. Geschrieben wird mit {@code
 * saveAndFlush}, damit die erhoehte Version mit der Antwort hinausgeht.
 */
@Repository
class JpaAngebotseinstellungenRepository implements AngebotseinstellungenRepository {

  private final SpringDataAngebotseinstellungenRepository jpa;

  JpaAngebotseinstellungenRepository(final SpringDataAngebotseinstellungenRepository jpa) {
    this.jpa = jpa;
  }

  @Override
  public Angebotseinstellungen lies() {
    return new Angebotseinstellungen(new Nummernmuster(zeile().getNummerMuster()));
  }

  @Override
  public Zeilenstand stand() {
    return standVon(zeile());
  }

  /**
   * {@inheritDoc}
   *
   * <p>{@link Propagation#MANDATORY}: Eine Sperre, die mit dem Aufruf selbst endete, hielte nichts
   * fest — ohne Transaktion des Aufrufers scheitert der Aufruf, statt still nichts zu sperren.
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Zeilenstand sperre() {
    return standVon(jpa.sperreUndLies(AngebotseinstellungenEntity.ZEILE).orElseThrow());
  }

  @Override
  public Zeilenstand speichere(
      final Angebotseinstellungen einstellungen,
      final Instant geaendertAm,
      final long version,
      final long konto) {
    return standVon(
        jpa.saveAndFlush(
            new AngebotseinstellungenEntity(
                einstellungen.nummerMuster().text(), geaendertAm, version, konto)));
  }

  private AngebotseinstellungenEntity zeile() {
    return jpa.findById(AngebotseinstellungenEntity.ZEILE).orElseThrow();
  }

  private static Zeilenstand standVon(final AngebotseinstellungenEntity zeile) {
    return new Zeilenstand(zeile.getVersion(), zeile.getGeaendertVon(), zeile.getUpdatedAt());
  }
}
