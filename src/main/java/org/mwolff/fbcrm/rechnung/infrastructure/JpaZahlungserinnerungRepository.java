package org.mwolff.fbcrm.rechnung.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;
import org.mwolff.fbcrm.rechnung.domain.ZahlungserinnerungRepository;
import org.springframework.stereotype.Repository;

/**
 * Setzt den Port {@link ZahlungserinnerungRepository} auf JPA um und uebersetzt in beide Richtungen
 * (Plan #597, E1, E13).
 *
 * <p>Geschrieben wird mit {@code saveAndFlush}, ohne eigenen Fang: Eine zweite Zeile mit derselben
 * {@code anfrage_id} scheitert an {@code UNIQUE} sofort und steigt als {@code
 * DataIntegrityViolationException} auf (E2). Aendern und Loeschen bietet der Adapter nicht an.
 */
@Repository
class JpaZahlungserinnerungRepository implements ZahlungserinnerungRepository {

  private final SpringDataZahlungserinnerungRepository zeilen;

  JpaZahlungserinnerungRepository(final SpringDataZahlungserinnerungRepository zeilen) {
    this.zeilen = zeilen;
  }

  @Override
  public Zahlungserinnerung lege(final Zahlungserinnerung erinnerung) {
    return zeilen.saveAndFlush(ZahlungserinnerungEntity.aus(erinnerung)).toDomain();
  }

  @Override
  public List<Zahlungserinnerung> findeZu(final long rechnungId) {
    return zeilen.findeZu(rechnungId).stream().map(ZahlungserinnerungEntity::toDomain).toList();
  }

  @Override
  public Optional<Zahlungserinnerung> findeZuAnfrage(final UUID anfrageId) {
    return zeilen.findByAnfrageId(anfrageId).map(ZahlungserinnerungEntity::toDomain);
  }

  @Override
  public Optional<Zahlungserinnerung> findeEine(final long rechnungId, final long erinnerungId) {
    return zeilen
        .findByIdAndRechnungId(erinnerungId, rechnungId)
        .map(ZahlungserinnerungEntity::toDomain);
  }

  @Override
  public Map<Long, Instant> letzteJeRechnung() {
    return zeilen.letzteJeRechnung().stream()
        .collect(
            Collectors.toUnmodifiableMap(
                SpringDataZahlungserinnerungRepository.LetzteJeRechnung::getRechnungId,
                SpringDataZahlungserinnerungRepository.LetzteJeRechnung::getLetzteAm));
  }
}
