import {
  IconBan,
  IconCircleCheck,
  IconCircleX,
  IconClockExclamation,
  IconFileInvoice,
  IconPencil,
} from '@tabler/icons-react';
import type { TablerIcon } from '@tabler/icons-react';

import type { ToenungName } from '../theme';

/**
 * Der Zustand einer Rechnung, wie ihn die Oberflaeche zeigt (#160, Kriterium 15).
 *
 * Wort, Toenung und Symbol stehen hier zusammen und nicht in der Ansicht: Der Zustand erscheint in
 * der Liste aller Rechnungen, in der Ansicht der einzelnen Rechnung und am Angebot — dreimal
 * dieselbe Zuordnung waere dreimal dieselbe Pflege. Aufbau und Begruendung wie bei
 * {@link angebotsstatusBild}.
 *
 * **Das Wort traegt den Zustand, die Toenung stuetzt ihn** (CLAUDE-design.md, „Zustandsformen").
 * Flieder ist die neutrale Kategorie — ein Entwurf ist noch nichts —, Himmel steht fuer „abgegeben,
 * laufend", und genau das ist eine gestellte Rechnung: hinaus, noch nicht bezahlt. Salbei ist die
 * Toenung des guten Ausgangs, die CLAUDE-design.md ausdruecklich „bezahlt" zuweist; Rose die des
 * schlechten, und abgeschrieben ist der schlechte (Issue #253).
 *
 * Das Symbol kommt als **Komponente** heraus und nicht als Name, aus demselben Grund wie dort: Ein
 * Name braeuchte bei jedem Leser dieselbe Aufloesung noch einmal.
 *
 * **Die beiden Seiten eines Stornos** (Plan #514, E2): Die stornierte Rechnung traegt „Storniert",
 * die Stornorechnung „Stornorechnung" — beide in Rosé mit dem Symbol des `StorniertChip`, damit ein
 * Storno an der Rechnung so aussieht wie am Angebot (#509, Kriterien 9 und 10). Ein Ausgang am
 * Nachtrag ist keiner von beiden; die Auswahl dort nennt ihre Ziele selbst und nicht diese Liste.
 *
 * Die Werte sind das Gegenstueck zu `Rechnungszustand` im Backend, in dessen Reihenfolge.
 */
export type Rechnungszustand =
  | 'ENTWURF'
  | 'GESTELLT'
  | 'BEZAHLT'
  | 'ABGESCHRIEBEN'
  | 'STORNIERT'
  | 'STORNORECHNUNG';

/** Die sechs Zustaende in ihrer Reihenfolge. */
export const RECHNUNGSZUSTAENDE: readonly Rechnungszustand[] = [
  'ENTWURF',
  'GESTELLT',
  'BEZAHLT',
  'ABGESCHRIEBEN',
  'STORNIERT',
  'STORNORECHNUNG',
];

/** Wie ein Zustand erscheint: als Wort, in seiner Toenung, mit seinem stuetzenden Symbol. */
export interface Rechnungszustandsbild {
  readonly wort: string;
  readonly toenung: ToenungName;
  readonly symbol: TablerIcon;
}

const BILDER: Readonly<Record<Rechnungszustand, Rechnungszustandsbild>> = {
  ENTWURF: { wort: 'Entwurf', toenung: 'flieder', symbol: IconPencil },
  GESTELLT: { wort: 'Gestellt', toenung: 'himmel', symbol: IconFileInvoice },
  BEZAHLT: { wort: 'Bezahlt', toenung: 'salbei', symbol: IconCircleCheck },
  ABGESCHRIEBEN: { wort: 'Abgeschrieben', toenung: 'rose', symbol: IconCircleX },
  STORNIERT: { wort: 'Storniert', toenung: 'rose', symbol: IconBan },
  STORNORECHNUNG: { wort: 'Stornorechnung', toenung: 'rose', symbol: IconBan },
};

/**
 * Das Bild „Überfällig" (Plan #587, E11; #507, Kriterium 5).
 *
 * Ueberfaellig ist kein Zustand des Servers, sondern „Gestellt" plus Datum — darum ein eigenes Bild
 * und kein siebter Wert in {@link Rechnungszustand}. Rosé wie die schlechten Ausgaenge, aber mit
 * eigenem Symbol: Neben „Abgeschrieben" (`IconCircleX`) unterscheidet es sich nicht nur in der
 * Farbe, und das Wort traegt den Zustand.
 */
const UEBERFAELLIG: Rechnungszustandsbild = {
  wort: 'Überfällig',
  toenung: 'rose',
  symbol: IconClockExclamation,
};

/** Wort, Toenung und Symbol einer ueberfaelligen Rechnung — an der Stelle von „Gestellt". */
export function ueberfaelligBild(): Rechnungszustandsbild {
  return UEBERFAELLIG;
}

/** Wort, Toenung und Symbol zum Zustand. */
export function rechnungszustandBild(zustand: Rechnungszustand): Rechnungszustandsbild {
  return BILDER[zustand];
}

/**
 * Ob die Rechnung gestellt ist — jeder Zustand ausser `ENTWURF` (Issue #253).
 *
 * Das Gegenstueck zu `Rechnungszustand#istGestellt()` im Backend, und aus demselben Grund: Was eine
 * gestellte Rechnung ausmacht — Nummer, Dokument, die Leseansicht statt der Maske — gilt fuer alle
 * gleichermassen, auch fuer die stornierte Rechnung und die Stornorechnung (Plan #514, E2).
 * Aufgezaehlt wird der Entwurf und nicht die Gegenseite, damit ein spaeterer Zustand von selbst
 * darunter faellt.
 */
export function istGestellt(zustand: Rechnungszustand): boolean {
  return zustand !== 'ENTWURF';
}

/** Verengt einen Wert auf einen der sechs Zustaende, oder `null`, wenn er keiner ist. */
export function alsRechnungszustand(wert: unknown): Rechnungszustand | null {
  return RECHNUNGSZUSTAENDE.find((zustand) => zustand === wert) ?? null;
}
