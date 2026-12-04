package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.ObjIntConsumer;
import org.mwolff.fbcrm.rechnung.application.RechnungDruckdaten.Druckposition;

/**
 * Die Positionstabelle des Belegs: Spaltenkoepfe, Positionszeilen mit Spaltenumbruch, Seitenwechsel
 * und Summenblock (Plan #363, E7).
 *
 * <p>Kupferwolke und Briefbogen setzen die Tabelle nach derselben Regel; was sie unterscheidet,
 * bringen sie mit: ihren {@link Satzspiegel} und einen Rueckruf, der festlegt, was auf einem neuen
 * Blatt zuerst entsteht — bei der Kupferwolke der Randstreifen, auf dem Briefbogen nichts. Der
 * Rueckruf hoert die Nummer des neuen Blattes. Der Briefbogen bringt fuer die Folgeseiten einen
 * zweiten Satzspiegel mit, weil sie ihren eigenen oberen und unteren Rand tragen; die Kupferwolke
 * setzt jede Seite im selben.
 *
 * <p>Die Tabelle fuehrt die laufende Seite des ganzen Belegs: Sie ist es, die umbricht, und auch
 * der Block darunter bekommt seinen Platz von ihr ({@link #platzFuer}). Nach dem Satz nennt {@link
 * #seite()} darum die Zahl der benutzten Seiten.
 *
 * <p><b>Ohne Mehrwertsteuer</b> (Plan #544, E15) traegt der Summenblock eine einzige Zeile
 * „Gesamtbetrag" mit dem Nettobetrag; direkt darunter stehen der Hinweis und beim EU-Grund die
 * eigene USt-IdNr. Was die letzte Position fuer den Block zuruecklegt, richtet sich nach der Zahl
 * dieser Zeilen, damit er mit ihr auf einer Seite bleibt.
 *
 * <p><b>Der Umbruch in der Spalte misst die Zeichen</b>, nach der Regel des {@link Zeilenumbruch}s:
 * mit den Breiten, die der Drucker in der Schrift der Tabelle setzt (Issue #623).
 *
 * <p><b>Textzeilen vor der Tabelle</b> (Plan #578, E8): Titel und Beschreibung eines Angebots
 * brechen nach derselben Messung, in ihrem eigenen Schnitt, auf die Breite des Satzspiegels um und
 * duerfen ueber die Seite hinauslaufen. Darum setzt auch sie die Tabelle, die die laufende Seite
 * fuehrt; die Tabelle beginnt danach unter ihnen, und mit ihrer Kopfzeile reisst sie die erste
 * Position nicht ab.
 */
/*
 * PMD.TooManyMethods: Die Tabelle ist eine Folge benannter Satzschritte — Kopfzeile, Position,
 * Summenzeile, Rahmen, Seitenwechsel, Umbruch — und dazu die eine Frage, ob der Rest der Seite die
 * Untergrenze haelt, dazu die Satzschritte fuer Textzeilen vor der Tabelle (Plan #578, E8). Die
 * Schwelle der Regel liegt bei zehn Methoden. Den Umbruch traegt schon der {@link Zeilenumbruch};
 * die Schwelle weiter zu halten hiesse, die Schritte zu wenigen grossen Methoden zusammenzuziehen —
 * schlechter zu lesen als die Folge kleiner Schritte an einer Stelle.
 */
@SuppressWarnings("PMD.TooManyMethods")
final class Positionstabelle {

  /** Linien und Text der Tabelle; die Vorlage setzt sie schwarz. */
  private static final Farbe TABELLENFARBE = new Farbe(0, 0, 0);

  /** Hoehe der Kopfzeile der Tabelle. */
  private static final int KOPFZEILE_HOEHE = 18;

  /** Hoehe einer Zeile der Tabelle. */
  private static final int ZEILENHOEHE = 16;

  /** Abstand des Textes zur Spaltenkante. */
  private static final int INNENABSTAND = 4;

  /** Abstand der Grundlinie von der unteren Linie ihrer Zeile. */
  private static final int GRUNDLINIE = 5;

  /** Abstand der beiden Striche unter dem Bruttobetrag. */
  private static final int DOPPELSTRICH = 2;

  /** Zeilen des Summenblocks mit Mehrwertsteuer: netto, Steuer, brutto. */
  private static final int SUMMENZEILEN_MIT_STEUER = 3;

  /** Die Schriftgroesse der Tabelle. */
  private static final int GROESSE_TABELLE = 10;

  /** Eine gewoehnliche Linie. */
  private static final int STRICH = 1;

  /** Die kraeftige Linie unter der Kopfzeile, der letzten Position und der Steuer. */
  private static final int STRICH_KRAEFTIG = 2;

  private final Satzspiegel ersteSeite;

  private final Satzspiegel folgeseiten;

  private final List<Druckelement> elemente;

  private final IntConsumer neuesBlatt;

  private int laufendeSeite = 1;

  /**
   * Eine Tabelle, die ihre Elemente an die Folge des Belegs anhaengt.
   *
   * @param spiegel die Masse, in denen sie steht
   * @param elemente die Folge des Belegs; die Tabelle haengt an, der Rueckruf darf es auch
   * @param neuesBlatt was auf einem neuen Blatt zuerst entsteht; er hoert dessen Nummer
   */
  Positionstabelle(
      final Satzspiegel spiegel, final List<Druckelement> elemente, final IntConsumer neuesBlatt) {
    this(spiegel, spiegel, elemente, neuesBlatt);
  }

  /**
   * Eine Tabelle, deren Folgeseiten in einem eigenen Satzspiegel stehen.
   *
   * @param ersteSeite die Masse auf Seite eins; ihre oberste Grundlinie einer Folgeseite gilt nicht
   * @param folgeseiten die Masse ab Seite zwei, samt der obersten Grundlinie eines neuen Blattes
   * @param elemente die Folge des Belegs; die Tabelle haengt an, der Rueckruf darf es auch
   * @param neuesBlatt was auf einem neuen Blatt zuerst entsteht; er hoert dessen Nummer
   */
  Positionstabelle(
      final Satzspiegel ersteSeite,
      final Satzspiegel folgeseiten,
      final List<Druckelement> elemente,
      final IntConsumer neuesBlatt) {
    this.ersteSeite = ersteSeite;
    this.folgeseiten = folgeseiten;
    this.elemente = elemente;
    this.neuesBlatt = neuesBlatt;
  }

  /**
   * Die laufende Seite; nach dem Satz die Zahl der benutzten Seiten.
   *
   * @return die Nummer der Seite, ab 1
   */
  int seite() {
    return laufendeSeite;
  }

  /** Der Satzspiegel der laufenden Seite. */
  private Satzspiegel spiegel() {
    return laufendeSeite == 1 ? ersteSeite : folgeseiten;
  }

  /**
   * Setzt die Tabelle mit ihren Positionen und dem Summenblock auf die laufende Seite.
   *
   * @param daten die Positionen und Summen
   * @param oben die Hoehe der oberen Linie der Tabelle
   * @return die Hoehe der untersten Linie der Tabelle
   */
  int setze(final RechnungDruckdaten daten, final int oben) {
    final List<String> unterDemBlock = unterDemSummenblock(daten);
    final int summenblock = summenblockHoehe(daten.steuerhinweis() == null, unterDemBlock.size());
    int hoehe = oben;
    int rahmenOben = hoehe;
    querlinie(hoehe, STRICH);
    hoehe -= KOPFZEILE_HOEHE;
    spaltenkoepfe(hoehe + GRUNDLINIE);
    querlinie(hoehe, STRICH_KRAEFTIG);

    final List<Druckposition> positionen = daten.positionen();
    for (int stelle = 0; stelle < positionen.size(); stelle++) {
      final boolean letzte = stelle == positionen.size() - 1;
      final List<String> zeilen = umbrochen(positionstext(positionen.get(stelle)), spiegel());
      final int reserve = letzte ? summenblock : 0;
      final int benoetigt = zeilen.size() * ZEILENHOEHE + reserve;
      if (!haeltDieUntergrenze(hoehe - benoetigt, spiegel().tabelleUntergrenze())) {
        senkrechte(rahmenOben, hoehe);
        hoehe = seitenwechsel();
        rahmenOben = hoehe;
        querlinie(hoehe, STRICH);
      }
      hoehe = positionszeile(positionen.get(stelle), zeilen, hoehe);
      querlinie(hoehe, letzte ? STRICH_KRAEFTIG : STRICH);
    }

    if (daten.steuerhinweis() == null) {
      hoehe = summenzeile(hoehe, "Gesamtbetrag netto", daten.netto(), STRICH);
      final String steuer = "+ " + Belegschreibweisen.zahl(daten.steuersatz()) + "% Mehrwertsteuer";
      hoehe = summenzeile(hoehe, steuer, daten.steuer(), STRICH_KRAEFTIG);
      hoehe = summenzeile(hoehe, "Gesamtbetrag brutto", daten.brutto(), STRICH);
    } else {
      hoehe = summenzeile(hoehe, "Gesamtbetrag", daten.netto(), STRICH);
    }
    querlinie(hoehe - DOPPELSTRICH, STRICH);
    senkrechte(rahmenOben, hoehe);
    return unterDenRahmen(hoehe - DOPPELSTRICH, unterDemBlock);
  }

  /**
   * Wo die Tabelle beginnt, wenn Text ueber ihr steht, der ueber die Seite laufen darf (Plan #578,
   * E8): dort, wenn ihre Kopfzeile und die erste Position die Tabellenuntergrenze halten — ist sie
   * zugleich die letzte, mit dem Summenblock —, sonst oben auf einem neuen Blatt. So bleibt keine
   * Kopfzeile allein am Fuss einer Seite.
   *
   * @param daten die Positionen und Summen
   * @param oben die Hoehe, an der die obere Linie der Tabelle stehen soll
   * @return die Hoehe der oberen Linie der Tabelle
   */
  int tabellenbeginn(final RechnungDruckdaten daten, final int oben) {
    final List<Druckposition> positionen = daten.positionen();
    final int summenblock =
        summenblockHoehe(daten.steuerhinweis() == null, unterDemSummenblock(daten).size());
    final int erste =
        positionen.isEmpty()
            ? 0
            : umbrochen(positionstext(positionen.getFirst()), spiegel()).size() * ZEILENHOEHE;
    final int reserve = positionen.size() > 1 ? 0 : summenblock;
    if (haeltDieUntergrenze(
        oben - KOPFZEILE_HOEHE - erste - reserve, spiegel().tabelleUntergrenze())) {
      return oben;
    }
    return seitenwechsel();
  }

  /**
   * Setzt Textzeilen untereinander auf die laufende Seite; eine Zeile, deren Grundlinie die
   * Inhaltsuntergrenze nicht mehr haelt, beginnt oben auf einem neuen Blatt (Plan #578, E8). Eine
   * leere Zeile belegt ihre Hoehe, gesetzt wird sie nicht.
   *
   * @param zeilen die Zeilen in ihrer Reihenfolge
   * @param erste die Grundlinie der ersten Zeile
   * @param abstand der Abstand von Grundlinie zu Grundlinie
   * @param setzer setzt eine Zeile an ihrer Grundlinie auf die laufende Seite
   * @return die Grundlinie, an der eine weitere Zeile stuende
   */
  int textzeilen(
      final List<String> zeilen,
      final int erste,
      final int abstand,
      final ObjIntConsumer<String> setzer) {
    int hoehe = erste;
    for (final String zeile : zeilen) {
      if (!haeltDieUntergrenze(hoehe, spiegel().inhaltUntergrenze())) {
        hoehe = seitenwechsel();
      }
      if (!zeile.isEmpty()) {
        setzer.accept(zeile, hoehe);
      }
      hoehe -= abstand;
    }
    return hoehe;
  }

  /**
   * Bricht einen Lauftext in Absaetzen auf die Breite des Satzspiegels der laufenden Seite um (Plan
   * #578, E8), nach der Regel des {@link Zeilenumbruch}s.
   *
   * @param text der Text, etwa Titel oder Beschreibung eines Angebots
   * @param schrift der Schnitt, in dem er gesetzt wird
   * @param groesse die Schriftgroesse, in der er gesetzt wird
   * @return die Zeilen in ihrer Reihenfolge
   */
  List<String> zeilenImSatzspiegel(final String text, final Schrift schrift, final int groesse) {
    return Zeilenumbruch.inAbsaetzen(
        text, spiegel().rechts() - spiegel().links(), schrift, groesse);
  }

  /**
   * Was ohne Mehrwertsteuer unter dem Summenblock steht (Plan #544, E15): der Hinweis und beim
   * EU-Grund die eigene USt-IdNr.; mit Mehrwertsteuer nichts.
   */
  private static List<String> unterDemSummenblock(final RechnungDruckdaten daten) {
    return Belegschreibweisen.gefuellt(
        daten.steuerhinweis(),
        Belegschreibweisen.umsatzsteuerIdZeile(daten.eigeneUmsatzsteuerIdBeimHinweis()));
  }

  /**
   * Hoehe des Summenblocks samt Doppelstrich und der Zeilen darunter; so viel bleibt fuer ihn
   * hinter der letzten Position reserviert. Mit Mehrwertsteuer drei Summenzeilen, ohne eine.
   */
  private static int summenblockHoehe(final boolean mitSteuer, final int zeilenDarunter) {
    final int summenzeilen = mitSteuer ? SUMMENZEILEN_MIT_STEUER : 1;
    return (summenzeilen + zeilenDarunter) * ZEILENHOEHE + DOPPELSTRICH;
  }

  /**
   * Die Zeilen unter dem Rahmen, rechtsbuendig unter dem Betrag.
   *
   * @return die Hoehe unter der letzten Zeile
   */
  private int unterDenRahmen(final int oben, final List<String> zeilen) {
    int hoehe = oben;
    for (final String zeile : zeilen) {
      hoehe -= ZEILENHOEHE;
      tabellentext(
          spiegel().rechts() - INNENABSTAND, hoehe + GRUNDLINIE, Ausrichtung.RECHTS, zeile);
    }
    return hoehe;
  }

  /**
   * Wo ein Block beginnt, der von {@code hoehe} aus {@code tiefe} Punkte nach unten reicht: dort,
   * wenn er die Inhaltsuntergrenze haelt, sonst oben auf einem neuen Blatt. Zerrissen wird er
   * nicht.
   *
   * @param hoehe die Grundlinie seiner ersten Zeile auf der laufenden Seite
   * @param tiefe wie weit er unter seine erste Zeile reicht
   * @return die Grundlinie seiner ersten Zeile
   */
  int platzFuer(final int hoehe, final int tiefe) {
    if (haeltDieUntergrenze(hoehe - tiefe, spiegel().inhaltUntergrenze())) {
      return hoehe;
    }
    return seitenwechsel();
  }

  /**
   * Ob eine Position oben auf einem neuen Blatt Platz hat, ohne dessen Tabellenuntergrenze zu
   * reissen — nach derselben Regel, nach der {@link #setze} umbricht. Die Randpruefung stellt diese
   * Frage fuer die Folgeseite (Plan #363, E9).
   *
   * @param position die Position, deren umbrochener Text gemessen wird
   * @return ob sie unter der obersten Grundlinie eines neuen Blattes ganz Platz hat
   */
  boolean passtAufFolgeseite(final Druckposition position) {
    final int zeilen = umbrochen(positionstext(position), folgeseiten).size();
    return haeltDieUntergrenze(
        folgeseiten.folgeseiteOben() - zeilen * ZEILENHOEHE, folgeseiten.tabelleUntergrenze());
  }

  private void spaltenkoepfe(final int grundlinie) {
    tabellentext(spiegel().links() + INNENABSTAND, grundlinie, Ausrichtung.LINKS, "Anzahl");
    tabellentext(
        spiegel().kantePosition() + INNENABSTAND, grundlinie, Ausrichtung.LINKS, "Position");
    tabellentext(
        spiegel().kanteEinzelpreis() + INNENABSTAND, grundlinie, Ausrichtung.LINKS, "Einzelpreis");
    tabellentext(
        spiegel().kanteGesamtpreis() + INNENABSTAND, grundlinie, Ausrichtung.LINKS, "Gesamtpreis");
  }

  /**
   * Eine Position; die Zahlen stehen auf der ersten ihrer Zeilen.
   *
   * @return die Hoehe der Linie unter der Position
   */
  private int positionszeile(
      final Druckposition position, final List<String> zeilen, final int oben) {
    final int erste = oben - ZEILENHOEHE + GRUNDLINIE;
    tabellentext(
        spiegel().kantePosition() - INNENABSTAND,
        erste,
        Ausrichtung.RECHTS,
        Belegschreibweisen.zahl(position.anzahl()));
    tabellentext(
        spiegel().kanteGesamtpreis() - INNENABSTAND,
        erste,
        Ausrichtung.RECHTS,
        Belegschreibweisen.betrag(position.einzelpreis()));
    tabellentext(
        spiegel().rechts() - INNENABSTAND,
        erste,
        Ausrichtung.RECHTS,
        Belegschreibweisen.betrag(position.gesamtpreis()));
    int grundlinie = erste;
    for (final String zeile : zeilen) {
      tabellentext(spiegel().kantePosition() + INNENABSTAND, grundlinie, Ausrichtung.LINKS, zeile);
      grundlinie -= ZEILENHOEHE;
    }
    return oben - zeilen.size() * ZEILENHOEHE;
  }

  /**
   * Eine Zeile des Summenblocks: links die Beschriftung, rechts der Betrag.
   *
   * @return die Hoehe der Linie unter der Zeile
   */
  private int summenzeile(
      final int oben, final String beschriftung, final BigDecimal wert, final int staerke) {
    final int unten = oben - ZEILENHOEHE;
    tabellentext(
        spiegel().kanteEinzelpreis() - INNENABSTAND,
        unten + GRUNDLINIE,
        Ausrichtung.RECHTS,
        beschriftung);
    tabellentext(
        spiegel().rechts() - INNENABSTAND,
        unten + GRUNDLINIE,
        Ausrichtung.RECHTS,
        Belegschreibweisen.betrag(wert));
    querlinie(unten, staerke);
    return unten;
  }

  /**
   * Ob der Rest der Seite die Untergrenze noch haelt — die eine Frage, die ueber jeden
   * Seitenwechsel des Satzes entscheidet. Die Grenze selbst gehoert noch zur Seite.
   */
  private static boolean haeltDieUntergrenze(final int rest, final int untergrenze) {
    return rest >= untergrenze;
  }

  private int seitenwechsel() {
    laufendeSeite++;
    neuesBlatt.accept(laufendeSeite);
    return spiegel().folgeseiteOben();
  }

  // --- Setzhilfen ---

  private void tabellentext(
      final int kante, final int grundlinie, final Ausrichtung ausrichtung, final String text) {
    elemente.add(
        new Druckelement.Text(
            laufendeSeite,
            kante,
            grundlinie,
            Schrift.NORMAL,
            GROESSE_TABELLE,
            TABELLENFARBE,
            ausrichtung,
            text));
  }

  private void querlinie(final int hoehe, final int staerke) {
    elemente.add(
        new Druckelement.Linie(
            laufendeSeite,
            spiegel().links(),
            hoehe,
            spiegel().rechts(),
            hoehe,
            staerke,
            TABELLENFARBE));
  }

  private void senkrechte(final int oben, final int unten) {
    for (final int kante : spiegel().spaltenkanten()) {
      elemente.add(
          new Druckelement.Linie(laufendeSeite, kante, unten, kante, oben, STRICH, TABELLENFARBE));
    }
  }

  // --- Schreibweise und Umbruch der Spalte „Position" ---

  /** Die Einheit steht vor dem Text; eine Pauschale traegt nur ihren Text. */
  private static String positionstext(final Druckposition position) {
    return switch (position.einheit()) {
      case STUNDE -> "Stunden " + position.text();
      case PERSONENTAG -> "Personentage " + position.text();
      case PAUSCHAL -> position.text();
    };
  }

  /** Bricht den Text auf die Breite der Spalte „Position" im genannten Satzspiegel um. */
  private static List<String> umbrochen(final String text, final Satzspiegel spiegel) {
    return Zeilenumbruch.umbrochen(
        text, spiegel.positionsbreite() - 2 * INNENABSTAND, Schrift.NORMAL, GROESSE_TABELLE);
  }
}
