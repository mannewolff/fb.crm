import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import Zahlungserinnerungen from './Zahlungserinnerungen';
import type { Zahlungserinnerung } from '../api/zahlungserinnerungen';
import { fetchNachPfad } from '../test/fetchNachPfad';
import { renderMitTheme } from '../test/render';

/**
 * Die Karte „Zahlungserinnerungen" (Plan #597, E12; #511, Kriterien 2, 8, 9, 11, 14).
 *
 * Die Zeitpunkte stehen in UTC; die Tests laufen in `Europe/Berlin` (vite.config.ts), im November
 * also eine Stunde spaeter.
 */

const URL_WERT = 'blob:fbcrm/erinnerung';

const AELTER: Zahlungserinnerung = {
  id: 2,
  erstelltAm: '2026-11-18T09:15:00Z',
  datum: '2026-11-18',
  dateiname: 'Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf',
};

const NEUER: Zahlungserinnerung = {
  id: 5,
  erstelltAm: '2026-11-25T14:40:00Z',
  datum: '2026-11-25',
  dateiname: 'Zahlungserinnerung-RE-2026-0042-2026-11-25.pdf',
};

const AELTER_WORT = '18.11.2026, 10:15';
const NEUER_WORT = '25.11.2026, 15:40';

function objektUrlDoppel() {
  const erzeuge = vi.fn<(objekt: Blob) => string>(() => URL_WERT);
  const gebeFrei = vi.fn<(url: string) => void>();
  Object.defineProperty(URL, 'createObjectURL', { value: erzeuge, configurable: true });
  Object.defineProperty(URL, 'revokeObjectURL', { value: gebeFrei, configurable: true });
  return { erzeuge, gebeFrei };
}

let objektUrl: ReturnType<typeof objektUrlDoppel>;

function renderKarte(erinnerungen: readonly Zahlungserinnerung[]) {
  const utils = renderMitTheme(<Zahlungserinnerungen rechnungId={7} erinnerungen={erinnerungen} />);
  return { ...utils, nutzer: userEvent.setup() };
}

function zeilen() {
  return screen.getAllByTestId('zahlungserinnerung');
}

beforeEach(() => {
  objektUrl = objektUrlDoppel();
});

afterEach(() => {
  vi.restoreAllMocks();
});

afterAll(() => {
  Reflect.deleteProperty(URL, 'createObjectURL');
  Reflect.deleteProperty(URL, 'revokeObjectURL');
});

describe('Zahlungserinnerungen — die Karte', () => {
  it('gibt es ohne Eintrag nicht', () => {
    const { container } = renderKarte([]);

    expect(container).toBeEmptyDOMElement();
    expect(screen.queryByRole('heading', { name: 'Zahlungserinnerungen' })).not.toBeInTheDocument();
  });

  it('traegt den Titel und die Anzahl der Eintraege', () => {
    renderKarte([NEUER, AELTER]);

    expect(screen.getByRole('heading', { name: 'Zahlungserinnerungen' })).toBeInTheDocument();
    expect(screen.getByTestId('karte-anzahl')).toHaveTextContent('2');
  });

  it('zeigt je Eintrag Datum und Uhrzeit des Erzeugens', () => {
    renderKarte([AELTER]);

    expect(within(zeilen()[0]).getByText(AELTER_WORT)).toBeInTheDocument();
  });

  it('stellt die neueste zuoberst, auch wenn sie spaeter in der Liste steht', () => {
    renderKarte([AELTER, NEUER]);

    expect(zeilen()).toHaveLength(2);
    expect(zeilen()[0]).toHaveTextContent(NEUER_WORT);
    expect(zeilen()[1]).toHaveTextContent(AELTER_WORT);
  });

  it('bietet keine Taste zum Aendern oder Loeschen', () => {
    renderKarte([NEUER, AELTER]);

    expect(screen.queryByRole('button', { name: /löschen|ändern|aktionen/i })).not.toBeInTheDocument();
    // Je Eintrag genau eine Taste: „Ansehen".
    expect(screen.getAllByRole('button')).toHaveLength(2);
  });
});

describe('Zahlungserinnerungen — Herunterladen', () => {
  it('verweist auf den Dokumentweg mit dem Dateinamen', () => {
    renderKarte([NEUER]);

    const verweis = screen.getByRole('link', { name: `Herunterladen: Zahlungserinnerung vom ${NEUER_WORT}` });
    expect(verweis).toHaveAttribute('href', '/api/rechnungen/7/zahlungserinnerungen/5/dokument');
    expect(verweis).toHaveAttribute('download', NEUER.dateiname);
  });
});

describe('Zahlungserinnerungen — Ansehen', () => {
  it('oeffnet das Vorschaufenster mit dem PDF aus der Objekt-URL', async () => {
    fetchNachPfad({
      'GET /api/rechnungen/7/zahlungserinnerungen/2/dokument': () =>
        new Response('pdf', { status: 200, headers: { 'Content-Type': 'application/pdf' } }),
    });
    const { nutzer } = renderKarte([NEUER, AELTER]);

    await nutzer.click(
      screen.getByRole('button', { name: `Ansehen: Zahlungserinnerung vom ${AELTER_WORT}` }),
    );

    const fenster = await screen.findByRole('dialog');
    expect(fenster).toHaveAccessibleName(`Zahlungserinnerung vom ${AELTER_WORT}`);
    const rahmen = await within(fenster).findByTitle(`Zahlungserinnerung vom ${AELTER_WORT}`);
    expect(rahmen).toHaveAttribute('src', URL_WERT);
    expect(objektUrl.erzeuge.mock.calls[0][0].type).toBe('application/pdf');
    expect(within(fenster).getByRole('link', { name: 'Herunterladen' })).toHaveAttribute(
      'download',
      AELTER.dateiname,
    );
  });

  it('baut das Fenster beim Schliessen ab und gibt die Objekt-URL frei', async () => {
    fetchNachPfad({
      'GET /api/rechnungen/7/zahlungserinnerungen/5/dokument': () =>
        new Response('pdf', { status: 200, headers: { 'Content-Type': 'application/pdf' } }),
    });
    const { nutzer } = renderKarte([NEUER]);

    await nutzer.click(screen.getByRole('button', { name: `Ansehen: Zahlungserinnerung vom ${NEUER_WORT}` }));
    await screen.findByTitle(`Zahlungserinnerung vom ${NEUER_WORT}`);
    await nutzer.click(screen.getByRole('button', { name: 'Schließen' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(objektUrl.gebeFrei).toHaveBeenCalledWith(URL_WERT);
  });
});
