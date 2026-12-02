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
 */
public enum Steuerbefreiung {

  /** Ein Geschaeftskunde in einem anderen Mitgliedstaat der EU. */
  GESCHAEFTSKUNDE_EU(
      "Geschäftskunde im EU-Ausland",
      "Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)"),

  /** Ein Kunde ausserhalb der EU. */
  AUSSERHALB_EU("Kunde außerhalb der EU", "Nicht im Inland steuerbare Leistung"),

  /** Eine steuerfreie Bildungsleistung an einen Kunden in Deutschland. */
  BILDUNGSLEISTUNG("Steuerfreie Bildungsleistung", "Steuerfrei nach § 4 Nr. 21 UStG");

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
   * Ob der Grund zum Land des Kunden passt (#542, Kriterium 5).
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
      case BILDUNGSLEISTUNG -> inDeutschland;
    };
  }
}
