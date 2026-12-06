import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Typography from '@mui/material/Typography';
import { IconDownload, IconEye } from '@tabler/icons-react';
import { useState } from 'react';

import { zahlungserinnerungPfad } from '../api/zahlungserinnerungen';
import type { Zahlungserinnerung } from '../api/zahlungserinnerungen';
import { zeitpunktWort } from '../lib/zeitpunkt';
import { RADIUS_KLEIN, ZAHLEN_KLASSE } from '../theme';
import Dokumentvorschau from './Dokumentvorschau';
import Karte from './Karte';
import TastenSymbol from './TastenSymbol';
import { weichSx } from './WeicheTaste';

/**
 * Die Karte „Zahlungserinnerungen" auf der Seite der Rechnung (Plan #597, E12; #511, Kriterien 2,
 * 8, 9, 11, 14).
 *
 * <b>Sie laedt nicht selbst.</b> Die Seite liest die Liste und setzt nach dem Erzeugen den Eintrag
 * aus der Antwort vorn ein (E12) — die Karte zeigt, was sie bekommt. So steht eine neue Erinnerung
 * ohne Neuladen da (Kriterium 2).
 *
 * <b>Ohne Eintrag gibt es die Karte nicht</b> (Kriterium 2). Mit Eintraegen traegt der Titel ihre
 * Anzahl, und die neueste steht zuoberst (Kriterium 8) — die Karte ordnet selbst, statt sich auf
 * die Reihenfolge der Liste zu verlassen.
 *
 * <b>Ansehen und Herunterladen, sonst nichts.</b> Eine abgelegte Erinnerung laesst sich weder
 * aendern noch loeschen (Kriterium 9); die Karte ist darum fuer jede Rolle gleich (Kriterium 14).
 * „Ansehen" oeffnet {@link Dokumentvorschau}: Der Dokumentweg antwortet mit `attachment` und
 * Sandbox-Regel, ein neues Fenster luede nur herunter. „Herunterladen" ist ein Verweis mit
 * `download` und dem Dateinamen der Erinnerung.
 *
 * Jede Taste nennt in ihrem zugaenglichen Namen, zu welcher Erinnerung sie gehoert — zwei Zeilen
 * mit derselben Aufschrift waeren fuer einen Screenreader sonst nicht zu unterscheiden. Der Name
 * beginnt mit der sichtbaren Aufschrift (WCAG 2.5.3).
 */

export interface ZahlungserinnerungenProps {
  /** Die Rechnung, an der die Erinnerungen liegen. */
  readonly rechnungId: number;
  readonly erinnerungen: readonly Zahlungserinnerung[];
}

/** Die Symbolgroesse in den Tasten. */
const SYMBOL = 16;

/** Wie eine Erinnerung in Tasten und Fenstertitel heisst. */
function bezeichnung(erinnerung: Zahlungserinnerung): string {
  return `Zahlungserinnerung vom ${zeitpunktWort(erinnerung.erstelltAm)}`;
}

/** Die neueste zuerst; ein Zeitstempel wird als Zeitpunkt verglichen, nicht als Text. */
function neuesteZuerst(erinnerungen: readonly Zahlungserinnerung[]): readonly Zahlungserinnerung[] {
  return [...erinnerungen].sort(
    (a, b) => Date.parse(b.erstelltAm) - Date.parse(a.erstelltAm),
  );
}

export default function Zahlungserinnerungen({
  rechnungId,
  erinnerungen,
}: ZahlungserinnerungenProps) {
  const [vorschau, setzeVorschau] = useState<Zahlungserinnerung | null>(null);

  if (erinnerungen.length === 0) {
    return null;
  }

  return (
    <Karte titel="Zahlungserinnerungen" anzahl={erinnerungen.length}>
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
        {neuesteZuerst(erinnerungen).map((erinnerung) => (
          <Box
            key={erinnerung.id}
            data-testid="zahlungserinnerung"
            sx={(theme) => ({
              display: 'flex',
              alignItems: 'center',
              gap: '12px',
              flexWrap: 'wrap',
              padding: '8px 12px 8px 16px',
              borderRadius: `${RADIUS_KLEIN}px`,
              background: theme.vars.palette.kupferwolke.flaecheWeich,
            })}
          >
            <Typography
              className={ZAHLEN_KLASSE}
              sx={{ fontSize: 13.5, fontWeight: 500, flex: '1 1 160px' }}
            >
              {zeitpunktWort(erinnerung.erstelltAm)}
            </Typography>
            <Button
              type="button"
              aria-label={`Ansehen: ${bezeichnung(erinnerung)}`}
              onClick={() => {
                setzeVorschau(erinnerung);
              }}
              sx={weichSx}
            >
              <TastenSymbol>
                <IconEye size={SYMBOL} stroke={1.8} />
              </TastenSymbol>
              Ansehen
            </Button>
            <Button
              component="a"
              href={zahlungserinnerungPfad(rechnungId, erinnerung.id)}
              download={erinnerung.dateiname}
              aria-label={`Herunterladen: ${bezeichnung(erinnerung)}`}
              sx={weichSx}
            >
              <TastenSymbol>
                <IconDownload size={SYMBOL} stroke={1.8} />
              </TastenSymbol>
              Herunterladen
            </Button>
          </Box>
        ))}
      </Box>
      {vorschau === null ? null : (
        <Dokumentvorschau
          pfad={zahlungserinnerungPfad(rechnungId, vorschau.id)}
          titel={bezeichnung(vorschau)}
          dateiname={vorschau.dateiname}
          onSchliessen={() => {
            setzeVorschau(null);
          }}
        />
      )}
    </Karte>
  );
}
