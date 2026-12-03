package org.mwolff.fbcrm.rechnung.application;

import java.time.Clock;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.AngebotseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotsnummernkreis;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Einstellungen zur Angebotsnummer samt naechster Nummer (fachliche Quelle #504, Kriterium 16;
 * Plan #578, E14).
 *
 * <p>Ohne Sonderzweig fuer die frische Instanz: Die Migration legt die Zeile mit {@code
 * AN-{JJJJ}-{NNNN}} an, und ein Zaehlerjahr ohne Zeile steht bei 1.
 */
@Service
@Transactional(readOnly = true)
public class AngebotseinstellungenLesenUseCase {

  private final AngebotseinstellungenRepository bestand;
  private final Angebotsnummernkreis nummernkreis;
  private final Clock clock;

  public AngebotseinstellungenLesenUseCase(
      final AngebotseinstellungenRepository bestand,
      final Angebotsnummernkreis nummernkreis,
      final Clock clock) {
    this.bestand = bestand;
    this.nummernkreis = nummernkreis;
    this.clock = clock;
  }

  /** Die Einstellungen und die naechste Nummer ihres Zaehlerjahrs. */
  public AngebotseinstellungenMitNummer lese() {
    final Angebotseinstellungen einstellungen = bestand.lies();
    final int zaehlerjahr =
        einstellungen.nummerMuster().zaehlerjahr(Nummernvorgabe.laufendesJahr(clock));
    return new AngebotseinstellungenMitNummer(
        einstellungen, nummernkreis.lies(zaehlerjahr), bestand.stand().version());
  }
}
