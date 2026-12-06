import { afterEach, describe, expect, it, vi } from 'vitest';

import { ApiError, apiBlob, apiJson, apiJsonMitStatus, apiOhneInhalt, beiVerboten } from './client';
import { blobText } from '../test/blobText';

/** Gibt den Wert unveraendert zurueck — fuer Faelle, in denen nicht der Parser geprueft wird. */
const durchreichen = (wert: unknown): unknown => wert;

function problemAntwort(status: number, problem: unknown): Response {
  return new Response(JSON.stringify(problem), {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

/**
 * Jeder Aufruf bekommt eine frische Antwort: Ein `Response`-Rumpf laesst sich nur einmal
 * lesen, und zwei Erwartungen auf dieselbe Instanz scheiterten an genau dieser Stelle.
 */
function fetchLiefert(bauen: () => Response) {
  return vi.spyOn(globalThis, 'fetch').mockImplementation(() => Promise.resolve(bauen()));
}

afterEach(() => {
  vi.restoreAllMocks();
  beiVerboten(null);
});

describe('apiJson', () => {
  it('schickt das Sitzungs-Cookie mit und reicht den Rumpf an den Parser', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(200, { id: 7 }));

    const ergebnis = await apiJson('/api/test', { methode: 'GET' }, durchreichen);

    expect(ergebnis).toEqual({ id: 7 });
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/test',
      expect.objectContaining({ method: 'GET', credentials: 'same-origin' }),
    );
  });

  it('schickt ohne Rumpf weder Inhaltstyp noch Nutzlast', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(200, {}));

    await apiJson('/api/test', { methode: 'GET' }, durchreichen);

    const optionen = fetchMock.mock.calls[0][1];
    expect(optionen?.body).toBeUndefined();
    expect(optionen?.headers).toBeUndefined();
  });
});

describe('apiOhneInhalt', () => {
  it('schickt den Rumpf als JSON', async () => {
    const fetchMock = fetchLiefert(() => new Response(null, { status: 204 }));

    await apiOhneInhalt('/api/auth/logout', { methode: 'POST', rumpf: { a: 1 } });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/auth/logout',
      expect.objectContaining({
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: '{"a":1}',
      }),
    );
  });

  it('nimmt eine Antwort ohne Inhalt an', async () => {
    fetchLiefert(() => new Response(null, { status: 204 }));

    await expect(apiOhneInhalt('/api/auth/logout', { methode: 'POST' })).resolves.toBeUndefined();
  });

  it('traegt DELETE ohne Rumpf hinaus (E19)', async () => {
    const fetchMock = fetchLiefert(() => new Response(null, { status: 204 }));

    await apiOhneInhalt('/api/angebote/9', { methode: 'DELETE' });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9',
      expect.objectContaining({ method: 'DELETE', credentials: 'same-origin' }),
    );
    const optionen = fetchMock.mock.calls[0][1];
    expect(optionen?.body).toBeUndefined();
    expect(optionen?.headers).toBeUndefined();
  });
});

describe('Fehlerantworten', () => {
  it('uebersetzt Problem Details in einen ApiError', async () => {
    fetchLiefert(() =>
      problemAntwort(400, {
        title: 'Ungueltige Eingabe',
        detail: 'Die Eingabe ist ungueltig.',
        fieldErrors: { email: ['ist ungueltig'] },
      }),
    );

    await expect(apiJson('/api/test', { methode: 'POST' }, durchreichen)).rejects.toBeInstanceOf(
      ApiError,
    );
  });

  it('traegt Status, Meldung und Feldfehler des Problems', async () => {
    fetchLiefert(() =>
      problemAntwort(400, {
        title: 'Ungueltige Eingabe',
        detail: 'Die Eingabe ist ungueltig.',
        fieldErrors: { email: ['ist ungueltig'], password: ['ist zu kurz'] },
      }),
    );

    await expect(apiJson('/api/test', { methode: 'POST' }, durchreichen)).rejects.toMatchObject({
      status: 400,
      message: 'Die Eingabe ist ungueltig.',
      fieldErrors: { email: ['ist ungueltig'], password: ['ist zu kurz'] },
    });
  });

  it('nimmt den Titel, wenn das Problem kein Detail traegt', async () => {
    fetchLiefert(() => problemAntwort(409, { title: 'Bereits eingerichtet' }));

    await expect(apiJson('/api/test', { methode: 'POST' }, durchreichen)).rejects.toMatchObject({
      status: 409,
      message: 'Bereits eingerichtet',
    });
  });

  it('laesst eine Antwort ohne JSON-Rumpf nicht unbehandelt entkommen', async () => {
    // 401 ohne Rumpf ist der Regelfall der Zugangsregel: Spring Security antwortet ueber
    // HttpStatusEntryPoint mit leerem Koerper. Ein ungeschuetztes response.json() wuerfe
    // hier einen SyntaxError statt eines ApiError.
    fetchLiefert(() => new Response(null, { status: 401 }));

    await expect(apiJson('/api/auth/me', { methode: 'GET' }, durchreichen)).rejects.toMatchObject({
      status: 401,
      fieldErrors: {},
    });
  });

  it('traegt bei einer Antwort ohne Meldung einen allgemeinen Text', async () => {
    fetchLiefert(() => new Response(null, { status: 500 }));

    await expect(apiJson('/api/test', { methode: 'GET' }, durchreichen)).rejects.toThrowError(
      'Die Anfrage konnte nicht ausgeführt werden.',
    );
  });

  it('verwirft Feldfehler, die nicht die erwartete Form haben', async () => {
    fetchLiefert(() =>
      problemAntwort(400, {
        detail: 'Die Eingabe ist ungueltig.',
        fieldErrors: { email: 'ist ungueltig', password: [7] },
      }),
    );

    await expect(apiJson('/api/test', { methode: 'POST' }, durchreichen)).rejects.toMatchObject({
      fieldErrors: {},
    });
  });

  it('verwirft ein Problem, das gar kein Objekt ist', async () => {
    fetchLiefert(() => problemAntwort(503, 'nicht verfuegbar'));

    await expect(apiJson('/api/test', { methode: 'GET' }, durchreichen)).rejects.toMatchObject({
      status: 503,
      fieldErrors: {},
    });
  });
});

describe('Formulardaten', () => {
  it('schickt das Formular als Rumpf, ohne einen Inhaltstyp zu setzen', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(201, { id: 4 }));
    const formular = new FormData();
    formular.append('datei', new File(['x'], 'anfrage.pdf'));

    await apiJson('/api/angebote/9/anlagen', { methode: 'POST', formular }, durchreichen);

    const optionen = fetchMock.mock.calls[0][1];
    // Ohne Kopf: Die `boundary` kennt erst der Browser, wenn er das FormData serialisiert.
    expect(optionen?.headers).toBeUndefined();
    expect(optionen?.body).toBe(formular);
  });

  it('laesst das Formular vor einem JSON-Rumpf den Vorrang', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(201, {}));
    const formular = new FormData();

    await apiJson('/api/test', { methode: 'POST', formular, rumpf: { a: 1 } }, durchreichen);

    const optionen = fetchMock.mock.calls[0][1];
    expect(optionen?.headers).toBeUndefined();
    expect(optionen?.body).toBe(formular);
  });
});

describe('apiBlob', () => {
  it('gibt den Rumpf der Antwort als Blob heraus', async () => {
    fetchLiefert(
      () =>
        new Response('inhalt', { status: 200, headers: { 'Content-Type': 'application/pdf' } }),
    );

    const blob = await apiBlob('/api/angebote/9/anlagen/3/inhalt', { methode: 'GET' });

    // Geprueft werden Art und Inhalt, nicht die Klasse: Darauf verlaesst sich der Aufrufer,
    // waehrend `instanceof` an der Testumgebung haengt (Issue #191).
    expect(blob.type).toBe('application/pdf');
    await expect(blobText(blob)).resolves.toBe('inhalt');
  });

  it('schickt das Sitzungs-Cookie mit', async () => {
    const fetchMock = fetchLiefert(() => new Response('inhalt', { status: 200 }));

    await apiBlob('/api/angebote/9/anlagen/3/inhalt', { methode: 'GET' });

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/anlagen/3/inhalt',
      expect.objectContaining({ method: 'GET', credentials: 'same-origin' }),
    );
  });

  it('wirft bei einer verschwundenen Anlage einen ApiError', async () => {
    fetchLiefert(() => problemAntwort(404, { detail: 'Die Anlage wurde nicht gefunden.' }));

    await expect(
      apiBlob('/api/angebote/9/anlagen/3/inhalt', { methode: 'GET' }),
    ).rejects.toMatchObject({ status: 404, message: 'Die Anlage wurde nicht gefunden.' });
  });
});

describe('beiVerboten (Plan #414, E5)', () => {
  it('ruft bei 403 den Rueckruf, bevor der Fehler geworfen wird', async () => {
    fetchLiefert(() => problemAntwort(403, { detail: 'Nicht erlaubt' }));
    const rueckruf = vi.fn();
    beiVerboten(rueckruf);

    const fehler = await apiJson('/api/test', { methode: 'GET' }, durchreichen).catch(
      (ursache: unknown) => {
        // Der Rueckruf lief schon, als der Fehler beim Aufrufer ankam.
        expect(rueckruf).toHaveBeenCalledTimes(1);
        return ursache;
      },
    );

    expect(fehler).toBeInstanceOf(ApiError);
    expect(fehler).toMatchObject({ status: 403, message: 'Nicht erlaubt' });
  });

  it.each([400, 401, 404, 409, 500])('laesst den Rueckruf bei %i ruhen', async (status) => {
    fetchLiefert(() => problemAntwort(status, { detail: 'Anders' }));
    const rueckruf = vi.fn();
    beiVerboten(rueckruf);

    await expect(apiOhneInhalt('/api/test', { methode: 'POST' })).rejects.toBeInstanceOf(ApiError);
    expect(rueckruf).not.toHaveBeenCalled();
  });

  it('laesst den Rueckruf bei einer erfolgreichen Antwort ruhen', async () => {
    fetchLiefert(() => new Response(null, { status: 204 }));
    const rueckruf = vi.fn();
    beiVerboten(rueckruf);

    await apiOhneInhalt('/api/test', { methode: 'POST' });

    expect(rueckruf).not.toHaveBeenCalled();
  });

  it('wirft bei 403 auch ohne gesetzten Rueckruf den Fehler', async () => {
    fetchLiefert(() => problemAntwort(403, { detail: 'Nicht erlaubt' }));
    const rueckruf = vi.fn();
    beiVerboten(rueckruf);
    beiVerboten(null);

    await expect(apiBlob('/api/test', { methode: 'GET' })).rejects.toMatchObject({ status: 403 });
    expect(rueckruf).not.toHaveBeenCalled();
  });
});

describe('Version als If-Match (Plan #415, E2)', () => {
  it('legt die Version als starkes Etikett vor', async () => {
    const fetchMock = fetchLiefert(() => new Response(null, { status: 204 }));

    await apiOhneInhalt('/api/firmen/7', { methode: 'DELETE', version: 4 });

    expect(fetchMock.mock.calls[0][1]?.headers).toEqual({ 'If-Match': '"4"' });
  });

  it('legt die Version neben dem Inhaltstyp eines JSON-Rumpfs vor', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(200, {}));

    await apiJson('/api/firmen/7', { methode: 'PUT', rumpf: { a: 1 }, version: 0 }, durchreichen);

    expect(fetchMock.mock.calls[0][1]?.headers).toEqual({
      'Content-Type': 'application/json',
      'If-Match': '"0"',
    });
  });

  it('legt die Version auch zu Formulardaten vor, ohne einen Inhaltstyp zu setzen', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(200, {}));

    await apiJson(
      '/api/rechnungen/3/pdf',
      { methode: 'PUT', formular: new FormData(), version: 2 },
      durchreichen,
    );

    expect(fetchMock.mock.calls[0][1]?.headers).toEqual({ 'If-Match': '"2"' });
  });

  it('schickt ohne Version keinen Bedingungskopf', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(200, {}));

    await apiJson('/api/firmen/7', { methode: 'PUT', rumpf: { a: 1 } }, durchreichen);

    expect(fetchMock.mock.calls[0][1]?.headers).toEqual({ 'Content-Type': 'application/json' });
  });
});

describe('Schluessel als Idempotency-Key (Plan #597, E4)', () => {
  it('legt den Schluessel neben der Version vor', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(201, {}));

    await apiJson(
      '/api/rechnungen/3/zahlungserinnerungen',
      { methode: 'POST', version: 5, schluessel: 'abc' },
      durchreichen,
    );

    expect(fetchMock.mock.calls[0][1]?.headers).toEqual({
      'If-Match': '"5"',
      'Idempotency-Key': 'abc',
    });
  });

  it('legt den Schluessel auch ohne Version und Rumpf vor', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(201, {}));

    await apiJson('/api/x', { methode: 'POST', schluessel: 'abc' }, durchreichen);

    expect(fetchMock.mock.calls[0][1]?.headers).toEqual({ 'Idempotency-Key': 'abc' });
  });

  it('schickt ohne Schluessel keinen Kopf', async () => {
    const fetchMock = fetchLiefert(() => problemAntwort(200, {}));

    await apiJson('/api/x', { methode: 'POST' }, durchreichen);

    expect(fetchMock.mock.calls[0][1]?.headers).toBeUndefined();
  });
});

describe('apiJsonMitStatus', () => {
  it('reicht den verengten Rumpf samt Status heraus', async () => {
    fetchLiefert(() => problemAntwort(201, { a: 1 }));

    const antwort = await apiJsonMitStatus('/api/x', { methode: 'POST' }, durchreichen);

    expect(antwort).toEqual({ wert: { a: 1 }, status: 201 });
  });

  it('wirft bei einer Fehlerantwort einen ApiError', async () => {
    fetchLiefert(() => problemAntwort(409, { detail: 'Geändert.' }));

    await expect(apiJsonMitStatus('/api/x', { methode: 'POST' }, durchreichen)).rejects.toThrow(
      new ApiError(409, 'Geändert.', {}),
    );
  });
});

describe('Problem-Rumpf am ApiError (Plan #415, E4)', () => {
  it('traegt den gelesenen Rumpf der Antwort', async () => {
    const problem = {
      detail: 'Inzwischen geaendert.',
      konflikt: { art: 'veraltet', geaendertVon: 'Anna Muster', eigenesFenster: false },
    };
    fetchLiefert(() => problemAntwort(409, problem));

    await expect(apiJson('/api/test', { methode: 'PUT' }, durchreichen)).rejects.toMatchObject({
      status: 409,
      problem,
    });
  });

  it('traegt null, wenn die Antwort keinen JSON-Rumpf hat', async () => {
    fetchLiefert(() => new Response('kein json', { status: 500 }));

    await expect(apiJson('/api/test', { methode: 'GET' }, durchreichen)).rejects.toMatchObject({
      problem: null,
    });
  });

  it('traegt null, wenn ein Fehler ohne Rumpf gebaut wird', () => {
    expect(new ApiError(404, 'Weg', {}).problem).toBeNull();
  });
});
