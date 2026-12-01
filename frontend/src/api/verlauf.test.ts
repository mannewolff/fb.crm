import { afterEach, describe, expect, it, vi } from 'vitest';

import {
  parseVerlauf,
  parseVerlaufseintrag,
  verlaufLesen,
  verlaufseintragAendern,
  verlaufseintragLoeschen,
  verlaufseintragSchreiben,
} from './verlauf';
import { alsJson, fetchNachPfad, json, leer } from '../test/fetchNachPfad';

/**
 * Die Wege zum Verlauf einer Firma (Plan #527, E7, E10): Parser, Pfad, Methode, `If-Match` und
 * Rumpf.
 */

const WEG = '/api/firmen/7/verlauf';

const EINTRAG = {
  id: 3,
  text: 'Am Telefon: Start erst im Januar',
  createdAt: '2026-11-20T09:15:00Z',
  verfasser: 'Anna Berg',
  ansprechpartner: { id: 11, name: 'Eva Adler', aktiv: true },
  version: 2,
};

const OHNE_PARTNER = { ...EINTRAG, id: 4, ansprechpartner: null };

afterEach(() => {
  vi.restoreAllMocks();
});

describe('parseVerlaufseintrag', () => {
  it('verengt einen Eintrag mit Ansprechpartner', () => {
    expect(parseVerlaufseintrag(EINTRAG)).toEqual(EINTRAG);
  });

  it('verengt einen Eintrag ohne Ansprechpartner', () => {
    expect(parseVerlaufseintrag(OHNE_PARTNER)).toEqual(OHNE_PARTNER);
  });

  it('verengt einen stillgelegten Ansprechpartner', () => {
    const stillgelegt = { ...EINTRAG, ansprechpartner: { id: 12, name: 'Alt', aktiv: false } };

    expect(parseVerlaufseintrag(stillgelegt)).toEqual(stillgelegt);
  });

  it.each([
    ['kein Objekt', 42],
    ['null', null],
    ['id als Text', { ...EINTRAG, id: '3' }],
    ['ohne Text', { ...EINTRAG, text: null }],
    ['createdAt als Zahl', { ...EINTRAG, createdAt: 17590000 }],
    ['ohne verfasser', { ...EINTRAG, verfasser: undefined }],
    ['ohne version', { ...EINTRAG, version: undefined }],
    ['version als Text', { ...EINTRAG, version: '2' }],
    ['ohne ansprechpartner', { ...EINTRAG, ansprechpartner: undefined }],
    ['ansprechpartner als Zahl', { ...EINTRAG, ansprechpartner: 11 }],
    ['ansprechpartner ohne id', { ...EINTRAG, ansprechpartner: { name: 'Eva Adler', aktiv: true } }],
    ['ansprechpartner ohne name', { ...EINTRAG, ansprechpartner: { id: 11, aktiv: true } }],
    ['ansprechpartner ohne aktiv', { ...EINTRAG, ansprechpartner: { id: 11, name: 'Eva Adler' } }],
    [
      'aktiv als Text',
      { ...EINTRAG, ansprechpartner: { id: 11, name: 'Eva Adler', aktiv: 'ja' } },
    ],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseVerlaufseintrag(rumpf)).toThrow(TypeError);
  });
});

describe('parseVerlauf', () => {
  it('verengt die Liste', () => {
    expect(parseVerlauf({ eintraege: [EINTRAG, OHNE_PARTNER] })).toEqual({
      eintraege: [EINTRAG, OHNE_PARTNER],
    });
  });

  it('verengt die leere Liste', () => {
    expect(parseVerlauf({ eintraege: [] })).toEqual({ eintraege: [] });
  });

  it.each([
    ['kein Objekt', 'x'],
    ['ohne eintraege', {}],
    ['eintraege ist kein Array', { eintraege: 3 }],
    ['Eintrag ohne id', { eintraege: [{ ...EINTRAG, id: null }] }],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseVerlauf(rumpf)).toThrow(TypeError);
  });
});

describe('verlaufLesen', () => {
  it('fragt den Verlauf der Firma ab', async () => {
    const abruf = fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [EINTRAG] }) });

    await expect(verlaufLesen(7)).resolves.toEqual({ eintraege: [EINTRAG] });
    expect(abruf).toHaveBeenCalledWith(WEG, expect.objectContaining({ method: 'GET' }));
  });
});

describe('verlaufseintragSchreiben', () => {
  it('schickt Text und Ansprechpartner und gibt den neuen Eintrag heraus', async () => {
    let gesendet: unknown = null;
    fetchNachPfad({
      [`POST ${WEG}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(201, EINTRAG)();
      },
    });

    await expect(
      verlaufseintragSchreiben(7, { text: EINTRAG.text, ansprechpartnerId: 11 }),
    ).resolves.toEqual(EINTRAG);
    expect(gesendet).toEqual({ text: EINTRAG.text, ansprechpartnerId: 11 });
  });

  it('schickt ohne Ansprechpartner null mit', async () => {
    let gesendet: unknown = null;
    fetchNachPfad({
      [`POST ${WEG}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(201, OHNE_PARTNER)();
      },
    });

    await verlaufseintragSchreiben(7, { text: 'Notiz', ansprechpartnerId: null });

    expect(gesendet).toEqual({ text: 'Notiz', ansprechpartnerId: null });
  });

  it('legt keinen Stand vor — ein neuer Eintrag ist nie geschuetzt', async () => {
    const abruf = fetchNachPfad({ [`POST ${WEG}`]: json(201, EINTRAG) });

    await verlaufseintragSchreiben(7, { text: 'Notiz', ansprechpartnerId: null });

    expect(abruf.mock.calls[0][1]?.headers).not.toHaveProperty('If-Match');
  });
});

describe('verlaufseintragAendern', () => {
  it('schickt Text und Ansprechpartner an den Eintrag und gibt ihn geaendert heraus', async () => {
    let gesendet: unknown = null;
    const geaendert = { ...EINTRAG, text: 'Neuer Text', ansprechpartner: null, version: 3 };
    fetchNachPfad({
      [`PUT ${WEG}/3`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, geaendert)();
      },
    });

    await expect(
      verlaufseintragAendern(7, 3, 2, { text: 'Neuer Text', ansprechpartnerId: null }),
    ).resolves.toEqual(geaendert);
    expect(gesendet).toEqual({ text: 'Neuer Text', ansprechpartnerId: null });
  });

  it('legt den Stand des Eintrags als If-Match vor (Plan #527, E10)', async () => {
    const abruf = fetchNachPfad({ [`PUT ${WEG}/3`]: json(200, EINTRAG) });

    await verlaufseintragAendern(7, 3, 2, { text: 'Neuer Text', ansprechpartnerId: 11 });

    expect(abruf).toHaveBeenCalledWith(
      `${WEG}/3`,
      expect.objectContaining({
        method: 'PUT',
        headers: expect.objectContaining({ 'If-Match': '"2"' }) as unknown,
      }),
    );
  });
});

describe('verlaufseintragLoeschen', () => {
  it('loescht den Eintrag ohne Rumpf auf seinem Stand', async () => {
    const abruf = fetchNachPfad({ [`DELETE ${WEG}/3`]: leer(204) });

    await expect(verlaufseintragLoeschen(7, 3, 2)).resolves.toBeUndefined();
    expect(abruf.mock.calls[0][1]?.body).toBeUndefined();
    expect(abruf).toHaveBeenCalledWith(
      `${WEG}/3`,
      expect.objectContaining({
        method: 'DELETE',
        headers: expect.objectContaining({ 'If-Match': '"2"' }) as unknown,
      }),
    );
  });
});
