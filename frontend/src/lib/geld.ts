/**
 * Die Rechenregel fuer Geld in der Oberflaeche (E5).
 *
 * **Hier wird nicht in Gleitkomma gerechnet.** Menge und Preis kommen als Dezimalzahl mit
 * hoechstens zwei Nachkommastellen — so schreibt sie die Maske, und so begrenzt sie das Backend
 * (`@Digits(integer = 10, fraction = 2)`). Aus jeder wird darum zuerst eine **ganze Zahl**: die
 * Menge in Hundertsteln, der Preis in Cent. Das Produkt ist dann in Hundertstel-Cent, und erst
 * beim Schritt zurueck auf ganze Cent wird gerundet — kaufmaennisch, HALF_UP, wie im Backend
 * (`Angebotsposition#betrag`).
 *
 * Der Umweg ist kein Selbstzweck: `2.5 * 1000.01` ergibt in IEEE-754 `2500.0249999999996`, und wer
 * das auf zwei Stellen abschneidet, zeigt 2.500,02 € — einen Cent neben dem, was der Server
 * gleich zurueckschickt und was auf dem PDF steht. Nach dem Speichern gilt ohnehin der Wert aus
 * der Antwort; die mittippende Summe muss aber dasselbe zeigen, sonst springt der Betrag beim
 * Speichern.
 *
 * Auch das Lesen und das Schreiben laufen ueber Zeichenketten und nicht ueber eine Umwandlung in
 * eine Gleitkommazahl: Eine solche Zwischenstufe holte genau den Fehler wieder herein, den die
 * ganzen Zahlen vermeiden.
 *
 * Was die Maske annimmt, ist nicht negativ — das Backend laesst bei der Eingabe nichts anderes zu
 * (`@DecimalMin("0")`), und {@link hundertstel} liest darum kein Minus. Die Antworten des Servers
 * tragen dagegen seit dem Storno auch negative Mengen und Betraege (Plan #514, E16): Die
 * Stornorechnung steht mit Minus da. Rechnen und Schreiben ({@link betrag}, {@link euro},
 * {@link dezimal}) sind deshalb vorzeichenfest. Die Zahlenbereiche bleiben weit innerhalb der
 * ganzzahlig exakten Spanne von JavaScript.
 */

/** Eine Dezimalzahl mit hoechstens zwei Nachkommastellen, Punkt oder Komma als Trenner. */
const DEZIMAL = /^(\d+)(?:[.,](\d{1,2}))?$/u;

/**
 * Setzt den Tausenderpunkt vor jede volle Dreiergruppe, die noch Ziffern vor sich hat.
 *
 * Von rechts in Dreiergruppen statt ueber einen regulaeren Ausdruck: Der Lookahead mit
 * wiederholter Gruppe lief bei langen Ziffernfolgen super-linear (Sonar `typescript:S8786`).
 * Erwartet Ziffern ohne Vorzeichen: Die Aufrufer ({@link euro}, `prozentWort`) setzen das Minus
 * selbst davor, nachdem sie den Betrag ohne Vorzeichen aufgefuellt haben (Plan #514, E16).
 */
export function mitTausenderpunkt(ziffern: string): string {
  let rest = ziffern;
  const gruppen: string[] = [];
  while (rest.length > 3) {
    gruppen.unshift(rest.slice(-3));
    rest = rest.slice(0, -3);
  }
  gruppen.unshift(rest);
  return gruppen.join('.');
}

/**
 * Eine Dezimalangabe als ganze Hundertstel — `null`, wenn sie keine ist.
 *
 * Dieselbe Funktion fuer Menge und Geld: Beide tragen zwei Nachkommastellen, und zwei Abschriften
 * derselben sechs Zeilen liefen beim ersten Nachziehen auseinander. Aus der Menge werden
 * Hundertstel, aus dem Preis Cent.
 *
 * `null` heisst „das ist keine Zahl" — leeres Feld, Buchstaben, drei Nachkommastellen. Die Maske
 * macht daraus eine Meldung am Feld; ein stiller Ersatzwert waere ein Betrag, den niemand
 * eingegeben hat.
 */
export function hundertstel(wert: string | number): number | null {
  const gelesen = typeof wert === 'number' ? String(wert) : wert.trim();
  const treffer = DEZIMAL.exec(gelesen);
  if (treffer === null) {
    return null;
  }
  // `padEnd` und nicht `padStart`: „2,5" sind fuenfzig Hundertstel, nicht fuenf.
  const nachkomma = (treffer[2] ?? '').padEnd(2, '0');
  return Number.parseInt(treffer[1], 10) * 100 + Number.parseInt(nachkomma, 10);
}

/**
 * Der Betrag einer Position in ganzen Cent: Menge mal Einzelpreis, HALF_UP gerundet (E5).
 *
 * Beide Angaben kommen bereits als ganze Zahl herein — die Menge in Hundertsteln, der Preis in
 * Cent. Das Produkt steht in Hundertstel-Cent; `+ 50` vor der ganzzahligen Teilung ist die
 * kaufmaennische Rundung.
 *
 * **Vorzeichensymmetrisch** wie `RoundingMode.HALF_UP` in `Geldrechnung` (Plan #514, E16): Ein
 * halber Cent rundet vom Nullpunkt weg, auch im Minus. Die Menge einer Stornorechnung ist negativ,
 * und ihre Zeile muss genau das Minus der Zeile der Ursprungsrechnung zeigen — `Math.floor` auf
 * das negative Produkt rundete −250.002,5 Cent zu −250.002 statt zu −250.003. Gerundet wird darum
 * der Betrag ohne Vorzeichen, und das Vorzeichen kommt danach wieder davor.
 */
export function betrag(mengeInHundertsteln: number, preisInCent: number): number {
  const produkt = mengeInHundertsteln * preisInCent;
  const gerundet = Math.floor((Math.abs(produkt) + 50) / 100);
  return produkt < 0 ? -gerundet : gerundet;
}

/**
 * Ziffern ohne Vorzeichen, mindestens drei — damit „5" zu „0,05" wird und nicht zu „,5" — und das
 * Vorzeichen getrennt davor. Ein Minus in den Ziffern stuende sonst hinter den aufgefuellten Nullen
 * („0-5"); so wird aus −5 Cent „-0,05".
 */
function zerlegt(hundertstelWert: number): { vorzeichen: string; ziffern: string } {
  return {
    vorzeichen: hundertstelWert < 0 ? '-' : '',
    ziffern: String(Math.abs(hundertstelWert)).padStart(3, '0'),
  };
}

/**
 * Ein Betrag in ganzen Cent als deutscher Eurobetrag — „2.500,03 €".
 *
 * Gesetzt wird aus den Ziffern und nicht aus einer Zahl: `Intl.NumberFormat` braeuchte den Betrag
 * als Gleitkommazahl, und genau die gibt es hier bewusst nicht. Die beiden Dezimalstellen stehen
 * immer da — auch bei glatten Betraegen, sonst stuenden in einer Spalte verschieden lange Zahlen.
 */
export function euro(cent: number): string {
  const { vorzeichen, ziffern } = zerlegt(cent);
  const ganze = mitTausenderpunkt(ziffern.slice(0, -2));
  return `${vorzeichen}${ganze},${ziffern.slice(-2)} €`;
}

/**
 * Ein Hundertstelwert als Dezimaltext — `dezimal(250, ',')` ergibt „2,50".
 *
 * Zwei Leser brauchen ihn mit verschiedenem Trenner: Das Eingabefeld zeigt das Komma, der Rumpf
 * einer Anfrage traegt den Punkt, den `BigDecimal` liest. Gesetzt wird wie in {@link euro} aus den
 * Ziffern und nicht aus einer Zahl — eine Gleitkommazahl dazwischen holte genau den Fehler zurueck,
 * den die ganzen Zahlen vermeiden.
 *
 * Die beiden Dezimalstellen stehen immer da: In einer Spalte stuenden sonst verschieden lange
 * Zahlen, und ein Rumpf mit „2,5" und einer mit „2,50" waeren zwei Formen fuer denselben Wert.
 */
export function dezimal(hundertstelWert: number, trenner: string): string {
  const { vorzeichen, ziffern } = zerlegt(hundertstelWert);
  return `${vorzeichen}${ziffern.slice(0, -2)}${trenner}${ziffern.slice(-2)}`;
}
