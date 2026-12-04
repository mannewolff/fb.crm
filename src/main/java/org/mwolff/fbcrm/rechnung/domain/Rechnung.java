package org.mwolff.fbcrm.rechnung.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Geldrechnung;
import org.mwolff.fbcrm.common.Identifiable;
import org.mwolff.fbcrm.rechnung.application.RechnungszustandPasstNicht;

/**
 * Eine Rechnung zu einem Angebot (Plan #169, E3; fachliche Quelle #160).
 *
 * <p>Sie entsteht als Entwurf mit den Positionen, an denen am Angebot noch etwas offen ist, und
 * wird mit dem Stellen festgeschrieben: Von da an traegt sie ihre Nummer, den Steuersatz, das
 * Zahlungsziel, den Zeitpunkt und die Kopien von Empfaenger und Absender — Kopien und keine
 * Verweise, damit ein spaeterer Umzug des Kunden oder eine neue Bankverbindung eine gestellte
 * Rechnung nicht nachtraeglich veraendert (#160, Kriterium 14).
 *
 * <p><b>Nichts Gerechnetes wird gespeichert</b> (E5 am Angebot): {@link #netto()} ist die Summe der
 * gerundeten Positionsbetraege, {@link #steuer(BigDecimal)} entsteht aus dieser Summe und nicht je
 * Position, und {@link #brutto(BigDecimal)} ist beides zusammen. Der Steuersatz geht als Parameter
 * hinein statt aus dem Feld zu kommen: Ein Entwurf hat noch keinen, und Liste und Maske rechnen ihn
 * dort mit dem Satz der aktuellen Einstellungen.
 *
 * <p>Nach dem Stellen kommt der <b>Ausgang der Forderung</b> dazu (Issue #253): {@link
 * #mitZustand(Rechnungszustand, LocalDate, Instant)} fuehrt von {@code GESTELLT} nach {@code
 * BEZAHLT} oder {@code ABGESCHRIEBEN} und von beiden zurueck. Festgeschrieben bleibt dabei alles —
 * der Zustand sagt nur, wie es ausgegangen ist, und {@code BEZAHLT} wie {@code ABGESCHRIEBEN} sind
 * weiterhin gestellte Rechnungen ({@link Rechnungszustand#istGestellt()}). Mit {@code BEZAHLT}
 * kommt das Zahlungsdatum dazu, jeder andere Ausgang entfernt es (Plan #587, E7).
 *
 * <p>Unveraenderlich: Jeder Uebergang liefert eine neue Rechnung. Der Zeitpunkt kommt von aussen,
 * weil die Domaene keine Uhr kennt (CLAUDE-java.md §6.2). Ein Schritt, der nicht zum Zustand passt,
 * wirft {@link RechnungszustandPasstNicht} — hier und nicht erst im Anwendungsfall, damit kein Weg
 * daran vorbeifuehrt.
 *
 * <p><b>Storniert wird mit einer zweiten Rechnung</b> (Plan #514, E1, E10 und E13): {@link
 * #storniert(String, Instant)} fuehrt eine gestellte Rechnung nach {@code STORNIERT} und haelt den
 * freiwilligen Grund fest; {@link #stornorechnungZu} baut die Stornorechnung mit denselben
 * Positionen und negativer Menge. Das Vorzeichen setzt allein diese Fabrik. Der Verweis steht nur
 * an der Stornorechnung, die Gegenrichtung liest der Bestand.
 *
 * <p><b>Ohne Mehrwertsteuer wird mit einem Grund gestellt</b> (Plan #544, E1, E2, E4 und E11): Der
 * Entwurf traegt die Wahl in {@link #steuerbefreiung()}; {@link #gestellt} schreibt dann den Satz
 * 0,00 und den Hinweis des Grundes fest, damit jeder Rechenweg ohne eigene Regel brutto gleich
 * netto liefert, und {@link #stornorechnungZu} uebernimmt beides vom Ursprung.
 *
 * <p><b>Geloescht wird mit Kennzeichen</b> (Plan #415, E17): {@link #geloescht(long, Instant)}
 * haelt Zeitpunkt und Konto fest, damit ein spaeterer Zugriff beides nennen kann. Die Positionen
 * gehen dabei verloren — sie zeigen ohne {@code ON DELETE} auf die Positionen des Angebots und
 * sperrten diese sonst fuer immer.
 *
 * @param id technische Kennung — {@code null}, solange die Rechnung nicht gespeichert ist
 * @param angebotId Kennung des Angebots, das abgerechnet wird
 * @param zustand Entwurf, gestellt, bezahlt, abgeschrieben, storniert oder Stornorechnung
 * @param rechnungDatum Datum der Rechnung; im Entwurf frei aenderbar
 * @param leistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
 * @param positionen die Positionen in ihrer Reihenfolge; die Liste ist die Reihenfolge (E24)
 * @param nummer die Rechnungsnummer, oder {@code null} im Entwurf
 * @param steuersatz der beim Stellen geltende Steuersatz in Prozent, oder {@code null} im Entwurf
 * @param zahlungszielTage das beim Stellen geltende Zahlungsziel in Tagen, oder {@code null}
 * @param gestelltAm Zeitpunkt des Stellens, oder {@code null} im Entwurf
 * @param pdfSchluessel Schluessel des archivierten Dokuments; es entsteht erst nach dem Stellen
 * @param empfaenger Kopie des Empfaengers, wie er beim Stellen galt, oder {@code null} im Entwurf
 * @param absender Kopie der eigenen Angaben, wie sie beim Stellen galten, oder {@code null}
 * @param createdAt Zeitpunkt der Anlage
 * @param updatedAt Zeitpunkt der letzten Aenderung
 * @param version der Stand der Rechnung, wie ihn {@code If-Match} vorlegt (Plan #415, E1); 0 vor
 *     der ersten Aenderung, danach fuehrt ihn der Bestand
 * @param geaendertVon Kennung des Kontos, das die Rechnung zuletzt geaendert hat, oder {@code
 *     null}, solange sie das nicht weiss (Plan #415, E14)
 * @param geloeschtAm Zeitpunkt der Loeschung, oder {@code null} fuer eine bestehende Rechnung (Plan
 *     #415, E17)
 * @param geloeschtVon Kennung des Kontos, das die Rechnung geloescht hat, oder {@code null}
 * @param stornoZuId an einer Stornorechnung die Kennung der Rechnung, die sie aufhebt, sonst {@code
 *     null} (Plan #514, E10)
 * @param stornoGrund an einer stornierten Rechnung der freiwillige Grund des Stornos, sonst {@code
 *     null} (Plan #514, E10)
 * @param steuerbefreiung der Grund, ohne Mehrwertsteuer zu stellen, oder {@code null} fuer „Mit
 *     Mehrwertsteuer" (Plan #544, E1); im Entwurf frei waehlbar, mit dem Stellen festgeschrieben
 * @param steuerhinweis der Hinweis des Grundes, wie ihn das Stellen festgeschrieben hat, sonst
 *     {@code null} (Plan #544, E4)
 * @param bezahltAm der Tag, an dem das Geld kam, oder {@code null} — immer ausser im Zustand {@code
 *     BEZAHLT}, und auch dort bei Rechnungen, die vor dem Zahlungsdatum bezahlt wurden (Plan #587,
 *     E2 und E7)
 */
public record Rechnung(
    @Nullable Long id,
    long angebotId,
    Rechnungszustand zustand,
    LocalDate rechnungDatum,
    @Nullable String leistungszeitraum,
    List<Rechnungsposition> positionen,
    @Nullable String nummer,
    @Nullable BigDecimal steuersatz,
    @Nullable Integer zahlungszielTage,
    @Nullable Instant gestelltAm,
    @Nullable String pdfSchluessel,
    @Nullable Belegempfaenger empfaenger,
    @Nullable Belegabsender absender,
    Instant createdAt,
    Instant updatedAt,
    long version,
    @Nullable Long geaendertVon,
    @Nullable Instant geloeschtAm,
    @Nullable Long geloeschtVon,
    @Nullable Long stornoZuId,
    @Nullable String stornoGrund,
    @Nullable Steuerbefreiung steuerbefreiung,
    @Nullable String steuerhinweis,
    @Nullable LocalDate bezahltAm)
    implements Identifiable {

  /** Der Teiler, der aus einem Satz in Prozent einen Faktor macht: zwei Stellen nach links. */
  private static final int PROZENT = 2;

  /** Der Satz, den eine Rechnung mit Grund festschreibt (Plan #544, E2). */
  private static final BigDecimal OHNE_MEHRWERTSTEUER = new BigDecimal("0.00");

  /** Nimmt die Positionen als Kopie: Der Aufrufer darf seine Liste danach weiterverwenden. */
  public Rechnung {
    positionen = List.copyOf(positionen);
  }

  /**
   * Eine Rechnung, die nie geloescht und nie storniert wurde, mit Mehrwertsteuer gestellt wird und
   * kein Zahlungsdatum traegt — so entsteht und lebt jede, bis sie geloescht, storniert oder
   * bezahlt wird oder einen Grund bekommt.
   *
   * @param id technische Kennung, oder {@code null} vor dem Speichern
   * @param angebotId Kennung des Angebots
   * @param zustand der Zustand
   * @param rechnungDatum Datum der Rechnung
   * @param leistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
   * @param positionen die Positionen in ihrer Reihenfolge
   * @param nummer die Rechnungsnummer, oder {@code null} im Entwurf
   * @param steuersatz der Steuersatz in Prozent, oder {@code null} im Entwurf
   * @param zahlungszielTage das Zahlungsziel in Tagen, oder {@code null}
   * @param gestelltAm Zeitpunkt des Stellens, oder {@code null} im Entwurf
   * @param pdfSchluessel Schluessel des archivierten Dokuments, oder {@code null}
   * @param empfaenger Kopie des Empfaengers, oder {@code null} im Entwurf
   * @param absender Kopie der eigenen Angaben, oder {@code null} im Entwurf
   * @param createdAt Zeitpunkt der Anlage
   * @param updatedAt Zeitpunkt der letzten Aenderung
   * @param version der Stand der Rechnung
   * @param geaendertVon Kennung des Kontos, das zuletzt geaendert hat, oder {@code null}
   */
  /*
   * Siebzehn Parameter, weil die Rechnung siebzehn lebende Angaben traegt; der Konstruktor erspart
   * jeder Stelle, die eine bestehende Rechnung baut, die leeren Angaben zu Loeschung, Storno und
   * Steuerbefreiung (Plan #544, E18).
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  public Rechnung(
      final @Nullable Long id,
      final long angebotId,
      final Rechnungszustand zustand,
      final LocalDate rechnungDatum,
      final @Nullable String leistungszeitraum,
      final List<Rechnungsposition> positionen,
      final @Nullable String nummer,
      final @Nullable BigDecimal steuersatz,
      final @Nullable Integer zahlungszielTage,
      final @Nullable Instant gestelltAm,
      final @Nullable String pdfSchluessel,
      final @Nullable Belegempfaenger empfaenger,
      final @Nullable Belegabsender absender,
      final Instant createdAt,
      final Instant updatedAt,
      final long version,
      final @Nullable Long geaendertVon) {
    this(
        id,
        angebotId,
        zustand,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        nummer,
        steuersatz,
        zahlungszielTage,
        gestelltAm,
        pdfSchluessel,
        empfaenger,
        absender,
        createdAt,
        updatedAt,
        version,
        geaendertVon,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Die Netto-Summe: die Summe der gerundeten Positionsbetraege, Cent fuer Cent. */
  public BigDecimal netto() {
    return Geldrechnung.summe(positionen.stream().map(Rechnungsposition::betrag));
  }

  /**
   * Die Steuer auf die Netto-Summe, kaufmaennisch auf den Cent gerundet.
   *
   * <p>Aus der Summe und nicht je Position: Zweimal 249,98 ergeben zu 19 Prozent je Position 95,00,
   * aus der Summe 499,96 gerechnet aber 94,99. Massgeblich ist der Betrag, der auf dem Beleg steht,
   * und das ist der aus der Summe.
   *
   * @param satz der Steuersatz in Prozent
   */
  public BigDecimal steuer(final BigDecimal satz) {
    return Geldrechnung.betrag(netto(), satz.movePointLeft(PROZENT));
  }

  /**
   * Die Brutto-Summe: Netto plus Steuer.
   *
   * @param satz der Steuersatz in Prozent
   */
  public BigDecimal brutto(final BigDecimal satz) {
    return netto().add(steuer(satz));
  }

  /**
   * Die Rechnung mit neuen Angaben — nur im Entwurf (#160, Kriterium 12). Die Wahl der
   * Mehrwertsteuer bleibt, wie sie ist.
   *
   * @param neuesDatum Datum der Rechnung
   * @param neuerLeistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
   * @param neuePositionen die vollstaendige Positionsliste in der gewuenschten Reihenfolge
   * @param zeitpunkt Zeitpunkt der Aenderung
   * @throws RechnungszustandPasstNicht wenn die Rechnung schon gestellt ist
   */
  public Rechnung geaendert(
      final LocalDate neuesDatum,
      final @Nullable String neuerLeistungszeitraum,
      final List<Rechnungsposition> neuePositionen,
      final Instant zeitpunkt) {
    return geaendert(
        neuesDatum, neuerLeistungszeitraum, neuePositionen, steuerbefreiung, zeitpunkt);
  }

  /**
   * Die Rechnung mit neuen Angaben und der Wahl der Mehrwertsteuer — nur im Entwurf (Plan #544, E1;
   * #542, Kriterium 1).
   *
   * <p>Der Hinweis entsteht hier noch nicht: Ihn schreibt erst {@link #gestellt} fest (E4).
   *
   * <p><b>Nur ein waehlbarer Grund</b> (Plan #608, E6): Die Betriebsart {@link
   * Steuerbefreiung#KLEINUNTERNEHMER} schreibt allein das Stellen fest; als Wahl des Entwurfs wird
   * sie abgewiesen, auch wenn die Schnittstelle sie schon vorher abwehrt.
   *
   * @param neuesDatum Datum der Rechnung
   * @param neuerLeistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
   * @param neuePositionen die vollstaendige Positionsliste in der gewuenschten Reihenfolge
   * @param neueSteuerbefreiung der Grund, ohne Mehrwertsteuer zu stellen, oder {@code null} fuer
   *     „Mit Mehrwertsteuer"
   * @param zeitpunkt Zeitpunkt der Aenderung
   * @throws RechnungszustandPasstNicht wenn die Rechnung schon gestellt ist
   * @throws IllegalArgumentException wenn der Wert kein waehlbarer Grund ist
   */
  public Rechnung geaendert(
      final LocalDate neuesDatum,
      final @Nullable String neuerLeistungszeitraum,
      final List<Rechnungsposition> neuePositionen,
      final @Nullable Steuerbefreiung neueSteuerbefreiung,
      final Instant zeitpunkt) {
    nurEntwurf();
    if (neueSteuerbefreiung != null && !neueSteuerbefreiung.waehlbar()) {
      throw new IllegalArgumentException(
          "Die Betriebsart " + neueSteuerbefreiung + " ist kein waehlbarer Grund.");
    }
    return new Rechnung(
        id,
        angebotId,
        zustand,
        neuesDatum,
        neuerLeistungszeitraum,
        neuePositionen,
        nummer,
        steuersatz,
        zahlungszielTage,
        gestelltAm,
        pdfSchluessel,
        empfaenger,
        absender,
        createdAt,
        zeitpunkt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        stornoZuId,
        stornoGrund,
        neueSteuerbefreiung,
        steuerhinweis,
        bezahltAm);
  }

  /**
   * Die gestellte Rechnung: festgeschrieben mit Nummer, Satz, Ziel und den beiden Kopien.
   *
   * <p>Positionen, Datum und Leistungszeitraum bleiben, wie sie im Entwurf standen — gestellt wird,
   * was dasteht, nicht etwas anderes. Das Dokument fehlt noch; es entsteht unmittelbar danach und
   * kommt ueber {@link #mitDokument(String)} dazu (Plan #169, E7).
   *
   * <p><b>Mit Grund wird ohne Mehrwertsteuer gestellt</b> (Plan #544, E2 und E4): Festgeschrieben
   * werden dann der Satz 0,00 statt des geltenden und der Hinweis des Grundes. Der Hinweis kommt
   * allein aus {@link Steuerbefreiung#hinweis()}, kein Aufrufer kann einen anderen Text
   * unterschieben.
   *
   * @param neueNummer die gezogene Rechnungsnummer
   * @param neuerSteuersatz der geltende Steuersatz in Prozent; mit Grund nicht festgeschrieben
   * @param neuesZahlungsziel das geltende Zahlungsziel in Tagen
   * @param neuerEmpfaenger Kopie des Empfaengers, wie er jetzt gilt
   * @param neuerAbsender Kopie der eigenen Angaben, wie sie jetzt gelten
   * @param zeitpunkt Zeitpunkt des Stellens
   * @throws RechnungszustandPasstNicht wenn die Rechnung schon gestellt ist
   */
  public Rechnung gestellt(
      final String neueNummer,
      final BigDecimal neuerSteuersatz,
      final int neuesZahlungsziel,
      final Belegempfaenger neuerEmpfaenger,
      final Belegabsender neuerAbsender,
      final Instant zeitpunkt) {
    return gestellt(
        neueNummer,
        neuerSteuersatz,
        neuesZahlungsziel,
        neuerEmpfaenger,
        neuerAbsender,
        zeitpunkt,
        steuerbefreiung);
  }

  /**
   * Die gestellte Rechnung mit dem wirksamen Wert statt der Wahl des Entwurfs (Plan #608, E2;
   * fachliche Quelle #556, Kriterien 4 und 9).
   *
   * <p>Im Kleinunternehmer-Betrieb ist {@link Steuerbefreiung#KLEINUNTERNEHMER} wirksam, gleich
   * welcher Grund am Entwurf gewaehlt ist; sonst die Wahl des Entwurfs. Festgeschrieben werden der
   * wirksame Wert, mit ihm der Satz 0,00 und sein Hinweis, ohne ihn der geltende Satz — wie beim
   * Stellen mit der Wahl des Entwurfs. Die Wahl selbst geht dabei nicht in die gestellte Rechnung
   * ein.
   *
   * @param neueNummer die gezogene Rechnungsnummer
   * @param neuerSteuersatz der geltende Steuersatz in Prozent; mit wirksamem Wert nicht
   *     festgeschrieben
   * @param neuesZahlungsziel das geltende Zahlungsziel in Tagen
   * @param neuerEmpfaenger Kopie des Empfaengers, wie er jetzt gilt
   * @param neuerAbsender Kopie der eigenen Angaben, wie sie jetzt gelten
   * @param zeitpunkt Zeitpunkt des Stellens
   * @param wirksam der Grund oder die Betriebsart, die beim Stellen gilt, oder {@code null} fuer
   *     „Mit Mehrwertsteuer"
   * @throws RechnungszustandPasstNicht wenn die Rechnung schon gestellt ist
   */
  public Rechnung gestellt(
      final String neueNummer,
      final BigDecimal neuerSteuersatz,
      final int neuesZahlungsziel,
      final Belegempfaenger neuerEmpfaenger,
      final Belegabsender neuerAbsender,
      final Instant zeitpunkt,
      final @Nullable Steuerbefreiung wirksam) {
    nurEntwurf();
    final boolean ohneMehrwertsteuer = wirksam != null;
    return new Rechnung(
        id,
        angebotId,
        Rechnungszustand.GESTELLT,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        neueNummer,
        ohneMehrwertsteuer ? OHNE_MEHRWERTSTEUER : neuerSteuersatz,
        neuesZahlungsziel,
        zeitpunkt,
        pdfSchluessel,
        neuerEmpfaenger,
        neuerAbsender,
        createdAt,
        zeitpunkt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        stornoZuId,
        stornoGrund,
        wirksam,
        wirksam == null ? null : wirksam.hinweis(),
        bezahltAm);
  }

  /**
   * Die gestellte Rechnung mit dem Schluessel ihres archivierten Dokuments (Plan #169, E7).
   *
   * <p>Ohne Zeitpunkt: Das Dokument entsteht im selben Schritt wie das Stellen, und {@link
   * #updatedAt()} nennt bereits diesen Zeitpunkt.
   *
   * @param schluessel Schluessel des Dokuments im Objektspeicher
   * @throws RechnungszustandPasstNicht wenn die Rechnung noch Entwurf ist
   */
  public Rechnung mitDokument(final String schluessel) {
    if (!zustand.istGestellt()) {
      throw new RechnungszustandPasstNicht();
    }
    return new Rechnung(
        id,
        angebotId,
        zustand,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        nummer,
        steuersatz,
        zahlungszielTage,
        gestelltAm,
        schluessel,
        empfaenger,
        absender,
        createdAt,
        updatedAt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        stornoZuId,
        stornoGrund,
        steuerbefreiung,
        steuerhinweis,
        bezahltAm);
  }

  /**
   * Die gestellte Rechnung mit dem Ausgang ihrer Forderung (Issue #253) und, bei {@code BEZAHLT},
   * dem Tag der Zahlung (Plan #587, E7).
   *
   * <p><b>Nichts Festgeschriebenes aendert sich dabei</b>: Nummer, Steuersatz, Zahlungsziel, der
   * Zeitpunkt des Stellens, das Dokument, die beiden Kopien und die Positionen bleiben, wie sie
   * sind — der neue Zustand sagt allein, wie die Forderung ausgegangen ist. Nur {@link
   * #updatedAt()} rueckt vor.
   *
   * <p><b>Ein Zahlungsdatum gibt es nur bei {@code BEZAHLT}</b>: Mit diesem Ziel wird das
   * uebergebene Datum uebernommen, mit jedem anderen ist das Zahlungsdatum danach leer — „Zurueck
   * auf gestellt" entfernt es (#507, Kriterium 14). {@code BEZAHLT} ohne Datum und ein Datum mit
   * einem anderen Ziel sind Programmierfehler und werden nicht still hingenommen (Plan #587, E7).
   *
   * @param ziel der neue Zustand
   * @param datum der Tag der Zahlung bei {@code BEZAHLT}, sonst {@code null}
   * @param jetzt Zeitpunkt der Umstellung
   * @throws RechnungszustandPasstNicht wenn der Uebergang keine der drei Kanten ist
   * @throws IllegalArgumentException wenn bei {@code BEZAHLT} das Datum fehlt oder ein Datum mit
   *     einem anderen Ziel kommt
   */
  public Rechnung mitZustand(
      final Rechnungszustand ziel, final @Nullable LocalDate datum, final Instant jetzt) {
    if (!erlaubt(ziel)) {
      throw new RechnungszustandPasstNicht();
    }
    final @Nullable LocalDate mitDatum = Rechnungszustand.zahlungsdatum(ziel, datum);
    return new Rechnung(
        id,
        angebotId,
        ziel,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        nummer,
        steuersatz,
        zahlungszielTage,
        gestelltAm,
        pdfSchluessel,
        empfaenger,
        absender,
        createdAt,
        jetzt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        stornoZuId,
        stornoGrund,
        steuerbefreiung,
        steuerhinweis,
        mitDatum);
  }

  /**
   * Die gestellte Rechnung als storniert, mit dem freiwilligen Grund (Plan #514, E2 und E10).
   *
   * <p>Nur aus {@code GESTELLT}: Eine bezahlte oder abgeschriebene Rechnung geht zuerst zurueck auf
   * gestellt (#509, Geklaerter Stand 2), und ein zweites Storno gibt es nicht. Festgeschriebenes
   * bleibt wie beim Ausgang der Forderung unveraendert; nur Zustand, Grund und {@link #updatedAt()}
   * aendern sich. Der Grund wird am Rand von Leerraum befreit, und ein leerer Grund ist keiner — er
   * wird {@code null}.
   *
   * @param grund warum storniert wird, oder {@code null}
   * @param jetzt Zeitpunkt des Stornos
   * @throws RechnungszustandPasstNicht wenn die Rechnung nicht im Zustand {@code GESTELLT} ist
   */
  public Rechnung storniert(final @Nullable String grund, final Instant jetzt) {
    if (zustand != Rechnungszustand.GESTELLT) {
      throw new RechnungszustandPasstNicht();
    }
    return new Rechnung(
        id,
        angebotId,
        Rechnungszustand.STORNIERT,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        nummer,
        steuersatz,
        zahlungszielTage,
        gestelltAm,
        pdfSchluessel,
        empfaenger,
        absender,
        createdAt,
        jetzt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        stornoZuId,
        grund == null || grund.isBlank() ? null : grund.strip(),
        steuerbefreiung,
        steuerhinweis,
        null);
  }

  /**
   * Die Stornorechnung zu einer gestellten Rechnung (Plan #514, E1 und E13).
   *
   * <p>Ihre Positionen sind festgeschriebene Kopien der Positionen des Ursprungs mit negierter
   * Menge und unveraendertem Einzelpreis — <b>das Vorzeichen setzt allein diese Fabrik</b>. Weil
   * kaufmaennisch vom Nullpunkt weg gerundet wird, sind Netto, Steuer und Brutto auf den Cent die
   * negierten Summen des Ursprungs. Steuersatz, Zahlungsziel, Leistungszeitraum und Angebot kommen
   * vom Ursprung, ebenso Grund und Hinweis einer Rechnung ohne Mehrwertsteuer (Plan #544, E11);
   * Nummer, Datum, die beiden Kopien und der Zeitpunkt sind die des Stornos. Das Dokument entsteht
   * danach und kommt ueber {@link #mitDokument(String)} dazu.
   *
   * <p>Der Ursprung steht in {@code GESTELLT} oder schon in {@code STORNIERT}: Der Anwendungsfall
   * darf die Stornorechnung vor oder nach dem Umstellen des Ursprungs bauen. Jeder andere Zustand
   * wird abgewiesen — ein Entwurf hat nichts Festgeschriebenes, eine bezahlte oder abgeschriebene
   * Rechnung wird nicht storniert, und eine Stornorechnung storniert man nicht.
   *
   * @param ursprung die gespeicherte Rechnung, die aufgehoben wird
   * @param nummer die gezogene Nummer der Stornorechnung
   * @param datum das Datum der Stornorechnung
   * @param empfaenger Kopie des Empfaengers fuer die Stornorechnung
   * @param absender Kopie der eigenen Angaben fuer die Stornorechnung
   * @param jetzt Zeitpunkt des Stornos
   * @return die Stornorechnung, noch ohne Kennung und ohne Dokument
   * @throws RechnungszustandPasstNicht wenn der Ursprung weder gestellt noch storniert ist
   * @throws IllegalStateException wenn der Ursprung noch nicht gespeichert ist
   */
  public static Rechnung stornorechnungZu(
      final Rechnung ursprung,
      final String nummer,
      final LocalDate datum,
      final Belegempfaenger empfaenger,
      final Belegabsender absender,
      final Instant jetzt) {
    if (ursprung.zustand() != Rechnungszustand.GESTELLT
        && ursprung.zustand() != Rechnungszustand.STORNIERT) {
      throw new RechnungszustandPasstNicht();
    }
    return new Rechnung(
        null,
        ursprung.angebotId(),
        Rechnungszustand.STORNORECHNUNG,
        datum,
        ursprung.leistungszeitraum(),
        ursprung.positionen().stream().map(Rechnung::negiert).toList(),
        nummer,
        ursprung.steuersatz(),
        ursprung.zahlungszielTage(),
        jetzt,
        null,
        empfaenger,
        absender,
        jetzt,
        jetzt,
        0L,
        null,
        null,
        null,
        ursprung.requireId(),
        null,
        ursprung.steuerbefreiung(),
        ursprung.steuerhinweis(),
        null);
  }

  /* Die Kopie einer Position mit negierter Menge — Preis, Einheit und Zuordnung bleiben. */
  private static Rechnungsposition negiert(final Rechnungsposition position) {
    return new Rechnungsposition(
        position.angebotPositionId(),
        position.bezeichnung(),
        position.menge().negate(),
        position.einheit(),
        position.einzelpreis());
  }

  /**
   * Die Rechnung mit dem Konto, das sie gerade geaendert hat (Plan #415, E14).
   *
   * <p>Ein eigener Schritt neben den Uebergaengen, wie am Angebot: Wer aendert, ist eine Angabe des
   * Anwendungsfalls, nicht der fachlichen Regel. Die Version bleibt, wie sie ist — sie zaehlt der
   * Bestand beim Schreiben weiter.
   *
   * @param konto Kennung des handelnden Kontos
   */
  public Rechnung durch(final long konto) {
    return new Rechnung(
        id,
        angebotId,
        zustand,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        nummer,
        steuersatz,
        zahlungszielTage,
        gestelltAm,
        pdfSchluessel,
        empfaenger,
        absender,
        createdAt,
        updatedAt,
        version,
        konto,
        geloeschtAm,
        geloeschtVon,
        stornoZuId,
        stornoGrund,
        steuerbefreiung,
        steuerhinweis,
        bezahltAm);
  }

  /**
   * Der Entwurf mit dem Kennzeichen der Loeschung (#160, Kriterium 12; Plan #415, E17).
   *
   * <p>Die Zeile bleibt mit Zeitpunkt und Konto der Loeschung, die Positionen fallen weg: Sie
   * zeigen ohne {@code ON DELETE} auf die Positionen des Angebots, und eine gekennzeichnete
   * Rechnung, die sie behielte, sperrte diese Positionen fuer immer. Nur ein Entwurf laesst sich
   * loeschen — eine gestellte Rechnung risse ein Loch in den Nummernkreis.
   *
   * @param konto Kennung des loeschenden Kontos
   * @param zeitpunkt Zeitpunkt der Loeschung
   * @throws RechnungszustandPasstNicht wenn die Rechnung schon gestellt ist
   */
  public Rechnung geloescht(final long konto, final Instant zeitpunkt) {
    nurEntwurf();
    return new Rechnung(
        id,
        angebotId,
        zustand,
        rechnungDatum,
        leistungszeitraum,
        List.of(),
        nummer,
        steuersatz,
        zahlungszielTage,
        gestelltAm,
        pdfSchluessel,
        empfaenger,
        absender,
        createdAt,
        updatedAt,
        version,
        geaendertVon,
        zeitpunkt,
        konto,
        stornoZuId,
        stornoGrund,
        steuerbefreiung,
        steuerhinweis,
        bezahltAm);
  }

  /* Die Kantenregel steht im Aufzaehlungstyp; die nachgetragene Rechnung fragt dort dieselbe (E4). */
  private boolean erlaubt(final Rechnungszustand ziel) {
    return Rechnungszustand.ausgangswechselErlaubt(zustand, ziel);
  }

  private void nurEntwurf() {
    if (zustand != Rechnungszustand.ENTWURF) {
      throw new RechnungszustandPasstNicht();
    }
  }
}
