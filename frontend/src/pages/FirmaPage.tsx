import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Typography from '@mui/material/Typography';
import {
  IconArchive,
  IconArchiveOff,
  IconCircleCheck,
  IconDeviceMobile,
  IconFilePlus,
  IconMail,
  IconMapPin,
  IconPencil,
  IconPhone,
  IconUserPlus,
} from '@tabler/icons-react';
import { useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { useNavigate, useParams } from 'react-router-dom';

import {
  ansprechpartnerAktivieren,
  ansprechpartnerStilllegen,
  firmaAktivieren,
  firmaLesen,
  firmaStilllegen,
} from '../api/firmen';
import type { Ansprechpartner, Firma } from '../api/firmen';
import { angeboteDerFirma } from '../api/angebote';
import type { AngebotZeile } from '../api/angebote';
import { useRechte } from '../auth/rechte';
import AktionsMenue from '../components/AktionsMenue';
import Angebotsliste from '../components/Angebotsliste';
import type { AktionsEintrag } from '../components/AktionsMenue';
import Innenkarte, { HinzufuegenKachel, InnenkartenRaster } from '../components/Innenkarte';
import Angabenliste from '../components/Angabenliste';
import Karte from '../components/Karte';
import Konfliktmeldung from '../components/Konfliktmeldung';
import Kopfkarte from '../components/Kopfkarte';
import { useKopfPfad } from '../components/KopfPfad';
import type { PfadVerweis } from '../components/KopfPfad';
import KupferTaste from '../components/KupferTaste';
import Verlauf from '../components/Verlauf';
import WeicheTaste from '../components/WeicheTaste';
import Wiedervorlage from '../components/Wiedervorlage';
import ZustandsChip from '../components/ZustandsChip';
import { istBearbeitungskonflikt, nichtGefunden } from '../lib/apifehler';
import { kennungAus } from '../lib/kennung';
import { namensZug } from '../lib/namenszug';
import { emailZiel, telefonZiel } from '../lib/telefonlink';
import { ABSTAND_BUEHNE } from '../theme';

/**
 * Die Detailansicht einer Firma (Kriterien 5, 10, 13, 14) in der Kupferwolke.
 *
 * Als erste Karte die {@link Wiedervorlage} (Plan #568, E17; ihre Ueberschrift der Ebene 2 steht
 * vor der einen `h1`), Meldungen der Ansicht darueber. Dann die {@link Kopfkarte} mit Mal, Namen,
 * Adresszeile und genau einem Zustands-Chip, rechts die Aktionen; darunter die Ansprechpartner
 * als {@link Innenkarte}n im Raster, danach die Stammdaten, die Angebote an die Firma und als
 * letzte Karte der {@link Verlauf} (Plan #527, E19): Er laedt selbst, und sein Ausfall meldet nur
 * seine Karte. Die Kupfertaste der Ansicht ist „Angebot anlegen": Ein Angebot entsteht an der Firma
 * (Issue #126). Vier Zusagen tragen die Ansicht:
 *
 * <ul>
 *   <li><b>Kein Platzhalter fuer eine fehlende Angabe</b> (Kriterium 5) — ein Teil der Adresszeile
 *       und eine Stammdaten-Zeile entstehen nur, wo ein Wert steht. Ein „—" waere eine Zeile, die
 *       der Screenreader vorliest, ohne dass sie etwas sagt.</li>
 *   <li><b>Aktive vor stillgelegten</b> (Kriterium 10, E15). Die stillgelegte Kachel bleibt im
 *       Raster und traegt ihren Zustand als Chip mit Wort — die matte Schrift stuetzt ihn nur.</li>
 *   <li><b>Folgenreiches steht im ⋯-Menue</b> (CLAUDE-design.md, „Tasten") — Stilllegen fragt vor
 *       der Ausfuehrung nach, Wiederaktivieren laeuft ohne Zwischenschritt.</li>
 *   <li><b>Alle Wege bleiben offen, auch bei stillgelegter Firma</b> (Kriterium 14) — stillgelegt
 *       heisst „nicht mehr im Angebot", nicht „gesperrt". Die eine Ausnahme ist ein neues Angebot:
 *       An eine stillgelegte Firma geht keines, die Taste fehlt dort.</li>
 * </ul>
 *
 * Nach dem Stilllegen oder Wiederaktivieren zeigt die Ansicht den Stand des Servers, statt ihn
 * selbst umzuschalten: Der Server ist die Quelle der Wahrheit, und nur so sieht der Benutzer, was
 * dort tatsaechlich steht. Die Firma bringt ihn in der Antwort mit; nach einem Ansprechpartner
 * liest die Ansicht die Firma neu.
 *
 * <b>Jedes Umschalten legt den gezeigten Stand vor</b> (#411, Kriterium 4; Plan #415, E2, E18):
 * die Version der Firma beziehungsweise des Ansprechpartners. Hat inzwischen jemand anderes
 * geaendert, weist der Server ab, und statt der Ausfallmeldung steht die {@link Konfliktmeldung}
 * ueber der Ansicht. „Neu laden" holt den Stand des Servers samt neuer Versionen; den Schritt loest
 * man danach auf dem neuen Stand erneut aus. Eigene Eingaben gibt es hier keine — die Ansicht hat
 * kein Formular.
 *
 * Ohne Schreibrecht fehlen die Aktionen der Kopfkarte, die ⋯-Menues der Ansprechpartner und die
 * Hinzufuegen-Kachel (Kriterium 10 von #409, Plan #414, A10); Kontaktwege und Angebote bleiben.
 */

const NICHT_GEFUNDEN = 'Diese Firma gibt es nicht.';
const AUSFALL = 'Die Firma ist gerade nicht zu erreichen. Bitte später erneut versuchen.';
const SCHALTEN_FEHLT = 'Der Stand der Firma wurde nicht geändert. Bitte später erneut versuchen.';
const PARTNER_SCHALTEN_FEHLT =
  'Der Stand des Ansprechpartners wurde nicht geändert. Bitte später erneut versuchen.';
const OHNE_ANSPRECHPARTNER = 'Noch kein Ansprechpartner angelegt.';
const AUSFALL_NEU_LADEN = 'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte erneut versuchen.';
const ANGEBOTE_AUSFALL =
  'Die Angebote sind gerade nicht zu erreichen. Bitte später erneut versuchen.';

/** Die Saetze der beiden Rueckfragen — sie erklaeren die Folge, nicht die Aktion. */
const FIRMA_FRAGE =
  'Eine stillgelegte Firma steht nicht mehr zur Auswahl. Ihre Angebote bleiben erhalten.';
const PARTNER_FRAGE =
  'Ein stillgelegter Ansprechpartner steht nicht mehr zur Auswahl. Seine Angaben bleiben erhalten.';

/** Die Symbolgroessen: 14 px in Chip und Kontaktzeile, 16 px in Tasten und Menueeintraegen. */
const SYMBOL_KLEIN = 14;
const SYMBOL_TASTE = 16;

/** Was die Ansicht gerade weiss. */
type Stand =
  | { readonly art: 'laedt' }
  | { readonly art: 'daten'; readonly firma: Firma }
  | { readonly art: 'unbekannt' }
  | { readonly art: 'ausfall' };

/**
 * Was die Ansicht ueber die Angebote der Firma weiss (Kriterium 20).
 *
 * Ein eigener Stand neben dem der Firma, weil es ein eigener Leseweg ist (E2): Faellt er aus,
 * bleiben die Angaben der Firma und ihre Ansprechpartner sichtbar — nur die eine Karte meldet.
 */
type AngebotStand =
  | { readonly art: 'laedt' }
  | { readonly art: 'daten'; readonly angebote: readonly AngebotZeile[] }
  | { readonly art: 'ausfall' };

/** Ein dekoratives Symbol in einer Zeile — es stuetzt das Wort daneben und wird nicht vorgelesen. */
function StuetzSymbol({ children }: { readonly children: ReactNode }) {
  return (
    <Box component="span" aria-hidden sx={{ display: 'flex', flex: 'none' }}>
      {children}
    </Box>
  );
}

/**
 * Die Adresszeile der Kopfkarte: „Straße · PLZ Ort · Land", leere Teile entfallen. Das Land
 * steht mit seinem Namen, nicht mit dem Kuerzel (Issue #463).
 *
 * `undefined`, wo keine einzige Angabe steht — die Kopfkarte laesst ihre Zeile dann ganz weg,
 * statt eine leere Zeile mit Symbol zu zeigen (Kriterium 5).
 */
function adressZeile(firma: Firma): ReactNode {
  const ortsteil = [firma.plz, firma.ort].filter((teil): teil is string => teil !== null).join(' ');
  const teile = [firma.strasse, ortsteil === '' ? null : ortsteil, firma.landName].filter(
    (teil): teil is string => teil !== null,
  );
  if (teile.length === 0) {
    return undefined;
  }
  return (
    <>
      <StuetzSymbol>
        <IconMapPin size={SYMBOL_KLEIN} stroke={1.8} />
      </StuetzSymbol>
      {teile.join(' · ')}
    </>
  );
}

/** Der Zustands-Chip eines Objekts: „Aktiv" auf Salbei, „Stillgelegt" auf Rose. */
function zustandsChip(aktiv: boolean) {
  return aktiv ? (
    <ZustandsChip
      wort="Aktiv"
      toenung="salbei"
      symbol={<IconCircleCheck size={SYMBOL_KLEIN} stroke={1.8} />}
    />
  ) : (
    <ZustandsChip
      wort="Stillgelegt"
      toenung="rose"
      symbol={<IconArchive size={SYMBOL_KLEIN} stroke={1.8} />}
    />
  );
}

/**
 * Der Eintrag, der ein Objekt stilllegt beziehungsweise wieder aktiviert.
 *
 * Nur das Stilllegen traegt eine `rueckfrage` — Wiederaktivieren nimmt nichts weg und laeuft ohne
 * Zwischenschritt (CLAUDE-design.md, „Tasten").
 */
function schaltEintrag(aktiv: boolean, frage: string, onAuswahl: () => void): AktionsEintrag {
  return aktiv
    ? {
        titel: 'Stilllegen',
        symbol: <IconArchive size={SYMBOL_TASTE} stroke={1.8} />,
        rueckfrage: frage,
        onAuswahl,
      }
    : {
        titel: 'Wieder aktivieren',
        symbol: <IconArchiveOff size={SYMBOL_TASTE} stroke={1.8} />,
        onAuswahl,
      };
}

/**
 * Eine Kontaktangabe des Ansprechpartners (E16).
 *
 * Wo `telefonlink.ts` kein Ziel bildet — ein Wert, der keine waehlbare Nummer und keine Adresse
 * ist —, bleibt die Angabe als Text stehen. Ein Link, der nirgendwohin fuehrt, waere nur ein
 * weiteres Ziel fuer den Tabulator. Gestalt und Farbe kommen aus der {@link Innenkarte}; hier
 * steht ein schlichtes `a` beziehungsweise `span`.
 */
interface KontaktAngabe {
  readonly art: string;
  readonly wert: string;
  readonly ziel: (wert: string) => string | null;
  readonly symbol: ReactNode;
}

/** Derselbe Weg, solange noch offen ist, ob eine Angabe hinterlegt ist. */
type MoeglicheAngabe = Omit<KontaktAngabe, 'wert'> & { readonly wert: string | null };

function Kontakt({ angabe }: { readonly angabe: KontaktAngabe }) {
  const adresse = angabe.ziel(angabe.wert);
  const inhalt = (
    <>
      <StuetzSymbol>{angabe.symbol}</StuetzSymbol>
      {angabe.wert}
    </>
  );
  if (adresse === null) {
    return <span>{inhalt}</span>;
  }
  return <a href={adresse}>{inhalt}</a>;
}

/** Die belegten Kontaktwege eines Ansprechpartners, in fester Reihenfolge. */
function kontakteVon(partner: Ansprechpartner): readonly KontaktAngabe[] {
  const moeglich: readonly MoeglicheAngabe[] = [
    {
      art: 'email',
      wert: partner.email,
      ziel: emailZiel,
      symbol: <IconMail size={SYMBOL_KLEIN} stroke={1.8} />,
    },
    {
      art: 'festnetz',
      wert: partner.telefonFestnetz,
      ziel: telefonZiel,
      symbol: <IconPhone size={SYMBOL_KLEIN} stroke={1.8} />,
    },
    {
      art: 'mobil',
      wert: partner.telefonMobil,
      ziel: telefonZiel,
      symbol: <IconDeviceMobile size={SYMBOL_KLEIN} stroke={1.8} />,
    },
  ];
  return moeglich.filter((angabe): angabe is KontaktAngabe => angabe.wert !== null);
}

/**
 * Die Kachel eines Ansprechpartners (Kriterium 15).
 *
 * Das ⋯-Menue traegt den Namen des Ansprechpartners in seiner Benennung. Eine Reihe von Kacheln
 * mit lauter Tasten „Aktionen" waere mit dem Screenreader nicht zu unterscheiden — und auch nicht
 * von dem Menue der Firma in der Kopfkarte.
 */
function Partnerkachel({
  partner,
  firmaId,
  schalte,
}: {
  readonly partner: Ansprechpartner;
  readonly firmaId: number;
  /** Stilllegen und Wiederaktivieren — fehlt ohne Schreibrecht, und mit ihm das ⋯-Menue. */
  readonly schalte: ((partner: Ansprechpartner) => void) | null;
}) {
  const navigate = useNavigate();
  const name = namensZug(partner);
  const kontakte = kontakteVon(partner);
  return (
    <Innenkarte
      name={name}
      matt={!partner.aktiv}
      zustand={partner.aktiv ? undefined : zustandsChip(false)}
      unterzeile={partner.rolle ?? undefined}
      aktion={
        schalte === null ? undefined : (
          <AktionsMenue
            name={`Aktionen für ${name}`}
            objekt={name}
            eintraege={[
              {
                titel: 'Bearbeiten',
                symbol: <IconPencil size={SYMBOL_TASTE} stroke={1.8} />,
                onAuswahl: () => {
                  navigate(
                    `/firmen/${String(firmaId)}/ansprechpartner/${String(partner.id)}/bearbeiten`,
                  );
                },
              },
              schaltEintrag(partner.aktiv, PARTNER_FRAGE, () => {
                schalte(partner);
              }),
            ]}
          />
        )
      }
    >
      {kontakte.length === 0
        ? undefined
        : kontakte.map((angabe) => <Kontakt key={angabe.art} angabe={angabe} />)}
    </Innenkarte>
  );
}

/**
 * Die Ansprechpartner der Firma: aktive zuerst, die stillgelegten danach (Kriterium 10), und als
 * letzte Kachel die Hinzufuegen-Kachel (Vorlage `.neu` Z. 91–92) — sie und die ⋯-Menues nur mit
 * Schreibrecht (Kriterium 10 von #409).
 */
function Ansprechpartnerkarte({
  firma,
  schalte,
}: {
  readonly firma: Firma;
  readonly schalte: ((partner: Ansprechpartner) => void) | null;
}) {
  const geordnet = [
    ...firma.ansprechpartner.filter((einer) => einer.aktiv),
    ...firma.ansprechpartner.filter((einer) => !einer.aktiv),
  ];
  return (
    <Karte titel="Ansprechpartner" anzahl={firma.ansprechpartner.length}>
      {geordnet.length === 0 ? (
        <Typography
          role="status"
          sx={(theme) => ({
            marginBottom: '14px',
            fontSize: 12.5,
            color: theme.vars.palette.kupferwolke.textMatt,
          })}
        >
          {OHNE_ANSPRECHPARTNER}
        </Typography>
      ) : null}
      <InnenkartenRaster>
        {geordnet.map((partner) => (
          <Partnerkachel
            key={partner.id}
            partner={partner}
            firmaId={firma.id}
            schalte={schalte}
          />
        ))}
        {schalte === null ? null : (
          <HinzufuegenKachel
            to={`/firmen/${String(firma.id)}/ansprechpartner/neu`}
            symbol={<IconUserPlus size={18} stroke={1.8} />}
          >
            Ansprechpartner hinzufügen
          </HinzufuegenKachel>
        )}
      </InnenkartenRaster>
    </Karte>
  );
}

/**
 * Die Stammdaten, die nicht in die Adresszeile der Kopfkarte gehen (CLAUDE-design.md,
 * „Bausteine": Beschriftung–Wert-Liste, Beschriftung in Text schwach).
 *
 * Ohne eine einzige Angabe entsteht die Karte nicht — eine leere Karte mit Kopf waere eine
 * Ueberschrift ohne Inhalt.
 */
function Stammdatenkarte({ firma }: { readonly firma: Firma }) {
  const zeilen = [
    { name: 'Steuernummer', wert: firma.steuernummer },
    { name: 'Umsatzsteuer-Identifikationsnummer', wert: firma.umsatzsteuerId },
  ].filter((zeile): zeile is { name: string; wert: string } => zeile.wert !== null);
  if (zeilen.length === 0) {
    return null;
  }
  return (
    <Karte titel="Stammdaten">
      <Angabenliste zeilen={zeilen} />
    </Karte>
  );
}

/** Der Inhalt der Karte „Angebote" (Kriterium 20): laden, melden oder die Liste. */
function Angebotekarte({ stand }: { readonly stand: AngebotStand }) {
  if (stand.art === 'laedt') {
    return (
      <Typography
        sx={(theme) => ({ fontSize: 12.5, color: theme.vars.palette.kupferwolke.textSchwach })}
      >
        Angebote werden geladen …
      </Typography>
    );
  }
  if (stand.art === 'ausfall') {
    return <Alert severity="error">{ANGEBOTE_AUSFALL}</Alert>;
  }
  return <Angebotsliste angebote={stand.angebote} />;
}

/** Wohin die Konfliktmeldung fuehrt, wenn es den Eintrag nicht mehr gibt. */
const UEBERSICHT = '/firmen';

/** Ueber jeder Firmen-Ansicht steht die Uebersicht (E6). */
const ZU_FIRMEN: readonly PfadVerweis[] = [{ titel: 'Firmen', ziel: '/firmen' }];

/**
 * Die Aktionen der Kopfkarte fuer ein Konto mit Schreibrecht; „Angebot anlegen" steht nur an
 * einer aktiven Firma.
 */
function firmenAktionen(firma: Firma, schalten: () => void): ReactNode {
  return (
    <>
      <WeicheTaste
        to={`/firmen/${String(firma.id)}/bearbeiten`}
        symbol={<IconPencil size={SYMBOL_TASTE} stroke={1.8} />}
      >
        Bearbeiten
      </WeicheTaste>
      <WeicheTaste
        to={`/firmen/${String(firma.id)}/ansprechpartner/neu`}
        symbol={<IconUserPlus size={SYMBOL_TASTE} stroke={1.8} />}
      >
        Neuer Ansprechpartner
      </WeicheTaste>
      {firma.aktiv ? (
        <KupferTaste
          to={`/firmen/${String(firma.id)}/angebote/neu`}
          symbol={<IconFilePlus size={SYMBOL_TASTE} stroke={1.8} />}
        >
          Angebot anlegen
        </KupferTaste>
      ) : null}
      <AktionsMenue
        name={`Aktionen für ${firma.name}`}
        objekt={firma.name}
        eintraege={[schaltEintrag(firma.aktiv, FIRMA_FRAGE, schalten)]}
      />
    </>
  );
}

/** Die Zahl an der Karte „Angebote" — erst, wenn die Angebote gelesen sind. */
function angebotAnzahl(stand: AngebotStand): number | undefined {
  return stand.art === 'daten' ? stand.angebote.length : undefined;
}

export default function FirmaPage() {
  const { darfFachlichSchreiben } = useRechte();
  const { id } = useParams();
  const kennung = kennungAus(id);
  const [stand, setzeStand] = useState<Stand>({ art: 'laedt' });
  const [schaltFehler, setzeSchaltFehler] = useState<string | null>(null);
  // Die Abweisung eines Umschaltens auf altem Stand, ungeprueft — die Konfliktmeldung liest sie.
  const [abweisung, setzeAbweisung] = useState<unknown>(null);
  const [angebotStand, setzeAngebotStand] = useState<AngebotStand>({ art: 'laedt' });
  // Solange die Firma nicht gelesen ist, traegt die Endstufe das Wort „Firma": Ein Pfad, der
  // erst spaeter erscheint, liesse den Kopf bei jedem Aufruf einmal springen.
  useKopfPfad(ZU_FIRMEN, stand.art === 'daten' ? stand.firma.name : 'Firma');

  // Der zweite Leseweg laeuft neben dem ersten und mit eigenem Stand (E2): Er haengt nicht an der
  // Antwort der Firma, und sein Ausfall nimmt der Ansicht nicht die Angaben.
  useEffect(() => {
    if (kennung === null) {
      return;
    }
    angeboteDerFirma(kennung)
      .then((antwort) => {
        setzeAngebotStand({ art: 'daten', angebote: antwort.angebote });
      })
      .catch(() => {
        setzeAngebotStand({ art: 'ausfall' });
      });
  }, [kennung]);

  useEffect(() => {
    if (kennung === null) {
      // Eine Kennung, die keine ist, geht gar nicht erst ans Netz (kennung.ts).
      setzeStand({ art: 'unbekannt' });
      return;
    }
    firmaLesen(kennung)
      .then((firma) => {
        setzeStand({ art: 'daten', firma });
      })
      .catch((ursache: unknown) => {
        setzeStand(nichtGefunden(ursache) ? { art: 'unbekannt' } : { art: 'ausfall' });
      });
  }, [kennung]);

  const schalten = async (firma: Firma) => {
    setzeSchaltFehler(null);
    setzeAbweisung(null);
    try {
      const neu = await (firma.aktiv
        ? firmaStilllegen(firma.id, firma.version)
        : firmaAktivieren(firma.id, firma.version));
      setzeStand({ art: 'daten', firma: neu });
    } catch (ursache) {
      if (istBearbeitungskonflikt(ursache)) {
        setzeAbweisung(ursache);
      } else {
        // Welcher Grund es war, hilft dem Benutzer nicht (CLAUDE-react.md).
        setzeSchaltFehler(SCHALTEN_FEHLT);
      }
    }
  };

  /**
   * Stilllegen und Wiederaktivieren einer Kachel (Kriterium 15).
   *
   * Wie bei der Firma liest die Ansicht danach neu: Erst die Antwort des Servers entscheidet, an
   * welcher Stelle des Rasters die Kachel steht.
   */
  const schaltePartner = async (firma: Firma, partner: Ansprechpartner) => {
    setzeSchaltFehler(null);
    setzeAbweisung(null);
    try {
      await (partner.aktiv
        ? ansprechpartnerStilllegen(firma.id, partner.id, partner.version)
        : ansprechpartnerAktivieren(firma.id, partner.id, partner.version));
      setzeStand({ art: 'daten', firma: await firmaLesen(firma.id) });
    } catch (ursache) {
      if (istBearbeitungskonflikt(ursache)) {
        setzeAbweisung(ursache);
      } else {
        setzeSchaltFehler(PARTNER_SCHALTEN_FEHLT);
      }
    }
  };

  /** „Neu laden" nach einer Abweisung: der Stand des Servers samt neuer Versionen (#411, Kr. 3). */
  const neuLaden = async (firma: Firma) => {
    setzeSchaltFehler(null);
    try {
      setzeStand({ art: 'daten', firma: await firmaLesen(firma.id) });
      setzeAbweisung(null);
    } catch {
      setzeSchaltFehler(AUSFALL_NEU_LADEN);
    }
  };

  let inhalt: ReactNode;
  if (stand.art === 'daten') {
    const firma = stand.firma;
    inhalt = (
      <>
        <Konfliktmeldung
          ursache={abweisung}
          onNeuLaden={() => {
            void neuLaden(firma);
          }}
          uebersicht={UEBERSICHT}
        />
        {/* Die erste Karte der Seite (Plan #568, E17); sie laedt selbst und meldet nur sich. */}
        <Wiedervorlage traeger={{ art: 'firma', id: firma.id }} />
        <Kopfkarte
          malName={firma.name}
          titel={firma.name}
          zeile={adressZeile(firma)}
          chips={zustandsChip(firma.aktiv)}
          aktionen={
            darfFachlichSchreiben
              ? firmenAktionen(firma, () => {
                  void schalten(firma);
                })
              : undefined
          }
        />
        <Ansprechpartnerkarte
          firma={firma}
          schalte={
            darfFachlichSchreiben
              ? (partner) => {
                  void schaltePartner(firma, partner);
                }
              : null
          }
        />
        <Stammdatenkarte firma={firma} />
        <Karte
          titel="Angebote"
          anzahl={angebotAnzahl(angebotStand)}
        >
          <Angebotekarte stand={angebotStand} />
        </Karte>
        <Verlauf firmaId={firma.id} ansprechpartner={firma.ansprechpartner} />
      </>
    );
  } else if (stand.art === 'laedt') {
    inhalt = (
      <Karte>
        <Typography
          sx={(theme) => ({
            fontSize: 12.5,
            color: theme.vars.palette.kupferwolke.textSchwach,
          })}
        >
          Die Firma wird geladen …
        </Typography>
      </Karte>
    );
  } else {
    inhalt = (
      <Karte>
        <Alert severity="error">
          {stand.art === 'unbekannt' ? NICHT_GEFUNDEN : AUSFALL}
        </Alert>
      </Karte>
    );
  }

  return (
    <Box
      sx={{
        display: 'flex',
        flexDirection: 'column',
        // Aussenabstand und Spalt bringt der Rahmen mit; hier bleibt nur der Abstand zwischen
        // den Bereichen der Buehne (CLAUDE-design.md, „Rahmen").
        gap: ABSTAND_BUEHNE,
      }}
    >
      {schaltFehler === null ? null : <Alert severity="error">{schaltFehler}</Alert>}
      {inhalt}
    </Box>
  );
}
