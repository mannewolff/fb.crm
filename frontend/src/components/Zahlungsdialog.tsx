import Alert from '@mui/material/Alert';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import TextField from '@mui/material/TextField';
import { useId, useState } from 'react';
import type { FormEvent } from 'react';

import { feldMeldungen, istBearbeitungskonflikt, serverMeldung } from '../lib/apifehler';
import { meldungAm } from '../lib/feldmeldung';
import { heuteInDeutschland } from '../lib/tag';
import { ZAHLEN_KLASSE } from '../theme';
import Konfliktmeldung from './Konfliktmeldung';
import KupferTaste from './KupferTaste';
import WeicheTaste from './WeicheTaste';

/** Die Aufschrift der bestaetigenden Taste — dieselbe wie die der Taste auf der Seite. */
export const ALS_BEZAHLT_MARKIEREN = 'Als bezahlt markieren';

/** Was unter dem leeren Feld steht: Das Zahlungsdatum ist Pflicht (#507, Kriterium 11). */
export const ZAHLUNGSDATUM_FEHLT = 'Bitte ein Zahlungsdatum angeben.';

/** Der Satz, wo keine Antwort des Servers ankam. */
export const ZAHLUNG_AUSFALL = 'Das Zahlungsdatum konnte nicht gespeichert werden.';

/** Das Feld des Servers, an dem er ein abgewiesenes Zahlungsdatum meldet (Plan #587, E4). */
const FELD = 'bezahltAm';

export interface ZahlungsdialogProps {
  /** Wie die Seite die Rechnung nennt, mit ihrer Nummer — etwa „Rechnung 0007-2026". */
  readonly bezeichnung: string;
  /**
   * Markiert die Rechnung mit diesem Zahlungsdatum als bezahlt und nimmt die Antwort auf — der
   * Aufruf der Seite. Erfuellt sich das Versprechen, schliesst der Dialog; scheitert es, zeigt er
   * die Abweisung.
   */
  readonly bestaetigen: (bezahltAm: string) => Promise<unknown>;
  /** Holt nach einem Bearbeitungskonflikt den Stand des Servers in die Seite. */
  readonly onNeuLaden: () => void;
  /** Der Weg zur Uebersicht, wenn die Rechnung inzwischen geloescht ist. */
  readonly uebersicht?: string;
  /** Schliesst den Dialog. */
  readonly onEnde: () => void;
}

/**
 * Die Rueckfrage nach dem Zahlungsdatum beim Markieren als bezahlt (Plan #587, E14; #507,
 * Kriterien 11, 12 und 18) — fuer die gestellte wie fuer die nachgetragene Rechnung.
 *
 * <b>Der Dialog ruft die Schnittstelle nicht selbst</b>: Die Seite gibt ihm mit `bestaetigen` ihren
 * Aufruf herein, so nutzen beide Rechnungsarten denselben Dialog mit je ihrem Weg — das Muster des
 * {@link RechnungStornodialog}.
 *
 * <b>Vorbelegt mit dem heutigen Tag nach deutscher Zeit</b> ({@link heuteInDeutschland}): Der
 * Server prueft „nicht in der Zukunft" an demselben Tag (#507, Kriterium 2). Das Feld ist Pflicht;
 * ein leeres geht nicht hinaus, sondern sagt, was fehlt.
 *
 * <b>Er schliesst erst nach dem Erfolg.</b> Weist der Server ab, bleibt er mit dem eingegebenen
 * Datum offen, und die Meldung steht <b>in ihm</b> — hinter einem offenen Dialog erreichte sie
 * niemanden: die Meldung am Feld (`bezahltAm`, Kriterium 12) als Hilfetext, der
 * Bearbeitungskonflikt als {@link Konfliktmeldung} mit „Neu laden" (Kriterium 18), jede andere
 * Abweisung mit dem Satz des Servers. „Neu laden" holt den Stand in die Seite und schliesst; danach
 * waehlt man die Taste erneut, wenn sie noch passt.
 *
 * <b>Solange das Markieren laeuft, ist nichts zu waehlen</b>, auch das Schliessen nicht: Ein Dialog,
 * der mitten im Speichern verschwaende, liesse offen, ob es geschehen ist.
 */
export default function Zahlungsdialog({
  bezeichnung,
  bestaetigen,
  onNeuLaden,
  uebersicht,
  onEnde,
}: ZahlungsdialogProps) {
  const titelId = useId();
  const [bezahltAm, setzeBezahltAm] = useState(heuteInDeutschland);
  const [feldFehler, setzeFeldFehler] = useState<string | undefined>(undefined);
  const [abweisung, setzeAbweisung] = useState<unknown>(null);
  const [fehler, setzeFehler] = useState<string | null>(null);
  const [laeuft, setzeLaeuft] = useState(false);

  const markieren = async () => {
    setzeAbweisung(null);
    setzeFehler(null);
    if (bezahltAm === '') {
      setzeFeldFehler(ZAHLUNGSDATUM_FEHLT);
      return;
    }
    setzeFeldFehler(undefined);
    setzeLaeuft(true);
    try {
      await bestaetigen(bezahltAm);
      onEnde();
    } catch (ursache) {
      setzeLaeuft(false);
      if (istBearbeitungskonflikt(ursache)) {
        setzeAbweisung(ursache);
        return;
      }
      const amFeld = meldungAm(feldMeldungen(ursache), FELD);
      if (amFeld === undefined) {
        setzeFehler(serverMeldung(ursache, ZAHLUNG_AUSFALL));
      } else {
        setzeFeldFehler(amFeld);
      }
    }
  };

  const absenden = (ereignis: FormEvent<HTMLFormElement>) => {
    ereignis.preventDefault();
    void markieren();
  };

  return (
    <Dialog
      open
      onClose={laeuft ? undefined : onEnde}
      fullWidth
      maxWidth="xs"
      aria-labelledby={titelId}
    >
      <form noValidate onSubmit={absenden}>
        <DialogTitle id={titelId}>{`${bezeichnung} als bezahlt markieren`}</DialogTitle>
        <DialogContent sx={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
          {fehler === null ? null : <Alert severity="error">{fehler}</Alert>}
          <Konfliktmeldung
            ursache={abweisung}
            onNeuLaden={() => {
              onNeuLaden();
              onEnde();
            }}
            uebersicht={uebersicht}
          />
          <TextField
            label="Zahlungsdatum"
            type="date"
            value={bezahltAm}
            onChange={(ereignis) => {
              setzeBezahltAm(ereignis.target.value);
              setzeFeldFehler(undefined);
            }}
            error={feldFehler !== undefined}
            helperText={feldFehler}
            required
            fullWidth
            disabled={laeuft}
            sx={{ marginTop: '6px' }}
            slotProps={{ inputLabel: { shrink: true }, htmlInput: { className: ZAHLEN_KLASSE } }}
          />
        </DialogContent>
        <DialogActions sx={{ padding: '4px 24px 20px', gap: '10px' }}>
          <WeicheTaste onClick={onEnde} disabled={laeuft}>
            Abbrechen
          </WeicheTaste>
          <KupferTaste disabled={laeuft}>{ALS_BEZAHLT_MARKIEREN}</KupferTaste>
        </DialogActions>
      </form>
    </Dialog>
  );
}
