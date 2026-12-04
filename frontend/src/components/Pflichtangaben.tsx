import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Link from '@mui/material/Link';
import Typography from '@mui/material/Typography';
import { Link as RouterLink } from 'react-router-dom';

import type { FieldErrors } from '../api/client';

/**
 * Die Woerter zu den Feldern, die der Server fuer einen Beleg vermisst (`Belegpflichtangaben`,
 * `Angebotspflichtangaben`).
 *
 * Ohne sie staende fuenfmal derselbe Satz da und niemand wuesste, welche Angabe gemeint ist. Was
 * hier fehlt, erscheint mit seinem Feldnamen: Eine Pflichtangabe, die das Backend spaeter
 * hinzunimmt, soll sichtbar bleiben und nicht aus der Liste fallen.
 */
const ANGABE_WORT: ReadonlyMap<string, string> = new Map([
  ['name', 'Name'],
  ['strasse', 'Straße und Hausnummer'],
  ['plz', 'Postleitzahl'],
  ['ort', 'Ort'],
  ['iban', 'IBAN'],
  ['kontoinhaber', 'Kontoinhaber'],
  ['steuernummer', 'Steuernummer'],
  ['firma.name', 'Name der Firma'],
  ['firma.strasse', 'Straße und Hausnummer der Firma'],
  ['firma.plz', 'Postleitzahl der Firma'],
  ['firma.ort', 'Ort der Firma'],
  // Nur beim Grund „Geschäftskunde im EU-Ausland" (Plan #544, E9).
  ['umsatzsteuerId', 'USt-IdNr.'],
  ['firma.umsatzsteuerId', 'USt-IdNr. der Firma'],
]);

/** Wie der Verweis zur Firma heisst, wo ihr Name nicht mitkommt. */
const OHNE_FIRMENNAME = 'der Firma';

export interface PflichtangabenProps {
  /** Der Satz ueber der Liste — er sagt, wofuer die Angaben fehlen. */
  readonly ueberschrift: string;
  /** Die fehlenden Angaben, wie der Server sie feldweise meldet. */
  readonly felder: FieldErrors;
  /** Die Firma, bei der zu ergaenzen ist. Ohne sie steht kein Verweis zur Firma. */
  readonly firmaId?: number;
  /** Der Name der Firma als Aufschrift ihres Verweises; ohne ihn heisst er „der Firma". */
  readonly firmaName?: string;
  /** Der Griff fuer die Proben der Seite. */
  readonly testId: string;
}

/**
 * Die Angaben, die der Server fuer einen Beleg vermisst (#160, Kriterium 13; #504, Kriterium 15;
 * Plan #578, E18).
 *
 * Er weist alle fehlenden auf einmal ab, und sie liegen an zwei Orten — bei den eigenen Angaben
 * und bei der Firma. Beide Wege stehen darum unter der Liste: Wer fuenf Angaben nachtragen muss,
 * soll nicht erst suchen, wo sie stehen. Gemeinsam fuer Rechnung und Angebotsdokument, damit
 * {@link ANGABE_WORT} nur einmal steht; wofuer die Angaben fehlen, sagt die Seite mit
 * `ueberschrift`.
 */
export default function Pflichtangaben({
  ueberschrift,
  felder,
  firmaId,
  firmaName = OHNE_FIRMENNAME,
  testId,
}: PflichtangabenProps) {
  return (
    <Alert severity="error" data-testid={testId}>
      <Typography sx={{ fontSize: 13.5 }}>{ueberschrift}</Typography>
      <Box component="ul" sx={{ margin: '6px 0', paddingLeft: '20px', fontSize: 13.5 }}>
        {Object.entries(felder).map(([feld, meldungen]) => (
          <Box component="li" key={feld}>
            {`${ANGABE_WORT.get(feld) ?? feld} — ${meldungen.join(' ')}`}
          </Box>
        ))}
      </Box>
      <Typography sx={{ fontSize: 13.5 }}>
        {'Zu ergänzen unter '}
        <Link component={RouterLink} to="/eigene-angaben" underline="hover">
          Eigene Angaben
        </Link>
        {firmaId === undefined ? null : (
          <>
            {' und bei '}
            <Link component={RouterLink} to={`/firmen/${String(firmaId)}`} underline="hover">
              {firmaName}
            </Link>
          </>
        )}
        .
      </Typography>
    </Alert>
  );
}
