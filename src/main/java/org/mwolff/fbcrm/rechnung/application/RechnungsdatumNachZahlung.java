package org.mwolff.fbcrm.rechnung.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Feldfehler;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * An einer bezahlten nachgetragenen Rechnung rueckte das Rechnungsdatum hinter das Zahlungsdatum
 * (#507, Kriterium 20; Plan #587, E8).
 *
 * <p>Dieselbe Regel wie „Zahlungsdatum nicht vor dem Rechnungsdatum", von der anderen Seite: Beim
 * Markieren als bezahlt prueft sie {@link ZahlungsdatumAusserhalb}, beim Aendern der Rechnung diese
 * Klasse. Der CHECK aus {@code V48__zahlungsdatum.sql} bleibt die zweite Linie; ohne diese Pruefung
 * antwortete er als 500 statt mit der Meldung am Feld, und die Maske verloere die Eingaben.
 *
 * <p>Die Pruefung betrifft nur das Rechnungsdatum — Kunde, Nummer und Betraege bleiben frei.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY, reason = RechnungsdatumNachZahlung.MELDUNG)
public final class RechnungsdatumNachZahlung extends Feldfehler {

  /** Was der Anwender am Feld liest — derselbe Satz, den die Antwort als {@code detail} traegt. */
  public static final String MELDUNG =
      "Das Rechnungsdatum darf nicht nach dem Zahlungsdatum liegen.";

  /** Das Feld, unter dem die Maske das Rechnungsdatum fuehrt. */
  public static final String FELD = "rechnungDatum";

  /**
   * Weist ein Rechnungsdatum nach dem Zahlungsdatum ab; der Tag der Zahlung selbst ist erlaubt.
   *
   * @param rechnungDatum das eingereichte Rechnungsdatum
   * @param bezahltAm das Zahlungsdatum der Rechnung, oder {@code null} — dann gibt es keine Grenze
   * @throws RechnungsdatumNachZahlung wenn das Rechnungsdatum nach dem Zahlungsdatum liegt
   */
  static void pruefe(final LocalDate rechnungDatum, final @Nullable LocalDate bezahltAm) {
    if (bezahltAm != null && rechnungDatum.isAfter(bezahltAm)) {
      throw new RechnungsdatumNachZahlung();
    }
  }

  @Override
  public Map<String, List<String>> felder() {
    return Map.of(FELD, List.of(MELDUNG));
  }
}
