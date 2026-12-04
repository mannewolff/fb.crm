import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { parseRechnung } from '../api/rechnungen';
import { alsJson, fetchNachPfad, json, problem } from '../test/fetchNachPfad';
import { renderMitTheme } from '../test/render';
import RechnungStornodialog from './RechnungStornodialog';

/**
 * Die Rueckfrage vor dem Storno einer gestellten Rechnung (Plan #514, E12; #509, Kriterien 2
 * und 21).
 *
 * Anders als der Stornodialog des Angebots schliesst sie erst nach dem Erfolg: Wird das Storno
 * abgewiesen, bleibt sie mit dem eingegebenen Grund offen.
 */

const WEG_STORNO = 'POST /api/rechnungen/4/storno';

const GESTELLT = {
  id: 4,
  angebotId: 9,
  angebotTitel: null,
  firmaId: 5,
  firmaName: 'Adler AG',
  rechnungDatum: '2026-03-12',
  leistungszeitraum: 'März 2026',
  zustand: 'GESTELLT',
  nummer: '0007-2026',
  steuersatz: 19,
  netto: 1000,
  steuer: 190,
  brutto: 1190,
  zahlungszielTage: 14,
  empfaenger: null,
  absender: null,
  zeilen: [],
  version: 5,
  stornoGrund: null,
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

const STORNIERT = {
  ...GESTELLT,
  zustand: 'STORNIERT',
  version: 6,
  stornoGrund: 'falscher Empfänger',
  stornorechnung: { id: 8, nummer: '0008-2026', datum: '2026-03-20' },
};

/** Die Abweisung des Servers, weil eine Kollegin die Rechnung inzwischen bezahlt markiert hat. */
const ABWEISUNG = json(409, {
  title: 'Conflict',
  status: 409,
  detail: 'Dieser Eintrag wurde inzwischen geändert.',
  konflikt: { art: 'veraltet', eigenesFenster: false, geaendertVon: 'Anna' },
});

function zeige() {
  const onStorniert = vi.fn();
  const onAbgewiesen = vi.fn();
  const onEnde = vi.fn();
  renderMitTheme(
    <RechnungStornodialog
      rechnung={parseRechnung(GESTELLT)}
      bezeichnung="Rechnung 0007-2026"
      onStorniert={onStorniert}
      onAbgewiesen={onAbgewiesen}
      onEnde={onEnde}
    >
      <p>Die Meldung der Seite</p>
    </RechnungStornodialog>,
  );
  return { onStorniert, onAbgewiesen, onEnde, dialog: screen.getByRole('dialog') };
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('RechnungStornodialog', () => {
  it('nennt Nummer, Bruttobetrag und dass sich das Storno nicht zuruecknehmen laesst', () => {
    fetchNachPfad({});
    const { dialog } = zeige();

    expect(within(dialog).getByRole('heading', { name: 'Rechnung 0007-2026 stornieren' })).toBeInTheDocument();
    expect(dialog).toHaveTextContent('0007-2026');
    expect(dialog).toHaveTextContent(/1\.190,00\s€/u);
    expect(dialog).toHaveTextContent('Das Storno lässt sich nicht zurücknehmen.');
    expect(within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' })).toHaveValue('');
  });

  it('zeigt die Meldung, die die Seite hineingibt', () => {
    fetchNachPfad({});
    const { dialog } = zeige();

    expect(within(dialog).getByText('Die Meldung der Seite')).toBeInTheDocument();
  });

  it('„Abbrechen" schickt nichts und schliesst', async () => {
    const fetchMock = fetchNachPfad({});
    const nutzer = userEvent.setup();
    const { dialog, onEnde, onStorniert } = zeige();

    await nutzer.type(within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' }), 'egal');
    await nutzer.click(within(dialog).getByRole('button', { name: 'Abbrechen' }));

    expect(onEnde).toHaveBeenCalledTimes(1);
    expect(onStorniert).not.toHaveBeenCalled();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('storniert auf dem gezeigten Stand mit dem Grund und schliesst erst nach dem Erfolg', async () => {
    let rumpf: unknown = null;
    const fetchMock = fetchNachPfad({
      [WEG_STORNO]: (gesendet) => {
        rumpf = alsJson(gesendet);
        return json(200, STORNIERT)();
      },
    });
    const nutzer = userEvent.setup();
    const { dialog, onEnde, onStorniert, onAbgewiesen } = zeige();

    await nutzer.type(
      within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' }),
      'falscher Empfänger',
    );
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    await vi.waitFor(() => {
      expect(onEnde).toHaveBeenCalledTimes(1);
    });
    expect(rumpf).toEqual({ grund: 'falscher Empfänger' });
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/storno',
      expect.objectContaining({
        method: 'POST',
        headers: expect.objectContaining({ 'If-Match': '"5"' }) as unknown,
      }),
    );
    expect(onStorniert).toHaveBeenCalledWith(parseRechnung(STORNIERT));
    expect(onAbgewiesen).not.toHaveBeenCalled();
  });

  it('schickt einen leeren Grund als null', async () => {
    let rumpf: unknown = 'nichts';
    fetchNachPfad({
      [WEG_STORNO]: (gesendet) => {
        rumpf = alsJson(gesendet);
        return json(200, { ...STORNIERT, stornoGrund: null })();
      },
    });
    const nutzer = userEvent.setup();
    const { dialog, onEnde } = zeige();

    await nutzer.type(within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' }), '   ');
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    await vi.waitFor(() => {
      expect(onEnde).toHaveBeenCalledTimes(1);
    });
    expect(rumpf).toEqual({ grund: null });
  });

  it('bleibt bei 409 mit dem eingegebenen Grund offen und reicht die Abweisung weiter', async () => {
    fetchNachPfad({ [WEG_STORNO]: ABWEISUNG });
    const nutzer = userEvent.setup();
    const { dialog, onEnde, onStorniert, onAbgewiesen } = zeige();

    const feld = within(dialog).getByRole('textbox', { name: 'Grund (freiwillig)' });
    await nutzer.type(feld, 'falscher Empfänger');
    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    await vi.waitFor(() => {
      expect(onAbgewiesen).toHaveBeenCalledTimes(1);
    });
    expect(onEnde).not.toHaveBeenCalled();
    expect(onStorniert).not.toHaveBeenCalled();
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(feld).toHaveValue('falscher Empfänger');
    // Die Tasten sind wieder frei: Nach der Abweisung laesst sich abbrechen oder erneut versuchen.
    expect(within(dialog).getByRole('button', { name: 'Stornieren' })).toBeEnabled();
  });

  it('bleibt bei einer fachlichen Abweisung offen', async () => {
    fetchNachPfad({
      [WEG_STORNO]: problem(409, 'Diese Rechnungsnummer ist schon vergeben: 0008-2026'),
    });
    const nutzer = userEvent.setup();
    const { dialog, onEnde, onAbgewiesen } = zeige();

    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    await vi.waitFor(() => {
      expect(onAbgewiesen).toHaveBeenCalledTimes(1);
    });
    expect(onEnde).not.toHaveBeenCalled();
  });

  it('sperrt beide Tasten und das Schliessen, solange das Storno laeuft', async () => {
    // Die Wartenden in einer Liste statt in einer Variablen mit Ersatzwert: Ein nie gerufener
    // Ersatzwert waere eine Funktion ohne Abdeckung.
    const wartende: ((antwort: Response) => void)[] = [];
    fetchNachPfad({
      [WEG_STORNO]: () =>
        new Promise<Response>((loesen) => {
          wartende.push(loesen);
        }),
    });
    const nutzer = userEvent.setup();
    const { dialog, onEnde } = zeige();

    await nutzer.click(within(dialog).getByRole('button', { name: 'Stornieren' }));

    expect(within(dialog).getByRole('button', { name: 'Stornieren' })).toBeDisabled();
    expect(within(dialog).getByRole('button', { name: 'Abbrechen' })).toBeDisabled();
    await nutzer.keyboard('{Escape}');
    expect(onEnde).not.toHaveBeenCalled();

    for (const loesen of wartende) {
      loesen(json(200, STORNIERT)());
    }
    await vi.waitFor(() => {
      expect(onEnde).toHaveBeenCalledTimes(1);
    });
  });

  it('schliesst mit Escape, solange nichts laeuft', async () => {
    fetchNachPfad({});
    const nutzer = userEvent.setup();
    const { onEnde } = zeige();

    await nutzer.keyboard('{Escape}');

    expect(onEnde).toHaveBeenCalledTimes(1);
  });
});
