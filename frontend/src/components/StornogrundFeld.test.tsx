import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';

import { renderMitTheme } from '../test/render';
import StornogrundFeld, { STORNOGRUND_LAENGE } from './StornogrundFeld';

function Probe() {
  const [grund, setzeGrund] = useState('');
  return (
    <>
      <StornogrundFeld wert={grund} setzeWert={setzeGrund} />
      <output aria-label="wert">{grund}</output>
    </>
  );
}

describe('StornogrundFeld', () => {
  it('ist mit „Grund (freiwillig)" beschriftet und kein Pflichtfeld', () => {
    renderMitTheme(<Probe />);

    const feld = screen.getByRole('textbox', { name: 'Grund (freiwillig)' });
    expect(feld).not.toBeRequired();
    expect(feld).toHaveValue('');
  });

  it('meldet jede Eingabe an den Besitzer des Werts', async () => {
    const nutzer = userEvent.setup();
    renderMitTheme(<Probe />);

    await nutzer.type(screen.getByRole('textbox', { name: 'Grund (freiwillig)' }), 'Fehler');

    expect(screen.getByRole('textbox', { name: 'Grund (freiwillig)' })).toHaveValue('Fehler');
    expect(screen.getByLabelText('wert')).toHaveTextContent('Fehler');
  });

  it('nimmt hoechstens 2000 Zeichen an — dieselbe Grenze wie der Server', async () => {
    const nutzer = userEvent.setup();
    renderMitTheme(<Probe />);
    const feld = screen.getByRole('textbox', { name: 'Grund (freiwillig)' });

    expect(STORNOGRUND_LAENGE).toBe(2000);
    expect(feld).toHaveAttribute('maxLength', '2000');
    await nutzer.click(feld);
    await nutzer.paste('x'.repeat(2001));

    expect(feld).toHaveValue('x'.repeat(2000));
  });
});
