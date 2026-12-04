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
 *
 * **`KLEINUNTERNEHMER` ist eine Betriebsart, kein waehlbarer Grund** (fachliche Quelle #556; Plan
 * #608, E15): Das Stellen schreibt ihn fest, wenn der Schalter in den Rechnungseinstellungen
 * eingeschaltet ist. Er steht hier, damit Ansicht, Jahresabschluss und Parser denselben Schluessel
 * lesen; zur Wahl am Entwurf steht er nie — die Auswahl baut auf {@link WAEHLBARE_GRUENDE}.
 */
export type Steuerbefreiung =
  | 'GESCHAEFTSKUNDE_EU'
  | 'AUSSERHALB_EU'
  | 'BILDUNGSLEISTUNG'
  | 'KLEINUNTERNEHMER';

const NAMEN: Readonly<Record<Steuerbefreiung, string>> = {
  GESCHAEFTSKUNDE_EU: 'Geschäftskunde im EU-Ausland',
  AUSSERHALB_EU: 'Kunde außerhalb der EU',
  BILDUNGSLEISTUNG: 'Steuerfreie Bildungsleistung',
  KLEINUNTERNEHMER: 'Kleinunternehmer (§ 19 UStG)',
};

/** Die drei Gruende aus #542, die am Entwurf zur Wahl stehen — ohne die Betriebsart. */
export const WAEHLBARE_GRUENDE: readonly Steuerbefreiung[] = [
  'GESCHAEFTSKUNDE_EU',
  'AUSSERHALB_EU',
  'BILDUNGSLEISTUNG',
];

/** Alle vier Werte in der Reihenfolge des Backends, die Betriebsart als letzter — zum Lesen. */
export const STEUERBEFREIUNGEN: readonly Steuerbefreiung[] = [
  ...WAEHLBARE_GRUENDE,
  'KLEINUNTERNEHMER',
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

/** Die vier Eintraege der Auswahl, „Mit Mehrwertsteuer" vorn (Kriterium 1); ohne die Betriebsart. */
export const MEHRWERTSTEUER_AUSWAHL: readonly Mehrwertsteuerwahl[] = [null, ...WAEHLBARE_GRUENDE].map(
  (grund) => ({ grund, wort: steuerbefreiungAuswahl(grund) }),
);

/** Der Wert zu einem Wert der Antwort, oder `null`, wenn er keiner der vier ist. */
export function alsSteuerbefreiung(wert: unknown): Steuerbefreiung | null {
  return STEUERBEFREIUNGEN.find((grund) => grund === wert) ?? null;
}
