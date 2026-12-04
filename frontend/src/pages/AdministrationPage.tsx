import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import FormControlLabel from '@mui/material/FormControlLabel';
import Switch from '@mui/material/Switch';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { useEffect, useState } from 'react';
import type { FormEvent, ReactNode } from 'react';

import {
  angebotseinstellungenLesen,
  angebotseinstellungenPflegen,
} from '../api/angebotseinstellungen';
import type { Angebotseinstellungen } from '../api/angebotseinstellungen';
import type { FieldErrors } from '../api/client';
import {
  rechnungseinstellungenLesen,
  rechnungseinstellungenPflegen,
} from '../api/rechnungseinstellungen';
import type { Rechnungseinstellungen } from '../api/rechnungseinstellungen';
import type { EigeneEingabe } from '../components/EigeneEingaben';
import Karte from '../components/Karte';
import Maskenformular from '../components/Maskenformular';
import { useKopfPfad } from '../components/KopfPfad';
import type { PfadVerweis } from '../components/KopfPfad';
import { useRechte } from '../auth/rechte';
import KupferTaste from '../components/KupferTaste';
import WeicheTaste from '../components/WeicheTaste';
import { meldungAm } from '../lib/feldmeldung';
import { dezimal, hundertstel } from '../lib/geld';
import { istGueltigesMuster, rechnungsnummer } from '../lib/nummernmuster';
import { speicherabweisung } from '../lib/speicherabweisung';
import { ABSTAND_BUEHNE } from '../theme';

/**
 * Die Seite „Administration" unter `/administration` mit ihren Bereichen „Rechnung" (#159,
 * Kriterien 1 bis 11; Plan #161, E7) und „Angebot" (#504, Kriterien 16 bis 18; Plan #578, E19).
 * Jeder Bereich ist eine eigene Karte mit eigenem Formular; was unten zum Formular steht, gilt fuer
 * beide.
 *
 * **Ein Formular, keine Leseansicht mit Bearbeiten-Schritt** — derselbe Bau wie
 * {@link EigeneAngabenMaske}: Es gibt genau einen Satz Einstellungen, und die eine Zeile gibt es
 * von der Migration an. Geladen, geaendert, fortgeschrieben; kein Anlegen, kein Loeschen.
 *
 * Die `h1` traegt die **Seite** und nicht die Karte: Unter „Administration" wird es mehr als einen
 * Bereich geben, und „Rechnung" ist einer davon. Eine Karte mit `titelEbene={1}` haette den
 * ersten Bereich zur ganzen Seite erklaert, und der zweite stuende dann auf derselben Ebene wie
 * die Ansicht.
 *
 * **Die Werte stehen als Zeichenketten im Zustand**, nicht als Zahlen. Wer „19," getippt hat, ist
 * mitten in einer Eingabe und nicht bei einem ungueltigen Wert; eine Umwandlung bei jedem
 * Tastendruck naehme ihm das Komma wieder weg. Gerechnet wird erst beim Absenden — und fuer die
 * Vorschau, die dabei auch scheitern darf.
 *
 * **Die Vorpruefung nimmt dem Server nichts ab.** Sie haelt nur zurueck, was er ohnehin abwiese,
 * damit die Meldung sofort am Feld steht (#159, Kriterium 10); entschieden wird im Backend
 * (`RechnungseinstellungenRequest`), und seine Feldmeldungen erscheinen an denselben Feldern.
 *
 * Die Regeln selbst sind geliehen und nicht abgeschrieben: das Muster aus `lib/nummernmuster.ts`,
 * die Dezimalzahl aus `lib/geld.ts`. Eine zweite Regel fuer Komma-Zahlen liefe beim ersten
 * Nachziehen auseinander.
 *
 * „Abbrechen" ist hier ein **Schalter, kein Weg**: Ueber „Administration" liegt keine Ebene, auf
 * die es fuehren koennte. Es nimmt die Aenderungen stattdessen auf den gespeicherten Stand zurueck.
 *
 * Ohne das Recht, die Einstellungen zu aendern, stehen die Werte ohne „Speichern" und „Abbrechen"
 * da — ReadOnly liest sie nur (Kriterium 10 von #409, Plan #414, A10).
 *
 * **Speichern legt den Stand vor** (#411, Kriterien 1 bis 3; Plan #415, E2, E12): die Version des
 * zuletzt gelesenen oder gespeicherten Stands. Hat inzwischen jemand anderes gespeichert, sagt
 * {@link Konfliktmeldung}, wer wann; die eigenen Eingaben bleiben im Formular. „Neu laden" holt den
 * Stand des Servers und stellt die eigenen Werte daneben in {@link EigeneEingaben}, bis
 * „Verwerfen" gewaehlt wird. Die Einstellungen werden nie geloescht; der Weg zur Uebersicht fuehrt
 * darum hierher zurueck.
 *
 * **Der Schalter „Kleinunternehmer nach § 19 UStG"** steht direkt beim Mehrwertsteuersatz (#556,
 * Kriterien 1 und 2; Plan #608, E16, E17). Ist er eingeschaltet — auch ungespeichert —, ruht der
 * Satz: Das Feld ist gesperrt, zeigt den zuletzt gespeicherten Wert und geht beim Speichern
 * unveraendert mit. Ein ungespeichert geaenderter Satz springt beim Einschalten darum auf den
 * gespeicherten zurueck, und seine Feldmeldung verschwindet; sonst stuende ein ungueltiger Wert in
 * einem Feld, das niemand mehr korrigieren kann. Bedienen kann den Schalter nur, wer speichern darf.
 */

const AUSFALL_LESEN =
  'Die Einstellungen zur Rechnung sind gerade nicht zu erreichen. Bitte später erneut versuchen.';
const AUSFALL_SPEICHERN =
  'Die Einstellungen wurden nicht gespeichert. Bitte später erneut versuchen.';
const GESPEICHERT = 'Die Einstellungen sind gespeichert.';
const AUSFALL_NEU_LADEN =
  'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte später erneut versuchen.';

/** Wohin die Konfliktmeldung fuehrt, wenn es nichts neu zu laden gibt — hierher. */
const UEBERSICHT = '/administration';

/** Die Beschriftungen der fuenf Felder — an der Maske und unter „Deine Eingaben" dieselben. */
const BESCHRIFTUNG = {
  nummerMuster: 'Muster der Rechnungsnummer',
  naechsteNummer: 'Nächste laufende Nummer',
  steuersatz: 'Mehrwertsteuersatz in Prozent',
  zahlungszielTage: 'Zahlungsziel in Tagen',
  kleinunternehmer: 'Kleinunternehmer nach § 19 UStG',
} as const;

/** Was das gesperrte Feld des Steuersatzes erklaert (Plan #608, E17). */
const HILFE_STEUER_RUHT = 'Ruht, solange der Schalter eingeschaltet ist.';

const HILFE_MUSTER =
  'Platzhalter: {NNNN} für die laufende Nummer — die Zahl der N ist die Mindestbreite —, ' +
  '{JJJJ} für das vierstellige und {JJ} für das zweistellige Jahr. ' +
  'Beispiel: {NNNN}-{JJJJ} ergibt 0003-2026.';

const OHNE_VORSCHAU = 'Keine Vorschau: Muster oder nächste Nummer sind nicht gültig.';

const MUSTER_FEHLT =
  'Das Muster braucht genau einen Platzhalter für die laufende Nummer, höchstens einen für das ' +
  'Jahr und sonst nur Buchstaben, Ziffern und die Zeichen - _ / . — höchstens 50 Zeichen.';
const NUMMER_FEHLT = 'Die nächste Nummer ist eine ganze Zahl ab 1.';
const STEUER_FEHLT =
  'Der Steuersatz ist eine Zahl von 0 bis 100 mit höchstens zwei Nachkommastellen.';
const ZIEL_FEHLT = 'Das Zahlungsziel ist eine ganze Zahl von Tagen ab 0.';

/** Hundert Prozent in Hundertstel-Prozent — die obere Grenze des Steuersatzes. */
const STEUER_MAX = 10_000;

/** Eine ganze Zahl ohne Vorzeichen; alles andere ist keine. */
const GANZE_ZAHL = /^\d+$/u;

/** Die vier Felder der Karte als Zeichenkette — so, wie sie im Feld stehen — und der Schalter. */
interface Werte {
  readonly nummerMuster: string;
  readonly naechsteNummer: string;
  readonly steuersatz: string;
  readonly zahlungszielTage: string;
  readonly kleinunternehmer: boolean;
}

/** Die Felder, die als Zeichenkette im Zustand stehen. */
type Textfeld = Exclude<keyof Werte, 'kleinunternehmer'>;

/** Der Stand vor dem Laden. Er wird nie angezeigt: Erst mit `bereit` steht das Formular. */
const LEERE_WERTE: Werte = {
  nummerMuster: '',
  naechsteNummer: '',
  steuersatz: '',
  zahlungszielTage: '',
  kleinunternehmer: false,
};

/** Was die Seite gerade weiss. */
type Stand = 'laedt' | 'bereit' | 'ausfall';

/** Die Antwort der Schnittstelle als Feldwerte. */
function alsWerte(einstellungen: Rechnungseinstellungen): Werte {
  return {
    nummerMuster: einstellungen.nummerMuster,
    naechsteNummer: String(einstellungen.naechsteNummer),
    // Mit Komma, weil das Feld deutsch gelesen wird; der Punkt entsteht erst an der Systemgrenze.
    steuersatz: dezimal(einstellungen.steuersatzInHundertsteln, ','),
    zahlungszielTage: String(einstellungen.zahlungszielTage),
    kleinunternehmer: einstellungen.kleinunternehmer,
  };
}

/** Was gerade in der Maske steht, als eigene Eingaben zum Kopieren (#411, Kriterium 3). */
function eigeneEingabenAus(werte: Werte): readonly EigeneEingabe[] {
  return [
    { bezeichnung: BESCHRIFTUNG.nummerMuster, wert: werte.nummerMuster },
    { bezeichnung: BESCHRIFTUNG.naechsteNummer, wert: werte.naechsteNummer },
    { bezeichnung: BESCHRIFTUNG.steuersatz, wert: werte.steuersatz },
    { bezeichnung: BESCHRIFTUNG.zahlungszielTage, wert: werte.zahlungszielTage },
    { bezeichnung: BESCHRIFTUNG.kleinunternehmer, wert: werte.kleinunternehmer ? 'ein' : 'aus' },
  ];
}

/** Die Meldungen ohne die am Steuersatz — das Einschalten des Schalters raeumt sie weg (E17). */
function ohneSteuermeldung(fehler: FieldErrors): FieldErrors {
  return Object.fromEntries(Object.entries(fehler).filter(([feld]) => feld !== 'steuersatz'));
}

/** Eine ganze Zahl aus einem Feld — `null`, wenn dort keine steht. */
function ganzeZahl(wert: string): number | null {
  const sauber = wert.trim();
  return GANZE_ZAHL.test(sauber) ? Number(sauber) : null;
}

/**
 * Das Ergebnis der Vorpruefung: entweder die vier Werte in ihrer Einheit oder die Meldungen.
 *
 * Zwei Faelle statt eines Wertes mit `null`-Feldern: So gibt es keine Stelle, an der ein gepruefter
 * Wert noch einmal ausgepackt werden muesste — und kein `!`, das die Pruefung wieder aufgaebe.
 */
type Pruefung =
  | { readonly art: 'gueltig'; readonly einstellungen: Rechnungseinstellungen }
  | { readonly art: 'fehler'; readonly fehler: FieldErrors };

/** Prueft alle vier Felder auf einmal — der Benutzer soll nicht Feld fuer Feld erfahren, was fehlt. */
function pruefe(werte: Werte): Pruefung {
  const fehler: Record<string, readonly string[]> = {};
  const nummer = ganzeZahl(werte.naechsteNummer);
  const steuer = hundertstel(werte.steuersatz);
  const ziel = ganzeZahl(werte.zahlungszielTage);
  if (!istGueltigesMuster(werte.nummerMuster)) {
    fehler.nummerMuster = [MUSTER_FEHLT];
  }
  if (nummer === null || nummer < 1) {
    fehler.naechsteNummer = [NUMMER_FEHLT];
  }
  if (steuer === null || steuer > STEUER_MAX) {
    fehler.steuersatz = [STEUER_FEHLT];
  }
  if (ziel === null) {
    fehler.zahlungszielTage = [ZIEL_FEHLT];
  }
  if (nummer === null || steuer === null || ziel === null || Object.keys(fehler).length > 0) {
    return { art: 'fehler', fehler };
  }
  return {
    art: 'gueltig',
    einstellungen: {
      nummerMuster: werte.nummerMuster,
      naechsteNummer: nummer,
      steuersatzInHundertsteln: steuer,
      zahlungszielTage: ziel,
      kleinunternehmer: werte.kleinunternehmer,
    },
  };
}

/**
 * Die naechste Rechnungsnummer, wie sie mit diesen Eingaben lauten wuerde — `null`, wenn sich aus
 * ihnen keine bilden laesst.
 *
 * Gerechnet wird mit dem **heutigen** Jahr: Die Vorschau nimmt den heutigen Tag als Rechnungsdatum
 * an (#159, Kriterium 6).
 */
function vorschauZu(muster: string, nummerText: string, jahr: number): string | null {
  const nummer = ganzeZahl(nummerText);
  if (nummer === null || nummer < 1) {
    return null;
  }
  return rechnungsnummer(muster, nummer, jahr);
}

/** „Administration" ist die oberste Stufe ihres Bereichs — kein Weg fuehrt darueber hinaus. */
const KEIN_WEG: readonly PfadVerweis[] = [];

const TITEL = 'Administration';

/** Was die Karte zeigt, solange das Formular nicht bereitsteht: Ladehinweis oder Meldung. */
function nichtBereit(stand: Exclude<Stand, 'bereit'>, ausfall: string): ReactNode {
  if (stand === 'laedt') {
    return (
      <Typography
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        Die Einstellungen werden geladen …
      </Typography>
    );
  }
  return <Alert severity="error">{ausfall}</Alert>;
}

/**
 * Ein Bereich der Seite: die Karte als benannte Region, damit Hilfstechnik — und die Proben — die
 * beiden Karten auseinanderhalten. Beide tragen ein Feld „Nächste laufende Nummer" und eine Taste
 * „Speichern".
 */
function Bereich({ titel, children }: { readonly titel: string; readonly children: ReactNode }) {
  return (
    <Box component="section" aria-label={titel}>
      <Karte titel={titel}>{children}</Karte>
    </Box>
  );
}

/** Die Karte „Rechnung" mit ihren vier Feldern (#159; Plan #161, E7). */
function RechnungKarte() {
  const { darfEinstellungenAendern } = useRechte();
  const [stand, setzeStand] = useState<Stand>('laedt');
  const [werte, setzeWerte] = useState<Werte>(LEERE_WERTE);
  // Der zuletzt gespeicherte Stand — das Ziel der Ruecknahme. Kein `null`: Solange nichts geladen
  // ist, steht kein Formular da, an dem man etwas zuruecknehmen koennte.
  const [gespeichert, setzeGespeichert] = useState<Werte>(LEERE_WERTE);
  const [erfolg, setzeErfolg] = useState(false);
  const [eigeneFehler, setzeEigeneFehler] = useState<FieldErrors>({});
  const [feldFehler, setzeFeldFehler] = useState<FieldErrors>({});
  const [fehler, setzeFehler] = useState<string | null>(null);
  const [laeuft, setzeLaeuft] = useState(false);
  // Der Stand, den das naechste Speichern vorlegt: gelesen, oder aus der Antwort des letzten.
  const [version, setzeVersion] = useState(0);
  // Die Abweisung eines Speicherns auf altem Stand, ungeprueft — die Konfliktmeldung liest sie.
  const [abweisung, setzeAbweisung] = useState<unknown>(null);
  // Die eigenen Werte nach „Neu laden", bis „Verwerfen" gewaehlt wird (#411, Kriterium 3).
  const [eigene, setzeEigene] = useState<readonly EigeneEingabe[] | null>(null);

  useEffect(() => {
    rechnungseinstellungenLesen()
      .then((einstellungen) => {
        const geladen = alsWerte(einstellungen);
        setzeWerte(geladen);
        setzeGespeichert(geladen);
        setzeVersion(einstellungen.version);
        setzeStand('bereit');
      })
      .catch(() => {
        setzeStand('ausfall');
      });
  }, []);

  const absenden = async () => {
    setzeFehler(null);
    setzeFeldFehler({});
    setzeErfolg(false);
    setzeAbweisung(null);
    const geprueft = pruefe(werte);
    if (geprueft.art === 'fehler') {
      // Was nicht stimmt, steht am Feld; hinaus geht nichts, und die uebrigen Eingaben bleiben
      // stehen (#159, Kriterium 10).
      setzeEigeneFehler(geprueft.fehler);
      return;
    }
    setzeEigeneFehler({});
    setzeLaeuft(true);
    try {
      const gesichert = await rechnungseinstellungenPflegen(version, geprueft.einstellungen);
      // Was gespeichert wurde, ist der neue Stand — auch fuer die Ruecknahme. Die Felder
      // uebernehmen dabei die gerundete Form: „19,5" wird zu „19,50", so wie der Server sie
      // zurueckgibt.
      const neu = alsWerte(gesichert);
      setzeWerte(neu);
      setzeGespeichert(neu);
      setzeVersion(gesichert.version);
      setzeErfolg(true);
    } catch (ursache) {
      // Bei einem Konflikt bleiben die Eingaben stehen; den Weg weiter zeigt die Konfliktmeldung
      // (Kriterium 3).
      const abgewiesen = speicherabweisung(ursache, AUSFALL_SPEICHERN);
      setzeAbweisung(abgewiesen.abweisung);
      setzeFeldFehler(abgewiesen.feldFehler);
      setzeFehler(abgewiesen.fehler);
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * „Neu laden" nach einer Abweisung: der Stand des Servers ins Formular, die eigenen Werte daneben
   * (#411, Kriterium 3; Plan #415, E12). Genommen wird, was in diesem Augenblick in der Maske steht
   * — auch was nach der Abweisung noch getippt wurde.
   */
  const neuLaden = async () => {
    const meine = eigeneEingabenAus(werte);
    setzeFehler(null);
    setzeLaeuft(true);
    try {
      const einstellungen = await rechnungseinstellungenLesen();
      const geladen = alsWerte(einstellungen);
      setzeWerte(geladen);
      setzeGespeichert(geladen);
      setzeVersion(einstellungen.version);
      setzeEigene(meine);
      setzeAbweisung(null);
      setzeEigeneFehler({});
      setzeFeldFehler({});
    } catch {
      setzeFehler(AUSFALL_NEU_LADEN);
    } finally {
      setzeLaeuft(false);
    }
  };

  const zuruecknehmen = () => {
    setzeWerte(gespeichert);
    setzeEigeneFehler({});
    setzeFeldFehler({});
    setzeFehler(null);
    setzeErfolg(false);
  };

  // Die eigene Vorpruefung steht vor der Meldung des Servers: Sie ist die juengere Aussage ueber
  // dasselbe Feld.
  const meldung = (feld: string) =>
    meldungAm(eigeneFehler, feld) ?? meldungAm(feldFehler, feld);

  const aendere = (feld: Textfeld) => (ereignis: { target: { value: string } }) => {
    const wert = ereignis.target.value;
    setzeWerte((alt) => ({ ...alt, [feld]: wert }));
  };

  /**
   * Der Schalter: Einschalten setzt den Satz auf den gespeicherten zurueck und raeumt seine
   * Feldmeldungen weg (Plan #608, E17); Ausschalten gibt das Feld mit diesem Wert wieder frei.
   */
  const schalte = (ein: boolean) => {
    if (ein) {
      setzeWerte((alt) => ({ ...alt, kleinunternehmer: true, steuersatz: gespeichert.steuersatz }));
      setzeEigeneFehler(ohneSteuermeldung);
      setzeFeldFehler(ohneSteuermeldung);
    } else {
      setzeWerte((alt) => ({ ...alt, kleinunternehmer: false }));
    }
  };

  const musterMeldung = meldung('nummerMuster');
  const steuerMeldung = meldung('steuersatz');
  const vorschau = vorschauZu(
    werte.nummerMuster,
    werte.naechsteNummer,
    new Date().getFullYear(),
  );

  return (
    <Bereich titel="Rechnung">
      {stand === 'bereit' ? (
        <Maskenformular
          onSubmit={(ereignis: FormEvent<HTMLFormElement>) => {
            ereignis.preventDefault();
            void absenden();
          }}
          fehler={fehler}
          erfolg={erfolg ? GESPEICHERT : null}
          abweisung={abweisung}
          onNeuLaden={() => {
            void neuLaden();
          }}
          uebersicht={UEBERSICHT}
          eigene={eigene}
          onVerwerfen={() => {
            setzeEigene(null);
          }}
        >
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: 0.75 }}>
            <TextField
              label={BESCHRIFTUNG.nummerMuster}
              value={werte.nummerMuster}
              onChange={aendere('nummerMuster')}
              error={musterMeldung !== undefined}
              // Der Hilfetext bleibt neben der Meldung stehen: Wer ein ungueltiges Muster
              // getippt hat, braucht die Schreibweise gerade jetzt (#159, Kriterium 4).
              helperText={
                musterMeldung === undefined
                  ? HILFE_MUSTER
                  : `${musterMeldung} ${HILFE_MUSTER}`
              }
              fullWidth
              slotProps={{ inputLabel: { shrink: true } }}
            />
            <Typography
              data-testid="nummer-vorschau"
              sx={(theme) => ({
                fontSize: 12.5,
                color: theme.vars.palette.kupferwolke.textMatt,
              })}
            >
              {vorschau === null
                ? OHNE_VORSCHAU
                : `Nächste Rechnungsnummer: ${vorschau}`}
            </Typography>
          </Box>
          <TextField
            label={BESCHRIFTUNG.naechsteNummer}
            value={werte.naechsteNummer}
            onChange={aendere('naechsteNummer')}
            error={meldung('naechsteNummer') !== undefined}
            helperText={meldung('naechsteNummer')}
            fullWidth
            slotProps={{ inputLabel: { shrink: true } }}
          />
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: 0.75 }}>
            <TextField
              label={BESCHRIFTUNG.steuersatz}
              value={werte.steuersatz}
              onChange={aendere('steuersatz')}
              disabled={werte.kleinunternehmer}
              error={!werte.kleinunternehmer && steuerMeldung !== undefined}
              helperText={werte.kleinunternehmer ? HILFE_STEUER_RUHT : steuerMeldung}
              fullWidth
              slotProps={{ inputLabel: { shrink: true } }}
            />
            <FormControlLabel
              control={
                <Switch
                  checked={werte.kleinunternehmer}
                  disabled={!darfEinstellungenAendern}
                  onChange={(ereignis) => {
                    schalte(ereignis.target.checked);
                  }}
                />
              }
              label={BESCHRIFTUNG.kleinunternehmer}
            />
          </Box>
          <TextField
            label={BESCHRIFTUNG.zahlungszielTage}
            value={werte.zahlungszielTage}
            onChange={aendere('zahlungszielTage')}
            error={meldung('zahlungszielTage') !== undefined}
            helperText={meldung('zahlungszielTage')}
            fullWidth
            slotProps={{ inputLabel: { shrink: true } }}
          />
          {darfEinstellungenAendern ? (
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.25, flexWrap: 'wrap' }}>
              <KupferTaste disabled={laeuft}>Speichern</KupferTaste>
              <WeicheTaste onClick={zuruecknehmen}>Abbrechen</WeicheTaste>
            </Box>
          ) : null}
        </Maskenformular>
      ) : (
        nichtBereit(stand, AUSFALL_LESEN)
      )}
    </Bereich>
  );
}

const AUSFALL_LESEN_ANGEBOT =
  'Die Einstellungen zum Angebot sind gerade nicht zu erreichen. Bitte später erneut versuchen.';

/** Die Beschriftungen der Karte „Angebot" — an der Maske und unter „Deine Eingaben" dieselben. */
const BESCHRIFTUNG_ANGEBOT = {
  nummerMuster: 'Muster der Angebotsnummer',
  naechsteNummer: 'Nächste laufende Nummer',
} as const;

const HILFE_MUSTER_ANGEBOT =
  'Platzhalter: {NNNN} für die laufende Nummer — die Zahl der N ist die Mindestbreite —, ' +
  '{JJJJ} für das vierstellige und {JJ} für das zweistellige Jahr. ' +
  'Beispiel: AN-{JJJJ}-{NNNN} ergibt AN-2026-0001.';

/** Die zwei Felder der Karte „Angebot", jedes als Zeichenkette — so, wie sie im Feld stehen. */
interface AngebotWerte {
  readonly nummerMuster: string;
  readonly naechsteNummer: string;
}

const LEERE_ANGEBOT_WERTE: AngebotWerte = { nummerMuster: '', naechsteNummer: '' };

function alsAngebotWerte(einstellungen: Angebotseinstellungen): AngebotWerte {
  return {
    nummerMuster: einstellungen.nummerMuster,
    naechsteNummer: String(einstellungen.naechsteNummer),
  };
}

function eigeneAngebotEingabenAus(werte: AngebotWerte): readonly EigeneEingabe[] {
  return [
    { bezeichnung: BESCHRIFTUNG_ANGEBOT.nummerMuster, wert: werte.nummerMuster },
    { bezeichnung: BESCHRIFTUNG_ANGEBOT.naechsteNummer, wert: werte.naechsteNummer },
  ];
}

type AngebotPruefung =
  | { readonly art: 'gueltig'; readonly einstellungen: Angebotseinstellungen }
  | { readonly art: 'fehler'; readonly fehler: FieldErrors };

/** Prueft beide Felder auf einmal, mit denselben Regeln wie die Karte „Rechnung" (Kriterium 16). */
function pruefeAngebot(werte: AngebotWerte): AngebotPruefung {
  const fehler: Record<string, readonly string[]> = {};
  const nummer = ganzeZahl(werte.naechsteNummer);
  if (!istGueltigesMuster(werte.nummerMuster)) {
    fehler.nummerMuster = [MUSTER_FEHLT];
  }
  if (nummer === null || nummer < 1) {
    fehler.naechsteNummer = [NUMMER_FEHLT];
  }
  if (nummer === null || Object.keys(fehler).length > 0) {
    return { art: 'fehler', fehler };
  }
  return { art: 'gueltig', einstellungen: { nummerMuster: werte.nummerMuster, naechsteNummer: nummer } };
}

/**
 * Die Karte „Angebot" mit Muster und naechster Nummer der Angebote (fachliche Quelle #504,
 * Kriterien 16 bis 18; Plan #578, E19).
 *
 * Derselbe Bau wie {@link RechnungKarte}, aber mit **eigenem** Formular, eigener Version und
 * eigenem Konfliktpfad: Die Nummernkreise sind getrennt (Kriterium 17), und wer die eine Karte
 * speichert, legt weder den Stand der anderen vor noch beruehrt er ihre Eingaben. Die Vorschau
 * rechnet mit dem heutigen Jahr — das Jahr der Angebotsnummer ist das des Vergabetags.
 */
function AngebotKarte() {
  const { darfEinstellungenAendern } = useRechte();
  const [stand, setzeStand] = useState<Stand>('laedt');
  const [werte, setzeWerte] = useState<AngebotWerte>(LEERE_ANGEBOT_WERTE);
  const [gespeichert, setzeGespeichert] = useState<AngebotWerte>(LEERE_ANGEBOT_WERTE);
  const [erfolg, setzeErfolg] = useState(false);
  const [eigeneFehler, setzeEigeneFehler] = useState<FieldErrors>({});
  const [feldFehler, setzeFeldFehler] = useState<FieldErrors>({});
  const [fehler, setzeFehler] = useState<string | null>(null);
  const [laeuft, setzeLaeuft] = useState(false);
  const [version, setzeVersion] = useState(0);
  const [abweisung, setzeAbweisung] = useState<unknown>(null);
  const [eigene, setzeEigene] = useState<readonly EigeneEingabe[] | null>(null);

  useEffect(() => {
    angebotseinstellungenLesen()
      .then((einstellungen) => {
        const geladen = alsAngebotWerte(einstellungen);
        setzeWerte(geladen);
        setzeGespeichert(geladen);
        setzeVersion(einstellungen.version);
        setzeStand('bereit');
      })
      .catch(() => {
        setzeStand('ausfall');
      });
  }, []);

  const absenden = async () => {
    setzeFehler(null);
    setzeFeldFehler({});
    setzeErfolg(false);
    setzeAbweisung(null);
    const geprueft = pruefeAngebot(werte);
    if (geprueft.art === 'fehler') {
      setzeEigeneFehler(geprueft.fehler);
      return;
    }
    setzeEigeneFehler({});
    setzeLaeuft(true);
    try {
      const gesichert = await angebotseinstellungenPflegen(version, geprueft.einstellungen);
      const neu = alsAngebotWerte(gesichert);
      setzeWerte(neu);
      setzeGespeichert(neu);
      setzeVersion(gesichert.version);
      setzeErfolg(true);
    } catch (ursache) {
      // Eine schon vergebene Nummer kommt als Feldmeldung an `naechsteNummer` (Plan #578, E14).
      const abgewiesen = speicherabweisung(ursache, AUSFALL_SPEICHERN);
      setzeAbweisung(abgewiesen.abweisung);
      setzeFeldFehler(abgewiesen.feldFehler);
      setzeFehler(abgewiesen.fehler);
    } finally {
      setzeLaeuft(false);
    }
  };

  const neuLaden = async () => {
    const meine = eigeneAngebotEingabenAus(werte);
    setzeFehler(null);
    setzeLaeuft(true);
    try {
      const einstellungen = await angebotseinstellungenLesen();
      const geladen = alsAngebotWerte(einstellungen);
      setzeWerte(geladen);
      setzeGespeichert(geladen);
      setzeVersion(einstellungen.version);
      setzeEigene(meine);
      setzeAbweisung(null);
      setzeEigeneFehler({});
      setzeFeldFehler({});
    } catch {
      setzeFehler(AUSFALL_NEU_LADEN);
    } finally {
      setzeLaeuft(false);
    }
  };

  const zuruecknehmen = () => {
    setzeWerte(gespeichert);
    setzeEigeneFehler({});
    setzeFeldFehler({});
    setzeFehler(null);
    setzeErfolg(false);
  };

  const meldung = (feld: string) =>
    meldungAm(eigeneFehler, feld) ?? meldungAm(feldFehler, feld);

  const aendere = (feld: keyof AngebotWerte) => (ereignis: { target: { value: string } }) => {
    const wert = ereignis.target.value;
    setzeWerte((alt) => ({ ...alt, [feld]: wert }));
  };

  const musterMeldung = meldung('nummerMuster');
  const vorschau = vorschauZu(
    werte.nummerMuster,
    werte.naechsteNummer,
    new Date().getFullYear(),
  );

  return (
    <Bereich titel="Angebot">
      {stand === 'bereit' ? (
        <Maskenformular
          onSubmit={(ereignis: FormEvent<HTMLFormElement>) => {
            ereignis.preventDefault();
            void absenden();
          }}
          fehler={fehler}
          erfolg={erfolg ? GESPEICHERT : null}
          abweisung={abweisung}
          onNeuLaden={() => {
            void neuLaden();
          }}
          uebersicht={UEBERSICHT}
          eigene={eigene}
          onVerwerfen={() => {
            setzeEigene(null);
          }}
        >
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: 0.75 }}>
            <TextField
              label={BESCHRIFTUNG_ANGEBOT.nummerMuster}
              value={werte.nummerMuster}
              onChange={aendere('nummerMuster')}
              error={musterMeldung !== undefined}
              helperText={
                musterMeldung === undefined
                  ? HILFE_MUSTER_ANGEBOT
                  : `${musterMeldung} ${HILFE_MUSTER_ANGEBOT}`
              }
              fullWidth
              slotProps={{ inputLabel: { shrink: true } }}
            />
            <Typography
              data-testid="angebotsnummer-vorschau"
              sx={(theme) => ({
                fontSize: 12.5,
                color: theme.vars.palette.kupferwolke.textMatt,
              })}
            >
              {vorschau === null ? OHNE_VORSCHAU : `Nächste Angebotsnummer: ${vorschau}`}
            </Typography>
          </Box>
          <TextField
            label={BESCHRIFTUNG_ANGEBOT.naechsteNummer}
            value={werte.naechsteNummer}
            onChange={aendere('naechsteNummer')}
            error={meldung('naechsteNummer') !== undefined}
            helperText={meldung('naechsteNummer')}
            fullWidth
            slotProps={{ inputLabel: { shrink: true } }}
          />
          {darfEinstellungenAendern ? (
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.25, flexWrap: 'wrap' }}>
              <KupferTaste disabled={laeuft}>Speichern</KupferTaste>
              <WeicheTaste onClick={zuruecknehmen}>Abbrechen</WeicheTaste>
            </Box>
          ) : null}
        </Maskenformular>
      ) : (
        nichtBereit(stand, AUSFALL_LESEN_ANGEBOT)
      )}
    </Bereich>
  );
}

export default function AdministrationPage() {
  useKopfPfad(KEIN_WEG, TITEL);

  return (
    <Box
      sx={{
        display: 'flex',
        flexDirection: 'column',
        // Aussenabstand und Spalt bringt der Rahmen mit; hier bleibt nur der Abstand zwischen
        // den Bereichen der Buehne (CLAUDE-design.md, „Rahmen").
        gap: ABSTAND_BUEHNE,
      }}
    >
      <Typography variant="h1" component="h1">
        {TITEL}
      </Typography>
      <RechnungKarte />
      <AngebotKarte />
    </Box>
  );
}
