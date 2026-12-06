import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import Typography from '@mui/material/Typography';
import type { Theme } from '@mui/material/styles';
import { IconDownload, IconX } from '@tabler/icons-react';
import { useEffect, useId, useState } from 'react';
import type { ReactNode } from 'react';

import { apiBlob } from '../api/client';
import { ICONTASTE, KARTE_INNENABSTAND, RADIUS_RUND } from '../theme';
import TastenSymbol from './TastenSymbol';
import { weichSx } from './WeicheTaste';

/**
 * Das Vorschaufenster fuer ein Dokument, das ein Weg der Schnittstelle als Bytes herausgibt (Plan
 * #597, E12; vorher der PDF-Teil von {@link AnlageVorschau}, Plan #150, E6, E7, E11).
 *
 * <b>Der Weg wird nicht eingebettet.</b> Dokument- und Inhaltswege antworten mit
 * `Content-Disposition: attachment` und der Sandbox-Regel — ein Rahmen darauf zeigte nichts, ein
 * neues Fenster luede nur herunter, und die Kopfzeilen fuer einen Weg zu lockern waere der falsche
 * Preis (Plan #150, E6). Statt dessen holt das Fenster die Bytes per `apiBlob` und zeigt sie aus
 * einer Objekt-URL: Die traegt keine Antwort-Kopfzeilen, und die Auslieferung bleibt streng.
 *
 * <b>Die Art setzt das Frontend, nicht die Antwort.</b> Der `Content-Type` der Antwort ist kein
 * Versprechen ueber die Bytes (`apiBlob`). Welche Art die Objekt-URL bekommt, sagt der Aufrufer —
 * fuer {@link Dokumentvorschau} fest `application/pdf`. Gesetzt wird sie mit `slice`: Das gibt
 * denselben Inhalt unter neuer Art heraus, ohne ihn zu kopieren.
 *
 * <b>Ein PDF zeigt der Browser selbst</b> (Plan #150, E7): kein eigener Betrachter. Ein
 * beschaedigtes oder geschuetztes PDF meldet sich im Rahmen selbst — darum traegt das Fenster
 * <b>immer</b> „Herunterladen", auch waehrend des Ladens und nach einem Ausfall.
 *
 * <b>Die Objekt-URL wird freigegeben</b>, wenn das Fenster abgebaut wird — der Aufrufer baut es beim
 * Schliessen ab. Eine Antwort, die erst danach eintrifft, legt keine URL mehr an: Sie haette
 * niemanden mehr, der sie freigibt.
 */

const LAEDT = 'Die Datei wird geladen …';
const AUSFALL = 'Die Datei ist gerade nicht zu erreichen. Bitte später erneut versuchen.';

/** Die Art, unter der ein Dokument dieses Fensters angezeigt wird. */
const PDF_ART = 'application/pdf';

/**
 * Die Hoehe des Inhaltsbereichs — fest, damit das Fenster beim Laden nicht springt; ein Anteil der
 * Sichthoehe mit Deckel.
 */
const INHALT_HOEHE = 'min(72vh, 720px)';

/** Die Gestalt der Schliessen-Taste (Vorlage `.icontaste` Z. 67–68). */
function icontasteSx(theme: Theme) {
  return {
    width: ICONTASTE,
    height: ICONTASTE,
    flex: 'none',
    borderRadius: `${RADIUS_RUND}px`,
    border: 0,
    cursor: 'pointer',
    display: 'grid',
    placeItems: 'center',
    color: theme.vars.palette.kupferwolke.textMatt,
    background: theme.vars.palette.kupferwolke.flaecheWeich,
    transition: 'background .15s ease, color .15s ease',
    '&:hover': {
      background: theme.vars.palette.kupferwolke.toenung.pfirsich.flaeche,
      color: theme.vars.palette.kupferwolke.toenung.pfirsich.schrift,
    },
  };
}

/** Was das Fenster ueber den Inhalt weiss. Die URL haengt am Stand, nicht neben ihm. */
type Inhalt =
  | { readonly stand: 'laedt' }
  | { readonly stand: 'ausfall' }
  | { readonly stand: 'da'; readonly url: string };

/**
 * Der Abrufversuch als Ergebnis: die Bytes oder `null` fuer einen Ausfall.
 *
 * Ein Ergebnis und kein Setzen von Zustand — so gibt es im Effekt genau eine Stelle, die nach dem
 * Abbau nichts mehr schreibt (CLAUDE-react.md, Race-Conditions).
 */
async function holen(pfad: string): Promise<Blob | null> {
  try {
    return await apiBlob(pfad, { methode: 'GET' });
  } catch {
    return null;
  }
}

export interface VorschaufensterProps {
  /** Der Weg, der die Bytes herausgibt — auch das Ziel von „Herunterladen". */
  readonly pfad: string;
  /** Der Titel des Fensters. */
  readonly titel: string;
  /** Der Name, unter dem „Herunterladen" die Datei sichert. */
  readonly dateiname: string;
  /** Die Art, unter der die Objekt-URL angelegt wird. */
  readonly art: string;
  /** Ruft der Aufrufer auf, um das Fenster abzubauen — Escape und die Schliessen-Taste loesen es. */
  readonly onSchliessen: () => void;
  /** Zeigt den geladenen Inhalt aus seiner Objekt-URL. */
  readonly zeige: (url: string) => ReactNode;
}

/**
 * Der gemeinsame Rahmen: laden, Objekt-URL anlegen und freigeben, Titel, Schliessen, Herunterladen.
 *
 * Was der Inhalt im Fenster ist, sagt `zeige` — ein PDF-Rahmen in {@link Dokumentvorschau}, ein
 * Bild in {@link AnlageVorschau}. So gibt es den Umgang mit der Objekt-URL genau einmal.
 */
export function Vorschaufenster({
  pfad,
  titel,
  dateiname,
  art,
  onSchliessen,
  zeige,
}: VorschaufensterProps) {
  const titelId = useId();
  const [inhalt, setzeInhalt] = useState<Inhalt>({ stand: 'laedt' });

  useEffect(() => {
    let aktuell = true;
    let angelegt: string | null = null;
    void holen(pfad).then((bytes) => {
      // Nach dem Abbau legt dieser Lauf keine Objekt-URL mehr an — sie bliebe sonst ungenutzt
      // und ungeloescht im Speicher des Browsers liegen.
      if (!aktuell) {
        return;
      }
      if (bytes === null) {
        setzeInhalt({ stand: 'ausfall' });
        return;
      }
      angelegt = URL.createObjectURL(bytes.slice(0, bytes.size, art));
      setzeInhalt({ stand: 'da', url: angelegt });
    });
    return () => {
      aktuell = false;
      if (angelegt !== null) {
        URL.revokeObjectURL(angelegt);
      }
    };
  }, [pfad, art]);

  let ansicht: ReactNode;
  if (inhalt.stand === 'laedt') {
    ansicht = (
      <Typography
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        {LAEDT}
      </Typography>
    );
  } else if (inhalt.stand === 'ausfall') {
    ansicht = <Alert severity="error">{AUSFALL}</Alert>;
  } else {
    ansicht = zeige(inhalt.url);
  }

  return (
    <Dialog open onClose={onSchliessen} fullWidth maxWidth="lg" aria-labelledby={titelId}>
      <Box
        sx={{
          display: 'flex',
          alignItems: 'center',
          gap: '12px',
          padding: `20px 20px 4px ${String(KARTE_INNENABSTAND)}px`,
        }}
      >
        <DialogTitle
          id={titelId}
          sx={{ flex: '1 1 auto', padding: 0, fontSize: 16, wordBreak: 'break-word' }}
        >
          {titel}
        </DialogTitle>
        <Box
          component="button"
          type="button"
          aria-label="Schließen"
          onClick={onSchliessen}
          sx={icontasteSx}
        >
          <IconX size={18} stroke={1.8} aria-hidden />
        </Box>
      </Box>
      <DialogContent
        sx={{ height: INHALT_HOEHE, display: 'grid', placeItems: 'center', overflow: 'hidden' }}
      >
        {ansicht}
      </DialogContent>
      <DialogActions sx={{ padding: '4px 24px 20px' }}>
        <Button component="a" href={pfad} download={dateiname} sx={weichSx}>
          <TastenSymbol>
            <IconDownload size={16} stroke={1.8} />
          </TastenSymbol>
          Herunterladen
        </Button>
      </DialogActions>
    </Dialog>
  );
}

export interface DokumentvorschauProps {
  /** Der Weg, der das PDF herausgibt. */
  readonly pfad: string;
  /** Der Titel des Fensters und des Rahmens. */
  readonly titel: string;
  /** Der Name, unter dem „Herunterladen" die Datei sichert. */
  readonly dateiname: string;
  readonly onSchliessen: () => void;
}

/** Ein PDF im Vorschaufenster, gezeigt vom Betrachter des Browsers. */
export default function Dokumentvorschau({
  pfad,
  titel,
  dateiname,
  onSchliessen,
}: DokumentvorschauProps) {
  return (
    <Vorschaufenster
      pfad={pfad}
      titel={titel}
      dateiname={dateiname}
      art={PDF_ART}
      onSchliessen={onSchliessen}
      zeige={(url) => (
        <Box
          component="iframe"
          src={url}
          title={titel}
          sx={{ width: '100%', height: '100%', border: 0 }}
        />
      )}
    />
  );
}
