package org.mwolff.fbcrm.rechnung.domain;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Wie weit eine Rechnung gediehen ist und wie die Forderung ausging (Plan #169, E3; Issue #253;
 * Plan #514, E2).
 *
 * <p>Sechs Zustaende. Solange sie Entwurf ist, laesst sich alles an ihr aendern und sie laesst sich
 * loeschen; ab dem Stellen traegt sie ihre Nummer, ihren Steuersatz, ihr Zahlungsziel und die
 * Kopien von Absender und Empfaenger, und nichts davon aendert sich noch. Die beiden letzten sagen,
 * wie es ausgegangen ist — der Kunde hat gezahlt, oder er wird nicht mehr zahlen. Die beiden des
 * Stornos kommen dazu: die aufgehobene Ursprungsrechnung und die Stornorechnung, die sie aufhebt.
 *
 * <p><b>Bezahlt und Abgeschrieben sind weiterhin gestellte Rechnungen</b> ({@link #istGestellt()}).
 * Nummer, Festschreibung, Dokument und die abgerechneten Mengen bleiben unveraendert; der Zustand
 * sagt nur, wie die Forderung ausgegangen ist. Jede Pruefung, die bisher auf {@code == GESTELLT}
 * stand, fragt darum diese Methode: Sonst gaebe eine bezahlte Rechnung ihre Positionsmengen frei,
 * verschwaende aus der Monatsabrechnung und verlore ihr Dokument.
 *
 * <p><b>Offen ist dagegen allein Gestellt</b> ({@link #istOffen()}, Issue #284): Wer wissen will,
 * wo noch Geld fehlt, fragt nicht nach der Festschreibung, sondern nach dem Ausgang. Die beiden
 * Fragen stehen nebeneinander, weil sie Verschiedenes beantworten — „ist draussen" und „ist
 * bezahlt".
 *
 * <p><b>Mengen belegt jeder Zustand ausser den beiden des Stornos</b> ({@link #belegtMengen()},
 * Plan #514, E3): Die stornierte Rechnung und die Stornorechnung zaehlen im Umsatz, aber ihre
 * Positionen sind am Angebot wieder offen.
 *
 * <p>Ein gezahlter Betrag steht nicht dabei: Bezahlt heisst vollstaendig bezahlt, Teilzahlungen
 * gehoeren nicht zum Umfang (#507). Das Zahlungsdatum traegt das Aggregat; welches Ziel eines haben
 * darf, sagt {@link #zahlungsdatum(Rechnungszustand, LocalDate)} fuer beide Aggregate gleich (Plan
 * #587, E7).
 *
 * <p>Die Werte gehen als Text in die Datenbank; der CHECK {@code rechnung_zustand} in {@code
 * V41__rechnung_storno.sql} nennt dieselben sechs.
 */
public enum Rechnungszustand {

  /** Erfasst, noch nicht gestellt: aenderbar und loeschbar, ohne Nummer und ohne Dokument. */
  ENTWURF,

  /** Gestellt und damit festgeschrieben; der Ausgang steht noch offen. */
  GESTELLT,

  /** Gestellt und bezahlt: die Forderung ist erledigt. */
  BEZAHLT,

  /** Gestellt und abgeschrieben: die Forderung kommt nicht mehr herein, etwa bei Insolvenz. */
  ABGESCHRIEBEN,

  /**
   * Gestellt und durch eine Stornorechnung aufgehoben (Plan #514, E2).
   *
   * <p>Sie bleibt mit Nummer und Dokument nachlesbar und zaehlt mit ihrem Betrag im Monat ihres
   * Rechnungsdatums. Offen ist sie nicht mehr, ihre Mengen belegt sie nicht, und kein Wechsel des
   * Ausgangs fuehrt zu ihr oder von ihr weg: Das Storno laesst sich nicht zuruecknehmen.
   */
  STORNIERT,

  /**
   * Die Rechnung, die eine stornierte aufhebt (Plan #514, E1 und E2): dieselben Positionen mit
   * negativer Menge, eine eigene Nummer und ein eigenes Datum.
   *
   * <p>Sie zaehlt mit Minus im Monat ihres Datums, ist nie offen, belegt keine Mengen und laesst
   * sich weder stornieren noch bezahlen oder abschreiben.
   */
  STORNORECHNUNG;

  /**
   * Ob die Rechnung gestellt ist — jeder Zustand ausser {@link #ENTWURF}.
   *
   * <p>Die eine Frage statt eines Vergleichs mit {@link #GESTELLT}: Was eine gestellte Rechnung
   * ausmacht — Nummer, Dokument, die abgerechnete Menge, der Eingang in die Monatsabrechnung — gilt
   * fuer alle gleichermassen, auch fuer die beiden des Stornos (Plan #514, E2): Sie tragen Nummer
   * und Dokument und zaehlen im Umsatz. Aufgezaehlt wird dabei der Entwurf und nicht die
   * Gegenseite: So faellt ein spaeterer Zustand von selbst unter „gestellt" und nicht durch das
   * Raster.
   */
  public boolean istGestellt() {
    return this != ENTWURF;
  }

  /**
   * Ob die Forderung noch offen ist — allein {@link #GESTELLT} (Issue #284).
   *
   * <p>Die zweite Frage neben {@link #istGestellt()}, und beide sagen Verschiedenes: Jene sagt,
   * dass die Rechnung draussen ist und darum in den Umsatz des Monats zaehlt, diese, dass noch Geld
   * fehlt. Die Startseite braucht beide — „Abgerechnet" fragt die erste, „Offene Rechnungen" und
   * die Spalte „Offen" ihrer Monatsliste die zweite.
   *
   * <p><b>Abgeschrieben ist nicht offen.</b> Die Forderung kommt nicht mehr herein; sie als offen
   * zu zeigen hiesse, auf Geld zu warten, das niemand mehr schickt. Der Entwurf ist es ebenso nicht
   * — er ist noch gar nicht draussen.
   *
   * <p>Hier wird der eine Zustand genannt und nicht die Gegenseite aufgezaehlt, anders als in
   * {@link #istGestellt()}: „Offen" ist der Zustand vor jedem Ausgang, und ein spaeterer fuenfter
   * waere wieder ein Ausgang. Er faellt damit von selbst unter „nicht offen" — und das ist die
   * vorsichtige Seite: Eine Kennzahl, die zu wenig Offenes zeigt, erfindet keinen Posten.
   */
  public boolean istOffen() {
    return this == GESTELLT;
  }

  /**
   * Ob die Positionen einer Rechnung in diesem Zustand Mengen am Angebot belegen (Plan #514, E3).
   *
   * <p>Wahr fuer alle ausser {@link #STORNIERT} und {@link #STORNORECHNUNG}. Der Entwurf belegt
   * mit: Sonst zeigte ein zweiter Entwurf dieselbe Menge noch einmal als offen. Die beiden des
   * Stornos nicht: Nach dem Storno einer Rechnung ueber 10 Tage sind genau diese 10 wieder offen
   * (#509, Kriterium 13) — ohne Plus und Minus gegeneinander aufzurechnen, damit die Maske eines
   * Entwurfs keine negative Zeile sieht.
   *
   * <p>Als switch ohne {@code default}: Ein neuer Zustand verlangt hier eine Antwort, statt still
   * auf einer Seite zu landen.
   */
  public boolean belegtMengen() {
    return switch (this) {
      case ENTWURF, GESTELLT, BEZAHLT, ABGESCHRIEBEN -> true;
      case STORNIERT, STORNORECHNUNG -> false;
    };
  }

  /**
   * Ob der Wechsel des Ausgangs von {@code von} nach {@code nach} erlaubt ist (Issue #253).
   *
   * <p>Die eine Stelle fuer beide Aggregate — die Rechnung und die nachgetragene Rechnung fragen
   * hier (Plan #259, E4). Zwei Abschriften derselben Regel liefen beim ersten Nachziehen
   * auseinander.
   *
   * <p>Drei Kanten und keine vierte: von {@code GESTELLT} zu einem der beiden Ausgaenge und von
   * jedem Ausgang zurueck auf {@code GESTELLT}. Beide Seiten muessen einer dieser drei Zustaende
   * sein — der Entwurf liegt davor, und ihn stellt {@code Rechnung.gestellt} mit Nummer und Kopien;
   * die beiden des Stornos liegen ausserhalb, damit weder {@code PUT /zustand} noch die
   * nachgetragene Rechnung sie erreicht oder verlaesst (Plan #514, E2). Genau eine der beiden
   * Seiten muss {@code GESTELLT} sein. Diese zweite Bedingung schliesst zugleich den Stillstand aus
   * und den direkten Weg zwischen den Ausgaengen: Ein Wechsel von bezahlt auf abgeschrieben fuehrt
   * ueber „gestellt".
   *
   * @param von der heutige Zustand
   * @param nach der verlangte Zustand
   */
  public static boolean ausgangswechselErlaubt(
      final Rechnungszustand von, final Rechnungszustand nach) {
    return vorAusgang(von) && vorAusgang(nach) && (von == GESTELLT) != (nach == GESTELLT);
  }

  /**
   * Das Zahlungsdatum, das ein Ausgangswechsel nach {@code ziel} hinterlaesst (Plan #587, E7).
   *
   * <p>Mit {@code BEZAHLT} das uebergebene Datum, mit jedem anderen Ziel keines — „Zurueck auf
   * gestellt" entfernt es (#507, Kriterium 14). Die Rechnung und die nachgetragene Rechnung fragen
   * dieselbe Regel, wie bei der Kante. Weder fehlt das Datum bei {@code BEZAHLT}, noch kommt eines
   * mit einem anderen Ziel: Beides ist ein Programmierfehler, den der Anwendungsfall vorher als
   * Rueckfrage abgewiesen hat ({@code ZahlungsdatumAusserhalb}, Plan #587, E5). Rechnungen, die vor
   * dem Zahlungsdatum bezahlt wurden, tragen weiter keines — diese Regel gilt nur fuer den Wechsel.
   *
   * @param ziel der neue Zustand
   * @param datum der Tag der Zahlung, oder {@code null}
   * @return das Datum bei {@code BEZAHLT}, sonst {@code null}
   * @throws IllegalArgumentException wenn bei {@code BEZAHLT} das Datum fehlt oder ein Datum mit
   *     einem anderen Ziel kommt
   */
  public static @Nullable LocalDate zahlungsdatum(
      final Rechnungszustand ziel, final @Nullable LocalDate datum) {
    if (ziel == BEZAHLT) {
      if (datum == null) {
        throw new IllegalArgumentException("BEZAHLT verlangt ein Zahlungsdatum");
      }
      return datum;
    }
    if (datum != null) {
      throw new IllegalArgumentException(
          "Ein Zahlungsdatum gibt es nur bei BEZAHLT, nicht bei " + ziel);
    }
    return null;
  }

  /* GESTELLT und die beiden Ausgaenge — die drei Zustaende, zwischen denen der Ausgang wechselt. */
  private static boolean vorAusgang(final Rechnungszustand zustand) {
    return switch (zustand) {
      case GESTELLT, BEZAHLT, ABGESCHRIEBEN -> true;
      case ENTWURF, STORNIERT, STORNORECHNUNG -> false;
    };
  }
}
