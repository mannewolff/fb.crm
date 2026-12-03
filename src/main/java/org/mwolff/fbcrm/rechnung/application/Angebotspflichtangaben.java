package org.mwolff.fbcrm.rechnung.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.firma.domain.Firma;

/**
 * Was ein Angebotsdokument an Angaben braucht, bevor es entsteht (#504, Kriterium 15; Plan #578,
 * E12).
 *
 * <p>Name und Anschrift des Absenders aus den eigenen Angaben, Name und Anschrift der Firma als
 * Empfaenger. Steuer- und Bankangaben sind keine Pflicht: Fehlen sie, zeigt die Zeile im Dokument
 * nur das Vorhandene. Darum eine eigene Pruefung und kein Schalter an {@link Belegpflichtangaben},
 * der die Pruefung der Rechnung verzweigte. Die Feldnamen sind dieselben wie dort, damit die
 * Oberflaeche dieselben Woerter zeigt.
 *
 * <p>Gesammelt und nicht beim ersten Fund abgebrochen, wie bei der Rechnung. Leer zaehlt wie
 * fehlend.
 */
final class Angebotspflichtangaben {

  /** Was der Anwender an einem fehlenden Feld liest. */
  static final String ANGABE_FEHLT = "Diese Angabe ist für ein Angebotsdokument nötig.";

  private Angebotspflichtangaben() {}

  /**
   * Prueft die Angaben und wirft, wenn eine Pflichtangabe fehlt.
   *
   * @param eigene die eigenen Angaben, wie sie jetzt gelten
   * @param firma die Firma, an die das Angebot geht
   * @throws AngebotsangabenFehlen wenn mindestens eine Pflichtangabe fehlt; die Ausnahme nennt alle
   */
  static void pruefe(final EigeneAngaben eigene, final Firma firma) {
    final Map<String, List<String>> fehlend = new LinkedHashMap<>();
    final Anschrift meine = eigene.anschrift();
    sammle(fehlend, "name", eigene.name());
    sammle(fehlend, "strasse", meine.strasse());
    sammle(fehlend, "plz", meine.plz());
    sammle(fehlend, "ort", meine.ort());
    final Anschrift ihre = firma.anschrift();
    sammle(fehlend, "firma.name", firma.name());
    sammle(fehlend, "firma.strasse", ihre.strasse());
    sammle(fehlend, "firma.plz", ihre.plz());
    sammle(fehlend, "firma.ort", ihre.ort());
    if (!fehlend.isEmpty()) {
      throw new AngebotsangabenFehlen(fehlend);
    }
  }

  private static void sammle(
      final Map<String, List<String>> fehlend, final String feld, final @Nullable String wert) {
    if (wert == null || wert.isBlank()) {
      fehlend.put(feld, List.of(ANGABE_FEHLT));
    }
  }
}
