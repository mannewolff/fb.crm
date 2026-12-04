package org.mwolff.fbcrm.rechnung.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Identifiable;
import org.mwolff.fbcrm.rechnung.application.RechnungszustandPasstNicht;

/**
 * Eine Rechnung, die ausserhalb von fb.crm geschrieben und hier nur mit ihren Eckdaten erfasst
 * wurde (Plan #259, E1; fachliche Quelle #254).
 *
 * <p>Ein eigenes Aggregat neben {@link Rechnung}: fb.crm kennt weder ihre Positionen noch ihr
 * Angebot, also gibt es nichts zu rechnen und nichts festzuschreiben. Netto und Brutto sind
 * Eingaben und gelten, wie sie erfasst wurden — fb.crm rechnet sie nicht nach (#254, Kriterium 3).
 *
 * <p><b>Zwei Invarianten</b> haelt schon der Konstruktor, damit kein Weg an ihnen vorbeifuehrt:
 * Brutto liegt nie unter Netto (E9), und einen Entwurf gibt es bei ihr nicht (E6, Kriterium 8) —
 * sie steht von Anfang an auf {@code GESTELLT}. Beide Verletzungen sind ein Programmierfehler und
 * werfen {@link IllegalArgumentException}; die Meldung am Feld gibt der Anwendungsfall, bevor er
 * das Aggregat baut. Dieselben Grenzen ziehen die CHECKs in {@code V22__rechnung_nachgetragen.sql}.
 *
 * <p>Am Ausgang der Forderung nimmt sie teil wie jede gestellte Rechnung: {@link
 * #mitZustand(Rechnungszustand, LocalDate, Instant)} fragt dieselbe Kantenregel wie die Rechnung
 * ({@link Rechnungszustand#ausgangswechselErlaubt}, E4). Aendern laesst sie sich in jedem Zustand
 * (#254, Kriterium 10).
 *
 * <p><b>Geloescht wird mit Kennzeichen</b> (Plan #415, E17): {@link #geloescht(long, Instant)}
 * haelt Zeitpunkt und Konto fest, damit ein spaeterer Zugriff beides nennen kann.
 *
 * <p>Unveraenderlich: Jeder Uebergang liefert eine neue Instanz. Der Zeitpunkt kommt von aussen,
 * weil die Domaene keine Uhr kennt (CLAUDE-java.md §6.2).
 *
 * @param id technische Kennung — {@code null}, solange die Rechnung nicht gespeichert ist
 * @param firmaId Kennung der Firma, an die die Rechnung ging; ein Verweis, keine Kopie (Kriterium
 *     11)
 * @param nummer die frei erfasste Rechnungsnummer
 * @param rechnungDatum Datum der Rechnung
 * @param netto der Nettobetrag, wie erfasst
 * @param brutto der Bruttobetrag, wie erfasst; nie kleiner als {@code netto}
 * @param zustand gestellt, bezahlt oder abgeschrieben — nie Entwurf
 * @param pdfSchluessel Schluessel des hinterlegten Originals, oder {@code null} ohne Original
 * @param createdAt Zeitpunkt der Erfassung
 * @param updatedAt Zeitpunkt der letzten Aenderung
 * @param version der Stand der Rechnung, wie ihn {@code If-Match} vorlegt (Plan #415, E1); 0 vor
 *     der ersten Aenderung, danach fuehrt ihn der Bestand
 * @param geaendertVon Kennung des Kontos, das die Rechnung zuletzt geaendert hat, oder {@code
 *     null}, solange sie das nicht weiss (Plan #415, E14)
 * @param geloeschtAm Zeitpunkt der Loeschung, oder {@code null} fuer eine bestehende Rechnung (Plan
 *     #415, E17)
 * @param geloeschtVon Kennung des Kontos, das die Rechnung geloescht hat, oder {@code null}
 * @param bezahltAm der Tag, an dem das Geld kam, oder {@code null} — immer ausser im Zustand {@code
 *     BEZAHLT}, und auch dort bei Rechnungen, die vor dem Zahlungsdatum bezahlt wurden (Plan #587,
 *     E2 und E7)
 */
public record NachgetrageneRechnung(
    @Nullable Long id,
    long firmaId,
    String nummer,
    LocalDate rechnungDatum,
    BigDecimal netto,
    BigDecimal brutto,
    Rechnungszustand zustand,
    @Nullable String pdfSchluessel,
    Instant createdAt,
    Instant updatedAt,
    long version,
    @Nullable Long geaendertVon,
    @Nullable Instant geloeschtAm,
    @Nullable Long geloeschtVon,
    @Nullable LocalDate bezahltAm)
    implements Identifiable {

  /** Prueft die beiden Invarianten; die Meldung am Feld kommt aus der Anwendungsschicht. */
  public NachgetrageneRechnung {
    if (brutto.compareTo(netto) < 0) {
      throw new IllegalArgumentException("Brutto liegt unter Netto: " + brutto + " unter " + netto);
    }
    if (!zustand.istGestellt()) {
      throw new IllegalArgumentException("Eine nachgetragene Rechnung ist nie ein Entwurf.");
    }
  }

  /**
   * Eine Rechnung, die nie geloescht wurde und kein Zahlungsdatum traegt — so entsteht und lebt
   * jede, bis sie geloescht oder bezahlt wird.
   *
   * @param id technische Kennung, oder {@code null} vor dem Speichern
   * @param firmaId Kennung der Firma
   * @param nummer die Rechnungsnummer
   * @param rechnungDatum Datum der Rechnung
   * @param netto der Nettobetrag
   * @param brutto der Bruttobetrag
   * @param zustand der Zustand
   * @param pdfSchluessel Schluessel des Originals, oder {@code null}
   * @param createdAt Zeitpunkt der Erfassung
   * @param updatedAt Zeitpunkt der letzten Aenderung
   * @param version der Stand der Rechnung
   * @param geaendertVon Kennung des Kontos, das zuletzt geaendert hat, oder {@code null}
   */
  /*
   * Zwoelf Parameter, weil die Rechnung zwoelf lebende Angaben traegt; der Konstruktor erspart
   * jeder Stelle, die eine bestehende Rechnung baut, die beiden leeren Angaben zur Loeschung.
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  public NachgetrageneRechnung(
      final @Nullable Long id,
      final long firmaId,
      final String nummer,
      final LocalDate rechnungDatum,
      final BigDecimal netto,
      final BigDecimal brutto,
      final Rechnungszustand zustand,
      final @Nullable String pdfSchluessel,
      final Instant createdAt,
      final Instant updatedAt,
      final long version,
      final @Nullable Long geaendertVon) {
    this(
        id,
        firmaId,
        nummer,
        rechnungDatum,
        netto,
        brutto,
        zustand,
        pdfSchluessel,
        createdAt,
        updatedAt,
        version,
        geaendertVon,
        null,
        null,
        null);
  }

  /**
   * Die Rechnung mit neuen Eckdaten — in jedem Zustand (#254, Kriterium 10).
   *
   * <p>Zustand, Zahlungsdatum und Original bleiben, wie sie sind; fuer alle drei gibt es eigene
   * Uebergaenge.
   *
   * @param neueFirmaId Kennung der Firma
   * @param neueNummer die Rechnungsnummer
   * @param neuesDatum Datum der Rechnung
   * @param neuesNetto der Nettobetrag
   * @param neuesBrutto der Bruttobetrag
   * @param zeitpunkt Zeitpunkt der Aenderung
   * @throws IllegalArgumentException wenn das neue Brutto unter dem neuen Netto liegt
   */
  public NachgetrageneRechnung geaendert(
      final long neueFirmaId,
      final String neueNummer,
      final LocalDate neuesDatum,
      final BigDecimal neuesNetto,
      final BigDecimal neuesBrutto,
      final Instant zeitpunkt) {
    return new NachgetrageneRechnung(
        id,
        neueFirmaId,
        neueNummer,
        neuesDatum,
        neuesNetto,
        neuesBrutto,
        zustand,
        pdfSchluessel,
        createdAt,
        zeitpunkt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        bezahltAm);
  }

  /**
   * Die Rechnung mit dem Ausgang ihrer Forderung (Issue #253, #254 Kriterium 8) und, bei {@code
   * BEZAHLT}, dem Tag der Zahlung (Plan #587, E7).
   *
   * <p>Mit {@code BEZAHLT} wird das uebergebene Datum uebernommen, mit jedem anderen Ziel ist das
   * Zahlungsdatum danach leer — dieselbe Regel wie an der Rechnung ({@link
   * Rechnungszustand#zahlungsdatum}).
   *
   * @param ziel der neue Zustand
   * @param datum der Tag der Zahlung bei {@code BEZAHLT}, sonst {@code null}
   * @param jetzt Zeitpunkt der Umstellung
   * @throws RechnungszustandPasstNicht wenn der Uebergang keine der drei Kanten ist
   * @throws IllegalArgumentException wenn bei {@code BEZAHLT} das Datum fehlt oder ein Datum mit
   *     einem anderen Ziel kommt
   */
  public NachgetrageneRechnung mitZustand(
      final Rechnungszustand ziel, final @Nullable LocalDate datum, final Instant jetzt) {
    if (!Rechnungszustand.ausgangswechselErlaubt(zustand, ziel)) {
      throw new RechnungszustandPasstNicht();
    }
    final @Nullable LocalDate mitDatum = Rechnungszustand.zahlungsdatum(ziel, datum);
    return new NachgetrageneRechnung(
        id,
        firmaId,
        nummer,
        rechnungDatum,
        netto,
        brutto,
        ziel,
        pdfSchluessel,
        createdAt,
        jetzt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        mitDatum);
  }

  /**
   * Die Rechnung mit hinterlegtem Original; ein vorhandenes wird ersetzt (#254, Kriterium 10).
   *
   * @param schluessel Schluessel des Originals im Objektspeicher
   * @param jetzt Zeitpunkt der Aenderung
   */
  public NachgetrageneRechnung mitDokument(final String schluessel, final Instant jetzt) {
    return new NachgetrageneRechnung(
        id,
        firmaId,
        nummer,
        rechnungDatum,
        netto,
        brutto,
        zustand,
        schluessel,
        createdAt,
        jetzt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        bezahltAm);
  }

  /**
   * Die Rechnung ohne Original (#254, Kriterium 10).
   *
   * @param jetzt Zeitpunkt der Aenderung
   */
  public NachgetrageneRechnung ohneDokument(final Instant jetzt) {
    return new NachgetrageneRechnung(
        id,
        firmaId,
        nummer,
        rechnungDatum,
        netto,
        brutto,
        zustand,
        null,
        createdAt,
        jetzt,
        version,
        geaendertVon,
        geloeschtAm,
        geloeschtVon,
        bezahltAm);
  }

  /**
   * Die Rechnung mit dem Konto, das sie gerade geaendert hat (Plan #415, E14).
   *
   * <p>Ein eigener Schritt neben den Uebergaengen, wie an der Rechnung: Wer aendert, ist eine
   * Angabe des Anwendungsfalls, nicht der fachlichen Regel. Die Version bleibt, wie sie ist — sie
   * zaehlt der Bestand beim Schreiben weiter.
   *
   * @param konto Kennung des handelnden Kontos
   */
  public NachgetrageneRechnung durch(final long konto) {
    return new NachgetrageneRechnung(
        id,
        firmaId,
        nummer,
        rechnungDatum,
        netto,
        brutto,
        zustand,
        pdfSchluessel,
        createdAt,
        updatedAt,
        version,
        konto,
        geloeschtAm,
        geloeschtVon,
        bezahltAm);
  }

  /**
   * Die Rechnung mit dem Kennzeichen der Loeschung — in jedem Zustand (#254, Kriterium 10; Plan
   * #415, E17).
   *
   * <p>Die Zeile bleibt mit Zeitpunkt und Konto der Loeschung, damit ein spaeterer Zugriff beides
   * nennen kann. Anders als die Rechnung kennt sie keine Grenze: fb.crm hat sie nicht erzeugt, also
   * gibt es nichts festzuschreiben und keine Luecke im Nummernkreis.
   *
   * @param konto Kennung des loeschenden Kontos
   * @param zeitpunkt Zeitpunkt der Loeschung
   */
  public NachgetrageneRechnung geloescht(final long konto, final Instant zeitpunkt) {
    return new NachgetrageneRechnung(
        id,
        firmaId,
        nummer,
        rechnungDatum,
        netto,
        brutto,
        zustand,
        pdfSchluessel,
        createdAt,
        updatedAt,
        version,
        geaendertVon,
        zeitpunkt,
        konto,
        bezahltAm);
  }
}
