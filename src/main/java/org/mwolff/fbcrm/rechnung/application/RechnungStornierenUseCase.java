package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.common.Laenderliste;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngabenRepository;
import org.mwolff.fbcrm.rechnung.domain.Abrechnungsstand;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Briefbogen;
import org.mwolff.fbcrm.rechnung.domain.BriefbogenRepository;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierblatt;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierspeicher;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.Nummernkreis;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Das Storno einer gestellten Rechnung: Stornorechnung mit eigener Nummer und Dokument, Ursprung
 * auf „Storniert", Angebot fortgeschrieben (Plan #514, E4, E5, E6, E9, E13; #509).
 *
 * <p>Wie das Stellen ({@link RechnungStellenUseCase}) ein nicht umkehrbarer Schritt <b>in einer
 * Transaktion</b>, und die Reihenfolge ist die von E4:
 *
 * <ol>
 *   <li><b>Der Ursprung wird mit Sperre gelesen</b> und sein Stand geprueft ({@link
 *       Rechnungsvergleich}): Wer auf einem alten Stand storniert — etwa weil eine Kollegin die
 *       Rechnung inzwischen bezahlt markiert hat —, bekommt {@link RechnungGeaendert} mit Urheber
 *       und Zeit (#509, Kriterium 21). Danach ist nur {@code GESTELLT} erlaubt.
 *   <li><b>Das Angebot wird mit Sperre gelesen</b>, ohne Versionspruefung: Geschuetzt ist allein
 *       die Rechnung; fuer Mengen und Status gilt das Angebot, wie es im Augenblick des Stornos
 *       ist.
 *   <li><b>Absender und Empfaenger entstehen aus den Kopien des Ursprungs</b> (E5, E6, E13), und
 *       eine faellige E-Rechnung — stets, wenn der Ursprung einen Grund traegt, ohne Mehrwertsteuer
 *       gestellt zu sein (Plan #544, E11) — prueft ihre Pflichtangaben — alles vor dem Zug aus dem
 *       Nummernkreis, damit eine Abweisung keine Nummer kostet.
 *   <li><b>Erst dann die Nummer</b>, im Zaehlerjahr des heutigen Datums nach deutscher Zeit, gegen
 *       beide Bestaende geprueft wie beim Stellen.
 *   <li><b>Erst die Stornorechnung, dann ihr Dokument, dann der Ursprung</b>: Es gibt keine
 *       Stornorechnung ohne Dokument und keinen stornierten Ursprung ohne Stornorechnung (#509,
 *       Kriterium 4). Ein abgelegtes Objekt ohne Rechnung nach einem spaeteren Fehler bleibt eine
 *       Waise wie beim Stellen.
 *   <li><b>Zum Schluss das Angebot</b> (E9): Steht es auf „Abgerechnet" und ist nach dem Storno
 *       wieder etwas offen, geht es auf „Erledigt", mit dem handelnden Konto als Urheber.
 * </ol>
 *
 * <p>Scheitert ein Schritt, rollt die Transaktion alles zurueck, auch die Nummer im Zaehler.
 */
@Service
@Transactional
/*
 * PMD.CouplingBetweenObjects: Wie beim Stellen kommen hier alle Angaben eines Belegs zusammen —
 * die beiden Kopien, die eigenen Angaben von heute, Nummernkreis, Druck samt Briefbogen und Ablage
 * und das Angebot. Die Reihenfolge nach E4 gehoert an eine Stelle; sie zu verteilen, verschoebe die
 * Kopplung, ohne sie zu loesen.
 */
@SuppressWarnings("PMD.CouplingBetweenObjects")
public class RechnungStornierenUseCase {

  /** Das Laenderkuerzel des einzigen Landes, in dem fb.crm E-Rechnungen stellt. */
  private static final String INLAND = "DE";

  private final RechnungRepository rechnungen;
  private final AngebotRepository angebote;
  private final EigeneAngabenRepository eigeneAngaben;
  private final RechnungseinstellungenRepository einstellungen;
  private final Nummernkreis nummernkreis;
  private final Rechnungsnummern rechnungsnummern;
  private final Belegdrucker drucker;
  private final ERechnungsschreiber schreiber;
  private final DokumentSpeicher dokumente;
  private final BriefbogenRepository briefboegen;
  private final Briefpapierspeicher briefpapier;
  private final Clock clock;

  /*
   * PMD.ExcessiveParameterList: Zwoelf Mitspieler, aus demselben Grund wie beim Stellen: der
   * Bestand der Rechnungen und das Angebot, die eigenen Angaben von heute fuer fehlende
   * Pflichtangaben (E5), Einstellungen, Nummernkreis und Rechnungsnummern fuer die Nummer, Drucker,
   * Schreiber der E-Rechnung und Speicher fuer das Dokument, Briefbogen und Briefpapier fuer dessen
   * Untergrund und die Uhr. Die Firma fehlt gegenueber dem Stellen: Der Empfaenger ist die Kopie des
   * Ursprungs (E13).
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  RechnungStornierenUseCase(
      final RechnungRepository rechnungen,
      final AngebotRepository angebote,
      final EigeneAngabenRepository eigeneAngaben,
      final RechnungseinstellungenRepository einstellungen,
      final Nummernkreis nummernkreis,
      final Rechnungsnummern rechnungsnummern,
      final Belegdrucker drucker,
      final ERechnungsschreiber schreiber,
      final DokumentSpeicher dokumente,
      final BriefbogenRepository briefboegen,
      final Briefpapierspeicher briefpapier,
      final Clock clock) {
    this.rechnungen = rechnungen;
    this.angebote = angebote;
    this.eigeneAngaben = eigeneAngaben;
    this.einstellungen = einstellungen;
    this.nummernkreis = nummernkreis;
    this.rechnungsnummern = rechnungsnummern;
    this.drucker = drucker;
    this.schreiber = schreiber;
    this.dokumente = dokumente;
    this.briefboegen = briefboegen;
    this.briefpapier = briefpapier;
    this.clock = clock;
  }

  /**
   * Storniert die gestellte Rechnung und liefert sie als storniert.
   *
   * @param rechnungId Kennung der Rechnung, die storniert wird
   * @param grund der freiwillige Grund des Stornos, oder {@code null}
   * @param version der vorgelegte Stand der Rechnung aus {@code If-Match}
   * @param konto Kennung des handelnden Kontos
   * @return der Ursprung im Zustand {@code STORNIERT}
   * @throws RechnungNichtGefunden wenn es die Rechnung nicht gibt
   * @throws RechnungGeloescht wenn die Rechnung inzwischen geloescht ist
   * @throws RechnungGeaendert wenn die Rechnung inzwischen einen anderen Stand hat als den
   *     vorgelegten
   * @throws RechnungszustandPasstNicht wenn die Rechnung nicht im Zustand „Gestellt" ist
   * @throws AngebotNichtGefunden wenn es das Angebot der Rechnung nicht gibt
   * @throws PflichtangabenFehlen wenn eine E-Rechnung faellig ist und eine Pflichtangabe weder in
   *     der Kopie noch in den heutigen eigenen Angaben steht
   * @throws RechnungsnummerSchonVergeben wenn die gezogene Nummer schon eine Rechnung traegt
   */
  public Rechnung storniere(
      final long rechnungId, final @Nullable String grund, final long version, final long konto) {
    final Rechnung ursprung =
        rechnungen.findByIdMitSperre(rechnungId).orElseThrow(RechnungNichtGefunden::new);
    Rechnungsvergleich.pruefe(ursprung, version, konto);
    if (ursprung.zustand() != Rechnungszustand.GESTELLT) {
      throw new RechnungszustandPasstNicht();
    }
    final Angebot angebot =
        angebote.findByIdMitSperre(ursprung.angebotId()).orElseThrow(AngebotNichtGefunden::new);

    final Belegempfaenger empfaenger = empfaengerAus(Objects.requireNonNull(ursprung.empfaenger()));
    final boolean eRechnung = eRechnungFaellig(empfaenger, ursprung);
    final Steuerbefreiung steuergrund = ursprung.steuerbefreiung();
    final Belegabsender absender =
        Stornoabsender.aus(
            Objects.requireNonNull(ursprung.absender()),
            eigeneAngaben.lies(),
            eRechnung,
            steuergrund);
    if (eRechnung) {
      Belegpflichtangaben.pruefe(absender, steuergrund);
    }

    final Instant jetzt = clock.instant();
    final LocalDate heute = LocalDate.ofInstant(jetzt, Geschaeftszone.ZONE);
    final Rechnung storno =
        schreibeStornorechnung(ursprung, heute, empfaenger, absender, jetzt, konto);
    rechnungen.save(storno.mitDokument(legeDokument(storno, ursprung, eRechnung)));
    final Rechnung storniert = rechnungen.save(ursprung.storniert(grund, jetzt).durch(konto));
    oeffneAngebotWiederWennEtwasOffenIst(angebot, ursprung.requireId(), jetzt, konto);
    return storniert;
  }

  /*
   * E6: Ein fehlendes Kuerzel (vor V39) entsteht aus dem festgeschriebenen Laendernamen nach der
   * Regel aus #460, Kriterium 10; leer oder nicht zuordenbar gilt als Deutschland. Es steht nur in
   * der Kopie der Stornorechnung, der Ursprung bleibt unveraendert.
   */
  private static Belegempfaenger empfaengerAus(final Belegempfaenger kopie) {
    if (kopie.landKuerzel() != null) {
      return kopie;
    }
    return new Belegempfaenger(
        kopie.firma(),
        kopie.anschrift(),
        kopie.ansprechpartner(),
        Laenderliste.kuerzel(kopie.anschrift().land(), Laenderliste.alle()));
  }

  /*
   * Plan #544, E11 (vorher E6 aus Plan #514): Eine E-Rechnung, wenn der Ursprung einen Grund traegt,
   * ohne Mehrwertsteuer gestellt zu sein — gleich in welches Land und trotz des Satzes 0,00 —, sonst
   * genau im Inland und mit einem festgeschriebenen Steuersatz ueber 0 %. Eine aeltere Rechnung
   * ohne Grund ins Ausland oder mit 0 % bleibt beim gewoehnlichen PDF (#542, Kriterium 10).
   */
  private static boolean eRechnungFaellig(
      final Belegempfaenger empfaenger, final Rechnung ursprung) {
    if (ursprung.steuerbefreiung() != null) {
      return true;
    }
    final BigDecimal satz = Objects.requireNonNull(ursprung.steuersatz());
    return INLAND.equals(empfaenger.landKuerzel()) && satz.signum() > 0;
  }

  /*
   * Wie beim Stellen: Nummer ziehen, gegen beide Bestaende pruefen und sofort schreiben, damit eine
   * Verletzung von UNIQUE hier als 409 auffaellt und nicht erst beim Commit. Das Zaehlerjahr ist
   * das Jahr des heutigen Datums — die Stornorechnung traegt das Datum von heute (#509, Kriterium
   * 3).
   */
  private Rechnung schreibeStornorechnung(
      final Rechnung ursprung,
      final LocalDate heute,
      final Belegempfaenger empfaenger,
      final Belegabsender absender,
      final Instant jetzt,
      final long konto) {
    final Nummernmuster muster = einstellungen.lies().nummerMuster();
    final int jahr = heute.getYear();
    final String nummer =
        muster.rechnungsnummer(nummernkreis.ziehe(muster.zaehlerjahr(jahr)), jahr);
    if (rechnungsnummern.vergeben(nummer)) {
      throw new RechnungsnummerSchonVergeben(nummer);
    }
    try {
      return rechnungen.saveAndFlush(
          Rechnung.stornorechnungZu(ursprung, nummer, heute, empfaenger, absender, jetzt)
              .durch(konto));
    } catch (final DataIntegrityViolationException vergeben) {
      throw new RechnungsnummerSchonVergeben(nummer, vergeben);
    }
  }

  /*
   * Das Dokument der Stornorechnung mit dem Bezug auf den Ursprung (Plan #514, E8), auf dem heute
   * hinterlegten Briefbogen wie beim Stellen. Ohne faellige E-Rechnung ein gewoehnliches PDF.
   */
  private String legeDokument(
      final Rechnung storno, final Rechnung ursprung, final boolean eRechnung) {
    final RechnungDruckdaten daten = Rechnungsbeleg.druckdaten(storno, ursprung);
    final Briefbogen bogen = briefboegen.lies();
    final Briefpapierblatt blatt = bogen.blatt();
    final List<Druckelement> elemente =
        blatt == null ? Rechnungslayout.setze(daten) : Briefbogenlayout.setze(daten, bogen);
    final byte @Nullable [] untergrund =
        blatt == null ? null : briefpapier.lies(blatt.schluessel());
    final byte[] pdf =
        eRechnung
            ? drucker.druckeERechnung(
                elemente,
                untergrund,
                schreiber.cii(Rechnungsbeleg.erechnungsdaten(storno, ursprung)))
            : drucker.drucke(elemente, untergrund);
    return dokumente.lege(storno.requireId(), pdf);
  }

  /*
   * E9: Gerechnet wird wie beim Sprung auf „Abgerechnet" allein mit gestellten Rechnungen; welche
   * davon Mengen belegen, entscheidet der Abrechnungsstand selbst. Der Ursprung zaehlt nicht mehr,
   * auch wenn der Bestand ihn noch auf dem Stand vor dem Storno liefert. Am stornierten Angebot
   * steht die Statuskette still; ein Angebot, das nicht auf „Abgerechnet" steht, bleibt, wie es
   * ist, und wird nicht geschrieben.
   */
  private void oeffneAngebotWiederWennEtwasOffenIst(
      final Angebot angebot, final long ursprungId, final Instant jetzt, final long konto) {
    if (angebot.storniert()) {
      return;
    }
    final List<Rechnung> gestellte =
        rechnungen.findByAngebot(angebot.requireId()).stream()
            .filter(rechnung -> rechnung.zustand().istGestellt())
            .filter(rechnung -> !Objects.equals(rechnung.id(), ursprungId))
            .toList();
    if (!Abrechnungsstand.fuer(angebot.positionen(), gestellte).etwasOffen()) {
      return;
    }
    final Angebot danach = angebot.wiederOffen(jetzt);
    if (danach.status() != angebot.status()) {
      angebote.save(danach.durch(konto));
    }
  }

  /**
   * Der Absender der Stornorechnung nach E5: die Kopie des Ursprungs, ergaenzt um das Noetigste aus
   * den heutigen eigenen Angaben.
   */
  static final class Stornoabsender {

    private Stornoabsender() {}

    /**
     * Baut den Absender.
     *
     * <p>Traegt die Kopie die Bank nur als Freitext und keine IBAN, kommen IBAN, BIC und
     * Kontoinhaber aus den heutigen eigenen Angaben, und der Freitext entfaellt — sofern heute eine
     * IBAN hinterlegt ist. Ist eine E-Rechnung faellig, kommt jede Pflichtangabe, die der Kopie
     * dann noch fehlt, einzeln aus den heutigen eigenen Angaben; ob danach noch eine fehlt, prueft
     * {@link Belegpflichtangaben#pruefe(Belegabsender, Steuerbefreiung)}. Beim Grund
     * „Geschaeftskunde im EU-Ausland" zaehlt dazu die eigene USt-IdNr., auch wenn die Kopie eine
     * Steuernummer traegt (Plan #544, E9).
     *
     * @param kopie die Kopie des Ursprungs
     * @param heute die eigenen Angaben, wie sie jetzt gelten
     * @param eRechnung ob die Stornorechnung eine E-Rechnung wird
     * @param grund der Grund des Ursprungs, ohne Mehrwertsteuer zu stellen, oder {@code null}
     */
    static Belegabsender aus(
        final Belegabsender kopie,
        final EigeneAngaben heute,
        final boolean eRechnung,
        final @Nullable Steuerbefreiung grund) {
      final Belegabsender mitBank = mitHeutigerBank(kopie, heute);
      return eRechnung
          ? mitPflichtangaben(mitBank, heute, grund == Steuerbefreiung.GESCHAEFTSKUNDE_EU)
          : mitBank;
    }

    private static Belegabsender mitHeutigerBank(
        final Belegabsender kopie, final EigeneAngaben heute) {
      if (!fehlt(kopie.iban()) || fehlt(kopie.bankverbindung()) || fehlt(heute.iban())) {
        return kopie;
      }
      return new Belegabsender(
          kopie.name(),
          kopie.berufsbezeichnung(),
          kopie.anschrift(),
          kopie.email(),
          kopie.telefon(),
          kopie.steuernummer(),
          kopie.umsatzsteuerId(),
          null,
          kopie.webadresse(),
          heute.iban(),
          heute.bic(),
          heute.kontoinhaber());
    }

    private static Belegabsender mitPflichtangaben(
        final Belegabsender kopie, final EigeneAngaben heute, final boolean umsatzsteuerIdPflicht) {
      final Anschrift alt = kopie.anschrift();
      final Anschrift neu = heute.anschrift();
      final boolean ohneSteuerangabe = fehlt(kopie.steuernummer()) && fehlt(kopie.umsatzsteuerId());
      return new Belegabsender(
          fehlt(kopie.name())
              ? Objects.requireNonNullElse(heute.name(), kopie.name())
              : kopie.name(),
          kopie.berufsbezeichnung(),
          new Anschrift(
              oder(alt.strasse(), neu.strasse()),
              oder(alt.plz(), neu.plz()),
              oder(alt.ort(), neu.ort()),
              alt.land()),
          kopie.email(),
          kopie.telefon(),
          ohneSteuerangabe ? heute.steuernummer() : kopie.steuernummer(),
          ohneSteuerangabe || umsatzsteuerIdPflicht
              ? oder(kopie.umsatzsteuerId(), heute.umsatzsteuerId())
              : kopie.umsatzsteuerId(),
          kopie.bankverbindung(),
          kopie.webadresse(),
          oder(kopie.iban(), heute.iban()),
          kopie.bic(),
          oder(kopie.kontoinhaber(), heute.kontoinhaber()));
    }

    /* Die Angabe der Kopie, oder die von heute, wenn sie in der Kopie fehlt. */
    private static @Nullable String oder(
        final @Nullable String kopie, final @Nullable String heute) {
      return fehlt(kopie) ? heute : kopie;
    }

    private static boolean fehlt(final @Nullable String wert) {
      return wert == null || wert.isBlank();
    }
  }
}
