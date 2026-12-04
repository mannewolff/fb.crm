import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';

import { renderMitTheme } from '../test/render';
import RechnungszustandChip from './RechnungszustandChip';

/** Der Zustand einer Rechnung als Chip, mit dem Bild „Überfällig" (Plan #587, E11). */
describe('RechnungszustandChip', () => {
  it('zeigt das Wort des Zustands', () => {
    renderMitTheme(<RechnungszustandChip zustand="GESTELLT" />);

    expect(screen.getByText('Gestellt')).toBeInTheDocument();
  });

  it('zeigt bei einer ueberfaelligen Rechnung „Überfällig" statt „Gestellt"', () => {
    renderMitTheme(<RechnungszustandChip zustand="GESTELLT" ueberfaellig />);

    expect(screen.getByText('Überfällig')).toBeInTheDocument();
    expect(screen.queryByText('Gestellt')).not.toBeInTheDocument();
  });

  it('bleibt ohne Angabe bei „Gestellt"', () => {
    renderMitTheme(<RechnungszustandChip zustand="GESTELLT" ueberfaellig={false} />);

    expect(screen.getByText('Gestellt')).toBeInTheDocument();
  });

  it('zeigt „Überfällig" nur an einer gestellten Rechnung — bezahlt ist nie ueberfaellig', () => {
    renderMitTheme(<RechnungszustandChip zustand="BEZAHLT" ueberfaellig />);

    expect(screen.getByText('Bezahlt')).toBeInTheDocument();
    expect(screen.queryByText('Überfällig')).not.toBeInTheDocument();
  });
});
