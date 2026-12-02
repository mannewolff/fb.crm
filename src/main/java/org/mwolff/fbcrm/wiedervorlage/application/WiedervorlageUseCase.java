package org.mwolff.fbcrm.wiedervorlage.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;
import org.mwolff.fbcrm.wiedervorlage.domain.WiedervorlageRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Anwendungsfaelle der Wiedervorlage an Angebot und Firma: lesen, setzen, aendern und erledigen
 * (Plan #568; fachliche Quelle #502), nach dem Muster des Verlaufs an der Firma.
 *
 * <p><b>Der Traeger wird nur gefunden, nicht geprueft</b> (E14, Kriterien 1 und 12). Jeder Weg
 * prueft zuerst, dass es das Angebot oder die Firma gibt — sonst {@link TraegerNichtGefunden}. Ob
 * das Angebot storniert oder intern ist, ob die Firma stillgelegt ist, spielt keine Rolle.
 *
 * <p><b>Angebot und Firma werden nur gelesen</b> (Kriterium 15). Die Wiedervorlage hat ihren
 * eigenen Stand; sie zu schreiben laesst die Version des Traegers stehen und sperrt seine Zeile
 * nicht, und wer den Traeger gerade bearbeitet, wird dadurch nicht abgewiesen.
 *
 * <p><b>Setzen nimmt keine Version</b> (E4, E5, Kriterien 4, 13 und 14). Steht am Traeger eine
 * nicht erledigte Wiedervorlage, wird abgewiesen ({@link WiedervorlageInzwischenGesetzt} mit deren
 * Urheber und Zeitpunkt), statt sie zu ersetzen. Eine erledigte Zeile wird weiterverwendet: der
 * Vermerk faellt weg, die Version zaehlt weiter. Legen zwei Sitzungen zugleich die erste an, haelt
 * {@code UNIQUE} die zweite auf; die Verletzung faengt dieser Anwendungsfall wie {@code
 * RechnungStellenUseCase.schreibeFest}, weil nur er das handelnde Konto kennt.
 *
 * <p><b>Aendern und Erledigen beruhen auf dem gelesenen Stand</b> (E5, E6, Kriterium 13). Bevor
 * Datum und Notiz zaehlen, steht fest, dass es am Traeger eine Wiedervorlage gibt — sonst {@link
 * KeineWiedervorlage} —, dass sie nicht erledigt ist — sonst {@link WiedervorlageErledigt} mit Name
 * und Zeitpunkt des Erledigens — und dass der vorgelegte Stand der aktuelle ist — sonst {@link
 * WiedervorlageGeaendert}. Erst danach greift die Notizregel des Fachobjekts.
 *
 * <p><b>Der Name</b> (E10, Kriterien 4 und 16): Wer setzt oder aendert, steht als Konto der Sitzung
 * an der Zeile; den aktuellen Namen holt der Anwendungsfall beim Lesen ueber {@link
 * AccountRepository#displayNamesByIds}.
 *
 * <p><b>Die faelligen Wiedervorlagen</b> (E8, E9, E15, Kriterien 6 bis 8): alle nicht erledigten
 * bis zu einem Stichtag, den die Oberflaeche als Kalendertag der Person schickt, aus Angeboten und
 * Firmen gemeinsam, in der {@link Wiedervorlagenreihenfolge}. Die Namen der Angebote, Firmen und
 * Konten entstehen in je einem Zug, gleich wie viele Zeilen faellig sind.
 *
 * <p>Der Zeitpunkt kommt aus der injizierten {@link Clock} (CLAUDE-java.md §6.2).
 */
@Service
@Transactional
public class WiedervorlageUseCase {

  private final AngebotRepository angebote;
  private final FirmaRepository firmen;
  private final WiedervorlageRepository wiedervorlagen;
  private final AccountRepository konten;
  private final Clock clock;

  WiedervorlageUseCase(
      final AngebotRepository angebote,
      final FirmaRepository firmen,
      final WiedervorlageRepository wiedervorlagen,
      final AccountRepository konten,
      final Clock clock) {
    this.angebote = angebote;
    this.firmen = firmen;
    this.wiedervorlagen = wiedervorlagen;
    this.konten = konten;
    this.clock = clock;
  }

  /**
   * Die Wiedervorlage am Traeger mit dem aktuellen Namen der Person, die sie zuletzt gespeichert
   * hat — oder leer, wenn es keine gibt oder sie erledigt ist (Kriterien 1 und 14).
   *
   * @param traeger Angebot oder Firma
   * @throws TraegerNichtGefunden wenn es den Traeger nicht gibt
   */
  @Transactional(readOnly = true)
  public Optional<WiedervorlageMitNamen> lesen(final Traeger traeger) {
    pruefeTraeger(traeger);
    return wiedervorlagen
        .findByTraeger(traeger)
        .filter(wiedervorlage -> !wiedervorlage.istErledigt())
        .map(this::mitNamen);
  }

  /**
   * Setzt eine Wiedervorlage an einem Traeger ohne offene Wiedervorlage (Kriterien 1, 4 und 14) —
   * auch am stornierten Angebot, an der stillgelegten Firma und am internen Projekt (Kriterium 12).
   *
   * @param traeger Angebot oder Firma
   * @param datum der Tag, an dem sie faellig wird
   * @param notiz die Notiz wie eingegeben, oder {@code null}
   * @param konto Kennung des handelnden Kontos — aus der Sitzung, nicht aus dem Rumpf
   * @throws TraegerNichtGefunden wenn es den Traeger nicht gibt
   * @throws WiedervorlageInzwischenGesetzt wenn am Traeger schon eine nicht erledigte steht oder
   *     eine andere Sitzung sie zugleich angelegt hat
   * @throws NotizMehrzeilig wenn die Notiz einen Zeilenumbruch enthaelt
   */
  public WiedervorlageMitNamen setzen(
      final Traeger traeger,
      final LocalDate datum,
      final @Nullable String notiz,
      final long konto) {
    pruefeTraeger(traeger);
    final Instant jetzt = clock.instant();
    final Wiedervorlage neue =
        wiedervorlagen
            .findByTraeger(traeger)
            .map(vorhandene -> weiterverwendet(vorhandene, datum, notiz, konto, jetzt))
            .orElseGet(() -> Wiedervorlage.neu(traeger, datum, notiz, konto, jetzt));
    final Wiedervorlage gespeichert;
    try {
      gespeichert = wiedervorlagen.save(neue);
    } catch (final DataIntegrityViolationException inzwischenAngelegt) {
      throw new WiedervorlageInzwischenGesetzt(konto, inzwischenAngelegt);
    }
    return mitNamen(gespeichert);
  }

  /**
   * Aendert Datum und Notiz der Wiedervorlage (Kriterium 4) — auch am stornierten Angebot und an
   * der stillgelegten Firma (Kriterium 12). Die Person, die zuletzt gespeichert hat, ist danach das
   * handelnde Konto.
   *
   * @param traeger Angebot oder Firma
   * @param version der vorgelegte Stand aus {@code If-Match}
   * @param datum der neue Tag
   * @param notiz die neue Notiz wie eingegeben, oder {@code null}
   * @param konto Kennung des handelnden Kontos — aus der Sitzung, nicht aus dem Rumpf
   * @throws TraegerNichtGefunden wenn es den Traeger nicht gibt
   * @throws KeineWiedervorlage wenn es am Traeger nie eine Wiedervorlage gab
   * @throws WiedervorlageErledigt wenn sie inzwischen erledigt ist
   * @throws WiedervorlageGeaendert wenn sie inzwischen einen anderen Stand hat
   * @throws NotizMehrzeilig wenn die Notiz einen Zeilenumbruch enthaelt
   */
  public WiedervorlageMitNamen aendern(
      final Traeger traeger,
      final long version,
      final LocalDate datum,
      final @Nullable String notiz,
      final long konto) {
    final Wiedervorlage offene = offen(traeger, version, konto);
    return mitNamen(wiedervorlagen.save(offene.geaendert(datum, notiz, konto, clock.instant())));
  }

  /**
   * Erledigt die Wiedervorlage mit Vermerk (Kriterien 5 und 14) — auch am stornierten Angebot und
   * an der stillgelegten Firma (Kriterium 12).
   *
   * @param traeger Angebot oder Firma
   * @param version der vorgelegte Stand aus {@code If-Match}
   * @param konto Kennung des handelnden Kontos — aus der Sitzung, nicht aus dem Rumpf
   * @throws TraegerNichtGefunden wenn es den Traeger nicht gibt
   * @throws KeineWiedervorlage wenn es am Traeger nie eine Wiedervorlage gab
   * @throws WiedervorlageErledigt wenn sie inzwischen erledigt ist
   * @throws WiedervorlageGeaendert wenn sie inzwischen einen anderen Stand hat
   */
  public void erledigen(final Traeger traeger, final long version, final long konto) {
    wiedervorlagen.save(offen(traeger, version, konto).erledigt(konto, clock.instant()));
  }

  /**
   * Alle nicht erledigten Wiedervorlagen mit Datum bis einschliesslich {@code bis}, die aelteste
   * zuerst, jede mit dem aktuellen Namen der Person, die sie zuletzt gespeichert hat, und der
   * Benennung ihres Traegers (Kriterien 6, 7, 8 und 16).
   *
   * <p>Ob das Angebot storniert oder die Firma stillgelegt ist, spielt keine Rolle (Kriterium 12).
   * Ein internes Angebot traegt keinen Firmennamen, und seine Firma wird nicht erfragt.
   *
   * @param bis der Kalendertag der Person — der letzte Tag, der noch faellig ist (E8)
   */
  @Transactional(readOnly = true)
  public List<FaelligeWiedervorlage> faellige(final LocalDate bis) {
    final List<Wiedervorlage> zeilen = wiedervorlagen.findFaelligBis(bis);
    if (zeilen.isEmpty()) {
      return List.of();
    }
    final List<Angebot> angebotsliste = angebote.findAllById(Faelligenliste.angebote(zeilen));
    return Faelligenliste.benannt(
        zeilen,
        angebotsliste,
        firmen.findAllById(Faelligenliste.firmen(zeilen, angebotsliste)),
        konten.displayNamesByIds(Faelligenliste.konten(zeilen)));
  }

  /*
   * Nur die Existenz zaehlt (E14). Der switch nennt beide Traeger, damit ein dritter hier eine
   * Entscheidung verlangt. findById und nicht findByIdMitSperre: Die Zeile des Traegers bleibt
   * ungesperrt (Kriterium 15).
   */
  private void pruefeTraeger(final Traeger traeger) {
    final boolean gibtEs =
        switch (traeger) {
          case Traeger.Angebot angebot -> angebote.findById(angebot.id()).isPresent();
          case Traeger.Firma firma -> firmen.findById(firma.id()).isPresent();
        };
    if (!gibtEs) {
      throw new TraegerNichtGefunden();
    }
  }

  /*
   * Eine erledigte Zeile wird neu gesetzt (E4); eine offene bleibt stehen, und das Setzen wird mit
   * ihrem Urheber und Zeitpunkt abgewiesen (E5).
   */
  private static Wiedervorlage weiterverwendet(
      final Wiedervorlage vorhandene,
      final LocalDate datum,
      final @Nullable String notiz,
      final long konto,
      final Instant jetzt) {
    if (!vorhandene.istErledigt()) {
      throw new WiedervorlageInzwischenGesetzt(
          vorhandene.geaendertVon(), konto, vorhandene.updatedAt());
    }
    return vorhandene.gesetzt(datum, notiz, konto, jetzt);
  }

  /*
   * Die Wiedervorlage, auf der ein Aendern oder Erledigen beruhen darf: vorhanden, nicht erledigt
   * und auf dem vorgelegten Stand. Der Vermerk geht dem Stand vor (E6) — wer an einer erledigten
   * arbeitet, soll davon erfahren und nicht von einer Version, die es nicht mehr gibt.
   */
  private Wiedervorlage offen(final Traeger traeger, final long version, final long konto) {
    pruefeTraeger(traeger);
    final Wiedervorlage vorhandene =
        wiedervorlagen.findByTraeger(traeger).orElseThrow(KeineWiedervorlage::new);
    final Instant erledigtAm = vorhandene.erledigtAm();
    if (erledigtAm != null) {
      throw new WiedervorlageErledigt(vorhandene.erledigtVon(), konto, erledigtAm);
    }
    Bearbeitungskonflikt.pruefe(
        version,
        vorhandene.version(),
        () -> new WiedervorlageGeaendert(vorhandene.geaendertVon(), konto, vorhandene.updatedAt()));
    return vorhandene;
  }

  /*
   * Ein Konto ohne Zeile kann es nicht geben: Der Fremdschluessel auf account haelt geaendert_von
   * fest, und Konten werden nicht geloescht (E10). Fehlt der Name doch, ist das ein Bruch dieser
   * Zusage und kein Fall fuer einen Platzhalter.
   */
  private WiedervorlageMitNamen mitNamen(final Wiedervorlage wiedervorlage) {
    final long konto = wiedervorlage.geaendertVon();
    return new WiedervorlageMitNamen(
        wiedervorlage,
        Objects.requireNonNull(
            konten.displayNamesByIds(Set.of(konto)).get(konto), "Konto ohne Namen: " + konto));
  }
}
