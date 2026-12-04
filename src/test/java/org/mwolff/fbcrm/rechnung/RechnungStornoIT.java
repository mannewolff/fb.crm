package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Stand;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.angebot.web.AngebotResponse;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.Konten;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.auth.domain.Role;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.jahresabschluss.web.JahresabschlussResponse;
import org.mwolff.fbcrm.jahresabschluss.web.JahresuebersichtResponse;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.web.AngebotAbrechnungResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungenUebersichtResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungseinstellungenResponse;
import org.mwolff.fbcrm.startseite.web.StartseiteResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Das Storno einer gestellten Rechnung, ueber die ganze Kette gegen eine echte PostgreSQL- und
 * MinIO-Instanz: die Backend-Szenarien der fachlichen Quelle #509 (Plan #514, E4, E6, E7, E14).
 *
 * <p>Gestellt, storniert und gelesen wird ueber die Schnittstelle, wie in der Oberflaeche. Die
 * Szenarien, die an Monaten und Jahren haengen, verschieben nach dem Storno die Daten beider
 * Rechnungen (und des Angebots) per SQL in die Vergangenheit: Die Anwendung datiert ein Storno
 * immer auf heute, und ein Test, der vom Kalendertag seines Laufs abhinge, waere keiner. Die
 * Startseite bietet nur das laufende und das letzte Jahr zur Wahl; darum liegt das Szenario „Storno
 * in einem spaeteren Monat" im letzten Jahr.
 */
class RechnungStornoIT extends AbstractIntegrationTest {

  private static final String CHEF = "manne@example.org";
  private static final String MITARBEITER = "erika@example.org";
  private static final Instant ANGELEGT = Instant.parse("2026-09-01T08:00:00Z");
  private static final String FIRMENNAME = "Adler AG";
  private static final String MUSTER = "{NNNN}-{JJJJ}";
  private static final String GRUND = "falscher Empfänger";
  private static final DateTimeFormatter BELEGDATUM = DateTimeFormatter.ofPattern("dd.MM.yyyy");

  private final TestRestTemplate rest;
  private final AccountRepository accounts;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  private final LocalDate heute = LocalDate.now(Geschaeftszone.ZONE);

  /** Die Geschaeftsleitung: eigene Angaben, Einstellungen, Nummernkreis lesen. */
  private HttpHeaders chef = new HttpHeaders();

  /** Die handelnde Person der Szenarien, als Employee angemeldet. */
  private HttpHeaders sitzung = new HttpHeaders();

  private long firmaId;

  @Autowired
  RechnungStornoIT(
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
    accounts.save(Konten.neu(CHEF, ANGELEGT));
    chef = Anmeldung.perCode(rest, jdbc, hasher, CHEF);
    eigeneAngabenSetzen();
    einstellungenSetzen();
    sitzung = konto(MITARBEITER, "Erika", Role.EMPLOYEE);
    firmaId = firmaAnlegen();
  }

  // ---------------------------------------------------------------- Szenarien

  @Test
  @DisplayName("Szenario: Eine Rechnung an den falschen Kunden")
  void eineRechnungAnDenFalschenKunden() throws IOException {
    // Given — eine gestellte Rechnung ueber 1.190,00 EUR brutto, nicht bezahlt.
    final RechnungResponse ursprung = gestellt(entwurf(angebot("10.00"), "10.00"));
    assertThat(ursprung.brutto()).isEqualByComparingTo("1190.00");
    final int naechste = naechsteNummer();

    // When — als Employee storniert, mit Grund.
    final RechnungResponse storniert = storniere(ursprung, GRUND);

    // Then — „Storniert", und die Stornorechnung traegt die naechste Nummer des Nummernkreises.
    assertThat(storniert.zustand()).isEqualTo(Rechnungszustand.STORNIERT);
    assertThat(storniert.stornoGrund()).isEqualTo(GRUND);
    final var verweis = Objects.requireNonNull(storniert.stornorechnung());
    assertThat(verweis.nummer()).isEqualTo(nummer(naechste));
    assertThat(naechsteNummer()).isEqualTo(naechste + 1);

    // Then — die Stornorechnung als PDF: Titel, Bezug, -1.190,00 EUR brutto mit Bindestrich-Minus.
    final RechnungResponse storno = lese(verweis.id());
    assertThat(storno.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(storno.brutto()).isEqualByComparingTo("-1190.00");
    final ResponseEntity<byte[]> datei = herunterladen(storno.id());
    assertThat(datei.getHeaders().getContentDisposition().getFilename())
        .isEqualTo("Stornorechnung-" + storno.nummer() + ".pdf");
    final String text = text(Objects.requireNonNull(datei.getBody()));
    assertThat(text)
        .contains("Stornorechnung " + storno.nummer())
        .contains(
            "zu Rechnung "
                + ursprung.nummer()
                + " vom "
                + BELEGDATUM.format(ursprung.rechnungDatum()))
        .contains("-1.190,00 €")
        .doesNotContain(GRUND);
  }

  @Test
  @DisplayName("Szenario: Die Mengen sind wieder offen")
  void dieMengenSindWiederOffen() {
    // Given — ein Angebot ueber 10 Tage, vollstaendig abgerechnet und auf „Abgerechnet".
    final long angebotId = angebot("10.00");
    final RechnungResponse ursprung = gestellt(entwurf(angebotId, "10.00"));
    assertThat(angebotStatus(angebotId)).isEqualTo(Angebotsstatus.ABGERECHNET);

    // When
    storniere(ursprung, null);

    // Then — „Erledigt", und die 10 Tage stehen unter „Offen".
    assertThat(angebotStatus(angebotId)).isEqualTo(Angebotsstatus.ERLEDIGT);
    final AngebotAbrechnungResponse abrechnung = abrechnung(angebotId);
    assertThat(abrechnung.positionen()).hasSize(1);
    assertThat(abrechnung.positionen().getFirst().offen()).isEqualByComparingTo("10.00");
    assertThat(abrechnung.positionen().getFirst().abgerechnet()).isEqualByComparingTo("0.00");
    assertThat(abrechnung.schreibbar()).isTrue();

    // Then — „Rechnung schreiben" belegt die 10 Tage wieder vor.
    final RechnungResponse neu = neuerEntwurf(angebotId);
    assertThat(neu.zustand()).isEqualTo(Rechnungszustand.ENTWURF);
    assertThat(neu.zeilen()).hasSize(1);
    assertThat(neu.zeilen().getFirst().menge()).isEqualByComparingTo("10.00");
  }

  @Test
  @DisplayName("Szenario: Storno in einem späteren Monat")
  void stornoInEinemSpaeterenMonat() {
    // Given — im Maerz eine Rechnung ueber 1.000,00 EUR netto, im Mai storniert.
    final int jahr = heute.getYear() - 1;
    final RechnungResponse ursprung = gestellt(entwurf(angebot("10.00"), "10.00"));
    final RechnungResponse storniert = storniere(ursprung, null);
    final long stornoId = Objects.requireNonNull(storniert.stornorechnung()).id();
    datiere(ursprung.id(), LocalDate.of(jahr, 3, 12));
    datiere(stornoId, LocalDate.of(jahr, 5, 20));

    // When — auf der Startseite das Jahr gewaehlt.
    final StartseiteResponse startseite = startseite(String.valueOf(jahr));

    // Then — Maerz +1.000,00, Mai -1.000,00, und keine der beiden ist offen.
    assertThat(startseite.zeitraum().wert()).isEqualTo(String.valueOf(jahr));
    final Map<Integer, StartseiteResponse.Monatszeile> monate = new LinkedHashMap<>();
    startseite
        .abgerechnet()
        .monate()
        .forEach(zeile -> monate.put(zeile.monat().getMonthValue(), zeile));
    assertThat(monate).containsOnlyKeys(3, 5);
    assertThat(monate.get(3).netto()).isEqualByComparingTo("1000.00");
    assertThat(monate.get(3).anzahl()).isEqualTo(1);
    assertThat(monate.get(5).netto()).isEqualByComparingTo("-1000.00");
    assertThat(monate.get(5).anzahl()).isEqualTo(1);
    assertThat(monate.get(3).offenAnzahl()).isZero();
    assertThat(monate.get(5).offenAnzahl()).isZero();
    assertThat(startseite.abgerechnet().netto()).isEqualByComparingTo("0.00");
    assertThat(startseite.offeneRechnungen().anzahl()).isZero();
    assertThat(startseite.offeneRechnungen().rechnungen()).isEmpty();
  }

  @Test
  @DisplayName("Szenario: Eine ältere Rechnung an einen Kunden im Ausland")
  void eineAeltereRechnungAnEinenKundenImAusland() throws IOException {
    // Given — vor V39 gestellt, ohne Laenderkuerzel, an einen Kunden in Oesterreich.
    final long angebotId = angebot("10.00");
    final long ursprungId = aeltereRechnung(angebotId, "Österreich");
    final RechnungResponse ursprung = lese(ursprungId);

    // When
    final RechnungResponse storniert = storniere(ursprung, null);

    // Then — eine Stornorechnung mit eigener Nummer, als gewoehnliches PDF ohne eingebettete XML.
    assertThat(storniert.zustand()).isEqualTo(Rechnungszustand.STORNIERT);
    final RechnungResponse storno = lese(Objects.requireNonNull(storniert.stornorechnung()).id());
    assertThat(storno.nummer()).isNotNull().isNotEqualTo(ursprung.nummer());
    final byte[] pdf = Objects.requireNonNull(herunterladen(storno.id()).getBody());
    assertThat(eingebetteteDateien(pdf)).isZero();

    // Then — Bezug und dieselben Positionen mit Minus.
    assertThat(Objects.requireNonNull(storno.ursprung()).nummer()).isEqualTo(ursprung.nummer());
    final List<BigDecimal> mengen =
        storno.zeilen().stream()
            .map(zeile -> zeile.menge())
            .filter(menge -> menge.signum() != 0)
            .toList();
    assertThat(mengen).singleElement().satisfies(m -> assertThat(m).isEqualByComparingTo("-8"));
    assertThat(storno.netto()).isEqualByComparingTo("-800.00");
    assertThat(text(pdf))
        .contains("Stornorechnung " + storno.nummer())
        .contains("zu Rechnung 0001-2025 vom " + BELEGDATUM.format(ursprung.rechnungDatum()))
        .contains("-800,00 €")
        .contains("Österreich");
  }

  @Test
  @DisplayName("Szenario: ReadOnly sieht nur")
  void readOnlySiehtNur() {
    // Given — eine stornierte Rechnung mit Grund und eine weitere gestellte.
    final RechnungResponse ursprung = gestellt(entwurf(angebot("10.00"), "10.00"));
    final RechnungResponse storniert = storniere(ursprung, GRUND);
    final RechnungResponse andere = gestellt(entwurf(angebot("5.00"), "5.00"));
    final HttpHeaders leser = konto("lisa@example.org", "Lisa", Role.READ_ONLY);
    final int naechste = naechsteNummer();

    // When — Uebersicht und Seite der Rechnung, als ReadOnly.
    final RechnungenUebersichtResponse uebersicht =
        Objects.requireNonNull(
            rest.exchange(
                    "/api/rechnungen",
                    HttpMethod.GET,
                    new HttpEntity<>(null, leser),
                    RechnungenUebersichtResponse.class)
                .getBody());
    final RechnungResponse seite =
        Objects.requireNonNull(
            rest.exchange(
                    "/api/rechnungen/" + ursprung.id(),
                    HttpMethod.GET,
                    new HttpEntity<>(null, leser),
                    RechnungResponse.class)
                .getBody());

    // Then — die stornierte Rechnung, die Stornorechnung und der Grund.
    assertThat(uebersicht.rechnungen())
        .extracting(RechnungenUebersichtResponse.Zeile::zustand)
        .contains(Rechnungszustand.STORNIERT, Rechnungszustand.STORNORECHNUNG);
    assertThat(uebersicht.rechnungen())
        .filteredOn(zeile -> zeile.id() == ursprung.id())
        .singleElement()
        .satisfies(zeile -> assertThat(zeile.stornoGrund()).isEqualTo(GRUND));
    assertThat(seite.stornoGrund()).isEqualTo(GRUND);
    assertThat(Objects.requireNonNull(seite.stornorechnung()).id())
        .isEqualTo(Objects.requireNonNull(storniert.stornorechnung()).id());

    // Then — ein Storno auf anderem Weg wird abgelehnt und aendert nichts.
    final ResponseEntity<String> versuch =
        rest.exchange(
            "/api/rechnungen/" + andere.id() + "/storno",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("grund", GRUND), aufStand(leser, andere.version())),
            String.class);
    assertThat(versuch.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    final RechnungResponse danach = lese(andere.id());
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(danach.version()).isEqualTo(andere.version());
    assertThat(danach.stornorechnung()).isNull();
    assertThat(naechsteNummer()).isEqualTo(naechste);
  }

  @Test
  @DisplayName("Szenario: Stornieren, nachdem eine Kollegin bezahlt markiert hat")
  void stornierenNachdemEineKolleginBezahltMarkiertHat() {
    // Given — die Seite der Rechnung ist offen; Anna markiert sie danach als bezahlt.
    final RechnungResponse geoeffnet = gestellt(entwurf(angebot("10.00"), "10.00"));
    final RechnungResponse zweiter = entwurf(angebot("5.00"), "5.00");
    final HttpHeaders anna = konto("anna@example.org", "Anna", Role.EMPLOYEE);
    assertThat(
            rest.exchange(
                    "/api/rechnungen/" + geoeffnet.id() + "/zustand",
                    HttpMethod.PUT,
                    new HttpEntity<>(
                        Map.of("zustand", "BEZAHLT", "bezahltAm", heute.toString()),
                        Stand.aktuell(anna, jdbc, "rechnung", geoeffnet.id())),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    final int naechste = naechsteNummer();

    // When — auf dem Stand storniert, der geoeffnet ist.
    final ResponseEntity<JsonNode> antwort =
        rest.exchange(
            "/api/rechnungen/" + geoeffnet.id() + "/storno",
            HttpMethod.POST,
            new HttpEntity<>(Map.of("grund", GRUND), aufStand(sitzung, geoeffnet.version())),
            JsonNode.class);

    // Then — abgewiesen; die Meldung nennt Anna und die Zeit.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    final JsonNode konflikt = Objects.requireNonNull(antwort.getBody()).path("konflikt");
    assertThat(konflikt.path("art").asText()).isEqualTo("veraltet");
    assertThat(konflikt.path("geaendertVon").asText()).isEqualTo("Anna");
    assertThat(konflikt.path("geaendertAm").asText()).isNotBlank();
    assertThat(Instant.parse(konflikt.path("geaendertAm").asText()))
        .isBeforeOrEqualTo(Instant.now());

    // Then — keine Stornorechnung, und die naechste Rechnung bekommt die Nummer.
    final RechnungResponse danach = lese(geoeffnet.id());
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.BEZAHLT);
    assertThat(danach.stornorechnung()).isNull();
    assertThat(anzahlStornorechnungen()).isZero();
    assertThat(naechsteNummer()).isEqualTo(naechste);
    assertThat(gestellt(zweiter).nummer()).isEqualTo(nummer(naechste));
  }

  @Test
  @DisplayName("Szenario: Storno im Januar auf eine Rechnung vom Dezember")
  void stornoImJanuarAufEineRechnungVomDezember() {
    // Given — im Dezember 1.000,00 EUR netto gestellt, das neue Jahr ohne Rechnung und Angebot.
    final int vorjahr = heute.getYear() - 2;
    final int neuesJahr = vorjahr + 1;
    final long angebotId = angebot("10.00");
    final RechnungResponse ursprung = gestellt(entwurf(angebotId, "10.00"));
    jdbc.update(
        "UPDATE angebot SET angebot_datum = ? WHERE id = ?",
        LocalDate.of(vorjahr, 11, 2),
        angebotId);
    datiere(ursprung.id(), LocalDate.of(vorjahr, 12, 15));

    // When — im Januar storniert, dann die Uebersicht der Jahresabschluesse.
    final RechnungResponse storniert = storniere(ursprung, null);
    datiere(Objects.requireNonNull(storniert.stornorechnung()).id(), LocalDate.of(neuesJahr, 1, 8));
    final List<JahresuebersichtResponse> jahre = jahresuebersicht();

    // Then — das neue Jahr mit -1.000,00 und einer Rechnung, das Vorjahr unveraendert.
    assertThat(jahre)
        .extracting(JahresuebersichtResponse::jahr)
        .containsExactly(String.valueOf(neuesJahr), String.valueOf(vorjahr));
    final JahresuebersichtResponse neu = jahre.getFirst();
    assertThat(neu.netto()).isEqualByComparingTo("-1000.00");
    assertThat(neu.anzahl()).isEqualTo(1);
    assertThat(neu.annahmequote()).isNull();
    final JahresuebersichtResponse alt = jahre.get(1);
    assertThat(alt.netto()).isEqualByComparingTo("1000.00");
    assertThat(alt.anzahl()).isEqualTo(1);

    // Then — der Abschluss des neuen Jahres laesst sich oeffnen und zeigt die Einnahmen mit Minus.
    final ResponseEntity<JahresabschlussResponse> abschluss =
        rest.exchange(
            "/api/jahresabschluesse/" + neuesJahr,
            HttpMethod.GET,
            new HttpEntity<>(null, sitzung),
            JahresabschlussResponse.class);
    assertThat(abschluss.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(abschluss.getBody()).einnahmen().netto())
        .isEqualByComparingTo("-1000.00");
  }

  // ---------------------------------------------------------------- Helfer

  private <T> ResponseEntity<T> ruf(
      final String pfad,
      final HttpMethod methode,
      final @Nullable Object rumpf,
      final Class<T> typ) {
    return rest.exchange(pfad, methode, new HttpEntity<>(rumpf, sitzung), typ);
  }

  private static HttpHeaders aufStand(final HttpHeaders kopf, final long version) {
    final HttpHeaders mitStand = new HttpHeaders();
    mitStand.putAll(kopf);
    mitStand.setIfMatch("\"" + version + "\"");
    return mitStand;
  }

  /** Ein weiteres Konto mit Rolle und Anzeigenamen, angemeldet in einer eigenen Sitzung. */
  private HttpHeaders konto(final String mail, final String anzeigename, final Role rolle) {
    accounts.save(Konten.mit(null, mail, rolle, true, 0, ANGELEGT));
    jdbc.update("UPDATE account SET display_name = ? WHERE email = ?", anzeigename, mail);
    return Anmeldung.perCode(rest, jdbc, hasher, mail);
  }

  private void eigeneAngabenSetzen() {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("name", "Manfred Wolff");
    rumpf.put("berufsbezeichnung", "Softwarearchitekt");
    rumpf.put("strasse", "Am Deich 2");
    rumpf.put("plz", "28199");
    rumpf.put("ort", "Bremen");
    rumpf.put("land", "Deutschland");
    rumpf.put("email", "post@example.org");
    rumpf.put("telefon", "0421 123456");
    rumpf.put("webadresse", "https://example.org");
    rumpf.put("steuernummer", "75/123/45678");
    rumpf.put("umsatzsteuerId", "DE123456789");
    rumpf.put("iban", "DE02120300000000202051");
    rumpf.put("bic", "BYLADEM1001");
    rumpf.put("kontoinhaber", "Manfred Wolff");
    assertThat(
            rest.exchange(
                    "/api/eigene-angaben",
                    HttpMethod.PUT,
                    new HttpEntity<>(rumpf, Stand.aktuell(chef, jdbc, "eigene_angaben", 1L)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  private void einstellungenSetzen() {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("nummerMuster", MUSTER);
    rumpf.put("naechsteNummer", Integer.valueOf(1));
    rumpf.put("steuersatz", "19.00");
    rumpf.put("zahlungszielTage", Integer.valueOf(14));
    rumpf.put("kleinunternehmer", false);
    assertThat(
            rest.exchange(
                    "/api/rechnung/einstellungen",
                    HttpMethod.PUT,
                    new HttpEntity<>(
                        rumpf, Stand.aktuell(chef, jdbc, "rechnung_einstellungen", 1L)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  /** Die naechste laufende Nummer, wie die Maske der Einstellungen sie zeigt. */
  private int naechsteNummer() {
    return Objects.requireNonNull(
            rest.exchange(
                    "/api/rechnung/einstellungen",
                    HttpMethod.GET,
                    new HttpEntity<>(null, chef),
                    RechnungseinstellungenResponse.class)
                .getBody())
        .naechsteNummer();
  }

  /** Die Nummer, die das Muster {@value #MUSTER} heute zur laufenden Nummer bildet. */
  private String nummer(final int laufend) {
    return "%04d-%d".formatted(Integer.valueOf(laufend), Integer.valueOf(heute.getYear()));
  }

  private long firmaAnlegen() {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("name", FIRMENNAME);
    rumpf.put("strasse", "Hauptstrasse 1");
    rumpf.put("plz", "28195");
    rumpf.put("ort", "Bremen");
    rumpf.put("land", "DE");
    rumpf.put("steuernummer", null);
    rumpf.put("umsatzsteuerId", null);
    assertThat(ruf("/api/firmen", HttpMethod.POST, rumpf, String.class).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT id FROM firma WHERE name = ?", Long.class, FIRMENNAME))
        .longValue();
  }

  /** Ein bestelltes Angebot mit einer Festpreisposition ueber die Tage zu je 100,00 EUR. */
  private long angebot(final String tage) {
    final long angebotId =
        Objects.requireNonNull(
                ruf(
                        "/api/firmen/" + firmaId + "/angebote",
                        HttpMethod.POST,
                        Map.of("titel", "Website-Relaunch"),
                        AngebotResponse.class)
                    .getBody())
            .id();
    final Map<String, Object> position = new LinkedHashMap<>();
    position.put("id", null);
    position.put("bezeichnung", "Umsetzung");
    position.put("abrechnungsmodus", "FESTPREIS");
    position.put("menge", tage);
    position.put("einheit", "PERSONENTAG");
    position.put("einzelpreis", "100.00");
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("angebotDatum", heute.toString());
    rumpf.put("titel", "Website-Relaunch");
    rumpf.put("ansprechpartnerId", null);
    rumpf.put("beschreibung", "Neugestaltung der Website");
    rumpf.put("positionen", List.of(position));
    assertThat(
            rest.exchange(
                    "/api/angebote/" + angebotId,
                    HttpMethod.PUT,
                    new HttpEntity<>(rumpf, Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    for (int schritt = 0; schritt < 2; schritt++) {
      assertThat(
              rest.exchange(
                      "/api/angebote/" + angebotId + "/status/weiter",
                      HttpMethod.POST,
                      new HttpEntity<>(null, Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
                      String.class)
                  .getStatusCode())
          .isEqualTo(HttpStatus.OK);
    }
    return angebotId;
  }

  private RechnungResponse neuerEntwurf(final long angebotId) {
    final ResponseEntity<RechnungResponse> antwort =
        ruf(
            "/api/angebote/" + angebotId + "/rechnungen",
            HttpMethod.POST,
            null,
            RechnungResponse.class);
    assertThat(antwort.getStatusCode().is2xxSuccessful()).isTrue();
    return Objects.requireNonNull(antwort.getBody());
  }

  /** Ein Entwurf zum Angebot, auf die angegebene Menge gesetzt. */
  private RechnungResponse entwurf(final long angebotId, final String menge) {
    final RechnungResponse entwurf = neuerEntwurf(angebotId);
    final Map<String, Object> position = new LinkedHashMap<>();
    position.put(
        "angebotPositionId", Long.valueOf(entwurf.zeilen().getFirst().angebotPositionId()));
    position.put("bezeichnung", "Umsetzung");
    position.put("menge", menge);
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("rechnungDatum", heute.toString());
    rumpf.put("leistungszeitraum", "März");
    rumpf.put("positionen", List.of(position));
    final ResponseEntity<RechnungResponse> antwort =
        rest.exchange(
            "/api/rechnungen/" + entwurf.id(),
            HttpMethod.PUT,
            new HttpEntity<>(rumpf, Stand.aktuell(sitzung, jdbc, "rechnung", entwurf.id())),
            RechnungResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
  }

  private RechnungResponse gestellt(final RechnungResponse entwurf) {
    final ResponseEntity<RechnungResponse> antwort =
        rest.exchange(
            "/api/rechnungen/" + entwurf.id() + "/stellen",
            HttpMethod.POST,
            new HttpEntity<>(null, Stand.aktuell(sitzung, jdbc, "rechnung", entwurf.id())),
            RechnungResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
  }

  /** Storniert auf dem Stand, den die Seite der Rechnung zeigt, und liefert die Antwort. */
  private RechnungResponse storniere(
      final RechnungResponse rechnung, final @Nullable String grund) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("grund", grund);
    final ResponseEntity<RechnungResponse> antwort =
        rest.exchange(
            "/api/rechnungen/" + rechnung.id() + "/storno",
            HttpMethod.POST,
            new HttpEntity<>(rumpf, aufStand(sitzung, rechnung.version())),
            RechnungResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
  }

  private RechnungResponse lese(final long rechnungId) {
    return Objects.requireNonNull(
        ruf("/api/rechnungen/" + rechnungId, HttpMethod.GET, null, RechnungResponse.class)
            .getBody());
  }

  private ResponseEntity<byte[]> herunterladen(final long rechnungId) {
    final ResponseEntity<byte[]> antwort =
        ruf("/api/rechnungen/" + rechnungId + "/dokument", HttpMethod.GET, null, byte[].class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return antwort;
  }

  private Angebotsstatus angebotStatus(final long angebotId) {
    return Objects.requireNonNull(
            ruf("/api/angebote/" + angebotId, HttpMethod.GET, null, AngebotResponse.class)
                .getBody())
        .status();
  }

  private AngebotAbrechnungResponse abrechnung(final long angebotId) {
    return Objects.requireNonNull(
        ruf(
                "/api/angebote/" + angebotId + "/abrechnung",
                HttpMethod.GET,
                null,
                AngebotAbrechnungResponse.class)
            .getBody());
  }

  private StartseiteResponse startseite(final String zeitraum) {
    return Objects.requireNonNull(
        ruf("/api/startseite?zeitraum=" + zeitraum, HttpMethod.GET, null, StartseiteResponse.class)
            .getBody());
  }

  private List<JahresuebersichtResponse> jahresuebersicht() {
    return List.of(
        Objects.requireNonNull(
            ruf("/api/jahresabschluesse", HttpMethod.GET, null, JahresuebersichtResponse[].class)
                .getBody()));
  }

  /** Verschiebt das Rechnungsdatum einer gestellten Rechnung (siehe Klassenkommentar). */
  private void datiere(final long rechnungId, final LocalDate datum) {
    assertThat(
            jdbc.update("UPDATE rechnung SET rechnung_datum = ? WHERE id = ?", datum, rechnungId))
        .isEqualTo(1);
  }

  private int anzahlStornorechnungen() {
    return Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT count(*) FROM rechnung WHERE zustand = 'STORNORECHNUNG'", Integer.class))
        .intValue();
  }

  /**
   * Eine Rechnung von vor V39 ueber 8 Tage: Land nur als Name, ohne Kuerzel, die Bankverbindung als
   * Freitext.
   */
  private long aeltereRechnung(final long angebotId, final String land) {
    final long positionId =
        Objects.requireNonNull(
                jdbc.queryForObject(
                    "SELECT id FROM angebot_position WHERE angebot_id = ?", Long.class, angebotId))
            .longValue();
    final long rechnungId =
        Objects.requireNonNull(
                jdbc.queryForObject(
                    """
                    INSERT INTO rechnung (angebot_id, zustand, rechnung_datum, nummer, steuersatz,
                                          zahlungsziel_tage, gestellt_am, empfaenger_firma,
                                          empfaenger_strasse, empfaenger_plz, empfaenger_ort,
                                          empfaenger_land, absender_name, absender_strasse,
                                          absender_plz, absender_ort, absender_steuernummer,
                                          absender_bankverbindung)
                    VALUES (?, 'GESTELLT', ?, '0001-2025', 19.00, 14, now(), ?, 'Ringstrasse 1',
                            '1010', 'Wien', ?, 'Manfred Wolff', 'Am Deich 2', '28199', 'Bremen',
                            '75/123/45678', 'Sparkasse Bremen, IBAN DE02 1203 0000 0000')
                    RETURNING id
                    """,
                    Long.class,
                    angebotId,
                    heute,
                    FIRMENNAME,
                    land))
            .longValue();
    jdbc.update(
        """
        INSERT INTO rechnung_position (rechnung_id, angebot_position_id, position, bezeichnung,
                                       einheit, menge, einzelpreis)
        VALUES (?, ?, 1, 'Umsetzung', 'PERSONENTAG', 8.00, 100.00)
        """,
        rechnungId,
        positionId);
    return rechnungId;
  }

  private static String text(final byte[] pdf) throws IOException {
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(dokument);
    }
  }

  private static int eingebetteteDateien(final byte[] pdf) throws IOException {
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      final PDDocumentNameDictionary namen = dokument.getDocumentCatalog().getNames();
      if (namen == null || namen.getEmbeddedFiles() == null) {
        return 0;
      }
      final var dateien = namen.getEmbeddedFiles().getNames();
      return dateien == null ? 0 : dateien.size();
    }
  }
}
