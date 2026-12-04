import { ThemeProvider } from '@mui/material/styles';
import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';

import type { Traeger, Wiedervorlage as WiedervorlageDaten } from '../api/wiedervorlagen';
import { alsJson, fetchNachPfad, json, leer, problem } from '../test/fetchNachPfad';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';
import { theme } from '../theme';
import Wiedervorlage from './Wiedervorlage';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

/**
 * Die Karte „Wiedervorlage" an Angebot und Firma (Plan #568, E6, E7, E11, E12, E16; fachliche
 * Quelle #502).
 *
 * Die Karte laedt selbst — jede Probe legt darum den Leseweg mit fest. Der Testlauf sieht
 * `Europe/Berlin` (`test.env.TZ` in `vite.config.ts`).
 */

const ANGEBOT: Traeger = { art: 'angebot', id: 5 };
const FIRMA: Traeger = { art: 'firma', id: 7 };

const WEG = '/api/angebote/5/wiedervorlage';
const WEG_FIRMA = '/api/firmen/7/wiedervorlage';

const NOTIZ = 'Nachfassen, ob der Einkauf freigegeben hat';

/** Eine ueberfaellige Wiedervorlage, zuletzt von Anna Berg gespeichert. */
const UEBERFAELLIG: WiedervorlageDaten = {
  datum: '2026-11-20',
  notiz: 'Angebot nachfassen',
  gespeichertVon: 'Anna Berg',
  version: 3,
};

const AUSFALL_LESEN =
  'Die Wiedervorlage ist gerade nicht zu erreichen. Bitte später erneut versuchen.';
const AUSFALL_SPEICHERN =
  'Die Wiedervorlage wurde nicht gespeichert. Bitte später erneut versuchen.';
const AUSFALL_ERLEDIGEN = 'Die Wiedervorlage wurde nicht erledigt. Bitte später erneut versuchen.';
const DATUM_FEHLT = 'Bitte ein Datum angeben.';
const NOTIZ_ZU_LANG = 'Eine Notiz hat höchstens 200 Zeichen.';

type Nutzer = ReturnType<typeof userEvent.setup>;

/** Heute um die genannte Uhrzeit in der Ortszeit. */
function heuteUm(stunde: number, minute: number): string {
  const zeitpunkt = new Date();
  zeitpunkt.setHours(stunde, minute, 0, 0);
  return zeitpunkt.toISOString();
}

/** Die Abweisung des Servers, wie `GlobalExceptionHandler` sie schreibt (Plan #568, E6). */
function abweisung(art: 'veraltet' | 'erledigt', von: string): () => Response {
  return json(409, {
    title: 'Conflict',
    status: 409,
    detail: 'Dieser Eintrag wurde inzwischen geändert.',
    konflikt: { art, geaendertVon: von, geaendertAm: heuteUm(10, 42), eigenesFenster: false },
  });
}

/** Ein Leseweg, dessen Stand sich zwischen zwei Abrufen aendern laesst. */
function standWeg(anfang: WiedervorlageDaten | null) {
  let stand = anfang;
  let abrufe = 0;
  return {
    route: () => {
      abrufe += 1;
      return json(200, { wiedervorlage: stand })();
    },
    setze: (neu: WiedervorlageDaten | null) => {
      stand = neu;
    },
    abrufe: () => abrufe,
  };
}

/**
 * Eine Antwort, die erst kommt, wenn die Probe sie liefert. `liefern` wartet, bis die Karte sie
 * ganz verarbeitet hat — eine Probe danach sieht also, was die Antwort angerichtet hat.
 */
function spaeteAntwort() {
  let aufloesen!: (antwort: Response) => void;
  const antwort = new Promise<Response>((weiter) => {
    aufloesen = weiter;
  });
  return {
    route: () => antwort,
    liefern: async (geliefert: () => Response) => {
      await act(async () => {
        aufloesen(geliefert());
        await new Promise((weiter) => setTimeout(weiter, 0));
      });
    },
  };
}

/** Die Wiedervorlage der Firma — derselbe Stand (`version`), den die spaete Antwort traegt. */
const AN_DER_FIRMA: WiedervorlageDaten = {
  datum: '2026-12-15',
  notiz: 'Firma anrufen',
  gespeichertVon: 'Anna Berg',
  version: 0,
};

function renderKarte(traeger: Traeger = ANGEBOT) {
  return renderMitTheme(<Wiedervorlage traeger={traeger} />);
}

/** Wechselt die gezeigte Karte zum genannten Traeger, wie es die Seite beim Navigieren tut. */
function wechseln(rerender: (ui: ReactNode) => void, traeger: Traeger) {
  rerender(
    <ThemeProvider theme={theme}>
      <Wiedervorlage traeger={traeger} />
    </ThemeProvider>,
  );
}

function datumFeld() {
  return screen.getByLabelText(/^Datum/);
}

function notizFeld() {
  return screen.getByLabelText(/^Notiz/);
}

function taste(name: string) {
  return screen.getByRole('button', { name });
}

/** Wartet, bis die Karte gelesen hat, und oeffnet das Formular zum Setzen. */
async function setzenOeffnen(nutzer: Nutzer) {
  await nutzer.click(await screen.findByRole('button', { name: 'Wiedervorlage setzen' }));
}

/** Wartet, bis die Karte gelesen hat, und oeffnet das Formular zum Aendern. */
async function aendernOeffnen(nutzer: Nutzer) {
  await nutzer.click(await screen.findByRole('button', { name: 'Ändern' }));
}

/** Ersetzt das Datum im offenen Formular. */
async function datumSetzen(nutzer: Nutzer, datum: string) {
  await nutzer.clear(datumFeld());
  await nutzer.type(datumFeld(), datum);
}

/** Der Bereich „Deine Eingaben", als Abschnitt mit seiner Ueberschrift. */
function deineEingaben() {
  return screen.getByRole('region', { name: 'Deine Eingaben' });
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('Wiedervorlage', () => {
  it('Szenario: Ein Angebot zum Nachfassen vormerken', async () => {
    alsRolle('EMPLOYEE');
    const nutzer = userEvent.setup();
    const lesen = standWeg(null);
    let gesendet: unknown = null;
    fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`POST ${WEG}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(201, {
          datum: '2026-12-09',
          notiz: NOTIZ,
          gespeichertVon: 'Ben Krause',
          version: 0,
        })();
      },
    });

    renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(datumFeld(), '2026-12-09');
    await nutzer.type(notizFeld(), NOTIZ);
    await nutzer.click(taste('Speichern'));

    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('09.12.2026');
    expect(screen.getByTestId('wiedervorlage-notiz')).toHaveTextContent(NOTIZ);
    expect(screen.getByTestId('wiedervorlage-von')).toHaveTextContent(
      'zuletzt gespeichert von Ben Krause',
    );
    expect(gesendet).toEqual({ datum: '2026-12-09', notiz: NOTIZ });
    // Ohne Neuladen: Gelesen wurde nur beim Aufbau.
    expect(lesen.abrufe()).toBe(1);
    expect(screen.queryByLabelText(/^Datum/)).not.toBeInTheDocument();
  });

  it('Szenario: Verschieben statt erledigen', async () => {
    alsRolle('EMPLOYEE');
    const nutzer = userEvent.setup();
    let gesendet: unknown = null;
    const abruf = fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: UEBERFAELLIG }),
      [`PUT ${WEG}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, {
          ...UEBERFAELLIG,
          datum: '2027-01-04',
          gespeichertVon: 'Ben Krause',
          version: 4,
        })();
      },
    });

    renderKarte();
    await aendernOeffnen(nutzer);
    expect(datumFeld()).toHaveValue('2026-11-20');
    expect(notizFeld()).toHaveValue('Angebot nachfassen');
    await datumSetzen(nutzer, '2027-01-04');
    await nutzer.click(taste('Speichern'));

    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('04.01.2027');
    expect(screen.getByTestId('wiedervorlage-von')).toHaveTextContent(
      'zuletzt gespeichert von Ben Krause',
    );
    expect(gesendet).toEqual({ datum: '2027-01-04', notiz: 'Angebot nachfassen' });
    expect(abruf).toHaveBeenCalledWith(
      WEG,
      expect.objectContaining({
        method: 'PUT',
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
  });

  it('ReadOnly sieht Datum, Notiz und Namen, aber keine Taste', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { wiedervorlage: UEBERFAELLIG }) });

    renderKarte();

    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('20.11.2026');
    expect(screen.getByTestId('wiedervorlage-notiz')).toHaveTextContent('Angebot nachfassen');
    expect(screen.getByTestId('wiedervorlage-von')).toHaveTextContent(
      'zuletzt gespeichert von Anna Berg',
    );
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('ReadOnly findet ohne Wiedervorlage keine Taste zum Setzen', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { wiedervorlage: null }) });

    renderKarte();

    expect(await screen.findByText('Nichts vorgemerkt.')).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('sagt ohne Wiedervorlage „Nichts vorgemerkt." und bietet das Setzen an', async () => {
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { wiedervorlage: null }) });

    renderKarte();

    expect(screen.getByRole('heading', { level: 2, name: 'Wiedervorlage' })).toBeInTheDocument();
    expect(screen.getByText('Die Wiedervorlage wird geladen …')).toBeInTheDocument();
    expect(await screen.findByRole('status')).toHaveTextContent('Nichts vorgemerkt.');
    expect(taste('Wiedervorlage setzen')).toBeEnabled();
  });

  it('zeigt eine Wiedervorlage ohne Notiz ohne Notizzeile und oeffnet sie mit leerem Feld', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: { ...UEBERFAELLIG, notiz: null } }),
    });

    renderKarte();

    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('20.11.2026');
    expect(screen.queryByTestId('wiedervorlage-notiz')).not.toBeInTheDocument();
    await aendernOeffnen(nutzer);
    expect(notizFeld()).toHaveValue('');
  });

  it('liest an einer Firma ueber deren Weg', async () => {
    fetchNachPfad({ [`GET ${WEG_FIRMA}`]: json(200, { wiedervorlage: UEBERFAELLIG }) });

    renderKarte(FIRMA);

    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('20.11.2026');
  });

  it('meldet ohne Datum am Feld und ruft nicht auf', async () => {
    const nutzer = userEvent.setup();
    const abruf = fetchNachPfad({ [`GET ${WEG}`]: json(200, { wiedervorlage: null }) });

    renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(notizFeld(), 'Anrufen');
    await nutzer.click(taste('Speichern'));

    expect(datumFeld()).toHaveAccessibleDescription(DATUM_FEHLT);
    expect(datumFeld()).toBeInvalid();
    expect(notizFeld()).toHaveValue('Anrufen');
    expect(abruf).toHaveBeenCalledTimes(1);

    // Eine neue Eingabe nimmt die Meldung zurueck.
    await nutzer.type(datumFeld(), '2026-12-09');
    expect(datumFeld()).not.toHaveAccessibleDescription(DATUM_FEHLT);
  });

  it('meldet 201 Zeichen am Feld, behaelt den Text und ruft nicht auf', async () => {
    const nutzer = userEvent.setup();
    const abruf = fetchNachPfad({ [`GET ${WEG}`]: json(200, { wiedervorlage: null }) });
    const zuLang = 'x'.repeat(201);

    renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(datumFeld(), '2026-12-09');
    await nutzer.click(notizFeld());
    await nutzer.paste(zuLang);
    await nutzer.click(taste('Speichern'));

    expect(notizFeld()).toHaveAccessibleDescription(NOTIZ_ZU_LANG);
    expect(notizFeld()).toHaveValue(zuLang);
    expect(notizFeld()).not.toHaveAttribute('maxlength');
    expect(abruf).toHaveBeenCalledTimes(1);

    // Eine Aenderung am Text nimmt die Meldung zurueck.
    await nutzer.type(notizFeld(), '{Backspace}');
    expect(notizFeld()).not.toHaveAccessibleDescription(NOTIZ_ZU_LANG);
  });

  it('schickt genau 200 Zeichen und die Notiz ohne Rand', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown = null;
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: null }),
      [`POST ${WEG}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(201, UEBERFAELLIG)();
      },
    });
    const grenze = 'y'.repeat(200);

    renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(datumFeld(), '2026-12-09');
    await nutzer.click(notizFeld());
    await nutzer.paste(`  ${grenze}  `);
    await nutzer.click(taste('Speichern'));

    expect(await screen.findByTestId('wiedervorlage-datum')).toBeInTheDocument();
    expect(gesendet).toEqual({ datum: '2026-12-09', notiz: grenze });
  });

  it('schickt eine Notiz nur aus Leerzeichen als keine Notiz', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown = null;
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: UEBERFAELLIG }),
      [`PUT ${WEG}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...UEBERFAELLIG, notiz: null, version: 4 })();
      },
    });

    renderKarte();
    await aendernOeffnen(nutzer);
    await nutzer.clear(notizFeld());
    await nutzer.type(notizFeld(), '   ');
    await nutzer.click(taste('Speichern'));

    await waitFor(() => {
      expect(gesendet).toEqual({ datum: '2026-11-20', notiz: null });
    });
    expect(await screen.findByTestId('wiedervorlage-datum')).toBeInTheDocument();
    expect(screen.queryByTestId('wiedervorlage-notiz')).not.toBeInTheDocument();
  });

  it('„Abbrechen" schliesst das Formular ohne Aufruf', async () => {
    const nutzer = userEvent.setup();
    const abruf = fetchNachPfad({ [`GET ${WEG}`]: json(200, { wiedervorlage: UEBERFAELLIG }) });

    renderKarte();
    await aendernOeffnen(nutzer);
    await datumSetzen(nutzer, '2027-01-04');
    await nutzer.click(taste('Abbrechen'));

    expect(screen.getByTestId('wiedervorlage-datum')).toHaveTextContent('20.11.2026');
    expect(screen.queryByLabelText(/^Datum/)).not.toBeInTheDocument();
    expect(abruf).toHaveBeenCalledTimes(1);
  });

  it('„Erledigt" entfernt die Wiedervorlage ohne Rueckfrage', async () => {
    const nutzer = userEvent.setup();
    const abruf = fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: UEBERFAELLIG }),
      [`DELETE ${WEG}`]: leer(204),
    });

    renderKarte();
    await nutzer.click(await screen.findByRole('button', { name: 'Erledigt' }));

    expect(await screen.findByText('Nichts vorgemerkt.')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(taste('Wiedervorlage setzen')).toBeInTheDocument();
    expect(abruf).toHaveBeenCalledWith(
      WEG,
      expect.objectContaining({
        method: 'DELETE',
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
  });

  it('Abweisung nennt den Namen, die eigenen Eingaben bleiben, „Neu laden" zeigt den Stand des Servers', async () => {
    const nutzer = userEvent.setup();
    const lesen = standWeg(UEBERFAELLIG);
    let antworten = [
      abweisung('veraltet', 'Anna Berg'),
      json(200, { ...UEBERFAELLIG, datum: '2027-01-04', gespeichertVon: 'Ben Krause', version: 6 }),
    ];
    const abruf = fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`PUT ${WEG}`]: () => {
        const [naechste, ...rest] = antworten;
        antworten = rest;
        return naechste();
      },
    });

    renderKarte();
    await aendernOeffnen(nutzer);
    await datumSetzen(nutzer, '2027-01-04');
    await nutzer.clear(notizFeld());
    await nutzer.type(notizFeld(), 'Eigene Notiz');
    lesen.setze({
      datum: '2026-12-15',
      notiz: 'Anruf vereinbart',
      gespeichertVon: 'Anna Berg',
      version: 5,
    });
    await nutzer.click(taste('Speichern'));

    expect(
      await screen.findByText('Anna Berg hat diesen Eintrag inzwischen geändert (10:42).'),
    ).toBeInTheDocument();
    const eigene = deineEingaben();
    expect(within(eigene).getByText('04.01.2027')).toBeInTheDocument();
    expect(within(eigene).getByText('Eigene Notiz')).toBeInTheDocument();
    // Die eigenen Eingaben stehen auch im Feld weiter.
    expect(datumFeld()).toHaveValue('2027-01-04');
    expect(notizFeld()).toHaveValue('Eigene Notiz');

    await nutzer.click(taste('Neu laden'));

    await waitFor(() => {
      expect(datumFeld()).toHaveValue('2026-12-15');
    });
    expect(notizFeld()).toHaveValue('Anruf vereinbart');
    expect(
      screen.queryByText('Anna Berg hat diesen Eintrag inzwischen geändert (10:42).'),
    ).not.toBeInTheDocument();
    expect(within(deineEingaben()).getByText('Eigene Notiz')).toBeInTheDocument();

    // Gespeichert wird jetzt auf dem neuen Stand.
    await nutzer.click(taste('Speichern'));
    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('04.01.2027');
    for (const version of ['"3"', '"5"']) {
      expect(abruf).toHaveBeenCalledWith(
        WEG,
        expect.objectContaining({
          method: 'PUT',
          headers: expect.objectContaining({ 'If-Match': version }) as unknown,
        }),
      );
    }

    await nutzer.click(taste('Verwerfen'));
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
  });

  it('zeigt nach „Neu laden" „Nichts vorgemerkt.", wenn inzwischen erledigt ist', async () => {
    const nutzer = userEvent.setup();
    const lesen = standWeg(UEBERFAELLIG);
    fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`PUT ${WEG}`]: abweisung('erledigt', 'Anna Berg'),
    });

    renderKarte();
    await aendernOeffnen(nutzer);
    await datumSetzen(nutzer, '2027-01-04');
    lesen.setze(null);
    await nutzer.click(taste('Speichern'));

    expect(
      await screen.findByText('Anna Berg hat diesen Eintrag inzwischen erledigt (10:42).'),
    ).toBeInTheDocument();
    await nutzer.click(taste('Neu laden'));

    expect(await screen.findByText('Nichts vorgemerkt.')).toBeInTheDocument();
    expect(screen.queryByLabelText(/^Datum/)).not.toBeInTheDocument();
    expect(within(deineEingaben()).getByText('04.01.2027')).toBeInTheDocument();
  });

  it('„Erledigt" auf altem Stand wird abgewiesen, „Neu laden" zeigt den Stand des Servers', async () => {
    const nutzer = userEvent.setup();
    const lesen = standWeg(UEBERFAELLIG);
    fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`DELETE ${WEG}`]: abweisung('veraltet', 'Anna Berg'),
    });

    renderKarte();
    lesen.setze({ ...UEBERFAELLIG, datum: '2026-12-15', version: 5 });
    await nutzer.click(await screen.findByRole('button', { name: 'Erledigt' }));

    expect(
      await screen.findByText('Anna Berg hat diesen Eintrag inzwischen geändert (10:42).'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
    await nutzer.click(taste('Neu laden'));

    await waitFor(() => {
      expect(screen.getByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');
    });
  });

  it('weist das Setzen ab, wenn inzwischen eine gesetzt ist, und aendert danach die vorhandene', async () => {
    const nutzer = userEvent.setup();
    const lesen = standWeg(null);
    const abruf = fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`POST ${WEG}`]: abweisung('veraltet', 'Anna Berg'),
      [`PUT ${WEG}`]: json(200, { ...UEBERFAELLIG, version: 4 }),
    });

    renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(datumFeld(), '2026-12-09');
    lesen.setze(UEBERFAELLIG);
    await nutzer.click(taste('Speichern'));
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    await waitFor(() => {
      expect(datumFeld()).toHaveValue('2026-11-20');
    });
    await nutzer.click(taste('Speichern'));

    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('20.11.2026');
    expect(abruf).toHaveBeenCalledWith(
      WEG,
      expect.objectContaining({
        method: 'PUT',
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
  });

  it('meldet einen Ausfall beim Lesen nur in der Karte', async () => {
    fetchNachPfad({ [`GET ${WEG}`]: problem(503, 'Nicht erreichbar.') });

    renderKarte();

    expect(await screen.findByRole('alert')).toHaveTextContent(AUSFALL_LESEN);
    expect(screen.queryByText('Nichts vorgemerkt.')).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Speichern und behaelt das Formular', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: null }),
      [`POST ${WEG}`]: problem(503, 'Nicht erreichbar.'),
    });

    renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(datumFeld(), '2026-12-09');
    await nutzer.click(taste('Speichern'));

    expect(await screen.findByRole('alert')).toHaveTextContent(AUSFALL_SPEICHERN);
    expect(datumFeld()).toHaveValue('2026-12-09');
  });

  it.each([
    ['datum', /^Datum/, 'Das Datum fehlt.'],
    ['notiz', /^Notiz/, 'Die Notiz ist einzeilig.'],
  ])('setzt die Feldmeldung des Servers zu %s an das Feld', async (feld, beschriftung, satz) => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: null }),
      [`POST ${WEG}`]: problem(400, 'Die Eingabe ist ungültig.', { [feld]: [satz] }),
    });

    renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(datumFeld(), '2026-12-09');
    await nutzer.click(taste('Speichern'));

    await waitFor(() => {
      expect(screen.getByLabelText(beschriftung)).toHaveAccessibleDescription(satz);
    });
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Erledigen und behaelt die Wiedervorlage', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: UEBERFAELLIG }),
      [`DELETE ${WEG}`]: problem(503, 'Nicht erreichbar.'),
    });

    renderKarte();
    await nutzer.click(await screen.findByRole('button', { name: 'Erledigt' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(AUSFALL_ERLEDIGEN);
    expect(screen.getByTestId('wiedervorlage-datum')).toHaveTextContent('20.11.2026');
  });

  it('meldet einen Ausfall bei „Neu laden" und behaelt das Formular', async () => {
    const nutzer = userEvent.setup();
    let lesen = 0;
    fetchNachPfad({
      [`GET ${WEG}`]: () => {
        lesen += 1;
        return lesen === 1
          ? json(200, { wiedervorlage: UEBERFAELLIG })()
          : problem(503, 'Nicht erreichbar.')();
      },
      [`PUT ${WEG}`]: abweisung('veraltet', 'Anna Berg'),
    });

    renderKarte();
    await aendernOeffnen(nutzer);
    await nutzer.click(taste('Speichern'));
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    expect(await screen.findByText(AUSFALL_LESEN)).toBeInTheDocument();
    expect(datumFeld()).toHaveValue('2026-11-20');
  });

  it('liest neu, wenn der Traeger wechselt, und verwirft die Antwort des alten', async () => {
    let altAntworten!: (antwort: Response) => void;
    const alteAntwort = new Promise<Response>((aufloesen) => {
      altAntworten = aufloesen;
    });
    fetchNachPfad({
      [`GET ${WEG}`]: () => alteAntwort,
      [`GET ${WEG_FIRMA}`]: json(200, { wiedervorlage: null }),
    });

    const { rerender } = renderKarte();
    rerender(
      <ThemeProvider theme={theme}>
        <Wiedervorlage traeger={FIRMA} />
      </ThemeProvider>,
    );
    expect(await screen.findByText('Nichts vorgemerkt.')).toBeInTheDocument();
    altAntworten(json(200, { wiedervorlage: UEBERFAELLIG })());

    await waitFor(() => {
      expect(screen.getByText('Nichts vorgemerkt.')).toBeInTheDocument();
    });
    expect(screen.queryByTestId('wiedervorlage-datum')).not.toBeInTheDocument();
  });

  it('eine spaete Speicherantwort des alten Traegers ueberschreibt den neuen nicht (Issue #620)', async () => {
    const nutzer = userEvent.setup();
    const spaet = spaeteAntwort();
    let gesendet: unknown = null;
    const abruf = fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: null }),
      [`POST ${WEG}`]: spaet.route,
      [`GET ${WEG_FIRMA}`]: json(200, { wiedervorlage: AN_DER_FIRMA }),
      [`PUT ${WEG_FIRMA}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...AN_DER_FIRMA, version: 1 })();
      },
    });

    const { rerender } = renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(datumFeld(), '2026-12-09');
    await nutzer.type(notizFeld(), NOTIZ);
    await nutzer.click(taste('Speichern'));
    wechseln(rerender, FIRMA);
    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');

    await spaet.liefern(
      json(201, { datum: '2026-12-09', notiz: NOTIZ, gespeichertVon: 'Ben Krause', version: 0 }),
    );

    // Die Karte der Firma zeigt weiter deren Stand, und ihre Tasten sind frei.
    expect(screen.getByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');
    expect(screen.getByTestId('wiedervorlage-notiz')).toHaveTextContent('Firma anrufen');
    expect(screen.getByTestId('wiedervorlage-von')).toHaveTextContent(
      'zuletzt gespeichert von Anna Berg',
    );
    // Erneutes Speichern legt die Daten der Firma vor, nicht die des Angebots.
    await aendernOeffnen(nutzer);
    expect(datumFeld()).toHaveValue('2026-12-15');
    expect(notizFeld()).toHaveValue('Firma anrufen');
    await nutzer.click(taste('Speichern'));
    await waitFor(() => {
      expect(gesendet).toEqual({ datum: '2026-12-15', notiz: 'Firma anrufen' });
    });
    expect(abruf).toHaveBeenCalledWith(
      WEG_FIRMA,
      expect.objectContaining({
        method: 'PUT',
        headers: expect.objectContaining({ 'If-Match': '"0"' }) as unknown,
      }),
    );
  });

  it('eine spaete Abweisung des alten Traegers meldet am neuen nichts', async () => {
    const nutzer = userEvent.setup();
    const spaet = spaeteAntwort();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: UEBERFAELLIG }),
      [`PUT ${WEG}`]: spaet.route,
      [`GET ${WEG_FIRMA}`]: json(200, { wiedervorlage: AN_DER_FIRMA }),
    });

    const { rerender } = renderKarte();
    await aendernOeffnen(nutzer);
    await datumSetzen(nutzer, '2027-01-04');
    await nutzer.click(taste('Speichern'));
    wechseln(rerender, FIRMA);
    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');

    await spaet.liefern(abweisung('veraltet', 'Anna Berg'));

    expect(
      screen.queryByText('Anna Berg hat diesen Eintrag inzwischen geändert (10:42).'),
    ).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/^Datum/)).not.toBeInTheDocument();
    expect(taste('Ändern')).toBeEnabled();
  });

  it('ein spaeter Ausfall beim Speichern am alten Traeger meldet am neuen nichts', async () => {
    const nutzer = userEvent.setup();
    const spaet = spaeteAntwort();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: null }),
      [`POST ${WEG}`]: spaet.route,
      [`GET ${WEG_FIRMA}`]: json(200, { wiedervorlage: AN_DER_FIRMA }),
    });

    const { rerender } = renderKarte();
    await setzenOeffnen(nutzer);
    await nutzer.type(datumFeld(), '2026-12-09');
    await nutzer.click(taste('Speichern'));
    wechseln(rerender, FIRMA);
    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');

    await spaet.liefern(problem(503, 'Nicht erreichbar.'));

    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/^Datum/)).not.toBeInTheDocument();
  });

  it('ein spaetes „Erledigt" des alten Traegers raeumt den neuen nicht ab', async () => {
    const nutzer = userEvent.setup();
    const spaet = spaeteAntwort();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { wiedervorlage: UEBERFAELLIG }),
      [`DELETE ${WEG}`]: spaet.route,
      [`GET ${WEG_FIRMA}`]: json(200, { wiedervorlage: AN_DER_FIRMA }),
    });

    const { rerender } = renderKarte();
    await nutzer.click(await screen.findByRole('button', { name: 'Erledigt' }));
    wechseln(rerender, FIRMA);
    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');

    await spaet.liefern(leer(204));

    expect(screen.getByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');
    expect(screen.queryByText('Nichts vorgemerkt.')).not.toBeInTheDocument();
    expect(taste('Erledigt')).toBeEnabled();
  });

  it('ein spaetes „Neu laden" des alten Traegers schreibt nichts in den neuen', async () => {
    const nutzer = userEvent.setup();
    const spaet = spaeteAntwort();
    let lesen = 0;
    fetchNachPfad({
      [`GET ${WEG}`]: () => {
        lesen += 1;
        return lesen === 1 ? json(200, { wiedervorlage: UEBERFAELLIG })() : spaet.route();
      },
      [`PUT ${WEG}`]: abweisung('veraltet', 'Anna Berg'),
      [`GET ${WEG_FIRMA}`]: json(200, { wiedervorlage: AN_DER_FIRMA }),
    });

    const { rerender } = renderKarte();
    await aendernOeffnen(nutzer);
    await nutzer.click(taste('Speichern'));
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));
    wechseln(rerender, FIRMA);
    expect(await screen.findByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');

    await spaet.liefern(
      json(200, { wiedervorlage: { ...UEBERFAELLIG, datum: '2027-02-01', version: 7 } }),
    );

    expect(screen.getByTestId('wiedervorlage-datum')).toHaveTextContent('15.12.2026');
    expect(screen.queryByLabelText(/^Datum/)).not.toBeInTheDocument();
    expect(taste('Ändern')).toBeEnabled();
  });
});
