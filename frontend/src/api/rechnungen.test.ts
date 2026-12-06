import { afterEach, describe, expect, it, vi } from 'vitest';

import {
  abrechenbareAngebote,
  angebotAbrechnung,
  parseAbrechenbareAngebote,
  parseAngebotsabrechnung,
  parseRechnung,
  parseRechnungenUebersicht,
  rechnungAendern,
  rechnungAnlegen,
  rechnungDokumentPfad,
  rechnungLesen,
  rechnungLoeschen,
  rechnungStellen,
  rechnungStornieren,
  rechnungenUebersicht,
  setzeRechnungszustand,
} from './rechnungen';
import { fetchNachPfad, json, leer } from '../test/fetchNachPfad';

/** Eine Maskenzeile, wie Jackson sie schreibt: Mengen und Geld als Zahl mit zwei Stellen. */
const ZEILE = {
  angebotPositionId: 3,
  bezeichnung: 'Konzeption',
  einheit: 'STUNDE',
  einzelpreis: 120,
  angeboten: 160,
  abgerechnet: 0,
  offen: 160,
  menge: 80,
  ueberschreitung: 0,
};

/** Dieselbe Zeile nach dem Verengen: Mengen in Hundertsteln, Geld in Cent (E5). */
const ZEILE_VERENGT = {
  angebotPositionId: 3,
  bezeichnung: 'Konzeption',
  einheit: 'STUNDE',
  einzelpreisInCent: 12000,
  angebotenInHundertsteln: 16000,
  abgerechnetInHundertsteln: 0,
  offenInHundertsteln: 16000,
  mengeInHundertsteln: 8000,
  ueberschreitungInHundertsteln: 0,
};

const ENTWURF = {
  id: 4,
  angebotId: 9,
  angebotTitel: 'Website-Relaunch',
  firmaId: 5,
  firmaName: 'Adler AG',
  rechnungDatum: '2026-10-01',
  leistungszeitraum: 'Oktober 2026',
  zustand: 'ENTWURF',
  nummer: null,
  steuersatz: 19,
  netto: 9600,
  steuer: 1824,
  brutto: 11424,
  zahlungszielTage: null,
  empfaenger: null,
  absender: null,
  zeilen: [ZEILE],
  version: 3,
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

const ENTWURF_VERENGT = {
  id: 4,
  angebotId: 9,
  angebotTitel: 'Website-Relaunch',
  firmaId: 5,
  firmaName: 'Adler AG',
  rechnungDatum: '2026-10-01',
  leistungszeitraum: 'Oktober 2026',
  zustand: 'ENTWURF',
  nummer: null,
  steuersatzInHundertsteln: 1900,
  nettoInCent: 960000,
  steuerInCent: 182400,
  bruttoInCent: 1142400,
  zahlungszielTage: null,
  empfaenger: null,
  absender: null,
  zeilen: [ZEILE_VERENGT],
  version: 3,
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

/** Der Empfaenger, wie das Stellen ihn festschreibt. */
const EMPFAENGER = {
  firma: 'Adler AG',
  strasse: 'Hauptstraße 1',
  plz: '28195',
  ort: 'Bremen',
  land: 'Deutschland',
  umsatzsteuerId: null,
};

/** Die eigenen Angaben, wie das Stellen sie festschreibt. */
const ABSENDER = {
  name: 'Manfred Wolff',
  berufsbezeichnung: null,
  strasse: 'Am Wall 2',
  plz: '28195',
  ort: 'Bremen',
  land: 'Deutschland',
  email: 'info@mwolff.org',
  telefon: null,
  steuernummer: null,
  umsatzsteuerId: null,
  bankzeile: 'Bankverbindung: Manfred Wolff · IBAN DE02 1203 0000 0000 2020 51',
  webadresse: null,
};

const GESTELLT = {
  ...ENTWURF,
  zustand: 'GESTELLT',
  nummer: '0001-2026',
  zahlungszielTage: 14,
  empfaenger: EMPFAENGER,
  absender: ABSENDER,
  faelligAm: '2026-10-15',
};

const GESTELLT_VERENGT = {
  ...ENTWURF_VERENGT,
  zustand: 'GESTELLT',
  nummer: '0001-2026',
  zahlungszielTage: 14,
  empfaenger: EMPFAENGER,
  absender: ABSENDER,
  faelligAm: '2026-10-15',
};

/** Der Verweis auf die andere Seite eines Stornos (Plan #514, E11) — er kommt unveraendert an. */
const VERWEIS_STORNO = { id: 6, nummer: '0002-2026', datum: '2026-11-03' };
const VERWEIS_URSPRUNG = { id: 4, nummer: '0001-2026', datum: '2026-10-01' };

/** Die stornierte Rechnung: Sie nennt ihre Stornorechnung und den Grund. */
const STORNIERT = {
  ...GESTELLT,
  zustand: 'STORNIERT',
  version: 6,
  stornoGrund: 'Falscher Kunde',
  stornorechnung: VERWEIS_STORNO,
};

/** Die Stornorechnung: Sie nennt ihren Ursprung, den Grund und traegt die Betraege mit Minus. */
const STORNORECHNUNG = {
  ...GESTELLT,
  id: 6,
  zustand: 'STORNORECHNUNG',
  nummer: '0002-2026',
  rechnungDatum: '2026-11-03',
  netto: -9600,
  steuer: -1824,
  brutto: -11424,
  zeilen: [{ ...ZEILE, menge: -80 }],
  version: 0,
  stornoGrund: 'Falscher Kunde',
  ursprung: VERWEIS_URSPRUNG,
};

/** Eine Zeile der Liste aller Rechnungen. */
const UEBERSICHT_ZEILE = {
  id: 4,
  nummer: '0001-2026',
  firmaId: 5,
  firmaName: 'Adler AG',
  rechnungDatum: '2026-10-01',
  brutto: 11424,
  zustand: 'GESTELLT',
  nachgetragen: false,
  dokument: true,
  faelligAm: '2026-10-15',
  ueberfaellig: false,
  bezahltAm: null,
  erinnertAm: null,
};

const UEBERSICHT_ZEILE_VERENGT = {
  id: 4,
  nummer: '0001-2026',
  firmaId: 5,
  firmaName: 'Adler AG',
  rechnungDatum: '2026-10-01',
  bruttoInCent: 1142400,
  zustand: 'GESTELLT',
  nachgetragen: false,
  dokument: true,
  faelligAm: '2026-10-15',
  ueberfaellig: false,
  bezahltAm: null,
  erinnertAm: null,
};

/** Eine Zeile der Wahl „Neue Rechnung". */
const WAHL_ZEILE = {
  angebotId: 9,
  firmaId: 5,
  firmaName: 'Adler AG',
  angebotDatum: '2026-09-24',
  titel: 'Website-Relaunch',
  offenerBetrag: 9600,
};

const WAHL_ZEILE_VERENGT = {
  angebotId: 9,
  firmaId: 5,
  firmaName: 'Adler AG',
  angebotDatum: '2026-09-24',
  titel: 'Website-Relaunch',
  offenerBetragInCent: 960000,
};

/** Eine Positionszeile des Abrechnungsstands am Angebot. */
const STAND_ZEILE = {
  angebotPositionId: 3,
  bezeichnung: 'Konzeption',
  einheit: 'STUNDE',
  angeboten: 160,
  abgerechnet: 80,
  offen: 80,
  ueberschreitung: 0,
  buchbar: true,
  angefallen: 22,
};

const STAND_ZEILE_VERENGT = {
  angebotPositionId: 3,
  bezeichnung: 'Konzeption',
  einheit: 'STUNDE',
  angebotenInHundertsteln: 16000,
  abgerechnetInHundertsteln: 8000,
  offenInHundertsteln: 8000,
  ueberschreitungInHundertsteln: 0,
  buchbar: true,
  angefallenInHundertsteln: 2200,
};

/** Eine Rechnung des Angebots, wie der Abrechnungsstand sie listet — ohne Firma. */
const STAND_RECHNUNG = {
  id: 4,
  nummer: '0001-2026',
  rechnungDatum: '2026-10-01',
  brutto: 11424,
  zustand: 'GESTELLT',
};

const STAND_RECHNUNG_VERENGT = {
  id: 4,
  nummer: '0001-2026',
  rechnungDatum: '2026-10-01',
  bruttoInCent: 1142400,
  zustand: 'GESTELLT',
};

/** Die Eingaben der Entwurfsmaske; die Menge geht als Dezimaltext hinaus (E5). */
const EINGABE = {
  rechnungDatum: '2026-10-01',
  leistungszeitraum: 'Oktober 2026',
  positionen: [{ angebotPositionId: 3, bezeichnung: 'Konzeption', menge: '80.00' }],
  steuerbefreiung: null,
} as const;

/** Ein Entwurf ohne Mehrwertsteuer (Plan #544, E3, E13): Satz 0, brutto gleich netto. */
const ENTWURF_OHNE = {
  ...ENTWURF,
  steuersatz: 0,
  steuer: 0,
  brutto: 9600,
  steuerbefreiung: 'AUSSERHALB_EU',
  steuerhinweis: 'Nicht im Inland steuerbare Leistung',
};

afterEach(() => {
  vi.restoreAllMocks();
});

describe('parseRechnung', () => {
  it('verengt einen Entwurf samt Maskenzeilen und rechnet Geld in ganze Cent', () => {
    expect(parseRechnung(ENTWURF)).toEqual(ENTWURF_VERENGT);
  });

  it('verengt eine gestellte Rechnung samt Nummer, Zahlungsziel und beiden Kopien', () => {
    expect(parseRechnung(GESTELLT)).toEqual(GESTELLT_VERENGT);
  });

  it('liest Faelligkeit und Tage einer ueberfaelligen Rechnung (Plan #587, E3)', () => {
    expect(
      parseRechnung({ ...GESTELLT, ueberfaellig: true, tageUeberfaellig: 3 }),
    ).toEqual({ ...GESTELLT_VERENGT, faelligAm: '2026-10-15', ueberfaellig: true, tageUeberfaellig: 3 });
  });

  it('liest das Zahlungsdatum einer bezahlten Rechnung (Plan #587, E7)', () => {
    expect(
      parseRechnung({ ...GESTELLT, zustand: 'BEZAHLT', bezahltAm: '2026-10-20' }),
    ).toEqual({ ...GESTELLT_VERENGT, zustand: 'BEZAHLT', bezahltAm: '2026-10-20' });
  });

  it('laesst Faelligkeit, Tage und Zahlungsdatum `null`, wo der Server `null` schickt', () => {
    const verengt = parseRechnung(ENTWURF);

    expect(verengt.faelligAm).toBeNull();
    expect(verengt.ueberfaellig).toBe(false);
    expect(verengt.tageUeberfaellig).toBeNull();
    expect(verengt.bezahltAm).toBeNull();
  });

  it('liest die stornierte Rechnung samt Grund und Verweis auf die Stornorechnung (Plan #514, E11)', () => {
    expect(parseRechnung(STORNIERT)).toEqual({
      ...GESTELLT_VERENGT,
      zustand: 'STORNIERT',
      version: 6,
      stornoGrund: 'Falscher Kunde',
      stornorechnung: VERWEIS_STORNO,
      ursprung: null,
    });
  });

  it('liest die Stornorechnung samt Grund, Verweis auf den Ursprung und Minus (Plan #514, E11)', () => {
    const verengt = parseRechnung(STORNORECHNUNG);

    expect(verengt.zustand).toBe('STORNORECHNUNG');
    expect(verengt.nummer).toBe('0002-2026');
    expect(verengt.bruttoInCent).toBe(-1142400);
    expect(verengt.stornoGrund).toBe('Falscher Kunde');
    expect(verengt.stornorechnung).toBeNull();
    expect(verengt.ursprung).toEqual(VERWEIS_URSPRUNG);
  });

  it('nimmt eine stornierte Rechnung ohne Grund an', () => {
    expect(parseRechnung({ ...STORNIERT, stornoGrund: null }).stornoGrund).toBeNull();
  });

  it('nimmt eine Rechnung zum Angebot ohne Titel an (Issue #327, Kriterium 7)', () => {
    expect(parseRechnung({ ...ENTWURF, angebotTitel: null }).angebotTitel).toBeNull();
  });

  it('liest Grund, Hinweis und Einstellungssatz eines Entwurfs ohne Mehrwertsteuer (Plan #544, E13)', () => {
    expect(parseRechnung(ENTWURF_OHNE)).toEqual({
      ...ENTWURF_VERENGT,
      steuersatzInHundertsteln: 0,
      steuerInCent: 0,
      bruttoInCent: 960000,
      steuerbefreiung: 'AUSSERHALB_EU',
      steuerhinweis: 'Nicht im Inland steuerbare Leistung',
      einstellungssatzInHundertsteln: 1900,
    });
  });

  it('liest die Betriebsart Kleinunternehmer am Entwurf (Plan #608, E5)', () => {
    expect(parseRechnung({ ...ENTWURF, kleinunternehmer: true }).kleinunternehmer).toBe(true);
  });

  it('liest eine im Kleinunternehmer-Betrieb gestellte Rechnung (Plan #608, E2)', () => {
    const verengt = parseRechnung({
      ...ENTWURF_OHNE,
      ...GESTELLT,
      steuersatz: 0,
      steuer: 0,
      brutto: 9600,
      steuerbefreiung: 'KLEINUNTERNEHMER',
      steuerhinweis: 'Gemäß § 19 UStG wird keine Umsatzsteuer berechnet (Kleinunternehmer).',
    });

    expect(verengt.steuerbefreiung).toBe('KLEINUNTERNEHMER');
    expect(verengt.bruttoInCent).toBe(960000);
  });

  it('liest die USt-IdNr. des Empfaengers aus der Kopie (Plan #544, E13)', () => {
    const empfaenger = { ...EMPFAENGER, umsatzsteuerId: 'ATU12345678' };
    expect(parseRechnung({ ...GESTELLT, empfaenger }).empfaenger).toEqual(empfaenger);
  });

  it('nimmt eine Rechnung ohne Leistungszeitraum an', () => {
    expect(parseRechnung({ ...ENTWURF, leistungszeitraum: null }).leistungszeitraum).toBeNull();
  });

  it('nimmt eine Kopie mit lauter leeren Anschriftsfeldern an', () => {
    const karg = {
      firma: 'Adler AG',
      strasse: null,
      plz: null,
      ort: null,
      land: null,
      umsatzsteuerId: null,
    };

    expect(parseRechnung({ ...GESTELLT, empfaenger: karg }).empfaenger).toEqual(karg);
  });

  it.each([['STUNDE'], ['PERSONENTAG'], ['PAUSCHAL']])('nimmt die Einheit %s an', (einheit) => {
    expect(parseRechnung({ ...ENTWURF, zeilen: [{ ...ZEILE, einheit }] }).zeilen[0].einheit).toBe(
      einheit,
    );
  });

  it.each([
    ['kein Objekt', 42],
    ['null', null],
    ['ohne id', { ...ENTWURF, id: '4' }],
    ['ohne angebotId', { ...ENTWURF, angebotId: undefined }],
    ['ohne angebotTitel', { ...ENTWURF, angebotTitel: undefined }],
    ['angebotTitel als Zahl', { ...ENTWURF, angebotTitel: 7 }],
    ['ohne firmaId', { ...ENTWURF, firmaId: null }],
    ['ohne Firmenname', { ...ENTWURF, firmaName: 5 }],
    ['ohne Rechnungsdatum', { ...ENTWURF, rechnungDatum: null }],
    ['Leistungszeitraum als Zahl', { ...ENTWURF, leistungszeitraum: 10 }],
    // Ein Zustand, den die Oberflaeche nicht kennt, ist ein Formfehler und kein Ersatzwert.
    ['unbekannter Zustand', { ...ENTWURF, zustand: 'MAHNUNG' }],
    ['ohne Zustand', { ...ENTWURF, zustand: undefined }],
    ['Nummer als Zahl', { ...GESTELLT, nummer: 1 }],
    ['Steuersatz als Text', { ...ENTWURF, steuersatz: '19' }],
    ['Netto mit drei Nachkommastellen', { ...ENTWURF, netto: 9600.001 }],
    ['Steuer als Text', { ...ENTWURF, steuer: '1824' }],
    ['ohne Brutto', { ...ENTWURF, brutto: undefined }],
    ['Zahlungsziel als Text', { ...GESTELLT, zahlungszielTage: '14' }],
    ['Empfaenger ohne Firma', { ...GESTELLT, empfaenger: { ...EMPFAENGER, firma: null } }],
    ['Empfaenger mit Ort als Zahl', { ...GESTELLT, empfaenger: { ...EMPFAENGER, ort: 28195 } }],
    ['unbekannter Grund', { ...ENTWURF, steuerbefreiung: 'UNBEKANNT' }],
    ['Grund fehlt', { ...ENTWURF, steuerbefreiung: undefined }],
    ['Hinweis als Zahl', { ...ENTWURF, steuerhinweis: 1 }],
    ['Einstellungssatz fehlt', { ...ENTWURF, einstellungssatzInHundertsteln: undefined }],
    ['Einstellungssatz als Text', { ...ENTWURF, einstellungssatzInHundertsteln: '1900' }],
    ['Einstellungssatz negativ', { ...ENTWURF, einstellungssatzInHundertsteln: -1 }],
    ['Einstellungssatz gebrochen', { ...ENTWURF, einstellungssatzInHundertsteln: 19.5 }],
    ['Betriebsart fehlt', { ...ENTWURF, kleinunternehmer: undefined }],
    ['Betriebsart als Text', { ...ENTWURF, kleinunternehmer: 'true' }],
    ['USt-IdNr. als Zahl', { ...GESTELLT, empfaenger: { ...EMPFAENGER, umsatzsteuerId: 1 } }],
    ['Absender ohne Name', { ...GESTELLT, absender: { ...ABSENDER, name: null } }],
    ['Absender mit Telefon als Zahl', { ...GESTELLT, absender: { ...ABSENDER, telefon: 421 } }],
    ['Zeilen als Objekt', { ...ENTWURF, zeilen: {} }],
    ['ohne Version', { ...ENTWURF, version: undefined }],
    ['ohne stornoGrund', { ...ENTWURF, stornoGrund: undefined }],
    ['stornoGrund als Zahl', { ...STORNIERT, stornoGrund: 7 }],
    ['ohne stornorechnung', { ...ENTWURF, stornorechnung: undefined }],
    ['ohne ursprung', { ...ENTWURF, ursprung: undefined }],
    ['stornorechnung als Text', { ...STORNIERT, stornorechnung: '0002-2026' }],
    ['stornorechnung ohne Kennung', { ...STORNIERT, stornorechnung: { ...VERWEIS_STORNO, id: null } }],
    ['stornorechnung ohne Nummer', { ...STORNIERT, stornorechnung: { ...VERWEIS_STORNO, nummer: null } }],
    ['ursprung ohne Datum', { ...STORNORECHNUNG, ursprung: { ...VERWEIS_URSPRUNG, datum: null } }],
    ['Version als Text', { ...ENTWURF, version: '3' }],
    ['Zeile ist kein Objekt', { ...ENTWURF, zeilen: ['x'] }],
    ['Zeile ohne Kennung der Angebotsposition', { ...ENTWURF, zeilen: [{ ...ZEILE, angebotPositionId: null }] }],
    ['Zeile ohne Bezeichnung', { ...ENTWURF, zeilen: [{ ...ZEILE, bezeichnung: null }] }],
    ['Zeile mit unbekannter Einheit', { ...ENTWURF, zeilen: [{ ...ZEILE, einheit: 'TAG' }] }],
    ['Zeile mit negativem Einzelpreis', { ...ENTWURF, zeilen: [{ ...ZEILE, einzelpreis: -1 }] }],
    ['Zeile ohne angeboten', { ...ENTWURF, zeilen: [{ ...ZEILE, angeboten: undefined }] }],
    ['Zeile mit abgerechnet als Text', { ...ENTWURF, zeilen: [{ ...ZEILE, abgerechnet: '0' }] }],
    ['Zeile ohne offen', { ...ENTWURF, zeilen: [{ ...ZEILE, offen: null }] }],
    ['Zeile mit Menge als Text', { ...ENTWURF, zeilen: [{ ...ZEILE, menge: '80' }] }],
    ['Zeile ohne Ueberschreitung', { ...ENTWURF, zeilen: [{ ...ZEILE, ueberschreitung: undefined }] }],
    ['ohne faelligAm', { ...GESTELLT, faelligAm: undefined }],
    ['faelligAm als Zahl', { ...GESTELLT, faelligAm: 20261015 }],
    ['ohne ueberfaellig', { ...GESTELLT, ueberfaellig: undefined }],
    ['ueberfaellig als Text', { ...GESTELLT, ueberfaellig: 'ja' }],
    ['ohne tageUeberfaellig', { ...GESTELLT, tageUeberfaellig: undefined }],
    ['tageUeberfaellig als Text', { ...GESTELLT, tageUeberfaellig: '3' }],
    ['ohne bezahltAm', { ...GESTELLT, bezahltAm: undefined }],
    ['bezahltAm als Zahl', { ...GESTELLT, bezahltAm: 1 }],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseRechnung(rumpf)).toThrow(TypeError);
  });
});

describe('parseRechnung mit Minus (Plan #514, E16)', () => {
  it('liest Menge, netto, Steuer und brutto mit Vorzeichen', () => {
    const verengt = parseRechnung({
      ...GESTELLT,
      netto: -9600,
      steuer: -1824,
      brutto: -11424,
      zeilen: [{ ...ZEILE, menge: -80 }],
    });
    expect(verengt.nettoInCent).toBe(-960000);
    expect(verengt.steuerInCent).toBe(-182400);
    expect(verengt.bruttoInCent).toBe(-1142400);
    expect(verengt.zeilen[0].mengeInHundertsteln).toBe(-8000);
    expect(verengt.zeilen[0].einzelpreisInCent).toBe(12000);
  });

  it.each([
    ['negativer Steuersatz', { ...GESTELLT, steuersatz: -19 }],
    ['negativ angeboten', { ...GESTELLT, zeilen: [{ ...ZEILE, angeboten: -160 }] }],
    ['negativ offen', { ...GESTELLT, zeilen: [{ ...ZEILE, offen: -1 }] }],
  ])('liest Felder, die nie negativ sind, weiter ohne Vorzeichen: %s', (_fall, rumpf) => {
    expect(() => parseRechnung(rumpf)).toThrow(TypeError);
  });
});

describe('parseRechnungenUebersicht', () => {
  it('verengt die Liste aller Rechnungen', () => {
    expect(parseRechnungenUebersicht({ rechnungen: [UEBERSICHT_ZEILE] })).toEqual({
      rechnungen: [UEBERSICHT_ZEILE_VERENGT],
    });
  });

  it('liest „erinnert am" einer ueberfaelligen Zeile (Plan #597, E11)', () => {
    expect(
      parseRechnungenUebersicht({
        rechnungen: [{ ...UEBERSICHT_ZEILE, ueberfaellig: true, erinnertAm: '2026-12-02' }],
      }).rechnungen[0],
    ).toEqual({ ...UEBERSICHT_ZEILE_VERENGT, ueberfaellig: true, erinnertAm: '2026-12-02' });
  });

  it('liest eine Zeile ohne Erinnerung als `erinnertAm: null`', () => {
    expect(
      parseRechnungenUebersicht({ rechnungen: [UEBERSICHT_ZEILE] }).rechnungen[0].erinnertAm,
    ).toBeNull();
  });

  it('weist ein „erinnert am" ab, das kein Text ist', () => {
    expect(() =>
      parseRechnungenUebersicht({ rechnungen: [{ ...UEBERSICHT_ZEILE, erinnertAm: 42 }] }),
    ).toThrow();
  });

  it('liest den Bruttobetrag einer Zeile mit Minus (Plan #514, E16)', () => {
    expect(
      parseRechnungenUebersicht({ rechnungen: [{ ...UEBERSICHT_ZEILE, brutto: -11424 }] })
        .rechnungen[0].bruttoInCent,
    ).toBe(-1142400);
  });

  it.each([['STORNIERT'], ['STORNORECHNUNG']])(
    'liest eine Zeile im Zustand %s (Plan #514, E2) — die Liste laedt weiter',
    (zustand) => {
      expect(
        parseRechnungenUebersicht({ rechnungen: [{ ...UEBERSICHT_ZEILE, zustand }] }).rechnungen[0]
          .zustand,
      ).toBe(zustand);
    },
  );

  it('verengt einen Entwurf ohne Nummer', () => {
    expect(
      parseRechnungenUebersicht({
        rechnungen: [{ ...UEBERSICHT_ZEILE, nummer: null, zustand: 'ENTWURF' }],
      }).rechnungen[0],
    ).toEqual({ ...UEBERSICHT_ZEILE_VERENGT, nummer: null, zustand: 'ENTWURF' });
  });

  it('verengt eine nachgetragene Rechnung ohne Dokument (Plan #259, E18)', () => {
    expect(
      parseRechnungenUebersicht({
        rechnungen: [{ ...UEBERSICHT_ZEILE, nachgetragen: true, dokument: false }],
      }).rechnungen[0],
    ).toEqual({ ...UEBERSICHT_ZEILE_VERENGT, nachgetragen: true, dokument: false });
  });

  it('liest Faelligkeit, Ueberfaelligkeit und Zahlungsdatum einer Zeile (Plan #587, E3)', () => {
    expect(
      parseRechnungenUebersicht({
        rechnungen: [
          { ...UEBERSICHT_ZEILE, ueberfaellig: true },
          { ...UEBERSICHT_ZEILE, zustand: 'BEZAHLT', bezahltAm: '2026-10-20' },
        ],
      }).rechnungen,
    ).toEqual([
      { ...UEBERSICHT_ZEILE_VERENGT, ueberfaellig: true },
      { ...UEBERSICHT_ZEILE_VERENGT, zustand: 'BEZAHLT', bezahltAm: '2026-10-20' },
    ]);
  });

  it('laesst Faelligkeit und Zahlungsdatum einer nachgetragenen Zeile `null`', () => {
    const zeile = parseRechnungenUebersicht({
      rechnungen: [{ ...UEBERSICHT_ZEILE, nachgetragen: true, faelligAm: null, bezahltAm: null }],
    }).rechnungen[0];

    expect(zeile.faelligAm).toBeNull();
    expect(zeile.bezahltAm).toBeNull();
  });

  it('verengt die leere Liste', () => {
    expect(parseRechnungenUebersicht({ rechnungen: [] })).toEqual({ rechnungen: [] });
  });

  it.each([
    ['kein Objekt', 'x'],
    ['ohne rechnungen', {}],
    ['rechnungen ist kein Array', { rechnungen: 3 }],
    ['Zeile ohne id', { rechnungen: [{ ...UEBERSICHT_ZEILE, id: null }] }],
    ['Zeile mit Nummer als Zahl', { rechnungen: [{ ...UEBERSICHT_ZEILE, nummer: 1 }] }],
    ['Zeile ohne firmaId', { rechnungen: [{ ...UEBERSICHT_ZEILE, firmaId: '5' }] }],
    ['Zeile ohne Firmenname', { rechnungen: [{ ...UEBERSICHT_ZEILE, firmaName: 5 }] }],
    ['Zeile ohne Rechnungsdatum', { rechnungen: [{ ...UEBERSICHT_ZEILE, rechnungDatum: 7 }] }],
    ['Zeile ohne Brutto', { rechnungen: [{ ...UEBERSICHT_ZEILE, brutto: null }] }],
    ['Zeile mit unbekanntem Zustand', { rechnungen: [{ ...UEBERSICHT_ZEILE, zustand: 'MAHNUNG' }] }],
    ['Zeile ohne nachgetragen', { rechnungen: [{ ...UEBERSICHT_ZEILE, nachgetragen: undefined }] }],
    ['Zeile mit nachgetragen als Text', { rechnungen: [{ ...UEBERSICHT_ZEILE, nachgetragen: 'ja' }] }],
    ['Zeile ohne dokument', { rechnungen: [{ ...UEBERSICHT_ZEILE, dokument: undefined }] }],
    ['Zeile mit dokument als Zahl', { rechnungen: [{ ...UEBERSICHT_ZEILE, dokument: 1 }] }],
    ['Zeile ohne faelligAm', { rechnungen: [{ ...UEBERSICHT_ZEILE, faelligAm: undefined }] }],
    ['Zeile ohne ueberfaellig', { rechnungen: [{ ...UEBERSICHT_ZEILE, ueberfaellig: undefined }] }],
    ['Zeile mit ueberfaellig als Zahl', { rechnungen: [{ ...UEBERSICHT_ZEILE, ueberfaellig: 1 }] }],
    ['Zeile ohne bezahltAm', { rechnungen: [{ ...UEBERSICHT_ZEILE, bezahltAm: undefined }] }],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseRechnungenUebersicht(rumpf)).toThrow(TypeError);
  });
});

describe('parseAbrechenbareAngebote', () => {
  it('verengt die Wahl samt offenem Betrag', () => {
    expect(parseAbrechenbareAngebote({ angebote: [WAHL_ZEILE] })).toEqual({
      angebote: [WAHL_ZEILE_VERENGT],
    });
  });

  it('verengt eine Zeile zum Angebot ohne Titel (Issue #327, Kriterium 7)', () => {
    expect(
      parseAbrechenbareAngebote({ angebote: [{ ...WAHL_ZEILE, titel: null }] }).angebote[0].titel,
    ).toBeNull();
  });

  it('verengt die leere Wahl', () => {
    expect(parseAbrechenbareAngebote({ angebote: [] })).toEqual({ angebote: [] });
  });

  it.each([
    ['kein Objekt', 7],
    ['angebote ist kein Array', { angebote: 3 }],
    ['Zeile ohne angebotId', { angebote: [{ ...WAHL_ZEILE, angebotId: null }] }],
    ['Zeile ohne firmaId', { angebote: [{ ...WAHL_ZEILE, firmaId: '5' }] }],
    ['Zeile ohne Firmenname', { angebote: [{ ...WAHL_ZEILE, firmaName: null }] }],
    ['Zeile ohne Angebotsdatum', { angebote: [{ ...WAHL_ZEILE, angebotDatum: 7 }] }],
    ['Zeile ohne Titel', { angebote: [{ ...WAHL_ZEILE, titel: undefined }] }],
    ['Zeile ohne offenen Betrag', { angebote: [{ ...WAHL_ZEILE, offenerBetrag: undefined }] }],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseAbrechenbareAngebote(rumpf)).toThrow(TypeError);
  });
});

describe('parseAngebotsabrechnung', () => {
  it('verengt Positionsstand und Rechnungen des Angebots', () => {
    expect(
      parseAngebotsabrechnung({
        positionen: [STAND_ZEILE],
        rechnungen: [STAND_RECHNUNG],
        angefallen: 22,
        schreibbar: true,
      }),
    ).toEqual({
      positionen: [STAND_ZEILE_VERENGT],
      rechnungen: [STAND_RECHNUNG_VERENGT],
      angefallenInHundertsteln: 2200,
      schreibbar: true,
    });
  });

  it('liest den Bruttobetrag einer Rechnung am Angebot mit Minus (Plan #514, E16)', () => {
    expect(
      parseAngebotsabrechnung({
        positionen: [],
        rechnungen: [{ ...STAND_RECHNUNG, brutto: -0.05 }],
        angefallen: 0,
        schreibbar: false,
      }).rechnungen[0].bruttoInCent,
    ).toBe(-5);
  });

  it.each([['STORNIERT'], ['STORNORECHNUNG']])(
    'liest eine Rechnung am Angebot im Zustand %s (Plan #514, E2)',
    (zustand) => {
      expect(
        parseAngebotsabrechnung({
          positionen: [],
          rechnungen: [{ ...STAND_RECHNUNG, zustand }],
          angefallen: 0,
          schreibbar: true,
        }).rechnungen[0].zustand,
      ).toBe(zustand);
    },
  );

  it('verengt den leeren Stand', () => {
    expect(
      parseAngebotsabrechnung({ positionen: [], rechnungen: [], angefallen: 0, schreibbar: false }),
    ).toEqual({
      positionen: [],
      rechnungen: [],
      angefallenInHundertsteln: 0,
      schreibbar: false,
    });
  });

  it.each([[true], [false]])('liest schreibbar als %s (Plan #332, E9)', (schreibbar) => {
    expect(
      parseAngebotsabrechnung({ positionen: [], rechnungen: [], angefallen: 0, schreibbar })
        .schreibbar,
    ).toBe(schreibbar);
  });

  it.each([
    ['kein Objekt', 'x'],
    ['positionen ist kein Array', { positionen: 3, rechnungen: [], angefallen: 0 }],
    ['rechnungen ist kein Array', { positionen: [], rechnungen: 3, angefallen: 0 }],
    ['ohne Gesamtsumme der Stunden', { positionen: [], rechnungen: [], angefallen: null }],
    ['ohne schreibbar', { positionen: [], rechnungen: [], angefallen: 0 }],
    ['schreibbar als Wort', { positionen: [], rechnungen: [], angefallen: 0, schreibbar: 'ja' }],
    ['Position ohne Kennung', { positionen: [{ ...STAND_ZEILE, angebotPositionId: null }], rechnungen: [], angefallen: 0 }],
    ['Position ohne Bezeichnung', { positionen: [{ ...STAND_ZEILE, bezeichnung: 7 }], rechnungen: [], angefallen: 0 }],
    ['Position mit unbekannter Einheit', { positionen: [{ ...STAND_ZEILE, einheit: 'TAG' }], rechnungen: [], angefallen: 0 }],
    ['Position ohne angeboten', { positionen: [{ ...STAND_ZEILE, angeboten: null }], rechnungen: [], angefallen: 0 }],
    ['Position ohne abgerechnet', { positionen: [{ ...STAND_ZEILE, abgerechnet: '0' }], rechnungen: [], angefallen: 0 }],
    ['Position ohne offen', { positionen: [{ ...STAND_ZEILE, offen: undefined }], rechnungen: [], angefallen: 0 }],
    ['Position ohne Ueberschreitung', { positionen: [{ ...STAND_ZEILE, ueberschreitung: null }], rechnungen: [], angefallen: 0 }],
    ['Position mit buchbar als Wort', { positionen: [{ ...STAND_ZEILE, buchbar: 'ja' }], rechnungen: [], angefallen: 0 }],
    ['Position ohne angefallen', { positionen: [{ ...STAND_ZEILE, angefallen: null }], rechnungen: [], angefallen: 0 }],
    ['Rechnung ohne id', { positionen: [], angefallen: 0, rechnungen: [{ ...STAND_RECHNUNG, id: '4' }] }],
    ['Rechnung mit Nummer als Zahl', { positionen: [], angefallen: 0, rechnungen: [{ ...STAND_RECHNUNG, nummer: 1 }] }],
    ['Rechnung ohne Datum', { positionen: [], angefallen: 0, rechnungen: [{ ...STAND_RECHNUNG, rechnungDatum: null }] }],
    ['Rechnung ohne Brutto', { positionen: [], angefallen: 0, rechnungen: [{ ...STAND_RECHNUNG, brutto: undefined }] }],
    ['Rechnung mit unbekanntem Zustand', { positionen: [], angefallen: 0, rechnungen: [{ ...STAND_RECHNUNG, zustand: 'MAHNUNG' }] }],
  ])('weist eine Antwort ab: %s', (_fall, rumpf) => {
    expect(() => parseAngebotsabrechnung(rumpf)).toThrow(TypeError);
  });
});

describe('rechnungDokumentPfad', () => {
  it('nennt den Weg des archivierten Dokuments', () => {
    expect(rechnungDokumentPfad(4)).toBe('/api/rechnungen/4/dokument');
  });
});

describe('die Wege', () => {
  it('holt die Liste aller Rechnungen', async () => {
    const fetchMock = fetchNachPfad({
      'GET /api/rechnungen': json(200, { rechnungen: [UEBERSICHT_ZEILE] }),
    });

    expect((await rechnungenUebersicht()).rechnungen).toEqual([UEBERSICHT_ZEILE_VERENGT]);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen',
      expect.objectContaining({ method: 'GET' }),
    );
  });

  it('holt die abrechenbaren Angebote', async () => {
    const fetchMock = fetchNachPfad({
      'GET /api/rechnungen/abrechenbare-angebote': json(200, { angebote: [WAHL_ZEILE] }),
    });

    expect((await abrechenbareAngebote()).angebote).toEqual([WAHL_ZEILE_VERENGT]);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/abrechenbare-angebote',
      expect.objectContaining({ method: 'GET' }),
    );
  });

  it('legt zum Angebot einen Entwurf ohne Rumpf an, wo kein Monat gewaehlt ist', async () => {
    const fetchMock = fetchNachPfad({ 'POST /api/angebote/9/rechnungen': json(201, ENTWURF) });

    expect(await rechnungAnlegen(9)).toEqual(ENTWURF_VERENGT);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/rechnungen',
      expect.objectContaining({ method: 'POST' }),
    );
    // Ohne Monat geht kein Rumpf hinaus — der Anwendungsfall belegt dann keine Menge vor.
    expect(fetchMock.mock.calls[0][1]).not.toHaveProperty('body');
  });

  it('schickt den gewaehlten Monat als `monat` mit', async () => {
    const fetchMock = fetchNachPfad({ 'POST /api/angebote/9/rechnungen': json(201, ENTWURF) });

    expect(await rechnungAnlegen(9, '2026-10')).toEqual(ENTWURF_VERENGT);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/rechnungen',
      expect.objectContaining({ method: 'POST', body: JSON.stringify({ monat: '2026-10' }) }),
    );
  });

  it('liest eine Rechnung', async () => {
    const fetchMock = fetchNachPfad({ 'GET /api/rechnungen/4': json(200, ENTWURF) });

    expect(await rechnungLesen(4)).toEqual(ENTWURF_VERENGT);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4',
      expect.objectContaining({ method: 'GET' }),
    );
  });

  it('aendert den Entwurf als Ganzes; die Menge geht als Dezimaltext hinaus', async () => {
    const fetchMock = fetchNachPfad({ 'PUT /api/rechnungen/4': json(200, ENTWURF) });

    expect(await rechnungAendern(4, 3, EINGABE)).toEqual(ENTWURF_VERENGT);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify(EINGABE),
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
  });

  it('schickt den gewaehlten Grund als `steuerbefreiung` mit (Plan #544, E13)', async () => {
    const fetchMock = fetchNachPfad({ 'PUT /api/rechnungen/4': json(200, ENTWURF_OHNE) });
    const eingabe = { ...EINGABE, steuerbefreiung: 'AUSSERHALB_EU' } as const;

    expect((await rechnungAendern(4, 3, eingabe)).steuerbefreiung).toBe('AUSSERHALB_EU');
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4',
      expect.objectContaining({ method: 'PUT', body: JSON.stringify(eingabe) }),
    );
  });

  it('loescht den Entwurf und legt dabei seinen Stand vor', async () => {
    const fetchMock = fetchNachPfad({ 'DELETE /api/rechnungen/4': leer(204) });

    await rechnungLoeschen(4, 3);

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4',
      expect.objectContaining({
        method: 'DELETE',
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
  });

  it('stellt die Rechnung und nimmt die gestellte aus der Antwort', async () => {
    const fetchMock = fetchNachPfad({ 'POST /api/rechnungen/4/stellen': json(200, GESTELLT) });

    expect(await rechnungStellen(4, 3)).toEqual(GESTELLT_VERENGT);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/stellen',
      expect.objectContaining({
        method: 'POST',
        headers: expect.objectContaining({ 'If-Match': '"3"' }) as unknown,
      }),
    );
  });

  it('stellt die Rechnung auf bezahlt und nimmt den neuen Zustand aus der Antwort', async () => {
    const fetchMock = fetchNachPfad({
      'PUT /api/rechnungen/4/zustand': json(200, {
        ...GESTELLT,
        zustand: 'BEZAHLT',
        bezahltAm: '2026-10-20',
      }),
    });

    expect(await setzeRechnungszustand(4, 5, 'BEZAHLT', '2026-10-20')).toEqual({
      ...GESTELLT_VERENGT,
      zustand: 'BEZAHLT',
      bezahltAm: '2026-10-20',
    });
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/zustand',
      expect.objectContaining({
        method: 'PUT',
        body: JSON.stringify({ zustand: 'BEZAHLT', bezahltAm: '2026-10-20' }),
        headers: expect.objectContaining({ 'If-Match': '"5"' }) as unknown,
      }),
    );
  });

  it('stellt die Rechnung zurueck auf gestellt', async () => {
    const fetchMock = fetchNachPfad({ 'PUT /api/rechnungen/4/zustand': json(200, GESTELLT) });

    expect(await setzeRechnungszustand(4, 5, 'GESTELLT')).toEqual(GESTELLT_VERENGT);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/zustand',
      expect.objectContaining({ body: JSON.stringify({ zustand: 'GESTELLT' }) }),
    );
  });

  it('storniert die Rechnung mit Stand und Grund und nimmt die stornierte aus der Antwort', async () => {
    const fetchMock = fetchNachPfad({ 'POST /api/rechnungen/4/storno': json(200, STORNIERT) });

    expect(await rechnungStornieren(4, 5, 'Falscher Kunde')).toEqual(parseRechnung(STORNIERT));
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/storno',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({ grund: 'Falscher Kunde' }),
        headers: expect.objectContaining({ 'If-Match': '"5"' }) as unknown,
      }),
    );
  });

  it('schickt ein Storno ohne Grund mit `grund: null`', async () => {
    const fetchMock = fetchNachPfad({
      'POST /api/rechnungen/4/storno': json(200, { ...STORNIERT, stornoGrund: null }),
    });

    await rechnungStornieren(4, 5, null);

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/rechnungen/4/storno',
      expect.objectContaining({ body: JSON.stringify({ grund: null }) }),
    );
  });

  it('holt den Abrechnungsstand eines Angebots', async () => {
    const fetchMock = fetchNachPfad({
      'GET /api/angebote/9/abrechnung': json(200, {
        positionen: [STAND_ZEILE],
        rechnungen: [STAND_RECHNUNG],
        angefallen: 22,
        schreibbar: true,
      }),
    });

    expect((await angebotAbrechnung(9)).positionen).toEqual([STAND_ZEILE_VERENGT]);
    expect(fetchMock).toHaveBeenCalledWith(
      '/api/angebote/9/abrechnung',
      expect.objectContaining({ method: 'GET' }),
    );
  });
});
