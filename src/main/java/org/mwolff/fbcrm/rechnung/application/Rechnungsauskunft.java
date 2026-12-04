package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.firma.application.FirmaNichtGefunden;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.rechnung.domain.AbgerechneteMengen;
import org.mwolff.fbcrm.rechnung.domain.Abrechnungsstand;
import org.mwolff.fbcrm.rechnung.domain.NachgetrageneRechnung;
import org.mwolff.fbcrm.rechnung.domain.NachgetrageneRechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungsposition;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Was die Rechnung anderen Modulen ueber ihre gestellten Rechnungen sagt (Plan #208, E5).
 *
 * <p><b>Zwei Tueren fuer das Gestellte.</b> {@link #gestellte(LocalDate)} ist die Tuer der
 * Startseite (#206): Sie braucht dreierlei — die Summe der gestellten Rechnungen je Monat
 * (Kriterium 7; Plan #274, E4), die schon abgerechneten Mengen je Angebotsposition (Kriterium 5)
 * und die noch offenen Rechnungen selbst (Issue #285). {@link #gestellteRechnungen()} ist die Tuer
 * des Jahresabschlusses (Plan #288, E4): die gestellten Rechnungen einzeln, je Rechnung mit
 * Steuersatz und Firma, die die Verdichtung je Monat verliert. Beides geht ueber diese Klasse und
 * nicht ueber {@link RechnungRepository}: Der Port gehoert diesem Modul, und ein fremdes Modul, das
 * ihn selbst aufriefe, muesste den Zustand einer Rechnung, den geltenden Steuersatz, die
 * Rundungsregel und den Weg zum Firmennamen kennen.
 *
 * <p><b>Die dritte Tuer</b> ist die des Forecasts (Plan #303, E3): {@link #abgerechneteMengen()}
 * nennt je Angebotsposition die schon abgerechnete Menge und zaehlt dabei — anders als {@link
 * #gestellte(LocalDate)} — die Entwuerfe mit. Der Forecast zeigt den Rest des {@link
 * Abrechnungsstand} und nicht den Umsatz (#302, Kriterium 3); summiert wird darum an derselben
 * Stelle wie dort, in {@link AbgerechneteMengen}. Was im folgenden Absatz ueber die Beschraenkung
 * auf gestellte Rechnungen steht, gilt fuer die beiden ersten Tueren.
 *
 * <p><b>Nur gestellte Rechnungen</b> — anders als {@link Abrechnungsstand}, der Entwuerfe
 * mitzaehlt, damit ein zweiter Entwurf dieselbe Menge nicht noch einmal als offen zeigt (#160,
 * Kriterium 6). Hier geht es um das Gegenteil: Was abgerechnet <b>ist</b>, ist das, was draussen
 * ist (#206, Antwort 6). Gefragt wird dafuer {@link
 * org.mwolff.fbcrm.rechnung.domain.Rechnungszustand#istGestellt()}: Eine bezahlte oder
 * abgeschriebene Rechnung ist draussen und bleibt in beiden Antworten (Issue #253) — sie aus der
 * Monatsabrechnung fallen zu lassen hiesse, den Umsatz des Monats mit dem Zahlungseingang zu
 * verwechseln, und ihre Mengen freizugeben zeigte abgerechnete Leistung wieder als offen.
 *
 * <p><b>Das Storno</b> (Plan #514, E3): Die stornierte Rechnung und die Stornorechnung sind
 * gestellt und zaehlen in Monat, Jahresliste und Umsatz — die Stornorechnung mit Minus im Monat
 * ihres Datums. Offen ist keine von beiden ({@link Rechnungszustand#istOffen()}), und Mengen
 * belegen beide nicht ({@link Rechnungszustand#belegtMengen()}): Ihre Positionen sind am Angebot
 * wieder offen.
 *
 * <p><b>Was noch offen ist, steht an zwei Stellen</b>: als Betrag neben der Monatsabrechnung
 * ({@link Monatsabrechnung#offenNetto()}, Issue #284) und als Liste der Rechnungen selbst ({@link
 * Gestellte#offene()}, Issue #285). Dieselbe Rechnung zaehlt in den Umsatz ihres Monats und,
 * solange sie {@link org.mwolff.fbcrm.rechnung.domain.Rechnungszustand#istOffen() offen} ist, in
 * beide Formen des Offenen. Der Betrag wird je Monat gruppiert, die Liste nicht: Sie ist der Stand
 * von heute ueber alle Monate.
 *
 * <p><b>Nachgetragene Rechnungen zaehlen in den Monat</b> ihres Rechnungsdatums, mit Netto und
 * Brutto wie erfasst und jede als eine Rechnung (Plan #259, E20; #254, Kriterium 9). Jeder Zustand
 * zaehlt, denn eine nachgetragene Rechnung ist nie Entwurf. Die Mengen je Angebotsposition beruehrt
 * sie nicht: Sie gehoert zu keinem Angebot (Kriterium 11). In der Liste der offenen Rechnungen
 * steht sie neben der geschriebenen und nur durch ihre Art unterschieden.
 *
 * <p><b>Ein Durchlauf je Tuer.</b> {@link #gestellte(LocalDate)} liest {@link
 * RechnungRepository#findAlle()} genau einmal und rechnet ihre drei Antworten daraus; drei Methoden
 * waeren drei Zuege durch dieselben Daten (Plan #208, E5). Die zweite Tuer kostet einen eigenen
 * Durchlauf, und das ist billiger als die Alternative: {@link Gestellte} um eine Zeile je Rechnung
 * zu erweitern, liesse jeden Aufruf der Startseite Zeilen bauen und Firmennamen fuer alle
 * gestellten Rechnungen holen, die sie nie zeigt. Der Jahresabschluss wird selten aufgerufen, die
 * Startseite bei jedem Anmelden. Dieselben Betraege haelt beide Tueren zusammen, nicht ein
 * gemeinsamer Durchlauf.
 *
 * <p><b>Die Firma kommt daneben</b> ({@link Firmenblick}): Dort steht, wie der Firmenname dazukommt
 * und warum in zwei Zuegen; die Zeilen der offenen Rechnungen baut {@link OffenePosten}.
 *
 * <p><b>Der Monat ist der des Rechnungsdatums</b> und nicht der des Stellens (#206, Antwort 4). Die
 * Betraege werden je Monat verdichtet und nicht gegen einen gefragten Zeitraum gefiltert: Welchen
 * Monat oder welches Jahr sie braucht, entscheidet die Startseite, denn ihr Zeitraum ist kein
 * Begriff der Rechnung (Plan #274, E4). Die Mengen zaehlen ohne Monat: Eine Rechnung haelt nicht
 * fest, aus welchem Monat ihre Stunden stammen (Antwort 2).
 */
@Service
@Transactional(readOnly = true)
/*
 * PMD.CouplingBetweenObjects: Die Klasse ist die eine Tuer, durch die andere Module das Gestellte
 * lesen, und kennt darum beide Bestaende, Angebote, Firmen und die Einstellungen. Seit dem
 * Kleinunternehmer (Plan #608, E4) geht der geltende Satz aus den ganzen Einstellungen hervor und
 * nicht mehr aus ihrem Satz allein; der eine zusaetzliche Typ hebt die Zahl auf 21. Die Tuer zu
 * teilen, gaebe den Aufrufern die Regeln zurueck, die sie hier nicht kennen sollen.
 */
@SuppressWarnings("PMD.CouplingBetweenObjects")
public class Rechnungsauskunft {

  private final RechnungRepository bestand;
  private final NachgetrageneRechnungRepository nachtraege;
  private final RechnungseinstellungenRepository einstellungen;
  private final AngebotRepository angebote;
  private final FirmaRepository firmen;

  Rechnungsauskunft(
      final RechnungRepository rechnungen,
      final NachgetrageneRechnungRepository nachtraege,
      final RechnungseinstellungenRepository einstellungen,
      final AngebotRepository angebote,
      final FirmaRepository firmen) {
    this.bestand = rechnungen;
    this.nachtraege = nachtraege;
    this.einstellungen = einstellungen;
    this.angebote = angebote;
    this.firmen = firmen;
  }

  /**
   * Die gestellten Rechnungen: die Abrechnung je Monat, die Mengen je Angebotsposition und die noch
   * offenen Rechnungen.
   *
   * <p>Jede Rechnung geht mit Netto, Brutto und der Anzahl 1 in den Monat ihres Rechnungsdatums
   * ein; die Abrechnung eines Monats ist die {@link Monatsabrechnung#summe Summe} seiner
   * Rechnungen. Die nachgetragenen Rechnungen gehen nur in die Abrechnung je Monat ein.
   *
   * <p>Ist eine Rechnung noch offen, traegt sie dasselbe Netto und eine 1 zusaetzlich in die
   * offenen Felder (Issue #284) und steht mit ihren Eckdaten in der Liste der offenen Rechnungen
   * (Issue #285). Eine bezahlte oder abgeschriebene traegt dort nichts bei und bleibt in Netto,
   * Brutto und Anzahl unveraendert stehen.
   *
   * <p>Jede offene Zeile traegt ihre Faelligkeit und ob sie {@code heute} ueberfaellig ist; die
   * ueberfaelligen stehen oben (Plan #587, E12). Welcher Tag heute ist, sagt der Aufrufer an seiner
   * Uhr in der Geschaeftszone (E3) — die Abrechnung je Monat und die Mengen haengen nicht daran.
   *
   * <p>Brutto entsteht je Rechnung mit dem Satz, der fuer sie gilt ({@link GeltenderSteuersatz}) —
   * demselben, mit dem die Rechnungsliste rechnet. Darum wird der Satz der aktuellen Einstellungen
   * einmal je Aufruf gelesen, auch wenn ihn im Regelfall keine gestellte Rechnung braucht: Eine
   * Rechnung ohne eigenen Satz waere sonst nicht zu rechnen (#206, Kriterium 9).
   *
   * @param heute der heutige Tag nach deutscher Zeit, fuer die Ueberfaelligkeit der offenen
   *     Rechnungen
   * @return je Monat mit mindestens einer gestellten Rechnung deren Abrechnung samt offenem Anteil,
   *     die abgerechneten Mengen ueber alle Monate und die offenen Rechnungen, ueberfaellige zuerst
   * @throws AngebotNichtGefunden wenn es das Angebot einer offenen Rechnung nicht gibt
   * @throws FirmaNichtGefunden wenn es die Firma eines solchen Angebots oder einer offenen
   *     nachgetragenen Rechnung nicht gibt — beides waere ein Widerspruch im Bestand, denn weder
   *     Angebote noch Firmen werden geloescht
   */
  public Gestellte gestellte(final LocalDate heute) {
    final Rechnungseinstellungen aktuelle = einstellungen.lies();
    final Map<YearMonth, List<Monatsabrechnung>> rechnungenJeMonat = new HashMap<>();
    final Map<Long, BigDecimal> mengen = new HashMap<>();
    final List<Rechnung> offeneEigene = new ArrayList<>();
    final List<NachgetrageneRechnung> offeneNachtraege = new ArrayList<>();
    for (final Rechnung rechnung : bestand.findAlle()) {
      if (!rechnung.zustand().istGestellt()) {
        continue;
      }
      rechnungenJeMonat
          .computeIfAbsent(YearMonth.from(rechnung.rechnungDatum()), monat -> new ArrayList<>())
          .add(
              alsAbrechnung(
                  rechnung.netto(),
                  rechnung.brutto(GeltenderSteuersatz.fuer(rechnung, aktuelle)),
                  rechnung.zustand()));
      if (rechnung.zustand().istOffen()) {
        offeneEigene.add(rechnung);
      }
      if (rechnung.zustand().belegtMengen()) {
        for (final Rechnungsposition position : rechnung.positionen()) {
          mengen.merge(position.angebotPositionId(), position.menge(), BigDecimal::add);
        }
      }
    }
    for (final NachgetrageneRechnung rechnung : nachtraege.findAlle()) {
      rechnungenJeMonat
          .computeIfAbsent(YearMonth.from(rechnung.rechnungDatum()), monat -> new ArrayList<>())
          .add(alsAbrechnung(rechnung.netto(), rechnung.brutto(), rechnung.zustand()));
      if (rechnung.zustand().istOffen()) {
        offeneNachtraege.add(rechnung);
      }
    }
    final Map<YearMonth, Monatsabrechnung> jeMonat = new HashMap<>();
    rechnungenJeMonat.forEach(
        (monat, rechnungen) -> jeMonat.put(monat, Monatsabrechnung.summe(rechnungen.stream())));
    return new Gestellte(
        jeMonat,
        mengen,
        OffenePosten.zeilen(offeneEigene, offeneNachtraege, heute, angebote, firmen));
  }

  /**
   * Die gestellten Rechnungen einzeln, je Rechnung mit Rechnungsdatum, Betraegen, Steuersatz,
   * Zustand und Firma (Plan #288, E4).
   *
   * <p>Gewaehlt werden dieselben Rechnungen wie in {@link #gestellte(LocalDate)}: die
   * geschriebenen, die {@link Rechnungszustand#istGestellt() gestellt} sind, und alle
   * nachgetragenen. Gerechnet wird mit denselben Betraegen (E5) — bei der geschriebenen Rechnung
   * Brutto ueber {@link GeltenderSteuersatz}, beim Nachtrag Netto und Brutto wie erfasst. Darum
   * ergibt die Summe ueber die Zeilen eines Zeitraums denselben Cent wie die Abrechnung seiner
   * Monate. Ein Nachtrag traegt keinen Steuersatz, und keiner wird aus seinen Betraegen abgeleitet.
   * Eine Rechnung ohne Mehrwertsteuer nennt ihren Grund (Plan #544, E12); ihr Brutto ist ihr Netto
   * (E2).
   *
   * <p>Die Reihenfolge ist keine Zusage: Wer die Zeilen liest, gruppiert und summiert sie.
   *
   * @return je gestellte Rechnung eine Zeile; leer, wo nichts gestellt ist
   * @throws AngebotNichtGefunden wenn es das Angebot einer gestellten Rechnung nicht gibt
   * @throws FirmaNichtGefunden wenn es die Firma eines solchen Angebots oder einer nachgetragenen
   *     Rechnung nicht gibt — beides waere ein Widerspruch im Bestand
   */
  public List<GestellteRechnung> gestellteRechnungen() {
    final Rechnungseinstellungen aktuelle = einstellungen.lies();
    final List<Rechnung> eigene =
        bestand.findAlle().stream().filter(rechnung -> rechnung.zustand().istGestellt()).toList();
    final List<NachgetrageneRechnung> nachgetragene = nachtraege.findAlle();
    final Firmenblick blick = Firmenblick.fuer(eigene, nachgetragene, angebote, firmen);
    return Stream.concat(
            eigene.stream().map(rechnung -> zeile(rechnung, aktuelle, blick)),
            nachgetragene.stream().map(rechnung -> zeile(rechnung, blick)))
        .toList();
  }

  /**
   * Die abgerechneten Mengen je Angebotsposition ueber alle Rechnungen, Entwuerfe wie gestellte
   * (Plan #303, E3).
   *
   * <p>Ein Durchlauf ueber {@link RechnungRepository#findAlle()} ohne Blick auf den Zustand,
   * verdichtet ueber {@link AbgerechneteMengen#aus(List)} — dieselbe Zaehlweise wie im {@link
   * Abrechnungsstand}. Nachgetragene Rechnungen beruehren die Mengen nicht: Sie gehoeren zu keinem
   * Angebot.
   *
   * @return je Angebotsposition mit mindestens einer Rechnungszeile die Summe ihrer Mengen
   */
  public Map<Long, BigDecimal> abgerechneteMengen() {
    return AbgerechneteMengen.aus(bestand.findAlle()).jePosition();
  }

  /*
   * Die Zeile einer geschriebenen Rechnung — ihr Satz ist der geltende, ihre Firma die des Angebots,
   * ihr Grund der festgeschriebene (Plan #544, E12).
   */
  private static GestellteRechnung zeile(
      final Rechnung rechnung, final Rechnungseinstellungen aktuelle, final Firmenblick blick) {
    final BigDecimal satz = GeltenderSteuersatz.fuer(rechnung, aktuelle);
    final long firmaId = blick.firmaVon(rechnung);
    return new GestellteRechnung(
        rechnung.rechnungDatum(),
        rechnung.netto(),
        rechnung.brutto(satz),
        satz,
        rechnung.zustand(),
        firmaId,
        blick.nameVon(firmaId),
        rechnung.steuerbefreiung());
  }

  /* Die Zeile eines Nachtrags — Betraege wie erfasst, kein Satz, die Firma an ihm selbst. */
  private static GestellteRechnung zeile(
      final NachgetrageneRechnung rechnung, final Firmenblick blick) {
    return new GestellteRechnung(
        rechnung.rechnungDatum(),
        rechnung.netto(),
        rechnung.brutto(),
        null,
        rechnung.zustand(),
        rechnung.firmaId(),
        blick.nameVon(rechnung.firmaId()));
  }

  /*
   * Eine einzelne gestellte Rechnung als Abrechnung ueber einen Monat: ihre Betraege, die Anzahl 1
   * und — wenn sie noch offen ist — dasselbe Netto noch einmal als offener Posten (Issue #284).
   *
   * Die eine Stelle fuer beide Aggregate, die geschriebene Rechnung und den Nachtrag: Zwei
   * Abschriften desselben Dreisatzes liefen beim ersten Nachziehen auseinander, und ein Nachtrag,
   * der seinen Ausgang anders auswertete als eine Rechnung, waere in der Kennzahl nicht erklaerbar.
   *
   * Gefragt wird Rechnungszustand#istOffen() und nicht `== GESTELLT`: Was „offen" heisst, gehoert
   * zum Zustand und nicht zu seinen Lesern.
   */
  private static Monatsabrechnung alsAbrechnung(
      final BigDecimal netto, final BigDecimal brutto, final Rechnungszustand zustand) {
    final boolean offen = zustand.istOffen();
    return new Monatsabrechnung(netto, brutto, 1, offen ? netto : BigDecimal.ZERO, offen ? 1 : 0);
  }
}
