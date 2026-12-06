package org.mwolff.fbcrm.rechnung.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;

/**
 * Die Zeile der Tabelle {@code rechnung_zahlungserinnerung} nach {@code
 * V49__zahlungserinnerung.sql} (Plan #597, E1).
 *
 * <p>Die Rechnung steht als blosse Kennung und nicht als Beziehung, aus demselben Grund wie das
 * Angebot an {@link RechnungEntity}: Die Erinnerung braucht die Rechnung nicht mitzuladen.
 *
 * <p>Ohne Version, Urheberspalten und Kennzeichen: Eine Erinnerung wird einmal geschrieben und nie
 * fortgeschrieben (E13).
 */
@Entity
@Table(name = "rechnung_zahlungserinnerung")
class ZahlungserinnerungEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private @Nullable Long id;

  @Column(name = "rechnung_id", nullable = false, updatable = false)
  private long rechnungId;

  @Column(name = "erstellt_am", nullable = false, updatable = false)
  private Instant erstelltAm;

  @Column(name = "erstellt_von", nullable = false, updatable = false)
  private long erstelltVon;

  @Column(name = "pdf_schluessel", nullable = false, updatable = false, length = 255)
  private String pdfSchluessel;

  @Column(name = "anfrage_id", nullable = false, updatable = false)
  private UUID anfrageId;

  /*
   * JPA verlangt einen parameterlosen Konstruktor und fuellt die Felder danach selbst; NullAway
   * sieht diesen Weg nicht und meldete sonst nicht initialisierte Felder.
   */
  @SuppressWarnings("NullAway.Init")
  protected ZahlungserinnerungEntity() {
    // Von Hibernate benutzt.
  }

  private ZahlungserinnerungEntity(final Zahlungserinnerung erinnerung) {
    this.id = erinnerung.id();
    this.rechnungId = erinnerung.rechnungId();
    this.erstelltAm = erinnerung.erstelltAm();
    this.erstelltVon = erinnerung.erstelltVon();
    this.pdfSchluessel = erinnerung.pdfSchluessel();
    this.anfrageId = erinnerung.anfrageId();
  }

  /**
   * Die Zeile zu einer Erinnerung — jedes Feld kommt aus dem Fachobjekt.
   *
   * @param erinnerung die Erinnerung, deren Stand die Zeile tragen soll
   * @return die Zeile; ihre Kennung ist {@code null}, solange die Erinnerung nicht abgelegt ist
   */
  static ZahlungserinnerungEntity aus(final Zahlungserinnerung erinnerung) {
    return new ZahlungserinnerungEntity(erinnerung);
  }

  /**
   * Das Fachobjekt zu dieser Zeile.
   *
   * @return die Erinnerung mit allen Werten der Zeile
   */
  Zahlungserinnerung toDomain() {
    return new Zahlungserinnerung(
        id, rechnungId, erstelltAm, erstelltVon, pdfSchluessel, anfrageId);
  }

  @Nullable Long getId() {
    return id;
  }

  long getRechnungId() {
    return rechnungId;
  }

  Instant getErstelltAm() {
    return erstelltAm;
  }

  long getErstelltVon() {
    return erstelltVon;
  }

  String getPdfSchluessel() {
    return pdfSchluessel;
  }

  UUID getAnfrageId() {
    return anfrageId;
  }
}
