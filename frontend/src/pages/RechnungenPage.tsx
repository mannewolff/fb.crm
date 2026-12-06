import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import ToggleButton from '@mui/material/ToggleButton';
import ToggleButtonGroup from '@mui/material/ToggleButtonGroup';
import Typography from '@mui/material/Typography';
import { IconDownload, IconFileImport, IconFilePlus } from '@tabler/icons-react';
import { useEffect, useId, useState } from 'react';
import type { ReactNode } from 'react';
import { Link as RouterLink, useNavigate, useSearchParams } from 'react-router-dom';

import { ALLGEMEINE_MELDUNG, ApiError } from '../api/client';
import { nachtragDokumentPfad } from '../api/nachtraege';
import {
  abrechenbareAngebote,
  rechnungAnlegen,
  rechnungDokumentPfad,
  rechnungenUebersicht,
} from '../api/rechnungen';
import { useRechte } from '../auth/rechte';
import type {
  AbrechenbareAngebote,
  AbrechenbaresAngebot,
  RechnungZeile,
  RechnungenUebersicht,
} from '../api/rechnungen';
import Karte from '../components/Karte';
import { useKopfPfad } from '../components/KopfPfad';
import type { PfadVerweis } from '../components/KopfPfad';
import KupferTaste from '../components/KupferTaste';
import Monatswahl, { monatOderKeiner, monatswahlWert } from '../components/Monatswahl';
import NachgetragenChip from '../components/NachgetragenChip';
import RechnungszustandChip from '../components/RechnungszustandChip';
import Tafel, { type TafelSpalte } from '../components/Tafel';
import TastenSymbol from '../components/TastenSymbol';
import WeicheTaste, { weichSx } from '../components/WeicheTaste';
import { euro } from '../lib/geld';
import { tagWort } from '../lib/tag';
import { ABSTAND_BUEHNE, RADIUS_KLEIN, RADIUS_RUND, ZAHLEN_KLASSE } from '../theme';

/**
 * Die Liste aller Rechnungen mit „Neue Rechnung" (#160, Kriterien 1, 2, 24; Plan E15).
 *
 * Aufbau wie die Angebotsuebersicht: eine {@link Karte} mit der Hauptaktion im Kopf und einer
 * {@link Tafel} darunter. Sortiert wird am Server — die Zeilen stehen in der Reihenfolge der
 * Antwort, neueste zuerst.
 *
 * <b>Die Zeile fuehrt ueber ihre Nummernspalte auf die Rechnung</b> — ein Link je Zeile, wie in
 * {@link Angebotsliste} und {@link FirmenPage}. Mehrere Zellen zu verlinken gaebe demselben Ziel
 * mehrere Eintraege im Tabulatorweg, und ein Klickbereich ueber die ganze Zeile liesse sich nur mit
 * einem gestreckten Anker bauen, den die uebrigen Tafeln dieser Anwendung nicht kennen. Die Zeile
 * hebt sich im Hover als Flaeche — das macht die {@link Tafel} selbst.
 *
 * <b>Die Liste traegt zwei Arten</b> (#254, Plan #259): die von fb.crm geschriebene Rechnung und
 * die nachgetragene, die nur ihre Eckdaten kennt. Diese traegt neben dem Zustand den
 * {@link NachgetragenChip} (E22) und fuehrt auf `/rechnungen/nachgetragen/:id` (E21). Die beiden
 * Arten haben getrennte Kennungsraeume — der Zeilenschluessel setzt sich darum aus Art und Kennung
 * zusammen.
 *
 * <b>„Herunterladen" steht genau dort, wo die Zeile `dokument` traegt</b> (E18), und zwar als
 * `<a download>` auf den Weg des Dokuments ihrer Art: Der antwortet mit
 * `Content-Disposition: attachment`, und genau das verlangt ein solcher Verweis. Am Zustand
 * entscheidet es sich nicht — eine nachgetragene Rechnung ist gestellt und hat doch nicht immer ein
 * PDF, und eine Taste, die in einen Fehler fuehrt, ist keine Taste.
 *
 * <b>„Neue Rechnung" ist die eine Kupfertaste</b>, „Rechnung nachtragen" steht als weiche Taste
 * links daneben (E25): Die Vorlage laesst genau eine Hauptsache je Ansicht zu. Sie oeffnet die Wahl unter den abrechenbaren
 * Angeboten; die Wahl legt den Entwurf an und fuehrt auf ihn. <b>Die Liste fuehrt, der Server
 * entscheidet</b>: Dass ein Angebot in der Wahl steht, ist eine Auskunft und keine Zusage — weist
 * das Anlegen mit 409 ab, steht die Meldung des Servers in der Wahl.
 *
 * <b>Ueber der Liste steht der Monat der Arbeitszeit</b> ({@link Monatswahl}, Issue #203): Erst
 * sagt der Betrachter, welcher Monat vorbelegt werden soll, dann waehlt er das Angebot — der Klick
 * auf das Angebot ist der Abschluss, und was er mitnimmt, muss vorher dastehen.
 *
 * Ohne Schreibrecht fehlen „Neue Rechnung" und „Rechnung nachtragen" (Kriterium 10 von #409,
 * Plan #414, A10); die Liste und das Herunterladen bleiben (E4).
 *
 * <b>Faelligkeit und Zahlungsdatum</b> (#507, Kriterien 4, 5, 6, 10, 13, 15; Plan #587): „Fällig am"
 * steht hinter „Rechnungsdatum", „Bezahlt am" hinter „Fällig am"; ohne Wert bleibt die Zelle leer.
 * Eine ueberfaellige Rechnung traegt statt „Gestellt" das Kennzeichen „Überfällig" (E11). Die Wahl
 * „Alle"/„Überfällig" steht im Kartenkopf und in der Adresse (`?zeigen=ueberfaellig`; fehlender
 * oder unbekannter Wert gilt als „Alle", E10). Gefiltert wird hier ueber das gelieferte Feld
 * `ueberfaellig` — ob eine Rechnung ueberfaellig ist, sagt der Server, die Ansicht rechnet nichts
 * (E3). Die Wahl steht auch ohne Schreibrecht da: Lesen darf jede Rolle (Kriterium 17).
 */

/** Die Liste ist die erste Stufe des Pfades — ueber ihr steht nichts (E6). */
const KEIN_WEG: readonly PfadVerweis[] = [];

const LAEDT = 'Rechnungen werden geladen …';
const AUSFALL = 'Die Rechnungen sind gerade nicht zu erreichen. Bitte später erneut versuchen.';
const LEER =
  'Noch keine Rechnung. Schreiben Sie die erste über „Neue Rechnung" oder tragen Sie eine ' +
  'frühere über „Rechnung nachtragen" nach.';
/** Die Leere ohne Schreibrecht — ohne Verweis auf Tasten, die dann fehlen. */
const LEER_LESEND = 'Noch keine Rechnung.';
/** Die Leere unter „Überfällig" (Kriterium 6). */
const LEER_UEBERFAELLIG = 'Keine Rechnung ist überfällig.';

/** Der Parameter der Adresse, der die Wahl traegt, und sein einziger Wert neben „Alle" (E10). */
const PARAM_ZEIGEN = 'zeigen';
const UEBERFAELLIG = 'ueberfaellig';
const ALLE = 'alle';

/** Was die Wahl zeigt: alle Rechnungen oder nur die ueberfaelligen. */
type Zeigen = typeof ALLE | typeof UEBERFAELLIG;

/** Liest die Wahl aus der Adresse; ein fehlender oder unbekannter Wert gilt als „Alle" (E10). */
function alsZeigen(wert: string | null): Zeigen {
  return wert === UEBERFAELLIG ? UEBERFAELLIG : ALLE;
}

const WAHL_LAEDT = 'Die abrechenbaren Angebote werden geladen …';
const WAHL_AUSFALL =
  'Die abrechenbaren Angebote sind gerade nicht zu erreichen. Bitte später erneut versuchen.';
const WAHL_LEER =
  'Kein Angebot ist abrechenbar. Ein Angebot muss bestellt sein und noch etwas offen haben.';

/** Was an der Stelle der Nummer steht, solange die Rechnung keine hat (Kriterium 15). */
const OHNE_NUMMER = 'Entwurf';

const SPALTEN: readonly TafelSpalte[] = [
  'Nummer',
  'Firma',
  'Rechnungsdatum',
  'Fällig am',
  'Bezahlt am',
  { beschriftung: 'Betrag', zahl: true },
  'Zustand',
  'Dokument',
];

/** Die Symbolgroesse in den Tasten (wie in {@link AngebotPage}). */
const SYMBOL_TASTE = 16;

/** Was die Ansicht gerade weiss. */
type Stand =
  | { readonly art: 'laedt' }
  | { readonly art: 'daten'; readonly uebersicht: RechnungenUebersicht }
  | { readonly art: 'fehler' };

/** Was die Wahl gerade weiss. */
type Wahlstand =
  | { readonly art: 'laedt' }
  | { readonly art: 'daten'; readonly wahl: AbrechenbareAngebote }
  | { readonly art: 'fehler' };

/** Holt die Liste und macht auch aus dem Fehlschlag einen Stand. */
async function laden(): Promise<Stand> {
  try {
    return { art: 'daten', uebersicht: await rechnungenUebersicht() };
  } catch {
    return { art: 'fehler' };
  }
}

/** Holt die abrechenbaren Angebote und macht auch aus dem Fehlschlag einen Stand. */
async function wahlLaden(): Promise<Wahlstand> {
  try {
    return { art: 'daten', wahl: await abrechenbareAngebote() };
  } catch {
    return { art: 'fehler' };
  }
}

/** Der Schluessel einer Zeile: Die Kennung allein ist ueber beide Arten nicht eindeutig (E21). */
function schluessel(rechnung: RechnungZeile): string {
  return `${rechnung.nachgetragen ? 'nachgetragen' : 'rechnung'}-${String(rechnung.id)}`;
}

/** Der Weg zur Einzelansicht, je Art (E21). */
function wegZu(rechnung: RechnungZeile): string {
  const kennung = String(rechnung.id);
  return rechnung.nachgetragen ? `/rechnungen/nachgetragen/${kennung}` : `/rechnungen/${kennung}`;
}

/** Der Weg zum Dokument, je Art (E18). */
function dokumentPfad(rechnung: RechnungZeile): string {
  return rechnung.nachgetragen
    ? nachtragDokumentPfad(rechnung.id)
    : rechnungDokumentPfad(rechnung.id);
}

/** Eine Zeile der Tafel; die Nummernspalte traegt den Weg zur Rechnung. */
function Zeile({ rechnung }: { readonly rechnung: RechnungZeile }) {
  return (
    <Box component="tr">
      <Box component="td" sx={{ fontWeight: 500, whiteSpace: 'nowrap' }}>
        <Box
          component={RouterLink}
          to={wegZu(rechnung)}
          className={ZAHLEN_KLASSE}
          sx={(theme) => ({
            color: 'inherit',
            textDecoration: 'none',
            '&:hover': { color: theme.vars.palette.kupferwolke.kupfer },
          })}
        >
          {rechnung.nummer ?? OHNE_NUMMER}
        </Box>
      </Box>
      <Box component="td">{rechnung.firmaName}</Box>
      <Box component="td" className={ZAHLEN_KLASSE} sx={{ whiteSpace: 'nowrap' }}>
        {tagWort(rechnung.rechnungDatum)}
      </Box>
      <Box component="td" className={ZAHLEN_KLASSE} sx={{ whiteSpace: 'nowrap' }}>
        {rechnung.faelligAm === null ? null : tagWort(rechnung.faelligAm)}
      </Box>
      <Box component="td" className={ZAHLEN_KLASSE} sx={{ whiteSpace: 'nowrap' }}>
        {rechnung.bezahltAm === null ? null : tagWort(rechnung.bezahltAm)}
      </Box>
      <Box
        component="td"
        className={ZAHLEN_KLASSE}
        sx={{ fontWeight: 600, whiteSpace: 'nowrap', textAlign: 'right' }}
      >
        {euro(rechnung.bruttoInCent)}
      </Box>
      <Box component="td">
        <Box sx={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
          <RechnungszustandChip zustand={rechnung.zustand} ueberfaellig={rechnung.ueberfaellig} />
          {rechnung.nachgetragen ? <NachgetragenChip /> : null}
        </Box>
        {rechnung.erinnertAm === null ? null : (
          <Typography
            variant="caption"
            component="div"
            className={ZAHLEN_KLASSE}
            sx={(theme) => ({
              marginTop: '4px',
              whiteSpace: 'nowrap',
              color: theme.vars.palette.kupferwolke.textMatt,
            })}
          >
            erinnert am {tagWort(rechnung.erinnertAm)}
          </Typography>
        )}
      </Box>
      <Box component="td" sx={{ textAlign: 'right' }}>
        {rechnung.dokument ? (
          <Button
            component="a"
            href={dokumentPfad(rechnung)}
            download
            aria-label="Herunterladen"
            sx={weichSx}
          >
            <TastenSymbol>
              <IconDownload size={SYMBOL_TASTE} stroke={1.8} />
            </TastenSymbol>
          </Button>
        ) : null}
      </Box>
    </Box>
  );
}

/** Ein abrechenbares Angebot als Zeile der Wahl: Firma, Angebotsdatum, offener Betrag. */
function Wahlzeile({
  angebot,
  laeuft,
  waehlen,
}: {
  readonly angebot: AbrechenbaresAngebot;
  readonly laeuft: boolean;
  readonly waehlen: () => void;
}) {
  return (
    <Box
      component="button"
      type="button"
      onClick={waehlen}
      disabled={laeuft}
      sx={(theme) => ({
        display: 'flex',
        alignItems: 'center',
        gap: '12px',
        flexWrap: 'wrap',
        width: '100%',
        padding: '12px 14px',
        border: 0,
        cursor: 'pointer',
        textAlign: 'left',
        fontFamily: 'inherit',
        fontSize: 13.5,
        color: theme.vars.palette.kupferwolke.text,
        borderRadius: `${RADIUS_KLEIN}px`,
        background: 'transparent',
        '&:hover': { background: theme.vars.palette.kupferwolke.flaecheWeich },
        '&:disabled': { cursor: 'default' },
      })}
    >
      <Box component="span" sx={{ fontWeight: 600, flex: '1 1 160px' }}>
        {angebot.firmaName}
      </Box>
      {angebot.titel !== null && (
        <Box component="span" sx={{ flex: '1 1 160px', overflowWrap: 'anywhere' }}>
          {angebot.titel}
        </Box>
      )}
      <Box
        component="span"
        className={ZAHLEN_KLASSE}
        sx={(theme) => ({ color: theme.vars.palette.kupferwolke.textMatt })}
      >
        {tagWort(angebot.angebotDatum)}
      </Box>
      <Box
        component="span"
        className={ZAHLEN_KLASSE}
        sx={{ fontWeight: 600, marginLeft: 'auto', whiteSpace: 'nowrap' }}
      >
        {euro(angebot.offenerBetragInCent)}
      </Box>
    </Box>
  );
}

/**
 * Die Wahl „Alle"/„Überfällig" im Kartenkopf (E10): zwei sichtbare Moeglichkeiten, genau eine
 * gewaehlt. Gestaltet wie der Schalter der Firmenuebersicht — gewaehlt liegt auf Pfirsich, Form und
 * Farbe sagen dasselbe (CLAUDE-design.md, „Zustandsformen").
 */
function Zeigenwahl({
  zeigen,
  waehlen,
}: {
  readonly zeigen: Zeigen;
  readonly waehlen: (neu: Zeigen) => void;
}) {
  return (
    <ToggleButtonGroup
      exclusive
      size="small"
      value={zeigen}
      aria-label="Rechnungen zeigen"
      onChange={(_ereignis, neu: Zeigen | null) => {
        // Ein Klick auf die schon gewaehlte Taste liefert `null`; die Wahl bleibt dann stehen.
        if (neu !== null) {
          waehlen(neu);
        }
      }}
      sx={(theme) => ({
        borderRadius: `${RADIUS_RUND}px`,
        background: theme.vars.palette.kupferwolke.flaecheWeich,
        boxShadow: `inset 0 0 0 1px ${theme.vars.palette.kupferwolke.linie}`,
        '& .MuiToggleButton-root': {
          fontSize: 11.5,
          fontWeight: 500,
          textTransform: 'none',
          padding: '4px 12px',
          border: 0,
          borderRadius: `${RADIUS_RUND}px`,
          color: theme.vars.palette.kupferwolke.textMatt,
        },
        '& .MuiToggleButton-root.Mui-selected': {
          color: theme.vars.palette.kupferwolke.toenung.pfirsich.schrift,
          background: theme.vars.palette.kupferwolke.toenung.pfirsich.flaeche,
        },
      })}
    >
      <ToggleButton value={ALLE}>Alle</ToggleButton>
      <ToggleButton value={UEBERFAELLIG}>Überfällig</ToggleButton>
    </ToggleButtonGroup>
  );
}

/** Der Satz zur Leere in kleiner, matter Schrift — als Status, damit er vorgelesen wird. */
function Leersatz({ children }: { readonly children: ReactNode }) {
  return (
    <Typography
      role="status"
      sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textMatt })}
    >
      {children}
    </Typography>
  );
}

/** Was in der Karte steht: Ladehinweis, Meldung, Satz zur Leere oder die Tafel. */
function inhaltZu(stand: Stand, darfSchreiben: boolean, zeigen: Zeigen): ReactNode {
  if (stand.art === 'laedt') {
    return (
      <Typography
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        {LAEDT}
      </Typography>
    );
  }
  if (stand.art === 'fehler') {
    return <Alert severity="error">{AUSFALL}</Alert>;
  }
  const rechnungen =
    zeigen === UEBERFAELLIG
      ? stand.uebersicht.rechnungen.filter((rechnung) => rechnung.ueberfaellig)
      : stand.uebersicht.rechnungen;
  if (rechnungen.length === 0) {
    if (zeigen === UEBERFAELLIG) {
      return <Leersatz>{LEER_UEBERFAELLIG}</Leersatz>;
    }
    return <Leersatz>{darfSchreiben ? LEER : LEER_LESEND}</Leersatz>;
  }
  return (
    <Tafel beschriftung="Rechnungen" spalten={SPALTEN}>
      {rechnungen.map((rechnung) => (
        <Zeile key={schluessel(rechnung)} rechnung={rechnung} />
      ))}
    </Tafel>
  );
}

export default function RechnungenPage() {
  const { darfFachlichSchreiben } = useRechte();
  useKopfPfad(KEIN_WEG, 'Rechnungen');
  const navigate = useNavigate();
  const [parameter, setzeParameter] = useSearchParams();
  const zeigen = alsZeigen(parameter.get(PARAM_ZEIGEN));
  const titelId = useId();
  const [stand, setzeStand] = useState<Stand>({ art: 'laedt' });
  const [wahlOffen, setzeWahlOffen] = useState(false);
  const [wahlstand, setzeWahlstand] = useState<Wahlstand>({ art: 'laedt' });
  const [meldung, setzeMeldung] = useState<string | null>(null);
  const [laeuft, setzeLaeuft] = useState(false);
  const [monat, setzeMonat] = useState(monatswahlWert);

  useEffect(() => {
    let gueltig = true;
    void laden().then((neu) => {
      if (gueltig) {
        setzeStand(neu);
      }
    });
    return () => {
      gueltig = false;
    };
  }, []);

  useEffect(() => {
    if (!wahlOffen) {
      return;
    }
    let gueltig = true;
    setzeWahlstand({ art: 'laedt' });
    void wahlLaden().then((neu) => {
      // Die Wahl wurde geschlossen, bevor die Antwort kam; sie schreibt dann nichts mehr.
      if (gueltig) {
        setzeWahlstand(neu);
      }
    });
    return () => {
      gueltig = false;
    };
  }, [wahlOffen]);

  const schliessen = () => {
    setzeWahlOffen(false);
    setzeMeldung(null);
  };

  /** Die Wahl eines Angebots: Der Entwurf entsteht am Server, die Antwort nennt seine Kennung. */
  const waehlen = async (angebotId: number) => {
    setzeMeldung(null);
    setzeLaeuft(true);
    try {
      const entwurf = await rechnungAnlegen(angebotId, monatOderKeiner(monat));
      navigate(`/rechnungen/${String(entwurf.id)}`);
    } catch (ursache: unknown) {
      // Die Meldung des Servers, wo er eine schickt — er allein weiss, warum er abgewiesen hat.
      setzeMeldung(ursache instanceof ApiError ? ursache.message : ALLGEMEINE_MELDUNG);
    } finally {
      setzeLaeuft(false);
    }
  };

  let wahlinhalt: ReactNode;
  if (wahlstand.art === 'laedt') {
    wahlinhalt = (
      <Typography
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        {WAHL_LAEDT}
      </Typography>
    );
  } else if (wahlstand.art === 'fehler') {
    wahlinhalt = <Alert severity="error">{WAHL_AUSFALL}</Alert>;
  } else if (wahlstand.wahl.angebote.length === 0) {
    wahlinhalt = (
      <Typography
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textMatt })}
      >
        {WAHL_LEER}
      </Typography>
    );
  } else {
    wahlinhalt = (
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: '2px' }}>
        {wahlstand.wahl.angebote.map((angebot) => (
          <Wahlzeile
            key={angebot.angebotId}
            angebot={angebot}
            laeuft={laeuft}
            waehlen={() => {
              void waehlen(angebot.angebotId);
            }}
          />
        ))}
      </Box>
    );
  }

  return (
    <Box sx={{ display: 'flex', flexDirection: 'column', gap: ABSTAND_BUEHNE }}>
      <Karte
        titel="Rechnungen"
        titelEbene={1}
        werkzeug={
          <Box sx={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
            <Zeigenwahl
              zeigen={zeigen}
              waehlen={(neu) => {
                // Geschoben statt ersetzt: Die Wahl ist eine Handlung, die „zurueck"
                // zuruecknehmen koennen soll — wie der Filter der Angebote.
                setzeParameter(neu === UEBERFAELLIG ? { [PARAM_ZEIGEN]: UEBERFAELLIG } : {});
              }}
            />
            {darfFachlichSchreiben ? (
              <>
                <WeicheTaste
                to="/rechnungen/nachtragen"
                symbol={<IconFileImport size={SYMBOL_TASTE} stroke={1.8} />}
              >
                Rechnung nachtragen
              </WeicheTaste>
              <KupferTaste
                onClick={() => {
                  setzeWahlOffen(true);
                }}
                disabled={laeuft}
                symbol={<IconFilePlus size={SYMBOL_TASTE} stroke={1.8} />}
              >
                Neue Rechnung
                </KupferTaste>
              </>
            ) : null}
          </Box>
        }
      >
        {inhaltZu(stand, darfFachlichSchreiben, zeigen)}
      </Karte>
      {wahlOffen ? (
        <Dialog open onClose={schliessen} fullWidth maxWidth="sm" aria-labelledby={titelId}>
          <DialogTitle id={titelId} sx={{ fontSize: 16 }}>
            Neue Rechnung
          </DialogTitle>
          <DialogContent sx={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            {meldung === null ? null : <Alert severity="error">{meldung}</Alert>}
            <Monatswahl monat={monat} setzeMonat={setzeMonat} disabled={laeuft} />
            {wahlinhalt}
          </DialogContent>
          <DialogActions sx={{ padding: '4px 24px 20px' }}>
            <WeicheTaste onClick={schliessen} disabled={laeuft}>
              Abbrechen
            </WeicheTaste>
          </DialogActions>
        </Dialog>
      ) : null}
    </Box>
  );
}
