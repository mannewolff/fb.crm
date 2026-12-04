import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import KopfPfad, { KopfPfadProvider } from '../components/KopfPfad';
import { fetchNachPfad, json, leer, problem } from '../test/fetchNachPfad';
import type { Routen } from '../test/fetchNachPfad';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';
import AdministrationPage from './AdministrationPage';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

/** Die Antwort der Schnittstelle, wie das Backend sie schreibt. */
const EINSTELLUNGEN = {
  nummerMuster: '{NNNN}-{JJJJ}',
  naechsteNummer: 3,
  steuersatz: 19,
  zahlungszielTage: 10,
  kleinunternehmer: false,
  version: 3,
};

/** Was Anna inzwischen gespeichert hat (#411, Kriterium 1). */
const ANNAS_STAND = {
  nummerMuster: 'A-{NNNN}',
  naechsteNummer: 8,
  steuersatz: 7,
  zahlungszielTage: 21,
  kleinunternehmer: false,
  version: 4,
};

const PFAD = 'GET /api/rechnung/einstellungen';
const SCHREIBEN = 'PUT /api/rechnung/einstellungen';

/** Die Vorgaben der Angebotsnummer auf einer frischen Instanz (#504, Kriterium 16). */
const ANGEBOT_VORGABE = {
  nummerMuster: 'AN-{JJJJ}-{NNNN}',
  naechsteNummer: 1,
  version: 0,
};

const ANGEBOT_PFAD = 'GET /api/angebot/einstellungen';
const ANGEBOT_SCHREIBEN = 'PUT /api/angebot/einstellungen';

const MUSTER = 'Muster der Rechnungsnummer';
const NUMMER = 'Nächste laufende Nummer';
const STEUER = 'Mehrwertsteuersatz in Prozent';
const ZIEL = 'Zahlungsziel in Tagen';
const KLEINUNTERNEHMER = 'Kleinunternehmer nach § 19 UStG';
const RUHT = 'Ruht, solange der Schalter eingeschaltet ist.';

function renderSeite() {
  return renderMitTheme(
    <MemoryRouter initialEntries={['/administration']}>
      <KopfPfadProvider>
        <KopfPfad />
        <AdministrationPage />
      </KopfPfadProvider>
    </MemoryRouter>,
  );
}

/** Der Bereich einer Karte der Seite — beide Karten tragen Felder und Tasten gleichen Namens. */
function bereich(titel: 'Rechnung' | 'Angebot') {
  return within(screen.getByRole('region', { name: titel }));
}

function feld(name: string) {
  return bereich('Rechnung').getByRole('textbox', { name });
}

function schalter() {
  return bereich('Rechnung').getByRole('checkbox', { name: KLEINUNTERNEHMER });
}

/** Der Wert, den „Deine Eingaben" neben einer Bezeichnung nennen (`dt` und `dd`). */
function eingabeIn(eigene: HTMLElement, bezeichnung: string): Element | null {
  return within(eigene).getByText(bezeichnung).nextElementSibling;
}

function speichern() {
  return bereich('Rechnung').getByRole('button', { name: 'Speichern' });
}

function vorschau() {
  return bereich('Rechnung').getByTestId('nummer-vorschau');
}

/**
 * Das fetch-Doppel dieser Seite: Die Karte „Angebot" liest beim Aufbau immer mit. Wer sie nicht
 * eigens bedient, bekommt ihre Vorgaben; ein eigener Eintrag ersetzt sie.
 */
function routen(eigene: Routen) {
  return fetchNachPfad({ [ANGEBOT_PFAD]: json(200, ANGEBOT_VORGABE), ...eigene });
}

/** Die Staende, die die PUT-Aufrufe an einen Pfad als `If-Match` vorgelegt haben. */
function vorgelegtAn(
  fetchMock: ReturnType<typeof fetchNachPfad>,
  pfad: string,
): readonly unknown[] {
  return fetchMock.mock.calls
    .filter(([ziel, init]) => init?.method === 'PUT' && ziel === pfad)
    .map(([, init]) => (init?.headers as Record<string, string> | undefined)?.['If-Match']);
}

/** Heute um die genannte Uhrzeit in der Ortszeit — die Meldung nennt dann nur die Uhrzeit. */
function heuteUm(stunde: number, minute: number): string {
  const zeitpunkt = new Date();
  zeitpunkt.setHours(stunde, minute, 0, 0);
  return zeitpunkt.toISOString();
}

/** Die Abweisung des Servers, wie `GlobalExceptionHandler` sie schreibt (Plan #415, E4). */
function abweisung(geaendertVon: string): () => Response {
  return json(409, {
    title: 'Conflict',
    status: 409,
    detail: 'Dieser Eintrag wurde inzwischen geändert.',
    konflikt: { art: 'veraltet', geaendertAm: heuteUm(10, 42), eigenesFenster: false, geaendertVon },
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

/** Die Staende, die die PUT-Aufrufe als `If-Match` vorgelegt haben, in ihrer Reihenfolge. */
function vorgelegteStaende(fetchMock: ReturnType<typeof fetchNachPfad>): readonly unknown[] {
  return fetchMock.mock.calls
    .filter(([, init]) => init?.method === 'PUT')
    .map(([, init]) => (init?.headers as Record<string, string> | undefined)?.['If-Match']);
}

/**
 * Ein Feld leeren und neu befuellen — der haeufigste Handgriff dieser Proben.
 *
 * Die geschweifte Klammer wird dabei verdoppelt: `userEvent.type` liest `{…}` sonst als Taste und
 * nicht als Zeichen — und genau diese Klammern sind hier der Inhalt.
 */
async function ersetze(nutzer: ReturnType<typeof userEvent.setup>, name: string, wert: string) {
  await nutzer.clear(feld(name));
  if (wert !== '') {
    await nutzer.type(feld(name), wert.replace(/\{/gu, '{{'));
  }
}

beforeEach(() => {
  // Die Vorschau rechnet mit dem heutigen Jahr; ohne feste Zeit liefe die Probe zum Jahreswechsel
  // auf einen anderen Erwartungswert.
  vi.useFakeTimers({ shouldAdvanceTime: true });
  vi.setSystemTime(new Date('2026-09-30T10:00:00Z'));
});

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('AdministrationPage', () => {
  it('zeigt waehrend des Ladens einen Hinweis statt eines leeren Formulars', () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    expect(bereich('Rechnung').getByText('Die Einstellungen werden geladen …')).toBeInTheDocument();
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Laden und zeigt kein Formular', async () => {
    routen({ [PFAD]: leer(503) });

    renderSeite();

    expect(
      await screen.findByText(
        'Die Einstellungen zur Rechnung sind gerade nicht zu erreichen. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(bereich('Rechnung').queryByRole('textbox')).not.toBeInTheDocument();
  });

  it('zeigt nach dem Laden die Vorbelegungen in ihren Feldern', async () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    expect(await screen.findByRole('textbox', { name: MUSTER })).toHaveValue('{NNNN}-{JJJJ}');
    expect(feld(NUMMER)).toHaveValue('3');
    // Der Steuersatz steht mit Komma — so schreibt man ihn hierzulande (E5).
    expect(feld(STEUER)).toHaveValue('19,00');
    expect(feld(ZIEL)).toHaveValue('10');
  });

  it('traegt „Administration" als einzige h1 und „Rechnung" als Bereich darunter', async () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });

    const ueberschriften = screen.getAllByRole('heading', { level: 1 });
    expect(ueberschriften).toHaveLength(1);
    expect(ueberschriften[0]).toHaveTextContent('Administration');
    expect(screen.getByRole('heading', { level: 2, name: 'Rechnung' })).toBeInTheDocument();
  });

  it('nennt am Feld des Musters die Platzhalter mit einem Beispiel', async () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    expect(await screen.findByRole('textbox', { name: MUSTER })).toHaveAccessibleDescription(
      /\{NNNN\}.*\{JJJJ\}.*\{JJ\}/u,
    );
  });

  it('zeigt die Vorschau der naechsten Nummer mit dem heutigen Jahr', async () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });

    expect(vorschau()).toHaveTextContent('0003-2026');
  });

  it('aendert die Vorschau, waehrend das Muster geaendert wird', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, MUSTER, 'R{JJ}-{NNNN}');

    expect(vorschau()).toHaveTextContent('R26-0003');
  });

  it('aendert die Vorschau, waehrend die naechste Nummer geaendert wird', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, NUMMER, '10000');

    // Die Stellenzahl ist eine Mindestbreite: Laengeres geht vollstaendig hinaus (#159, K3).
    expect(vorschau()).toHaveTextContent('10000-2026');
  });

  it('setzt an die Stelle der Vorschau einen Hinweis, wenn das Muster nicht taugt', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, MUSTER, '{JJJJ}');

    expect(vorschau()).toHaveTextContent('Keine Vorschau: Muster oder nächste Nummer sind nicht gültig.');
  });

  it('setzt an die Stelle der Vorschau einen Hinweis, wenn die naechste Nummer nicht taugt', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, NUMMER, '0');

    expect(vorschau()).toHaveTextContent('Keine Vorschau: Muster oder nächste Nummer sind nicht gültig.');
  });

  it('haelt ein Muster ohne Platzhalter der Nummer zurueck und meldet es am Feld', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, MUSTER, 'RE-{JJJJ}');
    await nutzer.click(speichern());

    expect(feld(MUSTER)).toHaveAccessibleDescription(/genau einen Platzhalter/u);
    expect(vorgelegteStaende(fetchMock)).toEqual([]);
    // Die uebrigen Eingaben bleiben stehen (#159, K10).
    expect(feld(STEUER)).toHaveValue('19,00');
  });

  it('haelt eine naechste Nummer unter 1 zurueck und meldet es am Feld', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, NUMMER, '0');
    await nutzer.click(speichern());

    expect(feld(NUMMER)).toHaveAccessibleDescription('Die nächste Nummer ist eine ganze Zahl ab 1.');
    expect(vorgelegteStaende(fetchMock)).toEqual([]);
  });

  it('haelt einen Steuersatz ueber 100 zurueck und meldet es am Feld', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, STEUER, '100,01');
    await nutzer.click(speichern());

    expect(feld(STEUER)).toHaveAccessibleDescription(
      'Der Steuersatz ist eine Zahl von 0 bis 100 mit höchstens zwei Nachkommastellen.',
    );
    expect(vorgelegteStaende(fetchMock)).toEqual([]);
  });

  it('haelt einen Steuersatz mit drei Nachkommastellen zurueck', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, STEUER, '19,555');
    await nutzer.click(speichern());

    expect(feld(STEUER)).toHaveAccessibleDescription(
      'Der Steuersatz ist eine Zahl von 0 bis 100 mit höchstens zwei Nachkommastellen.',
    );
    expect(vorgelegteStaende(fetchMock)).toEqual([]);
  });

  it('haelt ein Zahlungsziel zurueck, das keine ganze Zahl ist', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, ZIEL, '14,5');
    await nutzer.click(speichern());

    expect(feld(ZIEL)).toHaveAccessibleDescription(
      'Das Zahlungsziel ist eine ganze Zahl von Tagen ab 0.',
    );
    expect(vorgelegteStaende(fetchMock)).toEqual([]);
  });

  it('haengt die Meldung des Servers an ihr Feld', async () => {
    const nutzer = userEvent.setup();
    routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [SCHREIBEN]: problem(400, 'Die Eingabe ist nicht gültig.', {
        nummerMuster: ['Das Muster ist nicht gültig.'],
        steuersatz: ['Der Steuersatz ist zu hoch.'],
      }),
    });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await nutzer.click(speichern());

    expect(await screen.findByText(/Das Muster ist nicht gültig\./u)).toBeInTheDocument();
    expect(feld(STEUER)).toHaveAccessibleDescription('Der Steuersatz ist zu hoch.');
    // Eine feldweise Meldung steht am Feld und nicht zusaetzlich als Stoerung darueber.
    expect(screen.queryByText(/nicht gespeichert/u)).not.toBeInTheDocument();
  });

  it('meldet einen Fehlschlag ohne Feldbezug als Stoerung in der Karte', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN), [SCHREIBEN]: leer(503) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await nutzer.click(speichern());

    expect(
      await screen.findByText(
        'Die Einstellungen wurden nicht gespeichert. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
  });

  it('schickt die vier Werte mit PUT und meldet den Erfolg', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [SCHREIBEN]: json(200, {
        nummerMuster: 'R{JJ}-{NNNN}',
        naechsteNummer: 4,
        steuersatz: 19.5,
        zahlungszielTage: 14,
        kleinunternehmer: false,
        version: 4,
      }),
    });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, MUSTER, 'R{JJ}-{NNNN}');
    await ersetze(nutzer, NUMMER, '4');
    await ersetze(nutzer, STEUER, '19,5');
    await ersetze(nutzer, ZIEL, '14');
    await nutzer.click(speichern());

    expect(await screen.findByText('Die Einstellungen sind gespeichert.')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnung/einstellungen',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({
          nummerMuster: 'R{JJ}-{NNNN}',
          naechsteNummer: 4,
          steuersatz: '19.50',
          zahlungszielTage: 14,
          kleinunternehmer: false,
        }),
      }),
    );
    // Plan #415, E2: vorgelegt wird der gelesene Stand.
    expect(vorgelegteStaende(fetchMock)).toEqual(['"3"']);
  });

  it('legt beim zweiten Speichern den Stand aus der Antwort des ersten vor', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [SCHREIBEN]: nacheinander(
        json(200, { ...EINSTELLUNGEN, zahlungszielTage: 14, version: 4 }),
        json(200, { ...EINSTELLUNGEN, zahlungszielTage: 21, version: 5 }),
      ),
    });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, ZIEL, '14');
    await nutzer.click(speichern());
    await screen.findByText('Die Einstellungen sind gespeichert.');
    await ersetze(nutzer, ZIEL, '21');
    await nutzer.click(speichern());

    // #411, Kriterium 8: Wer nacheinander speichert, merkt vom Schutz nichts.
    await waitFor(() => {
      expect(vorgelegteStaende(fetchMock)).toEqual(['"3"', '"4"']);
    });
    expect(screen.queryByText('Nicht ausgeführt')).not.toBeInTheDocument();
  });

  it('Szenario: abgewiesenes Speichern — die Eingaben bleiben, Neu laden stellt sie daneben', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({
      [PFAD]: nacheinander(json(200, EINSTELLUNGEN), json(200, ANNAS_STAND)),
      [SCHREIBEN]: nacheinander(abweisung('Anna'), json(200, { ...ANNAS_STAND, version: 5 })),
    });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, MUSTER, 'R{JJ}-{NNNN}');
    await ersetze(nutzer, ZIEL, '14');
    await nutzer.click(speichern());

    // Abgewiesen: Die Meldung nennt Anna, und die eigenen Werte stehen weiter in den Feldern.
    const meldung = await screen.findByRole('alert');
    expect(meldung).toHaveTextContent('Nicht ausgeführt');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(screen.queryByText(/nicht gespeichert/u)).not.toBeInTheDocument();
    expect(screen.queryByText('Die Einstellungen sind gespeichert.')).not.toBeInTheDocument();
    expect(feld(MUSTER)).toHaveValue('R{JJ}-{NNNN}');
    expect(feld(ZIEL)).toHaveValue('14');

    // Neu laden: Annas Stand steht in der Maske, die eigenen Werte daneben zum Kopieren.
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));
    await waitFor(() => {
      expect(feld(MUSTER)).toHaveValue('A-{NNNN}');
    });
    expect(feld(ZIEL)).toHaveValue('21');
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    const eigene = screen.getByRole('region', { name: 'Deine Eingaben' });
    expect(eigene).toHaveTextContent(MUSTER);
    expect(eigene).toHaveTextContent('R{JJ}-{NNNN}');
    expect(eigene).toHaveTextContent('14');

    // Auf Annas Stand geht das Speichern durch; vorgelegt wird der neu geladene Stand.
    await nutzer.click(speichern());
    expect(await screen.findByText('Die Einstellungen sind gespeichert.')).toBeInTheDocument();
    expect(vorgelegteStaende(fetchMock)).toEqual(['"3"', '"4"']);

    // „Verwerfen" nimmt die eigenen Werte weg.
    await nutzer.click(screen.getByRole('button', { name: 'Verwerfen' }));
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Neu laden und laesst die Konfliktmeldung stehen', async () => {
    const nutzer = userEvent.setup();
    routen({
      [PFAD]: nacheinander(json(200, EINSTELLUNGEN), leer(503)),
      [SCHREIBEN]: abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, ZIEL, '14');
    await nutzer.click(speichern());
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    expect(
      await screen.findByText(
        'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
    expect(feld(ZIEL)).toHaveValue('14');
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
  });

  it('nimmt mit „Abbrechen" die Aenderungen auf den gespeicherten Stand zurueck', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN), [SCHREIBEN]: leer(503) });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await ersetze(nutzer, MUSTER, 'R{JJ}-{NNNN}');
    await nutzer.click(speichern());
    await screen.findByText(/nicht gespeichert/u);
    await nutzer.click(bereich('Rechnung').getByRole('button', { name: 'Abbrechen' }));

    expect(feld(MUSTER)).toHaveValue('{NNNN}-{JJJJ}');
    expect(vorschau()).toHaveTextContent('0003-2026');
    // Die Ruecknahme raeumt auch die Meldungen des letzten Versuchs weg.
    expect(screen.queryByText(/nicht gespeichert/u)).not.toBeInTheDocument();
  });

  it('sperrt die Absendetaste, solange das Speichern laeuft', async () => {
    const nutzer = userEvent.setup();
    let loese: (() => void) | undefined;
    routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [SCHREIBEN]: () =>
        new Promise<Response>((fertig) => {
          loese = () => {
            fertig(json(200, { ...EINSTELLUNGEN, version: 4 })());
          };
        }),
    });

    renderSeite();
    await screen.findByRole('textbox', { name: MUSTER });
    await nutzer.click(speichern());

    expect(speichern()).toBeDisabled();

    loese?.();

    expect(await screen.findByText('Die Einstellungen sind gespeichert.')).toBeInTheDocument();
    expect(speichern()).toBeEnabled();
  });
});

describe('AdministrationPage — je Rolle (Kriterien 9 und 10 von #409, Plan #414, A10)', () => {
  it('zeigt ReadOnly die Einstellungen ohne „Speichern" und „Abbrechen"', async () => {
    alsRolle('READ_ONLY');
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    expect(await screen.findByRole('textbox', { name: MUSTER })).toHaveValue('{NNNN}-{JJJJ}');
    expect(screen.queryByRole('button', { name: 'Speichern' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Abbrechen' })).not.toBeInTheDocument();
  });

  it('zeigt einem C-Level „Speichern" und „Abbrechen"', async () => {
    alsRolle('C_LEVEL');
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    await screen.findByRole('textbox', { name: MUSTER });
    expect(speichern()).toBeInTheDocument();
    expect(bereich('Rechnung').getByRole('button', { name: 'Abbrechen' })).toBeInTheDocument();
  });
});

describe('AdministrationPage — Schalter Kleinunternehmer (#556, Kriterien 1 und 2; Plan #608, E16, E17, E19)', () => {
  it('zeigt den Schalter ausgeschaltet und das Feld des Steuersatzes bedienbar', async () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    expect(await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER })).not.toBeChecked();
    expect(feld(STEUER)).toBeEnabled();
    expect(screen.queryByText(RUHT)).not.toBeInTheDocument();
  });

  it('Szenario: Der Mehrwertsteuersatz ruht', async () => {
    // Angenommen in den Rechnungseinstellungen steht ein Mehrwertsteuersatz von 19 %
    const nutzer = userEvent.setup();
    const fetchMock = routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [SCHREIBEN]: json(200, { ...EINSTELLUNGEN, kleinunternehmer: true, version: 4 }),
    });

    renderSeite();
    await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER });

    // Wenn ein C-Level den Schalter einschaltet und speichert
    await nutzer.click(schalter());
    await nutzer.click(speichern());

    // Dann ist das Feld fuer den Mehrwertsteuersatz gesperrt und zeigt weiter 19
    expect(await screen.findByText('Die Einstellungen sind gespeichert.')).toBeInTheDocument();
    expect(schalter()).toBeChecked();
    expect(feld(STEUER)).toBeDisabled();
    expect(feld(STEUER)).toHaveValue('19,00');
    expect(bereich('Rechnung').getByText(RUHT)).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnung/einstellungen',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({
          nummerMuster: '{NNNN}-{JJJJ}',
          naechsteNummer: 3,
          steuersatz: '19.00',
          zahlungszielTage: 10,
          kleinunternehmer: true,
        }),
      }),
    );
  });

  it('sperrt das Feld schon beim ungespeicherten Einschalten und gibt es beim Ausschalten frei', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER });
    await nutzer.click(schalter());

    expect(feld(STEUER)).toBeDisabled();
    expect(bereich('Rechnung').getByText(RUHT)).toBeInTheDocument();

    await nutzer.click(schalter());

    expect(schalter()).not.toBeChecked();
    expect(feld(STEUER)).toBeEnabled();
    expect(screen.queryByText(RUHT)).not.toBeInTheDocument();
  });

  it('setzt einen ungespeichert ungueltig geaenderten Satz beim Einschalten zurueck, ohne Feldmeldung', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [SCHREIBEN]: json(200, { ...EINSTELLUNGEN, kleinunternehmer: true, version: 4 }),
    });

    renderSeite();
    await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER });
    await ersetze(nutzer, STEUER, '120');
    await nutzer.click(speichern());
    expect(
      await screen.findByText(
        'Der Steuersatz ist eine Zahl von 0 bis 100 mit höchstens zwei Nachkommastellen.',
      ),
    ).toBeInTheDocument();

    await nutzer.click(schalter());

    expect(feld(STEUER)).toHaveValue('19,00');
    expect(
      screen.queryByText(
        'Der Steuersatz ist eine Zahl von 0 bis 100 mit höchstens zwei Nachkommastellen.',
      ),
    ).not.toBeInTheDocument();

    // Gespeichert wird der zuletzt gespeicherte Satz.
    await nutzer.click(speichern());
    expect(await screen.findByText('Die Einstellungen sind gespeichert.')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnung/einstellungen',
      expect.objectContaining({
        method: 'PUT',
        body: expect.stringContaining('"steuersatz":"19.00"') as unknown,
      }),
    );
  });

  it('loescht beim Einschalten auch die Feldmeldung des Servers am Steuersatz', async () => {
    const nutzer = userEvent.setup();
    routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [SCHREIBEN]: problem(400, 'Die Eingabe ist nicht gültig.', { steuersatz: ['Der Steuersatz ist zu hoch.'] }),
    });

    renderSeite();
    await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER });
    await nutzer.click(speichern());
    expect(await screen.findByText('Der Steuersatz ist zu hoch.')).toBeInTheDocument();

    await nutzer.click(schalter());

    expect(screen.queryByText('Der Steuersatz ist zu hoch.')).not.toBeInTheDocument();
  });

  it('nimmt mit „Abbrechen" auch den Schalter auf den gespeicherten Stand zurueck', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER });
    await nutzer.click(schalter());
    await nutzer.click(bereich('Rechnung').getByRole('button', { name: 'Abbrechen' }));

    expect(schalter()).not.toBeChecked();
    expect(feld(STEUER)).toBeEnabled();
  });

  it('zeigt ReadOnly den eingeschalteten Schalter, nicht bedienbar und ohne „Speichern"', async () => {
    alsRolle('READ_ONLY');
    routen({ [PFAD]: json(200, { ...EINSTELLUNGEN, kleinunternehmer: true }) });

    renderSeite();

    const knopf = await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER });
    expect(knopf).toBeChecked();
    expect(knopf).toBeDisabled();
    expect(feld(STEUER)).toBeDisabled();
    expect(feld(STEUER)).toHaveValue('19,00');
    expect(screen.queryByRole('button', { name: 'Speichern' })).not.toBeInTheDocument();
  });

  it('nennt den Schalter unter „Deine Eingaben" nach einer Abweisung wegen gleichzeitigen Bearbeitens', async () => {
    const nutzer = userEvent.setup();
    routen({
      [PFAD]: nacheinander(json(200, EINSTELLUNGEN), json(200, ANNAS_STAND)),
      [SCHREIBEN]: abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER });
    await nutzer.click(schalter());
    await nutzer.click(speichern());
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(eingabeIn(eigene, KLEINUNTERNEHMER)).toHaveTextContent(/^ein$/u);
    // Annas Stand steht in der Maske: der Schalter aus.
    expect(schalter()).not.toBeChecked();
  });

  it('nennt den ausgeschalteten Schalter unter „Deine Eingaben" als „aus"', async () => {
    const nutzer = userEvent.setup();
    routen({
      [PFAD]: nacheinander(json(200, EINSTELLUNGEN), json(200, ANNAS_STAND)),
      [SCHREIBEN]: abweisung('Anna'),
    });

    renderSeite();
    await screen.findByRole('checkbox', { name: KLEINUNTERNEHMER });
    await nutzer.click(speichern());
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(eingabeIn(eigene, KLEINUNTERNEHMER)).toHaveTextContent(/^aus$/u);
  });
});

describe('AdministrationPage — Bereich „Angebot" (#504, Kriterien 16 bis 18; Plan #578, E19)', () => {
  const ANGEBOT_MUSTER = 'Muster der Angebotsnummer';

  function angebotFeld(name: string) {
    return bereich('Angebot').getByRole('textbox', { name });
  }

  function angebotSpeichern() {
    return bereich('Angebot').getByRole('button', { name: 'Speichern' });
  }

  async function angebotGeladen() {
    return bereich('Angebot').findByRole('textbox', { name: ANGEBOT_MUSTER });
  }

  it('zeigt die Vorgaben und die Vorschau der naechsten Angebotsnummer', async () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    expect(await angebotGeladen()).toHaveValue('AN-{JJJJ}-{NNNN}');
    expect(angebotFeld(NUMMER)).toHaveValue('1');
    expect(bereich('Angebot').getByTestId('angebotsnummer-vorschau')).toHaveTextContent(
      'Nächste Angebotsnummer: AN-2026-0001',
    );
    expect(screen.getByRole('heading', { level: 2, name: 'Angebot' })).toBeInTheDocument();
  });

  it('nennt am Feld des Musters die Platzhalter mit einem Beispiel', async () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    expect(await angebotGeladen()).toHaveAccessibleDescription(/\{NNNN\}.*\{JJJJ\}.*\{JJ\}/u);
  });

  it('aendert die Vorschau, waehrend Muster und Nummer geaendert werden', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await angebotGeladen();
    await nutzer.clear(angebotFeld(ANGEBOT_MUSTER));
    await nutzer.type(angebotFeld(ANGEBOT_MUSTER), 'A{{JJ}-{{NNN}');
    await nutzer.clear(angebotFeld(NUMMER));
    await nutzer.type(angebotFeld(NUMMER), '42');

    expect(bereich('Angebot').getByTestId('angebotsnummer-vorschau')).toHaveTextContent(
      'Nächste Angebotsnummer: A26-042',
    );
    // Die Vorschau der Rechnung bleibt, wie sie war.
    expect(vorschau()).toHaveTextContent('0003-2026');
  });

  it('meldet ein ungueltiges Muster am Feld und schickt nichts', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await angebotGeladen();
    await nutzer.clear(angebotFeld(ANGEBOT_MUSTER));
    await nutzer.type(angebotFeld(ANGEBOT_MUSTER), 'AN-{{JJJJ}');

    expect(bereich('Angebot').getByTestId('angebotsnummer-vorschau')).toHaveTextContent(
      'Keine Vorschau: Muster oder nächste Nummer sind nicht gültig.',
    );

    await nutzer.click(angebotSpeichern());

    expect(angebotFeld(ANGEBOT_MUSTER)).toHaveAccessibleDescription(/genau einen Platzhalter/u);
    expect(vorgelegteStaende(fetchMock)).toEqual([]);
    // Die Meldung steht nur in der Karte „Angebot".
    expect(feld(MUSTER)).not.toHaveAccessibleDescription(/genau einen Platzhalter/u);
  });

  it('meldet eine naechste Nummer unter 1 am Feld und schickt nichts', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();
    await angebotGeladen();
    await nutzer.clear(angebotFeld(NUMMER));
    await nutzer.type(angebotFeld(NUMMER), '0');
    await nutzer.click(angebotSpeichern());

    expect(angebotFeld(NUMMER)).toHaveAccessibleDescription(
      'Die nächste Nummer ist eine ganze Zahl ab 1.',
    );
    expect(vorgelegteStaende(fetchMock)).toEqual([]);
  });

  it('speichert mit der Version der Angebotskarte und laesst die Karte „Rechnung" unberuehrt', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [ANGEBOT_PFAD]: json(200, { ...ANGEBOT_VORGABE, version: 7 }),
      [ANGEBOT_SCHREIBEN]: nacheinander(
        json(200, { nummerMuster: 'A{JJ}-{NNN}', naechsteNummer: 5, version: 8 }),
        json(200, { nummerMuster: 'A{JJ}-{NNN}', naechsteNummer: 6, version: 9 }),
      ),
    });

    renderSeite();
    await angebotGeladen();
    await ersetze(nutzer, MUSTER, 'R{JJ}-{NNNN}');
    await nutzer.clear(angebotFeld(ANGEBOT_MUSTER));
    await nutzer.type(angebotFeld(ANGEBOT_MUSTER), 'A{{JJ}-{{NNN}');
    await nutzer.clear(angebotFeld(NUMMER));
    await nutzer.type(angebotFeld(NUMMER), '5');
    await nutzer.click(angebotSpeichern());

    expect(
      await bereich('Angebot').findByText('Die Einstellungen sind gespeichert.'),
    ).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebot/einstellungen',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({ nummerMuster: 'A{JJ}-{NNN}', naechsteNummer: 5 }),
      }),
    );
    expect(vorgelegtAn(fetchMock, '/api/angebot/einstellungen')).toEqual(['"7"']);
    // Die Karte „Rechnung" schickt nichts, behaelt ihre Eingabe und meldet keinen Erfolg.
    expect(vorgelegtAn(fetchMock, '/api/rechnung/einstellungen')).toEqual([]);
    expect(feld(MUSTER)).toHaveValue('R{JJ}-{NNNN}');
    expect(
      bereich('Rechnung').queryByText('Die Einstellungen sind gespeichert.'),
    ).not.toBeInTheDocument();

    // Das naechste Speichern legt den Stand aus der Antwort vor.
    await nutzer.clear(angebotFeld(NUMMER));
    await nutzer.type(angebotFeld(NUMMER), '6');
    await nutzer.click(angebotSpeichern());
    await waitFor(() => {
      expect(vorgelegtAn(fetchMock, '/api/angebot/einstellungen')).toEqual(['"7"', '"8"']);
    });
  });

  it('zeigt einen Bearbeitungskonflikt in der Karte „Angebot" mit „Neu laden"', async () => {
    const nutzer = userEvent.setup();
    routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [ANGEBOT_PFAD]: nacheinander(
        json(200, ANGEBOT_VORGABE),
        json(200, { nummerMuster: 'B-{NNNN}', naechsteNummer: 9, version: 1 }),
      ),
      [ANGEBOT_SCHREIBEN]: abweisung('Anna'),
    });

    renderSeite();
    await angebotGeladen();
    await nutzer.clear(angebotFeld(NUMMER));
    await nutzer.type(angebotFeld(NUMMER), '4');
    await nutzer.click(angebotSpeichern());

    const meldung = await bereich('Angebot').findByRole('alert');
    expect(meldung).toHaveTextContent('Anna hat diesen Eintrag inzwischen geändert (10:42).');
    expect(bereich('Rechnung').queryByRole('alert')).not.toBeInTheDocument();
    expect(angebotFeld(NUMMER)).toHaveValue('4');

    await nutzer.click(bereich('Angebot').getByRole('button', { name: 'Neu laden' }));
    await waitFor(() => {
      expect(angebotFeld(ANGEBOT_MUSTER)).toHaveValue('B-{NNNN}');
    });
    expect(angebotFeld(NUMMER)).toHaveValue('9');
    const eigene = bereich('Angebot').getByRole('region', { name: 'Deine Eingaben' });
    expect(eigene).toHaveTextContent(ANGEBOT_MUSTER);
    expect(eigene).toHaveTextContent('4');
    expect(bereich('Rechnung').queryByRole('region', { name: 'Deine Eingaben' })).toBeNull();

    await nutzer.click(bereich('Angebot').getByRole('button', { name: 'Verwerfen' }));
    expect(bereich('Angebot').queryByRole('region', { name: 'Deine Eingaben' })).toBeNull();
  });

  it('meldet einen Ausfall beim Neu laden in der Karte „Angebot"', async () => {
    const nutzer = userEvent.setup();
    routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [ANGEBOT_PFAD]: nacheinander(json(200, ANGEBOT_VORGABE), leer(503)),
      [ANGEBOT_SCHREIBEN]: abweisung('Anna'),
    });

    renderSeite();
    await angebotGeladen();
    await nutzer.click(angebotSpeichern());
    await nutzer.click(await bereich('Angebot').findByRole('button', { name: 'Neu laden' }));

    expect(
      await bereich('Angebot').findByText(
        'Der aktuelle Stand ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
  });

  it('haengt eine schon vergebene Nummer an „Nächste laufende Nummer" der Karte „Angebot"', async () => {
    const nutzer = userEvent.setup();
    routen({
      [PFAD]: json(200, EINSTELLUNGEN),
      [ANGEBOT_SCHREIBEN]: problem(422, 'Die Eingabe ist nicht gültig.', {
        naechsteNummer: ['Mit dieser Nummer entstünde eine schon vergebene Angebotsnummer: AN-2026-0001'],
      }),
    });

    renderSeite();
    await angebotGeladen();
    await nutzer.click(angebotSpeichern());

    await waitFor(() => {
      expect(angebotFeld(NUMMER)).toHaveAccessibleDescription(
        'Mit dieser Nummer entstünde eine schon vergebene Angebotsnummer: AN-2026-0001',
      );
    });
    expect(feld(NUMMER)).not.toHaveAccessibleDescription(/schon vergebene/u);
    expect(bereich('Angebot').queryByText(/nicht gespeichert/u)).not.toBeInTheDocument();
  });

  it('meldet einen Fehlschlag ohne Feldbezug als Stoerung in der Karte „Angebot"', async () => {
    const nutzer = userEvent.setup();
    routen({ [PFAD]: json(200, EINSTELLUNGEN), [ANGEBOT_SCHREIBEN]: leer(503) });

    renderSeite();
    await angebotGeladen();
    await nutzer.click(angebotSpeichern());

    expect(
      await bereich('Angebot').findByText(
        'Die Einstellungen wurden nicht gespeichert. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();

    // „Abbrechen" raeumt die Meldung weg und nimmt die Eingaben zurueck.
    await nutzer.clear(angebotFeld(NUMMER));
    await nutzer.type(angebotFeld(NUMMER), '12');
    await nutzer.click(bereich('Angebot').getByRole('button', { name: 'Abbrechen' }));
    expect(angebotFeld(NUMMER)).toHaveValue('1');
    expect(bereich('Angebot').queryByText(/nicht gespeichert/u)).not.toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Laden nur in der Karte „Angebot"', async () => {
    routen({ [PFAD]: json(200, EINSTELLUNGEN), [ANGEBOT_PFAD]: leer(503) });

    renderSeite();

    expect(
      await bereich('Angebot').findByText(
        'Die Einstellungen zum Angebot sind gerade nicht zu erreichen. Bitte später erneut versuchen.',
      ),
    ).toBeInTheDocument();
    expect(bereich('Angebot').queryByRole('textbox')).not.toBeInTheDocument();
    expect(await screen.findByRole('textbox', { name: MUSTER })).toHaveValue('{NNNN}-{JJJJ}');
  });

  it('zeigt ReadOnly die Werte ohne „Speichern" und „Abbrechen"', async () => {
    alsRolle('READ_ONLY');
    routen({ [PFAD]: json(200, EINSTELLUNGEN) });

    renderSeite();

    expect(await angebotGeladen()).toHaveValue('AN-{JJJJ}-{NNNN}');
    expect(angebotFeld(NUMMER)).toHaveValue('1');
    expect(bereich('Angebot').queryByRole('button', { name: 'Speichern' })).toBeNull();
    expect(bereich('Angebot').queryByRole('button', { name: 'Abbrechen' })).toBeNull();
  });
});
