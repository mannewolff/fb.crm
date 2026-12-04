import { afterEach, describe, expect, it, vi } from 'vitest';

import {
  parseRechnungseinstellungen,
  rechnungseinstellungenLesen,
  rechnungseinstellungenPflegen,
} from './rechnungseinstellungen';
import { fetchNachPfad, json } from '../test/fetchNachPfad';

/** Die Antwort des Backends: der Steuersatz als Dezimalzahl. */
const ANTWORT = {
  nummerMuster: '{NNNN}-{JJJJ}',
  naechsteNummer: 3,
  steuersatz: 19.5,
  zahlungszielTage: 14,
  kleinunternehmer: false,
  version: 3,
};

/** Dieselben Einstellungen, wie die Oberflaeche sie sieht: der Steuersatz in Hundertstel-Prozent. */
const EINSTELLUNGEN = {
  nummerMuster: '{NNNN}-{JJJJ}',
  naechsteNummer: 3,
  steuersatzInHundertsteln: 1950,
  zahlungszielTage: 14,
  kleinunternehmer: false,
  version: 3,
};

afterEach(() => {
  vi.restoreAllMocks();
});

describe('parseRechnungseinstellungen', () => {
  it('verengt die Antwort und rechnet den Steuersatz in Hundertstel-Prozent', () => {
    expect(parseRechnungseinstellungen(ANTWORT)).toEqual(EINSTELLUNGEN);
  });

  it('liest den Schalter Kleinunternehmer (Plan #608, E1)', () => {
    expect(parseRechnungseinstellungen({ ...ANTWORT, kleinunternehmer: true })).toEqual({
      ...EINSTELLUNGEN,
      kleinunternehmer: true,
    });
  });

  it.each([
    ['kein Objekt', 42],
    ['null', null],
    ['steuersatz als Zeichenkette', { ...ANTWORT, steuersatz: '19.5' }],
    ['ohne steuersatz', { ...ANTWORT, steuersatz: undefined }],
    ['steuersatz mit drei Nachkommastellen', { ...ANTWORT, steuersatz: 19.555 }],
    ['ohne nummerMuster', { ...ANTWORT, nummerMuster: undefined }],
    ['nummerMuster als Zahl', { ...ANTWORT, nummerMuster: 7 }],
    ['ohne naechsteNummer', { ...ANTWORT, naechsteNummer: undefined }],
    ['naechsteNummer als Zeichenkette', { ...ANTWORT, naechsteNummer: '3' }],
    ['ohne zahlungszielTage', { ...ANTWORT, zahlungszielTage: undefined }],
    ['zahlungszielTage als Wahrheitswert', { ...ANTWORT, zahlungszielTage: false }],
    ['ohne version', { ...ANTWORT, version: undefined }],
    ['ohne kleinunternehmer', { ...ANTWORT, kleinunternehmer: undefined }],
    ['kleinunternehmer als Zeichenkette', { ...ANTWORT, kleinunternehmer: 'true' }],
  ])('weist eine Antwort mit %s ab', (_fall, wert) => {
    expect(() => parseRechnungseinstellungen(wert)).toThrow(TypeError);
  });
});

describe('rechnungseinstellungenLesen', () => {
  it('liest die Einstellungen mit GET', async () => {
    const fetchMock = fetchNachPfad({
      'GET /api/rechnung/einstellungen': json(200, ANTWORT),
    });

    await expect(rechnungseinstellungenLesen()).resolves.toEqual(EINSTELLUNGEN);

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnung/einstellungen',
      expect.objectContaining({ method: 'GET' }),
    );
  });
});

describe('rechnungseinstellungenPflegen', () => {
  it('schickt den eingeschalteten Schalter Kleinunternehmer mit', async () => {
    const fetchMock = fetchNachPfad({
      'PUT /api/rechnung/einstellungen': json(200, { ...ANTWORT, kleinunternehmer: true, version: 4 }),
    });

    await expect(
      rechnungseinstellungenPflegen(3, { ...EINSTELLUNGEN, kleinunternehmer: true }),
    ).resolves.toEqual({ ...EINSTELLUNGEN, kleinunternehmer: true, version: 4 });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnung/einstellungen',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({
          nummerMuster: '{NNNN}-{JJJJ}',
          naechsteNummer: 3,
          steuersatz: '19.50',
          zahlungszielTage: 14,
          kleinunternehmer: true,
        }),
      }),
    );
  });

  it('schickt den Steuersatz mit PUT als Dezimaltext mit Punkt und legt den Stand vor', async () => {
    const fetchMock = fetchNachPfad({
      'PUT /api/rechnung/einstellungen': json(200, { ...ANTWORT, version: 4 }),
    });

    // Die Antwort traegt den neuen Stand samt erhoehter Version (Plan #415, E2).
    await expect(rechnungseinstellungenPflegen(3, EINSTELLUNGEN)).resolves.toEqual({
      ...EINSTELLUNGEN,
      version: 4,
    });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnung/einstellungen',
      expect.objectContaining({
        method: 'PUT',
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
        body: JSON.stringify({
          nummerMuster: '{NNNN}-{JJJJ}',
          naechsteNummer: 3,
          steuersatz: '19.50',
          zahlungszielTage: 14,
          kleinunternehmer: false,
        }),
      }),
    );
  });
});
