package org.mwolff.fbcrm.firma.application;

import org.mwolff.fbcrm.auth.application.GetCurrentAccountUseCase;

/**
 * Der Verstoss, den {@code ArchitectureTest} fuer das Modul {@code firma} verbieten soll — eine
 * Klasse in {@code firma}, die an {@code auth.domain} vorbei in {@code auth} greift (Plan #527, E1;
 * Einarbeitung, Runde 1, Fund 10).
 *
 * <p><b>Diese Klasse ist absichtlich falsch gebaut</b> und steht nur im Testbaum: Die Regel „nur
 * ueber die Domaene von {@code auth}" laeuft mit {@code allowEmptyShould(true)}, und ein Tippfehler
 * im Paketnamen liesse sie gegen den Produktionscode ebenso gruen wie eine richtige. Diese Klasse
 * belegt, dass die Regel mit der Angabe {@code firma} anschlaegt — nach dem Muster von {@code
 * angebot.application.VerbotenerKontozugriff}, mit eigenem Namen, damit {@code ArchitectureTest}
 * beide ohne Namensgleichheit importiert.
 *
 * <p>Der Produktionsweg ist der Port {@code AccountRepository} in {@code auth.domain}: Der Verlauf
 * holt die Namen der Verfasser dort, statt einen Anwendungsfall von {@code auth} zu rufen.
 */
public final class VerbotenerVerlaufKontozugriff {

  private final GetCurrentAccountUseCase konten;

  /**
   * @param konten der Anwendungsfall, den dieses Modul gar nicht kennen darf
   */
  public VerbotenerVerlaufKontozugriff(final GetCurrentAccountUseCase konten) {
    this.konten = konten;
  }

  /** Greift ueber die Modulgrenze an der Domaene vorbei — genau das soll die Regel finden. */
  public String name(final long kontoId) {
    return konten.byId(kontoId).displayName();
  }
}
