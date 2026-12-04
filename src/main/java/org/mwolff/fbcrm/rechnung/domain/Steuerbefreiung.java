package org.mwolff.fbcrm.rechnung.domain;

import org.mwolff.fbcrm.common.Laenderliste;

/**
 * Ein Grund, eine Rechnung ohne Mehrwertsteuer zu stellen (Plan #544, E6 und E7; fachliche Quelle
 * #542, Kriterien 1, 3, 5 und 16).
 *
 * <p>Eine feste Liste ohne freien Text. Jeder Grund traegt seinen Namen, wie ihn Auswahl,
 * Jahresabschluss und Meldungen zeigen, und den Hinweis, den fb.crm beim Stellen festschreibt und
 * auf das Dokument druckt. <b>Die Hinweise sind vorlaeufig</b>, bis die Steuerberatung sie
 * bestaetigt hat (#542, offene Frage 1); darum stehen sie an genau dieser einen Stelle.
 *
 * <p>Ohne Grund — {@code null} an der Rechnung — wird sie mit Mehrwertsteuer gestellt.
 *
 * <p><b>Der vierte Wert ist kein Grund, sondern eine Betriebsart</b> (Plan #608, E2, E3 und E6;
 * fachliche Quelle #556, Kriterien 4, 5 und 9): {@link #KLEINUNTERNEHMER} schreibt das Stellen im
 * Kleinunternehmer-Betrieb statt der Wahl des Entwurfs fest, damit Satz 0,00, Hinweis, Storno,
 * Summenzeile und Jahresabschluss ohne eigenen Zweig folgen. Waehlen laesst er sich nicht: {@link
 * #waehlbar()} ist fuer ihn {@code false}, und Entwurf wie Schnittstelle weisen ihn ab.
 */
public enum Steuerbefreiung {

  /** Ein Geschaeftskunde in einem anderen Mitgliedstaat der EU. */
  GESCHAEFTSKUNDE_EU(
      "Geschäftskunde im EU-Ausland",
      "Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)"),

  /** Ein Kunde ausserhalb der EU. */
  AUSSERHALB_EU("Kunde außerhalb der EU", "Nicht im Inland steuerbare Leistung"),

  /** Eine steuerfreie Bildungsleistung an einen Kunden in Deutschland. */
  BILDUNGSLEISTUNG("Steuerfreie Bildungsleistung", "Steuerfrei nach § 4 Nr. 21 UStG"),

  /**
   * Die Betriebsart Kleinunternehmer nach § 19 UStG — kein waehlbarer Grund (Plan #608, E2). Der
   * Hinweis ist vorlaeufig, bis die Steuerberatung ihn bestaetigt hat (#556, offene Frage 1).
   */
  KLEINUNTERNEHMER(
      "Kleinunternehmer (§ 19 UStG)",
      "Gemäß § 19 UStG wird keine Umsatzsteuer berechnet (Kleinunternehmer).");

  private final String bezeichnung;
  private final String hinweistext;

  Steuerbefreiung(final String bezeichnung, final String hinweistext) {
    this.bezeichnung = bezeichnung;
    this.hinweistext = hinweistext;
  }

  /** Der Name des Grundes, ohne den Vorsatz „Ohne:" der Auswahl (E6). */
  public String anzeigename() {
    return bezeichnung;
  }

  /** Der Hinweis, den das Stellen festschreibt und das Dokument unter dem Gesamtbetrag druckt. */
  public String hinweis() {
    return hinweistext;
  }

  /**
   * Ob der Entwurf diesen Wert waehlen darf (Plan #608, E2 und E6): die drei Gruende ja, die
   * Betriebsart Kleinunternehmer nicht — sie schreibt allein das Stellen fest.
   *
   * @return {@code false} genau fuer {@link #KLEINUNTERNEHMER}
   */
  public boolean waehlbar() {
    return this != KLEINUNTERNEHMER;
  }

  /**
   * Ob der Grund zum Land des Kunden passt (#542, Kriterium 5); die Betriebsart Kleinunternehmer
   * stellt nur an Kunden in Deutschland (#556, Kriterium 7).
   *
   * @param landKuerzel das Kuerzel des Landes nach ISO 3166-1 alpha-2
   * @return {@code true}, wenn mit diesem Grund an einen Kunden in diesem Land gestellt werden darf
   */
  public boolean passtZu(final String landKuerzel) {
    final boolean inDeutschland = Laenderliste.VORGABE.equals(landKuerzel);
    final boolean inDerEu = Laenderliste.istEuMitgliedstaat(landKuerzel);
    return switch (this) {
      case GESCHAEFTSKUNDE_EU -> inDerEu && !inDeutschland;
      case AUSSERHALB_EU -> !inDerEu;
      case BILDUNGSLEISTUNG, KLEINUNTERNEHMER -> inDeutschland;
    };
  }
}
