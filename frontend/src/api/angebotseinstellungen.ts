import { apiJson } from './client';
import { objekt, text, zahl } from './verengen';

/**
 * Die zwei Wege der Einstellungen zur Angebotsnummer: lesen und fortschreiben (fachliche Quelle
 * #504, Kriterien 16 bis 18; Plan #578, E14, E19).
 *
 * Gebaut nach dem Muster von `rechnungseinstellungen.ts`, aber mit eigenem Pfad und eigener
 * Version: Der Nummernkreis der Angebote ist von dem der Rechnung getrennt (Kriterium 17), und
 * wer die eine Karte speichert, legt nur deren Stand vor.
 *
 * Die Typen sind die Gegenstuecke zu `AngebotseinstellungenResponse` und
 * `AngebotseinstellungenRequest` im Backend; aendert sich dort ein Feld, aendert es sich hier mit
 * (CLAUDE-react.md). Die Antwort geht durch einen Parser: Was ueber das Netz kommt, ist `unknown`,
 * bis es geprueft ist — kein `as`.
 *
 * **Das Speichern legt den Stand vor** (Plan #415, E2): Die Version der Antwort geht beim
 * naechsten Speichern als `If-Match` hinaus. Hat inzwischen jemand anderes gespeichert, weist der
 * Server mit einem Bearbeitungskonflikt ab.
 */

/** Die Einstellungen zur Angebotsnummer mit ihren zwei Werten (#504, Kriterium 16). */
export interface Angebotseinstellungen {
  /** Schreibweise der Angebotsnummer, siehe `lib/nummernmuster.ts`. */
  readonly nummerMuster: string;
  /** Die naechste laufende Nummer, ab 1. */
  readonly naechsteNummer: number;
}

/** Die Einstellungen, wie der Server sie liefert: samt dem Stand, den das Speichern vorlegt. */
export interface GespeicherteAngebotseinstellungen extends Angebotseinstellungen {
  /** Der Stand der Einstellungen. */
  readonly version: number;
}

const PFAD = '/api/angebot/einstellungen';

/** Verengt die Antwort oder scheitert. */
export function parseAngebotseinstellungen(wert: unknown): GespeicherteAngebotseinstellungen {
  const einstellungen = objekt(wert);
  return {
    nummerMuster: text(einstellungen.nummerMuster),
    naechsteNummer: zahl(einstellungen.naechsteNummer),
    version: zahl(einstellungen.version),
  };
}

/** Liest die Einstellungen; solange niemand etwas eingestellt hat, die Vorgaben. */
export function angebotseinstellungenLesen(): Promise<GespeicherteAngebotseinstellungen> {
  return apiJson(PFAD, { methode: 'GET' }, parseAngebotseinstellungen);
}

/**
 * Schreibt die Einstellungen fort; die Antwort traegt den neuen Stand.
 *
 * @param version der Stand, auf dem die Aenderung beruht
 */
export function angebotseinstellungenPflegen(
  version: number,
  einstellungen: Angebotseinstellungen,
): Promise<GespeicherteAngebotseinstellungen> {
  return apiJson(
    PFAD,
    {
      methode: 'PUT',
      rumpf: {
        nummerMuster: einstellungen.nummerMuster,
        naechsteNummer: einstellungen.naechsteNummer,
      },
      version,
    },
    parseAngebotseinstellungen,
  );
}
