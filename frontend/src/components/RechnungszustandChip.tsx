import { rechnungszustandBild, ueberfaelligBild } from '../lib/rechnungszustand';
import type { Rechnungszustand } from '../lib/rechnungszustand';
import ZustandsChip from './ZustandsChip';

/**
 * Der Zustand einer Rechnung als Chip — in der Liste, in der Ansicht der einzelnen Rechnung und am
 * Angebot dieselbe Form (#160, Kriterium 15).
 *
 * Dasselbe Muster wie {@link AngebotsstatusChip}: Die Zuordnung Zustand → Wort, Toenung und Symbol
 * liegt in `lib/rechnungszustand.ts`, die Groesse des Symbols hier.
 *
 * Mit `ueberfaellig` zeigt der Chip statt „Gestellt" das Bild „Überfällig" (Plan #587, E11). Ob
 * die Rechnung ueberfaellig ist, sagt der Server; der Chip rechnet nichts.
 */

const SYMBOL_CHIP = 13;

export interface RechnungszustandChipProps {
  readonly zustand: Rechnungszustand;
  /** Ob die Rechnung ueberfaellig ist — dann steht dort „Überfällig" statt „Gestellt". */
  readonly ueberfaellig?: boolean;
}

export default function RechnungszustandChip({
  zustand,
  ueberfaellig = false,
}: RechnungszustandChipProps) {
  const bild =
    ueberfaellig && zustand === 'GESTELLT' ? ueberfaelligBild() : rechnungszustandBild(zustand);
  const Zeichen = bild.symbol;
  return (
    <ZustandsChip
      wort={bild.wort}
      toenung={bild.toenung}
      symbol={<Zeichen size={SYMBOL_CHIP} stroke={1.8} />}
    />
  );
}
