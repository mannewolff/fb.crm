package org.mwolff.fbcrm.wiedervorlage.application;

import org.mwolff.fbcrm.auth.application.GetCurrentAccountUseCase;

/**
 * Der Verstoss, den {@code ArchitectureTest} fuer das Modul {@code wiedervorlage} verbieten soll —
 * eine Klasse in {@code wiedervorlage}, die an {@code auth.domain} vorbei in {@code auth} greift
 * (Plan #568, E1).
 *
 * <p><b>Diese Klasse ist absichtlich falsch gebaut</b> und steht nur im Testbaum: Die Regel „nur
 * ueber die Domaene von {@code auth}" laeuft mit {@code allowEmptyShould(true)}, und ein Tippfehler
 * im Paketnamen liesse sie gegen den Produktionscode ebenso gruen wie eine richtige. Diese Klasse
 * belegt, dass die Regel mit der Angabe {@code wiedervorlage} anschlaegt — nach dem Muster von
 * {@code firma.application.VerbotenerVerlaufKontozugriff}, mit eigenem Namen, damit {@code
 * ArchitectureTest} alle Gegenproben ohne Namensgleichheit importiert.
 *
 * <p>Der Produktionsweg ist der Port {@code AccountRepository} in {@code auth.domain}: Die
 * Wiedervorlage holt den Namen der Person, die zuletzt gespeichert hat, dort, statt einen
 * Anwendungsfall von {@code auth} zu rufen.
 */
public final class VerbotenerWiedervorlageKontozugriff {

  private final GetCurrentAccountUseCase konten;

  /**
   * @param konten der Anwendungsfall, den dieses Modul gar nicht kennen darf
   */
  public VerbotenerWiedervorlageKontozugriff(final GetCurrentAccountUseCase konten) {
    this.konten = konten;
  }

  /** Greift ueber die Modulgrenze an der Domaene vorbei — genau das soll die Regel finden. */
  public String name(final long kontoId) {
    return konten.byId(kontoId).displayName();
  }
}
