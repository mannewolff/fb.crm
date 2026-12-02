import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import type { FaelligeWiedervorlage } from '../api/wiedervorlagen';
import { heute } from '../lib/tag';
import { fetchNachPfad, json, leer } from '../test/fetchNachPfad';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';
import Wiedervorlagenkarte from './Wiedervorlagenkarte';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

/**
 * Die Karte „Wiedervorlagen" der Startseite (Plan #568, E8, E15, E18; fachliche Quelle #502,
 * Kriterien 6 bis 9, 11 und 13).
 *
 * Die Karte laedt selbst — jede Probe legt darum den Weg der faelligen Liste mit fest, und zwar mit
 * dem Tag, den {@link heute} beim Laden nennt. Der Testlauf sieht `Europe/Berlin` (`test.env.TZ` in
 * `vite.config.ts`).
 */

/** Der Weg der faelligen Liste fuer den genannten Tag. */
function wegBis(tag: string): string {
  return `/api/wiedervorlagen/faellig?bis=${tag}`;
}

/** Der Weg der faelligen Liste fuer den heutigen Tag des Testlaufs. */
function faellig(): string {
  return `GET ${wegBis(heute())}`;
}

const WEG_ANGEBOT = '/api/angebote/5/wiedervorlage';

const LAEDT = 'Die Wiedervorlagen werden geladen …';
const LEER = 'Heute ist nichts fällig.';
const AUSFALL = 'Die Wiedervorlagen sind gerade nicht zu erreichen. Bitte später erneut versuchen.';
const AUSFALL_ERLEDIGEN = 'Die Wiedervorlage wurde nicht erledigt. Bitte später erneut versuchen.';

/** Die Wiedervorlage an einer Firma von gestern, gesetzt von der Kollegin Anna Berg. */
const AN_FIRMA: FaelligeWiedervorlage = {
  datum: '2026-12-01',
  notiz: 'Wegen Folgeauftrag anrufen',
  gespeichertVon: 'Anna Berg',
  version: 2,
  traeger: { art: 'firma', id: 7, firmaName: 'Muster GmbH' },
};

/** Die Wiedervorlage an einem Angebot von vor zehn Tagen, gesetzt von Ben Krause. */
const AN_ANGEBOT: FaelligeWiedervorlage = {
  datum: '2026-11-22',
  notiz: 'Angebot nachfassen',
  gespeichertVon: 'Ben Krause',
  version: 3,
  traeger: {
    art: 'angebot',
    id: 5,
    titel: 'Website-Relaunch',
    angebotDatum: '2026-10-15',
    firmaName: 'IT Bildungshaus',
    intern: false,
  },
};

const BENENNUNG_ANGEBOT = 'Website-Relaunch · IT Bildungshaus';

/** Heute um die genannte Uhrzeit in der Ortszeit. */
function heuteUm(stunde: number, minute: number): string {
  const zeitpunkt = new Date();
  zeitpunkt.setHours(stunde, minute, 0, 0);
  return zeitpunkt.toISOString();
}

/** Die Abweisung des Servers, wie `GlobalExceptionHandler` sie schreibt (Plan #568, E6). */
function abweisung(von: string): () => Response {
  return json(409, {
    title: 'Conflict',
    status: 409,
    detail: 'Dieser Eintrag wurde inzwischen geändert.',
    konflikt: {
      art: 'veraltet',
      geaendertVon: von,
      geaendertAm: heuteUm(10, 42),
      eigenesFenster: false,
    },
  });
}

/** Die Antwort der faelligen Liste. */
function liste(...wiedervorlagen: readonly FaelligeWiedervorlage[]): () => Response {
  return json(200, { wiedervorlagen });
}

function renderKarte() {
  return renderMitTheme(
    <MemoryRouter>
      <Wiedervorlagenkarte />
    </MemoryRouter>,
  );
}

/** Die Zeilen der Karte, in ihrer Reihenfolge. */
function zeilen(): HTMLElement[] {
  return within(screen.getByRole('list', { name: 'Wiedervorlagen' })).getAllByRole('listitem');
}

/** Wie oft die Karte nach der faelligen Liste gefragt hat. */
function listenAbrufe(aufruf: ReturnType<typeof fetchNachPfad>): number {
  return aufruf.mock.calls
    .map(([ziel]) => ziel)
    .filter((ziel) => typeof ziel === 'string' && ziel.startsWith('/api/wiedervorlagen/faellig'))
    .length;
}

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('Wiedervorlagenkarte', () => {
  it('Szenario: Die Wiedervorlage wird fällig', async () => {
    fetchNachPfad({ [faellig()]: liste(AN_FIRMA) });

    renderKarte();

    const weg = await screen.findByRole('link', { name: /Muster GmbH/u });
    expect(weg).toHaveAttribute('href', '/firmen/7');
    expect(weg).toHaveTextContent('01.12.2026');
    expect(weg).toHaveTextContent('Muster GmbH');
    expect(weg).toHaveTextContent('Wegen Folgeauftrag anrufen');
    expect(weg).toHaveTextContent('Anna Berg');
  });

  it('Szenario: Erledigen von der Startseite aus', async () => {
    const nutzer = userEvent.setup();
    const aufruf = fetchNachPfad({
      [faellig()]: liste(AN_ANGEBOT, AN_FIRMA),
      [`DELETE ${WEG_ANGEBOT}`]: leer(204),
    });

    renderKarte();
    await nutzer.click(
      await screen.findByRole('button', { name: `Erledigt: ${BENENNUNG_ANGEBOT}` }),
    );

    await waitFor(() => {
      expect(zeilen()).toHaveLength(1);
    });
    expect(zeilen()[0]).toHaveTextContent('Muster GmbH');
    expect(screen.queryByText(BENENNUNG_ANGEBOT)).not.toBeInTheDocument();
    expect(aufruf).toHaveBeenCalledWith(
      WEG_ANGEBOT,
      expect.objectContaining({
        method: 'DELETE',
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
    // Ohne Neuladen: Die Liste wurde genau einmal gelesen.
    expect(listenAbrufe(aufruf)).toBe(1);
  });

  it('Szenario: ReadOnly sieht nur', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [faellig()]: liste(AN_ANGEBOT) });

    renderKarte();

    expect(await screen.findByRole('link', { name: /Website-Relaunch/u })).toHaveAttribute(
      'href',
      '/angebote/5',
    );
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('Szenario: Erledigen, nachdem eine Kollegin verschoben hat', async () => {
    const nutzer = userEvent.setup();
    let stand: readonly FaelligeWiedervorlage[] = [AN_ANGEBOT];
    fetchNachPfad({
      [faellig()]: () => json(200, { wiedervorlagen: stand })(),
      [`DELETE ${WEG_ANGEBOT}`]: abweisung('Anna Berg'),
    });

    renderKarte();
    await screen.findByRole('link', { name: /Website-Relaunch/u });
    // Die Kollegin verschiebt das Datum in die Zukunft — fuer heute ist danach nichts mehr faellig.
    stand = [];
    await nutzer.click(screen.getByRole('button', { name: `Erledigt: ${BENENNUNG_ANGEBOT}` }));

    expect(
      await screen.findByText('Anna Berg hat diesen Eintrag inzwischen geändert (10:42).'),
    ).toBeInTheDocument();
    // Die Abweisung entfernt nichts: Die Zeile steht weiter, bis neu geladen ist.
    expect(zeilen()).toHaveLength(1);
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));

    expect(await screen.findByText(LEER)).toBeInTheDocument();
    expect(screen.queryByText(/hat diesen Eintrag inzwischen geändert/u)).not.toBeInTheDocument();
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });

  it('fragt mit dem heutigen Tag der Ortszeit und laedt mit dem dann aktuellen neu', async () => {
    // 00:30 in Berlin am 3. Dezember ist in UTC noch der 2. — gefragt wird nach dem 3.
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-02T23:30:00Z'));
    const nutzer = userEvent.setup();
    const aufruf = fetchNachPfad({
      [`GET ${wegBis('2026-12-03')}`]: liste(AN_ANGEBOT),
      [`GET ${wegBis('2026-12-04')}`]: liste(),
      [`DELETE ${WEG_ANGEBOT}`]: abweisung('Anna Berg'),
    });

    renderKarte();
    await nutzer.click(
      await screen.findByRole('button', { name: `Erledigt: ${BENENNUNG_ANGEBOT}` }),
    );
    await screen.findByRole('button', { name: 'Neu laden' });
    vi.setSystemTime(new Date('2026-12-03T23:30:00Z'));
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));

    expect(await screen.findByText(LEER)).toBeInTheDocument();
    expect(aufruf.mock.calls.map(([ziel]) => ziel)).toEqual([
      wegBis('2026-12-03'),
      WEG_ANGEBOT,
      wegBis('2026-12-04'),
    ]);
  });

  it('traegt den Titel „Wiedervorlagen" als Ueberschrift der zweiten Ebene', async () => {
    fetchNachPfad({ [faellig()]: liste() });

    renderKarte();

    expect(screen.getByRole('heading', { level: 2, name: 'Wiedervorlagen' })).toBeInTheDocument();
    expect(await screen.findByText(LEER)).toBeInTheDocument();
  });

  it('sagt waehrend des Ladens, dass die Wiedervorlagen geladen werden', () => {
    fetchNachPfad({ [faellig()]: liste() });

    renderKarte();

    expect(screen.getByText(LAEDT)).toBeInTheDocument();
  });

  it('sagt ohne Faelliges „Heute ist nichts fällig."', async () => {
    fetchNachPfad({ [faellig()]: liste() });

    renderKarte();

    expect(await screen.findByRole('status')).toHaveTextContent(LEER);
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
  });

  it('meldet ihren eigenen Ausfall', async () => {
    fetchNachPfad({ [faellig()]: leer(500) });

    renderKarte();

    expect(await screen.findByRole('alert')).toHaveTextContent(AUSFALL);
    expect(screen.queryByText(LAEDT)).not.toBeInTheDocument();
  });

  it('benennt Angebot, internes Angebot, Angebot ohne Titel und Firma (Kriterium 7)', async () => {
    const intern: FaelligeWiedervorlage = {
      ...AN_ANGEBOT,
      notiz: null,
      traeger: {
        art: 'angebot',
        id: 6,
        titel: 'Interne Schulung',
        angebotDatum: '2026-09-01',
        firmaName: null,
        intern: true,
      },
    };
    const ohneTitel: FaelligeWiedervorlage = {
      ...AN_ANGEBOT,
      traeger: {
        art: 'angebot',
        id: 8,
        titel: null,
        angebotDatum: '2026-03-04',
        firmaName: 'Altkunde AG',
        intern: false,
      },
    };
    fetchNachPfad({ [faellig()]: liste(AN_ANGEBOT, intern, ohneTitel, AN_FIRMA) });

    renderKarte();

    await screen.findByRole('list', { name: 'Wiedervorlagen' });
    const wege = zeilen().map((zeile) => within(zeile).getByRole('link'));
    expect(wege.map((weg) => weg.getAttribute('href'))).toEqual([
      '/angebote/5',
      '/angebote/6',
      '/angebote/8',
      '/firmen/7',
    ]);
    expect(within(wege[0]).getByTestId('wiedervorlage-benennung')).toHaveTextContent(
      BENENNUNG_ANGEBOT,
    );
    expect(within(wege[1]).getByTestId('wiedervorlage-benennung').textContent).toBe(
      'Interne Schulung',
    );
    expect(within(wege[2]).getByTestId('wiedervorlage-benennung')).toHaveTextContent(
      'Angebot vom 04.03.2026 · Altkunde AG',
    );
    expect(within(wege[3]).getByTestId('wiedervorlage-benennung').textContent).toBe('Muster GmbH');
    // Ohne Notiz steht keine leere Zeile.
    expect(within(wege[1]).queryByTestId('wiedervorlage-notiz')).not.toBeInTheDocument();
    expect(within(wege[0]).getByTestId('wiedervorlage-notiz')).toHaveTextContent(
      'Angebot nachfassen',
    );
  });

  it('legt „Erledigt" neben den Link und nennt die Benennung im Namen', async () => {
    fetchNachPfad({ [faellig()]: liste(AN_ANGEBOT, AN_FIRMA) });

    renderKarte();

    await screen.findByRole('list', { name: 'Wiedervorlagen' });
    for (const zeile of zeilen()) {
      const weg = within(zeile).getByRole('link');
      const taste = within(zeile).getByRole('button');
      expect(weg).not.toContainElement(taste);
      expect(taste).toHaveTextContent('Erledigt');
    }
    expect(
      within(zeilen()[1]).getByRole('button', { name: 'Erledigt: Muster GmbH' }),
    ).toBeInTheDocument();
  });

  it('erledigt eine Firma auf ihrem Weg und laesst die andere Zeile stehen', async () => {
    const nutzer = userEvent.setup();
    const aufruf = fetchNachPfad({
      [faellig()]: liste(AN_ANGEBOT, AN_FIRMA),
      'DELETE /api/firmen/7/wiedervorlage': leer(204),
    });

    renderKarte();
    await nutzer.click(await screen.findByRole('button', { name: 'Erledigt: Muster GmbH' }));

    await waitFor(() => {
      expect(zeilen()).toHaveLength(1);
    });
    expect(zeilen()[0]).toHaveTextContent('Website-Relaunch');
    expect(aufruf).toHaveBeenCalledWith(
      '/api/firmen/7/wiedervorlage',
      expect.objectContaining({ method: 'DELETE' }),
    );
  });

  it('sagt nach dem letzten Erledigen „Heute ist nichts fällig."', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [faellig()]: liste(AN_ANGEBOT),
      [`DELETE ${WEG_ANGEBOT}`]: leer(204),
    });

    renderKarte();
    await nutzer.click(
      await screen.findByRole('button', { name: `Erledigt: ${BENENNUNG_ANGEBOT}` }),
    );

    expect(await screen.findByText(LEER)).toBeInTheDocument();
  });

  it('meldet ein gescheitertes Erledigen und laesst die Zeile stehen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [faellig()]: liste(AN_ANGEBOT),
      [`DELETE ${WEG_ANGEBOT}`]: leer(500),
    });

    renderKarte();
    await nutzer.click(
      await screen.findByRole('button', { name: `Erledigt: ${BENENNUNG_ANGEBOT}` }),
    );

    expect(await screen.findByRole('alert')).toHaveTextContent(AUSFALL_ERLEDIGEN);
    expect(zeilen()).toHaveLength(1);
    expect(screen.queryByText('Nicht ausgeführt')).not.toBeInTheDocument();
  });

  it('sperrt die Tasten, solange das Erledigen laeuft', async () => {
    const nutzer = userEvent.setup();
    let liefere!: (wert: Response) => void;
    const spaeter = new Promise<Response>((aufloesen) => {
      liefere = aufloesen;
    });
    fetchNachPfad({
      [faellig()]: liste(AN_ANGEBOT, AN_FIRMA),
      [`DELETE ${WEG_ANGEBOT}`]: () => spaeter,
    });

    renderKarte();
    await nutzer.click(
      await screen.findByRole('button', { name: `Erledigt: ${BENENNUNG_ANGEBOT}` }),
    );

    expect(screen.getByRole('button', { name: 'Erledigt: Muster GmbH' })).toBeDisabled();
    liefere(leer(204)());
    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Erledigt: Muster GmbH' })).toBeEnabled();
    });
  });

  it('meldet den Ausfall, wenn „Neu laden" scheitert', async () => {
    const nutzer = userEvent.setup();
    let ausgefallen = false;
    fetchNachPfad({
      [faellig()]: () => (ausgefallen ? leer(500)() : liste(AN_ANGEBOT)()),
      [`DELETE ${WEG_ANGEBOT}`]: abweisung('Anna Berg'),
    });

    renderKarte();
    await nutzer.click(
      await screen.findByRole('button', { name: `Erledigt: ${BENENNUNG_ANGEBOT}` }),
    );
    await screen.findByText('Nicht ausgeführt');
    ausgefallen = true;
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(AUSFALL);
    expect(screen.queryByText('Nicht ausgeführt')).not.toBeInTheDocument();
  });

  it('schreibt nach dem Ausbau nichts mehr', async () => {
    let liefere!: (wert: Response) => void;
    const spaeter = new Promise<Response>((aufloesen) => {
      liefere = aufloesen;
    });
    const aufruf = fetchNachPfad({ [faellig()]: () => spaeter });
    const fehler = vi.spyOn(console, 'error');

    const { unmount } = renderKarte();
    unmount();
    liefere(liste(AN_ANGEBOT)());
    await waitFor(() => {
      expect(aufruf).toHaveBeenCalledTimes(1);
    });
    await Promise.resolve();

    expect(fehler).not.toHaveBeenCalled();
  });
});
