package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Stand;
import org.mwolff.fbcrm.angebot.web.AngebotResponse;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.Konten;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.jahresabschluss.web.JahresabschlussResponse;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.mwolff.fbcrm.rechnung.infrastructure.KositPruefung;
import org.mwolff.fbcrm.rechnung.web.RechnungResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungseinstellungenResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Das Stellen einer Rechnung ohne Mehrwertsteuer ueber HTTP, gegen eine echte PostgreSQL- und
 * MinIO-Instanz (fachliche Quelle #542, Kriterien 4, 5 und 12; Plan #544, E5, E6, E8, E9).
 *
 * <p>Je Szenario des Fachplans eine Methode. Gewaehlt wird der Grund wie in der Maske: als Feld
 * {@code steuerbefreiung} im {@code PUT} des Entwurfs (Issue #546). Die Meldung zum unpassenden
 * Land wird woertlich geprueft — sie bindet den Namen des Grundes aus {@link Steuerbefreiung} an
 * den Wortlaut aus Kriterium 5 (E6).
 *
 * <p>Die Szenarien mit Hinweis auf dem Dokument (Plan #544, E10, E15; Kriterien 3, 4 und 7) lesen
 * das heruntergeladene Dokument wie die Oberflaeche: den Text des PDF und die eingebettete {@code
 * factur-x.xml}, die der Validator der KoSIT ohne Fehler bestehen muss.
 *
 * <p>Das Szenario „Storno und Jahresabschluss" (Kriterien 10 und 11; E11, E12) liest zusaetzlich
 * den Abschluss des laufenden Jahres, wie ihn die Seite „Jahresabschlüsse" bekommt.
 */
class RechnungOhneMehrwertsteuerIT extends AbstractIntegrationTest {

  private static final String MAIL = "manne@example.org";
  private static final Instant ANGELEGT = Instant.parse("2026-09-01T08:00:00Z");

  private static final String FIRMENNAME = "Adler AG";
  private static final String EIGENER_NAME = "Manfred Wolff";
  private static final String STUNDENSATZ = "100.00";
  private static final String ZEITRAUM = "September 2026";

  private final TestRestTemplate rest;
  private final AccountRepository accounts;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  /**
   * Das Rechnungsdatum; der heutige Tag, damit die Maske den Zaehler des laufenden Jahres zeigt.
   */
  private final LocalDate heute = LocalDate.now(Geschaeftszone.ZONE);

  private HttpHeaders sitzung = new HttpHeaders();

  @Autowired
  RechnungOhneMehrwertsteuerIT(
      final TestRestTemplate rest,
      final AccountRepository accounts,
      final SecretHasher hasher,
      final JdbcTemplate jdbc) {
    this.rest = rest;
    this.accounts = accounts;
    this.hasher = hasher;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereDenBestandUndMeldeAn() {
    jdbc.execute(
        "TRUNCATE rechnung_position, rechnung, angebot_position, angebot, ansprechpartner, firma"
            + " RESTART IDENTITY CASCADE");
    jdbc.execute("DELETE FROM rechnung_nummernkreis");
    jdbc.execute("DELETE FROM rechnung_einstellungen");
    jdbc.execute("INSERT INTO rechnung_einstellungen DEFAULT VALUES");
    jdbc.execute("DELETE FROM briefbogen");
    jdbc.execute("INSERT INTO briefbogen DEFAULT VALUES");
    leereKonten(jdbc);
    accounts.save(Konten.neu(MAIL, ANGELEGT));
    sitzung = Anmeldung.perCode(rest, jdbc, hasher, MAIL);
    eigeneAngabenSetzen();
  }

  @Test
  @DisplayName("Szenario: Die USt-IdNr. des Kunden fehlt")
  void szenario_DieUstIdNrDesKundenFehlt() {
    // Angenommen ein Kunde mit Land Frankreich ohne USt-IdNr.
    final long firmaId = firmaAnlegen("FR", null);
    final long angebotId = bestelltesAngebot(firmaId, "80.00");

    // Wenn ich am Entwurf „Ohne: Geschäftskunde im EU-Ausland" wähle und die Rechnung stellen will
    final RechnungResponse entwurf =
        entwurfUeber(angebotId, "80.00", Steuerbefreiung.GESCHAEFTSKUNDE_EU);
    final ResponseEntity<String> antwort = stelle(entwurf.id());

    // Dann nennt fb.crm die USt-IdNr. des Kunden unter „Für das Stellen fehlen noch Angaben:"
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody()).contains("\"fieldErrors\"").contains("\"firma.umsatzsteuerId\"");

    // Und die Rechnung bleibt ein Entwurf — ohne Nummer, und der Zaehler steht.
    final RechnungResponse danach = lese(entwurf.id());
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.ENTWURF);
    assertThat(danach.nummer()).isNull();
    assertThat(naechsteNummer()).isEqualTo(1);
  }

  @Test
  @DisplayName("Szenario: Der Grund passt nicht zum Land")
  void szenario_DerGrundPasstNichtZumLand() {
    // Angenommen ein Kunde mit Land Schweiz
    final long firmaId = firmaAnlegen("CH", "CHE-123.456.789");
    final long angebotId = bestelltesAngebot(firmaId, "80.00");

    // Wenn ich am Entwurf „Ohne: Geschäftskunde im EU-Ausland" wähle und die Rechnung stellen will
    final RechnungResponse entwurf =
        entwurfUeber(angebotId, "80.00", Steuerbefreiung.GESCHAEFTSKUNDE_EU);
    final ResponseEntity<String> antwort = stelle(entwurf.id());

    // Dann weist fb.crm das Stellen ab und nennt, dass der Grund nicht zum Land des Kunden passt
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody())
        .contains(
            "\"detail\":\"Der Grund „Geschäftskunde im EU-Ausland“ passt nicht zum Land des"
                + " Kunden (Schweiz).\"");

    // Und die Rechnung bleibt ein Entwurf
    final RechnungResponse danach = lese(entwurf.id());
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.ENTWURF);
    assertThat(danach.nummer()).isNull();
    assertThat(naechsteNummer()).isEqualTo(1);
  }

  @Test
  @DisplayName("Szenario: Beratung für dieselbe Bildungseinrichtung")
  void szenario_BeratungFuerDieselbeBildungseinrichtung() {
    // Angenommen dieselbe Bildungseinrichtung hat schon eine Rechnung mit dem Grund „Steuerfreie
    // Bildungsleistung" bekommen
    final long firmaId = firmaAnlegen("DE", null);
    final long angebotId = bestelltesAngebot(firmaId, "160.00");
    final RechnungResponse erste =
        gestellt(entwurfUeber(angebotId, "80.00", Steuerbefreiung.BILDUNGSLEISTUNG).id());
    assertThat(erste.steuersatz()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(erste.steuerhinweis()).isEqualTo(Steuerbefreiung.BILDUNGSLEISTUNG.hinweis());

    // Wenn ich eine weitere Rechnung an sie anlege, die Vorgabe „Mit Mehrwertsteuer" stehen lasse
    // und sie stelle
    final RechnungResponse zweite = gestellt(entwurfUeber(angebotId, "80.00", null).id());

    // Dann wird sie wie bisher mit Mehrwertsteuer gestellt und trägt keinen Hinweis
    assertThat(zweite.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(zweite.steuerbefreiung()).isNull();
    assertThat(zweite.steuersatz()).isEqualByComparingTo(einstellungssatz());
    assertThat(zweite.steuersatz()).isEqualByComparingTo("19.00");
    assertThat(zweite.steuerhinweis()).isNull();
  }

  @Test
  @DisplayName("Szenario: Rechnung an einen Geschäftskunden in Österreich")
  void szenario_RechnungAnEinenGeschaeftskundenInOesterreich() throws IOException {
    // Angenommen ein Kunde mit Land Österreich und eingetragener USt-IdNr., und in den eigenen
    // Angaben steht die eigene USt-IdNr.
    final long firmaId = firmaAnlegen("AT", "ATU12345678");
    final long angebotId = bestelltesAngebot(firmaId, "80.00");

    // Wenn ich am Entwurf „Ohne: Geschäftskunde im EU-Ausland" wähle und die Rechnung stelle
    final RechnungResponse rechnung =
        gestellt(entwurfUeber(angebotId, "80.00", Steuerbefreiung.GESCHAEFTSKUNDE_EU).id());

    // Dann bekommt die Rechnung ihre Nummer, weist keine Mehrwertsteuer aus und trägt den Hinweis
    // „Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)"
    assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(rechnung.nummer()).isNotNull();
    assertThat(rechnung.steuer()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(rechnung.brutto()).isEqualByComparingTo(rechnung.netto());
    final byte[] pdf = heruntergeladen(rechnung.id());
    final String text = text(pdf);
    assertThat(text).contains("Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)");

    // Und beide USt-IdNr. stehen auf dem Dokument
    assertThat(text).contains("ATU12345678").contains("DE123456789");

    // Und die E-Rechnung besteht die Prüfung der KoSIT ohne Fehler
    assertThat(KositPruefung.fehler(facturX(pdf))).isEmpty();
  }

  @Test
  @DisplayName("Szenario: Unterricht an einer Bildungseinrichtung")
  void szenario_UnterrichtAnEinerBildungseinrichtung() throws IOException {
    // Angenommen eine Bildungseinrichtung als Kunde in Deutschland
    final long firmaId = firmaAnlegen("DE", null);
    final long angebotId = bestelltesAngebot(firmaId, "80.00");

    // Wenn ich am Entwurf „Ohne: Steuerfreie Bildungsleistung" wähle und die Rechnung stelle
    final RechnungResponse rechnung =
        gestellt(entwurfUeber(angebotId, "80.00", Steuerbefreiung.BILDUNGSLEISTUNG).id());

    // Dann weist die Rechnung keine Mehrwertsteuer aus und trägt den Hinweis „Steuerfrei nach
    // § 4 Nr. 21 UStG"
    assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(rechnung.steuer()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(rechnung.brutto()).isEqualByComparingTo(rechnung.netto());
    final byte[] pdf = heruntergeladen(rechnung.id());
    assertThat(text(pdf)).contains("Steuerfrei nach § 4 Nr. 21 UStG");

    // Und die E-Rechnung besteht die Prüfung der KoSIT ohne Fehler
    assertThat(KositPruefung.fehler(facturX(pdf))).isEmpty();
  }

  @Test
  @DisplayName("Szenario: Storno und Jahresabschluss")
  void szenario_StornoUndJahresabschluss() throws IOException {
    // Angenommen eine Rechnung über 1.000,00 € mit dem Grund „Kunde außerhalb der EU", datiert auf
    // den 1. Januar des laufenden Jahres, die einzige Rechnung ohne Mehrwertsteuer im Jahr — das
    // Storno datiert die Anwendung auf heute, darum steht das Jahr fest (Plan #544, Fund 3).
    final int jahr = heute.getYear();
    final long firmaId = firmaAnlegen("CH", null);
    final long angebotId = bestelltesAngebot(firmaId, "10.00");
    final RechnungResponse rechnung =
        gestellt(
            entwurfUeber(
                    angebotId, "10.00", Steuerbefreiung.AUSSERHALB_EU, LocalDate.of(jahr, 1, 1))
                .id());
    assertThat(rechnung.netto()).isEqualByComparingTo("1000.00");

    // Wenn ich sie storniere
    final ResponseEntity<RechnungResponse> antwort =
        rufAufStand(
            "/api/rechnungen/" + rechnung.id() + "/storno",
            HttpMethod.POST,
            null,
            RechnungResponse.class,
            "rechnung",
            rechnung.id());
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    final RechnungResponse storniert = Objects.requireNonNull(antwort.getBody());
    final RechnungResponse storno = lese(Objects.requireNonNull(storniert.stornorechnung()).id());

    // Dann trägt die Stornorechnung denselben Hinweis und keine Mehrwertsteuer
    assertThat(storno.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(storno.steuerbefreiung()).isEqualTo(Steuerbefreiung.AUSSERHALB_EU);
    assertThat(storno.steuer()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(storno.brutto()).isEqualByComparingTo("-1000.00");
    final byte[] pdf = heruntergeladen(storno.id());
    assertThat(text(pdf)).contains(Steuerbefreiung.AUSSERHALB_EU.hinweis());

    // Und sie ist eine E-Rechnung (Stornorechnung, 384) ohne Fehler in der Prüfung der KoSIT
    final byte[] xml = facturX(pdf);
    assertThat(new String(xml, StandardCharsets.UTF_8)).contains("TypeCode>384</");
    assertThat(KositPruefung.fehler(xml)).isEmpty();

    // Und der Jahresabschluss des Jahres zeigt die Karte „Umsatzsteuer je Steuersatz" mit der Zeile
    // „Kunde außerhalb der EU", 0,00 € netto und 0,00 € Umsatzsteuer
    final JahresabschlussResponse abschluss =
        Objects.requireNonNull(
            ruf(
                    "/api/jahresabschluesse/" + jahr,
                    HttpMethod.GET,
                    null,
                    JahresabschlussResponse.class)
                .getBody());
    assertThat(abschluss.steuerzeilen())
        .singleElement()
        .satisfies(
            zeile -> assertThat(zeile.grund()).isEqualTo(Steuerbefreiung.AUSSERHALB_EU),
            zeile -> assertThat(zeile.netto()).isEqualByComparingTo("0.00"),
            zeile -> assertThat(zeile.umsatzsteuer()).isEqualByComparingTo("0.00"));
  }

  private <T> ResponseEntity<T> ruf(
      final String pfad,
      final HttpMethod methode,
      final @Nullable Object rumpf,
      final Class<T> typ) {
    return rest.exchange(pfad, methode, new HttpEntity<>(rumpf, sitzung), typ);
  }

  /** Ein schreibender Weg an einer Zeile, auf ihrem aktuellen Stand (Plan #415, E2, E3). */
  private <T> ResponseEntity<T> rufAufStand(
      final String pfad,
      final HttpMethod methode,
      final @Nullable Object rumpf,
      final Class<T> typ,
      final String tabelle,
      final long id) {
    return rest.exchange(
        pfad, methode, new HttpEntity<>(rumpf, Stand.aktuell(sitzung, jdbc, tabelle, id)), typ);
  }

  /** Vollstaendige eigene Angaben mit Steuernummer und eigener USt-IdNr. */
  private void eigeneAngabenSetzen() {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("name", EIGENER_NAME);
    rumpf.put("berufsbezeichnung", "Softwarearchitekt");
    rumpf.put("strasse", "Am Deich 2");
    rumpf.put("plz", "28199");
    rumpf.put("ort", "Bremen");
    rumpf.put("land", "DE");
    rumpf.put("email", "post@example.org");
    rumpf.put("telefon", "0421 123456");
    rumpf.put("webadresse", "https://example.org");
    rumpf.put("steuernummer", "75/123/45678");
    rumpf.put("umsatzsteuerId", "DE123456789");
    rumpf.put("iban", "DE02120300000000202051");
    rumpf.put("bic", "BYLADEM1001");
    rumpf.put("kontoinhaber", EIGENER_NAME);
    assertThat(
            rufAufStand(
                    "/api/eigene-angaben",
                    HttpMethod.PUT,
                    rumpf,
                    String.class,
                    "eigene_angaben",
                    1L)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  /** Die Firma mit vollstaendiger Anschrift im angegebenen Land. */
  private long firmaAnlegen(final String land, final @Nullable String umsatzsteuerId) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("name", FIRMENNAME);
    rumpf.put("strasse", "Hauptstrasse 1");
    rumpf.put("plz", "1000");
    rumpf.put("ort", "Hauptort");
    rumpf.put("land", land);
    rumpf.put("steuernummer", null);
    rumpf.put("umsatzsteuerId", umsatzsteuerId);
    assertThat(ruf("/api/firmen", HttpMethod.POST, rumpf, String.class).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT id FROM firma WHERE name = ?", Long.class, FIRMENNAME))
        .longValue();
  }

  /** Ein bestelltes Angebot mit einer Position ueber die angegebene Menge Beratung. */
  private long bestelltesAngebot(final long firmaId, final String menge) {
    final long angebotId =
        Objects.requireNonNull(
                ruf(
                        "/api/firmen/" + firmaId + "/angebote",
                        HttpMethod.POST,
                        Map.of("titel", "Seminarreihe"),
                        AngebotResponse.class)
                    .getBody())
            .id();
    final Map<String, Object> position = new LinkedHashMap<>();
    position.put("id", null);
    position.put("bezeichnung", "Beratung");
    position.put("abrechnungsmodus", "AUFWAND");
    position.put("menge", menge);
    position.put("einheit", "STUNDE");
    position.put("einzelpreis", STUNDENSATZ);
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("angebotDatum", heute.toString());
    rumpf.put("titel", "Seminarreihe");
    rumpf.put("ansprechpartnerId", null);
    rumpf.put("beschreibung", "Beratung der Bildungseinrichtung");
    rumpf.put("positionen", List.of(position));
    rufAufStand(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        rumpf,
        AngebotResponse.class,
        "angebot",
        angebotId);
    for (int schritt = 0; schritt < 2; schritt++) {
      rufAufStand(
          "/api/angebote/" + angebotId + "/status/weiter",
          HttpMethod.POST,
          null,
          String.class,
          "angebot",
          angebotId);
    }
    return angebotId;
  }

  /** Ein Entwurf zum Angebot, auf die Menge gesetzt und mit der Wahl der Mehrwertsteuer. */
  private RechnungResponse entwurfUeber(
      final long angebotId, final String menge, final @Nullable Steuerbefreiung grund) {
    return entwurfUeber(angebotId, menge, grund, heute);
  }

  /** Derselbe Entwurf mit frei gewaehltem Rechnungsdatum. */
  private RechnungResponse entwurfUeber(
      final long angebotId,
      final String menge,
      final @Nullable Steuerbefreiung grund,
      final LocalDate rechnungDatum) {
    final RechnungResponse neu =
        Objects.requireNonNull(
            ruf(
                    "/api/angebote/" + angebotId + "/rechnungen",
                    HttpMethod.POST,
                    null,
                    RechnungResponse.class)
                .getBody());
    final Map<String, Object> position = new LinkedHashMap<>();
    position.put("angebotPositionId", Long.valueOf(neu.zeilen().getFirst().angebotPositionId()));
    position.put("bezeichnung", "Beratung");
    position.put("menge", menge);
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("rechnungDatum", rechnungDatum.toString());
    rumpf.put("leistungszeitraum", ZEITRAUM);
    rumpf.put("positionen", List.of(position));
    rumpf.put("steuerbefreiung", grund == null ? null : grund.name());
    final ResponseEntity<RechnungResponse> antwort =
        rufAufStand(
            "/api/rechnungen/" + neu.id(),
            HttpMethod.PUT,
            rumpf,
            RechnungResponse.class,
            "rechnung",
            neu.id());
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    final RechnungResponse entwurf = Objects.requireNonNull(antwort.getBody());
    assertThat(entwurf.steuerbefreiung()).isEqualTo(grund);
    return entwurf;
  }

  private ResponseEntity<String> stelle(final long rechnungId) {
    return rufAufStand(
        "/api/rechnungen/" + rechnungId + "/stellen",
        HttpMethod.POST,
        null,
        String.class,
        "rechnung",
        rechnungId);
  }

  private RechnungResponse gestellt(final long rechnungId) {
    final ResponseEntity<RechnungResponse> antwort =
        rufAufStand(
            "/api/rechnungen/" + rechnungId + "/stellen",
            HttpMethod.POST,
            null,
            RechnungResponse.class,
            "rechnung",
            rechnungId);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
  }

  private RechnungResponse lese(final long rechnungId) {
    return Objects.requireNonNull(
        ruf("/api/rechnungen/" + rechnungId, HttpMethod.GET, null, RechnungResponse.class)
            .getBody());
  }

  private RechnungseinstellungenResponse einstellungen() {
    return Objects.requireNonNull(
        ruf(
                "/api/rechnung/einstellungen",
                HttpMethod.GET,
                null,
                RechnungseinstellungenResponse.class)
            .getBody());
  }

  /** Der Satz der Rechnungseinstellungen, wie ihn deren Maske zeigt. */
  private BigDecimal einstellungssatz() {
    return einstellungen().steuersatz();
  }

  /** Die naechste laufende Nummer, wie die Maske der Einstellungen sie zeigt. */
  private int naechsteNummer() {
    return einstellungen().naechsteNummer();
  }

  /** Das Dokument der Rechnung, wie die Oberflaeche es herunterlaedt. */
  private byte[] heruntergeladen(final long rechnungId) {
    final ResponseEntity<byte[]> antwort =
        ruf("/api/rechnungen/" + rechnungId + "/dokument", HttpMethod.GET, null, byte[].class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
  }

  /** Der Text des Dokuments, Zeilenumbrueche und Leerraum zu je einem Leerzeichen. */
  private static String text(final byte[] pdf) throws IOException {
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(dokument).replaceAll("\\s+", " ");
    }
  }

  /** Die eingebettete {@code factur-x.xml} des Dokuments. */
  private static byte[] facturX(final byte[] pdf) throws IOException {
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      final Map<String, PDComplexFileSpecification> dateien =
          dokument.getDocumentCatalog().getNames().getEmbeddedFiles().getNames();
      assertThat(dateien).containsOnlyKeys("factur-x.xml");
      return dateien.get("factur-x.xml").getEmbeddedFile().toByteArray();
    }
  }
}
