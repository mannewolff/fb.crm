import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { IconPencil, IconTrash } from '@tabler/icons-react';
import { useEffect, useState } from 'react';
import type { ReactNode } from 'react';

import { useRechte } from '../auth/rechte';
import { feldMeldungen, istBearbeitungskonflikt, konfliktAngaben } from '../lib/apifehler';
import { meldungAm } from '../lib/feldmeldung';
import { zeitpunktWort } from '../lib/zeitpunkt';
import { RADIUS_KLEIN, ZAHLEN_KLASSE } from '../theme';
import AktionsMenue from './AktionsMenue';
import EigeneEingaben from './EigeneEingaben';
import type { EigeneEingabe } from './EigeneEingaben';
import Karte from './Karte';
import Konfliktmeldung from './Konfliktmeldung';
import WeicheTaste from './WeicheTaste';

/**
 * Eine Karte mit Eintraegen aus freiem Text: die Kommentare am Angebot, der Verlauf an der Firma
 * (Plan #527, E15; herausgeloest aus `Kommentare.tsx`, Issue #140, Plan #141, E10).
 *
 * Der Baustein weiss nichts von Angebot oder Firma: Die Huelle gibt ihm die Texte, die vier Wege
 * und wahlweise die Uebersicht fuer den Fall „gelöscht" mit. So bleibt jede Huelle mit ihren Typen
 * pruefbar, und zwei Abschriften koennen nicht auseinanderlaufen.
 *
 * <b>Er laedt selbst.</b> Der Bestand kommt nicht mit dem Objekt, an dem er haengt, und ein Wechsel
 * in der Seite soll ihn nicht neu laden — laege das Laden in der Seite, truege sie den Zustand und
 * die Fehlerpfade zweier unabhaengiger Wege. Damit bleibt er eine Ausnahme mit Grund unter
 * `components/` (Muster sonst: „Seite laedt, Baustein zeigt", etwa {@link Angebotsliste}). Gelesen
 * wird neu, sobald die Huelle andere Wege uebergibt; sie haelt sie darum je Objekt fest.
 *
 * <b>Keine Kupfertaste.</b> Gespeichert wird mit einer weichen Taste: Die eine Kupfertaste gehoert
 * der Seite (CLAUDE-design.md, „Tasten").
 *
 * <b>Loeschen steht im ⋯-Menue</b> und fragt vorher nach — folgenreiches steht nie gleichrangig
 * neben dem Harmlosen. Bearbeitet wird an Ort und Stelle: ein Feld an der Stelle des Textes, mit
 * „Speichern" und „Abbrechen". Der Zeitpunkt bleibt dabei stehen, ein Hinweis „bearbeitet" gibt es
 * nicht.
 *
 * <b>Der Text wird vor dem Senden am Rand abgeschnitten</b>, und gemessen wird der abgeschnittene
 * Text (Plan #141, E7): Fuer den Nutzer zaehlt, was gespeichert wird. Scheitert die Pruefung, steht
 * die Meldung am Feld und der Text bleibt stehen. Eine Feldmeldung des Servers landet an derselben
 * Stelle; jeder andere Fehlschlag steht als Meldung im Bereich. Angezeigt wird der Text mit
 * `white-space: pre-wrap`, damit Zeilenumbrueche sichtbar bleiben.
 *
 * <b>Jeder Eintrag nennt seinen Verfasser</b> (Kriterium 11 von #409) — den Namen, den der Server
 * mitschickt. <b>Ohne Schreibrecht</b> fehlen Formular und ⋯-Menue ganz (Kriterium 10 von #409,
 * Plan #414, A10): Wer nur liest, sieht die Eintraege und keine Taste, die ins Leere fuehrte.
 *
 * <b>Aendern und Loeschen beruhen auf dem gelesenen Stand</b> (#411; Plan #415, E8, E12). Jeder
 * Eintrag traegt seine eigene Version, und der Bereich legt sie beim Aendern und Loeschen vor; ein
 * neuer Eintrag legt keine vor. Weist der Server ab, steht die {@link Konfliktmeldung} ueber dem
 * Formular, und der eigene Text bleibt im Feld. „Neu laden" holt die Eintraege samt neuer
 * Versionen, setzt den Stand des Servers ins offene Feld und stellt den eigenen Text daneben in
 * {@link EigeneEingaben}, bis „Verwerfen" gewaehlt wird. Ist der Eintrag inzwischen geloescht, gibt
 * es nichts neu zu laden: Mit einer Uebersicht fuehrt „Zur Übersicht" dorthin, und der eigene Text
 * bleibt im Feld zum Kopieren.
 *
 * <b>Ohne Uebersicht bleibt man, wo man ist</b> (Plan #527, E16): Im Fall „gelöscht" laedt der
 * Bereich seine Liste selbst neu und schliesst das Feld. Die Meldung bleibt nach dem Neuladen
 * stehen, bis der naechste Schritt — Schreiben, Aendern, Loeschen — sie abloest; „Deine Eingaben"
 * erscheint nur, wenn ein Feld offen war.
 *
 * <b>Das Zusatzfeld ist wahlweise</b> (Plan #527, E17) — beim Verlauf die Wahl des
 * Ansprechpartners. Der Baustein haelt nur den Wert und reicht ihn an Schreiben und Aendern weiter;
 * was er bedeutet, wie er gezeichnet und am Eintrag genannt wird, sagt die Huelle mit
 * {@link Zusatzfeld}. Eine Feldmeldung des Servers zum Zusatzfeld steht an ihm, wie die zum Text
 * am Text, und im Fall „geändert" steht der eigene Wert neben dem eigenen Text unter „Deine
 * Eingaben" (#411, Kriterium 3: Feld fuer Feld).
 */

/** Was der Baustein von einem Eintrag braucht — Kommentar und Verlaufseintrag tragen es beide. */
export interface Eintrag {
  readonly id: number;
  readonly text: string;
  /** Zeitpunkt der Anlage als Zeitstempel-Text, wie Jackson einen `Instant` schreibt. */
  readonly createdAt: string;
  /** Der aktuelle Anzeigename des Kontos, das ihn geschrieben hat. */
  readonly verfasser: string;
  /** Der Stand des Eintrags; Aendern und Loeschen legen ihn vor (Plan #415, E8). */
  readonly version: number;
}

/**
 * Was ein Zusatzfeld halten darf — alles ausser `undefined`, das im Baustein „kein Zusatzfeld"
 * heisst. „Nichts gewaehlt" ist darum `null`.
 */
export type Zusatzwert = string | number | boolean | object | null;

/**
 * Ein wahlweises Feld neben dem Text, beim Verlauf die Wahl des Ansprechpartners (Plan #527, E17).
 *
 * Die Huelle haelt die Wahlregel, der Baustein nur den Wert: So bleibt er frei vom Ansprechpartner.
 */
export interface Zusatzfeld<E extends Eintrag, W extends Zusatzwert> {
  /** Zeichnet das Feld beim Schreiben und beim Aendern, mit der Meldung am Feld, wenn es eine gibt. */
  readonly feld: (
    wert: W,
    setzeWert: (wert: W) => void,
    fehler: string | undefined,
  ) => ReactNode;
  /** Die Zeile am Eintrag unter Verfasser und Zeitpunkt, oder `null` fuer keine. */
  readonly zeile: (eintrag: E) => string | null;
  /** Der Wert beim Oeffnen: fuer einen neuen Eintrag (`null`) und beim Aendern eines vorhandenen. */
  readonly startwert: (eintrag: E | null) => W;
  /** Der Name des Feldes in den Feldmeldungen des Servers (`fieldErrors`). */
  readonly feldname: string;
  /** Die Zeile unter „Deine Eingaben" fuer den eigenen Wert. */
  readonly eingabeZeile: (wert: W) => EigeneEingabe;
}

/** Die vier Wege zum Server, gebunden an das Objekt, an dem die Eintraege haengen. */
export interface EintragsWege<E extends Eintrag, W extends Zusatzwert = null> {
  /** Die Eintraege, neuester zuerst — der Bereich sortiert nicht nach. */
  readonly lesen: () => Promise<readonly E[]>;
  /**
   * Schreibt einen Eintrag ohne Stand; die Antwort traegt ihn samt Kennung und Zeitpunkt. Der
   * Zusatzwert ist `undefined`, wenn es kein Zusatzfeld gibt.
   */
  readonly schreiben: (text: string, zusatz?: W) => Promise<E>;
  /** Aendert Text und Zusatzwert auf dem vorgelegten Stand; der Zeitpunkt bleibt. */
  readonly aendern: (id: number, version: number, text: string, zusatz?: W) => Promise<E>;
  /** Loescht den Eintrag auf dem vorgelegten Stand. */
  readonly loeschen: (id: number, version: number) => Promise<void>;
}

/** Die Texte der Karte; der Bereich setzt keinen eigenen fachlichen Text. */
export interface EintragsTexte {
  /** Ueberschrift der Karte. */
  readonly titel: string;
  /** Hinweis, solange der Bestand geladen wird. */
  readonly laedt: string;
  /** Satz, wenn es keinen Eintrag gibt. */
  readonly leer: string;
  /** Beschriftung des Feldes fuer einen neuen Eintrag. */
  readonly feldNeu: string;
  /** Beschriftung des Feldes beim Aendern. */
  readonly feldBearbeiten: string;
  /** Beschriftung der Taste, die einen neuen Eintrag speichert. */
  readonly taste: string;
  /** Rueckfrage vor dem Loeschen. */
  readonly loeschenFrage: string;
  /** Meldung am Feld, wenn der Text die Grenze ueberschreitet. */
  readonly zuLang: string;
  /** Meldung am Feld, wenn der Text leer ist. */
  readonly textFehlt: string;
  readonly ausfallLesen: string;
  readonly ausfallSpeichern: string;
  readonly ausfallLoeschen: string;
  /**
   * Das Wort fuer einen Eintrag: im ⋯-Menue („Aktionen für <eintrag> vom …") und als Bezeichnung
   * des eigenen Textes unter „Deine Eingaben".
   */
  readonly eintrag: string;
}

export interface EintragsbereichProps<E extends Eintrag, W extends Zusatzwert = null> {
  readonly texte: EintragsTexte;
  /** Die Wege; eine neue Angabe liest den Bestand neu, die Huelle haelt sie darum je Objekt fest. */
  readonly wege: EintragsWege<E, W>;
  /** Der Anfang der Testkennungen: `<kennung>`, `<kennung>-text`, `-verfasser`, `-zeit`. */
  readonly kennung: string;
  /**
   * Wohin „Zur Übersicht" fuehrt, wenn der Eintrag inzwischen geloescht ist; wahlweise. Ohne sie
   * laedt der Bereich im Fall „gelöscht" selbst neu.
   */
  readonly uebersicht?: string;
  /** Ein Feld neben dem Text; wahlweise. */
  readonly zusatz?: Zusatzfeld<E, W>;
}

/** Die Grenze fuer einen Eintrag — dieselbe Zahl traegt `@Size` an den Requests im Backend. */
const GRENZE = 2000;

/** Die Symbolgroesse in den Menueeintraegen (wie in {@link FirmaPage}). */
const SYMBOL = 16;

/** Was der Bereich ueber seinen Bestand weiss. */
type Stand = 'laedt' | 'gelesen' | 'ausfall';

/**
 * Der offene Bearbeitungsplatz: welcher Eintrag auf welchem Stand, welcher Text und Zusatzwert,
 * welche Meldungen.
 */
interface Bearbeitung<W> {
  readonly id: number;
  /**
   * Der Stand, auf dem der Text im Feld beruht — gesetzt beim Oeffnen und beim „Neu laden", das
   * den Stand des Servers ins Feld setzt, sonst nie. Ein Neuladen der Liste aus anderem Anlass
   * aendert ihn nicht: Sonst legte „Speichern" den eigenen alten Text auf einem neueren Stand vor,
   * und fremde Aenderungen gingen ohne Konfliktmeldung verloren (Issue #557).
   */
  readonly version: number;
  readonly text: string;
  readonly fehler?: string;
  /** `undefined` ohne Zusatzfeld. */
  readonly zusatz: W | undefined;
  readonly zusatzFehler?: string;
}

/** Der bereinigte Text und, wenn er so nicht geht, die Meldung dazu. */
function pruefe(
  roh: string,
  texte: EintragsTexte,
): { readonly text: string; readonly fehler?: string } {
  const text = roh.trim();
  if (text === '') {
    return { text, fehler: texte.textFehlt };
  }
  if (text.length > GRENZE) {
    return { text, fehler: texte.zuLang };
  }
  return { text };
}

/**
 * Der Leseversuch als Ergebnis: die Eintraege oder `null` fuer einen Ausfall.
 *
 * Ein Ergebnis und kein Setzen von Zustand — so gibt es im Effekt genau eine Stelle, die nach dem
 * Ausbau nichts mehr schreibt (CLAUDE-react.md, Race-Conditions).
 */
async function laden<E extends Eintrag>(
  wege: Pick<EintragsWege<E>, 'lesen'>,
): Promise<readonly E[] | null> {
  try {
    return await wege.lesen();
  } catch {
    return null;
  }
}

export default function Eintragsbereich<E extends Eintrag, W extends Zusatzwert = null>({
  texte,
  wege,
  kennung,
  uebersicht,
  zusatz,
}: EintragsbereichProps<E, W>) {
  const { darfFachlichSchreiben } = useRechte();
  const [stand, setzeStand] = useState<Stand>('laedt');
  const [eintraege, setzeEintraege] = useState<readonly E[]>([]);
  const [entwurf, setzeEntwurf] = useState('');
  const [entwurfFehler, setzeEntwurfFehler] = useState<string | undefined>(undefined);
  const [entwurfZusatz, setzeEntwurfZusatz] = useState<W | undefined>(() =>
    zusatz === undefined ? undefined : zusatz.startwert(null),
  );
  const [entwurfZusatzFehler, setzeEntwurfZusatzFehler] = useState<string | undefined>(undefined);
  const [bearbeitung, setzeBearbeitung] = useState<Bearbeitung<W> | null>(null);
  const [meldung, setzeMeldung] = useState<string | null>(null);
  const [laeuft, setzeLaeuft] = useState(false);
  // Die Abweisung eines Schritts auf altem Stand, ungeprueft — die Konfliktmeldung liest sie selbst.
  const [abweisung, setzeAbweisung] = useState<unknown>(null);
  const [eigene, setzeEigene] = useState<readonly EigeneEingabe[] | null>(null);

  useEffect(() => {
    let aktuell = true;
    setzeStand('laedt');
    void laden(wege).then((gelesen) => {
      // Nach dem Ausbau — und nach einem Wechsel der Wege — schreibt dieser Lauf nichts mehr.
      if (!aktuell) {
        return;
      }
      if (gelesen === null) {
        setzeStand('ausfall');
        return;
      }
      setzeEintraege(gelesen);
      setzeStand('gelesen');
    });
    return () => {
      aktuell = false;
    };
  }, [wege]);

  /** Der Startwert des Zusatzfeldes, oder `undefined` ohne Zusatzfeld. */
  const startwert = (eintrag: E | null): W | undefined =>
    zusatz === undefined ? undefined : zusatz.startwert(eintrag);

  /** Das Zusatzfeld zum Wert, oder nichts ohne Zusatzfeld. */
  const zusatzFeld = (
    wert: W | undefined,
    setzeWert: (wert: W) => void,
    fehler: string | undefined,
  ): ReactNode =>
    zusatz === undefined || wert === undefined ? null : zusatz.feld(wert, setzeWert, fehler);

  /** Die eigenen Werte eines Feldes fuer „Deine Eingaben": der Text, dazu der Zusatzwert. */
  const eigeneZu = (offen: Bearbeitung<W>): readonly EigeneEingabe[] => {
    const text: EigeneEingabe = { bezeichnung: texte.eintrag, wert: offen.text };
    return zusatz === undefined || offen.zusatz === undefined
      ? [text]
      : [text, zusatz.eingabeZeile(offen.zusatz)];
  };

  /**
   * Nach einem Fehlschlag beim Speichern: Die Feldmeldungen des Servers gehen an Text und
   * Zusatzfeld, alles andere in den Bereich.
   *
   * Eine Stelle fuer beide Wege — Schreiben und Aendern melden denselben Fehlschlag gleich, und die
   * Entscheidung „Feld oder Bereich" steht nur hier (Einarbeitung Runde 1, Fund 3).
   */
  const speicherFehlschlag = (
    ursache: unknown,
    amFeld: (amText: string | undefined, amZusatz: string | undefined) => void,
  ) => {
    const meldungen = feldMeldungen(ursache);
    const amText = meldungAm(meldungen, 'text');
    const amZusatz = zusatz === undefined ? undefined : meldungAm(meldungen, zusatz.feldname);
    amFeld(amText, amZusatz);
    if (amText === undefined && amZusatz === undefined) {
      setzeMeldung(texte.ausfallSpeichern);
    }
  };

  /**
   * Eine Abweisung auf altem Stand. Ohne Uebersicht ist im Fall „gelöscht" die Liste der Weg
   * weiter (Plan #527, E16): Sie wird neu geladen, das offene Feld schliesst, sein Inhalt steht
   * unter „Deine Eingaben", und die Meldung bleibt stehen, bis der naechste Schritt sie abloest.
   */
  const abgewiesen = async (ursache: unknown, offen: Bearbeitung<W> | null) => {
    setzeAbweisung(ursache);
    if (uebersicht !== undefined || konfliktAngaben(ursache)?.art !== 'gelöscht') {
      return;
    }
    if (offen !== null) {
      setzeEigene(eigeneZu(offen));
      setzeBearbeitung(null);
    }
    const gelesen = await laden(wege);
    if (gelesen === null) {
      setzeMeldung(texte.ausfallLesen);
      return;
    }
    setzeEintraege(gelesen);
  };

  /** Schreibt den Entwurf und stellt die Antwort zuoberst. */
  const schreiben = async () => {
    const geprueft = pruefe(entwurf, texte);
    if (geprueft.fehler !== undefined) {
      setzeEntwurfFehler(geprueft.fehler);
      return;
    }
    setzeEntwurfFehler(undefined);
    setzeEntwurfZusatzFehler(undefined);
    setzeMeldung(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      const neu = await wege.schreiben(geprueft.text, entwurfZusatz);
      setzeEintraege([neu, ...eintraege]);
      setzeEntwurf('');
      setzeEntwurfZusatz(startwert(null));
    } catch (ursache: unknown) {
      speicherFehlschlag(ursache, (amText, amZusatz) => {
        setzeEntwurfFehler(amText);
        setzeEntwurfZusatzFehler(amZusatz);
      });
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * Aendert den Text eines Eintrags auf dem Stand, auf dem das Feld beruht — nicht auf dem der
   * Liste, die inzwischen neuer sein kann; der Zeitpunkt kommt aus der Antwort. Bei einer
   * Abweisung bleibt das Feld mit dem eigenen Text offen.
   */
  const aendern = async (offen: Bearbeitung<W>) => {
    const geprueft = pruefe(offen.text, texte);
    if (geprueft.fehler !== undefined) {
      setzeBearbeitung({ ...offen, fehler: geprueft.fehler });
      return;
    }
    setzeMeldung(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      const neu = await wege.aendern(offen.id, offen.version, geprueft.text, offen.zusatz);
      setzeEintraege(eintraege.map((alt) => (alt.id === neu.id ? neu : alt)));
      setzeBearbeitung(null);
    } catch (ursache: unknown) {
      if (istBearbeitungskonflikt(ursache)) {
        await abgewiesen(ursache, offen);
        return;
      }
      speicherFehlschlag(ursache, (amText, amZusatz) => {
        setzeBearbeitung({ ...offen, fehler: amText, zusatzFehler: amZusatz });
      });
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * Loescht den Eintrag auf seinem gelesenen Stand; nachgefragt hat das ⋯-Menue. Ein offenes Feld
   * zaehlt bei einer Abweisung nur, wenn es demselben Eintrag gehoert.
   */
  const loeschen = async (eintrag: E) => {
    const offen = bearbeitung !== null && bearbeitung.id === eintrag.id ? bearbeitung : null;
    setzeMeldung(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      await wege.loeschen(eintrag.id, eintrag.version);
      setzeEintraege(eintraege.filter((alt) => alt.id !== eintrag.id));
    } catch (ursache: unknown) {
      if (istBearbeitungskonflikt(ursache)) {
        await abgewiesen(ursache, offen);
      } else {
        setzeMeldung(texte.ausfallLoeschen);
      }
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * „Neu laden" nach einer Abweisung: die Eintraege des Servers samt neuer Versionen, der Stand
   * des Servers ins offene Feld und der eigene Text daneben (#411, Kriterium 3; Plan #415, E12).
   *
   * Der eigene Text und der eigene Zusatzwert werden genommen, wie sie in diesem Augenblick im Feld
   * stehen; ins Zusatzfeld kommt der Wert des Servers (Einarbeitung Runde 1, Fund 5). Gibt es den
   * Eintrag nicht mehr, schliesst das Feld; die eigenen Werte bleiben trotzdem daneben stehen.
   */
  const neuLaden = async () => {
    const offen = bearbeitung;
    setzeLaeuft(true);
    const gelesen = await laden(wege);
    setzeLaeuft(false);
    if (gelesen === null) {
      setzeMeldung(texte.ausfallLesen);
      return;
    }
    setzeEintraege(gelesen);
    setzeAbweisung(null);
    setzeMeldung(null);
    if (offen === null) {
      return;
    }
    setzeEigene(eigeneZu(offen));
    const aktuell = gelesen.find((eintrag) => eintrag.id === offen.id);
    setzeBearbeitung(
      aktuell === undefined
        ? null
        : {
            id: aktuell.id,
            version: aktuell.version,
            text: aktuell.text,
            zusatz: startwert(aktuell),
          },
    );
  };

  /** Ein Eintrag: Verfasser und Zeitpunkt mit ⋯-Menue, darunter der Text oder das Feld zum Aendern. */
  function eintragZu(eintrag: E): ReactNode {
    const wort = zeitpunktWort(eintrag.createdAt);
    // Der offene Bearbeitungsplatz, wenn er diesem Eintrag gehoert — als Wert und nicht als
    // Schalter, damit die Felder darunter ohne zweite Pruefung auf ihn zugreifen.
    const offen = bearbeitung !== null && bearbeitung.id === eintrag.id ? bearbeitung : null;
    const zeile = zusatz === undefined ? null : zusatz.zeile(eintrag);
    return (
      <Box
        key={eintrag.id}
        data-testid={kennung}
        sx={(theme) => ({
          display: 'flex',
          flexDirection: 'column',
          gap: '8px',
          padding: '14px 16px',
          borderRadius: `${RADIUS_KLEIN}px`,
          background: theme.vars.palette.kupferwolke.flaecheWeich,
        })}
      >
        <Box sx={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
          <Typography data-testid={`${kennung}-verfasser`} sx={{ fontSize: 12.5, fontWeight: 600 }}>
            {eintrag.verfasser}
          </Typography>
          <Typography
            data-testid={`${kennung}-zeit`}
            className={ZAHLEN_KLASSE}
            sx={(theme) => ({
              fontSize: 12.5,
              color: theme.vars.palette.kupferwolke.textSchwach,
            })}
          >
            {wort}
          </Typography>
          {darfFachlichSchreiben ? (
            <Box sx={{ marginLeft: 'auto', flex: 'none' }}>
              <AktionsMenue
                name={`Aktionen für ${texte.eintrag} vom ${wort}`}
                objekt={`${texte.eintrag} vom ${wort}`}
                eintraege={[
                  {
                    titel: 'Bearbeiten',
                    symbol: <IconPencil size={SYMBOL} stroke={1.8} />,
                    onAuswahl: () => {
                      setzeBearbeitung({
                        id: eintrag.id,
                        version: eintrag.version,
                        text: eintrag.text,
                        zusatz: startwert(eintrag),
                      });
                    },
                  },
                  {
                    titel: 'Löschen',
                    symbol: <IconTrash size={SYMBOL} stroke={1.8} />,
                    rueckfrage: texte.loeschenFrage,
                    onAuswahl: () => {
                      void loeschen(eintrag);
                    },
                  },
                ]}
              />
            </Box>
          ) : null}
        </Box>
        {zeile === null ? null : (
          <Typography
            data-testid={`${kennung}-zusatz`}
            sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textMatt })}
          >
            {zeile}
          </Typography>
        )}
        {offen === null ? (
          <Typography
            data-testid={`${kennung}-text`}
            sx={{ fontSize: 13.5, whiteSpace: 'pre-wrap' }}
          >
            {eintrag.text}
          </Typography>
        ) : (
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
            <TextField
              label={texte.feldBearbeiten}
              value={offen.text}
              onChange={(ereignis) => {
                setzeBearbeitung({ ...offen, text: ereignis.target.value, fehler: undefined });
              }}
              error={offen.fehler !== undefined}
              helperText={offen.fehler}
              multiline
              minRows={3}
              fullWidth
            />
            {zusatzFeld(
              offen.zusatz,
              (wert) => {
                setzeBearbeitung({ ...offen, zusatz: wert, zusatzFehler: undefined });
              },
              offen.zusatzFehler,
            )}
            <Box sx={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
              <WeicheTaste
                onClick={() => {
                  void aendern(offen);
                }}
                disabled={laeuft}
              >
                Speichern
              </WeicheTaste>
              <WeicheTaste
                onClick={() => {
                  setzeBearbeitung(null);
                }}
                disabled={laeuft}
              >
                Abbrechen
              </WeicheTaste>
            </Box>
          </Box>
        )}
      </Box>
    );
  }

  let bestand: ReactNode;
  if (stand === 'laedt') {
    bestand = (
      <Typography
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        {texte.laedt}
      </Typography>
    );
  } else if (stand === 'ausfall') {
    bestand = <Alert severity="error">{texte.ausfallLesen}</Alert>;
  } else if (eintraege.length === 0) {
    bestand = (
      <Typography
        role="status"
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textMatt })}
      >
        {texte.leer}
      </Typography>
    );
  } else {
    bestand = (
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
        {eintraege.map(eintragZu)}
      </Box>
    );
  }

  return (
    <Karte titel={texte.titel} anzahl={stand === 'gelesen' ? eintraege.length : undefined}>
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
        {meldung === null ? null : <Alert severity="error">{meldung}</Alert>}
        <Konfliktmeldung
          ursache={abweisung}
          onNeuLaden={() => {
            void neuLaden();
          }}
          uebersicht={uebersicht}
        />
        {eigene === null ? null : (
          <EigeneEingaben
            werte={eigene}
            onVerwerfen={() => {
              setzeEigene(null);
            }}
          />
        )}
        {darfFachlichSchreiben ? (
          <Box
            sx={{ display: 'flex', flexDirection: 'column', gap: '10px', alignItems: 'flex-start' }}
          >
            <TextField
              label={texte.feldNeu}
              value={entwurf}
              onChange={(ereignis) => {
                setzeEntwurf(ereignis.target.value);
              }}
              error={entwurfFehler !== undefined}
              helperText={entwurfFehler}
              multiline
              minRows={3}
              fullWidth
            />
            {zusatzFeld(
              entwurfZusatz,
              (wert) => {
                setzeEntwurfZusatz(wert);
                setzeEntwurfZusatzFehler(undefined);
              },
              entwurfZusatzFehler,
            )}
            <WeicheTaste
              onClick={() => {
                void schreiben();
              }}
              // Solange der Bestand nicht gelesen ist, gibt es keine Liste, an deren Spitze der neue
              // Eintrag treten koennte — er waere der einzige sichtbare und damit ein falsches Bild.
              disabled={laeuft || stand !== 'gelesen'}
            >
              {texte.taste}
            </WeicheTaste>
          </Box>
        ) : null}
        {bestand}
      </Box>
    </Karte>
  );
}
