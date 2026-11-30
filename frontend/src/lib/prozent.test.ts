import { describe, expect, it } from 'vitest';

import { prozentWort } from './prozent';

describe('prozentWort', () => {
  it.each([
    [6670, '66,7 %'],
    [50, '0,5 %'],
    [950, '9,5 %'],
    [0, '0,0 %'],
    [10000, '100,0 %'],
    [12345670, '123.456,7 %'],
    // Ein Kunde mit Minus im Jahr hat einen negativen Anteil (Plan #514, E17).
    [-50, '-0,5 %'],
    [-950, '-9,5 %'],
    [-6670, '-66,7 %'],
    [-12345670, '-123.456,7 %'],
  ])('setzt %i Hundertstel-Prozent als „%s"', (wert, wort) => {
    expect(prozentWort(wert)).toBe(wort);
  });

  it('rundet negativ genau spiegelbildlich zu positiv', () => {
    expect(prozentWort(-6675)).toBe('-66,8 %');
    expect(prozentWort(6675)).toBe('66,8 %');
    expect(prozentWort(-6674)).toBe('-66,7 %');
  });
});
