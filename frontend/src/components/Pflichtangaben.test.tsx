import { screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';

import Pflichtangaben from './Pflichtangaben';
import { renderMitTheme } from '../test/render';

const FEHLT = 'Diese Angabe ist für ein Angebotsdokument nötig.';

function renderListe(eigenschaften: Partial<Parameters<typeof Pflichtangaben>[0]> = {}) {
  return renderMitTheme(
    <MemoryRouter>
      <Pflichtangaben
        ueberschrift="Für das Angebotsdokument fehlen noch Angaben:"
        felder={{ strasse: [FEHLT], 'firma.ort': [FEHLT] }}
        testId="angebot-pflichtangaben"
        {...eigenschaften}
      />
    </MemoryRouter>,
  );
}

describe('Pflichtangaben (Plan #578, E18)', () => {
  it('nennt unter der Ueberschrift jede fehlende Angabe mit ihrem Wort', () => {
    renderListe();

    const liste = screen.getByTestId('angebot-pflichtangaben');
    expect(liste).toHaveTextContent('Für das Angebotsdokument fehlen noch Angaben:');
    expect(within(liste).getByText(`Straße und Hausnummer — ${FEHLT}`)).toBeInTheDocument();
    expect(within(liste).getByText(`Ort der Firma — ${FEHLT}`)).toBeInTheDocument();
    expect(within(liste).getAllByRole('listitem')).toHaveLength(2);
  });

  it('laesst ein Feld, das die Oberflaeche nicht kennt, mit seinem Namen stehen', () => {
    renderListe({ felder: { zukunft: ['Etwas Neues fehlt.', 'Und noch etwas.'] } });

    expect(screen.getByText('zukunft — Etwas Neues fehlt. Und noch etwas.')).toBeInTheDocument();
  });

  it('ist eine Meldung der Stufe Fehler', () => {
    renderListe();

    expect(screen.getByRole('alert')).toBe(screen.getByTestId('angebot-pflichtangaben'));
  });

  it('verweist ohne Firma allein auf die eigenen Angaben', () => {
    renderListe();

    const liste = screen.getByTestId('angebot-pflichtangaben');
    expect(within(liste).getAllByRole('link')).toHaveLength(1);
    expect(within(liste).getByRole('link', { name: 'Eigene Angaben' })).toHaveAttribute(
      'href',
      '/eigene-angaben',
    );
    expect(liste).toHaveTextContent('Zu ergänzen unter Eigene Angaben.');
  });

  it('verweist mit Firma auch auf sie, unter ihrem Namen', () => {
    renderListe({ firmaId: 5, firmaName: 'Adler AG' });

    const liste = screen.getByTestId('angebot-pflichtangaben');
    expect(within(liste).getByRole('link', { name: 'Adler AG' })).toHaveAttribute(
      'href',
      '/firmen/5',
    );
    expect(liste).toHaveTextContent('Zu ergänzen unter Eigene Angaben und bei Adler AG.');
  });

  it('nennt die Firma ohne Namen „der Firma"', () => {
    renderListe({ firmaId: 5 });

    expect(screen.getByRole('link', { name: 'der Firma' })).toHaveAttribute('href', '/firmen/5');
  });
});
