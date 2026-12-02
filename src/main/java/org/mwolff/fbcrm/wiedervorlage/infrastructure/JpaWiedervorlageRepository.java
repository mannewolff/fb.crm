package org.mwolff.fbcrm.wiedervorlage.infrastructure;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;
import org.mwolff.fbcrm.wiedervorlage.domain.WiedervorlageRepository;
import org.springframework.stereotype.Repository;

/**
 * Setzt den Port {@link WiedervorlageRepository} auf JPA um und uebersetzt in beide Richtungen
 * (Plan #568).
 *
 * <p>Geschrieben wird mit {@code saveAndFlush}, ohne eigenen Fang (E5): Den Zaehler {@code version}
 * erhoeht Hibernate erst beim Schreiben der Zeile, und die Antwort soll den neuen Stand tragen.
 * Eine zweite Zeile am selben Traeger scheitert an {@code UNIQUE} und steigt als {@code
 * DataIntegrityViolationException} auf; der Anwendungsfall faengt sie, weil nur er das handelnde
 * Konto kennt.
 */
@Repository
class JpaWiedervorlageRepository implements WiedervorlageRepository {

  private final SpringDataWiedervorlageRepository zeilen;

  JpaWiedervorlageRepository(final SpringDataWiedervorlageRepository zeilen) {
    this.zeilen = zeilen;
  }

  @Override
  public Optional<Wiedervorlage> findByTraeger(final Traeger traeger) {
    final Optional<WiedervorlageEntity> zeile =
        switch (traeger) {
          case Traeger.Angebot angebot -> zeilen.findByAngebot(angebot.id());
          case Traeger.Firma firma -> zeilen.findByFirma(firma.id());
        };
    return zeile.map(JpaWiedervorlageRepository::toDomain);
  }

  /*
   * Erledigte faellt der Adapter aus und nicht die Abfrage: Je Traeger gibt es hoechstens eine
   * Zeile, die Menge bleibt also klein, und die Regel „ohne erledigte" steht an einer Stelle, die
   * ein Test ohne Datenbank erreicht.
   */
  @Override
  public List<Wiedervorlage> findFaelligBis(final LocalDate bis) {
    return zeilen.findDatumBis(bis).stream()
        .map(JpaWiedervorlageRepository::toDomain)
        .filter(wiedervorlage -> !wiedervorlage.istErledigt())
        .toList();
  }

  @Override
  public Wiedervorlage save(final Wiedervorlage wiedervorlage) {
    return toDomain(zeilen.saveAndFlush(WiedervorlageEntity.aus(wiedervorlage)));
  }

  /*
   * Genau einer der beiden Traeger ist gesetzt (wiedervorlage_traeger); ohne Angebot ist es die
   * Firma. Ebenso ist geaendert_von NOT NULL — die nullbare Signatur stammt aus LoeschbareZeile,
   * deren uebrige Tabellen die Spalte nullbar fuehren.
   */
  private static Wiedervorlage toDomain(final WiedervorlageEntity zeile) {
    final Long angebotId = zeile.getAngebotId();
    final Traeger traeger =
        angebotId != null
            ? new Traeger.Angebot(angebotId)
            : new Traeger.Firma(Objects.requireNonNull(zeile.getFirmaId()));
    return new Wiedervorlage(
        zeile.getId(),
        traeger,
        zeile.getDatum(),
        zeile.getNotiz(),
        zeile.getCreatedAt(),
        zeile.getUpdatedAt(),
        zeile.getVersion(),
        Objects.requireNonNull(zeile.getGeaendertVon()),
        zeile.getGeloeschtAm(),
        zeile.getGeloeschtVon());
  }
}
