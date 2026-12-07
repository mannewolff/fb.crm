import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import type { NavigateFunction } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import NachgetrageneRechnungPage from './NachgetrageneRechnungPage';
import NachtragMaske from './NachtragMaske';
import { KopfPfadProvider } from '../components/KopfPfad';
import { fetchNachPfad, json, leer, problem } from '../test/fetchNachPfad';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

/**
 * Die Einzelansicht der nachgetragenen Rechnung (#254, Kriterien 6, 7, 8, 10, 11; Plan #259, E21,
 * E22, E24).
 *
 * Geprueft wird wie in `RechnungPage.test.tsx` zweierlei: <b>was dasteht</b> — Nummer, beide Chips,
 * die Firma als Verweis, Datum und Betraege, der Download oder der Satz ohne Dokument — und <b>was
 * hinausgeht</b>: der eigene Weg fuer den Zustand und das Loeschen erst nach der Rueckfrage.
 */

const WEG = 'GET /api/nachgetragene-rechnungen/7';
const WEG_ZUSTAND = 'PUT /api/nachgetragene-rechnungen/7/zustand';
const WEG_LOESCHEN = 'DELETE /api/nachgetragene-rechnungen/7';

const GESTELLT = {
  id: 7,
  firmaId: 5,
  firmaName: 'Adler AG',
  nummer: 'RE-2026-014',
  rechnungDatum: '2026-03-12',
  netto: 1000,
  brutto: 1190,
  zustand: 'GESTELLT',
  dokument: true,
  version: 3,
  bezahltAm: null,
};

const OHNE_DOKUMENT = { ...GESTELLT, dokument: false };
const BEZAHLT = { ...GESTELLT, zustand: 'BEZAHLT', version: 4 };
const ABGESCHRIEBEN = { ...GESTELLT, zustand: 'ABGESCHRIEBEN', version: 4 };

/** Die Adresse — daran haengt, ob das Loeschen zur Liste gefuehrt hat. */
function Adresse() {
  const ort = useLocation();
  return <p data-testid="adresse">{ort.pathname}</p>;
}

function renderSeite(adresse = '/rechnungen/nachgetragen/7') {
  return renderMitTheme(
    <MemoryRouter initialEntries={[adresse]}>
      <KopfPfadProvider>
        <Routes>
          <Route path="/rechnungen" element={<p>Die Liste</p>} />
          <Route path="/rechnungen/nachgetragen/:id" element={<NachgetrageneRechnungPage />} />
        </Routes>
        <Adresse />
      </KopfPfadProvider>
    </MemoryRouter>,
  );
}

/** Wartet, bis die Rechnung dasteht. */
async function geladen() {
  return screen.findByRole('heading', { level: 1, name: 'Rechnung RE-2026-014' });
}

/** Die Aufschriften der Schalter in der Kopfkarte — ohne Verweise und ohne das ⋯-Menue. */
function tasten(): readonly string[] {
  return within(screen.getByTestId('kopfkarte-aktionen'))
    .queryAllByRole('button')
    .filter((taste) => taste.getAttribute('aria-haspopup') !== 'menu')
    .map((taste) => taste.textContent);
}

/** Oeffnet das ⋯-Menue der Rechnung und waehlt einen Eintrag. */
async function waehle(nutzer: ReturnType<typeof userEvent.setup>, eintrag: string) {
  await nutzer.click(screen.getByRole('button', { name: 'Aktionen für diese Rechnung' }));
  await nutzer.click(await screen.findByRole('menuitem', { name: eintrag }));
}

/** Oeffnet mit „Als bezahlt markieren" den Dialog zum Zahlungsdatum (#507, Kriterium 11). */
async function zahlungsdialog(nutzer: ReturnType<typeof userEvent.setup>): Promise<HTMLElement> {
  await nutzer.click(screen.getByRole('button', { name: 'Als bezahlt markieren' }));
  return screen.findByRole('dialog', { name: 'Rechnung RE-2026-014 als bezahlt markieren' });
}

/** Markiert ueber den Dialog als bezahlt, mit dem genannten Datum oder der Vorbelegung. */
async function markiereBezahlt(
  nutzer: ReturnType<typeof userEvent.setup>,
  bezahltAm?: string,
): Promise<HTMLElement> {
  const dialog = await zahlungsdialog(nutzer);
  if (bezahltAm !== undefined) {
    const feld = within(dialog).getByLabelText(/Zahlungsdatum/u);
    await nutzer.clear(feld);
    await nutzer.type(feld, bezahltAm);
  }
  await nutzer.click(within(dialog).getByRole('button', { name: 'Als bezahlt markieren' }));
  return dialog;
}

/** Die Eintraege des ⋯-Menues. */
async function menueeintraege(nutzer: ReturnType<typeof userEvent.setup>) {
  await nutzer.click(screen.getByRole('button', { name: 'Aktionen für diese Rechnung' }));
  const eintraege = (await screen.findAllByRole('menuitem')).map((eintrag) => eintrag.textContent);
  await nutzer.keyboard('{Escape}');
  return eintraege;
}

/** Ein Weg, der haengt, bis der Test ihn freigibt — nur so ist „es laeuft" messbar. */
function haltenderWeg(): {
  readonly weg: () => Promise<Response>;
  readonly freigeben: (antwort: () => Response) => void;
} {
  const wartende: ((antwort: Response) => void)[] = [];
  return {
    weg: () =>
      new Promise<Response>((loesen) => {
        wartende.push(loesen);
      }),
    freigeben: (antwort) => {
      for (const loesen of wartende) {
        loesen(antwort());
      }
    },
  };
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('NachgetrageneRechnungPage — Laden, Fehler, Leer', () => {
  it('zeigt waehrend des Ladens einen Hinweis', () => {
    fetchNachPfad({ [WEG]: () => new Promise<Response>(() => undefined) });

    renderSeite();

    expect(screen.getByText('Die Rechnung wird geladen …')).toBeInTheDocument();
  });

  it('meldet eine Rechnung, die es nicht gibt', async () => {
    fetchNachPfad({ [WEG]: problem(404, 'Nicht gefunden.') });

    renderSeite();

    expect(
      await screen.findByText('Diese nachgetragene Rechnung gibt es nicht.'),
    ).toBeInTheDocument();
  });

  it('fragt bei einer Kennung, die keine ist, gar nicht erst nach', async () => {
    const fetchMock = fetchNachPfad({});

    renderSeite('/rechnungen/nachgetragen/abc');

    expect(
      await screen.findByText('Diese nachgetragene Rechnung gibt es nicht.'),
    ).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('meldet einen Ausfall mit eigenem Satz', async () => {
    fetchNachPfad({ [WEG]: () => Promise.reject(new Error('weg')) });

    renderSeite();

    expect(
      await screen.findByText(
        'Die Rechnung ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
  });
});

describe('NachgetrageneRechnungPage — Erfolg', () => {
  it('zeigt Nummer, Zustand und daneben die Kennzeichnung „nachgetragen"', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await geladen();

    const chips = screen.getByTestId('kopfkarte-chips');
    expect(within(chips).getByText('Gestellt')).toBeInTheDocument();
    expect(within(chips).getByText('nachgetragen')).toBeInTheDocument();
  });

  it('fuehrt die Firma als Verweis auf ihre Seite', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await geladen();

    expect(screen.getByRole('link', { name: 'Adler AG' })).toHaveAttribute('href', '/firmen/5');
  });

  it('zeigt Rechnungsdatum, Netto- und Bruttobetrag', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await geladen();

    const angaben = screen.getByTestId('nachtrag-angaben');
    expect(within(angaben).getByText('12.03.2026')).toBeInTheDocument();
    expect(within(angaben).getByText('1.000,00 €')).toBeInTheDocument();
    expect(within(angaben).getByText('1.190,00 €')).toBeInTheDocument();
  });

  it('bietet mit hinterlegtem Dokument genau dieses zum Herunterladen an', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await geladen();

    const verweis = screen.getByRole('link', { name: 'Herunterladen' });
    expect(verweis).toHaveAttribute('href', '/api/nachgetragene-rechnungen/7/dokument');
    expect(verweis).toHaveAttribute('download');
    expect(screen.queryByText('Kein Dokument hinterlegt')).not.toBeInTheDocument();
  });

  it('sagt ohne Dokument „Kein Dokument hinterlegt" und bietet keinen Verweis an', async () => {
    fetchNachPfad({ [WEG]: json(200, OHNE_DOKUMENT) });

    renderSeite();
    await geladen();

    expect(screen.getByText('Kein Dokument hinterlegt')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Herunterladen' })).not.toBeInTheDocument();
  });

  it('fuehrt „Bearbeiten" auf die Maske der nachgetragenen Rechnung', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await geladen();

    expect(screen.getByRole('link', { name: 'Bearbeiten' })).toHaveAttribute(
      'href',
      '/rechnungen/nachgetragen/7/bearbeiten',
    );
  });
});

describe('NachgetrageneRechnungPage — Zustand (Kriterium 8, E24)', () => {
  it('bietet einer gestellten Rechnung „Als bezahlt markieren" und im Menue „Abschreiben"', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();

    expect(tasten()).toEqual(['Als bezahlt markieren']);
    expect(await menueeintraege(nutzer)).toEqual(['Abschreiben', 'Löschen']);
  });

  it.each([
    ['BEZAHLT', BEZAHLT],
    ['ABGESCHRIEBEN', ABGESCHRIEBEN],
  ])('bietet einer %s-Rechnung nur „Zurück auf gestellt"', async (_zustand, antwort) => {
    fetchNachPfad({ [WEG]: json(200, antwort) });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();

    expect(tasten()).toEqual(['Zurück auf gestellt']);
    expect(await menueeintraege(nutzer)).toEqual(['Löschen']);
  });

  it.each([
    ['GESTELLT', GESTELLT],
    ['BEZAHLT', BEZAHLT],
    ['ABGESCHRIEBEN', ABGESCHRIEBEN],
  ])(
    'bietet einer %s-Rechnung keinen der beiden Storno-Zustaende als Ausgang an (Plan #514, E2)',
    async (_zustand, antwort) => {
      fetchNachPfad({ [WEG]: json(200, antwort) });
      const nutzer = userEvent.setup();

      renderSeite();
      await geladen();

      const angebot = [...tasten(), ...(await menueeintraege(nutzer))];
      expect(angebot.join(' | ')).not.toMatch(/Storn/);
    },
  );

  it('setzt sie ueber den eigenen Weg mit Zahlungsdatum auf bezahlt (Kriterium 11)', async () => {
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_ZUSTAND]: json(200, { ...BEZAHLT, bezahltAm: '2026-03-20' }),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await markiereBezahlt(nutzer, '2026-03-20');

    expect(
      await within(screen.getByTestId('kopfkarte-chips')).findByText('Bezahlt'),
    ).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7/zustand',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({ zustand: 'BEZAHLT', bezahltAm: '2026-03-20' }),
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByTestId('nachtrag-angaben')).toHaveTextContent('Bezahlt am20.03.2026');
  });

  it('fragt vor dem Abschreiben nach und schickt erst nach der Bestaetigung', async () => {
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_ZUSTAND]: json(200, ABGESCHRIEBEN),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await waehle(nutzer, 'Abschreiben');
    const frage = await screen.findByRole('dialog');

    expect(fetchMock).not.toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7/zustand',
      expect.anything(),
    );

    await nutzer.click(within(frage).getByRole('button', { name: 'Abschreiben' }));

    expect(
      await within(screen.getByTestId('kopfkarte-chips')).findByText('Abgeschrieben'),
    ).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7/zustand',
      expect.objectContaining({ body: JSON.stringify({ zustand: 'ABGESCHRIEBEN' }) }),
    );
  });

  it.each([
    ['BEZAHLT', BEZAHLT],
    ['ABGESCHRIEBEN', ABGESCHRIEBEN],
  ])('stellt eine %s-Rechnung zurueck auf gestellt', async (_zustand, antwort) => {
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, antwort),
      [WEG_ZUSTAND]: json(200, GESTELLT),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));

    expect(
      await within(screen.getByTestId('kopfkarte-chips')).findByText('Gestellt'),
    ).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7/zustand',
      expect.objectContaining({ method: 'PUT', body: JSON.stringify({ zustand: 'GESTELLT' }) }),
    );
  });

  it('zeigt einen abgewiesenen Uebergang als Meldung und bleibt stehen', async () => {
    fetchNachPfad({
      [WEG]: json(200, BEZAHLT),
      [WEG_ZUSTAND]: problem(409, 'Der Zustand der Rechnung laesst diesen Schritt nicht zu.'),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));

    expect(
      await screen.findByText('Der Zustand der Rechnung laesst diesen Schritt nicht zu.'),
    ).toBeInTheDocument();
    expect(within(screen.getByTestId('kopfkarte-chips')).getByText('Bezahlt')).toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Umstellen mit eigenem Satz', async () => {
    fetchNachPfad({
      [WEG]: json(200, BEZAHLT),
      [WEG_ZUSTAND]: () => Promise.reject(new Error('weg')),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));

    expect(
      await screen.findByText('Der Zustand wurde nicht geändert. Bitte später erneut versuchen.'),
    ).toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Markieren als bezahlt im Dialog', async () => {
    fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_ZUSTAND]: () => Promise.reject(new Error('weg')),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    const dialog = await markiereBezahlt(nutzer);

    expect(
      await within(dialog).findByText('Das Zahlungsdatum konnte nicht gespeichert werden.'),
    ).toBeInTheDocument();
  });
});

describe('NachgetrageneRechnungPage — Deaktiviert', () => {
  it('sperrt die Zustandstaste, solange das Umstellen laeuft', async () => {
    const halt = haltenderWeg();
    fetchNachPfad({ [WEG]: json(200, BEZAHLT), [WEG_ZUSTAND]: halt.weg });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));

    expect(screen.getByRole('button', { name: 'Zurück auf gestellt' })).toBeDisabled();

    halt.freigeben(json(200, GESTELLT));

    expect(await screen.findByRole('button', { name: 'Als bezahlt markieren' })).toBeEnabled();
  });

  it('sperrt den Dialog, solange das Markieren als bezahlt laeuft', async () => {
    const halt = haltenderWeg();
    fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_ZUSTAND]: halt.weg });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    const dialog = await markiereBezahlt(nutzer);

    expect(within(dialog).getByRole('button', { name: 'Als bezahlt markieren' })).toBeDisabled();

    halt.freigeben(json(200, BEZAHLT));

    expect(await screen.findByRole('button', { name: 'Zurück auf gestellt' })).toBeEnabled();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});

describe('NachgetrageneRechnungPage — Löschen (Kriterium 10)', () => {
  it('fragt vorher nach, loescht erst nach der Bestaetigung und fuehrt auf die Liste', async () => {
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_LOESCHEN]: leer(204) });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await waehle(nutzer, 'Löschen');
    const frage = await screen.findByRole('dialog');

    expect(fetchMock).not.toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7',
      expect.objectContaining({ method: 'DELETE' }),
    );

    await nutzer.click(within(frage).getByRole('button', { name: 'Löschen' }));

    expect(await screen.findByText('Die Liste')).toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent(/^\/rechnungen$/);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7',
      expect.objectContaining({
        method: 'DELETE',
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
  });

  it('loescht nichts, wenn die Rueckfrage abgebrochen wird', async () => {
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESTELLT) });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await waehle(nutzer, 'Löschen');
    const frage = await screen.findByRole('dialog');
    await nutzer.click(within(frage).getByRole('button', { name: 'Abbrechen' }));

    expect(fetchMock).not.toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7',
      expect.objectContaining({ method: 'DELETE' }),
    );
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/nachgetragen/7');
  });

  it('meldet einen Ausfall beim Loeschen und bleibt stehen', async () => {
    fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_LOESCHEN]: () => Promise.reject(new Error('weg')),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await waehle(nutzer, 'Löschen');
    await nutzer.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Löschen' }));

    expect(
      await screen.findByText(
        'Die Rechnung wurde nicht gelöscht. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/nachgetragen/7');
  });
});

describe('NachgetrageneRechnungPage — je Rolle (Kriterium 10 von #409, Plan #414, A10)', () => {
  it.each([
    ['GESTELLT', GESTELLT],
    ['BEZAHLT', BEZAHLT],
    ['ABGESCHRIEBEN', ABGESCHRIEBEN],
  ])('zeigt ReadOnly die Rechnung im Zustand %s nur mit „Herunterladen" (E4)', async (_, nachtrag) => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG]: json(200, nachtrag) });

    renderSeite();
    await geladen();

    expect(screen.queryAllByRole('button')).toHaveLength(0);
    expect(screen.queryByRole('link', { name: 'Bearbeiten' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Herunterladen' })).toHaveAttribute(
      'href',
      '/api/nachgetragene-rechnungen/7/dokument',
    );
  });

  it('zeigt einem Employee „Bearbeiten", die Zustandstaste und das ⋯-Menue', async () => {
    alsRolle('EMPLOYEE');
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await geladen();

    expect(screen.getByRole('link', { name: 'Bearbeiten' })).toHaveAttribute(
      'href',
      '/rechnungen/nachgetragen/7/bearbeiten',
    );
    expect(screen.getByRole('button', { name: 'Als bezahlt markieren' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Aktionen für diese Rechnung' })).toBeInTheDocument();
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

/** Die Abweisung, weil die Rechnung inzwischen geloescht ist (#411, Kriterium 6; Plan #415, E16). */
function geloescht(geaendertVon: string): () => Response {
  return json(409, {
    title: 'Conflict',
    status: 409,
    detail: 'Dieser Eintrag wurde inzwischen gelöscht.',
    konflikt: { art: 'gelöscht', geaendertAm: heuteUm(10, 42), eigenesFenster: false, geaendertVon },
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

describe('NachgetrageneRechnungPage — gleichzeitig arbeiten (#411, Kriterium 4; Plan #415)', () => {
  it('Szenario: abgewiesener Zustandswechsel — Meldung im Dialog, Neu laden holt den neuen Stand', async () => {
    const fetchMock = fetchNachPfad({
      [WEG]: nacheinander(json(200, GESTELLT), json(200, BEZAHLT)),
      [WEG_ZUSTAND]: nacheinander(abweisung('Anna'), json(200, { ...GESTELLT, version: 5 })),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    const dialog = await markiereBezahlt(nutzer, '2026-03-20');

    // Nichts ist umgestellt, und die Meldung im Dialog nennt Anna statt eines Ausfalls (#507,
    // Kriterium 18); ueber der Kopfkarte steht keine, und das eingegebene Datum bleibt.
    const meldung = await within(dialog).findByRole('alert');
    expect(meldung).toHaveTextContent('Nicht ausgeführt');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(meldung).not.toHaveTextContent('Bitte später erneut versuchen');
    expect(screen.getAllByRole('alert')).toEqual([meldung]);
    expect(within(dialog).getByLabelText(/Zahlungsdatum/u)).toHaveValue('2026-03-20');
    expect(within(screen.getByTestId('kopfkarte-chips')).getByText('Gestellt')).toBeInTheDocument();

    // Neu laden: Annas Stand — bereits bezahlt — samt neuer Version; eigene Eingaben gibt es nicht.
    await nutzer.click(within(dialog).getByRole('button', { name: 'Neu laden' }));
    expect(
      await within(screen.getByTestId('kopfkarte-chips')).findByText('Bezahlt'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();

    // Der naechste Schritt legt den neu geladenen Stand vor.
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));
    await waitFor(() => {
      expect(fetchMock).toHaveBeenLastCalledWith(
        '/api/nachgetragene-rechnungen/7/zustand',
        expect.objectContaining({
          body: JSON.stringify({ zustand: 'GESTELLT' }),
          headers: expect.objectContaining({ 'If-Match': '"4"' }) as unknown,
        }),
      );
    });
  });

  it('meldet einen Ausfall beim Neu laden und laesst die Konfliktmeldung stehen', async () => {
    fetchNachPfad({
      [WEG]: nacheinander(json(200, BEZAHLT), problem(503, 'kaputt')),
      [WEG_ZUSTAND]: abweisung('Anna'),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    expect(
      await screen.findByText(
        'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
  });
});

describe('NachgetrageneRechnungPage — gelöscht (#411, Kriterium 6; Plan #415, E16, E17)', () => {
  it('Szenario: Loeschen auf altem Stand — die Meldung nennt Anna, die Seite bleibt stehen', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_LOESCHEN]: abweisung('Anna') });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await waehle(nutzer, 'Löschen');
    await nutzer.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Löschen' }));

    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(meldung).not.toHaveTextContent('Bitte später erneut versuchen');
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/nachgetragen/7');
  });

  it('Szenario: Loeschen einer schon geloeschten — die Meldung fuehrt zur Uebersicht', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_LOESCHEN]: geloescht('Anna') });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    await waehle(nutzer, 'Löschen');
    await nutzer.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Löschen' }));

    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen gelöscht (10:42).');
    expect(screen.queryByRole('button', { name: 'Neu laden' })).not.toBeInTheDocument();
    expect(screen.queryByText(/nicht gelöscht\. Bitte später/u)).not.toBeInTheDocument();

    await nutzer.click(within(meldung).getByRole('link', { name: 'Zur Übersicht' }));
    expect(await screen.findByText('Die Liste')).toBeInTheDocument();
  });

  it('Szenario: Zustandswechsel an einer geloeschten — Zur Uebersicht statt Neu laden', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_ZUSTAND]: geloescht('Anna') });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    const dialog = await markiereBezahlt(nutzer);

    const meldung = await within(dialog).findByRole('alert');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen gelöscht (10:42).');
    expect(within(meldung).getByRole('link', { name: 'Zur Übersicht' })).toHaveAttribute(
      'href',
      '/rechnungen',
    );
    expect(screen.queryByRole('button', { name: 'Neu laden' })).not.toBeInTheDocument();
  });
});

describe('NachgetrageneRechnungPage — Fälligkeit und Zahlungsdatum (#507, Kriterien 10, 11, 13, 15, 17, 20; Plan #587, E8, E14)', () => {
  /** Dieselbe Rechnung, bezahlt am 16.03.2026. */
  const BEZAHLT_MIT_DATUM = { ...BEZAHLT, bezahltAm: '2026-03-16' };

  function angaben(): HTMLElement {
    return screen.getByTestId('nachtrag-angaben');
  }

  it.each([
    ['GESTELLT', GESTELLT],
    ['BEZAHLT', BEZAHLT_MIT_DATUM],
    ['ABGESCHRIEBEN', ABGESCHRIEBEN],
  ])('nennt im Zustand %s keine Fälligkeit und kein Kennzeichen (Kriterium 10)', async (_, nachtrag) => {
    fetchNachPfad({ [WEG]: json(200, nachtrag) });

    renderSeite();
    await geladen();

    expect(screen.queryByText('Fällig am')).not.toBeInTheDocument();
    expect(screen.queryByText('Überfällig')).not.toBeInTheDocument();
  });

  it('nennt an der bezahlten Rechnung „Bezahlt am" mit Datum (Kriterium 13)', async () => {
    fetchNachPfad({ [WEG]: json(200, BEZAHLT_MIT_DATUM) });

    renderSeite();
    await geladen();

    expect(angaben()).toHaveTextContent('Bezahlt am16.03.2026');
  });

  it('zeigt an einer bezahlten Rechnung ohne Zahlungsdatum an dessen Stelle nichts (Kriterium 15)', async () => {
    fetchNachPfad({ [WEG]: json(200, BEZAHLT) });

    renderSeite();
    await geladen();

    expect(angaben()).not.toHaveTextContent('Bezahlt am');
  });

  it('öffnet mit „Als bezahlt markieren" den Dialog und schickt vorher nichts (Kriterium 11)', async () => {
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESTELLT) });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    const dialog = await zahlungsdialog(nutzer);

    expect(within(dialog).getByLabelText(/Zahlungsdatum/u)).toBeRequired();
    expect(fetchMock).not.toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7/zustand',
      expect.anything(),
    );
    await nutzer.click(within(dialog).getByRole('button', { name: 'Abbrechen' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('zeigt die Abweisung am Zahlungsdatum im Dialog; die Rechnung bleibt gestellt (Kriterium 12)', async () => {
    fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_ZUSTAND]: problem(422, 'Die Angaben sind nicht gültig.', {
        bezahltAm: ['Das Zahlungsdatum darf nicht in der Zukunft liegen.'],
      }),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await geladen();
    const dialog = await markiereBezahlt(nutzer, '2099-01-01');

    expect(
      await within(dialog).findByText('Das Zahlungsdatum darf nicht in der Zukunft liegen.'),
    ).toBeInTheDocument();
    expect(within(dialog).getByLabelText(/Zahlungsdatum/u)).toHaveValue('2099-01-01');
    expect(within(screen.getByTestId('kopfkarte-chips')).getByText('Gestellt')).toBeInTheDocument();
  });

  it('zeigt ReadOnly das Zahlungsdatum, aber keine Taste (Kriterium 17)', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG]: json(200, BEZAHLT_MIT_DATUM) });

    renderSeite();
    await geladen();

    expect(angaben()).toHaveTextContent('Bezahlt am16.03.2026');
    expect(screen.queryByRole('button', { name: 'Zurück auf gestellt' })).not.toBeInTheDocument();
  });

  it('zeigt ReadOnly an der gestellten Rechnung kein „Als bezahlt markieren" (Kriterium 17)', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await geladen();

    expect(
      screen.queryByRole('button', { name: 'Als bezahlt markieren' }),
    ).not.toBeInTheDocument();
  });

  it('Szenario: Rechnungsdatum nach dem Zahlungsdatum — Meldung am Feld, die Eingaben bleiben (Kriterium 20, E8)', async () => {
    const meldung = 'Das Rechnungsdatum darf nicht nach dem Zahlungsdatum liegen.';
    fetchNachPfad({
      'GET /api/firmen?suche=&auchStillgelegte=true': json(200, {
        firmen: [{ id: 5, name: 'Adler AG', ort: 'Bremen', aktiveAnsprechpartner: 1, aktiv: true }],
        gesamt: 1,
      }),
      [WEG]: json(200, BEZAHLT_MIT_DATUM),
      'PUT /api/nachgetragene-rechnungen/7': problem(422, 'Die Angaben sind nicht gültig.', {
        rechnungDatum: [meldung],
      }),
    });
    const nutzer = userEvent.setup();

    renderMitTheme(
      <MemoryRouter initialEntries={['/rechnungen/nachgetragen/7/bearbeiten']}>
        <KopfPfadProvider>
          <Routes>
            <Route path="/rechnungen/nachgetragen/:id" element={<NachgetrageneRechnungPage />} />
            <Route path="/rechnungen/nachgetragen/:id/bearbeiten" element={<NachtragMaske />} />
          </Routes>
          <Adresse />
        </KopfPfadProvider>
      </MemoryRouter>,
    );
    await screen.findByRole('combobox', { name: 'Kunde' });
    const datum = screen.getByLabelText(/^Rechnungsdatum/u);
    await nutzer.clear(datum);
    await nutzer.type(datum, '2026-03-20');
    const nummer = screen.getByRole('textbox', { name: 'Rechnungsnummer' });
    await nutzer.clear(nummer);
    await nutzer.type(nummer, 'RE-2026-015');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText(meldung)).toBeInTheDocument();
    expect(datum).toHaveAccessibleDescription(meldung);
    expect(datum).toHaveValue('2026-03-20');
    expect(nummer).toHaveValue('RE-2026-015');
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/nachgetragen/7/bearbeiten');
  });
});

describe('NachgetrageneRechnungPage — Wechsel zu einer anderen Rechnung (Issue #633)', () => {
  const ACHT = { ...GESTELLT, id: 8, nummer: 'RE-2026-015', firmaName: 'Birke GmbH', firmaId: 6 };

  /** Haelt den Weg im Verlauf fest, damit die Probe ihn von aussen geht — wie „Zurück" im Browser. */
  let verlauf: NavigateFunction | undefined;
  function Verlauf() {
    verlauf = useNavigate();
    return null;
  }

  it('verwirft den offenen Zahlungsdialog samt Eingabe; Rechnung 8 wird nicht mit der Eingabe für Rechnung 7 bezahlt', async () => {
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      'GET /api/nachgetragene-rechnungen/8': json(200, ACHT),
      [WEG_ZUSTAND]: json(200, { ...BEZAHLT, bezahltAm: '2026-03-20' }),
      'PUT /api/nachgetragene-rechnungen/8/zustand': json(200, {
        ...ACHT,
        zustand: 'BEZAHLT',
        version: 4,
        bezahltAm: '2026-03-20',
      }),
    });
    const nutzer = userEvent.setup();

    // Im Verlauf liegt Rechnung 8 vor Rechnung 7; die Probe beginnt bei Rechnung 7.
    renderMitTheme(
      <MemoryRouter
        initialEntries={['/rechnungen/nachgetragen/8', '/rechnungen/nachgetragen/7']}
        initialIndex={1}
      >
        <KopfPfadProvider>
          <Verlauf />
          <Routes>
            <Route path="/rechnungen/nachgetragen/:id" element={<NachgetrageneRechnungPage />} />
          </Routes>
        </KopfPfadProvider>
      </MemoryRouter>,
    );
    await geladen();
    const dialog = await zahlungsdialog(nutzer);
    const feld = within(dialog).getByLabelText(/Zahlungsdatum/u);
    await nutzer.clear(feld);
    await nutzer.type(feld, '2026-03-20');

    act(() => {
      verlauf?.(-1);
    });
    // Auch verdeckt gesucht: Ein offen gebliebener Dialog verbaerge die Seite vor den Rollen.
    await screen.findByRole('heading', { level: 1, name: 'Rechnung RE-2026-015', hidden: true });

    // Der Dialog gehoerte Rechnung 7 — mit ihr ist er samt Eingabe fort.
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(
      within(screen.getByTestId('kopfkarte-chips')).getByText('Gestellt'),
    ).toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/8/zustand',
      expect.anything(),
    );
    expect(fetchMock).not.toHaveBeenCalledWith(
      '/api/nachgetragene-rechnungen/7/zustand',
      expect.anything(),
    );
  });
});
