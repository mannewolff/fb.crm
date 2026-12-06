import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import RechnungenPage from './RechnungenPage';
import { KopfPfadProvider } from '../components/KopfPfad';
import { fetchNachPfad, json, problem } from '../test/fetchNachPfad';
import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

const WEG_LISTE = 'GET /api/rechnungen';
const WEG_WAHL = 'GET /api/rechnungen/abrechenbare-angebote';
const WEG_ANLEGEN = 'POST /api/angebote/9/rechnungen';

/** Eine gestellte Rechnung, wie das Backend sie schreibt. */
const GESTELLT = {
  id: 4,
  nummer: '0001-2026',
  firmaId: 5,
  firmaName: 'Adler AG',
  rechnungDatum: '2026-10-01',
  brutto: 11424,
  zustand: 'GESTELLT',
  nachgetragen: false,
  dokument: true,
  faelligAm: null,
  ueberfaellig: false,
  bezahltAm: null,
  erinnertAm: null,
};

/** Ein Entwurf — ohne Nummer, denn sie entsteht erst mit dem Stellen. */
const ENTWURF = {
  id: 7,
  nummer: null,
  firmaId: 6,
  firmaName: 'Biber GmbH',
  rechnungDatum: '2026-09-28',
  brutto: 2500.03,
  zustand: 'ENTWURF',
  nachgetragen: false,
  dokument: false,
  faelligAm: null,
  ueberfaellig: false,
  bezahltAm: null,
  erinnertAm: null,
};

/**
 * Eine nachgetragene Rechnung mit hinterlegtem Original — mit **derselben** Kennung wie
 * {@link GESTELLT}: Die beiden Kennungsraeume sind getrennt (Plan #259, E21), und erst dieser Fall
 * laesst den Test zum Zeilenschluessel scheitern.
 */
const NACHGETRAGEN = {
  id: 4,
  nummer: 'RE-2026-017',
  firmaId: 6,
  firmaName: 'Biber GmbH',
  rechnungDatum: '2026-09-15',
  brutto: 595,
  zustand: 'GESTELLT',
  nachgetragen: true,
  dokument: true,
  faelligAm: null,
  ueberfaellig: false,
  bezahltAm: null,
  erinnertAm: null,
};

/** Die stornierte Rechnung: Sie bleibt mit Nummer, Betrag und Dokument stehen (Plan #514, E2). */
const STORNIERT = {
  ...GESTELLT,
  zustand: 'STORNIERT',
  stornoGrund: 'Falscher Kunde',
  stornorechnung: { id: 8, nummer: '0002-2026', datum: '2026-11-03' },
  ursprung: null,
};

/** Die Stornorechnung als eigene Zeile: eigene Nummer, eigenes Datum, Betrag mit Minus. */
const STORNORECHNUNG = {
  ...GESTELLT,
  id: 8,
  nummer: '0002-2026',
  rechnungDatum: '2026-11-03',
  brutto: -11424,
  zustand: 'STORNORECHNUNG',
  stornoGrund: 'Falscher Kunde',
  stornorechnung: null,
  ursprung: { id: 4, nummer: '0001-2026', datum: '2026-10-01' },
};

/** Ein abrechenbares Angebot der Wahl „Neue Rechnung" — eines von vor #316, ohne Titel. */
const WAHL = {
  angebotId: 9,
  firmaId: 5,
  firmaName: 'Adler AG',
  angebotDatum: '2026-09-24',
  titel: null,
  offenerBetrag: 9600,
};

/**
 * Zwei Angebote derselben Firma vom selben Tag, beide mit offenem Betrag — der Fall, aus dem der
 * Titel entstanden ist (Issue #327, Szenario „Rechnung zum richtigen Angebot anlegen").
 */
const WAHL_JAVA = {
  ...WAHL,
  firmaName: 'IT-Bildungshaus',
  titel: 'Java-Grundkurs',
};
const WAHL_SPRING = {
  ...WAHL_JAVA,
  angebotId: 10,
  titel: 'Spring-Aufbaukurs',
  offenerBetrag: 4800,
};

/** Der frische Entwurf, mit dem das Anlegen antwortet — die Seite braucht nur seine Kennung. */
const NEUER_ENTWURF = {
  id: 7,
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
  zeilen: [],
  version: 0,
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

/** Die Lage der Zellen einer Zeile, in der Reihenfolge der Spalten. */
const ZELLE_FAELLIG = 3;
const ZELLE_BEZAHLT = 4;
const ZELLE_ZUSTAND = 6;
const ZELLE_DOKUMENT = 7;

/** Die Adresse — daran haengt, ob die Wahl auf die neue Rechnung gefuehrt hat. */
function Adresse() {
  const ort = useLocation();
  return <p data-testid="adresse">{`${ort.pathname}${ort.search}`}</p>;
}

function renderSeite(adresse = '/rechnungen') {
  return renderMitTheme(
    <MemoryRouter initialEntries={[adresse]}>
      <KopfPfadProvider>
        <Routes>
          <Route path="/rechnungen" element={<RechnungenPage />} />
          <Route path="/rechnungen/nachtragen" element={<p>Die Nachtragsmaske</p>} />
          <Route path="/rechnungen/:rechnungId" element={<p>Die Rechnung</p>} />
        </Routes>
        <Adresse />
      </KopfPfadProvider>
    </MemoryRouter>,
  );
}

/**
 * Die Kupfertasten der Ansicht.
 *
 * Sie tragen den Kupferverlauf, die weichen eine Flaeche (CLAUDE-design.md, „Tasten") — die Rolle
 * unterscheidet beide nicht. Gezaehlt wird darum am Verlauf, wie in `AngebotPage.test.tsx`.
 */
function kupfertasten(): readonly HTMLElement[] {
  return [...screen.queryAllByRole('link'), ...screen.queryAllByRole('button')].filter((taste) =>
    getComputedStyle(taste).background.includes('linear-gradient'),
  );
}

/** Die Wahl des Monats im Dialog — ihr zugaenglicher Name ist ihre Beschriftung. */
function monatswahl(): HTMLSelectElement {
  return screen.getByRole('combobox', { name: 'Monat der Arbeitszeit' });
}

beforeEach(() => {
  // Die Monatswahl belegt mit dem laufenden Monat vor; ohne feste Zeit liefe die Probe zum
  // Monatswechsel auf einen anderen Erwartungswert.
  vi.useFakeTimers({ shouldAdvanceTime: true });
  vi.setSystemTime(new Date('2026-11-12T10:00:00Z'));
});

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('RechnungenPage — die Liste (#160, Kriterien 1, 2, 24)', () => {
  it('zeigt waehrend des Ladens einen Hinweis und danach „Rechnungen" als die eine Ueberschrift', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT] }) });

    renderSeite();

    expect(screen.getByText('Rechnungen werden geladen …')).toBeInTheDocument();
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Rechnungen' }),
    ).toBeInTheDocument();
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
  });

  it('zeigt die Zeilen in der Reihenfolge der Antwort, neueste zuerst', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT, ENTWURF] }) });

    renderSeite();

    const tafel = within(await screen.findByRole('table', { name: 'Rechnungen' }));
    expect(tafel.getAllByRole('columnheader').map((kopf) => kopf.textContent)).toEqual([
      'Nummer',
      'Firma',
      'Rechnungsdatum',
      'Fällig am',
      'Bezahlt am',
      'Betrag',
      'Zustand',
      'Dokument',
    ]);
    const zeilen = tafel.getAllByRole('row').slice(1);
    expect(zeilen.map((zeile) => within(zeile).getAllByRole('cell')[0].textContent)).toEqual([
      '0001-2026',
      'Entwurf',
    ]);
  });

  it('stellt den Kopf einer Zahlenspalte rechtsbuendig und die uebrigen links (Issue #286)', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT] }) });

    renderSeite();

    const tafel = within(await screen.findByRole('table', { name: 'Rechnungen' }));
    expect(tafel.getByRole('columnheader', { name: 'Betrag' })).toHaveStyle({ textAlign: 'right' });
    // Nummer und Datum stehen links wie ihre Zellen; „Dokument" ist eine Tastenspalte, keine Zahl.
    for (const name of ['Nummer', 'Rechnungsdatum', 'Fällig am', 'Bezahlt am', 'Dokument']) {
      expect(tafel.getByRole('columnheader', { name })).toHaveStyle({ textAlign: 'left' });
    }
  });

  it('traegt an der gestellten Rechnung Nummer, Firma, Datum, Betrag, Zustand und den Download', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT] }) });

    renderSeite();

    const zeile = within((await screen.findAllByRole('row'))[1]);
    expect(zeile.getByRole('link', { name: '0001-2026' })).toHaveAttribute(
      'href',
      '/rechnungen/4',
    );
    expect(zeile.getByText('Adler AG')).toBeInTheDocument();
    expect(zeile.getByText('01.10.2026')).toBeInTheDocument();
    expect(zeile.getByText('11.424,00 €')).toBeInTheDocument();
    expect(zeile.getByText('Gestellt')).toBeInTheDocument();
    const download = zeile.getByRole('link', { name: 'Herunterladen' });
    expect(download).toHaveAttribute('href', '/api/rechnungen/4/dokument');
    expect(download).toHaveAttribute('download');
  });

  it.each([
    ['BEZAHLT', 'Bezahlt'],
    ['ABGESCHRIEBEN', 'Abgeschrieben'],
  ])('zeigt zu %s den Chip „%s" und weiter das Dokument', async (zustand, wort) => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [{ ...GESTELLT, zustand }] }) });

    renderSeite();

    const zeile = within((await screen.findAllByRole('row'))[1]);
    expect(zeile.getByText(wort)).toBeInTheDocument();
    // Eine bezahlte Rechnung behaelt ihr Dokument (Issue #253).
    expect(zeile.getByRole('link', { name: 'Herunterladen' })).toHaveAttribute(
      'href',
      '/api/rechnungen/4/dokument',
    );
  });

  it('stellt den Entwurf ohne Nummer und ohne „Herunterladen" dar', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [ENTWURF] }) });

    renderSeite();

    const zeile = within((await screen.findAllByRole('row'))[1]);
    expect(zeile.getByRole('link', { name: 'Entwurf' })).toHaveAttribute('href', '/rechnungen/7');
    expect(zeile.queryByRole('link', { name: 'Herunterladen' })).not.toBeInTheDocument();
    expect(zeile.getByText('2.500,03 €')).toBeInTheDocument();
  });

  it('sagt im leeren Zustand „Noch keine Rechnung." und laedt dazu ein', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [] }) });

    renderSeite();

    expect(await screen.findByRole('status')).toHaveTextContent(
      'Noch keine Rechnung. Schreiben Sie die erste über „Neue Rechnung" oder tragen Sie eine ' +
        'frühere über „Rechnung nachtragen" nach.',
    );
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('meldet den Ausfall des Weges', async () => {
    fetchNachPfad({ [WEG_LISTE]: problem(500, 'kaputt') });

    renderSeite();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Rechnungen sind gerade nicht zu erreichen.',
    );
  });

  it('traegt genau eine Kupfertaste — „Neue Rechnung"', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT] }) });

    renderSeite();

    await screen.findByRole('table', { name: 'Rechnungen' });
    // Genau eine Kupfertaste je Ansicht (CLAUDE-design.md, Leitgedanke 2). Die Rolle unterscheidet
    // sie nicht von der weichen: „Herunterladen" ist ein Weg, „Neue Rechnung" eine Handlung.
    expect(kupfertasten().map((taste) => taste.textContent)).toEqual(['Neue Rechnung']);
  });
});

describe('RechnungenPage — Storno (Plan #514, E2; #509, Kriterien 1, 8, 9, 10)', () => {
  it('kennzeichnet die stornierte Rechnung mit „Storniert" und behaelt ihr Dokument', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [STORNORECHNUNG, STORNIERT] }) });

    renderSeite();

    const zeile = within((await screen.findAllByRole('row'))[2]);
    expect(zeile.getByRole('link', { name: '0001-2026' })).toHaveAttribute('href', '/rechnungen/4');
    expect(zeile.getByText('Storniert')).toBeInTheDocument();
    expect(zeile.getByText('11.424,00 €')).toBeInTheDocument();
    expect(zeile.getByRole('link', { name: 'Herunterladen' })).toHaveAttribute(
      'href',
      '/api/rechnungen/4/dokument',
    );
  });

  it('zeigt die Stornorechnung als eigene Zeile mit „Stornorechnung", Minusbetrag und Dokument', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [STORNORECHNUNG, STORNIERT] }) });

    renderSeite();

    const zeile = within((await screen.findAllByRole('row'))[1]);
    expect(zeile.getByRole('link', { name: '0002-2026' })).toHaveAttribute('href', '/rechnungen/8');
    expect(zeile.getByText('Adler AG')).toBeInTheDocument();
    expect(zeile.getByText('03.11.2026')).toBeInTheDocument();
    expect(zeile.getByText('Stornorechnung')).toBeInTheDocument();
    expect(zeile.getByText('-11.424,00 €')).toBeInTheDocument();
    const download = zeile.getByRole('link', { name: 'Herunterladen' });
    expect(download).toHaveAttribute('href', '/api/rechnungen/8/dokument');
    expect(download).toHaveAttribute('download');
  });

  it.each([['C_LEVEL'], ['EMPLOYEE'], ['READ_ONLY']] as const)(
    'bietet %s in der Uebersicht keine Taste „Stornieren" (Kriterium 1)',
    async (rolle) => {
      alsRolle(rolle);
      fetchNachPfad({ [WEG_LISTE]: json(200, {
          rechnungen: [{ ...GESTELLT, id: 9, nummer: '0003-2026' }, STORNORECHNUNG, STORNIERT],
        }) });

      renderSeite();

      await screen.findByRole('table', { name: 'Rechnungen' });
      expect(screen.queryByRole('button', { name: /Stornieren/ })).not.toBeInTheDocument();
      expect(screen.queryByRole('link', { name: /Stornieren/ })).not.toBeInTheDocument();
      expect(screen.queryByRole('menuitem', { name: /Stornieren/ })).not.toBeInTheDocument();
    },
  );

  it('zeigt ReadOnly beide Kennzeichen und laesst beide Dokumente herunterladen (Kriterium 20)', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [STORNORECHNUNG, STORNIERT] }) });

    renderSeite();

    const tafel = within(await screen.findByRole('table', { name: 'Rechnungen' }));
    expect(tafel.getByText('Stornorechnung')).toBeInTheDocument();
    expect(tafel.getByText('Storniert')).toBeInTheDocument();
    expect(
      tafel.getAllByRole('link', { name: 'Herunterladen' }).map((l) => l.getAttribute('href')),
    ).toEqual(['/api/rechnungen/8/dokument', '/api/rechnungen/4/dokument']);
  });
});

describe('RechnungenPage — nachgetragene Rechnungen (#254, Kriterien 1, 6, 7; Plan #259)', () => {
  it('fuehrt „Rechnung nachtragen" als weiche Taste vor der Kupfertaste (E25)', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT] }) });

    renderSeite();

    await screen.findByRole('table', { name: 'Rechnungen' });
    const nachtragen = screen.getByRole('link', { name: 'Rechnung nachtragen' });
    const neu = screen.getByRole('button', { name: 'Neue Rechnung' });
    expect(nachtragen).toHaveAttribute('href', '/rechnungen/nachtragen');
    // Links daneben: im Dokument vor der Kupfertaste.
    expect(
      nachtragen.compareDocumentPosition(neu) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(kupfertasten()).toEqual([neu]);
  });

  it('fuehrt „Rechnung nachtragen" auf die Maske', async () => {
    const nutzer = userEvent.setup({ advanceTimers: vi.advanceTimersByTime.bind(vi) });
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [] }) });

    renderSeite();

    await nutzer.click(await screen.findByRole('link', { name: 'Rechnung nachtragen' }));

    expect(await screen.findByText('Die Nachtragsmaske')).toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/nachtragen');
  });

  it('zeigt beide Zeilen bei gleicher Kennung in beiden Arten, ohne doppelten Schluessel (E21)', async () => {
    const warnung = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT, NACHGETRAGEN] }) });

    renderSeite();

    const tafel = within(await screen.findByRole('table', { name: 'Rechnungen' }));
    const zeilen = tafel.getAllByRole('row').slice(1);
    expect(zeilen.map((zeile) => within(zeile).getAllByRole('cell')[0].textContent)).toEqual([
      '0001-2026',
      'RE-2026-017',
    ]);
    expect(
      warnung.mock.calls.filter((aufruf) => String(aufruf[0]).includes('same key')),
    ).toEqual([]);
  });

  it('kennzeichnet die nachgetragene Zeile und fuehrt je Art auf ihren Weg (E21, E22)', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT, NACHGETRAGEN] }) });

    renderSeite();

    const zeilen = (await screen.findAllByRole('row')).slice(1);
    const geschrieben = within(zeilen[0]);
    const nachgetragen = within(zeilen[1]);
    expect(geschrieben.getByRole('link', { name: '0001-2026' })).toHaveAttribute(
      'href',
      '/rechnungen/4',
    );
    expect(geschrieben.queryByText('nachgetragen')).not.toBeInTheDocument();
    expect(nachgetragen.getByRole('link', { name: 'RE-2026-017' })).toHaveAttribute(
      'href',
      '/rechnungen/nachgetragen/4',
    );
    // Neben dem Zustand, nicht an seiner Stelle (Kriterium 6).
    const zustand = nachgetragen.getAllByRole('cell')[ZELLE_ZUSTAND];
    expect(within(zustand).getByText('Gestellt')).toBeInTheDocument();
    expect(within(zustand).getByText('nachgetragen')).toBeInTheDocument();
  });

  it('bietet das Dokument je Art auf seinem Weg an (E18)', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT, NACHGETRAGEN] }) });

    renderSeite();

    const zeilen = (await screen.findAllByRole('row')).slice(1);
    const geschrieben = within(zeilen[0]).getByRole('link', { name: 'Herunterladen' });
    const nachgetragen = within(zeilen[1]).getByRole('link', { name: 'Herunterladen' });
    expect(geschrieben).toHaveAttribute('href', '/api/rechnungen/4/dokument');
    expect(geschrieben).toHaveAttribute('download');
    expect(nachgetragen).toHaveAttribute('href', '/api/nachgetragene-rechnungen/4/dokument');
    expect(nachgetragen).toHaveAttribute('download');
  });

  it.each([
    ['nachgetragen', { ...NACHGETRAGEN, dokument: false }],
    ['von fb.crm geschrieben', { ...GESTELLT, dokument: false }],
  ])(
    'laesst die Spalte „Dokument" ohne Dokument leer, auch gestellt (%s, Kriterium 7)',
    async (_art, rechnung) => {
      fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [rechnung] }) });

      renderSeite();

      const zeile = within((await screen.findAllByRole('row'))[1]);
      expect(zeile.getByText('Gestellt')).toBeInTheDocument();
      expect(zeile.getAllByRole('cell')[ZELLE_DOKUMENT]).toBeEmptyDOMElement();
    },
  );
});

describe('RechnungenPage — je Rolle (Kriterium 10 von #409, Plan #414, A10)', () => {
  it('zeigt ReadOnly die Liste samt „Herunterladen", aber ohne „Neue Rechnung" und „Rechnung nachtragen"', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT] }) });

    renderSeite();

    const zeile = within((await screen.findAllByRole('row'))[1]);
    // Herunterladen liest nur — es bleibt fuer jede Rolle (E4).
    expect(zeile.getByRole('link', { name: 'Herunterladen' })).toHaveAttribute(
      'href',
      '/api/rechnungen/4/dokument',
    );
    expect(screen.queryByRole('button', { name: 'Neue Rechnung' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Rechnung nachtragen' })).not.toBeInTheDocument();
  });

  it('sagt ReadOnly im leeren Zustand nur „Noch keine Rechnung." — ohne Verweis auf die Tasten', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [] }) });

    renderSeite();

    expect(await screen.findByRole('status')).toHaveTextContent(/^Noch keine Rechnung\.$/);
  });

  it('zeigt einem Employee beide Tasten, denn er darf fachlich schreiben', async () => {
    alsRolle('EMPLOYEE');
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [GESTELLT] }) });

    renderSeite();

    expect(await screen.findByRole('button', { name: 'Neue Rechnung' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Rechnung nachtragen' })).toHaveAttribute(
      'href',
      '/rechnungen/nachtragen',
    );
  });
});

describe('RechnungenPage — die Wahl „Neue Rechnung" (#160, Kriterium 2)', () => {
  it('zeigt die abrechenbaren Angebote mit Firma, Angebotsdatum und offenem Betrag', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));

    const wahl = within(await screen.findByRole('dialog'));
    const eintrag = wahl.getByRole('button', { name: /Adler AG/ });
    expect(eintrag).toHaveTextContent('24.09.2026');
    expect(eintrag).toHaveTextContent('9.600,00 €');
  });

  it('Szenario: Rechnung zum richtigen Angebot anlegen', async () => {
    // Angenommen beide Angebote haben noch offene Betraege
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL_JAVA, WAHL_SPRING] }),
    });

    // Wenn Manne eine neue Rechnung anlegt und das Angebot waehlt
    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));

    // Dann zeigt die Auswahl die Angebote „Java-Grundkurs" und „Spring-Aufbaukurs"
    const wahl = within(await screen.findByRole('dialog'));
    const java = wahl.getByRole('button', { name: /Java-Grundkurs/ });
    const spring = wahl.getByRole('button', { name: /Spring-Aufbaukurs/ });
    expect(java).toHaveTextContent('IT-Bildungshaus');
    expect(java).toHaveTextContent('24.09.2026');
    expect(java).toHaveTextContent('9.600,00 €');
    expect(spring).toHaveTextContent('IT-Bildungshaus');
    expect(spring).toHaveTextContent('24.09.2026');
    expect(spring).toHaveTextContent('4.800,00 €');
  });

  it('laesst die Zeile eines Angebots ohne Titel bei Firma, Datum und Betrag (Issue #327, Kriterium 7)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));

    const eintrag = within(await screen.findByRole('dialog')).getByRole('button', {
      name: /Adler AG/,
    });
    // Genau Firma, Datum und Betrag — nichts dazwischen.
    expect(eintrag.textContent).toMatch(/^Adler AG24\.09\.20269\.600,00\s€$/);
  });

  it('bricht einen langen Titel in der Wahl um, statt ihn zu kuerzen (Issue #327, Kriterium 8)', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL_JAVA] }),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));

    const titel = within(await screen.findByRole('dialog')).getByText('Java-Grundkurs');
    expect(titel).toHaveStyle({ overflowWrap: 'anywhere' });
    expect(titel).not.toHaveStyle({ whiteSpace: 'nowrap' });
  });

  it('traegt die Monatswahl ueber der Liste, vorbelegt mit dem laufenden Monat', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));
    await screen.findByRole('dialog');

    expect(monatswahl()).toHaveValue('2026-11');
    // Ueber der Liste: Erst der Monat, dann das Angebot, mit dem die Wahl zuschlaegt.
    expect(monatswahl().compareDocumentPosition(screen.getByRole('button', { name: /Adler AG/ })))
      .toBe(Node.DOCUMENT_POSITION_FOLLOWING);
  });

  it('legt mit der Wahl den Entwurf fuer den laufenden Monat an und fuehrt auf die Rechnung', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
      [WEG_ANLEGEN]: json(201, NEUER_ENTWURF),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));
    await nutzer.click(await screen.findByRole('button', { name: /Adler AG/ }));

    expect(await screen.findByText('Die Rechnung')).toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen/7');
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/rechnungen',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ monat: '2026-11' }) }),
    );
  });

  it('legt mit dem gewaehlten Vormonat an', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
      [WEG_ANLEGEN]: json(201, NEUER_ENTWURF),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));
    await screen.findByRole('dialog');
    await nutzer.selectOptions(monatswahl(), '2026-10');
    await nutzer.click(screen.getByRole('button', { name: /Adler AG/ }));

    expect(await screen.findByText('Die Rechnung')).toBeInTheDocument();
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/rechnungen',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ monat: '2026-10' }) }),
    );
  });

  it('schickt bei „ohne Arbeitszeit" keinen Rumpf', async () => {
    const nutzer = userEvent.setup();
    const fetchMock = fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
      [WEG_ANLEGEN]: json(201, NEUER_ENTWURF),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));
    await screen.findByRole('dialog');
    await nutzer.selectOptions(monatswahl(), '');
    await nutzer.click(screen.getByRole('button', { name: /Adler AG/ }));

    expect(await screen.findByText('Die Rechnung')).toBeInTheDocument();
    const anlegen = fetchMock.mock.calls.find(([weg]) => weg === '/api/angebote/9/rechnungen');
    expect(anlegen?.[1]).not.toHaveProperty('body');
  });

  it('sagt mit einem Satz, wenn es kein abrechenbares Angebot gibt', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [] }),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));

    const wahl = within(await screen.findByRole('dialog'));
    expect(
      await wahl.findByText(
        'Kein Angebot ist abrechenbar. Ein Angebot muss bestellt sein und noch etwas offen haben.',
      ),
    ).toBeInTheDocument();
  });

  it('zeigt die Meldung des Servers, wenn das Anlegen mit 409 abweist', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
      [WEG_ANLEGEN]: problem(409, 'An diesem Angebot ist nichts mehr offen.'),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));
    await nutzer.click(await screen.findByRole('button', { name: /Adler AG/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'An diesem Angebot ist nichts mehr offen.',
    );
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen');
  });

  it('sperrt die Tasten, solange das Anlegen laeuft', async () => {
    const nutzer = userEvent.setup();
    // Ohne Platzhalter-Funktion: Ein nie gerufener Vorbelegungswert waere ungetesteter Code.
    let liefere!: (antwort: Response) => void;
    const spaeter = new Promise<Response>((aufloesen) => {
      liefere = aufloesen;
    });
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
      [WEG_ANLEGEN]: () => spaeter,
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));
    await nutzer.click(await screen.findByRole('button', { name: /Adler AG/ }));

    // Gesperrt ist, was in der offenen Wahl erreichbar ist: der Eintrag und „Abbrechen".
    // „Neue Rechnung" liegt hinter dem Modal und ist fuer Hilfsmittel ohnehin verdeckt.
    expect(screen.getByRole('button', { name: /Adler AG/ })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Abbrechen' })).toBeDisabled();
    expect(monatswahl()).toBeDisabled();
    liefere(json(201, NEUER_ENTWURF)());
    expect(await screen.findByText('Die Rechnung')).toBeInTheDocument();
  });

  it('nennt die allgemeine Meldung, wenn das Anlegen ohne Antwort des Servers scheitert', async () => {
    // Ein Abbruch des Netzes ist kein `ApiError` und traegt keine Meldung des Servers.
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
      [WEG_ANLEGEN]: () => Promise.reject(new TypeError('Netz weg')),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));
    await nutzer.click(await screen.findByRole('button', { name: /Adler AG/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Anfrage konnte nicht ausgeführt werden.',
    );
  });

  it('meldet den Ausfall der Wahl, ohne die Liste zu verlieren', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [GESTELLT] }),
      [WEG_WAHL]: problem(500, 'kaputt'),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));

    const wahl = within(await screen.findByRole('dialog'));
    expect(await wahl.findByRole('alert')).toHaveTextContent(
      'Die abrechenbaren Angebote sind gerade nicht zu erreichen.',
    );
    // Die Liste dahinter steht weiter; sichtbar wird sie wieder, sobald die Wahl zu ist.
    await nutzer.click(screen.getByRole('button', { name: 'Abbrechen' }));
    expect(screen.getByRole('table', { name: 'Rechnungen' })).toBeInTheDocument();
  });

  it('schliesst die Wahl mit „Abbrechen", ohne etwas anzulegen', async () => {
    const nutzer = userEvent.setup();
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [] }),
      [WEG_WAHL]: json(200, { angebote: [WAHL] }),
    });

    renderSeite();
    await nutzer.click(await screen.findByRole('button', { name: 'Neue Rechnung' }));
    await nutzer.click(await screen.findByRole('button', { name: 'Abbrechen' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen');
  });
});

/** Eine gestellte Rechnung, deren Faelligkeit vor heute liegt — der Server sagt `ueberfaellig`. */
const UEBERFAELLIG = {
  ...GESTELLT,
  id: 11,
  nummer: '0003-2026',
  firmaName: 'Dachs KG',
  rechnungDatum: '2026-09-01',
  faelligAm: '2026-09-15',
  ueberfaellig: true,
};

/** Eine gestellte Rechnung, die noch nicht faellig ist. */
const NOCH_OFFEN = {
  ...GESTELLT,
  faelligAm: '2026-11-20',
};

/** Eine bezahlte Rechnung mit Zahlungsdatum (Plan #587, E7). */
const BEZAHLT_MIT_DATUM = {
  ...GESTELLT,
  id: 12,
  nummer: '0004-2026',
  zustand: 'BEZAHLT',
  faelligAm: '2026-10-15',
  bezahltAm: '2026-10-20',
};

/** Die Zeilen der Tafel ohne den Kopf. */
async function tafelzeilen(): Promise<HTMLElement[]> {
  const tafel = within(await screen.findByRole('table', { name: 'Rechnungen' }));
  return tafel.getAllByRole('row').slice(1);
}

/** Die Nummern der gezeigten Zeilen. */
function nummern(zeilen: readonly HTMLElement[]): (string | null)[] {
  return zeilen.map((zeile) => within(zeile).getAllByRole('cell')[0].textContent);
}

/** Die Wahl „Alle"/„Überfällig" — eine Gruppe mit zwei Tasten (Plan #587, E10). */
function wahl() {
  return within(screen.getByRole('group', { name: 'Rechnungen zeigen' }));
}

describe('RechnungenPage — Fälligkeit und Zahlungsdatum (#507, Kriterien 4, 5, 6, 10, 13, 15; Plan #587)', () => {
  it('zeigt „Fällig am" und „Bezahlt am" mit Datum und laesst sie ohne Wert leer', async () => {
    fetchNachPfad({
      [WEG_LISTE]: json(200, {
        rechnungen: [BEZAHLT_MIT_DATUM, NOCH_OFFEN, ENTWURF, NACHGETRAGEN, STORNORECHNUNG],
      }),
    });

    renderSeite();

    const [bezahlt, offen, entwurf, nachgetragen, storno] = await tafelzeilen();
    const zellen = (zeile: HTMLElement) => within(zeile).getAllByRole('cell');
    expect(zellen(bezahlt)[ZELLE_FAELLIG]).toHaveTextContent('15.10.2026');
    expect(zellen(bezahlt)[ZELLE_BEZAHLT]).toHaveTextContent('20.10.2026');
    expect(zellen(offen)[ZELLE_FAELLIG]).toHaveTextContent('20.11.2026');
    // Gestellt, aber nicht bezahlt — und Altbestand ohne Datum (Kriterium 15): leer.
    expect(zellen(offen)[ZELLE_BEZAHLT]).toBeEmptyDOMElement();
    for (const zeile of [entwurf, nachgetragen, storno]) {
      expect(zellen(zeile)[ZELLE_FAELLIG]).toBeEmptyDOMElement();
      expect(zellen(zeile)[ZELLE_BEZAHLT]).toBeEmptyDOMElement();
    }
  });

  it('zeigt eine bezahlte Rechnung aus dem Altbestand ohne Zahlungsdatum (Kriterium 15)', async () => {
    fetchNachPfad({
      [WEG_LISTE]: json(200, {
        rechnungen: [{ ...BEZAHLT_MIT_DATUM, bezahltAm: null }],
      }),
    });

    renderSeite();

    const [zeile] = await tafelzeilen();
    expect(within(zeile).getAllByRole('cell')[ZELLE_BEZAHLT]).toBeEmptyDOMElement();
    expect(within(zeile).getByText('Bezahlt')).toBeInTheDocument();
  });

  it('kennzeichnet die ueberfaellige Rechnung mit Wort und Symbol statt „Gestellt" (Kriterium 5)', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG, NOCH_OFFEN] }) });

    renderSeite();

    const [ueberfaellig, offen] = await tafelzeilen();
    const zustand = within(within(ueberfaellig).getAllByRole('cell')[ZELLE_ZUSTAND]);
    expect(zustand.getByText('Überfällig')).toBeInTheDocument();
    expect(zustand.queryByText('Gestellt')).not.toBeInTheDocument();
    const zelle = within(ueberfaellig).getAllByRole('cell')[ZELLE_ZUSTAND];
    // eslint-disable-next-line testing-library/no-node-access -- Nachweis des eigenen Symbols (Kriterium 5); es ist Schmuck ohne zugaenglichen Namen
    expect(zelle.querySelector('svg.tabler-icon-clock-exclamation')).not.toBeNull();
    expect(within(offen).getByText('Gestellt')).toBeInTheDocument();
    expect(within(offen).queryByText('Überfällig')).not.toBeInTheDocument();
  });

  it('Szenario: Zweite Erinnerung zwei Wochen später', async () => {
    fetchNachPfad({
      [WEG_LISTE]: json(200, {
        rechnungen: [{ ...UEBERFAELLIG, nummer: 'RE-2026-0042', erinnertAm: '2026-12-02' }],
      }),
    });

    renderSeite();

    const [zeile] = await tafelzeilen();
    const zustand = within(zeile).getAllByRole('cell')[ZELLE_ZUSTAND];
    expect(within(zustand).getByText('Überfällig')).toBeInTheDocument();
    expect(within(zustand).getByText('erinnert am 02.12.2026')).toBeInTheDocument();
    // Die Zeile steht unter dem Kennzeichen, nicht davor.
    expect(zustand.textContent).toMatch(/Überfällig.*erinnert am 02\.12\.2026/u);
    // Eine eigene Spalte gibt es nicht (#511, Kriterium 12).
    expect(
      screen.queryByRole('columnheader', { name: /erinnert am/iu }),
    ).not.toBeInTheDocument();
  });

  it('Szenario: Rechnung wird nach der Erinnerung bezahlt', async () => {
    // Der Server liefert `erinnertAm` nur an ueberfaelligen Zeilen (Plan #597, E11).
    fetchNachPfad({
      [WEG_LISTE]: json(200, {
        rechnungen: [{ ...BEZAHLT_MIT_DATUM, nummer: 'RE-2026-0042', erinnertAm: null }],
      }),
    });

    renderSeite();

    const [zeile] = await tafelzeilen();
    expect(within(zeile).getByText('Bezahlt')).toBeInTheDocument();
    expect(within(zeile).queryByText(/erinnert am/u)).not.toBeInTheDocument();
  });

  it('nennt ohne Erinnerung unter „Überfällig" nichts', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG] }) });

    renderSeite();

    const [zeile] = await tafelzeilen();
    expect(within(zeile).getByText('Überfällig')).toBeInTheDocument();
    expect(within(zeile).queryByText(/erinnert am/u)).not.toBeInTheDocument();
  });

  it('waehlt „Alle" vor und zeigt alle Zeilen (Kriterium 6)', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG, NOCH_OFFEN] }) });

    renderSeite();

    expect(nummern(await tafelzeilen())).toEqual(['0003-2026', '0001-2026']);
    expect(wahl().getByRole('button', { name: 'Alle' })).toHaveAttribute('aria-pressed', 'true');
    expect(wahl().getByRole('button', { name: 'Überfällig' })).toHaveAttribute(
      'aria-pressed',
      'false',
    );
  });

  it('zeigt bei „Überfällig" nur die ueberfaelligen und traegt die Wahl in die Adresse', async () => {
    const nutzer = userEvent.setup({ advanceTimers: vi.advanceTimersByTime.bind(vi) });
    fetchNachPfad({
      [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG, NOCH_OFFEN, BEZAHLT_MIT_DATUM] }),
    });

    renderSeite();
    await tafelzeilen();

    await nutzer.click(wahl().getByRole('button', { name: 'Überfällig' }));

    expect(nummern(await tafelzeilen())).toEqual(['0003-2026']);
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen?zeigen=ueberfaellig');
    expect(wahl().getByRole('button', { name: 'Überfällig' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );

    await nutzer.click(wahl().getByRole('button', { name: 'Alle' }));

    expect(nummern(await tafelzeilen())).toEqual(['0003-2026', '0001-2026', '0004-2026']);
    expect(screen.getByTestId('adresse').textContent).toBe('/rechnungen');
  });

  it('bleibt bei einem zweiten Klick auf die gewaehlte Taste bei ihr', async () => {
    const nutzer = userEvent.setup({ advanceTimers: vi.advanceTimersByTime.bind(vi) });
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG, NOCH_OFFEN] }) });

    renderSeite('/rechnungen?zeigen=ueberfaellig');
    await tafelzeilen();

    await nutzer.click(wahl().getByRole('button', { name: 'Überfällig' }));

    expect(nummern(await tafelzeilen())).toEqual(['0003-2026']);
    expect(screen.getByTestId('adresse')).toHaveTextContent('/rechnungen?zeigen=ueberfaellig');
  });

  it('zeigt beim Aufruf mit „?zeigen=ueberfaellig" die gefilterte Liste', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG, NOCH_OFFEN] }) });

    renderSeite('/rechnungen?zeigen=ueberfaellig');

    expect(nummern(await tafelzeilen())).toEqual(['0003-2026']);
    expect(wahl().getByRole('button', { name: 'Überfällig' })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
  });

  it('nimmt einen unbekannten Wert in der Adresse als „Alle"', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG, NOCH_OFFEN] }) });

    renderSeite('/rechnungen?zeigen=quatsch');

    expect(nummern(await tafelzeilen())).toEqual(['0003-2026', '0001-2026']);
    expect(wahl().getByRole('button', { name: 'Alle' })).toHaveAttribute('aria-pressed', 'true');
  });

  it('sagt bei „Überfällig" ohne Treffer „Keine Rechnung ist überfällig."', async () => {
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [NOCH_OFFEN, BEZAHLT_MIT_DATUM] }) });

    renderSeite('/rechnungen?zeigen=ueberfaellig');

    expect(await screen.findByRole('status')).toHaveTextContent('Keine Rechnung ist überfällig.');
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('zeigt eine nachgetragene Rechnung nie unter „Überfällig" (Kriterium 10)', async () => {
    // Eine Rechnung vom Jahresanfang ohne Faelligkeit: Der Server sagt nie `ueberfaellig`.
    const alt = { ...NACHGETRAGEN, rechnungDatum: '2026-01-05' };
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG, alt] }) });

    renderSeite('/rechnungen?zeigen=ueberfaellig');

    expect(nummern(await tafelzeilen())).toEqual(['0003-2026']);
  });

  it('zeigt ReadOnly die Wahl und die Spalten, ohne Schreibtasten (Kriterium 17)', async () => {
    alsRolle('READ_ONLY');
    fetchNachPfad({ [WEG_LISTE]: json(200, { rechnungen: [UEBERFAELLIG] }) });

    renderSeite();

    const [zeile] = await tafelzeilen();
    expect(wahl().getByRole('button', { name: 'Überfällig' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Neue Rechnung' })).not.toBeInTheDocument();
    expect(within(zeile).getAllByRole('cell')[ZELLE_FAELLIG]).toHaveTextContent('15.09.2026');
    expect(within(zeile).getByText('Überfällig')).toBeInTheDocument();
  });
});
