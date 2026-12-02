import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import type { Ansprechpartner } from '../api/firmen';
import type { Verlaufseintrag } from '../api/verlauf';
import { zeitpunktWort } from '../lib/zeitpunkt';
import { alsJson, fetchNachPfad, json, leer, problem } from '../test/fetchNachPfad';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';
import Verlauf from './Verlauf';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

/**
 * Die Karte „Verlauf" an der Firma (Plan #527, E7, E15 bis E19; fachliche Quelle #500).
 *
 * Die Karte laedt selbst — jede Probe legt darum den Leseweg mit fest. Die Ansprechpartner kommen
 * aus den Daten der Seite; zur Wahl stehen nur die aktiven. Der Testlauf sieht `Europe/Berlin`
 * (`test.env.TZ` in `vite.config.ts`).
 */

const WEG = '/api/firmen/7/verlauf';

/** Ein Ansprechpartner der Firma, wie die Seite ihn haelt. */
function partner(
  id: number,
  vorname: string | null,
  nachname: string,
  aktiv = true,
): Ansprechpartner {
  return {
    id,
    vorname,
    nachname,
    rolle: null,
    email: null,
    telefonFestnetz: null,
    telefonMobil: null,
    aktiv,
    version: 0,
  };
}

const EVA = partner(11, 'Eva', 'Adler');
const CLAUSEN = partner(12, null, 'Clausen');
const ALT = partner(13, 'Otto', 'Alt', false);

/** Die Ansprechpartner der Firma: zwei aktive, ein stillgelegter. */
const PARTNER = [EVA, CLAUSEN, ALT];

/** Heute um die genannte Uhrzeit in der Ortszeit. */
function heuteUm(stunde: number, minute: number): string {
  const zeitpunkt = new Date();
  zeitpunkt.setHours(stunde, minute, 0, 0);
  return zeitpunkt.toISOString();
}

const MIT_EVA: Verlaufseintrag = {
  id: 1,
  text: 'Erstes Gespräch\nAngebot folgt',
  createdAt: '2026-11-20T09:15:00Z',
  verfasser: 'Ben Krause',
  ansprechpartner: { id: 11, name: 'Eva Adler', aktiv: true },
  version: 4,
};
const MIT_EVA_WORT = '20.11.2026, 10:15';

const MIT_ALT: Verlaufseintrag = {
  id: 2,
  text: 'Mail an Herrn Alt',
  createdAt: '2026-11-18T08:00:00Z',
  verfasser: 'Anna Berg',
  ansprechpartner: { id: 13, name: 'Otto Alt', aktiv: false },
  version: 1,
};
const MIT_ALT_WORT = '18.11.2026, 09:00';

const OHNE: Verlaufseintrag = {
  id: 3,
  text: 'Notiz ohne Ansprechpartner',
  createdAt: '2026-11-17T08:00:00Z',
  verfasser: 'Anna Berg',
  ansprechpartner: null,
  version: 0,
};

const AUSFALL_LESEN = 'Der Verlauf ist gerade nicht zu erreichen. Bitte später erneut versuchen.';
const AUSFALL_SPEICHERN = 'Der Eintrag wurde nicht gespeichert. Bitte später erneut versuchen.';
const NICHT_ZUR_WAHL = 'Dieser Ansprechpartner steht für den Eintrag nicht zur Wahl.';

type Nutzer = ReturnType<typeof userEvent.setup>;

/** Ein Leseweg, dessen Bestand sich zwischen zwei Abrufen aendern laesst. */
function bestandWeg(anfang: readonly Verlaufseintrag[]) {
  let bestand = anfang;
  let abrufe = 0;
  return {
    route: () => {
      abrufe += 1;
      return json(200, { eintraege: bestand })();
    },
    setze: (neu: readonly Verlaufseintrag[]) => {
      bestand = neu;
    },
    abrufe: () => abrufe,
  };
}

function renderKarte(ansprechpartner: readonly Ansprechpartner[] = PARTNER) {
  return renderMitTheme(
    <MemoryRouter>
      <Verlauf firmaId={7} ansprechpartner={ansprechpartner} />
    </MemoryRouter>,
  );
}

/** Das Feld fuer den neuen Eintrag. */
function neuesFeld() {
  return screen.getByLabelText('Neuer Eintrag');
}

/** Das Feld, das beim Bearbeiten an der Stelle des Textes steht. */
function aenderungsfeld() {
  return screen.getByLabelText('Eintrag bearbeiten');
}

/** Die Auswahlfelder in den Eintraegen — beim Aendern steht dort eines. */
function wahlenInEintraegen(): readonly HTMLElement[] {
  return screen
    .queryAllByTestId('verlaufseintrag')
    .flatMap((eintrag) => within(eintrag).queryAllByRole('combobox', { name: 'Ansprechpartner' }));
}

/**
 * Die Auswahl beim neuen Eintrag — sie steht ausserhalb der Eintraege. Kein Treffer ist ein
 * Fehlschlag der Probe: Ohne Feld schlaegt die erste Erwartung daran fehl.
 */
function neueWahl(): HTMLElement {
  const inEintraegen = wahlenInEintraegen();
  return screen
    .getAllByRole('combobox', { name: 'Ansprechpartner' })
    .filter((feld) => !inEintraegen.includes(feld))[0];
}

/** Die Auswahl im offenen Eintrag. */
function offeneWahl(): HTMLElement {
  return wahlenInEintraegen()[0];
}

/** Die Texte der Wahlmoeglichkeiten in ihrer Reihenfolge. */
function wahlen(wahl: HTMLElement): readonly (string | null)[] {
  return within(wahl)
    .getAllByRole('option')
    .map((eintrag) => eintrag.textContent);
}

/** Oeffnet das ⋯-Menue eines Eintrags und waehlt einen Menueeintrag. */
async function waehle(nutzer: Nutzer, zeitpunkt: string, eintrag: string) {
  await nutzer.click(
    await screen.findByRole('button', { name: `Aktionen für Eintrag vom ${zeitpunkt}` }),
  );
  await nutzer.click(await screen.findByRole('menuitem', { name: eintrag }));
}

/** Die Abweisung des Servers, wie `GlobalExceptionHandler` sie schreibt (Plan #415, E4, E16). */
function abweisung(art: 'veraltet' | 'gelöscht', von: string): () => Response {
  return json(409, {
    title: 'Conflict',
    status: 409,
    detail: 'Dieser Eintrag wurde inzwischen geändert.',
    konflikt: { art, geaendertVon: von, geaendertAm: heuteUm(10, 42), eigenesFenster: false },
  });
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('Verlauf — die Szenarien der fachlichen Quelle (#500)', () => {
  it('Szenario: Ein Telefonat an der Firma festhalten', async () => {
    alsRolle('EMPLOYEE');
    const nutzer = userEvent.setup();
    const text = 'Am Telefon: Start erst im Januar, Angebot bis Freitag';
    const jetzt = heuteUm(14, 5);
    let gesendet: unknown = null;
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { eintraege: [MIT_EVA] }),
      [`POST ${WEG}`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(201, {
          id: 9,
          text,
          createdAt: jetzt,
          verfasser: 'Ich Selbst',
          ansprechpartner: { id: 12, name: 'Clausen', aktiv: true },
          version: 0,
        })();
      },
    });

    renderKarte();
    await screen.findByText(MIT_EVA_WORT);
    await nutzer.click(neuesFeld());
    await nutzer.paste(text);
    await nutzer.selectOptions(neueWahl(), '12');
    await nutzer.click(screen.getByRole('button', { name: 'Eintrag speichern' }));

    const oben = (await screen.findAllByTestId('verlaufseintrag'))[0];
    await waitFor(() => {
      expect(within(oben).getByTestId('verlaufseintrag-text')).toHaveTextContent(text);
    });
    expect(gesendet).toEqual({ text, ansprechpartnerId: 12 });
    expect(within(oben).getByTestId('verlaufseintrag-verfasser')).toHaveTextContent('Ich Selbst');
    expect(within(oben).getByTestId('verlaufseintrag-zeit')).toHaveTextContent(
      zeitpunktWort(jetzt),
    );
    expect(within(oben).getByTestId('verlaufseintrag-zusatz')).toHaveTextContent('Clausen');
    expect(screen.getByTestId('karte-anzahl')).toHaveTextContent('2');
    // Das Feld ist leer, die Wahl steht wieder auf „kein Ansprechpartner".
    expect(neuesFeld()).toHaveValue('');
    expect(neueWahl()).toHaveValue('');
  });

  it('Szenario: ReadOnly liest nur', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [MIT_EVA, MIT_ALT, OHNE] }) });

    renderKarte();

    expect(await screen.findAllByTestId('verlaufseintrag')).toHaveLength(3);
    expect(screen.queryByLabelText('Neuer Eintrag')).not.toBeInTheDocument();
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('Szenario: Zwei ändern denselben Eintrag', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { eintraege: [MIT_EVA] }),
      [`PUT ${WEG}/1`]: abweisung('veraltet', 'Anna Berg'),
    });

    renderKarte();
    await waehle(nutzer, MIT_EVA_WORT, 'Bearbeiten');
    await nutzer.clear(aenderungsfeld());
    await nutzer.type(aenderungsfeld(), 'Meine Fassung');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(
      await screen.findByText('Anna Berg hat diesen Eintrag inzwischen geändert (10:42).'),
    ).toBeInTheDocument();
    expect(aenderungsfeld()).toHaveValue('Meine Fassung');
    expect(screen.queryByText(AUSFALL_SPEICHERN)).not.toBeInTheDocument();
  });
});

describe('Verlauf — Texte der Karte (E18)', () => {
  it('nennt Titel und Anzahl und zeigt den Text mit Zeilenumbruechen', async () => {
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [MIT_EVA, OHNE] }) });

    renderKarte();

    const text = (await screen.findAllByTestId('verlaufseintrag-text'))[0];
    expect(screen.getByRole('heading', { name: 'Verlauf' })).toBeInTheDocument();
    expect(screen.getByTestId('karte-anzahl')).toHaveTextContent('2');
    expect(text).toHaveStyle({ whiteSpace: 'pre-wrap' });
  });

  it('sagt es, wenn noch nichts festgehalten ist', async () => {
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [] }) });

    renderKarte();

    expect(await screen.findByRole('status')).toHaveTextContent('Noch nichts festgehalten.');
  });

  it('meldet den Ausfall des Ladens nur in der eigenen Karte', async () => {
    fetchNachPfad({ [`GET ${WEG}`]: problem(503, 'Nicht erreichbar.') });

    renderKarte();

    expect(await screen.findByText(AUSFALL_LESEN)).toBeInTheDocument();
  });

  it('meldet einen Ausfall beim Speichern und beim Loeschen mit den Texten des Verlaufs', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { eintraege: [MIT_EVA] }),
      [`POST ${WEG}`]: problem(503, 'Nicht erreichbar.'),
      [`DELETE ${WEG}/1`]: problem(503, 'Nicht erreichbar.'),
    });

    renderKarte();
    await screen.findByText(MIT_EVA_WORT);
    await nutzer.type(neuesFeld(), 'Notiz');
    await nutzer.click(screen.getByRole('button', { name: 'Eintrag speichern' }));
    expect(await screen.findByText(AUSFALL_SPEICHERN)).toBeInTheDocument();

    await waehle(nutzer, MIT_EVA_WORT, 'Löschen');
    const frage = await screen.findByRole('dialog');
    expect(frage).toHaveTextContent(
      'Der Eintrag wird gelöscht. Das lässt sich nicht zurücknehmen.',
    );
    await nutzer.click(within(frage).getByRole('button', { name: 'Löschen' }));
    expect(
      await screen.findByText('Der Eintrag wurde nicht gelöscht. Bitte später erneut versuchen.'),
    ).toBeInTheDocument();
  });

  it('loescht nach der Rueckfrage auf dem Stand des Eintrags', async () => {
    const nutzer = userEvent.setup();
    const abruf = fetchNachPfad({
      [`GET ${WEG}`]: json(200, { eintraege: [MIT_EVA, OHNE] }),
      [`DELETE ${WEG}/1`]: leer(204),
    });

    renderKarte();
    await waehle(nutzer, MIT_EVA_WORT, 'Löschen');
    await nutzer.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Löschen' }));

    await waitFor(() => {
      expect(screen.getAllByTestId('verlaufseintrag')).toHaveLength(1);
    });
    expect(abruf).toHaveBeenCalledWith(
      `${WEG}/1`,
      expect.objectContaining({
        headers: expect.objectContaining({ 'If-Match': '"4"' }) as unknown,
      }),
    );
  });
});

describe('Verlauf — leerer und zu langer Text (Kriterium 3)', () => {
  it('weist einen Text aus Leerraum am Feld ab und behaelt ihn', async () => {
    const nutzer = userEvent.setup();
    const abruf = fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [] }) });

    renderKarte();
    await screen.findByRole('status');
    await nutzer.type(neuesFeld(), '   ');
    await nutzer.click(screen.getByRole('button', { name: 'Eintrag speichern' }));

    expect(neuesFeld()).toHaveAccessibleDescription('Bitte einen Text eingeben.');
    expect(neuesFeld()).toHaveValue('   ');
    expect(abruf).toHaveBeenCalledTimes(1);
  });

  it('weist mehr als 2.000 Zeichen am Feld ab und behaelt den Text', async () => {
    const nutzer = userEvent.setup();
    const abruf = fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [] }) });
    const zuLang = 'x'.repeat(2001);

    renderKarte();
    await screen.findByRole('status');
    await nutzer.click(neuesFeld());
    await nutzer.paste(zuLang);
    await nutzer.click(screen.getByRole('button', { name: 'Eintrag speichern' }));

    expect(neuesFeld()).toHaveAccessibleDescription('Ein Eintrag hat höchstens 2.000 Zeichen.');
    expect(neuesFeld()).toHaveValue(zuLang);
    expect(abruf).toHaveBeenCalledTimes(1);
  });
});

describe('Verlauf — Ansprechpartner (Kriterien 4, 7 und 13; E7, E9, E17)', () => {
  it('bietet beim neuen Eintrag nur die aktiven Ansprechpartner, mit Namen nach der Namensregel', async () => {
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [] }) });

    renderKarte();
    await screen.findByRole('status');

    expect(neueWahl()).toHaveValue('');
    expect(wahlen(neueWahl())).toEqual(['kein Ansprechpartner', 'Eva Adler', 'Clausen']);
  });

  it('nennt den Ansprechpartner am Eintrag aus der Antwort, ohne ihn keine Zeile', async () => {
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [MIT_ALT, OHNE] }) });

    renderKarte();

    const [mit, ohne] = await screen.findAllByTestId('verlaufseintrag');
    expect(within(mit).getByTestId('verlaufseintrag-zusatz')).toHaveTextContent('Otto Alt');
    expect(within(ohne).queryByTestId('verlaufseintrag-zusatz')).not.toBeInTheDocument();
  });

  it('belegt beim Aendern einen stillgelegten Ansprechpartner vor, kennzeichnet ihn und speichert ihn unveraendert', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown = null;
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { eintraege: [MIT_ALT] }),
      [`PUT ${WEG}/2`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...MIT_ALT, text: 'Mail an Herrn Alt, beantwortet', version: 2 })();
      },
    });

    renderKarte();
    await waehle(nutzer, MIT_ALT_WORT, 'Bearbeiten');

    expect(offeneWahl()).toHaveValue('13');
    expect(wahlen(offeneWahl())).toEqual([
      'kein Ansprechpartner',
      'Eva Adler',
      'Clausen',
      'Otto Alt (stillgelegt)',
    ]);
    // Die Wahl fuer einen neuen Eintrag bietet ihn nicht an.
    expect(wahlen(neueWahl())).toEqual(['kein Ansprechpartner', 'Eva Adler', 'Clausen']);

    await nutzer.type(aenderungsfeld(), ', beantwortet');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Mail an Herrn Alt, beantwortet')).toBeInTheDocument();
    expect(gesendet).toEqual({ text: 'Mail an Herrn Alt, beantwortet', ansprechpartnerId: 13 });
  });

  it('nimmt den stillgelegten aus der Wahl, sobald ein anderer gewaehlt ist, und entfernt ihn mit „kein Ansprechpartner"', async () => {
    const nutzer = userEvent.setup();
    let gesendet: unknown = null;
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { eintraege: [MIT_ALT] }),
      [`PUT ${WEG}/2`]: (rumpf) => {
        gesendet = alsJson(rumpf);
        return json(200, { ...MIT_ALT, ansprechpartner: null, version: 2 })();
      },
    });

    renderKarte();
    await waehle(nutzer, MIT_ALT_WORT, 'Bearbeiten');
    await nutzer.selectOptions(offeneWahl(), '11');

    expect(wahlen(offeneWahl())).toEqual(['kein Ansprechpartner', 'Eva Adler', 'Clausen']);

    await nutzer.selectOptions(offeneWahl(), '');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    await waitFor(() => {
      expect(screen.queryByTestId('verlaufseintrag-zusatz')).not.toBeInTheDocument();
    });
    expect(gesendet).toEqual({ text: MIT_ALT.text, ansprechpartnerId: null });
  });

  it('stellt die Meldung des Servers zum Ansprechpartner beim Schreiben ans Auswahlfeld und behaelt Text und Wahl', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { eintraege: [] }),
      [`POST ${WEG}`]: problem(422, 'Die Eingabe ist ungültig.', {
        ansprechpartnerId: [NICHT_ZUR_WAHL],
      }),
    });

    renderKarte();
    await screen.findByRole('status');
    await nutzer.type(neuesFeld(), 'Rueckruf vereinbart');
    await nutzer.selectOptions(neueWahl(), '11');
    await nutzer.click(screen.getByRole('button', { name: 'Eintrag speichern' }));

    await waitFor(() => {
      expect(neueWahl()).toHaveAccessibleDescription(NICHT_ZUR_WAHL);
    });
    expect(screen.queryByText(AUSFALL_SPEICHERN)).not.toBeInTheDocument();
    expect(neuesFeld()).toHaveValue('Rueckruf vereinbart');
    expect(neueWahl()).toHaveValue('11');
  });

  it('stellt die Meldung des Servers zum Ansprechpartner beim Aendern ans Auswahlfeld und behaelt Text und Wahl', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [`GET ${WEG}`]: json(200, { eintraege: [MIT_EVA] }),
      [`PUT ${WEG}/1`]: problem(422, 'Die Eingabe ist ungültig.', {
        ansprechpartnerId: [NICHT_ZUR_WAHL],
      }),
    });

    renderKarte();
    await waehle(nutzer, MIT_EVA_WORT, 'Bearbeiten');
    await nutzer.clear(aenderungsfeld());
    await nutzer.type(aenderungsfeld(), 'Meine Fassung');
    await nutzer.selectOptions(offeneWahl(), '12');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    await waitFor(() => {
      expect(offeneWahl()).toHaveAccessibleDescription(NICHT_ZUR_WAHL);
    });
    expect(screen.queryByText(AUSFALL_SPEICHERN)).not.toBeInTheDocument();
    expect(aenderungsfeld()).toHaveValue('Meine Fassung');
    expect(offeneWahl()).toHaveValue('12');
  });

  it('nennt einen gespeicherten Ansprechpartner, den die Seite nicht kennt, mit dem Namen aus der Antwort', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({ [`GET ${WEG}`]: json(200, { eintraege: [MIT_EVA] }) });

    // Die Seite kennt Eva noch nicht — etwa, weil eine Kollegin sie gerade erst angelegt hat.
    renderKarte([CLAUSEN]);
    await waehle(nutzer, MIT_EVA_WORT, 'Bearbeiten');

    expect(offeneWahl()).toHaveValue('11');
    expect(wahlen(offeneWahl())).toEqual(['kein Ansprechpartner', 'Clausen', 'Eva Adler']);
  });
});

describe('Verlauf — gleichzeitig arbeiten (Kriterium 10; E16, E17)', () => {
  it('zeigt im Fall „geändert" nach „Neu laden" den Ansprechpartner des Servers und die eigene Wahl unter „Deine Eingaben"', async () => {
    const nutzer = userEvent.setup();
    const lesen = bestandWeg([MIT_EVA]);
    fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`PUT ${WEG}/1`]: abweisung('veraltet', 'Anna Berg'),
    });

    renderKarte();
    await waehle(nutzer, MIT_EVA_WORT, 'Bearbeiten');
    await nutzer.clear(aenderungsfeld());
    await nutzer.type(aenderungsfeld(), 'Meine Fassung');
    await nutzer.selectOptions(offeneWahl(), '12');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));
    await screen.findByRole('button', { name: 'Neu laden' });
    lesen.setze([{ ...MIT_EVA, text: 'Annas Fassung', ansprechpartner: null, version: 5 }]);
    await nutzer.click(screen.getByRole('button', { name: 'Neu laden' }));

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(aenderungsfeld()).toHaveValue('Annas Fassung');
    expect(offeneWahl()).toHaveValue('');
    expect(within(eigene).getByText('Meine Fassung')).toBeInTheDocument();
    expect(within(eigene).getByText('Ansprechpartner')).toBeInTheDocument();
    expect(within(eigene).getByText('Clausen')).toBeInTheDocument();
  });

  it('nennt unter „Deine Eingaben" „kein Ansprechpartner", wenn keiner gewaehlt war', async () => {
    const nutzer = userEvent.setup();
    const lesen = bestandWeg([OHNE]);
    fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`PUT ${WEG}/3`]: abweisung('veraltet', 'Anna Berg'),
    });

    renderKarte();
    await waehle(nutzer, '17.11.2026, 09:00', 'Bearbeiten');
    await nutzer.type(aenderungsfeld(), '!');
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));
    await nutzer.click(await screen.findByRole('button', { name: 'Neu laden' }));

    const eigene = await screen.findByRole('region', { name: 'Deine Eingaben' });
    expect(within(eigene).getByText('kein Ansprechpartner')).toBeInTheDocument();
  });

  it('bleibt im Fall „gelöscht" auf der Seite, laedt den Verlauf neu und laesst die Meldung und den eigenen Text stehen', async () => {
    const nutzer = userEvent.setup();
    const lesen = bestandWeg([MIT_EVA, OHNE]);
    fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`PUT ${WEG}/1`]: abweisung('gelöscht', 'Anna Berg'),
    });

    renderKarte();
    await waehle(nutzer, MIT_EVA_WORT, 'Bearbeiten');
    await nutzer.clear(aenderungsfeld());
    await nutzer.type(aenderungsfeld(), 'Meine Fassung');
    lesen.setze([OHNE]);
    await nutzer.click(screen.getByRole('button', { name: 'Speichern' }));

    const meldung = 'Anna Berg hat diesen Eintrag inzwischen gelöscht (10:42).';
    expect(await screen.findByText(meldung)).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getAllByTestId('verlaufseintrag')).toHaveLength(1);
    });
    expect(lesen.abrufe()).toBe(2);
    expect(screen.getByText(meldung)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Zur Übersicht' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Zur Übersicht' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Eintrag bearbeiten')).not.toBeInTheDocument();
    const eigene = screen.getByRole('region', { name: 'Deine Eingaben' });
    expect(within(eigene).getByText('Meine Fassung')).toBeInTheDocument();
    expect(within(eigene).getByText('Eva Adler')).toBeInTheDocument();
  });

  it('zeigt beim Loeschen eines schon geloeschten Eintrags nur die Meldung, ohne „Deine Eingaben"', async () => {
    const nutzer = userEvent.setup();
    const lesen = bestandWeg([MIT_EVA, OHNE]);
    fetchNachPfad({
      [`GET ${WEG}`]: lesen.route,
      [`DELETE ${WEG}/1`]: abweisung('gelöscht', 'Anna Berg'),
    });

    renderKarte();
    await waehle(nutzer, MIT_EVA_WORT, 'Löschen');
    lesen.setze([OHNE]);
    await nutzer.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Löschen' }));

    const meldung = 'Anna Berg hat diesen Eintrag inzwischen gelöscht (10:42).';
    expect(await screen.findByText(meldung)).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getAllByTestId('verlaufseintrag')).toHaveLength(1);
    });
    expect(screen.getByText(meldung)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Zur Übersicht' })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Deine Eingaben' })).not.toBeInTheDocument();
  });
});
