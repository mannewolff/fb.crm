import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import type { Ansprechpartner, Firma } from '../api/firmen';
import { AuthProvider } from '../auth/AuthContext';
import AppShell from '../components/AppShell';
import KopfPfad, { KopfPfadProvider } from '../components/KopfPfad';
import { fetchNachPfad, json, leer } from '../test/fetchNachPfad';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';
import FirmaPage from './FirmaPage';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

const ANNA: Ansprechpartner = {
  id: 11,
  vorname: 'Anna',
  nachname: 'Berg',
  rolle: 'Einkauf',
  email: 'anna.berg@beispiel.de',
  telefonFestnetz: '+49 421 123456',
  telefonMobil: null,
  aktiv: true,
  version: 2,
};

const BRUNO: Ansprechpartner = {
  id: 12,
  vorname: null,
  nachname: 'Clausen',
  rolle: null,
  email: null,
  telefonFestnetz: 'Durchwahl über die Zentrale',
  telefonMobil: '0170 9876543',
  aktiv: false,
  version: 0,
};

const FIRMA: Firma = {
  id: 7,
  name: 'Beispiel GmbH',
  strasse: 'Hauptstraße 1',
  plz: '28195',
  ort: 'Bremen',
  land: 'AT',
  landName: 'Österreich',
  steuernummer: '75/123/45678',
  umsatzsteuerId: 'DE123456789',
  aktiv: true,
  ansprechpartner: [ANNA, BRUNO],
  version: 3,
};

const KONTO = { id: 1, displayName: 'Manfred Wolff', email: 'info@mwolff.org', role: 'C_LEVEL' };

/** Eine Zeile der Angebotsliste, wie Jackson sie schreibt — die Summe als Dezimalzahl. */
interface AngebotRoh {
  readonly id: number;
  readonly angebotDatum: string;
  readonly titel: string | null;
  readonly status: string;
  readonly intern: boolean;
  readonly storniert: boolean;
  readonly summe: number;
}

const JUENGER: AngebotRoh = {
  id: 32,
  angebotDatum: '2026-09-26',
  titel: 'Schulung Java',
  status: 'ANGELEGT',
  intern: false,
  storniert: false,
  summe: 1200,
};

const AELTER: AngebotRoh = {
  id: 31,
  angebotDatum: '2026-09-24',
  titel: 'Neue Website',
  status: 'BESTELLT',
  intern: false,
  storniert: false,
  summe: 2500.03,
};

const ANGEBOTE: readonly AngebotRoh[] = [JUENGER, AELTER];

const VERLAUF = 'GET /api/firmen/7/verlauf';

/**
 * Der Verlauf der Firma ohne Eintrag — er steht in jedem Doppel dieser Datei, dessen Firma lädt.
 *
 * Die Karte „Verlauf" laedt selbst (Plan #527, E19), und `fetchNachPfad` weist jeden nicht
 * gelisteten Weg ab: Ohne diesen Eintrag meldete die Karte in jeder Probe einen Ausfall.
 */
const LEERER_VERLAUF = json(200, { eintraege: [] });

const WIEDERVORLAGE = 'GET /api/firmen/7/wiedervorlage';

/**
 * Die Firma ohne Wiedervorlage — wie der Verlauf steht sie in jedem Doppel, dessen Firma laedt.
 *
 * Die Karte „Wiedervorlage" laedt selbst (Plan #568, E16, E19); ohne diesen Eintrag meldete sie
 * in jeder Probe einen Ausfall. Sie wird nicht gemockt, damit das Zusammenspiel sichtbar bleibt.
 */
const KEINE_WIEDERVORLAGE = json(200, { wiedervorlage: null });

/** Die Adresse, an der sich ablesen laesst, wohin ein Weg gefuehrt hat. */
function Adresse() {
  const ort = useLocation();
  return <p data-testid="adresse">{ort.pathname}</p>;
}

function adresse() {
  return screen.getByTestId('adresse').textContent;
}

function renderSeite(start = '/firmen/7') {
  return renderMitTheme(
    <MemoryRouter initialEntries={[start]}>
      <KopfPfadProvider>
        <Routes>
          <Route path="/firmen" element={<p>Übersicht</p>} />
          <Route path="/firmen/:id" element={<FirmaPage />} />
          <Route path="/firmen/:id/bearbeiten" element={<p>Maske</p>} />
          <Route
            path="/firmen/:id/ansprechpartner/:ansprechpartnerId/bearbeiten"
            element={<p>Partner-Maske</p>}
          />
        </Routes>
        <Adresse />
      </KopfPfadProvider>
    </MemoryRouter>,
  );
}

/** Dieselbe Ansicht, aber mit dem Kopf darueber — fuer den Pfad, den sie meldet. */
function renderMitKopf(start = '/firmen/7') {
  return renderMitTheme(
    <MemoryRouter initialEntries={[start]}>
      <KopfPfadProvider>
        <KopfPfad />
        <Routes>
          <Route path="/firmen/:id" element={<FirmaPage />} />
        </Routes>
      </KopfPfadProvider>
    </MemoryRouter>,
  );
}

/** Die Fensterbreite, gegen die `matchMedia` auswertet — nur der Rahmen fragt danach. */
function fensterbreite(breite: number) {
  Object.defineProperty(window, 'matchMedia', {
    configurable: true,
    value: (abfrage: string) => ({
      matches: breite >= Number.parseInt(abfrage.replace(/\D+/g, ' ').trim(), 10),
      media: abfrage,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
    }),
  });
}

/** Die Kopfkarte der Firma — Titel, Adresszeile, Zustands-Chip und die Aktionen. */
function kopfkarte() {
  return screen.getByTestId('kopfkarte');
}

/**
 * Oeffnet ein ⋯-Menue und waehlt einen Eintrag.
 *
 * Ein eigener Helfer, weil jede Aktion der Ansicht diesen Weg nimmt: Die folgenreichen stehen im
 * Menue, nicht als Taste daneben (CLAUDE-design.md, „Tasten").
 */
async function waehle(
  nutzer: ReturnType<typeof userEvent.setup>,
  menue: string,
  eintrag: string,
) {
  await nutzer.click(screen.getByRole('button', { name: menue }));
  await nutzer.click(await screen.findByRole('menuitem', { name: eintrag }));
}

/** Bestaetigt die offene Rueckfrage mit ihrer Taste. */
async function bestaetige(nutzer: ReturnType<typeof userEvent.setup>, aktion: string) {
  const dialog = await screen.findByRole('dialog');
  await nutzer.click(within(dialog).getByRole('button', { name: aktion }));
}

/** Ein Rumpf als JSON-Antwort mit Status 200. */
function alsJson(rumpf: unknown): Response {
  return new Response(JSON.stringify(rumpf), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

/**
 * Ein Doppel, dessen Firma sich mit dem Stilllegen aendert.
 *
 * Die Ansicht liest nach jeder Schaltung neu — ein Doppel mit festem Rumpf wuerde deshalb
 * gruen bleiben, auch wenn die Ansicht das Ergebnis gar nicht uebernaehme.
 */
function firmaDoppel(start: Firma = FIRMA, angebote: readonly AngebotRoh[] = ANGEBOTE) {
  let firma: Firma = start;
  /**
   * Schaltet den Ansprechpartner der Firma — so, wie der Server es taete.
   *
   * Die Faelle, die eine Zeile schalten, tragen genau einen Ansprechpartner; deshalb braucht das
   * Doppel den Eintrag nicht erst herauszusuchen.
   */
  const schaltePartner = (aktiv: boolean) => {
    firma = {
      ...firma,
      ansprechpartner: firma.ansprechpartner.map((einer) => ({
        ...einer,
        aktiv,
        version: einer.version + 1,
      })),
    };
    return alsJson(firma.ansprechpartner[0]);
  };
  /** Schaltet die Firma und zaehlt ihren Stand weiter — die Antwort ist der neue Stand. */
  const schalteFirma = (aktiv: boolean) => {
    firma = { ...firma, aktiv, version: firma.version + 1 };
    return alsJson(firma);
  };
  return fetchNachPfad({
    'GET /api/firmen/7': () => alsJson(firma),
    'GET /api/firmen/7/angebote': json(200, { angebote }),
    [VERLAUF]: LEERER_VERLAUF,
    [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
    'POST /api/firmen/7/stilllegen': () => schalteFirma(false),
    'POST /api/firmen/7/aktivieren': () => schalteFirma(true),
    'POST /api/firmen/7/ansprechpartner/11/stilllegen': () => schaltePartner(false),
    'POST /api/firmen/7/ansprechpartner/11/aktivieren': () => schaltePartner(true),
  });
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('FirmaPage — die Kopfkarte', () => {
  it('traegt den Namen als einzige Ueberschrift erster Ebene, dazu Adresszeile und Chip', async () => {
    firmaDoppel();

    renderSeite();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' }),
    ).toBeInTheDocument();
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
    const kopf = within(kopfkarte());
    // Der Name des Landes, nicht sein Kuerzel (Issue #463).
    expect(kopf.getByText('Hauptstraße 1 · 28195 Bremen · Österreich')).toBeInTheDocument();
    expect(kopf.queryByText(/· AT$/)).not.toBeInTheDocument();
    // Genau ein Zustands-Chip: keine Kennzahlen, fuer die es keine Daten gibt (Plan A3).
    expect(kopf.getAllByTestId('chip')).toHaveLength(1);
    expect(kopf.getByText('Aktiv')).toBeInTheDocument();
  });

  it('nennt die stillgelegte Firma im Chip statt in einer zweiten Farbe', async () => {
    firmaDoppel({ ...FIRMA, aktiv: false });

    renderSeite();

    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    const kopf = within(kopfkarte());
    expect(kopf.getAllByTestId('chip')).toHaveLength(1);
    expect(kopf.getByText('Stillgelegt')).toBeInTheDocument();
  });

  it('laesst leere Teile der Adresszeile weg — ohne Platzhalter', async () => {
    firmaDoppel({ ...FIRMA, strasse: null, plz: null, land: null, landName: null });

    renderSeite();

    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    expect(within(kopfkarte()).getByText('Bremen')).toBeInTheDocument();
    expect(screen.queryByText('—')).not.toBeInTheDocument();
  });

  it('bleibt ohne jede Adressangabe eine Kopfkarte ohne Zeile', async () => {
    firmaDoppel({ ...FIRMA, strasse: null, plz: null, ort: null, land: null, landName: null });

    renderSeite();

    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    expect(screen.queryByTestId('kopfkarte-zeile')).not.toBeInTheDocument();
  });

  it('fuehrt „Bearbeiten" als weiche Taste auf die Maske', async () => {
    firmaDoppel();

    renderSeite();

    const bearbeiten = await screen.findByRole('link', { name: 'Bearbeiten' });
    expect(bearbeiten).toHaveAttribute('href', '/firmen/7/bearbeiten');
    expect(bearbeiten).toHaveClass('MuiButton-root');
  });

  it('fuehrt die Kupfertaste auf die Maske eines neuen Angebots (Issue #126)', async () => {
    firmaDoppel();

    renderSeite();

    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    const kopf = within(kopfkarte());
    expect(kopf.getByRole('link', { name: 'Angebot anlegen' })).toHaveAttribute(
      'href',
      '/firmen/7/angebote/neu',
    );
    expect(kopf.getByRole('link', { name: 'Neuer Ansprechpartner' })).toHaveAttribute(
      'href',
      '/firmen/7/ansprechpartner/neu',
    );
  });

  it('zeigt Steuernummer und Umsatzsteuer-Id als Stammdaten', async () => {
    firmaDoppel();

    renderSeite();

    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    expect(screen.getByRole('heading', { name: 'Stammdaten' })).toBeInTheDocument();
    expect(screen.getByText('75/123/45678')).toBeInTheDocument();
    expect(screen.getByText('DE123456789')).toBeInTheDocument();
  });

  it('laesst die Stammdaten ganz weg, wo keine hinterlegt sind', async () => {
    firmaDoppel({ ...FIRMA, steuernummer: null, umsatzsteuerId: null });

    renderSeite();

    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    expect(screen.queryByRole('heading', { name: 'Stammdaten' })).not.toBeInTheDocument();
    expect(screen.queryByText('Steuernummer')).not.toBeInTheDocument();
  });
});

describe('FirmaPage — Stilllegen und Wiederaktivieren der Firma', () => {
  it('fragt vor dem Stilllegen nach und ruft bei „Abbrechen" die Schnittstelle nicht', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = firmaDoppel();

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });

    await waehle(nutzer, 'Aktionen für Beispiel GmbH', 'Stilllegen');
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveAccessibleName('Stilllegen: Beispiel GmbH');
    await nutzer.click(within(dialog).getByRole('button', { name: 'Abbrechen' }));

    // Gezaehlt wird der Weg des Stilllegens, nicht jeder Aufruf: Die Karten der Seite (Angebote,
    // Verlauf, Wiedervorlage) laden nach der Ueberschrift noch nach, und ihre Aufrufe duerfen den
    // Fall nicht kippen.
    expect(
      fetchMock.mock.calls.filter(([weg]) => weg === '/api/firmen/7/stilllegen'),
    ).toHaveLength(0);
    expect(within(kopfkarte()).getByText('Aktiv')).toBeInTheDocument();
  });

  it('legt nach dem Bestaetigen genau einmal still und zeigt den neuen Stand', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = firmaDoppel();

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });

    await waehle(nutzer, 'Aktionen für Beispiel GmbH', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');

    expect(await within(kopfkarte()).findByText('Stillgelegt')).toBeInTheDocument();
    expect(
      fetchMock.mock.calls.filter(([weg]) => weg === '/api/firmen/7/stilllegen'),
    ).toHaveLength(1);
  });

  it('aktiviert ohne Rueckfrage wieder — die Aktion ist nicht folgenreich', async () => {
    const nutzer = userEvent.setup();
    firmaDoppel({ ...FIRMA, aktiv: false });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });

    await waehle(nutzer, 'Aktionen für Beispiel GmbH', 'Wieder aktivieren');

    expect(await within(kopfkarte()).findByText('Aktiv')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('haelt alle Wege auch bei stillgelegter Firma offen (Kriterium 14)', async () => {
    firmaDoppel({ ...FIRMA, aktiv: false });

    renderSeite();

    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    expect(within(kopfkarte()).getByText('Stillgelegt')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Bearbeiten' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Neuer Ansprechpartner' })).toBeEnabled();
    expect(screen.getByTestId('innenkarten-raster')).toBeInTheDocument();
    // Die eine Ausnahme: An eine stillgelegte Firma geht kein neues Angebot.
    expect(screen.queryByRole('link', { name: 'Angebot anlegen' })).not.toBeInTheDocument();
  });

  it('meldet, wenn das Schalten nicht durchgeht', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      'GET /api/firmen/7': json(200, FIRMA),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
      'POST /api/firmen/7/stilllegen': leer(500),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    await waehle(nutzer, 'Aktionen für Beispiel GmbH', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');

    expect(await screen.findByRole('alert')).toHaveTextContent('nicht geändert');
  });
});

describe('FirmaPage — die Ansprechpartner als Innenkarten', () => {
  it('stellt sie als Kacheln im Raster, aktive vor stillgelegten', async () => {
    firmaDoppel();

    renderSeite();

    const raster = within(await screen.findByTestId('innenkarten-raster'));
    const namen = raster
      .getAllByRole('button', { name: /^Aktionen für / })
      .map((taste) => taste.getAttribute('aria-label'));
    expect(namen).toEqual(['Aktionen für Anna Berg', 'Aktionen für Clausen']);
    expect(raster.getByText('Anna Berg')).toBeInTheDocument();
    expect(raster.getByText('Einkauf')).toBeInTheDocument();
  });

  it('nennt den stillgelegten Ansprechpartner mit Chip in seiner Kachel', async () => {
    firmaDoppel();

    renderSeite();

    await screen.findByTestId('innenkarten-raster');
    const chips = screen.getAllByTestId('innenkarte-zustand');
    expect(chips).toHaveLength(1);
    expect(within(chips[0]).getByText('Stillgelegt')).toBeInTheDocument();
  });

  it('macht E-Mail und Rufnummer zu Wegen — und laesst stehen, was keiner ist', async () => {
    firmaDoppel();

    renderSeite();

    expect(await screen.findByRole('link', { name: 'anna.berg@beispiel.de' })).toHaveAttribute(
      'href',
      'mailto:anna.berg%40beispiel.de',
    );
    expect(screen.getByRole('link', { name: '+49 421 123456' })).toHaveAttribute(
      'href',
      'tel:+49421123456',
    );
    expect(screen.getByRole('link', { name: '0170 9876543' })).toHaveAttribute(
      'href',
      'tel:01709876543',
    );
    // Keine waehlbare Nummer — der Text bleibt, der Link entfaellt (telefonlink.ts).
    expect(screen.getByText('Durchwahl über die Zentrale')).toBeInTheDocument();
    expect(
      screen.queryByRole('link', { name: 'Durchwahl über die Zentrale' }),
    ).not.toBeInTheDocument();
  });

  it('laesst den Kontaktbereich weg, wo kein Weg hinterlegt ist — ohne leere Zeile', async () => {
    firmaDoppel({
      ...FIRMA,
      ansprechpartner: [
        { ...ANNA, email: null, telefonFestnetz: null, telefonMobil: null },
      ],
    });

    renderSeite();

    // Im Raster, denn die Wahl des Ansprechpartners im Verlauf nennt Anna ebenfalls.
    const raster = within(await screen.findByTestId('innenkarten-raster'));
    expect(raster.getByText('Anna Berg')).toBeInTheDocument();
    expect(screen.queryByTestId('innenkarte-kontakt')).not.toBeInTheDocument();
  });

  it('fuehrt die Hinzufuegen-Kachel auf die Maske', async () => {
    firmaDoppel();

    renderSeite();

    const raster = within(await screen.findByTestId('innenkarten-raster'));
    expect(raster.getByRole('link', { name: 'Ansprechpartner hinzufügen' })).toHaveAttribute(
      'href',
      '/firmen/7/ansprechpartner/neu',
    );
  });

  it('sagt es, wo noch kein Ansprechpartner angelegt ist — und laesst die Kachel stehen', async () => {
    firmaDoppel({ ...FIRMA, ansprechpartner: [] });

    renderSeite();

    expect(await screen.findByRole('status')).toHaveTextContent(
      'Noch kein Ansprechpartner angelegt',
    );
    expect(
      screen.getByRole('link', { name: 'Ansprechpartner hinzufügen' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Aktionen für Anna/ })).not.toBeInTheDocument();
  });
});

describe('FirmaPage — die Aktionen je Ansprechpartner (Kriterium 15)', () => {
  it('fuehrt „Bearbeiten" aus dem Menue auf die Maske des Ansprechpartners', async () => {
    const nutzer = userEvent.setup();
    firmaDoppel();

    renderSeite();
    await screen.findByTestId('innenkarten-raster');

    await waehle(nutzer, 'Aktionen für Anna Berg', 'Bearbeiten');

    expect(await screen.findByText('Partner-Maske')).toBeInTheDocument();
    expect(adresse()).toBe('/firmen/7/ansprechpartner/11/bearbeiten');
  });

  it('fragt vor dem Stilllegen einer Kachel nach und schaltet erst danach', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = firmaDoppel({ ...FIRMA, ansprechpartner: [ANNA] });

    renderSeite();
    await screen.findByTestId('innenkarten-raster');
    expect(screen.queryByTestId('innenkarte-zustand')).not.toBeInTheDocument();

    await waehle(nutzer, 'Aktionen für Anna Berg', 'Stilllegen');
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveAccessibleName('Stilllegen: Anna Berg');
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stilllegen' }));

    expect(await screen.findByTestId('innenkarte-zustand')).toBeInTheDocument();
    expect(
      fetchMock.mock.calls.filter(([weg]) => weg === '/api/firmen/7/ansprechpartner/11/stilllegen'),
    ).toHaveLength(1);

    await waehle(nutzer, 'Aktionen für Anna Berg', 'Wieder aktivieren');

    await vi.waitFor(() => {
      expect(screen.queryByTestId('innenkarte-zustand')).not.toBeInTheDocument();
    });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('meldet, wenn das Schalten einer Kachel nicht durchgeht', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      'GET /api/firmen/7': json(200, { ...FIRMA, ansprechpartner: [ANNA] }),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
      'POST /api/firmen/7/ansprechpartner/11/stilllegen': leer(500),
    });

    renderSeite();
    await screen.findByTestId('innenkarten-raster');
    await waehle(nutzer, 'Aktionen für Anna Berg', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Der Stand des Ansprechpartners wurde nicht geändert',
    );
  });
});

describe('FirmaPage — die Angebote der Firma (Kriterium 7)', () => {
  it('zeigt sie in der Reihenfolge der Antwort und fuehrt auf das Angebot', async () => {
    firmaDoppel();

    renderSeite();

    const tafel = within(await screen.findByRole('table', { name: 'Angebote' }));
    const wege = tafel.getAllByRole('link');
    expect(wege.map((weg) => weg.textContent)).toEqual(['Schulung Java', 'Neue Website']);
    expect(wege[0]).toHaveAttribute('href', '/angebote/32');
    expect(wege[1]).toHaveAttribute('href', '/angebote/31');
  });

  it('sagt es, wenn es kein Angebot gibt', async () => {
    firmaDoppel({ ...FIRMA, ansprechpartner: [ANNA] }, []);

    renderSeite();

    expect(await screen.findByRole('status')).toHaveTextContent('Noch kein Angebot');
    expect(screen.queryByRole('table', { name: 'Angebote' })).not.toBeInTheDocument();
  });

  it('zeigt den Ladehinweis, solange der zweite Leseweg noch laeuft', async () => {
    // Ohne Platzhalter-Funktion: Ein nie gerufener Vorbelegungswert waere ungetesteter Code.
    let liefere!: (antwort: Response) => void;
    const spaeter = new Promise<Response>((aufloesen) => {
      liefere = aufloesen;
    });
    fetchNachPfad({
      'GET /api/firmen/7': json(200, FIRMA),
      'GET /api/firmen/7/angebote': () => spaeter,
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
    });

    renderSeite();

    // Die Firma ist da, die Angebote noch nicht — die Karte sagt es, statt leer zu bleiben.
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    expect(screen.getByText('Angebote werden geladen …')).toBeInTheDocument();

    liefere(json(200, { angebote: ANGEBOTE })());

    expect(await screen.findByRole('table', { name: 'Angebote' })).toBeInTheDocument();
  });

  it('meldet den Ausfall des zweiten Lesewegs, laesst die Angaben der Firma aber stehen', async () => {
    fetchNachPfad({
      'GET /api/firmen/7': json(200, FIRMA),
      'GET /api/firmen/7/angebote': leer(500),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
    });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Angebote sind gerade nicht zu erreichen',
    );
    expect(screen.getByRole('heading', { level: 1, name: 'Beispiel GmbH' })).toBeInTheDocument();
    expect(within(kopfkarte()).getByText(/Hauptstraße 1/)).toBeInTheDocument();
    expect(screen.getByTestId('innenkarten-raster')).toBeInTheDocument();
  });

  it('fragt die Angebote nicht ab, wo die Kennung keine ist', async () => {
    const fetchMock = fetchNachPfad({});

    renderSeite('/firmen/keine-zahl');

    await screen.findByRole('alert');
    expect(fetchMock).not.toHaveBeenCalled();
  });
});

describe('FirmaPage — der Verlauf der Firma (Plan #527, E19; Kriterium 1 von #500)', () => {
  it('stellt die Karte „Verlauf" als letzte Karte unter die Angebote', async () => {
    firmaDoppel();

    renderSeite();
    await screen.findByRole('table', { name: 'Angebote' });

    // Der Satz steht nur, wenn der Verlaufsweg geantwortet hat.
    expect(await screen.findByText('Noch nichts festgehalten.')).toBeInTheDocument();
    expect(
      screen.getAllByRole('heading', { level: 2 }).map((kopf) => kopf.textContent),
    ).toEqual(['Wiedervorlage', 'Ansprechpartner', 'Stammdaten', 'Angebote', 'Verlauf']);
  });

  it('laesst Kopfkarte, Ansprechpartner und Angebote stehen, wenn der Verlauf ausfaellt', async () => {
    fetchNachPfad({
      'GET /api/firmen/7': json(200, FIRMA),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: leer(503),
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
    });

    renderSeite();

    // Nur die Karte „Verlauf" meldet — genau eine Meldung auf der Seite.
    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent(
      'Der Verlauf ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
    );
    expect(screen.getAllByRole('alert')).toHaveLength(1);
    expect(screen.getByRole('heading', { level: 1, name: 'Beispiel GmbH' })).toBeInTheDocument();
    expect(within(kopfkarte()).getByText(/Hauptstraße 1/)).toBeInTheDocument();
    expect(screen.getByTestId('innenkarten-raster')).toBeInTheDocument();
    expect(await screen.findByRole('table', { name: 'Angebote' })).toBeInTheDocument();
  });
});

describe('FirmaPage — je Rolle (Kriterium 10 von #409, Plan #414, A10)', () => {
  it('zeigt ReadOnly Firma, Ansprechpartner und Angebote ohne eine Taste, die etwas aendert', async () => {
    alsRolle('READ_ONLY');
    firmaDoppel({ ...FIRMA, ansprechpartner: [ANNA, { ...BRUNO, aktiv: false }] });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });

    expect(screen.getByText('Anna Berg')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'anna.berg@beispiel.de' })).toBeInTheDocument();
    expect(await screen.findByText('Schulung Java')).toBeInTheDocument();
    for (const name of ['Bearbeiten', 'Neuer Ansprechpartner', 'Angebot anlegen']) {
      expect(screen.queryByRole('link', { name })).not.toBeInTheDocument();
    }
    expect(screen.queryByRole('link', { name: /Ansprechpartner hinzufügen/ })).not.toBeInTheDocument();
    // Kein ⋯-Menue — weder an der Firma noch an einem Ansprechpartner: Es traegt nur Aenderungen.
    expect(screen.queryByRole('button', { name: /^Aktionen für/ })).not.toBeInTheDocument();
  });

  it('zeigt einem Employee die Aktionen, denn er darf fachlich schreiben', async () => {
    alsRolle('EMPLOYEE');
    firmaDoppel({ ...FIRMA, ansprechpartner: [ANNA] });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });

    for (const name of ['Bearbeiten', 'Neuer Ansprechpartner', 'Angebot anlegen']) {
      expect(within(kopfkarte()).getByRole('link', { name })).toBeInTheDocument();
    }
    expect(screen.getByRole('link', { name: /Ansprechpartner hinzufügen/ })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Aktionen für Beispiel GmbH' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Aktionen für Anna Berg' })).toBeInTheDocument();
  });
});

describe('FirmaPage — der Pfad im Kopf (E6)', () => {
  it('meldet „Firmen" als Weg und den Namen der Firma als Endstufe', async () => {
    fetchNachPfad({
      'GET /api/firmen/7': json(200, FIRMA),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
    });

    renderMitKopf();

    const pfad = within(await screen.findByRole('navigation', { name: 'Pfad' }));
    expect(pfad.getByRole('link', { name: 'Firmen' })).toHaveAttribute('href', '/firmen');
    expect(await pfad.findByText('Beispiel GmbH')).toHaveAttribute('aria-current', 'page');
  });

  it('nennt die Endstufe „Firma", solange die Firma noch nicht gelesen ist', async () => {
    fetchNachPfad({ 'GET /api/firmen/7': leer(503), 'GET /api/firmen/7/angebote': leer(503) });

    renderMitKopf();

    const pfad = within(await screen.findByRole('navigation', { name: 'Pfad' }));
    expect(pfad.getByText('Firma')).toHaveAttribute('aria-current', 'page');
  });
});

describe('FirmaPage — unsinnige Kennung, unbekannte Firma, Ausfall', () => {
  it('faengt eine nicht numerische Kennung ab, bevor sie an die Schnittstelle geht', async () => {
    const fetchMock = fetchNachPfad({});

    renderSeite('/firmen/keine-zahl');

    expect(await screen.findByRole('alert')).toHaveTextContent('gibt es nicht');
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('meldet eine unbekannte Firma', async () => {
    fetchNachPfad({ 'GET /api/firmen/7': leer(404) });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent('gibt es nicht');
  });

  it('meldet den Ausfall der Schnittstelle', async () => {
    fetchNachPfad({ 'GET /api/firmen/7': leer(500) });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent('nicht zu erreichen');
  });
});

describe('FirmaPage — die Karte „Wiedervorlage" (Issue #576)', () => {
  it('Karte „Wiedervorlage" steht vor der Kopfkarte', async () => {
    firmaDoppel();

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });

    // Ohne Wiedervorlage sagt die Karte, dass nichts vorgemerkt ist, und bietet das Setzen an.
    expect(await screen.findByText('Nichts vorgemerkt.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Wiedervorlage setzen' })).toBeInTheDocument();
    const karte = screen.getByRole('heading', { level: 2, name: 'Wiedervorlage' });
    expect(
      karte.compareDocumentPosition(kopfkarte()) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    // Die Seite behaelt genau eine Ueberschrift der Ebene 1.
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
  });

  it('zeigt die Wiedervorlage auch an der stillgelegten Firma', async () => {
    fetchNachPfad({
      'GET /api/firmen/7': json(200, { ...FIRMA, aktiv: false }),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: json(200, {
        wiedervorlage: {
          datum: '2027-01-15',
          notiz: 'Wegen Folgeauftrag anrufen',
          gespeichertVon: 'Anna Berg',
          version: 0,
        },
      }),
    });

    renderSeite();

    expect(await screen.findByText('Wegen Folgeauftrag anrufen')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Erledigt' })).toBeInTheDocument();
  });

  it('laesst Kopfkarte und Ansprechpartner stehen, wenn der Weg der Wiedervorlage ausfaellt', async () => {
    fetchNachPfad({
      'GET /api/firmen/7': json(200, FIRMA),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: leer(503),
    });

    renderSeite();

    expect(
      await screen.findByText(
        'Die Wiedervorlage ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Beispiel GmbH' })).toBeInTheDocument();
    expect(screen.getByTestId('innenkarten-raster')).toBeInTheDocument();
  });
});

describe('FirmaPage — Kopf und Tastatur', () => {
  it('laesst den Kopf des Rahmens ohne Aktion — die Hauptaktion steht in der Kopfkarte', async () => {
    fensterbreite(1440);
    fetchNachPfad({
      'GET /api/auth/me': json(200, KONTO),
      'GET /api/instance': json(200, { version: '0.1.3' }),
      'GET /api/firmen/7': json(200, FIRMA),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
    });

    renderMitTheme(
      <MemoryRouter initialEntries={['/firmen/7']}>
        <AuthProvider>
          <AppShell>
            <Routes>
              <Route path="/firmen/:id" element={<FirmaPage />} />
            </Routes>
          </AppShell>
        </AuthProvider>
      </MemoryRouter>,
    );

    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    const kopf = within(screen.getByRole('banner'));
    expect(kopf.queryByRole('link', { name: 'Angebot anlegen' })).not.toBeInTheDocument();
    expect(within(kopfkarte()).getByRole('link', { name: 'Angebot anlegen' })).toBeInTheDocument();
  });

  it('fuehrt mit dem Tabulator ueber die Wiedervorlage, die Aktionen der Kopfkarte und die Kacheln', async () => {
    const nutzer = userEvent.setup();
    firmaDoppel({ ...FIRMA, ansprechpartner: [ANNA] });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });

    // Die Karte „Wiedervorlage" ist die erste Karte der Seite (Plan #568, E17) — ihre Taste zuerst.
    const reihe = [
      await screen.findByRole('button', { name: 'Wiedervorlage setzen' }),
      screen.getByRole('link', { name: 'Bearbeiten' }),
      screen.getByRole('link', { name: 'Neuer Ansprechpartner' }),
      screen.getByRole('link', { name: 'Angebot anlegen' }),
      screen.getByRole('button', { name: 'Aktionen für Beispiel GmbH' }),
      screen.getByRole('link', { name: 'anna.berg@beispiel.de' }),
      screen.getByRole('link', { name: '+49 421 123456' }),
      screen.getByRole('button', { name: 'Aktionen für Anna Berg' }),
      screen.getByRole('link', { name: 'Ansprechpartner hinzufügen' }),
    ];
    for (const element of reihe) {
      await nutzer.tab();
      expect(element).toHaveFocus();
    }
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
function vorgelegteStaende(fetchMock: ReturnType<typeof fetchNachPfad>, pfad: string) {
  return fetchMock.mock.calls
    .filter(([ziel, init]) => ziel === pfad && init?.method === 'POST')
    .map(([, init]) => (init?.headers as Record<string, string> | undefined)?.['If-Match']);
}

describe('FirmaPage — gleichzeitig arbeiten (#411, Kriterium 4; Plan #415, E18)', () => {
  it('legt beim Umschalten der Firma ihren gezeigten Stand vor und uebernimmt den neuen', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = firmaDoppel();

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    await waehle(nutzer, 'Aktionen für Beispiel GmbH', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');
    await within(kopfkarte()).findByText('Stillgelegt');
    await waehle(nutzer, 'Aktionen für Beispiel GmbH', 'Wieder aktivieren');
    await within(kopfkarte()).findByText('Aktiv');

    expect(vorgelegteStaende(fetchMock, '/api/firmen/7/stilllegen')).toEqual(['"3"']);
    // Die Antwort des Stilllegens trug Stand 4 — und den legt das Wiederaktivieren vor.
    expect(vorgelegteStaende(fetchMock, '/api/firmen/7/aktivieren')).toEqual(['"4"']);
  });

  it('legt beim Umschalten eines Ansprechpartners dessen Stand vor', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = firmaDoppel({ ...FIRMA, ansprechpartner: [ANNA] });

    renderSeite();
    await screen.findByTestId('innenkarten-raster');
    await waehle(nutzer, 'Aktionen für Anna Berg', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');
    await screen.findByTestId('innenkarte-zustand');

    expect(vorgelegteStaende(fetchMock, '/api/firmen/7/ansprechpartner/11/stilllegen')).toEqual([
      '"2"',
    ]);
  });

  it('Szenario: abgewiesenes Stilllegen der Firma — Meldung statt Ausfall, Neu laden holt den Stand', async () => {
    const nutzer = userEvent.setup();
    const annasStand: Firma = { ...FIRMA, name: 'Beispiel AG', version: 4 };
    const fetchMock = fetchNachPfad({
      'GET /api/firmen/7': nacheinander(json(200, FIRMA), json(200, annasStand)),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
      'POST /api/firmen/7/stilllegen': nacheinander(
        abweisung('Anna'),
        json(200, { ...annasStand, aktiv: false, version: 5 }),
      ),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    await waehle(nutzer, 'Aktionen für Beispiel GmbH', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');

    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent('Nicht ausgeführt');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(meldung).not.toHaveTextContent('nicht geändert');
    expect(within(kopfkarte()).getByText('Aktiv')).toBeInTheDocument();

    await nutzer.click(within(meldung).getByRole('button', { name: 'Neu laden' }));

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Beispiel AG' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    // Auf dem neuen Stand geht das Stilllegen durch.
    await waehle(nutzer, 'Aktionen für Beispiel AG', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');
    await within(kopfkarte()).findByText('Stillgelegt');
    expect(vorgelegteStaende(fetchMock, '/api/firmen/7/stilllegen')).toEqual(['"3"', '"4"']);
  });

  it('zeigt die Meldung auch, wenn das Umschalten eines Ansprechpartners abgewiesen wird', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      'GET /api/firmen/7': json(200, { ...FIRMA, ansprechpartner: [ANNA] }),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
      'POST /api/firmen/7/ansprechpartner/11/stilllegen': abweisung('Bernd'),
    });

    renderSeite();
    await screen.findByTestId('innenkarten-raster');
    await waehle(nutzer, 'Aktionen für Anna Berg', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');

    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent('Bernd hat diesen Eintrag inzwischen geändert (10:42).');
    expect(meldung).not.toHaveTextContent('Der Stand des Ansprechpartners wurde nicht geändert');
  });

  it('meldet einen Ausfall beim Neu laden und laesst die Konfliktmeldung stehen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      'GET /api/firmen/7': nacheinander(json(200, FIRMA), leer(503)),
      'GET /api/firmen/7/angebote': json(200, { angebote: ANGEBOTE }),
      [VERLAUF]: LEERER_VERLAUF,
      [WIEDERVORLAGE]: KEINE_WIEDERVORLAGE,
      'POST /api/firmen/7/stilllegen': abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Beispiel GmbH' });
    await waehle(nutzer, 'Aktionen für Beispiel GmbH', 'Stilllegen');
    await bestaetige(nutzer, 'Stilllegen');
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    expect(
      await screen.findByText(
        'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
  });
});
