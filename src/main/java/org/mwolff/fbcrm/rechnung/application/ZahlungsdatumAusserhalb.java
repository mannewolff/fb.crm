package org.mwolff.fbcrm.rechnung.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Feldfehler;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Das Zahlungsdatum passt nicht zum Ausgangswechsel (#507, Kriterien 11, 12 und 14; Plan #587, E4
 * und E6).
 *
 * <p>Die eine Stelle fuer die gestellte und die nachgetragene Rechnung: Beim Markieren als bezahlt
 * ist das Datum Pflicht und liegt zwischen dem Rechnungsdatum und heute, beide Raender
 * eingeschlossen; bei jedem anderen Ziel fehlt es. „Heute" ist der Kalendertag nach deutscher Zeit
 * aus der Uhr der Anwendung ({@link Geschaeftszone#heute(Clock)}) — weder die Systemuhr noch UTC.
 * Darum steht die Regel hier und nicht als {@code @PastOrPresent} am Rumpf; dort entstuende die 422
 * zudem vor der Versionspruefung (E5).
 *
 * <p>Der Anwendungsfall fragt die Regel erst nach Version und Uebergang. Das Aggregat sichert die
 * Invariante „Datum genau bei bezahlt" zusaetzlich selbst ({@code Rechnungszustand#zahlungsdatum}),
 * als Programmierfehler; die Meldung an den Anwender entsteht nur hier.
 *
 * <p>422 wie die uebrigen Feldfehler dieses Projekts, am Feld {@code bezahltAm}.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY)
public final class ZahlungsdatumAusserhalb extends Feldfehler {

  /** Das Feld, unter dem Dialog und Rumpf das Zahlungsdatum fuehren. */
  public static final String FELD = "bezahltAm";

  /** Beim Markieren als bezahlt fehlt das Datum. */
  public static final String MELDUNG_FEHLT = "Bitte das Zahlungsdatum angeben.";

  /** Ein Datum kam mit einem anderen Ziel als bezahlt. */
  public static final String MELDUNG_NUR_BEI_BEZAHLT =
      "Ein Zahlungsdatum gibt es nur beim Markieren als bezahlt.";

  /** Das Datum liegt vor dem Rechnungsdatum. */
  public static final String MELDUNG_VOR_RECHNUNGSDATUM =
      "Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen.";

  /** Das Datum liegt nach heute. */
  public static final String MELDUNG_ZUKUNFT =
      "Das Zahlungsdatum darf nicht in der Zukunft liegen.";

  /**
   * Eine Abweisung mit einer der vier Meldungen dieser Klasse.
   *
   * @param meldung was der Anwender am Feld liest
   */
  public ZahlungsdatumAusserhalb(final String meldung) {
    super(meldung);
  }

  /**
   * Weist ein Zahlungsdatum ab, das nicht zum Ziel passt oder ausserhalb der Grenze liegt.
   *
   * @param ziel der verlangte Zustand
   * @param bezahltAm das eingereichte Zahlungsdatum, oder {@code null}
   * @param rechnungDatum das Datum der Rechnung, der frueheste erlaubte Tag
   * @param clock die Uhr der Anwendung
   * @throws ZahlungsdatumAusserhalb wenn das Datum bei bezahlt fehlt, bei einem anderen Ziel
   *     gesetzt ist, vor dem Rechnungsdatum oder nach heute liegt
   */
  static void pruefe(
      final Rechnungszustand ziel,
      final @Nullable LocalDate bezahltAm,
      final LocalDate rechnungDatum,
      final Clock clock) {
    final @Nullable String meldung = meldung(ziel, bezahltAm, rechnungDatum, clock);
    if (meldung != null) {
      throw new ZahlungsdatumAusserhalb(meldung);
    }
  }

  /* Ziel und Pflicht: ohne BEZAHLT kein Datum, mit BEZAHLT eines — und dann die Grenze. */
  private static @Nullable String meldung(
      final Rechnungszustand ziel,
      final @Nullable LocalDate bezahltAm,
      final LocalDate rechnungDatum,
      final Clock clock) {
    if (ziel != Rechnungszustand.BEZAHLT) {
      return bezahltAm == null ? null : MELDUNG_NUR_BEI_BEZAHLT;
    }
    if (bezahltAm == null) {
      return MELDUNG_FEHLT;
    }
    return grenze(bezahltAm, rechnungDatum, clock);
  }

  /* Vom Rechnungsdatum bis heute nach deutscher Zeit, beide Raender eingeschlossen. */
  private static @Nullable String grenze(
      final LocalDate bezahltAm, final LocalDate rechnungDatum, final Clock clock) {
    if (bezahltAm.isBefore(rechnungDatum)) {
      return MELDUNG_VOR_RECHNUNGSDATUM;
    }
    return bezahltAm.isAfter(Geschaeftszone.heute(clock)) ? MELDUNG_ZUKUNFT : null;
  }

  @Override
  public Map<String, List<String>> felder() {
    return Map.of(FELD, List.of(String.valueOf(getMessage())));
  }
}
