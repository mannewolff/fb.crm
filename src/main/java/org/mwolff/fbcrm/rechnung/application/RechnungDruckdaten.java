package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;

/**
 * Alles, was auf dem Rechnungsdokument steht (E10, Vorlage {@code docs/vorlage-rechnung.pdf}).
 *
 * <p>Der Record kennt weder eine {@code Rechnung} noch eine Uhr: Was ein Beleg zeigt, ist beim
 * Stellen entschieden worden, und wer den Satz rechnet, soll dafuer nichts nachschlagen und nichts
 * ableiten muessen. Deshalb stehen hier auch Netto, Steuer und Brutto als fertige Zahlen — sie
 * kommen aus {@code Rechnung}, das sie nach der einen Regel in {@code Geldrechnung} rechnet, und
 * eine zweite Rechnung an dieser Stelle koennte davon abweichen.
 *
 * @param absender eigene Angaben, wie sie beim Stellen galten
 * @param empfaenger Firma und Anschrift, wie sie beim Stellen galten
 * @param nummer die Rechnungsnummer, wie sie im Titel steht
 * @param rechnungDatum Datum der Rechnung
 * @param leistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
 * @param positionen die Positionen in ihrer Reihenfolge
 * @param netto Netto-Summe
 * @param steuersatz Steuersatz in Prozent
 * @param steuer Steuer auf die Netto-Summe
 * @param brutto Brutto-Summe
 * @param zahlungszielTage Zahlungsziel in Tagen; 0 bedeutet sofort faellig
 * @param stornobezug bei einer Stornorechnung Nummer und Datum der Rechnung, die sie aufhebt, sonst
 *     {@code null} (Plan #514, E8); ist er gesetzt, traegt der Beleg den Titel „Stornorechnung" mit
 *     der Zeile des Bezugs, keinen Einleitungssatz und keinen Satz zum Zahlungsziel
 * @param steuerhinweis bei einer Rechnung ohne Mehrwertsteuer der festgeschriebene Hinweis ihres
 *     Grundes, sonst {@code null} (Plan #544, E15); ist er gesetzt, traegt der Summenblock eine
 *     einzige Zeile „Gesamtbetrag" und den Hinweis direkt darunter
 * @param kundenUmsatzsteuerId die USt-IdNr. des Kunden, die unter seiner Anschrift steht — nur beim
 *     Grund „Geschäftskunde im EU-Ausland", sonst {@code null}
 * @param eigeneUmsatzsteuerIdBeimHinweis die eigene USt-IdNr., die unter dem Hinweis steht — nur
 *     beim Grund „Geschäftskunde im EU-Ausland", sonst {@code null}
 * @param angebot bei einem Angebotsdokument Gueltigkeit, Titel und Beschreibung, sonst {@code null}
 *     (Plan #578, E8); ist er gesetzt, traegt der Beleg die Ueberschrift „Angebot" mit diesen
 *     Angaben, keinen Einleitungssatz und keinen Satz zum Zahlungsziel, und der Ansprechpartner des
 *     Empfaengers steht unter der Firma
 * @param erinnerung bei einer Zahlungserinnerung Rechnung, Betrag und Frist, auf die sie sich
 *     bezieht, sonst {@code null} (Plan #597, E5); ist sie gesetzt, traegt der Beleg den Titel
 *     „Zahlungserinnerung", Anrede, den festen Text und den Gruss, aber keine Positionen, keine
 *     Summen, keinen Einleitungssatz und keinen Satz zum Zahlungsziel
 */
public record RechnungDruckdaten(
    Belegabsender absender,
    Belegempfaenger empfaenger,
    String nummer,
    LocalDate rechnungDatum,
    @Nullable String leistungszeitraum,
    List<Druckposition> positionen,
    BigDecimal netto,
    BigDecimal steuersatz,
    BigDecimal steuer,
    BigDecimal brutto,
    int zahlungszielTage,
    @Nullable Stornobezug stornobezug,
    @Nullable String steuerhinweis,
    @Nullable String kundenUmsatzsteuerId,
    @Nullable String eigeneUmsatzsteuerIdBeimHinweis,
    @Nullable Angebotskopf angebot,
    @Nullable Erinnerungsbezug erinnerung) {

  /** Nimmt die Positionen als Kopie: Der Aufrufer darf seine Liste danach weiterverwenden. */
  public RechnungDruckdaten {
    positionen = List.copyOf(positionen);
  }

  /**
   * Ein Beleg, der keine Zahlungserinnerung ist — so bauen ihn alle Stellen, die eine Rechnung oder
   * ein Angebot setzen (Plan #597, E5).
   *
   * @param absender eigene Angaben
   * @param empfaenger Firma und Anschrift
   * @param nummer die Rechnungsnummer
   * @param rechnungDatum Datum der Rechnung
   * @param leistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
   * @param positionen die Positionen in ihrer Reihenfolge
   * @param netto Netto-Summe
   * @param steuersatz Steuersatz in Prozent
   * @param steuer Steuer auf die Netto-Summe
   * @param brutto Brutto-Summe
   * @param zahlungszielTage Zahlungsziel in Tagen
   * @param stornobezug Nummer und Datum der aufgehobenen Rechnung, oder {@code null}
   * @param steuerhinweis der Hinweis ohne Mehrwertsteuer, oder {@code null}
   * @param kundenUmsatzsteuerId die gedruckte USt-IdNr. des Kunden, oder {@code null}
   * @param eigeneUmsatzsteuerIdBeimHinweis die eigene USt-IdNr. beim Hinweis, oder {@code null}
   * @param angebot Gueltigkeit, Titel und Beschreibung eines Angebots, oder {@code null}
   */
  /*
   * Sechzehn Parameter, weil der Beleg sechzehn Angaben ohne die Erinnerung traegt; der
   * Konstruktor erspart jeder Stelle, die eine Rechnung oder ein Angebot setzt, die leere Angabe
   * (Plan #597, E5).
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  public RechnungDruckdaten(
      final Belegabsender absender,
      final Belegempfaenger empfaenger,
      final String nummer,
      final LocalDate rechnungDatum,
      final @Nullable String leistungszeitraum,
      final List<Druckposition> positionen,
      final BigDecimal netto,
      final BigDecimal steuersatz,
      final BigDecimal steuer,
      final BigDecimal brutto,
      final int zahlungszielTage,
      final @Nullable Stornobezug stornobezug,
      final @Nullable String steuerhinweis,
      final @Nullable String kundenUmsatzsteuerId,
      final @Nullable String eigeneUmsatzsteuerIdBeimHinweis,
      final @Nullable Angebotskopf angebot) {
    this(
        absender,
        empfaenger,
        nummer,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        netto,
        steuersatz,
        steuer,
        brutto,
        zahlungszielTage,
        stornobezug,
        steuerhinweis,
        kundenUmsatzsteuerId,
        eigeneUmsatzsteuerIdBeimHinweis,
        angebot,
        null);
  }

  /**
   * Die Druckdaten einer Zahlungserinnerung (Plan #597, E5): ohne Positionen, mit dem Datum der
   * Erinnerung als Datum des Belegs — es steht bei Ort und Datum — und der Nummer der Rechnung, auf
   * die sie sich bezieht; eine eigene Nummer hat sie nicht (#511, Kriterium 7). Die Summen tragen
   * den Bruttobetrag der Rechnung, gedruckt wird er nur im Text.
   *
   * @param absender eigene Angaben, wie sie am Tag der Erinnerung gelten
   * @param empfaenger Firma und Anschrift, wie sie an der Rechnung festgeschrieben sind
   * @param datum das Datum der Erinnerung
   * @param erinnerung Rechnung, Betrag und Frist
   * @return die Druckdaten der Erinnerung
   */
  public static RechnungDruckdaten zahlungserinnerung(
      final Belegabsender absender,
      final Belegempfaenger empfaenger,
      final LocalDate datum,
      final Erinnerungsbezug erinnerung) {
    return new RechnungDruckdaten(
        absender,
        empfaenger,
        erinnerung.rechnungsnummer(),
        datum,
        null,
        List.of(),
        erinnerung.brutto(),
        BigDecimal.ZERO,
        BigDecimal.ZERO,
        erinnerung.brutto(),
        0,
        null,
        null,
        null,
        null,
        null,
        erinnerung);
  }

  /**
   * Ein Beleg, der kein Angebot ist — so bauen ihn alle Stellen, die eine Rechnung setzen (Plan
   * #578, E8).
   *
   * @param absender eigene Angaben
   * @param empfaenger Firma und Anschrift
   * @param nummer die Rechnungsnummer
   * @param rechnungDatum Datum der Rechnung
   * @param leistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
   * @param positionen die Positionen in ihrer Reihenfolge
   * @param netto Netto-Summe
   * @param steuersatz Steuersatz in Prozent
   * @param steuer Steuer auf die Netto-Summe
   * @param brutto Brutto-Summe
   * @param zahlungszielTage Zahlungsziel in Tagen
   * @param stornobezug Nummer und Datum der aufgehobenen Rechnung, oder {@code null}
   * @param steuerhinweis der Hinweis ohne Mehrwertsteuer, oder {@code null}
   * @param kundenUmsatzsteuerId die gedruckte USt-IdNr. des Kunden, oder {@code null}
   * @param eigeneUmsatzsteuerIdBeimHinweis die eigene USt-IdNr. beim Hinweis, oder {@code null}
   */
  /*
   * Fuenfzehn Parameter, weil die Rechnung fuenfzehn Angaben ohne das Angebot traegt; der
   * Konstruktor erspart jeder Stelle, die eine Rechnung setzt, die leere Angabe (Plan #578, E8).
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  public RechnungDruckdaten(
      final Belegabsender absender,
      final Belegempfaenger empfaenger,
      final String nummer,
      final LocalDate rechnungDatum,
      final @Nullable String leistungszeitraum,
      final List<Druckposition> positionen,
      final BigDecimal netto,
      final BigDecimal steuersatz,
      final BigDecimal steuer,
      final BigDecimal brutto,
      final int zahlungszielTage,
      final @Nullable Stornobezug stornobezug,
      final @Nullable String steuerhinweis,
      final @Nullable String kundenUmsatzsteuerId,
      final @Nullable String eigeneUmsatzsteuerIdBeimHinweis) {
    this(
        absender,
        empfaenger,
        nummer,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        netto,
        steuersatz,
        steuer,
        brutto,
        zahlungszielTage,
        stornobezug,
        steuerhinweis,
        kundenUmsatzsteuerId,
        eigeneUmsatzsteuerIdBeimHinweis,
        null);
  }

  /**
   * Ein Beleg mit Mehrwertsteuer — ohne Hinweis und ohne gedruckte USt-IdNrn. So bauen ihn alle
   * Stellen, die keinen Grund kennen, etwa der Probedruck (Plan #544, E18).
   *
   * @param absender eigene Angaben
   * @param empfaenger Firma und Anschrift
   * @param nummer die Rechnungsnummer
   * @param rechnungDatum Datum der Rechnung
   * @param leistungszeitraum Zeitraum der Leistung als Text, oder {@code null}
   * @param positionen die Positionen in ihrer Reihenfolge
   * @param netto Netto-Summe
   * @param steuersatz Steuersatz in Prozent
   * @param steuer Steuer auf die Netto-Summe
   * @param brutto Brutto-Summe
   * @param zahlungszielTage Zahlungsziel in Tagen
   * @param stornobezug Nummer und Datum der aufgehobenen Rechnung, oder {@code null}
   */
  /*
   * Zwoelf Parameter, weil der Beleg zwoelf Angaben ohne den Grund traegt; der Konstruktor erspart
   * jeder Stelle, die keinen Grund kennt, die drei leeren Angaben (Plan #544, E18).
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  public RechnungDruckdaten(
      final Belegabsender absender,
      final Belegempfaenger empfaenger,
      final String nummer,
      final LocalDate rechnungDatum,
      final @Nullable String leistungszeitraum,
      final List<Druckposition> positionen,
      final BigDecimal netto,
      final BigDecimal steuersatz,
      final BigDecimal steuer,
      final BigDecimal brutto,
      final int zahlungszielTage,
      final @Nullable Stornobezug stornobezug) {
    this(
        absender,
        empfaenger,
        nummer,
        rechnungDatum,
        leistungszeitraum,
        positionen,
        netto,
        steuersatz,
        steuer,
        brutto,
        zahlungszielTage,
        stornobezug,
        null,
        null,
        null);
  }

  /**
   * Eine Zeile der Tabelle, wie sie auf dem Dokument steht.
   *
   * <p>Der Gesamtpreis ist mitgegeben und nicht gerechnet, aus demselben Grund wie die Summen des
   * Belegs: Auf dem Dokument steht die Zahl, die die Rechnung gerechnet hat.
   *
   * @param anzahl abgerechnete Menge
   * @param einheit Einheit der Menge; sie steht vor dem Text, ausser bei einer Pauschale
   * @param text die Leistung, wie sie auf der Rechnung steht
   * @param einzelpreis Netto-Preis je Einheit
   * @param gesamtpreis Netto-Betrag der Position
   */
  public record Druckposition(
      BigDecimal anzahl,
      Einheit einheit,
      String text,
      BigDecimal einzelpreis,
      BigDecimal gesamtpreis) {}
}
