package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Iban;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Kaeufer;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Position;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Verkaeufer;
import org.mwolff.fbcrm.rechnung.application.RechnungDruckdaten.Druckposition;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungsposition;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Macht aus einer gestellten Rechnung das, was auf ihrem Beleg steht (Plan #169, E7).
 *
 * <p>Die Uebersetzung steht fuer sich und nicht im Anwendungsfall: Sie ist eine reine Rechnung ohne
 * Bestand und ohne Uhr, und genau so ist sie auch pruefbar. {@link RechnungDruckdaten} bleibt
 * dafuer, was es ist — eine Beschreibung des Dokuments, die weder eine Rechnung noch eine Uhr
 * kennt.
 *
 * <p><b>Jede Angabe kommt aus der festgeschriebenen Rechnung</b> und keine aus den Einstellungen
 * von jetzt: Steuersatz, Zahlungsziel und die beiden Kopien von Empfaenger und Absender stehen ab
 * dem Stellen an ihr (#160, Kriterium 14). Netto, Steuer und Brutto rechnet die Rechnung selbst
 * nach der einen Regel in {@code Geldrechnung}; sie gehen als fertige Zahlen hinein, damit auf dem
 * Beleg die Zahl steht, mit der gerechnet wurde.
 *
 * <p>Die {@code requireNonNull} sind kein Misstrauen gegen den Bestand, sondern die Stelle, an der
 * aus „kann fehlen" ein „steht fest" wird: Eine gestellte Rechnung traegt Nummer, Satz, Ziel und
 * beide Kopien — der CHECK {@code rechnung_gestellt} in {@code V18__rechnung.sql} laesst nichts
 * anderes zu —, aber die Felder sind an der Rechnung als Ganzes {@code @Nullable}, weil ein Entwurf
 * sie noch nicht hat.
 *
 * <p>Aus derselben Rechnung entstehen auch die {@link ERechnungsdaten} (Plan #461, E19): ein Record
 * je Ausgabe. Fuer sie kommen IBAN, Kontoinhaber und das Laenderkuerzel des Kunden dazu, die eine
 * E-Rechnung verlangt; dass sie vorliegen, prueft das Stellen, bevor es festschreibt.
 *
 * <p><b>Die Stornorechnung</b> bekommt ihre Ursprungsrechnung mit (Plan #514, E8): Aus ihr entsteht
 * der {@link Stornobezug} mit Nummer und Datum, und er ist das einzige Signal des Stornos fuer
 * Druck und E-Rechnung. Eine Stornorechnung hat nichts zu zahlen; ihre E-Rechnung traegt darum
 * weder Faelligkeit noch Zahlungsbedingung (E7). Ihr Vorzeichen setzt die Domaene beim Bauen der
 * Stornorechnung, hier wird nichts negiert.
 *
 * <p><b>Ohne Mehrwertsteuer</b> (Plan #544, E15) traegt der Beleg den Hinweis, den das Stellen
 * festgeschrieben hat. Beide USt-IdNrn. druckt er nur beim Grund „Geschäftskunde im EU-Ausland":
 * die des Kunden aus seiner Kopie, die eigene aus den Absenderangaben (#542, Kriterium 4). Die
 * E-Rechnung bekommt Grund, Hinweis und die USt-IdNr. des Kunden immer mit; welche Steuerkategorie
 * daraus wird und wo eine USt-IdNr. stehen darf, entscheidet ihr Schreiber (E10).
 */
final class Rechnungsbeleg {

  private Rechnungsbeleg() {}

  /**
   * Alles, was auf dem Dokument dieser Rechnung steht.
   *
   * @param gestellt eine gestellte Rechnung
   * @param ursprung bei einer Stornorechnung die Rechnung, die sie aufhebt, sonst {@code null}
   */
  static RechnungDruckdaten druckdaten(final Rechnung gestellt, final @Nullable Rechnung ursprung) {
    final BigDecimal satz = Objects.requireNonNull(gestellt.steuersatz());
    final Belegabsender absender = Objects.requireNonNull(gestellt.absender());
    final Belegempfaenger empfaenger = Objects.requireNonNull(gestellt.empfaenger());
    final boolean mitUmsatzsteuerIds =
        gestellt.steuerbefreiung() == Steuerbefreiung.GESCHAEFTSKUNDE_EU;
    return new RechnungDruckdaten(
        absender,
        empfaenger,
        Objects.requireNonNull(gestellt.nummer()),
        gestellt.rechnungDatum(),
        gestellt.leistungszeitraum(),
        gestellt.positionen().stream().map(Rechnungsbeleg::zeile).toList(),
        gestellt.netto(),
        satz,
        gestellt.steuer(satz),
        gestellt.brutto(satz),
        Objects.requireNonNull(gestellt.zahlungszielTage()),
        stornobezug(ursprung),
        gestellt.steuerhinweis(),
        mitUmsatzsteuerIds ? empfaenger.umsatzsteuerId() : null,
        mitUmsatzsteuerIds ? absender.umsatzsteuerId() : null);
  }

  /* Nummer und Datum der Ursprungsrechnung; ohne Ursprung gibt es keinen Bezug. */
  private static @Nullable Stornobezug stornobezug(final @Nullable Rechnung ursprung) {
    if (ursprung == null) {
      return null;
    }
    return new Stornobezug(Objects.requireNonNull(ursprung.nummer()), ursprung.rechnungDatum());
  }

  private static Druckposition zeile(final Rechnungsposition position) {
    return new Druckposition(
        position.menge(),
        position.einheit(),
        position.bezeichnung(),
        position.einzelpreis(),
        position.betrag());
  }

  /**
   * Alles, was in der E-Rechnung dieser Rechnung steht (Plan #461, E19).
   *
   * <p>Die Faelligkeit ist das Rechnungsdatum plus das Zahlungsziel, die Zahlungsbedingung der
   * Satz, der gedruckt wird (E8). Eine Stornorechnung traegt beides nicht (Plan #514, E7).
   *
   * @param gestellt eine gestellte Rechnung, deren Kopien IBAN, Kontoinhaber und Laenderkuerzel
   *     tragen
   * @param ursprung bei einer Stornorechnung die Rechnung, die sie aufhebt, sonst {@code null}
   */
  static ERechnungsdaten erechnungsdaten(
      final Rechnung gestellt, final @Nullable Rechnung ursprung) {
    final BigDecimal satz = Objects.requireNonNull(gestellt.steuersatz());
    final int zahlungsziel = Objects.requireNonNull(gestellt.zahlungszielTage());
    final @Nullable Stornobezug bezug = stornobezug(ursprung);
    return new ERechnungsdaten(
        Objects.requireNonNull(gestellt.nummer()),
        gestellt.rechnungDatum(),
        gestellt.leistungszeitraum(),
        verkaeufer(Objects.requireNonNull(gestellt.absender())),
        kaeufer(Objects.requireNonNull(gestellt.empfaenger())),
        gestellt.positionen().stream().map(Rechnungsbeleg::position).toList(),
        gestellt.netto(),
        satz,
        gestellt.steuer(satz),
        gestellt.brutto(satz),
        bezug == null ? gestellt.rechnungDatum().plusDays(zahlungsziel) : null,
        bezug == null ? Belegschreibweisen.zahlungssatz(zahlungsziel) : null,
        bezug,
        gestellt.steuerbefreiung(),
        gestellt.steuerhinweis());
  }

  private static Verkaeufer verkaeufer(final Belegabsender absender) {
    return new Verkaeufer(
        absender.name(),
        absender.anschrift(),
        absender.steuernummer(),
        absender.umsatzsteuerId(),
        new Iban(Objects.requireNonNull(absender.iban())),
        absender.bic(),
        Objects.requireNonNull(absender.kontoinhaber()));
  }

  private static Kaeufer kaeufer(final Belegempfaenger empfaenger) {
    return new Kaeufer(
        empfaenger.firma(),
        empfaenger.anschrift(),
        Objects.requireNonNull(empfaenger.landKuerzel()),
        empfaenger.umsatzsteuerId());
  }

  private static Position position(final Rechnungsposition position) {
    return new Position(
        position.bezeichnung(),
        position.menge(),
        position.einheit(),
        position.einzelpreis(),
        position.betrag());
  }
}
