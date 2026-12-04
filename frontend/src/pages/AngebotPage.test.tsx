import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useNavigate } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, test, vi } from 'vitest';

import AngebotPage from './AngebotPage';
import KopfPfad, { KopfPfadProvider } from '../components/KopfPfad';
import { alsJson, fetchNachPfad, json, leer, problem } from '../test/fetchNachPfad';
import { euro } from '../lib/geld';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

const POSITION = {
  id: 3,
  bezeichnung: 'Konzeption',
  abrechnungsmodus: 'AUFWAND',
  menge: 2.5,
  einheit: 'PERSONENTAG',
  einzelpreis: 1000.01,
  betrag: 2500.03,
  leistungsjahr: '2026',
  leistungsmonat: null,
};

const ANGEBOT = {
  id: 9,
  firmaId: 5,
  firmaName: 'Adler AG',
  ansprechpartnerId: 8,
  ansprechpartnerName: 'Eva Adler',
  status: 'ABGEGEBEN',
  angebotDatum: '2026-09-24',
  angebotsnummer: null,
  gueltigBis: null,
  titel: 'Neue Website',
  beschreibung: 'Neue Website mit Redaktionssystem',
  intern: false,
  storniert: false,
  stornoGrund: null,
  positionen: [POSITION],
  summe: 2500.03,
  version: 0,
  geaendertVon: null,
};

const KOMMENTARE = 'GET /api/angebote/9/kommentare';
const ANLAGEN = 'GET /api/angebote/9/anlagen';
const ABRECHNUNG = 'GET /api/angebote/9/abrechnung';
const WIEDERVORLAGE = 'GET /api/angebote/9/wiedervorlage';

/** Ein Angebot, zu dem es noch keine Rechnung gibt (Issue #187). */
const LEERER_STAND = { positionen: [], rechnungen: [], angefallen: 0, schreibbar: false };

/**
 * Die selbstladenden Bereiche mit leerem Bestand — sie stehen in jeder Tabelle dieser Datei.
 *
 * Die Bereiche „Anlagen" (Issue #148), „Kommentare" (Issue #146) und „Wiedervorlage" (Issue #576)
 * laden selbst, und der Abrechnungsstand (Issue #187) kommt als eigener Weg; `fetchNachPfad` weist
 * jeden nicht gelisteten Weg ab: Ohne diese Eintraege liefe jede Probe in den Ausfallzweig eines
 * der vier Wege. Die Wiedervorlage antwortet mit „keine", wie Plan #568, E19 es verlangt — die
 * Karte wird nicht gemockt.
 */
const LEERE_BEREICHE = {
  [WIEDERVORLAGE]: json(200, { wiedervorlage: null }),
  [KOMMENTARE]: json(200, { kommentare: [] }),
  [ANLAGEN]: json(200, { anlagen: [] }),
  [ABRECHNUNG]: json(200, LEERER_STAND),
};

/**
 * Die Position des Angebots mit ihrem Stand: 160 angeboten, 80 davon abgerechnet.
 *
 * Nicht buchbar: Sie rechnet in Personentagen ab, und Arbeitszeit traegt nur eine Position nach
 * Aufwand in Stunden (Issue #193, Antworten 3 und 5).
 */
const STAND_POSITION = {
  angebotPositionId: 3,
  bezeichnung: 'Konzeption',
  einheit: 'PERSONENTAG',
  angeboten: 160,
  abgerechnet: 80,
  offen: 80,
  ueberschreitung: 0,
  buchbar: false,
  angefallen: 0,
};

/** Eine Position nach Aufwand in Stunden — auf sie laesst sich Arbeitszeit buchen (Issue #193). */
const STUNDEN_POSITION = {
  id: 4,
  bezeichnung: 'Umsetzung',
  abrechnungsmodus: 'AUFWAND',
  menge: 20,
  einheit: 'STUNDE',
  einzelpreis: 120,
  betrag: 2400,
  leistungsjahr: '2026',
  leistungsmonat: null,
};

/** Dasselbe Angebot, dessen eine Position Stunden traegt. */
const ANGEBOT_MIT_STUNDEN = { ...ANGEBOT, positionen: [STUNDEN_POSITION], summe: 2400 };

/** Ihr Stand: 20 angeboten, davon 8 Stunden angefallen — noch innerhalb des Kontingents. */
const STAND_STUNDEN = {
  angebotPositionId: 4,
  bezeichnung: 'Umsetzung',
  einheit: 'STUNDE',
  angeboten: 20,
  abgerechnet: 0,
  offen: 20,
  ueberschreitung: 0,
  buchbar: true,
  angefallen: 8,
};

/** Eine gestellte Rechnung dieses Angebots. */
const GESTELLTE = {
  id: 4,
  nummer: '0001-2026',
  rechnungDatum: '2026-09-28',
  brutto: 95.2,
  zustand: 'GESTELLT',
};

/** Der Stand einer Teilabrechnung: eine gestellte Rechnung über die Hälfte der Menge. */
const STAND_TEIL = { positionen: [STAND_POSITION], rechnungen: [GESTELLTE], angefallen: 0, schreibbar: true };

/** Ein bestelltes Angebot — ab diesem Status lässt sich eine Rechnung schreiben. */
const BESTELLT = { ...ANGEBOT, status: 'BESTELLT' };

/** Das Angebot traegt einen Titel — er ist seine Ueberschrift (Issue #319, Kriterium 5). */
const UEBERSCHRIFT = 'Neue Website';

function renderSeite(start = '/angebote/9', mitKopf = false) {
  return renderMitTheme(
    <MemoryRouter initialEntries={[start]}>
      <KopfPfadProvider>
        {mitKopf ? <KopfPfad /> : null}
        <Routes>
          <Route path="/angebote/:angebotId" element={<AngebotPage />} />
          {/* Das Ziel von „Rechnung schreiben" — die Probe liest hier ab, dass der Weg fuehrt. */}
          <Route path="/rechnungen/:rechnungId" element={<p>Rechnung angekommen</p>} />
        </Routes>
      </KopfPfadProvider>
    </MemoryRouter>,
  );
}

/** Die Aktionen neben der Ueberschrift — dort wird die eine Kupfertaste gezaehlt. */
function aktionen() {
  return within(screen.getByTestId('angebot-aktionen'));
}

/**
 * Die Kupfertasten unter den Aktionen.
 *
 * Sie tragen den Kupferverlauf, die weichen eine Flaeche (CLAUDE-design.md, „Tasten"). Die Rolle
 * unterscheidet beide nicht: „Bearbeiten" ist ein Weg und damit ein Link, „Status weiter" eine
 * Handlung und damit ein Knopf.
 */
function kupfertasten(): readonly HTMLElement[] {
  const feld = screen.getByTestId('angebot-aktionen');
  return [...within(feld).queryAllByRole('link'), ...within(feld).queryAllByRole('button')].filter(
    (taste) => getComputedStyle(taste).background.includes('linear-gradient'),
  );
}

/** Die Wahl des Monats im Dialog „Rechnung schreiben". */
function monatswahl(): HTMLSelectElement {
  return screen.getByRole('combobox', { name: 'Monat der Arbeitszeit' });
}

beforeEach(() => {
  // Die Monatswahl belegt mit dem laufenden Monat vor; ohne feste Zeit liefe die Probe zum
  // Monatswechsel auf einen anderen Erwartungswert.
  vi.useFakeTimers({ shouldAdvanceTime: true });
  vi.setSystemTime(new Date('2026-11-12T10:00:00Z'));
});

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('AngebotPage — was das Angebot zeigt (Issue #127)', () => {
  it('traegt den Titel als die eine Ueberschrift', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();

    expect(await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT })).toBeInTheDocument();
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
  });

  it('Szenario: Angebotsseite mit und ohne Titel — Ueberschrift und Kopfpfad', async () => {
    for (const [titel, name] of [
      ['Java-Grundkurs', 'Java-Grundkurs'],
      [null, 'Angebot vom 15.10.2026'],
    ] as const) {
      fetchNachPfad({
        ...LEERE_BEREICHE,
        'GET /api/angebote/9': json(200, { ...ANGEBOT, angebotDatum: '2026-10-15', titel }),
      });

      const { unmount } = renderSeite('/angebote/9', true);

      expect(await screen.findByRole('heading', { level: 1, name })).toBeInTheDocument();
      const pfad = within(screen.getByRole('navigation', { name: 'Pfad' }));
      expect(await pfad.findByText(name)).toHaveAttribute('aria-current', 'page');
      expect(within(screen.getByTestId('angebot-angaben')).getByText('Angebotsdatum')).toBeInTheDocument();
      unmount();
    }
  });

  it('nennt Firma, Ansprechpartner, Angebotsdatum und Status in den Angaben', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const angaben = within(screen.getByTestId('angebot-angaben'));
    expect(angaben.getAllByRole('term').map((teil) => teil.textContent)).toEqual([
      'Firma',
      'Ansprechpartner',
      'Angebotsdatum',
      'Status',
    ]);
    expect(angaben.getByRole('link', { name: 'Adler AG' })).toHaveAttribute('href', '/firmen/5');
    expect(angaben.getByText('Eva Adler')).toBeInTheDocument();
    expect(angaben.getByText('24.09.2026')).toBeInTheDocument();
    // Das Wort traegt den Status, die Toenung stuetzt ihn (CLAUDE-design.md, „Zustandsformen").
    expect(angaben.getByTestId('chip')).toHaveTextContent('Abgegeben');
  });

  it('nennt Angebotsnummer und „Gültig bis" neben dem Angebotsdatum, wo beide vorhanden sind (#504, Kriterien 5, 9)', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, {
        ...ANGEBOT,
        angebotsnummer: 'AN-2026-0007',
        gueltigBis: '2026-10-31',
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const angaben = within(screen.getByTestId('angebot-angaben'));
    expect(angaben.getAllByRole('term').map((teil) => teil.textContent)).toEqual([
      'Firma',
      'Ansprechpartner',
      'Angebotsnummer',
      'Angebotsdatum',
      'Gültig bis',
      'Status',
    ]);
    expect(angaben.getByText('AN-2026-0007')).toBeInTheDocument();
    expect(angaben.getByText('31.10.2026')).toBeInTheDocument();
  });

  it('laesst die Zeilen „Angebotsnummer" und „Gültig bis" weg, wo das Angebot keine traegt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, angebotsnummer: null, gueltigBis: null }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const angaben = within(screen.getByTestId('angebot-angaben'));
    expect(angaben.queryByText('Angebotsnummer')).not.toBeInTheDocument();
    expect(angaben.queryByText('Gültig bis')).not.toBeInTheDocument();
  });

  it('zeigt nur „Gültig bis", wo das Angebot noch keine Nummer traegt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, gueltigBis: '2026-10-31' }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const angaben = within(screen.getByTestId('angebot-angaben'));
    expect(angaben.queryByText('Angebotsnummer')).not.toBeInTheDocument();
    expect(angaben.getByText('Gültig bis')).toBeInTheDocument();
  });

  it('zeigt an einem internen Angebot mit Nummer die Nummer weiter (#504, Kriterium 13)', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, {
        ...ANGEBOT,
        intern: true,
        status: 'LAEUFT',
        angebotsnummer: 'AN-2026-0007',
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const angaben = within(screen.getByTestId('angebot-angaben'));
    expect(angaben.getByText('Angebotsnummer')).toBeInTheDocument();
    expect(angaben.getByText('AN-2026-0007')).toBeInTheDocument();
  });

  it('laesst die Zeile des Ansprechpartners weg, wo das Angebot keinen traegt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, {
        ...ANGEBOT,
        ansprechpartnerId: null,
        ansprechpartnerName: null,
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const angaben = within(screen.getByTestId('angebot-angaben'));
    expect(angaben.queryByText('Ansprechpartner')).not.toBeInTheDocument();
    expect(angaben.getByText('Adler AG')).toBeInTheDocument();
  });

  it('zeigt die Beschreibung', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.getByRole('heading', { name: 'Beschreibung' })).toBeInTheDocument();
    expect(screen.getByText('Neue Website mit Redaktionssystem')).toBeInTheDocument();
  });

  it('laesst die Karte der Beschreibung weg, wo keine steht — ohne Platzhalter', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, beschreibung: null }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.queryByRole('heading', { name: 'Beschreibung' })).not.toBeInTheDocument();
    expect(screen.queryByText('—')).not.toBeInTheDocument();
  });

  it('stellt die Positionen als Tafel mit Menge, Einheit, Einzelpreis und Betrag', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.getAllByRole('columnheader').map((kopf) => kopf.textContent)).toEqual([
      'Bezeichnung',
      'Abrechnung',
      'Menge',
      'Einheit',
      'Einzelpreis',
      'Betrag',
      'Zeitraum',
    ]);
    const zeile = within(screen.getAllByRole('row')[1]);
    expect(zeile.getByText('Konzeption')).toBeInTheDocument();
    expect(zeile.getByText('Aufwand')).toBeInTheDocument();
    expect(zeile.getByText('2,50')).toBeInTheDocument();
    expect(zeile.getByText('Personentag')).toBeInTheDocument();
    expect(zeile.getByText('1.000,01 €')).toBeInTheDocument();
    expect(zeile.getByText('2.500,03 €')).toBeInTheDocument();
    // Die letzte Zelle traegt das Leistungsjahr, und nur das — kein neuer Betrag (Issue #311).
    expect(zeile.getAllByRole('cell').at(-1)).toHaveTextContent(/^2026$/);
  });

  it('Szenario: Monat an einer Position wählen', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, {
        ...ANGEBOT,
        positionen: [
          {
            ...POSITION,
            bezeichnung: 'Aufwände Februar 2027',
            leistungsjahr: '2027',
            leistungsmonat: 2,
          },
        ],
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    // Monat und Jahr in der Spalte „Zeitraum", die Tafel bekommt keine weitere (#483, A10).
    expect(screen.getAllByRole('columnheader').at(-1)).toHaveTextContent(/^Zeitraum$/);
    const zeile = within(screen.getAllByRole('row')[1]);
    expect(zeile.getAllByRole('cell').at(-1)).toHaveTextContent(/^Februar 2027$/);
  });

  it('Szenario: Neue Position ohne Monat — „Zeitraum" zeigt nur das Jahr', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const zeile = within(screen.getAllByRole('row')[1]);
    expect(zeile.getAllByRole('cell').at(-1)).toHaveTextContent(/^2026$/);
  });

  it('nennt die Summe mit dem Hinweis auf die Umsatzsteuer', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.getByTestId('angebot-summe')).toHaveTextContent('2.500,03 €');
    expect(
      screen.getByText('Alle Beträge netto, zzgl. gesetzlicher Umsatzsteuer'),
    ).toBeInTheDocument();
  });

  it('sagt es, wenn das Angebot noch keine Position hat', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, positionen: [], summe: 0 }),
    });

    renderSeite();

    // Nach dem Namen und nicht nach der Rolle: Der leere Kommentarbereich meldet sich ebenfalls
    // als `status`, und beide Saetze sagen etwas anderes (Issue #146).
    expect(await screen.findByText('Noch keine Position.')).toBeInTheDocument();
  });
});

describe('AngebotPage — die Aktionen (Issue #127, Kriterien 4, 5)', () => {
  it('traegt „Status weiter" als einzige Kupfertaste, „Status zurück" und „Bearbeiten" weich', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    // Genau eine Kupfertaste je Ansicht (CLAUDE-design.md, Leitgedanke 2).
    expect(kupfertasten().map((taste) => taste.textContent)).toEqual(['Status weiter']);
    expect(aktionen().getByRole('button', { name: 'Status zurück' })).toBeInTheDocument();
    expect(aktionen().getByRole('link', { name: 'Bearbeiten' })).toHaveAttribute(
      'href',
      '/angebote/9/bearbeiten',
    );
  });

  it('bietet bei „angelegt" kein „Status zurück" an', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, status: 'ANGELEGT' }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().queryByRole('button', { name: 'Status zurück' })).not.toBeInTheDocument();
    expect(aktionen().getByRole('button', { name: 'Status weiter' })).toBeInTheDocument();
  });

  it('bietet bei „abgerechnet" kein „Status weiter" an, Bearbeiten aber schon', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, status: 'ABGERECHNET' }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().queryByRole('button', { name: 'Status weiter' })).not.toBeInTheDocument();
    expect(kupfertasten()).toEqual([]);
    expect(aktionen().getByRole('button', { name: 'Status zurück' })).toBeInTheDocument();
    expect(aktionen().getByRole('link', { name: 'Bearbeiten' })).toBeInTheDocument();
  });

  it.each([
    ['Status weiter', 'POST /api/angebote/9/status/weiter', 'BESTELLT', 'Bestellt'],
    ['Status zurück', 'POST /api/angebote/9/status/zurueck', 'ANGELEGT', 'Angelegt'],
  ])('schaltet mit „%s" und nimmt den Status aus der Antwort', async (
    taste,
    schluessel,
    status,
    wort,
  ) => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      [schluessel]: json(200, { ...ANGEBOT, status }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: taste }));

    expect(await screen.findByText(wort)).toBeInTheDocument();
    expect(within(screen.getByTestId('angebot-angaben')).getByTestId('chip')).toHaveTextContent(
      wort,
    );
    expect(fetchMock).toHaveBeenCalledWith(
      schluessel.slice('POST '.length),
      expect.objectContaining({ method: 'POST' }),
    );
  });

  it('meldet, wenn der Statuswechsel nicht durchgeht, und behaelt den bisherigen Status', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      'POST /api/angebote/9/status/weiter': problem(409, 'In diese Richtung gibt es keinen weiteren Status.'),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Status weiter' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('nicht geändert');
    expect(within(screen.getByTestId('angebot-angaben')).getByTestId('chip')).toHaveTextContent(
      'Abgegeben',
    );
  });
});

describe('AngebotPage — je Rolle (Kriterium 10 von #409, Plan #414, A10)', () => {
  const KOMMENTAR = {
    id: 1,
    text: 'Kunde wartet auf das Konzept',
    createdAt: '2026-09-30T12:05:00Z',
    verfasser: 'Anna Berg',
    version: 0,
  };
  const ANLAGE = {
    id: 2,
    dateiName: 'Lastenheft.pdf',
    groesse: 2048,
    vorschauArt: 'PDF',
    createdAt: '2026-09-30T12:05:00Z',
  };
  /** Jede Taste, die am Angebot etwas aendert — keine davon steht fuer ReadOnly da. */
  const SCHREIBENDE_TASTEN = [
    'Status weiter',
    'Status zurück',
    'Stornieren',
    'Storno zurücknehmen',
    'Abschließen',
    'Wieder öffnen',
    'Rechnung schreiben',
    'Datei hochladen',
    'Kommentar speichern',
    'Wiedervorlage setzen',
  ];

  function bestandDoppel(angebot: object) {
    fetchNachPfad({
      [WIEDERVORLAGE]: json(200, { wiedervorlage: null }),
      [KOMMENTARE]: json(200, { kommentare: [KOMMENTAR] }),
      [ANLAGEN]: json(200, { anlagen: [ANLAGE] }),
      [ABRECHNUNG]: json(200, STAND_TEIL),
      'GET /api/angebote/9': json(200, angebot),
    });
  }

  function keineSchreibendeTaste() {
    for (const name of SCHREIBENDE_TASTEN) {
      expect(screen.queryByRole('button', { name })).not.toBeInTheDocument();
    }
    expect(screen.queryByRole('link', { name: 'Bearbeiten' })).not.toBeInTheDocument();
    expect(screen.queryByTestId('angebot-aktionen')).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Neuer Kommentar')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Aktionen für/ })).not.toBeInTheDocument();
  }

  test('Szenario: ReadOnly liest, ändert aber nichts', async () => {
    alsRolle('READ_ONLY');
    bestandDoppel(BESTELLT);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    // Dann sieht er Positionen, Status, Kommentare und Anlagen …
    expect(screen.getByText('Konzeption')).toBeInTheDocument();
    expect(within(screen.getByTestId('angebot-angaben')).getByTestId('chip')).toHaveTextContent(
      'Bestellt',
    );
    expect(await screen.findByText(KOMMENTAR.text)).toBeInTheDocument();
    expect(screen.getByText('Anna Berg')).toBeInTheDocument();
    expect(await screen.findByText(ANLAGE.dateiName)).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: `Herunterladen: ${ANLAGE.dateiName}` }),
    ).toBeInTheDocument();
    // … und es gibt keine Schaltflaeche zum Aendern, Kommentieren oder Hochladen.
    keineSchreibendeTaste();
  });

  it.each([
    ['das interne Angebot', { ...ANGEBOT, intern: true, status: 'LAEUFT' }],
    ['das stornierte Angebot', { ...BESTELLT, storniert: true, stornoGrund: 'Kein Budget' }],
  ])('zeigt ReadOnly auch an %s keine schreibende Taste', async (_fall, angebot) => {
    alsRolle('READ_ONLY');
    bestandDoppel(angebot);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await screen.findByText(KOMMENTAR.text);

    keineSchreibendeTaste();
  });

  it('zeigt einem Employee die Aktionen, denn er darf fachlich schreiben', async () => {
    alsRolle('EMPLOYEE');
    bestandDoppel(BESTELLT);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().getByRole('link', { name: 'Bearbeiten' })).toBeInTheDocument();
    expect(aktionen().getByRole('button', { name: 'Status weiter' })).toBeInTheDocument();
    expect(await aktionen().findByRole('button', { name: 'Rechnung schreiben' })).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Datei hochladen' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Kommentar speichern' })).toBeInTheDocument();
  });
});

describe('AngebotPage — unsinnige Kennung, unbekanntes Angebot, Ausfall', () => {
  it('faengt eine nicht numerische Kennung ab, bevor sie an die Schnittstelle geht', async () => {
    const fetchMock = fetchNachPfad({});

    renderSeite('/angebote/keine-zahl');

    expect(await screen.findByRole('alert')).toHaveTextContent('gibt es nicht');
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('meldet ein unbekanntes Angebot', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': leer(404),
    });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent('gibt es nicht');
  });

  it('meldet den Ausfall der Schnittstelle', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': leer(503),
    });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent('nicht zu erreichen');
  });

  it('zeigt waehrend des Ladens einen Hinweis statt einer leeren Seite', () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();

    expect(screen.getByText('Das Angebot wird geladen …')).toBeInTheDocument();
  });
});

describe('AngebotPage — der Bereich „Kommentare" (Issue #146)', () => {
  it('stellt die Karte „Kommentare" unter die Positionen', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(
      screen.getAllByRole('heading', { level: 2 }).map((kopf) => kopf.textContent),
    ).toEqual([
      'Wiedervorlage',
      'Beschreibung',
      'Positionen',
      'Rechnungen',
      'Anlagen',
      'Kommentare',
    ]);
    // Der Satz steht nur, wenn der Kommentarweg geantwortet hat — keine Probe dieser Datei laeuft
    // in „Unerwarteter Aufruf".
    expect(screen.getByText('Noch kein Kommentar.')).toBeInTheDocument();
  });

  it('laesst Ueberschrift, Angaben und Positionen stehen, wenn der Kommentarweg ausfaellt', async () => {
    fetchNachPfad({
      [WIEDERVORLAGE]: json(200, { wiedervorlage: null }),
      [KOMMENTARE]: leer(503),
      [ANLAGEN]: json(200, { anlagen: [] }),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();

    expect(
      await screen.findByText('Die Kommentare sind gerade nicht zu erreichen. Bitte später erneut versuchen.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: UEBERSCHRIFT })).toBeInTheDocument();
    expect(within(screen.getByTestId('angebot-angaben')).getByText('Adler AG')).toBeInTheDocument();
    expect(screen.getByText('Konzeption')).toBeInTheDocument();
    expect(screen.getByTestId('angebot-summe')).toHaveTextContent('2.500,03 €');
  });
});

/** Die Karte „Wiedervorlage" — sie steht ueber der Karte mit dem Titel (Plan #568, E17). */
function wiedervorlagenkarte(): HTMLElement {
  return screen.getByRole('heading', { level: 2, name: 'Wiedervorlage' });
}

/** Ob `vorne` im Dokument vor `hinten` steht. */
function stehtVor(vorne: HTMLElement, hinten: HTMLElement): boolean {
  return Boolean(vorne.compareDocumentPosition(hinten) & Node.DOCUMENT_POSITION_FOLLOWING);
}

describe('AngebotPage — die Karte „Wiedervorlage" (Issue #576)', () => {
  it('Karte „Wiedervorlage" steht vor der Karte mit dem Titel', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    const titel = await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    // Ohne Wiedervorlage sagt die Karte, dass nichts vorgemerkt ist, und bietet das Setzen an.
    expect(await screen.findByText('Nichts vorgemerkt.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Wiedervorlage setzen' })).toBeInTheDocument();
    expect(stehtVor(wiedervorlagenkarte(), titel)).toBe(true);
    // Die Seite behaelt genau eine Ueberschrift der Ebene 1.
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
  });

  it('zeigt eine gesetzte Wiedervorlage des Angebots', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [WIEDERVORLAGE]: json(200, {
        wiedervorlage: {
          datum: '2026-11-15',
          notiz: 'Angebot nachfassen',
          gespeichertVon: 'Anna Berg',
          version: 0,
        },
      }),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();

    expect(await screen.findByText('Angebot nachfassen')).toBeInTheDocument();
    expect(screen.queryByText('Nichts vorgemerkt.')).not.toBeInTheDocument();
  });

  it('internes Angebot zeigt die Karte', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, intern: true, status: 'LAEUFT' }),
    });

    renderSeite();
    const titel = await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(await screen.findByText('Nichts vorgemerkt.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Wiedervorlage setzen' })).toBeInTheDocument();
    expect(stehtVor(wiedervorlagenkarte(), titel)).toBe(true);
  });

  it('laesst die Seite stehen, wenn der Weg der Wiedervorlage ausfaellt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [WIEDERVORLAGE]: leer(503),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();

    expect(
      await screen.findByText(
        'Die Wiedervorlage ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: UEBERSCHRIFT })).toBeInTheDocument();
    expect(screen.getByText('Konzeption')).toBeInTheDocument();
  });
});

describe('AngebotPage — der Bereich „Anlagen" (Issue #148)', () => {
  it('stellt die Karte „Anlagen" zwischen die Positionen und die Kommentare', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(
      screen.getAllByRole('heading', { level: 2 }).map((kopf) => kopf.textContent),
    ).toEqual([
      'Wiedervorlage',
      'Beschreibung',
      'Positionen',
      'Rechnungen',
      'Anlagen',
      'Kommentare',
    ]);
    // Der Satz steht nur, wenn der Anlagenweg geantwortet hat — keine Probe dieser Datei laeuft
    // in „Unerwarteter Aufruf".
    expect(screen.getByText('Noch keine Anlage.')).toBeInTheDocument();
  });

  it('laesst Ueberschrift, Angaben, Positionen und Kommentare stehen, wenn der Anlagenweg ausfaellt', async () => {
    fetchNachPfad({
      [WIEDERVORLAGE]: json(200, { wiedervorlage: null }),
      [KOMMENTARE]: json(200, { kommentare: [] }),
      [ANLAGEN]: leer(503),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();

    expect(
      await screen.findByText('Die Anlagen sind gerade nicht zu erreichen. Bitte später erneut versuchen.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: UEBERSCHRIFT })).toBeInTheDocument();
    expect(within(screen.getByTestId('angebot-angaben')).getByText('Adler AG')).toBeInTheDocument();
    expect(screen.getByText('Konzeption')).toBeInTheDocument();
    expect(screen.getByTestId('angebot-summe')).toHaveTextContent('2.500,03 €');
    expect(screen.getByText('Noch kein Kommentar.')).toBeInTheDocument();
  });
});

describe('AngebotPage — der Abrechnungsstand an den Positionen (Issue #187, Kriterium 26)', () => {
  it('stellt abgerechnet und offen je Position, sobald es eine Rechnung gibt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, STAND_TEIL),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(await screen.findByText('Abgerechnet')).toBeInTheDocument();
    const tafel = within(screen.getByRole('table', { name: 'Positionen' }));
    expect(tafel.getAllByRole('columnheader').map((kopf) => kopf.textContent)).toEqual([
      'Bezeichnung',
      'Abrechnung',
      'Menge',
      'Abgerechnet',
      'Offen',
      'Einheit',
      'Einzelpreis',
      'Betrag',
      'Zeitraum',
    ]);
    const zeile = within(tafel.getAllByRole('row')[1]);
    // 80 von 160: beide Zahlen stehen gleich da, abgerechnet und offen.
    expect(zeile.getAllByText('80,00')).toHaveLength(2);
  });

  it('laesst die beiden Spalten weg, solange es zu dem Angebot keine Rechnung gibt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.getAllByRole('columnheader').map((kopf) => kopf.textContent)).toEqual([
      'Bezeichnung',
      'Abrechnung',
      'Menge',
      'Einheit',
      'Einzelpreis',
      'Betrag',
      'Zeitraum',
    ]);
    expect(screen.queryByText('Abgerechnet')).not.toBeInTheDocument();
  });

  it('laesst die Zellen leer, wo der Stand die Position nicht nennt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      // Rechnungen, aber kein Stand zu dieser Position — die Zellen stehen, sie sagen nichts.
      [ABRECHNUNG]: json(200, { positionen: [], rechnungen: [GESTELLTE], angefallen: 0, schreibbar: false }),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    await screen.findByText('Abgerechnet');
    const zellen = within(
      within(screen.getByRole('table', { name: 'Positionen' })).getAllByRole('row')[1],
    ).getAllByRole('cell');
    expect(zellen[3]).toHaveTextContent('');
    expect(zellen[4]).toHaveTextContent('');
  });

  it('stellt eine Ueberschreitung als Hinweis mit Wort und Symbol in die Zeile', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, {
        positionen: [{ ...STAND_POSITION, abgerechnet: 200, offen: 0, ueberschreitung: 40 }],
        rechnungen: [GESTELLTE],
        angefallen: 0,
        schreibbar: false,
      }),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(await screen.findByTestId('zeile-hinweis-3')).toHaveTextContent(
      '40,00 über dem Angebot',
    );
  });
});

describe('AngebotPage — die Spalte „Angefallen" (Issue #193, Kriterien 7, 8, 11)', () => {
  it('stellt die Spalte an einer buchbaren Position, auch ohne Rechnung', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, { positionen: [STAND_STUNDEN], rechnungen: [], angefallen: 8, schreibbar: true }),
      'GET /api/angebote/9': json(200, ANGEBOT_MIT_STUNDEN),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(await screen.findByText('Angefallen')).toBeInTheDocument();
    const tafel = within(screen.getByRole('table', { name: 'Positionen' }));
    // „Abgerechnet" und „Offen" fehlen: Die Regel „erst mit Rechnung" gilt weiter nur fuer sie.
    expect(tafel.getAllByRole('columnheader').map((kopf) => kopf.textContent)).toEqual([
      'Bezeichnung',
      'Abrechnung',
      'Menge',
      'Angefallen',
      'Einheit',
      'Einzelpreis',
      'Betrag',
      'Zeitraum',
    ]);
    expect(within(tafel.getAllByRole('row')[1]).getByText('8,00')).toBeInTheDocument();
  });

  it('laesst die Spalte weg, wenn keine Position buchbar ist', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, { positionen: [STAND_POSITION], rechnungen: [], angefallen: 0, schreibbar: true }),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.getAllByRole('columnheader').map((kopf) => kopf.textContent)).toEqual([
      'Bezeichnung',
      'Abrechnung',
      'Menge',
      'Einheit',
      'Einzelpreis',
      'Betrag',
      'Zeitraum',
    ]);
    expect(screen.queryByText('Angefallen')).not.toBeInTheDocument();
  });

  it('laesst die Zelle an einer Festpreisposition leer', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, {
        positionen: [STAND_POSITION, STAND_STUNDEN],
        rechnungen: [],
        angefallen: 8,
        schreibbar: true,
      }),
      'GET /api/angebote/9': json(200, {
        ...ANGEBOT,
        positionen: [POSITION, STUNDEN_POSITION],
        summe: 4900.03,
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    await screen.findByText('Angefallen');
    const zeilen = within(screen.getByRole('table', { name: 'Positionen' })).getAllByRole('row');
    // Die vierte Zelle ist „Angefallen": an der Stundenposition 8,00, an der anderen nichts.
    expect(within(zeilen[1]).getAllByRole('cell')[3]).toHaveTextContent('');
    expect(within(zeilen[2]).getAllByRole('cell')[3]).toHaveTextContent('8,00');
  });

  it('stellt eine Ueberschreitung des Kontingents als Hinweis in die Zelle', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, {
        positionen: [{ ...STAND_STUNDEN, angefallen: 22 }],
        rechnungen: [],
        angefallen: 22,
        schreibbar: true,
      }),
      'GET /api/angebote/9': json(200, ANGEBOT_MIT_STUNDEN),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(await screen.findByTestId('zeile-angefallen-hinweis-4')).toHaveTextContent(
      'Kontingent um 2,00 Std. überschritten',
    );
  });

  it('haelt Spalte und Hinweis auch an einem abgerechneten Angebot', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, {
        positionen: [{ ...STAND_STUNDEN, abgerechnet: 20, offen: 0, angefallen: 22 }],
        rechnungen: [GESTELLTE],
        angefallen: 22,
        schreibbar: false,
      }),
      'GET /api/angebote/9': json(200, { ...ANGEBOT_MIT_STUNDEN, status: 'ABGERECHNET' }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(await screen.findByText('Angefallen')).toBeInTheDocument();
    expect(screen.getByTestId('zeile-angefallen-hinweis-4')).toHaveTextContent(
      'Kontingent um 2,00 Std. überschritten',
    );
  });
});

describe('AngebotPage — die Koepfe der Zahlenspalten (Issue #286)', () => {
  it('stellt in Positions- und Rechnungstafel den Kopf einer Zahlenspalte rechtsbuendig und die uebrigen links', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, { positionen: [STAND_STUNDEN], rechnungen: [GESTELLTE], angefallen: 8, schreibbar: true }),
      'GET /api/angebote/9': json(200, ANGEBOT_MIT_STUNDEN),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    // Mit Rechnung und buchbarer Position traegt die Positionstafel alle Zusatzspalten.
    const positionen = within(await screen.findByRole('table', { name: 'Positionen' }));
    await positionen.findByRole('columnheader', { name: 'Angefallen' });
    for (const name of ['Menge', 'Angefallen', 'Abgerechnet', 'Offen', 'Einzelpreis', 'Betrag']) {
      expect(positionen.getByRole('columnheader', { name })).toHaveStyle({ textAlign: 'right' });
    }
    for (const name of ['Bezeichnung', 'Abrechnung', 'Einheit']) {
      expect(positionen.getByRole('columnheader', { name })).toHaveStyle({ textAlign: 'left' });
    }

    const rechnungen = within(screen.getByRole('table', { name: 'Rechnungen' }));
    expect(rechnungen.getByRole('columnheader', { name: 'Betrag' })).toHaveStyle({
      textAlign: 'right',
    });
    for (const name of ['Nummer', 'Rechnungsdatum', 'Zustand']) {
      expect(rechnungen.getByRole('columnheader', { name })).toHaveStyle({ textAlign: 'left' });
    }
  });

  it('stellt in der internen Positionstafel „Angefallen" rechtsbuendig und „Bezeichnung" links', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, { positionen: [STAND_STUNDEN], rechnungen: [], angefallen: 8, schreibbar: false }),
      'GET /api/angebote/9': json(200, { ...ANGEBOT_MIT_STUNDEN, intern: true, status: 'LAEUFT' }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const tafel = within(await screen.findByRole('table', { name: 'Positionen' }));
    expect(tafel.getByRole('columnheader', { name: 'Angefallen' })).toHaveStyle({
      textAlign: 'right',
    });
    expect(tafel.getByRole('columnheader', { name: 'Bezeichnung' })).toHaveStyle({
      textAlign: 'left',
    });
  });
});

describe('AngebotPage — der Bereich „Rechnungen" (Issue #187, Kriterium 26)', () => {
  it('stellt die Karte zwischen die Positionen und die Anlagen', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.getAllByRole('heading', { level: 2 }).map((kopf) => kopf.textContent)).toEqual([
      'Wiedervorlage',
      'Beschreibung',
      'Positionen',
      'Rechnungen',
      'Anlagen',
      'Kommentare',
    ]);
    expect(await screen.findByText('Noch keine Rechnung.')).toBeInTheDocument();
  });

  it('zeigt den Ladehinweis, solange der Abrechnungsstand aussteht (Issue #246)', async () => {
    // Die Antwort wird zurueckgehalten statt verzoegert: Der Ladezustand ist dann ohne jedes
    // Timing zu sehen und haengt nicht davon ab, wie schnell die Attrappe antwortet.
    let liefere!: (antwort: Response) => void;
    const spaeter = new Promise<Response>((aufloesen) => {
      liefere = aufloesen;
    });
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: () => spaeter,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.getByText('Der Abrechnungsstand wird geladen …')).toBeInTheDocument();
    expect(screen.queryByText('Noch keine Rechnung.')).not.toBeInTheDocument();

    liefere(json(200, LEERER_STAND)());

    expect(await screen.findByText('Noch keine Rechnung.')).toBeInTheDocument();
    expect(screen.queryByText('Der Abrechnungsstand wird geladen …')).not.toBeInTheDocument();
  });

  it('listet den Entwurf als „Entwurf" und die gestellte Rechnung mit ihrer Nummer', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, {
        positionen: [STAND_POSITION],
        rechnungen: [
          GESTELLTE,
          { id: 7, nummer: null, rechnungDatum: '2026-09-30', brutto: 47.6, zustand: 'ENTWURF' },
        ],
        angefallen: 0,
        schreibbar: true,
      }),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const tafel = within(await screen.findByRole('table', { name: 'Rechnungen' }));
    expect(tafel.getByRole('link', { name: '0001-2026' })).toHaveAttribute(
      'href',
      '/rechnungen/4',
    );
    expect(tafel.getByRole('link', { name: 'Entwurf' })).toHaveAttribute('href', '/rechnungen/7');
    expect(tafel.getByText('28.09.2026')).toBeInTheDocument();
    expect(tafel.getByText('95,20 €')).toBeInTheDocument();
    expect(tafel.getAllByTestId('chip').map((chip) => chip.textContent)).toEqual([
      'Gestellt',
      'Entwurf',
    ]);
    // Die Anzahl steht im Kartenkopf — wie bei „Positionen" und „Anlagen".
    expect(screen.getAllByTestId('karte-anzahl').map((feld) => feld.textContent)).toContain('2');
  });

  it('zeigt die stornierte Rechnung mit „Storniert" und die Stornorechnung als eigene Zeile (#509, Kriterium 14)', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, {
        positionen: [STAND_POSITION],
        rechnungen: [
          { ...GESTELLTE, zustand: 'STORNIERT' },
          {
            id: 8,
            nummer: '0002-2026',
            rechnungDatum: '2026-11-03',
            brutto: -95.2,
            zustand: 'STORNORECHNUNG',
          },
        ],
        angefallen: 0,
        schreibbar: true,
      }),
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const tafel = within(await screen.findByRole('table', { name: 'Rechnungen' }));
    const zeilen = tafel.getAllByRole('row').slice(1);
    expect(zeilen).toHaveLength(2);
    const storniert = within(zeilen[0]);
    expect(storniert.getByRole('link', { name: '0001-2026' })).toHaveAttribute(
      'href',
      '/rechnungen/4',
    );
    expect(storniert.getByTestId('chip')).toHaveTextContent('Storniert');
    expect(storniert.getByText('95,20 €')).toBeInTheDocument();
    const stornorechnung = within(zeilen[1]);
    expect(stornorechnung.getByRole('link', { name: '0002-2026' })).toHaveAttribute(
      'href',
      '/rechnungen/8',
    );
    expect(stornorechnung.getByTestId('chip')).toHaveTextContent('Stornorechnung');
    expect(stornorechnung.getByText('-95,20 €')).toBeInTheDocument();
  });
});

describe('AngebotPage — „Rechnung schreiben" (Issue #187, Kriterium 3)', () => {
  /** Der frische Entwurf, mit dem das Anlegen antwortet — die Seite braucht nur seine Kennung. */
  const FRISCH = {
    id: 7,
    angebotId: 9,
    angebotTitel: null,
    firmaId: 5,
    firmaName: 'Adler AG',
    rechnungDatum: '2026-09-30',
    leistungszeitraum: null,
    zustand: 'ENTWURF',
    nummer: null,
    steuersatz: 19,
    netto: 0,
    steuer: 0,
    brutto: 0,
    zahlungszielTage: null,
    empfaenger: null,
    absender: null,
    zeilen: [],
    version: 0,
    stornoGrund: null,
    stornorechnung: null,
    ursprung: null,
    steuerbefreiung: null,
    steuerhinweis: null,
    einstellungssatzInHundertsteln: 1900,
    kleinunternehmer: false,
    faelligAm: null,
    ueberfaellig: false,
    tageUeberfaellig: null,
    bezahltAm: null,
  };

  /** Die Wege eines bestellten Angebots mit einer Teilabrechnung. */
  const OFFEN = {
    ...LEERE_BEREICHE,
    [ABRECHNUNG]: json(200, STAND_TEIL),
    'GET /api/angebote/9': json(200, BESTELLT),
  };

  it('steht bei einem bestellten Angebot mit Offenem, ohne eine zweite Kupfertaste', async () => {
    fetchNachPfad(OFFEN);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(
      await aktionen().findByRole('button', { name: 'Rechnung schreiben' }),
    ).toBeInTheDocument();
    expect(kupfertasten().map((taste) => taste.textContent)).toEqual(['Status weiter']);
  });

  it.each([
    [true, 'steht'],
    [false, 'fehlt'],
  ])(
    'folgt allein `schreibbar` des Servers (Plan #332, E9): bei %s %s sie, auch mit Offenem',
    async (schreibbar) => {
      fetchNachPfad({
        ...LEERE_BEREICHE,
        // Derselbe Stand mit Offenem in beiden Faellen — nur das Feld des Servers unterscheidet.
        [ABRECHNUNG]: json(200, { ...STAND_TEIL, schreibbar }),
        'GET /api/angebote/9': json(200, BESTELLT),
      });

      renderSeite();
      await screen.findByText('0001-2026');

      if (schreibbar) {
        expect(aktionen().getByRole('button', { name: 'Rechnung schreiben' })).toBeEnabled();
      } else {
        expect(
          aktionen().queryByRole('button', { name: 'Rechnung schreiben' }),
        ).not.toBeInTheDocument();
      }
    },
  );

  it('steht, wo der Server `schreibbar` meldet, auch ohne offene Menge (Plan #332, E9)', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      // Nichts mehr offen, und doch schreibbar: Die Regel kennt Stunden und Storno, die Ansicht nicht.
      [ABRECHNUNG]: json(200, {
        positionen: [{ ...STAND_POSITION, abgerechnet: 160, offen: 0 }],
        rechnungen: [GESTELLTE],
        angefallen: 0,
        schreibbar: true,
      }),
      'GET /api/angebote/9': json(200, BESTELLT),
    });

    renderSeite();
    await screen.findByText('0001-2026');

    expect(aktionen().getByRole('button', { name: 'Rechnung schreiben' })).toBeEnabled();
  });

  it('liest `schreibbar` nach einem Statuswechsel neu — der Status ist Teil der Regel', async () => {
    const nutzer = userEvent.setup();
    let staende = 0;
    fetchNachPfad({
      ...LEERE_BEREICHE,
      // Erst „abgegeben" und nicht schreibbar, nach „Status weiter" bestellt und schreibbar.
      [ABRECHNUNG]: () => {
        staende += 1;
        return json(200, { ...STAND_TEIL, schreibbar: staende > 1 })();
      },
      'GET /api/angebote/9': json(200, ANGEBOT),
      'POST /api/angebote/9/status/weiter': json(200, BESTELLT),
    });

    renderSeite();
    await screen.findByText('0001-2026');
    expect(
      aktionen().queryByRole('button', { name: 'Rechnung schreiben' }),
    ).not.toBeInTheDocument();

    await nutzer.click(aktionen().getByRole('button', { name: 'Status weiter' }));

    expect(
      await aktionen().findByRole('button', { name: 'Rechnung schreiben' }),
    ).toBeEnabled();
  });

  it('fehlt, wo an keiner Position mehr etwas offen ist', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, {
        positionen: [{ ...STAND_POSITION, abgerechnet: 160, offen: 0 }],
        rechnungen: [GESTELLTE],
        angefallen: 0,
        schreibbar: false,
      }),
      'GET /api/angebote/9': json(200, BESTELLT),
    });

    renderSeite();
    await screen.findByText('0001-2026');

    expect(
      aktionen().queryByRole('button', { name: 'Rechnung schreiben' }),
    ).not.toBeInTheDocument();
  });

  it('oeffnet die Wahl des Monats, statt sofort anzulegen', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad(OFFEN);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(await aktionen().findByRole('button', { name: 'Rechnung schreiben' }));

    const dialog = within(await screen.findByRole('dialog'));
    expect(monatswahl()).toHaveValue('2026-11');
    expect(dialog.getByRole('button', { name: 'Anlegen' })).toBeInTheDocument();
    // Der Klick auf die Taste legt noch nichts an — erst „Anlegen" im Dialog.
    expect(fetchMock.mock.calls.map(([weg]) => weg)).not.toContain('/api/angebote/9/rechnungen');
  });

  it('schliesst die Wahl mit „Abbrechen", ohne etwas anzulegen', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad(OFFEN);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(await aktionen().findByRole('button', { name: 'Rechnung schreiben' }));
    await screen.findByRole('dialog');
    await nutzer.click(screen.getByRole('button', { name: 'Abbrechen' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(fetchMock.mock.calls.map(([weg]) => weg)).not.toContain('/api/angebote/9/rechnungen');
  });

  it('legt mit dem gewaehlten Vormonat an', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ ...OFFEN, 'POST /api/angebote/9/rechnungen': json(201, FRISCH) });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(await aktionen().findByRole('button', { name: 'Rechnung schreiben' }));
    await screen.findByRole('dialog');
    await nutzer.selectOptions(monatswahl(), '2026-10');
    await nutzer.click(screen.getByRole('button', { name: 'Anlegen' }));

    expect(await screen.findByText('Rechnung angekommen')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/rechnungen',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ monat: '2026-10' }) }),
    );
  });

  it('schickt bei „ohne Arbeitszeit" keinen Rumpf', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ ...OFFEN, 'POST /api/angebote/9/rechnungen': json(201, FRISCH) });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(await aktionen().findByRole('button', { name: 'Rechnung schreiben' }));
    await screen.findByRole('dialog');
    await nutzer.selectOptions(monatswahl(), '');
    await nutzer.click(screen.getByRole('button', { name: 'Anlegen' }));

    expect(await screen.findByText('Rechnung angekommen')).toBeInTheDocument();
    const anlegen = fetchMock.mock.calls.find(([weg]) => weg === '/api/angebote/9/rechnungen');
    expect(anlegen?.[1]).not.toHaveProperty('body');
  });

  it('sperrt die Tasten der Wahl, solange das Anlegen laeuft', async () => {
    const nutzer = userEvent.setup();
    // Ohne Platzhalter-Funktion: Ein nie gerufener Vorbelegungswert waere ungetesteter Code.
    let liefere!: (antwort: Response) => void;
    const spaeter = new Promise<Response>((aufloesen) => {
      liefere = aufloesen;
    });
    fetchNachPfad({ ...OFFEN, 'POST /api/angebote/9/rechnungen': () => spaeter });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(await aktionen().findByRole('button', { name: 'Rechnung schreiben' }));
    await screen.findByRole('dialog');
    await nutzer.click(screen.getByRole('button', { name: 'Anlegen' }));

    expect(screen.getByRole('button', { name: 'Anlegen' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Abbrechen' })).toBeDisabled();
    expect(monatswahl()).toBeDisabled();
    liefere(json(201, FRISCH)());
    expect(await screen.findByText('Rechnung angekommen')).toBeInTheDocument();
  });

  it('legt den Entwurf fuer den laufenden Monat an und fuehrt auf die Rechnung', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...OFFEN,
      'POST /api/angebote/9/rechnungen': json(200, FRISCH),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(await aktionen().findByRole('button', { name: 'Rechnung schreiben' }));
    await screen.findByRole('dialog');
    await nutzer.click(screen.getByRole('button', { name: 'Anlegen' }));

    expect(await screen.findByText('Rechnung angekommen')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/rechnungen',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ monat: '2026-11' }) }),
    );
  });

  it('zeigt die Meldung des Servers, wo das Anlegen mit 409 abgewiesen wird', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...OFFEN,
      'POST /api/angebote/9/rechnungen': problem(
        409,
        'Zu diesem Angebot ist nichts mehr offen.',
      ),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(await aktionen().findByRole('button', { name: 'Rechnung schreiben' }));
    await screen.findByRole('dialog');
    await nutzer.click(screen.getByRole('button', { name: 'Anlegen' }));

    // Die Meldung steht im Dialog, und der bleibt offen — der Betrachter kann einen anderen
    // Monat waehlen, ohne die Wahl neu zu oeffnen.
    const dialog = within(await screen.findByRole('dialog'));
    expect(await dialog.findByRole('alert')).toHaveTextContent('nichts mehr offen');
    expect(screen.queryByText('Rechnung angekommen')).not.toBeInTheDocument();
  });

  it('laesst Ueberschrift, Angaben und Positionen stehen, wenn der Abrechnungsweg ausfaellt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: leer(503),
      'GET /api/angebote/9': json(200, BESTELLT),
    });

    renderSeite();

    expect(
      await screen.findByText(
        'Der Abrechnungsstand ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: UEBERSCHRIFT })).toBeInTheDocument();
    expect(within(screen.getByTestId('angebot-angaben')).getByText('Adler AG')).toBeInTheDocument();
    expect(screen.getByText('Konzeption')).toBeInTheDocument();
    expect(screen.getByTestId('angebot-summe')).toHaveTextContent('2.500,03 €');
    expect(
      aktionen().queryByRole('button', { name: 'Rechnung schreiben' }),
    ).not.toBeInTheDocument();
  });
});

describe('AngebotPage — das interne Angebot (Issue #235, Plan #218, E15)', () => {
  /** Ein internes Angebot: dieselbe Firma, die Stundenposition, Status „Läuft". */
  const INTERN = { ...ANGEBOT_MIT_STUNDEN, intern: true, status: 'LAEUFT' };

  /** Sein Abrechnungsstand: 8 Stunden angefallen, keine Rechnung — die gibt es intern nie. */
  const STAND_INTERN = { positionen: [STAND_STUNDEN], rechnungen: [], angefallen: 8, schreibbar: false };

  /** Die Wege eines laufenden internen Angebots. */
  const INTERNE_WEGE = {
    ...LEERE_BEREICHE,
    [ABRECHNUNG]: json(200, STAND_INTERN),
    'GET /api/angebote/9': json(200, INTERN),
  };

  it('stellt den Chip „Intern" neben den Status, das Kundenangebot nicht', async () => {
    fetchNachPfad(INTERNE_WEGE);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const angaben = within(screen.getByTestId('angebot-angaben'));
    expect(angaben.getAllByTestId('chip').map((chip) => chip.textContent)).toEqual([
      'Läuft',
      'Intern',
    ]);
  });

  it('laesst den Chip „Intern" am Kundenangebot weg', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(within(screen.getByTestId('angebot-angaben')).queryByText('Intern')).not.toBeInTheDocument();
  });

  it('traegt in der Positionstafel nur „Bezeichnung" und „Angefallen" (Kriterien 3, 6)', async () => {
    fetchNachPfad(INTERNE_WEGE);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const tafel = within(await screen.findByRole('table', { name: 'Positionen' }));
    expect(tafel.getAllByRole('columnheader').map((kopf) => kopf.textContent)).toEqual([
      'Bezeichnung',
      'Angefallen',
    ]);
    const zeile = within(tafel.getAllByRole('row')[1]);
    expect(zeile.getByText('Umsetzung')).toBeInTheDocument();
    expect(zeile.getByText('8,00 Std.')).toBeInTheDocument();
    // Weder die angebotene Menge noch Einheit, Einzelpreis oder Betrag stehen da.
    expect(tafel.queryByText('20,00')).not.toBeInTheDocument();
    expect(tafel.queryByText('Stunde')).not.toBeInTheDocument();
    expect(tafel.queryByText('120,00 €')).not.toBeInTheDocument();
    expect(tafel.queryByText('2.400,00 €')).not.toBeInTheDocument();
    // Die Spalte „Zeitraum" gehoert allein dem Kundenangebot (Issue #311, E12; #483).
    expect(tafel.queryByRole('columnheader', { name: 'Zeitraum' })).not.toBeInTheDocument();
    expect(tafel.queryByRole('columnheader', { name: 'Jahr' })).not.toBeInTheDocument();
  });

  it('laesst die Zelle „Angefallen" leer, solange der Abrechnungsstand fehlt', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: leer(503),
      'GET /api/angebote/9': json(200, INTERN),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await screen.findByText(
      'Der Abrechnungsstand ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
    );

    const tafel = within(screen.getByRole('table', { name: 'Positionen' }));
    expect(within(tafel.getAllByRole('row')[1]).getAllByRole('cell')[1]).toHaveTextContent('');
    // Erfunden wird nichts: Ohne Stand steht auch in der Fusszeile keine Zahl (E10).
    expect(screen.getByTestId('angebot-summe')).toHaveTextContent('–');
  });

  it('weist eine Ueberschreitung des Kontingents nicht aus — intern gibt es keines', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, {
        positionen: [{ ...STAND_STUNDEN, angefallen: 22 }],
        rechnungen: [],
        angefallen: 22,
        schreibbar: false,
      }),
      'GET /api/angebote/9': json(200, INTERN),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const tafel = within(await screen.findByRole('table', { name: 'Positionen' }));
    expect(tafel.getByText('22,00 Std.')).toBeInTheDocument();
    expect(screen.queryByTestId('zeile-angefallen-hinweis-4')).not.toBeInTheDocument();
    expect(screen.queryByText(/überschritten/)).not.toBeInTheDocument();
  });

  it('nennt in der Fusszeile die Stundensumme statt der Nettosumme', async () => {
    fetchNachPfad(INTERNE_WEGE);

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(await screen.findByTestId('angebot-summe')).toHaveTextContent('8,00 Std.');
    expect(screen.getByTestId('angebot-summe')).not.toHaveTextContent('€');
    // Der Hinweis auf die Umsatzsteuer gilt Betraegen; intern gibt es keine.
    expect(
      screen.queryByText('Alle Beträge netto, zzgl. gesetzlicher Umsatzsteuer'),
    ).not.toBeInTheDocument();
  });

  it('haelt am Kundenangebot die Nettosumme mit dem Hinweis auf die Umsatzsteuer', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, { positionen: [STAND_STUNDEN], rechnungen: [], angefallen: 8, schreibbar: true }),
      'GET /api/angebote/9': json(200, ANGEBOT_MIT_STUNDEN),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(screen.getByTestId('angebot-summe')).toHaveTextContent('2.400,00 €');
    expect(
      screen.getByText('Alle Beträge netto, zzgl. gesetzlicher Umsatzsteuer'),
    ).toBeInTheDocument();
  });

  it('bietet bei „Läuft" die Kupfertaste „Abschließen" und kein „Wieder öffnen"', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...INTERNE_WEGE,
      'POST /api/angebote/9/status/weiter': json(200, { ...INTERN, status: 'ABGESCHLOSSEN' }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(kupfertasten().map((taste) => taste.textContent)).toEqual(['Abschließen']);
    expect(aktionen().queryByRole('button', { name: 'Wieder öffnen' })).not.toBeInTheDocument();
    expect(aktionen().getByRole('link', { name: 'Bearbeiten' })).toHaveAttribute(
      'href',
      '/angebote/9/bearbeiten',
    );

    await nutzer.click(aktionen().getByRole('button', { name: 'Abschließen' }));

    expect(
      await within(screen.getByTestId('angebot-angaben')).findByText('Abgeschlossen'),
    ).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/status/weiter',
      expect.objectContaining({ method: 'POST' }),
    );
  });

  it('bietet bei „Abgeschlossen" „Wieder öffnen" und kein „Abschließen"', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, STAND_INTERN),
      'GET /api/angebote/9': json(200, { ...INTERN, status: 'ABGESCHLOSSEN' }),
      'POST /api/angebote/9/status/zurueck': json(200, INTERN),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().queryByRole('button', { name: 'Abschließen' })).not.toBeInTheDocument();
    expect(kupfertasten()).toEqual([]);

    await nutzer.click(aktionen().getByRole('button', { name: 'Wieder öffnen' }));

    expect(
      await within(screen.getByTestId('angebot-angaben')).findByText('Läuft'),
    ).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/status/zurueck',
      expect.objectContaining({ method: 'POST' }),
    );
  });

  it('meldet, wenn das Abschliessen nicht durchgeht, und behaelt den bisherigen Status', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...INTERNE_WEGE,
      'POST /api/angebote/9/status/weiter': problem(409, 'Geht nicht.'),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Abschließen' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('nicht geändert');
    expect(within(screen.getByTestId('angebot-angaben')).getAllByTestId('chip')[0]).toHaveTextContent(
      'Läuft',
    );
  });

  it.each([['LAEUFT'], ['ABGESCHLOSSEN']])(
    'kennt in „%s" kein „Rechnung schreiben" — die interne Aktionsreihe traegt die Taste nicht',
    async (status) => {
      fetchNachPfad({
        ...LEERE_BEREICHE,
        // Ein schreibbarer Stand mit Offenem: Nur die interne Aktionsreihe haelt die Taste fern.
        [ABRECHNUNG]: json(200, STAND_TEIL),
        'GET /api/angebote/9': json(200, { ...INTERN, status }),
      });

      renderSeite();
      await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
      await screen.findByText('Noch keine Anlage.');

      expect(
        aktionen().queryByRole('button', { name: 'Rechnung schreiben' }),
      ).not.toBeInTheDocument();
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    },
  );
});

describe('AngebotPage — das Storno (Issue #340, Plan #332, E2, E9, E13)', () => {
  const STORNO = 'POST /api/angebote/9/storno';
  const RUECKNAHME = 'DELETE /api/angebote/9/storno';

  /** Ein Angebot, storniert aus dem gegebenen Status, mit dem gegebenen Grund. */
  function storniert(status: string, stornoGrund: string | null) {
    return { ...ANGEBOT, status, storniert: true, stornoGrund };
  }

  /** Die Angaben des Angebots. */
  function angaben() {
    return within(screen.getByTestId('angebot-angaben'));
  }

  /** Die Woerter der Chips in den Angaben — Statuschip zuerst, daneben das Storno. */
  function chipWoerter(): readonly (string | null)[] {
    return angaben()
      .getAllByTestId('chip')
      .map((chip) => chip.textContent);
  }

  /** Was an den Storno-Weg hinausging, in der Reihenfolge der Aufrufe. */
  function stornoRuempfe(gemerkt: unknown[]) {
    return (antwort: unknown) => (rumpf: BodyInit | null) => {
      gemerkt.push(alsJson(rumpf));
      return json(200, antwort)();
    };
  }

  /**
   * Waehlt „Stornieren", tippt den Grund (wenn einer gegeben ist) und bestaetigt die Rueckfrage.
   */
  async function stornieren(nutzer: ReturnType<typeof userEvent.setup>, grund: string | null) {
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));
    const dialog = within(await screen.findByRole('dialog'));
    if (grund !== null) {
      await nutzer.type(dialog.getByRole('textbox', { name: 'Grund (freiwillig)' }), grund);
    }
    await nutzer.click(dialog.getByRole('button', { name: 'Stornieren' }));
  }

  it('Szenario: Kunde lehnt ein abgegebenes Angebot ab', async () => {
    const nutzer = userEvent.setup();
    const ruempfe: unknown[] = [];
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      [STORNO]: stornoRuempfe(ruempfe)(storniert('ABGEGEBEN', 'vom Kunden abgelehnt')),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await stornieren(nutzer, 'vom Kunden abgelehnt');

    expect(await angaben().findByText('vom Kunden abgelehnt')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/storno',
      expect.objectContaining({ method: 'POST' }),
    );
    expect(ruempfe).toEqual([{ grund: 'vom Kunden abgelehnt' }]);
    expect(chipWoerter()).toEqual(['Abgegeben', 'Storniert']);
    expect(angaben().getByText('Stornogrund')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('Szenario: Kunde zieht einen erteilten Auftrag zurück', async () => {
    const nutzer = userEvent.setup();
    const ruempfe: unknown[] = [];
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, BESTELLT),
      [STORNO]: stornoRuempfe(ruempfe)(storniert('BESTELLT', 'Auftrag zurückgezogen')),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await stornieren(nutzer, 'Auftrag zurückgezogen');

    expect(await angaben().findByText('Auftrag zurückgezogen')).toBeInTheDocument();
    expect(ruempfe).toEqual([{ grund: 'Auftrag zurückgezogen' }]);
    // Der Status bleibt „bestellt", das Storno steht daneben (E1, E13).
    expect(chipWoerter()).toEqual(['Bestellt', 'Storniert']);
    // Die Statuskette ist eingefroren (E2): allein die Ruecknahme bleibt.
    expect(aktionen().queryByRole('button', { name: 'Status weiter' })).not.toBeInTheDocument();
    expect(aktionen().queryByRole('button', { name: 'Status zurück' })).not.toBeInTheDocument();
    expect(aktionen().getByRole('button', { name: 'Storno zurücknehmen' })).toBeInTheDocument();
  });

  it('Szenario: Versehentliches Stornieren abbrechen', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));
    const dialog = within(await screen.findByRole('dialog'));
    await nutzer.type(dialog.getByRole('textbox', { name: 'Grund (freiwillig)' }), 'versehentlich');
    // Die Taste, von der die Rueckfrage ausgeht, bleibt stehen, waehrend der Dialog offen ist.
    expect(
      within(screen.getByTestId('angebot-aktionen')).getByRole('button', {
        name: 'Stornieren',
        hidden: true,
      }),
    ).toBeInTheDocument();
    await nutzer.click(dialog.getByRole('button', { name: 'Abbrechen' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    // Kein Weg zum Server: weder Storno noch sonst ein schreibender Aufruf.
    for (const [, anfrage] of fetchMock.mock.calls) {
      expect(anfrage).toEqual(expect.objectContaining({ method: 'GET' }));
    }
    expect(chipWoerter()).toEqual(['Abgegeben']);
    expect(angaben().queryByText('Stornogrund')).not.toBeInTheDocument();
  });

  it('fuehrt im Stornodialog das Feld „Grund (freiwillig)" mit der Grenze von 2000 Zeichen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ ...LEERE_BEREICHE, 'GET /api/angebote/9': json(200, ANGEBOT) });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));
    const dialog = within(await screen.findByRole('dialog'));

    expect(dialog.getByRole('textbox', { name: 'Grund (freiwillig)' })).toHaveAttribute(
      'maxLength',
      '2000',
    );
  });

  it('Szenario: Storno zurücknehmen', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, storniert('BESTELLT', 'Auftrag zurückgezogen')),
      [RUECKNAHME]: json(200, BESTELLT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    expect(chipWoerter()).toEqual(['Bestellt', 'Storniert']);
    await nutzer.click(aktionen().getByRole('button', { name: 'Storno zurücknehmen' }));

    // Die Ruecknahme fragt nicht zurueck — sie stellt den Zustand von vorher wieder her.
    expect(await aktionen().findByRole('button', { name: 'Status weiter' })).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/storno',
      expect.objectContaining({ method: 'DELETE' }),
    );
    expect(chipWoerter()).toEqual(['Bestellt']);
    expect(angaben().queryByText('Stornogrund')).not.toBeInTheDocument();
    expect(angaben().queryByText('Auftrag zurückgezogen')).not.toBeInTheDocument();
  });

  it('Szenario: Rest eines Auftrags wird nicht abgerufen', async () => {
    const nutzer = userEvent.setup();
    const ruempfe: unknown[] = [];
    // 8 Stunden bestellt, 3 gebucht und nicht berechnet — vor wie nach dem Storno schreibbar.
    const stand = {
      positionen: [{ ...STAND_STUNDEN, angeboten: 8, offen: 8, angefallen: 3 }],
      rechnungen: [],
      angefallen: 3,
      schreibbar: true,
    };
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      [ABRECHNUNG]: json(200, stand),
      'GET /api/angebote/9': json(200, { ...ANGEBOT_MIT_STUNDEN, status: 'BESTELLT' }),
      [STORNO]: stornoRuempfe(ruempfe)({
        ...ANGEBOT_MIT_STUNDEN,
        status: 'BESTELLT',
        storniert: true,
        stornoGrund: 'Rest nicht abgerufen',
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await aktionen().findByRole('button', { name: 'Rechnung schreiben' });
    await stornieren(nutzer, 'Rest nicht abgerufen');

    expect(await angaben().findByText('Rest nicht abgerufen')).toBeInTheDocument();
    expect(ruempfe).toEqual([{ grund: 'Rest nicht abgerufen' }]);
    // Nach dem Storno fragt die Ansicht den Abrechnungsstand neu — und er bleibt schreibbar.
    expect(
      fetchMock.mock.calls.filter(([weg]) => weg === '/api/angebote/9/abrechnung'),
    ).toHaveLength(2);
    expect(aktionen().getByRole('button', { name: 'Rechnung schreiben' })).toBeEnabled();
    expect(aktionen().getByRole('button', { name: 'Storno zurücknehmen' })).toBeInTheDocument();
  });

  it('zeigt Chip und Zeile „Stornogrund" nur am stornierten Angebot', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(chipWoerter()).toEqual(['Abgegeben']);
    expect(angaben().queryByText('Stornogrund')).not.toBeInTheDocument();
  });

  it('laesst am Storno ohne Grund die Zeile „Stornogrund" weg, den Chip nicht', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, storniert('ABGEGEBEN', null)),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(chipWoerter()).toEqual(['Abgegeben', 'Storniert']);
    expect(angaben().queryByText('Stornogrund')).not.toBeInTheDocument();
  });

  it('nennt den Grund in den Angaben nach dem Status', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, storniert('ABGEGEBEN', 'vom Kunden abgelehnt')),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(angaben().getAllByRole('term').map((teil) => teil.textContent)).toEqual([
      'Firma',
      'Ansprechpartner',
      'Angebotsdatum',
      'Status',
      'Stornogrund',
    ]);
  });

  it.each([['ANGELEGT'], ['ABGEGEBEN'], ['BESTELLT'], ['ERLEDIGT'], ['ABGERECHNET']])(
    'traegt am stornierten Angebot aus „%s" allein „Storno zurücknehmen" (E2, Kriterium 10)',
    async (status) => {
      fetchNachPfad({
        ...LEERE_BEREICHE,
        'GET /api/angebote/9': json(200, storniert(status, 'vom Kunden abgelehnt')),
      });

      renderSeite();
      await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
      await screen.findByText('Noch keine Anlage.');

      expect(aktionen().queryByRole('link', { name: 'Bearbeiten' })).not.toBeInTheDocument();
      expect(aktionen().queryByRole('button', { name: 'Status weiter' })).not.toBeInTheDocument();
      expect(aktionen().queryByRole('button', { name: 'Status zurück' })).not.toBeInTheDocument();
      expect(aktionen().queryByRole('button', { name: 'Stornieren' })).not.toBeInTheDocument();
      expect(aktionen().getByRole('button', { name: 'Storno zurücknehmen' })).toBeInTheDocument();
    },
  );

  it.each([
    ['ANGELEGT', true],
    ['ABGEGEBEN', true],
    ['BESTELLT', true],
    ['ERLEDIGT', false],
    ['ABGERECHNET', false],
  ])('bietet am nicht stornierten Angebot in „%s" „Stornieren": %s', async (status, erwartet) => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, status }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().queryByRole('button', { name: 'Stornieren' }) !== null).toBe(erwartet);
    expect(
      aktionen().queryByRole('button', { name: 'Storno zurücknehmen' }),
    ).not.toBeInTheDocument();
    expect(aktionen().getByRole('link', { name: 'Bearbeiten' })).toBeInTheDocument();
    // „Stornieren" ist weich: Die eine Kupfertaste bleibt „Status weiter", wo es sie gibt.
    expect(kupfertasten().map((taste) => taste.textContent)).not.toContain('Stornieren');
  });

  it('bietet am internen Angebot kein „Stornieren" — storniert wird nur ein Kundenangebot', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, intern: true, status: 'LAEUFT' }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().queryByRole('button', { name: 'Stornieren' })).not.toBeInTheDocument();
  });

  it('sendet bei leerem Feld `{"grund":null}`', async () => {
    const nutzer = userEvent.setup();
    const ruempfe: unknown[] = [];
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      [STORNO]: stornoRuempfe(ruempfe)(storniert('ABGEGEBEN', null)),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await stornieren(nutzer, null);

    expect(await aktionen().findByRole('button', { name: 'Storno zurücknehmen' })).toBeInTheDocument();
    expect(ruempfe).toEqual([{ grund: null }]);
  });

  it('sendet einen Grund aus blossem Leerraum als `null` — der Server nimmt keinen leeren an', async () => {
    const nutzer = userEvent.setup();
    const ruempfe: unknown[] = [];
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      [STORNO]: stornoRuempfe(ruempfe)(storniert('ABGEGEBEN', null)),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await stornieren(nutzer, '   ');

    expect(await aktionen().findByRole('button', { name: 'Storno zurücknehmen' })).toBeInTheDocument();
    expect(ruempfe).toEqual([{ grund: null }]);
  });

  it('sendet den getippten Grund genau so, wie er dasteht', async () => {
    const nutzer = userEvent.setup();
    const ruempfe: unknown[] = [];
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      [STORNO]: stornoRuempfe(ruempfe)(storniert('ABGEGEBEN', 'Budget gestrichen')),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await stornieren(nutzer, 'Budget gestrichen');

    expect(await angaben().findByText('Budget gestrichen')).toBeInTheDocument();
    expect(ruempfe).toEqual([{ grund: 'Budget gestrichen' }]);
  });

  it('traegt die bestaetigende Taste der Rueckfrage in Rose, nicht im Kupferverlauf', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'Stornieren' }));

    const ja = dialog.getByRole('button', { name: 'Stornieren' });
    expect(getComputedStyle(ja).background).not.toContain('linear-gradient');
    expect(dialog.getByRole('textbox', { name: 'Grund (freiwillig)' })).toHaveValue('');
  });

  it('beginnt nach dem Abbrechen mit leerem Feld', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));
    const erste = within(await screen.findByRole('dialog'));
    await nutzer.type(erste.getByRole('textbox', { name: 'Grund (freiwillig)' }), 'Tippfehler');
    await nutzer.click(erste.getByRole('button', { name: 'Abbrechen' }));
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));

    const zweite = within(await screen.findByRole('dialog'));
    expect(zweite.getByRole('textbox', { name: 'Grund (freiwillig)' })).toHaveValue('');
  });

  it('meldet, wenn das Storno nicht durchgeht, und laesst das Angebot unveraendert', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      [STORNO]: problem(409, 'Dieses Angebot lässt sich nicht stornieren.'),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await stornieren(nutzer, 'vom Kunden abgelehnt');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Dieses Angebot lässt sich nicht stornieren.',
    );
    expect(chipWoerter()).toEqual(['Abgegeben']);
    expect(aktionen().getByRole('button', { name: 'Stornieren' })).toBeInTheDocument();
  });

  it('meldet, wenn die Ruecknahme nicht durchgeht, und laesst das Storno stehen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, storniert('BESTELLT', 'Auftrag zurückgezogen')),
      [RUECKNAHME]: problem(409, 'Dieses Angebot ist nicht storniert.'),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Storno zurücknehmen' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Dieses Angebot ist nicht storniert.');
    expect(chipWoerter()).toEqual(['Bestellt', 'Storniert']);
  });
});

describe('AngebotPage — Storno ohne Antwort des Servers', () => {
  it('nennt den Ersatzsatz, wo der Weg gar nicht antwortet', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      // Kein Eintrag fuer den Storno-Weg: Das Doppel scheitert wie ein abgerissenes Netz.
      'GET /api/angebote/9': json(200, ANGEBOT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));
    await nutzer.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Stornieren' }),
    );

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Das Angebot wurde nicht geändert. Bitte später erneut versuchen.',
    );
  });
});

/** Heute um die genannte Uhrzeit in der Ortszeit — die Meldung nennt dann nur die Uhrzeit. */
function heuteUm(stunde: number, minute: number): string {
  const zeitpunkt = new Date();
  zeitpunkt.setHours(stunde, minute, 0, 0);
  return zeitpunkt.toISOString();
}

/** Die Abweisung des Servers, wie `GlobalExceptionHandler` sie schreibt (Plan #415, E4, E15). */
function abweisung(geaendertVon: string): () => Response {
  return json(409, {
    title: 'Conflict',
    status: 409,
    detail: 'Dieser Eintrag wurde inzwischen geändert.',
    konflikt: { art: 'veraltet', geaendertAm: heuteUm(10, 42), eigenesFenster: false, geaendertVon },
  });
}

/** Antwortet der Reihe nach mit den Antworten — beim ersten Aufruf mit der ersten. */
function nacheinander(...antworten: readonly (() => Response)[]): () => Response {
  let aufruf = 0;
  return () => {
    const antwort = antworten[Math.min(aufruf, antworten.length - 1)];
    aufruf += 1;
    return antwort();
  };
}

/** Die Bedingungskoepfe aller Aufrufe des Wegs, in ihrer Reihenfolge. */
function vorgelegteStaende(
  fetchMock: ReturnType<typeof fetchNachPfad>,
  schluessel: string,
): (string | undefined)[] {
  const [methode, pfad] = schluessel.split(' ');
  return fetchMock.mock.calls
    .filter(([ziel, init]) => ziel === pfad && init?.method === methode)
    .map(([, init]) => (init?.headers as Record<string, string> | undefined)?.['If-Match']);
}

describe('AngebotPage — gleichzeitig arbeiten (#411, Kriterien 4 und 5; Plan #415)', () => {
  /** Annas Stand: inzwischen bestellt, Stand 1. */
  const ANNAS_STAND = { ...ANGEBOT, status: 'BESTELLT', version: 1, geaendertVon: 30 };

  it.each([
    ['Status weiter', 'POST /api/angebote/9/status/weiter'],
    ['Status zurück', 'POST /api/angebote/9/status/zurueck'],
  ])('legt bei „%s" den gezeigten Stand als If-Match vor, danach den der Antwort', async (
    taste,
    schluessel,
  ) => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...BESTELLT, version: 4 }),
      [schluessel]: json(200, { ...BESTELLT, version: 5 }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: taste }));
    await nutzer.click(aktionen().getByRole('button', { name: taste }));

    expect(vorgelegteStaende(fetchMock, schluessel)).toEqual(['"4"', '"5"']);
  });

  it('legt beim Stornieren und beim Zuruecknehmen den gezeigten Stand vor', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGEBOT, version: 2 }),
      'POST /api/angebote/9/storno': json(200, { ...ANGEBOT, storniert: true, version: 3 }),
      'DELETE /api/angebote/9/storno': json(200, { ...ANGEBOT, version: 4 }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));
    await nutzer.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Stornieren' }),
    );
    await nutzer.click(await aktionen().findByRole('button', { name: 'Storno zurücknehmen' }));
    await aktionen().findByRole('button', { name: 'Stornieren' });

    expect(vorgelegteStaende(fetchMock, 'POST /api/angebote/9/storno')).toEqual(['"2"']);
    expect(vorgelegteStaende(fetchMock, 'DELETE /api/angebote/9/storno')).toEqual(['"3"']);
  });

  it('Szenario: abgewiesener Statuswechsel — die Meldung nennt, wer wann geaendert hat', async () => {
    // Anna hat das Angebot um 10:42 Uhr bestellt; Ben schaltet danach auf dem alten Stand weiter.
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      'POST /api/angebote/9/status/weiter': abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Status weiter' }));

    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent('Nicht ausgeführt');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(meldung).not.toHaveTextContent('Bitte später erneut versuchen');
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
    // Die Ansicht behauptet keinen Wechsel: Sie zeigt weiter den Stand, den Ben gesehen hat.
    expect(within(screen.getByTestId('angebot-angaben')).getByTestId('chip')).toHaveTextContent(
      'Abgegeben',
    );
    expect(vorgelegteStaende(fetchMock, 'POST /api/angebote/9/status/weiter')).toHaveLength(1);
  });

  it('Szenario: abgewiesenes Storno — auch dort steht die Konfliktmeldung', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGEBOT),
      'POST /api/angebote/9/storno': abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Stornieren' }));
    await nutzer.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Stornieren' }),
    );

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Anna hat diesen Eintrag inzwischen geändert (10:42).',
    );
    expect(aktionen().getByRole('button', { name: 'Stornieren' })).toBeInTheDocument();
  });

  it('Szenario: Neu laden holt den aktuellen Stand, und der Wechsel geht auf ihm durch', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': nacheinander(json(200, ANGEBOT), json(200, ANNAS_STAND)),
      'POST /api/angebote/9/status/weiter': nacheinander(
        abweisung('Anna'),
        json(200, { ...ANNAS_STAND, status: 'ERLEDIGT', version: 2, geaendertVon: 31 }),
      ),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Status weiter' }));
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    // Annas Stand steht da, die Meldung ist fort.
    expect(
      await within(screen.getByTestId('angebot-angaben')).findByText('Bestellt'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    // Ben schaltet erneut — jetzt auf Annas Stand, und der Wechsel geht durch.
    await nutzer.click(aktionen().getByRole('button', { name: 'Status weiter' }));
    expect(
      await within(screen.getByTestId('angebot-angaben')).findByText('Erledigt'),
    ).toBeInTheDocument();
    expect(vorgelegteStaende(fetchMock, 'POST /api/angebote/9/status/weiter')).toEqual([
      '"0"',
      '"1"',
    ]);
  });

  it('meldet, wenn das Neuladen ausfaellt, und laesst die Abweisung stehen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': nacheinander(json(200, ANGEBOT), leer(503)),
      'POST /api/angebote/9/status/weiter': abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: 'Status weiter' }));
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    expect(
      await screen.findByText('Der aktuelle Stand ist gerade nicht zu erreichen. Bitte erneut versuchen.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
  });
});

describe('AngebotPage — das Angebotsdokument (Issue #586; #504, Kriterien 1, 5, 13 bis 15, 18, 19, 21)', () => {
  const ERZEUGEN = 'Angebotsdokument erzeugen';
  const WEG_DOKUMENT = 'POST /api/angebote/9/dokument';
  const NUMMER = 'AN-2026-0007';
  const OHNE_POSITION_SATZ = 'Das Angebot braucht mindestens eine Position.';

  /** Ein Angebot im Status „Angelegt" mit zwei Positionen und ohne Nummer. */
  const ANGELEGT = {
    ...ANGEBOT,
    status: 'ANGELEGT',
    positionen: [POSITION, STUNDEN_POSITION],
    summe: 4900.03,
  };

  /** Das erzeugte Dokument, wie die Karte „Anlagen" es fuehrt. */
  const DOKUMENT = {
    id: 12,
    dateiName: `Angebot-${NUMMER}.pdf`,
    groesse: 4096,
    vorschauArt: 'PDF',
    createdAt: '2026-11-12T10:00:00Z',
  };

  const ERZEUGT = json(201, { anlage: DOKUMENT, angebotsnummer: NUMMER });

  function angaben() {
    return within(screen.getByTestId('angebot-angaben'));
  }

  /** Wie oft der Weg bisher gerufen wurde. */
  function aufrufe(fetchMock: ReturnType<typeof fetchNachPfad>, schluessel: string): number {
    return vorgelegteStaende(fetchMock, schluessel).length;
  }

  it('Szenario: Erstes Dokument zu einem Angebot', async () => {
    alsRolle('EMPLOYEE');
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGELEGT),
      [WEG_DOKUMENT]: ERZEUGT,
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    expect(screen.queryByText('Angebotsnummer')).not.toBeInTheDocument();
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));

    // Die Nummer steht bei den Angaben, das PDF ohne Neuladen der Seite in der Karte „Anlagen".
    expect(await angaben().findByText(NUMMER)).toBeInTheDocument();
    expect(await screen.findByText(DOKUMENT.dateiName)).toBeInTheDocument();
    // Die Anlage kommt aus der Antwort; die Karte bleibt und liest ihre Liste nicht neu (#629).
    expect(aufrufe(fetchMock, ANLAGEN)).toBe(1);
    // Der Status ist weiter „Angelegt", und das Angebot wurde nicht neu gelesen.
    expect(angaben().getByTestId('chip')).toHaveTextContent('Angelegt');
    expect(aufrufe(fetchMock, 'GET /api/angebote/9')).toBe(1);
    expect(vorgelegteStaende(fetchMock, WEG_DOKUMENT)).toEqual(['"0"']);
  });

  /**
   * Ein Hochladen laeuft noch, waehrend das Dokument entsteht (Issue #629).
   *
   * Die Karte „Anlagen" bleibt dabei dieselbe: Die spaete Antwort des Hochladens landet in der
   * sichtbaren Liste — als neue Zeile oder als Meldung — und nicht in einer abgebauten Karte.
   */
  describe('waehrend ein Hochladen noch laeuft (Issue #629)', () => {
    const WEG_HOCHLADEN = 'POST /api/angebote/9/anlagen';
    const HOCHGELADEN = {
      id: 13,
      dateiName: 'Lastenheft.pdf',
      groesse: 2048,
      vorschauArt: 'PDF',
      createdAt: '2026-11-12T09:59:00Z',
    };

    /** Eine Antwort, die erst auf Abruf eintrifft — so bleibt das Hochladen unterwegs. */
    function angehalten(antwort: () => Response) {
      let liefere!: (wert: Response) => void;
      const spaeter = new Promise<Response>((aufloesen) => {
        liefere = aufloesen;
      });
      return {
        weg: () => spaeter,
        loesen: () => {
          liefere(antwort());
        },
      };
    }

    /** Hochladen anstossen und, solange es laeuft, das Dokument erzeugen. */
    async function hochladenUndErzeugen(nutzer: ReturnType<typeof userEvent.setup>) {
      renderSeite();
      await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
      await screen.findByText('Noch keine Anlage.');
      await nutzer.upload(
        screen.getByLabelText('Datei auswählen'),
        new File(['x'], HOCHGELADEN.dateiName, { type: 'application/pdf' }),
      );
      await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));
      expect(await angaben().findByText(NUMMER)).toBeInTheDocument();
      expect(await screen.findByText(DOKUMENT.dateiName)).toBeInTheDocument();
    }

    it('zeigt die hochgeladene Datei neben dem Dokument, wenn ihre Antwort danach eintrifft', async () => {
      alsRolle('EMPLOYEE');
      const nutzer = userEvent.setup();
      const hochladen = angehalten(json(201, HOCHGELADEN));
      fetchNachPfad({
        ...LEERE_BEREICHE,
        // Liest die Karte nach dem Erzeugen erneut, kennt der Server das Dokument schon, die noch
        // unterwegs befindliche Datei aber nicht — genau die Lage des Funds.
        [ANLAGEN]: nacheinander(json(200, { anlagen: [] }), json(200, { anlagen: [DOKUMENT] })),
        'GET /api/angebote/9': json(200, ANGELEGT),
        [WEG_DOKUMENT]: ERZEUGT,
        [WEG_HOCHLADEN]: hochladen.weg,
      });

      await hochladenUndErzeugen(nutzer);
      hochladen.loesen();

      expect(await screen.findByText(HOCHGELADEN.dateiName)).toBeInTheDocument();
      expect(screen.getByText(DOKUMENT.dateiName)).toBeInTheDocument();
      expect(screen.getAllByTestId('anlage')).toHaveLength(2);
    });

    it('zeigt die Meldung des Hochladens, wenn es nach dem Erzeugen scheitert', async () => {
      alsRolle('EMPLOYEE');
      const nutzer = userEvent.setup();
      const hochladen = angehalten(leer(503));
      fetchNachPfad({
        ...LEERE_BEREICHE,
        // Liest die Karte nach dem Erzeugen erneut, kennt der Server das Dokument schon, die noch
        // unterwegs befindliche Datei aber nicht — genau die Lage des Funds.
        [ANLAGEN]: nacheinander(json(200, { anlagen: [] }), json(200, { anlagen: [DOKUMENT] })),
        'GET /api/angebote/9': json(200, ANGELEGT),
        [WEG_DOKUMENT]: ERZEUGT,
        [WEG_HOCHLADEN]: hochladen.weg,
      });

      await hochladenUndErzeugen(nutzer);
      hochladen.loesen();

      expect(
        await screen.findByText('Die Datei wurde nicht hochgeladen. Bitte später erneut versuchen.'),
      ).toBeInTheDocument();
      expect(screen.getByText(DOKUMENT.dateiName)).toBeInTheDocument();
      expect(screen.getAllByTestId('anlage')).toHaveLength(1);
    });
  });

  it('Szenario: Angaben der Firma fehlen', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGELEGT),
      [WEG_DOKUMENT]: problem(422, 'Für das Angebotsdokument fehlen Pflichtangaben.', {
        'firma.ort': ['Diese Angabe ist für ein Angebotsdokument nötig.'],
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));

    const liste = await screen.findByTestId('angebot-pflichtangaben');
    expect(liste).toHaveTextContent('Für das Angebotsdokument fehlen noch Angaben:');
    expect(within(liste).getByText(/^Ort der Firma —/u)).toBeInTheDocument();
    expect(within(liste).getByRole('link', { name: 'Adler AG' })).toHaveAttribute(
      'href',
      '/firmen/5',
    );
    // Kein Dokument, keine Nummer: Die Karte „Anlagen" wurde nicht neu gelesen.
    expect(screen.queryByText('Angebotsnummer')).not.toBeInTheDocument();
    expect(aufrufe(fetchMock, ANLAGEN)).toBe(1);
  });

  it('Szenario: Kollegin hat inzwischen den Preis geändert', async () => {
    const nutzer = userEvent.setup();
    const teurer = { ...POSITION, einzelpreis: 1200, betrag: 3000 };
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': nacheinander(
        json(200, ANGELEGT),
        json(200, { ...ANGELEGT, positionen: [teurer, STUNDEN_POSITION], summe: 5400, version: 1 }),
      ),
      [WEG_DOKUMENT]: nacheinander(abweisung('Anna'), ERZEUGT),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));

    // Kein Dokument, und die Meldung nennt die Kollegin und die Uhrzeit.
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Anna hat diesen Eintrag inzwischen geändert (10:42).',
    );
    expect(screen.queryByText('Angebotsnummer')).not.toBeInTheDocument();
    expect(aufrufe(fetchMock, ANLAGEN)).toBe(1);

    // Nach „Neu laden" steht der neue Preis da, und das Dokument entsteht aus ihm.
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));
    expect(await screen.findByText(euro(120000))).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));

    expect(await angaben().findByText(NUMMER)).toBeInTheDocument();
    expect(vorgelegteStaende(fetchMock, WEG_DOKUMENT)).toEqual(['"0"', '"1"']);
  });

  it('Szenario: ReadOnly lädt nur herunter', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ANLAGEN]: json(200, { anlagen: [DOKUMENT] }),
      'GET /api/angebote/9': json(200, { ...ANGELEGT, angebotsnummer: NUMMER }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(angaben().getByText(NUMMER)).toBeInTheDocument();
    expect(
      await screen.findByRole('link', { name: `Herunterladen: ${DOKUMENT.dateiName}` }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: ERZEUGEN })).not.toBeInTheDocument();
  });

  it('Szenario: Storniertes Angebot', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      [ANLAGEN]: json(200, { anlagen: [DOKUMENT] }),
      'GET /api/angebote/9': json(200, { ...ANGELEGT, angebotsnummer: NUMMER, storniert: true }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(await screen.findByText(DOKUMENT.dateiName)).toBeInTheDocument();
    expect(aktionen().getByRole('button', { name: 'Storno zurücknehmen' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: ERZEUGEN })).not.toBeInTheDocument();
  });

  it('ohne Position ist die Taste gesperrt, und der Satz daneben sagt, warum', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, { ...ANGELEGT, positionen: [], summe: 0 }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().getByRole('button', { name: ERZEUGEN })).toBeDisabled();
    expect(aktionen().getByText(OHNE_POSITION_SATZ)).toBeInTheDocument();
  });

  it('mit Position steht der Satz nicht da, und die Taste ist frei', async () => {
    fetchNachPfad({ ...LEERE_BEREICHE, 'GET /api/angebote/9': json(200, ANGELEGT) });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().getByRole('button', { name: ERZEUGEN })).toBeEnabled();
    expect(screen.queryByText(OHNE_POSITION_SATZ)).not.toBeInTheDocument();
  });

  it('an einem internen Angebot fehlt die Taste, die Nummer bleibt sichtbar', async () => {
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, {
        ...ANGEBOT,
        intern: true,
        status: 'LAEUFT',
        angebotsnummer: NUMMER,
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    expect(aktionen().getByRole('link', { name: 'Bearbeiten' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: ERZEUGEN })).not.toBeInTheDocument();
    expect(angaben().getByText(NUMMER)).toBeInTheDocument();
  });

  it.each([
    ['eine Umfangsmeldung (Ausland)', 422, 'Ein Angebotsdokument entsteht nur für Kunden in Deutschland.'],
    ['„nicht möglich" am stornierten Angebot', 409, 'Für ein storniertes Angebot entsteht kein Angebotsdokument.'],
  ])('zeigt %s als Hinweis mit dem Text des Servers', async (_fall, status, satz) => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGELEGT),
      [WEG_DOKUMENT]: problem(status, satz),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));

    expect(await screen.findByRole('alert')).toHaveTextContent(satz);
    expect(screen.queryByTestId('angebot-pflichtangaben')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Neu laden' })).not.toBeInTheDocument();
    expect(screen.queryByText('Angebotsnummer')).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall des Wegs mit eigenem Satz', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGELEGT),
      [WEG_DOKUMENT]: () => Promise.reject(new Error('Netz weg')),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Das Angebotsdokument wurde nicht erzeugt. Bitte später erneut versuchen.',
    );
    expect(aktionen().getByRole('button', { name: ERZEUGEN })).toBeEnabled();
  });

  it('ein erneuter Versuch nimmt die Liste fehlender Angaben wieder weg', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGELEGT),
      [WEG_DOKUMENT]: nacheinander(
        problem(422, 'Für das Angebotsdokument fehlen Pflichtangaben.', {
          ort: ['Diese Angabe ist für ein Angebotsdokument nötig.'],
        }),
        ERZEUGT,
      ),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));
    await screen.findByTestId('angebot-pflichtangaben');
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));

    expect(await angaben().findByText(NUMMER)).toBeInTheDocument();
    expect(screen.queryByTestId('angebot-pflichtangaben')).not.toBeInTheDocument();
  });

  it('ein Statuswechsel nach dem Erzeugen lässt die Nummer stehen', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      ...LEERE_BEREICHE,
      'GET /api/angebote/9': json(200, ANGELEGT),
      [WEG_DOKUMENT]: ERZEUGT,
      // Der Server fuehrt die Nummer; die Version des Angebots hat das Erzeugen nicht geaendert.
      'POST /api/angebote/9/status/weiter': json(200, {
        ...ANGELEGT,
        status: 'ABGEGEBEN',
        angebotsnummer: NUMMER,
        version: 1,
      }),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));
    await angaben().findByText(NUMMER);
    await nutzer.click(aktionen().getByRole('button', { name: 'Status weiter' }));

    expect(await angaben().findByText('Abgegeben')).toBeInTheDocument();
    expect(angaben().getByText(NUMMER)).toBeInTheDocument();
    expect(vorgelegteStaende(fetchMock, 'POST /api/angebote/9/status/weiter')).toEqual(['"0"']);
  });

  it('„Status weiter" bleibt die hervorgehobene Taste, das Erzeugen steht weich bei „Bearbeiten"', async () => {
    fetchNachPfad({ ...LEERE_BEREICHE, 'GET /api/angebote/9': json(200, ANGELEGT) });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });

    const hervorgehoben = kupfertasten();
    expect(hervorgehoben).toHaveLength(1);
    expect(hervorgehoben[0]).toHaveTextContent('Status weiter');
    // In der Reihe: „Bearbeiten", dann das Erzeugen, dann der Statusweg.
    const bearbeiten = aktionen().getByRole('link', { name: 'Bearbeiten' });
    const erzeugen = aktionen().getByRole('button', { name: ERZEUGEN });
    expect(
      bearbeiten.compareDocumentPosition(erzeugen) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(
      erzeugen.compareDocumentPosition(hervorgehoben[0]) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
  });
});

describe('AngebotPage — eine späte Antwort nach dem Wechsel zu einem anderen Angebot (Issue #628)', () => {
  const ERZEUGEN = 'Angebotsdokument erzeugen';
  const WECHSELN = 'Zu Angebot 10';
  const TITEL_ZEHN = 'Neues Logo';

  /** Angebot 9 im Status „Angelegt" — dort laesst sich ein Dokument erzeugen. */
  const NEUN = { ...ANGEBOT, status: 'ANGELEGT' };
  /** Ein anderes Angebot derselben Firma, erreichbar auf derselben Route. */
  const ZEHN = { ...ANGEBOT, id: 10, titel: TITEL_ZEHN, beschreibung: null };

  /** Die selbstladenden Bereiche von Angebot 10 mit leerem Bestand. */
  const BEREICHE_ZEHN = {
    'GET /api/angebote/10/wiedervorlage': json(200, { wiedervorlage: null }),
    'GET /api/angebote/10/kommentare': json(200, { kommentare: [] }),
    'GET /api/angebote/10/anlagen': json(200, { anlagen: [] }),
    'GET /api/angebote/10/abrechnung': json(200, LEERER_STAND),
    'GET /api/angebote/10': json(200, ZEHN),
  };

  /**
   * Ein Weg, dessen Antwort die Probe selbst ausliefert.
   *
   * So steht die Antwort fuer Angebot 9 noch aus, waehrend die Ansicht schon Angebot 10 zeigt —
   * genau die Lage des Funds.
   */
  function verzoegert(): {
    readonly weg: () => Promise<Response>;
    readonly ausliefern: (antwort: () => Response) => void;
  } {
    // Der Executor laeuft synchron im Konstruktor — danach ist `liefern` gesetzt.
    let liefern: (antwort: Response) => void;
    const ausstehend = new Promise<Response>((aufloesen) => {
      liefern = aufloesen;
    });
    return {
      weg: () => ausstehend,
      ausliefern: (antwort) => {
        liefern(antwort());
      },
    };
  }

  /** Ein Weg zu Angebot 10 von ausserhalb der Ansicht — wie ein Link im Kopf oder der Verlauf. */
  function Wechsler() {
    const navigate = useNavigate();
    return (
      <button type="button" onClick={() => void navigate('/angebote/10')}>
        {WECHSELN}
      </button>
    );
  }

  function renderMitWechsel() {
    return renderMitTheme(
      <MemoryRouter initialEntries={['/angebote/9']}>
        <KopfPfadProvider>
          <Wechsler />
          <Routes>
            <Route path="/angebote/:angebotId" element={<AngebotPage />} />
          </Routes>
        </KopfPfadProvider>
      </MemoryRouter>,
    );
  }

  /** Zu Angebot 10 wechseln, waehrend das Dokument fuer Angebot 9 noch entsteht. */
  async function erzeugenUndWechseln(nutzer: ReturnType<typeof userEvent.setup>) {
    renderMitWechsel();
    await screen.findByRole('heading', { level: 1, name: UEBERSCHRIFT });
    await nutzer.click(aktionen().getByRole('button', { name: ERZEUGEN }));
    await nutzer.click(screen.getByRole('button', { name: WECHSELN }));
    await screen.findByRole('heading', { level: 1, name: TITEL_ZEHN });
  }

  /** Was nach der spaeten Antwort stehen muss: Angebot 10 mit seinem eigenen Bearbeitungsweg. */
  async function zeigtWeiterAngebotZehn() {
    // Die spaete Antwort und alles, was sie anstossen koennte, laufen erst durch.
    await vi.advanceTimersByTimeAsync(50);
    expect(screen.getByRole('heading', { level: 1, name: TITEL_ZEHN })).toBeInTheDocument();
    expect(
      screen.queryByRole('heading', { level: 1, name: UEBERSCHRIFT }),
    ).not.toBeInTheDocument();
    expect(aktionen().getByRole('link', { name: 'Bearbeiten' })).toHaveAttribute(
      'href',
      '/angebote/10/bearbeiten',
    );
  }

  it('die erzeugte Nummer von Angebot 9 überschreibt die Ansicht von Angebot 10 nicht', async () => {
    const nutzer = userEvent.setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) });
    const dokument = verzoegert();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      ...BEREICHE_ZEHN,
      'GET /api/angebote/9': json(200, NEUN),
      'POST /api/angebote/9/dokument': dokument.weg,
    });

    await erzeugenUndWechseln(nutzer);
    dokument.ausliefern(
      json(201, {
        anlage: {
          id: 12,
          dateiName: 'Angebot-AN-2026-0007.pdf',
          groesse: 4096,
          vorschauArt: 'PDF',
          createdAt: '2026-11-12T10:00:00Z',
        },
        angebotsnummer: 'AN-2026-0007',
      }),
    );

    await zeigtWeiterAngebotZehn();
    expect(screen.queryByText('AN-2026-0007')).not.toBeInTheDocument();
  });

  it('die Abweisung des Dokuments von Angebot 9 erscheint nicht an Angebot 10', async () => {
    const nutzer = userEvent.setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) });
    const dokument = verzoegert();
    fetchNachPfad({
      ...LEERE_BEREICHE,
      ...BEREICHE_ZEHN,
      'GET /api/angebote/9': json(200, NEUN),
      'POST /api/angebote/9/dokument': dokument.weg,
    });

    await erzeugenUndWechseln(nutzer);
    dokument.ausliefern(
      problem(422, 'Für das Angebotsdokument fehlen Pflichtangaben.', {
        'firma.ort': ['Diese Angabe ist für ein Angebotsdokument nötig.'],
      }),
    );

    await zeigtWeiterAngebotZehn();
    expect(screen.queryByTestId('angebot-pflichtangaben')).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});
