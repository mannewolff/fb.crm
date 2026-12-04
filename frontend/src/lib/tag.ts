/**
 * Der Tag in dieser Oberflaeche: aus dem Backend in deutscher Schreibweise — „2026-09-24" wird
 * „24.09.2026" — und, fuer die Vorbelegung eines Datumsfeldes, der heutige ({@link heute}).
 *
 * Gesetzt wird aus den Ziffern und nicht ueber `Date`: Ein `LocalDate` traegt keine Zeitzone,
 * `new Date('2026-09-24')` liest ihn aber als Mitternacht UTC. Westlich von Greenwich zeigte
 * `toLocaleDateString` danach den Vortag — ein Angebotsdatum, das um einen Tag neben dem steht,
 * was auf dem Beleg gedruckt ist.
 *
 * Was nicht die Form `YYYY-MM-DD` hat, geht unveraendert heraus. Der Wert hat den Parser der
 * Schnittstelle als Zeichenkette passiert; ihn hier zu verschweigen oder durch einen Platzhalter
 * zu ersetzen, waere eine erfundene Angabe an der Stelle einer vorhandenen.
 */

const TAG = /^(\d{4})-(\d{2})-(\d{2})$/u;

function zweistellig(wert: number): string {
  return String(wert).padStart(2, '0');
}

/**
 * Der heutige Tag in der Form `YYYY-MM-DD` — die Vorbelegung des Datumsfeldes (Plan #194, A16).
 *
 * Aus den Feldern der Ortszeit gesetzt und nicht ueber `toISOString`: Das rechnet nach UTC um, und
 * oestlich von Greenwich stuende am spaeten Abend der Vortag im Feld. Die Zone des Betrachters ist
 * hier die richtige — er traegt ein, wann *er* gearbeitet hat. Welcher Monat der laufende ist,
 * entscheidet weiter der Server an seiner Uhr (Plan #194, E4); das ist eine andere Frage, und sie
 * wird anderswo gestellt.
 */
export function heute(): string {
  const jetzt = new Date();
  const jahr = String(jetzt.getFullYear()).padStart(4, '0');
  return `${jahr}-${zweistellig(jetzt.getMonth() + 1)}-${zweistellig(jetzt.getDate())}`;
}

/** Die Zone, in der „heute" fuer alle Personen gleich gilt (#507, Kriterium 2). */
const ZONE_DEUTSCHLAND = 'Europe/Berlin';

/**
 * Der heutige Kalendertag nach deutscher Zeit in der Form `YYYY-MM-DD` — die Vorbelegung des
 * Zahlungsdatums (Plan #587, E14).
 *
 * Anders als {@link heute} nicht in der Zone des Betrachters: „Heute" ist beim Zahlungsdatum der
 * Tag nach deutscher Zeit, fuer alle gleich, wie der Server ihn an seiner Uhr in der Geschaeftszone
 * prueft (#507, Kriterium 2). Eine Vorbelegung nach Ortszeit stuende westlich von Berlin am Abend
 * auf dem Vortag und oestlich am Morgen auf einem Tag, den der Server als Zukunft abweist.
 *
 * Gelesen ueber `Intl.DateTimeFormat` mit fester Zone und aus den Teilen gesetzt, nicht aus einer
 * formatierten Zeichenkette: Die Reihenfolge der Teile haengt am Gebietsschema, ihre Namen nicht.
 */
export function heuteInDeutschland(): string {
  const teile = new Intl.DateTimeFormat('en-CA', {
    timeZone: ZONE_DEUTSCHLAND,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date());
  // Mit diesen Optionen traegt die Ausgabe immer Jahr, Monat und Tag.
  const werte = new Map(teile.map((eintrag) => [eintrag.type, eintrag.value]));
  return `${String(werte.get('year')).padStart(4, '0')}-${String(werte.get('month'))}-${String(werte.get('day'))}`;
}

/**
 * Seit wie vielen Tagen eine Rechnung ueberfaellig ist, als Wort — „seit 1 Tag", „seit 3 Tagen"
 * (#507, Kriterium 7). Die Zahl kommt vom Server; hier wird sie nur gesetzt.
 */
export function seitTagenWort(tage: number): string {
  return tage === 1 ? 'seit 1 Tag' : `seit ${String(tage)} Tagen`;
}

/** Der Tag in deutscher Schreibweise, oder der rohe Wert, wenn er kein Tag ist. */
export function tagWort(tag: string): string {
  const treffer = TAG.exec(tag);
  return treffer === null ? tag : `${treffer[3]}.${treffer[2]}.${treffer[1]}`;
}

/** Was an der Stelle eines Leistungszeitraums steht, der nicht angegeben ist. */
export const KEIN_ZEITRAUM = 'nicht angegeben';

/**
 * Ein Leistungszeitraum als Wort — „01.10.2026 – 31.12.2026" (Kriterium 3).
 *
 * Der Zeitraum steht ganz oder gar nicht: Das Backend nimmt nur beide Tage oder keinen an
 * (`LeistungszeitraumConstraint`). Fehlt einer, gibt es also keinen Zeitraum, und dann steht dort
 * ein Wort und kein leeres Feld — eine leere Zelle liest sich wie ein Ladefehler.
 */
export function zeitraumWort(ab: string | null, bis: string | null): string {
  return ab === null || bis === null ? KEIN_ZEITRAUM : `${tagWort(ab)} – ${tagWort(bis)}`;
}
