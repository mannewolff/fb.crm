package org.mwolff.fbcrm.firma.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.infrastructure.LoeschbareZeile;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;

/**
 * Die Zeile der Tabelle {@code firma_verlauf} aus {@code V42__firma_verlauf.sql} (Plan #527).
 *
 * <p>Firma, Verfasser und Ansprechpartner stehen als blosse Kennungen und nicht als Beziehungen,
 * wie am Kommentar des Angebots: Eine Beziehung luede Firma, Konto und Ansprechpartner mit jedem
 * Eintrag, ohne dass sie gebraucht wuerden, und das Konto liegt im Modul {@code auth} (E6). Dass
 * der Ansprechpartner zur Firma gehoert, haelt der zusammengesetzte Fremdschluessel (E3).
 */
@Entity
@Table(name = "firma_verlauf")
class FirmaVerlaufEntity extends LoeschbareZeile {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private @Nullable Long id;

  @Column(name = "firma_id", nullable = false)
  private long firmaId;

  @Column(name = "verfasser_id", nullable = false)
  private long verfasserId;

  @Column(name = "ansprechpartner_id")
  private @Nullable Long ansprechpartnerId;

  @Column(name = "text", nullable = false, columnDefinition = "text")
  private String text;

  /*
   * JPA verlangt einen parameterlosen Konstruktor und fuellt die Felder danach selbst; NullAway
   * sieht diesen Weg nicht und meldete sonst nicht initialisierte Felder. PMD schweigt zum fehlenden
   * super(), weil Sonar an einem nicht leeren Konstruktor sonst S2637 meldet.
   */
  @SuppressWarnings({"NullAway.Init", "PMD.CallSuperInConstructor"})
  protected FirmaVerlaufEntity() {
    // Von Hibernate benutzt.
  }

  /** Die Zeile zu einem Eintrag, mit allen Feldern. */
  FirmaVerlaufEntity(final Verlaufseintrag eintrag) {
    super(
        eintrag.createdAt(),
        eintrag.updatedAt(),
        eintrag.version(),
        eintrag.geaendertVon(),
        eintrag.geloeschtAm(),
        eintrag.geloeschtVon());
    this.id = eintrag.id();
    this.firmaId = eintrag.firmaId();
    this.verfasserId = eintrag.verfasserId();
    this.ansprechpartnerId = eintrag.ansprechpartnerId();
    this.text = eintrag.text();
  }

  @Nullable Long getId() {
    return id;
  }

  long getFirmaId() {
    return firmaId;
  }

  long getVerfasserId() {
    return verfasserId;
  }

  @Nullable Long getAnsprechpartnerId() {
    return ansprechpartnerId;
  }

  String getText() {
    return text;
  }
}
