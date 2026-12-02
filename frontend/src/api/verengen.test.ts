import { describe, expect, it } from 'vitest';

import {
  inHundertsteln,
  inHundertstelnMitVorzeichen,
  inHundertstelnMitVorzeichenOderNull,
  inHundertstelnOderNull,
  jaNein,
  liste,
  objekt,
  text,
  textOderNull,
  zahl,
  zahlOderNull,
} from './verengen';

describe('objekt', () => {
  it('nimmt ein Objekt', () => {
    expect(objekt({ a: 1 })).toEqual({ a: 1 });
  });

  it.each([
    ['null', null],
    ['eine Zahl', 42],
    ['eine Zeichenkette', 'x'],
    ['nichts', undefined],
  ])('weist %s ab', (_fall, wert) => {
    expect(() => objekt(wert)).toThrow(TypeError);
  });
});

describe('liste', () => {
  it('nimmt eine Liste', () => {
    expect(liste([1, 2])).toEqual([1, 2]);
  });

  it('weist ab, was keine Liste ist', () => {
    expect(() => liste({ laenge: 2 })).toThrow(TypeError);
  });
});

describe('zahl', () => {
  it('nimmt eine Zahl', () => {
    expect(zahl(7)).toBe(7);
  });

  it('weist eine Zahl in Anfuehrungszeichen ab', () => {
    expect(() => zahl('7')).toThrow(TypeError);
  });
});

describe('zahlOderNull', () => {
  it('nimmt eine Zahl und die fehlende Angabe', () => {
    expect(zahlOderNull(7)).toBe(7);
    expect(zahlOderNull(null)).toBeNull();
  });

  it('weist eine Zahl in Anfuehrungszeichen ab', () => {
    expect(() => zahlOderNull('7')).toThrow(TypeError);
  });
});

describe('text', () => {
  it('nimmt eine Zeichenkette', () => {
    expect(text('a')).toBe('a');
  });

  it('weist eine Zahl ab', () => {
    expect(() => text(7)).toThrow(TypeError);
  });
});

describe('textOderNull', () => {
  it('nimmt eine Zeichenkette und die fehlende Angabe', () => {
    expect(textOderNull('a')).toBe('a');
    expect(textOderNull(null)).toBeNull();
  });

  it('weist eine Zahl ab', () => {
    expect(() => textOderNull(7)).toThrow(TypeError);
  });
});

describe('jaNein', () => {
  it('nimmt einen Wahrheitswert', () => {
    expect(jaNein(true)).toBe(true);
    expect(jaNein(false)).toBe(false);
  });

  it('weist ein Wort ab', () => {
    expect(() => jaNein('ja')).toThrow(TypeError);
  });
});

describe('inHundertsteln', () => {
  it('rechnet eine Dezimalzahl in ganze Hundertstel', () => {
    expect(inHundertsteln(2500.03)).toBe(250003);
    expect(inHundertsteln(2.5)).toBe(250);
    expect(inHundertsteln(0)).toBe(0);
  });

  it.each([
    ['eine Zeichenkette', '2500.03'],
    ['drei Nachkommastellen', 2500.031],
    ['einen negativen Wert', -1],
    ['einen negativen Betrag', -1.0],
    ['einen negativen Cent-Betrag', -0.05],
    ['null', null],
  ])('weist %s ab', (_fall, wert) => {
    expect(() => inHundertsteln(wert)).toThrow(TypeError);
  });
});

describe('inHundertstelnOderNull', () => {
  it('laesst null als null durch', () => {
    expect(inHundertstelnOderNull(null)).toBeNull();
  });

  it('rechnet eine Dezimalzahl in ganze Hundertstel', () => {
    expect(inHundertstelnOderNull(19)).toBe(1900);
    expect(inHundertstelnOderNull(19.5)).toBe(1950);
    expect(inHundertstelnOderNull(19.25)).toBe(1925);
  });

  it.each([
    ['drei Nachkommastellen', 1.005],
    ['eine Zeichenkette', '19.5'],
    ['nichts', undefined],
  ])('weist %s ab', (_fall, wert) => {
    expect(() => inHundertstelnOderNull(wert)).toThrow(TypeError);
  });
});

describe('inHundertstelnMitVorzeichen', () => {
  it.each<[number, number]>([
    [-1.0, -100],
    [-0.05, -5],
    [-2500.03, -250003],
    [0, 0],
    [2500.03, 250003],
  ])('liest %d als %i Hundertstel', (wert, erwartet) => {
    expect(inHundertstelnMitVorzeichen(wert)).toBe(erwartet);
  });

  it('liest die negative Null als Null und nicht als -0', () => {
    expect(Object.is(inHundertstelnMitVorzeichen(-0), 0)).toBe(true);
  });

  it.each([
    ['eine Zeichenkette', '-1.00'],
    ['drei Nachkommastellen', -2500.031],
    ['null', null],
    ['nichts', undefined],
  ])('weist %s ab', (_fall, wert) => {
    expect(() => inHundertstelnMitVorzeichen(wert)).toThrow(TypeError);
  });
});

describe('inHundertstelnMitVorzeichenOderNull', () => {
  it.each<[number | null, number | null]>([
    [-1.0, -100],
    [-0.05, -5],
    [0, 0],
    [null, null],
  ])('liest %s als %s', (wert, erwartet) => {
    expect(inHundertstelnMitVorzeichenOderNull(wert)).toBe(erwartet);
  });

  it.each([
    ['drei Nachkommastellen', -1.005],
    ['eine Zeichenkette', '-19.5'],
    ['nichts', undefined],
  ])('weist %s ab', (_fall, wert) => {
    expect(() => inHundertstelnMitVorzeichenOderNull(wert)).toThrow(TypeError);
  });
});
