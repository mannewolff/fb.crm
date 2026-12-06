package org.mwolff.fbcrm.rechnung.application;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Das abgelegte Dokument einer Zahlungserinnerung, so wie es wieder hinausgeht (Plan #597, E10,
 * E13; #511, Kriterien 7 und 9).
 *
 * <p>Der Dateiname ist {@code Zahlungserinnerung-<Rechnungsnummer>-<JJJJ-MM-TT>.pdf}: Die Nummer
 * wird nach der Regel von {@link Belegdateiname} gesaeubert wie bei Rechnung und Angebot, das Datum
 * ist das der Erinnerung nach deutscher Zeit. Zwei Erinnerungen vom selben Tag heissen darum gleich
 * (Kriterium 7).
 *
 * <p>Die Bytes als Datenstrom und die Groesse daneben, aus denselben Gruenden wie bei {@link
 * Rechnungsdokument}; wer den Strom bekommt, schliesst ihn.
 *
 * @param dateiname der Name, unter dem die Datei hinausgeht
 * @param groesse Groesse des Dokuments in Byte
 * @param inhalt der offene Datenstrom der Bytes
 */
public record Zahlungserinnerungsdokument(String dateiname, long groesse, InputStream inhalt) {

  /** Was vor Nummer und Datum im Dateinamen steht. */
  private static final String VORSATZ = "Zahlungserinnerung-";

  /**
   * Das Dokument einer Erinnerung.
   *
   * @param rechnungsnummer die Nummer der Rechnung, an der die Erinnerung haengt
   * @param datum das Datum der Erinnerung
   * @param inhalt das abgelegte Dokument, Byte fuer Byte
   * @return das Dokument mit Dateiname, Groesse und Inhalt
   */
  public static Zahlungserinnerungsdokument von(
      final String rechnungsnummer, final LocalDate datum, final byte[] inhalt) {
    return new Zahlungserinnerungsdokument(
        dateiname(rechnungsnummer, datum), inhalt.length, new ByteArrayInputStream(inhalt));
  }

  /**
   * Der Dateiname einer Erinnerung — derselbe in der Liste wie beim Herunterladen (#511, Kriterium
   * 7).
   *
   * @param rechnungsnummer die Nummer der Rechnung, an der die Erinnerung haengt
   * @param datum das Datum der Erinnerung
   * @return {@code Zahlungserinnerung-<Rechnungsnummer>-<JJJJ-MM-TT>.pdf}, gesaeubert wie bei
   *     Rechnung und Angebot
   */
  public static String dateiname(final String rechnungsnummer, final LocalDate datum) {
    return Belegdateiname.fuer(
        VORSATZ, rechnungsnummer + "-" + DateTimeFormatter.ISO_LOCAL_DATE.format(datum));
  }
}
