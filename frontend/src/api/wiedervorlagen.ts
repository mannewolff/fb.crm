import { apiJson, apiOhneInhalt } from './client';
import { FORMFEHLER, jaNein, liste, objekt, text, textOderNull, zahl } from './verengen';

/**
 * Die Wege zur Wiedervorlage an Angebot und Firma und zu den faelligen Wiedervorlagen (Plan #568,
 * E7; fachliche Quelle #502).
 *
 * Die Typen sind die Gegenstuecke zu `WiedervorlageResponse`, `WiedervorlageLesenResponse` und
 * `FaelligeWiedervorlagenResponse` im Backend; aendert sich dort ein Feld, aendert es sich hier mit
 * (CLAUDE-react.md). Jede Antwort geht durch einen Parser: Was ueber das Netz kommt, ist `unknown`,
 * bis es geprueft ist — kein `as`.
 *
 * Ein eigenes Modul und kein Anhang an `api/angebote.ts` oder `api/firmen.ts`: Die Wiedervorlage
 * hat einen eigenen Stand und kommt nicht mit ihrem Traeger (E7, Kriterium 15) — wie die
 * Kommentare am Angebot und der Verlauf an der Firma. Die Karte an Angebot und Firma und die Karte
 * der Startseite nutzen dieselben Wege.
 *
 * Das Datum bleibt der Text `JJJJ-MM-TT`, den das Backend geschickt hat; gesetzt wird es in der
 * Darstellung ueber `lib/tag.ts`.
 */

/** Woran eine Wiedervorlage haengt: ein Angebot oder eine Firma, mit ihrer Kennung. */
export interface Traeger {
  readonly art: 'angebot' | 'firma';
  readonly id: number;
}

/** Eine Wiedervorlage (Kriterien 1 bis 4 und 16). */
export interface Wiedervorlage {
  /** Der Tag ohne Uhrzeit als `JJJJ-MM-TT` (Kriterium 2). */
  readonly datum: string;
  /** Die Notiz, oder `null` ohne Notiz (Kriterium 3). */
  readonly notiz: string | null;
  /** Der aktuelle Name der Person, die sie zuletzt gespeichert hat (Kriterien 1, 4 und 16). */
  readonly gespeichertVon: string;
  /** Der Stand; Aendern und Erledigen legen ihn als `If-Match` vor (E7). */
  readonly version: number;
}

/** Was beim Setzen und Aendern an den Server geht — das Gegenstueck zu `WiedervorlageRequest`. */
export interface WiedervorlageEingabe {
  readonly datum: string;
  readonly notiz: string | null;
}

/** Ein Angebot als Traeger einer faelligen Wiedervorlage (Kriterium 7). */
export interface FaelligesAngebot {
  readonly art: 'angebot';
  readonly id: number;
  /** Der Titel, oder `null` bei einem Angebot ohne Titel. */
  readonly titel: string | null;
  readonly angebotDatum: string;
  /** Der Name der Firma, oder `null` bei einem internen Projekt. */
  readonly firmaName: string | null;
  readonly intern: boolean;
}

/** Eine Firma als Traeger einer faelligen Wiedervorlage (Kriterium 7). */
export interface FaelligeFirma {
  readonly art: 'firma';
  readonly id: number;
  readonly firmaName: string;
}

/** Eine faellige Wiedervorlage mit der Benennung ihres Traegers (Kriterien 6 und 7). */
export interface FaelligeWiedervorlage extends Wiedervorlage {
  readonly traeger: FaelligesAngebot | FaelligeFirma;
}

/** Verengt eine Wiedervorlage oder scheitert. */
export function parseWiedervorlage(wert: unknown): Wiedervorlage {
  const antwort = objekt(wert);
  return {
    datum: text(antwort.datum),
    notiz: textOderNull(antwort.notiz),
    gespeichertVon: text(antwort.gespeichertVon),
    version: zahl(antwort.version),
  };
}

/** Verengt die Antwort des Lesens: die Wiedervorlage, oder `null`, wo keine gesetzt ist. */
export function parseWiedervorlageLesen(wert: unknown): Wiedervorlage | null {
  const antwort = objekt(wert);
  return antwort.wiedervorlage === null ? null : parseWiedervorlage(antwort.wiedervorlage);
}

/** Verengt die Benennung des Traegers; eine unbekannte Art scheitert. */
function parseFaelligerTraeger(wert: unknown): FaelligesAngebot | FaelligeFirma {
  const traeger = objekt(wert);
  if (traeger.art === 'angebot') {
    return {
      art: 'angebot',
      id: zahl(traeger.id),
      titel: textOderNull(traeger.titel),
      angebotDatum: text(traeger.angebotDatum),
      firmaName: textOderNull(traeger.firmaName),
      intern: jaNein(traeger.intern),
    };
  }
  if (traeger.art === 'firma') {
    return { art: 'firma', id: zahl(traeger.id), firmaName: text(traeger.firmaName) };
  }
  throw new TypeError(FORMFEHLER);
}

/** Verengt eine faellige Wiedervorlage oder scheitert. */
function parseFaelligeWiedervorlage(wert: unknown): FaelligeWiedervorlage {
  return {
    ...parseWiedervorlage(wert),
    traeger: parseFaelligerTraeger(objekt(wert).traeger),
  };
}

/** Verengt die Liste der faelligen Wiedervorlagen oder scheitert. */
export function parseFaelligeWiedervorlagen(wert: unknown): readonly FaelligeWiedervorlage[] {
  return liste(objekt(wert).wiedervorlagen).map(parseFaelligeWiedervorlage);
}

/** Der Weg zur Wiedervorlage eines Traegers. */
function pfad(traeger: Traeger): string {
  const sammlung = traeger.art === 'angebot' ? 'angebote' : 'firmen';
  return `/api/${sammlung}/${String(traeger.id)}/wiedervorlage`;
}

/** Die Wiedervorlage am Traeger, oder `null`, wo keine gesetzt ist. */
export function wiedervorlageLesen(traeger: Traeger): Promise<Wiedervorlage | null> {
  return apiJson(pfad(traeger), { methode: 'GET' }, parseWiedervorlageLesen);
}

/**
 * Setzt die Wiedervorlage; die Antwort traegt sie samt Namen und Stand (Kriterium 1).
 *
 * Ohne Version: Steht inzwischen eine am Traeger, weist der Server ab, statt sie zu ersetzen
 * (Kriterium 13, letzter Satz).
 */
export function wiedervorlageSetzen(
  traeger: Traeger,
  eingabe: WiedervorlageEingabe,
): Promise<Wiedervorlage> {
  return apiJson(pfad(traeger), { methode: 'POST', rumpf: eingabe }, parseWiedervorlage);
}

/**
 * Aendert Datum und Notiz (Kriterium 4).
 *
 * @param version der Stand, auf dem die Aenderung beruht (E7)
 */
export function wiedervorlageAendern(
  traeger: Traeger,
  version: number,
  eingabe: WiedervorlageEingabe,
): Promise<Wiedervorlage> {
  return apiJson(pfad(traeger), { methode: 'PUT', rumpf: eingabe, version }, parseWiedervorlage);
}

/**
 * Erledigt die Wiedervorlage (Kriterium 5) — die Antwort traegt keinen Inhalt.
 *
 * @param version der Stand, auf dem das Erledigen beruht (E7)
 */
export function wiedervorlageErledigen(traeger: Traeger, version: number): Promise<void> {
  return apiOhneInhalt(pfad(traeger), { methode: 'DELETE', version });
}

/**
 * Die Wiedervorlagen mit Datum bis einschliesslich `bis`, die aelteste zuerst (Kriterien 6 und 8).
 *
 * @param bis der heutige Tag des Betrachters als `JJJJ-MM-TT` — „heute" ist seine Ortszeit
 */
export function faelligeWiedervorlagen(bis: string): Promise<readonly FaelligeWiedervorlage[]> {
  return apiJson(
    `/api/wiedervorlagen/faellig?bis=${encodeURIComponent(bis)}`,
    { methode: 'GET' },
    parseFaelligeWiedervorlagen,
  );
}
