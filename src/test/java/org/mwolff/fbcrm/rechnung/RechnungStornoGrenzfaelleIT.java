package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.mwolff.fbcrm.rechnung.application.RechnungsnummerSchonVergeben;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.web.AngebotAbrechnungResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungseinstellungenResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.w3c.dom.Document;
import software.amazon.awssdk.core.exception.SdkClientException;

/**
 * Die Grenzfaelle des Stornos, gegen eine echte PostgreSQL- und MinIO-Instanz (Plan #514,
 * „Verifizierung"; E2, E4, E5, E6, E9, E14; #509).
 *
 * <p>Neben den Szenarien in {@link RechnungStornoIT} stehen hier die Faelle, die der Plan eigens
 * verlangt: Zurueckrollen bei Fehlern, Nummernkreis unter Gleichzeitigkeit, Absenderangaben,
 * Gleichheit des Dokuments, gesperrte Zustandswechsel und der Status des Angebots. Gestellt,
 * storniert und gelesen wird ueber die Schnittstelle wie in der Oberflaeche; Rechnungen von vor V39
 * entstehen per SQL, weil die Anwendung sie heute so nicht mehr schreibt.
 *
 * <p><b>Der Speicher ist ein Spion</b> ({@link MockitoSpyBean}): Er legt in jedem Fall echt in
 * MinIO ab, und nur der Fall „Fehler beim Ablegen" laesst ihn einmal scheitern. Einen echten
 * Ausfall des geteilten MinIO-Containers herbeizufuehren, traefe jede andere Testklasse der Suite.
 */
class RechnungStornoGrenzfaelleIT extends AbstractIntegrationTest {

  private static final String CHEF = "manne@example.org";
  private static final String MITARBEITER = "erika@example.org";
  private static final Instant ANGELEGT = Instant.parse("2026-09-01T08:00:00Z");
  private static final String FIRMENNAME = "Adler AG";
  private static final String MUSTER = "{NNNN}-{JJJJ}";
  private static final String IBAN = "DE02120300000000202051";
  private static final String BIC = "BYLADEM1001";
  private static final String KONTOINHABER = "Manfred Wolff";
  private static final String ALTE_BANKVERBINDUNG = "Sparkasse Bremen, IBAN DE02 1203 0000 0000";
  private static final Duration GEDULD = Duration.ofSeconds(60);

  private final TestRestTemplate rest;
  private final AccountRepository accounts;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  @MockitoSpyBean private DokumentSpeicher dokumente;

  private final LocalDate heute = LocalDate.now(Geschaeftszone.ZONE);

  /** Die Geschaeftsleitung: eigene Angaben, Einstellungen, Briefpapier. */
  private HttpHeaders chef = new HttpHeaders();

  /** Die handelnde Person der Faelle, als Employee angemeldet. */
  private HttpHeaders sitzung = new HttpHeaders();

  private long firmaId;

  @Autowired
  RechnungStornoGrenzfaelleIT(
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
        "TRUNCATE arbeitszeit, rechnung_position, rechnung, rechnung_nachgetragen,"
            + " angebot_position, angebot, ansprechpartner, firma RESTART IDENTITY CASCADE");
    jdbc.execute("DELETE FROM rechnung_nummernkreis");
    jdbc.execute("DELETE FROM rechnung_einstellungen");
    jdbc.execute("INSERT INTO rechnung_einstellungen DEFAULT VALUES");
    jdbc.execute("DELETE FROM briefbogen");
    jdbc.execute("INSERT INTO briefbogen DEFAULT VALUES");
    leereKonten(jdbc);
    accounts.save(Konten.neu(CHEF, ANGELEGT));
    chef = Anmeldung.perCode(rest, jdbc, hasher, CHEF);
    eigeneAngabenSetzen(IBAN, KONTOINHABER, "Am Deich 2");
    einstellungenSetzen();
    sitzung = konto(MITARBEITER, "Erika", Role.EMPLOYEE);
    firmaId = firmaAnlegen();
  }

  // ---------------------------------------------------------------- Faelle

  @Test
  @DisplayName("1. Ein Fehler beim Ablegen des Dokuments lässt Rechnung und Zähler unverändert")
  void einFehlerBeimAblegenLaesstRechnungUndZaehlerUnveraendert() {
    // Given — eine gestellte Rechnung; der Objektspeicher nimmt die naechste Ablage nicht an.
    final RechnungResponse ursprung = gestellt(entwurf(angebot("10.00"), "10.00"));
    final int naechste = naechsteNummer();
    doThrow(SdkClientException.create("Der Objektspeicher antwortet nicht."))
        .doCallRealMethod()
        .when(dokumente)
        .lege(anyLong(), any());

    // When
    final ResponseEntity<String> antwort = stornoVersuch(ursprung);

    // Then — keine Stornorechnung, die Rechnung bleibt „Gestellt" auf ihrem Stand, keine Nummer.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    unveraendert(ursprung, naechste);

    // Then — der naechste Versuch bekommt genau die Nummer, die der gescheiterte gezogen hatte.
    final RechnungResponse storniert = storniere(ursprung);
    assertThat(Objects.requireNonNull(storniert.stornorechnung()).nummer())
        .isEqualTo(nummer(naechste));
  }

  @Test
  @DisplayName(
      "2. Eine nachgetragene Rechnung mit der nächsten Nummer führt zu „Nummer schon vergeben“")
  void eineNachgetrageneRechnungMitDerNaechstenNummerFuehrtZuNummerSchonVergeben() {
    // Given — eine gestellte Rechnung, und die naechste Nummer traegt schon ein Nachtrag.
    final RechnungResponse ursprung = gestellt(entwurf(angebot("10.00"), "10.00"));
    final int naechste = naechsteNummer();
    final Map<String, Object> nachtrag = new LinkedHashMap<>();
    nachtrag.put("firmaId", Long.valueOf(firmaId));
    nachtrag.put("nummer", nummer(naechste));
    nachtrag.put("rechnungDatum", heute.toString());
    nachtrag.put("netto", "500.00");
    nachtrag.put("brutto", "595.00");
    assertThat(
            ruf("/api/nachgetragene-rechnungen", HttpMethod.POST, nachtrag, String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.CREATED);

    // When
    final ResponseEntity<String> antwort = stornoVersuch(ursprung);

    // Then — 409 mit der Meldung des Stellens, und die Rechnung bleibt „Gestellt".
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(antwort.getBody()).contains(RechnungsnummerSchonVergeben.MELDUNG + nummer(naechste));
    unveraendert(ursprung, naechste);
  }

  @Test
  @DisplayName("3. Fehlende Pflichtangabe ohne Ersatz: Meldung wie beim Stellen, keine Nummer")
  void fehlendePflichtangabeOhneErsatzMeldetWieBeimStellen() {
    // Given — eine aeltere Rechnung ohne IBAN und Kontoinhaber, und heute ist keins von beiden da.
    final RechnungResponse ursprung = lese(aeltereRechnung(angebot("10.00"), "Deutschland"));
    final RechnungResponse entwurf = entwurf(angebot("5.00"), "5.00");
    eigeneAngabenSetzen(null, null, "Am Deich 2");
    final int naechste = naechsteNummer();

    // When — storniert, und zum Vergleich ein Entwurf gestellt.
    final ResponseEntity<JsonNode> storno =
        rest.exchange(
            "/api/rechnungen/" + ursprung.id() + "/storno",
            HttpMethod.POST,
            new HttpEntity<>(null, aufStand(sitzung, ursprung.version())),
            JsonNode.class);
    final ResponseEntity<JsonNode> stellen =
        rest.exchange(
            "/api/rechnungen/" + entwurf.id() + "/stellen",
            HttpMethod.POST,
            new HttpEntity<>(null, Stand.aktuell(sitzung, jdbc, "rechnung", entwurf.id())),
            JsonNode.class);

    // Then — dieselbe Meldung an denselben Feldern wie beim Stellen.
    assertThat(storno.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(stellen.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    final JsonNode felder = Objects.requireNonNull(storno.getBody()).path("fieldErrors");
    assertThat(felder.has("iban")).isTrue();
    assertThat(felder.has("kontoinhaber")).isTrue();
    assertThat(felder).isEqualTo(Objects.requireNonNull(stellen.getBody()).path("fieldErrors"));
    assertThat(storno.getBody().path("detail")).isEqualTo(stellen.getBody().path("detail"));

    // Then — die Rechnung bleibt „Gestellt", und keine Nummer ist verbraucht.
    unveraendert(ursprung, naechste);
  }

  @Test
  @DisplayName("4. Freitext-Bank wird zur heutigen IBAN in Dokument und XML")
  void freitextBankWirdZurHeutigenIbanInDokumentUndXml() throws Exception {
    // Given — eine aeltere Rechnung an einen Kunden in Deutschland, Bank nur als Freitext.
    final RechnungResponse ursprung = lese(aeltereRechnung(angebot("10.00"), "Deutschland"));

    // When
    final RechnungResponse storno =
        lese(Objects.requireNonNull(storniere(ursprung).stornorechnung()).id());

    // Then — die Kopie traegt die heutige Bankverbindung statt des Freitexts.
    final Map<String, Object> kopie =
        jdbc.queryForMap(
            "SELECT absender_iban, absender_bic, absender_kontoinhaber, absender_bankverbindung"
                + " FROM rechnung WHERE id = ?",
            Long.valueOf(storno.id()));
    assertThat(kopie)
        .containsEntry("absender_iban", IBAN)
        .containsEntry("absender_bic", BIC)
        .containsEntry("absender_kontoinhaber", KONTOINHABER);
    assertThat(kopie.get("absender_bankverbindung")).isNull();

    // Then — im Dokument und in der XML dieselbe IBAN, der Freitext nirgends.
    final byte[] pdf = herunterladen(storno.id()).getBody();
    final String text = text(Objects.requireNonNull(pdf));
    assertThat(text).contains("IBAN DE02 1203 0000 0000 2020 51").doesNotContain("Sparkasse");
    final Document cii = gelesen(facturX(pdf));
    assertThat(wert(cii, "PayeePartyCreditorFinancialAccount", "IBANID")).isEqualTo(IBAN);
    assertThat(wert(cii, "PayeePartyCreditorFinancialAccount", "AccountName"))
        .isEqualTo(KONTOINHABER);
  }

  @Test
  @DisplayName("5. Zweimal Herunterladen liefert gleiche Bytes, auch nach geändertem Briefpapier")
  void zweimalHerunterladenLiefertGleicheBytes() throws IOException {
    // Given — eine stornierte Rechnung.
    final RechnungResponse ursprung = gestellt(entwurf(angebot("10.00"), "10.00"));
    final RechnungResponse storno =
        lese(Objects.requireNonNull(storniere(ursprung).stornorechnung()).id());

    // When — zweimal heruntergeladen, dann Briefpapier und eigene Angaben geaendert, ein drittes
    // Mal.
    final ResponseEntity<byte[]> erstes = herunterladen(storno.id());
    final ResponseEntity<byte[]> zweites = herunterladen(storno.id());
    assertThat(ladeBriefpapierHoch().getStatusCode()).isEqualTo(HttpStatus.OK);
    eigeneAngabenSetzen(IBAN, KONTOINHABER, "Neuer Weg 9");
    final ResponseEntity<byte[]> drittes = herunterladen(storno.id());

    // Then — dasselbe Dokument, unter dem Namen der Stornorechnung.
    assertThat(zweites.getBody()).isEqualTo(erstes.getBody());
    assertThat(drittes.getBody()).isEqualTo(erstes.getBody());
    assertThat(text(Objects.requireNonNull(drittes.getBody())))
        .contains("Am Deich 2")
        .doesNotContain("Neuer Weg 9");
    assertThat(drittes.getHeaders().getContentDisposition().getFilename())
        .isEqualTo("Stornorechnung-" + storno.nummer() + ".pdf");
  }

  @Test
  @DisplayName("6. PUT /zustand mit STORNIERT und jeder PUT /zustand an einer Stornorechnung → 409")
  void zustandswechselZuUndVonDenStornozustaendenSindGesperrt() {
    // Given — eine gestellte Rechnung und eine Stornorechnung.
    final RechnungResponse gestellt = gestellt(entwurf(angebot("5.00"), "5.00"));
    final RechnungResponse ursprung = gestellt(entwurf(angebot("10.00"), "10.00"));
    final long stornoId = Objects.requireNonNull(storniere(ursprung).stornorechnung()).id();

    // When / Then — „Storniert" ist kein Ziel von /zustand.
    assertThat(setzeZustand(gestellt.id(), Rechnungszustand.STORNIERT))
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(lese(gestellt.id()).zustand()).isEqualTo(Rechnungszustand.GESTELLT);

    // When / Then — an der Stornorechnung fuehrt keiner der Zustaende weiter.
    final RechnungResponse vorher = lese(stornoId);
    for (final Rechnungszustand ziel : Rechnungszustand.values()) {
      assertThat(setzeZustand(stornoId, ziel)).as("Ziel %s", ziel).isEqualTo(HttpStatus.CONFLICT);
    }
    final RechnungResponse danach = lese(stornoId);
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
    assertThat(danach.version()).isEqualTo(vorher.version());
  }

  @Test
  @DisplayName("7. Gleichzeitiges Stellen und Stornieren vergibt keine Nummer doppelt")
  void gleichzeitigesStellenUndStornierenVergibtKeineNummerDoppelt() throws Exception {
    // Given — je Runde eine gestellte Rechnung und ein Entwurf an einem anderen Angebot.
    final int runden = 3;
    final List<RechnungResponse> ursprungs = new ArrayList<>();
    final List<RechnungResponse> entwuerfe = new ArrayList<>();
    for (int runde = 0; runde < runden; runde++) {
      ursprungs.add(gestellt(entwurf(angebot("10.00"), "10.00")));
      entwuerfe.add(entwurf(angebot("5.00"), "5.00"));
    }

    // When — in jeder Runde Stellen und Stornieren auf denselben Startschuss.
    final List<HttpStatusCode> antworten = new ArrayList<>();
    for (int runde = 0; runde < runden; runde++) {
      final RechnungResponse ursprung = ursprungs.get(runde);
      final HttpHeaders stornoKopf = aufStand(sitzung, ursprung.version());
      final long entwurfId = entwuerfe.get(runde).id();
      final HttpHeaders stellKopf = Stand.aktuell(sitzung, jdbc, "rechnung", entwurfId);
      antworten.addAll(
          gleichzeitig(
              () ->
                  rest.exchange(
                          "/api/rechnungen/" + ursprung.id() + "/storno",
                          HttpMethod.POST,
                          new HttpEntity<>(null, stornoKopf),
                          String.class)
                      .getStatusCode(),
              () ->
                  rest.exchange(
                          "/api/rechnungen/" + entwurfId + "/stellen",
                          HttpMethod.POST,
                          new HttpEntity<>(null, stellKopf),
                          String.class)
                      .getStatusCode()));
    }

    // Then — alles gelungen, und jede vergebene Nummer ist eine andere.
    assertThat(antworten).hasSize(2 * runden).containsOnly(HttpStatus.OK);
    final List<String> nummern =
        jdbc.queryForList("SELECT nummer FROM rechnung WHERE nummer IS NOT NULL", String.class);
    assertThat(nummern).hasSize(3 * runden).doesNotHaveDuplicates();
    final Set<String> erwartet = new HashSet<>();
    for (int laufend = 1; laufend <= 3 * runden; laufend++) {
      erwartet.add(nummer(laufend));
    }
    assertThat(nummern).containsExactlyInAnyOrderElementsOf(erwartet);
    assertThat(naechsteNummer()).isEqualTo(3 * runden + 1);
  }

  @Test
  @DisplayName("8. Das Angebot bleibt „Abgerechnet“, wenn andere Rechnungen weiter alles decken")
  void dasAngebotBleibtAbgerechnetWennAndereRechnungenWeiterAllesDecken() {
    // Given — 10 Tage angeboten, 4 und 12 Tage gestellt: abgerechnet, mit Ueberschreitung.
    final long angebotId = angebot("10.00");
    final RechnungResponse vier = entwurf(angebotId, "4.00");
    final RechnungResponse zwoelf = entwurf(angebotId, "12.00");
    final RechnungResponse ursprung = gestellt(vier);
    gestellt(zwoelf);
    final AngebotResponse vorher = angebotLesen(angebotId);
    assertThat(vorher.status()).isEqualTo(Angebotsstatus.ABGERECHNET);

    // When — die Rechnung ueber 4 Tage storniert.
    storniere(ursprung);

    // Then — die 12 Tage decken weiter alles: „Abgerechnet", unveraendert.
    final AngebotResponse danach = angebotLesen(angebotId);
    assertThat(danach.status()).isEqualTo(Angebotsstatus.ABGERECHNET);
    assertThat(danach.version()).isEqualTo(vorher.version());
    final AngebotAbrechnungResponse.Positionszeile zeile =
        abrechnung(angebotId).positionen().getFirst();
    assertThat(zeile.abgerechnet()).isEqualByComparingTo("12.00");
    assertThat(zeile.offen()).isEqualByComparingTo("0.00");
  }

  @Test
  @DisplayName(
      "9. Ein storniertes Angebot bleibt unverändert, abrechenbar nur Stunden bis zum Storno")
  void einStorniertesAngebotBleibtUnveraendert() {
    // Given — 8 h bestellt, 3 h gebucht und berechnet, dann das Angebot storniert.
    final long angebotId = stundenangebot("8");
    final long positionId =
        Objects.requireNonNull(angebotLesen(angebotId).positionen().getFirst().id()).longValue();
    final Map<String, Object> eintrag = new LinkedHashMap<>();
    eintrag.put("angebotPositionId", Long.valueOf(positionId));
    eintrag.put("tag", heute.toString());
    eintrag.put("von", "09:00");
    eintrag.put("bis", "12:00");
    assertThat(ruf("/api/arbeitszeit", HttpMethod.POST, eintrag, String.class).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    final RechnungResponse ursprung = gestellt(entwurf(angebotId, "3"));
    assertThat(
            rest.exchange(
                    "/api/angebote/" + angebotId + "/storno",
                    HttpMethod.POST,
                    new HttpEntity<>(
                        Map.of("grund", "Rest nicht abgerufen"),
                        Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    final AngebotResponse vorher = angebotLesen(angebotId);
    assertThat(vorher.storniert()).isTrue();

    // When
    storniere(ursprung);

    // Then — Status, Storno und Stand des Angebots bleiben, wie sie sind.
    final AngebotResponse danach = angebotLesen(angebotId);
    assertThat(danach.status()).isEqualTo(vorher.status());
    assertThat(danach.storniert()).isTrue();
    assertThat(danach.version()).isEqualTo(vorher.version());

    // Then — die Mengen sind wieder offen, abrechenbar aber nur die 3 h bis zum Storno.
    final AngebotAbrechnungResponse.Positionszeile zeile =
        abrechnung(angebotId).positionen().getFirst();
    assertThat(zeile.abgerechnet()).isEqualByComparingTo("0");
    assertThat(zeile.offen()).isEqualByComparingTo("8");
    final RechnungResponse neu = neuerEntwurf(angebotId);
    assertThat(neu.zeilen())
        .singleElement()
        .satisfies(z -> assertThat(z.menge()).isEqualByComparingTo("3"));
  }

  @ParameterizedTest(name = "Land „{0}“")
  @ValueSource(strings = {"", "Ostereich"})
  @DisplayName(
      "10. Ältere Rechnung ohne Kürzel mit leerem oder unbekanntem Land → E-Rechnung mit DE")
  void aeltereRechnungOhneKuerzelGiltAlsDeutschland(final String land) throws Exception {
    // Given — vor V39 gestellt, ohne Laenderkuerzel, das Land leer oder nicht zuordenbar.
    final long ursprungId = aeltereRechnung(angebot("10.00"), land);
    final RechnungResponse ursprung = lese(ursprungId);

    // When
    final long stornoId = Objects.requireNonNull(storniere(ursprung).stornorechnung()).id();

    // Then — eine E-Rechnung, deren Kaeufer in Deutschland sitzt.
    final byte[] pdf = Objects.requireNonNull(herunterladen(stornoId).getBody());
    final Document cii = gelesen(facturX(pdf));
    assertThat(wert(cii, "BuyerTradeParty", "CountryID")).isEqualTo("DE");

    // Then — das Kuerzel steht in der Empfaenger-Kopie der Stornorechnung, der Ursprung bleibt.
    assertThat(empfaengerLand(stornoId))
        .containsEntry("empfaenger_land", land)
        .containsEntry("empfaenger_land_kuerzel", "DE");
    final Map<String, Object> alt = empfaengerLand(ursprungId);
    assertThat(alt).containsEntry("empfaenger_land", land);
    assertThat(alt.get("empfaenger_land_kuerzel")).isNull();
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

  private void eigeneAngabenSetzen(
      final @Nullable String iban, final @Nullable String kontoinhaber, final String strasse) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("name", "Manfred Wolff");
    rumpf.put("berufsbezeichnung", "Softwarearchitekt");
    rumpf.put("strasse", strasse);
    rumpf.put("plz", "28199");
    rumpf.put("ort", "Bremen");
    rumpf.put("land", "Deutschland");
    rumpf.put("email", "post@example.org");
    rumpf.put("telefon", "0421 123456");
    rumpf.put("webadresse", "https://example.org");
    rumpf.put("steuernummer", "75/123/45678");
    rumpf.put("umsatzsteuerId", "DE123456789");
    rumpf.put("iban", iban);
    rumpf.put("bic", iban == null ? null : BIC);
    rumpf.put("kontoinhaber", kontoinhaber);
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
    return bestelltesAngebot("FESTPREIS", "PERSONENTAG", tage);
  }

  /** Ein bestelltes Angebot mit einer Aufwandsposition ueber die Stunden zu je 100,00 EUR. */
  private long stundenangebot(final String stunden) {
    return bestelltesAngebot("AUFWAND", "STUNDE", stunden);
  }

  private long bestelltesAngebot(final String modus, final String einheit, final String menge) {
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
    position.put("abrechnungsmodus", modus);
    position.put("menge", menge);
    position.put("einheit", einheit);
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

  private AngebotResponse angebotLesen(final long angebotId) {
    return Objects.requireNonNull(
        ruf("/api/angebote/" + angebotId, HttpMethod.GET, null, AngebotResponse.class).getBody());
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

  /** Storniert ohne Grund auf dem Stand, den die Seite der Rechnung zeigt. */
  private ResponseEntity<String> stornoVersuch(final RechnungResponse rechnung) {
    return rest.exchange(
        "/api/rechnungen/" + rechnung.id() + "/storno",
        HttpMethod.POST,
        new HttpEntity<>(null, aufStand(sitzung, rechnung.version())),
        String.class);
  }

  /** Storniert und liefert die stornierte Rechnung. */
  private RechnungResponse storniere(final RechnungResponse rechnung) {
    final ResponseEntity<RechnungResponse> antwort =
        rest.exchange(
            "/api/rechnungen/" + rechnung.id() + "/storno",
            HttpMethod.POST,
            new HttpEntity<>(null, aufStand(sitzung, rechnung.version())),
            RechnungResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
  }

  /**
   * Nach einem abgewiesenen Storno: Rechnung, Zaehler und Bestand der Stornorechnungen wie vorher.
   */
  private void unveraendert(final RechnungResponse ursprung, final int naechste) {
    final RechnungResponse danach = lese(ursprung.id());
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(danach.version()).isEqualTo(ursprung.version());
    assertThat(danach.stornorechnung()).isNull();
    assertThat(danach.stornoGrund()).isNull();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM rechnung WHERE zustand = 'STORNORECHNUNG'", Integer.class))
        .isZero();
    assertThat(naechsteNummer()).isEqualTo(naechste);
  }

  private HttpStatusCode setzeZustand(final long rechnungId, final Rechnungszustand ziel) {
    return rest.exchange(
            "/api/rechnungen/" + rechnungId + "/zustand",
            HttpMethod.PUT,
            new HttpEntity<>(
                Map.of("zustand", ziel.name()),
                Stand.aktuell(sitzung, jdbc, "rechnung", rechnungId)),
            String.class)
        .getStatusCode();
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

  /** Ein leeres Briefpapier in A4 hochkant, hochgeladen von der Geschaeftsleitung. */
  private ResponseEntity<String> ladeBriefpapierHoch() throws IOException {
    final byte[] bytes;
    try (PDDocument dokument = new PDDocument()) {
      dokument.addPage(new PDPage(PDRectangle.A4));
      final ByteArrayOutputStream ausgabe = new ByteArrayOutputStream();
      dokument.save(ausgabe);
      bytes = ausgabe.toByteArray();
    }
    final HttpHeaders dateikopf = new HttpHeaders();
    dateikopf.setContentType(MediaType.APPLICATION_PDF);
    final MultiValueMap<String, Object> felder = new LinkedMultiValueMap<>();
    felder.add(
        "datei",
        new HttpEntity<>(
            new ByteArrayResource(bytes) {
              @Override
              public String getFilename() {
                return "briefpapier.pdf";
              }
            },
            dateikopf));
    final HttpHeaders kopf = Stand.aktuell(chef, jdbc, "briefbogen", 1L);
    kopf.setContentType(MediaType.MULTIPART_FORM_DATA);
    return rest.exchange(
        "/api/briefpapier/datei", HttpMethod.POST, new HttpEntity<>(felder, kopf), String.class);
  }

  /** Zwei Aufrufe auf denselben Startschuss, wirklich gleichzeitig. */
  private static List<HttpStatusCode> gleichzeitig(
      final Callable<HttpStatusCode> erster, final Callable<HttpStatusCode> zweiter)
      throws Exception {
    final CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      final Future<HttpStatusCode> eins = pool.submit(nachDemStartschuss(start, erster));
      final Future<HttpStatusCode> zwei = pool.submit(nachDemStartschuss(start, zweiter));
      start.countDown();
      return List.of(
          eins.get(GEDULD.toSeconds(), TimeUnit.SECONDS),
          zwei.get(GEDULD.toSeconds(), TimeUnit.SECONDS));
    }
  }

  private static Callable<HttpStatusCode> nachDemStartschuss(
      final CountDownLatch start, final Callable<HttpStatusCode> aufruf) {
    return () -> {
      start.await();
      return aufruf.call();
    };
  }

  private Map<String, Object> empfaengerLand(final long rechnungId) {
    return jdbc.queryForMap(
        "SELECT empfaenger_land, empfaenger_land_kuerzel FROM rechnung WHERE id = ?",
        Long.valueOf(rechnungId));
  }

  /**
   * Eine Rechnung von vor V39 ueber 8 Tage: Land nur als Name, ohne Kuerzel, die Bankverbindung als
   * Freitext, ohne IBAN und Kontoinhaber.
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
                            '75/123/45678', ?)
                    RETURNING id
                    """,
                    Long.class,
                    angebotId,
                    heute,
                    FIRMENNAME,
                    land,
                    ALTE_BANKVERBINDUNG))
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

  /** Die eine eingebettete {@code factur-x.xml}; ohne sie ist das Dokument keine E-Rechnung. */
  private static byte[] facturX(final byte[] pdf) throws IOException {
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      final PDDocumentNameDictionary namen = dokument.getDocumentCatalog().getNames();
      assertThat(namen).as("eingebettete Dateien").isNotNull();
      final Map<String, PDComplexFileSpecification> dateien = namen.getEmbeddedFiles().getNames();
      assertThat(dateien).containsOnlyKeys("factur-x.xml");
      return dateien.get("factur-x.xml").getEmbeddedFile().toByteArray();
    }
  }

  private static Document gelesen(final byte[] xml) throws Exception {
    final DocumentBuilderFactory fabrik = DocumentBuilderFactory.newInstance();
    fabrik.setNamespaceAware(true);
    fabrik.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    return fabrik.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
  }

  /** Der Text des ersten Elements {@code kind} unterhalb eines Elements {@code partei}. */
  private static String wert(final Document cii, final String partei, final String kind)
      throws Exception {
    final String ausdruck =
        "string((//*[local-name()='%s']//*[local-name()='%s'])[1])".formatted(partei, kind);
    return (String)
        XPathFactory.newInstance().newXPath().evaluate(ausdruck, cii, XPathConstants.STRING);
  }
}
