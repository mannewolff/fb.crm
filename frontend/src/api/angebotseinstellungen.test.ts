import { afterEach, describe, expect, it, vi } from 'vitest';

import {
  angebotseinstellungenLesen,
  angebotseinstellungenPflegen,
  parseAngebotseinstellungen,
} from './angebotseinstellungen';
import { fetchNachPfad, json } from '../test/fetchNachPfad';

/** Die Antwort des Backends (`AngebotseinstellungenResponse`). */
const ANTWORT = {
  nummerMuster: 'AN-{JJJJ}-{NNNN}',
  naechsteNummer: 1,
  version: 0,
};

afterEach(() => {
  vi.restoreAllMocks();
});

describe('parseAngebotseinstellungen', () => {
  it('verengt die Antwort', () => {
    expect(parseAngebotseinstellungen(ANTWORT)).toEqual(ANTWORT);
  });

  it.each([
    ['kein Objekt', 42],
    ['null', null],
    ['ohne nummerMuster', { ...ANTWORT, nummerMuster: undefined }],
    ['nummerMuster als Zahl', { ...ANTWORT, nummerMuster: 7 }],
    ['ohne naechsteNummer', { ...ANTWORT, naechsteNummer: undefined }],
    ['naechsteNummer als Zeichenkette', { ...ANTWORT, naechsteNummer: '1' }],
    ['ohne version', { ...ANTWORT, version: undefined }],
    ['version als Zeichenkette', { ...ANTWORT, version: '0' }],
  ])('weist eine Antwort mit %s ab', (_fall, wert) => {
    expect(() => parseAngebotseinstellungen(wert)).toThrow(TypeError);
  });
});

describe('angebotseinstellungenLesen', () => {
  it('liest die Einstellungen mit GET unter /api/angebot/einstellungen', async () => {
    const fetchMock = fetchNachPfad({
      'GET /api/angebot/einstellungen': json(200, ANTWORT),
    });

    await expect(angebotseinstellungenLesen()).resolves.toEqual(ANTWORT);

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebot/einstellungen',
      expect.objectContaining({ method: 'GET' }),
    );
  });
});

describe('angebotseinstellungenPflegen', () => {
  it('schickt Muster und naechste Nummer mit PUT und legt den Stand als If-Match vor', async () => {
    const fetchMock = fetchNachPfad({
      'PUT /api/angebot/einstellungen': json(200, {
        nummerMuster: 'A{JJ}-{NNN}',
        naechsteNummer: 7,
        version: 2,
      }),
    });

    await expect(
      angebotseinstellungenPflegen(1, { nummerMuster: 'A{JJ}-{NNN}', naechsteNummer: 7 }),
    ).resolves.toEqual({ nummerMuster: 'A{JJ}-{NNN}', naechsteNummer: 7, version: 2 });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebot/einstellungen',
      expect.objectContaining({
        method: 'PUT',
        headers: expect.objectContaining({ 'If-Match': '"1"' }) as unknown,
        body: JSON.stringify({ nummerMuster: 'A{JJ}-{NNN}', naechsteNummer: 7 }),
      }),
    );
  });
});
