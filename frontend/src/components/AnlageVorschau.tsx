import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import { useState } from 'react';

import { anlageInhaltPfad } from '../api/anlagen';
import type { Anlage, Vorschauart } from '../api/anlagen';
import Dokumentvorschau, { Vorschaufenster } from './Dokumentvorschau';

/**
 * Das Vorschaufenster einer Anlage: ein Bild oder ein PDF ueber der Angebotsansicht
 * (Issue #148, Kriterium 15; Plan #150, E6, E7, E11).
 *
 * <b>Fenster, Laden und Objekt-URL stehen in {@link Dokumentvorschau}</b> (Plan #597, E12): Ein PDF
 * zeigt diese Komponente ueber `Dokumentvorschau`, ein Bild ueber denselben Rahmen
 * ({@link Vorschaufenster}). Was folgt, gilt dort unveraendert.
 *
 * <b>Der Inhaltsweg wird nicht eingebettet.</b> Er antwortet mit `Content-Disposition: attachment`,
 * `Content-Security-Policy: sandbox` und `X-Frame-Options: DENY` — ein Rahmen darauf zeigte nichts,
 * und die Kopfzeilen fuer diesen einen Weg zu lockern waere der falsche Preis (E6). Statt dessen
 * holt das Fenster die Bytes per `fetch` und zeigt sie aus einer Objekt-URL: Die traegt keine
 * Antwort-Kopfzeilen, und die Auslieferung bleibt unveraendert streng.
 *
 * <b>Die Art setzt das Frontend, nicht die Antwort.</b> Der `Content-Type` des Inhaltswegs folgt
 * der am Inhalt erkannten Vorschauart und ist kein Versprechen ueber die Bytes (`apiBlob`). Welche
 * Art die Objekt-URL bekommt, entscheidet darum {@link BILD_ART} bzw. fuer ein PDF
 * {@link Dokumentvorschau} — der Betrachter des Browsers
 * folgt ihr, und ein PDF soll als PDF geoeffnet werden, nicht als das, was die Antwort behauptet.
 * Gesetzt wird sie mit `slice`: Das gibt denselben Inhalt unter neuer Art heraus, ohne ihn zu
 * kopieren.
 *
 * <b>Ein PDF zeigt der Browser selbst</b> (E7, Entscheid Manne 2026-09-30): kein eigener
 * Betrachter, kein pdf.js nahe der Chunk-Grenze. Ein beschaedigtes oder geschuetztes PDF meldet
 * sich im Rahmen mit der eigenen Meldung oder Passwortabfrage — darum traegt das Fenster
 * <b>immer</b> „Herunterladen", auch waehrend des Ladens und nach einem Ausfall: Was sich hier
 * nicht ansehen laesst, laesst sich wenigstens sichern.
 *
 * <b>Ohne Vorschauart gibt es die Komponente nicht</b> ({@link AnlageMitVorschau}). Die Art der
 * Anzeige folgt allein ihr; so gibt es keinen Zweig „Vorschau ohne Vorschauart", der im Fenster
 * eine leere Flaeche zeigte.
 *
 * <b>Die Objekt-URL wird freigegeben</b>, wenn das Fenster abgebaut wird — und der Aufrufer baut es
 * beim Schliessen ab ({@link Anlagen}). Eine Antwort, die erst danach eintrifft, legt keine URL
 * mehr an: Sie haette niemanden mehr, der sie freigibt, und der Inhalt bliebe bis zum Neuladen der
 * Seite im Speicher des Browsers.
 */

/**
 * Eine Anlage, zu der es eine Vorschau gibt — `vorschauArt` ist belegt.
 *
 * Der Typ traegt die Bedingung, nicht der Rumpf der Komponente: Der Aufrufer entscheidet ohnehin
 * schon, ob er „Anzeigen" anbietet, und eine zweite Pruefung hier waere ein Zweig ohne Fall.
 */
export interface AnlageMitVorschau extends Omit<Anlage, 'vorschauArt'> {
  readonly vorschauArt: Vorschauart;
}

export interface AnlageVorschauProps {
  /** Das Angebot, an dem die Anlage haengt. */
  readonly angebotId: number;
  readonly anlage: AnlageMitVorschau;
  /** Ruft der Aufrufer auf, um das Fenster abzubauen — Escape und die Schliessen-Taste loesen es. */
  readonly onSchliessen: () => void;
}

const BILD_AUSFALL = 'Das Bild lässt sich nicht anzeigen.';

/** Die Art, unter der ein Bild angezeigt wird — je Vorschauart eine, fest im Frontend. */
const BILD_ART: Readonly<Record<Exclude<Vorschauart, 'PDF'>, string>> = {
  PNG: 'image/png',
  JPEG: 'image/jpeg',
  GIF: 'image/gif',
  WEBP: 'image/webp',
};

/**
 * Das geladene Bild — mit eigener Meldung, wenn der Browser es nicht darstellen kann.
 *
 * Eine eigene Komponente, damit der Ausfall des Bildes am Bild haengt und nicht am Fenster.
 */
function Bild({ url, name }: { readonly url: string; readonly name: string }) {
  const [ausfall, setzeAusfall] = useState(false);
  if (ausfall) {
    return <Alert severity="error">{BILD_AUSFALL}</Alert>;
  }
  return (
    <Box
      component="img"
      src={url}
      alt={name}
      onError={() => {
        setzeAusfall(true);
      }}
      sx={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain' }}
    />
  );
}

export default function AnlageVorschau({
  angebotId,
  anlage,
  onSchliessen,
}: AnlageVorschauProps) {
  const { id: anlageId, dateiName, vorschauArt } = anlage;
  const pfad = anlageInhaltPfad(angebotId, anlageId);

  if (vorschauArt === 'PDF') {
    return (
      <Dokumentvorschau
        pfad={pfad}
        titel={dateiName}
        dateiname={dateiName}
        onSchliessen={onSchliessen}
      />
    );
  }
  return (
    <Vorschaufenster
      pfad={pfad}
      titel={dateiName}
      dateiname={dateiName}
      art={BILD_ART[vorschauArt]}
      onSchliessen={onSchliessen}
      zeige={(url) => <Bild url={url} name={dateiName} />}
    />
  );
}
