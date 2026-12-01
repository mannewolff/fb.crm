import { useMemo } from 'react';

import {
  kommentarAendern,
  kommentarLoeschen,
  kommentarSchreiben,
  kommentareLesen,
} from '../api/kommentare';
import type { Kommentar } from '../api/kommentare';
import Eintragsbereich from './Eintragsbereich';
import type { EintragsTexte, EintragsWege } from './Eintragsbereich';

/**
 * Der Bereich „Kommentare" am Angebot (Issue #140; Plan #141, E10) — eine Huelle um den
 * {@link Eintragsbereich} (Plan #527, E15).
 *
 * Laden, Schreiben, Aendern an Ort und Stelle, Loeschen mit Rueckfrage, Konfliktmeldung, „Deine
 * Eingaben" und Rechte stehen im Baustein; hier stehen nur die Texte, die Wege zum Angebot und die
 * Uebersicht fuer einen inzwischen geloeschten Kommentar (#411, Kriterium 6). Gespeichert wird mit
 * einer weichen Taste: Die eine Kupfertaste der Angebotsansicht ist „Status weiter".
 */

export interface KommentareProps {
  /** Das Angebot, an dem die Kommentare haengen. */
  readonly angebotId: number;
}

const TEXTE: EintragsTexte = {
  titel: 'Kommentare',
  laedt: 'Die Kommentare werden geladen …',
  leer: 'Noch kein Kommentar.',
  feldNeu: 'Neuer Kommentar',
  feldBearbeiten: 'Kommentar bearbeiten',
  taste: 'Kommentar speichern',
  loeschenFrage: 'Der Kommentar wird gelöscht. Das lässt sich nicht zurücknehmen.',
  zuLang: 'Ein Kommentar hat höchstens 2.000 Zeichen.',
  textFehlt: 'Bitte einen Text eingeben.',
  ausfallLesen: 'Die Kommentare sind gerade nicht zu erreichen. Bitte später erneut versuchen.',
  ausfallSpeichern: 'Der Kommentar wurde nicht gespeichert. Bitte später erneut versuchen.',
  ausfallLoeschen: 'Der Kommentar wurde nicht gelöscht. Bitte später erneut versuchen.',
  eintrag: 'Kommentar',
};

/** Wohin „Zur Übersicht" fuehrt, wenn der Kommentar inzwischen geloescht ist (#411, Kriterium 6). */
const UEBERSICHT = '/angebote';

export default function Kommentare({ angebotId }: KommentareProps) {
  // Je Angebot dieselben Wege: Der Baustein liest neu, sobald sich die Angabe aendert.
  const wege = useMemo<EintragsWege<Kommentar>>(
    () => ({
      lesen: async () => (await kommentareLesen(angebotId)).kommentare,
      schreiben: (text) => kommentarSchreiben(angebotId, text),
      aendern: (id, version, text) => kommentarAendern(angebotId, id, version, text),
      loeschen: (id, version) => kommentarLoeschen(angebotId, id, version),
    }),
    [angebotId],
  );
  return <Eintragsbereich texte={TEXTE} wege={wege} kennung="kommentar" uebersicht={UEBERSICHT} />;
}
