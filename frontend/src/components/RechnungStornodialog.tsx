import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';
import { useId, useState } from 'react';
import type { ReactNode } from 'react';

import { rechnungStornieren } from '../api/rechnungen';
import type { Rechnung } from '../api/rechnungen';
import { euro } from '../lib/geld';
import { RADIUS_RUND, TASTE_INNENABSTAND } from '../theme';
import StornogrundFeld from './StornogrundFeld';
import WeicheTaste from './WeicheTaste';

/** Die Aufschrift der bestaetigenden Taste — und des Eintrags im Menue ⋯ der Seite. */
export const STORNIEREN = 'Stornieren';

export interface RechnungStornodialogProps {
  /** Die gezeigte Rechnung: Bruttobetrag fuer die Rueckfrage, Kennung und Stand fuer das Storno. */
  readonly rechnung: Rechnung;
  /** Wie die Seite die Rechnung nennt, mit ihrer Nummer — etwa „Rechnung 0007-2026". */
  readonly bezeichnung: string;
  /** Nimmt die Antwort auf — die Ursprungsrechnung im Zustand „Storniert". */
  readonly onStorniert: (neu: Rechnung) => void;
  /** Nimmt die Abweisung auf, ungeprueft; was sie bedeutet, zeigt die Seite. */
  readonly onAbgewiesen: (ursache: unknown) => void;
  /** Schliesst den Dialog. */
  readonly onEnde: () => void;
  /** Die Meldung zur letzten Abweisung, die die Seite hineingibt. */
  readonly children?: ReactNode;
}

/**
 * Die Rueckfrage vor dem Storno einer gestellten Rechnung (Plan #514, E12; #509, Kriterien 2, 4,
 * 21 und 23).
 *
 * Sie nennt Nummer und Bruttobetrag und sagt, dass sich das Storno nicht zuruecknehmen laesst. Das
 * Feld fuer den Grund ist {@link StornogrundFeld}, dasselbe wie am Angebot.
 *
 * <b>Sie schliesst erst nach dem Erfolg</b> — anders als der Stornodialog des Angebots, der vor dem
 * Senden schliesst. Wird das Storno abgewiesen, weil sich die Rechnung inzwischen geaendert hat,
 * weil eine Angabe fehlt oder weil die Nummer schon vergeben ist, bleibt sie mit dem eingegebenen
 * Grund offen (Kriterium 21), und die Meldung steht <b>in ihr</b>: Hinter einem offenen Dialog ist
 * die Seite fuer Tastatur und Vorleser verborgen, eine Meldung dort erreichte niemanden. Welche
 * Meldung es ist, entscheidet die Seite — sie gibt sie als `children` herein, mit denselben
 * Bausteinen wie beim Stellen.
 *
 * <b>Solange das Storno laeuft, ist nichts zu waehlen</b>, auch das Schliessen nicht: Ein Dialog,
 * der mitten im Storno verschwaende, liesse offen, ob es geschehen ist.
 *
 * Ein leeres Feld heisst „ohne Grund" und geht als `null` hinaus, auch eines aus blossem Leerraum —
 * aus demselben Grund wie am Angebot: Der Server nimmt einen leeren Grund nicht an.
 */
export default function RechnungStornodialog({
  rechnung,
  bezeichnung,
  onStorniert,
  onAbgewiesen,
  onEnde,
  children,
}: RechnungStornodialogProps) {
  const titelId = useId();
  const [grund, setzeGrund] = useState('');
  const [laeuft, setzeLaeuft] = useState(false);

  const stornieren = async () => {
    setzeLaeuft(true);
    try {
      const neu = await rechnungStornieren(
        rechnung.id,
        rechnung.version,
        grund.trim() === '' ? null : grund,
      );
      onStorniert(neu);
      onEnde();
    } catch (ursache) {
      onAbgewiesen(ursache);
      setzeLaeuft(false);
    }
  };

  return (
    <Dialog
      open
      onClose={laeuft ? undefined : onEnde}
      fullWidth
      maxWidth="sm"
      aria-labelledby={titelId}
    >
      <DialogTitle id={titelId}>{`${bezeichnung} stornieren`}</DialogTitle>
      <DialogContent sx={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
        {children}
        <DialogContentText>
          {`${bezeichnung} über ${euro(rechnung.bruttoInCent)} wird storniert: fb.crm schreibt dazu eine Stornorechnung mit der nächsten Nummer, und die Mengen sind am Angebot wieder offen. Das Storno lässt sich nicht zurücknehmen.`}
        </DialogContentText>
        <StornogrundFeld wert={grund} setzeWert={setzeGrund} />
      </DialogContent>
      <DialogActions sx={{ padding: '4px 24px 20px', gap: '10px' }}>
        <WeicheTaste onClick={onEnde} disabled={laeuft}>
          Abbrechen
        </WeicheTaste>
        <Button
          type="button"
          disabled={laeuft}
          onClick={() => {
            void stornieren();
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
          {STORNIEREN}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
