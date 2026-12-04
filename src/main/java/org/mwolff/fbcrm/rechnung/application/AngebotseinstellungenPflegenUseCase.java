package org.mwolff.fbcrm.rechnung.application;

import java.time.Clock;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.AngebotseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotsnummernkreis;
import org.mwolff.fbcrm.rechnung.domain.Zeilenstand;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Das Fortschreiben der Einstellungen zur Angebotsnummer (fachliche Quelle #504, Kriterien 16 und
 * 17; Plan #578, E4, E14, E20).
 *
 * <p>Gebaut wie {@link RechnungseinstellungenPflegenUseCase}, in derselben Reihenfolge: zuerst der
 * vorgelegte Stand ({@link AngebotseinstellungenGeaendert}), dann die Frage, ob ein Angebot die
 * Nummer schon traegt, die mit eingereichtem Muster und eingereichter Zahl entstuende ({@link
 * NaechsteAngebotsnummerSchonVergeben}, geprueft in {@link Nummernvorgabe}), dann das Schreiben.
 * Der Zaehler wird unter dem Zaehlerjahr des <b>eingereichten</b> Musters gesetzt.
 *
 * <p><b>Vor allem anderen die Sperre der Einstellungszeile</b> (Issue #621): Die Erzeugung eines
 * Angebotsdokuments nimmt dieselbe Sperre, bevor sie eine Nummer zieht ({@link
 * AngebotseinstellungenRepository#sperre()}), die Sperrfolge ist in beiden Faellen Einstellungen →
 * Angebotskreis. Ohne sie fand die Pruefung eine gerade gezogene, noch nicht festgeschriebene
 * Nummer unvergeben, und das Setzen des Zaehlers wartete nur auf die Jahreszeile, um ihn danach auf
 * die vergebene Nummer zurueckzusetzen — jede weitere erste Erzeugung scheiterte dann an ihr. Mit
 * der Sperre wartet das Speichern, bis die Vergabe festgeschrieben ist, und weist ihre Nummer ab.
 *
 * <p>Beruehrt werden nur {@code angebot_einstellungen} und {@code angebot_nummernkreis}; die
 * Einstellungen und der Kreis der Rechnung bleiben, wie sie sind (Kriterium 17). Wer speichern
 * darf, entscheidet die Zugangsregel und nicht dieser Anwendungsfall (E15).
 */
@Service
@Transactional
public class AngebotseinstellungenPflegenUseCase {

  private final AngebotseinstellungenRepository bestand;
  private final Angebotsnummernkreis nummernkreis;
  private final AngebotRepository angebote;
  private final Clock clock;

  public AngebotseinstellungenPflegenUseCase(
      final AngebotseinstellungenRepository bestand,
      final Angebotsnummernkreis nummernkreis,
      final AngebotRepository angebote,
      final Clock clock) {
    this.bestand = bestand;
    this.nummernkreis = nummernkreis;
    this.angebote = angebote;
    this.clock = clock;
  }

  /**
   * Schreibt die neuen Einstellungen fort und setzt den Zaehler ihres Zaehlerjahrs.
   *
   * @param einstellungen die eingereichten Einstellungen, an der Schnittstelle bereits geprueft
   * @param naechsteNummer die eingereichte naechste laufende Nummer, ab 1
   * @param version der vorgelegte Stand aus {@code If-Match}
   * @param konto Kennung des handelnden Kontos
   * @return der neue Stand samt Nummer und erhoehter Version
   * @throws AngebotseinstellungenGeaendert wenn die Zeile inzwischen einen anderen Stand hat
   * @throws NaechsteAngebotsnummerSchonVergeben wenn die Nummer eine vergebene Angebotsnummer
   *     ergaebe
   */
  public AngebotseinstellungenMitNummer pflege(
      final Angebotseinstellungen einstellungen,
      final int naechsteNummer,
      final long version,
      final long konto) {
    AngebotseinstellungenGeaendert.pruefe(bestand.sperre(), version, konto);
    final int zaehlerjahr =
        Nummernvorgabe.pruefe(
            einstellungen.nummerMuster(),
            naechsteNummer,
            clock,
            angebote::nummerVergeben,
            NaechsteAngebotsnummerSchonVergeben::new);
    final Zeilenstand gespeichert =
        bestand.speichere(einstellungen, clock.instant(), version, konto);
    nummernkreis.setze(zaehlerjahr, naechsteNummer);
    return new AngebotseinstellungenMitNummer(einstellungen, naechsteNummer, gespeichert.version());
  }
}
