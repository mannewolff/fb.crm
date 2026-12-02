package org.mwolff.fbcrm.wiedervorlage.domain;

import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Identifiable;
import org.mwolff.fbcrm.wiedervorlage.application.NotizMehrzeilig;

/**
 * Die Wiedervorlage an einem Angebot oder an einer Firma (Plan #568; fachliche Quelle #502).
 *
 * <p>Ein Datum ohne Uhrzeit und wahlweise eine einzeilige Notiz. Die Notizregel steht hier, damit
 * kein Weg an ihr vorbeifuehrt (E11): Der Rand faellt weg, ein leerer Rest ist keine Notiz, und ein
 * Zeilenumbruch wird mit {@link NotizMehrzeilig} abgewiesen. Die Laenge prueft der Request, die
 * letzte Grenze halten die CHECKs der Tabelle.
 *
 * <p>Erledigt wird mit Vermerk (E3): {@code erledigtAm} und {@code erledigtVon} sagen, wer wann
 * erledigt hat, damit ein spaeteres Aendern das nennen kann; keine Ansicht zeigt den Vermerk. Ein
 * neues Setzen verwendet dieselbe Wiedervorlage weiter und leert ihn (E4); die Version zaehlt dabei
 * weiter, damit ein veraltetes Fenster mit derselben Zahl nicht still ueberschreibt.
 *
 * <p>Unveraenderlich: jeder Schritt liefert eine neue Wiedervorlage. Zeitpunkte kommen von aussen,
 * weil die Domaene keine Uhr kennt (CLAUDE-java.md §6.2). Die Version bleibt in jedem Schritt, wie
 * sie ist — sie zaehlt der Bestand beim Schreiben weiter.
 *
 * @param id technische Id — {@code null}, solange die Wiedervorlage nicht gespeichert ist
 * @param traeger Angebot oder Firma, an dem die Wiedervorlage steht
 * @param datum der Tag, an dem sie faellig wird
 * @param notiz die Notiz, oder {@code null} ohne Notiz
 * @param createdAt Zeitpunkt der ersten Anlage der Zeile
 * @param updatedAt Zeitpunkt, an dem der jetzige Stand gespeichert wurde
 * @param version der Stand der Wiedervorlage; 0 vor dem ersten Schreiben
 * @param geaendertVon Kennung des Kontos, das zuletzt gesetzt oder geaendert hat (E10)
 * @param erledigtAm Zeitpunkt des Erledigens, oder {@code null}, solange sie offen ist
 * @param erledigtVon Kennung des Kontos, das erledigt hat, oder {@code null}
 */
public record Wiedervorlage(
    @Nullable Long id,
    Traeger traeger,
    LocalDate datum,
    @Nullable String notiz,
    Instant createdAt,
    Instant updatedAt,
    long version,
    long geaendertVon,
    @Nullable Instant erledigtAm,
    @Nullable Long erledigtVon)
    implements Identifiable {

  /**
   * Eine neue Wiedervorlage an einem Traeger, der noch keine Zeile hat.
   *
   * @param traeger Angebot oder Firma
   * @param datum der Tag, an dem sie faellig wird
   * @param notiz die Notiz wie eingegeben, oder {@code null}
   * @param konto Kennung des handelnden Kontos
   * @param zeitpunkt Zeitpunkt des Setzens
   * @throws NotizMehrzeilig wenn die Notiz einen Zeilenumbruch enthaelt
   */
  public static Wiedervorlage neu(
      final Traeger traeger,
      final LocalDate datum,
      final @Nullable String notiz,
      final long konto,
      final Instant zeitpunkt) {
    return new Wiedervorlage(
        null, traeger, datum, bereinigt(notiz), zeitpunkt, zeitpunkt, 0L, konto, null, null);
  }

  /**
   * Die Wiedervorlage neu gesetzt — auch aus einer erledigten heraus (E4).
   *
   * <p>Datum, Notiz, Konto und {@code updatedAt} wechseln, der Vermerk des Erledigens faellt weg.
   * Kennung, Traeger, {@code createdAt} und Version bleiben.
   *
   * @param neuesDatum der neue Tag
   * @param neueNotiz die Notiz wie eingegeben, oder {@code null}
   * @param konto Kennung des handelnden Kontos
   * @param zeitpunkt Zeitpunkt des Setzens
   * @throws NotizMehrzeilig wenn die Notiz einen Zeilenumbruch enthaelt
   */
  public Wiedervorlage gesetzt(
      final LocalDate neuesDatum,
      final @Nullable String neueNotiz,
      final long konto,
      final Instant zeitpunkt) {
    return new Wiedervorlage(
        id,
        traeger,
        neuesDatum,
        bereinigt(neueNotiz),
        createdAt,
        zeitpunkt,
        version,
        konto,
        null,
        null);
  }

  /**
   * Die Wiedervorlage mit neuem Datum und neuer Notiz (Kriterium 4 der Quelle).
   *
   * <p>Wie {@link #gesetzt}, nur der Vermerk des Erledigens bleibt stehen: Ob eine erledigte
   * Wiedervorlage geaendert werden darf, entscheidet der Anwendungsfall.
   *
   * @param neuesDatum der neue Tag
   * @param neueNotiz die Notiz wie eingegeben, oder {@code null}
   * @param konto Kennung des handelnden Kontos
   * @param zeitpunkt Zeitpunkt der Aenderung
   * @throws NotizMehrzeilig wenn die Notiz einen Zeilenumbruch enthaelt
   */
  public Wiedervorlage geaendert(
      final LocalDate neuesDatum,
      final @Nullable String neueNotiz,
      final long konto,
      final Instant zeitpunkt) {
    return new Wiedervorlage(
        id,
        traeger,
        neuesDatum,
        bereinigt(neueNotiz),
        createdAt,
        zeitpunkt,
        version,
        konto,
        erledigtAm,
        erledigtVon);
  }

  /**
   * Die Wiedervorlage mit dem Vermerk des Erledigens (E3; Kriterium 14 der Quelle).
   *
   * <p>Datum, Notiz und wer zuletzt gespeichert hat bleiben an der Zeile; nur Zeitpunkt und Konto
   * des Erledigens kommen hinzu.
   *
   * @param konto Kennung des erledigenden Kontos
   * @param zeitpunkt Zeitpunkt des Erledigens
   */
  public Wiedervorlage erledigt(final long konto, final Instant zeitpunkt) {
    return new Wiedervorlage(
        id, traeger, datum, notiz, createdAt, updatedAt, version, geaendertVon, zeitpunkt, konto);
  }

  /**
   * Ob die Wiedervorlage erledigt ist.
   *
   * @return {@code true}, wenn sie einen Vermerk des Erledigens traegt
   */
  public boolean istErledigt() {
    return erledigtAm != null;
  }

  /*
   * Die Notizregel (E11): erst der Rand weg, dann ist ein leerer Rest keine Notiz. Erst danach
   * zaehlt ein Umbruch — ein Umbruch am Rand, etwa beim Einfuegen mitkopiert, faellt mit dem Rand
   * weg und macht die Notiz nicht mehrzeilig.
   */
  private static @Nullable String bereinigt(final @Nullable String notiz) {
    if (notiz == null) {
      return null;
    }
    final String rest = notiz.strip();
    if (rest.isEmpty()) {
      return null;
    }
    if (rest.contains("\n") || rest.contains("\r")) {
      throw new NotizMehrzeilig();
    }
    return rest;
  }
}
