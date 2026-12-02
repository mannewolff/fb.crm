/**
 * Die Gruende, eine Rechnung ohne Mehrwertsteuer zu stellen (Plan #544, E6).
 *
 * Die Schluessel und Namen sind das Gegenstueck zum Enum `rechnung.domain.Steuerbefreiung` im
 * Backend, in dessen Reihenfolge; aendert sich dort ein Name, aendert er sich hier mit — der Test
 * bindet beide woertlich an den Fachplan. Den Hinweis, den die Rechnung traegt, fuehrt diese Datei
 * nicht: Er kommt vom Server (`steuerhinweis`).
 *
 * Der Name ohne Vorsatz beschriftet Jahresabschluss, Ansicht und Meldung; die Auswahl am Entwurf
 * zeigt ihn als „Ohne: <Name>" hinter „Mit Mehrwertsteuer" (Kriterium 1).
 */
export type Steuerbefreiung = 'GESCHAEFTSKUNDE_EU' | 'AUSSERHALB_EU' | 'BILDUNGSLEISTUNG';

const NAMEN: Readonly<Record<Steuerbefreiung, string>> = {
  GESCHAEFTSKUNDE_EU: 'Geschäftskunde im EU-Ausland',
  AUSSERHALB_EU: 'Kunde außerhalb der EU',
  BILDUNGSLEISTUNG: 'Steuerfreie Bildungsleistung',
};

/** Die drei Gruende in der Reihenfolge des Backends. */
export const STEUERBEFREIUNGEN: readonly Steuerbefreiung[] = [
  'GESCHAEFTSKUNDE_EU',
  'AUSSERHALB_EU',
  'BILDUNGSLEISTUNG',
];

/** Der Eintrag der Auswahl ohne Grund — die Vorgabe jeder neuen Rechnung. */
const MIT_MEHRWERTSTEUER = 'Mit Mehrwertsteuer';

/** Der Name des Grundes ohne Vorsatz, etwa „Kunde außerhalb der EU". */
export function steuerbefreiungName(grund: Steuerbefreiung): string {
  return NAMEN[grund];
}

/** Der Eintrag der Auswahl: „Mit Mehrwertsteuer" ohne Grund, sonst „Ohne: <Name>". */
export function steuerbefreiungAuswahl(grund: Steuerbefreiung | null): string {
  return grund === null ? MIT_MEHRWERTSTEUER : `Ohne: ${NAMEN[grund]}`;
}

/** Ein Eintrag der Auswahl „Mehrwertsteuer": der Grund (oder `null`) und sein Wort. */
export interface Mehrwertsteuerwahl {
  readonly grund: Steuerbefreiung | null;
  readonly wort: string;
}

/** Die vier Eintraege der Auswahl, „Mit Mehrwertsteuer" vorn (Kriterium 1). */
export const MEHRWERTSTEUER_AUSWAHL: readonly Mehrwertsteuerwahl[] = [null, ...STEUERBEFREIUNGEN].map(
  (grund) => ({ grund, wort: steuerbefreiungAuswahl(grund) }),
);

/** Der Grund zu einem Wert der Antwort, oder `null`, wenn er keiner der drei ist. */
export function alsSteuerbefreiung(wert: unknown): Steuerbefreiung | null {
  return STEUERBEFREIUNGEN.find((grund) => grund === wert) ?? null;
}
