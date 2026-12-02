import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Typography from '@mui/material/Typography';
import { useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { Link as RouterLink } from 'react-router-dom';

import { faelligeWiedervorlagen, wiedervorlageErledigen } from '../api/wiedervorlagen';
import type { FaelligeWiedervorlage } from '../api/wiedervorlagen';
import { useRechte } from '../auth/rechte';
import { istBearbeitungskonflikt } from '../lib/apifehler';
import { heute, tagWort } from '../lib/tag';
import { ZAHLEN_KLASSE } from '../theme';
import Karte from './Karte';
import Konfliktmeldung from './Konfliktmeldung';
import { weichSx } from './WeicheTaste';

/**
 * Die Karte „Wiedervorlagen" der Startseite (Plan #568, E8, E15, E18; fachliche Quelle #502,
 * Kriterien 6 bis 9, 11 und 13).
 *
 * <b>Sie laedt selbst und genau einmal beim Aufbau</b>, mit dem heutigen Tag der Ortszeit als `bis`
 * ({@link heute}, E8) — wie der Forecast (#302): Die Karte haengt an keinem Zeitraum der Seite und
 * kennt ihn nicht; ein Wechsel dort laedt sie nicht neu. Ihr Ausfall meldet nur sie selbst, der
 * Geschaeftsstand daneben steht weiter.
 *
 * <b>Je Zeile ein Link und daneben eine Taste</b> (E18): Der Link auf das Angebot oder die Firma
 * umfasst Datum, Benennung, Notiz und Namen; „Erledigt" steht daneben und nicht darin — ein
 * Bedienelement im Link waere fuer Tastatur und Screenreader nicht erreichbar. Weil mehrere Tasten
 * gleich heissen, nennt der zugaengliche Name die Benennung mit: „Erledigt: <Benennung>"; das
 * sichtbare Wort steht vorn, damit Sprachsteuerung es findet.
 *
 * <b>Die Benennung</b> (Kriterium 7, E15): ein Angebot mit Titel und Firma („Titel · Firma"), ein
 * internes Angebot nur mit Titel, ein Angebot ohne Titel wie auf seiner Seite „Angebot vom …", eine
 * Firma mit ihrem Namen.
 *
 * <b>Erledigen beruht auf dem gelesenen Stand</b> (E7). Gelingt es, faellt die Zeile ohne Neuladen
 * weg (Kriterium 9). Weist der Server ab, steht die {@link Konfliktmeldung} ueber der Liste, und die
 * Zeile bleibt; „Neu laden" liest die Liste mit dem dann aktuellen heutigen Tag (Kriterium 13).
 * <b>Ohne Schreibrecht</b> fehlt die Taste (Kriterium 11).
 */

const TITEL = 'Wiedervorlagen';
const LAEDT = 'Die Wiedervorlagen werden geladen …';
const LEER = 'Heute ist nichts fällig.';
const AUSFALL =
  'Die Wiedervorlagen sind gerade nicht zu erreichen. Bitte später erneut versuchen.';
const AUSFALL_ERLEDIGEN = 'Die Wiedervorlage wurde nicht erledigt. Bitte später erneut versuchen.';

/** Was die Karte ueber die faellige Liste weiss. */
type Stand =
  | { readonly art: 'laedt' }
  | { readonly art: 'daten'; readonly liste: readonly FaelligeWiedervorlage[] }
  | { readonly art: 'ausfall' };

/** Liest die faellige Liste fuer den heutigen Tag und macht auch aus dem Fehlschlag einen Stand. */
async function laden(): Promise<Stand> {
  try {
    return { art: 'daten', liste: await faelligeWiedervorlagen(heute()) };
  } catch {
    return { art: 'ausfall' };
  }
}

/** Wie die Zeile ihren Traeger nennt (Kriterium 7). */
function benennung({ traeger }: FaelligeWiedervorlage): string {
  if (traeger.art === 'firma') {
    return traeger.firmaName;
  }
  const titel = traeger.titel ?? `Angebot vom ${tagWort(traeger.angebotDatum)}`;
  return traeger.firmaName === null ? titel : `${titel} · ${traeger.firmaName}`;
}

/** Der Weg zur Seite des Traegers. */
function ziel({ traeger }: FaelligeWiedervorlage): string {
  const sammlung = traeger.art === 'angebot' ? 'angebote' : 'firmen';
  return `/${sammlung}/${String(traeger.id)}`;
}

/** Ein Schluessel je Zeile — ein Traeger traegt hoechstens eine Wiedervorlage (Kriterium 4). */
function schluessel({ traeger }: FaelligeWiedervorlage): string {
  return `${traeger.art}-${String(traeger.id)}`;
}

/** Ein kurzer Satz an der Stelle der Liste. */
function Satz({ children, rolle }: { readonly children: string; readonly rolle?: 'status' }) {
  return (
    <Typography
      role={rolle}
      sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textMatt })}
    >
      {children}
    </Typography>
  );
}

/** Der Link einer Zeile: Datum, Benennung, Notiz und Name. */
function Weg({ eintrag }: { readonly eintrag: FaelligeWiedervorlage }) {
  return (
    <Box
      component={RouterLink}
      to={ziel(eintrag)}
      sx={(theme) => ({
        flex: '1 1 auto',
        minWidth: 0,
        display: 'flex',
        flexDirection: 'column',
        gap: '2px',
        color: 'inherit',
        textDecoration: 'none',
        '&:hover': { color: theme.vars.palette.kupferwolke.kupfer },
      })}
    >
      <Box sx={{ display: 'flex', gap: '10px', flexWrap: 'wrap', alignItems: 'baseline' }}>
        <Box component="span" className={ZAHLEN_KLASSE} sx={{ fontWeight: 600 }}>
          {tagWort(eintrag.datum)}
        </Box>
        <Box
          component="span"
          data-testid="wiedervorlage-benennung"
          sx={{ fontWeight: 500, overflowWrap: 'anywhere' }}
        >
          {benennung(eintrag)}
        </Box>
      </Box>
      {eintrag.notiz === null ? null : (
        <Box
          component="span"
          data-testid="wiedervorlage-notiz"
          sx={{ fontSize: 13.5, overflowWrap: 'anywhere' }}
        >
          {eintrag.notiz}
        </Box>
      )}
      <Box
        component="span"
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        zuletzt gespeichert von {eintrag.gespeichertVon}
      </Box>
    </Box>
  );
}

export default function Wiedervorlagenkarte() {
  const { darfFachlichSchreiben } = useRechte();
  const [stand, setzeStand] = useState<Stand>({ art: 'laedt' });
  const [meldung, setzeMeldung] = useState<string | null>(null);
  const [laeuft, setzeLaeuft] = useState(false);
  // Die Abweisung eines Erledigens auf altem Stand, ungeprueft — die Konfliktmeldung liest sie selbst.
  const [abweisung, setzeAbweisung] = useState<unknown>(null);

  // Ohne Abhaengigkeit: Die Karte haengt an keinem Zeitraum der Seite (Kriterium 8, E18).
  useEffect(() => {
    let aktuell = true;
    void laden().then((neu) => {
      // Nach dem Ausbau schreibt dieser Lauf nichts mehr.
      if (aktuell) {
        setzeStand(neu);
      }
    });
    return () => {
      aktuell = false;
    };
  }, []);

  /**
   * Erledigt auf dem gelesenen Stand; gelungen faellt die Zeile ohne Neuladen weg. Die Liste kommt
   * aus der Anzeige, auf der geklickt wurde — solange es laeuft, sind alle Tasten gesperrt, und
   * kein zweites Erledigen schreibt dazwischen.
   */
  const erledigen = async (
    eintrag: FaelligeWiedervorlage,
    liste: readonly FaelligeWiedervorlage[],
  ) => {
    setzeMeldung(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      await wiedervorlageErledigen(eintrag.traeger, eintrag.version);
      setzeStand({
        art: 'daten',
        liste: liste.filter((zeile) => schluessel(zeile) !== schluessel(eintrag)),
      });
    } catch (ursache: unknown) {
      if (istBearbeitungskonflikt(ursache)) {
        setzeAbweisung(ursache);
      } else {
        setzeMeldung(AUSFALL_ERLEDIGEN);
      }
    } finally {
      setzeLaeuft(false);
    }
  };

  /** „Neu laden" nach einer Abweisung: die Liste mit dem dann aktuellen heutigen Tag. */
  const neuLaden = async () => {
    setzeAbweisung(null);
    setzeMeldung(null);
    setzeStand({ art: 'laedt' });
    setzeStand(await laden());
  };

  function zeile(
    eintrag: FaelligeWiedervorlage,
    liste: readonly FaelligeWiedervorlage[],
  ): ReactNode {
    return (
      <Box
        component="li"
        key={schluessel(eintrag)}
        sx={{ display: 'flex', alignItems: 'center', gap: '12px' }}
      >
        <Weg eintrag={eintrag} />
        {darfFachlichSchreiben ? (
          <Button
            type="button"
            aria-label={`Erledigt: ${benennung(eintrag)}`}
            onClick={() => {
              void erledigen(eintrag, liste);
            }}
            disabled={laeuft}
            sx={(theme) => ({ ...weichSx(theme), flex: 'none' })}
          >
            Erledigt
          </Button>
        ) : null}
      </Box>
    );
  }

  let inhalt: ReactNode;
  if (stand.art === 'laedt') {
    inhalt = <Satz>{LAEDT}</Satz>;
  } else if (stand.art === 'ausfall') {
    inhalt = <Alert severity="error">{AUSFALL}</Alert>;
  } else if (stand.liste.length === 0) {
    inhalt = <Satz rolle="status">{LEER}</Satz>;
  } else {
    inhalt = (
      <Box
        component="ul"
        aria-label={TITEL}
        sx={{
          listStyle: 'none',
          margin: 0,
          padding: 0,
          display: 'flex',
          flexDirection: 'column',
          gap: '14px',
        }}
      >
        {stand.liste.map((eintrag) => zeile(eintrag, stand.liste))}
      </Box>
    );
  }

  return (
    <Karte titel={TITEL}>
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
        {meldung === null ? null : <Alert severity="error">{meldung}</Alert>}
        <Konfliktmeldung
          ursache={abweisung}
          onNeuLaden={() => {
            void neuLaden();
          }}
        />
        {inhalt}
      </Box>
    </Karte>
  );
}
