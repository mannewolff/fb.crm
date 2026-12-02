import { describe, expect, it } from 'vitest';

import {
  alsSteuerbefreiung,
  MEHRWERTSTEUER_AUSWAHL,
  STEUERBEFREIUNGEN,
  steuerbefreiungAuswahl,
  steuerbefreiungName,
} from './steuerbefreiung';

describe('steuerbefreiungName', () => {
  it('nennt die drei Gruende woertlich wie das Enum `Steuerbefreiung` (Plan #544, E6)', () => {
    expect(steuerbefreiungName('GESCHAEFTSKUNDE_EU')).toBe('Geschäftskunde im EU-Ausland');
    expect(steuerbefreiungName('AUSSERHALB_EU')).toBe('Kunde außerhalb der EU');
    expect(steuerbefreiungName('BILDUNGSLEISTUNG')).toBe('Steuerfreie Bildungsleistung');
  });
});

describe('steuerbefreiungAuswahl', () => {
  it('bildet den Eintrag der Auswahl als „Ohne: <Name>"', () => {
    expect(steuerbefreiungAuswahl('AUSSERHALB_EU')).toBe('Ohne: Kunde außerhalb der EU');
  });

  it('nennt „Mit Mehrwertsteuer" ohne Grund', () => {
    expect(steuerbefreiungAuswahl(null)).toBe('Mit Mehrwertsteuer');
  });
});

describe('MEHRWERTSTEUER_AUSWAHL', () => {
  it('fuehrt die vier Eintraege woertlich, „Mit Mehrwertsteuer" vorn (Kriterium 1)', () => {
    expect(MEHRWERTSTEUER_AUSWAHL.map((eintrag) => eintrag.wort)).toEqual([
      'Mit Mehrwertsteuer',
      'Ohne: Geschäftskunde im EU-Ausland',
      'Ohne: Kunde außerhalb der EU',
      'Ohne: Steuerfreie Bildungsleistung',
    ]);
    expect(MEHRWERTSTEUER_AUSWAHL.map((eintrag) => eintrag.grund)).toEqual([
      null,
      ...STEUERBEFREIUNGEN,
    ]);
  });
});

describe('alsSteuerbefreiung', () => {
  it.each(STEUERBEFREIUNGEN)('erkennt %s', (grund) => {
    expect(alsSteuerbefreiung(grund)).toBe(grund);
  });

  it.each([['UNBEKANNT'], [''], [null], [1], ['geschaeftskunde_eu']])(
    'weist %j ab',
    (wert) => {
      expect(alsSteuerbefreiung(wert)).toBeNull();
    },
  );
});
