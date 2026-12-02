package org.mwolff.fbcrm.wiedervorlage.domain;

/**
 * Woran eine Wiedervorlage steht: an einem Angebot oder an einer Firma (Plan #568, E2).
 *
 * <p>Versiegelt, damit jede Fallunterscheidung beide Traeger nennen muss und der Compiler einen
 * vergessenen meldet. Die Tabelle haelt dasselbe mit {@code wiedervorlage_traeger}: genau einer der
 * beiden Fremdschluessel ist gesetzt.
 */
public sealed interface Traeger {

  /**
   * Die Kennung des Angebots oder der Firma.
   *
   * @return die technische Id des Traegers
   */
  long id();

  /**
   * Die Wiedervorlage steht an einem Angebot.
   *
   * @param id Kennung des Angebots
   */
  record Angebot(long id) implements Traeger {}

  /**
   * Die Wiedervorlage steht an einer Firma.
   *
   * @param id Kennung der Firma
   */
  record Firma(long id) implements Traeger {}
}
