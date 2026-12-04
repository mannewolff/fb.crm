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
 * Die Betriebsart Kleinunternehmer nach § 19 UStG ueber HTTP, gegen eine echte PostgreSQL- und
 * MinIO-Instanz (fachliche Quelle #556; Plan #608, E3, E8, E9, E10, E11).
 *
 * <p>Je Szenario des Fachplans eine Methode. Der Schalter wird wie in der Maske gesetzt: als Feld
 * {@code kleinunternehmer} im {@code PUT} der Rechnungseinstellungen, als C-Level und auf dem
 * aktuellen Stand der Zeile.
 *
 * <p>Das Szenario „Erste Rechnung als Kleinunternehmer" liest das heruntergeladene Dokument wie die
 * Oberflaeche: den Text des PDF und die eingebettete {@code factur-x.xml}, die der Validator der
 * KoSIT ohne Fehler bestehen muss.
 *
 * <p>„Storno nach dem Wechsel" prueft die Reihenfolge Stellen, Umschalten, Storno. Die Monate
 * Maerz, April und Mai des Szenarios tragen keine eigene Regel — ein Datum, ab dem der Wechsel
 * gilt, gibt es nicht (#556, Kriterium 10) — und werden nicht nachgestellt.
 */
class KleinunternehmerIT extends AbstractIntegrationTest {

  private static final String MAIL = "manne@example.org";
  private static final Instant ANGELEGT = Instant.parse("2026-09-01T08:00:00Z");

  private static final String FIRMENNAME = "Adler AG";
  private static final String EIGENER_NAME = "Manfred Wolff";
  private static final String STUNDENSATZ = "100.00";
  private static final String ZEITRAUM = "September 2026";

  /** Der Hinweis nach § 19 UStG, woertlich aus Kriterium 5. */
  private static final String HINWEIS =
      "Gemäß § 19 UStG wird keine Umsatzsteuer berechnet (Kleinunternehmer).";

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
  KleinunternehmerIT(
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
  @DisplayName("Szenario: Erste Rechnung als Kleinunternehmer")
  void szenario_ErsteRechnungAlsKleinunternehmer() throws IOException {
    // Angenommen der Schalter „Kleinunternehmer nach § 19 UStG" ist eingeschaltet und ein Kunde
    // sitzt in Deutschland
    schalterSetzen(true);
    final long firmaId = firmaAnlegen("DE", null);
    final long angebotId = bestelltesAngebot(firmaId, "10.00");

    // Wenn ich eine Rechnung über 1.000,00 € anlege und stelle
    final RechnungResponse rechnung = gestellt(entwurfUeber(angebotId, "10.00").id());

    // Dann zeigt sie eine einzige Summenzeile „Gesamtbetrag" mit 1.000,00 € und keine
    // Mehrwertsteuer
    assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(rechnung.steuerbefreiung()).isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER);
    assertThat(rechnung.steuersatz()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(rechnung.netto()).isEqualByComparingTo("1000.00");
    assertThat(rechnung.steuer()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(rechnung.brutto()).isEqualByComparingTo("1000.00");
    assertThat(rechnung.steuerhinweis()).isEqualTo(HINWEIS);
    final byte[] pdf = heruntergeladen(rechnung.id());
    final String text = text(pdf);
    assertThat(text)
        .contains("Gesamtbetrag 1.000,00 €")
        .doesNotContain("Gesamtbetrag netto")
        .doesNotContain("Gesamtbetrag brutto")
        .doesNotContain("% Mehrwertsteuer");

    // Und auf dem Dokument steht darunter der Hinweis auf § 19 UStG
    assertThat(text).contains(HINWEIS);
    assertThat(text.indexOf(HINWEIS)).isGreaterThan(text.indexOf("Gesamtbetrag 1.000,00 €"));

    // Und die E-Rechnung kennzeichnet die Befreiung (Kategorie E mit Begruendung) und besteht die
    // Pruefung der KoSIT ohne Fehler
    final byte[] xml = facturX(pdf);
    assertThat(new String(xml, StandardCharsets.UTF_8))
        .contains("CategoryCode>E</")
        .contains("ExemptionReason>" + HINWEIS + "</")
        .doesNotContain("ExemptionReasonCode");
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  @DisplayName("Szenario: Der Mehrwertsteuersatz ruht")
  void szenario_DerMehrwertsteuersatzRuht() {
    // Angenommen in den Rechnungseinstellungen steht ein Mehrwertsteuersatz von 19 %
    assertThat(einstellungen().steuersatz()).isEqualByComparingTo("19.00");
    assertThat(einstellungen().kleinunternehmer()).isFalse();

    // Wenn ein C-Level den Schalter einschaltet und speichert
    schalterSetzen(true);

    // Dann ist das Feld für den Mehrwertsteuersatz gesperrt und zeigt weiter 19 — die Maske
    // sperrt es am Schalter, der Satz bleibt gespeichert
    final RechnungseinstellungenResponse danach = einstellungen();
    assertThat(danach.kleinunternehmer()).isTrue();
    assertThat(danach.steuersatz()).isEqualByComparingTo("19.00");
  }

  @Test
  @DisplayName("Szenario: Der Mehrwertsteuersatz gilt wieder")
  void szenario_DerMehrwertsteuersatzGiltWieder() {
    // Angenommen der Schalter ist eingeschaltet, der gespeicherte Satz ist 19 %, und ein Entwurf
    // zeigt „Gesamtbetrag"
    schalterSetzen(true);
    assertThat(einstellungen().steuersatz()).isEqualByComparingTo("19.00");
    final long firmaId = firmaAnlegen("DE", null);
    final long angebotId = bestelltesAngebot(firmaId, "10.00");
    final long entwurfId = entwurfUeber(angebotId, "10.00").id();
    final RechnungResponse vorher = lese(entwurfId);
    assertThat(vorher.kleinunternehmer()).isTrue();
    assertThat(vorher.steuer()).isEqualByComparingTo(BigDecimal.ZERO);
    assertThat(vorher.brutto()).isEqualByComparingTo(vorher.netto());

    // Wenn ein C-Level den Schalter ausschaltet und speichert
    schalterSetzen(false);

    // Dann zeigt derselbe Entwurf wieder netto, 19 % Mehrwertsteuer und brutto
    final RechnungResponse nachher = lese(entwurfId);
    assertThat(nachher.zustand()).isEqualTo(Rechnungszustand.ENTWURF);
    assertThat(nachher.kleinunternehmer()).isFalse();
    assertThat(nachher.steuersatz()).isEqualByComparingTo("19.00");
    assertThat(nachher.netto()).isEqualByComparingTo("1000.00");
    assertThat(nachher.steuer()).isEqualByComparingTo("190.00");
    assertThat(nachher.brutto()).isEqualByComparingTo("1190.00");
  }

  @Test
  @DisplayName("Szenario: Kunde im Ausland")
  void szenario_KundeImAusland() {
    // Angenommen der Schalter ist eingeschaltet und ein Kunde sitzt in Österreich
    schalterSetzen(true);
    final long firmaId = firmaAnlegen("AT", "ATU12345678");
    final long angebotId = bestelltesAngebot(firmaId, "10.00");
    final RechnungResponse entwurf = entwurfUeber(angebotId, "10.00");

    // Wenn ich eine Rechnung an ihn stellen will
    final ResponseEntity<String> antwort = stelle(entwurf.id());

    // Dann weist fb.crm das Stellen ab mit „Der Kunde sitzt nicht in Deutschland."
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody())
        .contains("\"detail\":\"")
        .contains("Der Kunde sitzt nicht in Deutschland.")
        .doesNotContain("\"fieldErrors\"");

    // Und die Rechnung bleibt ein Entwurf — ohne Nummer, und der Zaehler steht
    final RechnungResponse danach = lese(entwurf.id());
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.ENTWURF);
    assertThat(danach.nummer()).isNull();
    assertThat(naechsteNummer()).isEqualTo(1);
  }

  @Test
  @DisplayName("Szenario: Storno nach dem Wechsel")
  void szenario_StornoNachDemWechsel() throws IOException {
    // Angenommen eine mit 19 % Mehrwertsteuer gestellte Rechnung, und danach ist der Schalter
    // eingeschaltet
    final long firmaId = firmaAnlegen("DE", null);
    final long angebotId = bestelltesAngebot(firmaId, "10.00");
    final RechnungResponse rechnung = gestellt(entwurfUeber(angebotId, "10.00").id());
    assertThat(rechnung.steuersatz()).isEqualByComparingTo("19.00");
    assertThat(rechnung.steuerhinweis()).isNull();
    schalterSetzen(true);

    // Wenn ich die Rechnung danach storniere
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

    // Dann trägt die Stornorechnung 19 % Mehrwertsteuer mit Minus und keinen Hinweis auf § 19 UStG
    assertThat(storno.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(storno.steuerbefreiung()).isNull();
    assertThat(storno.steuerhinweis()).isNull();
    assertThat(storno.steuersatz()).isEqualByComparingTo("19.00");
    assertThat(storno.netto()).isEqualByComparingTo("-1000.00");
    assertThat(storno.steuer()).isEqualByComparingTo("-190.00");
    assertThat(storno.brutto()).isEqualByComparingTo("-1190.00");
    assertThat(text(heruntergeladen(storno.id())))
        .contains("19% Mehrwertsteuer")
        .doesNotContain("§ 19 UStG");
  }

  @Test
  @DisplayName("Szenario: Jahresabschluss in einem Jahr mit Wechsel")
  void szenario_JahresabschlussInEinemJahrMitWechsel() {
    // Angenommen im laufenden Jahr stehen eine Rechnung über 1.000,00 € netto mit 19 %
    // Mehrwertsteuer und eine im Kleinunternehmer-Betrieb gestellte über 500,00 €
    final int jahr = heute.getYear();
    final long firmaId = firmaAnlegen("DE", null);
    final long angebotId = bestelltesAngebot(firmaId, "15.00");
    final RechnungResponse mitSteuer = gestellt(entwurfUeber(angebotId, "10.00").id());
    assertThat(mitSteuer.netto()).isEqualByComparingTo("1000.00");
    assertThat(mitSteuer.steuersatz()).isEqualByComparingTo("19.00");
    schalterSetzen(true);
    final RechnungResponse ohneSteuer = gestellt(entwurfUeber(angebotId, "5.00").id());
    assertThat(ohneSteuer.netto()).isEqualByComparingTo("500.00");
    assertThat(ohneSteuer.steuerbefreiung()).isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER);

    // Wenn ich den Jahresabschluss des Jahres öffne
    final JahresabschlussResponse abschluss =
        Objects.requireNonNull(
            ruf(
                    "/api/jahresabschluesse/" + jahr,
                    HttpMethod.GET,
                    null,
                    JahresabschlussResponse.class)
                .getBody());

    // Dann zeigt die Karte „Umsatzsteuer je Steuersatz" eine Zeile für 19 % und eine Zeile
    // „Kleinunternehmer (§ 19 UStG)" mit 500,00 € netto und 0,00 € Umsatzsteuer
    assertThat(abschluss.steuerzeilen())
        .satisfiesExactly(
            zeile -> {
              assertThat(zeile.satz()).isEqualByComparingTo("19.00");
              assertThat(zeile.grund()).isNull();
              assertThat(zeile.netto()).isEqualByComparingTo("1000.00");
              assertThat(zeile.umsatzsteuer()).isEqualByComparingTo("190.00");
            },
            zeile -> {
              assertThat(zeile.grund()).isEqualTo(Steuerbefreiung.KLEINUNTERNEHMER);
              assertThat(zeile.netto()).isEqualByComparingTo("500.00");
              assertThat(zeile.umsatzsteuer()).isEqualByComparingTo("0.00");
            });
    assertThat(Steuerbefreiung.KLEINUNTERNEHMER.hinweis()).isEqualTo(HINWEIS);
  }

  /** Der Schalter der Betriebsart, gespeichert wie in der Maske: alle Werte, nur er geaendert. */
  private void schalterSetzen(final boolean kleinunternehmer) {
    final RechnungseinstellungenResponse jetzt = einstellungen();
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("nummerMuster", jetzt.nummerMuster());
    rumpf.put("naechsteNummer", Integer.valueOf(jetzt.naechsteNummer()));
    rumpf.put("steuersatz", jetzt.steuersatz().toPlainString());
    rumpf.put("zahlungszielTage", Integer.valueOf(jetzt.zahlungszielTage()));
    rumpf.put("kleinunternehmer", Boolean.valueOf(kleinunternehmer));
    assertThat(
            rufAufStand(
                    "/api/rechnung/einstellungen",
                    HttpMethod.PUT,
                    rumpf,
                    String.class,
                    "rechnung_einstellungen",
                    1L)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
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
    rumpf.put("beschreibung", "Beratung");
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

  /** Ein Entwurf zum Angebot, auf die Menge gesetzt, mit der Vorgabe „Mit Mehrwertsteuer". */
  private RechnungResponse entwurfUeber(final long angebotId, final String menge) {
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
    rumpf.put("rechnungDatum", heute.toString());
    rumpf.put("leistungszeitraum", ZEITRAUM);
    rumpf.put("positionen", List.of(position));
    rumpf.put("steuerbefreiung", null);
    final ResponseEntity<RechnungResponse> antwort =
        rufAufStand(
            "/api/rechnungen/" + neu.id(),
            HttpMethod.PUT,
            rumpf,
            RechnungResponse.class,
            "rechnung",
            neu.id());
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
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
