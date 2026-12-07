import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Link from '@mui/material/Link';
import Typography from '@mui/material/Typography';
import {
  IconCircleCheck,
  IconCircleX,
  IconDownload,
  IconPencil,
  IconRotate2,
  IconTrash,
} from '@tabler/icons-react';
import { Fragment, useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { Link as RouterLink, useNavigate, useParams } from 'react-router-dom';

import {
  nachtragDokumentPfad,
  nachtragLesen,
  nachtragLoeschen,
  setzeNachtragszustand,
} from '../api/nachtraege';
import type { Nachtrag } from '../api/nachtraege';
import { useRechte } from '../auth/rechte';
import AktionsMenue from '../components/AktionsMenue';
import type { AktionsEintrag } from '../components/AktionsMenue';
import Bereitschaftsrahmen from '../components/Bereitschaftsrahmen';
import Karte from '../components/Karte';
import Kopfkarte from '../components/Kopfkarte';
import Konfliktmeldung from '../components/Konfliktmeldung';
import { useKopfPfad } from '../components/KopfPfad';
import type { PfadVerweis } from '../components/KopfPfad';
import { kupferSx } from '../components/KupferTaste';
import NachgetragenChip from '../components/NachgetragenChip';
import RechnungszustandChip from '../components/RechnungszustandChip';
import TastenSymbol from '../components/TastenSymbol';
import WeicheTaste from '../components/WeicheTaste';
import Zahlungsdialog from '../components/Zahlungsdialog';
import { istBearbeitungskonflikt, nichtGefunden, serverMeldung } from '../lib/apifehler';
import { euro } from '../lib/geld';
import { kennungAus } from '../lib/kennung';
import type { Rechnungszustand } from '../lib/rechnungszustand';
import { tagWort } from '../lib/tag';
import { ABSTAND_BUEHNE, ZAHLEN_KLASSE } from '../theme';

/**
 * Die Einzelansicht der nachgetragenen Rechnung unter `/rechnungen/nachgetragen/:id` (#254,
 * Kriterien 6, 7, 8, 10, 11; Plan #259, E21, E22, E24).
 *
 * Oben die {@link Kopfkarte} nach der Heldenkarte der Vorlage: Nummer als Titel, die Firma als
 * Verweis auf ihre Seite (Kriterium 11), darunter der Zustands-Chip und **daneben** der Chip
 * „nachgetragen" (Kriterium 6, E22). Rechts die Aktionen in der Reihenfolge der Vorlage — weiche
 * Tasten, die eine Kupfertaste, das ⋯-Menue. Darunter Rechnungsdatum, Netto und Brutto, so wie sie
 * eingegeben wurden (Kriterium 3).
 *
 * <b>„Herunterladen" gibt es nur mit hinterlegtem Dokument</b> (Kriterium 7, E17): ein `<a download>`
 * auf genau dieses Original. Ohne Dokument steht an seiner Stelle der Satz „Kein Dokument
 * hinterlegt" — ein Verweis, der mit 404 antwortet, waere eine Taste, die nichts tut.
 *
 * <b>Der Zustand geht ueber den eigenen Weg</b> der nachgetragenen Rechnung (E24), mit denselben
 * Regeln wie bei der gestellten Rechnung (#253): Eine gestellte bietet „Als bezahlt markieren" und
 * „Abschreiben" an, eine bezahlte oder abgeschriebene den Weg zurueck. Welcher Uebergang zulaessig
 * ist, entscheidet der Server; ein abgewiesener erscheint als Meldung, die Seite bleibt stehen.
 *
 * <b>„Als bezahlt markieren" fragt nach dem Zahlungsdatum</b> (#507, Kriterien 11, 12, 18; Plan
 * #587, E14): Die Taste oeffnet den {@link Zahlungsdialog}, der den Wechsel schickt; eine Abweisung
 * steht im Dialog, nicht ueber der Kopfkarte, und das eingegebene Datum bleibt. Die Angaben nennen
 * „Bezahlt am" nur mit Datum (Kriterien 13, 15). Eine Faelligkeit hat die nachgetragene Rechnung
 * nicht (Kriterium 10) — die Seite nennt keine.
 *
 * <b>„Abschreiben" und „Löschen" stehen im ⋯-Menue</b> mit Rueckfrage (CLAUDE-design.md,
 * „Tasten"): Beides ist folgenreich, und die Rueckfrage des Menues ist der vorhandene Baustein dafuer.
 * Nach dem Loeschen fuehrt die Ansicht auf die Rechnungsliste, den fachlichen Ort der Rechnung (E21).
 *
 * Laden, „gibt es nicht" (404) und Ausfall wie in {@link RechnungPage}: Eine Kennung, die keine ist,
 * geht gar nicht erst ans Netz (`lib/kennung.ts`).
 *
 * Ohne Schreibrecht fehlen „Bearbeiten", die Zustandstaste und das ⋯-Menue (Kriterium 10 von #409,
 * Plan #414, A10); „Herunterladen" bleibt (E4).
 *
 * <b>Der Zustandswechsel legt den gelesenen Stand vor</b> (#411, Kriterium 4; Plan #415, E2): Hat
 * inzwischen jemand anderes geaendert, weist der Server ab, und statt der Ausfallmeldung steht die
 * {@link Konfliktmeldung} ueber der Ansicht. „Neu laden" holt den Stand des Servers samt neuer
 * Version; den Schritt loest man danach auf dem neuen Stand erneut aus. Eigene Eingaben gibt es
 * hier keine — die Ansicht hat kein Formular.
 *
 * <b>Das Loeschen legt den Stand ebenso vor</b> (#411, Kriterium 6; Plan #415, E16, E17). Ist die
 * Rechnung inzwischen geloescht, wird jeder Schritt darauf abgewiesen; statt „Neu laden" fuehrt
 * „Zur Übersicht" zurueck.
 */

const NICHT_GEFUNDEN = 'Diese nachgetragene Rechnung gibt es nicht.';
const AUSFALL = 'Die Rechnung ist gerade nicht zu erreichen. Bitte später erneut versuchen.';
const AUSFALL_ZUSTAND = 'Der Zustand wurde nicht geändert. Bitte später erneut versuchen.';
const AUSFALL_LOESCHEN = 'Die Rechnung wurde nicht gelöscht. Bitte später erneut versuchen.';
const AUSFALL_NEU_LADEN = 'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte erneut versuchen.';
const LAEDT = 'Die Rechnung wird geladen …';
const KEIN_DOKUMENT = 'Kein Dokument hinterlegt';
const BEZAHLT = 'Als bezahlt markieren';
const ABSCHREIBEN = 'Abschreiben';
const ZURUECK = 'Zurück auf gestellt';
const ABSCHREIBEN_FRAGE =
  'Die Forderung gilt damit als uneinbringlich. Die Rechnung bleibt mit Nummer und Dokument bestehen, und der Schritt lässt sich zurücknehmen.';
const LOESCHEN_FRAGE =
  'Die nachgetragene Rechnung wird samt ihrem hinterlegten Dokument gelöscht. Das lässt sich nicht zurücknehmen.';

/** Wohin die Konfliktmeldung fuehrt, wenn die Rechnung inzwischen geloescht ist. */
const UEBERSICHT = '/rechnungen';

/** Die Symbolgroesse in den Tasten (wie in {@link RechnungPage}). */
const SYMBOL_TASTE = 16;

/** Ueber jeder Rechnungsansicht steht die Liste der Rechnungen. */
const ZU_RECHNUNGEN: PfadVerweis = { titel: 'Rechnungen', ziel: '/rechnungen' };

/** Was die Ansicht gerade weiss. */
type Stand =
  | { readonly art: 'laedt' }
  | { readonly art: 'daten'; readonly nachtrag: Nachtrag }
  | { readonly art: 'unbekannt' }
  | { readonly art: 'ausfall' };

/** Die Ueberschrift: die frei eingegebene Nummer (Kriterium 2). */
function ueberschriftZu(nachtrag: Nachtrag): string {
  return `Rechnung ${nachtrag.nummer}`;
}

/** Die Angaben unter der Kopfkarte (CLAUDE-design.md, „Stammdaten"). */
function Angaben({ nachtrag }: { readonly nachtrag: Nachtrag }) {
  const eintraege: readonly { readonly name: string; readonly wert: string }[] = [
    { name: 'Rechnungsdatum', wert: tagWort(nachtrag.rechnungDatum) },
    { name: 'Nettobetrag', wert: euro(nachtrag.nettoInCent) },
    { name: 'Bruttobetrag', wert: euro(nachtrag.bruttoInCent) },
    // Das Zahlungsdatum nur, wo eines festgehalten ist (#507, Kriterien 13 und 15).
    ...(nachtrag.bezahltAm === null
      ? []
      : [{ name: 'Bezahlt am', wert: tagWort(nachtrag.bezahltAm) }]),
  ];
  return (
    <Box
      component="dl"
      data-testid="nachtrag-angaben"
      sx={{
        display: 'grid',
        gridTemplateColumns: { xs: 'minmax(0, 1fr)', sm: 'auto minmax(0, 1fr)' },
        alignItems: 'center',
        gap: '10px 20px',
        margin: 0,
        fontSize: 13.5,
      }}
    >
      {eintraege.map((eintrag) => (
        <Fragment key={eintrag.name}>
          <Box
            component="dt"
            sx={(theme) => ({ color: theme.vars.palette.kupferwolke.textSchwach })}
          >
            {eintrag.name}
          </Box>
          <Box component="dd" className={ZAHLEN_KLASSE} sx={{ margin: 0, fontWeight: 500 }}>
            {eintrag.wert}
          </Box>
        </Fragment>
      ))}
    </Box>
  );
}

/**
 * Die Seite, je nachgetragener Rechnung neu aufgebaut (wie {@link RechnungPage}).
 *
 * Der Wechsel zu einer anderen nachgetragenen Rechnung — im Verlauf oder ueber einen Verweis —
 * bleibt auf derselben Route. Ohne den Schluessel trueege die Ansicht der einen Rechnung den offenen
 * Zahlungsdialog samt Eingabe, Meldungen und Abweisungen zur anderen hinueber, und die Bestaetigung
 * im Dialog setzte die neue Rechnung mit der Eingabe fuer die alte auf bezahlt (Issue #633).
 */
export default function NachgetrageneRechnungPage() {
  const { id } = useParams();
  return <Nachtragsansicht key={id} />;
}

function Nachtragsansicht() {
  const { darfFachlichSchreiben } = useRechte();
  const { id } = useParams();
  const kennung = kennungAus(id);
  const navigate = useNavigate();
  const [stand, setzeStand] = useState<Stand>({ art: 'laedt' });
  const [fehler, setzeFehler] = useState<string | null>(null);
  const [laeuft, setzeLaeuft] = useState(false);
  // Die Abweisung eines Schritts auf altem Stand, ungeprueft — die Konfliktmeldung liest sie selbst.
  const [abweisung, setzeAbweisung] = useState<unknown>(null);
  // Ob der Dialog zum Zahlungsdatum offen ist (#507, Kriterium 11).
  const [zahlungsfrage, setzeZahlungsfrage] = useState(false);
  useKopfPfad(
    [ZU_RECHNUNGEN],
    stand.art === 'daten' ? ueberschriftZu(stand.nachtrag) : 'Rechnung',
  );

  useEffect(() => {
    if (kennung === null) {
      // Eine Kennung, die keine ist, geht gar nicht erst ans Netz (kennung.ts).
      setzeStand({ art: 'unbekannt' });
      return;
    }
    void nachtragLesen(kennung)
      .then((nachtrag) => {
        setzeStand({ art: 'daten', nachtrag });
      })
      .catch((ursache: unknown) => {
        setzeStand(nichtGefunden(ursache) ? { art: 'unbekannt' } : { art: 'ausfall' });
      });
  }, [kennung]);

  /**
   * Stellt den Zustand ueber den eigenen Weg um (E24), auf dem gezeigten Stand (Plan #415, E2); die
   * Antwort ist der neue Stand.
   */
  const umstellen = async (nachtrag: Nachtrag, ziel: Rechnungszustand) => {
    setzeFehler(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      setzeStand({
        art: 'daten',
        nachtrag: await setzeNachtragszustand(nachtrag.id, nachtrag.version, ziel),
      });
    } catch (ursache) {
      if (istBearbeitungskonflikt(ursache)) {
        setzeAbweisung(ursache);
      } else {
        setzeFehler(serverMeldung(ursache, AUSFALL_ZUSTAND));
      }
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * Markiert die Rechnung mit dem Zahlungsdatum aus dem {@link Zahlungsdialog} als bezahlt, auf dem
   * gezeigten Stand. Eine Abweisung zeigt der Dialog selbst (#507, Kriterien 12 und 18).
   */
  const bezahlen = async (nachtrag: Nachtrag, bezahltAm: string) => {
    const neu = await setzeNachtragszustand(nachtrag.id, nachtrag.version, 'BEZAHLT', bezahltAm);
    setzeFehler(null);
    setzeAbweisung(null);
    setzeStand({ art: 'daten', nachtrag: neu });
  };

  /** „Neu laden" nach einer Abweisung: der Stand des Servers samt neuer Version (#411, Kr. 3). */
  const neuLaden = async (nachtrag: Nachtrag) => {
    setzeFehler(null);
    setzeLaeuft(true);
    try {
      setzeStand({ art: 'daten', nachtrag: await nachtragLesen(nachtrag.id) });
      setzeAbweisung(null);
    } catch {
      setzeFehler(AUSFALL_NEU_LADEN);
    } finally {
      setzeLaeuft(false);
    }
  };

  /**
   * Loescht die Rechnung auf dem Stand der Ansicht (#411, Kriterium 6; Plan #415, E17).
   *
   * Hat inzwischen jemand anderes geaendert oder geloescht, bleibt die Seite stehen, und die
   * {@link Konfliktmeldung} sagt, was geschehen ist.
   */
  const loeschen = async (nachtrag: Nachtrag) => {
    setzeFehler(null);
    setzeAbweisung(null);
    setzeLaeuft(true);
    try {
      await nachtragLoeschen(nachtrag.id, nachtrag.version);
      navigate(UEBERSICHT);
    } catch (ursache) {
      if (istBearbeitungskonflikt(ursache)) {
        setzeAbweisung(ursache);
      } else {
        setzeFehler(AUSFALL_LOESCHEN);
      }
      setzeLaeuft(false);
    }
  };

  /** Die Eintraege des ⋯-Menues: „Abschreiben" nur an einer gestellten, „Löschen" immer. */
  function menueZu(nachtrag: Nachtrag): readonly AktionsEintrag[] {
    const loeschEintrag: AktionsEintrag = {
      titel: 'Löschen',
      symbol: <IconTrash size={SYMBOL_TASTE} stroke={1.8} />,
      rueckfrage: LOESCHEN_FRAGE,
      onAuswahl: () => {
        void loeschen(nachtrag);
      },
    };
    if (nachtrag.zustand !== 'GESTELLT') {
      return [loeschEintrag];
    }
    return [
      {
        titel: ABSCHREIBEN,
        symbol: <IconCircleX size={SYMBOL_TASTE} stroke={1.8} />,
        rueckfrage: ABSCHREIBEN_FRAGE,
        onAuswahl: () => {
          void umstellen(nachtrag, 'ABGESCHRIEBEN');
        },
      },
      loeschEintrag,
    ];
  }

  /** Die Aktionen der Kopfkarte: weich, dann Kupfer, dann das ⋯-Menue (Vorlage Z. 144–148). */
  function aktionenZu(nachtrag: Nachtrag): ReactNode {
    const gestellt = nachtrag.zustand === 'GESTELLT';
    return (
      <>
        {darfFachlichSchreiben ? (
          <>
            <WeicheTaste
              to={`/rechnungen/nachgetragen/${String(nachtrag.id)}/bearbeiten`}
              symbol={<IconPencil size={SYMBOL_TASTE} stroke={1.8} />}
            >
              Bearbeiten
            </WeicheTaste>
            <WeicheTaste
              onClick={() => {
                if (gestellt) {
                  // Alte Meldungen gelten dem Schritt davor; was jetzt schiefgeht, sagt der Dialog.
                  setzeFehler(null);
                  setzeAbweisung(null);
                  setzeZahlungsfrage(true);
                } else {
                  void umstellen(nachtrag, 'GESTELLT');
                }
              }}
              disabled={laeuft}
              symbol={
                gestellt ? (
                  <IconCircleCheck size={SYMBOL_TASTE} stroke={1.8} />
                ) : (
                  <IconRotate2 size={SYMBOL_TASTE} stroke={1.8} />
                )
              }
            >
              {gestellt ? BEZAHLT : ZURUECK}
            </WeicheTaste>
          </>
        ) : null}
        {nachtrag.dokument ? (
          <Button
            component="a"
            href={nachtragDokumentPfad(nachtrag.id)}
            download
            sx={kupferSx}
          >
            <TastenSymbol>
              <IconDownload size={SYMBOL_TASTE} stroke={1.8} />
            </TastenSymbol>
            Herunterladen
          </Button>
        ) : (
          <Typography
            sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
          >
            {KEIN_DOKUMENT}
          </Typography>
        )}
        {darfFachlichSchreiben ? (
          <AktionsMenue
            name="Aktionen für diese Rechnung"
            objekt={ueberschriftZu(nachtrag)}
            eintraege={menueZu(nachtrag)}
          />
        ) : null}
      </>
    );
  }

  if (stand.art === 'laedt') {
    return <Bereitschaftsrahmen laedt={LAEDT} />;
  }

  if (stand.art !== 'daten') {
    return <Bereitschaftsrahmen fehler={stand.art === 'unbekannt' ? NICHT_GEFUNDEN : AUSFALL} />;
  }

  /** Der Rahmen der Ansicht: der Abstand zwischen den Karten der Buehne. */
  const spalten = { display: 'flex', flexDirection: 'column', gap: ABSTAND_BUEHNE } as const;

  const { nachtrag } = stand;
  return (
    <Box sx={spalten}>
      {fehler === null ? null : <Alert severity="error">{fehler}</Alert>}
      <Konfliktmeldung
        ursache={abweisung}
        onNeuLaden={() => {
          void neuLaden(nachtrag);
        }}
        uebersicht={UEBERSICHT}
      />
      <Kopfkarte
        malName={nachtrag.firmaName}
        titel={ueberschriftZu(nachtrag)}
        zeile={
          <Link
            component={RouterLink}
            to={`/firmen/${String(nachtrag.firmaId)}`}
            underline="hover"
            sx={{ fontWeight: 500 }}
          >
            {nachtrag.firmaName}
          </Link>
        }
        chips={
          <>
            <RechnungszustandChip zustand={nachtrag.zustand} />
            <NachgetragenChip />
          </>
        }
        aktionen={aktionenZu(nachtrag)}
      />
      <Karte titel="Angaben zur Rechnung">
        <Angaben nachtrag={nachtrag} />
      </Karte>
      {zahlungsfrage ? (
        <Zahlungsdialog
          bezeichnung={ueberschriftZu(nachtrag)}
          bestaetigen={(bezahltAm) => bezahlen(nachtrag, bezahltAm)}
          onNeuLaden={() => {
            void neuLaden(nachtrag);
          }}
          uebersicht={UEBERSICHT}
          onEnde={() => {
            setzeZahlungsfrage(false);
          }}
        />
      ) : null}
    </Box>
  );
}
