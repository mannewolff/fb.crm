package org.mwolff.fbcrm.angebot.infrastructure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.common.infrastructure.GefuehrteZeile;

/**
 * Die Zeile der Tabelle {@code angebot} nach {@code V25__angebot_storno.sql} und {@code
 * V33__version.sql}.
 *
 * <p>Firma und Ansprechpartner stehen als blosse Kennungen und nicht als Beziehung: Angebot und
 * Firma sind eigene Wurzeln mit eigenem Lebenszyklus, und eine Beziehung laedt das eine mit dem
 * anderen, ohne dass es gebraucht wuerde (V10). Die Positionen liegen aus demselben Grund in {@link
 * AngebotPositionEntity} mit blosser Kennung; ihre Reihenfolge fuehrt {@code JpaAngebotRepository}.
 *
 * <p>{@code status} geht als Text in die Datenbank ({@link EnumType#STRING}) und nicht als
 * Ordnungszahl: Der CHECK der Migration nennt die Werte im Klartext, und ein neuer Status darf die
 * Bedeutung der bestehenden Zeilen nicht verschieben. Die Spalte der Beschreibung heisst aus der
 * Geschichte des Schemas {@code leistungsbeschreibung}.
 *
 * <p>{@code intern} steht als eigene Spalte neben dem Status und wird nicht aus ihm gelesen (Issue
 * #226, E1): Eine Abfrage nach der Art des Angebots soll ohne Aufzaehlung von Statuswerten gehen.
 * Dass beide dasselbe sagen, haelt der CHECK {@code angebot_art_status}.
 *
 * <p>{@code storniert} und {@code storno_grund} stehen ebenso neben dem Status und nicht in ihm
 * (Issue #333, Plan #332 E1): Der Status behaelt den Wert, aus dem storniert wurde. Die Zusagen
 * dazu halten die vier CHECKs aus {@code V25__angebot_storno.sql}.
 *
 * <p><b>Die Angebotsnummer ist nur lesend abgebildet</b> (Plan #578, E3; {@code
 * V45__angebotsdokument.sql}): {@code insertable = false, updatable = false}. Geschrieben wird sie
 * allein ueber {@link SpringDataAngebotRepository#vergibNummer(long, String)}, ohne den Stand der
 * Zeile zu beruehren — so weist das Vergeben die offene Maske eines anderen nicht ab, und das
 * Speichern der Maske ueberschreibt keine inzwischen vergebene Nummer (#504, Kriterium 19). {@link
 * #aus(Angebot)} uebernimmt die Nummer trotzdem aus dem Fachobjekt: Die Antwort von {@code save}
 * traegt sie dann, ohne dass die Spalte geschrieben wird. {@code gueltig_bis} ist eine gewoehnliche
 * Spalte; den CHECK gegen das Angebotsdatum haelt die Migration.
 */
@Entity
@Table(name = "angebot")
class AngebotEntity extends GefuehrteZeile {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private @Nullable Long id;

  @Column(name = "firma_id", nullable = false)
  private long firmaId;

  @Column(name = "ansprechpartner_id")
  private @Nullable Long ansprechpartnerId;

  @Column(name = "intern", nullable = false)
  private boolean intern;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 20)
  private Angebotsstatus status;

  @Column(name = "storniert", nullable = false)
  private boolean storniert;

  @Column(name = "storno_grund", columnDefinition = "text")
  private @Nullable String stornoGrund;

  @Column(name = "angebot_datum", nullable = false)
  private LocalDate angebotDatum;

  // 57 wie V47 — die laengste Expansion eines Musters (Nummernmuster.MAX_NUMMER_LAENGE, #622).
  @Column(name = "nummer", length = 57, insertable = false, updatable = false)
  private @Nullable String nummer;

  @Column(name = "gueltig_bis")
  private @Nullable LocalDate gueltigBis;

  @Column(name = "titel", length = 200)
  private @Nullable String titel;

  @Column(name = "leistungsbeschreibung", columnDefinition = "text")
  private @Nullable String beschreibung;

  /*
   * JPA verlangt einen parameterlosen Konstruktor und fuellt die Felder danach selbst; NullAway
   * sieht diesen Weg nicht und meldete sonst nicht initialisierte Felder. PMD schweigt zum fehlenden
   * super(), weil Sonar an einem nicht leeren Konstruktor sonst S2637 meldet.
   */
  @SuppressWarnings({"NullAway.Init", "PMD.CallSuperInConstructor"})
  protected AngebotEntity() {
    // Von Hibernate benutzt.
  }

  /**
   * Die Zeile zu einem Angebot — jedes Feld kommt aus dem Fachobjekt (Plan #238, A5).
   *
   * <p>Die Zeile holt sich ihren Stand selbst, statt ihn als Liste von neun Parametern zu bekommen:
   * Der Adapter nennt dann am Aufruf nur noch, <i>was</i> abgebildet wird, und ein neues Feld des
   * Angebots landet hier und nicht zusaetzlich in jeder Aufrufstelle. Die Positionen gehoeren nicht
   * dazu — sie liegen in eigenen Zeilen.
   *
   * @param angebot das Angebot, dessen Stand die Zeile tragen soll
   * @return die Zeile; ihre Kennung ist die des Angebots und damit {@code null}, solange das
   *     Angebot noch nicht geschrieben wurde
   */
  static AngebotEntity aus(final Angebot angebot) {
    return new AngebotEntity(angebot);
  }

  private AngebotEntity(final Angebot angebot) {
    super(angebot.createdAt(), angebot.updatedAt(), angebot.version(), angebot.geaendertVon());
    this.id = angebot.id();
    this.firmaId = angebot.firmaId();
    this.ansprechpartnerId = angebot.ansprechpartnerId();
    this.intern = angebot.intern();
    this.status = angebot.status();
    this.storniert = angebot.storniert();
    this.stornoGrund = angebot.stornoGrund();
    this.angebotDatum = angebot.angebotDatum();
    this.nummer = angebot.angebotsnummer();
    this.gueltigBis = angebot.gueltigBis();
    this.titel = angebot.titel();
    this.beschreibung = angebot.beschreibung();
  }

  @Nullable Long getId() {
    return id;
  }

  long getFirmaId() {
    return firmaId;
  }

  @Nullable Long getAnsprechpartnerId() {
    return ansprechpartnerId;
  }

  boolean isIntern() {
    return intern;
  }

  Angebotsstatus getStatus() {
    return status;
  }

  boolean isStorniert() {
    return storniert;
  }

  @Nullable String getStornoGrund() {
    return stornoGrund;
  }

  LocalDate getAngebotDatum() {
    return angebotDatum;
  }

  @Nullable String getNummer() {
    return nummer;
  }

  @Nullable LocalDate getGueltigBis() {
    return gueltigBis;
  }

  @Nullable String getTitel() {
    return titel;
  }

  @Nullable String getBeschreibung() {
    return beschreibung;
  }
}
