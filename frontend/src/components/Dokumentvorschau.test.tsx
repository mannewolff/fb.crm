import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import Dokumentvorschau from './Dokumentvorschau';
import { fetchNachPfad, leer } from '../test/fetchNachPfad';
import { renderMitTheme } from '../test/render';

/**
 * Das Vorschaufenster fuer ein PDF (Plan #597, E12; Review-Fund 3, Runde 1).
 *
 * Wie in `AnlageVorschau.test.tsx` stellen die Proben `URL.createObjectURL` und
 * `URL.revokeObjectURL` selbst bereit: jsdom kennt beide nicht, und nur am Doppel ist zu sehen,
 * welche Art die Objekt-URL bekommt und ob sie wieder freigegeben wird.
 */

const PFAD = '/api/rechnungen/7/zahlungserinnerungen/3/dokument';
const TITEL = 'Zahlungserinnerung vom 18.11.2026';
const DATEINAME = 'Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf';
const URL_WERT = 'blob:fbcrm/dokument';

const LAEDT = 'Die Datei wird geladen …';
const AUSFALL = 'Die Datei ist gerade nicht zu erreichen. Bitte später erneut versuchen.';

/** Eine Antwort mit Bytes und der Art, die der Server nennt. */
function inhalt(art: string): () => Response {
  return () => new Response('inhalt', { status: 200, headers: { 'Content-Type': art } });
}

/** Eine Antwort, die erst auf Abruf eintrifft. */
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

function objektUrlDoppel() {
  const erzeuge = vi.fn<(objekt: Blob) => string>(() => URL_WERT);
  const gebeFrei = vi.fn<(url: string) => void>();
  Object.defineProperty(URL, 'createObjectURL', { value: erzeuge, configurable: true });
  Object.defineProperty(URL, 'revokeObjectURL', { value: gebeFrei, configurable: true });
  return { erzeuge, gebeFrei };
}

let objektUrl: ReturnType<typeof objektUrlDoppel>;

function renderVorschau() {
  const schliessen = vi.fn();
  const utils = renderMitTheme(
    <Dokumentvorschau pfad={PFAD} titel={TITEL} dateiname={DATEINAME} onSchliessen={schliessen} />,
  );
  return { ...utils, schliessen, nutzer: userEvent.setup() };
}

function ladeVerweis() {
  return screen.getByRole('link', { name: 'Herunterladen' });
}

beforeEach(() => {
  objektUrl = objektUrlDoppel();
});

afterEach(() => {
  vi.restoreAllMocks();
});

/** Erst am Ende der Datei: Das `cleanup` des Setups gibt beim Abbau die Objekt-URL frei. */
afterAll(() => {
  Reflect.deleteProperty(URL, 'createObjectURL');
  Reflect.deleteProperty(URL, 'revokeObjectURL');
});

describe('Dokumentvorschau — Laden', () => {
  it('traegt den Titel als Namen des Fensters', async () => {
    fetchNachPfad({ [`GET ${PFAD}`]: inhalt('application/pdf') });

    renderVorschau();

    expect(await screen.findByRole('dialog')).toHaveAccessibleName(TITEL);
    expect(screen.getByRole('heading', { name: TITEL })).toBeInTheDocument();
  });

  it('zeigt waehrend des Ladens einen Hinweis und laesst „Herunterladen" bedienbar', async () => {
    const langsam = angehalten(inhalt('application/pdf'));
    fetchNachPfad({ [`GET ${PFAD}`]: langsam.weg });

    renderVorschau();

    expect(await screen.findByText(LAEDT)).toBeInTheDocument();
    expect(ladeVerweis()).toBeInTheDocument();
    expect(objektUrl.erzeuge).not.toHaveBeenCalled();
  });

  it('zeigt das PDF in einem Rahmen aus der Objekt-URL', async () => {
    fetchNachPfad({ [`GET ${PFAD}`]: inhalt('application/pdf') });

    const { container } = renderVorschau();

    const rahmen = await screen.findByTitle(TITEL);
    expect(rahmen.tagName).toBe('IFRAME');
    expect(rahmen).toHaveAttribute('src', URL_WERT);
    // Der Dokumentweg mit seinen Sicherheits-Kopfzeilen wird nie eingebettet.
    expect(container.innerHTML).not.toContain(`src="${PFAD}"`);
  });

  it('setzt die Art fest auf application/pdf, auch wenn die Antwort eine andere nennt', async () => {
    fetchNachPfad({ [`GET ${PFAD}`]: inhalt('text/html') });

    renderVorschau();
    await screen.findByTitle(TITEL);

    expect(objektUrl.erzeuge.mock.calls[0][0].type).toBe('application/pdf');
  });
});

describe('Dokumentvorschau — Herunterladen', () => {
  it('verweist auf den Dokumentweg mit dem Dateinamen', async () => {
    fetchNachPfad({ [`GET ${PFAD}`]: inhalt('application/pdf') });

    renderVorschau();
    await screen.findByTitle(TITEL);

    expect(ladeVerweis()).toHaveAttribute('href', PFAD);
    expect(ladeVerweis()).toHaveAttribute('download', DATEINAME);
  });

  it('meldet den Ausfall und bietet „Herunterladen" weiter an', async () => {
    fetchNachPfad({ [`GET ${PFAD}`]: leer(503) });

    renderVorschau();

    expect(await screen.findByText(AUSFALL)).toBeInTheDocument();
    expect(ladeVerweis()).toHaveAttribute('href', PFAD);
    expect(screen.queryByTitle(TITEL)).not.toBeInTheDocument();
    expect(objektUrl.erzeuge).not.toHaveBeenCalled();
  });
});

describe('Dokumentvorschau — Schliessen und Freigabe', () => {
  it('schliesst mit der Schliessen-Taste', async () => {
    fetchNachPfad({ [`GET ${PFAD}`]: inhalt('application/pdf') });

    const { nutzer, schliessen } = renderVorschau();
    await screen.findByTitle(TITEL);
    await nutzer.click(screen.getByRole('button', { name: 'Schließen' }));

    expect(schliessen).toHaveBeenCalledTimes(1);
  });

  it('schliesst mit Escape', async () => {
    fetchNachPfad({ [`GET ${PFAD}`]: inhalt('application/pdf') });

    const { nutzer, schliessen } = renderVorschau();
    await screen.findByTitle(TITEL);
    await nutzer.keyboard('{Escape}');

    expect(schliessen).toHaveBeenCalledTimes(1);
  });

  it('gibt die Objekt-URL beim Abbau frei', async () => {
    fetchNachPfad({ [`GET ${PFAD}`]: inhalt('application/pdf') });

    const { unmount } = renderVorschau();
    await screen.findByTitle(TITEL);
    unmount();

    expect(objektUrl.gebeFrei).toHaveBeenCalledWith(URL_WERT);
  });

  it('legt keine Objekt-URL mehr an, wenn die Antwort nach dem Abbau kommt', async () => {
    const fehler = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const spaet = angehalten(inhalt('application/pdf'));
    fetchNachPfad({ [`GET ${PFAD}`]: spaet.weg });

    const { unmount } = renderVorschau();
    unmount();
    spaet.loesen();
    await new Promise((weiter) => {
      setTimeout(weiter, 10);
    });

    expect(objektUrl.erzeuge).not.toHaveBeenCalled();
    expect(objektUrl.gebeFrei).not.toHaveBeenCalled();
    expect(fehler).not.toHaveBeenCalled();
  });
});
