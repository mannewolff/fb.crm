import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, describe, expect, it, test, vi } from 'vitest';

import RechnungenPage from './RechnungenPage';
import RechnungPage from './RechnungPage';
import { KopfPfadProvider } from '../components/KopfPfad';
import {
  alsJson,
  fetchNachPfad as fetchNurNachPfad,
  json,
  leer,
  problem,
} from '../test/fetchNachPfad';
import type { Routen } from '../test/fetchNachPfad';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

/**
 * Die Entwurfsmaske der Rechnung (Issue #185), das Stellen und die gestellte Rechnung (Issue #186).
 *
 * Die Proben gehen den Weg des Freiberuflers: Er oeffnet den Entwurf, traegt an einer Position eine
 * Menge ein, sieht Betrag und Summen mitlaufen, speichert — und stellt die Rechnung, oder loescht
 * den Entwurf, wenn er ihn nicht braucht. Geprueft wird dabei zweierlei, was sich mit einem Blick
 * auf die Seite nicht unterscheiden laesst: <b>was dasteht</b> und <b>was hinausgeht</b>.
 *
 * Die Mengen und Betraege der Proben sind die des Akzeptanzkriteriums: 160 Stunden zu 120,00
 * angeboten, davon 80 abgerechnet — 9.600,00 netto, 1.824,00 Steuer, 11.424,00 brutto.
 */

const WEG = 'GET /api/rechnungen/4';
const WEG_AENDERN = 'PUT /api/rechnungen/4';
const WEG_LOESCHEN = 'DELETE /api/rechnungen/4';
const WEG_STELLEN = 'POST /api/rechnungen/4/stellen';
const WEG_ZUSTAND = 'PUT /api/rechnungen/4/zustand';
const WEG_ERINNERUNGEN = 'GET /api/rechnungen/4/zahlungserinnerungen';
const WEG_ERINNERN = 'POST /api/rechnungen/4/zahlungserinnerungen';

/**
 * Das fetch-Doppel der Seite: Die Liste der Zahlungserinnerungen antwortet ohne eigene Angabe leer.
 *
 * Die Seite fragt beim Aufbau neben der Rechnung auch nach ihren Erinnerungen (Plan #597, E12).
 * Proben, die davon nichts wissen wollen, nennen den Weg darum nicht selbst; wer ihn braucht,
 * ueberschreibt ihn.
 */
function fetchNachPfad(routen: Routen) {
  return fetchNurNachPfad({
    [WEG_ERINNERUNGEN]: json(200, []),
    'GET /api/rechnungen/8/zahlungserinnerungen': json(200, []),
    ...routen,
  });
}

/** Eine Position mit 160 angebotenen Stunden zu 120,00, noch nichts abgerechnet. */
const ZEILE_STUNDEN = {
  angebotPositionId: 11,
  bezeichnung: 'Entwicklung',
  einheit: 'STUNDE',
  einzelpreis: 120,
  angeboten: 160,
  abgerechnet: 0,
  offen: 160,
  menge: 0,
  ueberschreitung: 0,
};

/** Eine Position, die bereits vollstaendig abgerechnet ist — sie steht trotzdem in der Maske. */
const ZEILE_PAUSCHAL = {
  angebotPositionId: 12,
  bezeichnung: 'Konzept',
  einheit: 'PAUSCHAL',
  einzelpreis: 2500,
  angeboten: 1,
  abgerechnet: 1,
  offen: 0,
  menge: 0,
  ueberschreitung: 0,
};

const ENTWURF = {
  id: 4,
  angebotId: 9,
  angebotTitel: null,
  firmaId: 5,
  firmaName: 'Adler AG',
  rechnungDatum: '2026-10-01',
  leistungszeitraum: 'Oktober 2026',
  zustand: 'ENTWURF',
  nummer: null,
  steuersatz: 19,
  netto: 0,
  steuer: 0,
  brutto: 0,
  zahlungszielTage: null,
  empfaenger: null,
  absender: null,
  zeilen: [ZEILE_STUNDEN, ZEILE_PAUSCHAL],
  version: 3,  stornoGrund: null,
  stornorechnung: null,
  ursprung: null,
  steuerbefreiung: null,
  steuerhinweis: null,
  einstellungssatzInHundertsteln: 1900,
  kleinunternehmer: false,
  faelligAm: null,
  ueberfaellig: false,
  tageUeberfaellig: null,
  bezahltAm: null,
};

/** Derselbe Entwurf, nachdem 80 Stunden eingetragen und gespeichert wurden. */
const GESPEICHERT = {
  ...ENTWURF,
  netto: 9600,
  steuer: 1824,
  brutto: 11424,
  zeilen: [{ ...ZEILE_STUNDEN, menge: 80 }, ZEILE_PAUSCHAL],
  version: 4,
};

const GESTELLT = {
  ...GESPEICHERT,
  zustand: 'GESTELLT',
  nummer: '0001-2026',
  zahlungszielTage: 14,
  version: 5,
};

/** Dieselbe Rechnung, bezahlt beziehungsweise abgeschrieben (Issue #253). */
const BEZAHLT = { ...GESTELLT, zustand: 'BEZAHLT', version: 6 };
const ABGESCHRIEBEN = { ...GESTELLT, zustand: 'ABGESCHRIEBEN', version: 6 };

/** Die Adresse — daran haengt, ob das Loeschen zur Liste gefuehrt hat. */
function Adresse() {
  const ort = useLocation();
  return <p data-testid="adresse">{ort.pathname}</p>;
}

function renderSeite(adresse = '/rechnungen/4') {
  return renderMitTheme(
    <MemoryRouter initialEntries={[adresse]}>
      <KopfPfadProvider>
        <Routes>
          <Route path="/rechnungen" element={<p>Die Liste</p>} />
          <Route path="/rechnungen/:rechnungId" element={<RechnungPage />} />
        </Routes>
        <Adresse />
      </KopfPfadProvider>
    </MemoryRouter>,
  );
}

/**
 * Die Kupfertasten der Seite.
 *
 * Sie tragen den Kupferverlauf, die weichen eine Flaeche (CLAUDE-design.md, „Tasten") — die Rolle
 * unterscheidet beide nicht. Gezaehlt wird darum am Verlauf, wie in `RechnungenPage.test.tsx`.
 */
function kupfertasten(): readonly HTMLElement[] {
  return [...screen.queryAllByRole('link'), ...screen.queryAllByRole('button')].filter((taste) =>
    getComputedStyle(taste).background.includes('linear-gradient'),
  );
}

/** Das Feld „jetzt abrechnen" der n-ten Position. */
function mengenfeld(nummer: number): HTMLElement {
  return screen.getByRole('textbox', { name: `Jetzt abrechnen, Position ${String(nummer)}` });
}

/** Das Textfeld der n-ten Position. */
function leistungsfeld(nummer: number): HTMLElement {
  return screen.getByRole('textbox', { name: `Leistung, Position ${String(nummer)}` });
}

/** Traegt eine Menge in das Feld der n-ten Position ein — das Feld ist vorbelegt. */
async function trageEin(nutzer: ReturnType<typeof userEvent.setup>, nummer: number, wert: string) {
  const feld = mengenfeld(nummer);
  await nutzer.clear(feld);
  await nutzer.type(feld, wert);
}

/**
 * Ein Weg, der haengt, bis der Test ihn freigibt.
 *
 * Nur so ist der Zustand „es laeuft" messbar: Ein Weg, der sofort antwortet, ist schon fertig,
 * bevor die Erwartung ihn ansieht. Die Wartenden stehen in einer Liste und nicht in einer
 * Einzelvariablen mit Ersatzwert — ein nie gerufener Ersatzwert waere eine Funktion ohne Abdeckung.
 */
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

/** Oeffnet das ⋯-Menue der Rechnung und waehlt einen Eintrag. */
async function waehle(nutzer: ReturnType<typeof userEvent.setup>, eintrag: string) {
  await nutzer.click(screen.getByRole('button', { name: 'Aktionen für diese Rechnung' }));
  await nutzer.click(await screen.findByRole('menuitem', { name: eintrag }));
}

/** Die Taste „Rechnung stellen" der Seite — nicht die gleichnamige in der Rueckfrage. */
function stellenTaste(): HTMLElement {
  return within(screen.getByTestId('rechnung-aktionen')).getByRole('button', {
    name: 'Rechnung stellen',
  });
}

/** Oeffnet die Rueckfrage vor dem Stellen und gibt sie heraus. */
async function frageOeffnen(
  nutzer: ReturnType<typeof userEvent.setup>,
): Promise<HTMLElement> {
  await nutzer.click(stellenTaste());
  return screen.findByRole('dialog');
}

/** Oeffnet die Rueckfrage und bestaetigt sie. */
async function stelle(nutzer: ReturnType<typeof userEvent.setup>) {
  const frage = await frageOeffnen(nutzer);
  await nutzer.click(within(frage).getByRole('button', { name: 'Rechnung stellen' }));
}

/** Oeffnet mit „Als bezahlt markieren" den Dialog zum Zahlungsdatum (#507, Kriterium 11). */
async function zahlungsdialog(nutzer: ReturnType<typeof userEvent.setup>): Promise<HTMLElement> {
  await nutzer.click(screen.getByRole('button', { name: 'Als bezahlt markieren' }));
  return screen.findByRole('dialog', { name: 'Rechnung 0001-2026 als bezahlt markieren' });
}

/**
 * Markiert die Rechnung ueber den Dialog als bezahlt — mit dem genannten Zahlungsdatum, sonst mit
 * der Vorbelegung — und gibt den Dialog heraus.
 */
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

afterEach(() => {
  vi.restoreAllMocks();
});

describe('RechnungPage — der Kopf (Issue #185)', () => {
  it('zeigt waehrend des Ladens einen Hinweis', () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();

    expect(screen.getByText('Die Rechnung wird geladen …')).toBeInTheDocument();
  });

  it('nennt den Entwurf „Rechnung (Entwurf)" und verweist auf Firma und Angebot', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Rechnung (Entwurf)' }),
    ).toBeInTheDocument();
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
    expect(screen.getByRole('link', { name: 'Adler AG' })).toHaveAttribute('href', '/firmen/5');
    expect(screen.getByRole('link', { name: 'Zum Angebot' })).toHaveAttribute(
      'href',
      '/angebote/9',
    );
    expect(within(screen.getByTestId('rechnung-angaben')).getByText('Entwurf')).toBeInTheDocument();
  });

  it('Szenario: Rechnung zum richtigen Angebot anlegen', async () => {
    // Und auf der Seite der entstandenen Rechnung fuehrt der Titel „Java-Grundkurs" zum Angebot
    fetchNachPfad({ [WEG]: json(200, { ...ENTWURF, angebotTitel: 'Java-Grundkurs' }) });

    renderSeite();

    expect(await screen.findByRole('link', { name: 'Java-Grundkurs' })).toHaveAttribute(
      'href',
      '/angebote/9',
    );
    expect(screen.queryByRole('link', { name: 'Zum Angebot' })).not.toBeInTheDocument();
  });

  it('nennt das Angebot ohne Titel weiter „Zum Angebot" (Issue #327, Kriterium 7)', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();

    expect(await screen.findByRole('link', { name: 'Zum Angebot' })).toHaveAttribute(
      'href',
      '/angebote/9',
    );
  });

  it('meldet eine Rechnung, die es nicht gibt (404)', async () => {
    fetchNachPfad({ [WEG]: problem(404, 'weg') });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent('Diese Rechnung gibt es nicht.');
  });

  it('meldet eine Kennung, die keine ist, ohne das Netz zu bemuehen', async () => {
    const fetchMock = fetchNachPfad({});

    renderSeite('/rechnungen/keine-zahl');

    expect(await screen.findByRole('alert')).toHaveTextContent('Diese Rechnung gibt es nicht.');
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('meldet den Ausfall des Weges', async () => {
    fetchNachPfad({ [WEG]: problem(500, 'kaputt') });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Rechnung ist gerade nicht zu erreichen.',
    );
  });
});

describe('RechnungPage — die Maske des Entwurfs (Kriterien 4, 6 bis 8)', () => {
  it('zeigt jede Position des Angebots, auch eine ohne Menge', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    const tafel = await screen.findByRole('table', { name: 'Positionen' });

    expect(within(tafel).getAllByRole('row')).toHaveLength(3);
    expect(leistungsfeld(1)).toHaveValue('Entwicklung');
    expect(leistungsfeld(2)).toHaveValue('Konzept');
    expect(mengenfeld(1)).toHaveValue('0,00');
    expect(mengenfeld(2)).toHaveValue('0,00');
    // Die Position, die schon abgerechnet ist, steht mit „offen 0,00" da (Kriterium 7).
    const zeile = within(tafel).getAllByRole('row')[2];
    expect(within(zeile).getByTestId('zeile-abgerechnet')).toHaveTextContent('1,00');
    expect(within(zeile).getByTestId('zeile-offen')).toHaveTextContent('0,00');
  });

  it('stellt den Kopf einer Zahlenspalte rechtsbuendig und die uebrigen links (Issue #286)', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    const tafel = within(await screen.findByRole('table', { name: 'Positionen' }));

    for (const name of ['Einzelpreis', 'Angeboten', 'Abgerechnet', 'Offen', 'Betrag']) {
      expect(tafel.getByRole('columnheader', { name })).toHaveStyle({ textAlign: 'right' });
    }
    // „Jetzt abrechnen" haelt ein Eingabefeld und keine rechtsbuendige Zahl.
    for (const name of ['Leistung', 'Einheit', 'Jetzt abrechnen']) {
      expect(tafel.getByRole('columnheader', { name })).toHaveStyle({ textAlign: 'left' });
    }
  });

  it('zeigt Rechnungsdatum und Leistungszeitraum als Felder', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();

    expect(await screen.findByLabelText(/^Rechnungsdatum/u)).toHaveValue('2026-10-01');
    expect(screen.getByLabelText(/^Leistungszeitraum/u)).toHaveValue('Oktober 2026');
  });

  it('zeigt ein leeres Feld, wenn die Rechnung keinen Leistungszeitraum traegt', async () => {
    fetchNachPfad({ [WEG]: json(200, { ...ENTWURF, leistungszeitraum: null }) });

    renderSeite();

    // Kein „null" im Feld: Eine fehlende Angabe ist ein leeres Feld, kein Platzhaltertext.
    expect(await screen.findByLabelText(/^Leistungszeitraum/u)).toHaveValue('');
  });

  it('rechnet Betrag, Netto, Steuer und Brutto bei jeder Aenderung neu', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    expect(screen.getByTestId('rechnung-netto')).toHaveTextContent('0,00 €');

    await trageEin(nutzer, 1, '80');

    expect(screen.getByTestId('zeile-betrag-11')).toHaveTextContent('9.600,00 €');
    expect(screen.getByTestId('rechnung-netto')).toHaveTextContent('9.600,00 €');
    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('1.824,00 €');
    expect(screen.getByTestId('rechnung-brutto')).toHaveTextContent('11.424,00 €');
    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('19,00 %');
  });

  it('zeigt die Ueberschreitung als Hinweis und laesst das Speichern zu', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '200');

    expect(mengenfeld(1)).toHaveAccessibleDescription('40,00 über dem Angebot');
    expect(screen.getByTestId('zeile-hinweis-11')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Speichern' })).toBeEnabled();
  });

  it('meldet eine negative Menge am Feld und schickt nichts hinaus', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '-5');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(mengenfeld(1)).toHaveAccessibleDescription(
      'Bitte eine Menge mit höchstens zwei Nachkommastellen angeben, nicht negativ.',
    );
    expect(screen.getByTestId('rechnung-netto')).toHaveTextContent('—');
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('meldet drei Nachkommastellen am Feld und schickt nichts hinaus', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '1,234');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(mengenfeld(1)).toHaveAccessibleDescription(
      'Bitte eine Menge mit höchstens zwei Nachkommastellen angeben, nicht negativ.',
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('meldet einen leeren Leistungszeitraum am Feld und schickt nichts hinaus', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByLabelText(/^Leistungszeitraum/u);
    await nutzer.clear(screen.getByLabelText(/^Leistungszeitraum/u));
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(screen.getByLabelText(/^Leistungszeitraum/u)).toHaveAccessibleDescription(
      'Die Rechnung braucht einen Leistungszeitraum.',
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('meldet ein fehlendes Rechnungsdatum am Feld und schickt nichts hinaus', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByLabelText(/^Rechnungsdatum/u);
    await nutzer.clear(screen.getByLabelText(/^Rechnungsdatum/u));
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(screen.getByLabelText(/^Rechnungsdatum/u)).toHaveAccessibleDescription(
      'Bitte das Datum der Rechnung angeben.',
    );
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('meldet eine leere Leistung an ihrem Feld und schickt nichts hinaus', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.clear(leistungsfeld(1));
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(leistungsfeld(1)).toHaveAccessibleDescription('Jede Position braucht eine Bezeichnung.');
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('traegt im Entwurf genau eine Kupfertaste', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    // „Rechnung stellen" ist die Hauptaktion des Entwurfs; „Speichern" tritt daneben zurueck.
    expect(kupfertasten().map((taste) => taste.textContent)).toEqual(['Rechnung stellen']);
  });
});

describe('RechnungPage — speichern (Kriterium 4)', () => {
  it('schickt Datum, Leistungszeitraum und je Position Kennung, Text und Menge', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown;
    fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_AENDERN]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, GESPEICHERT)();
      },
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '80');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(gesendet).toEqual({
      rechnungDatum: '2026-10-01',
      leistungszeitraum: 'Oktober 2026',
      positionen: [
        { angebotPositionId: 11, bezeichnung: 'Entwicklung', menge: '80.00' },
        { angebotPositionId: 12, bezeichnung: 'Konzept', menge: '0.00' },
      ],
      steuerbefreiung: null,
    });
  });

  it('uebernimmt die Werte der Antwort', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_AENDERN]: json(200, GESPEICHERT),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '79');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(mengenfeld(1)).toHaveValue('80,00');
    expect(screen.getByTestId('rechnung-brutto')).toHaveTextContent('11.424,00 €');
  });

  it('zeigt einen Feldfehler des Servers am Feld', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_AENDERN]: problem(422, 'Bitte prüfen', {
        leistungszeitraum: ['Der Zeitraum ist zu lang.'],
        'positionen[0].bezeichnung': ['Die Leistung ist zu lang.'],
      }),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Der Zeitraum ist zu lang.')).toBeInTheDocument();
    expect(screen.getByLabelText(/^Leistungszeitraum/u)).toHaveAccessibleDescription(
      'Der Zeitraum ist zu lang.',
    );
    expect(leistungsfeld(1)).toHaveAccessibleDescription('Die Leistung ist zu lang.');
  });

  it('meldet einen Ausfall beim Speichern und behaelt die Eingaben', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_AENDERN]: problem(503, 'kaputt'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '80');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Rechnung wurde nicht gespeichert.',
    );
    expect(mengenfeld(1)).toHaveValue('80');
  });

  it('sperrt die Taste, solange das Speichern laeuft', async () => {
    const nutzer = userEvent.setup();
    const haltend = haltenderWeg();
    fetchNachPfad({ [WEG]: json(200, ENTWURF), [WEG_AENDERN]: haltend.weg });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(screen.getByRole('button', { name: 'Speichern' })).toBeDisabled();

    haltend.freigeben(json(200, GESPEICHERT));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Speichern' })).toBeEnabled();
  });
});

describe('RechnungPage — den Entwurf loeschen (Kriterium 12)', () => {
  it('fragt nach, loescht und fuehrt zur Liste', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_LOESCHEN]: leer(204),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await waehle(nutzer, 'Entwurf löschen');
    const frage = await screen.findByRole('dialog');
    expect(frage).toHaveAccessibleName('Entwurf löschen: Rechnung (Entwurf)');
    await nutzer.click(within(frage).getByRole('button', { name: 'Entwurf löschen' }));

    expect(await screen.findByText('Die Liste')).toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen');
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4',
      expect.objectContaining({ method: 'DELETE' }),
    );
    // Geloescht wird auf dem gezeigten Stand (#411, Kriterium 6; Plan #415, E17).
    expect(vorgelegteStaende(fetchMock, WEG_LOESCHEN)).toEqual(['"3"']);
  });

  it('loescht nicht, wenn die Rueckfrage abgebrochen wird', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await waehle(nutzer, 'Entwurf löschen');
    const frage = await screen.findByRole('dialog');
    await nutzer.click(within(frage).getByRole('button', { name: 'Abbrechen' }));

    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/4');
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('meldet einen Ausfall beim Loeschen und bleibt auf der Rechnung', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_LOESCHEN]: problem(503, 'kaputt'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await waehle(nutzer, 'Entwurf löschen');
    const frage = await screen.findByRole('dialog');
    await nutzer.click(within(frage).getByRole('button', { name: 'Entwurf löschen' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Der Entwurf wurde nicht gelöscht.',
    );
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/4');
  });
});

describe('RechnungPage — die Rechnung stellen (Kriterien 5 und 13, Issue #186)', () => {
  it('fragt vor dem Stellen nach und nennt den Bruttobetrag', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, GESPEICHERT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const frage = await frageOeffnen(nutzer);

    expect(frage).toHaveAccessibleName('Rechnung stellen');
    expect(frage).toHaveTextContent('11.424,00 €');
    expect(frage).toHaveTextContent('weder geändert noch gelöscht');
  });

  it('stellt nicht, wenn die Rueckfrage abgebrochen wird, und gibt den Fokus zurueck', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESPEICHERT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const frage = await frageOeffnen(nutzer);
    await nutzer.click(within(frage).getByRole('button', { name: 'Abbrechen' }));

    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(stellenTaste()).toHaveFocus();
  });

  it('stellt nicht, wenn die Rueckfrage mit Escape geschlossen wird', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESPEICHERT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await frageOeffnen(nutzer);
    await nutzer.keyboard('{Escape}');

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(stellenTaste()).toHaveFocus();
  });

  it('zeigt nach der Bestaetigung die gestellte Rechnung mit ihrer Nummer', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, GESPEICHERT), [WEG_STELLEN]: json(200, GESTELLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Rechnung 0001-2026' }),
    ).toBeInTheDocument();
  });

  it('schickt ungespeicherte Aenderungen vor dem Stellen hinaus', async () => {
    const nutzer = userEvent.setup();
    const reihenfolge: string[] = [];
    let gesendet: unknown;
    fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_AENDERN]: (rumpf) => {
        gesendet = alsJson(rumpf);
        reihenfolge.push('PUT');
        return json(200, GESPEICHERT)();
      },
      [WEG_STELLEN]: () => {
        reihenfolge.push('POST');
        return json(200, GESTELLT)();
      },
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '80');
    await stelle(nutzer);

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Rechnung 0001-2026' }),
    ).toBeInTheDocument();
    expect(reihenfolge).toEqual(['PUT', 'POST']);
    expect(gesendet).toEqual({
      rechnungDatum: '2026-10-01',
      leistungszeitraum: 'Oktober 2026',
      positionen: [
        { angebotPositionId: 11, bezeichnung: 'Entwicklung', menge: '80.00' },
        { angebotPositionId: 12, bezeichnung: 'Konzept', menge: '0.00' },
      ],
      steuerbefreiung: null,
    });
  });

  it('stellt nicht, wenn das Speichern davor scheitert', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_AENDERN]: problem(503, 'kaputt'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '80');
    await nutzer.click(stellenTaste());

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Rechnung wurde nicht gespeichert.',
    );
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    // Nur das Lesen und das gescheiterte Speichern — kein Stellen.
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('zeigt bei 422 die fehlenden Angaben mit den zwei Verweisen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, GESPEICHERT),
      [WEG_STELLEN]: problem(422, 'Fuer das Stellen fehlen Pflichtangaben.', {
        strasse: ['Diese Angabe ist fuer eine Rechnung noetig.'],
        iban: ['Diese Angabe ist fuer eine Rechnung noetig.'],
        kontoinhaber: ['Diese Angabe ist fuer eine Rechnung noetig.'],
        'firma.ort': ['Diese Angabe ist fuer eine Rechnung noetig.'],
        zukunft: ['Etwas Neues fehlt.'],
      }),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);
    const hinweis = await screen.findByTestId('rechnung-pflichtangaben');

    expect(within(hinweis).getByText(/^Straße und Hausnummer —/u)).toBeInTheDocument();
    // Die Bankverbindung in Feldern (Plan #461, E17): IBAN und Kontoinhaber mit ihrem Wort.
    expect(within(hinweis).getByText(/^IBAN —/u)).toBeInTheDocument();
    expect(within(hinweis).getByText(/^Kontoinhaber —/u)).toBeInTheDocument();
    expect(within(hinweis).getByText(/^Ort der Firma —/u)).toBeInTheDocument();
    // Ein Feld, das diese Oberflaeche nicht kennt, steht mit seinem Namen da statt zu fehlen.
    expect(within(hinweis).getByText('zukunft — Etwas Neues fehlt.')).toBeInTheDocument();
    expect(within(hinweis).getByRole('link', { name: 'Eigene Angaben' })).toHaveAttribute(
      'href',
      '/eigene-angaben',
    );
    expect(within(hinweis).getByRole('link', { name: 'Adler AG' })).toHaveAttribute(
      'href',
      '/firmen/5',
    );
  });

  it('zeigt bei 409 die Meldung des Servers', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, GESPEICHERT),
      [WEG_STELLEN]: problem(409, 'Der Zustand der Rechnung lässt diesen Schritt nicht zu.'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Der Zustand der Rechnung lässt diesen Schritt nicht zu.',
    );
  });

  it('zeigt bei 422 ausserhalb des Umfangs den Grund des Servers (Plan #461, E18)', async () => {
    const nutzer = userEvent.setup();
    const grund =
      'Diese Rechnung kann fb.crm nicht als E-Rechnung stellen: Der Kunde sitzt nicht in Deutschland. ' +
      'Für einen Kunden außerhalb Deutschlands unter „Mehrwertsteuer“ einen Grund wählen.';
    fetchNachPfad({
      [WEG]: json(200, GESPEICHERT),
      [WEG_STELLEN]: problem(422, grund),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);

    expect(await screen.findByRole('alert')).toHaveTextContent(grund);
    expect(screen.queryByTestId('rechnung-pflichtangaben')).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall des Weges beim Stellen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, GESPEICHERT),
      [WEG_STELLEN]: () => Promise.reject(new Error('Leitung weg')),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);

    expect(await screen.findByRole('alert')).toHaveTextContent('Die Rechnung wurde nicht gestellt.');
  });

  it('sperrt das Stellen ohne Position mit einer Menge ueber 0 und sagt warum', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(stellenTaste()).toBeDisabled();
    expect(screen.getByTestId('stellen-grund')).toHaveTextContent(
      'Ohne eine Position mit einer Menge über 0',
    );

    await trageEin(nutzer, 1, '80');

    expect(stellenTaste()).toBeEnabled();
    expect(screen.queryByTestId('stellen-grund')).not.toBeInTheDocument();
  });

  it('sperrt die Tasten, solange das Stellen laeuft', async () => {
    const nutzer = userEvent.setup();
    const haltend = haltenderWeg();
    fetchNachPfad({ [WEG]: json(200, GESPEICHERT), [WEG_STELLEN]: haltend.weg });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);

    expect(stellenTaste()).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Speichern' })).toBeDisabled();

    haltend.freigeben(json(200, GESTELLT));

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Rechnung 0001-2026' }),
    ).toBeInTheDocument();
  });
});

describe('RechnungPage — die gestellte Rechnung (Kriterien 14, 15 und 24)', () => {
  it('nennt sie mit ihrer Nummer und zeigt Datum, Zeitraum, Steuersatz und Zahlungsziel', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Rechnung 0001-2026' }),
    ).toBeInTheDocument();
    const stammdaten = screen.getByTestId('rechnung-stammdaten');
    expect(stammdaten).toHaveTextContent('01.10.2026');
    expect(stammdaten).toHaveTextContent('Oktober 2026');
    expect(stammdaten).toHaveTextContent('19,00 %');
    expect(stammdaten).toHaveTextContent('14 Tage');
  });

  it('stellt im Beleg den Kopf einer Zahlenspalte rechtsbuendig und die uebrigen links (Issue #286)', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    const tafel = within(await screen.findByRole('table', { name: 'Positionen' }));

    for (const name of ['Anzahl', 'Einzelpreis', 'Gesamtpreis']) {
      expect(tafel.getByRole('columnheader', { name })).toHaveStyle({ textAlign: 'right' });
    }
    for (const name of ['Einheit', 'Leistung']) {
      expect(tafel.getByRole('columnheader', { name })).toHaveStyle({ textAlign: 'left' });
    }
  });

  it('zeigt nur die abgerechneten Positionen mit Anzahl, Einheit, Text und Preisen', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    const tafel = await screen.findByRole('table', { name: 'Positionen' });
    const zeilen = within(tafel).getAllByRole('row');

    // Kopfzeile und genau eine Position: „Konzept" traegt die Menge 0 und gehoert nicht dazu.
    expect(zeilen).toHaveLength(2);
    expect(zeilen[1]).toHaveTextContent('80,00');
    expect(zeilen[1]).toHaveTextContent('Stunde');
    expect(zeilen[1]).toHaveTextContent('Entwicklung');
    expect(zeilen[1]).toHaveTextContent('120,00 €');
    expect(zeilen[1]).toHaveTextContent('9.600,00 €');
    expect(screen.getByTestId('rechnung-netto')).toHaveTextContent('9.600,00 €');
    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('1.824,00 €');
    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('19,00 %');
    expect(screen.getByTestId('rechnung-brutto')).toHaveTextContent('11.424,00 €');
  });

  it('bietet genau eine Kupfertaste „Herunterladen" auf das Dokument', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    const verweis = await screen.findByRole('link', { name: 'Herunterladen' });

    expect(verweis).toHaveAttribute('href', '/api/rechnungen/4/dokument');
    expect(verweis).toHaveAttribute('download');
    expect(kupfertasten().map((taste) => taste.textContent)).toEqual(['Herunterladen']);
  });

  it('zeigt keine Eingabefelder, kein Speichern und kein Loeschen', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(screen.queryAllByRole('textbox')).toEqual([]);
    expect(screen.queryByRole('button', { name: 'Speichern' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Rechnung stellen' })).not.toBeInTheDocument();
    // Das Menue ⋯ bietet an der gestellten Rechnung nur noch das Storno an (#525).
    await userEvent.setup().click(
      screen.getByRole('button', { name: 'Aktionen für diese Rechnung' }),
    );
    expect(
      (await screen.findAllByRole('menuitem')).map((eintrag) => eintrag.textContent),
    ).toEqual(['Stornieren']);
  });

  it('nennt fehlenden Zeitraum und fehlendes Zahlungsziel als Wort', async () => {
    fetchNachPfad({
      [WEG]: json(200, { ...GESTELLT, leistungszeitraum: null, zahlungszielTage: null }),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const stammdaten = screen.getByTestId('rechnung-stammdaten');

    expect(stammdaten).toHaveTextContent('nicht angegeben');
    expect(stammdaten).toHaveTextContent('nicht festgelegt');
  });
});

describe('RechnungPage — der Ausgang der Forderung (Issue #253)', () => {
  /** Die Tasten der Kopfkarte in ihrer Reihenfolge. */
  function aktionen(): readonly (string | null)[] {
    // Das Menue ⋯ zaehlt nicht mit: Es traegt keine Aufschrift, sondern einen Namen (#525).
    return within(screen.getByTestId('rechnung-aktionen'))
      .getAllByRole('button')
      .filter((taste) => !taste.hasAttribute('aria-haspopup'))
      .map((taste) => taste.textContent);
  }

  it('bietet an der gestellten Rechnung „Als bezahlt markieren" und „Abschreiben"', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(aktionen()).toEqual(['Als bezahlt markieren', 'Abschreiben']);
    expect(screen.queryByRole('button', { name: 'Zurück auf gestellt' })).not.toBeInTheDocument();
  });

  it('setzt sie nach dem Zahlungsdatum auf bezahlt und zeigt danach den neuen Zustand', async () => {
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_ZUSTAND]: json(200, BEZAHLT) });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await markiereBezahlt(nutzer, '2026-10-20');

    expect(await screen.findByText('Bezahlt')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/zustand',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({ zustand: 'BEZAHLT', bezahltAm: '2026-10-20' }),
      }),
    );
  });

  it('fragt vor dem Abschreiben nach und schickt erst nach der Bestaetigung', async () => {
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_ZUSTAND]: json(200, ABGESCHRIEBEN),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Abschreiben' }));
    const frage = await screen.findByRole('dialog');

    // Solange die Rueckfrage offen ist, ging nichts hinaus.
    expect(fetchMock).not.toHaveBeenCalledWith('/api/rechnungen/4/zustand', expect.anything());

    await nutzer.click(within(frage).getByRole('button', { name: 'Abschreiben' }));

    expect(await screen.findByText('Abgeschrieben')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/zustand',
      expect.objectContaining({ body: JSON.stringify({ zustand: 'ABGESCHRIEBEN' }) }),
    );
  });

  it('schickt nichts, wenn die Rueckfrage vor dem Abschreiben abgebrochen wird', async () => {
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESTELLT) });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Abschreiben' }));
    const frage = await screen.findByRole('dialog');
    await nutzer.click(within(frage).getByRole('button', { name: 'Abbrechen' }));

    expect(fetchMock).not.toHaveBeenCalledWith('/api/rechnungen/4/zustand', expect.anything());
  });

  it.each([
    ['BEZAHLT', BEZAHLT],
    ['ABGESCHRIEBEN', ABGESCHRIEBEN],
  ])('bietet an einer %s-Rechnung „Zurück auf gestellt"', async (_zustand, antwort) => {
    const fetchMock = fetchNachPfad({ [WEG]: json(200, antwort), [WEG_ZUSTAND]: json(200, GESTELLT) });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(aktionen()).toEqual(['Zurück auf gestellt']);

    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));

    expect(await screen.findByText('Gestellt')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/zustand',
      expect.objectContaining({ body: JSON.stringify({ zustand: 'GESTELLT' }) }),
    );
  });

  it('zeigt die Leseansicht samt Download auch an einer bezahlten Rechnung', async () => {
    fetchNachPfad({ [WEG]: json(200, BEZAHLT) });

    renderSeite();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Rechnung 0001-2026' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Herunterladen' })).toHaveAttribute(
      'href',
      '/api/rechnungen/4/dokument',
    );
    expect(screen.queryAllByRole('textbox')).toEqual([]);
  });

  it('zeigt einen abgewiesenen Uebergang als Meldung und bleibt stehen', async () => {
    fetchNachPfad({
      [WEG]: json(200, BEZAHLT),
      [WEG_ZUSTAND]: problem(409, 'Der Zustand der Rechnung laesst diesen Schritt nicht zu.'),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));

    expect(
      await screen.findByText('Der Zustand der Rechnung laesst diesen Schritt nicht zu.'),
    ).toBeInTheDocument();
    // Die Seite steht weiter, der Zustand ist unveraendert.
    expect(screen.getByText('Bezahlt')).toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Umstellen mit eigenem Satz', async () => {
    fetchNachPfad({ [WEG]: json(200, BEZAHLT), [WEG_ZUSTAND]: () => Promise.reject(new Error('weg')) });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));

    expect(
      await screen.findByText('Der Zustand wurde nicht geändert. Bitte später erneut versuchen.'),
    ).toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Markieren als bezahlt im Dialog', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_ZUSTAND]: () => Promise.reject(new Error('weg')) });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await markiereBezahlt(nutzer);

    expect(
      await within(dialog).findByText('Das Zahlungsdatum konnte nicht gespeichert werden.'),
    ).toBeInTheDocument();
  });
});

describe('RechnungPage — je Rolle (Kriterium 10 von #409, Plan #414, A10)', () => {
  it('zeigt ReadOnly den Entwurf ohne „Speichern", „Rechnung stellen" und „Entwurf löschen"', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();

    expect(await screen.findByRole('table', { name: 'Positionen' })).toBeInTheDocument();
    expect(screen.queryByTestId('rechnung-aktionen')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Speichern' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Rechnung stellen' })).not.toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Aktionen für diese Rechnung' }),
    ).not.toBeInTheDocument();
  });

  it.each([
    ['GESTELLT', GESTELLT],
    ['BEZAHLT', BEZAHLT],
    ['ABGESCHRIEBEN', ABGESCHRIEBEN],
  ])('zeigt ReadOnly die Rechnung im Zustand %s nur mit „Herunterladen" (E4)', async (_, rechnung) => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG]: json(200, rechnung) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    const aktionen = within(screen.getByTestId('rechnung-aktionen'));
    expect(aktionen.queryAllByRole('button')).toHaveLength(0);
    expect(aktionen.getByRole('link', { name: 'Herunterladen' })).toHaveAttribute(
      'href',
      '/api/rechnungen/4/dokument',
    );
  });

  it('zeigt einem Employee am Entwurf „Speichern" und „Rechnung stellen"', async () => {
    alsRolle('EMPLOYEE');
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();

    expect(await screen.findByRole('button', { name: 'Speichern' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rechnung stellen' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Aktionen für diese Rechnung' })).toBeInTheDocument();
  });

  it('zeigt einem Employee an der gestellten Rechnung den Ausgang der Forderung', async () => {
    alsRolle('EMPLOYEE');
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();

    expect(await screen.findByRole('button', { name: 'Als bezahlt markieren' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Abschreiben' })).toBeInTheDocument();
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

/** Die Abweisung an einem inzwischen geloeschten Entwurf (#411, Kriterium 6; Plan #415, E16). */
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

/** Die Bedingungskoepfe aller Aufrufe des Wegs, in ihrer Reihenfolge. */
function vorgelegteStaende(
  fetchMock: ReturnType<typeof fetchNachPfad>,
  schluessel: string,
): (string | undefined)[] {
  const [methode, pfad] = schluessel.split(' ');
  return fetchMock.mock.calls
    .filter(([ziel, init]) => ziel === pfad && init?.method === methode)
    .map(([, init]) => (init?.headers as Record<string, string> | undefined)?.['If-Match']);
}

describe('RechnungPage — gleichzeitig arbeiten (#411, Kriterien 1 bis 5; Plan #415)', () => {
  /** Annas Stand: Sie hat die Menge der ersten Position inzwischen auf 60 gesetzt. */
  const ANNAS_STAND = {
    ...GESPEICHERT,
    netto: 7200,
    steuer: 1368,
    brutto: 8568,
    zeilen: [{ ...ZEILE_STUNDEN, menge: 60 }, ZEILE_PAUSCHAL],
    version: 5,
  };

  it('legt beim Speichern den gezeigten Stand als If-Match vor, danach den der Antwort', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_AENDERN]: nacheinander(json(200, GESPEICHERT), json(200, { ...GESPEICHERT, version: 5 })),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '80');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));
    await screen.findByText('Gespeichert.');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    await waitFor(() => {
      expect(vorgelegteStaende(fetchMock, WEG_AENDERN)).toEqual(['"3"', '"4"']);
    });
  });

  it('legt beim Stellen den Stand des gezeigten Entwurfs vor', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESPEICHERT), [WEG_STELLEN]: json(200, GESTELLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);
    await screen.findByRole('heading', { level: 1, name: 'Rechnung 0001-2026' });

    expect(vorgelegteStaende(fetchMock, WEG_STELLEN)).toEqual(['"4"']);
  });

  it('legt beim Stellen nach dem Sichern ungespeicherter Aenderungen den neuen Stand vor', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, ENTWURF),
      [WEG_AENDERN]: json(200, GESPEICHERT),
      [WEG_STELLEN]: json(200, GESTELLT),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '80');
    await stelle(nutzer);
    await screen.findByRole('heading', { level: 1, name: 'Rechnung 0001-2026' });

    expect(vorgelegteStaende(fetchMock, WEG_AENDERN)).toEqual(['"3"']);
    expect(vorgelegteStaende(fetchMock, WEG_STELLEN)).toEqual(['"4"']);
  });

  it('legt beim Ausgang der Forderung den Stand der gestellten Rechnung vor', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_ZUSTAND]: json(200, BEZAHLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await markiereBezahlt(nutzer);
    await screen.findByText('Bezahlt');

    expect(vorgelegteStaende(fetchMock, WEG_ZUSTAND)).toEqual(['"5"']);
  });

  it('Szenario: Rechnung auf veraltetem Stand stellen', async () => {
    // Manfred hat den Entwurf geoeffnet; Anna hat inzwischen eine Menge geaendert.
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESPEICHERT), [WEG_STELLEN]: abweisung('Anna') });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);

    // Nichts ist gestellt, und Manfred liest, dass Anna den Entwurf inzwischen geaendert hat.
    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent('Nicht ausgeführt');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(meldung).not.toHaveTextContent('Bitte später erneut versuchen');
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Rechnung (Entwurf)' })).toBeInTheDocument();
    expect(mengenfeld(1)).toHaveValue('80,00');
    expect(vorgelegteStaende(fetchMock, WEG_STELLEN)).toEqual(['"4"']);
  });

  it('Szenario: abgewiesenes Speichern — die Eingaben bleiben, Neu laden stellt sie daneben', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: nacheinander(json(200, GESPEICHERT), json(200, ANNAS_STAND)),
      [WEG_AENDERN]: nacheinander(abweisung('Anna'), json(200, { ...ANNAS_STAND, version: 6 })),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '90');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    // Abgewiesen: Die Meldung nennt Anna, und die eigene Menge steht weiter im Feld.
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Anna hat diesen Eintrag inzwischen geändert (10:42).',
    );
    expect(mengenfeld(1)).toHaveValue('90');

    // Neu laden: Annas Stand steht in der Maske, die eigenen Werte daneben zum Kopieren.
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));
    await waitFor(() => {
      expect(mengenfeld(1)).toHaveValue('60,00');
    });
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    const eigene = screen.getByRole('region', { name: 'Deine Eingaben' });
    expect(eigene).toHaveTextContent('Leistungszeitraum');
    expect(eigene).toHaveTextContent('Oktober 2026');
    expect(eigene).toHaveTextContent('Entwicklung · 90 Stunde');

    // Auf Annas Stand geht das Speichern durch; Verwerfen raeumt die eigenen Werte ab.
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));
    await screen.findByText('Gespeichert.');
    expect(vorgelegteStaende(fetchMock, WEG_AENDERN)).toEqual(['"4"', '"5"']);
    await nutzer.click(within(eigene).getByRole('button', { name: 'Verwerfen' }));
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
  });

  it('Szenario: abgewiesenes Abschreiben — die Konfliktmeldung steht ueber dem Beleg', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: nacheinander(json(200, GESTELLT), json(200, BEZAHLT)),
      [WEG_ZUSTAND]: abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Abschreiben' }));
    const frage = await screen.findByRole('dialog');
    await nutzer.click(within(frage).getByRole('button', { name: 'Abschreiben' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Anna hat diesen Eintrag inzwischen geändert (10:42).',
    );
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));

    // Annas Stand: bereits bezahlt; eigene Eingaben gibt es am Beleg nicht.
    expect(await screen.findByText('Bezahlt')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
  });

  it('Szenario: abgewiesenes Markieren als bezahlt — die Meldung steht im Dialog, das Datum bleibt', async () => {
    // #507, Kriterium 18: Anna hat die Rechnung inzwischen selbst als bezahlt markiert.
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: nacheinander(json(200, GESTELLT), json(200, { ...BEZAHLT, bezahltAm: '2026-10-18' })),
      [WEG_ZUSTAND]: abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await markiereBezahlt(nutzer, '2026-10-20');

    // Die Meldung steht im Dialog, nicht ueber der Kopfkarte; das eingegebene Datum bleibt.
    const meldung = await within(dialog).findByRole('alert');
    expect(meldung).toHaveTextContent('Nicht ausgeführt');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(screen.getAllByRole('alert')).toEqual([meldung]);
    expect(within(dialog).getByLabelText(/Zahlungsdatum/u)).toHaveValue('2026-10-20');
    expect(vorgelegteStaende(fetchMock, WEG_ZUSTAND)).toEqual(['"5"']);

    // „Neu laden" holt Annas Stand und schliesst den Dialog; die Taste passt nicht mehr.
    await nutzer.click(within(dialog).getByRole('button', { name: 'Neu laden' }));
    expect(await screen.findByText('Bezahlt')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.getByTestId('rechnung-stammdaten')).toHaveTextContent('Bezahlt am18.10.2026');
    expect(
      screen.queryByRole('button', { name: 'Als bezahlt markieren' }),
    ).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Neu laden und laesst die Konfliktmeldung stehen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: nacheinander(json(200, GESPEICHERT), problem(503, 'kaputt')),
      [WEG_STELLEN]: abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    expect(
      await screen.findByText(
        'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
  });
});

describe('RechnungPage — inzwischen geloescht (#411, Kriterium 6; Plan #415, E16, E17)', () => {
  /** Waehlt „Entwurf löschen" und bestaetigt die Rueckfrage. */
  async function loescheDenEntwurf(nutzer: ReturnType<typeof userEvent.setup>) {
    await waehle(nutzer, 'Entwurf löschen');
    const frage = await screen.findByRole('dialog');
    await nutzer.click(within(frage).getByRole('button', { name: 'Entwurf löschen' }));
  }

  it('Szenario: abgewiesenes Speichern am geloeschten Entwurf — Zur Übersicht, die Eingaben bleiben sichtbar', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESPEICHERT), [WEG_AENDERN]: geloescht('Anna') });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '90');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    // Abgewiesen: Anna hat geloescht; statt „Neu laden" fuehrt der Weg zur Uebersicht.
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Anna hat diesen Eintrag inzwischen gelöscht (10:42).',
    );
    expect(screen.getByRole('link', { name: 'Zur Übersicht' })).toHaveAttribute('href', '/rechnungen');
    expect(screen.queryByRole('button', { name: 'Neu laden' })).not.toBeInTheDocument();

    // Die eigenen Werte stehen weiter in der Maske und daneben zum Kopieren.
    expect(mengenfeld(1)).toHaveValue('90');
    const eigene = screen.getByRole('region', { name: 'Deine Eingaben' });
    expect(eigene).toHaveTextContent('Leistungszeitraum');
    expect(eigene).toHaveTextContent('Oktober 2026');
    expect(eigene).toHaveTextContent('Entwicklung · 90 Stunde');
    expect(vorgelegteStaende(fetchMock, WEG_AENDERN)).toEqual(['"4"']);
  });

  it('weist das Loeschen eines inzwischen geloeschten Entwurfs ab und bleibt auf der Rechnung', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, ENTWURF), [WEG_LOESCHEN]: geloescht('Anna') });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await loescheDenEntwurf(nutzer);

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Anna hat diesen Eintrag inzwischen gelöscht (10:42).',
    );
    expect(screen.getByRole('link', { name: 'Zur Übersicht' })).toHaveAttribute('href', '/rechnungen');
    expect(screen.getByRole('region', { name: 'Deine Eingaben' })).toBeInTheDocument();
    expect(screen.queryByText('Der Entwurf wurde nicht gelöscht.')).not.toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/4');
  });

  it('weist das Loeschen eines inzwischen geaenderten Entwurfs ab und bietet Neu laden', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, ENTWURF), [WEG_LOESCHEN]: abweisung('Anna') });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await loescheDenEntwurf(nutzer);

    // Nichts ist geloescht: die Meldung nennt Annas Aenderung, die Seite bleibt.
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Anna hat diesen Eintrag inzwischen geändert (10:42).',
    );
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/4');
  });

  it('zeigt am Beleg nach einer Abweisung als geloescht keine eigenen Eingaben', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_ZUSTAND]: geloescht('Anna') });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await markiereBezahlt(nutzer);

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'Anna hat diesen Eintrag inzwischen gelöscht (10:42).',
    );
    expect(within(dialog).getByRole('link', { name: 'Zur Übersicht' })).toHaveAttribute(
      'href',
      '/rechnungen',
    );
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
  });
});

describe('RechnungPage — stornieren (#509; Plan #514, E11, E12)', () => {
  const WEG_STORNO = 'POST /api/rechnungen/4/storno';
  const GRUND = 'falscher Empfänger';
  const VERWEIS_STORNO = { id: 8, nummer: '0002-2026', datum: '2026-11-03' };
  const VERWEIS_URSPRUNG = { id: 4, nummer: '0001-2026', datum: '2026-10-01' };

  /** Die stornierte Rechnung: Sie nennt ihre Stornorechnung und den Grund. */
  const STORNIERT = {
    ...GESTELLT,
    zustand: 'STORNIERT',
    version: 6,
    stornoGrund: GRUND,
    stornorechnung: VERWEIS_STORNO,
  };

  /** Die Stornorechnung: Sie nennt ihren Ursprung und traegt die Betraege mit Minus. */
  const STORNORECHNUNG = {
    ...GESTELLT,
    id: 8,
    zustand: 'STORNORECHNUNG',
    nummer: '0002-2026',
    rechnungDatum: '2026-11-03',
    netto: -9600,
    steuer: -1824,
    brutto: -11424,
    zeilen: [{ ...ZEILE_STUNDEN, menge: -80 }, ZEILE_PAUSCHAL],
    version: 0,
    stornoGrund: GRUND,
    ursprung: VERWEIS_URSPRUNG,
  };

  /** Die Zeile der Uebersicht zu einer Rechnung der Seite. */
  function uebersichtszeile(rechnung: {
    readonly id: number;
    readonly nummer: string;
    readonly firmaId: number;
    readonly firmaName: string;
    readonly rechnungDatum: string;
    readonly brutto: number;
    readonly zustand: string;
  }) {
    return {
      id: rechnung.id,
      nummer: rechnung.nummer,
      firmaId: rechnung.firmaId,
      firmaName: rechnung.firmaName,
      rechnungDatum: rechnung.rechnungDatum,
      brutto: rechnung.brutto,
      zustand: rechnung.zustand,
      nachgetragen: false,
      dokument: true,
      faelligAm: null,
      ueberfaellig: false,
      bezahltAm: null,
      erinnertAm: null,
    };
  }

  /** Die Seite samt Uebersicht „Rechnungen", damit der Weg von dort herueber geht. */
  function renderMitUebersicht(adresse: string) {
    return renderMitTheme(
      <MemoryRouter initialEntries={[adresse]}>
        <KopfPfadProvider>
          <Routes>
            <Route path="/rechnungen" element={<RechnungenPage />} />
            <Route path="/rechnungen/:rechnungId" element={<RechnungPage />} />
          </Routes>
        </KopfPfadProvider>
      </MemoryRouter>,
    );
  }

  /** Oeffnet „Stornieren" im Menue ⋯ und gibt den Dialog heraus. */
  async function stornofrage(nutzer: ReturnType<typeof userEvent.setup>): Promise<HTMLElement> {
    await waehle(nutzer, 'Stornieren');
    return screen.findByRole('dialog');
  }

  /** Die Angaben des Kopfes als Text. */
  function kopf(): HTMLElement {
    return screen.getByTestId('rechnung-angaben');
  }

  test('Szenario: Eine bezahlte Rechnung hat keine Taste', async () => {
    fetchNachPfad({ [WEG]: json(200, BEZAHLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(
      screen.queryByRole('button', { name: 'Aktionen für diese Rechnung' }),
    ).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Stornieren' })).not.toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: 'Stornieren' })).not.toBeInTheDocument();
  });

  test('Szenario: Nach „Zurück auf gestellt“ lässt sie sich stornieren', async () => {
    fetchNachPfad({ [WEG]: json(200, BEZAHLT), [WEG_ZUSTAND]: json(200, GESTELLT) });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));
    await screen.findByText('Gestellt');
    await nutzer.click(screen.getByRole('button', { name: 'Aktionen für diese Rechnung' }));

    expect(await screen.findByRole('menuitem', { name: 'Stornieren' })).toBeInTheDocument();
  });

  test('Szenario: ReadOnly sieht nur', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({
      'GET /api/rechnungen': json(200, {
        rechnungen: [uebersichtszeile(STORNORECHNUNG), uebersichtszeile(STORNIERT)],
      }),
      [WEG]: json(200, STORNIERT),
      'GET /api/rechnungen/8': json(200, STORNORECHNUNG),
    });
    const nutzer = userEvent.setup();

    renderMitUebersicht('/rechnungen');
    const tafel = await screen.findByRole('table', { name: 'Rechnungen' });
    expect(within(tafel).getByText('Storniert')).toBeInTheDocument();
    expect(within(tafel).getByText('Stornorechnung')).toBeInTheDocument();

    // Die stornierte Rechnung: Kennzeichen, Verweis auf die Stornorechnung und der Grund.
    await nutzer.click(within(tafel).getByRole('link', { name: '0001-2026' }));
    await screen.findByRole('heading', { level: 1, name: 'Rechnung 0001-2026' });
    expect(within(kopf()).getByText('Storniert')).toBeInTheDocument();
    expect(within(kopf()).getByText(GRUND)).toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Aktionen für diese Rechnung' }),
    ).not.toBeInTheDocument();

    // Die Stornorechnung: Kennzeichen, Verweis zurueck und derselbe Grund.
    await nutzer.click(within(kopf()).getByRole('link', { name: '0002-2026 vom 03.11.2026' }));
    await screen.findByRole('heading', { level: 1, name: 'Rechnung 0002-2026' });
    expect(within(kopf()).getByText('Stornorechnung')).toBeInTheDocument();
    expect(within(kopf()).getByText(GRUND)).toBeInTheDocument();
    expect(within(kopf()).getByRole('link', { name: '0001-2026 vom 01.10.2026' })).toHaveAttribute(
      'href',
      '/rechnungen/4',
    );
    expect(screen.queryAllByRole('button')).toEqual([]);
  });

  it('zeigt ReadOnly an einer gestellten Rechnung kein Menue ⋯ mit „Stornieren" (Kriterium 20)', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(
      screen.queryByRole('button', { name: 'Aktionen für diese Rechnung' }),
    ).not.toBeInTheDocument();
  });

  test('Szenario: Stornieren, nachdem eine Kollegin bezahlt markiert hat', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: nacheinander(json(200, GESTELLT), json(200, BEZAHLT)),
      [WEG_STORNO]: abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await stornofrage(nutzer);
    await nutzer.type(within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' }), GRUND);
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    // Abgewiesen: Die Meldung nennt Anna und die Uhrzeit, der Grund bleibt stehen.
    const meldung = await within(dialog).findByRole('alert');
    expect(meldung).toHaveTextContent('Nicht ausgeführt');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' })).toHaveValue(GRUND);
    expect(vorgelegteStaende(fetchMock, WEG_STORNO)).toEqual(['"5"']);
    // Keine Stornorechnung: Die Rechnung steht unveraendert auf „Gestellt".
    expect(within(kopf()).queryByText('Storniert')).not.toBeInTheDocument();

    // „Neu laden" holt Annas Stand; danach passt die Taste nicht mehr.
    await nutzer.click(within(dialog).getByRole('button', { name: 'Neu laden' }));
    expect(await within(kopf()).findByText('Bezahlt')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Aktionen für diese Rechnung' }),
    ).not.toBeInTheDocument();
  });

  it('storniert nach der Bestaetigung und zeigt die Rechnung neu mit Verweis und Grund', async () => {
    const nutzer = userEvent.setup();
    let rumpf: unknown = null;
    fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_STORNO]: (gesendet) => {
        rumpf = alsJson(gesendet);
        return json(200, STORNIERT)();
      },
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await stornofrage(nutzer);
    expect(dialog).toHaveTextContent('11.424,00 €');
    await nutzer.type(within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' }), GRUND);
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    expect(await within(kopf()).findByText('Storniert')).toBeInTheDocument();
    expect(rumpf).toEqual({ grund: GRUND });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(within(kopf()).getByRole('link', { name: '0002-2026 vom 03.11.2026' })).toHaveAttribute(
      'href',
      '/rechnungen/8',
    );
    expect(within(kopf()).getByText(GRUND)).toBeInTheDocument();
    // Keine Zustandstasten und kein Menue mehr; „Herunterladen" bleibt.
    expect(within(screen.getByTestId('rechnung-aktionen')).queryAllByRole('button')).toEqual([]);
    expect(screen.getByRole('link', { name: 'Herunterladen' })).toBeInTheDocument();
  });

  it('schickt nichts, wenn der Dialog abgebrochen wird', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await stornofrage(nutzer);
    await nutzer.click(within(dialog).getByRole('button', { name: 'Abbrechen' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(fetchMock).not.toHaveBeenCalledWith('/api/rechnungen/4/storno', expect.anything());
    expect(within(kopf()).getByText('Gestellt')).toBeInTheDocument();
  });

  it('zeigt bei 422 die fehlenden Absenderangaben, im Dialog und danach ueber dem Beleg', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_STORNO]: problem(422, 'Fuer das Stornieren fehlen Pflichtangaben.', {
        steuernummer: ['Diese Angabe ist fuer eine Rechnung noetig.'],
      }),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await stornofrage(nutzer);
    await nutzer.type(within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' }), GRUND);
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    const imDialog = await within(dialog).findByTestId('rechnung-pflichtangaben');
    expect(imDialog).toHaveTextContent('Für das Stornieren fehlen noch Angaben:');
    expect(within(imDialog).getByText(/^Steuernummer —/u)).toBeInTheDocument();
    expect(within(imDialog).getByRole('link', { name: 'Eigene Angaben' })).toHaveAttribute(
      'href',
      '/eigene-angaben',
    );
    // Der Empfaenger ist festgeschrieben; zu ergaenzen gibt es nur die eigenen Angaben.
    expect(within(imDialog).queryByRole('link', { name: 'Adler AG' })).not.toBeInTheDocument();
    expect(within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' })).toHaveValue(GRUND);

    await nutzer.click(within(dialog).getByRole('button', { name: 'Abbrechen' }));
    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(screen.getByTestId('rechnung-pflichtangaben')).toHaveTextContent('Steuernummer');
    expect(within(kopf()).getByText('Gestellt')).toBeInTheDocument();
  });

  it('zeigt „Nummer schon vergeben" als Meldung wie beim Stellen', async () => {
    const nutzer = userEvent.setup();
    const satz = 'Diese Rechnungsnummer ist schon vergeben: 0002-2026';
    fetchNachPfad({ [WEG]: json(200, GESTELLT), [WEG_STORNO]: problem(409, satz) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await stornofrage(nutzer);
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(satz);
    expect(screen.queryByTestId('rechnung-pflichtangaben')).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Stornieren mit eigenem Satz', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, GESTELLT),
      [WEG_STORNO]: () => Promise.reject(new Error('Leitung weg')),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await stornofrage(nutzer);
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent(
      'Die Rechnung wurde nicht storniert. Bitte später erneut versuchen.',
    );
  });

  it.each([
    ['STORNIERT', () => STORNIERT],
    ['STORNORECHNUNG', () => STORNORECHNUNG],
  ])('zeigt an %s keine Zustandstasten und kein Menue', async (_zustand, rechnung) => {
    fetchNachPfad({ [WEG]: json(200, rechnung()) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    const aktionen = within(screen.getByTestId('rechnung-aktionen'));
    expect(aktionen.queryAllByRole('button')).toEqual([]);
    expect(aktionen.getByRole('link', { name: 'Herunterladen' })).toBeInTheDocument();
  });

  it('zeigt an der Stornorechnung die Positionen und Summen mit Minus', async () => {
    fetchNachPfad({ [WEG]: json(200, STORNORECHNUNG) });

    renderSeite();
    const tafel = await screen.findByRole('table', { name: 'Positionen' });

    expect(within(tafel).getByText('Entwicklung')).toBeInTheDocument();
    expect(within(tafel).queryByText('Konzept')).not.toBeInTheDocument();
    expect(screen.getByTestId('zeile-betrag-11')).toHaveTextContent('-9.600,00 €');
    expect(screen.getByTestId('rechnung-brutto')).toHaveTextContent('-11.424,00 €');
  });

  it('zeigt keinen Grund, wo keiner festgehalten ist', async () => {
    fetchNachPfad({ [WEG]: json(200, { ...STORNIERT, stornoGrund: null }) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(within(kopf()).queryByText('Grund des Stornos')).not.toBeInTheDocument();
    expect(within(kopf()).getByText('Stornorechnung')).toBeInTheDocument();
  });
});

describe('RechnungPage — ohne Mehrwertsteuer (#542, Kriterien 1 bis 4, 9, 13; Plan #544, E3, E9, E14)', () => {
  const HINWEIS_EU = 'Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)';

  /** Der gespeicherte Entwurf mit dem EU-Grund: Der Server rechnet ihn mit 0 % (E3). */
  const ENTWURF_EU = {
    ...GESPEICHERT,
    steuerbefreiung: 'GESCHAEFTSKUNDE_EU',
    steuerhinweis: HINWEIS_EU,
    steuersatz: 0,
    steuer: 0,
    brutto: 9600,
  };

  /** Dieselbe Rechnung, gestellt. */
  const GESTELLT_EU = {
    ...ENTWURF_EU,
    zustand: 'GESTELLT',
    nummer: '0002-2026',
    zahlungszielTage: 14,
    version: 5,
  };

  /** Die Auswahl „Mehrwertsteuer" am Entwurf. */
  function auswahl(): HTMLElement {
    return screen.getByRole('combobox', { name: 'Mehrwertsteuer' });
  }

  /** Der gewaehlte Eintrag der Auswahl. */
  function gewaehlt(): HTMLElement {
    return within(auswahl()).getByRole('option', { selected: true });
  }

  it('bietet genau die vier Eintraege, „Mit Mehrwertsteuer" vorgewaehlt (Kriterium 1)', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(
      within(auswahl())
        .getAllByRole('option')
        .map((eintrag) => eintrag.textContent),
    ).toEqual([
      'Mit Mehrwertsteuer',
      'Ohne: Geschäftskunde im EU-Ausland',
      'Ohne: Kunde außerhalb der EU',
      'Ohne: Steuerfreie Bildungsleistung',
    ]);
    expect(gewaehlt()).toHaveAccessibleName('Mit Mehrwertsteuer');
    expect(auswahl()).toBeEnabled();
  });

  it('zeigt ReadOnly die gespeicherte Wahl, laesst sie aber nicht aendern (Kriterium 13, E14)', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG]: json(200, ENTWURF_EU) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(auswahl()).toBeDisabled();
    expect(gewaehlt()).toHaveAccessibleName('Ohne: Geschäftskunde im EU-Ausland');
  });

  it('laesst einen Employee waehlen (Kriterium 13)', async () => {
    alsRolle('EMPLOYEE');
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(auswahl()).toBeEnabled();
  });

  it('zeigt bei einem Grund eine einzige Summenzeile „Gesamtbetrag" mit dem Nettobetrag (Kriterium 2)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, GESPEICHERT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.selectOptions(auswahl(), 'Ohne: Kunde außerhalb der EU');

    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('Gesamtbetrag');
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('9.600,00 €');
    expect(screen.queryByTestId('rechnung-netto')).not.toBeInTheDocument();
    expect(screen.queryByTestId('rechnung-steuer')).not.toBeInTheDocument();
    expect(screen.queryByTestId('rechnung-brutto')).not.toBeInTheDocument();
  });

  it('schickt die Wahl beim Speichern mit', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown;
    fetchNachPfad({
      [WEG]: json(200, GESPEICHERT),
      [WEG_AENDERN]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...ENTWURF_EU, version: 5 })();
      },
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.selectOptions(auswahl(), 'Ohne: Geschäftskunde im EU-Ausland');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(gesendet).toMatchObject({ steuerbefreiung: 'GESCHAEFTSKUNDE_EU' });
    expect(gewaehlt()).toHaveAccessibleName('Ohne: Geschäftskunde im EU-Ausland');
  });

  it('schickt nach dem Zurueckstellen auf „Mit Mehrwertsteuer" keinen Grund mehr', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown;
    fetchNachPfad({
      [WEG]: json(200, ENTWURF_EU),
      [WEG_AENDERN]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...GESPEICHERT, version: 5 })();
      },
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.selectOptions(auswahl(), 'Mit Mehrwertsteuer');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(gesendet).toMatchObject({ steuerbefreiung: null });
  });

  it('behaelt den Grund eines steuerfreien Entwurfs, wenn nur ein anderes Feld geaendert wird (#560)', async () => {
    // Der Server liest ein fehlendes oder leeres Feld als „Mit Mehrwertsteuer" (E13): Schickte die
    // Seite die geladene Wahl nicht zurueck, machte schon ein neuer Leistungszeitraum den Entwurf
    // wieder steuerpflichtig.
    const nutzer = userEvent.setup();
    let gesendet: unknown;
    fetchNachPfad({
      [WEG]: json(200, ENTWURF_EU),
      [WEG_AENDERN]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...ENTWURF_EU, leistungszeitraum: 'November 2026', version: 5 })();
      },
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.clear(screen.getByLabelText(/^Leistungszeitraum/u));
    await nutzer.type(screen.getByLabelText(/^Leistungszeitraum/u), 'November 2026');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(gesendet).toMatchObject({
      leistungszeitraum: 'November 2026',
      steuerbefreiung: 'GESCHAEFTSKUNDE_EU',
    });
    expect(gewaehlt()).toHaveAccessibleName('Ohne: Geschäftskunde im EU-Ausland');
  });

  it('nennt in der Rueckfrage beim Stellen den Nettobetrag als Gesamtbetrag (Kriterium 2)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, ENTWURF_EU) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const frage = await frageOeffnen(nutzer);

    expect(frage).toHaveTextContent('9.600,00 €');
    expect(frage).not.toHaveTextContent('11.424,00 €');
  });

  it('sichert eine ungespeicherte Wahl vor der Rueckfrage und nennt den Betrag der Antwort', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown;
    fetchNachPfad({
      [WEG]: json(200, GESPEICHERT),
      [WEG_AENDERN]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...ENTWURF_EU, version: 5 })();
      },
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.selectOptions(auswahl(), 'Ohne: Geschäftskunde im EU-Ausland');
    const frage = await frageOeffnen(nutzer);

    expect(gesendet).toMatchObject({ steuerbefreiung: 'GESCHAEFTSKUNDE_EU' });
    expect(frage).toHaveTextContent('9.600,00 €');
  });

  it('rechnet nach dem ungespeicherten Zurueckstellen mit dem Satz der Einstellungen (E3)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, ENTWURF_EU) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('9.600,00 €');

    await nutzer.selectOptions(auswahl(), 'Mit Mehrwertsteuer');

    expect(screen.queryByTestId('rechnung-gesamtbetrag')).not.toBeInTheDocument();
    expect(screen.getByTestId('rechnung-netto')).toHaveTextContent('9.600,00 €');
    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('19,00 %');
    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('1.824,00 €');
    expect(screen.getByTestId('rechnung-brutto')).toHaveTextContent('11.424,00 €');
  });

  it('nennt die Wahl unter den eigenen Eingaben nach einer Abweisung als geloescht', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, GESPEICHERT),
      [WEG_AENDERN]: geloescht('Anna'),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.selectOptions(auswahl(), 'Ohne: Steuerfreie Bildungsleistung');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(eigene).toHaveTextContent('Mehrwertsteuer');
    expect(eigene).toHaveTextContent('Ohne: Steuerfreie Bildungsleistung');
  });

  it('nennt in der Ansicht der gestellten Rechnung die Wahl mit dem Grund (Kriterien 3 und 9)', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT_EU) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    const stammdaten = screen.getByTestId('rechnung-stammdaten');
    expect(within(stammdaten).getByText('Mehrwertsteuer')).toBeInTheDocument();
    expect(stammdaten).toHaveTextContent('Ohne Mehrwertsteuer — Geschäftskunde im EU-Ausland');
    expect(within(stammdaten).queryByText('Steuersatz')).not.toBeInTheDocument();
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('9.600,00 €');
    expect(screen.queryByTestId('rechnung-netto')).not.toBeInTheDocument();
    expect(screen.queryByTestId('rechnung-steuer')).not.toBeInTheDocument();
    expect(screen.queryByTestId('rechnung-brutto')).not.toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: 'Mehrwertsteuer' })).not.toBeInTheDocument();
  });

  it('nennt in der Ansicht einer Rechnung ohne Grund „Mit Mehrwertsteuer" und den Steuersatz (Kriterium 9)', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    const stammdaten = screen.getByTestId('rechnung-stammdaten');
    expect(stammdaten).toHaveTextContent('Mit Mehrwertsteuer');
    expect(within(stammdaten).getByText('Steuersatz')).toBeInTheDocument();
    expect(screen.getByTestId('rechnung-brutto')).toHaveTextContent('11.424,00 €');
    expect(screen.queryByTestId('rechnung-gesamtbetrag')).not.toBeInTheDocument();
  });

  it('nennt fehlende USt-IdNr. mit ihrem Wort in der Liste fehlender Angaben (Kriterium 4, E9)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, ENTWURF_EU),
      [WEG_STELLEN]: problem(422, 'Fuer das Stellen fehlen Pflichtangaben.', {
        umsatzsteuerId: ['Diese Angabe ist fuer eine Rechnung noetig.'],
        'firma.umsatzsteuerId': ['Diese Angabe ist fuer eine Rechnung noetig.'],
      }),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await stelle(nutzer);
    const hinweis = await screen.findByTestId('rechnung-pflichtangaben');

    expect(hinweis).toHaveTextContent('Für das Stellen fehlen noch Angaben:');
    expect(within(hinweis).getByText(/^USt-IdNr\. —/u)).toBeInTheDocument();
    expect(within(hinweis).getByText(/^USt-IdNr\. der Firma —/u)).toBeInTheDocument();
  });
});

describe('RechnungPage — Kleinunternehmer (#556, Kriterien 3, 4, 10, 11; Plan #608, E2, E5, E19)', () => {
  const SATZ_KLEINUNTERNEHMER =
    'Die Rechnung wird als Kleinunternehmer ohne Mehrwertsteuer gestellt (§ 19 UStG).';
  const HINWEIS_KLEINUNTERNEHMER =
    'Gemäß § 19 UStG wird keine Umsatzsteuer berechnet (Kleinunternehmer).';

  /** Eine Position zu 100,00 je Stunde — zehn Stunden sind die 1.000,00 € des Szenarios. */
  const ZEILE_HUNDERT = { ...ZEILE_STUNDEN, einzelpreis: 100 };

  /**
   * Der Entwurf, solange der Schalter eingeschaltet ist: Der Server rechnet ihn mit 0 (E4), und die
   * Antwort traegt die Betriebsart (E5). Die gespeicherte Wahl ist „Mit Mehrwertsteuer".
   */
  const ENTWURF_KU = {
    ...ENTWURF,
    zeilen: [ZEILE_HUNDERT, ZEILE_PAUSCHAL],
    steuersatz: 0,
    kleinunternehmer: true,
    faelligAm: null,
    ueberfaellig: false,
    tageUeberfaellig: null,
    bezahltAm: null,
  };

  /** Derselbe Entwurf mit zehn Stunden, gespeichert. */
  const GESPEICHERT_KU = {
    ...ENTWURF_KU,
    netto: 1000,
    steuer: 0,
    brutto: 1000,
    zeilen: [{ ...ZEILE_HUNDERT, menge: 10 }, ZEILE_PAUSCHAL],
    version: 4,
  };

  /** Dieselbe Rechnung, im Kleinunternehmer-Betrieb gestellt (E2). */
  const GESTELLT_KU = {
    ...GESPEICHERT_KU,
    zustand: 'GESTELLT',
    nummer: '0003-2026',
    zahlungszielTage: 14,
    steuerbefreiung: 'KLEINUNTERNEHMER',
    steuerhinweis: HINWEIS_KLEINUNTERNEHMER,
    version: 5,
  };

  /** Ein Entwurf mit gespeichertem EU-Grund bei eingeschaltetem Schalter: Der Grund wirkt nicht. */
  const ENTWURF_KU_EU = {
    ...GESPEICHERT_KU,
    steuerbefreiung: 'GESCHAEFTSKUNDE_EU',
    steuerhinweis: 'Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)',
  };

  it('Szenario: Erste Rechnung als Kleinunternehmer', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, ENTWURF_KU),
      [WEG_AENDERN]: json(200, GESPEICHERT_KU),
      [WEG_STELLEN]: json(200, GESTELLT_KU),
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    // Statt der Auswahl steht der Satz nach § 19 UStG.
    expect(screen.queryByRole('combobox', { name: 'Mehrwertsteuer' })).not.toBeInTheDocument();
    expect(screen.getByText(SATZ_KLEINUNTERNEHMER)).toBeInTheDocument();

    // Mitgetippt: eine einzige Summenzeile „Gesamtbetrag", keine Zeile fuer die Mehrwertsteuer.
    await trageEin(nutzer, 1, '10');
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('Gesamtbetrag');
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('1.000,00 €');
    expect(screen.queryByTestId('rechnung-netto')).not.toBeInTheDocument();
    expect(screen.queryByTestId('rechnung-steuer')).not.toBeInTheDocument();
    expect(screen.queryByTestId('rechnung-brutto')).not.toBeInTheDocument();

    // Die Rueckfrage nennt den Gesamtbetrag.
    const frage = await frageOeffnen(nutzer);
    expect(frage).toHaveTextContent('Die Rechnung über 1.000,00 € geht so hinaus.');
    await nutzer.click(within(frage).getByRole('button', { name: 'Rechnung stellen' }));

    // Gestellt: eine einzige Summenzeile „Gesamtbetrag" mit 1.000,00 € und keine Mehrwertsteuer.
    await screen.findByRole('heading', { level: 1, name: 'Rechnung 0003-2026' });
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('1.000,00 €');
    expect(screen.queryByTestId('rechnung-steuer')).not.toBeInTheDocument();
    expect(screen.queryByTestId('rechnung-brutto')).not.toBeInTheDocument();
  });

  it('Szenario: Der Mehrwertsteuersatz gilt wieder', async () => {
    // Der Schalter ist eingeschaltet, der gespeicherte Satz ist 19 %, und der Entwurf zeigt
    // „Gesamtbetrag". Dann schaltet ein C-Level den Schalter aus; dieselbe Antwort traegt danach
    // `kleinunternehmer: false` und rechnet wieder mit dem Satz der Einstellungen.
    fetchNachPfad({
      [WEG]: nacheinander(
        json(200, GESPEICHERT_KU),
        json(200, { ...GESPEICHERT_KU, steuersatz: 19, steuer: 190, brutto: 1190, kleinunternehmer: false }),
      ),
    });

    const { unmount } = renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('1.000,00 €');
    unmount();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(screen.queryByTestId('rechnung-gesamtbetrag')).not.toBeInTheDocument();
    expect(screen.getByTestId('rechnung-netto')).toHaveTextContent('1.000,00 €');
    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('Mehrwertsteuer 19,00 %');
    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('190,00 €');
    expect(screen.getByTestId('rechnung-brutto')).toHaveTextContent('1.190,00 €');
    const auswahl = screen.getByRole('combobox', { name: 'Mehrwertsteuer' });
    expect(within(auswahl).getByRole('option', { selected: true })).toHaveAccessibleName(
      'Mit Mehrwertsteuer',
    );
    expect(screen.queryByText(SATZ_KLEINUNTERNEHMER)).not.toBeInTheDocument();
  });

  it('zeigt nach dem Ausschalten den gespeicherten Grund wieder in der Auswahl (Kriterium 4)', async () => {
    fetchNachPfad({ [WEG]: json(200, { ...ENTWURF_KU_EU, kleinunternehmer: false }) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    const auswahl = screen.getByRole('combobox', { name: 'Mehrwertsteuer' });
    expect(within(auswahl).getByRole('option', { selected: true })).toHaveAccessibleName(
      'Ohne: Geschäftskunde im EU-Ausland',
    );
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('1.000,00 €');
  });

  it('rechnet bei eingeschaltetem Schalter mit 0, auch wenn ein Grund gespeichert ist', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF_KU_EU) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(screen.getByText(SATZ_KLEINUNTERNEHMER)).toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: 'Mehrwertsteuer' })).not.toBeInTheDocument();
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('1.000,00 €');
  });

  it('schickt beim Speichern eines anderen Felds den gespeicherten Grund unveraendert mit (E5)', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown;
    fetchNachPfad({
      [WEG]: json(200, ENTWURF_KU_EU),
      [WEG_AENDERN]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...ENTWURF_KU_EU, leistungszeitraum: 'November 2026', version: 5 })();
      },
    });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.clear(screen.getByLabelText(/^Leistungszeitraum/u));
    await nutzer.type(screen.getByLabelText(/^Leistungszeitraum/u), 'November 2026');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(gesendet).toMatchObject({
      leistungszeitraum: 'November 2026',
      steuerbefreiung: 'GESCHAEFTSKUNDE_EU',
    });
  });

  it('nennt unter „Deine Eingaben" keinen Eintrag „Mehrwertsteuer" (E19)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, ENTWURF_KU_EU), [WEG_AENDERN]: geloescht('Anna') });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await trageEin(nutzer, 1, '12');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(eigene).toHaveTextContent('Leistungszeitraum');
    expect(eigene).toHaveTextContent('Entwicklung · 12 Stunde');
    expect(eigene).not.toHaveTextContent('Mehrwertsteuer');
  });

  it('zeigt die gestellte Rechnung als Kleinunternehmer ohne das Wort „Grund" (Kriterium 11, E2)', async () => {
    fetchNachPfad({ [WEG]: json(200, GESTELLT_KU) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    const stammdaten = screen.getByTestId('rechnung-stammdaten');
    expect(stammdaten).toHaveTextContent('Ohne Mehrwertsteuer — Kleinunternehmer (§ 19 UStG)');
    expect(within(stammdaten).queryByText('Steuersatz')).not.toBeInTheDocument();
    expect(document.body).not.toHaveTextContent(/Grund/u);
    expect(screen.getByTestId('rechnung-gesamtbetrag')).toHaveTextContent('1.000,00 €');
    expect(screen.queryByTestId('rechnung-netto')).not.toBeInTheDocument();
  });

  it('laesst eine mit Mehrwertsteuer gestellte Rechnung unveraendert, auch bei eingeschaltetem Schalter', async () => {
    fetchNachPfad({ [WEG]: json(200, { ...GESTELLT, kleinunternehmer: true }) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(screen.getByTestId('rechnung-steuer')).toHaveTextContent('Mehrwertsteuer 19,00 %');
    expect(screen.getByTestId('rechnung-brutto')).toHaveTextContent('11.424,00 €');
    expect(screen.queryByTestId('rechnung-gesamtbetrag')).not.toBeInTheDocument();
    expect(screen.queryByText(SATZ_KLEINUNTERNEHMER)).not.toBeInTheDocument();
  });
});

describe('RechnungPage — Fälligkeit und Zahlungsdatum (#507, Kriterien 7, 11 bis 15, 17, 18; Plan #587, E14, E15)', () => {
  /** Eine gestellte Rechnung mit Fälligkeit, noch nicht fällig. */
  const FAELLIG = { ...GESTELLT, faelligAm: '2026-10-15' };
  /** Dieselbe, seit einem Tag überfällig — Kennzeichen und Zahl sagt der Server. */
  const SEIT_EINEM_TAG = { ...FAELLIG, ueberfaellig: true, tageUeberfaellig: 1 };
  /** Dieselbe, bezahlt am 10.10.2026. */
  const BEZAHLT_MIT_DATUM = { ...FAELLIG, zustand: 'BEZAHLT', version: 6, bezahltAm: '2026-10-10' };

  /** Die festgeschriebenen Angaben der gestellten Rechnung. */
  function angaben(): HTMLElement {
    return screen.getByTestId('rechnung-stammdaten');
  }

  it('nennt an der gestellten Rechnung „Fällig am" mit Datum, ohne Kennzeichen (Kriterium 7)', async () => {
    fetchNachPfad({ [WEG]: json(200, FAELLIG) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(angaben()).toHaveTextContent('Fällig am15.10.2026');
    expect(within(angaben()).queryByText('Überfällig')).not.toBeInTheDocument();
    expect(angaben()).not.toHaveTextContent(/seit \d/u);
    expect(angaben()).not.toHaveTextContent('Bezahlt am');
  });

  it.each([
    ['BEZAHLT', { ...BEZAHLT_MIT_DATUM }],
    ['ABGESCHRIEBEN', { ...FAELLIG, zustand: 'ABGESCHRIEBEN', version: 6 }],
    ['STORNIERT', { ...FAELLIG, zustand: 'STORNIERT', version: 6 }],
  ])('nennt die Fälligkeit auch im Zustand %s (Kriterium 7)', async (_zustand, rechnung) => {
    fetchNachPfad({ [WEG]: json(200, rechnung) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(angaben()).toHaveTextContent('Fällig am15.10.2026');
  });

  it('nennt an einer Stornorechnung keine Fälligkeit', async () => {
    fetchNachPfad({ [WEG]: json(200, { ...GESTELLT, zustand: 'STORNORECHNUNG', faelligAm: null }) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(angaben()).not.toHaveTextContent('Fällig am');
  });

  it('nennt am Entwurf keine Fälligkeit', async () => {
    fetchNachPfad({ [WEG]: json(200, ENTWURF) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(screen.queryByText('Fällig am')).not.toBeInTheDocument();
  });

  it('kennzeichnet eine überfällige Rechnung und nennt „seit 1 Tag" (Kriterium 7, E15)', async () => {
    fetchNachPfad({ [WEG]: json(200, SEIT_EINEM_TAG) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(angaben()).toHaveTextContent('Fällig am15.10.2026');
    expect(within(angaben()).getByText('Überfällig')).toBeInTheDocument();
    expect(within(angaben()).getByText('seit 1 Tag')).toBeInTheDocument();
    // Der Zustand der Rechnung bleibt „Gestellt"; das Kennzeichen steht an der Fälligkeit.
    expect(within(screen.getByTestId('rechnung-angaben')).getByText('Gestellt')).toBeInTheDocument();
  });

  it('nennt die Zahl der Tage vom Server in der Mehrzahl', async () => {
    fetchNachPfad({ [WEG]: json(200, { ...SEIT_EINEM_TAG, tageUeberfaellig: 12 }) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(within(angaben()).getByText('seit 12 Tagen')).toBeInTheDocument();
  });

  it('nennt an der bezahlten Rechnung „Bezahlt am" mit Datum (Kriterium 13)', async () => {
    fetchNachPfad({ [WEG]: json(200, BEZAHLT_MIT_DATUM) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(angaben()).toHaveTextContent('Bezahlt am10.10.2026');
    expect(angaben()).toHaveTextContent('Fällig am15.10.2026');
  });

  it('zeigt an einer bezahlten Rechnung ohne Zahlungsdatum an dessen Stelle nichts (Kriterium 15)', async () => {
    fetchNachPfad({ [WEG]: json(200, { ...BEZAHLT_MIT_DATUM, bezahltAm: null }) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(angaben()).not.toHaveTextContent('Bezahlt am');
    expect(angaben()).toHaveTextContent('Fällig am15.10.2026');
  });

  it('öffnet mit „Als bezahlt markieren" den Dialog und schickt vorher nichts (Kriterium 11)', async () => {
    const fetchMock = fetchNachPfad({ [WEG]: json(200, SEIT_EINEM_TAG) });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await zahlungsdialog(nutzer);

    expect(within(dialog).getByLabelText(/Zahlungsdatum/u)).toBeRequired();
    expect(fetchMock).not.toHaveBeenCalledWith('/api/rechnungen/4/zustand', expect.anything());

    await nutzer.click(within(dialog).getByRole('button', { name: 'Abbrechen' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(fetchMock).not.toHaveBeenCalledWith('/api/rechnungen/4/zustand', expect.anything());
  });

  it('schickt das Zahlungsdatum und zeigt danach „Bezahlt am" ohne Kennzeichen (Kriterien 3, 11, 13)', async () => {
    let rumpf: unknown = null;
    fetchNachPfad({
      [WEG]: json(200, SEIT_EINEM_TAG),
      [WEG_ZUSTAND]: (gesendet) => {
        rumpf = alsJson(gesendet);
        return json(200, { ...BEZAHLT_MIT_DATUM, bezahltAm: '2026-10-16' })();
      },
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await markiereBezahlt(nutzer, '2026-10-16');

    await waitFor(() => {
      expect(angaben()).toHaveTextContent('Bezahlt am16.10.2026');
    });
    expect(rumpf).toEqual({ zustand: 'BEZAHLT', bezahltAm: '2026-10-16' });
    expect(within(angaben()).queryByText('Überfällig')).not.toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('zeigt die Abweisung am Zahlungsdatum im Dialog; die Rechnung bleibt gestellt (Kriterium 12)', async () => {
    fetchNachPfad({
      [WEG]: json(200, FAELLIG),
      [WEG_ZUSTAND]: problem(422, 'Die Angaben sind nicht gültig.', {
        bezahltAm: ['Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen.'],
      }),
    });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    const dialog = await markiereBezahlt(nutzer, '2026-09-01');

    expect(
      await within(dialog).findByText('Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen.'),
    ).toBeInTheDocument();
    expect(within(dialog).getByLabelText(/Zahlungsdatum/u)).toHaveValue('2026-09-01');
    expect(within(screen.getByTestId('rechnung-angaben')).getByText('Gestellt')).toBeInTheDocument();
  });

  it('nimmt mit „Zurück auf gestellt" das Zahlungsdatum aus der Ansicht (Kriterium 14)', async () => {
    fetchNachPfad({ [WEG]: json(200, BEZAHLT_MIT_DATUM), [WEG_ZUSTAND]: json(200, FAELLIG) });
    const nutzer = userEvent.setup();

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });
    await nutzer.click(screen.getByRole('button', { name: 'Zurück auf gestellt' }));

    expect(await screen.findByRole('button', { name: 'Als bezahlt markieren' })).toBeInTheDocument();
    expect(angaben()).not.toHaveTextContent('Bezahlt am');
  });

  it('zeigt ReadOnly Fälligkeit und Kennzeichen, aber keine Taste (Kriterium 17)', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG]: json(200, SEIT_EINEM_TAG) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(angaben()).toHaveTextContent('Fällig am15.10.2026');
    expect(within(angaben()).getByText('Überfällig')).toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Als bezahlt markieren' }),
    ).not.toBeInTheDocument();
  });
});

describe('RechnungPage — Zahlungserinnerung (#511, Kriterien 1, 2, 8, 11, 14 bis 16; Plan #597, E2, E8, E12)', () => {
  /**
   * Die Rechnung der Szenarien: `RE-2026-0042` vom 01.10.2026 über 1.190,00 €, fällig am
   * 15.10.2026 und seitdem überfällig — Kennzeichen und Zahl sagt der Server.
   */
  const UEBERFAELLIG = {
    ...GESTELLT,
    nummer: 'RE-2026-0042',
    rechnungDatum: '2026-10-01',
    netto: 1000,
    steuer: 190,
    brutto: 1190,
    faelligAm: '2026-10-15',
    ueberfaellig: true,
    tageUeberfaellig: 34,
  };

  /** Dieselbe Rechnung, nachdem eine Kollegin sie als bezahlt markiert hat. */
  const INZWISCHEN_BEZAHLT = {
    ...UEBERFAELLIG,
    zustand: 'BEZAHLT',
    version: 6,
    ueberfaellig: false,
    tageUeberfaellig: null,
    bezahltAm: '2026-11-17',
  };

  /** Die Erinnerung vom 18.11.2026, 10:15 deutscher Zeit (die Tests laufen in `Europe/Berlin`). */
  const ERINNERUNG = {
    id: 21,
    erstelltAm: '2026-11-18T09:15:00Z',
    datum: '2026-11-18',
    dateiname: 'Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf',
  };
  const ERINNERUNG_WORT = '18.11.2026, 10:15';

  /** Eine zweite Erinnerung desselben Tages, eine Stunde spaeter. */
  const ZWEITE = {
    ...ERINNERUNG,
    id: 22,
    erstelltAm: '2026-11-18T10:15:00Z',
  };

  const ERZEUGEN = 'Zahlungserinnerung erzeugen';
  const ERSATZ = 'Die Zahlungserinnerung konnte nicht erzeugt werden. Bitte erneut versuchen.';
  const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/u;

  /** Die Taste „Zahlungserinnerung erzeugen", oder `null`, wenn es sie nicht gibt. */
  function erzeugenTaste(): HTMLElement | null {
    return screen.queryByRole('button', { name: ERZEUGEN });
  }

  /** Die Ueberschrift der Karte „Zahlungserinnerungen", oder `null` ohne Karte. */
  function karte(): HTMLElement | null {
    return screen.queryByRole('heading', { name: /^Zahlungserinnerungen/u });
  }

  /** Die Eintraege der Karte. */
  function eintraege(): HTMLElement[] {
    return screen.queryAllByTestId('zahlungserinnerung');
  }

  /** Die Schluessel aller Anfragen zum Erzeugen, in ihrer Reihenfolge. */
  function schluessel(fetchMock: ReturnType<typeof fetchNachPfad>): (string | undefined)[] {
    const [methode, pfad] = WEG_ERINNERN.split(' ');
    return fetchMock.mock.calls
      .filter(([ziel, init]) => ziel === pfad && init?.method === methode)
      .map(([, init]) => (init?.headers as Record<string, string> | undefined)?.['Idempotency-Key']);
  }

  /**
   * Oeffnet die Seite und wartet, bis die Rechnung da und die Liste der Erinnerungen gelesen ist.
   *
   * Bis dahin ist die Taste zum Erzeugen gesperrt; gibt es keine Taste, ist nichts abzuwarten.
   */
  async function oeffnen() {
    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Rechnung RE-2026-0042' });
    await waitFor(() => {
      expect(erzeugenTaste()?.hasAttribute('disabled') ?? false).toBe(false);
    });
  }

  test('Szenario: Erste Zahlungserinnerung zu einer überfälligen Rechnung', async () => {
    // Employee, die Rechnung ist gestellt und seit dem 15.10.2026 überfällig; heute ist der 18.11.
    alsRolle('EMPLOYEE');
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERN]: json(201, ERINNERUNG),
    });

    await oeffnen();
    expect(karte()).not.toBeInTheDocument();
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    // Die Karte zeigt den Eintrag vom 18.11.2026, ohne dass die Seite neu geladen hat.
    expect(await screen.findByRole('heading', { name: /^Zahlungserinnerungen/u })).toBeInTheDocument();
    expect(eintraege()).toHaveLength(1);
    expect(eintraege()[0]).toHaveTextContent(ERINNERUNG_WORT);
    expect(
      within(eintraege()[0]).getByRole('link', { name: `Herunterladen: Zahlungserinnerung vom ${ERINNERUNG_WORT}` }),
    ).toHaveAttribute('href', '/api/rechnungen/4/zahlungserinnerungen/21/dokument');
    // Die Rechnung einmal gelesen, die Liste einmal gelesen und einmal erzeugt — kein Neuladen.
    expect(fetchMock.mock.calls.filter(([ziel]) => ziel === '/api/rechnungen/4')).toHaveLength(1);
    expect(
      fetchMock.mock.calls.filter(([ziel]) => ziel === '/api/rechnungen/4/zahlungserinnerungen'),
    ).toHaveLength(2);

    // Die Rechnung bleibt „Gestellt" und überfällig seit dem 15.10.2026.
    expect(within(screen.getByTestId('rechnung-angaben')).getByText('Gestellt')).toBeInTheDocument();
    const angaben = screen.getByTestId('rechnung-stammdaten');
    expect(angaben).toHaveTextContent('Fällig am15.10.2026');
    expect(within(angaben).getByText('Überfällig')).toBeInTheDocument();
    // Erzeugt wird auf dem gezeigten Stand der Rechnung.
    expect(vorgelegteStaende(fetchMock, WEG_ERINNERN)).toEqual(['"5"']);
  });

  test('Szenario: Noch nicht überfällig', async () => {
    // Gestellt und heute fällig — überfällig ist sie erst morgen.
    fetchNachPfad({
      [WEG]: json(200, { ...UEBERFAELLIG, ueberfaellig: false, tageUeberfaellig: null }),
    });

    await oeffnen();

    expect(screen.getByRole('link', { name: 'Herunterladen' })).toBeInTheDocument();
    expect(erzeugenTaste()).not.toBeInTheDocument();
  });

  test('Szenario: ReadOnly sieht, erzeugt aber nicht', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERUNGEN]: json(200, [ERINNERUNG]),
    });

    await oeffnen();

    expect(await screen.findByRole('heading', { name: /^Zahlungserinnerungen/u })).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: `Herunterladen: Zahlungserinnerung vom ${ERINNERUNG_WORT}` }),
    ).toHaveAttribute('download', ERINNERUNG.dateiname);
    expect(erzeugenTaste()).not.toBeInTheDocument();
  });

  test('Szenario: Inzwischen bezahlt', async () => {
    // Die Seite ist offen; Anna markiert die Rechnung inzwischen als bezahlt.
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: nacheinander(json(200, UEBERFAELLIG), json(200, INZWISCHEN_BEZAHLT)),
      [WEG_ERINNERN]: abweisung('Anna'),
    });

    await oeffnen();
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    // Es entsteht keine Erinnerung, und die Meldung nennt Anna.
    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent('Nicht ausgeführt');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(karte()).not.toBeInTheDocument();
    expect(vorgelegteStaende(fetchMock, WEG_ERINNERN)).toEqual(['"5"']);

    // Nach „Neu laden" steht die Rechnung als bezahlt da, ohne Taste zum Erzeugen.
    await nutzer.click(within(meldung).getByRole('button', { name: 'Neu laden' }));
    expect(
      await within(screen.getByTestId('rechnung-angaben')).findByText('Bezahlt'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(erzeugenTaste()).not.toBeInTheDocument();
    expect(karte()).not.toBeInTheDocument();
  });

  it('zeigt vorhandene Erinnerungen beim Öffnen und setzt die neue vorn ein, ohne neu zu laden (Kriterien 2, 8)', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERUNGEN]: json(200, [ERINNERUNG]),
      [WEG_ERINNERN]: json(201, ZWEITE),
    });

    await oeffnen();
    await screen.findByRole('heading', { name: /^Zahlungserinnerungen/u });
    expect(eintraege()).toHaveLength(1);

    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    await waitFor(() => {
      expect(eintraege()).toHaveLength(2);
    });
    expect(eintraege()[0]).toHaveTextContent('18.11.2026, 11:15');
    expect(eintraege()[1]).toHaveTextContent(ERINNERUNG_WORT);
    expect(
      fetchMock.mock.calls.filter(([ziel]) => ziel === '/api/rechnungen/4/zahlungserinnerungen'),
    ).toHaveLength(2);
  });

  it('setzt bei 200 keinen zweiten Eintrag ein, wenn die Erinnerung schon in der Karte steht (E2)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERUNGEN]: json(200, [ERINNERUNG]),
      [WEG_ERINNERN]: json(200, ERINNERUNG),
    });

    await oeffnen();
    await screen.findByRole('heading', { name: /^Zahlungserinnerungen/u });
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    await waitFor(() => {
      expect(screen.getByRole('button', { name: ERZEUGEN })).toBeEnabled();
    });
    expect(eintraege()).toHaveLength(1);
  });

  it('setzt bei 200 die Erinnerung ein, wenn sie in der Karte noch fehlt (E2)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [WEG]: json(200, UEBERFAELLIG), [WEG_ERINNERN]: json(200, ERINNERUNG) });

    await oeffnen();
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    await screen.findByRole('heading', { name: /^Zahlungserinnerungen/u });
    expect(eintraege()).toHaveLength(1);
  });

  it('sperrt die Taste, bis die Liste der Erinnerungen gelesen ist, und behält danach die neue Erinnerung (Kriterium 8)', async () => {
    // Die Liste haengt: Kaeme ihre Antwort erst nach dem Erzeugen an, ueberschriebe sie den neuen
    // Eintrag. Darum laesst sich vorher gar nicht erst erzeugen.
    const nutzer = userEvent.setup();
    const liste = haltenderWeg();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERUNGEN]: liste.weg,
      [WEG_ERINNERN]: json(201, ZWEITE),
    });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Rechnung RE-2026-0042' });

    expect(screen.getByRole('button', { name: ERZEUGEN })).toBeDisabled();
    expect(schluessel(fetchMock)).toHaveLength(0);

    liste.freigeben(json(200, [ERINNERUNG]));
    await waitFor(() => {
      expect(screen.getByRole('button', { name: ERZEUGEN })).toBeEnabled();
    });
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    await waitFor(() => {
      expect(eintraege()).toHaveLength(2);
    });
    expect(schluessel(fetchMock)).toHaveLength(1);
  });

  it('gibt die Taste auch frei, wenn die Liste der Erinnerungen nicht zu lesen war (E12)', async () => {
    fetchNachPfad({ [WEG]: json(200, UEBERFAELLIG), [WEG_ERINNERUNGEN]: json(500, {}) });

    renderSeite();
    await screen.findByRole('heading', { level: 1, name: 'Rechnung RE-2026-0042' });

    await waitFor(() => {
      expect(screen.getByRole('button', { name: ERZEUGEN })).toBeEnabled();
    });
  });

  it('sperrt die Taste, solange die Anfrage läuft (Kriterium 8, E2)', async () => {
    const nutzer = userEvent.setup();
    const halt = haltenderWeg();
    fetchNachPfad({ [WEG]: json(200, UEBERFAELLIG), [WEG_ERINNERN]: halt.weg });

    await oeffnen();
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    expect(screen.getByRole('button', { name: ERZEUGEN })).toBeDisabled();
    halt.freigeben(json(201, ERINNERUNG));
    await waitFor(() => {
      expect(screen.getByRole('button', { name: ERZEUGEN })).toBeEnabled();
    });
  });

  it('behält den Schlüssel bei der Wiederholung nach einem Fehler und bildet nach dem Erfolg einen neuen (E2)', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERN]: nacheinander(
        problem(500, 'Ein unerwarteter Fehler ist aufgetreten.'),
        json(201, ERINNERUNG),
        json(201, ZWEITE),
      ),
    });

    await oeffnen();
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));
    await screen.findByText('Ein unerwarteter Fehler ist aufgetreten.');
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));
    await waitFor(() => {
      expect(eintraege()).toHaveLength(1);
    });
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));
    await waitFor(() => {
      expect(eintraege()).toHaveLength(2);
    });

    const [erster, zweiter, dritter] = schluessel(fetchMock);
    expect(erster).toMatch(UUID);
    expect(zweiter).toBe(erster);
    expect(dritter).toMatch(UUID);
    expect(dritter).not.toBe(erster);
    // Der Fehler gilt dem Versuch davor und steht nach dem Erfolg nicht mehr da.
    expect(screen.queryByText('Ein unerwarteter Fehler ist aufgetreten.')).not.toBeInTheDocument();
  });

  it('nennt fehlende eigene Angaben als Liste, ohne Verweis zur Firma (Kriterium 16, E8)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERN]: problem(422, 'Fuer die Zahlungserinnerung fehlen Pflichtangaben.', {
        name: ['Diese Angabe ist fuer eine Zahlungserinnerung noetig.'],
        iban: ['Diese Angabe ist fuer eine Zahlungserinnerung noetig.'],
      }),
    });

    await oeffnen();
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    const liste = await screen.findByTestId('erinnerung-pflichtangaben');
    expect(liste).toHaveTextContent('Für die Zahlungserinnerung fehlen noch Angaben:');
    expect(liste).not.toHaveTextContent('Stornieren');
    const punkte = within(liste).getAllByRole('listitem');
    expect(punkte.map((punkt) => punkt.textContent)).toEqual([
      'Name — Diese Angabe ist fuer eine Zahlungserinnerung noetig.',
      'IBAN — Diese Angabe ist fuer eine Zahlungserinnerung noetig.',
    ]);
    expect(within(liste).getByRole('link', { name: 'Eigene Angaben' })).toHaveAttribute(
      'href',
      '/eigene-angaben',
    );
    expect(within(liste).getAllByRole('link')).toHaveLength(1);
    expect(karte()).not.toBeInTheDocument();
  });

  it('zeigt eine andere Abweisung mit der Meldung des Servers (Kriterium 16, E12)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERN]: problem(409, 'Die Rechnung ist nicht überfällig.'),
    });

    await oeffnen();
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Die Rechnung ist nicht überfällig.');
    expect(screen.queryByRole('button', { name: 'Neu laden' })).not.toBeInTheDocument();
    expect(karte()).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall des Netzes mit eigenem Satz und lässt erneut versuchen (Kriterium 16)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERN]: () => Promise.reject(new TypeError('Failed to fetch')),
    });

    await oeffnen();
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    expect(await screen.findByRole('alert')).toHaveTextContent(ERSATZ);
    expect(screen.getByRole('button', { name: ERZEUGEN })).toBeEnabled();
  });

  it('meldet, wenn die Liste der Erinnerungen nicht zu lesen ist', async () => {
    fetchNachPfad({ [WEG]: json(200, UEBERFAELLIG), [WEG_ERINNERUNGEN]: problem(500, 'Fehler') });

    await oeffnen();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Zahlungserinnerungen sind gerade nicht zu erreichen.',
    );
  });

  it('liest nach dem Erzeugen die Liste neu, wenn sie beim Öffnen nicht zu lesen war', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERUNGEN]: nacheinander(problem(500, 'Fehler'), json(200, [ZWEITE, ERINNERUNG])),
      [WEG_ERINNERN]: json(201, ZWEITE),
    });

    await oeffnen();
    await screen.findByText('Die Zahlungserinnerungen sind gerade nicht zu erreichen.');
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    await screen.findByRole('heading', { name: /^Zahlungserinnerungen/u });
    expect(eintraege()).toHaveLength(2);
    expect(
      screen.queryByText('Die Zahlungserinnerungen sind gerade nicht zu erreichen.'),
    ).not.toBeInTheDocument();
  });

  it('zeigt keine Karte mit nur dem neuen Eintrag, wenn die Liste weiter nicht zu lesen ist', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG]: json(200, UEBERFAELLIG),
      [WEG_ERINNERUNGEN]: problem(500, 'Fehler'),
      [WEG_ERINNERN]: json(201, ZWEITE),
    });

    await oeffnen();
    await screen.findByText('Die Zahlungserinnerungen sind gerade nicht zu erreichen.');
    await nutzer.click(screen.getByRole('button', { name: ERZEUGEN }));

    await waitFor(() => {
      expect(
        fetchMock.mock.calls.filter(([ziel]) => ziel === '/api/rechnungen/4/zahlungserinnerungen'),
      ).toHaveLength(3);
    });
    await waitFor(() => {
      expect(screen.getByRole('button', { name: ERZEUGEN })).toBeEnabled();
    });
    expect(karte()).not.toBeInTheDocument();
    expect(screen.getByText('Die Zahlungserinnerungen sind gerade nicht zu erreichen.')).toBeInTheDocument();
  });

  it.each([
    ['ein Entwurf', ENTWURF],
    ['eine bezahlte Rechnung', INZWISCHEN_BEZAHLT],
    ['eine abgeschriebene Rechnung', { ...INZWISCHEN_BEZAHLT, zustand: 'ABGESCHRIEBEN', bezahltAm: null }],
  ])('bietet die Taste nicht an, wenn die Seite %s zeigt (Kriterium 1)', async (_fall, rechnung) => {
    fetchNachPfad({ [WEG]: json(200, rechnung) });

    renderSeite();
    await screen.findByRole('table', { name: 'Positionen' });

    expect(erzeugenTaste()).not.toBeInTheDocument();
  });

  it('zeigt an einer bezahlten Rechnung die früheren Erinnerungen weiter (Kriterium 11)', async () => {
    fetchNachPfad({
      [WEG]: json(200, INZWISCHEN_BEZAHLT),
      [WEG_ERINNERUNGEN]: json(200, [ERINNERUNG]),
    });

    await oeffnen();

    expect(await screen.findByRole('heading', { name: /^Zahlungserinnerungen/u })).toBeInTheDocument();
    expect(erzeugenTaste()).not.toBeInTheDocument();
  });
});
