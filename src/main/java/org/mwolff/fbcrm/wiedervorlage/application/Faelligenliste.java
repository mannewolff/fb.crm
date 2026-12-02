package org.mwolff.fbcrm.wiedervorlage.application;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.wiedervorlage.application.FaelligeWiedervorlage.Benennung;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Der Zusammenbau der faelligen Wiedervorlagen aus den Zeilen und den drei Bestaenden, die sie
 * benennen (Plan #568, E9, E15).
 *
 * <p>Rein und ohne Bestand: {@link WiedervorlageUseCase#faellige} fragt jeden Bestand genau einmal
 * mit den Kennungen, die diese Klasse aus den Zeilen liest, und gibt die Antworten hierher zurueck.
 * So bleibt die Zahl der Anfragen fest, gleich wie viele Zeilen faellig sind.
 */
final class Faelligenliste {

  private Faelligenliste() {}

  /** Die Kennungen der Angebote, an denen eine der Zeilen steht. */
  static Set<Long> angebote(final List<Wiedervorlage> zeilen) {
    return kennungen(zeilen, Traeger.Angebot.class);
  }

  /**
   * Die Kennungen der Firmen, die eine Zeile benennt: die Firmen der Firmenzeilen und die Firmen
   * der Angebote. Ein internes Angebot hat keine Firma, die die Zeile nennt.
   */
  static Set<Long> firmen(final List<Wiedervorlage> zeilen, final List<Angebot> angebote) {
    final Set<Long> ids = new HashSet<>(kennungen(zeilen, Traeger.Firma.class));
    angebote.stream()
        .filter(angebot -> !angebot.intern())
        .forEach(angebot -> ids.add(angebot.firmaId()));
    return ids;
  }

  /** Die Kennungen der Konten, die eine der Zeilen zuletzt gespeichert haben. */
  static Set<Long> konten(final Collection<Wiedervorlage> zeilen) {
    return zeilen.stream().map(Wiedervorlage::geaendertVon).collect(Collectors.toSet());
  }

  /**
   * Die Zeilen in der {@link Wiedervorlagenreihenfolge}, jede mit dem Namen des Kontos und der
   * Benennung ihres Traegers.
   */
  static List<FaelligeWiedervorlage> benannt(
      final List<Wiedervorlage> zeilen,
      final List<Angebot> angebote,
      final List<Firma> firmen,
      final Map<Long, String> namen) {
    final Map<Long, Angebot> angebotJeId = jeKennung(angebote, Angebot::requireId);
    final Map<Long, Firma> firmaJeId = jeKennung(firmen, Firma::requireId);
    return zeilen.stream()
        .sorted(Wiedervorlagenreihenfolge.AELTESTE_ZUERST)
        .map(
            zeile ->
                new FaelligeWiedervorlage(
                    zeile,
                    gefunden(namen, zeile.geaendertVon(), "Konto ohne Namen"),
                    benennung(zeile.traeger(), angebotJeId, firmaJeId)))
        .toList();
  }

  private static Set<Long> kennungen(
      final List<Wiedervorlage> zeilen, final Class<? extends Traeger> art) {
    return zeilen.stream()
        .map(Wiedervorlage::traeger)
        .filter(art::isInstance)
        .map(Traeger::id)
        .collect(Collectors.toSet());
  }

  private static <T> Map<Long, T> jeKennung(
      final List<T> bestand, final Function<T, Long> kennung) {
    return bestand.stream().collect(Collectors.toMap(kennung, Function.identity()));
  }

  /*
   * Angebot, Firma und Konto koennen nicht fehlen: Die Fremdschluessel der Wiedervorlage und des
   * Angebots halten sie fest, und keiner der drei wird geloescht. Fehlt einer doch, ist das ein
   * Bruch dieser Zusage und kein Fall fuer einen Platzhalter — wie beim Lesen einer Wiedervorlage.
   */
  private static <T> T gefunden(final Map<Long, T> jeKennung, final long id, final String was) {
    return Objects.requireNonNull(jeKennung.get(id), was + ": " + id);
  }

  private static Benennung benennung(
      final Traeger traeger,
      final Map<Long, Angebot> angebotJeId,
      final Map<Long, Firma> firmaJeId) {
    return switch (traeger) {
      case Traeger.Angebot amAngebot -> {
        final Angebot angebot = gefunden(angebotJeId, amAngebot.id(), "Angebot ohne Zeile");
        yield new Benennung.Angebot(
            amAngebot.id(),
            angebot.titel(),
            angebot.angebotDatum(),
            angebot.intern()
                ? null
                : gefunden(firmaJeId, angebot.firmaId(), "Firma ohne Zeile").name(),
            angebot.intern());
      }
      case Traeger.Firma anDerFirma ->
          new Benennung.Firma(
              anDerFirma.id(), gefunden(firmaJeId, anDerFirma.id(), "Firma ohne Zeile").name());
    };
  }
}
