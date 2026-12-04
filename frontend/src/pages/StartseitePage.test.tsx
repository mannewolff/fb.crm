import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import StartseitePage from './StartseitePage';
import { KopfPfadProvider } from '../components/KopfPfad';
import { heute } from '../lib/tag';
import { fetchNachPfad, json, leer } from '../test/fetchNachPfad';
import type { Routen } from '../test/fetchNachPfad';
import { renderMitTheme } from '../test/render';

// Die Karte „Wiedervorlagen" fragt nach dem Schreibrecht; ohne Angabe gilt C-Level (Issue #577).
vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

const OHNE_MONAT = 'GET /api/startseite';
const WEG_FORECAST = '/api/startseite/forecast';
const FORECAST = `GET ${WEG_FORECAST}`;
const WEG_SEPTEMBER = '/api/startseite?zeitraum=2026-09';
const SEPTEMBER = `GET ${WEG_SEPTEMBER}`;

/**
 * Der Weg der Karte „Wiedervorlagen" mit dem heutigen Tag der Ortszeit (Plan #568, E8, E19).
 *
 * Eine Funktion und keine Konstante: Der Tag wird gelesen, wenn die Tafel entsteht, wie die Karte
 * ihn beim Laden liest.
 */
function wegWiedervorlagen(): string {
  return `/api/wiedervorlagen/faellig?bis=${heute()}`;
}

/** Die zwoelf waehlbaren Monate, wie der Server sie schickt — neuester zuerst. */
const MONATE: readonly string[] = [
  '2026-10',
  '2026-09',
  '2026-08',
  '2026-07',
  '2026-06',
  '2026-05',
  '2026-04',
  '2026-03',
  '2026-02',
  '2026-01',
  '2025-12',
  '2025-11',
];

/** Ein Stand mit allen drei Kennzahlen gefuellt, wie das Backend ihn schreibt. */
const STAND = {
  zeitraum: { art: 'MONAT', wert: '2026-10' },
  waehlbar: { jahre: ['2026', '2025'], monate: MONATE },
  inArbeit: [
    {
      angebotId: 11,
      firmaName: 'IT Bildungshaus',
      angebotDatum: '2026-09-24',
      angebotTitel: 'Java-Grundkurs',
      status: 'BESTELLT',
    },
    {
      angebotId: 12,
      firmaName: 'Adler AG',
      angebotDatum: '2026-09-28',
      angebotTitel: null,
      status: 'ERLEDIGT',
    },
  ],
  nichtAbgerechnet: {
    netto: 1800,
    erfasstImZeitraum: 600,
    angebote: [
      {
        angebotId: 11,
        firmaName: 'IT Bildungshaus',
        angebotDatum: '2026-09-24',
        angebotTitel: 'Java-Grundkurs',
        netto: 1800,
      },
    ],
  },
  abgerechnet: {
    netto: 9600,
    brutto: 11424,
    anzahl: 3,
    offenNetto: 360,
    offenAnzahl: 1,
    monate: [],
  },
  offeneRechnungen: {
    netto: 360,
    anzahl: 1,
    ueberfaelligNetto: 0,
    rechnungen: [
      {
        nachgetragen: false,
        id: 7,
        nummer: 'R26-0007',
        firmaName: 'IT Bildungshaus',
        rechnungDatum: '2026-10-02',
        netto: 360,
        faelligAm: null,
        ueberfaellig: false,
      },
    ],
  },
  interneStundenImZeitraum: 12.5,
};

/**
 * Der Forecast, wie das Backend ihn schreibt: das Angebot an IT Bildungshaus aus #302 unter 2027.
 *
 * Er steht in jeder Routen-Tafel ({@link mitRouten}): Die Seite fragt ihn bei jedem Aufbau, und
 * `fetchNachPfad` weist einen Pfad ohne Eintrag laut ab (Issue #313).
 */
const FORECAST_STAND = {
  jahre: [
    {
      jahr: '2027',
      zugesagtNetto: 0,
      angebotenNetto: 17820,
      summeNetto: 17820,
      positionen: [
        {
          angebotId: 14,
          angebotPositionId: 41,
          firmaName: 'IT Bildungshaus',
          angebotDatum: '2026-10-15',
          angebotTitel: null,
          bezeichnung: 'Aufwände Mai 2027',
          leistungsmonat: 5,
          netto: 8100,
        },
      ],
    },
  ],
};

/** Die Jahreszeile des Forecasts, wie die Tafel sie schreibt. */
const FORECAST_2027 = '20270,00 €17.820,00 €17.820,00 €';

/** Derselbe Monat, aber nichts darin — alle drei Kennzahlen stehen auf null. */
const LEERER_STAND = {
  zeitraum: { art: 'MONAT', wert: '2026-10' },
  waehlbar: { jahre: ['2026', '2025'], monate: MONATE },
  inArbeit: [],
  nichtAbgerechnet: { netto: 0, erfasstImZeitraum: 0, angebote: [] },
  abgerechnet: { netto: 0, brutto: 0, anzahl: 0, offenNetto: 0, offenAnzahl: 0, monate: [] },
  offeneRechnungen: { netto: 0, anzahl: 0, ueberfaelligNetto: 0, rechnungen: [] },
  interneStundenImZeitraum: 0,
};

/**
 * Ein Stand, dessen Monate keine Browser-Uhr liefern wuerde — weit in der Zukunft.
 *
 * Er traegt den Nachweis, dass die Wahl die Monate der Antwort anbietet und keine hier
 * gerechneten (Entscheidung am Issue, Plan #208 E17).
 */
const FERNER_STAND = {
  ...LEERER_STAND,
  zeitraum: { art: 'MONAT', wert: '2031-03' },
  waehlbar: { jahre: ['2031'], monate: ['2031-03', '2031-02', '2031-01'] },
};

/**
 * Dasselbe Geschaeft bei Jahreswahl (#273, Kriterien 4, 5 und 7).
 *
 * „Angebote in Arbeit" und die grosse Zahl von „Noch nicht abgerechnet" stehen wie in
 * {@link STAND}: Sie haben keinen Zeitraum (Kriterium 6). Die Monatszeilen ergeben zusammen die
 * Kennzahl, wie der Server sie schreibt.
 */
const JAHRES_STAND = {
  ...STAND,
  zeitraum: { art: 'JAHR', wert: '2026' },
  nichtAbgerechnet: { ...STAND.nichtAbgerechnet, erfasstImZeitraum: 7200 },
  abgerechnet: {
    netto: 9600,
    brutto: 11424,
    anzahl: 3,
    offenNetto: 360,
    offenAnzahl: 1,
    monate: [
      { monat: '2026-03', anzahl: 1, netto: 3600, brutto: 4284, offenNetto: 0, offenAnzahl: 0 },
      { monat: '2026-09', anzahl: 2, netto: 6000, brutto: 7140, offenNetto: 360, offenAnzahl: 1 },
    ],
  },
  interneStundenImZeitraum: 80,
};

/** Ein Jahr ganz ohne gestellte Rechnung. */
const LEERES_JAHR = {
  ...LEERER_STAND,
  zeitraum: { art: 'JAHR', wert: '2026' },
};

const JAHR_2026 = 'GET /api/startseite?zeitraum=2026';

const WEG_OKTOBER = '/api/startseite?zeitraum=2026-10';
const OKTOBER = `GET ${WEG_OKTOBER}`;

/**
 * Der Anlass von Issue #284: eine gestellte, nicht bezahlte Rechnung im Oktober 2026 ueber 360,00 €
 * netto, bei Wahl des Jahres 2026. Der Oktober traegt sie, der Maerz nichts Offenes.
 */
const JAHR_MIT_OFFENEM = {
  ...LEERER_STAND,
  zeitraum: { art: 'JAHR', wert: '2026' },
  abgerechnet: {
    netto: 3960,
    brutto: 4712.4,
    anzahl: 2,
    offenNetto: 360,
    offenAnzahl: 1,
    monate: [
      { monat: '2026-03', anzahl: 1, netto: 3600, brutto: 4284, offenNetto: 0, offenAnzahl: 0 },
      { monat: '2026-10', anzahl: 1, netto: 360, brutto: 428.4, offenNetto: 360, offenAnzahl: 1 },
    ],
  },
};

/** Derselbe Bestand, aber der Oktober gewaehlt — dann steht keine Monatsliste da. */
const MONAT_MIT_OFFENEM = {
  ...LEERER_STAND,
  zeitraum: { art: 'MONAT', wert: '2026-10' },
  abgerechnet: {
    netto: 360,
    brutto: 428.4,
    anzahl: 1,
    offenNetto: 360,
    offenAnzahl: 1,
    monate: [],
  },
};

/** Dasselbe Jahr, nachdem die Oktober-Rechnung auf bezahlt gestellt wurde (#284). */
const JAHR_ALLES_BEZAHLT = {
  ...JAHR_MIT_OFFENEM,
  abgerechnet: {
    ...JAHR_MIT_OFFENEM.abgerechnet,
    offenNetto: 0,
    offenAnzahl: 0,
    monate: JAHR_MIT_OFFENEM.abgerechnet.monate.map((zeile) => ({
      ...zeile,
      offenNetto: 0,
      offenAnzahl: 0,
    })),
  },
};

/**
 * Zwei offene Rechnungen, eine je Art — dieselbe Kennung 7 in beiden Kennungsraeumen (Issue #285).
 *
 * Absichtlich dieselbe Zahl: Nur so zeigt sich, dass erst Art und Kennung zusammen den Weg
 * bestimmen und die Liste auch zwei Zeilen mit gleicher Kennung auseinanderhalten kann.
 */
const MIT_NACHGETRAGENER = {
  ...STAND,
  offeneRechnungen: {
    netto: 500,
    anzahl: 2,
    ueberfaelligNetto: 0,
    rechnungen: [
      ...STAND.offeneRechnungen.rechnungen,
      {
        nachgetragen: true,
        id: 7,
        nummer: 'AR-1',
        firmaName: 'Adler AG',
        rechnungDatum: '2026-10-05',
        netto: 140,
        faelligAm: null,
        ueberfaellig: false,
      },
    ],
  },
};

/** Die Werte der Eintraege in einer Gruppe der Wahl, in ihrer Reihenfolge. */
function werteIn(gruppe: HTMLElement): string[] {
  return within(gruppe)
    .getAllByRole('option')
    .map((option) => (option as HTMLOptionElement).value);
}

/** Die Adresse — daran haengt, was der Monatswechsel in `?zeitraum=` geschrieben hat. */
function Adresse() {
  const ort = useLocation();
  return <p data-testid="adresse">{`${ort.pathname}${ort.search}`}</p>;
}

function renderSeite(adresse = '/') {
  return renderMitTheme(
    <MemoryRouter initialEntries={[adresse]}>
      <KopfPfadProvider>
        <StartseitePage />
        <Adresse />
      </KopfPfadProvider>
    </MemoryRouter>,
  );
}

/**
 * Das fetch-Doppel der Seite, immer mit dem Weg des Forecasts (Issue #313) und dem der Karte
 * „Wiedervorlagen" mit leerer Liste (Plan #568, E19).
 *
 * Die Eintraege stehen hier und nicht in jeder einzelnen Tafel: Die Seite fragt beide bei jedem
 * Aufbau, unabhaengig vom Zeitraum. Wer einen anders braucht, ueberschreibt ihn in seiner Tafel.
 * Die Karte wird nicht ersetzt: Ohne Antwort meldete sie einen Ausfall, und Erwartungen an genau
 * eine Meldung wuerden rot.
 */
function mitRouten(routen: Routen) {
  return fetchNachPfad({
    [FORECAST]: json(200, FORECAST_STAND),
    [`GET ${wegWiedervorlagen()}`]: json(200, { wiedervorlagen: [] }),
    ...routen,
  });
}

/** Die Stellen der vier Kacheln im Raster, in ihrer zugesagten Reihenfolge (Issue #285). */
const IN_ARBEIT = 0;
const OFFEN = 1;
const OFFENE_RECHNUNGEN = 2;
const ABGERECHNET = 3;

/**
 * Die Kachel an ihrer Stelle im Raster.
 *
 * Nach Stelle und nicht nach Beschriftung gesucht: Die Reihenfolge ist Teil der Zusage, und eine
 * Suche braeuchte einen Zweig fuer „nicht gefunden", den kein Testfall geht.
 */
async function kachel(stelle: number): Promise<HTMLElement> {
  return (await screen.findAllByTestId('kennzahlkachel'))[stelle];
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('StartseitePage (Issue #216; #206 Kriterien 1, 3 bis 8)', () => {
  it('nennt sich „Start" und zeigt den Ladehinweis, solange nichts da ist', () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    expect(screen.getByRole('heading', { level: 1, name: 'Start' })).toBeInTheDocument();
    expect(screen.getByText('Der Geschäftsstand wird geladen …')).toBeInTheDocument();
  });

  it('zeigt die vier Kennzahlen als Kacheln mit ihren Zahlen', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    expect(await kachel(IN_ARBEIT)).toHaveTextContent('Angebote in Arbeit2');
    const offen = await kachel(OFFEN);
    expect(offen).toHaveTextContent('Noch nicht abgerechnet');
    expect(offen).toHaveTextContent('1.800,00 €');
    expect(offen).toHaveTextContent('Im Monat erfasst: 600,00 €');
    const abgerechnet = await kachel(ABGERECHNET);
    expect(abgerechnet).toHaveTextContent('Abgerechnet');
    expect(abgerechnet).toHaveTextContent('9.600,00 €');
    expect(abgerechnet).toHaveTextContent('11.424,00 € brutto');
  });

  it('traegt „Offene Rechnungen" als dritte Kachel mit Betrag und Zahl im Wort (#285)', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    const offeneRechnungen = await kachel(OFFENE_RECHNUNGEN);
    expect(offeneRechnungen).toHaveTextContent('Offene Rechnungen');
    expect(offeneRechnungen).toHaveTextContent('360,00 €');
    expect(within(offeneRechnungen).getByTestId('kennzahlkachel-zweitzeile')).toHaveTextContent(
      '1 Rechnung',
    );
    // „Abgerechnet" traegt die Zeile nicht mehr — sie ist eine eigene Kachel geworden (#285).
    expect(await kachel(ABGERECHNET)).not.toHaveTextContent(/offen/u);
  });

  it('zeigt die Angebote in Arbeit mit Firma, Datum und Status', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    const tafel = await screen.findByRole('table', { name: 'Angebote in Arbeit' });
    expect(within(tafel).getByText('IT Bildungshaus')).toBeInTheDocument();
    expect(within(tafel).getByText('Bestellt')).toBeInTheDocument();
    expect(within(tafel).getByText('Erledigt')).toBeInTheDocument();
    // Kriterium 7 (Issue #324): Das Angebot ohne Titel fuehrt weiter ueber sein Datum.
    expect(within(tafel).getByRole('link', { name: '28.09.2026' })).toHaveAttribute(
      'href',
      '/angebote/12',
    );
  });

  it('zeigt die nicht abgerechneten Angebote mit ihrem Anteil und fuehrt zum Angebot', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    const tafel = await screen.findByRole('table', { name: 'Noch nicht abgerechnet' });
    expect(within(tafel).getByText('1.800,00 €')).toBeInTheDocument();
    expect(within(tafel).getByRole('link', { name: 'Java-Grundkurs' })).toHaveAttribute(
      'href',
      '/angebote/11',
    );
  });

  it('Szenario: Angebotskarten der Startseite', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    for (const name of ['Angebote in Arbeit', 'Noch nicht abgerechnet']) {
      const tafel = await screen.findByRole('table', { name });
      expect(within(tafel).getByRole('link', { name: 'Java-Grundkurs' })).toHaveAttribute(
        'href',
        '/angebote/11',
      );
      // Kriterium 8: Die Angebotszelle bricht einen langen Titel um, statt ihn abzuschneiden (E10).
      const zelle = within(tafel)
        .getAllByRole('cell')
        .filter((kandidat) => within(kandidat).queryByRole('link', { name: 'Java-Grundkurs' }));
      expect(zelle).toHaveLength(1);
      expect(zelle[0]).not.toHaveStyle({ whiteSpace: 'nowrap' });
    }
  });

  it('zeigt in beiden Karten ein Angebot ohne Titel weiter mit seinem Datum (Kriterium 7)', async () => {
    const ohneTitel = {
      ...STAND,
      inArbeit: STAND.inArbeit.map((zeile) => ({ ...zeile, angebotTitel: null })),
      nichtAbgerechnet: {
        ...STAND.nichtAbgerechnet,
        angebote: STAND.nichtAbgerechnet.angebote.map((zeile) => ({
          ...zeile,
          angebotTitel: null,
        })),
      },
    };
    mitRouten({ [OHNE_MONAT]: json(200, ohneTitel) });

    renderSeite();

    for (const name of ['Angebote in Arbeit', 'Noch nicht abgerechnet']) {
      const tafel = await screen.findByRole('table', { name });
      expect(within(tafel).getByRole('link', { name: '24.09.2026' })).toHaveAttribute(
        'href',
        '/angebote/11',
      );
    }
  });

  it('traegt bei „Abgerechnet" eine weiche Taste auf die Rechnungen', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    expect(await screen.findByRole('link', { name: 'Zu den Rechnungen' })).toHaveAttribute(
      'href',
      '/rechnungen',
    );
  });

  it('bietet genau die Monate aus dem Feld „monate" an, nicht hier gerechnete', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, FERNER_STAND) });

    renderSeite();

    const wahl = await screen.findByRole('combobox', { name: 'Zeitraum' });
    expect(werteIn(within(wahl).getByRole('group', { name: 'Monate' }))).toEqual(
      FERNER_STAND.waehlbar.monate,
    );
    expect(wahl).toHaveValue('2031-03');
    expect(screen.getByRole('option', { name: 'März 2031' })).toBeInTheDocument();
  });

  it('schreibt den gewaehlten Monat in die Adresse und laedt ihn neu', async () => {
    const nutzer = userEvent.setup();
    mitRouten({
      [OHNE_MONAT]: json(200, STAND),
      [SEPTEMBER]: json(200, { ...LEERER_STAND, zeitraum: { art: 'MONAT', wert: '2026-09' } }),
    });

    renderSeite();
    await nutzer.selectOptions(await screen.findByRole('combobox', { name: 'Zeitraum' }), '2026-09');

    expect(screen.getByTestId('adresse')).toHaveTextContent('/?zeitraum=2026-09');
    expect(await screen.findByText('Keine Rechnung in diesem Monat.')).toBeInTheDocument();
  });

  it('gibt den Monat aus der Adresse in den Abruf', async () => {
    const aufruf = mitRouten({ [SEPTEMBER]: json(200, { ...STAND, zeitraum: { art: 'MONAT', wert: '2026-09' } }) });

    renderSeite('/?zeitraum=2026-09');

    await screen.findByRole('table', { name: 'Angebote in Arbeit' });
    expect(aufruf.mock.calls.map(([ziel]) => ziel)).toEqual([
      wegWiedervorlagen(),
      WEG_SEPTEMBER,
      WEG_FORECAST,
    ]);
  });

  it('fragt ohne Parameter, wenn in der Adresse kein Monat steht', async () => {
    const aufruf = mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite('/?zeitraum=uebermorgen');

    await screen.findByRole('table', { name: 'Angebote in Arbeit' });
    expect(aufruf.mock.calls.map(([ziel]) => ziel)).toEqual([
      wegWiedervorlagen(),
      '/api/startseite',
      WEG_FORECAST,
    ]);
  });

  it('meldet den Ausfall, wenn der Stand nicht zu erreichen ist', async () => {
    mitRouten({ [OHNE_MONAT]: leer(500) });

    renderSeite();

    // Am Text gefragt und nicht ueber `findByRole('alert')`: Die Forecast-Karte traegt ihre eigene
    // Meldung, und zwei Meldungen liessen die Suche nach einer scheitern (Issue #313).
    expect(
      await screen.findByText(/Der Geschäftsstand ist gerade nicht zu erreichen\./u),
    ).toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: 'Zeitraum' })).not.toBeInTheDocument();
  });

  it('zeigt die internen Stunden des Monats getrennt von allen Betraegen', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    const zeile = await screen.findByText('Interne Stunden im gewählten Monat: 12,50 Std.');
    const kacheln = await screen.findAllByTestId('kennzahlkachel');
    expect(kacheln.some((eine) => eine.contains(zeile))).toBe(false);
  });

  it('zeigt die internen Stunden auch bei null — als 0,00 Std.', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, LEERER_STAND) });

    renderSeite();

    expect(
      await screen.findByText('Interne Stunden im gewählten Monat: 0,00 Std.'),
    ).toBeInTheDocument();
  });

  it('zeigt im leeren Monat Nullen in den Kacheln und je Liste einen Satz', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, LEERER_STAND), [FORECAST]: json(200, { jahre: [] }) });

    renderSeite();

    expect(await kachel(IN_ARBEIT)).toHaveTextContent('Angebote in Arbeit0');
    expect(await kachel(OFFEN)).toHaveTextContent('0,00 €');
    expect(await kachel(OFFENE_RECHNUNGEN)).toHaveTextContent('0,00 €');
    expect(
      within(await kachel(OFFENE_RECHNUNGEN)).getByTestId('kennzahlkachel-zweitzeile'),
    ).toHaveTextContent('keine Rechnung');
    expect(await kachel(ABGERECHNET)).toHaveTextContent('0,00 €');
    expect(screen.getByText('Kein Angebot ist gerade in Arbeit.')).toBeInTheDocument();
    expect(
      screen.getByText('Nichts offen — alle erfasste Zeit ist abgerechnet.'),
    ).toBeInTheDocument();
    expect(screen.getByText('Keine Rechnung ist offen.')).toBeInTheDocument();
    expect(screen.getByText('Keine Rechnung in diesem Monat.')).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });
});

describe('StartseitePage: Zeitraumwahl (Issue #281; #273 Kriterien 1, 2, 5 bis 9)', () => {
  it('ordnet die Wahl in die Gruppen „Jahre" und „Monate"', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    const wahl = await screen.findByRole('combobox', { name: 'Zeitraum' });
    expect(werteIn(within(wahl).getByRole('group', { name: 'Jahre' }))).toEqual(['2026', '2025']);
    expect(werteIn(within(wahl).getByRole('group', { name: 'Monate' }))).toEqual(MONATE);
    expect(within(wahl).getByRole('option', { name: '2025' })).toBeInTheDocument();
    expect(within(wahl).getByRole('option', { name: 'Oktober 2026' })).toBeInTheDocument();
  });

  it('schreibt das gewaehlte Jahr in die Adresse und laedt es', async () => {
    const nutzer = userEvent.setup();
    mitRouten({ [OHNE_MONAT]: json(200, STAND), [JAHR_2026]: json(200, JAHRES_STAND) });

    renderSeite();
    await nutzer.selectOptions(await screen.findByRole('combobox', { name: 'Zeitraum' }), '2026');

    expect(screen.getByTestId('adresse')).toHaveTextContent('/?zeitraum=2026');
    expect(await screen.findByRole('table', { name: 'Abgerechnet' })).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Zeitraum' })).toHaveValue('2026');
  });

  it('nennt bei Jahreswahl das Jahr in der Kachel und bei den internen Stunden', async () => {
    mitRouten({ [JAHR_2026]: json(200, JAHRES_STAND) });

    renderSeite('/?zeitraum=2026');

    expect(await kachel(OFFEN)).toHaveTextContent('Im Jahr erfasst: 7.200,00 €');
    expect(
      screen.getByText('Interne Stunden im gewählten Jahr: 80,00 Std.'),
    ).toBeInTheDocument();
    expect(screen.queryByText(/Im Monat erfasst/u)).not.toBeInTheDocument();
  });

  it('nennt bei Monatswahl den Monat in der Kachel und bei den internen Stunden', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    expect(await kachel(OFFEN)).toHaveTextContent('Im Monat erfasst: 600,00 €');
    expect(
      screen.getByText('Interne Stunden im gewählten Monat: 12,50 Std.'),
    ).toBeInTheDocument();
    expect(screen.queryByText(/Im Jahr erfasst/u)).not.toBeInTheDocument();
  });

  it('zeigt bei Jahreswahl je Monat eine Zeile und darunter die Summe des Jahres', async () => {
    mitRouten({ [JAHR_2026]: json(200, JAHRES_STAND) });

    renderSeite('/?zeitraum=2026');

    const tafel = await screen.findByRole('table', { name: 'Abgerechnet' });
    expect(
      within(tafel)
        .getAllByRole('columnheader')
        .map((kopf) => kopf.textContent),
    ).toEqual(['Monat', 'Rechnungen', 'Netto', 'Brutto', 'Offen']);
    const zeilen = within(tafel).getAllByRole('row').slice(1);
    expect(zeilen.map((zeile) => zeile.textContent)).toEqual([
      'März 202613.600,00 €4.284,00 €—',
      'September 202626.000,00 €7.140,00 €360,00 €',
      'Summe 202639.600,00 €11.424,00 €360,00 €',
    ]);
    expect(within(tafel).getByRole('rowheader', { name: 'Summe 2026' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Zu den Rechnungen' })).toHaveAttribute(
      'href',
      '/rechnungen',
    );
  });

  it('zeigt eine Stornorechnung im Mai mit Minus und den Maerz unveraendert (Plan #514, E16)', async () => {
    mitRouten({
      [JAHR_2026]: json(200, {
        ...JAHRES_STAND,
        abgerechnet: {
          netto: -500,
          brutto: -595,
          anzahl: 2,
          offenNetto: 0,
          offenAnzahl: 0,
          monate: [
            { monat: '2026-03', anzahl: 1, netto: 1000, brutto: 1190, offenNetto: 0, offenAnzahl: 0 },
            { monat: '2026-05', anzahl: 1, netto: -1500, brutto: -1785, offenNetto: 0, offenAnzahl: 0 },
          ],
        },
      }),
    });

    renderSeite('/?zeitraum=2026');

    const tafel = await screen.findByRole('table', { name: 'Abgerechnet' });
    const zeilen = within(tafel).getAllByRole('row').slice(1);
    expect(zeilen.map((zeile) => zeile.textContent)).toEqual([
      'März 202611.000,00 €1.190,00 €—',
      'Mai 20261-1.500,00 €-1.785,00 €—',
      'Summe 20262-500,00 €-595,00 €—',
    ]);
    expect(await kachel(ABGERECHNET)).toHaveTextContent('-500,00 €');
  });

  it('fuehrt vom Monatsnamen auf genau diesen Monat', async () => {
    const nutzer = userEvent.setup();
    mitRouten({
      [JAHR_2026]: json(200, JAHRES_STAND),
      [SEPTEMBER]: json(200, { ...STAND, zeitraum: { art: 'MONAT', wert: '2026-09' } }),
    });

    renderSeite('/?zeitraum=2026');

    const tafel = await screen.findByRole('table', { name: 'Abgerechnet' });
    const weg = within(tafel).getByRole('link', { name: 'September 2026' });
    expect(weg).toHaveAttribute('href', '/?zeitraum=2026-09');
    await nutzer.click(weg);

    expect(screen.getByTestId('adresse')).toHaveTextContent('/?zeitraum=2026-09');
    expect(await screen.findByRole('combobox', { name: 'Zeitraum' })).toHaveValue('2026-09');
  });

  it('sagt im Jahr ohne Rechnung „Keine Rechnung in diesem Jahr."', async () => {
    mitRouten({ [JAHR_2026]: json(200, LEERES_JAHR) });

    renderSeite('/?zeitraum=2026');

    expect(await screen.findByText('Keine Rechnung in diesem Jahr.')).toBeInTheDocument();
    expect(screen.queryByText('Keine Rechnung in diesem Monat.')).not.toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Abgerechnet' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Zu den Rechnungen' })).toBeInTheDocument();
  });

  it('laesst die Karte bei Monatswahl, wie sie ist — ohne Tafel und mit ihrem Satz', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, LEERER_STAND) });

    renderSeite();

    expect(await screen.findByText('Keine Rechnung in diesem Monat.')).toBeInTheDocument();
    expect(screen.queryByText('Keine Rechnung in diesem Jahr.')).not.toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Abgerechnet' })).not.toBeInTheDocument();
  });

  it('zeigt bei Monatswahl mit Rechnungen keine Monatsliste', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    await screen.findByRole('table', { name: 'Angebote in Arbeit' });
    expect(screen.queryByRole('table', { name: 'Abgerechnet' })).not.toBeInTheDocument();
    expect(screen.queryByText(/Keine Rechnung/u)).not.toBeInTheDocument();
  });

  it('fragt ohne Parameter, wenn die Adresse keinen traegt', async () => {
    const aufruf = mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite('/');

    await screen.findByRole('table', { name: 'Angebote in Arbeit' });
    expect(aufruf.mock.calls.map(([ziel]) => ziel)).toEqual([
      wegWiedervorlagen(),
      '/api/startseite',
      WEG_FORECAST,
    ]);
  });

  it('laesst „Angebote in Arbeit" und den offenen Stand beim Wechsel aufs Jahr stehen', async () => {
    const nutzer = userEvent.setup();
    mitRouten({ [OHNE_MONAT]: json(200, STAND), [JAHR_2026]: json(200, JAHRES_STAND) });

    renderSeite();
    const imMonat = {
      inArbeit: (await kachel(IN_ARBEIT)).textContent,
      offen: within(await kachel(OFFEN)).getByText('1.800,00 €').textContent,
      tafel: within(screen.getByRole('table', { name: 'Angebote in Arbeit' })).getAllByRole('row')
        .length,
    };
    await nutzer.selectOptions(screen.getByRole('combobox', { name: 'Zeitraum' }), '2026');
    await screen.findByRole('table', { name: 'Abgerechnet' });

    expect((await kachel(IN_ARBEIT)).textContent).toBe(imMonat.inArbeit);
    expect(within(await kachel(OFFEN)).getByText('1.800,00 €').textContent).toBe(imMonat.offen);
    expect(
      within(screen.getByRole('table', { name: 'Angebote in Arbeit' })).getAllByRole('row'),
    ).toHaveLength(imMonat.tafel);
  });
});

/**
 * Das Offene des Zeitraums in der Monatsliste (Issue #284).
 *
 * Der Anlass ist der Oktober 2026 mit einer gestellten, nicht bezahlten Rechnung ueber 360,00 €
 * netto. Geprueft wird, dass die Spalte „Offen" ihn zeigt, dass er mit dem Bezahlen verschwindet
 * und dass „Abgerechnet" dabei unveraendert bleibt. Die Kachel „Offene Rechnungen" steht daneben
 * und traegt eine andere Aussage — sie hat ihren eigenen Block (Issue #285).
 */
describe('StartseitePage: offener Anteil des Zeitraums (Issue #284)', () => {
  /**
   * Die Zelle der Spalte „Offen" einer Zeile — die letzte.
   *
   * Von hinten gezaehlt und nicht mit einer festen Nummer: In der Summenzeile ist die erste Zelle
   * eine Kopfzelle und faellt aus der Rolle `cell` heraus.
   */
  function offenZelle(zeile: HTMLElement): HTMLElement {
    const zellen = within(zeile).getAllByRole('cell');
    return zellen[zellen.length - 1];
  }

  it('zeigt bei Jahreswahl den offenen Betrag in der Monatszeile und in der Summe', async () => {
    mitRouten({ [JAHR_2026]: json(200, JAHR_MIT_OFFENEM) });

    renderSeite('/?zeitraum=2026');

    const tafel = await screen.findByRole('table', { name: 'Abgerechnet' });
    const zeilen = within(tafel).getAllByRole('row').slice(1);
    expect(zeilen.map((zeile) => zeile.textContent)).toEqual([
      'März 202613.600,00 €4.284,00 €—',
      'Oktober 20261360,00 €428,40 €360,00 €',
      'Summe 202623.960,00 €4.712,40 €360,00 €',
    ]);
  });

  it('zeigt bei Monatswahl keine Monatsliste und laesst die Kachel unberuehrt', async () => {
    mitRouten({ [OKTOBER]: json(200, MONAT_MIT_OFFENEM) });

    renderSeite('/?zeitraum=2026-10');

    expect(await kachel(ABGERECHNET)).toHaveTextContent('360,00 €');
    expect(await kachel(ABGERECHNET)).not.toHaveTextContent(/offen/u);
    expect(screen.queryByRole('table', { name: 'Abgerechnet' })).not.toBeInTheDocument();
  });

  it('hebt den offenen Betrag hervor und laesst den Gedankenstrich matt', async () => {
    mitRouten({ [JAHR_2026]: json(200, JAHR_MIT_OFFENEM) });

    renderSeite('/?zeitraum=2026');

    const tafel = await screen.findByRole('table', { name: 'Abgerechnet' });
    const zeilen = within(tafel).getAllByRole('row').slice(1);
    // Die Hervorhebung ist eine Aussage und keine Zierde: Ohne sie unterschiede sich der offene
    // Betrag in nichts von Netto und Brutto daneben.
    expect(offenZelle(zeilen[1])).toHaveAttribute('data-offen', 'ja');
    expect(offenZelle(zeilen[0])).toHaveAttribute('data-offen', 'nein');
  });

  it('laesst den Betrag weg, nachdem die Rechnung bezahlt ist', async () => {
    mitRouten({ [JAHR_2026]: json(200, JAHR_ALLES_BEZAHLT) });

    renderSeite('/?zeitraum=2026');

    const tafel = await screen.findByRole('table', { name: 'Abgerechnet' });
    const zeilen = within(tafel).getAllByRole('row').slice(1);
    // „Abgerechnet" bleibt unveraendert: Netto und Brutto zaehlen die bezahlte Rechnung weiter mit.
    expect(zeilen.map((zeile) => zeile.textContent)).toEqual([
      'März 202613.600,00 €4.284,00 €—',
      'Oktober 20261360,00 €428,40 €—',
      'Summe 202623.960,00 €4.712,40 €—',
    ]);
    expect(await kachel(ABGERECHNET)).toHaveTextContent('3.960,00 €');
    expect(await kachel(ABGERECHNET)).toHaveTextContent('4.712,40 € brutto');
  });
});

/**
 * Die Kachel „Offene Rechnungen" und ihre Karte (Issue #285).
 *
 * Der Anlass ist die offene Oktober-Rechnung ueber 360,00 € netto. Geprueft wird, dass Kachel und
 * Karte sie zeigen, dass beide an keinem Zeitraum haengen, dass die Wege beider Arten stimmen und
 * dass der leere Fall seinen Satz traegt.
 */
describe('StartseitePage: Kachel „Offene Rechnungen" (Issue #285)', () => {
  it('zeigt die Karte mit Nummer als Weg, Firma, Datum und Netto', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    const tafel = await screen.findByRole('table', { name: 'Offene Rechnungen' });
    expect(
      within(tafel)
        .getAllByRole('columnheader')
        .map((kopf) => kopf.textContent),
    ).toEqual(['Rechnung', 'Firma', 'Datum', 'Fällig am', 'Netto']);
    const zeilen = within(tafel).getAllByRole('row').slice(1);
    expect(zeilen.map((zeile) => zeile.textContent)).toEqual([
      'R26-0007IT Bildungshaus02.10.2026360,00 €',
    ]);
    expect(within(tafel).getByRole('link', { name: 'R26-0007' })).toHaveAttribute(
      'href',
      '/rechnungen/7',
    );
  });

  it('fuehrt von einer nachgetragenen Rechnung in ihren eigenen Kennungsraum', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, MIT_NACHGETRAGENER) });

    renderSeite();

    const tafel = await screen.findByRole('table', { name: 'Offene Rechnungen' });
    expect(within(tafel).getByRole('link', { name: 'R26-0007' })).toHaveAttribute(
      'href',
      '/rechnungen/7',
    );
    expect(within(tafel).getByRole('link', { name: 'AR-1' })).toHaveAttribute(
      'href',
      '/rechnungen/nachgetragen/7',
    );
    expect(await kachel(OFFENE_RECHNUNGEN)).toHaveTextContent('500,00 €');
    expect(
      within(await kachel(OFFENE_RECHNUNGEN)).getByTestId('kennzahlkachel-zweitzeile'),
    ).toHaveTextContent('2 Rechnungen');
  });

  it('laesst Kachel und Karte beim Wechsel auf das Jahr unberuehrt', async () => {
    const nutzer = userEvent.setup();
    mitRouten({
      [OHNE_MONAT]: json(200, STAND),
      [JAHR_2026]: json(200, JAHRES_STAND),
    });

    renderSeite();
    const imMonat = (await kachel(OFFENE_RECHNUNGEN)).textContent;
    await nutzer.selectOptions(screen.getByRole('combobox', { name: 'Zeitraum' }), '2026');
    await screen.findByRole('table', { name: 'Abgerechnet' });

    expect((await kachel(OFFENE_RECHNUNGEN)).textContent).toBe(imMonat);
    expect(
      within(screen.getByRole('table', { name: 'Offene Rechnungen' })).getAllByRole('row'),
    ).toHaveLength(2);
  });

  it('sagt ohne offene Rechnung „Keine Rechnung ist offen." und zeigt 0,00 €', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, LEERER_STAND) });

    renderSeite();

    expect(await screen.findByText('Keine Rechnung ist offen.')).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Offene Rechnungen' })).not.toBeInTheDocument();
    expect(await kachel(OFFENE_RECHNUNGEN)).toHaveTextContent('0,00 €');
  });
});

/**
 * Fälligkeit auf der Startseite (Issue #596; #507 Kriterien 8, 9, 10; Plan #587, E12, E13).
 *
 * Zwei offene Rechnungen, die ueberfaellige zuerst, wie der Server sie ordnet — die Ansicht sortiert
 * nicht, sie zeigt die gelieferte Reihenfolge.
 */
const MIT_UEBERFAELLIGER = {
  ...STAND,
  offeneRechnungen: {
    netto: 1360,
    anzahl: 3,
    ueberfaelligNetto: 1000,
    rechnungen: [
      {
        nachgetragen: false,
        id: 9,
        nummer: 'R26-0009',
        firmaName: 'Adler AG',
        rechnungDatum: '2026-09-01',
        netto: 1000,
        faelligAm: '2026-09-15',
        ueberfaellig: true,
      },
      {
        nachgetragen: false,
        id: 7,
        nummer: 'R26-0007',
        firmaName: 'IT Bildungshaus',
        rechnungDatum: '2026-10-02',
        netto: 360,
        faelligAm: '2026-10-16',
        ueberfaellig: false,
      },
      {
        nachgetragen: true,
        id: 3,
        nummer: 'AR-1',
        firmaName: 'Adler AG',
        rechnungDatum: '2026-08-05',
        netto: 0,
        faelligAm: null,
        ueberfaellig: false,
      },
    ],
  },
};

describe('StartseitePage: Fälligkeit der offenen Rechnungen (Issue #596)', () => {
  it('nennt in der Kachel „davon überfällig" mit dem Betrag vom Server', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, MIT_UEBERFAELLIGER) });

    renderSeite();

    const offene = await kachel(OFFENE_RECHNUNGEN);
    expect(offene).toHaveTextContent('1.360,00 €');
    expect(within(offene).getByTestId('kennzahlkachel-zweitzeile')).toHaveTextContent(
      '3 Rechnungen',
    );
    expect(within(offene).getByTestId('kennzahlkachel-drittzeile')).toHaveTextContent(
      'davon überfällig: 1.000,00 €',
    );
  });

  it('nennt „davon überfällig: 0,00 €", wenn nichts ueberfaellig ist', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    expect(
      within(await kachel(OFFENE_RECHNUNGEN)).getByTestId('kennzahlkachel-drittzeile'),
    ).toHaveTextContent('davon überfällig: 0,00 €');
  });

  it('gibt den uebrigen Kacheln keine weitere Zeile', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, MIT_UEBERFAELLIGER) });

    renderSeite();

    for (const stelle of [IN_ARBEIT, OFFEN, ABGERECHNET]) {
      expect(
        within(await kachel(stelle)).queryByTestId('kennzahlkachel-drittzeile'),
      ).not.toBeInTheDocument();
    }
  });

  it('zeigt „Fällig am" und kennzeichnet nur die ueberfaellige Zeile, in gelieferter Reihenfolge', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, MIT_UEBERFAELLIGER) });

    renderSeite();

    const tafel = await screen.findByRole('table', { name: 'Offene Rechnungen' });
    const zeilen = within(tafel).getAllByRole('row').slice(1);
    expect(zeilen.map((zeile) => zeile.textContent)).toEqual([
      'R26-0009Adler AG01.09.202615.09.2026Überfällig1.000,00 €',
      'R26-0007IT Bildungshaus02.10.202616.10.2026360,00 €',
      'AR-1Adler AG05.08.20260,00 €',
    ]);
    expect(within(tafel).getAllByText('Überfällig')).toHaveLength(1);
  });
});

/**
 * Die Karte „Forecast" (Issue #313; #302 Kriterien 1 und 7; Plan #303, E8 und E15).
 *
 * Sie hat ihren eigenen Ladeweg ohne Zeitraum und steht ausserhalb des Geschaeftsstands: Ein
 * Wechsel des Zeitraums laesst sie unberuehrt, und der Ausfall des einen Weges nimmt den anderen
 * nicht mit.
 */
describe('StartseitePage: Karte „Forecast" (Issue #313)', () => {
  /** Die Ueberschriften der Karten unterhalb der Kopfkarte, in ihrer Reihenfolge. */
  function kartentitel(): (string | null)[] {
    return screen.getAllByRole('heading', { level: 2 }).map((kopf) => kopf.textContent);
  }

  it('steht als eigene Karte hinter den vier Kennzahl-Karten', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    const tafel = await screen.findByRole('table', { name: 'Forecast' });
    await screen.findByRole('table', { name: 'Angebote in Arbeit' });
    expect(kartentitel()).toEqual([
      'Wiedervorlagen',
      'Angebote in Arbeit',
      'Noch nicht abgerechnet',
      'Offene Rechnungen',
      'Abgerechnet',
      'Forecast',
    ]);
    expect(within(tafel).getAllByRole('row')[1]).toHaveTextContent(FORECAST_2027);
  });

  it('laesst die Zahlen beim Wechsel des Zeitraums stehen und fragt nicht erneut', async () => {
    const nutzer = userEvent.setup();
    const aufruf = mitRouten({
      [OHNE_MONAT]: json(200, STAND),
      [JAHR_2026]: json(200, JAHRES_STAND),
    });

    renderSeite();
    const vorher = (await screen.findByRole('table', { name: 'Forecast' })).textContent;
    await nutzer.selectOptions(
      await screen.findByRole('combobox', { name: 'Zeitraum' }),
      '2026',
    );
    await screen.findByRole('table', { name: 'Abgerechnet' });

    expect(screen.getByRole('table', { name: 'Forecast' }).textContent).toBe(vorher);
    expect(
      aufruf.mock.calls.map(([ziel]) => ziel).filter((ziel) => ziel === WEG_FORECAST),
    ).toHaveLength(1);
  });

  it('bleibt waehrend des Ladens eines neuen Zeitraums stehen', async () => {
    const nutzer = userEvent.setup();
    let liefere!: (wert: Response) => void;
    const spaeter = new Promise<Response>((aufloesen) => {
      liefere = aufloesen;
    });
    mitRouten({ [OHNE_MONAT]: json(200, STAND), [JAHR_2026]: () => spaeter });

    renderSeite();
    await screen.findByRole('table', { name: 'Forecast' });
    await nutzer.selectOptions(
      await screen.findByRole('combobox', { name: 'Zeitraum' }),
      '2026',
    );

    expect(screen.getByText('Der Geschäftsstand wird geladen …')).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Forecast' })).toHaveTextContent(FORECAST_2027);
    liefere(json(200, JAHRES_STAND)());
    expect(await screen.findByRole('table', { name: 'Abgerechnet' })).toBeInTheDocument();
  });

  it('traegt ihre eigene Meldung, wenn ihr Weg scheitert, und die Seite steht weiter', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND), [FORECAST]: leer(500) });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Der Forecast ist gerade nicht zu erreichen.',
    );
    expect(await kachel(IN_ARBEIT)).toHaveTextContent('Angebote in Arbeit2');
    expect(screen.getByRole('table', { name: 'Angebote in Arbeit' })).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Zeitraum' })).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Forecast' })).not.toBeInTheDocument();
  });

  it('bleibt mit ihren Zahlen stehen, wenn der Geschaeftsstand ausfaellt', async () => {
    mitRouten({ [OHNE_MONAT]: leer(500) });

    renderSeite();

    const tafel = await screen.findByRole('table', { name: 'Forecast' });
    expect(
      await screen.findByText(/Der Geschäftsstand ist gerade nicht zu erreichen\./u),
    ).toBeInTheDocument();
    expect(within(tafel).getAllByRole('row')[1]).toHaveTextContent(FORECAST_2027);
    expect(screen.queryByTestId('kennzahlkachel')).not.toBeInTheDocument();
  });

  it('sagt waehrend des Ladens, dass der Forecast geladen wird', () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    expect(screen.getByText('Der Forecast wird geladen …')).toBeInTheDocument();
  });
});

/**
 * Die Karte „Wiedervorlagen" (Issue #577; Plan #568, E18; #502 Kriterien 6 und 8).
 *
 * Die Karte selbst belegt `Wiedervorlagenkarte.test.tsx`. Hier steht, was nur die Seite weiss: wo
 * die Karte steht und dass der Zeitraum, der als Suchparameter in der Seite lebt, sie nicht neu
 * laedt.
 */
describe('StartseitePage: Karte „Wiedervorlagen" (Issue #577)', () => {
  it('Karte „Wiedervorlagen" steht zuerst', async () => {
    mitRouten({ [OHNE_MONAT]: json(200, STAND) });

    renderSeite();

    await screen.findByRole('table', { name: 'Angebote in Arbeit' });
    expect(await screen.findByText('Heute ist nichts fällig.')).toBeInTheDocument();
    const karte = screen.getByRole('heading', { level: 2, name: 'Wiedervorlagen' });
    const start = screen.getByRole('heading', { level: 1, name: 'Start' });
    // Vor der Karte „Start" mit den Kennzahlen; deren `h1` bleibt die einzige der Seite.
    expect(karte.compareDocumentPosition(start) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
    expect(screen.getAllByRole('heading', { level: 2 })[0]).toBe(karte);
  });

  it('nach einem Wechsel des Zeitraums wurde `GET /api/wiedervorlagen/faellig` genau einmal gerufen', async () => {
    const nutzer = userEvent.setup();
    const aufruf = mitRouten({
      [OHNE_MONAT]: json(200, STAND),
      [JAHR_2026]: json(200, JAHRES_STAND),
    });

    renderSeite();
    await screen.findByText('Heute ist nichts fällig.');
    await nutzer.selectOptions(
      await screen.findByRole('combobox', { name: 'Zeitraum' }),
      '2026',
    );
    await screen.findByRole('table', { name: 'Abgerechnet' });

    expect(screen.getByText('Heute ist nichts fällig.')).toBeInTheDocument();
    expect(
      aufruf.mock.calls
        .map(([ziel]) => ziel)
        .filter(
          (ziel) => typeof ziel === 'string' && ziel.startsWith('/api/wiedervorlagen/faellig'),
        ),
    ).toEqual([wegWiedervorlagen()]);
  });
});
