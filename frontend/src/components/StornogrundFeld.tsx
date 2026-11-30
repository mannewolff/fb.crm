import TextField from '@mui/material/TextField';

/**
 * Die hoechste Laenge des Grundes — dieselbe wie im Server (`AngebotStornoRequest` und
 * `RechnungStornoRequest`).
 */
export const STORNOGRUND_LAENGE = 2000;

interface StornogrundFeldProps {
  readonly wert: string;
  readonly setzeWert: (wert: string) => void;
}

/**
 * Das freiwillige Feld „Grund (freiwillig)" der Rueckfragen zum Stornieren — am Angebot wie an der
 * Rechnung (Plan #514, E12). Es ist kontrolliert: Den Wert und was ein leerer Grund bedeutet,
 * bestimmt der Dialog, der es traegt.
 */
export default function StornogrundFeld({ wert, setzeWert }: StornogrundFeldProps) {
  return (
    <TextField
      label="Grund (freiwillig)"
      value={wert}
      onChange={(ereignis) => {
        setzeWert(ereignis.target.value);
      }}
      fullWidth
      slotProps={{ inputLabel: { shrink: true }, htmlInput: { maxLength: STORNOGRUND_LAENGE } }}
    />
  );
}
