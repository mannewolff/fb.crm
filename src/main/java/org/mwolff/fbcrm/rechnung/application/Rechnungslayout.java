package org.mwolff.fbcrm.rechnung.application;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;

/**
 * Setzt die Rechnung nach der verbindlichen Vorlage {@code docs/vorlage-rechnung.pdf} (E10).
 *
 * <p>Eine reine Rechnung: hinein gehen {@link RechnungDruckdaten}, heraus kommt die Folge der
 * {@link Druckelement}e. Keine Bibliothek, keine Uhr, kein Bestand — derselbe Beleg ergibt immer
 * dieselbe Folge, und ein Test kann jedes Stueck davon benennen. Gezeichnet wird erst danach, von
 * einem {@link Belegdrucker}.
 *
 * <p><b>Ganzzahlig in Punkten auf A4</b>, Ursprung unten links wie bei {@link Druckelement}. Die
 * Masse, die Reihenfolge und die Farben sind an der Vorlage abgenommen: der Randstreifen 20 Punkte
 * breit in ihrem Ton, der Satzspiegel von 71 bis 540, die Grundlinien der Bloecke, die
 * Spaltenkanten der Tabelle und ihre Linienstaerken. Ein halber Punkt faellt dabei auf die nachste
 * ganze Zahl; auf Papier ist der Unterschied nicht zu sehen, und ganze Zahlen machen den
 * Seitenumbruch zu einer Rechnung, deren Ergebnis ein Test genau benennen kann.
 *
 * <p><b>Was fehlt, hinterlaesst keine Luecke.</b> Berufsbezeichnung, Webadresse, Telefon, E-Mail,
 * Bankverbindung und jede Angabe einer Anschrift duerfen fehlen. Jeder Block wird deshalb von oben
 * nach unten aus den gefuellten Zeilen gesetzt; eine fehlende Zeile verbraucht keine Hoehe.
 *
 * <p><b>Die Tabelle setzt die {@link Positionstabelle}</b> im {@link Satzspiegel} der Vorlage, und
 * die Schreibweisen von Betrag, Zahl und zusammengesetzten Zeilen stehen in {@link
 * Belegschreibweisen} — beides teilt sich die Kupferwolke mit dem {@link Briefbogenlayout} (Plan
 * #363, E7), ebenso die festen Saetze von Anrede bis Gruss. Was hier bleibt, ist allein die
 * Gestaltung der Kupferwolke: Randstreifen, Kopf, Anschrift, Schluss und Fuss.
 *
 * <p><b>Die Stornorechnung</b> traegt einen {@link Stornobezug} (Plan #514, E8): Der Titel heisst
 * „Stornorechnung", darunter steht die Zeile des Bezugs, und die Anrede rueckt um diese Zeile nach
 * unten. Der Einleitungssatz entfaellt — ueber negativen Positionen waere er sachlich falsch —, und
 * der Satz zum Zahlungsziel fehlt; der Gruss rueckt an seine Stelle. Positionstabelle, Kopf und
 * Fuss bleiben, wie sie sind, die Minuszeichen schreibt {@link Belegschreibweisen}.
 *
 * <p><b>Das Angebot</b> traegt einen {@link Angebotskopf} (Plan #578, E8): Die Ueberschrift heisst
 * „Angebot", darunter steht „Gültig bis", wenn es eingetragen ist, und die Anrede rueckt um diese
 * Zeile nach unten. Im Abstand des Einleitungssatzes folgen der Titel fett und nach einer Leerzeile
 * die Beschreibung, beide auf die Breite der Tabelle umbrochen; die Tabelle beginnt im gewohnten
 * Abstand unter der letzten Zeile, nach einer langen Beschreibung auch erst auf einer Folgeseite.
 * Wie bei der Stornorechnung fehlen Einleitungssatz und Zahlungsziel.
 *
 * <p><b>Die Zahlungserinnerung</b> traegt einen {@link Erinnerungsbezug} (Plan #597, E5): Kopf,
 * Absenderzeile, Anschrift und Fuss bleiben, Ort und Datum nennen den Tag der Erinnerung. Der Titel
 * heisst „Zahlungserinnerung", es folgen die Anrede, ab der Zeile des Einleitungssatzes der feste
 * Text auf die Breite der Tabelle umbrochen, im Abstand des Zahlungsziels Gruss und Name. Tabelle,
 * Summen, Einleitungssatz und Zahlungsziel fehlen; die Bankverbindung steht allein im Fuss.
 */
/*
 * PMD.TooManyMethods: Der Satz eines ganzen Dokuments ist eine lange Folge von Schritten, und jeder
 * Schritt traegt hier seinen Namen — Randstreifen, Kopf, Anschrift, Einleitung, Schluss, Fuss, dazu
 * die Setzhilfen. Die Schwelle der Regel liegt bei zehn Methoden. Was sich Kupferwolke und
 * Briefbogen teilen — der Satzspiegel der Tabelle, die Tabelle selbst und die Schreibweisen —,
 * tragen schon eigene Klassen (Plan #363, E7). Die Schwelle zu halten hiesse jetzt nur noch, die
 * benannten Schritte zu wenigen grossen Methoden zusammenzuziehen — schlechter zu lesen und zu
 * aendern als ihre Folge an einer Stelle.
 */
@SuppressWarnings("PMD.TooManyMethods")
public final class Rechnungslayout {

  // --- Blatt und Satzspiegel (Vorlage: A4, Rand links 70,775, Linienende 540,225) ---

  /** Hoehe des Blattes in Punkten. */
  private static final int BLATT_HOEHE = 842;

  /** Linke Kante des Satzspiegels. */
  private static final int RAND_LINKS = 71;

  /** Rechte Kante des Satzspiegels; hier endet, was rechtsbuendig steht. */
  private static final int RAND_RECHTS = 540;

  // --- Farben (Vorlage) ---

  /** Der Ton des Randstreifens und der eigenen Webadresse im Kopf. */
  private static final Farbe LEITFARBE = new Farbe(47, 140, 151);

  /** Der Lauftext des Belegs. */
  private static final Farbe DUNKEL = new Farbe(36, 53, 57);

  /** Nebenangaben: Kopf rechts, Absenderzeile, Ort und Datum, Fuss. */
  private static final Farbe GEDAEMPFT = new Farbe(95, 122, 127);

  /** Die Berufsbezeichnung ueber dem Namen. */
  private static final Farbe BERUF = new Farbe(91, 171, 181);

  /** Die Linie unter dem Kopf. */
  private static final Farbe LINIE_HELL = new Farbe(216, 236, 238);

  /** Die Linie unter der Absenderzeile und ueber dem Fuss. */
  private static final Farbe LINIE = new Farbe(192, 216, 219);

  // --- Randstreifen ---

  /** Breite des farbigen Streifens am linken Blattrand. */
  private static final int STREIFEN_BREITE = 20;

  // --- Kopf ---

  /** Grundlinie der obersten Zeile links im Kopf. */
  private static final int KOPF_OBEN = 777;

  /** Abstand der Berufsbezeichnung zum Namen. */
  private static final int ABSTAND_BERUF_NAME = 42;

  /** Abstand des Namens zur Webadresse. */
  private static final int ABSTAND_NAME_WEB = 19;

  /** Grundlinie der obersten Zeile rechts im Kopf. */
  private static final int KOPF_RECHTS_OBEN = 776;

  /** Zeilenabstand im rechten Kopfblock. */
  private static final int KOPF_ZEILE = 13;

  /** Die Linie unter dem Kopf. */
  private static final int KOPFLINIE = 686;

  /** Grundlinie der kleinen Absenderzeile ueber der Anschrift. */
  private static final int ABSENDERZEILE = 661;

  /** Die Linie unter der Absenderzeile. */
  private static final int ANSCHRIFTLINIE = 656;

  // --- Anschrift, Ort und Datum, Anrede ---

  /** Grundlinie der ersten Zeile der Empfaengeranschrift. */
  private static final int EMPFAENGER_OBEN = 639;

  /** Zeilenabstand im Lauftext. */
  private static final int ZEILE = 13;

  /** Zusaetzlicher Abstand vor der Ortszeile der Anschrift. */
  private static final int ABSATZ = 10;

  /** Grundlinie von Ort und Datum, rechts neben der Anschrift. */
  private static final int ORT_DATUM = 604;

  /** Grundlinie des Titels „Rechnung &lt;Nummer&gt;". */
  private static final int TITEL = 550;

  /** Grundlinie der Anrede. */
  private static final int ANREDE_OBEN = 523;

  /** Grundlinie des Einleitungssatzes. */
  private static final int EINLEITUNG_OBEN = 499;

  // --- Tabelle ---

  /** Obere Linie der Tabelle auf der ersten Seite. */
  private static final int TABELLE_OBEN = 467;

  // --- Schluss ---

  /** Abstand der Tabelle zum Satz ueber das Zahlungsziel. */
  private static final int ABSTAND_NACH_TABELLE = 40;

  /** Abstand des Zahlungsziels zum Gruss. */
  private static final int ABSTAND_GRUSS = 42;

  /** Abstand des Grusses zum Namen darunter. */
  private static final int ABSTAND_NAME = 16;

  /** Hoehe des Schlussblocks unterhalb seiner ersten Zeile. */
  private static final int SCHLUSS_HOEHE = ABSTAND_GRUSS + ABSTAND_NAME;

  /**
   * Der Satzspiegel der Tabelle nach der Vorlage: die Spaltenkanten von links nach rechts, unter
   * 120 faengt keine Tabellenzeile mehr an, unter 100 beginnt der Fuss, und auf einer Folgeseite
   * steht kein Kopf, sie beginnt bei 780.
   */
  private static final Satzspiegel SATZSPIEGEL =
      new Satzspiegel(RAND_LINKS, 136, 371, 436, 503, 120, 100, 780);

  // --- Fuss ---

  /** Die Linie ueber dem Fuss. */
  private static final int FUSSLINIE = 69;

  /** Grundlinie der ersten Fusszeile. */
  private static final int FUSS_OBEN = 55;

  /** Zeilenabstand im Fuss. */
  private static final int FUSS_ZEILE = 9;

  // --- Schriftgroessen ---

  /** Berufsbezeichnung, Kopf rechts, Ort und Datum. */
  private static final int GROESSE_KLEIN = 9;

  /** Der Name im Kopf. */
  private static final int GROESSE_NAME = 26;

  /** Lauftext, Anschrift, Titel. */
  private static final int GROESSE_TEXT = 11;

  /** Die Absenderzeile ueber der Anschrift. */
  private static final int GROESSE_ABSENDERZEILE = 7;

  /** Der Fuss. */
  private static final int GROESSE_FUSS = 8;

  // --- Linienstaerken ---

  /** Eine gewoehnliche Linie. */
  private static final int STRICH = 1;

  private final RechnungDruckdaten daten;

  private final List<Druckelement> elemente = new ArrayList<>();

  /** Die Tabelle fuehrt die laufende Seite; auf jedem neuen Blatt entsteht zuerst der Streifen. */
  private final Positionstabelle tabelle;

  private Rechnungslayout(final RechnungDruckdaten daten) {
    this.daten = daten;
    this.tabelle = new Positionstabelle(SATZSPIEGEL, elemente, this::randstreifen);
  }

  /**
   * Setzt die Rechnung und liefert ihre Druckelemente in der Reihenfolge des Satzes.
   *
   * @param daten alles, was auf dem Dokument steht
   * @return die gesetzten Elemente; Seite 1 beginnt mit dem Randstreifen
   */
  public static List<Druckelement> setze(final RechnungDruckdaten daten) {
    return new Rechnungslayout(daten).gesetzt();
  }

  private List<Druckelement> gesetzt() {
    randstreifen(tabelle.seite());
    kopf();
    anschrift();
    final @Nullable Erinnerungsbezug erinnerung = daten.erinnerung();
    if (erinnerung == null) {
      schluss(tabelle.setze(daten, einleitung()));
    } else {
      zahlungserinnerung(erinnerung);
    }
    fuss();
    return List.copyOf(elemente);
  }

  // --- Bloecke ---

  /** Der farbige Streifen an der linken Seite, ueber die ganze Hoehe des Blattes. */
  private void randstreifen(final int blatt) {
    elemente.add(new Druckelement.Flaeche(blatt, 0, 0, STREIFEN_BREITE, BLATT_HOEHE, LEITFARBE));
  }

  /** Links Berufsbezeichnung, Name und Webadresse; rechts die Erreichbarkeit. */
  private void kopf() {
    final Belegabsender absender = daten.absender();
    int hoehe = KOPF_OBEN;
    for (final String beruf : Belegschreibweisen.gefuellt(absender.berufsbezeichnung())) {
      links(hoehe, Schrift.FETT, GROESSE_KLEIN, BERUF, beruf);
      hoehe -= ABSTAND_BERUF_NAME;
    }
    links(hoehe, Schrift.FETT, GROESSE_NAME, DUNKEL, absender.name());
    hoehe -= ABSTAND_NAME_WEB;
    for (final String web : Belegschreibweisen.gefuellt(absender.webadresse())) {
      links(hoehe, Schrift.NORMAL, GROESSE_TEXT, LEITFARBE, web);
    }
    int rechteSpalte = KOPF_RECHTS_OBEN;
    for (final String zeile : kopfzeilenRechts(absender)) {
      rechts(rechteSpalte, GROESSE_KLEIN, GEDAEMPFT, zeile);
      rechteSpalte -= KOPF_ZEILE;
    }
    querlinie(RAND_LINKS, RAND_RECHTS, KOPFLINIE, STRICH, LINIE_HELL);
  }

  private static List<String> kopfzeilenRechts(final Belegabsender absender) {
    final List<String> zeilen = new ArrayList<>();
    zeilen.add(absender.name());
    zeilen.addAll(anschriftzeilen(absender.anschrift()));
    zeilen.addAll(
        Belegschreibweisen.gefuellt(
            Belegschreibweisen.mit("Tel ", absender.telefon()),
            absender.email(),
            absender.webadresse()));
    return zeilen;
  }

  /**
   * Die Absenderzeile, die Anschrift der Firma — beim EU-Grund mit ihrer USt-IdNr. darunter (Plan
   * #544, E15) — und rechts daneben Ort und Datum.
   */
  private void anschrift() {
    final Belegabsender absender = daten.absender();
    final Anschrift eigene = absender.anschrift();
    for (final String zeile :
        Belegschreibweisen.gefuellt(
            Belegschreibweisen.verbunden(
                " · ", absender.name(), eigene.strasse(), Belegschreibweisen.ortszeile(eigene)))) {
      links(ABSENDERZEILE, Schrift.NORMAL, GROESSE_ABSENDERZEILE, GEDAEMPFT, zeile);
    }
    querlinie(RAND_LINKS, RAND_RECHTS, ANSCHRIFTLINIE, STRICH, LINIE);

    final int nachOben =
        stapelLinks(EMPFAENGER_OBEN, Belegschreibweisen.empfaengerzeilenOben(daten));
    stapelLinks(nachOben - ABSATZ, Belegschreibweisen.empfaengerzeilenUnten(daten));

    rechts(
        ORT_DATUM,
        GROESSE_KLEIN,
        GEDAEMPFT,
        Belegschreibweisen.ortUndDatum(eigene.ort(), daten.rechnungDatum()));
  }

  /**
   * Titel, Anrede und der Satz, der die Tabelle ankuendigt; bei einer Stornorechnung Titel, Bezug
   * und Anrede, beim Angebot seine eigene Einleitung.
   *
   * @return die Hoehe der oberen Linie der Tabelle
   */
  private int einleitung() {
    final @Nullable Angebotskopf angebot = daten.angebot();
    if (angebot != null) {
      return angebotseinleitung(angebot);
    }
    final @Nullable Stornobezug bezug = daten.stornobezug();
    if (bezug == null) {
      links(TITEL, Schrift.FETT, GROESSE_TEXT, DUNKEL, "Rechnung " + daten.nummer());
      links(ANREDE_OBEN, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, Belegschreibweisen.ANREDE);
      links(
          EINLEITUNG_OBEN,
          Schrift.NORMAL,
          GROESSE_TEXT,
          DUNKEL,
          Belegschreibweisen.einleitungssatz(daten.leistungszeitraum()));
      return TABELLE_OBEN;
    }
    links(TITEL, Schrift.FETT, GROESSE_TEXT, DUNKEL, "Stornorechnung " + daten.nummer());
    links(TITEL - ZEILE, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, bezug.zeile());
    links(ANREDE_OBEN - ZEILE, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, Belegschreibweisen.ANREDE);
    return TABELLE_OBEN;
  }

  /**
   * Ueberschrift, „Gültig bis", Anrede, Titel und Beschreibung des Angebots (Plan #578, E8).
   *
   * @return die Hoehe der oberen Linie der Tabelle, unter der letzten Zeile
   */
  private int angebotseinleitung(final Angebotskopf angebot) {
    links(TITEL, Schrift.FETT, GROESSE_TEXT, DUNKEL, "Angebot " + daten.nummer());
    int hoehe = TITEL;
    final @Nullable String gueltigBis = angebot.gueltigBisZeile();
    if (gueltigBis != null) {
      hoehe -= ZEILE;
      links(hoehe, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, gueltigBis);
    }
    hoehe -= TITEL - ANREDE_OBEN;
    links(hoehe, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, Belegschreibweisen.ANREDE);
    hoehe = lauftext(angebot.titel(), Schrift.FETT, hoehe - (ANREDE_OBEN - EINLEITUNG_OBEN));
    final @Nullable String beschreibung = angebot.gesetzteBeschreibung();
    if (beschreibung != null) {
      hoehe = lauftext(beschreibung, Schrift.NORMAL, hoehe - ZEILE);
    }
    return tabelle.tabellenbeginn(daten, hoehe + ZEILE - (EINLEITUNG_OBEN - TABELLE_OBEN));
  }

  /**
   * Titel, Anrede, der feste Text, Gruss und Name der Zahlungserinnerung (Plan #597, E5): der Text
   * ab der Zeile des Einleitungssatzes auf die Breite der Tabelle umbrochen, der Gruss im Abstand
   * des Zahlungsziels unter seiner letzten Zeile.
   */
  private void zahlungserinnerung(final Erinnerungsbezug erinnerung) {
    links(TITEL, Schrift.FETT, GROESSE_TEXT, DUNKEL, "Zahlungserinnerung");
    links(ANREDE_OBEN, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, Belegschreibweisen.ANREDE);
    final int unterDemText =
        lauftext(Belegschreibweisen.erinnerungstext(erinnerung), Schrift.NORMAL, EINLEITUNG_OBEN);
    gruss(tabelle.platzFuer(unterDemText + ZEILE - ABSTAND_GRUSS, ABSTAND_NAME));
  }

  /**
   * Ein umbrochener Lauftext, der ueber die Seite laufen darf.
   *
   * @return die Grundlinie, an der eine weitere Zeile stuende
   */
  private int lauftext(final String text, final Schrift schrift, final int erste) {
    return tabelle.textzeilen(
        tabelle.zeilenImSatzspiegel(text, schrift, GROESSE_TEXT),
        erste,
        ZEILE,
        (zeile, hoehe) -> links(hoehe, schrift, GROESSE_TEXT, DUNKEL, zeile));
  }

  /**
   * Zahlungsziel, Gruss und Name; eine Unterschrift steht nicht darunter. Stornorechnung und
   * Angebot nennen kein Zahlungsziel, ihr Gruss steht an seiner Stelle.
   */
  private void schluss(final int tabelleUnten) {
    final boolean mitZahlungsziel = daten.stornobezug() == null && daten.angebot() == null;
    int hoehe =
        tabelle.platzFuer(
            tabelleUnten - ABSTAND_NACH_TABELLE, mitZahlungsziel ? SCHLUSS_HOEHE : ABSTAND_NAME);
    if (mitZahlungsziel) {
      links(
          hoehe,
          Schrift.NORMAL,
          GROESSE_TEXT,
          DUNKEL,
          Belegschreibweisen.zahlungssatz(daten.zahlungszielTage()));
      hoehe -= ABSTAND_GRUSS;
    }
    gruss(hoehe);
  }

  /** Der Gruss an seiner Grundlinie und der Name darunter. */
  private void gruss(final int hoehe) {
    links(hoehe, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, Belegschreibweisen.GRUSS);
    links(hoehe - ABSTAND_NAME, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, daten.absender().name());
  }

  /** Der Fuss steht auf jeder Seite; er entsteht, wenn feststeht, wie viele es sind. */
  private void fuss() {
    final Belegabsender absender = daten.absender();
    final List<String> zeilen =
        Belegschreibweisen.gefuellt(
            Belegschreibweisen.verbunden(" · ", absender.name(), absender.webadresse()),
            Belegschreibweisen.steuerzeile(absender),
            Belegschreibweisen.bankzeile(absender));
    for (int blatt = 1; blatt <= tabelle.seite(); blatt++) {
      elemente.add(
          new Druckelement.Linie(
              blatt, RAND_LINKS, FUSSLINIE, RAND_RECHTS, FUSSLINIE, STRICH, LINIE));
      int hoehe = FUSS_OBEN;
      for (final String zeile : zeilen) {
        elemente.add(
            new Druckelement.Text(
                blatt,
                RAND_LINKS,
                hoehe,
                Schrift.NORMAL,
                GROESSE_FUSS,
                GEDAEMPFT,
                Ausrichtung.LINKS,
                zeile));
        hoehe -= FUSS_ZEILE;
      }
    }
  }

  // --- Setzhilfen ---

  private void links(
      final int hoehe,
      final Schrift schrift,
      final int groesse,
      final Farbe farbe,
      final String text) {
    elemente.add(
        new Druckelement.Text(
            tabelle.seite(), RAND_LINKS, hoehe, schrift, groesse, farbe, Ausrichtung.LINKS, text));
  }

  private void rechts(final int hoehe, final int groesse, final Farbe farbe, final String text) {
    elemente.add(
        new Druckelement.Text(
            tabelle.seite(),
            RAND_RECHTS,
            hoehe,
            Schrift.NORMAL,
            groesse,
            farbe,
            Ausrichtung.RECHTS,
            text));
  }

  private int stapelLinks(final int oben, final List<String> zeilen) {
    int hoehe = oben;
    for (final String zeile : zeilen) {
      links(hoehe, Schrift.NORMAL, GROESSE_TEXT, DUNKEL, zeile);
      hoehe -= ZEILE;
    }
    return hoehe;
  }

  private void querlinie(
      final int von, final int bis, final int hoehe, final int staerke, final Farbe farbe) {
    elemente.add(new Druckelement.Linie(tabelle.seite(), von, hoehe, bis, hoehe, staerke, farbe));
  }

  // --- Zeilen aus freiwilligen Angaben ---

  private static List<String> anschriftzeilen(final Anschrift anschrift) {
    return Belegschreibweisen.gefuellt(
        anschrift.strasse(), Belegschreibweisen.ortszeile(anschrift), anschrift.land());
  }
}
