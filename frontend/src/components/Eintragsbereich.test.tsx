import TextField from '@mui/material/TextField';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { ApiError } from '../api/client';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';
import Eintragsbereich from './Eintragsbereich';
import type { Eintrag, EintragsTexte, EintragsWege, Zusatzfeld } from './Eintragsbereich';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

/**
 * Der allgemeine Baustein hinter „Kommentare" und „Verlauf" (Plan #527, E15).
 *
 * Das Verhalten am Angebot belegt `Kommentare.test.tsx` unveraendert; hier steht, was der Baustein
 * aus seinen Angaben macht: die Texte, die er zeigt, die Zeilenumbrueche (Kriterium 2 von #500,
 * Fund 12 der Einarbeitung) und die Rechte. Die Wege sind Doppel — der Baustein weiss nichts von
 * Angebot oder Firma.
 */

const TEXTE: EintragsTexte = {
  titel: 'Verlauf',
  laedt: 'Der Verlauf wird geladen …',
  leer: 'Noch nichts festgehalten.',
  feldNeu: 'Neuer Eintrag',
  feldBearbeiten: 'Eintrag bearbeiten',
  taste: 'Eintrag speichern',
  loeschenFrage: 'Der Eintrag wird gelöscht. Das lässt sich nicht zurücknehmen.',
  zuLang: 'Ein Eintrag hat höchstens 2.000 Zeichen.',
  textFehlt: 'Bitte einen Text eingeben.',
  ausfallLesen: 'Der Verlauf ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
  ausfallSpeichern: 'Der Eintrag wurde nicht gespeichert. Bitte später erneut versuchen.',
  ausfallLoeschen: 'Der Eintrag wurde nicht gelöscht. Bitte später erneut versuchen.',
  eintrag: 'Eintrag',
};

const MIT_UMBRUCH: Eintrag = {
  id: 3,
  text: 'Telefonat mit Frau Lenz\nAngebot bis Freitag',
  createdAt: '2026-11-20T09:15:00Z',
  verfasser: 'Anna Berg',
  version: 0,
};

/** Wege, deren Lesen den Bestand liefert; Schreiben, Aendern und Loeschen ruft hier kein Test. */
function wegeMit(bestand: readonly Eintrag[]): EintragsWege<Eintrag> {
  return {
    lesen: () => Promise.resolve(bestand),
    schreiben: vi.fn(),
    aendern: vi.fn(),
    loeschen: vi.fn(),
  };
}

function renderBaustein(wege: EintragsWege<Eintrag>) {
  return renderMitTheme(
    <MemoryRouter>
      <Eintragsbereich texte={TEXTE} wege={wege} kennung="eintrag" />
    </MemoryRouter>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('Eintragsbereich — was die Angaben bestimmen', () => {
  it('zeigt einen Text mit Zeilenumbruch mit white-space: pre-wrap', async () => {
    renderBaustein(wegeMit([MIT_UMBRUCH]));

    const text = await screen.findByTestId('eintrag-text');
    expect(text.textContent).toBe(MIT_UMBRUCH.text);
    expect(text).toHaveStyle({ whiteSpace: 'pre-wrap' });
  });

  it('zeigt Titel und Leertext aus den Angaben', async () => {
    renderBaustein(wegeMit([]));

    expect(screen.getByRole('heading', { name: TEXTE.titel })).toBeInTheDocument();
    expect(await screen.findByRole('status')).toHaveTextContent(TEXTE.leer);
  });

  it('beschriftet Feld, Taste und ⋯-Menue mit den Angaben', async () => {
    renderBaustein(wegeMit([MIT_UMBRUCH]));

    await screen.findByTestId('eintrag');
    expect(screen.getByLabelText(TEXTE.feldNeu)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: TEXTE.taste })).toBeEnabled();
    expect(
      screen.getByRole('button', { name: 'Aktionen für Eintrag vom 20.11.2026, 10:15' }),
    ).toBeInTheDocument();
  });

  it('zeigt ohne Schreibrecht kein Feld, keine Taste und kein ⋯-Menue', async () => {
    alsRolle('READ_ONLY');

    renderBaustein(wegeMit([MIT_UMBRUCH]));

    expect(await screen.findByTestId('eintrag-text')).toBeInTheDocument();
    expect(screen.queryByLabelText(TEXTE.feldNeu)).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });
});

/**
 * Ein Eintrag mit Thema — ein Zusatzfeld fuer den Test, wie es der Verlauf mit dem Ansprechpartner
 * traegt (Plan #527, E17). Der Baustein kennt weder das eine noch das andere.
 */
interface MitThema extends Eintrag {
  readonly thema: string | null;
}

/** Das Thema als Zusatzfeld: ein Textfeld, leer heisst „kein Thema". */
const THEMA: Zusatzfeld<MitThema, string | null> = {
  feld: (wert, setzeWert, fehler) => (
    <TextField
      label="Thema"
      value={wert ?? ''}
      onChange={(ereignis) => {
        setzeWert(ereignis.target.value === '' ? null : ereignis.target.value);
      }}
      error={fehler !== undefined}
      helperText={fehler}
    />
  ),
  zeile: (eintrag) => (eintrag.thema === null ? null : `Thema: ${eintrag.thema}`),
  startwert: (eintrag) => (eintrag === null ? null : eintrag.thema),
  feldname: 'thema',
  eingabeZeile: (wert) => ({ bezeichnung: 'Thema', wert: wert ?? 'kein Thema' }),
};

const MIT_THEMA: MitThema = {
  id: 7,
  text: 'Telefonat mit Frau Lenz',
  createdAt: '2026-11-20T09:15:00Z',
  verfasser: 'Anna Berg',
  version: 2,
  thema: 'Angebot',
};

const OHNE_THEMA: MitThema = {
  id: 8,
  text: 'Mail an die Buchhaltung',
  createdAt: '2026-11-19T08:00:00Z',
  verfasser: 'Ben Kurz',
  version: 0,
  thema: null,
};

/** Das Zeitwort des Eintrags mit Thema, wie das ⋯-Menue es nennt. */
const MIT_THEMA_WORT = '20.11.2026, 10:15';

/** Die Meldung des Servers am Thema (422, wie `GlobalExceptionHandler` sie schreibt). */
const THEMA_WEG = 'Dieses Thema gibt es nicht mehr.';

type Nutzer = ReturnType<typeof userEvent.setup>;

interface ThemaWege {
  readonly lesen: ReturnType<typeof vi.fn<() => Promise<readonly MitThema[]>>>;
  readonly schreiben: ReturnType<typeof vi.fn<(text: string, thema?: string | null) => Promise<MitThema>>>;
  readonly aendern: ReturnType<
    typeof vi.fn<(id: number, version: number, text: string, thema?: string | null) => Promise<MitThema>>
  >;
  readonly loeschen: ReturnType<typeof vi.fn<(id: number, version: number) => Promise<void>>>;
}

/** Wege als Doppel; jeder Test legt fest, was Schreiben, Aendern und Loeschen antworten. */
function themaWege(bestand: readonly MitThema[]): ThemaWege {
  return {
    lesen: vi.fn<() => Promise<readonly MitThema[]>>().mockResolvedValue(bestand),
    schreiben: vi.fn<(text: string, thema?: string | null) => Promise<MitThema>>(),
    aendern: vi.fn<(id: number, version: number, text: string, thema?: string | null) => Promise<MitThema>>(),
    loeschen: vi.fn<(id: number, version: number) => Promise<void>>(),
  };
}

function renderMitThema(wege: ThemaWege) {
  return renderMitTheme(
    <MemoryRouter>
      <Eintragsbereich texte={TEXTE} wege={wege} kennung="eintrag" zusatz={THEMA} />
    </MemoryRouter>,
  );
}

/** Heute um die genannte Uhrzeit in der Ortszeit — die Meldung nennt dann nur die Uhrzeit. */
function heuteUm(stunde: number, minute: number): string {
  const zeitpunkt = new Date();
  zeitpunkt.setHours(stunde, minute, 0, 0);
  return zeitpunkt.toISOString();
}

/** Die Abweisung auf altem Stand (Plan #415, E4, E16). */
function abweisung(art: 'veraltet' | 'gelöscht'): ApiError {
  return new ApiError(409, 'Dieser Eintrag wurde inzwischen geändert.', {}, {
    status: 409,
    konflikt: { art, geaendertVon: 'Anna Berg', geaendertAm: heuteUm(10, 42), eigenesFenster: false },
  });
}

/** Die Feldmeldung des Servers zum Thema. */
function themaFehlt(): ApiError {
  return new ApiError(422, 'Validation failed', { thema: [THEMA_WEG] });
}

const GELOESCHT = 'Anna Berg hat diesen Eintrag inzwischen gelöscht (10:42).';
const GEAENDERT = 'Anna Berg hat diesen Eintrag inzwischen geändert (10:42).';

/** Das Feld „Thema" des neuen Eintrags — es steht vor der Liste. */
function neuesThema(): HTMLElement {
  const [feld] = screen.getAllByLabelText('Thema');
  return feld;
}

/** Das Feld „Thema" im offenen Eintrag — der Eintrag mit Thema steht in jedem Bestand zuoberst. */
function offenesThema(): HTMLElement {
  const [oberster] = screen.getAllByTestId('eintrag');
  return within(oberster).getByLabelText('Thema');
}

/** Oeffnet das ⋯-Menue des Eintrags mit Thema und waehlt einen Menueeintrag. */
async function waehle(nutzer: Nutzer, eintrag: string) {
  await nutzer.click(
    await screen.findByRole('button', { name: `Aktionen für Eintrag vom ${MIT_THEMA_WORT}` }),
  );
  await nutzer.click(await screen.findByRole('menuitem', { name: eintrag }));
}

/** Oeffnet den Eintrag mit Thema, setzt eigenen Text und eigenes Thema und speichert. */
async function bearbeite(nutzer: Nutzer, text: string, thema: string) {
  await waehle(nutzer, 'Bearbeiten');
  await nutzer.clear(screen.getByLabelText(TEXTE.feldBearbeiten));
  await nutzer.type(screen.getByLabelText(TEXTE.feldBearbeiten), text);
  await nutzer.clear(offenesThema());
  await nutzer.type(offenesThema(), thema);
  await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));
}

/** Loescht den Eintrag mit Thema ueber das ⋯-Menue samt Rueckfrage. */
async function loesche(nutzer: Nutzer) {
  await waehle(nutzer, 'Löschen');
  const frage = await screen.findByRole('dialog');
  await nutzer.click(within(frage).getByRole('button', { name: 'Löschen' }));
}

describe('Eintragsbereich — Zusatzfeld (Plan #527, E17; Einarbeitung Runde 1, Funde 3 und 5)', () => {
  it('zeigt die Zusatzzeile am Eintrag und ohne Wert nichts', async () => {
    renderMitThema(themaWege([MIT_THEMA, OHNE_THEMA]));

    const [mit, ohne] = await screen.findAllByTestId('eintrag');
    expect(within(mit).getByTestId('eintrag-zusatz')).toHaveTextContent('Thema: Angebot');
    expect(within(ohne).queryByTestId('eintrag-zusatz')).not.toBeInTheDocument();
  });

  it('schreibt Text und Zusatzwert und leert danach beide Felder', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([]);
    wege.schreiben.mockResolvedValue({ ...MIT_THEMA, text: 'Neu', thema: 'Rechnung' });

    renderMitThema(wege);
    await screen.findByRole('status');
    await nutzer.type(screen.getByLabelText(TEXTE.feldNeu), 'Neu');
    await nutzer.type(neuesThema(), 'Rechnung');
    await nutzer.click(screen.getByRole('button', { name: TEXTE.taste }));

    expect(await screen.findByTestId('eintrag-zusatz')).toHaveTextContent('Thema: Rechnung');
    expect(wege.schreiben).toHaveBeenCalledWith('Neu', 'Rechnung');
    expect(screen.getByLabelText(TEXTE.feldNeu)).toHaveValue('');
    expect(neuesThema()).toHaveValue('');
  });

  it('stellt die Feldmeldung des Servers beim Schreiben ans Zusatzfeld und behaelt Text und Wert', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([]);
    wege.schreiben.mockRejectedValue(themaFehlt());

    renderMitThema(wege);
    await screen.findByRole('status');
    await nutzer.type(screen.getByLabelText(TEXTE.feldNeu), 'Mein Text');
    await nutzer.type(neuesThema(), 'Altes Thema');
    await nutzer.click(screen.getByRole('button', { name: TEXTE.taste }));

    expect(await screen.findByText(THEMA_WEG)).toBeInTheDocument();
    expect(neuesThema()).toHaveAccessibleDescription(THEMA_WEG);
    expect(screen.queryByText(TEXTE.ausfallSpeichern)).not.toBeInTheDocument();
    expect(screen.getByLabelText(TEXTE.feldNeu)).toHaveValue('Mein Text');
    expect(neuesThema()).toHaveValue('Altes Thema');

    await nutzer.type(neuesThema(), '!');
    expect(screen.queryByText(THEMA_WEG)).not.toBeInTheDocument();
  });

  it('stellt die Feldmeldung des Servers beim Aendern ans Zusatzfeld und behaelt Text und Wert', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA]);
    wege.aendern.mockRejectedValue(themaFehlt());

    renderMitThema(wege);
    await bearbeite(nutzer, 'Meine Fassung', 'Altes Thema');

    expect(await screen.findByText(THEMA_WEG)).toBeInTheDocument();
    expect(wege.aendern).toHaveBeenCalledWith(7, 2, 'Meine Fassung', 'Altes Thema');
    expect(offenesThema()).toHaveAccessibleDescription(THEMA_WEG);
    expect(screen.queryByText(TEXTE.ausfallSpeichern)).not.toBeInTheDocument();
    expect(screen.getByLabelText(TEXTE.feldBearbeiten)).toHaveValue('Meine Fassung');
    expect(offenesThema()).toHaveValue('Altes Thema');

    await nutzer.type(offenesThema(), '!');
    expect(screen.queryByText(THEMA_WEG)).not.toBeInTheDocument();
  });

  it('belegt das Zusatzfeld beim Bearbeiten mit dem Wert des Eintrags vor', async () => {
    const nutzer = userEvent.setup();

    renderMitThema(themaWege([MIT_THEMA]));
    await waehle(nutzer, 'Bearbeiten');

    expect(offenesThema()).toHaveValue('Angebot');
  });

  it('zeigt im Fall „geändert" nach „Neu laden" den Wert des Servers und den eigenen Wert unter „Deine Eingaben"', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA]);
    wege.aendern.mockRejectedValue(abweisung('veraltet'));

    renderMitThema(wege);
    await bearbeite(nutzer, 'Meine Fassung', 'Mein Thema');
    expect(await screen.findByText(GEAENDERT)).toBeInTheDocument();
    wege.lesen.mockResolvedValue([
      { ...MIT_THEMA, text: 'Annas Fassung', thema: 'Annas Thema', version: 3 },
    ]);
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(within(eigene).getByText('Meine Fassung')).toBeInTheDocument();
    expect(within(eigene).getByText('Mein Thema')).toBeInTheDocument();
    expect(screen.getByLabelText(TEXTE.feldBearbeiten)).toHaveValue('Annas Fassung');
    expect(offenesThema()).toHaveValue('Annas Thema');
  });
});

describe('Eintragsbereich — Fall „gelöscht" ohne Übersicht (Plan #527, E16; Einarbeitung Runde 1, Funde 1 und 4)', () => {
  it('laedt beim Aendern die Liste neu, schliesst das Feld und laesst Meldung und eigene Eingaben stehen', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA, OHNE_THEMA]);
    wege.aendern.mockRejectedValue(abweisung('gelöscht'));

    renderMitThema(wege);
    await screen.findAllByTestId('eintrag');
    wege.lesen.mockResolvedValue([OHNE_THEMA]);
    await bearbeite(nutzer, 'Meine Fassung', 'Mein Thema');

    expect(await screen.findByText(GELOESCHT)).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getAllByTestId('eintrag')).toHaveLength(1);
    });
    expect(wege.lesen).toHaveBeenCalledTimes(2);
    expect(screen.getByText(GELOESCHT)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Zur Übersicht' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Neu laden' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText(TEXTE.feldBearbeiten)).not.toBeInTheDocument();
    const eigene = screen.getByRole('region', { name: 'Deine Eingaben' });
    expect(within(eigene).getByText('Meine Fassung')).toBeInTheDocument();
    expect(within(eigene).getByText('Mein Thema')).toBeInTheDocument();
  });

  it('nennt unter „Deine Eingaben" auch eine leere eigene Wahl', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA]);
    wege.aendern.mockRejectedValue(abweisung('gelöscht'));

    renderMitThema(wege);
    await screen.findAllByTestId('eintrag');
    wege.lesen.mockResolvedValue([]);
    await waehle(nutzer, 'Bearbeiten');
    await nutzer.clear(offenesThema());
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(wege.aendern).toHaveBeenCalledWith(7, 2, MIT_THEMA.text, null);
    expect(within(eigene).getByText('kein Thema')).toBeInTheDocument();
  });

  it('zeigt beim Loeschen eines schon geloeschten Eintrags nur die Meldung und laedt die Liste neu', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA, OHNE_THEMA]);
    wege.loeschen.mockRejectedValue(abweisung('gelöscht'));

    renderMitThema(wege);
    await screen.findAllByTestId('eintrag');
    wege.lesen.mockResolvedValue([OHNE_THEMA]);
    await loesche(nutzer);

    expect(await screen.findByText(GELOESCHT)).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getAllByTestId('eintrag')).toHaveLength(1);
    });
    expect(screen.queryByRole('link', { name: 'Zur Übersicht' })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
    expect(screen.queryByText(TEXTE.ausfallLoeschen)).not.toBeInTheDocument();
  });

  it('stellt beim Loeschen den Text eines offenen Feldes desselben Eintrags unter „Deine Eingaben"', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA]);
    wege.loeschen.mockRejectedValue(abweisung('gelöscht'));

    renderMitThema(wege);
    await waehle(nutzer, 'Bearbeiten');
    await nutzer.type(screen.getByLabelText(TEXTE.feldBearbeiten), ' – nachgetragen');
    wege.lesen.mockResolvedValue([]);
    await loesche(nutzer);

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(within(eigene).getByText('Telefonat mit Frau Lenz – nachgetragen')).toBeInTheDocument();
    expect(within(eigene).getByText('Angebot')).toBeInTheDocument();
    expect(await screen.findByRole('status')).toHaveTextContent(TEXTE.leer);
    expect(screen.getByText(GELOESCHT)).toBeInTheDocument();
  });

  it('meldet den Ausfall, wenn das Neuladen scheitert, und laesst die Meldung stehen', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA]);
    wege.loeschen.mockRejectedValue(abweisung('gelöscht'));

    renderMitThema(wege);
    await screen.findAllByTestId('eintrag');
    wege.lesen.mockRejectedValue(new TypeError('Netz weg'));
    await loesche(nutzer);

    expect(await screen.findByText(TEXTE.ausfallLesen)).toBeInTheDocument();
    expect(screen.getByText(GELOESCHT)).toBeInTheDocument();
  });

  it('raeumt die Meldung mit dem naechsten Schritt ab', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA, OHNE_THEMA]);
    wege.loeschen.mockRejectedValue(abweisung('gelöscht'));
    wege.schreiben.mockResolvedValue({ ...OHNE_THEMA, id: 9, text: 'Danach' });

    renderMitThema(wege);
    await screen.findAllByTestId('eintrag');
    wege.lesen.mockResolvedValue([OHNE_THEMA]);
    await loesche(nutzer);
    expect(await screen.findByText(GELOESCHT)).toBeInTheDocument();

    await nutzer.type(screen.getByLabelText(TEXTE.feldNeu), 'Danach');
    await nutzer.click(screen.getByRole('button', { name: TEXTE.taste }));

    expect(await screen.findByText('Danach')).toBeInTheDocument();
    expect(screen.queryByText(GELOESCHT)).not.toBeInTheDocument();
  });

  it('legt beim Speichern eines offenen Feldes den Stand vom Oeffnen vor, auch wenn das Loeschen eines anderen Eintrags die Liste neu geladen hat (Issue #557)', async () => {
    const nutzer = userEvent.setup();
    const wege = themaWege([MIT_THEMA, OHNE_THEMA]);
    wege.loeschen.mockRejectedValue(abweisung('gelöscht'));
    wege.aendern.mockRejectedValue(abweisung('veraltet'));

    renderMitThema(wege);
    await waehle(nutzer, 'Bearbeiten');
    await nutzer.type(screen.getByLabelText(TEXTE.feldBearbeiten), ' – meine Ergänzung');
    // Inzwischen hat jemand den Eintrag mit Thema geaendert und den ohne Thema geloescht.
    wege.lesen.mockResolvedValue([
      { ...MIT_THEMA, text: 'Annas Fassung', thema: 'Annas Thema', version: 3 },
    ]);
    await nutzer.click(
      screen.getByRole('button', { name: 'Aktionen für Eintrag vom 19.11.2026, 09:00' }),
    );
    await nutzer.click(await screen.findByRole('menuitem', { name: 'Löschen' }));
    const frage = await screen.findByRole('dialog');
    await nutzer.click(within(frage).getByRole('button', { name: 'Löschen' }));
    expect(await screen.findByText(GELOESCHT)).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getAllByTestId('eintrag')).toHaveLength(1);
    });

    // Das Feld zeigt weiter den eigenen Text auf dem Stand vom Oeffnen; der gilt beim Speichern.
    expect(screen.getByLabelText(TEXTE.feldBearbeiten)).toHaveValue(
      'Telefonat mit Frau Lenz – meine Ergänzung',
    );
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText(GEAENDERT)).toBeInTheDocument();
    expect(wege.aendern).toHaveBeenCalledWith(
      7,
      2,
      'Telefonat mit Frau Lenz – meine Ergänzung',
      'Angebot',
    );
  });
});
