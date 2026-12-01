import { screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';

import { alsRolle } from '../test/rechteDoppel';
import { renderMitTheme } from '../test/render';
import Eintragsbereich from './Eintragsbereich';
import type { Eintrag, EintragsTexte, EintragsWege } from './Eintragsbereich';

vi.mock('../auth/rechte', () => import('../test/rechteDoppel'));

/**
 * Der allgemeine Baustein hinter „Kommentare" und „Verlauf" (Plan #527, E15).
 *
 * Das Verhalten am Angebot belegt `Kommentare.test.tsx` unveraendert; hier steht, was der Baustein
 * aus seinen Angaben macht: die Texte, die er zeigt, die Zeilenumbrueche (Kriterium 2 von #500,
 * Fund 12 der Einarbeitung) und die Rechte. Die Wege sind Doppel — der Baustein weiss nichts von
 * Angebot oder Firma.
 */

const TEXTE: EintragsTexte = {
  titel: 'Verlauf',
  laedt: 'Der Verlauf wird geladen …',
  leer: 'Noch nichts festgehalten.',
  feldNeu: 'Neuer Eintrag',
  feldBearbeiten: 'Eintrag bearbeiten',
  taste: 'Eintrag speichern',
  loeschenFrage: 'Der Eintrag wird gelöscht. Das lässt sich nicht zurücknehmen.',
  zuLang: 'Ein Eintrag hat höchstens 2.000 Zeichen.',
  textFehlt: 'Bitte einen Text eingeben.',
  ausfallLesen: 'Der Verlauf ist gerade nicht zu erreichen. Bitte später erneut versuchen.',
  ausfallSpeichern: 'Der Eintrag wurde nicht gespeichert. Bitte später erneut versuchen.',
  ausfallLoeschen: 'Der Eintrag wurde nicht gelöscht. Bitte später erneut versuchen.',
  eintrag: 'Eintrag',
};

const MIT_UMBRUCH: Eintrag = {
  id: 3,
  text: 'Telefonat mit Frau Lenz\nAngebot bis Freitag',
  createdAt: '2026-11-20T09:15:00Z',
  verfasser: 'Anna Berg',
  version: 0,
};

/** Wege, deren Lesen den Bestand liefert; Schreiben, Aendern und Loeschen ruft hier kein Test. */
function wegeMit(bestand: readonly Eintrag[]): EintragsWege<Eintrag> {
  return {
    lesen: () => Promise.resolve(bestand),
    schreiben: vi.fn(),
    aendern: vi.fn(),
    loeschen: vi.fn(),
  };
}

function renderBaustein(wege: EintragsWege<Eintrag>) {
  return renderMitTheme(
    <MemoryRouter>
      <Eintragsbereich texte={TEXTE} wege={wege} kennung="eintrag" />
    </MemoryRouter>,
  );
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('Eintragsbereich — was die Angaben bestimmen', () => {
  it('zeigt einen Text mit Zeilenumbruch mit white-space: pre-wrap', async () => {
    renderBaustein(wegeMit([MIT_UMBRUCH]));

    const text = await screen.findByTestId('eintrag-text');
    expect(text.textContent).toBe(MIT_UMBRUCH.text);
    expect(text).toHaveStyle({ whiteSpace: 'pre-wrap' });
  });

  it('zeigt Titel und Leertext aus den Angaben', async () => {
    renderBaustein(wegeMit([]));

    expect(screen.getByRole('heading', { name: TEXTE.titel })).toBeInTheDocument();
    expect(await screen.findByRole('status')).toHaveTextContent(TEXTE.leer);
  });

  it('beschriftet Feld, Taste und ⋯-Menue mit den Angaben', async () => {
    renderBaustein(wegeMit([MIT_UMBRUCH]));

    await screen.findByTestId('eintrag');
    expect(screen.getByLabelText(TEXTE.feldNeu)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: TEXTE.taste })).toBeEnabled();
    expect(
      screen.getByRole('button', { name: 'Aktionen für Eintrag vom 20.11.2026, 10:15' }),
    ).toBeInTheDocument();
  });

  it('zeigt ohne Schreibrecht kein Feld, keine Taste und kein ⋯-Menue', async () => {
    alsRolle('READ_ONLY');

    renderBaustein(wegeMit([MIT_UMBRUCH]));

    expect(await screen.findByTestId('eintrag-text')).toBeInTheDocument();
    expect(screen.queryByLabelText(TEXTE.feldNeu)).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });
});
