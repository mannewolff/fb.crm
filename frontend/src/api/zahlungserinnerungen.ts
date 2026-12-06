import { apiJson, apiJsonMitStatus } from './client';
import { liste, objekt, text, zahl } from './verengen';

/**
 * Die Wege zu den Zahlungserinnerungen einer Rechnung: erzeugen, auflisten, herunterladen (Plan
 * #597, E4, E12; #511, Kriterien 2, 8, 9).
 *
 * Der Typ ist das Gegenstueck zu `ZahlungserinnerungResponse` im Backend; aendert sich dort ein
 * Feld, aendert es sich hier mit (CLAUDE-react.md). Jede Antwort geht durch einen Parser — kein
 * `as`.
 *
 * Ein eigenes Modul und kein Anhang an `api/rechnungen.ts`: Die Liste steht bewusst nicht in der
 * Lesesicht der Rechnung (E4), die Wege gehoeren also neben die Rechnung, nicht in sie.
 *
 * Es gibt keinen Weg zum Aendern und keinen zum Loeschen (Kriterium 9).
 */

/** Eine abgelegte Zahlungserinnerung. */
export interface Zahlungserinnerung {
  readonly id: number;
  /** Zeitpunkt des Erzeugens als Zeitstempel-Text; gezeigt ueber `lib/zeitpunkt.ts`. */
  readonly erstelltAm: string;
  /** Das Datum der Erinnerung, der Kalendertag nach deutscher Zeit (`JJJJ-MM-TT`). */
  readonly datum: string;
  /** Der Name, unter dem ihr Dokument hinausgeht. */
  readonly dateiname: string;
}

/** Was das Erzeugen ergibt: der Eintrag und ob er neu ist (201) oder schon abgelegt war (200). */
export interface Erzeugt {
  readonly erinnerung: Zahlungserinnerung;
  readonly neu: boolean;
}

/** Verengt einen Eintrag oder scheitert. */
export function parseZahlungserinnerung(wert: unknown): Zahlungserinnerung {
  const eintrag = objekt(wert);
  return {
    id: zahl(eintrag.id),
    erstelltAm: text(eintrag.erstelltAm),
    datum: text(eintrag.datum),
    dateiname: text(eintrag.dateiname),
  };
}

/** Verengt die Liste der Erinnerungen oder scheitert. */
export function parseZahlungserinnerungen(wert: unknown): readonly Zahlungserinnerung[] {
  return liste(wert).map(parseZahlungserinnerung);
}

function pfad(rechnungId: number): string {
  return `/api/rechnungen/${String(rechnungId)}/zahlungserinnerungen`;
}

/** Die Erinnerungen der Rechnung, die neueste zuerst (Kriterium 8). */
export function zahlungserinnerungen(
  rechnungId: number,
): Promise<readonly Zahlungserinnerung[]> {
  return apiJson(pfad(rechnungId), { methode: 'GET' }, parseZahlungserinnerungen);
}

/**
 * Erzeugt eine Zahlungserinnerung auf dem vorgelegten Stand der Rechnung (E4).
 *
 * @param version der Stand der Rechnung — geht als `If-Match` hinaus
 * @param schluessel die Absicht des Klicks — geht als `Idempotency-Key` hinaus; derselbe
 *     Schluessel ein zweites Mal legt nichts Neues ab, die Antwort traegt dann `neu: false`
 */
export async function zahlungserinnerungErzeugen(
  rechnungId: number,
  version: number,
  schluessel: string,
): Promise<Erzeugt> {
  const antwort = await apiJsonMitStatus(
    pfad(rechnungId),
    { methode: 'POST', version, schluessel },
    parseZahlungserinnerung,
  );
  return { erinnerung: antwort.wert, neu: antwort.status === 201 };
}

/**
 * Der Dokumentweg einer Erinnerung — fuer „Herunterladen" und das Vorschaufenster.
 *
 * Der Weg antwortet mit `attachment` und Sandbox-Regel; eingebettet wird er nie (E12).
 */
export function zahlungserinnerungPfad(rechnungId: number, erinnerungId: number): string {
  return `${pfad(rechnungId)}/${String(erinnerungId)}/dokument`;
}
