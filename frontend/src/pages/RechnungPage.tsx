import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';
import Link from '@mui/material/Link';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import {
  IconBan,
  IconBellRinging,
  IconCircleCheck,
  IconCircleX,
  IconDeviceFloppy,
  IconDownload,
  IconFileInvoice,
  IconRotate2,
  IconTrash,
} from '@tabler/icons-react';
import { Fragment, useEffect, useId, useState } from 'react';
import type { ReactNode } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';

import type { Einheit } from '../api/angebote';
import type { FieldErrors } from '../api/client';
import {
  rechnungAendern,
  rechnungDokumentPfad,
  rechnungLesen,
  rechnungLoeschen,
  rechnungStellen,
  setzeRechnungszustand,
} from '../api/rechnungen';
import type {
  AbrechnungsangabeEingabe,
  Rechnung,
  Rechnungsmaskenzeile,
  Rechnungsverweis,
} from '../api/rechnungen';
import { zahlungserinnerungen, zahlungserinnerungErzeugen } from '../api/zahlungserinnerungen';
import type { Zahlungserinnerung } from '../api/zahlungserinnerungen';
import { useRechte } from '../auth/rechte';
import AktionsMenue from '../components/AktionsMenue';
import Bereitschaftsrahmen from '../components/Bereitschaftsrahmen';
import EigeneEingaben from '../components/EigeneEingaben';
import type { EigeneEingabe } from '../components/EigeneEingaben';
import Karte from '../components/Karte';
import { useKopfPfad } from '../components/KopfPfad';
import type { PfadVerweis } from '../components/KopfPfad';
import Konfliktmeldung from '../components/Konfliktmeldung';
import KupferTaste, { kupferSx } from '../components/KupferTaste';
import Pflichtangaben from '../components/Pflichtangaben';
import { EINHEIT_WORT } from '../components/Positionsmaske';
import RechnungStornodialog, { STORNIEREN } from '../components/RechnungStornodialog';
import RechnungszustandChip from '../components/RechnungszustandChip';
import Tafel, { type TafelSpalte } from '../components/Tafel';
import Ueberschreitungshinweis from '../components/Ueberschreitungshinweis';
import TastenSymbol from '../components/TastenSymbol';
import WeicheTaste from '../components/WeicheTaste';
import Zahlungsdialog from '../components/Zahlungsdialog';
import Zahlungserinnerungen from '../components/Zahlungserinnerungen';
import { rechnungssummen, ueberschreitung } from '../lib/abrechnung';
import type { Rechnungssummen } from '../lib/abrechnung';
import {
  feldMeldungen,
  istBearbeitungskonflikt,
  konfliktAngaben,
  nichtGefunden,
  serverMeldung,
} from '../lib/apifehler';
import { meldungAm } from '../lib/feldmeldung';
import { betrag, dezimal, euro, hundertstel } from '../lib/geld';
import { kennungAus } from '../lib/kennung';
import { istGestellt } from '../lib/rechnungszustand';
import type { Rechnungszustand } from '../lib/rechnungszustand';
import {
  MEHRWERTSTEUER_AUSWAHL,
  alsSteuerbefreiung,
  steuerbefreiungAuswahl,
  steuerbefreiungName,
} from '../lib/steuerbefreiung';
import type { Steuerbefreiung } from '../lib/steuerbefreiung';
import { KEIN_ZEITRAUM, seitTagenWort, tagWort } from '../lib/tag';
import { ABSTAND_BUEHNE, RADIUS_RUND, TASTE_INNENABSTAND, ZAHLEN_KLASSE } from '../theme';

/**
 * Die Seite der einzelnen Rechnung: im Entwurf die Maske der Teilabrechnung (Issue #185), nach dem
 * Stellen der fertige Beleg (Issue #186).
 *
 * Oben die Kopfkarte mit Ueberschrift, Angaben und Aktionen; darunter im Entwurf die Angaben zur
 * Rechnung und die Positionstafel mit „jetzt abrechnen" und den drei Summen. Die <b>gestellte</b>
 * Rechnung zeigt dieselben Bereiche als Leseansicht — Stammdaten, Positionen, Summen — mit
 * „Herunterladen" als Hauptaktion und dem Ausgang der Forderung daneben.
 *
 * <b>Die Leseansicht gilt fuer jeden gestellten Zustand</b> (Issue #253): Bezahlt und Abgeschrieben
 * sind gestellte Rechnungen und zeigen denselben Beleg mit derselben Nummer und demselben Dokument.
 * Gefragt wird darum `istGestellt` und nicht `=== 'GESTELLT'`. Umgestellt wird hier und nicht in der
 * Listenzeile: Die Liste traegt bisher keine Aktion ausser dem Download, und der kleinste Eingriff
 * liegt dort, wo die gestellte Rechnung schon ihre Werkzeuge hat. Ein unzulaessiger Uebergang kommt
 * als 409 mit der Meldung des Servers und erscheint ueber der Ansicht — die Seite bleibt stehen.
 *
 * <b>„Als bezahlt markieren" fragt nach dem Zahlungsdatum</b> (#507, Kriterien 11, 12, 18; Plan
 * #587, E14): Die Taste oeffnet den {@link Zahlungsdialog}, und erst er schickt den Wechsel. Eine
 * Abweisung steht dann im Dialog, nicht ueber der Kopfkarte, und das eingegebene Datum bleibt —
 * wie beim Stornieren. „Abschreiben" und „Zurück auf gestellt" bleiben, wie sie sind.
 *
 * <b>Die Angaben der gestellten Rechnung nennen „Fällig am"</b> (#507, Kriterien 7, 13, 15; Plan
 * #587, E15), wo der Server eine Faelligkeit schickt — also nicht an Entwurf und Stornorechnung. Bei
 * Ueberfaelligkeit steht daneben das Kennzeichen und „seit … Tagen" mit der Zahl des Servers; die
 * Ansicht rechnet nichts nach. „Bezahlt am" steht nur mit Datum: Eine Rechnung, die vor dem
 * Zahlungsdatum bezahlt markiert wurde, zeigt an seiner Stelle nichts.
 *
 * <b>Die Maske zeigt jede Position des Angebots</b>, auch eine, die dieser Entwurf nicht abrechnet
 * (Plan #169, E5). So sieht der Freiberufler beim Wiederoeffnen, was er beim ersten Mal weggelassen
 * hat. Hinaus geht darum ebenfalls jede Zeile — eine Menge 0 laesst die Position aus der Rechnung
 * herausfallen (`RechnungPositionRequest`), und so bleibt die Stelle einer Zeile im Rumpf dieselbe
 * wie in der Tafel. Nur deshalb trifft ein Feldfehler `positionen[n].bezeichnung` des Servers die
 * Zeile, die der Mensch sieht. <b>Die gestellte Rechnung zeigt diese Zeilen nicht</b>: Auf einem
 * Beleg steht, was berechnet wird, und eine Zeile ueber 0,00 € steht auf keiner Rechnung.
 *
 * <b>Die Liste ist Zustand der Seite</b>, wie in {@link AngebotMaske}: Getippt wird im Zustand,
 * geschickt wird beim Speichern als Ganzes. Nach dem Speichern gilt die Antwort — Mengen, Betraege
 * und Summen stehen danach so da, wie der Server sie fuehrt. Die Maske bleibt dabei stehen; sie ist
 * die Werkbank an der Rechnung.
 *
 * <b>Gerechnet wird mitgetippt und in ganzen Zahlen</b> (`lib/abrechnung.ts`): Betrag je Zeile auf
 * den Cent, Steuer aus der Netto-Summe — dieselbe Reihenfolge der Rundungen wie im Backend. Sonst
 * sprang der Betrag beim Speichern um einen Cent. Die <b>gestellte</b> Rechnung rechnet nichts mit:
 * Netto, Steuer und Brutto stehen fest und kommen aus der Antwort.
 *
 * <b>Eine Menge ueber dem Offenen verhindert nichts</b> (Kriterium 8): Sie steht als Hinweis mit
 * Wort und Symbol an der Zeile, und gespeichert wird trotzdem. Eine Teilabrechnung ueber das
 * Angebot hinaus ist eine Entscheidung des Freiberuflers, kein Eingabefehler. Was dagegen <b>keine
 * Menge</b> ist — leeres Feld, Buchstaben, drei Nachkommastellen, ein Minus —, meldet sich am Feld
 * und haelt das Speichern auf; ein stiller Ersatzwert waere ein Betrag, den niemand eingegeben hat.
 *
 * <b>„Rechnung stellen" ist die eine Kupfertaste des Entwurfs</b>, „Speichern" tritt als weiche
 * Taste daneben zurueck (CLAUDE-design.md, „Tasten"): Das Speichern ist ein Zwischenstand, das
 * Stellen der Zweck der Maske. Vor dem Stellen gehen ungespeicherte Aenderungen hinaus — sonst
 * stuende auf dem Beleg etwas anderes, als der Mensch gerade liest —, und erst danach fragt die
 * Seite nach. <b>Die Rueckfrage nennt den Bruttobetrag der Antwort</b> und nicht die mitgetippte
 * Summe: Bestaetigt wird, was der Server gleich festschreibt.
 *
 * <b>„Entwurf löschen" steht im ⋯-Menue mit Rueckfrage</b> (CLAUDE-design.md, „Tasten"): Es ist
 * nicht umkehrbar und steht darum nicht gleichrangig neben den Tasten der Kopfkarte.
 *
 * <b>Kein Formular um die Maske</b> (seit Issue #186): Beide Tasten des Entwurfs sind Schalter —
 * „Speichern", weil es neben der Hauptaktion steht, und „Rechnung stellen", weil die Eingabetaste
 * in einem Feld keinen nicht umkehrbaren Schritt anstossen soll.
 *
 * Laden, „gibt es nicht" (404) und Ausfall wie in {@link AngebotPage}: Eine Kennung, die keine ist,
 * geht gar nicht erst ans Netz (`lib/kennung.ts`).
 *
 * Ohne Schreibrecht fehlen die Aktionen des Entwurfs und der Ausgang der Forderung (Kriterium 10
 * von #409, Plan #414, A10); „Herunterladen" bleibt (E4).
 *
 * <b>Jeder Schritt legt den gelesenen Stand vor</b> (#411, Kriterien 1 bis 5; Plan #415, E2, E10):
 * Speichern, Stellen und der Ausgang der Forderung schicken die Version der gezeigten Rechnung mit.
 * Beim Stellen zaehlt allein der Entwurf — nie wird ein Entwurf festgeschrieben, den der Mensch
 * nicht gesehen hat. Hat inzwischen jemand anderes geaendert, weist der Server ab, und statt der
 * Ausfallmeldung steht die {@link Konfliktmeldung} ueber der Ansicht, mit Namen und Zeitpunkt der
 * fremden Aenderung. Die Eingaben bleiben dabei in der Maske stehen. „Neu laden" holt den Stand
 * des Servers samt neuer Version und stellt die eigenen Werte daneben in {@link EigeneEingaben},
 * bis „Verwerfen" gewaehlt wird — den Schritt loest man danach auf dem neuen Stand erneut aus.
 *
 * <b>Ist der Entwurf inzwischen geloescht</b> (#411, Kriterium 6; Plan #415, E16, E17), wird jeder
 * Schritt darauf abgewiesen, auch das Loeschen selbst. Statt „Neu laden" fuehrt „Zur Übersicht"
 * zurueck, und die eigenen Werte stehen sofort in {@link EigeneEingaben} zum Kopieren.
 *
 * <b>Das Storno steht im ⋯-Menue der gestellten Rechnung</b> (#509, Kriterien 1, 9 bis 11, 20, 21;
 * Plan #514, E11, E12): nur im Zustand „Gestellt" und nur mit Schreibrecht, nicht neben den Tasten
 * des Ausgangs. Die Rueckfrage ist {@link RechnungStornodialog}; sie bleibt bei einer Abweisung
 * offen und zeigt die Meldung selbst, mit denselben Bausteinen wie beim Stellen. Die stornierte
 * Rechnung und die Stornorechnung haben keine Zustandstasten mehr, nennen einander im Kopf mit
 * Nummer und Datum und zeigen den Grund.
 *
 * <b>Die Auswahl „Mehrwertsteuer" gehoert zu den Angaben des Entwurfs</b> (#542, Kriterien 1, 2, 13;
 * Plan #544, E3, E14): Sie ist Zustand der Seite wie Datum und Zeitraum und geht mit dem Speichern
 * hinaus. Die Maske rechnet nach der aktuellen, auch ungespeicherten Wahl — mit einem Grund mit 0,
 * sonst mit dem Satz der Rechnungseinstellungen aus der Antwort; mit einem Grund steht statt der
 * drei Summen eine einzige Zeile „Gesamtbetrag". Ohne Schreibrecht ist die Auswahl gesperrt, aber
 * sichtbar; das Recht setzt der Server durch. Die gestellte Rechnung nennt die Wahl in ihren Angaben.
 *
 * <b>Im Kleinunternehmer-Betrieb entfaellt die Auswahl</b> (#556, Kriterien 3, 4, 10; Plan #608, E5,
 * E19): Traegt die Antwort `kleinunternehmer`, steht an ihrer Stelle {@link SATZ_KLEINUNTERNEHMER},
 * die Maske rechnet mit 0 und zeigt „Gesamtbetrag", und die Rueckfrage nennt diesen Betrag. Die
 * gespeicherte Wahl bleibt dabei Zustand der Seite und geht beim Speichern unveraendert mit — sonst
 * waere ein gewaehlter Grund nach dem Ausschalten verloren. „Deine Eingaben" nennen sie nicht: Der
 * Mensch konnte sie hier nicht eingeben. Die <b>gestellte</b> Rechnung liest allein ihre
 * festgeschriebene Wahl; `KLEINUNTERNEHMER` steht dort als „Ohne Mehrwertsteuer — Kleinunternehmer
 * (§ 19 UStG)" und heisst nicht „Grund" (E2).
 *
 * <b>„Zahlungserinnerung erzeugen" steht neben „Herunterladen"</b> (#511, Kriterien 1, 2, 8, 14 bis
 * 16; Plan #597, E2, E8, E12): nur an einer ueberfaelligen Rechnung — das sagt der Server mit
 * `ueberfaellig`, die Ansicht rechnet es nicht nach — und nur mit Schreibrecht. Jede Absicht traegt
 * einen eigenen Schluessel: beim ersten Klick gebildet, bei der Wiederholung nach einem Fehlschlag
 * behalten, nach dem Erfolg neu gebildet; die Taste ist gesperrt, solange die Anfrage laeuft. So legt
 * ein doppelt angekommener Klick genau eine Erinnerung ab. Die Karte {@link Zahlungserinnerungen}
 * steht unter der Kopfkarte, fuer jede Rolle; die Seite liest ihre Liste einmal und setzt danach den
 * Eintrag aus der Antwort vorn ein, statt neu zu laden. Eine Abweisung auf altem Stand erscheint als
 * {@link Konfliktmeldung}, fehlende eigene Angaben als {@link Pflichtangaben} mit eigenem Satz und
 * ohne Verweis zur Firma — der Empfaenger ist festgeschrieben —, jede andere mit der Meldung des
 * Servers.
 */

const NICHT_GEFUNDEN = 'Diese Rechnung gibt es nicht.';
const AUSFALL = 'Die Rechnung ist gerade nicht zu erreichen. Bitte später erneut versuchen.';
const AUSFALL_SPEICHERN = 'Die Rechnung wurde nicht gespeichert. Bitte später erneut versuchen.';
const AUSFALL_LOESCHEN = 'Der Entwurf wurde nicht gelöscht. Bitte später erneut versuchen.';
const AUSFALL_STELLEN = 'Die Rechnung wurde nicht gestellt. Bitte später erneut versuchen.';
/** Wo „Neu laden" nach einer Abweisung scheitert. */
const AUSFALL_NEU_LADEN = 'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte erneut versuchen.';
/** Wohin die Konfliktmeldung fuehrt, wenn die Rechnung inzwischen geloescht ist. */
const UEBERSICHT = '/rechnungen';
const LAEDT = 'Die Rechnung wird geladen …';
const GESPEICHERT = 'Gespeichert.';
const DATUM_FEHLT = 'Bitte das Datum der Rechnung angeben.';
const ZEITRAUM_FEHLT = 'Die Rechnung braucht einen Leistungszeitraum.';
const BEZEICHNUNG_FEHLT = 'Jede Position braucht eine Bezeichnung.';
const MENGE_UNKLAR =
  'Bitte eine Menge mit höchstens zwei Nachkommastellen angeben, nicht negativ.';
const LOESCHEN_FRAGE =
  'Der Entwurf wird mit allen Positionen gelöscht. Das lässt sich nicht zurücknehmen.';
const STELLEN = 'Rechnung stellen';
const OHNE_MENGE =
  'Ohne eine Position mit einer Menge über 0 lässt sich die Rechnung nicht stellen.';
/** Der Satz ueber der Liste fehlender Angaben — je Schritt, der an ihnen scheitert. */
const PFLICHTANGABEN = {
  stellen: 'Für das Stellen fehlen noch Angaben:',
  stornieren: 'Für das Stornieren fehlen noch Angaben:',
} as const;
const KEIN_ZIEL = 'nicht festgelegt';
const BEZAHLT = 'Als bezahlt markieren';
const ABSCHREIBEN = 'Abschreiben';
const ZURUECK = 'Zurück auf gestellt';
const ABSCHREIBEN_FRAGE =
  'Die Forderung gilt damit als uneinbringlich. Die Rechnung bleibt mit Nummer und Dokument bestehen, und der Schritt lässt sich zurücknehmen.';
const AUSFALL_ZUSTAND = 'Der Zustand wurde nicht geändert. Bitte später erneut versuchen.';
const AUSFALL_STORNIEREN = 'Die Rechnung wurde nicht storniert. Bitte später erneut versuchen.';
const ERINNERN = 'Zahlungserinnerung erzeugen';
const AUSFALL_ERINNERN =
  'Die Zahlungserinnerung konnte nicht erzeugt werden. Bitte erneut versuchen.';
const AUSFALL_ERINNERUNGEN = 'Die Zahlungserinnerungen sind gerade nicht zu erreichen.';
/** Der Satz ueber der Liste fehlender Angaben beim Erzeugen einer Zahlungserinnerung (E8). */
const PFLICHTANGABEN_ERINNERUNG = 'Für die Zahlungserinnerung fehlen noch Angaben:';

/** Die Grenzen der Felder — dieselben wie in `RechnungRequest` und `RechnungPositionRequest`. */
const ZEITRAUM_LAENGE = 100;
const BEZEICHNUNG_LAENGE = 300;

/** Die Symbolgroesse in den Tasten (wie in {@link AngebotPage}). */
const SYMBOL_TASTE = 16;

/** Ueber jeder Rechnungsansicht steht die Liste der Rechnungen (E6). */
const ZU_RECHNUNGEN: PfadVerweis = { titel: 'Rechnungen', ziel: '/rechnungen' };

const SPALTEN: readonly TafelSpalte[] = [
  'Leistung',
  'Einheit',
  { beschriftung: 'Einzelpreis', zahl: true },
  { beschriftung: 'Angeboten', zahl: true },
  { beschriftung: 'Abgerechnet', zahl: true },
  { beschriftung: 'Offen', zahl: true },
  'Jetzt abrechnen',
  { beschriftung: 'Betrag', zahl: true },
];

/** Die Spalten des fertigen Belegs — nur, was auf einer Rechnung steht (Kriterium 24). */
const SPALTEN_BELEG: readonly TafelSpalte[] = [
  { beschriftung: 'Anzahl', zahl: true },
  'Einheit',
  'Leistung',
  { beschriftung: 'Einzelpreis', zahl: true },
  { beschriftung: 'Gesamtpreis', zahl: true },
];

/** Der Wert der Auswahl fuer „Mit Mehrwertsteuer" — ein `select` fuehrt nur Zeichenketten. */
const MIT_MEHRWERTSTEUER = 'MIT';

/** Die Beschriftung der Auswahl am Entwurf und des Eintrags in der Ansicht. */
const MEHRWERTSTEUER = 'Mehrwertsteuer';

/** Was im Kleinunternehmer-Betrieb an der Stelle der Auswahl steht (Plan #608, E5). */
const SATZ_KLEINUNTERNEHMER =
  'Die Rechnung wird als Kleinunternehmer ohne Mehrwertsteuer gestellt (§ 19 UStG).';

/** Was die Ansicht gerade weiss. */
type Stand =
  | { readonly art: 'laedt' }
  | { readonly art: 'daten'; readonly rechnung: Rechnung }
  | { readonly art: 'unbekannt' }
  | { readonly art: 'ausfall' };

/** Die Angaben der Rechnung, so wie sie in den Feldern stehen. */
interface Texte {
  /** Tag (`YYYY-MM-DD`), wie das `date`-Feld ihn fuehrt. */
  readonly rechnungDatum: string;
  readonly leistungszeitraum: string;
  /** Die Wahl der Auswahl „Mehrwertsteuer": der Grund, oder `null` fuer „Mit Mehrwertsteuer". */
  readonly steuerbefreiung: Steuerbefreiung | null;
}

const LEERE_TEXTE: Texte = { rechnungDatum: '', leistungszeitraum: '', steuerbefreiung: null };

/**
 * Eine Zeile der Maske: die festen Angaben der Position und die zwei Felder.
 *
 * Einheit, Einzelpreis und die drei Mengen kommen vom Server und sind an der Rechnung nicht
 * aenderbar (Kriterium 9); sie stehen hier mit, weil die Zeile ihren Betrag und ihre
 * Ueberschreitung selbst zeigt. Die Menge steht als <b>Text</b> und nicht als Zahl, aus demselben
 * Grund wie in {@link Positionsmaske}: `type="number"` liefert eine Gleitkommazahl, und
 * `lib/geld.ts` rechnet ausdruecklich nicht in Gleitkomma (E5).
 */
interface Maskenzeile {
  readonly angebotPositionId: number;
  readonly einheit: Einheit;
  readonly einzelpreisInCent: number;
  readonly angebotenInHundertsteln: number;
  readonly abgerechnetInHundertsteln: number;
  readonly offenInHundertsteln: number;
  readonly bezeichnung: string;
  readonly menge: string;
}

/** Eine Zeile mit ihrer gelesenen Menge — `null`, solange der Text keine ist. */
interface Reihe {
  readonly zeile: Maskenzeile;
  readonly mengeInHundertsteln: number | null;
}

/** Was sich aus lesbaren Mengen ergibt: der Rumpf der Anfrage und die drei Summen. */
interface Gerechnetes {
  readonly eingaben: readonly AbrechnungsangabeEingabe[];
  readonly summen: Rechnungssummen;
}

/** Ein Eintrag einer Stammdaten-Liste: Beschriftung und Wert. */
interface Stammeintrag {
  readonly name: string;
  readonly wert: ReactNode;
}

/** Die Ueberschrift: der Entwurf hat keine Nummer, er heisst nach seinem Zustand (Kriterium 15). */
function ueberschriftZu(rechnung: Rechnung): string {
  return rechnung.nummer === null ? 'Rechnung (Entwurf)' : `Rechnung ${rechnung.nummer}`;
}

/** Die Zeilen der Antwort als Zeilen der Maske. */
function alsZeilen(rechnung: Rechnung): readonly Maskenzeile[] {
  return rechnung.zeilen.map((zeile) => ({
    angebotPositionId: zeile.angebotPositionId,
    einheit: zeile.einheit,
    einzelpreisInCent: zeile.einzelpreisInCent,
    angebotenInHundertsteln: zeile.angebotenInHundertsteln,
    abgerechnetInHundertsteln: zeile.abgerechnetInHundertsteln,
    offenInHundertsteln: zeile.offenInHundertsteln,
    bezeichnung: zeile.bezeichnung,
    menge: dezimal(zeile.mengeInHundertsteln, ','),
  }));
}

/** Die Angaben der Antwort als Feldinhalte — `null` wird zum leeren Feld, nicht zu „null". */
function alsTexte(rechnung: Rechnung): Texte {
  return {
    rechnungDatum: rechnung.rechnungDatum,
    leistungszeitraum: rechnung.leistungszeitraum ?? '',
    steuerbefreiung: rechnung.steuerbefreiung,
  };
}

/**
 * Ob der Entwurf ohne Mehrwertsteuer rechnet: im Kleinunternehmer-Betrieb immer, gleich welche Wahl
 * gespeichert ist (Plan #608, E5), sonst mit einem Grund (Plan #544, E3).
 */
function entwurfOhneMehrwertsteuer(
  rechnung: Rechnung,
  steuerbefreiung: Steuerbefreiung | null,
): boolean {
  return rechnung.kleinunternehmer || steuerbefreiung !== null;
}

/**
 * Der Satz, mit dem die Maske gerade rechnet (Plan #544, E3): ohne Mehrwertsteuer 0, sonst der Satz
 * der Rechnungseinstellungen. Nicht der gelieferte Satz des Entwurfs — der traegt die
 * <b>gespeicherte</b> Wahl, und nach einem ungespeicherten Zurueckstellen auf „Mit Mehrwertsteuer"
 * stuende dort 0 %.
 */
function maskensatz(rechnung: Rechnung, steuerbefreiung: Steuerbefreiung | null): number {
  return entwurfOhneMehrwertsteuer(rechnung, steuerbefreiung)
    ? 0
    : rechnung.einstellungssatzInHundertsteln;
}

/** Jede Zeile mit ihrer gelesenen Menge — einmal gelesen, von Tafel, Summen und Rumpf benutzt. */
function alsReihen(zeilen: readonly Maskenzeile[]): readonly Reihe[] {
  return zeilen.map((zeile) => ({ zeile, mengeInHundertsteln: hundertstel(zeile.menge) }));
}

/**
 * Ob der Entwurf etwas abrechnet (Kriterium 5).
 *
 * Eine Rechnung ueber nichts ist keine Rechnung — der Server weist sie ab, und die Oberflaeche
 * laesst den Schritt darum gar nicht erst zu. Eine unlesbare Menge zaehlt dabei nicht mit: Sie ist
 * keine Zahl, und was keine Zahl ist, rechnet nichts ab.
 */
function abrechenbar(reihen: readonly Reihe[]): boolean {
  return reihen.some(
    (reihe) => reihe.mengeInHundertsteln !== null && reihe.mengeInHundertsteln > 0,
  );
}

/**
 * Die Zeilen des fertigen Belegs: was eine Menge traegt — alles andere steht auf keiner Rechnung.
 *
 * Gefragt wird nach „nicht 0" und nicht nach „ueber 0": Die Stornorechnung traegt dieselben
 * Positionen mit Minus (#509, Kriterium 5), und auch sie gehoeren auf ihren Beleg.
 */
function belegzeilen(rechnung: Rechnung): readonly Rechnungsmaskenzeile[] {
  return rechnung.zeilen.filter((zeile) => zeile.mengeInHundertsteln !== 0);
}

/** Das festgeschriebene Zahlungsziel als Wort — ein Entwurf traegt noch keines. */
function zahlungszielWort(tage: number | null): string {
  return tage === null ? KEIN_ZIEL : `${String(tage)} Tage`;
}

/**
 * Rumpf und Summen — `null`, solange eine Menge keine Zahl ist.
 *
 * Beides in einem Durchlauf und alles oder nichts: Eine Rechnung wird als Ganzes geschrieben, und
 * eine Liste, aus der die unlesbaren Zeilen stillschweigend herausfielen, loeschte Positionen, die
 * der Mensch sieht. Die Summen gelten aus demselben Grund erst, wenn jede Zeile lesbar ist — eine
 * Summe ueber die lesbaren waere eine Zahl, die zu keiner Rechnung gehoert.
 */
function gerechnetesAus(
  reihen: readonly Reihe[],
  satzInHundertsteln: number,
): Gerechnetes | null {
  const eingaben: AbrechnungsangabeEingabe[] = [];
  const posten: { mengeInHundertsteln: number; einzelpreisInCent: number }[] = [];
  for (const reihe of reihen) {
    const menge = reihe.mengeInHundertsteln;
    if (menge === null) {
      return null;
    }
    eingaben.push({
      angebotPositionId: reihe.zeile.angebotPositionId,
      bezeichnung: reihe.zeile.bezeichnung,
      menge: dezimal(menge, '.'),
    });
    posten.push({ mengeInHundertsteln: menge, einzelpreisInCent: reihe.zeile.einzelpreisInCent });
  }
  return { eingaben, summen: rechnungssummen(posten, satzInHundertsteln) };
}

/**
 * Was die Seite selbst beanstandet, bevor etwas hinausgeht.
 *
 * Die Mengen stehen nicht darin: Ob eine Menge lesbar ist, zeigt die Zeile beim Tippen, und die
 * Stelle, an der das Speichern daran scheitert, ist {@link gerechnetesAus}. Clientseitige Pruefung
 * ist Nutzerfuehrung und kein Ersatz fuer die Pruefung des Servers (CLAUDE-react.md).
 */
/**
 * Was gerade in der Maske steht, als eigene Eingaben zum Kopieren (#411, Kriterium 3).
 *
 * Beschriftet wie die Felder der Maske, damit sich jeder Wert seinem Feld zuordnen laesst; je
 * Position Leistung, Menge und Einheit — der Preis steht fest und ist keine Eingabe. Im
 * Kleinunternehmer-Betrieb fehlt die Auswahl „Mehrwertsteuer" in der Maske, und mit ihr der Eintrag
 * (Plan #608, E19).
 */
function eigeneEingabenAus(
  texte: Texte,
  zeilen: readonly Maskenzeile[],
  kleinunternehmer: boolean,
): readonly EigeneEingabe[] {
  const wahl: readonly EigeneEingabe[] = kleinunternehmer
    ? []
    : [{ bezeichnung: MEHRWERTSTEUER, wert: steuerbefreiungAuswahl(texte.steuerbefreiung) }];
  return [
    { bezeichnung: 'Rechnungsdatum', wert: tagWort(texte.rechnungDatum) },
    { bezeichnung: 'Leistungszeitraum', wert: texte.leistungszeitraum },
    ...wahl,
    ...zeilen.map((zeile, stelle) => ({
      bezeichnung: `Position ${String(stelle + 1)}`,
      wert: `${zeile.bezeichnung} · ${zeile.menge} ${EINHEIT_WORT[zeile.einheit]}`,
    })),
  ];
}

function eigenePruefung(texte: Texte, zeilen: readonly Maskenzeile[]): FieldErrors {
  const fehler: Record<string, readonly string[]> = {};
  if (texte.rechnungDatum === '') {
    fehler.rechnungDatum = [DATUM_FEHLT];
  }
  if (texte.leistungszeitraum.trim() === '') {
    fehler.leistungszeitraum = [ZEITRAUM_FEHLT];
  }
  zeilen.forEach((zeile, stelle) => {
    if (zeile.bezeichnung.trim() === '') {
      fehler[`positionen[${String(stelle)}].bezeichnung`] = [BEZEICHNUNG_FEHLT];
    }
  });
  return fehler;
}

/** Eine Zahl in der Tafel: rechts, in Tabellenziffern, ohne Umbruch. */
function Zahlzelle({
  children,
  testid,
  stark = false,
}: {
  readonly children: ReactNode;
  readonly testid?: string;
  readonly stark?: boolean;
}) {
  return (
    <Box
      component="td"
      data-testid={testid}
      className={ZAHLEN_KLASSE}
      sx={{ textAlign: 'right', whiteSpace: 'nowrap', fontWeight: stark ? 600 : 400 }}
    >
      {children}
    </Box>
  );
}

/** Eine der drei Summen unter der Tafel. */
function Summenzeile({
  name,
  wert,
  testid,
  stark = false,
}: {
  readonly name: string;
  readonly wert: string;
  readonly testid: string;
  readonly stark?: boolean;
}) {
  return (
    <Box
      data-testid={testid}
      sx={{ display: 'flex', alignItems: 'baseline', gap: '10px', justifyContent: 'flex-end' }}
    >
      <Typography sx={{ fontSize: 13.5, fontWeight: stark ? 600 : 400 }}>{name}</Typography>
      <Typography
        className={ZAHLEN_KLASSE}
        sx={{ fontSize: stark ? 17 : 13.5, fontWeight: stark ? 800 : 600, minWidth: 120 }}
      >
        {wert}
      </Typography>
    </Box>
  );
}

/**
 * Die drei Summen unter der Positionstafel — im Entwurf mitgetippt, am Beleg festgeschrieben.
 *
 * Die Werte kommen als fertige Zeichenketten herein: Der Entwurf setzt an die Stelle einer
 * unlesbaren Menge einen Strich, der Beleg nie.
 *
 * <b>Ohne Mehrwertsteuer steht eine einzige Zeile „Gesamtbetrag"</b> mit dem Nettobetrag (#542,
 * Kriterien 2 und 3): Eine Rechnung, die keine Steuer ausweist, zeigt auch keine Zeile dafuer.
 */
function Summen({
  satzInHundertsteln,
  ohneMehrwertsteuer,
  netto,
  steuer,
  brutto,
}: {
  readonly satzInHundertsteln: number;
  readonly ohneMehrwertsteuer: boolean;
  readonly netto: string;
  readonly steuer: string;
  readonly brutto: string;
}) {
  return (
    <Box
      sx={(theme) => ({
        display: 'flex',
        flexDirection: 'column',
        gap: '6px',
        paddingTop: '14px',
        borderTop: `1px solid ${theme.vars.palette.kupferwolke.linie}`,
      })}
    >
      {ohneMehrwertsteuer ? (
        <Summenzeile testid="rechnung-gesamtbetrag" name="Gesamtbetrag" wert={netto} stark />
      ) : (
        <>
          <Summenzeile testid="rechnung-netto" name="Summe (netto)" wert={netto} />
          <Summenzeile
            testid="rechnung-steuer"
            name={`Mehrwertsteuer ${dezimal(satzInHundertsteln, ',')} %`}
            wert={steuer}
          />
          <Summenzeile testid="rechnung-brutto" name="Bruttobetrag" wert={brutto} stark />
        </>
      )}
    </Box>
  );
}

/** Eine Beschriftung-Wert-Liste (CLAUDE-design.md, „Stammdaten"; Vorlage `.stamm` Z. 100–102). */
function Stammdaten({
  testid,
  eintraege,
}: {
  readonly testid: string;
  readonly eintraege: readonly Stammeintrag[];
}) {
  return (
    <Box
      component="dl"
      data-testid={testid}
      sx={{
        display: 'grid',
        gridTemplateColumns: { xs: 'minmax(0, 1fr)', sm: 'auto minmax(0, 1fr)' },
        alignItems: 'center',
        gap: '10px 20px',
        margin: 0,
        fontSize: 13.5,
      }}
    >
      {eintraege.map((eintrag) => (
        <Fragment key={eintrag.name}>
          <Box
            component="dt"
            sx={(theme) => ({ color: theme.vars.palette.kupferwolke.textSchwach })}
          >
            {eintrag.name}
          </Box>
          <Box component="dd" sx={{ margin: 0, fontWeight: 500 }}>
            {eintrag.wert}
          </Box>
        </Fragment>
      ))}
    </Box>
  );
}

/** Ein Verweis auf die andere Seite eines Stornos: Nummer und Datum, und er fuehrt zu ihr. */
function Verweis({ verweis }: { readonly verweis: Rechnungsverweis }) {
  return (
    <Link
      component={RouterLink}
      to={`/rechnungen/${String(verweis.id)}`}
      underline="hover"
      sx={{ fontSize: 13.5, fontWeight: 500 }}
    >
      {`${verweis.nummer} vom ${tagWort(verweis.datum)}`}
    </Link>
  );
}

/**
 * Was ein Storno an der Rechnung hinterlaesst (#509, Kriterien 9 bis 11): an der stornierten
 * Rechnung der Verweis auf ihre Stornorechnung, an der Stornorechnung der auf ihren Ursprung, und
 * an beiden der Grund, wo einer festgehalten ist. Eine Rechnung ohne Storno hat keinen davon.
 */
function stornoEintraege(rechnung: Rechnung): readonly Stammeintrag[] {
  const eintraege: Stammeintrag[] = [];
  if (rechnung.stornorechnung !== null) {
    eintraege.push({
      name: 'Stornorechnung',
      wert: <Verweis verweis={rechnung.stornorechnung} />,
    });
  }
  if (rechnung.ursprung !== null) {
    eintraege.push({ name: 'Ursprungsrechnung', wert: <Verweis verweis={rechnung.ursprung} /> });
  }
  if (rechnung.stornoGrund !== null) {
    eintraege.push({ name: 'Grund des Stornos', wert: rechnung.stornoGrund });
  }
  return eintraege;
}

/**
 * Die Angaben des Kopfes: Firma, Angebot und Zustand — in beiden Zustaenden dieselben; nach einem
 * Storno dazu die Verweise und der Grund.
 */
function Angaben({ rechnung }: { readonly rechnung: Rechnung }) {
  return (
    <Stammdaten
      testid="rechnung-angaben"
      eintraege={[
        {
          name: 'Firma',
          wert: (
            <Link
              component={RouterLink}
              to={`/firmen/${String(rechnung.firmaId)}`}
              underline="hover"
              sx={{ fontSize: 13.5, fontWeight: 500 }}
            >
              {rechnung.firmaName}
            </Link>
          ),
        },
        {
          name: 'Angebot',
          wert: (
            <Link
              component={RouterLink}
              to={`/angebote/${String(rechnung.angebotId)}`}
              underline="hover"
              sx={{ fontSize: 13.5, fontWeight: 500 }}
            >
              {rechnung.angebotTitel ?? 'Zum Angebot'}
            </Link>
          ),
        },
        { name: 'Zustand', wert: <RechnungszustandChip zustand={rechnung.zustand} /> },
        ...stornoEintraege(rechnung),
      ]}
    />
  );
}

/**
 * Die Wahl der gestellten Rechnung als Eintrag (#542, Kriterium 9) und, nur mit Mehrwertsteuer, ihr
 * Steuersatz: Ohne Mehrwertsteuer weist die Rechnung keine Steuer aus, und ein Satz „0,00 %" stuende
 * neben dem Grund, der ihn schon erklaert.
 */
function steuerEintraege(rechnung: Rechnung): readonly Stammeintrag[] {
  if (rechnung.steuerbefreiung !== null) {
    return [
      {
        name: MEHRWERTSTEUER,
        wert: `Ohne Mehrwertsteuer — ${steuerbefreiungName(rechnung.steuerbefreiung)}`,
      },
    ];
  }
  return [
    { name: MEHRWERTSTEUER, wert: steuerbefreiungAuswahl(null) },
    { name: 'Steuersatz', wert: `${dezimal(rechnung.steuersatzInHundertsteln, ',')} %` },
  ];
}

/**
 * Die festgeschriebenen Angaben der gestellten Rechnung (Kriterium 14).
 *
 * Steuersatz und Zahlungsziel stehen hier und nicht am Entwurf: Beide gelten erst mit dem Stellen,
 * und bis dahin koennen die Einstellungen sie noch aendern.
 */
function Rechnungsangaben({ rechnung }: { readonly rechnung: Rechnung }) {
  return (
    <Stammdaten
      testid="rechnung-stammdaten"
      eintraege={[
        { name: 'Rechnungsdatum', wert: tagWort(rechnung.rechnungDatum) },
        { name: 'Leistungszeitraum', wert: rechnung.leistungszeitraum ?? KEIN_ZEITRAUM },
        ...steuerEintraege(rechnung),
        { name: 'Zahlungsziel', wert: zahlungszielWort(rechnung.zahlungszielTage) },
        ...zahlungEintraege(rechnung),
      ]}
    />
  );
}

/**
 * Faelligkeit und Zahlungsdatum als Eintraege (#507, Kriterien 7, 13, 15; Plan #587, E15): „Fällig
 * am", wo der Server eine Faelligkeit schickt, bei Ueberfaelligkeit mit Kennzeichen und „seit …
 * Tagen" daneben; „Bezahlt am" nur mit Datum. Gerechnet wird hier nichts — Faelligkeit,
 * Ueberfaelligkeit und die Zahl der Tage sagt der Server.
 */
function zahlungEintraege(rechnung: Rechnung): readonly Stammeintrag[] {
  const eintraege: Stammeintrag[] = [];
  if (rechnung.faelligAm !== null) {
    eintraege.push({
      name: 'Fällig am',
      wert: (
        <Faelligkeit
          faelligAm={rechnung.faelligAm}
          zustand={rechnung.zustand}
          tageUeberfaellig={rechnung.ueberfaellig ? rechnung.tageUeberfaellig : null}
        />
      ),
    });
  }
  if (rechnung.bezahltAm !== null) {
    eintraege.push({ name: 'Bezahlt am', wert: tagWort(rechnung.bezahltAm) });
  }
  return eintraege;
}

/**
 * Das Datum der Faelligkeit, bei Ueberfaelligkeit mit Kennzeichen und „seit … Tagen" —
 * `tageUeberfaellig` ist `null`, solange die Rechnung nicht ueberfaellig ist.
 */
function Faelligkeit({
  faelligAm,
  zustand,
  tageUeberfaellig,
}: {
  readonly faelligAm: string;
  readonly zustand: Rechnungszustand;
  readonly tageUeberfaellig: number | null;
}) {
  const datum = tagWort(faelligAm);
  if (tageUeberfaellig === null) {
    return <>{datum}</>;
  }
  return (
    <Box
      component="span"
      sx={{ display: 'inline-flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}
    >
      <span>{datum}</span>
      <RechnungszustandChip zustand={zustand} ueberfaellig />
      <Box
        component="span"
        sx={(theme) => ({ fontWeight: 400, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        {seitTagenWort(tageUeberfaellig)}
      </Box>
    </Box>
  );
}

/**
 * Eine Zeile der Positionstafel (Kriterien 4, 7, 8).
 *
 * <b>Gesteuert, nicht selbststaendig</b>, wie {@link Positionsmaske}: Der Zustand liegt in der
 * Seite, denn die Rechnung wird als Ganzes geschickt. Dass diese Komponente auf Modulebene steht
 * und nicht in der Seite, ist kein Stilfrage: Eine im Rumpf der Seite erklaerte Komponente ist bei
 * jedem Zeichnen ein neuer Typ, React baut die Zeile dann neu auf — und der Fokus faellt nach dem
 * ersten getippten Zeichen aus dem Feld.
 */
function Positionszeile({
  reihe,
  stelle,
  meldung,
  aendere,
}: {
  readonly reihe: Reihe;
  readonly stelle: number;
  /** Die Meldung an einem Feld: die eigene der Seite oder die des Servers. */
  readonly meldung: (feld: string) => string | undefined;
  readonly aendere: (stelle: number, neu: Maskenzeile) => void;
}) {
  const { zeile, mengeInHundertsteln } = reihe;
  const nummer = String(stelle + 1);
  const zuViel =
    mengeInHundertsteln === null
      ? 0
      : ueberschreitung(
          zeile.abgerechnetInHundertsteln,
          zeile.angebotenInHundertsteln,
          mengeInHundertsteln,
        );
  const bezeichnungMeldung = meldung(`positionen[${String(stelle)}].bezeichnung`);
  const mengeMeldung =
    mengeInHundertsteln === null ? MENGE_UNKLAR : meldung(`positionen[${String(stelle)}].menge`);
  return (
    <Box component="tr">
      <Box component="td" sx={{ minWidth: 220 }}>
        <TextField
          value={zeile.bezeichnung}
          onChange={(ereignis) => {
            aendere(stelle, { ...zeile, bezeichnung: ereignis.target.value });
          }}
          error={bezeichnungMeldung !== undefined}
          helperText={bezeichnungMeldung}
          fullWidth
          size="small"
          slotProps={{
            htmlInput: {
              'aria-label': `Leistung, Position ${nummer}`,
              maxLength: BEZEICHNUNG_LAENGE,
            },
          }}
        />
      </Box>
      <Box component="td">{EINHEIT_WORT[zeile.einheit]}</Box>
      <Zahlzelle>{euro(zeile.einzelpreisInCent)}</Zahlzelle>
      <Zahlzelle>{dezimal(zeile.angebotenInHundertsteln, ',')}</Zahlzelle>
      <Zahlzelle testid="zeile-abgerechnet">
        {dezimal(zeile.abgerechnetInHundertsteln, ',')}
      </Zahlzelle>
      <Zahlzelle testid="zeile-offen">{dezimal(zeile.offenInHundertsteln, ',')}</Zahlzelle>
      <Box component="td" sx={{ minWidth: 150 }}>
        <TextField
          value={zeile.menge}
          onChange={(ereignis) => {
            aendere(stelle, { ...zeile, menge: ereignis.target.value });
          }}
          error={mengeMeldung !== undefined}
          helperText={
            mengeMeldung ??
            (zuViel > 0 ? (
              <Ueberschreitungshinweis
                mengeInHundertsteln={zuViel}
                angebotPositionId={zeile.angebotPositionId}
              />
            ) : undefined)
          }
          size="small"
          slotProps={{
            htmlInput: {
              'aria-label': `Jetzt abrechnen, Position ${nummer}`,
              inputMode: 'decimal',
              className: ZAHLEN_KLASSE,
            },
          }}
        />
      </Box>
      <Zahlzelle testid={`zeile-betrag-${String(zeile.angebotPositionId)}`} stark>
        {mengeInHundertsteln === null
          ? '—'
          : euro(betrag(mengeInHundertsteln, zeile.einzelpreisInCent))}
      </Zahlzelle>
    </Box>
  );
}

/**
 * Die Rueckfrage vor einem folgenreichen Schritt: vor dem Stellen (Kriterium 13) und vor dem
 * Abschreiben (Issue #253).
 *
 * Ein <b>eigener Dialog</b> und nicht das `confirm` des Browsers, aus denselben Gruenden wie in
 * {@link AktionsMenue} (E8). Die bestaetigende Taste traegt die Rose-Toenung der folgenreichen
 * Aktion und nicht den Kupferverlauf: Die eine Kupfertaste der Ansicht steht in der Kopfkarte, und
 * eine zweite im Dialog machte aus einer Hauptaktion zwei.
 *
 * <b>Ein Dialog fuer beide Rueckfragen</b> und nicht zwei: Titel, Satz und Aufschrift der
 * bestaetigenden Taste kommen von aussen, der Rest ist derselbe. Zwei Abschriften derselben Gestalt
 * liefen beim naechsten Nachziehen der Vorlage auseinander.
 *
 * <b>Den Fokus gibt MUI selbst zurueck</b> — anders als dort braucht es kein `disableRestoreFocus`:
 * Die Taste, von der die Rueckfrage ausgeht, bleibt stehen, waehrend der Dialog offen ist.
 */
function Rueckfrage({
  titel,
  frage,
  onJa,
  onEnde,
}: {
  readonly titel: string;
  readonly frage: string;
  readonly onJa: () => void;
  readonly onEnde: () => void;
}) {
  const titelId = useId();
  return (
    <Dialog open onClose={onEnde} aria-labelledby={titelId}>
      <DialogTitle id={titelId}>{titel}</DialogTitle>
      <DialogContent>
        <DialogContentText>{frage}</DialogContentText>
      </DialogContent>
      <DialogActions sx={{ padding: '4px 24px 20px', gap: '10px' }}>
        <WeicheTaste onClick={onEnde}>Abbrechen</WeicheTaste>
        <Button
          type="button"
          onClick={() => {
            onEnde();
            onJa();
          }}
          sx={(theme) => ({
            borderRadius: `${RADIUS_RUND}px`,
            padding: TASTE_INNENABSTAND,
            color: theme.vars.palette.kupferwolke.toenung.rose.schrift,
            background: theme.vars.palette.kupferwolke.toenung.rose.flaeche,
            '&:hover': {
              background: theme.vars.palette.kupferwolke.toenung.rose.flaeche,
              transform: 'translateY(-1px)',
            },
            '&:active': { transform: 'none' },
          })}
        >
          {titel}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

/**
 * Der Satz der Rueckfrage vor dem Stellen — er nennt den Betrag, der auf der Rechnung unten steht:
 * den Bruttobetrag der Antwort, ohne Mehrwertsteuer den Nettobetrag als Gesamtbetrag (#542,
 * Kriterium 2; #556, Kriterium 3).
 */
function endbetrag(rechnung: Rechnung): number {
  return entwurfOhneMehrwertsteuer(rechnung, rechnung.steuerbefreiung)
    ? rechnung.nettoInCent
    : rechnung.bruttoInCent;
}

/** Der Satz der Rueckfrage vor dem Stellen. */
function stellfrage(betragInCent: number): string {
  return `Die Rechnung über ${euro(betragInCent)} geht so hinaus. Das lässt sich nicht zurücknehmen: Danach kann sie weder geändert noch gelöscht werden.`;
}

/**
 * Die Angaben, die der Server fuer den Beleg vermisst (Kriterium 13) — die gemeinsame Liste
 * ({@link Pflichtangaben}, Plan #578, E18) mit der Entscheidung dieser Seite.
 *
 * Am Entwurf scheitert das Stellen, an der gestellten Rechnung das Storno (#509, Kriterium 23).
 * Dort ist der Empfaenger festgeschrieben, und zu ergaenzen sind nur die eigenen Angaben — darum
 * geht die Firma nur beim Stellen mit.
 */
function RechnungPflichtangaben({
  felder,
  rechnung,
}: {
  readonly felder: FieldErrors;
  readonly rechnung: Rechnung;
}) {
  return istGestellt(rechnung.zustand) ? (
    <Pflichtangaben
      ueberschrift={PFLICHTANGABEN.stornieren}
      felder={felder}
      testId="rechnung-pflichtangaben"
    />
  ) : (
    <Pflichtangaben
      ueberschrift={PFLICHTANGABEN.stellen}
      felder={felder}
      firmaId={rechnung.firmaId}
      firmaName={rechnung.firmaName}
      testId="rechnung-pflichtangaben"
    />
  );
}

/**
 * Die Seite, je Rechnung neu aufgebaut.
 *
 * Die stornierte Rechnung und ihre Stornorechnung fuehren zueinander (#509, Kriterien 9 und 10),
 * und der Weg dorthin bleibt auf derselben Route. Ohne den Schluessel trueege die Ansicht der einen
 * Rechnung Meldungen, Rueckfragen und Eingaben der anderen hinueber.
 */
export default function RechnungPage() {
  const { rechnungId } = useParams();
  return <Rechnungsansicht key={rechnungId} />;
}

function Rechnungsansicht() {
  const { darfFachlichSchreiben } = useRechte();
  const { rechnungId } = useParams();
  const kennung = kennungAus(rechnungId);
  const navigate = useNavigate();
  const [stand, setzeStand] = useState<Stand>({ art: 'laedt' });
  const [texte, setzeTexte] = useState<Texte>(LEERE_TEXTE);
  const [zeilen, setzeZeilen] = useState<readonly Maskenzeile[]>([]);
  const [eigeneFehler, setzeEigeneFehler] = useState<FieldErrors>({});
  const [feldFehler, setzeFeldFehler] = useState<FieldErrors>({});
  const [fehler, setzeFehler] = useState<string | null>(null);
  const [fehlende, setzeFehlende] = useState<FieldErrors | null>(null);
  const [gespeichert, setzeGespeichert] = useState(false);
  const [laeuft, setzeLaeuft] = useState(false);
  // Seit dem letzten Lesen oder Speichern wurde getippt — dann geht vor dem Stellen ein PUT hinaus.
  const [ungespeichert, setzeUngespeichert] = useState(false);
  // Der Endbetrag, ueber den die Rueckfrage gerade fragt; `null`, solange sie nicht offen ist.
  const [frage, setzeFrage] = useState<number | null>(null);
  // Ob die Rueckfrage vor dem Abschreiben offen ist (Issue #253).
  const [abschreibfrage, setzeAbschreibfrage] = useState(false);
  // Ob die Rueckfrage vor dem Storno offen ist (#509, Kriterium 2).
  const [stornofrage, setzeStornofrage] = useState(false);
  // Ob der Dialog zum Zahlungsdatum offen ist (#507, Kriterium 11).
  const [zahlungsfrage, setzeZahlungsfrage] = useState(false);
  // Die Abweisung eines Schritts auf altem Stand, ungeprueft — die Konfliktmeldung liest sie selbst.
  const [abweisung, setzeAbweisung] = useState<unknown>(null);
  // Die eigenen Werte nach „Neu laden", bis „Verwerfen" gewaehlt wird (#411, Kriterium 3).
  const [eigene, setzeEigene] = useState<readonly EigeneEingabe[] | null>(null);
  // Die Zahlungserinnerungen der Rechnung; `null`, solange die Liste nicht zu lesen war (E12).
  const [erinnerungen, setzeErinnerungen] = useState<readonly Zahlungserinnerung[] | null>([]);
  // Die Rechnung, deren Liste der Erinnerungen fertig gelesen ist — mit Erfolg oder ohne.
  const [erinnerungenGelesenZu, setzeErinnerungenGelesenZu] = useState<number | null>(null);
  // Der Schluessel der laufenden Absicht; `null`, bis der naechste Klick einen bildet (E2).
  const [absicht, setzeAbsicht] = useState<string | null>(null);
  // Die eigenen Angaben, die der Zahlungserinnerung fehlen (E8).
  const [fehlendFuerErinnerung, setzeFehlendFuerErinnerung] = useState<FieldErrors | null>(null);
  useKopfPfad(
    [ZU_RECHNUNGEN],
    stand.art === 'daten' ? ueberschriftZu(stand.rechnung) : 'Rechnung',
  );

  useEffect(() => {
    if (kennung === null) {
      // Eine Kennung, die keine ist, geht gar nicht erst ans Netz (kennung.ts).
      setzeStand({ art: 'unbekannt' });
      return;
    }
    void rechnungLesen(kennung)
      .then((rechnung) => {
        setzeStand({ art: 'daten', rechnung });
        setzeTexte(alsTexte(rechnung));
        setzeZeilen(alsZeilen(rechnung));
      })
      .catch((ursache: unknown) => {
        setzeStand(nichtGefunden(ursache) ? { art: 'unbekannt' } : { art: 'ausfall' });
      });
  }, [kennung]);

  // Erinnerungen gibt es nur an einer gestellten Rechnung; der Entwurf fragt gar nicht erst.
  const gestellteId =
    stand.art === 'daten' && istGestellt(stand.rechnung.zustand) ? stand.rechnung.id : null;

  useEffect(() => {
    if (gestellteId === null) {
      return;
    }
    // Die Liste steht nicht in der Lesesicht der Rechnung (E4) und kommt darum auf eigenem Weg —
    // einmal je Rechnung; danach setzt das Erzeugen seinen Eintrag selbst ein (E12).
    void zahlungserinnerungen(gestellteId)
      .then(setzeErinnerungen)
      .catch(() => {
        setzeErinnerungen(null);
      })
      .finally(() => {
        setzeErinnerungenGelesenZu(gestellteId);
      });
  }, [gestellteId]);

  // Solange die Liste unterwegs ist, laesst sich nicht erzeugen: Ihre Antwort setzt die Liste als
  // Ganzes und ueberschriebe einen Eintrag, den das Erzeugen inzwischen eingesetzt hat.
  const erinnerungenUnterwegs = gestellteId !== null && erinnerungenGelesenZu !== gestellteId;

  const reihen = alsReihen(zeilen);

  /** Die Meldung an einem Feld: die eigene geht vor der des Servers. */
  const meldung = (feld: string) => meldungAm(eigeneFehler, feld) ?? meldungAm(feldFehler, feld);

  /** Eine Zeile aendern — die Liste ist Zustand, geschickt wird sie beim Speichern als Ganzes. */
  const aendere = (stelle: number, neu: Maskenzeile) => {
    setzeUngespeichert(true);
    setzeZeilen(zeilen.map((alt, index) => (index === stelle ? neu : alt)));
  };

  /** Eine Angabe des Kopfes aendern. */
  const aendereTexte = (neu: Texte) => {
    setzeUngespeichert(true);
    setzeTexte(neu);
  };

  /** Uebernimmt, was der Server zuletzt geschickt hat — Antwort auf Speichern und auf Stellen. */
  const uebernimm = (neu: Rechnung) => {
    setzeStand({ art: 'daten', rechnung: neu });
    setzeTexte(alsTexte(neu));
    setzeZeilen(alsZeilen(neu));
    setzeUngespeichert(false);
  };

  /** Speichert den Entwurf und gibt die Antwort heraus — `null`, wenn nichts hinausging. */
  const speichern = async (
    rechnung: Rechnung,
    gerechnet: Gerechnetes | null,
  ): Promise<Rechnung | null> => {
    setzeGespeichert(false);
    setzeFehler(null);
    setzeFehlende(null);
    setzeFeldFehler({});
    setzeAbweisung(null);
    const pruefung = eigenePruefung(texte, zeilen);
    setzeEigeneFehler(pruefung);
    if (Object.keys(pruefung).length > 0 || gerechnet === null) {
      // Was fehlt, steht am Feld beziehungsweise an der Zeile; hinaus geht nichts.
      return null;
    }
    setzeLaeuft(true);
    // Ein Ausgang am Ende und keiner im Rumpf: Ein `return` im `try` neben einem `finally` legt
    // einen zweiten Weg durch die Funktion an, den keine Probe erreichen kann.
    let gesichert: Rechnung | null = null;
    try {
      const neu = await rechnungAendern(rechnung.id, rechnung.version, {
        rechnungDatum: texte.rechnungDatum,
        leistungszeitraum: texte.leistungszeitraum.trim(),
        positionen: gerechnet.eingaben,
        steuerbefreiung: texte.steuerbefreiung,
      });
      uebernimm(neu);
      setzeGespeichert(true);
      gesichert = neu;
    } catch (ursache) {
      const felder = feldMeldungen(ursache);
      if (istBearbeitungskonflikt(ursache)) {
        // Die Eingaben bleiben stehen; den Weg weiter zeigt die Konfliktmeldung (Kriterium 3).
        abgewiesen(ursache, rechnung);
      } else if (Object.keys(felder).length > 0) {
        setzeFeldFehler(felder);
      } else {
        setzeFehler(AUSFALL_SPEICHERN);
      }
    } finally {
      setzeLaeuft(false);
    }
    return gesichert;
  };

  /**
   * Der Weg zur Rueckfrage: erst sichern, was noch nicht gesichert ist, dann fragen.
   *
   * Scheitert das Speichern, wird nicht gefragt — die Rechnung ginge sonst mit einem anderen Inhalt
   * hinaus, als der Mensch gerade liest. Gefragt wird ueber den Endbetrag der <b>Antwort</b>.
   */
  const stellenFragen = async (rechnung: Rechnung, gerechnet: Gerechnetes | null) => {
    if (ungespeichert) {
      const neu = await speichern(rechnung, gerechnet);
      if (neu === null) {
        return;
      }
      setzeFrage(endbetrag(neu));
      return;
    }
    setzeFrage(endbetrag(rechnung));
  };

  /**
   * Stellt die Rechnung auf dem Stand des gezeigten Entwurfs (Plan #415, E10); die Antwort traegt
   * die gestellte Rechnung mit ihrer Nummer.
   */
  const stellen = async (rechnung: Rechnung) => {
    setzeGespeichert(false);
    setzeFehler(null);
    setzeFehlende(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      uebernimm(await rechnungStellen(rechnung.id, rechnung.version));
    } catch (ursache) {
      const felder = feldMeldungen(ursache);
      if (istBearbeitungskonflikt(ursache)) {
        abgewiesen(ursache, rechnung);
      } else if (Object.keys(felder).length > 0) {
        setzeFehlende(felder);
      } else {
        setzeFehler(serverMeldung(ursache, AUSFALL_STELLEN));
      }
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * Stellt die gestellte Rechnung auf bezahlt, abgeschrieben oder zurueck auf gestellt (#253).
   *
   * Ein unzulaessiger Uebergang kommt als 409 mit der Meldung des Servers zurueck und erscheint als
   * Meldung ueber der Ansicht — die Seite bleibt stehen. Welcher Uebergang zulaessig ist, entscheidet
   * der Server; die Tasten zeigen nur, was im jeweiligen Zustand gemeint ist.
   */
  const umstellen = async (rechnung: Rechnung, ziel: Rechnungszustand) => {
    setzeFehler(null);
    setzeFehlendFuerErinnerung(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      uebernimm(await setzeRechnungszustand(rechnung.id, rechnung.version, ziel));
    } catch (ursache) {
      if (istBearbeitungskonflikt(ursache)) {
        abgewiesen(ursache, rechnung);
      } else {
        setzeFehler(serverMeldung(ursache, AUSFALL_ZUSTAND));
      }
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * Markiert die Rechnung mit dem Zahlungsdatum aus dem {@link Zahlungsdialog} als bezahlt (#507,
   * Kriterium 11; Plan #587, E14), auf dem gezeigten Stand. Eine Abweisung faengt die Seite nicht
   * ab: Der Dialog zeigt sie selbst und bleibt mit dem eingegebenen Datum offen (Kriterien 12, 18).
   */
  const bezahlen = async (rechnung: Rechnung, bezahltAm: string) => {
    const neu = await setzeRechnungszustand(rechnung.id, rechnung.version, 'BEZAHLT', bezahltAm);
    setzeFehler(null);
    setzeFehlendFuerErinnerung(null);
    setzeAbweisung(null);
    uebernimm(neu);
  };

  /** Uebernimmt die stornierte Rechnung aus der Antwort und raeumt alte Meldungen ab. */
  const storniert = (neu: Rechnung) => {
    setzeFehler(null);
    setzeFehlende(null);
    setzeFehlendFuerErinnerung(null);
    setzeAbweisung(null);
    uebernimm(neu);
  };

  /**
   * Nimmt die Abweisung des Stornos auf (#509, Kriterien 4, 21 und 23) — wie beim Stellen: ein
   * Bearbeitungskonflikt als {@link Konfliktmeldung}, fehlende Angaben als Liste, jede andere
   * Abweisung, etwa „Nummer schon vergeben", mit der Meldung des Servers. Die Rueckfrage bleibt
   * dabei offen und zeigt die Meldung selbst.
   */
  const stornoAbgewiesen = (ursache: unknown, rechnung: Rechnung) => {
    setzeFehler(null);
    setzeFehlende(null);
    setzeFehlendFuerErinnerung(null);
    setzeAbweisung(null);
    const felder = feldMeldungen(ursache);
    if (istBearbeitungskonflikt(ursache)) {
      abgewiesen(ursache, rechnung);
    } else if (Object.keys(felder).length > 0) {
      setzeFehlende(felder);
    } else {
      setzeFehler(serverMeldung(ursache, AUSFALL_STORNIEREN));
    }
  };

  /**
   * Nimmt die Abweisung eines Schritts auf.
   *
   * Ist die Rechnung inzwischen geloescht, gibt es nichts neu zu laden (#411, Kriterium 6): Die
   * eigenen Werte stehen sofort in {@link EigeneEingaben} zum Kopieren, und die Konfliktmeldung
   * fuehrt zur Uebersicht. Nur der Entwurf hat eine Maske und damit eigene Werte.
   */
  function abgewiesen(ursache: unknown, rechnung: Rechnung) {
    setzeAbweisung(ursache);
    if (konfliktAngaben(ursache)?.art === 'gelöscht' && !istGestellt(rechnung.zustand)) {
      setzeEigene(eigeneEingabenAus(texte, zeilen, rechnung.kleinunternehmer));
    }
  }

  /**
   * „Neu laden" nach einer Abweisung (#411, Kriterium 3; Plan #415, E12): der Stand des Servers
   * samt neuer Version in die Ansicht, die eigenen Werte daneben.
   *
   * Die eigenen Werte werden genommen, wie sie in diesem Augenblick in der Maske stehen — auch was
   * nach der Abweisung noch getippt wurde, soll nicht verloren gehen. Die gestellte Rechnung hat
   * keine Maske; dort gibt es keine eigenen Werte, die daneben stehen muessten.
   */
  const neuLaden = async (rechnung: Rechnung) => {
    const meine = istGestellt(rechnung.zustand)
      ? null
      : eigeneEingabenAus(texte, zeilen, rechnung.kleinunternehmer);
    setzeFehler(null);
    setzeLaeuft(true);
    try {
      uebernimm(await rechnungLesen(rechnung.id));
      setzeEigene(meine);
      setzeAbweisung(null);
      // Die Rueckfrage zum Storno gilt dem alten Stand; passt die Taste noch, waehlt man sie neu.
      setzeStornofrage(false);
      setzeEigeneFehler({});
      setzeFeldFehler({});
      setzeFehlende(null);
      setzeFehlendFuerErinnerung(null);
      setzeGespeichert(false);
    } catch {
      setzeFehler(AUSFALL_NEU_LADEN);
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * Erzeugt eine Zahlungserinnerung auf dem gezeigten Stand der Rechnung (#511, Kriterien 2, 8, 15,
   * 16; Plan #597, E2, E8, E12).
   *
   * Der Schluessel gehoert zur Absicht, nicht zum Klick: Scheitert die Anfrage, geht die Wiederholung
   * mit demselben hinaus — kam die erste doch an, legt der Server keine zweite ab. Erst nach dem
   * Erfolg ist die Absicht erledigt, und der naechste Klick bildet einen neuen. Der Eintrag der
   * Antwort kommt vorn in die Karte, bei einer schon abgelegten Erinnerung (200) nur, wenn sie dort
   * noch fehlt. War die Liste beim Oeffnen nicht zu lesen, liest die Seite sie nach dem Erzeugen neu,
   * statt eine Karte mit nur dem neuen Eintrag zu zeigen.
   */
  const erinnern = async (rechnung: Rechnung) => {
    const schluessel = absicht ?? crypto.randomUUID();
    setzeAbsicht(schluessel);
    setzeFehler(null);
    setzeFehlendFuerErinnerung(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      const { erinnerung } = await zahlungserinnerungErzeugen(rechnung.id, rechnung.version, schluessel);
      setzeAbsicht(null);
      if (erinnerungen === null) {
        // Die Liste war nicht zu lesen; der neue Eintrag allein gaebe eine vollstaendige Karte vor.
        setzeErinnerungen(await zahlungserinnerungen(rechnung.id).catch(() => null));
      } else if (!erinnerungen.some((eintrag) => eintrag.id === erinnerung.id)) {
        setzeErinnerungen([erinnerung, ...erinnerungen]);
      }
    } catch (ursache) {
      const felder = feldMeldungen(ursache);
      if (istBearbeitungskonflikt(ursache)) {
        abgewiesen(ursache, rechnung);
      } else if (Object.keys(felder).length > 0) {
        setzeFehlendFuerErinnerung(felder);
      } else {
        setzeFehler(serverMeldung(ursache, AUSFALL_ERINNERN));
      }
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * Loescht den Entwurf auf dem Stand der Ansicht (#411, Kriterium 6; Plan #415, E17).
   *
   * Hat inzwischen jemand anderes geaendert oder geloescht, bleibt die Seite stehen, und die
   * {@link Konfliktmeldung} sagt, was geschehen ist.
   */
  const loeschen = async (rechnung: Rechnung) => {
    setzeFehler(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      await rechnungLoeschen(rechnung.id, rechnung.version);
      navigate(UEBERSICHT);
    } catch (ursache) {
      if (istBearbeitungskonflikt(ursache)) {
        abgewiesen(ursache, rechnung);
      } else {
        setzeFehler(AUSFALL_LOESCHEN);
      }
      setzeLaeuft(false);
    }
  };

  /**
   * Die Aktionen des Entwurfs: „Rechnung stellen" als die eine Kupfertaste, „Speichern" weich
   * daneben, das Loeschen im ⋯-Menue.
   */
  function aktionenZu(rechnung: Rechnung, gerechnet: Gerechnetes | null): ReactNode {
    const kannStellen = abrechenbar(reihen);
    return (
      <Box
        data-testid="rechnung-aktionen"
        sx={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}
      >
        {kannStellen ? null : (
          <Typography
            data-testid="stellen-grund"
            sx={(theme) => ({
              fontSize: 12.5,
              maxWidth: 260,
              color: theme.vars.palette.kupferwolke.textSchwach,
            })}
          >
            {OHNE_MENGE}
          </Typography>
        )}
        <AktionsMenue
          name="Aktionen für diese Rechnung"
          objekt={ueberschriftZu(rechnung)}
          eintraege={[
            {
              titel: 'Entwurf löschen',
              symbol: <IconTrash size={SYMBOL_TASTE} stroke={1.8} />,
              rueckfrage: LOESCHEN_FRAGE,
              onAuswahl: () => {
                void loeschen(rechnung);
              },
            },
          ]}
        />
        <WeicheTaste
          onClick={() => {
            void speichern(rechnung, gerechnet);
          }}
          disabled={laeuft}
          symbol={<IconDeviceFloppy size={SYMBOL_TASTE} stroke={1.8} />}
        >
          Speichern
        </WeicheTaste>
        <KupferTaste
          onClick={() => {
            void stellenFragen(rechnung, gerechnet);
          }}
          disabled={laeuft || !kannStellen}
          symbol={<IconFileInvoice size={SYMBOL_TASTE} stroke={1.8} />}
        >
          {STELLEN}
        </KupferTaste>
      </Box>
    );
  }

  /** Die Tasten, die den Zustand einer gestellten Rechnung wechseln — ohne Schreibrecht keine. */
  function zustandstasten(rechnung: Rechnung): ReactNode {
    if (!darfFachlichSchreiben) {
      return null;
    }
    if (rechnung.zustand === 'STORNIERT' || rechnung.zustand === 'STORNORECHNUNG') {
      // Ein Storno laesst sich nicht zuruecknehmen, und eine Stornorechnung hat keinen Ausgang
      // (#509, Kriterien 9 und 10).
      return null;
    }
    if (rechnung.zustand === 'GESTELLT') {
      return (
        <>
          <AktionsMenue
            name="Aktionen für diese Rechnung"
            objekt={ueberschriftZu(rechnung)}
            eintraege={[
              {
                titel: STORNIEREN,
                symbol: <IconBan size={SYMBOL_TASTE} stroke={1.8} />,
                folgenreich: true,
                onAuswahl: () => {
                  setzeStornofrage(true);
                },
              },
            ]}
          />
          <WeicheTaste
            onClick={() => {
              // Alte Meldungen gelten dem Schritt davor; was jetzt schiefgeht, sagt der Dialog.
              setzeFehler(null);
              setzeAbweisung(null);
              setzeZahlungsfrage(true);
            }}
            disabled={laeuft}
            symbol={<IconCircleCheck size={SYMBOL_TASTE} stroke={1.8} />}
          >
            {BEZAHLT}
          </WeicheTaste>
          <WeicheTaste
            onClick={() => {
              setzeAbschreibfrage(true);
            }}
            disabled={laeuft}
            symbol={<IconCircleX size={SYMBOL_TASTE} stroke={1.8} />}
          >
            {ABSCHREIBEN}
          </WeicheTaste>
        </>
      );
    }
    return (
      <WeicheTaste
        onClick={() => {
          void umstellen(rechnung, 'GESTELLT');
        }}
        disabled={laeuft}
        symbol={<IconRotate2 size={SYMBOL_TASTE} stroke={1.8} />}
      >
        {ZURUECK}
      </WeicheTaste>
    );
  }

  /**
   * Die Aktionen der gestellten Rechnung: „Herunterladen" als die eine Kupfertaste, der Ausgang der
   * Forderung weich daneben (Issue #253).
   *
   * Welche Tasten dastehen, haengt am Zustand: Eine gestellte Rechnung bietet die beiden Ausgaenge
   * an, eine bezahlte oder abgeschriebene den Weg zurueck. Zwischen den Ausgaengen geht es nicht
   * unmittelbar — das waere eine vierte Kante, die der Server nicht kennt.
   *
   * „Abschreiben" fragt vorher nach, „Als bezahlt markieren" nicht: Das eine sagt, dass Geld nicht
   * mehr kommt, das andere, dass es da ist, und beide sind zurueckzunehmen. Die Rueckfrage steht am
   * folgenreicheren der beiden (CLAUDE-design.md, „Tasten").
   */
  function belegaktionen(rechnung: Rechnung): ReactNode {
    return (
      <Box
        data-testid="rechnung-aktionen"
        sx={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}
      >
        {zustandstasten(rechnung)}
        {rechnung.ueberfaellig && darfFachlichSchreiben ? (
          <WeicheTaste
            onClick={() => {
              void erinnern(rechnung);
            }}
            disabled={laeuft || erinnerungenUnterwegs}
            symbol={<IconBellRinging size={SYMBOL_TASTE} stroke={1.8} />}
          >
            {ERINNERN}
          </WeicheTaste>
        ) : null}
        <Button component="a" href={rechnungDokumentPfad(rechnung.id)} download sx={kupferSx}>
          <TastenSymbol>
            <IconDownload size={SYMBOL_TASTE} stroke={1.8} />
          </TastenSymbol>
          Herunterladen
        </Button>
      </Box>
    );
  }

  /** Die Maske des Entwurfs: Angaben samt Auswahl „Mehrwertsteuer", Positionstafel und Summen. */
  function entwurfZu(rechnung: Rechnung, gerechnet: Gerechnetes | null): ReactNode {
    const summen = gerechnet?.summen ?? null;
    const wert = (cent: number | undefined) => (cent === undefined ? '—' : euro(cent));
    return (
      <>
        <Karte titel="Angaben zur Rechnung">
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
            {gespeichert ? (
              <Typography
                role="status"
                sx={(theme) => ({
                  fontSize: 12.5,
                  color: theme.vars.palette.kupferwolke.toenung.salbei.schrift,
                })}
              >
                {GESPEICHERT}
              </Typography>
            ) : null}
            <TextField
              label="Rechnungsdatum"
              type="date"
              value={texte.rechnungDatum}
              onChange={(ereignis) => {
                aendereTexte({ ...texte, rechnungDatum: ereignis.target.value });
              }}
              error={meldung('rechnungDatum') !== undefined}
              helperText={meldung('rechnungDatum')}
              required
              fullWidth
              // Ein `date`-Feld zeigt immer seine Maske, also darf die Beschriftung nie im Feld
              // liegen.
              slotProps={{ inputLabel: { shrink: true } }}
            />
            <TextField
              label="Leistungszeitraum"
              value={texte.leistungszeitraum}
              onChange={(ereignis) => {
                aendereTexte({ ...texte, leistungszeitraum: ereignis.target.value });
              }}
              error={meldung('leistungszeitraum') !== undefined}
              helperText={meldung('leistungszeitraum')}
              required
              fullWidth
              slotProps={{ htmlInput: { maxLength: ZEITRAUM_LAENGE } }}
            />
            {rechnung.kleinunternehmer ? (
              // Statt der Auswahl der Satz nach § 19 UStG; die gespeicherte Wahl bleibt in `texte`
              // und geht beim Speichern unveraendert mit (Plan #608, E5).
              <Typography data-testid="rechnung-kleinunternehmer" sx={{ fontSize: 13.5 }}>
                {SATZ_KLEINUNTERNEHMER}
              </Typography>
            ) : (
              <TextField
                select
                label={MEHRWERTSTEUER}
                value={texte.steuerbefreiung ?? MIT_MEHRWERTSTEUER}
                onChange={(ereignis) => {
                  aendereTexte({
                    ...texte,
                    steuerbefreiung: alsSteuerbefreiung(ereignis.target.value),
                  });
                }}
                // Ohne Schreibrecht sichtbar, aber gesperrt (Kriterium 13, E14).
                disabled={!darfFachlichSchreiben}
                fullWidth
                slotProps={{ select: { native: true }, inputLabel: { shrink: true } }}
              >
                {MEHRWERTSTEUER_AUSWAHL.map((eintrag) => (
                  <option
                    key={eintrag.grund ?? MIT_MEHRWERTSTEUER}
                    value={eintrag.grund ?? MIT_MEHRWERTSTEUER}
                  >
                    {eintrag.wort}
                  </option>
                ))}
              </TextField>
            )}
          </Box>
        </Karte>
        <Karte titel="Positionen" anzahl={zeilen.length}>
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            <Tafel beschriftung="Positionen" spalten={SPALTEN}>
              {reihen.map((reihe, stelle) => (
                // Die Kennung der Angebotsposition ist der Schluessel: Sie bleibt ueber ein
                // Speichern hinweg dieselbe, und die Reihenfolge der Liste ist die des Angebots.
                <Positionszeile
                  key={reihe.zeile.angebotPositionId}
                  reihe={reihe}
                  stelle={stelle}
                  meldung={meldung}
                  aendere={aendere}
                />
              ))}
            </Tafel>
            <Summen
              satzInHundertsteln={maskensatz(rechnung, texte.steuerbefreiung)}
              ohneMehrwertsteuer={entwurfOhneMehrwertsteuer(rechnung, texte.steuerbefreiung)}
              netto={wert(summen?.nettoInCent)}
              steuer={wert(summen?.steuerInCent)}
              brutto={wert(summen?.bruttoInCent)}
            />
          </Box>
        </Karte>
      </>
    );
  }

  if (stand.art === 'laedt') {
    return <Bereitschaftsrahmen laedt={LAEDT} />;
  }

  if (stand.art !== 'daten') {
    return <Bereitschaftsrahmen fehler={stand.art === 'unbekannt' ? NICHT_GEFUNDEN : AUSFALL} />;
  }

  /** Der Rahmen der Ansicht: der Abstand zwischen den Karten der Buehne. */
  const spalten = { display: 'flex', flexDirection: 'column', gap: ABSTAND_BUEHNE } as const;

  const { rechnung } = stand;

  /** Die Abweisung und die eigenen Werte ueber der Ansicht — im Entwurf wie am Beleg. */
  const gleichzeitig = (
    <>
      <Konfliktmeldung
        ursache={abweisung}
        onNeuLaden={() => {
          void neuLaden(rechnung);
        }}
        uebersicht={UEBERSICHT}
      />
      {eigene === null ? null : (
        <EigeneEingaben
          werte={eigene}
          onVerwerfen={() => {
            setzeEigene(null);
          }}
        />
      )}
    </>
  );

  // Die Leseansicht gilt fuer jeden gestellten Zustand: Bezahlt und Abgeschrieben sind gestellte
  // Rechnungen und zeigen denselben Beleg (Issue #253).
  if (istGestellt(rechnung.zustand)) {
    const belegte = belegzeilen(rechnung);
    // Am Beleg kommen die Meldungen vom Ausgang der Forderung und vom Storno. Solange die
    // Rueckfrage zum Storno offen ist, stehen sie in ihr — die Seite dahinter ist dann verborgen.
    const meldungen = (
      <>
        {fehler === null ? null : <Alert severity="error">{fehler}</Alert>}
        {gleichzeitig}
        {fehlende === null ? null : <RechnungPflichtangaben felder={fehlende} rechnung={rechnung} />}
        {fehlendFuerErinnerung === null ? null : (
          // Ohne Firma: Der Empfaenger ist festgeschrieben, zu ergaenzen sind nur die eigenen
          // Angaben (E8).
          <Pflichtangaben
            ueberschrift={PFLICHTANGABEN_ERINNERUNG}
            felder={fehlendFuerErinnerung}
            testId="erinnerung-pflichtangaben"
          />
        )}
      </>
    );
    return (
      <Box sx={spalten}>
        {stornofrage ? null : meldungen}
        <Karte
          titel={ueberschriftZu(rechnung)}
          titelEbene={1}
          werkzeug={belegaktionen(rechnung)}
        >
          <Angaben rechnung={rechnung} />
        </Karte>
        {erinnerungen === null ? (
          <Alert severity="error">{AUSFALL_ERINNERUNGEN}</Alert>
        ) : (
          <Zahlungserinnerungen rechnungId={rechnung.id} erinnerungen={erinnerungen} />
        )}
        <Karte titel="Angaben zur Rechnung">
          <Rechnungsangaben rechnung={rechnung} />
        </Karte>
        <Karte titel="Positionen" anzahl={belegte.length}>
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            <Tafel beschriftung="Positionen" spalten={SPALTEN_BELEG}>
              {belegte.map((zeile) => (
                <Box component="tr" key={zeile.angebotPositionId}>
                  <Zahlzelle>{dezimal(zeile.mengeInHundertsteln, ',')}</Zahlzelle>
                  <Box component="td">{EINHEIT_WORT[zeile.einheit]}</Box>
                  <Box component="td" sx={{ minWidth: 220 }}>
                    {zeile.bezeichnung}
                  </Box>
                  <Zahlzelle>{euro(zeile.einzelpreisInCent)}</Zahlzelle>
                  <Zahlzelle testid={`zeile-betrag-${String(zeile.angebotPositionId)}`} stark>
                    {euro(betrag(zeile.mengeInHundertsteln, zeile.einzelpreisInCent))}
                  </Zahlzelle>
                </Box>
              ))}
            </Tafel>
            <Summen
              satzInHundertsteln={rechnung.steuersatzInHundertsteln}
              ohneMehrwertsteuer={rechnung.steuerbefreiung !== null}
              netto={euro(rechnung.nettoInCent)}
              steuer={euro(rechnung.steuerInCent)}
              brutto={euro(rechnung.bruttoInCent)}
            />
          </Box>
        </Karte>
        {abschreibfrage ? (
          <Rueckfrage
            titel={ABSCHREIBEN}
            frage={ABSCHREIBEN_FRAGE}
            onJa={() => {
              void umstellen(rechnung, 'ABGESCHRIEBEN');
            }}
            onEnde={() => {
              setzeAbschreibfrage(false);
            }}
          />
        ) : null}
        {zahlungsfrage ? (
          <Zahlungsdialog
            bezeichnung={ueberschriftZu(rechnung)}
            bestaetigen={(bezahltAm) => bezahlen(rechnung, bezahltAm)}
            onNeuLaden={() => {
              void neuLaden(rechnung);
            }}
            uebersicht={UEBERSICHT}
            onEnde={() => {
              setzeZahlungsfrage(false);
            }}
          />
        ) : null}
        {stornofrage ? (
          <RechnungStornodialog
            rechnung={rechnung}
            bezeichnung={ueberschriftZu(rechnung)}
            onStorniert={storniert}
            onAbgewiesen={(ursache) => {
              stornoAbgewiesen(ursache, rechnung);
            }}
            onEnde={() => {
              setzeStornofrage(false);
            }}
          >
            {meldungen}
          </RechnungStornodialog>
        ) : null}
      </Box>
    );
  }

  const gerechnet = gerechnetesAus(reihen, maskensatz(rechnung, texte.steuerbefreiung));
  return (
    <Box sx={spalten}>
      {fehler === null ? null : <Alert severity="error">{fehler}</Alert>}
      {gleichzeitig}
      {fehlende === null ? null : <RechnungPflichtangaben felder={fehlende} rechnung={rechnung} />}
      <Karte
        titel={ueberschriftZu(rechnung)}
        titelEbene={1}
        werkzeug={darfFachlichSchreiben ? aktionenZu(rechnung, gerechnet) : undefined}
      >
        <Angaben rechnung={rechnung} />
      </Karte>
      {entwurfZu(rechnung, gerechnet)}
      {frage === null ? null : (
        <Rueckfrage
          titel={STELLEN}
          frage={stellfrage(frage)}
          onJa={() => {
            void stellen(rechnung);
          }}
          onEnde={() => {
            setzeFrage(null);
          }}
        />
      )}
    </Box>
  );
}
