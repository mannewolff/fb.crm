import { apiJson, apiOhneInhalt } from './client';
import { jaNein, liste, objekt, text, zahl } from './verengen';

/**
 * Die Wege zum Verlauf einer Firma: lesen, schreiben, aendern, loeschen (Plan #527, E10; fachliche
 * Quelle #500).
 *
 * Die Typen sind die Gegenstuecke zu `FirmaVerlaufseintragResponse` und `FirmaVerlaufResponse` im
 * Backend; aendert sich dort ein Feld, aendert es sich hier mit (CLAUDE-react.md). Jede Antwort
 * geht durch einen Parser: Was ueber das Netz kommt, ist `unknown`, bis es geprueft ist — kein
 * `as`.
 *
 * Ein eigenes Modul und kein Anhang an `api/firmen.ts`: Die Karte laedt ihren Verlauf selbst und
 * nicht mit der Firma (Plan #527, E10, E19), die Wege gehoeren also neben die Firma — wie die
 * Kommentare neben das Angebot (`api/kommentare.ts`).
 *
 * Der Zeitpunkt bleibt der Text, den das Backend geschickt hat; gesetzt wird er in der Darstellung
 * ueber `lib/zeitpunkt.ts`.
 */

/**
 * Der genannte Ansprechpartner mit seinem aktuellen Namen (Plan #527, E7; Kriterium 13).
 *
 * `aktiv` ist `false`, solange er stillgelegt ist — beim Aendern bleibt er dann vorbelegt und als
 * stillgelegt gekennzeichnet.
 */
export interface GenannterAnsprechpartner {
  readonly id: number;
  readonly name: string;
  readonly aktiv: boolean;
}

/** Ein Eintrag im Verlauf (Kriterien 4, 5, 13 und 14). */
export interface Verlaufseintrag {
  readonly id: number;
  readonly text: string;
  /** Zeitpunkt der Anlage als Zeitstempel-Text, wie Jackson einen `Instant` schreibt. */
  readonly createdAt: string;
  /** Der aktuelle Anzeigename des Kontos, das ihn geschrieben hat (Kriterium 14). */
  readonly verfasser: string;
  /** Der genannte Ansprechpartner, oder `null` ohne Angabe (Kriterium 4). */
  readonly ansprechpartner: GenannterAnsprechpartner | null;
  /** Der Stand des Eintrags; Aendern und Loeschen legen ihn als `If-Match` vor (Plan #527, E10). */
  readonly version: number;
}

/** Der Verlauf einer Firma, neuester Eintrag zuerst (Kriterium 6). */
export interface Verlauf {
  readonly eintraege: readonly Verlaufseintrag[];
}

/** Was beim Schreiben und Aendern an den Server geht — das Gegenstueck zu `FirmaVerlaufRequest`. */
export interface VerlaufseintragEingabe {
  readonly text: string;
  /** Kennung des genannten Ansprechpartners, oder `null` ohne Angabe. */
  readonly ansprechpartnerId: number | null;
}

/** Verengt den genannten Ansprechpartner oder scheitert; `null` heisst „keiner". */
function parseGenannter(wert: unknown): GenannterAnsprechpartner | null {
  if (wert === null) {
    return null;
  }
  const person = objekt(wert);
  return { id: zahl(person.id), name: text(person.name), aktiv: jaNein(person.aktiv) };
}

/** Verengt einen Eintrag oder scheitert. */
export function parseVerlaufseintrag(wert: unknown): Verlaufseintrag {
  const eintrag = objekt(wert);
  return {
    id: zahl(eintrag.id),
    text: text(eintrag.text),
    createdAt: text(eintrag.createdAt),
    verfasser: text(eintrag.verfasser),
    ansprechpartner: parseGenannter(eintrag.ansprechpartner),
    version: zahl(eintrag.version),
  };
}

/** Verengt den Verlauf einer Firma oder scheitert. */
export function parseVerlauf(wert: unknown): Verlauf {
  const antwort = objekt(wert);
  return { eintraege: liste(antwort.eintraege).map(parseVerlaufseintrag) };
}

function pfad(firmaId: number): string {
  return `/api/firmen/${String(firmaId)}/verlauf`;
}

/** Der Verlauf der Firma, neuester Eintrag zuerst (Kriterium 6). */
export function verlaufLesen(firmaId: number): Promise<Verlauf> {
  return apiJson(pfad(firmaId), { methode: 'GET' }, parseVerlauf);
}

/**
 * Schreibt einen Eintrag; die Antwort traegt ihn samt Kennung, Zeitpunkt und Namen (Kriterium 2).
 *
 * Ohne Version: Ein neuer Eintrag ist nie geschuetzt (Kriterium 10, letzter Satz).
 */
export function verlaufseintragSchreiben(
  firmaId: number,
  eingabe: VerlaufseintragEingabe,
): Promise<Verlaufseintrag> {
  return apiJson(pfad(firmaId), { methode: 'POST', rumpf: eingabe }, parseVerlaufseintrag);
}

/**
 * Aendert Text und Ansprechpartner eines Eintrags; Verfasser und Zeitpunkt bleiben (Kriterium 7).
 *
 * @param version der Stand, auf dem die Aenderung beruht (Plan #527, E10)
 */
export function verlaufseintragAendern(
  firmaId: number,
  eintragId: number,
  version: number,
  eingabe: VerlaufseintragEingabe,
): Promise<Verlaufseintrag> {
  return apiJson(
    `${pfad(firmaId)}/${String(eintragId)}`,
    { methode: 'PUT', rumpf: eingabe, version },
    parseVerlaufseintrag,
  );
}

/**
 * Loescht den Eintrag (Kriterium 8) — die Antwort traegt keinen Inhalt.
 *
 * @param version der Stand, auf dem das Loeschen beruht (Plan #527, E10)
 */
export function verlaufseintragLoeschen(
  firmaId: number,
  eintragId: number,
  version: number,
): Promise<void> {
  return apiOhneInhalt(`${pfad(firmaId)}/${String(eintragId)}`, {
    methode: 'DELETE',
    version,
  });
}
