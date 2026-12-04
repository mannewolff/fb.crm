import {
  IconBan,
  IconCircleCheck,
  IconCircleX,
  IconClockExclamation,
  IconFileInvoice,
  IconPencil,
} from '@tabler/icons-react';
import type { TablerIcon } from '@tabler/icons-react';
import { describe, expect, it } from 'vitest';

import type { ToenungName } from '../theme';
import {
  RECHNUNGSZUSTAENDE,
  alsRechnungszustand,
  istGestellt,
  rechnungszustandBild,
  ueberfaelligBild,
} from './rechnungszustand';
import type { Rechnungszustand } from './rechnungszustand';

describe('rechnungszustandBild', () => {
  it.each<[Rechnungszustand, string, ToenungName, TablerIcon]>([
    ['ENTWURF', 'Entwurf', 'flieder', IconPencil],
    ['GESTELLT', 'Gestellt', 'himmel', IconFileInvoice],
    ['BEZAHLT', 'Bezahlt', 'salbei', IconCircleCheck],
    ['ABGESCHRIEBEN', 'Abgeschrieben', 'rose', IconCircleX],
    ['STORNIERT', 'Storniert', 'rose', IconBan],
    ['STORNORECHNUNG', 'Stornorechnung', 'rose', IconBan],
  ])('gibt zu %s Wort, Toenung und Symbol', (zustand, wort, toenung, symbol) => {
    expect(rechnungszustandBild(zustand)).toEqual({ wort, toenung, symbol });
  });
});

describe('ueberfaelligBild (Plan #587, E11; #507, Kriterium 5)', () => {
  it('traegt das Wort „Überfällig" in Rosé mit eigenem Symbol', () => {
    expect(ueberfaelligBild()).toEqual({
      wort: 'Überfällig',
      toenung: 'rose',
      symbol: IconClockExclamation,
    });
  });

  it('unterscheidet sich im Symbol von „Abgeschrieben" — die Farbe allein traegt nichts', () => {
    expect(ueberfaelligBild().symbol).not.toBe(rechnungszustandBild('ABGESCHRIEBEN').symbol);
    expect(ueberfaelligBild().wort).not.toBe(rechnungszustandBild('GESTELLT').wort);
  });
});

describe('RECHNUNGSZUSTAENDE', () => {
  it('nennt die sechs Zustaende in der Reihenfolge des Backends', () => {
    expect(RECHNUNGSZUSTAENDE).toEqual([
      'ENTWURF',
      'GESTELLT',
      'BEZAHLT',
      'ABGESCHRIEBEN',
      'STORNIERT',
      'STORNORECHNUNG',
    ]);
  });
});

describe('istGestellt', () => {
  it.each<[Rechnungszustand]>([
    ['GESTELLT'],
    ['BEZAHLT'],
    ['ABGESCHRIEBEN'],
    ['STORNIERT'],
    ['STORNORECHNUNG'],
  ])(
    'haelt %s fuer gestellt',
    (zustand) => {
      expect(istGestellt(zustand)).toBe(true);
    },
  );

  it('haelt einen Entwurf nicht fuer gestellt', () => {
    expect(istGestellt('ENTWURF')).toBe(false);
  });
});

describe('alsRechnungszustand', () => {
  it('nimmt einen bekannten Zustand', () => {
    expect(alsRechnungszustand('GESTELLT')).toBe('GESTELLT');
  });

  it('nimmt auch die beiden Ausgaenge', () => {
    expect(alsRechnungszustand('BEZAHLT')).toBe('BEZAHLT');
    expect(alsRechnungszustand('ABGESCHRIEBEN')).toBe('ABGESCHRIEBEN');
  });

  it('nimmt die stornierte Rechnung und die Stornorechnung (Plan #514, E2)', () => {
    expect(alsRechnungszustand('STORNIERT')).toBe('STORNIERT');
    expect(alsRechnungszustand('STORNORECHNUNG')).toBe('STORNORECHNUNG');
  });

  it.each([['MAHNUNG'], ['STORNO'], ['storniert'], [''], [null], [3]])('weist %s ab', (wert) => {
    expect(alsRechnungszustand(wert)).toBeNull();
  });
});
