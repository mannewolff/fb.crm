package org.mwolff.fbcrm.rechnung.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.firma.application.FirmaNichtGefunden;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.rechnung.domain.NachgetrageneRechnung;
import org.mwolff.fbcrm.rechnung.domain.NachgetrageneRechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.ZahlungserinnerungRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Liste aller Rechnungen, neueste zuerst (#160, Kriterium 1) — die von fb.crm geschriebenen und
 * die nachgetragenen in einer Liste (#254, Kriterium 6).
 *
 * <p>Die Reihenfolge ist die Gesamtordnung der gemischten Liste ({@link
 * Rechnungsreihenfolge#GEMISCHT_NEUESTE_ZUERST}, Plan #259, E19). Die Firma steht bei der
 * geschriebenen Rechnung nicht an ihr, sondern an ihrem Angebot, bei der nachgetragenen an ihr
 * selbst — die Angebote kommen darum in <b>einem</b> Aufruf, die Namen fuer die Firmen beider Arten
 * in <b>einem</b> weiteren; je Zeile nachzufragen waere die bekannte Abfrage-Lawine. Ohne Rechnung
 * wird gar nicht gefragt.
 *
 * <p><b>Der Steuersatz kommt aus zwei Quellen</b> ({@link GeltenderSteuersatz}): Ein Entwurf hat
 * noch keinen und rechnet mit dem der aktuellen Einstellungen; eine gestellte Rechnung traegt ihren
 * eigenen und behaelt ihn, auch wenn die Einstellungen sich danach aendern (Kriterium 14).
 *
 * <p><b>„Heute" ist der Kalendertag nach deutscher Zeit</b> an der Uhr der Anwendung (Plan #587,
 * E3): Er entscheidet je Zeile, ob sie ueberfaellig ist, fuer alle Personen gleich.
 *
 * <p><b>„erinnert am"</b> (Plan #597, E11): Die letzte Zahlungserinnerung je Rechnung kommt in
 * <b>einer</b> Abfrage fuer alle Zeilen; die Zeile traegt ihren Tag nur, wenn sie ueberfaellig ist.
 *
 * <p>Die Stornorechnung ist eine eigene Zeile mit negativem Betrag; sie und die stornierte Rechnung
 * nennen einander, und beide tragen den Grund der Ursprungsrechnung (Plan #514, E10, E11).
 */
@Service
@Transactional(readOnly = true)
public class RechnungenUebersichtUseCase {

  private final RechnungRepository bestand;
  private final NachgetrageneRechnungRepository nachtraege;
  private final AngebotRepository angebote;
  private final FirmaRepository firmen;
  private final RechnungseinstellungenRepository einstellungen;
  private final ZahlungserinnerungRepository erinnerungen;
  private final Clock clock;

  RechnungenUebersichtUseCase(
      final RechnungRepository rechnungen,
      final NachgetrageneRechnungRepository nachtraege,
      final AngebotRepository angebote,
      final FirmaRepository firmen,
      final RechnungseinstellungenRepository einstellungen,
      final ZahlungserinnerungRepository erinnerungen,
      final Clock clock) {
    this.bestand = rechnungen;
    this.nachtraege = nachtraege;
    this.angebote = angebote;
    this.firmen = firmen;
    this.einstellungen = einstellungen;
    this.erinnerungen = erinnerungen;
    this.clock = clock;
  }

  /**
   * Die Rechnungen beider Arten, neueste zuerst, jede mit dem Namen ihrer Firma und ihrem
   * Bruttobetrag.
   *
   * @throws AngebotNichtGefunden wenn es das Angebot einer Rechnung nicht gibt
   * @throws FirmaNichtGefunden wenn es die Firma eines Angebots oder einer nachgetragenen Rechnung
   *     nicht gibt — beides waere ein Widerspruch im Bestand, denn weder Angebote noch Firmen
   *     werden geloescht
   */
  public List<Rechnungslistenzeile> rechnungen() {
    final List<Rechnung> alle = bestand.findAlle();
    final List<NachgetrageneRechnung> nachgetragene = nachtraege.findAlle();
    if (alle.isEmpty() && nachgetragene.isEmpty()) {
      return List.of();
    }
    final Map<Long, Angebot> jeAngebot =
        angebote.findAlle(Optional.empty()).stream()
            .collect(Collectors.toMap(Angebot::requireId, Function.identity()));
    final Set<Long> firmaIds =
        Stream.concat(
                alle.stream().map(rechnung -> angebotVon(jeAngebot, rechnung).firmaId()),
                nachgetragene.stream().map(NachgetrageneRechnung::firmaId))
            .collect(Collectors.toSet());
    final Map<Long, String> namen =
        firmen.findAllById(firmaIds).stream()
            .collect(Collectors.toMap(Firma::requireId, Firma::name));
    final Rechnungseinstellungen aktuelle = einstellungen.lies();
    final Map<Long, Rechnung> gegenstuecke = gegenstuecke(alle);
    final LocalDate heute = Geschaeftszone.heute(clock);
    final Map<Long, Instant> letzteErinnerungen = erinnerungen.letzteJeRechnung();
    return Stream.concat(
            alle.stream()
                .map(
                    rechnung -> {
                      final long firmaId = angebotVon(jeAngebot, rechnung).firmaId();
                      return Rechnungslistenzeile.vonRechnung(
                          rechnung,
                          firmaId,
                          nameVon(namen, firmaId),
                          rechnung.brutto(GeltenderSteuersatz.fuer(rechnung, aktuelle)),
                          gegenstuecke.get(rechnung.requireId()),
                          heute,
                          letzteErinnerungen.get(rechnung.requireId()));
                    }),
            nachgetragene.stream()
                .map(
                    rechnung ->
                        Rechnungslistenzeile.vonNachtrag(
                            rechnung, nameVon(namen, rechnung.firmaId()))))
        .sorted(Rechnungsreihenfolge.GEMISCHT_NEUESTE_ZUERST)
        .toList();
  }

  /*
   * Je Kennung die andere Seite ihres Stornos (Plan #514, E10): Der Verweis steht nur an der
   * Stornorechnung, und beide Seiten stehen in derselben Liste — die Gegenrichtung ergibt sich
   * daraus ohne weiteren Zug in den Bestand.
   */
  private static Map<Long, Rechnung> gegenstuecke(final List<Rechnung> alle) {
    final Map<Long, Rechnung> jeKennung =
        alle.stream().collect(Collectors.toMap(Rechnung::requireId, Function.identity()));
    final Map<Long, Rechnung> gegenstuecke = new HashMap<>();
    for (final Rechnung storno : alle) {
      Optional.ofNullable(storno.stornoZuId())
          .map(jeKennung::get)
          .ifPresent(
              ursprung -> {
                gegenstuecke.put(storno.requireId(), ursprung);
                gegenstuecke.put(ursprung.requireId(), storno);
              });
    }
    return gegenstuecke;
  }

  private static Angebot angebotVon(final Map<Long, Angebot> jeAngebot, final Rechnung rechnung) {
    final Angebot angebot = jeAngebot.get(rechnung.angebotId());
    if (angebot == null) {
      throw new AngebotNichtGefunden();
    }
    return angebot;
  }

  private static String nameVon(final Map<Long, String> namen, final long firmaId) {
    final String name = namen.get(firmaId);
    if (name == null) {
      throw new FirmaNichtGefunden();
    }
    return name;
  }
}
