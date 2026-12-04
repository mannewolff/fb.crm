import { describe, expect, it } from 'vitest';

import {
  alsSteuerbefreiung,
  MEHRWERTSTEUER_AUSWAHL,
  STEUERBEFREIUNGEN,
  steuerbefreiungAuswahl,
  steuerbefreiungName,
  WAEHLBARE_GRUENDE,
} from './steuerbefreiung';

describe('steuerbefreiungName', () => {
  it('nennt die vier Werte woertlich wie das Enum `Steuerbefreiung` (Plan #544, E6; Plan #608, E15)', () => {
    expect(steuerbefreiungName('GESCHAEFTSKUNDE_EU')).toBe('Geschäftskunde im EU-Ausland');
    expect(steuerbefreiungName('AUSSERHALB_EU')).toBe('Kunde außerhalb der EU');
    expect(steuerbefreiungName('BILDUNGSLEISTUNG')).toBe('Steuerfreie Bildungsleistung');
    expect(steuerbefreiungName('KLEINUNTERNEHMER')).toBe('Kleinunternehmer (§ 19 UStG)');
  });
});

describe('STEUERBEFREIUNGEN und WAEHLBARE_GRUENDE', () => {
  it('fuehrt alle vier Werte in der Reihenfolge des Backends, die Betriebsart als letzten', () => {
    expect(STEUERBEFREIUNGEN).toEqual([
      'GESCHAEFTSKUNDE_EU',
      'AUSSERHALB_EU',
      'BILDUNGSLEISTUNG',
      'KLEINUNTERNEHMER',
    ]);
  });

  it('waehlbar sind nur die drei Gruende aus #542, nicht die Betriebsart', () => {
    expect(WAEHLBARE_GRUENDE).toEqual(['GESCHAEFTSKUNDE_EU', 'AUSSERHALB_EU', 'BILDUNGSLEISTUNG']);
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
  it('fuehrt genau die vier Eintraege aus #542 woertlich, „Mit Mehrwertsteuer" vorn (Kriterium 1)', () => {
    expect(MEHRWERTSTEUER_AUSWAHL.map((eintrag) => eintrag.wort)).toEqual([
      'Mit Mehrwertsteuer',
      'Ohne: Geschäftskunde im EU-Ausland',
      'Ohne: Kunde außerhalb der EU',
      'Ohne: Steuerfreie Bildungsleistung',
    ]);
    expect(MEHRWERTSTEUER_AUSWAHL.map((eintrag) => eintrag.grund)).toEqual([
      null,
      'GESCHAEFTSKUNDE_EU',
      'AUSSERHALB_EU',
      'BILDUNGSLEISTUNG',
    ]);
  });

  it('bietet die Betriebsart Kleinunternehmer nicht zur Wahl an (Plan #608, E15)', () => {
    expect(MEHRWERTSTEUER_AUSWAHL).toHaveLength(4);
    expect(MEHRWERTSTEUER_AUSWAHL.map((eintrag) => eintrag.grund)).not.toContain('KLEINUNTERNEHMER');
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
