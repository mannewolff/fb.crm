import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { setzeNachtragszustand } from '../api/nachtraege';
import { alsJson, fetchNachPfad, json, problem } from '../test/fetchNachPfad';
import { renderMitTheme } from '../test/render';
import Zahlungsdialog from './Zahlungsdialog';

/**
 * Die Rueckfrage nach dem Zahlungsdatum beim Markieren als bezahlt (Plan #587, E14; #507,
 * Kriterien 2, 11, 12 und 18).
 *
 * Der Dialog ruft die Schnittstelle nicht selbst: Die Seite gibt ihm `bestaetigen` mit ihrem
 * Aufruf. Die Tests reichen dafuer den echten Weg der nachgetragenen Rechnung hinein, damit die
 * Abweisungen so ankommen, wie der Client sie baut.
 */

const WEG = 'PUT /api/nachgetragene-rechnungen/7/zustand';

const BEZAHLT = {
  id: 7,
  firmaId: 5,
  firmaName: 'Adler AG',
  nummer: 'RE-2026-014',
  rechnungDatum: '2026-03-12',
  netto: 1000.5,
  brutto: 1190.6,
  zustand: 'BEZAHLT',
  dokument: false,
  version: 4,
  bezahltAm: '2026-03-16',
};

/** Die Abweisung des Servers, weil eine Kollegin die Rechnung inzwischen geaendert hat. */
const KONFLIKT = json(409, {
  title: 'Conflict',
  status: 409,
  detail: 'Dieser Eintrag wurde inzwischen geändert.',
  konflikt: { art: 'veraltet', eigenesFenster: false, geaendertVon: 'Anna' },
});

/** Die Abweisung am Feld: das Datum liegt vor dem Rechnungsdatum (#507, Kriterium 12). */
const FELDFEHLER = problem(422, 'Die Angaben sind nicht gültig.', {
  bezahltAm: ['Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen.'],
});

function zeige() {
  const onBezahlt = vi.fn();
  const onNeuLaden = vi.fn();
  const onEnde = vi.fn();
  renderMitTheme(
    <Zahlungsdialog
      bezeichnung="Rechnung RE-2026-014"
      bestaetigen={async (bezahltAm) => {
        onBezahlt(await setzeNachtragszustand(7, 3, 'BEZAHLT', bezahltAm));
      }}
      onNeuLaden={onNeuLaden}
      onEnde={onEnde}
    />,
  );
  const dialog = screen.getByRole('dialog');
  return {
    onBezahlt,
    onNeuLaden,
    onEnde,
    dialog,
    feld: within(dialog).getByLabelText(/Zahlungsdatum/u),
    taste: within(dialog).getByRole('button', { name: 'Als bezahlt markieren' }),
  };
}

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('Zahlungsdialog', () => {
  it('ist mit dem heutigen Tag nach deutscher Zeit vorbelegt (Kriterien 2 und 11)', () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    // 23:30 UTC am 15. März ist in Berlin schon der 16.
    vi.setSystemTime(new Date('2026-03-15T23:30:00Z'));
    fetchNachPfad({});
    const { dialog, feld } = zeige();

    expect(
      within(dialog).getByRole('heading', { name: 'Rechnung RE-2026-014 als bezahlt markieren' }),
    ).toBeInTheDocument();
    expect(feld).toHaveValue('2026-03-16');
    expect(feld).toBeRequired();
  });

  it('schickt das gewaehlte Datum und schliesst erst nach dem Erfolg', async () => {
    let rumpf: unknown = null;
    fetchNachPfad({
      [WEG]: (gesendet) => {
        rumpf = alsJson(gesendet);
        return json(200, BEZAHLT)();
      },
    });
    const nutzer = userEvent.setup();
    const { feld, taste, onBezahlt, onEnde } = zeige();

    await nutzer.clear(feld);
    await nutzer.type(feld, '2026-03-14');
    await nutzer.click(taste);

    await vi.waitFor(() => {
      expect(onEnde).toHaveBeenCalledTimes(1);
    });
    expect(rumpf).toEqual({ zustand: 'BEZAHLT', bezahltAm: '2026-03-14' });
    expect(onBezahlt).toHaveBeenCalledTimes(1);
  });

  it('schickt ein leeres Feld nicht ab und sagt, was fehlt', async () => {
    const fetchMock = fetchNachPfad({});
    const nutzer = userEvent.setup();
    const { dialog, feld, taste, onEnde } = zeige();

    await nutzer.clear(feld);
    await nutzer.click(taste);

    expect(fetchMock).not.toHaveBeenCalled();
    expect(onEnde).not.toHaveBeenCalled();
    expect(within(dialog).getByText('Bitte ein Zahlungsdatum angeben.')).toBeInTheDocument();
    expect(feld).toHaveAccessibleDescription('Bitte ein Zahlungsdatum angeben.');
  });

  it('zeigt die Abweisung am Feld im Dialog, und das Datum bleibt (Kriterium 12)', async () => {
    fetchNachPfad({ [WEG]: FELDFEHLER });
    const nutzer = userEvent.setup();
    const { dialog, feld, taste, onEnde } = zeige();

    await nutzer.clear(feld);
    await nutzer.type(feld, '2026-03-01');
    await nutzer.click(taste);

    await vi.waitFor(() => {
      expect(
        within(dialog).getByText('Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen.'),
      ).toBeInTheDocument();
    });
    expect(feld).toHaveAccessibleDescription(
      'Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen.',
    );
    expect(feld).toHaveValue('2026-03-01');
    expect(onEnde).not.toHaveBeenCalled();
    expect(taste).toBeEnabled();
  });

  it('nimmt die Feldmeldung zurueck, sobald das Datum geaendert wird', async () => {
    fetchNachPfad({ [WEG]: FELDFEHLER });
    const nutzer = userEvent.setup();
    const { dialog, feld, taste } = zeige();

    await nutzer.click(taste);
    await vi.waitFor(() => {
      expect(
        within(dialog).getByText('Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen.'),
      ).toBeInTheDocument();
    });
    await nutzer.clear(feld);
    await nutzer.type(feld, '2026-03-13');

    expect(
      within(dialog).queryByText('Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen.'),
    ).not.toBeInTheDocument();
  });

  it('zeigt den Konflikt mit „Neu laden" im Dialog, und das Datum bleibt (Kriterium 18)', async () => {
    fetchNachPfad({ [WEG]: KONFLIKT });
    const nutzer = userEvent.setup();
    const { dialog, feld, taste, onEnde, onNeuLaden, onBezahlt } = zeige();

    await nutzer.clear(feld);
    await nutzer.type(feld, '2026-03-14');
    await nutzer.click(taste);

    const neuLaden = await within(dialog).findByRole('button', { name: 'Neu laden' });
    expect(within(dialog).getByText('Nicht ausgeführt')).toBeInTheDocument();
    expect(feld).toHaveValue('2026-03-14');
    expect(onEnde).not.toHaveBeenCalled();
    expect(onBezahlt).not.toHaveBeenCalled();

    await nutzer.click(neuLaden);

    expect(onNeuLaden).toHaveBeenCalledTimes(1);
    expect(onEnde).toHaveBeenCalledTimes(1);
  });

  it('zeigt eine fachliche Abweisung ohne Feld mit dem Satz des Servers', async () => {
    fetchNachPfad({
      [WEG]: problem(409, 'Die Rechnung lässt sich in ihrem Zustand nicht als bezahlt markieren.'),
    });
    const nutzer = userEvent.setup();
    const { dialog, taste, onEnde } = zeige();

    await nutzer.click(taste);

    expect(
      await within(dialog).findByText(
        'Die Rechnung lässt sich in ihrem Zustand nicht als bezahlt markieren.',
      ),
    ).toBeInTheDocument();
    expect(onEnde).not.toHaveBeenCalled();
  });

  it('zeigt einen eigenen Satz, wo keine Antwort ankam', async () => {
    const nutzer = userEvent.setup();
    const onEnde = vi.fn();
    renderMitTheme(
      <Zahlungsdialog
        bezeichnung="Rechnung RE-2026-014"
        bestaetigen={() => Promise.reject(new TypeError('Netz weg'))}
        onNeuLaden={vi.fn()}
        onEnde={onEnde}
      />,
    );
    const dialog = screen.getByRole('dialog');

    await nutzer.click(within(dialog).getByRole('button', { name: 'Als bezahlt markieren' }));

    expect(
      await within(dialog).findByText('Das Zahlungsdatum konnte nicht gespeichert werden.'),
    ).toBeInTheDocument();
    expect(onEnde).not.toHaveBeenCalled();
  });

  it('nimmt die Meldung einer frueheren Abweisung beim naechsten Versuch zurueck', async () => {
    let versuche = 0;
    fetchNachPfad({
      [WEG]: () => {
        versuche += 1;
        return versuche === 1 ? KONFLIKT() : json(200, BEZAHLT)();
      },
    });
    const nutzer = userEvent.setup();
    const { dialog, taste, onEnde } = zeige();

    await nutzer.click(taste);
    await within(dialog).findByRole('button', { name: 'Neu laden' });
    await nutzer.click(taste);

    await vi.waitFor(() => {
      expect(onEnde).toHaveBeenCalledTimes(1);
    });
  });

  it('sperrt beide Tasten und das Schliessen, solange das Markieren laeuft', async () => {
    const wartende: ((antwort: Response) => void)[] = [];
    fetchNachPfad({
      [WEG]: () =>
        new Promise<Response>((loesen) => {
          wartende.push(loesen);
        }),
    });
    const nutzer = userEvent.setup();
    const { dialog, taste, onEnde } = zeige();

    await nutzer.click(taste);

    expect(taste).toBeDisabled();
    expect(within(dialog).getByRole('button', { name: 'Abbrechen' })).toBeDisabled();
    await nutzer.keyboard('{Escape}');
    expect(onEnde).not.toHaveBeenCalled();

    for (const loesen of wartende) {
      loesen(json(200, BEZAHLT)());
    }
    await vi.waitFor(() => {
      expect(onEnde).toHaveBeenCalledTimes(1);
    });
  });

  it('„Abbrechen" schickt nichts und schliesst', async () => {
    const fetchMock = fetchNachPfad({});
    const nutzer = userEvent.setup();
    const { dialog, onEnde } = zeige();

    await nutzer.click(within(dialog).getByRole('button', { name: 'Abbrechen' }));

    expect(onEnde).toHaveBeenCalledTimes(1);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('schliesst mit Escape, solange nichts laeuft', async () => {
    fetchNachPfad({});
    const nutzer = userEvent.setup();
    const { onEnde } = zeige();

    await nutzer.keyboard('{Escape}');

    expect(onEnde).toHaveBeenCalledTimes(1);
  });
});
