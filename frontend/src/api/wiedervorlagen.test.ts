import { afterEach, describe, expect, it, vi } from 'vitest';

import {
  faelligeWiedervorlagen,
  parseFaelligeWiedervorlagen,
  parseWiedervorlage,
  parseWiedervorlageLesen,
  wiedervorlageAendern,
  wiedervorlageErledigen,
  wiedervorlageLesen,
  wiedervorlageSetzen,
} from './wiedervorlagen';
import type { Traeger } from './wiedervorlagen';
import { alsJson, fetchNachPfad, json, leer } from '../test/fetchNachPfad';

/**
 * Die Wege zur Wiedervorlage (Plan #568, E7): Parser, Pfad je Traeger, Methode, `If-Match`, Rumpf
 * und die Frage nach den faelligen mit `bis`.
 */

const ANGEBOT: Traeger = { art: 'angebot', id: 5 };
const FIRMA: Traeger = { art: 'firma', id: 7 };

const WEG_ANGEBOT = '/api/angebote/5/wiedervorlage';
const WEG_FIRMA = '/api/firmen/7/wiedervorlage';

const WIEDERVORLAGE = {
  datum: '2026-12-09',
  notiz: 'Nachfassen, ob der Einkauf freigegeben hat',
  gespeichertVon: 'Anna Berg',
  version: 2,
};

const OHNE_NOTIZ = { ...WIEDERVORLAGE, notiz: null };

const FAELLIG_ANGEBOT = {
  ...WIEDERVORLAGE,
  traeger: {
    art: 'angebot',
    id: 5,
    titel: 'Relaunch Website',
    angebotDatum: '2026-11-02',
    firmaName: 'Adler GmbH',
    intern: false,
  },
};

const FAELLIG_INTERN = {
  ...OHNE_NOTIZ,
  traeger: {
    art: 'angebot',
    id: 6,
    titel: null,
    angebotDatum: '2026-11-03',
    firmaName: null,
    intern: true,
  },
};

const FAELLIG_FIRMA = {
  ...WIEDERVORLAGE,
  traeger: { art: 'firma', id: 7, firmaName: 'Adler GmbH' },
};

afterEach(() => {
  vi.restoreAllMocks();
});

describe('parseWiedervorlage', () => {
  it('verengt eine Wiedervorlage mit Notiz', () => {
    expect(parseWiedervorlage(WIEDERVORLAGE)).toEqual(WIEDERVORLAGE);
  });

  it('verengt eine Wiedervorlage ohne Notiz', () => {
    expect(parseWiedervorlage(OHNE_NOTIZ)).toEqual(OHNE_NOTIZ);
  });

  it.each([
    ['kein Objekt', 42],
    ['null', null],
    ['datum als Zahl', { ...WIEDERVORLAGE, datum: 20261209 }],
    ['ohne datum', { ...WIEDERVORLAGE, datum: undefined }],
    ['ohne notiz', { ...WIEDERVORLAGE, notiz: undefined }],
    ['notiz als Zahl', { ...WIEDERVORLAGE, notiz: 3 }],
    ['ohne gespeichertVon', { ...WIEDERVORLAGE, gespeichertVon: undefined }],
    ['ohne version', { ...WIEDERVORLAGE, version: undefined }],
    ['version als Text', { ...WIEDERVORLAGE, version: '2' }],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseWiedervorlage(rumpf)).toThrow(TypeError);
  });
});

describe('parseWiedervorlageLesen', () => {
  it('verengt eine gesetzte Wiedervorlage', () => {
    expect(parseWiedervorlageLesen({ wiedervorlage: WIEDERVORLAGE })).toEqual(WIEDERVORLAGE);
  });

  it('liest null als keine Wiedervorlage', () => {
    expect(parseWiedervorlageLesen({ wiedervorlage: null })).toBeNull();
  });

  it.each([
    ['kein Objekt', 'x'],
    ['ohne wiedervorlage', {}],
    ['wiedervorlage ohne version', { wiedervorlage: { ...WIEDERVORLAGE, version: null } }],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseWiedervorlageLesen(rumpf)).toThrow(TypeError);
  });
});

describe('parseFaelligeWiedervorlagen', () => {
  it('verengt Angebot, internes Projekt und Firma', () => {
    expect(
      parseFaelligeWiedervorlagen({
        wiedervorlagen: [FAELLIG_ANGEBOT, FAELLIG_INTERN, FAELLIG_FIRMA],
      }),
    ).toEqual([FAELLIG_ANGEBOT, FAELLIG_INTERN, FAELLIG_FIRMA]);
  });

  it('verengt die leere Liste', () => {
    expect(parseFaelligeWiedervorlagen({ wiedervorlagen: [] })).toEqual([]);
  });

  it.each([
    ['kein Objekt', 3],
    ['ohne wiedervorlagen', {}],
    ['wiedervorlagen ist kein Array', { wiedervorlagen: {} }],
    ['Zeile ohne traeger', { wiedervorlagen: [WIEDERVORLAGE] }],
    ['traeger ist kein Objekt', { wiedervorlagen: [{ ...WIEDERVORLAGE, traeger: 'angebot' }] }],
    [
      'unbekannte art',
      { wiedervorlagen: [{ ...FAELLIG_FIRMA, traeger: { ...FAELLIG_FIRMA.traeger, art: 'rechnung' } }] },
    ],
    [
      'Angebot ohne angebotDatum',
      {
        wiedervorlagen: [
          { ...FAELLIG_ANGEBOT, traeger: { ...FAELLIG_ANGEBOT.traeger, angebotDatum: undefined } },
        ],
      },
    ],
    [
      'Angebot mit intern als Text',
      {
        wiedervorlagen: [
          { ...FAELLIG_ANGEBOT, traeger: { ...FAELLIG_ANGEBOT.traeger, intern: 'nein' } },
        ],
      },
    ],
    [
      'Firma ohne firmaName',
      { wiedervorlagen: [{ ...FAELLIG_FIRMA, traeger: { art: 'firma', id: 7, firmaName: null } }] },
    ],
    [
      'Firma ohne id',
      { wiedervorlagen: [{ ...FAELLIG_FIRMA, traeger: { art: 'firma', firmaName: 'Adler GmbH' } }] },
    ],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseFaelligeWiedervorlagen(rumpf)).toThrow(TypeError);
  });
});

describe('wiedervorlageLesen', () => {
  it.each([
    ['Angebot', ANGEBOT, WEG_ANGEBOT],
    ['Firma', FIRMA, WEG_FIRMA],
  ])('fragt die Wiedervorlage am %s ab', async (_fall, traeger, weg) => {
    const abruf = fetchNachPfad({ [`GET ${weg}`]: json(200, { wiedervorlage: WIEDERVORLAGE }) });

    await expect(wiedervorlageLesen(traeger)).resolves.toEqual(WIEDERVORLAGE);
    expect(abruf).toHaveBeenCalledWith(weg, expect.objectContaining({ method: 'GET' }));
  });

  it('gibt ohne Wiedervorlage null heraus', async () => {
    fetchNachPfad({ [`GET ${WEG_FIRMA}`]: json(200, { wiedervorlage: null }) });

    await expect(wiedervorlageLesen(FIRMA)).resolves.toBeNull();
  });
});

describe('wiedervorlageSetzen', () => {
  it.each([
    ['Angebot', ANGEBOT, WEG_ANGEBOT],
    ['Firma', FIRMA, WEG_FIRMA],
  ])('schickt Datum und Notiz an das %s', async (_fall, traeger, weg) => {
    let gesendet: unknown = null;
    fetchNachPfad({
      [`POST ${weg}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(201, WIEDERVORLAGE)();
      },
    });

    await expect(
      wiedervorlageSetzen(traeger, { datum: '2026-12-09', notiz: WIEDERVORLAGE.notiz }),
    ).resolves.toEqual(WIEDERVORLAGE);
    expect(gesendet).toEqual({ datum: '2026-12-09', notiz: WIEDERVORLAGE.notiz });
  });

  it('legt keinen Stand vor — das Setzen ist nie geschuetzt', async () => {
    const abruf = fetchNachPfad({ [`POST ${WEG_ANGEBOT}`]: json(201, OHNE_NOTIZ) });

    await wiedervorlageSetzen(ANGEBOT, { datum: '2026-12-09', notiz: null });

    expect(abruf.mock.calls[0][1]?.headers).not.toHaveProperty('If-Match');
  });
});

describe('wiedervorlageAendern', () => {
  it.each([
    ['Angebot', ANGEBOT, WEG_ANGEBOT],
    ['Firma', FIRMA, WEG_FIRMA],
  ])('schickt Datum und Notiz mit If-Match an das %s', async (_fall, traeger, weg) => {
    let gesendet: unknown = null;
    const geaendert = { ...WIEDERVORLAGE, datum: '2027-01-08', version: 3 };
    const abruf = fetchNachPfad({
      [`PUT ${weg}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, geaendert)();
      },
    });

    await expect(
      wiedervorlageAendern(traeger, 2, { datum: '2027-01-08', notiz: null }),
    ).resolves.toEqual(geaendert);
    expect(gesendet).toEqual({ datum: '2027-01-08', notiz: null });
    expect(abruf).toHaveBeenCalledWith(
      weg,
      expect.objectContaining({
        method: 'PUT',
        headers: expect.objectContaining({ 'If-Match': '"2"' }) as unknown,
      }),
    );
  });
});

describe('wiedervorlageErledigen', () => {
  it.each([
    ['Angebot', ANGEBOT, WEG_ANGEBOT],
    ['Firma', FIRMA, WEG_FIRMA],
  ])('erledigt die Wiedervorlage am %s ohne Rumpf auf ihrem Stand', async (_fall, traeger, weg) => {
    const abruf = fetchNachPfad({ [`DELETE ${weg}`]: leer(204) });

    await expect(wiedervorlageErledigen(traeger, 4)).resolves.toBeUndefined();
    expect(abruf.mock.calls[0][1]?.body).toBeUndefined();
    expect(abruf).toHaveBeenCalledWith(
      weg,
      expect.objectContaining({
        method: 'DELETE',
        headers: expect.objectContaining({ 'If-Match': '"4"' }) as unknown,
      }),
    );
  });
});

describe('faelligeWiedervorlagen', () => {
  it('schickt bis und gibt die faelligen heraus', async () => {
    const weg = '/api/wiedervorlagen/faellig?bis=2026-12-02';
    const abruf = fetchNachPfad({
      [`GET ${weg}`]: json(200, { wiedervorlagen: [FAELLIG_FIRMA, FAELLIG_ANGEBOT] }),
    });

    await expect(faelligeWiedervorlagen('2026-12-02')).resolves.toEqual([
      FAELLIG_FIRMA,
      FAELLIG_ANGEBOT,
    ]);
    expect(abruf).toHaveBeenCalledWith(weg, expect.objectContaining({ method: 'GET' }));
  });
});
