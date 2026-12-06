import { parseEinheit } from './angebote';
import type { Einheit } from './angebote';
import { apiJson, apiOhneInhalt } from './client';
import {
  FORMFEHLER,
  inHundertsteln,
  inHundertstelnMitVorzeichen,
  jaNein,
  liste,
  objekt,
  text,
  textOderNull,
  zahl,
  zahlOderNull,
} from './verengen';
import { alsRechnungszustand } from '../lib/rechnungszustand';
import type { Rechnungszustand } from '../lib/rechnungszustand';
import { alsSteuerbefreiung } from '../lib/steuerbefreiung';
import type { Steuerbefreiung } from '../lib/steuerbefreiung';

/**
 * Alle Wege der Rechnung: die Liste, die Wahl „Neue Rechnung", der Entwurf und die gestellte
 * Rechnung samt ihrem Dokument, dazu der Abrechnungsstand eines Angebots (Plan #169, E11).
 *
 * Die Typen sind die Gegenstuecke zu `RechnungResponse`, `RechnungZeileResponse`,
 * `RechnungenUebersichtResponse`, `AbrechenbareAngeboteResponse`, `AngebotAbrechnungResponse`,
 * `BelegempfaengerResponse` und `BelegabsenderResponse` im Backend; aendert sich dort ein Feld,
 * aendert es sich hier mit (CLAUDE-react.md). Jede Antwort geht durch einen Parser: Was ueber das
 * Netz kommt, ist `unknown`, bis es geprueft ist — kein `as`.
 *
 * <b>Geld und Mengen tragen hier andere Namen als in der Antwort</b>, weil sie eine andere Einheit
 * tragen — genau wie in `api/angebote.ts`: Die Antwort schickt Dezimalzahlen, hier stehen sie als
 * <b>ganze Zahl</b>, die Mengen in Hundertsteln, das Geld in Cent (E5). Der Steuersatz folgt
 * derselben Regel wie in `api/rechnungseinstellungen.ts` und steht in Hundertstel-Prozent. Verengt
 * wird mit {@link inHundertsteln} und damit ueber die Ziffern, nicht ueber Gleitkomma. Menge, netto,
 * Steuer und brutto lesen mit {@link inHundertstelnMitVorzeichen}: Die Stornorechnung traegt sie
 * mit Minus (Plan #514, E16); Einzelpreis, Steuersatz und die Mengen am Angebot bleiben ohne. Dieselben
 * Namen bei gewechselter Einheit waeren die gefaehrlichere Wahl — wer `brutto` fuer Euro haelt,
 * rechnet um den Faktor hundert daneben.
 *
 * Hinaus geht die Menge als <b>Dezimaltext</b> („80.00"). Jackson liest daraus ein `BigDecimal`;
 * eine Gleitkommazahl im Rumpf waere die eine Umwandlung, die die Rechnung in `lib/geld.ts`
 * vermeidet. Einzelpreis und Einheit gehen <b>nicht</b> hinaus: Beide sind an der Rechnung nicht
 * aenderbar, und sie einzureichen hiesse, dem Absender eine Angabe zu glauben, die die Anwendung
 * selbst kennt (`RechnungPositionRequest`).
 *
 * <b>Der Griff ist die Kennung der Angebotsposition</b> und nicht eine eigene der
 * Rechnungsposition: Die Maske zeigt jede Position des Angebots, und was sie zurueckschickt, haengt
 * an ihr (Plan #169, E2).
 *
 * Das <b>Dokument</b> holt diese Datei nicht, sie nennt nur seinen Weg
 * ({@link rechnungDokumentPfad}): Es geht als `attachment` hinaus und wird vom Browser gesichert,
 * nicht von der Oberflaeche gelesen — wie der Inhaltsweg einer Anlage in `api/anlagen.ts`.
 */

/** Eine Zeile der Liste aller Rechnungen (#160, Kriterium 1). */
export interface RechnungZeile {
  readonly id: number;
  /** Die Rechnungsnummer, oder `null` im Entwurf — sie entsteht erst mit dem Stellen. */
  readonly nummer: string | null;
  readonly firmaId: number;
  readonly firmaName: string;
  /** Tag (`YYYY-MM-DD`), wie das Backend ein `LocalDate` liefert. */
  readonly rechnungDatum: string;
  /** Bruttobetrag in ganzen Cent, vom Server gerechnet. */
  readonly bruttoInCent: number;
  readonly zustand: Rechnungszustand;
  /**
   * Die Art: `true` fuer eine nachgetragene Rechnung, die fb.crm nur mit ihren Eckdaten kennt
   * (#254). Sie hat einen eigenen Kennungsraum — `id` allein unterscheidet die Zeilen nicht mehr
   * (Plan #259, E21).
   */
  readonly nachgetragen: boolean;
  /** Ob ein Dokument herunterzuladen ist — fuer beide Arten genau dann, wenn eines hinterlegt ist (E18). */
  readonly dokument: boolean;
  /**
   * Der Tag der Faelligkeit (`YYYY-MM-DD`), oder `null` bei Entwurf, Stornorechnung und
   * nachgetragener Rechnung — vom Server gerechnet (Plan #587, E3).
   */
  readonly faelligAm: string | null;
  /** Ob die Rechnung heute nach deutscher Zeit ueberfaellig ist; die Ansicht rechnet es nicht nach. */
  readonly ueberfaellig: boolean;
  /** Der Tag, an dem das Geld kam (`YYYY-MM-DD`), oder `null` (Plan #587, E7). */
  readonly bezahltAm: string | null;
  /**
   * Der Tag der letzten Zahlungserinnerung (`YYYY-MM-DD`), oder `null` — der Server setzt ihn nur
   * an ueberfaelligen Zeilen (Plan #597, E11); die Ansicht rechnet nichts.
   */
  readonly erinnertAm: string | null;
}

/** Alle Rechnungen, neueste zuerst — das Gegenstueck zu `RechnungenUebersichtResponse`. */
export interface RechnungenUebersicht {
  readonly rechnungen: readonly RechnungZeile[];
}

/** Ein Angebot, aus dem eine Rechnung entstehen darf (#160, Kriterium 2). */
export interface AbrechenbaresAngebot {
  readonly angebotId: number;
  readonly firmaId: number;
  readonly firmaName: string;
  readonly angebotDatum: string;
  /** Der Titel des Angebots, oder `null` beim Angebot ohne Titel (Issue #327). */
  readonly titel: string | null;
  /** Summe der offenen Mengen mal Einzelpreis in ganzen Cent, vom Server gerechnet. */
  readonly offenerBetragInCent: number;
}

/** Die Wahl „Neue Rechnung" — das Gegenstueck zu `AbrechenbareAngeboteResponse`. */
export interface AbrechenbareAngebote {
  readonly angebote: readonly AbrechenbaresAngebot[];
}

/** Eine Zeile der Entwurfsmaske: eine Position des Angebots mit ihrem Stand (Kriterium 4). */
export interface Rechnungsmaskenzeile {
  /** Die Kennung der Angebotsposition — der Griff, an dem die Maske ihre Angaben zurueckschickt. */
  readonly angebotPositionId: number;
  readonly bezeichnung: string;
  /** Die Einheit kommt vom Angebot und ist an der Rechnung nicht aenderbar. */
  readonly einheit: Einheit;
  /** Netto-Einzelpreis in ganzen Cent, mit dem diese Rechnung rechnet. */
  readonly einzelpreisInCent: number;
  /** Die Menge am Angebot, in Hundertsteln. */
  readonly angebotenInHundertsteln: number;
  /** Die Menge aus allen anderen Rechnungen dieses Angebots, in Hundertsteln. */
  readonly abgerechnetInHundertsteln: number;
  /** Die offene Menge ohne diese Rechnung, in Hundertsteln; nie kleiner als 0. */
  readonly offenInHundertsteln: number;
  /** Die Menge, die diese Rechnung abrechnet, in Hundertsteln. */
  readonly mengeInHundertsteln: number;
  /** Was mit dieser Menge zusammen zu viel waere, in Hundertsteln; sonst 0. */
  readonly ueberschreitungInHundertsteln: number;
}

/** Der Empfaenger, wie er beim Stellen galt (Kriterium 14) — eine Kopie, kein Verweis. */
export interface Belegempfaenger {
  readonly firma: string;
  readonly strasse: string | null;
  readonly plz: string | null;
  readonly ort: string | null;
  readonly land: string | null;
  /** Die USt-IdNr. des Kunden aus der Kopie, oder `null` (Plan #544, E13). */
  readonly umsatzsteuerId: string | null;
}

/** Die eigenen Angaben, wie sie beim Stellen galten (Kriterium 14) — eine Kopie, kein Verweis. */
export interface Belegabsender {
  readonly name: string;
  readonly berufsbezeichnung: string | null;
  readonly strasse: string | null;
  readonly plz: string | null;
  readonly ort: string | null;
  readonly land: string | null;
  readonly email: string | null;
  readonly telefon: string | null;
  readonly steuernummer: string | null;
  readonly umsatzsteuerId: string | null;
  /** Die Bankzeile im Wortlaut des Dokuments (Plan #461, E16), oder `null` ohne jede Bankangabe. */
  readonly bankzeile: string | null;
  readonly webadresse: string | null;
}

/**
 * Der Verweis auf die andere Seite eines Stornos (Plan #514, E11) — das Gegenstueck zu
 * `RechnungsverweisResponse`. Beide Seiten sind gestellt und tragen darum eine Nummer.
 */
export interface Rechnungsverweis {
  /** Die Kennung der anderen Rechnung — der Griff, mit dem die Seite zu ihr fuehrt. */
  readonly id: number;
  readonly nummer: string;
  /** Ihr Rechnungsdatum als Tag (`YYYY-MM-DD`). */
  readonly datum: string;
}

/** Eine Rechnung mit den Zeilen ihrer Maske (Kriterien 3 bis 10). */
export interface Rechnung {
  readonly id: number;
  readonly angebotId: number;
  /** Der Titel des abgerechneten Angebots, oder `null` beim Angebot ohne Titel (Issue #327). */
  readonly angebotTitel: string | null;
  readonly firmaId: number;
  readonly firmaName: string;
  readonly rechnungDatum: string;
  readonly leistungszeitraum: string | null;
  readonly zustand: Rechnungszustand;
  /** Die Rechnungsnummer, oder `null` im Entwurf. */
  readonly nummer: string | null;
  /** Der geltende Steuersatz in ganzen Hundertstel-Prozent — 19 Prozent sind 1900. */
  readonly steuersatzInHundertsteln: number;
  /** Netto-Summe in ganzen Cent, vom Server gerechnet. */
  readonly nettoInCent: number;
  /** Steuer auf die Netto-Summe in ganzen Cent, vom Server gerechnet. */
  readonly steuerInCent: number;
  /** Bruttobetrag in ganzen Cent, vom Server gerechnet. */
  readonly bruttoInCent: number;
  /** Das festgeschriebene Zahlungsziel in Tagen, oder `null` im Entwurf. */
  readonly zahlungszielTage: number | null;
  /** Kopie des Empfaengers, oder `null` im Entwurf. */
  readonly empfaenger: Belegempfaenger | null;
  /** Kopie der eigenen Angaben, oder `null` im Entwurf. */
  readonly absender: Belegabsender | null;
  readonly zeilen: readonly Rechnungsmaskenzeile[];
  /**
   * Der Stand der Rechnung (Plan #415, E2): Aendern, Stellen und Zustand legen ihn als `If-Match`
   * vor, und jede Antwort darauf traegt den neuen.
   */
  readonly version: number;
  /**
   * Der freiwillige Grund des Stornos, an beiden Seiten aus der Ursprungsrechnung; sonst `null`
   * (Plan #514, E11).
   */
  readonly stornoGrund: string | null;
  /** An der stornierten Rechnung der Verweis auf ihre Stornorechnung, sonst `null`. */
  readonly stornorechnung: Rechnungsverweis | null;
  /** An der Stornorechnung der Verweis auf die Rechnung, die sie aufhebt, sonst `null`. */
  readonly ursprung: Rechnungsverweis | null;
  /** Der Grund, ohne Mehrwertsteuer zu stellen, oder `null` fuer „Mit Mehrwertsteuer" (Plan #544, E13). */
  readonly steuerbefreiung: Steuerbefreiung | null;
  /** Der Hinweis des Grundes, wie der Server ihn fuehrt, oder `null` ohne Grund. */
  readonly steuerhinweis: string | null;
  /**
   * Der Satz der Rechnungseinstellungen in Hundertstel-Prozent: Mit ihm rechnet die Maske, wenn sie
   * ungespeichert auf „Mit Mehrwertsteuer" zurueckstellt (Plan #544, E3).
   */
  readonly einstellungssatzInHundertsteln: number;
  /**
   * Ob die Rechnungseinstellungen gerade den Kleinunternehmer-Betrieb fuehren (Plan #608, E5) —
   * der Stand der Einstellungen, nicht der Rechnung, und darum nur fuer den Entwurf von Belang:
   * Mit ihm zeigt die Maske statt der Auswahl „Mehrwertsteuer" den Satz nach § 19 UStG und rechnet
   * mit 0. Wie eine gestellte Rechnung gestellt ist, sagt allein {@link steuerbefreiung}.
   */
  readonly kleinunternehmer: boolean;
  /**
   * Der Tag der Faelligkeit (`YYYY-MM-DD`): Rechnungsdatum plus festgeschriebenes Zahlungsziel,
   * vom Server gerechnet; `null` bei Entwurf und Stornorechnung (Plan #587, E3).
   */
  readonly faelligAm: string | null;
  /** Ob die Rechnung heute nach deutscher Zeit ueberfaellig ist — der Server sagt es, nicht die Ansicht. */
  readonly ueberfaellig: boolean;
  /** Seit wie vielen Tagen sie ueberfaellig ist, oder `null`, solange `ueberfaellig` falsch ist. */
  readonly tageUeberfaellig: number | null;
  /** Der Tag, an dem das Geld kam (`YYYY-MM-DD`), oder `null` (Plan #587, E7). */
  readonly bezahltAm: string | null;
}

/**
 * Eine Position des Angebots mit ihrem Abrechnungsstand (Kriterium 26).
 *
 * `buchbar` und `angefallen` kommen aus der Zeiterfassung (Issue #193, Kriterien 7, 8, 11): Eine
 * Position traegt Stunden, wenn sie nach Aufwand in der Einheit Stunde abrechnet. An einer nicht
 * buchbaren Position ist `angefallenInHundertsteln` 0 und sagt nichts — die Spalte „Angefallen"
 * haengt deshalb an `buchbar` und nicht an der Zahl.
 */
export interface Abrechnungsposition {
  readonly angebotPositionId: number;
  readonly bezeichnung: string;
  readonly einheit: Einheit;
  readonly angebotenInHundertsteln: number;
  readonly abgerechnetInHundertsteln: number;
  readonly offenInHundertsteln: number;
  readonly ueberschreitungInHundertsteln: number;
  /** Ob auf die Position Arbeitszeit gebucht werden kann. */
  readonly buchbar: boolean;
  /** Die insgesamt erfassten Stunden, in Hundertsteln; 0 an einer nicht buchbaren Position. */
  readonly angefallenInHundertsteln: number;
}

/**
 * Eine Rechnung dieses Angebots.
 *
 * Ohne Firma: Am Angebot steht sie schon im Kopf, und eine zweite Angabe daneben waere dieselbe
 * Auskunft in jeder Zeile.
 */
export interface AngebotRechnungZeile {
  readonly id: number;
  readonly nummer: string | null;
  readonly rechnungDatum: string;
  readonly bruttoInCent: number;
  readonly zustand: Rechnungszustand;
}

/** Der Abrechnungsstand eines Angebots: Positionen und Rechnungen (Kriterium 26). */
export interface Angebotsabrechnung {
  readonly positionen: readonly Abrechnungsposition[];
  readonly rechnungen: readonly AngebotRechnungZeile[];
  /**
   * Die insgesamt erfassten Stunden ueber alle Positionen, in Hundertsteln; 0, wo keine gebucht
   * sind (Issue #231).
   *
   * Sie kommt vom Server und wird nicht aus den Zeilen summiert: Eine zweite Rechnung daneben liefe
   * beim ersten Filter der Liste auseinander.
   */
  readonly angefallenInHundertsteln: number;
  /**
   * Ob aus dem Angebot jetzt eine neue Rechnung entstehen darf (Plan #332, E9). Die Regel haengt
   * an Menge und Storno und steht allein im Server; die Oberflaeche rechnet sie nicht nach.
   */
  readonly schreibbar: boolean;
}

/** Eine Angabe der Entwurfsmaske zu genau einer Angebotsposition. */
export interface AbrechnungsangabeEingabe {
  readonly angebotPositionId: number;
  readonly bezeichnung: string;
  /** Die Menge als Dezimaltext mit Punkt — „80.00", nie eine Gleitkommazahl. */
  readonly menge: string;
}

/** Die Rechnung als Ganzes — die Felder von `RechnungRequest`. */
export interface RechnungEingabe {
  /** Tag (`YYYY-MM-DD`). */
  readonly rechnungDatum: string;
  readonly leistungszeitraum: string;
  readonly positionen: readonly AbrechnungsangabeEingabe[];
  /** Der gewaehlte Grund, oder `null` fuer „Mit Mehrwertsteuer" (Plan #544, E13). */
  readonly steuerbefreiung: Steuerbefreiung | null;
}

function rechnungszustand(wert: unknown): Rechnungszustand {
  const zustand = alsRechnungszustand(wert);
  if (zustand === null) {
    throw new TypeError(FORMFEHLER);
  }
  return zustand;
}

/** Der Grund der Antwort, `null` fuer „Mit Mehrwertsteuer" — ein unbekannter Schluessel scheitert. */
export function steuerbefreiung(wert: unknown): Steuerbefreiung | null {
  if (wert === null) {
    return null;
  }
  const grund = alsSteuerbefreiung(wert);
  if (grund === null) {
    throw new TypeError(FORMFEHLER);
  }
  return grund;
}

/** Ein Satz, der schon in ganzen Hundertstel-Prozent kommt — eine ganze, nicht negative Zahl. */
function ganzeHundertstel(wert: unknown): number {
  const satz = zahl(wert);
  if (!Number.isInteger(satz) || satz < 0) {
    throw new TypeError(FORMFEHLER);
  }
  return satz;
}

function parseEmpfaenger(wert: unknown): Belegempfaenger | null {
  if (wert === null) {
    return null;
  }
  const empfaenger = objekt(wert);
  return {
    firma: text(empfaenger.firma),
    strasse: textOderNull(empfaenger.strasse),
    plz: textOderNull(empfaenger.plz),
    ort: textOderNull(empfaenger.ort),
    land: textOderNull(empfaenger.land),
    umsatzsteuerId: textOderNull(empfaenger.umsatzsteuerId),
  };
}

function parseAbsender(wert: unknown): Belegabsender | null {
  if (wert === null) {
    return null;
  }
  const absender = objekt(wert);
  return {
    name: text(absender.name),
    berufsbezeichnung: textOderNull(absender.berufsbezeichnung),
    strasse: textOderNull(absender.strasse),
    plz: textOderNull(absender.plz),
    ort: textOderNull(absender.ort),
    land: textOderNull(absender.land),
    email: textOderNull(absender.email),
    telefon: textOderNull(absender.telefon),
    steuernummer: textOderNull(absender.steuernummer),
    umsatzsteuerId: textOderNull(absender.umsatzsteuerId),
    bankzeile: textOderNull(absender.bankzeile),
    webadresse: textOderNull(absender.webadresse),
  };
}

function parseVerweis(wert: unknown): Rechnungsverweis | null {
  if (wert === null) {
    return null;
  }
  const verweis = objekt(wert);
  return { id: zahl(verweis.id), nummer: text(verweis.nummer), datum: text(verweis.datum) };
}

function parseMaskenzeile(wert: unknown): Rechnungsmaskenzeile {
  const zeile = objekt(wert);
  return {
    angebotPositionId: zahl(zeile.angebotPositionId),
    bezeichnung: text(zeile.bezeichnung),
    einheit: parseEinheit(zeile.einheit),
    einzelpreisInCent: inHundertsteln(zeile.einzelpreis),
    angebotenInHundertsteln: inHundertsteln(zeile.angeboten),
    abgerechnetInHundertsteln: inHundertsteln(zeile.abgerechnet),
    offenInHundertsteln: inHundertsteln(zeile.offen),
    mengeInHundertsteln: inHundertstelnMitVorzeichen(zeile.menge),
    ueberschreitungInHundertsteln: inHundertsteln(zeile.ueberschreitung),
  };
}

/** Verengt eine Rechnung samt Maskenzeilen oder scheitert. */
export function parseRechnung(wert: unknown): Rechnung {
  const rechnung = objekt(wert);
  return {
    id: zahl(rechnung.id),
    angebotId: zahl(rechnung.angebotId),
    angebotTitel: textOderNull(rechnung.angebotTitel),
    firmaId: zahl(rechnung.firmaId),
    firmaName: text(rechnung.firmaName),
    rechnungDatum: text(rechnung.rechnungDatum),
    leistungszeitraum: textOderNull(rechnung.leistungszeitraum),
    zustand: rechnungszustand(rechnung.zustand),
    nummer: textOderNull(rechnung.nummer),
    steuersatzInHundertsteln: inHundertsteln(rechnung.steuersatz),
    nettoInCent: inHundertstelnMitVorzeichen(rechnung.netto),
    steuerInCent: inHundertstelnMitVorzeichen(rechnung.steuer),
    bruttoInCent: inHundertstelnMitVorzeichen(rechnung.brutto),
    zahlungszielTage: zahlOderNull(rechnung.zahlungszielTage),
    empfaenger: parseEmpfaenger(rechnung.empfaenger),
    absender: parseAbsender(rechnung.absender),
    zeilen: liste(rechnung.zeilen).map(parseMaskenzeile),
    version: zahl(rechnung.version),
    stornoGrund: textOderNull(rechnung.stornoGrund),
    stornorechnung: parseVerweis(rechnung.stornorechnung),
    ursprung: parseVerweis(rechnung.ursprung),
    steuerbefreiung: steuerbefreiung(rechnung.steuerbefreiung),
    steuerhinweis: textOderNull(rechnung.steuerhinweis),
    einstellungssatzInHundertsteln: ganzeHundertstel(rechnung.einstellungssatzInHundertsteln),
    kleinunternehmer: jaNein(rechnung.kleinunternehmer),
    faelligAm: textOderNull(rechnung.faelligAm),
    ueberfaellig: jaNein(rechnung.ueberfaellig),
    tageUeberfaellig: zahlOderNull(rechnung.tageUeberfaellig),
    bezahltAm: textOderNull(rechnung.bezahltAm),
  };
}

function parseUebersichtZeile(wert: unknown): RechnungZeile {
  const zeile = objekt(wert);
  return {
    id: zahl(zeile.id),
    nummer: textOderNull(zeile.nummer),
    firmaId: zahl(zeile.firmaId),
    firmaName: text(zeile.firmaName),
    rechnungDatum: text(zeile.rechnungDatum),
    bruttoInCent: inHundertstelnMitVorzeichen(zeile.brutto),
    zustand: rechnungszustand(zeile.zustand),
    nachgetragen: jaNein(zeile.nachgetragen),
    dokument: jaNein(zeile.dokument),
    faelligAm: textOderNull(zeile.faelligAm),
    ueberfaellig: jaNein(zeile.ueberfaellig),
    bezahltAm: textOderNull(zeile.bezahltAm),
    erinnertAm: textOderNull(zeile.erinnertAm),
  };
}

/** Verengt die Liste aller Rechnungen oder scheitert. */
export function parseRechnungenUebersicht(wert: unknown): RechnungenUebersicht {
  const antwort = objekt(wert);
  return { rechnungen: liste(antwort.rechnungen).map(parseUebersichtZeile) };
}

function parseWahlZeile(wert: unknown): AbrechenbaresAngebot {
  const zeile = objekt(wert);
  return {
    angebotId: zahl(zeile.angebotId),
    firmaId: zahl(zeile.firmaId),
    firmaName: text(zeile.firmaName),
    angebotDatum: text(zeile.angebotDatum),
    titel: textOderNull(zeile.titel),
    offenerBetragInCent: inHundertsteln(zeile.offenerBetrag),
  };
}

/** Verengt die Wahl „Neue Rechnung" oder scheitert. */
export function parseAbrechenbareAngebote(wert: unknown): AbrechenbareAngebote {
  const antwort = objekt(wert);
  return { angebote: liste(antwort.angebote).map(parseWahlZeile) };
}

function parseAbrechnungsposition(wert: unknown): Abrechnungsposition {
  const zeile = objekt(wert);
  return {
    angebotPositionId: zahl(zeile.angebotPositionId),
    bezeichnung: text(zeile.bezeichnung),
    einheit: parseEinheit(zeile.einheit),
    angebotenInHundertsteln: inHundertsteln(zeile.angeboten),
    abgerechnetInHundertsteln: inHundertsteln(zeile.abgerechnet),
    offenInHundertsteln: inHundertsteln(zeile.offen),
    ueberschreitungInHundertsteln: inHundertsteln(zeile.ueberschreitung),
    buchbar: jaNein(zeile.buchbar),
    angefallenInHundertsteln: inHundertsteln(zeile.angefallen),
  };
}

function parseAngebotRechnungZeile(wert: unknown): AngebotRechnungZeile {
  const zeile = objekt(wert);
  return {
    id: zahl(zeile.id),
    nummer: textOderNull(zeile.nummer),
    rechnungDatum: text(zeile.rechnungDatum),
    bruttoInCent: inHundertstelnMitVorzeichen(zeile.brutto),
    zustand: rechnungszustand(zeile.zustand),
  };
}

/** Verengt den Abrechnungsstand eines Angebots oder scheitert. */
export function parseAngebotsabrechnung(wert: unknown): Angebotsabrechnung {
  const antwort = objekt(wert);
  return {
    positionen: liste(antwort.positionen).map(parseAbrechnungsposition),
    rechnungen: liste(antwort.rechnungen).map(parseAngebotRechnungZeile),
    angefallenInHundertsteln: inHundertsteln(antwort.angefallen),
    schreibbar: jaNein(antwort.schreibbar),
  };
}

/** Der Weg zur einzelnen Rechnung. */
function pfad(id: number): string {
  return `/api/rechnungen/${String(id)}`;
}

/** Alle Rechnungen, neueste zuerst (Kriterium 1). */
export function rechnungenUebersicht(): Promise<RechnungenUebersicht> {
  return apiJson('/api/rechnungen', { methode: 'GET' }, parseRechnungenUebersicht);
}

/**
 * Die Angebote, aus denen eine Rechnung entstehen darf (Kriterium 2).
 *
 * Die Liste fuehrt, der Server entscheidet: Dass ein Angebot hier steht, ist eine Auskunft und
 * keine Zusage — das Anlegen prueft denselben Stand noch einmal und darf mit 409 abweisen.
 */
export function abrechenbareAngebote(): Promise<AbrechenbareAngebote> {
  return apiJson(
    '/api/rechnungen/abrechenbare-angebote',
    { methode: 'GET' },
    parseAbrechenbareAngebote,
  );
}

/**
 * Legt zum Angebot einen Rechnungsentwurf an (Kriterium 3; Issue #203, Plan A17).
 *
 * Datum, Leistungszeitraum und die vorbelegten Mengen entstehen im Anwendungsfall. Die Antwort
 * traegt den fertigen Entwurf — die Maske zeigt ihn ohne zweiten Aufruf.
 *
 * <b>Der Monat ist die einzige Angabe von aussen</b>: Mit ihm belegt der Anwendungsfall die Mengen
 * aus der Arbeitszeit dieses Monats vor (Issue #199). Ohne ihn geht <b>kein Rumpf</b> hinaus und
 * der Entwurf entsteht ohne Mengen — nicht ein Rumpf mit `null`, denn das waere dieselbe Auskunft
 * in einer Form, die die Schnittstelle nicht braucht.
 *
 * @param monat der Monat als `JJJJ-MM`, oder `undefined` fuer „ohne Arbeitszeit"
 */
export function rechnungAnlegen(angebotId: number, monat?: string): Promise<Rechnung> {
  return apiJson(
    `/api/angebote/${String(angebotId)}/rechnungen`,
    { methode: 'POST', rumpf: monat === undefined ? undefined : { monat } },
    parseRechnung,
  );
}

/** Liest eine Rechnung samt den Zeilen ihrer Maske. */
export function rechnungLesen(id: number): Promise<Rechnung> {
  return apiJson(pfad(id), { methode: 'GET' }, parseRechnung);
}

/*
 * Aendern, Loeschen, Stellen und Zustand legen den Stand, auf dem sie beruhen, als `If-Match` vor
 * (#411, Kriterien 4 bis 6; Plan #415, E2, E10). Hat inzwischen jemand anderes geaendert, weist
 * der Server mit einem Bearbeitungskonflikt ab; die Antwort auf einen gelungenen Schritt traegt den
 * neuen Stand.
 */

/**
 * Aendert den Entwurf als Ganzes (Kriterien 4, 5, 10).
 *
 * Die Antwort traegt die neu gerechneten Werte — Netto, Steuer, Brutto und je Zeile offen und
 * Ueberschreitung. Die Maske zeigt sie ohne zweiten Aufruf.
 *
 * @param version der Stand, auf dem die Aenderung beruht
 */
export function rechnungAendern(
  id: number,
  version: number,
  eingabe: RechnungEingabe,
): Promise<Rechnung> {
  return apiJson(pfad(id), { methode: 'PUT', rumpf: eingabe, version }, parseRechnung);
}

/**
 * Loescht den Entwurf (Kriterium 12) — die Antwort traegt keinen Inhalt.
 *
 * Geloescht wird mit Kennzeichen (Plan #415, E17); ist der Entwurf inzwischen geaendert oder
 * geloescht, weist der Server mit einem Bearbeitungskonflikt ab.
 *
 * @param version der Stand, auf dem das Loeschen beruht
 */
export function rechnungLoeschen(id: number, version: number): Promise<void> {
  return apiOhneInhalt(pfad(id), { methode: 'DELETE', version });
}

/**
 * Stellt den Entwurf; die Antwort traegt die gestellte Rechnung (Kriterien 13 bis 16).
 *
 * @param version der Stand des Entwurfs, der gestellt werden soll — es zaehlt allein er (E10)
 */
export function rechnungStellen(id: number, version: number): Promise<Rechnung> {
  return apiJson(`${pfad(id)}/stellen`, { methode: 'POST', version }, parseRechnung);
}

/**
 * Der Rumpf eines Zustandswechsels, fuer beide Rechnungsarten derselbe (Plan #587, E4).
 *
 * Das Zahlungsdatum steht nur darin, wenn es gesetzt ist: Bei jedem Ziel ausser „bezahlt" muss es
 * fehlen, sonst weist der Server am Feld ab — ein `bezahltAm: null` im Rumpf waere dieselbe
 * Auskunft in einer Form, die die Schnittstelle nicht braucht.
 */
export function zustandsrumpf(
  zustand: Rechnungszustand,
  bezahltAm: string | undefined,
): { readonly zustand: Rechnungszustand; readonly bezahltAm?: string } {
  return bezahltAm === undefined ? { zustand } : { zustand, bezahltAm };
}

/**
 * Stellt die gestellte Rechnung auf bezahlt, abgeschrieben oder zurueck auf gestellt (Issue #253).
 *
 * Ein Weg fuer alle drei Ziele, wie im Backend: Das Ziel geht im Rumpf hinaus, und die Antwort traegt
 * die Rechnung mit ihrem neuen Zustand — die Seite zeigt ihn ohne zweiten Aufruf. Ein unzulaessiger
 * Uebergang kommt als 409 zurueck; welcher zulaessig ist, entscheidet der Server, nicht diese Datei.
 *
 * @param version der Stand, auf dem der Wechsel beruht
 * @param bezahltAm das Zahlungsdatum (`YYYY-MM-DD`) beim Ziel „bezahlt" (Plan #587, E4); sonst
 *     weggelassen
 */
export function setzeRechnungszustand(
  id: number,
  version: number,
  zustand: Rechnungszustand,
  bezahltAm?: string,
): Promise<Rechnung> {
  return apiJson(
    `${pfad(id)}/zustand`,
    { methode: 'PUT', rumpf: zustandsrumpf(zustand, bezahltAm), version },
    parseRechnung,
  );
}

/**
 * Storniert die gestellte Rechnung (Plan #514, E11): Es entsteht eine Stornorechnung, und die
 * Antwort traegt die Ursprungsrechnung im Zustand „Storniert" samt Verweis auf sie — wie `GET`.
 *
 * Ob die Rechnung storniert werden darf, entscheidet der Server, nicht diese Datei; hat sie sich
 * seit dem gezeigten Stand geaendert, weist er mit einem Bearbeitungskonflikt ab.
 *
 * @param version der Stand, auf dem das Storno beruht
 * @param grund warum storniert wird, oder `null` ohne Grund
 */
export function rechnungStornieren(
  id: number,
  version: number,
  grund: string | null,
): Promise<Rechnung> {
  return apiJson(`${pfad(id)}/storno`, { methode: 'POST', rumpf: { grund }, version }, parseRechnung);
}

/**
 * Der Weg zum archivierten Dokument einer gestellten Rechnung (Kriterium 24).
 *
 * Nur der Weg und kein Abruf: Die Antwort geht mit `Content-Disposition: attachment` hinaus, und
 * ein `<a download>` darauf ist genau das, was sie verlangt. Ein Entwurf hat kein Dokument — der
 * Weg antwortet dort mit 409; die Oberflaeche bietet ihn deshalb erst ab „gestellt" an.
 */
export function rechnungDokumentPfad(id: number): string {
  return `${pfad(id)}/dokument`;
}

/** Der Abrechnungsstand des Angebots samt seinen Rechnungen (Kriterium 26). */
export function angebotAbrechnung(angebotId: number): Promise<Angebotsabrechnung> {
  return apiJson(
    `/api/angebote/${String(angebotId)}/abrechnung`,
    { methode: 'GET' },
    parseAngebotsabrechnung,
  );
}
