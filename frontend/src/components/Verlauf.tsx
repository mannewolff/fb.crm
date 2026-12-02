import TextField from '@mui/material/TextField';
import { useMemo } from 'react';

import type { Ansprechpartner } from '../api/firmen';
import {
  verlaufLesen,
  verlaufseintragAendern,
  verlaufseintragLoeschen,
  verlaufseintragSchreiben,
} from '../api/verlauf';
import type { GenannterAnsprechpartner, Verlaufseintrag } from '../api/verlauf';
import { namensZug } from '../lib/namenszug';
import Eintragsbereich from './Eintragsbereich';
import type { EintragsTexte, EintragsWege, Zusatzfeld } from './Eintragsbereich';

/**
 * Die Karte „Verlauf" an der Firma (Plan #527, E15 bis E19; fachliche Quelle #500) — eine Huelle
 * um den {@link Eintragsbereich}, wie die Kommentare am Angebot.
 *
 * Hier stehen nur die Texte (E18), die Wege zur Firma und die Wahl des Ansprechpartners als
 * Zusatzfeld (E17). Die Karte laedt selbst (E19): Ein Ausfall des Verlaufs meldet nur sie. Eine
 * Uebersicht gibt es nicht (E16): Ist ein Eintrag inzwischen geloescht, bleibt man auf der Seite
 * der Firma, und der Bereich laedt den Verlauf neu.
 *
 * <b>Die Wahl des Ansprechpartners</b> bietet „kein Ansprechpartner" und die aktiven
 * Ansprechpartner der Firma aus den Daten der Seite, ihre Namen nach der einen Namensregel
 * ({@link namensZug}). Gehalten wird der genannte Ansprechpartner, wie die Antwort ihn traegt
 * (E7) — mit Namen und Kennzeichen, nicht nur die Kennung: Beim Aendern steht ein gespeicherter,
 * inzwischen stillgelegter so mit seinem aktuellen Namen und „(stillgelegt)" vorbelegt, auch wenn
 * die Seite ihn nicht kennt. Waehlt man einen anderen, steht er nicht mehr zur Wahl (Kriterium 13).
 */

export interface VerlaufProps {
  /** Die Firma, an der der Verlauf haengt. */
  readonly firmaId: number;
  /** Die Ansprechpartner der Firma aus den Daten der Seite, aktive und stillgelegte. */
  readonly ansprechpartner: readonly Ansprechpartner[];
}

/** Der Wert des Zusatzfeldes: der genannte Ansprechpartner oder `null` fuer keinen. */
type Wahl = GenannterAnsprechpartner | null;

const TEXTE: EintragsTexte = {
  titel: 'Verlauf',
  laedt: 'Der Verlauf wird geladen …',
  leer: 'Noch nichts festgehalten.',
  feldNeu: 'Neuer Eintrag',
  feldBearbeiten: 'Eintrag bearbeiten',
  taste: 'Eintrag speichern',
  loeschenFrage: 'Der Eintrag wird gelöscht. Das lässt sich nicht zurücknehmen.',
  zuLang: 'Ein Eintrag hat höchstens 2.000 Zeichen.',
  textFehlt: 'Bitte einen Text eingeben.',
  ausfallLesen: 'Der Verlauf ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
  ausfallSpeichern: 'Der Eintrag wurde nicht gespeichert. Bitte später erneut versuchen.',
  ausfallLoeschen: 'Der Eintrag wurde nicht gelöscht. Bitte später erneut versuchen.',
  eintrag: 'Eintrag',
};

/** Die Beschriftung der Auswahl — und die Bezeichnung der eigenen Wahl unter „Deine Eingaben". */
const BESCHRIFTUNG = 'Ansprechpartner';

/** Der Eintrag der Auswahl ohne Ansprechpartner. */
const KEINER = 'kein Ansprechpartner';

/** Der Wert der Auswahl fuer „kein Ansprechpartner" — eine native Wahl haelt nur Text. */
const KEINER_WERT = '';

/** Der Name eines genannten Ansprechpartners in der Auswahl, mit Kennzeichen, wenn stillgelegt. */
function wort(person: GenannterAnsprechpartner): string {
  return person.aktiv ? person.name : `${person.name} (stillgelegt)`;
}

/**
 * Das Zusatzfeld zur Wahl des Ansprechpartners (E17).
 *
 * Zur Wahl stehen die aktiven der Seite und, wenn der gehaltene Wert keiner von ihnen ist, er
 * selbst — so bleibt beim Aendern der gespeicherte vorbelegt.
 */
function ansprechpartnerFeld(
  ansprechpartner: readonly Ansprechpartner[],
): Zusatzfeld<Verlaufseintrag, Wahl> {
  const aktive: readonly GenannterAnsprechpartner[] = ansprechpartner
    .filter((person) => person.aktiv)
    .map((person) => ({ id: person.id, name: namensZug(person), aktiv: true }));
  return {
    feld: (wert, setzeWert, fehler) => {
      const zurWahl =
        wert === null || aktive.some((person) => person.id === wert.id)
          ? aktive
          : [...aktive, wert];
      return (
        <TextField
          select
          label={BESCHRIFTUNG}
          value={wert === null ? KEINER_WERT : String(wert.id)}
          onChange={(ereignis) => {
            const gewaehlt = zurWahl.find((person) => String(person.id) === ereignis.target.value);
            setzeWert(gewaehlt ?? null);
          }}
          error={fehler !== undefined}
          helperText={fehler}
          fullWidth
          slotProps={{ select: { native: true }, inputLabel: { shrink: true } }}
        >
          <option value={KEINER_WERT}>{KEINER}</option>
          {zurWahl.map((person) => (
            <option key={person.id} value={person.id}>
              {wort(person)}
            </option>
          ))}
        </TextField>
      );
    },
    zeile: (eintrag) => eintrag.ansprechpartner?.name ?? null,
    startwert: (eintrag) => (eintrag === null ? null : eintrag.ansprechpartner),
    feldname: 'ansprechpartnerId',
    eingabeZeile: (wert) => ({ bezeichnung: BESCHRIFTUNG, wert: wert === null ? KEINER : wert.name }),
  };
}

export default function Verlauf({ firmaId, ansprechpartner }: VerlaufProps) {
  // Je Firma dieselben Wege: Der Baustein liest neu, sobald sich die Angabe aendert.
  const wege = useMemo<EintragsWege<Verlaufseintrag, Wahl>>(
    () => ({
      lesen: async () => (await verlaufLesen(firmaId)).eintraege,
      schreiben: (text, wahl) =>
        verlaufseintragSchreiben(firmaId, { text, ansprechpartnerId: wahl?.id ?? null }),
      aendern: (id, version, text, wahl) =>
        verlaufseintragAendern(firmaId, id, version, { text, ansprechpartnerId: wahl?.id ?? null }),
      loeschen: (id, version) => verlaufseintragLoeschen(firmaId, id, version),
    }),
    [firmaId],
  );
  const zusatz = useMemo(() => ansprechpartnerFeld(ansprechpartner), [ansprechpartner]);
  return <Eintragsbereich texte={TEXTE} wege={wege} kennung="verlaufseintrag" zusatz={zusatz} />;
}
