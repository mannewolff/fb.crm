package org.mwolff.fbcrm.wiedervorlage.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.infrastructure.LoeschbareZeile;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Die Zeile der Tabelle {@code wiedervorlage} aus {@code V44__wiedervorlage.sql} (Plan #568).
 *
 * <p>Angebot und Firma stehen als blosse Kennungen und nicht als Beziehungen, wie am Verlauf der
 * Firma: Eine Beziehung luede den Traeger mit jeder Wiedervorlage, ohne dass er gebraucht wuerde.
 * Genau eine der beiden ist gesetzt (E2). „Erledigt am/von" tragen die Spalten des Kennzeichens aus
 * {@link LoeschbareZeile} (E3).
 */
@Entity
@Table(name = "wiedervorlage")
class WiedervorlageEntity extends LoeschbareZeile {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private @Nullable Long id;

  @Column(name = "angebot_id")
  private @Nullable Long angebotId;

  @Column(name = "firma_id")
  private @Nullable Long firmaId;

  @Column(name = "datum", nullable = false)
  private LocalDate datum;

  @Column(name = "notiz", columnDefinition = "text")
  private @Nullable String notiz;

  /*
   * JPA verlangt einen parameterlosen Konstruktor und fuellt die Felder danach selbst; NullAway
   * sieht diesen Weg nicht und meldete sonst nicht initialisierte Felder. PMD schweigt zum fehlenden
   * super(), weil Sonar an einem nicht leeren Konstruktor sonst S2637 meldet.
   */
  @SuppressWarnings({"NullAway.Init", "PMD.CallSuperInConstructor"})
  protected WiedervorlageEntity() {
    // Von Hibernate benutzt.
  }

  /**
   * Die Zeile zu einer Wiedervorlage, mit allen Feldern.
   *
   * <p>Der Traeger wird hier aufgeteilt und nicht im Konstruktor: Ein {@code switch} ueber den
   * versiegelten Typ kann eine Ausnahme werfen, und ein Konstruktor, den eine Ausnahme verlaesst,
   * hinterliesse ein halb gebautes Objekt (SpotBugs {@code CT_CONSTRUCTOR_THROW}).
   *
   * @param wiedervorlage die Wiedervorlage, deren Stand die Zeile tragen soll
   * @return die Zeile; genau eine der Spalten {@code angebot_id} und {@code firma_id} ist gesetzt
   */
  static WiedervorlageEntity aus(final Wiedervorlage wiedervorlage) {
    return switch (wiedervorlage.traeger()) {
      case Traeger.Angebot angebot -> new WiedervorlageEntity(wiedervorlage, angebot.id(), null);
      case Traeger.Firma firma -> new WiedervorlageEntity(wiedervorlage, null, firma.id());
    };
  }

  private WiedervorlageEntity(
      final Wiedervorlage wiedervorlage,
      final @Nullable Long angebotId,
      final @Nullable Long firmaId) {
    super(
        wiedervorlage.createdAt(),
        wiedervorlage.updatedAt(),
        wiedervorlage.version(),
        wiedervorlage.geaendertVon(),
        wiedervorlage.erledigtAm(),
        wiedervorlage.erledigtVon());
    this.id = wiedervorlage.id();
    this.angebotId = angebotId;
    this.firmaId = firmaId;
    this.datum = wiedervorlage.datum();
    this.notiz = wiedervorlage.notiz();
  }

  @Nullable Long getId() {
    return id;
  }

  @Nullable Long getAngebotId() {
    return angebotId;
  }

  @Nullable Long getFirmaId() {
    return firmaId;
  }

  LocalDate getDatum() {
    return datum;
  }

  @Nullable String getNotiz() {
    return notiz;
  }
}
