import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { useEffect, useRef, useState } from 'react';
import type { ReactNode } from 'react';

import {
  wiedervorlageAendern,
  wiedervorlageErledigen,
  wiedervorlageLesen,
  wiedervorlageSetzen,
} from '../api/wiedervorlagen';
import type {
  Traeger,
  Wiedervorlage as WiedervorlageDaten,
  WiedervorlageEingabe,
} from '../api/wiedervorlagen';
import { useRechte } from '../auth/rechte';
import { feldMeldungen, istBearbeitungskonflikt } from '../lib/apifehler';
import { meldungAm } from '../lib/feldmeldung';
import { tagWort } from '../lib/tag';
import { ZAHLEN_KLASSE } from '../theme';
import EigeneEingaben from './EigeneEingaben';
import type { EigeneEingabe } from './EigeneEingaben';
import Karte from './Karte';
import Konfliktmeldung from './Konfliktmeldung';
import WeicheTaste from './WeicheTaste';

/**
 * Die Karte „Wiedervorlage" an Angebot und Firma (Plan #568, E16; fachliche Quelle #502).
 *
 * <b>Sie laedt selbst</b>, wie `Kommentare` und `Verlauf`: Die Wiedervorlage hat einen eigenen
 * Stand und kommt nicht mit ihrem Traeger (E7, Kriterium 15). Ein Ausfall meldet darum nur diese
 * Karte. Gelesen wird neu, sobald der Traeger wechselt; eine spaete Antwort des alten schreibt
 * nichts mehr — weder vom Lesen noch vom Speichern, Erledigen oder „Neu laden" (Issue #620).
 *
 * <b>Ein einzelner Stand, keine Liste</b> (E16): Ohne Wiedervorlage steht „Nichts vorgemerkt." mit
 * „Wiedervorlage setzen"; mit Wiedervorlage stehen Datum, Notiz und „zuletzt gespeichert von
 * <Name>" mit „Ändern" und „Erledigt". Gesetzt und geaendert wird im selben Formular mit „Datum"
 * und „Notiz", an der Stelle der Anzeige. „Erledigt" fragt nicht nach (Kriterium 5).
 *
 * <b>Weiche Tasten</b>: Die eine Kupfertaste gehoert der Seite (CLAUDE-design.md, „Tasten").
 * <b>Ohne Schreibrecht</b> fehlt jede Taste (Kriterium 11): Wer nur liest, sieht die Wiedervorlage
 * und keine Taste, die ins Leere fuehrte.
 *
 * <b>Geprueft wird beim Speichern</b> (E11, E12): Ohne Datum steht „Bitte ein Datum angeben." am
 * Feld, eine Notiz ueber 200 Zeichen meldet „Eine Notiz hat höchstens 200 Zeichen." am Feld, und der
 * Text bleibt stehen — das Feld traegt dafuer kein `maxLength`, das Eingefuegtes still abschnitte.
 * Gemessen wird die Notiz ohne Rand, wie sie hinausgeht; eine Notiz nur aus Leerzeichen geht als
 * keine hinaus (Kriterium 3).
 *
 * <b>Aendern und Erledigen beruhen auf dem gelesenen Stand</b> (E7). Weist der Server ab, stehen die
 * {@link Konfliktmeldung} und darunter die eigenen Eingaben in {@link EigeneEingaben}; das Formular
 * bleibt mit ihnen offen (Kriterium 13). „Neu laden" holt den Stand des Servers: Ein offenes
 * Formular zeigt ihn mit seinem neuen Stand, und ist die Wiedervorlage inzwischen erledigt,
 * schliesst es, und die Karte sagt „Nichts vorgemerkt.". Wurde beim Setzen inzwischen eine gesetzt,
 * aendert das Formular nach „Neu laden" die vorhandene (Kriterium 4).
 */

export interface WiedervorlageProps {
  /** Das Angebot oder die Firma, an der die Wiedervorlage haengt. */
  readonly traeger: Traeger;
}

/** Die Grenze der Notiz — dieselbe Zahl traegt `@Size` am Request im Backend (E11). */
const GRENZE = 200;

const LAEDT = 'Die Wiedervorlage wird geladen …';
const NICHTS = 'Nichts vorgemerkt.';
const DATUM_FEHLT = 'Bitte ein Datum angeben.';
const NOTIZ_ZU_LANG = 'Eine Notiz hat höchstens 200 Zeichen.';
const AUSFALL_LESEN =
  'Die Wiedervorlage ist gerade nicht zu erreichen. Bitte später erneut versuchen.';
const AUSFALL_SPEICHERN =
  'Die Wiedervorlage wurde nicht gespeichert. Bitte später erneut versuchen.';
const AUSFALL_ERLEDIGEN = 'Die Wiedervorlage wurde nicht erledigt. Bitte später erneut versuchen.';

/** Was die Karte ueber den Stand des Servers weiss. */
type Stand = 'laedt' | 'gelesen' | 'ausfall';

/** Das offene Formular: auf welchem Stand, welche Eingaben, welche Meldungen. */
interface Formular {
  /**
   * Der Stand, auf dem die Eingaben beruhen — `null` beim Setzen. Gesetzt beim Oeffnen und beim
   * „Neu laden", sonst nie: Sonst legte „Speichern" eigene alte Eingaben auf einem neueren Stand
   * vor, und eine fremde Aenderung ginge ohne Meldung verloren.
   */
  readonly version: number | null;
  readonly datum: string;
  readonly notiz: string;
  readonly datumFehler?: string;
  readonly notizFehler?: string;
}

/** Das Ergebnis eines Leseversuchs: der Stand des Servers, oder `null` fuer einen Ausfall. */
type Gelesen = { readonly wiedervorlage: WiedervorlageDaten | null } | null;

/**
 * Liest und gibt das Ergebnis zurueck, statt Zustand zu setzen — so gibt es im Effekt genau eine
 * Stelle, die nach einem Wechsel des Traegers nichts mehr schreibt (CLAUDE-react.md,
 * Race-Conditions).
 */
async function laden(traeger: Traeger): Promise<Gelesen> {
  try {
    return { wiedervorlage: await wiedervorlageLesen(traeger) };
  } catch {
    return null;
  }
}

/** Der Ausgang eines Schritts am Server: sein Ergebnis, oder die Ursache, an der er scheiterte. */
type Ausgang<T> = { readonly wert: T } | { readonly ursache: unknown };

/**
 * Wartet den Schritt ab und gibt seinen Ausgang zurueck, statt zu werfen — so prueft jeder Schritt
 * an genau einer Stelle, ob sein Traeger noch gezeigt wird, bevor er Zustand setzt (Issue #620).
 */
async function ausgang<T>(schritt: Promise<T>): Promise<Ausgang<T>> {
  try {
    return { wert: await schritt };
  } catch (ursache: unknown) {
    return { ursache };
  }
}

/** Das Formular zum Setzen (ohne Wiedervorlage) oder zum Aendern der genannten. */
function formularZu(wiedervorlage: WiedervorlageDaten | null): Formular {
  return wiedervorlage === null
    ? { version: null, datum: '', notiz: '' }
    : {
        version: wiedervorlage.version,
        datum: wiedervorlage.datum,
        notiz: wiedervorlage.notiz ?? '',
      };
}

/** Die Eingabe, die hinausgeht — oder das Formular mit den Meldungen, wenn sie so nicht geht. */
function pruefe(
  formular: Formular,
): { readonly eingabe: WiedervorlageEingabe } | { readonly fehler: Formular } {
  const notiz = formular.notiz.trim();
  const datumFehler = formular.datum === '' ? DATUM_FEHLT : undefined;
  const notizFehler = notiz.length > GRENZE ? NOTIZ_ZU_LANG : undefined;
  if (datumFehler !== undefined || notizFehler !== undefined) {
    return { fehler: { ...formular, datumFehler, notizFehler } };
  }
  return { eingabe: { datum: formular.datum, notiz: notiz === '' ? null : notiz } };
}

/** Die eigenen Eingaben fuer „Deine Eingaben", in der Schreibweise der Anzeige. */
function eigeneZu(formular: Formular): readonly EigeneEingabe[] {
  return [
    { bezeichnung: 'Datum', wert: tagWort(formular.datum) },
    { bezeichnung: 'Notiz', wert: formular.notiz },
  ];
}

export default function Wiedervorlage({ traeger }: WiedervorlageProps) {
  const { darfFachlichSchreiben } = useRechte();
  const { art, id } = traeger;
  const [stand, setzeStand] = useState<Stand>('laedt');
  const [wiedervorlage, setzeWiedervorlage] = useState<WiedervorlageDaten | null>(null);
  const [formular, setzeFormular] = useState<Formular | null>(null);
  const [meldung, setzeMeldung] = useState<string | null>(null);
  const [laeuft, setzeLaeuft] = useState(false);
  // Die Abweisung eines Schritts auf altem Stand, ungeprueft — die Konfliktmeldung liest sie selbst.
  const [abweisung, setzeAbweisung] = useState<unknown>(null);
  const [eigene, setzeEigene] = useState<readonly EigeneEingabe[] | null>(null);
  /**
   * Zaehlt die gezeigten Traeger: Jeder Wechsel und der Ausbau zaehlen weiter. Ein Schritt merkt sich
   * den Stand beim Start und schreibt nach seiner Antwort nur, wenn er noch gilt — sonst landete die
   * spaete Antwort des alten Traegers in der Karte des neuen, und ein erneutes Speichern legte sie
   * dort vor (Issue #620).
   */
  const traegerLauf = useRef(0);

  useEffect(() => {
    let aktuell = true;
    const lauf = traegerLauf;
    setzeStand('laedt');
    // Ein Schritt am alten Traeger haelt die Tasten des neuen nicht fest.
    setzeLaeuft(false);
    setzeFormular(null);
    setzeMeldung(null);
    setzeAbweisung(null);
    setzeEigene(null);
    void laden({ art, id }).then((gelesen) => {
      // Nach dem Ausbau — und nach einem Wechsel des Traegers — schreibt dieser Lauf nichts mehr.
      if (!aktuell) {
        return;
      }
      if (gelesen === null) {
        setzeStand('ausfall');
        return;
      }
      setzeWiedervorlage(gelesen.wiedervorlage);
      setzeStand('gelesen');
    });
    return () => {
      aktuell = false;
      lauf.current += 1;
    };
  }, [art, id]);

  /**
   * Setzt oder aendert, je nachdem, worauf das Formular beruht. Bei einer Abweisung bleibt das
   * Formular mit den eigenen Eingaben offen, und dieselben stehen unter „Deine Eingaben".
   */
  const speichern = async (offen: Formular) => {
    const geprueft = pruefe(offen);
    if ('fehler' in geprueft) {
      setzeFormular(geprueft.fehler);
      return;
    }
    const lauf = traegerLauf.current;
    setzeMeldung(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    const ergebnis = await ausgang(
      offen.version === null
        ? wiedervorlageSetzen(traeger, geprueft.eingabe)
        : wiedervorlageAendern(traeger, offen.version, geprueft.eingabe),
    );
    if (lauf !== traegerLauf.current) {
      return;
    }
    setzeLaeuft(false);
    if ('wert' in ergebnis) {
      setzeWiedervorlage(ergebnis.wert);
      setzeFormular(null);
      return;
    }
    const { ursache } = ergebnis;
    if (istBearbeitungskonflikt(ursache)) {
      setzeAbweisung(ursache);
      setzeEigene(eigeneZu(offen));
      return;
    }
    // Eine Feldmeldung des Servers steht am Feld, jeder andere Fehlschlag in der Karte.
    const meldungen = feldMeldungen(ursache);
    const datumFehler = meldungAm(meldungen, 'datum');
    const notizFehler = meldungAm(meldungen, 'notiz');
    setzeFormular({ ...offen, datumFehler, notizFehler });
    if (datumFehler === undefined && notizFehler === undefined) {
      setzeMeldung(AUSFALL_SPEICHERN);
    }
  };

  /** Erledigt auf dem gelesenen Stand, ohne Rueckfrage (Kriterium 5). */
  const erledigen = async (vorhanden: WiedervorlageDaten) => {
    const lauf = traegerLauf.current;
    setzeMeldung(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    const ergebnis = await ausgang(wiedervorlageErledigen(traeger, vorhanden.version));
    if (lauf !== traegerLauf.current) {
      return;
    }
    setzeLaeuft(false);
    if ('wert' in ergebnis) {
      setzeWiedervorlage(null);
    } else if (istBearbeitungskonflikt(ergebnis.ursache)) {
      setzeAbweisung(ergebnis.ursache);
    } else {
      setzeMeldung(AUSFALL_ERLEDIGEN);
    }
  };

  /**
   * „Neu laden" nach einer Abweisung: der Stand des Servers in die Anzeige und in ein offenes
   * Formular. Ist inzwischen erledigt, schliesst das Formular; „Deine Eingaben" bleibt stehen.
   */
  const neuLaden = async () => {
    const offen = formular;
    const lauf = traegerLauf.current;
    setzeLaeuft(true);
    const gelesen = await laden(traeger);
    if (lauf !== traegerLauf.current) {
      return;
    }
    setzeLaeuft(false);
    if (gelesen === null) {
      setzeMeldung(AUSFALL_LESEN);
      return;
    }
    setzeWiedervorlage(gelesen.wiedervorlage);
    setzeAbweisung(null);
    setzeMeldung(null);
    setzeFormular(
      offen === null || gelesen.wiedervorlage === null ? null : formularZu(gelesen.wiedervorlage),
    );
  };

  /** Das Formular mit „Datum" und „Notiz", „Speichern" und „Abbrechen". */
  function formularZeichnen(offen: Formular): ReactNode {
    return (
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
        <TextField
          label="Datum"
          type="date"
          value={offen.datum}
          onChange={(ereignis) => {
            setzeFormular({ ...offen, datum: ereignis.target.value, datumFehler: undefined });
          }}
          error={offen.datumFehler !== undefined}
          helperText={offen.datumFehler}
          required
          fullWidth
          slotProps={{ inputLabel: { shrink: true }, htmlInput: { className: ZAHLEN_KLASSE } }}
        />
        <TextField
          label="Notiz"
          value={offen.notiz}
          onChange={(ereignis) => {
            setzeFormular({ ...offen, notiz: ereignis.target.value, notizFehler: undefined });
          }}
          error={offen.notizFehler !== undefined}
          helperText={offen.notizFehler}
          fullWidth
        />
        <Box sx={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
          <WeicheTaste
            onClick={() => {
              void speichern(offen);
            }}
            disabled={laeuft}
          >
            Speichern
          </WeicheTaste>
          <WeicheTaste
            onClick={() => {
              setzeFormular(null);
            }}
            disabled={laeuft}
          >
            Abbrechen
          </WeicheTaste>
        </Box>
      </Box>
    );
  }

  /** Die gesetzte Wiedervorlage: Datum, Notiz, Name und — mit Schreibrecht — die zwei Tasten. */
  function anzeige(vorhanden: WiedervorlageDaten): ReactNode {
    return (
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '8px', alignItems: 'flex-start' }}>
        <Typography
          data-testid="wiedervorlage-datum"
          className={ZAHLEN_KLASSE}
          sx={{ fontSize: 15, fontWeight: 600 }}
        >
          {tagWort(vorhanden.datum)}
        </Typography>
        {vorhanden.notiz === null ? null : (
          <Typography data-testid="wiedervorlage-notiz" sx={{ fontSize: 13.5 }}>
            {vorhanden.notiz}
          </Typography>
        )}
        <Typography
          data-testid="wiedervorlage-von"
          sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
        >
          zuletzt gespeichert von {vorhanden.gespeichertVon}
        </Typography>
        {darfFachlichSchreiben ? (
          <Box sx={{ display: 'flex', gap: '10px', flexWrap: 'wrap', marginTop: '4px' }}>
            <WeicheTaste
              onClick={() => {
                setzeFormular(formularZu(vorhanden));
              }}
              disabled={laeuft}
            >
              Ändern
            </WeicheTaste>
            <WeicheTaste
              onClick={() => {
                void erledigen(vorhanden);
              }}
              disabled={laeuft}
            >
              Erledigt
            </WeicheTaste>
          </Box>
        ) : null}
      </Box>
    );
  }

  /** Ohne Wiedervorlage: der Satz und — mit Schreibrecht — das Angebot zum Setzen. */
  function leer(): ReactNode {
    return (
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '10px', alignItems: 'flex-start' }}>
        <Typography
          role="status"
          sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textMatt })}
        >
          {NICHTS}
        </Typography>
        {darfFachlichSchreiben ? (
          <WeicheTaste
            onClick={() => {
              setzeFormular(formularZu(null));
            }}
          >
            Wiedervorlage setzen
          </WeicheTaste>
        ) : null}
      </Box>
    );
  }

  let inhalt: ReactNode;
  if (stand === 'laedt') {
    inhalt = (
      <Typography
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        {LAEDT}
      </Typography>
    );
  } else if (stand === 'ausfall') {
    inhalt = <Alert severity="error">{AUSFALL_LESEN}</Alert>;
  } else if (formular !== null) {
    inhalt = formularZeichnen(formular);
  } else if (wiedervorlage === null) {
    inhalt = leer();
  } else {
    inhalt = anzeige(wiedervorlage);
  }

  return (
    <Karte titel="Wiedervorlage">
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
        {meldung === null ? null : <Alert severity="error">{meldung}</Alert>}
        <Konfliktmeldung
          ursache={abweisung}
          onNeuLaden={() => {
            void neuLaden();
          }}
        />
        {eigene === null ? null : (
          <EigeneEingaben
            werte={eigene}
            onVerwerfen={() => {
              setzeEigene(null);
            }}
          />
        )}
        {inhalt}
      </Box>
    </Karte>
  );
}
