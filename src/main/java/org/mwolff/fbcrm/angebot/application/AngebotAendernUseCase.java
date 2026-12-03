package org.mwolff.fbcrm.angebot.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsposition;
import org.mwolff.fbcrm.common.Abrechnungsmodus;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.common.Einheit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Das Aendern eines Angebots — in jedem Status (Issue #127, Kriterium 5).
 *
 * <p>Geschrieben wird das Angebot als Ganzes: Datum, „Gueltig bis" (Plan #578, E16),
 * Ansprechpartner, Titel (Issue #317), Beschreibung, die Art und die vollstaendige Positionsliste
 * in der gewuenschten Reihenfolge (E8). Die Angebotsnummer schreibt dieser Weg nie (Plan #578, E3).
 * Die Plaetze der Positionen vergibt der Bestand daraus lueckenlos neu (E24). Die Firma bleibt, wie
 * sie ist; der Status folgt der Art.
 *
 * <p>Der Ansprechpartner geht durch {@link Ansprechpartnerwahl}: Ein neu gewaehlter muss zur Firma
 * gehoeren und aktiv sein, der bisherige bleibt wählbar.
 *
 * <p><b>Die Positionskennungen werden hier geprueft</b> und nur hier (Plan #169, E2). Eine Position
 * mit Kennung sagt „dieselbe Position wie vorher"; gueltig sind darum ausschliesslich die Kennungen
 * der Positionen des geladenen Angebots, und jede hoechstens einmal. Alles andere ist {@link
 * PositionenNichtWaehlbar} — geprueft vor dem Schreiben, damit eine abgewiesene Aenderung nichts
 * hinterlaesst. Der Bestand darf sich danach darauf verlassen: Dort ist eine fremde Kennung nur
 * noch ein Programmierfehler.
 *
 * <p><b>Berechnete Positionen sind gebunden</b> (#160, Kriterium 28). Eine Position, die in einer
 * Rechnung steht, darf nicht entfallen und weder ihre Einheit noch ihre Abrechnungsart wechseln —
 * sonst verloere die Rechnung ihren Bezug. Text, Menge, Preis und die Reihenfolge bleiben frei: Was
 * die Rechnung davon braucht, hat sie beim Anlegen festgehalten (Kriterium 9). Welche Positionen
 * das sind, sagt {@link Positionsverwendung}; das Angebot erfaehrt es ueber den Port und kennt das
 * Modul {@code rechnung} nicht (Plan #169, E1, E12). Geprueft wird wie die Kennungen vor dem
 * Schreiben.
 *
 * <p><b>Die Art des Angebots wechselt hier</b> (Issue #227, Kriterium 8 von #207), und zwar nur,
 * solange aus dem Angebot keine Rechnung entstanden ist — das sagt {@link Rechnungsbindung}, sonst
 * ist es {@link KennzeichenNichtAenderbar}. Mit der Art wandert der Status in deren Reihe ({@code
 * Angebot.umgestellt(...)}).
 *
 * <p><b>Die Pflicht der vier Angaben haengt an der Zielart</b> (E7, E8). Ein Angebot an einen
 * Kunden braucht je Position Menge, Einheit, Preis und Abrechnungsart — fehlt eine, ist das {@link
 * Positionsangaben}. Die interne Arbeit braucht keine davon: Eine vorhandene Position behaelt ihre
 * gespeicherten Werte, eine neue bekommt {@code AUFWAND}, {@code STUNDE} und zweimal 0. So bleiben
 * die vier Spalten pflichtig, und ein Wechsel nach innen und zurueck verliert keine Zahl.
 *
 * <p><b>Eine bebuchte Position zwingt beim Wechsel nach aussen zu Stunden</b> (Issue #228). Wird
 * ein internes Angebot eines an einen Kunden, muss eine Position mit erfasster Arbeitszeit nach
 * {@code AUFWAND} in {@code STUNDE} abrechnen — sonst stuende die Zeit an einer Position, die sie
 * nach den Regeln der Zeiterfassung nicht tragen darf, und der Abrechnungsstand zeigte sie mit 0,00
 * Stunden. Welche Positionen Zeit tragen, sagt {@link Zeitbindung}; das Angebot erfaehrt es ueber
 * den Port und kennt das Modul {@code arbeitszeit} nicht (Plan #218, E6). Geprueft wird allein der
 * Wechsel <b>intern → extern</b> (E19): Der Weg nach innen nimmt keiner Position ihre Stunden, und
 * das Entfernen einer bebuchten Position scheitert weiter am Fremdschluessel.
 *
 * <p><b>Eine geloeschte Zeit sperrt keine Position</b> (Plan #415, E17). Ein geloeschter
 * Zeiteintrag steht gekennzeichnet weiter an seiner Zeile und zeigt auf seine Position. Bevor das
 * Angebot geschrieben wird, entfernt {@link Zeitbindung} solche Eintraege auf den Positionen hart,
 * die die Einreichung nicht mehr nennt — erst nach allen Pruefungen, damit eine abgewiesene
 * Aenderung nichts hinterlaesst. Wer keine Position entfernt, bemueht den Port nicht.
 *
 * <p><b>Das Leistungsjahr einer Position wird hier bestimmt</b> (#302, Kriterium 4; Plan #303, E2).
 * Eine gespeicherte Position behaelt ihr bisheriges Jahr, eine neue ist mit dem Jahr des
 * eingereichten Angebotsdatums vorbelegt. Die Vorbelegung gilt nur beim Anlegen: Wer spaeter das
 * Angebotsdatum aendert, verschiebt kein Jahr. Die Regel gilt fuer beide Zielarten gleichermassen,
 * damit ein Angebot, das nach innen und zurueck gestellt wird, sein Jahr wiederfindet.
 *
 * <p><b>Der Leistungsmonat ist freiwillig</b> (#483, Kriterien 1 und 2; Plan #484, A4). Am Angebot
 * an einen Kunden gilt allein der eingereichte Monat: Fehlt er, steht die Position ohne Monat —
 * auch eine gespeicherte, damit sich ein gewaehlter Monat zuruecksetzen laesst. Eine Vorbelegung
 * wie beim Jahr gibt es nicht. Die interne Arbeit zeigt keinen Monat: Eine neue Position bekommt
 * keinen, eine vorhandene behaelt ihren gespeicherten, und ein eingereichter Monat wird dort
 * uebergangen — so findet ein Angebot, das nach innen und zurueck gestellt wird, ihn wieder.
 *
 * <p><b>Am stornierten Angebot aendert sich nichts</b> (#330, Kriterium 10; Issue #334):
 * Positionen, Titel und Beschreibung bleiben, wie sie zum Storno standen, und die Aenderung weist
 * mit {@link AngebotStorniert} ab. Kommentare und Anlagen sind davon nicht beruehrt — sie laufen
 * ueber eigene Anwendungsfaelle und entstehen weiter.
 *
 * <p><b>Zuerst der Stand</b> (#411, Kriterium 1; Plan #415, E1, E9). Bevor irgendeine fachliche
 * Regel gefragt wird, vergleicht der Anwendungsfall den vorgelegten Stand mit dem des Angebots: Wer
 * auf einem alten Stand speichert, bekommt {@link AngebotGeaendert} mit Urheber und Zeitpunkt der
 * fremden Aenderung — und nicht eine Abweisung zu Angaben, die ein anderer inzwischen geaendert
 * hat. Das Angebot zaehlt als Ganzes, Kopf und Positionen tragen eine Version (E9). Das handelnde
 * Konto steht danach als Urheber am Angebot (E14).
 *
 * <p><b>„Gueltig bis" liegt nicht vor dem Angebotsdatum</b> (Plan #578, E16). Geprueft wird hier
 * gegen das eingereichte Datum, damit die Regel auch greift, wenn nur das Angebotsdatum geaendert
 * wird, und der Anwender die Meldung am Feld liest ({@link GueltigBisVorAngebotsdatum}). Das
 * Fachobjekt und der CHECK der Migration halten dieselbe Regel als letzte Wachen.
 *
 * <p><b>Die Reihenfolge der Pruefungen</b> ist Absicht: erst das Angebot und sein Stand, dann das
 * Storno, dann „Gueltig bis", dann der Ansprechpartner, die Positionskennungen, die
 * Rechnungsbindung beim Artwechsel, die Bindung der berechneten Positionen, die Angaben nach
 * Zielart und zuletzt die erfasste Arbeitszeit. Das Storno steht vor allen uebrigen, weil es die
 * gruendlichste Aussage ist: Am stornierten Angebot geht gar keine Aenderung durch, und wer eine
 * versucht, soll das erfahren und nicht zuerst einen Fehler zu einer Angabe bekommen, deren
 * Korrektur ihm danach nichts nuetzte. Aus demselben Grund steht die Sperre aus Kriterium 8 vor den
 * Feldpruefungen — wer bei bestehender Rechnung umstellen will, soll das erfahren und nicht zuerst
 * vier Feldfehler zu Positionen bekommen, die er gar nicht aendern wollte.
 */
/*
 * PMD.TooManyMethods: Fuenf Pruefungen, die Freigabe entfallender Positionen, vier Uebersetzer
 * einer Positionsangabe und die Regel fuer ihr Leistungsjahr ergeben zusammen mit dem einen
 * oeffentlichen Weg mehr als die zehn Methoden der Schwelle. Jede Pruefung traegt hier ihren Namen
 * und ihre Begruendung — sie zusammenzuziehen hiesse, die Reihenfolge der Abweisungen in einer
 * langen Methode zu verstecken, und sie auf mehrere Klassen zu verteilen hiesse, denselben
 * geladenen Stand und dieselbe Einreichung durch mehrere Haende zu geben. Beides waere schlechter
 * zu lesen als die Folge kleiner, benannter Schritte an einer Stelle — dasselbe Vorgehen wie bei
 * {@code Rechnungslayout}.
 */
@SuppressWarnings("PMD.TooManyMethods")
@Service
@Transactional
public class AngebotAendernUseCase {

  /** Menge und Einzelpreis einer neuen Position der internen Arbeit (E8). */
  private static final BigDecimal OHNE_ZAHL = BigDecimal.ZERO;

  private final AngebotRepository angebote;
  private final Ansprechpartnerwahl wahl;
  private final Positionsverwendung verwendung;
  private final Rechnungsbindung bindung;
  private final Zeitbindung zeit;
  private final Clock clock;

  AngebotAendernUseCase(
      final AngebotRepository angebote,
      final Ansprechpartnerwahl wahl,
      final Positionsverwendung verwendung,
      final Rechnungsbindung bindung,
      final Zeitbindung zeit,
      final Clock clock) {
    this.angebote = angebote;
    this.wahl = wahl;
    this.verwendung = verwendung;
    this.bindung = bindung;
    this.zeit = zeit;
    this.clock = clock;
  }

  /**
   * Aendert das Angebot und liefert es in seinem neuen Stand.
   *
   * @param angebotId Kennung des Angebots
   * @param daten die eingereichten Angaben samt vollstaendiger Positionsliste, vorgelegtem Stand
   *     und handelndem Konto
   * @throws AngebotNichtGefunden wenn es das Angebot nicht gibt
   * @throws AngebotGeaendert wenn das Angebot inzwischen einen anderen Stand hat als den
   *     vorgelegten (Plan #415, E1)
   * @throws AngebotStorniert wenn das Angebot storniert ist (Kriterium 10)
   * @throws GueltigBisVorAngebotsdatum wenn „Gueltig bis" vor dem eingereichten Angebotsdatum liegt
   * @throws AnsprechpartnerNichtWaehlbar wenn der gewaehlte Ansprechpartner nicht zur Wahl steht
   * @throws PositionenNichtWaehlbar wenn eine Positionskennung nicht zu diesem Angebot gehoert oder
   *     zweimal eingereicht wurde
   * @throws PositionInRechnungVerwendet wenn eine Position, die in einer Rechnung steht, fehlt oder
   *     ihre Einheit oder ihre Abrechnungsart wechselt
   * @throws KennzeichenNichtAenderbar wenn die Art wechseln soll, obwohl eine Rechnung besteht
   * @throws Positionsangaben wenn einer Position Angaben fehlen, die ihre Zielart verlangt, oder
   *     wenn eine Position mit erfasster Arbeitszeit beim Wechsel nach aussen nicht nach Aufwand in
   *     Stunden abrechnet
   */
  public Angebot aendere(final long angebotId, final AngebotDaten daten) {
    final Angebot angebot = angebote.findById(angebotId).orElseThrow(AngebotNichtGefunden::new);
    Bearbeitungskonflikt.pruefe(
        daten.version(),
        angebot.version(),
        () ->
            new AngebotGeaendert(
                angebot.geaendertVon(), daten.geaendertVon(), angebot.updatedAt()));
    if (angebot.storniert()) {
      throw new AngebotStorniert();
    }
    pruefeGueltigBis(daten);
    wahl.pruefe(angebot.firmaId(), daten.ansprechpartnerId(), angebot.ansprechpartnerId());
    pruefeKennungen(daten.positionen(), angebot.positionen());
    pruefeArt(angebotId, daten.intern(), angebot.intern());
    pruefeBindung(
        verwendung.verwendeteKennungen(angebotId), daten.positionen(), angebot.positionen());
    final List<Angebotsposition> positionen =
        nachZielart(
            daten.positionen(),
            angebot.positionen(),
            daten.intern(),
            Year.from(daten.angebotDatum()));
    pruefeZeit(daten, angebot.intern());
    gibEntfallendeFrei(daten.positionen(), angebot.positionen());
    final Instant jetzt = clock.instant();
    return angebote.save(
        angebot
            .umgestellt(daten.intern(), jetzt)
            .geaendert(
                daten.angebotDatum(),
                daten.gueltigBis(),
                daten.ansprechpartnerId(),
                daten.titel(),
                daten.beschreibung(),
                positionen,
                jetzt)
            .durch(daten.geaendertVon()));
  }

  /*
   * „Gueltig bis" gegen das eingereichte Angebotsdatum (E16) — beide kommen aus der Einreichung,
   * die Maske schickt das Angebot als Ganzes. Die Frage selbst beantwortet die Einreichung.
   */
  private static void pruefeGueltigBis(final AngebotDaten daten) {
    if (daten.gueltigBisVorAngebotsdatum()) {
      throw new GueltigBisVorAngebotsdatum();
    }
  }

  /*
   * Die eingereichten Kennungen gegen die des geladenen Angebots. Geprueft wird die ganze Liste,
   * bevor irgendetwas geschrieben wird; eine Position ohne Kennung ist neu und geht durch.
   */
  private static void pruefeKennungen(
      final List<Positionsangabe> eingereicht, final List<Angebotsposition> vorhanden) {
    final Set<Long> offen =
        vorhanden.stream().map(Angebotsposition::id).collect(Collectors.toCollection(HashSet::new));
    for (final Positionsangabe angabe : eingereicht) {
      final Long kennung = angabe.id();
      // remove statt contains: Eine zweimal eingereichte Kennung faellt beim zweiten Mal durch.
      if (kennung != null && !offen.remove(kennung)) {
        throw new PositionenNichtWaehlbar();
      }
    }
  }

  /*
   * Die Positionen, die die Einreichung nicht mehr nennt, von geloeschter Zeit befreien (E17).
   * Nicht geloeschte Zeit bleibt stehen; an ihr scheitert das Entfernen wie bisher.
   */
  private void gibEntfallendeFrei(
      final List<Positionsangabe> eingereicht, final List<Angebotsposition> vorhanden) {
    final Set<Long> entfallend =
        vorhanden.stream()
            .map(Angebotsposition::requireId)
            .collect(Collectors.toCollection(HashSet::new));
    eingereicht.forEach(angabe -> entfallend.remove(angabe.id()));
    if (!entfallend.isEmpty()) {
      zeit.entferneGeloeschte(Set.copyOf(entfallend));
    }
  }

  /*
   * Die Art wechselt nur, solange keine Rechnung besteht (Kriterium 8). Gefragt wird allein beim
   * Wechsel: Wer nur den Text aendert, soll die Rechnungen seines Angebots nicht lesen lassen.
   */
  private void pruefeArt(final long angebotId, final boolean ziel, final boolean bisher) {
    if (ziel != bisher && bindung.rechnungVorhanden(angebotId)) {
      throw new KennzeichenNichtAenderbar();
    }
  }

  /*
   * Eine Position mit erfasster Arbeitszeit muss nach Aufwand in Stunden abrechnen, sobald das
   * Angebot eines an einen Kunden wird (Kriterium 8, E19). Gefragt wird allein bei diesem einen
   * Wechsel: Der Weg nach innen nimmt keiner Position ihre Stunden, und wer nichts umstellt, soll
   * die erfassten Zeiten seiner Positionen gar nicht erst lesen lassen. Eine Position ohne Kennung
   * ist neu und kann darum keine Zeit tragen.
   */
  private void pruefeZeit(final AngebotDaten daten, final boolean bisherIntern) {
    if (daten.intern() || !bisherIntern) {
      return;
    }
    // Erst die Positionen mit Kennung aussondern: Nur die koennen Zeit tragen, und danach ist die
    // Kennung ueberall ein long — eine unveraenderliche Menge weist contains(null) ohnehin mit
    // einer NullPointerException ab.
    final List<Positionsangabe> gespeicherte =
        daten.positionen().stream().filter(angabe -> angabe.id() != null).toList();
    final Set<Long> bebucht =
        zeit.mitZeit(
            gespeicherte.stream()
                .map(Positionsangabe::requireId)
                .collect(Collectors.toUnmodifiableSet()));
    for (final Positionsangabe angabe : gespeicherte) {
      if (bebucht.contains(angabe.requireId()) && !nachAufwandInStunden(angabe)) {
        throw Positionsangaben.zeitBrauchtAufwandInStunden(angabe.bezeichnung());
      }
    }
  }

  /*
   * Die erfasste Zeit sind Stunden: AUFWAND allein genuegt nicht, und ein Festpreis kennt sie gar
   * nicht. Gelesen wird aus der Einreichung, und die ist hier vollstaendig — nachZielart hat die
   * vier Angaben schon verlangt, weil die Zielart ein Angebot an einen Kunden ist.
   */
  private static boolean nachAufwandInStunden(final Positionsangabe angabe) {
    return angabe.abrechnungsmodus() == Abrechnungsmodus.AUFWAND
        && angabe.einheit() == Einheit.STUNDE;
  }

  /*
   * Die gebundenen Positionen gegen die eingereichte Liste. Gelesen wird vom gespeicherten Angebot
   * aus und nicht von der Einreichung: Eine gebundene Position, die dort fehlt, faellt nur so auf.
   * Die Bezeichnung der Meldung kommt aus demselben Grund vom gespeicherten Stand.
   */
  private static void pruefeBindung(
      final Set<Long> verwendet,
      final List<Positionsangabe> eingereicht,
      final List<Angebotsposition> vorhanden) {
    final Map<Long, Positionsangabe> jetzt = new HashMap<>();
    for (final Positionsangabe angabe : eingereicht) {
      // Eine Angabe ohne Kennung ist neu und kann darum keine gebundene Position fortschreiben.
      // requireId() statt der schon gelesenen Kennung: Der Schluessel ist hier ein long, und so
      // sagt die Zeile selbst, dass sie nur fuer gespeicherte Positionen gilt. Ohne das waere die
      // Pruefung wirkungslos — eine HashMap nimmt null als Schluessel an, und gelesen wird die
      // Abbildung allein mit der Kennung einer gespeicherten Position.
      if (angabe.id() != null) {
        jetzt.put(angabe.requireId(), angabe);
      }
    }
    for (final Angebotsposition gebunden : vorhanden) {
      final long kennung = gebunden.requireId();
      if (verwendet.contains(kennung) && !unveraendert(jetzt.get(kennung), gebunden)) {
        throw new PositionInRechnungVerwendet(gebunden.bezeichnung());
      }
    }
  }

  /*
   * Ob die gebundene Position die Einreichung unbeschadet uebersteht: Sie muss ueberhaupt dabei
   * sein, und Einheit wie Abrechnungsart muessen dieselben bleiben. Alles Uebrige darf sich aendern.
   * Eine Einreichung, die beide weglaesst, gilt dabei als Wechsel — ein gebundenes Angebot ist
   * immer eines an einen Kunden (nur dort entsteht eine Rechnung), und dort sind beide Pflicht.
   */
  private static boolean unveraendert(
      final @Nullable Positionsangabe eingereicht, final Angebotsposition gebunden) {
    return eingereicht != null
        && eingereicht.einheit() == gebunden.einheit()
        && eingereicht.abrechnungsmodus() == gebunden.abrechnungsmodus();
  }

  /*
   * Aus jeder Angabe eine vollstaendige Position — nach der Zielart und nach dem Zusammenfuehren mit
   * der gespeicherten Position (E7, E8). Der Platz in der Liste geht in den Feldnamen der Meldung
   * ein, darum die Zaehlung und nicht ein Stream.
   */
  private static List<Angebotsposition> nachZielart(
      final List<Positionsangabe> eingereicht,
      final List<Angebotsposition> vorhanden,
      final boolean intern,
      final Year vorbelegt) {
    final Map<Long, Angebotsposition> gespeichert = new HashMap<>();
    for (final Angebotsposition position : vorhanden) {
      gespeichert.put(position.id(), position);
    }
    final List<Angebotsposition> positionen = new ArrayList<>(eingereicht.size());
    for (int platz = 0; platz < eingereicht.size(); platz++) {
      positionen.add(position(eingereicht.get(platz), gespeichert, intern, platz, vorbelegt));
    }
    return positionen;
  }

  private static Angebotsposition position(
      final Positionsangabe angabe,
      final Map<Long, Angebotsposition> gespeichert,
      final boolean intern,
      final int platz,
      final Year vorbelegt) {
    if (!intern) {
      return fuerKunden(angabe, platz, gespeichert, vorbelegt);
    }
    // Eine Angabe ohne Kennung ist neu: Unter null steht nichts, weil jede gespeicherte Position
    // eine Kennung traegt — eine eigene Abfrage auf null waere eine Abschrift davon.
    final Angebotsposition bisher = gespeichert.get(angabe.id());
    return bisher == null ? neueInterne(angabe, vorbelegt) : uebernommen(angabe, bisher, vorbelegt);
  }

  /*
   * Ein Angebot an einen Kunden braucht alle vier Angaben. Die Ausnahme nennt jede fehlende auf
   * einmal — welche das sind, liest sie selbst aus der Angabe ab. Das Leistungsjahr kommt von der
   * gespeicherten Position, sofern es eine gibt; der Leistungsmonat allein aus der Angabe.
   */
  private static Angebotsposition fuerKunden(
      final Positionsangabe angabe,
      final int platz,
      final Map<Long, Angebotsposition> gespeichert,
      final Year vorbelegt) {
    final Abrechnungsmodus modus = angabe.abrechnungsmodus();
    final BigDecimal menge = angabe.menge();
    final Einheit einheit = angabe.einheit();
    final BigDecimal einzelpreis = angabe.einzelpreis();
    if (modus == null || menge == null || einheit == null || einzelpreis == null) {
      throw Positionsangaben.fehlendeAngaben(platz, angabe);
    }
    // Der Monat allein aus der Angabe (Plan #484, A4): Anders als beim Jahr springt weder eine
    // Vorbelegung noch der gespeicherte Wert ein — nur so laesst sich ein gewaehlter Monat wieder
    // auf „ohne Monat" zuruecksetzen. Die Grenzen 1 bis 12 prueft die Bean-Validation (A7).
    final Integer monat = angabe.leistungsmonat();
    return new Angebotsposition(
        angabe.id(),
        angabe.bezeichnung(),
        modus,
        menge,
        einheit,
        einzelpreis,
        leistungsjahr(angabe, gespeichert.get(angabe.id()), vorbelegt),
        monat == null ? null : Month.of(monat));
  }

  /*
   * Eine neue Position der internen Arbeit: AUFWAND, STUNDE und zweimal 0 (E8). Werte, die nichts
   * behaupten — die Maske zeigt sie bei interner Arbeit nicht, und die vier Spalten bleiben
   * pflichtig. Das Leistungsjahr folgt der Regel jeder neuen Position; einen Monat bekommt sie
   * nicht, weil die Maske ihn bei interner Arbeit nicht zeigt (Plan #484, A4).
   */
  private static Angebotsposition neueInterne(final Positionsangabe angabe, final Year vorbelegt) {
    return new Angebotsposition(
        null,
        angabe.bezeichnung(),
        Abrechnungsmodus.AUFWAND,
        OHNE_ZAHL,
        Einheit.STUNDE,
        OHNE_ZAHL,
        leistungsjahr(angabe, null, vorbelegt),
        null);
  }

  /*
   * Eine vorhandene Position der internen Arbeit behaelt ihre gespeicherten vier Werte (Kriterium
   * 8): Nur so findet ein Angebot, das nach innen und zurueck gestellt wird, seine Zahlen wieder.
   * Dasselbe gilt fuer ihr Leistungsjahr, solange die Angabe keines mitschickt, und fuer ihren
   * Leistungsmonat in jedem Fall — ein mitgeschickter Monat wird uebergangen (Plan #484, A4).
   * Aenderbar bleibt sonst allein die Bezeichnung — mehr zeigt die Maske dort nicht.
   */
  private static Angebotsposition uebernommen(
      final Positionsangabe angabe, final Angebotsposition bisher, final Year vorbelegt) {
    return new Angebotsposition(
        bisher.id(),
        angabe.bezeichnung(),
        bisher.abrechnungsmodus(),
        bisher.menge(),
        bisher.einheit(),
        bisher.einzelpreis(),
        leistungsjahr(angabe, bisher, vorbelegt),
        bisher.leistungsmonat());
  }

  /*
   * Die eine Stelle fuer das Leistungsjahr (#302, Kriterium 4; E2): Ein mitgeschicktes Jahr gilt
   * (Issue #305) — seine Grenzen prueft die Bean-Validation an der Anfrage (E10). Sonst behaelt
   * eine gespeicherte Position ihr Jahr, und eine neue bekommt die Vorbelegung — das Jahr des
   * eingereichten Angebotsdatums, das aendere(...) einmal bildet. Ein spaeter geaendertes
   * Angebotsdatum verschiebt darum kein Jahr. Durchgereicht wird das Jahr und nicht das Datum: Mehr
   * als das Jahr braucht keine der Hilfen.
   */
  private static Year leistungsjahr(
      final Positionsangabe angabe, final @Nullable Angebotsposition bisher, final Year vorbelegt) {
    final Integer angegeben = angabe.leistungsjahr();
    if (angegeben != null) {
      return Year.of(angegeben);
    }
    return bisher == null ? vorbelegt : bisher.leistungsjahr();
  }
}
