package org.mwolff.fbcrm.rechnung.web;

import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.Angebotsposition;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.common.Abrechnungsmodus;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.rechnung.application.Abrechnungszeile;
import org.mwolff.fbcrm.rechnung.application.Rechnungsansicht;
import org.mwolff.fbcrm.rechnung.application.Rechnungsdokument;
import org.mwolff.fbcrm.rechnung.application.Stornoangaben;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Faelligkeit;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungsposition;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

/**
 * Die Angebote, Rechnungen und Ansichten, gegen die die Controller dieses Pakets laufen.
 *
 * <p>An einer Stelle, weil drei Testklassen dieselben brauchen: ein bestelltes Angebot ueber 160
 * Stunden zu 100,00 € und Rechnungen darauf. Dieselben Zahlen wie im Ziel von #160.
 */
final class Webdoppel {

  /** Die Firma, an die das Angebot geht. */
  static final long FIRMA = 5L;

  /** Der Name dieser Firma. */
  static final String FIRMENNAME = "Adler AG";

  /** Das Angebot, das abgerechnet wird. */
  static final long ANGEBOT = 11L;

  /** Der Titel dieses Angebots. */
  static final String TITEL = "Website-Relaunch";

  /** Die Kennung der Angebotsposition: 160 Stunden zu 100,00 €. */
  static final long BERATUNG_ID = 101L;

  /** Die Kennung der Rechnung, um die es in den Tests geht. */
  static final long RECHNUNG = 7L;

  /**
   * Die Bytes, die als Dokument einer gestellten Rechnung hinausgehen.
   *
   * <p>Kein echtes PDF: Der Controller deutet den Inhalt nicht, er traegt ihn nur. Die Signatur
   * steht da, damit erkennbar bleibt, was gemeint ist.
   */
  static final byte[] PDF = "%PDF-1.7 Beleg".getBytes(StandardCharsets.US_ASCII);

  static final LocalDate ANGEBOTSDATUM = LocalDate.of(2026, 9, 20);
  static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 9, 30);
  static final Instant ANGELEGT = Instant.parse("2026-09-20T08:00:00Z");
  static final String ZEITRAUM = "September 2026";
  static final BigDecimal STUNDENSATZ = new BigDecimal("100.00");
  static final BigDecimal STEUERSATZ = new BigDecimal("19.00");

  static final Angebotsposition BERATUNG =
      new Angebotsposition(
          Long.valueOf(BERATUNG_ID),
          "Beratung",
          Abrechnungsmodus.AUFWAND,
          new BigDecimal("160.00"),
          Einheit.STUNDE,
          STUNDENSATZ,
          Year.of(2026),
          null);

  /** Die Kopie des Empfaengers an einer gestellten Rechnung — die Firma hiess damals anders. */
  static final Belegempfaenger EMPFAENGER_KOPIE =
      new Belegempfaenger(
          "Adler Aktiengesellschaft",
          new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Deutschland"),
          null,
          "DE");

  /** Die Kopie der eigenen Angaben an einer gestellten Rechnung. */
  static final Belegabsender ABSENDER_KOPIE =
      new Belegabsender(
          "Manfred Wolff",
          "Softwarearchitekt",
          new Anschrift("Am Deich 2", "28199", "Bremen", "DE"),
          "post@example.org",
          "0421 123456",
          "75/123/45678",
          "DE123456789",
          null,
          "https://example.org",
          "DE02120300000000202051",
          "BYLADEM1001",
          "Manfred Wolff");

  private Webdoppel() {}

  /**
   * Das Dokument einer gestellten Rechnung, wie der Anwendungsfall es liefert.
   *
   * @param nummer die Rechnungsnummer, aus der der Dateiname entsteht
   */
  static Rechnungsdokument dokument(final String nummer) {
    return new Rechnungsdokument(nummer, false, PDF.length, new ByteArrayInputStream(PDF.clone()));
  }

  /** Das bestellte Angebot mit seiner einen Position. */
  static Angebot angebot() {
    return angebot(TITEL);
  }

  /**
   * Dasselbe Angebot mit frei gewaehltem Titel.
   *
   * @param titel der Titel, oder {@code null} fuer das Angebot von vor #316
   */
  static Angebot angebot(final @Nullable String titel) {
    return new Angebot(
        Long.valueOf(ANGEBOT),
        FIRMA,
        null,
        false,
        Angebotsstatus.BESTELLT,
        false,
        null,
        ANGEBOTSDATUM,
        titel,
        "Neugestaltung der Website",
        List.of(BERATUNG),
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  /** Ein Rechnungsentwurf ueber die angegebene Menge Beratung. */
  static Rechnung entwurf(final String menge) {
    return new Rechnung(
        Long.valueOf(RECHNUNG),
        ANGEBOT,
        Rechnungszustand.ENTWURF,
        RECHNUNGSDATUM,
        ZEITRAUM,
        List.of(beratung(menge)),
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  /** Eine gestellte Rechnung mit ihrer Nummer und ihrem festgeschriebenen Satz. */
  static Rechnung gestellt(final long id, final String nummer, final String menge) {
    return new Rechnung(
        Long.valueOf(id),
        ANGEBOT,
        Rechnungszustand.GESTELLT,
        RECHNUNGSDATUM,
        ZEITRAUM,
        List.of(beratung(menge)),
        nummer,
        new BigDecimal("7.00"),
        Integer.valueOf(10),
        ANGELEGT,
        null,
        null,
        null,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  /** Dieselbe Rechnung, bezahlt — weiterhin gestellt, nur mit anderem Ausgang (Issue #253). */
  static Rechnung bezahlt(final String nummer, final String menge) {
    return gestelltMitKopien(nummer, menge)
        .mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), ANGELEGT);
  }

  /** Dieselbe gestellte Rechnung, festgeschrieben mit den Kopien von Empfaenger und Absender. */
  static Rechnung gestelltMitKopien(final String nummer, final String menge) {
    return entwurf(menge)
        .gestellt(nummer, new BigDecimal("7.00"), 14, EMPFAENGER_KOPIE, ABSENDER_KOPIE, ANGELEGT);
  }

  /** Der Kunde in Oesterreich mit seiner USt-IdNr. (Plan #544, E5). */
  static final Belegempfaenger EMPFAENGER_IN_OESTERREICH =
      new Belegempfaenger(
          "Adler GmbH",
          new Anschrift("Ringstrasse 1", "1010", "Wien", "Österreich"),
          null,
          "AT",
          "ATU12345678");

  /** Ein Entwurf, der ohne Mehrwertsteuer gestellt werden soll (Plan #544, E1). */
  static Rechnung entwurfOhneMehrwertsteuer(final Steuerbefreiung grund, final String menge) {
    final Rechnung entwurf = entwurf(menge);
    return entwurf.geaendert(
        entwurf.rechnungDatum(),
        entwurf.leistungszeitraum(),
        entwurf.positionen(),
        grund,
        ANGELEGT);
  }

  /** Eine Rechnung, gestellt mit Grund an den Kunden in Oesterreich (Plan #544, E2, E4). */
  static Rechnung gestelltOhneMehrwertsteuer(
      final Steuerbefreiung grund, final String nummer, final String menge) {
    return entwurfOhneMehrwertsteuer(grund, menge)
        .gestellt(nummer, STEUERSATZ, 14, EMPFAENGER_IN_OESTERREICH, ABSENDER_KOPIE, ANGELEGT);
  }

  /*
   * Derselbe Satz, den GeltenderSteuersatz liefert: der festgeschriebene, im Entwurf im
   * Kleinunternehmer-Betrieb oder mit Grund 0, sonst der der Einstellungen. Die Regel selbst ist
   * package-private in der Anwendungsschicht.
   */
  private static BigDecimal geltenderSatz(final Rechnung rechnung, final boolean kleinunternehmer) {
    final @Nullable BigDecimal eigener = rechnung.steuersatz();
    if (eigener != null) {
      return eigener;
    }
    return kleinunternehmer || rechnung.steuerbefreiung() != null ? BigDecimal.ZERO : STEUERSATZ;
  }

  /** Der Grund des Stornos aus dem Szenario „Eine Rechnung an den falschen Kunden" (#509). */
  static final String STORNOGRUND = "falscher Empfänger";

  /** Das Datum der Stornorechnung. */
  static final LocalDate STORNODATUM = LocalDate.of(2026, 10, 15);

  /**
   * Eine gestellte Rechnung ueber die angegebene Menge Beratung, storniert mit {@link #STORNOGRUND}
   * (Plan #514, E10).
   */
  static Rechnung storniert(final String nummer, final String menge) {
    return gestelltMitKopien(nummer, menge).storniert(STORNOGRUND, ANGELEGT);
  }

  /**
   * Die gespeicherte Stornorechnung zu einem Ursprung, mit Kennung (Plan #514, E1).
   *
   * @param id Kennung der Stornorechnung
   * @param ursprung die stornierte Rechnung
   * @param nummer die Nummer der Stornorechnung
   */
  static Rechnung stornorechnung(final long id, final Rechnung ursprung, final String nummer) {
    final Rechnung neu =
        Rechnung.stornorechnungZu(
            ursprung, nummer, STORNODATUM, EMPFAENGER_KOPIE, ABSENDER_KOPIE, ANGELEGT);
    return new Rechnung(
        Long.valueOf(id),
        neu.angebotId(),
        neu.zustand(),
        neu.rechnungDatum(),
        neu.leistungszeitraum(),
        neu.positionen(),
        neu.nummer(),
        neu.steuersatz(),
        neu.zahlungszielTage(),
        neu.gestelltAm(),
        neu.pdfSchluessel(),
        neu.empfaenger(),
        neu.absender(),
        neu.createdAt(),
        neu.updatedAt(),
        neu.version(),
        neu.geaendertVon(),
        neu.geloeschtAm(),
        neu.geloeschtVon(),
        neu.stornoZuId(),
        neu.stornoGrund(),
        neu.steuerbefreiung(),
        neu.steuerhinweis(),
        null);
  }

  /**
   * Dieselbe Rechnung auf einem anderen Stand (Plan #415, E2) — so, wie der Bestand sie nach dem
   * Schreiben liefert.
   *
   * @param rechnung die Rechnung, deren Angaben bleiben
   * @param version der Stand, den die Zeile traegt
   */
  static Rechnung aufStand(final Rechnung rechnung, final long version) {
    return new Rechnung(
        rechnung.id(),
        rechnung.angebotId(),
        rechnung.zustand(),
        rechnung.rechnungDatum(),
        rechnung.leistungszeitraum(),
        rechnung.positionen(),
        rechnung.nummer(),
        rechnung.steuersatz(),
        rechnung.zahlungszielTage(),
        rechnung.gestelltAm(),
        rechnung.pdfSchluessel(),
        rechnung.empfaenger(),
        rechnung.absender(),
        rechnung.createdAt(),
        rechnung.updatedAt(),
        version,
        rechnung.geaendertVon());
  }

  /** Eine Rechnungsposition zur Beratung ueber die angegebene Menge. */
  static Rechnungsposition beratung(final String menge) {
    return new Rechnungsposition(
        BERATUNG_ID, "Beratung", new BigDecimal(menge), Einheit.STUNDE, STUNDENSATZ);
  }

  /**
   * Die Wandler eines Controllers im Betrieb, fuer {@code MockMvcBuilders.standaloneSetup}: Wie
   * Spring Boot geht ein Datum als {@code JJJJ-MM-TT} hinaus und nicht als Zahlenliste (Plan #587,
   * E3). Bytes, Text und Ressource stehen davor, damit ein PDF und eine Fehlermeldung ihren Weg
   * behalten.
   */
  static HttpMessageConverter<?>[] wandlerWieImBetrieb() {
    return new HttpMessageConverter<?>[] {
      new ByteArrayHttpMessageConverter(),
      new StringHttpMessageConverter(),
      new ResourceHttpMessageConverter(),
      new MappingJackson2HttpMessageConverter(
          Jackson2ObjectMapperBuilder.json()
              .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
              .build())
    };
  }

  /**
   * Die Ansicht zu einer Rechnung: eine Zeile zur Beratung, abgerechnet ohne diese Rechnung.
   *
   * @param rechnung die Rechnung
   * @param abgerechnet die Menge aus allen anderen Rechnungen dieses Angebots
   */
  static Rechnungsansicht ansicht(final Rechnung rechnung, final String abgerechnet) {
    return ansicht(rechnung, abgerechnet, TITEL);
  }

  /**
   * Dieselbe Ansicht mit frei gewaehltem Titel des Angebots.
   *
   * @param rechnung die Rechnung
   * @param abgerechnet die Menge aus allen anderen Rechnungen dieses Angebots
   * @param titel der Titel des Angebots, oder {@code null} fuer das Angebot von vor #316
   */
  static Rechnungsansicht ansicht(
      final Rechnung rechnung, final String abgerechnet, final @Nullable String titel) {
    return ansicht(rechnung, abgerechnet, titel, Stornoangaben.KEINE);
  }

  /**
   * Dieselbe Ansicht mit den Angaben zum Storno (Plan #514, E10, E11).
   *
   * @param rechnung die Rechnung
   * @param storno Grund und Verweise des Stornos
   */
  static Rechnungsansicht ansicht(final Rechnung rechnung, final Stornoangaben storno) {
    return ansicht(rechnung, "0", TITEL, storno, false);
  }

  /**
   * Dieselbe Ansicht mit eingeschaltetem Kleinunternehmer in den Einstellungen (Plan #608, E5).
   *
   * @param rechnung die Rechnung
   */
  static Rechnungsansicht ansichtImKleinunternehmerBetrieb(final Rechnung rechnung) {
    return ansicht(rechnung, "0", TITEL, Stornoangaben.KEINE, true);
  }

  /**
   * Dieselbe Ansicht einer gestellten Rechnung, ueberfaellig seit einer Zahl von Tagen (Plan #587,
   * E3).
   *
   * @param rechnung die gestellte Rechnung
   * @param tage seit wie vielen Tagen sie ueberfaellig ist
   */
  static Rechnungsansicht ansichtUeberfaellig(final Rechnung rechnung, final long tage) {
    final Rechnungsansicht ansicht = ansicht(rechnung, "0");
    return new Rechnungsansicht(
        ansicht.rechnung(),
        ansicht.firmaId(),
        ansicht.firmaName(),
        ansicht.angebotTitel(),
        ansicht.steuersatz(),
        ansicht.einstellungssatz(),
        ansicht.kleinunternehmer(),
        ansicht.zeilen(),
        ansicht.storno(),
        ansicht.faelligAm(),
        true,
        Long.valueOf(tage));
  }

  private static Rechnungsansicht ansicht(
      final Rechnung rechnung,
      final String abgerechnet,
      final @Nullable String titel,
      final Stornoangaben storno) {
    return ansicht(rechnung, abgerechnet, titel, storno, false);
  }

  private static Rechnungsansicht ansicht(
      final Rechnung rechnung,
      final String abgerechnet,
      final @Nullable String titel,
      final Stornoangaben storno,
      final boolean kleinunternehmer) {
    final BigDecimal fremd = new BigDecimal(abgerechnet);
    final BigDecimal jetzt = rechnung.positionen().getFirst().menge();
    final BigDecimal offen = BigDecimal.ZERO.max(BERATUNG.menge().subtract(fremd));
    return new Rechnungsansicht(
        rechnung,
        FIRMA,
        rechnung.empfaenger() == null ? FIRMENNAME : rechnung.empfaenger().firma(),
        titel,
        geltenderSatz(rechnung, kleinunternehmer),
        STEUERSATZ,
        kleinunternehmer,
        List.of(
            new Abrechnungszeile(
                BERATUNG,
                "Beratung",
                STUNDENSATZ,
                fremd,
                offen,
                BigDecimal.ZERO.max(fremd.add(jetzt).subtract(BERATUNG.menge())),
                jetzt)),
        storno,
        faelligAm(rechnung),
        false,
        null);
  }

  /* Wie der Anwendungsfall: die Faelligkeit der Rechnung, heute nicht ueberfaellig. */
  private static @Nullable LocalDate faelligAm(final Rechnung rechnung) {
    final @Nullable Faelligkeit faelligkeit = Faelligkeit.von(rechnung);
    return faelligkeit == null ? null : faelligkeit.am();
  }
}
