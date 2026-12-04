package org.mwolff.fbcrm.rechnung.application;

import java.time.Clock;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Der Ausgang einer gestellten Rechnung: bezahlt, abgeschrieben, oder zurueck auf gestellt (Issue
 * #253).
 *
 * <p>Wenige Zeilen Ablauf und keine eigene Regel: Gelesen, Stand verglichen, Uebergang und
 * Zahlungsdatum geprueft, umgestellt, geschrieben. <b>Welcher Uebergang zulaessig ist, sagt die
 * eine Kantenregel</b> ({@link Rechnungszustand#ausgangswechselErlaubt}), die auch {@link
 * Rechnung#mitZustand(Rechnungszustand, LocalDate, java.time.Instant)} fragt — hier wird sie nur
 * frueher gefragt, nicht abgeschrieben.
 *
 * <p><b>Die Reihenfolge steht fest</b> (Plan #587, E5): Version, Uebergang (409), Zahlungsdatum
 * ({@link ZahlungsdatumAusserhalb}, 422), erst danach der Wechsel. So entsteht bei veraltetem Stand
 * nie eine Rueckfrage zum Datum (#507, Kriterium 18), und ein unmoeglicher Uebergang meldet sich
 * als solcher, auch wenn das Datum ebenfalls nicht passt.
 *
 * <p><b>Zuerst der Stand</b> (#411, Kriterien 4 und 5; Plan #415, E1, E14). Auch „bezahlt" und
 * „abgeschrieben" sind Zustandswechsel und darum geschuetzt: Wer auf einem alten Stand umstellt,
 * bekommt {@link RechnungGeaendert} — vor der Kantenregel der Domaene, denn der andere kann den
 * Zustand eben erst gewechselt haben. Das handelnde Konto steht danach als Urheber an der Rechnung.
 *
 * <p><b>Ohne Sperre auf der Zeile</b>, anders als beim Stellen: Hier wird keine Nummer gezogen.
 * Zwei Aufrufe auf demselben Stand faengt der Zaehler der Zeile ab ({@code @Version}); der zweite
 * scheitert beim Schreiben.
 */
@Service
@Transactional
public class RechnungZustandSetzenUseCase {

  private final RechnungRepository rechnungen;
  private final Clock clock;

  RechnungZustandSetzenUseCase(final RechnungRepository rechnungen, final Clock clock) {
    this.rechnungen = rechnungen;
    this.clock = clock;
  }

  /**
   * Stellt die Rechnung auf den neuen Zustand um und liefert sie zurueck.
   *
   * @param rechnungId Kennung der Rechnung
   * @param ziel der neue Zustand
   * @param bezahltAm das Zahlungsdatum — Pflicht bei {@code BEZAHLT}, sonst {@code null}
   * @param version der vorgelegte Stand aus {@code If-Match}
   * @param konto Kennung des handelnden Kontos
   * @throws RechnungNichtGefunden wenn es die Rechnung nicht gibt
   * @throws RechnungGeloescht wenn die Rechnung inzwischen geloescht ist (Plan #415, E16)
   * @throws RechnungGeaendert wenn die Rechnung inzwischen einen anderen Stand hat als den
   *     vorgelegten
   * @throws RechnungszustandPasstNicht wenn der Uebergang nicht zulaessig ist
   * @throws ZahlungsdatumAusserhalb wenn das Zahlungsdatum fehlt, nicht zum Ziel passt oder
   *     ausserhalb von Rechnungsdatum bis heute liegt
   */
  public Rechnung setze(
      final long rechnungId,
      final Rechnungszustand ziel,
      final @Nullable LocalDate bezahltAm,
      final long version,
      final long konto) {
    final Rechnung rechnung =
        rechnungen.findById(rechnungId).orElseThrow(RechnungNichtGefunden::new);
    Rechnungsvergleich.pruefe(rechnung, version, konto);
    if (!Rechnungszustand.ausgangswechselErlaubt(rechnung.zustand(), ziel)) {
      throw new RechnungszustandPasstNicht();
    }
    ZahlungsdatumAusserhalb.pruefe(ziel, bezahltAm, rechnung.rechnungDatum(), clock);
    return rechnungen.save(rechnung.mitZustand(ziel, bezahltAm, clock.instant()).durch(konto));
  }
}
