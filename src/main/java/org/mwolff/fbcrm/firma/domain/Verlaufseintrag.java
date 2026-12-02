package org.mwolff.fbcrm.firma.domain;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Identifiable;

/**
 * Ein Eintrag im Verlauf einer Firma (Plan #527; fachliche Quelle #500).
 *
 * <p>Ein eigenes Fachobjekt mit eigener Identitaet und keine Liste an der {@link Firma} (E2, E5):
 * Die Firma wird als Ganzes geschrieben, und ein Eintrag hat seinen eigenen Stand — Schreiben,
 * Aendern und Loeschen im Verlauf lassen die Version der Firma stehen.
 *
 * <p>Der Record <b>bereinigt den Text nicht</b> und prueft seine Laenge nicht. Beides tut der
 * Anwendungsfall (E14), wie beim Kommentar am Angebot; die letzte Grenze halten die CHECKs der
 * Tabelle. Ob ein genannter Ansprechpartner zur Firma gehoert, prueft ebenfalls der Anwendungsfall,
 * und dahinter der zusammengesetzte Fremdschluessel (E3).
 *
 * <p>Der Verfasser steht als Kennung seines Kontos und nicht als Name (E6): Die Ansicht zeigt den
 * <b>aktuellen</b> Namen, auch nach Umbenennung und Stilllegung.
 *
 * <p>Unveraenderlich: {@link #geaendert}, {@link #durch} und {@link #geloescht} liefern je einen
 * neuen Eintrag. Zeitpunkte kommen von aussen, weil die Domaene keine Uhr kennt (CLAUDE-java.md
 * §6.2). Geloescht wird mit Kennzeichen (E4), damit ein spaeterer Zugriff nennen kann, wer wann
 * geloescht hat; aus der Liste faellt der Eintrag trotzdem heraus.
 *
 * @param id technische Id — {@code null}, solange der Eintrag nicht gespeichert ist
 * @param firmaId Kennung der Firma, an der der Eintrag steht
 * @param verfasserId Kennung des Kontos, das den Eintrag geschrieben hat
 * @param ansprechpartnerId Kennung des genannten Ansprechpartners dieser Firma, oder {@code null}
 * @param text der Text des Eintrags; nie leer, das prueft der Anwendungsfall
 * @param createdAt Zeitpunkt der Anlage — der Zeitpunkt, den die Ansicht zeigt
 * @param updatedAt Zeitpunkt der letzten Aenderung
 * @param version der Stand des Eintrags (E5); 0 vor dem ersten Schreiben, danach fuehrt ihn der
 *     Bestand
 * @param geaendertVon Kennung des Kontos, das den Eintrag zuletzt geaendert hat, oder {@code null}
 * @param geloeschtAm Zeitpunkt der Loeschung, oder {@code null} fuer einen bestehenden Eintrag
 * @param geloeschtVon Kennung des Kontos, das den Eintrag geloescht hat, oder {@code null}
 */
public record Verlaufseintrag(
    @Nullable Long id,
    long firmaId,
    long verfasserId,
    @Nullable Long ansprechpartnerId,
    String text,
    Instant createdAt,
    Instant updatedAt,
    long version,
    @Nullable Long geaendertVon,
    @Nullable Instant geloeschtAm,
    @Nullable Long geloeschtVon)
    implements Identifiable {

  /**
   * Ein Eintrag, der nie geaendert und nie geloescht wurde — so entsteht jeder neue.
   *
   * @param id technische Id, oder {@code null} vor dem Speichern
   * @param firmaId Kennung der Firma
   * @param verfasserId Kennung des verfassenden Kontos
   * @param ansprechpartnerId Kennung des genannten Ansprechpartners, oder {@code null}
   * @param text der Text, bereits bereinigt
   * @param createdAt Zeitpunkt der Anlage
   * @param updatedAt Zeitpunkt der letzten Aenderung
   */
  public Verlaufseintrag(
      final @Nullable Long id,
      final long firmaId,
      final long verfasserId,
      final @Nullable Long ansprechpartnerId,
      final String text,
      final Instant createdAt,
      final Instant updatedAt) {
    this(
        id,
        firmaId,
        verfasserId,
        ansprechpartnerId,
        text,
        createdAt,
        updatedAt,
        0L,
        null,
        null,
        null);
  }

  /**
   * Der Eintrag mit neuem Text und neuem oder entferntem Ansprechpartner (Kriterium 7 der Quelle).
   *
   * <p>Wechselt genau drei Felder: Text, Ansprechpartner und {@code updatedAt}. Kennung, Firma,
   * Verfasser und {@code createdAt} bleiben, damit Verfasser und Zeitpunkt in der Ansicht dieselben
   * sind, gleich wer den Eintrag aendert.
   *
   * @param neuerText der neue Text; bereits bereinigt
   * @param neuerAnsprechpartner Kennung des genannten Ansprechpartners, oder {@code null}
   * @param zeitpunkt Zeitpunkt der Aenderung
   */
  public Verlaufseintrag geaendert(
      final String neuerText, final @Nullable Long neuerAnsprechpartner, final Instant zeitpunkt) {
    return new Verlaufseintrag(
        id,
        firmaId,
        verfasserId,
        neuerAnsprechpartner,
        neuerText,
        createdAt,
        zeitpunkt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon);
  }

  /**
   * Der Eintrag mit dem Konto, das ihn gerade geaendert hat (E5).
   *
   * <p>Die Version bleibt, wie sie ist — sie zaehlt der Bestand beim Schreiben weiter.
   *
   * @param konto Kennung des handelnden Kontos
   */
  public Verlaufseintrag durch(final long konto) {
    return new Verlaufseintrag(
        id,
        firmaId,
        verfasserId,
        ansprechpartnerId,
        text,
        createdAt,
        updatedAt,
        version,
        konto,
        geloeschtAm,
        geloeschtVon);
  }

  /**
   * Der Eintrag mit dem Kennzeichen der Loeschung (E4).
   *
   * <p>Text, Verfasser, Ansprechpartner und Zeitpunkte bleiben an der Zeile; nur Zeitpunkt und
   * Konto der Loeschung kommen hinzu.
   *
   * @param konto Kennung des loeschenden Kontos
   * @param zeitpunkt Zeitpunkt der Loeschung
   */
  public Verlaufseintrag geloescht(final long konto, final Instant zeitpunkt) {
    return new Verlaufseintrag(
        id,
        firmaId,
        verfasserId,
        ansprechpartnerId,
        text,
        createdAt,
        updatedAt,
        version,
        geaendertVon,
        zeitpunkt,
        konto);
  }
}
