package org.mwolff.fbcrm.rechnung.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Was auf einem Beleg stehen muss, bevor er hinausgehen darf (#160, Kriterium 13).
 *
 * <p>Eine reine Pruefung ohne Bestand: Sie bekommt die eigenen Angaben und die Firma und sammelt,
 * was fehlt. Gesammelt und nicht beim ersten Fund abgebrochen — wer fuenf Angaben nachtragen muss,
 * soll es in einem Gang tun koennen ({@link PflichtangabenFehlen}).
 *
 * <p><b>Steuernummer oder Umsatzsteuer-Identifikationsnummer</b>, nicht beide: Welche von beiden
 * ein Freiberufler fuehrt, haengt an seiner Lage. Fehlen beide, steht die Meldung unter {@code
 * steuernummer} — die Maske fuehrt sie dort als erstes der zwei Felder.
 *
 * <p><b>IBAN und Kontoinhaber</b> statt der bisherigen Bankverbindung als Freitext (Plan #461,
 * E17): Die E-Rechnung braucht die Bankverbindung in fester Form, und die Bankzeile entsteht aus
 * diesen Feldern. Die BIC darf fehlen.
 *
 * <p><b>Beim Grund „Geschaeftskunde im EU-Ausland"</b> sind beide USt-IdNr. Pflicht (Plan #544, E9;
 * fachliche Quelle #542, Kriterium 4): die eigene unter {@code umsatzsteuerId}, die des Kunden
 * unter {@code firma.umsatzsteuerId}. Die Steuernummer allein genuegt dann nicht, und die
 * Oder-Meldung unter {@code steuernummer} entfaellt — zwei Eintraege, von denen einer die
 * Steuernummer fuer genug erklaerte, widerspraechen sich. Ohne Grund und bei den anderen Gruenden
 * bleibt alles, wie es ist. Ob eine Nummer echt ist, prueft fb.crm nicht.
 *
 * <p>Leer zaehlt wie fehlend. Die eigenen Angaben halten eine fehlende Angabe als {@code null}
 * (E9), die Firma einen Namen als Pflichtspalte; ein Name aus Leerzeichen ist dort trotzdem
 * moeglich und auf einem Beleg kein Name.
 *
 * <p><b>Die zweite Pruefung</b> gilt einer festgeschriebenen Kopie der eigenen Angaben, einem
 * {@link Belegabsender} (Plan #514, E5): Die Stornorechnung traegt die Absenderangaben ihrer
 * Ursprungsrechnung, und ist eine E-Rechnung faellig, muss diese Kopie dieselben Angaben tragen wie
 * die eigenen Angaben beim Stellen. Feldnamen und Meldungen sind dieselben, damit die Maske sie an
 * denselben Feldern zeigt. Fehlendes aus den heutigen eigenen Angaben zu ergaenzen, ist Sache des
 * Anwendungsfalls, nicht dieser Pruefung.
 */
final class Belegpflichtangaben {

  /** Was der Anwender an einem fehlenden Feld liest. */
  static final String ANGABE_FEHLT = "Diese Angabe ist fuer eine Rechnung noetig.";

  /** Was der Anwender an einem fehlenden Feld fuer die Zahlungserinnerung liest (Plan #597, E8). */
  static final String ERINNERUNGSANGABE_FEHLT =
      "Diese Angabe ist fuer eine Zahlungserinnerung noetig.";

  /** Was er liest, wenn weder Steuernummer noch Umsatzsteuer-Identifikationsnummer steht. */
  static final String STEUERANGABE_FEHLT =
      "Fuer eine Rechnung ist die Steuernummer oder die Umsatzsteuer-Identifikationsnummer noetig.";

  private Belegpflichtangaben() {}

  /**
   * Prueft die Angaben und wirft, wenn eine Pflichtangabe fehlt.
   *
   * @param eigene die eigenen Angaben, wie sie jetzt gelten
   * @param firma die Firma, an die die Rechnung geht
   * @param grund der Grund, ohne Mehrwertsteuer zu stellen, oder {@code null} fuer „Mit
   *     Mehrwertsteuer"
   * @throws PflichtangabenFehlen wenn mindestens eine Pflichtangabe fehlt; die Ausnahme nennt alle
   */
  static void pruefe(
      final EigeneAngaben eigene, final Firma firma, final @Nullable Steuerbefreiung grund) {
    final boolean euGrund = grund == Steuerbefreiung.GESCHAEFTSKUNDE_EU;
    final Map<String, List<String>> fehlend = new LinkedHashMap<>();
    sammleEigene(
        fehlend,
        eigene.name(),
        eigene.anschrift(),
        eigene.iban(),
        eigene.kontoinhaber(),
        eigene.steuernummer(),
        eigene.umsatzsteuerId(),
        euGrund);
    final Anschrift ihre = firma.anschrift();
    sammle(fehlend, "firma.name", firma.name());
    sammle(fehlend, "firma.strasse", ihre.strasse());
    sammle(fehlend, "firma.plz", ihre.plz());
    sammle(fehlend, "firma.ort", ihre.ort());
    if (euGrund) {
      sammle(fehlend, "firma.umsatzsteuerId", firma.umsatzsteuerId());
    }
    if (!fehlend.isEmpty()) {
      throw new PflichtangabenFehlen(fehlend);
    }
  }

  /**
   * Prueft eine festgeschriebene Kopie der eigenen Angaben und wirft, wenn eine Pflichtangabe fehlt
   * (Plan #514, E5).
   *
   * <p>Es zaehlen dieselben Angaben unter denselben Feldnamen und mit denselben Meldungen wie bei
   * den eigenen Angaben in {@link #pruefe(EigeneAngaben, Firma, Steuerbefreiung)} mit demselben
   * Grund: Beim Grund „Geschaeftskunde im EU-Ausland" ist die eigene USt-IdNr. Pflicht, und die
   * Oder-Meldung entfaellt (Plan #544, E9). Die Firma prueft diese Pruefung nicht — die USt-IdNr.
   * des Kunden steht in der Kopie des Empfaengers, die schon beim Stellen geprueft wurde.
   *
   * @param absender die Kopie der eigenen Angaben, wie sie auf dem Beleg stehen soll
   * @param grund der Grund der Ursprungsrechnung, ohne Mehrwertsteuer zu stellen, oder {@code null}
   * @throws PflichtangabenFehlen wenn mindestens eine Pflichtangabe fehlt; die Ausnahme nennt alle
   */
  static void pruefe(final Belegabsender absender, final @Nullable Steuerbefreiung grund) {
    final Map<String, List<String>> fehlend = new LinkedHashMap<>();
    sammleEigene(
        fehlend,
        absender.name(),
        absender.anschrift(),
        absender.iban(),
        absender.kontoinhaber(),
        absender.steuernummer(),
        absender.umsatzsteuerId(),
        grund == Steuerbefreiung.GESCHAEFTSKUNDE_EU);
    if (!fehlend.isEmpty()) {
      throw new PflichtangabenFehlen(fehlend);
    }
  }

  /**
   * Prueft die eigenen Angaben fuer eine Zahlungserinnerung und wirft, wenn eine Pflichtangabe
   * fehlt (#511, Kriterium 16; Plan #597, E8).
   *
   * <p>Pflicht sind Name, Anschrift und Bankverbindung unter denselben Feldnamen wie beim Stellen,
   * eine Steuerangabe nicht: Die Erinnerung ist kein neuer Beleg. Die Pruefung laeuft vor {@link
   * HeutigerAbsender#aus}, damit ein fehlender Name als Liste gemeldet wird statt am Bau des
   * Absenders zu scheitern.
   *
   * @param eigene die eigenen Angaben, wie sie jetzt gelten
   * @throws ErinnerungsangabenFehlen wenn mindestens eine Pflichtangabe fehlt; die Ausnahme nennt
   *     alle
   */
  static void pruefeFuerErinnerung(final EigeneAngaben eigene) {
    final Map<String, List<String>> fehlend = new LinkedHashMap<>();
    final Anschrift anschrift = eigene.anschrift();
    sammle(fehlend, "name", eigene.name(), ERINNERUNGSANGABE_FEHLT);
    sammle(fehlend, "strasse", anschrift.strasse(), ERINNERUNGSANGABE_FEHLT);
    sammle(fehlend, "plz", anschrift.plz(), ERINNERUNGSANGABE_FEHLT);
    sammle(fehlend, "ort", anschrift.ort(), ERINNERUNGSANGABE_FEHLT);
    sammle(fehlend, "iban", eigene.iban(), ERINNERUNGSANGABE_FEHLT);
    sammle(fehlend, "kontoinhaber", eigene.kontoinhaber(), ERINNERUNGSANGABE_FEHLT);
    if (!fehlend.isEmpty()) {
      throw new ErinnerungsangabenFehlen(fehlend);
    }
  }

  /*
   * Die Pflichtangaben des Absenders — eine Stelle fuer die eigenen Angaben und ihre Kopie. Mit
   * Pflicht zur USt-IdNr. steht ihre Meldung dort, wo sonst die Oder-Meldung stuende (E9).
   */
  private static void sammleEigene(
      final Map<String, List<String>> fehlend,
      final @Nullable String name,
      final Anschrift anschrift,
      final @Nullable String iban,
      final @Nullable String kontoinhaber,
      final @Nullable String steuernummer,
      final @Nullable String umsatzsteuerId,
      final boolean umsatzsteuerIdPflicht) {
    sammle(fehlend, "name", name);
    sammle(fehlend, "strasse", anschrift.strasse());
    sammle(fehlend, "plz", anschrift.plz());
    sammle(fehlend, "ort", anschrift.ort());
    sammle(fehlend, "iban", iban);
    sammle(fehlend, "kontoinhaber", kontoinhaber);
    if (umsatzsteuerIdPflicht) {
      sammle(fehlend, "umsatzsteuerId", umsatzsteuerId);
    } else if (fehlt(steuernummer) && fehlt(umsatzsteuerId)) {
      fehlend.put("steuernummer", List.of(STEUERANGABE_FEHLT));
    }
  }

  private static void sammle(
      final Map<String, List<String>> fehlend, final String feld, final @Nullable String wert) {
    sammle(fehlend, feld, wert, ANGABE_FEHLT);
  }

  private static void sammle(
      final Map<String, List<String>> fehlend,
      final String feld,
      final @Nullable String wert,
      final String meldung) {
    if (fehlt(wert)) {
      fehlend.put(feld, List.of(meldung));
    }
  }

  private static boolean fehlt(final @Nullable String wert) {
    return wert == null || wert.isBlank();
  }
}
