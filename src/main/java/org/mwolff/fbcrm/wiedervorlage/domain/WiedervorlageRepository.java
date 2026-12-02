package org.mwolff.fbcrm.wiedervorlage.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Port auf den Bestand der Wiedervorlagen; die Umsetzung liegt in {@code
 * wiedervorlage.infrastructure} (Plan #568).
 *
 * <p>Je Traeger gibt es hoechstens eine Zeile (E2), und erledigt wird mit Kennzeichen (E3): {@link
 * #save(Wiedervorlage)} schreibt es wie jede andere Aenderung, und ein neues Setzen verwendet
 * dieselbe Zeile weiter (E4).
 */
public interface WiedervorlageRepository {

  /**
   * Die Wiedervorlage eines Traegers, oder leer — auch eine erledigte, samt Vermerk.
   *
   * <p>Der Anwendungsfall braucht die erledigte: zum Wiederverwenden der Zeile beim Setzen und fuer
   * die Meldung, wer wann erledigt hat (Kriterien 13 und 14 der Quelle).
   *
   * @param traeger Angebot oder Firma
   */
  Optional<Wiedervorlage> findByTraeger(Traeger traeger);

  /**
   * Alle nicht erledigten Wiedervorlagen mit Datum bis einschliesslich {@code bis}.
   *
   * <p>Ohne zugesagte Reihenfolge: Welche Ordnung die Startseite zeigt, entscheidet die
   * Anwendungsschicht.
   *
   * @param bis der letzte Tag, der noch faellig ist
   */
  List<Wiedervorlage> findFaelligBis(LocalDate bis);

  /**
   * Legt die Wiedervorlage an oder schreibt sie fort und liefert sie mit gesetzter Id und dem neuen
   * Stand zurueck.
   *
   * <p>Beruht sie auf einem Stand, den die Zeile nicht mehr traegt, scheitert das Schreiben, statt
   * still zu ueberschreiben. Eine zweite Zeile am selben Traeger scheitert an {@code UNIQUE}; die
   * Verletzung faengt der Anwendungsfall (E5).
   */
  Wiedervorlage save(Wiedervorlage wiedervorlage);
}
