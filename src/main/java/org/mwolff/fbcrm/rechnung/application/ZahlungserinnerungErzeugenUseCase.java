package org.mwolff.fbcrm.rechnung.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngabenRepository;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Briefbogen;
import org.mwolff.fbcrm.rechnung.domain.BriefbogenRepository;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierblatt;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierspeicher;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.Faelligkeit;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;
import org.mwolff.fbcrm.rechnung.domain.ZahlungserinnerungRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Das Erzeugen einer Zahlungserinnerung zu einer ueberfaelligen Rechnung (Plan #597, E2, E3, E6 bis
 * E9, E14; #511, Kriterien 1, 3 bis 10, 15 und 16).
 *
 * <p>Ein Schritt <b>in einer Transaktion</b>, und die Reihenfolge ist die von E3:
 *
 * <ol>
 *   <li><b>Die Rechnung wird mit Sperre gelesen.</b> Die Sperre reiht das Erzeugen hinter ein
 *       gleichzeitiges Stornieren, das dieselbe Zeile sperrt; das UPDATE von „Als bezahlt
 *       markieren" wartet an ihr, und ein schon geschriebener Wechsel faellt ueber den Stand auf.
 *   <li><b>Der Schluessel der Anfrage wird gesucht</b> (E2): Liegt zu ihm schon eine Erinnerung an
 *       dieser Rechnung, war das ein wiederholter Klick, und sie kommt unveraendert zurueck — ohne
 *       zweiten Druck und ohne zweite Zeile. Liegt sie an einer anderen Rechnung, ist das ein
 *       Widerspruch ({@link AnfrageGehoertZuAndererRechnung}).
 *   <li><b>Der Stand wird geprueft</b> ({@link Rechnungsvergleich}): geloescht oder auf einem
 *       anderen Stand als dem vorgelegten, mit Urheber und Zeit (#411; Kriterium 15).
 *   <li><b>Die Rechnung muss ueberfaellig sein</b>: offen und faellig vor heute nach deutscher
 *       Zeit, sonst {@link RechnungNichtUeberfaellig}.
 *   <li><b>Die eigenen Angaben werden geprueft</b> (E8) — und <b>erst danach</b> entsteht aus ihnen
 *       der Absender (E7), der einen Namen verlangt.
 *   <li><b>Drucken, ablegen, die Zeile schreiben</b>: auf dem Briefbogen von heute (E6), als
 *       gewoehnliches PDF.
 * </ol>
 *
 * <p><b>Die Rechnung wird nicht geschrieben</b> (Kriterium 10): kein neuer Stand, kein anderer
 * Zustand. Scheitert Druck oder Ablage, rollt die Transaktion zurueck, und es entsteht keine Zeile
 * (Kriterium 16); ein abgelegtes Objekt ohne Zeile nach einem spaeten Fehler bleibt eine harmlose
 * Waise wie beim Stellen.
 */
@Service
@Transactional
/*
 * PMD.CouplingBetweenObjects: Wie beim Stellen und beim Storno kommen hier alle Angaben eines
 * Belegs zusammen — die Rechnung mit Faelligkeit und Stand, die Erinnerungen und ihr Schluessel,
 * die eigenen Angaben von heute, Druck samt Briefbogen und Ablage. Die Reihenfolge nach E3 gehoert
 * an eine Stelle; sie zu verteilen, verschoebe die Kopplung, ohne sie zu loesen.
 */
@SuppressWarnings("PMD.CouplingBetweenObjects")
public class ZahlungserinnerungErzeugenUseCase {

  private final RechnungRepository rechnungen;
  private final ZahlungserinnerungRepository erinnerungen;
  private final EigeneAngabenRepository eigeneAngaben;
  private final Belegdrucker drucker;
  private final DokumentSpeicher dokumente;
  private final BriefbogenRepository briefboegen;
  private final Briefpapierspeicher briefpapier;
  private final Clock clock;

  ZahlungserinnerungErzeugenUseCase(
      final RechnungRepository rechnungen,
      final ZahlungserinnerungRepository erinnerungen,
      final EigeneAngabenRepository eigeneAngaben,
      final Belegdrucker drucker,
      final DokumentSpeicher dokumente,
      final BriefbogenRepository briefboegen,
      final Briefpapierspeicher briefpapier,
      final Clock clock) {
    this.rechnungen = rechnungen;
    this.erinnerungen = erinnerungen;
    this.eigeneAngaben = eigeneAngaben;
    this.drucker = drucker;
    this.dokumente = dokumente;
    this.briefboegen = briefboegen;
    this.briefpapier = briefpapier;
    this.clock = clock;
  }

  /**
   * Erzeugt eine Zahlungserinnerung zur Rechnung, oder liefert die schon erzeugte, wenn dieselbe
   * Anfrage wiederholt ankommt.
   *
   * @param rechnungId Kennung der Rechnung
   * @param version der vorgelegte Stand der Rechnung aus {@code If-Match}
   * @param anfrageId der Schluessel der Anfrage aus {@code Idempotency-Key} (E2)
   * @param konto Kennung des handelnden Kontos
   * @return die abgelegte Erinnerung und ob sie aus einer frueheren Anfrage stammt
   * @throws RechnungNichtGefunden wenn es die Rechnung nicht gibt
   * @throws AnfrageGehoertZuAndererRechnung wenn der Schluessel schon zu einer Erinnerung einer
   *     anderen Rechnung gehoert
   * @throws RechnungGeloescht wenn die Rechnung inzwischen geloescht ist
   * @throws RechnungGeaendert wenn die Rechnung inzwischen einen anderen Stand hat als den
   *     vorgelegten
   * @throws RechnungNichtUeberfaellig wenn die Rechnung heute nicht ueberfaellig ist
   * @throws ErinnerungsangabenFehlen wenn in den eigenen Angaben Name, Anschrift oder
   *     Bankverbindung fehlen
   */
  public Erzeugt erzeuge(
      final long rechnungId, final long version, final UUID anfrageId, final long konto) {
    final Rechnung rechnung =
        rechnungen.findByIdMitSperre(rechnungId).orElseThrow(RechnungNichtGefunden::new);
    final Optional<Zahlungserinnerung> frueher = erinnerungen.findeZuAnfrage(anfrageId);
    if (frueher.isPresent()) {
      return wiederholt(frueher.get(), rechnung, rechnungId);
    }
    Rechnungsvergleich.pruefe(rechnung, version, konto);

    // Einmal abgelesen: Der Zeitpunkt der Zeile und der Tag auf dem Dokument passen zusammen.
    final Instant jetzt = clock.instant();
    final LocalDate heute = LocalDate.ofInstant(jetzt, Geschaeftszone.ZONE);
    final Faelligkeit faelligkeit = ueberfaellige(rechnung, heute);

    final EigeneAngaben angaben = eigeneAngaben.lies();
    Belegpflichtangaben.pruefeFuerErinnerung(angaben);
    final Belegabsender absender = HeutigerAbsender.aus(angaben);

    final byte[] pdf = drucke(druckdaten(rechnung, absender, faelligkeit, heute));
    final String schluessel = dokumente.lege(rechnungId, pdf);
    return Erzeugt.von(
        erinnerungen.lege(
            new Zahlungserinnerung(null, rechnungId, jetzt, konto, schluessel, anfrageId)),
        false,
        rechnung);
  }

  /* E2: derselbe Schluessel an derselben Rechnung ist die Wiederholung, an einer anderen nicht. */
  private static Erzeugt wiederholt(
      final Zahlungserinnerung frueher, final Rechnung rechnung, final long rechnungId) {
    if (frueher.rechnungId() != rechnungId) {
      throw new AnfrageGehoertZuAndererRechnung();
    }
    return Erzeugt.von(frueher, true, rechnung);
  }

  /*
   * Ueberfaellig ist nur eine Rechnung mit Faelligkeit, die offen ist und vor heute faellig war.
   * Entwurf und Stornorechnung tragen keine Faelligkeit (Plan #587, E9).
   */
  private static Faelligkeit ueberfaellige(final Rechnung rechnung, final LocalDate heute) {
    final @Nullable Faelligkeit faelligkeit = Faelligkeit.von(rechnung);
    if (faelligkeit == null || !faelligkeit.ueberfaellig(rechnung.zustand(), heute)) {
      throw new RechnungNichtUeberfaellig();
    }
    return faelligkeit;
  }

  /*
   * E7, E9: Absender von heute, Empfaenger aus der Kopie der Rechnung, Bruttobetrag mit dem
   * festgeschriebenen Steuersatz. Nummer, Steuersatz und Empfaenger stehen an jeder offenen
   * Rechnung fest — sie ist gestellt.
   */
  private static RechnungDruckdaten druckdaten(
      final Rechnung rechnung,
      final Belegabsender absender,
      final Faelligkeit faelligkeit,
      final LocalDate heute) {
    return RechnungDruckdaten.zahlungserinnerung(
        absender,
        Objects.requireNonNull(rechnung.empfaenger()),
        heute,
        Erinnerungsbezug.von(
            Objects.requireNonNull(rechnung.nummer()),
            rechnung.rechnungDatum(),
            faelligkeit.am(),
            rechnung.brutto(Objects.requireNonNull(rechnung.steuersatz())),
            heute));
  }

  /* E6: auf dem hinterlegten Briefpapier, sonst in der Gestaltung von fb.crm — wie die Rechnung. */
  private byte[] drucke(final RechnungDruckdaten daten) {
    final Briefbogen bogen = briefboegen.lies();
    final @Nullable Briefpapierblatt blatt = bogen.blatt();
    if (blatt == null) {
      return drucker.drucke(Rechnungslayout.setze(daten), null);
    }
    return drucker.drucke(
        Briefbogenlayout.setze(daten, bogen), briefpapier.lies(blatt.schluessel()));
  }

  /**
   * Das Ergebnis des Erzeugens.
   *
   * @param erinnerung die abgelegte Erinnerung
   * @param wiederholt {@code true}, wenn sie schon unter demselben Schluessel abgelegt war und
   *     nicht neu entstanden ist (E2)
   * @param dateiname der Name, unter dem ihr Dokument hinausgeht (E4)
   */
  public record Erzeugt(Zahlungserinnerung erinnerung, boolean wiederholt, String dateiname) {

    /* An einer Rechnung mit Erinnerung steht die Nummer fest — sie ist gestellt. */
    private static Erzeugt von(
        final Zahlungserinnerung erinnerung, final boolean wiederholt, final Rechnung rechnung) {
      return new Erzeugt(
          erinnerung,
          wiederholt,
          Zahlungserinnerungsdokument.dateiname(
              Objects.requireNonNull(rechnung.nummer()), erinnerung.datum()));
    }
  }
}
