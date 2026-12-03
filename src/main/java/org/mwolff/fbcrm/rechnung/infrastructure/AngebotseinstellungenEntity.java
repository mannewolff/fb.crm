package org.mwolff.fbcrm.rechnung.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Die eine Zeile der Tabelle {@code angebot_einstellungen} aus {@code V45__angebotsdokument.sql}
 * (Plan #578, E4).
 *
 * <p>Wie {@link RechnungseinstellungenEntity}: Die Kennung steht von Anfang an auf {@link #ZEILE},
 * jedes {@code save} ist ein UPDATE, und {@code version} fuehrt Hibernate als Stand der Zeile.
 */
@Entity
@Table(name = "angebot_einstellungen")
class AngebotseinstellungenEntity {

  /** Die Kennung der einen Zeile. */
  static final Short ZEILE = (short) 1;

  @Id
  @Column(name = "id", nullable = false)
  private Short id;

  @Column(name = "nummer_muster", nullable = false, length = 50)
  private String nummerMuster;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  @Version
  @Column(name = "version", nullable = false)
  private long version;

  @Column(name = "geaendert_von")
  private @Nullable Long geaendertVon;

  /*
   * JPA verlangt einen parameterlosen Konstruktor und fuellt die Felder danach selbst; NullAway
   * sieht diesen Weg nicht und meldete sonst nicht initialisierte Felder.
   */
  @SuppressWarnings("NullAway.Init")
  protected AngebotseinstellungenEntity() {
    // Von Hibernate benutzt.
  }

  AngebotseinstellungenEntity(
      final String nummerMuster,
      final Instant updatedAt,
      final long version,
      final @Nullable Long geaendertVon) {
    this.id = ZEILE;
    this.nummerMuster = nummerMuster;
    this.updatedAt = updatedAt;
    this.version = version;
    this.geaendertVon = geaendertVon;
  }

  Short getId() {
    return id;
  }

  String getNummerMuster() {
    return nummerMuster;
  }

  Instant getUpdatedAt() {
    return updatedAt;
  }

  long getVersion() {
    return version;
  }

  @Nullable Long getGeaendertVon() {
    return geaendertVon;
  }
}
