package org.mwolff.fbcrm.rechnung.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.jspecify.annotations.Nullable;

/**
 * Der Tag, an dem eine gestellte Rechnung faellig ist (Plan #587, E1, E9; #507, Kriterium 1).
 *
 * <p><b>Gerechnet, nie gespeichert</b>: Rechnungsdatum plus das beim Stellen festgeschriebene
 * Zahlungsziel in Tagen. Das Zahlungsziel steht an jeder gestellten Rechnung schon fest, und was
 * sich aus Gespeichertem rechnen laesst, bekommt keine eigene Spalte (E5 am Angebot).
 *
 * <p><b>Welche Rechnung eine Faelligkeit traegt</b> (E9): jede von fb.crm gestellte ausser der
 * Stornorechnung — „Gestellt", „Bezahlt", „Abgeschrieben" und „Storniert". Der Entwurf ist noch
 * nicht draussen; die Stornorechnung erbt zwar das Zahlungsziel ihres Ursprungs, fordert aber kein
 * Geld (#509, Kriterium 19). Die nachgetragene Rechnung hat nie eine (#507, Kriterium 10) und kommt
 * hier gar nicht erst an.
 *
 * <p><b>Ueberfaellig ist nur eine offene Rechnung</b>, und erst am Tag nach der Faelligkeit (#507,
 * Kriterien 2 und 3). Gefragt wird {@link Rechnungszustand#istOffen()} und nicht {@code ==
 * GESTELLT}: Was offen heisst, gehoert zum Zustand. Welcher Tag „heute" ist, entscheidet der
 * Aufrufer an der Uhr der Anwendung in der Geschaeftszone (E3) — der Wert selbst kennt keine Uhr.
 *
 * @param am der Tag der Faelligkeit
 */
public record Faelligkeit(LocalDate am) {

  /**
   * Die Faelligkeit einer Rechnung, oder {@code null}, wenn sie keine traegt (E9).
   *
   * <p>Als switch ohne {@code default}: Ein neuer Zustand verlangt hier eine Antwort. Fehlt einer
   * gestellten Rechnung das Zahlungsziel — der CHECK {@code rechnung_gestellt} schliesst das in der
   * Datenbank aus —, wird keine Frist erfunden.
   *
   * @param rechnung die Rechnung
   * @return ihre Faelligkeit, oder {@code null} bei Entwurf, Stornorechnung und ohne Zahlungsziel
   */
  public static @Nullable Faelligkeit von(final Rechnung rechnung) {
    final @Nullable Integer zahlungsziel = rechnung.zahlungszielTage();
    return switch (rechnung.zustand()) {
      case ENTWURF, STORNORECHNUNG -> null;
      case GESTELLT, BEZAHLT, ABGESCHRIEBEN, STORNIERT ->
          zahlungsziel == null
              ? null
              : new Faelligkeit(rechnung.rechnungDatum().plusDays(zahlungsziel));
    };
  }

  /**
   * Ob die Rechnung heute ueberfaellig ist: offen und faellig vor heute (#507, Kriterium 2).
   *
   * @param zustand der Zustand der Rechnung
   * @param heute der heutige Tag nach deutscher Zeit
   * @return {@code true} nur bei einer offenen Rechnung, deren Faelligkeit vor heute liegt
   */
  public boolean ueberfaellig(final Rechnungszustand zustand, final LocalDate heute) {
    return zustand.istOffen() && am.isBefore(heute);
  }

  /**
   * Die Kalendertage von der Faelligkeit bis heute — am Tag danach 1 (#507, Kriterium 7).
   *
   * <p>Sinnvoll nur, wenn {@link #ueberfaellig(Rechnungszustand, LocalDate)} wahr ist; sonst ist
   * die Zahl 0 oder negativ, und die Antworten nennen dann keine.
   *
   * @param heute der heutige Tag nach deutscher Zeit
   * @return die Zahl der Tage seit der Faelligkeit
   */
  public long tageUeberfaellig(final LocalDate heute) {
    return ChronoUnit.DAYS.between(am, heute);
  }
}
