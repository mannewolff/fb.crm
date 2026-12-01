package org.mwolff.fbcrm.firma.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.firma.application.VerlaufseintragMitNamen.GenannterAnsprechpartner;
import org.mwolff.fbcrm.firma.domain.Ansprechpartner;
import org.mwolff.fbcrm.firma.domain.AnsprechpartnerRepository;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.firma.domain.VerlaufRepository;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Anwendungsfaelle des Verlaufs an der Firma: lesen, schreiben, aendern und loeschen (Plan
 * #527; fachliche Quelle #500), nach dem Muster der Kommentare am Angebot.
 *
 * <p><b>Die Firma wird nur gefunden, nicht geprueft</b> (E12, Kriterium 12). Jeder Weg prueft
 * zuerst, dass es die Firma gibt — eine unbekannte Kennung im Pfad ist 404 und keine leere Liste.
 * Ob sie stillgelegt ist, spielt keine Rolle: Der Verlauf bleibt an einer stillgelegten Firma
 * bedienbar, anders als das Anlegen eines Angebots.
 *
 * <p><b>Firma und Ansprechpartner werden nur gelesen</b> (E5, Kriterium 11). Ein Eintrag hat seinen
 * eigenen Stand; ihn zu schreiben laesst die Versionen von Firma und Ansprechpartner stehen, und
 * wer die Firma gerade bearbeitet, wird dadurch nicht abgewiesen.
 *
 * <p><b>Was hier entschieden wird</b> und nicht in der Domaene (E14): Leerraum am Rand des Textes
 * faellt weg, und was danach leer ist, wird abgewiesen. Die Grenze von 2.000 Zeichen prueft die
 * Schnittstelle am eingereichten Text und die Tabelle am gespeicherten.
 *
 * <p><b>Die Wahl des Ansprechpartners</b> (E9, Kriterien 4 und 13): Eine neue Wahl muss zur Firma
 * gehoeren und aktiv sein, der bisher gespeicherte bleibt waehlbar, kein Ansprechpartner ist immer
 * erlaubt. Die Pruefung steht an einer Stelle mit dem bisherigen Wert als Angabe — beim Schreiben
 * gibt es keinen, das Aendern legt ihn vor.
 *
 * <p><b>Die Namen</b> (E6, E7, Kriterien 13 und 14). Der Verfasser ist beim Schreiben das Konto der
 * Sitzung; beim Lesen holt der Anwendungsfall die <b>aktuellen</b> Namen der Verfasser ueber {@link
 * AccountRepository#displayNamesByIds} und die der Ansprechpartner ueber {@link
 * AnsprechpartnerRepository#findByFirma} — aktive und stillgelegte, je ein Zugriff fuer die ganze
 * Liste. Sortiert wird hier und nicht im Bestand ({@link Verlaufsreihenfolge}, E13).
 *
 * <p><b>Aendern und Loeschen beruhen auf dem gelesenen Stand</b> (E4, E5, Kriterien 7, 8 und 10).
 * Der Eintrag traegt seine eigene Version. Bevor Text und Wahl geprueft werden, steht fest, dass es
 * den Eintrag an dieser Firma gibt — sonst {@link VerlaufseintragNichtGefunden}, auch fuer den
 * Eintrag einer anderen Firma —, dass er nicht geloescht ist — sonst {@link
 * VerlaufseintragGeloescht} mit Urheber und Zeitpunkt der Loeschung — und dass der vorgelegte Stand
 * der aktuelle ist — sonst {@link VerlaufseintragGeaendert}. Verfasser und {@code createdAt}
 * bleiben beim Aendern stehen. Geloescht wird mit Kennzeichen; die Liste laesst gekennzeichnete
 * Eintraege aus.
 *
 * <p>Der Zeitpunkt kommt aus der injizierten {@link Clock} (CLAUDE-java.md §6.2).
 */
/*
 * PMD.TooManyMethods: Die vier Wege lesen, schreiben, aendern und loeschen stehen wie bei den
 * Kommentaren am Angebot in einem Anwendungsfall, und jede private Methode ist eine Regel, die
 * mindestens zwei von ihnen teilen — Firma pruefen, Stand pruefen, Wahl pruefen, Namen holen, Text
 * bereinigen. Sie auf mehrere Klassen zu verteilen, risse die eine Wahlregel (E9) und die eine
 * Konfliktpruefung (E5) von den Wegen los, die sie tragen.
 */
@SuppressWarnings("PMD.TooManyMethods")
@Service
@Transactional
public class VerlaufUseCase {

  private final FirmaRepository firmen;
  private final VerlaufRepository verlauf;
  private final AnsprechpartnerRepository ansprechpartner;
  private final AccountRepository konten;
  private final Clock clock;

  VerlaufUseCase(
      final FirmaRepository firmen,
      final VerlaufRepository verlauf,
      final AnsprechpartnerRepository ansprechpartner,
      final AccountRepository konten,
      final Clock clock) {
    this.firmen = firmen;
    this.verlauf = verlauf;
    this.ansprechpartner = ansprechpartner;
    this.konten = konten;
    this.clock = clock;
  }

  /**
   * Der Verlauf der Firma, neuester zuerst (Kriterium 6), jeder Eintrag mit den aktuellen Namen von
   * Verfasser und Ansprechpartner.
   *
   * @param firmaId Kennung der Firma
   * @throws FirmaNichtGefunden wenn es die Firma nicht gibt
   */
  @Transactional(readOnly = true)
  public List<VerlaufseintragMitNamen> liste(final long firmaId) {
    pruefeFirma(firmaId);
    final List<Verlaufseintrag> sortiert =
        verlauf.findByFirma(firmaId).stream().sorted(Verlaufsreihenfolge.NEUESTE_ZUERST).toList();
    final Map<Long, String> namen =
        konten.displayNamesByIds(
            sortiert.stream().map(Verlaufseintrag::verfasserId).collect(Collectors.toSet()));
    final Map<Long, Ansprechpartner> personen =
        ansprechpartner.findByFirma(firmaId).stream()
            .collect(Collectors.toMap(Ansprechpartner::requireId, Function.identity()));
    return sortiert.stream()
        .map(eintrag -> mitNamen(eintrag, namen, genannt(eintrag, personen)))
        .toList();
  }

  /**
   * Schreibt einen Eintrag in den Verlauf der Firma (Kriterien 2 bis 5) — auch an einer
   * stillgelegten Firma (Kriterium 12).
   *
   * @param firmaId Kennung der Firma
   * @param text der eingereichte Text; Leerraum am Rand faellt weg
   * @param ansprechpartnerId Kennung des genannten Ansprechpartners, oder {@code null}
   * @param konto Kennung des angemeldeten Kontos — aus der Sitzung, nicht aus dem Rumpf
   * @throws FirmaNichtGefunden wenn es die Firma nicht gibt
   * @throws IllegalArgumentException wenn vom Text nur Leerraum uebrig bleibt
   * @throws VerlaufAnsprechpartnerNichtWaehlbar wenn der genannte Ansprechpartner unbekannt ist, zu
   *     einer anderen Firma gehoert oder stillgelegt ist
   */
  public VerlaufseintragMitNamen schreibe(
      final long firmaId,
      final String text,
      final @Nullable Long ansprechpartnerId,
      final long konto) {
    pruefeFirma(firmaId);
    final String sauberer = bereinigt(text);
    final @Nullable Ansprechpartner person = waehlbar(firmaId, ansprechpartnerId, null);
    final Instant jetzt = clock.instant();
    final Verlaufseintrag gespeichert =
        verlauf.save(
            new Verlaufseintrag(null, firmaId, konto, ansprechpartnerId, sauberer, jetzt, jetzt));
    return mitNamen(
        gespeichert,
        konten.displayNamesByIds(Set.of(gespeichert.verfasserId())),
        person == null ? null : genannt(person));
  }

  /**
   * Aendert Text und genannten Ansprechpartner eines Eintrags (Kriterium 7) — auch an einer
   * stillgelegten Firma (Kriterium 12). Verfasser und Zeitpunkt der Anlage bleiben.
   *
   * @param firmaId Kennung der Firma
   * @param eintragId Kennung des Eintrags
   * @param version der vorgelegte Stand aus {@code If-Match}
   * @param text der neue Text; Leerraum am Rand faellt weg
   * @param ansprechpartnerId Kennung des genannten Ansprechpartners, oder {@code null} ohne Angabe
   * @param konto Kennung des handelnden Kontos — aus der Sitzung, nicht aus dem Rumpf
   * @throws FirmaNichtGefunden wenn es die Firma nicht gibt
   * @throws VerlaufseintragNichtGefunden wenn es den Eintrag an dieser Firma nicht gibt
   * @throws VerlaufseintragGeloescht wenn der Eintrag inzwischen geloescht ist
   * @throws VerlaufseintragGeaendert wenn der Eintrag inzwischen einen anderen Stand hat
   * @throws IllegalArgumentException wenn vom Text nur Leerraum uebrig bleibt
   * @throws VerlaufAnsprechpartnerNichtWaehlbar wenn der genannte Ansprechpartner unbekannt ist, zu
   *     einer anderen Firma gehoert oder als neue Wahl stillgelegt ist
   */
  public VerlaufseintragMitNamen aendere(
      final long firmaId,
      final long eintragId,
      final long version,
      final String text,
      final @Nullable Long ansprechpartnerId,
      final long konto) {
    final Verlaufseintrag vorhandener = offen(firmaId, eintragId, version, konto);
    final String sauberer = bereinigt(text);
    final @Nullable Ansprechpartner person =
        waehlbar(firmaId, ansprechpartnerId, vorhandener.ansprechpartnerId());
    final Verlaufseintrag gespeichert =
        verlauf.save(
            vorhandener.geaendert(sauberer, ansprechpartnerId, clock.instant()).durch(konto));
    return mitNamen(
        gespeichert,
        konten.displayNamesByIds(Set.of(gespeichert.verfasserId())),
        person == null ? null : genannt(person));
  }

  /**
   * Loescht den Eintrag mit Kennzeichen (Kriterium 8, E4): Die Zeile bleibt mit Zeitpunkt und Konto
   * der Loeschung und faellt aus der Liste — auch an einer stillgelegten Firma (Kriterium 12).
   *
   * @param firmaId Kennung der Firma
   * @param eintragId Kennung des Eintrags
   * @param version der vorgelegte Stand aus {@code If-Match}
   * @param konto Kennung des handelnden Kontos — aus der Sitzung, nicht aus dem Rumpf
   * @throws FirmaNichtGefunden wenn es die Firma nicht gibt
   * @throws VerlaufseintragNichtGefunden wenn es den Eintrag an dieser Firma nicht gibt
   * @throws VerlaufseintragGeloescht wenn der Eintrag inzwischen geloescht ist
   * @throws VerlaufseintragGeaendert wenn der Eintrag inzwischen einen anderen Stand hat
   */
  public void loesche(
      final long firmaId, final long eintragId, final long version, final long konto) {
    verlauf.save(offen(firmaId, eintragId, version, konto).geloescht(konto, clock.instant()));
  }

  private void pruefeFirma(final long firmaId) {
    if (firmen.findById(firmaId).isEmpty()) {
      throw new FirmaNichtGefunden();
    }
  }

  /*
   * Der Eintrag, auf dem ein Aendern oder Loeschen beruhen darf: an dieser Firma vorhanden, nicht
   * geloescht und auf dem vorgelegten Stand. Das Kennzeichen geht dem Stand vor — wer einen
   * geloeschten Eintrag bearbeitet, soll von der Loeschung erfahren und nicht von einem Stand, den
   * es nicht mehr gibt.
   */
  private Verlaufseintrag offen(
      final long firmaId, final long eintragId, final long version, final long konto) {
    pruefeFirma(firmaId);
    final Verlaufseintrag vorhandener =
        verlauf.findById(eintragId).orElseThrow(VerlaufseintragNichtGefunden::new);
    if (vorhandener.firmaId() != firmaId) {
      throw new VerlaufseintragNichtGefunden();
    }
    final Instant geloeschtAm = vorhandener.geloeschtAm();
    if (geloeschtAm != null) {
      throw new VerlaufseintragGeloescht(vorhandener.geloeschtVon(), konto, geloeschtAm);
    }
    Bearbeitungskonflikt.pruefe(
        version,
        vorhandener.version(),
        () ->
            new VerlaufseintragGeaendert(
                vorhandener.geaendertVon(), konto, vorhandener.updatedAt()));
    return vorhandener;
  }

  /*
   * Die eine Wahlregel fuer Schreiben und Aendern (E9). Liefert den gewaehlten Ansprechpartner,
   * damit die Antwort seinen Namen ohne zweiten Zugriff nennt, oder null ohne Wahl. Dieselbe
   * Abweisung fuer alle drei Faelle: unbekannt, fremde Firma, als neue Wahl stillgelegt.
   */
  private @Nullable Ansprechpartner waehlbar(
      final long firmaId, final @Nullable Long gewaehlt, final @Nullable Long bisher) {
    if (gewaehlt == null) {
      return null;
    }
    final Ansprechpartner person =
        ansprechpartner.findById(gewaehlt).orElseThrow(VerlaufAnsprechpartnerNichtWaehlbar::new);
    final boolean unveraendert = gewaehlt.equals(bisher);
    if (person.firmaId() != firmaId || !(person.aktiv() || unveraendert)) {
      throw new VerlaufAnsprechpartnerNichtWaehlbar();
    }
    return person;
  }

  /*
   * Ein Ansprechpartner, den ein Eintrag nennt, aber die Firma nicht kennt, kann es nicht geben:
   * Der zusammengesetzte Fremdschluessel haelt ihn an dieser Firma fest (E3), und Ansprechpartner
   * werden nicht geloescht. Fehlt er doch, ist das ein Bruch dieser Zusage und kein Eintrag ohne
   * Ansprechpartner.
   */
  private static @Nullable GenannterAnsprechpartner genannt(
      final Verlaufseintrag eintrag, final Map<Long, Ansprechpartner> personen) {
    final Long id = eintrag.ansprechpartnerId();
    if (id == null) {
      return null;
    }
    return genannt(Objects.requireNonNull(personen.get(id), "Ansprechpartner ohne Zeile: " + id));
  }

  private static GenannterAnsprechpartner genannt(final Ansprechpartner person) {
    return new GenannterAnsprechpartner(person.requireId(), person.anzeigename(), person.aktiv());
  }

  /*
   * Ein Verfasser ohne Konto kann es nicht geben: Der Fremdschluessel auf account haelt jede
   * Kennung fest, und Konten werden nicht geloescht (E6). Fehlt der Name doch, ist das ein Bruch
   * dieser Zusage und kein Fall fuer einen Platzhalter.
   */
  private static VerlaufseintragMitNamen mitNamen(
      final Verlaufseintrag eintrag,
      final Map<Long, String> namen,
      final @Nullable GenannterAnsprechpartner person) {
    return new VerlaufseintragMitNamen(
        eintrag,
        Objects.requireNonNull(
            namen.get(eintrag.verfasserId()), "Verfasser ohne Konto: " + eintrag.verfasserId()),
        person);
  }

  private static String bereinigt(final String text) {
    final String sauberer = text.strip();
    if (sauberer.isEmpty()) {
      throw new IllegalArgumentException("Einen Eintrag ohne Text gibt es nicht.");
    }
    return sauberer;
  }
}
