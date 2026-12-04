package org.mwolff.fbcrm.rechnung.application;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.angebot.application.AngebotGeaendert;
import org.mwolff.fbcrm.angebot.application.AngebotNichtGefunden;
import org.mwolff.fbcrm.angebot.application.AngebotsanlageUseCase;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsanlage;
import org.mwolff.fbcrm.angebot.domain.Angebotsposition;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.common.Geldrechnung;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngaben;
import org.mwolff.fbcrm.eigeneangaben.domain.EigeneAngabenRepository;
import org.mwolff.fbcrm.firma.application.FirmaNichtGefunden;
import org.mwolff.fbcrm.firma.domain.Ansprechpartner;
import org.mwolff.fbcrm.firma.domain.AnsprechpartnerRepository;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.rechnung.application.RechnungDruckdaten.Druckposition;
import org.mwolff.fbcrm.rechnung.domain.AngebotseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Angebotsnummernkreis;
import org.mwolff.fbcrm.rechnung.domain.Briefbogen;
import org.mwolff.fbcrm.rechnung.domain.BriefbogenRepository;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierblatt;
import org.mwolff.fbcrm.rechnung.domain.Briefpapierspeicher;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Erzeugt zu einem Angebot ein Angebotsdokument als PDF-Anlage und vergibt dem Angebot beim ersten
 * Mal seine Nummer (fachliche Quelle #504, Kriterien 1 bis 8, 12, 13, 15, 19, 21; Plan #578, E1, E5
 * bis E7, E9 bis E12, E14).
 *
 * <p><b>Warum im Modul {@code rechnung}</b> (E1): Hier liegen Briefbogen, Satz, Drucker,
 * Nummernmuster und Steuersatz, und {@code rechnung} haengt ohnehin von {@code angebot} ab. Der
 * umgekehrte Weg waere ein Zyklus.
 *
 * <p><b>Eine Transaktion, in dieser Reihenfolge</b> (E6): Angebot mit Sperre lesen, den vorgelegten
 * Stand vergleichen, storniert und intern abweisen, ohne Position abweisen, den Umfang pruefen
 * (Kleinunternehmer-Betrieb, Land, Steuersatz — vor den Pflichtangaben, Kriterium 21; #556
 * Kriterium 16), die Pflichtangaben pruefen, dann die Nummer nehmen oder ziehen, gegen vergebene
 * Nummern pruefen, setzen, drucken, ablegen und zuletzt die Nummer schreiben. Alles, was abweist,
 * kostet so keine Nummer (Kriterien 7, 15, 21), und scheitert das Ablegen, rollt mit der
 * Transaktion auch der Zaehler zurueck.
 *
 * <p><b>Zwei gleichzeitige erste Erzeugungen desselben Angebots</b> reiht die Sperre auf der
 * Angebotszeile: Die zweite liest das Angebot erst, wenn die erste festgeschrieben hat, und findet
 * dann deren Nummer (Kriterium 5). Die Sperrfolge ist Angebot → Einstellungen der Angebotsnummer →
 * Angebotskreis; das Speichern dieser Einstellungen sperrt Einstellungen → Angebotskreis (Issue
 * #621), das Stellen einer Rechnung Rechnung → Rechnungskreis → Angebot, ein Kreis entsteht nicht.
 *
 * <p><b>Der Stand des Angebots bleibt</b> (E14, Kriterium 19): Die Nummer schreibt allein {@link
 * AngebotRepository#vergibNummer}, ohne Version, Zeitpunkt und Urheber zu beruehren; eine offene
 * Maske bleibt speicherbar. Wer darf, entscheidet die Zugangsregel (E15), nicht dieser Fall.
 */
@Service
@Transactional
/*
 * Ein Anwendungsfall, der Angebot, Firma, Ansprechpartner, eigene Angaben, beide Einstellungen,
 * den Kreis, Briefbogen, Briefpapier, Drucker und Anlagen zusammenbringt, kennt naturgemaess viele
 * Typen; jeder Schritt der Reihenfolge aus E6 braucht genau einen davon.
 */
@SuppressWarnings("PMD.CouplingBetweenObjects")
public class AngebotsdokumentUseCase {

  private static final String INLAND = "DE";

  private final AngebotRepository angebote;
  private final FirmaRepository firmen;
  private final AnsprechpartnerRepository ansprechpartner;
  private final EigeneAngabenRepository eigeneAngaben;
  private final RechnungseinstellungenRepository rechnungseinstellungen;
  private final AngebotseinstellungenRepository angebotseinstellungen;
  private final Angebotsnummernkreis nummernkreis;
  private final Belegdrucker drucker;
  private final BriefbogenRepository briefboegen;
  private final Briefpapierspeicher briefpapier;
  private final AngebotsanlageUseCase anlagen;
  private final Clock clock;

  /*
   * Zwoelf Abhaengigkeiten, eine je Schritt der Reihenfolge aus E6 — wie beim Stellen einer
   * Rechnung, das ebenso viele zusammenbringt.
   */
  @SuppressWarnings("PMD.ExcessiveParameterList")
  AngebotsdokumentUseCase(
      final AngebotRepository angebote,
      final FirmaRepository firmen,
      final AnsprechpartnerRepository ansprechpartner,
      final EigeneAngabenRepository eigeneAngaben,
      final RechnungseinstellungenRepository rechnungseinstellungen,
      final AngebotseinstellungenRepository angebotseinstellungen,
      final Angebotsnummernkreis nummernkreis,
      final Belegdrucker drucker,
      final BriefbogenRepository briefboegen,
      final Briefpapierspeicher briefpapier,
      final AngebotsanlageUseCase anlagen,
      final Clock clock) {
    this.angebote = angebote;
    this.firmen = firmen;
    this.ansprechpartner = ansprechpartner;
    this.eigeneAngaben = eigeneAngaben;
    this.rechnungseinstellungen = rechnungseinstellungen;
    this.angebotseinstellungen = angebotseinstellungen;
    this.nummernkreis = nummernkreis;
    this.drucker = drucker;
    this.briefboegen = briefboegen;
    this.briefpapier = briefpapier;
    this.anlagen = anlagen;
    this.clock = clock;
  }

  /**
   * Erzeugt das Angebotsdokument auf dem vorgelegten Stand.
   *
   * @param angebotId Kennung des Angebots
   * @param version der Stand, auf dem die Ansicht beruht ({@code If-Match})
   * @param konto das handelnde Konto
   * @return die neue Anlage und die Angebotsnummer
   * @throws AngebotNichtGefunden wenn es das Angebot nicht gibt
   * @throws AngebotGeaendert wenn das Angebot inzwischen einen anderen Stand hat
   * @throws AngebotsdokumentNichtMoeglich wenn das Angebot storniert oder intern ist
   * @throws AngebotOhnePosition wenn das Angebot keine Position traegt
   * @throws AngebotAusserhalbDesUmfangs wenn der Kleinunternehmer-Betrieb eingeschaltet ist, die
   *     Firma nicht in Deutschland sitzt oder der Steuersatz 0 % betraegt
   * @throws AngebotsangabenFehlen wenn eine Pflichtangabe fehlt
   * @throws AngebotsnummerSchonVergeben wenn die gezogene Nummer schon ein anderes Angebot traegt
   */
  public Angebotsdokument erzeuge(final long angebotId, final long version, final long konto) {
    final Angebot angebot =
        angebote.findByIdMitSperre(angebotId).orElseThrow(AngebotNichtGefunden::new);
    Bearbeitungskonflikt.pruefe(
        version,
        angebot.version(),
        () -> new AngebotGeaendert(angebot.geaendertVon(), konto, angebot.updatedAt()));
    pruefeZustand(angebot);
    final Firma firma = firmen.findById(angebot.firmaId()).orElseThrow(FirmaNichtGefunden::new);
    final Rechnungseinstellungen satz = rechnungseinstellungen.lies();
    pruefeUmfang(firma, satz);
    final EigeneAngaben eigene = eigeneAngaben.lies();
    Angebotspflichtangaben.pruefe(eigene, firma);

    final @Nullable String vorhanden = angebot.angebotsnummer();
    final String nummer = vorhanden == null ? gezogeneNummer() : vorhanden;
    final byte[] pdf = drucke(daten(angebot, firma, eigene, satz, nummer));
    final Angebotsanlage anlage =
        anlagen.ladeHoch(
            angebotId, Belegdateiname.angebot(nummer), new ByteArrayInputStream(pdf), pdf.length);
    if (vorhanden == null) {
      schreibeNummer(angebotId, nummer);
    }
    return new Angebotsdokument(anlage, nummer);
  }

  /* Storniert, intern und ohne Position — in dieser Reihenfolge (E6). */
  private static void pruefeZustand(final Angebot angebot) {
    if (angebot.storniert()) {
      throw new AngebotsdokumentNichtMoeglich(AngebotsdokumentNichtMoeglich.STORNIERT);
    }
    if (angebot.intern()) {
      throw new AngebotsdokumentNichtMoeglich(AngebotsdokumentNichtMoeglich.INTERN);
    }
    if (angebot.positionen().isEmpty()) {
      throw new AngebotOhnePosition();
    }
  }

  /*
   * Kriterium 21: nur fuer Kunden in Deutschland und mit einem Steuersatz ueber 0 % (E11). Davor
   * der Kleinunternehmer-Betrieb (#556 Kriterium 16, Plan #608, E12): Ist er eingeschaltet,
   * entsteht gar kein Angebotsdokument, gleich wo der Kunde sitzt und welcher Satz gespeichert ist.
   */
  private static void pruefeUmfang(final Firma firma, final Rechnungseinstellungen satz) {
    if (satz.kleinunternehmer()) {
      throw new AngebotAusserhalbDesUmfangs(AngebotAusserhalbDesUmfangs.KLEINUNTERNEHMER);
    }
    if (!INLAND.equals(firma.anschrift().land())) {
      throw new AngebotAusserhalbDesUmfangs(AngebotAusserhalbDesUmfangs.AUSLAND);
    }
    if (satz.steuersatz().signum() == 0) {
      throw new AngebotAusserhalbDesUmfangs(AngebotAusserhalbDesUmfangs.OHNE_STEUER);
    }
  }

  /*
   * Die naechste Nummer aus dem Kreis der Angebote. Das Jahr ist das des Tages der Vergabe in der
   * Geschaeftszone, nicht das Angebotsdatum (E5, Kriterium 16). Wurde der Zaehler von Hand auf
   * eine schon vergebene Nummer gesetzt, weist die Vorabpruefung ab, bevor gedruckt wird. Davor die
   * Sperre der Einstellungszeile (Issue #621): Solange diese Vergabe offen ist, wartet ein
   * Speichern der Einstellungen, statt den Zaehler auf die gerade gezogene Nummer zurueckzusetzen.
   */
  private String gezogeneNummer() {
    angebotseinstellungen.sperre();
    final Nummernmuster muster = angebotseinstellungen.lies().nummerMuster();
    final int jahr = Nummernvorgabe.laufendesJahr(clock);
    final String nummer =
        muster.rechnungsnummer(nummernkreis.ziehe(muster.zaehlerjahr(jahr)), jahr);
    if (angebote.nummerVergeben(nummer)) {
      throw new AngebotsnummerSchonVergeben(nummer);
    }
    return nummer;
  }

  /*
   * Zuletzt, nach dem Ablegen (E6, E7). Haelt der eindeutige Index dagegen — eine Nummer, die
   * zwischen Vorabpruefung und Schreiben vergeben wurde —, rollt die Transaktion alles zurueck.
   * Dass das Angebot schon eine Nummer traegt, kann hier nicht sein: Die Sperre aus dem ersten
   * Schritt haelt jede zweite Vergabe bis zum Ende dieser Transaktion an.
   */
  private void schreibeNummer(final long angebotId, final String nummer) {
    try {
      angebote.vergibNummer(angebotId, nummer);
    } catch (final DataIntegrityViolationException vergeben) {
      throw new AngebotsnummerSchonVergeben(nummer, vergeben);
    }
  }

  /*
   * Was auf dem Dokument steht (E9, E10): das Angebot, wie es zuletzt gespeichert wurde, mit den
   * eigenen Angaben und der Firma von jetzt und dem Steuersatz der Rechnungseinstellungen beim
   * Erzeugen. Netto ist die Summe des Angebots; Steuer und Brutto nach derselben Regel wie bei der
   * Rechnung.
   */
  private RechnungDruckdaten daten(
      final Angebot angebot,
      final Firma firma,
      final EigeneAngaben eigene,
      final Rechnungseinstellungen satz,
      final String nummer) {
    final BigDecimal netto = angebot.summe();
    final BigDecimal steuer = Geldrechnung.betrag(netto, satz.steuersatz().movePointLeft(2));
    return new RechnungDruckdaten(
        RechnungStellenUseCase.absenderAus(eigene),
        RechnungStellenUseCase.empfaengerAus(firma, ansprechpartnerVon(angebot)),
        nummer,
        angebot.angebotDatum(),
        null,
        zeilen(angebot.positionen()),
        netto,
        satz.steuersatz(),
        steuer,
        netto.add(steuer),
        satz.zahlungszielTage(),
        null,
        null,
        null,
        null,
        new Angebotskopf(
            angebot.gueltigBis(),
            Objects.requireNonNullElse(angebot.titel(), ""),
            angebot.beschreibung()));
  }

  /* Der Name des gewaehlten Ansprechpartners, wie ihn auch die Ansicht nennt (E9). */
  private @Nullable String ansprechpartnerVon(final Angebot angebot) {
    final @Nullable Long gewaehlt = angebot.ansprechpartnerId();
    if (gewaehlt == null) {
      return null;
    }
    return ansprechpartner.findById(gewaehlt).map(Ansprechpartner::anzeigename).orElse(null);
  }

  /* Jede Position in ihrer Reihenfolge, ohne Leistungsjahr, Monat und Abrechnungsart (E10). */
  private static List<Druckposition> zeilen(final List<Angebotsposition> positionen) {
    return positionen.stream()
        .map(
            position ->
                new Druckposition(
                    position.menge(),
                    position.einheit(),
                    position.bezeichnung(),
                    position.einzelpreis(),
                    position.betrag()))
        .toList();
  }

  /* Auf dem hinterlegten Briefpapier, sonst in der Gestaltung von fb.crm — wie die Rechnung. */
  private byte[] drucke(final RechnungDruckdaten daten) {
    final Briefbogen bogen = briefboegen.lies();
    final @Nullable Briefpapierblatt blatt = bogen.blatt();
    if (blatt == null) {
      return drucker.drucke(Rechnungslayout.setze(daten), null);
    }
    return drucker.drucke(
        Briefbogenlayout.setze(daten, bogen), briefpapier.lies(blatt.schluessel()));
  }
}
