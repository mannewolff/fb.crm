import { parseAnlage } from './anlagen';
import type { Anlage } from './anlagen';
import { apiJson } from './client';
import {
  FORMFEHLER,
  inHundertsteln,
  jaNein,
  liste,
  objekt,
  text,
  textOderNull,
  zahl,
  zahlOderNull,
} from './verengen';
import { alsAngebotsstatus } from '../lib/angebotsstatus';
import type { Angebotsstatus, Filterwert } from '../lib/angebotsstatus';

/**
 * Die Wege zum Angebot: die Uebersicht aller Angebote, die Liste an der Firma, das Anlegen, das
 * Lesen, das Aendern und der Statuswechsel (Issue #127).
 *
 * Die Typen sind die Gegenstuecke zu `AngebotResponse`, `AngebotPositionResponse`,
 * `AngebotZeileResponse`, `FirmaAngeboteResponse` und `AngeboteUebersichtResponse` im Backend; aendert sich dort ein Feld,
 * aendert es sich hier mit (CLAUDE-react.md). Jede Antwort geht durch einen Parser: Was ueber das
 * Netz kommt, ist `unknown`, bis es geprueft ist — kein `as`.
 *
 * <b>Geld und Menge tragen hier andere Namen als in der Antwort</b>, weil sie eine andere Einheit
 * tragen: Die Antwort schickt `menge`, `einzelpreis`, `betrag` und `summe` als Dezimalzahl, hier
 * stehen sie als <b>ganze Zahl</b> — die Menge in Hundertsteln, das Geld in Cent (E5). Der Schritt
 * geschieht beim Verengen und nicht in der Ansicht: Er kann scheitern (eine dritte
 * Nachkommastelle ist kein Betrag), und ein Fehlschlag gehoert an die Systemgrenze, nicht in die
 * Darstellung. Dieselben Namen bei gewechselter Einheit waeren die gefaehrlichere Wahl — ein
 * Aufrufer, der `summe` fuer Euro haelt, rechnet um den Faktor hundert daneben.
 *
 * Umgerechnet wird mit {@link inHundertsteln} und damit ueber die Ziffern, nicht ueber Gleitkomma:
 * `wert * 100` waere fuer jeden Betrag dieser Anwendung genau genug, aber es waere derselbe Weg,
 * den `lib/geld.ts` fuer die Rechnung ausdruecklich ausschliesst — zwei Regeln fuer dasselbe Geld
 * laufen auseinander.
 *
 * Hinaus gehen Menge und Preis als <b>Dezimaltext</b> („2.50"). Jackson liest daraus ein
 * `BigDecimal`; eine Gleitkommazahl im Rumpf waere die eine Umwandlung, die die Rechnung in
 * `lib/geld.ts` vermeidet.
 *
 * <b>Das Kennzeichen `intern` sagt, welche Kette gilt</b> (Plan #218, E7). Ein internes Angebot
 * haelt die eigene Arbeit fest; es hat weder Menge noch Einheit noch Preis noch Abrechnungsart.
 * Darum gehen die vier Positionsangaben beim Aendern eines internen Angebots <b>nicht</b> hinaus:
 * Ein mitgeschickter Wert waere eine Angabe, die es fachlich nicht gibt, und das Backend weist sie
 * mit 422 ab. Herein kommt das Kennzeichen an jedem Angebot und an jeder Zeile — die Listen zeigen
 * es, und die Maske braucht es, um zu wissen, welche Felder sie zeigt.
 *
 * <b>Jede Position traegt eine Kennung</b> (Plan #169, E2). Sie kommt mit der Antwort herein und
 * geht mit der Eingabe wieder hinaus: Wer sie mitschickt, sagt „dieselbe Position wie vorher"; wer
 * sie weglaesst, legt eine neue an. Darum ist sie in {@link AngebotPosition} eine Zahl und in
 * {@link PositionEingabe} eine Zahl oder `null` — herein kommt sie immer, hinaus nur, wenn es die
 * Position schon gibt. Sie ist der Griff, an dem spaeter eine Rechnungsposition haengt (#160,
 * Kriterium 28); ohne sie zaehlte jedes Speichern die Positionen als neu und loeschte die alten.
 *
 * <b>Der Titel ist die einzeilige Benennung des Angebots</b> (Plan #315), getrennt von der
 * mehrzeiligen Beschreibung. Herein kommt er an jedem Angebot und an jeder Zeile der Firmenliste,
 * und zwar als `null` an einem Angebot von vor dem Titel — das gibt es im Bestand und bleibt
 * gueltig. Hinaus geht er dagegen immer: Anlegen und Aendern verlangen ihn (Issue #317).
 *
 * <b>Das Storno ist ein Kennzeichen neben dem Status, kein Status</b> (Plan #332, E1): Ein
 * storniertes Angebot behaelt den Status, aus dem es storniert wurde. Herein kommt `storniert` an
 * jedem Angebot und an jeder Zeile, der Grund nur am Angebot selbst.
 */

/** Wie eine Position abgerechnet wird (`Abrechnungsmodus` im Backend, Kriterium 4). */
export type Abrechnungsmodus = 'AUFWAND' | 'FESTPREIS';

/** Die Einheit der Menge (`Einheit` im Backend, Kriterium 4, F7). */
export type Einheit = 'STUNDE' | 'PERSONENTAG' | 'PAUSCHAL';

/** Eine Position des Angebots, wie die Ansicht sie zeigt (Kriterien 4, 5). */
export interface AngebotPosition {
  /** Die dauerhafte Kennung der Position (Issue #171). */
  readonly id: number;
  readonly bezeichnung: string;
  readonly abrechnungsmodus: Abrechnungsmodus;
  /** Menge in ganzen Hundertsteln — „2,5 Personentage" sind 250. */
  readonly mengeInHundertsteln: number;
  readonly einheit: Einheit;
  /** Netto-Einzelpreis in ganzen Cent. */
  readonly einzelpreisInCent: number;
  /** Netto-Betrag der Position in ganzen Cent, vom Server gerechnet (E5). */
  readonly betragInCent: number;
  /** Das Jahr der Leistung als Text `JJJJ`, wie der Server es schickt (Plan #303, E9). */
  readonly leistungsjahr: string;
  /** Der Monat der Leistung, 1 bis 12, oder `null` fuer „ohne Monat" (#483; Plan #484, A7). */
  readonly leistungsmonat: number | null;
}

/** Ein Angebot mit seinen Positionen (Issue #127). */
export interface Angebot {
  readonly id: number;
  readonly firmaId: number;
  readonly firmaName: string;
  /** Der Ansprechpartner ist optional (Issue #126). */
  readonly ansprechpartnerId: number | null;
  readonly ansprechpartnerName: string | null;
  readonly status: Angebotsstatus;
  /** Tag (`YYYY-MM-DD`), wie das Backend ein `LocalDate` liefert. */
  readonly angebotDatum: string;
  /**
   * Die Angebotsnummer — `null`, solange kein Angebotsdokument erzeugt wurde (Plan #578, E2).
   * Einmal vergeben, bleibt sie, auch am internen Angebot.
   */
  readonly angebotsnummer: string | null;
  /** Bis wann das Angebot gilt, als Tag (`YYYY-MM-DD`) — `null` ohne Angabe (Plan #578, E16). */
  readonly gueltigBis: string | null;
  /** Die einzeilige Benennung — `null` an einem Angebot von vor dem Titel (Plan #315). */
  readonly titel: string | null;
  readonly beschreibung: string | null;
  /** Ob das Angebot die eigene interne Arbeit festhaelt (Issue #226). */
  readonly intern: boolean;
  /** Ob das Angebot storniert ist; `status` ist dann der Status, aus dem storniert wurde. */
  readonly storniert: boolean;
  /** Warum storniert wurde — `null` ohne Grund oder ohne Storno (Plan #332). */
  readonly stornoGrund: string | null;
  readonly positionen: readonly AngebotPosition[];
  /** Netto-Summe in ganzen Cent, vom Server gerechnet (E5). */
  readonly summeInCent: number;
  /**
   * Der Stand des Angebots — die Maske legt ihn beim Speichern als `If-Match` wieder vor (Plan
   * #415, E2).
   */
  readonly version: number;
  /** Kennung des Kontos, das das Angebot zuletzt geaendert hat — `null`, wo der Server es nicht weiss. */
  readonly geaendertVon: number | null;
}

/** Eine Zeile der Angebotsliste an der Firma (Kriterium 7). */
export interface AngebotZeile {
  readonly id: number;
  readonly angebotDatum: string;
  /** Die einzeilige Benennung — `null` an einem Angebot von vor dem Titel (Plan #315). */
  readonly titel: string | null;
  readonly status: Angebotsstatus;
  /** Ob das Angebot die eigene interne Arbeit festhaelt (Issue #226). */
  readonly intern: boolean;
  /** Ob das Angebot storniert ist (Plan #332). */
  readonly storniert: boolean;
  readonly summeInCent: number;
}

/** Eine Zeile der Uebersicht aller Angebote (Kriterium 8). */
export interface AngebotUebersichtZeile {
  readonly id: number;
  readonly firmaId: number;
  readonly firmaName: string;
  readonly angebotDatum: string;
  /** Der Titel, `null` beim Angebot von vor #314 (Issue #325). */
  readonly titel: string | null;
  readonly status: Angebotsstatus;
  /** Ob das Angebot die eigene interne Arbeit festhaelt (Issue #226). */
  readonly intern: boolean;
  /** Ob das Angebot storniert ist (Plan #332). */
  readonly storniert: boolean;
  readonly summeInCent: number;
}

/** Alle Angebote, neueste zuerst — das Gegenstueck zu `AngeboteUebersichtResponse`. */
export interface AngeboteUebersicht {
  readonly angebote: readonly AngebotUebersichtZeile[];
}

/** Die Angebote einer Firma, neueste zuerst (Kriterium 7). */
export interface FirmaAngebote {
  readonly angebote: readonly AngebotZeile[];
}

/** Eine Position, wie die Maske sie einreicht — die Felder von `AngebotPositionRequest`. */
export interface PositionEingabe {
  /** Die Kennung der fortzuschreibenden Position — `null` legt eine neue an (Plan #169, E2). */
  readonly id: number | null;
  readonly bezeichnung: string;
  readonly abrechnungsmodus: Abrechnungsmodus;
  /** Menge als Dezimaltext mit Punkt — „2.50", nie eine Gleitkommazahl. */
  readonly menge: string;
  readonly einheit: Einheit;
  /** Netto-Einzelpreis als Dezimaltext mit Punkt — „1000.01". */
  readonly einzelpreis: string;
  /**
   * Das Jahr der Leistung als Text `JJJJ` — `null` heisst „keine Angabe", und der Server belegt
   * es vor (Plan #303, E2).
   */
  readonly leistungsjahr: string | null;
  /**
   * Der Monat der Leistung, 1 bis 12 — `null` heisst „ohne Monat" und setzt einen gewaehlten
   * Monat zurueck (#483; Plan #484, A4, A7).
   */
  readonly leistungsmonat: number | null;
}

/** Das Angebot als Ganzes — die Felder von `AngebotRequest` (E8). */
export interface AngebotEingabe {
  /** Tag (`YYYY-MM-DD`). */
  readonly angebotDatum: string;
  /**
   * Bis wann das Angebot gilt (`YYYY-MM-DD`) — `null` leert die Angabe. Nicht vor dem
   * Angebotsdatum; das prueft der Server und meldet es am Feld `gueltigBis` (Plan #578, E16).
   */
  readonly gueltigBis: string | null;
  /** Die einzeilige Benennung, getrimmt — Pflicht, hoechstens 200 Zeichen (Plan #315, E7). */
  readonly titel: string;
  readonly ansprechpartnerId: number | null;
  readonly beschreibung: string | null;
  /** Ob das Angebot die eigene interne Arbeit festhaelt — es bestimmt, was je Position hinausgeht. */
  readonly intern: boolean;
  readonly positionen: readonly PositionEingabe[];
}

/** Das neue Angebot — die Felder von `AngebotAnlegenRequest` (Plan #315, E13). */
export interface AngebotAnlageEingabe {
  /** Die einzeilige Benennung, getrimmt — Pflicht, hoechstens 200 Zeichen (Plan #315, E7). */
  readonly titel: string;
  readonly ansprechpartnerId: number | null;
  /** Ob das Angebot die eigene interne Arbeit festhaelt — es bestimmt den Anfangsstatus. */
  readonly intern: boolean;
}

function angebotsstatus(wert: unknown): Angebotsstatus {
  const status = alsAngebotsstatus(wert);
  if (status === null) {
    throw new TypeError(FORMFEHLER);
  }
  return status;
}

function abrechnungsmodus(wert: unknown): Abrechnungsmodus {
  if (wert !== 'AUFWAND' && wert !== 'FESTPREIS') {
    throw new TypeError(FORMFEHLER);
  }
  return wert;
}

/**
 * Verengt einen Wert auf eine der drei Einheiten oder scheitert.
 *
 * Ausgewiesen, weil die Rechnung dieselbe Einheit traegt (`api/rechnungen.ts`): Sie kommt vom
 * Angebot und ist an der Rechnung nicht aenderbar. Eine zweite Abschrift derselben drei Werte liefe
 * beim ersten Nachziehen auseinander, und die Oberflaeche saehe je Modul eine andere Strenge.
 */
export function parseEinheit(wert: unknown): Einheit {
  if (wert !== 'STUNDE' && wert !== 'PERSONENTAG' && wert !== 'PAUSCHAL') {
    throw new TypeError(FORMFEHLER);
  }
  return wert;
}

function parsePosition(wert: unknown): AngebotPosition {
  const position = objekt(wert);
  return {
    // Eine gespeicherte Position ohne Kennung gibt es nicht; eine Antwort ohne sie ist keine.
    id: zahl(position.id),
    bezeichnung: text(position.bezeichnung),
    abrechnungsmodus: abrechnungsmodus(position.abrechnungsmodus),
    mengeInHundertsteln: inHundertsteln(position.menge),
    einheit: parseEinheit(position.einheit),
    einzelpreisInCent: inHundertsteln(position.einzelpreis),
    betragInCent: inHundertsteln(position.betrag),
    leistungsjahr: text(position.leistungsjahr),
    leistungsmonat: zahlOderNull(position.leistungsmonat),
  };
}

/** Verengt ein Angebot samt Positionen oder scheitert. */
export function parseAngebot(wert: unknown): Angebot {
  const angebot = objekt(wert);
  return {
    id: zahl(angebot.id),
    firmaId: zahl(angebot.firmaId),
    firmaName: text(angebot.firmaName),
    ansprechpartnerId: zahlOderNull(angebot.ansprechpartnerId),
    ansprechpartnerName: textOderNull(angebot.ansprechpartnerName),
    status: angebotsstatus(angebot.status),
    angebotDatum: text(angebot.angebotDatum),
    angebotsnummer: textOderNull(angebot.angebotsnummer),
    gueltigBis: textOderNull(angebot.gueltigBis),
    titel: textOderNull(angebot.titel),
    beschreibung: textOderNull(angebot.beschreibung),
    intern: jaNein(angebot.intern),
    storniert: jaNein(angebot.storniert),
    stornoGrund: textOderNull(angebot.stornoGrund),
    positionen: liste(angebot.positionen).map(parsePosition),
    summeInCent: inHundertsteln(angebot.summe),
    version: zahl(angebot.version),
    geaendertVon: zahlOderNull(angebot.geaendertVon),
  };
}

function parseZeile(wert: unknown): AngebotZeile {
  const zeile = objekt(wert);
  return {
    id: zahl(zeile.id),
    angebotDatum: text(zeile.angebotDatum),
    titel: textOderNull(zeile.titel),
    status: angebotsstatus(zeile.status),
    intern: jaNein(zeile.intern),
    storniert: jaNein(zeile.storniert),
    summeInCent: inHundertsteln(zeile.summe),
  };
}

function parseUebersichtZeile(wert: unknown): AngebotUebersichtZeile {
  const zeile = objekt(wert);
  return {
    id: zahl(zeile.id),
    firmaId: zahl(zeile.firmaId),
    firmaName: text(zeile.firmaName),
    angebotDatum: text(zeile.angebotDatum),
    titel: textOderNull(zeile.titel),
    status: angebotsstatus(zeile.status),
    intern: jaNein(zeile.intern),
    storniert: jaNein(zeile.storniert),
    summeInCent: inHundertsteln(zeile.summe),
  };
}

/** Verengt die Uebersicht aller Angebote oder scheitert. */
export function parseAngeboteUebersicht(wert: unknown): AngeboteUebersicht {
  const antwort = objekt(wert);
  return { angebote: liste(antwort.angebote).map(parseUebersichtZeile) };
}

/**
 * Alle Angebote, neueste zuerst, wahlweise nur die zu einem Filterwert (Kriterium 8).
 *
 * Die Werte des Filters sind eine Partition (Plan #332, E7): Unter einem Status fragt die
 * Abfrage nur die nicht stornierten darin (`storniert=false`), unter „Storniert" jedes stornierte
 * ohne Ruecksicht auf seinen Status (E6, E20).
 *
 * @param filterwert der gewaehlte Filterwert, oder `null` fuer alle
 */
export function angeboteUebersicht(filterwert: Filterwert | null): Promise<AngeboteUebersicht> {
  return apiJson(uebersichtPfad(filterwert), { methode: 'GET' }, parseAngeboteUebersicht);
}

function uebersichtPfad(filterwert: Filterwert | null): string {
  if (filterwert === null) {
    return '/api/angebote';
  }
  if (filterwert === 'STORNIERT') {
    return '/api/angebote?storniert=true';
  }
  return `/api/angebote?status=${filterwert}&storniert=false`;
}

/** Verengt die Angebotsliste einer Firma oder scheitert. */
export function parseFirmaAngebote(wert: unknown): FirmaAngebote {
  const antwort = objekt(wert);
  return { angebote: liste(antwort.angebote).map(parseZeile) };
}

/** Die Angebote der Firma, neueste zuerst (Kriterium 7). */
export function angeboteDerFirma(firmaId: number): Promise<FirmaAngebote> {
  return apiJson(
    `/api/firmen/${String(firmaId)}/angebote`,
    { methode: 'GET' },
    parseFirmaAngebote,
  );
}

/**
 * Legt an die Firma ein Angebot an (Kriterium 2; Issue #126).
 *
 * Der Rumpf geht als Ganzes hinaus, wie beim Aendern (Plan #315, E13): Titel, Ansprechpartner und
 * Kennzeichen.
 */
export function angebotAnlegen(firmaId: number, eingabe: AngebotAnlageEingabe): Promise<Angebot> {
  return apiJson(
    `/api/firmen/${String(firmaId)}/angebote`,
    { methode: 'POST', rumpf: eingabe },
    parseAngebot,
  );
}

/** Liest ein Angebot samt Positionen. */
export function angebotLesen(id: number): Promise<Angebot> {
  return apiJson(`/api/angebote/${String(id)}`, { methode: 'GET' }, parseAngebot);
}

/**
 * Aendert das Angebot als Ganzes, in jedem Status (Kriterium 5, E8).
 *
 * Die Antwort traegt das Angebot mit den neu gerechneten Betraegen und seinem neuen Stand — die
 * Maske zeigt sie ohne zweiten Aufruf.
 *
 * @param version der Stand, auf dem die Aenderung beruht; er geht als `If-Match` hinaus, und hat
 *   inzwischen jemand anderes gespeichert, weist der Server mit einem Bearbeitungskonflikt ab (Plan
 *   #415, E2, E4)
 */
export function angebotAendern(
  id: number,
  version: number,
  eingabe: AngebotEingabe,
): Promise<Angebot> {
  return apiJson(
    `/api/angebote/${String(id)}`,
    { methode: 'PUT', rumpf: rumpf(eingabe), version },
    parseAngebot,
  );
}

/**
 * Der Rumpf des Aenderungswegs: beim internen Angebot ohne die vier Positionsangaben.
 *
 * Auch das Leistungsjahr bleibt dort draussen: Die interne Arbeit erscheint in keinem Forecast,
 * und fehlt das Jahr, belegt der Server es vor (Plan #303, E2).
 *
 * Gefiltert wird hier und nicht in der Maske: Die Zusage „ein internes Angebot schickt keine Menge,
 * keine Einheit, keinen Preis und keine Abrechnungsart" gehoert an die Systemgrenze, wo sie fuer
 * jeden Aufrufer gilt. Die Maske darf die vier Felder weiter fuehren, ohne sie fuer jeden Weg
 * einzeln zu leeren.
 */
function rumpf(eingabe: AngebotEingabe): unknown {
  if (!eingabe.intern) {
    return eingabe;
  }
  return {
    ...eingabe,
    positionen: eingabe.positionen.map((position) => ({
      id: position.id,
      bezeichnung: position.bezeichnung,
    })),
  };
}

/*
 * Statuswechsel, Storno und Ruecknahme sind Zustandswechsel am Angebot als Ganzem (#411, Kriterien
 * 4 und 5; Plan #415, E9): Jeder legt den Stand, auf dem er beruht, als `If-Match` vor, wie das
 * Aendern. Hat inzwischen jemand anderes geaendert, weist der Server mit einem Bearbeitungskonflikt
 * ab; die Antwort auf einen gelungenen Wechsel traegt den neuen Stand.
 */

/**
 * Schaltet den Status eine Stufe weiter; die Antwort traegt das Angebot im neuen Status.
 *
 * @param version der Stand, auf dem der Wechsel beruht
 */
export function angebotStatusWeiter(id: number, version: number): Promise<Angebot> {
  return apiJson(
    `/api/angebote/${String(id)}/status/weiter`,
    { methode: 'POST', version },
    parseAngebot,
  );
}

/**
 * Schaltet den Status eine Stufe zurueck; die Antwort traegt das Angebot im neuen Status.
 *
 * @param version der Stand, auf dem der Wechsel beruht
 */
export function angebotStatusZurueck(id: number, version: number): Promise<Angebot> {
  return apiJson(
    `/api/angebote/${String(id)}/status/zurueck`,
    { methode: 'POST', version },
    parseAngebot,
  );
}

/**
 * Storniert das Angebot (Plan #332); die Antwort traegt das stornierte Angebot.
 *
 * @param version der Stand, auf dem das Storno beruht
 * @param grund warum storniert wird, oder `null` ohne Grund
 */
export function angebotStornieren(
  id: number,
  version: number,
  grund: string | null,
): Promise<Angebot> {
  return apiJson(
    `/api/angebote/${String(id)}/storno`,
    { methode: 'POST', rumpf: { grund }, version },
    parseAngebot,
  );
}

/**
 * Nimmt das Storno zurueck; die Antwort traegt das Angebot im Status von vor dem Storno.
 *
 * @param version der Stand, auf dem die Ruecknahme beruht
 */
export function angebotStornoZuruecknehmen(id: number, version: number): Promise<Angebot> {
  return apiJson(
    `/api/angebote/${String(id)}/storno`,
    { methode: 'DELETE', version },
    parseAngebot,
  );
}

/** Was das Erzeugen eines Angebotsdokuments zurueckgibt — das Gegenstueck zu `AngebotsdokumentResponse`. */
export interface Angebotsdokument {
  /** Die neu abgelegte Anlage, wie die Karte „Anlagen" sie fuehrt. */
  readonly anlage: Anlage;
  /** Die Nummer des Angebots, wie sie vergeben ist. */
  readonly angebotsnummer: string;
}

function parseAngebotsdokument(wert: unknown): Angebotsdokument {
  const antwort = objekt(wert);
  return {
    anlage: parseAnlage(antwort.anlage),
    angebotsnummer: text(antwort.angebotsnummer),
  };
}

/**
 * Erzeugt das Angebotsdokument und legt es als Anlage am Angebot ab (#504, Kriterien 1 und 5; Plan
 * #578, E14).
 *
 * `POST`, weil jeder Aufruf eine weitere Anlage anlegt. Die Antwort traegt die Anlage und die
 * Angebotsnummer, aber keinen neuen Stand: Das Erzeugen aendert die Version des Angebots nicht, und
 * der Aufrufer behaelt seine.
 *
 * @param version der Stand, auf dem das Dokument beruht; hat inzwischen jemand anderes geaendert,
 *   weist der Server mit einem Bearbeitungskonflikt ab und vergibt keine Nummer
 */
export function angebotsdokumentErzeugen(id: number, version: number): Promise<Angebotsdokument> {
  return apiJson(
    `/api/angebote/${String(id)}/dokument`,
    { methode: 'POST', version },
    parseAngebotsdokument,
  );
}
