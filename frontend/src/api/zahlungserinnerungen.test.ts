import { afterEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from './client';
import {
  parseZahlungserinnerung,
  parseZahlungserinnerungen,
  zahlungserinnerungen,
  zahlungserinnerungErzeugen,
  zahlungserinnerungPfad,
} from './zahlungserinnerungen';
import { fetchNachPfad, json, problem } from '../test/fetchNachPfad';

/**
 * Die Wege zu den Zahlungserinnerungen einer Rechnung (Plan #597, E4, E12; #511, Kriterien 2, 8,
 * 9).
 */

const WEG = '/api/rechnungen/7/zahlungserinnerungen';

const EINTRAG = {
  id: 3,
  erstelltAm: '2026-11-18T09:15:00Z',
  datum: '2026-11-18',
  dateiname: 'Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf',
};

const SCHLUESSEL = '0b6c4e3a-2f1d-4d8e-9a51-6f0c2d7b8e19';

afterEach(() => {
  vi.restoreAllMocks();
});

describe('parseZahlungserinnerung', () => {
  it('verengt einen Eintrag', () => {
    expect(parseZahlungserinnerung(EINTRAG)).toEqual(EINTRAG);
  });

  it.each([
    ['kein Objekt', 42],
    ['null', null],
    ['id als Text', { ...EINTRAG, id: '3' }],
    ['ohne erstelltAm', { ...EINTRAG, erstelltAm: undefined }],
    ['erstelltAm als Zahl', { ...EINTRAG, erstelltAm: 1763457300 }],
    ['ohne datum', { ...EINTRAG, datum: null }],
    ['ohne dateiname', { ...EINTRAG, dateiname: undefined }],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseZahlungserinnerung(rumpf)).toThrow(TypeError);
  });
});

describe('parseZahlungserinnerungen', () => {
  it('verengt die Liste in ihrer Reihenfolge', () => {
    const aelter = { ...EINTRAG, id: 2, erstelltAm: '2026-11-17T08:00:00Z' };
    expect(parseZahlungserinnerungen([EINTRAG, aelter])).toEqual([EINTRAG, aelter]);
  });

  it('verengt die leere Liste', () => {
    expect(parseZahlungserinnerungen([])).toEqual([]);
  });

  it.each([
    ['kein Array', { erinnerungen: [] }],
    ['Eintrag ohne id', [{ ...EINTRAG, id: null }]],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseZahlungserinnerungen(rumpf)).toThrow(TypeError);
  });
});

describe('zahlungserinnerungen', () => {
  it('liest die Erinnerungen der Rechnung', async () => {
    fetchNachPfad({ [`GET ${WEG}`]: json(200, [EINTRAG]) });

    expect(await zahlungserinnerungen(7)).toEqual([EINTRAG]);
  });
});

describe('zahlungserinnerungErzeugen', () => {
  it('legt Stand und Schluessel als If-Match und Idempotency-Key vor', async () => {
    const fetchMock = fetchNachPfad({ [`POST ${WEG}`]: json(201, EINTRAG) });

    await zahlungserinnerungErzeugen(7, 4, SCHLUESSEL);

    expect(fetchMock.mock.calls[0][1]?.headers).toEqual({
      'If-Match': '"4"',
      'Idempotency-Key': SCHLUESSEL,
    });
    expect(fetchMock.mock.calls[0][1]?.body).toBeUndefined();
  });

  it('meldet bei 201 einen neuen Eintrag', async () => {
    fetchNachPfad({ [`POST ${WEG}`]: json(201, EINTRAG) });

    expect(await zahlungserinnerungErzeugen(7, 4, SCHLUESSEL)).toEqual({
      erinnerung: EINTRAG,
      neu: true,
    });
  });

  it('meldet bei 200 den schon abgelegten Eintrag als nicht neu', async () => {
    fetchNachPfad({ [`POST ${WEG}`]: json(200, EINTRAG) });

    expect(await zahlungserinnerungErzeugen(7, 4, SCHLUESSEL)).toEqual({
      erinnerung: EINTRAG,
      neu: false,
    });
  });

  it('reicht eine Abweisung als ApiError weiter', async () => {
    fetchNachPfad({
      [`POST ${WEG}`]: problem(422, 'Die Rechnung ist nicht überfällig.'),
    });

    await expect(zahlungserinnerungErzeugen(7, 4, SCHLUESSEL)).rejects.toBeInstanceOf(ApiError);
  });
});

describe('zahlungserinnerungPfad', () => {
  it('nennt den Dokumentweg der Erinnerung', () => {
    expect(zahlungserinnerungPfad(7, 3)).toBe(`${WEG}/3/dokument`);
  });
});
