package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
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
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Stand;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.angebot.domain.AnlageSpeicher;
import org.mwolff.fbcrm.angebot.domain.AnlageSpeicherAusfall;
import org.mwolff.fbcrm.angebot.web.AngebotAnlageResponse;
import org.mwolff.fbcrm.angebot.web.AngebotAnlagenResponse;
import org.mwolff.fbcrm.angebot.web.AngebotResponse;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.mwolff.fbcrm.firma.web.AnsprechpartnerResponse;
import org.mwolff.fbcrm.rechnung.application.AngebotAusserhalbDesUmfangs;
import org.mwolff.fbcrm.rechnung.application.AngebotOhnePosition;
import org.mwolff.fbcrm.rechnung.application.AngebotsdokumentNichtMoeglich;
import org.mwolff.fbcrm.rechnung.web.AngebotsdokumentResponse;
import org.mwolff.fbcrm.rechnung.web.AngebotseinstellungenResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Das Erzeugen eines Angebotsdokuments ueber HTTP, gegen eine echte PostgreSQL- und MinIO-Instanz
 * (fachliche Quelle #504, Kriterien 1 bis 8, 12, 13, 15, 17 bis 19, 21; Plan #578, E5 bis E7, E9
 * bis E15).
 *
 * <p>Nur hier zu sehen: die Sperre auf der Angebotszeile, die zwei gleichzeitige erste Erzeugungen
 * desselben Angebots reiht, der Zaehler, der mit der Transaktion zurueckrollt, und die Zugangsregel
 * vor dem Weg. Die Reihenfolge der Abweisungen im Einzelnen steht in {@code
 * AngebotsdokumentUseCaseTest}.
 *
 * <p><b>Die Uhr ist stellbar</b> ({@link TestBean}): Nach dem Anmelden steht sie auf einem festen
 * Zeitpunkt in 2026, damit die Nummer ihr Jahr unabhaengig vom Tag des Laufs traegt. <b>Der
 * Anlagenspeicher ist ein Spion</b> ({@link MockitoSpyBean}): Er legt echt in MinIO ab, ausser ein
 * Fall laesst ihn beim Schreiben werfen (Entscheidung im Paket #583).
 */
class AngebotsdokumentIT extends AbstractIntegrationTest {

  private static final String CHEFIN = "chefin@example.org";
  private static final String ICH = "ich@example.org";
  private static final String KATI = "kati@example.org";
  private static final String BEN = "ben@example.org";

  /** Ein Tag in 2026, fest fuer jeden Fall dieser Klasse. */
  private static final Instant FEST = Instant.parse("2026-06-15T10:00:00Z");

  private static final String MUSTER = "AN-{JJJJ}-{NNNN}";
  private static final String SIEBEN = "AN-2026-0007";
  private static final Duration GEDULD = Duration.ofSeconds(60);

  /** Die Uhr der Anwendung in diesem Kontext; ersetzt die Bean {@code clock} aus TimeConfig. */
  @TestBean(name = "clock", methodName = "stellbareUhr")
  private Clock uhr;

  @MockitoSpyBean private AnlageSpeicher speicher;

  private final TestRestTemplate rest;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  private HttpHeaders chefin = new HttpHeaders();
  private HttpHeaders ich = new HttpHeaders();
  private HttpHeaders kati = new HttpHeaders();
  private HttpHeaders ben = new HttpHeaders();
  private long firmaId;

  @Autowired
  AngebotsdokumentIT(
      final TestRestTemplate rest, final SecretHasher hasher, final JdbcTemplate jdbc) {
    this.rest = rest;
    this.hasher = hasher;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereDenBestandUndMeldeAn() {
    ((StellbareUhr) uhr).laufeWeiter();
    jdbc.execute(
        "TRUNCATE angebot_anlage, rechnung_position, rechnung, angebot_position, angebot,"
            + " ansprechpartner, firma RESTART IDENTITY CASCADE");
    jdbc.execute("DELETE FROM angebot_einstellungen");
    jdbc.execute("INSERT INTO angebot_einstellungen DEFAULT VALUES");
    jdbc.execute("DELETE FROM angebot_nummernkreis");
    jdbc.execute("DELETE FROM rechnung_einstellungen");
    jdbc.execute("INSERT INTO rechnung_einstellungen DEFAULT VALUES");
    jdbc.execute("DELETE FROM rechnung_nummernkreis");
    // Ohne Briefpapier: Andere Klassen hinterlassen den Briefbogen.
    jdbc.execute("DELETE FROM briefbogen");
    jdbc.execute("INSERT INTO briefbogen DEFAULT VALUES");
    leereKonten(jdbc);
    konto(CHEFIN, "Chefin", "C_LEVEL");
    konto(ICH, "Ich", "EMPLOYEE");
    konto(KATI, "Kati", "EMPLOYEE");
    konto(BEN, "Ben", "READ_ONLY");
    chefin = Anmeldung.perCode(rest, jdbc, hasher, CHEFIN);
    ich = Anmeldung.perCode(rest, jdbc, hasher, ICH);
    kati = Anmeldung.perCode(rest, jdbc, hasher, KATI);
    ben = Anmeldung.perCode(rest, jdbc, hasher, BEN);
    ((StellbareUhr) uhr).stelleAuf(FEST);
    eigeneAngabenSetzen();
    firmaId = firmaAnlegen("Bremen", "DE");
    angebotseinstellungenSetzen(MUSTER, 7);
  }

  @AfterEach
  void laesstDieUhrWeiterlaufen() {
    ((StellbareUhr) uhr).laufeWeiter();
  }

  // ---------------------------------------------------------------- Szenarien

  @Test
  @DisplayName("Szenario: Erstes Dokument zu einem Angebot")
  void erstesDokumentZuEinemAngebot() {
    // Given — ein angelegtes Angebot mit zwei Positionen und ohne Nummer, Zaehler 7, Jahr 2026.
    final long angebotId = angebotMitZweiPositionen("100.00");
    final AngebotResponse vorher = angebot(angebotId);

    // When
    final ResponseEntity<AngebotsdokumentResponse> antwort =
        erzeuge(angebotId, ich, AngebotsdokumentResponse.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final AngebotsdokumentResponse dokument = Objects.requireNonNull(antwort.getBody());
    assertThat(dokument.angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(dokument.anlage().dateiName()).isEqualTo("Angebot-AN-2026-0007.pdf");
    final AngebotResponse nachher = angebot(angebotId);
    assertThat(nachher.angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(nachher.status()).isEqualTo(Angebotsstatus.ANGELEGT);
    assertThat(nachher.version()).isEqualTo(vorher.version());
    assertThat(nachher.geaendertVon()).isEqualTo(vorher.geaendertVon());
    assertThat(anlagen(angebotId))
        .extracting(AngebotAnlageResponse::dateiName)
        .containsExactly("Angebot-AN-2026-0007.pdf");
    assertThat(naechsteNummer()).isEqualTo(8);
  }

  @Test
  void erzeugen_givenALongPrefixAndAGrowingNumber_thenTheLongerNummerIsStored() {
    // Given — Issue #622: ein zulaessiges Muster mit 50 Zeichen, die laufende Nummer bei 1000.
    final String praefix = "A".repeat(47);
    angebotseinstellungenSetzen(praefix + "{N}", 1000);
    final long angebotId = angebotMitZweiPositionen("100.00");

    // When
    final ResponseEntity<AngebotsdokumentResponse> antwort =
        erzeuge(angebotId, ich, AngebotsdokumentResponse.class);

    // Then — 51 Zeichen, eines mehr als das Muster, und trotzdem gespeichert.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final String nummer = praefix + "1000";
    assertThat(Objects.requireNonNull(antwort.getBody()).angebotsnummer()).isEqualTo(nummer);
    assertThat(angebot(angebotId).angebotsnummer()).isEqualTo(nummer);
    assertThat(naechsteNummer()).isEqualTo(1001);
  }

  @Test
  @DisplayName("Szenario: Nach der Nachverhandlung neu erzeugen")
  void nachDerNachverhandlungNeuErzeugen() throws IOException {
    // Given — ein erzeugtes Dokument, danach ein neuer Einzelpreis.
    final long angebotId = angebotMitZweiPositionen("100.00");
    final AngebotsdokumentResponse erstes = erzeugt(angebotId);
    positionenSetzen(angebotId, "120.00", null, kati);

    // When
    final AngebotsdokumentResponse zweites = erzeugt(angebotId);

    // Then — zwei Anlagen mit derselben Nummer, das neue mit dem neuen Preis, kein Zaehler mehr.
    assertThat(zweites.angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(anlagen(angebotId))
        .extracting(AngebotAnlageResponse::dateiName)
        .containsExactly("Angebot-AN-2026-0007.pdf", "Angebot-AN-2026-0007.pdf");
    assertThat(pdfText(angebotId, erstes.anlage().id()))
        .contains(SIEBEN, "100,00 €")
        .doesNotContain("120,00 €");
    assertThat(pdfText(angebotId, zweites.anlage().id()))
        .contains(SIEBEN, "120,00 €")
        .doesNotContain("100,00 €");
    assertThat(naechsteNummer()).isEqualTo(8);
  }

  @Test
  @DisplayName("Szenario: Angebot ohne Dokument bleibt, wie es ist")
  void angebotOhneDokumentBleibtWieEsIst() {
    // Given — bis „Abgerechnet", ohne je ein Dokument zu erzeugen.
    final long angebotId = angebotMitZweiPositionen("100.00");
    for (int stufe = 0; stufe < 4; stufe++) {
      assertThat(
              aufStand(angebotId, ich, "/status/weiter", HttpMethod.POST, null, String.class)
                  .getStatusCode())
          .isEqualTo(HttpStatus.OK);
    }

    // When
    final AngebotResponse ansicht = angebot(angebotId);

    // Then
    assertThat(ansicht.status()).isEqualTo(Angebotsstatus.ABGERECHNET);
    assertThat(ansicht.angebotsnummer()).isNull();
    assertThat(naechsteNummer()).isEqualTo(7);
  }

  @Test
  @DisplayName("Szenario: Gültig bis im Dokument")
  void gueltigBisImDokument() throws IOException {
    // Given — Angebotsdatum 02.11.2026, gueltig bis 30.11.2026.
    final long angebotId = angebotMitZweiPositionen("100.00");

    // When
    final AngebotsdokumentResponse dokument = erzeugt(angebotId);

    // Then
    assertThat(pdfText(angebotId, dokument.anlage().id())).contains("02.11.2026", "30.11.2026");
  }

  @Test
  @DisplayName("Szenario: Angaben der Firma fehlen")
  void angabenDerFirmaFehlen() {
    // Given — bei der Firma ist kein Ort eingetragen.
    final long angebotId = angebotMitZweiPositionen("100.00");
    firmaSetzen(null, "DE");

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody()).contains("\"firma.ort\"").doesNotContain("\"firma.name\"");
    keinDokumentUndKeineNummer(angebotId);
  }

  @Test
  @DisplayName("Szenario: Kunde außerhalb Deutschlands")
  void kundeAusserhalbDeutschlands() {
    // Given — die Firma sitzt in Oesterreich.
    final long angebotId = angebotMitZweiPositionen("100.00");
    firmaSetzen("Wien", "AT");

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody()).contains(AngebotAusserhalbDesUmfangs.AUSLAND);
    keinDokumentUndKeineNummer(angebotId);
  }

  @Test
  @DisplayName("Szenario: Kollegin hat inzwischen den Preis geändert")
  void kolleginHatInzwischenDenPreisGeaendert() throws IOException {
    // Given — ich habe die Ansicht offen, danach aendert Kati den Preis.
    final long angebotId = angebotMitZweiPositionen("100.00");
    final long meinStand = angebot(angebotId).version();
    positionenSetzen(angebotId, "120.00", null, kati);

    // When
    final ResponseEntity<String> antwort =
        rest.exchange(
            "/api/angebote/" + angebotId + "/dokument",
            HttpMethod.POST,
            new HttpEntity<>(null, aufVersion(ich, meinStand)),
            String.class);

    // Then — die Meldung nennt Kati und den Zeitpunkt, es entsteht nichts.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(antwort.getBody())
        .contains("\"geaendertVon\":\"Kati\"")
        .contains("\"geaendertAm\":\"" + FEST + "\"");
    keinDokumentUndKeineNummer(angebotId);

    // And — nach „Neu laden" entsteht das Dokument aus dem neuen Stand.
    final AngebotsdokumentResponse dokument = erzeugt(angebotId);
    assertThat(pdfText(angebotId, dokument.anlage().id())).contains("120,00 €");
  }

  @Test
  @DisplayName("Szenario: ReadOnly lädt nur herunter")
  void readOnlyLaedtNurHerunter() {
    // Given — ein Angebot mit erzeugtem Dokument.
    final long angebotId = angebotMitZweiPositionen("100.00");
    final AngebotsdokumentResponse dokument = erzeugt(angebotId);

    // When
    final ResponseEntity<String> erzeugen = erzeuge(angebotId, ben, String.class);
    final ResponseEntity<byte[]> herunterladen =
        rest.exchange(
            "/api/angebote/" + angebotId + "/anlagen/" + dokument.anlage().id() + "/inhalt",
            HttpMethod.GET,
            new HttpEntity<>(null, ben),
            byte[].class);

    // Then
    assertThat(erzeugen.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(herunterladen.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(herunterladen.getBody()).startsWith('%', 'P', 'D', 'F');
    assertThat(anlagen(angebotId)).hasSize(1);
    assertThat(naechsteNummer()).isEqualTo(8);
  }

  @Test
  @DisplayName("Szenario: Storniertes Angebot")
  void storniertesAngebot() {
    // Given — ein Angebot mit erzeugtem Dokument wird storniert.
    final long angebotId = angebotMitZweiPositionen("100.00");
    erzeugt(angebotId);
    assertThat(
            aufStand(angebotId, ich, "/storno", HttpMethod.POST, null, String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(antwort.getBody()).contains(AngebotsdokumentNichtMoeglich.STORNIERT);
    assertThat(anlagen(angebotId))
        .extracting(AngebotAnlageResponse::dateiName)
        .containsExactly("Angebot-AN-2026-0007.pdf");
    assertThat(angebot(angebotId).angebotsnummer()).isEqualTo(SIEBEN);
  }

  @Test
  @DisplayName("Szenario: Kein Angebotsdokument als Kleinunternehmer")
  void keinAngebotsdokumentAlsKleinunternehmer() {
    // Given — der Schalter ist eingeschaltet, das Angebot geht an einen Kunden in Deutschland
    // (#556 Kriterium 16, Plan #608, E12).
    final long angebotId = angebotMitZweiPositionen("100.00");
    rechnungseinstellungenSetzen("19.00", true);

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then — kein Dokument, keine Nummer, der Kleinunternehmer-Betrieb als Grund.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody())
        .contains("\"detail\":\"Im Kleinunternehmer-Betrieb entsteht kein Angebotsdokument.\"");
    keinDokumentUndKeineNummer(angebotId);
  }

  // ---------------------------------------------------------------- weitere Faelle

  @Test
  void nullProzentSteuersatz_thenAbgewiesen() {
    // Given
    final long angebotId = angebotMitZweiPositionen("100.00");
    rechnungseinstellungenSetzen("0.00");

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody()).contains(AngebotAusserhalbDesUmfangs.OHNE_STEUER);
    keinDokumentUndKeineNummer(angebotId);
  }

  @Test
  void auslandMitFehlendemOrt_thenMeldetDenUmfangNichtDiePflichtangaben() {
    // Given
    final long angebotId = angebotMitZweiPositionen("100.00");
    firmaSetzen(null, "AT");

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then — Kriterium 21: die Meldung zum Umfang kommt vor der Liste.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody())
        .contains(AngebotAusserhalbDesUmfangs.AUSLAND)
        .doesNotContain("firma.ort");
    keinDokumentUndKeineNummer(angebotId);
  }

  @Test
  void zweiGleichzeitigeErsteErzeugungenDesselbenAngebots_thenGenauEineNummer() throws Exception {
    // Given — beide legen denselben Stand vor (Kriterium 5, Satz 4).
    final long angebotId = angebotMitZweiPositionen("100.00");
    final HttpHeaders kopf = Stand.aktuell(ich, jdbc, "angebot", angebotId);

    // When
    final List<ResponseEntity<AngebotsdokumentResponse>> antworten =
        gleichzeitig(
            List.of(
                () -> erzeugeMit(angebotId, kopf),
                () -> erzeugeMit(angebotId, Stand.aktuell(kati, jdbc, "angebot", angebotId))));

    // Then
    assertThat(antworten)
        .extracting(ResponseEntity::getStatusCode)
        .containsOnly(HttpStatus.CREATED);
    assertThat(antworten)
        .extracting(antwort -> Objects.requireNonNull(antwort.getBody()).angebotsnummer())
        .containsOnly(SIEBEN);
    assertThat(anlagen(angebotId))
        .extracting(AngebotAnlageResponse::dateiName)
        .containsExactly("Angebot-AN-2026-0007.pdf", "Angebot-AN-2026-0007.pdf");
    assertThat(naechsteNummer()).isEqualTo(8);
  }

  @Test
  void gleichzeitigeErzeugungenZuVerschiedenenAngeboten_thenKeineNummerDoppelt() throws Exception {
    // Given
    final List<Long> angebote = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      angebote.add(Long.valueOf(angebotMitZweiPositionen("100.00")));
    }
    final List<Callable<ResponseEntity<AngebotsdokumentResponse>>> aufrufe = new ArrayList<>();
    for (final Long angebotId : angebote) {
      final HttpHeaders kopf = Stand.aktuell(ich, jdbc, "angebot", angebotId.longValue());
      aufrufe.add(() -> erzeugeMit(angebotId.longValue(), kopf));
    }

    // When
    final List<ResponseEntity<AngebotsdokumentResponse>> antworten = gleichzeitig(aufrufe);

    // Then
    final Set<String> nummern = new HashSet<>();
    for (final ResponseEntity<AngebotsdokumentResponse> antwort : antworten) {
      assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
      nummern.add(Objects.requireNonNull(antwort.getBody()).angebotsnummer());
    }
    assertThat(nummern)
        .containsExactlyInAnyOrder("AN-2026-0007", "AN-2026-0008", "AN-2026-0009", "AN-2026-0010");
    assertThat(naechsteNummer()).isEqualTo(11);
  }

  @Test
  void speichernDerMaskeNachEinerVergabe_thenNichtAbgewiesenUndDieNummerBleibt() {
    // Given — die Maske ist auf dem Stand vor dem Erzeugen offen (Kriterium 19, Satz 4); die
    // Vergabe ist abgeschlossen, bevor sie speichert. Die Ueberlappung belegt der Fall danach.
    final long angebotId = angebotMitZweiPositionen("100.00");
    final long maskenstand = angebot(angebotId).version();
    erzeugt(angebotId);

    // When — die Maske speichert auf ihrem Stand.
    final ResponseEntity<AngebotResponse> gespeichert =
        rest.exchange(
            "/api/angebote/" + angebotId,
            HttpMethod.PUT,
            new HttpEntity<>(angebotsrumpf("130.00", null), aufVersion(kati, maskenstand)),
            AngebotResponse.class);

    // Then
    assertThat(gespeichert.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(gespeichert.getBody()).angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(angebot(angebotId).angebotsnummer()).isEqualTo(SIEBEN);
  }

  /*
   * Issue #626, Kriterium 19, Satz 4: Die Erzeugung haelt an, nachdem sie die 7 gezogen hat — die
   * Zeile des Angebots ist gesperrt, die 7 noch nicht geschrieben. Waehrenddessen speichert Kati
   * die Maske, die sie vor dem Erzeugen geoeffnet hat. Das Speichern wartet an der Sperre, wird
   * danach nicht abgewiesen (die Vergabe beruehrt den Stand nicht), und es schreibt die Nummer
   * nicht mit dem Wert zurueck, den es vor der Vergabe gelesen hat.
   */
  @Test
  void speichernDerMaskeWaehrendEinerVergabe_thenNichtAbgewiesenUndDieNummerBleibt()
      throws Exception {
    // Given — die Maske ist auf dem Stand vor dem Erzeugen offen; die Erzeugung haelt beim
    // Ablegen an, nach dem Ziehen der Nummer.
    final long angebotId = angebotMitZweiPositionen("100.00");
    final long maskenstand = angebot(angebotId).version();
    final List<@Nullable Long> ids = positionsIds(angebotId);
    final CountDownLatch gezogen = new CountDownLatch(1);
    final CountDownLatch weiter = new CountDownLatch(1);
    doAnswer(
            aufruf -> {
              gezogen.countDown();
              warte(weiter);
              return aufruf.callRealMethod();
            })
        .when(speicher)
        .ablegen(anyLong(), any(InputStream.class), anyLong());

    // When — Kati speichert die Maske auf ihrem Stand, waehrend die Vergabe der 7 offen ist.
    final ResponseEntity<AngebotsdokumentResponse> erzeugung;
    final ResponseEntity<AngebotResponse> gespeichert;
    try (ExecutorService ausfuehrer = Executors.newFixedThreadPool(2)) {
      final Future<ResponseEntity<AngebotsdokumentResponse>> erster =
          ausfuehrer.submit(() -> erzeuge(angebotId, ich, AngebotsdokumentResponse.class));
      warte(gezogen);
      final Future<ResponseEntity<AngebotResponse>> speichern =
          ausfuehrer.submit(
              () ->
                  rest.exchange(
                      "/api/angebote/" + angebotId,
                      HttpMethod.PUT,
                      new HttpEntity<>(
                          angebotsrumpf("130.00", null, null, ids), aufVersion(kati, maskenstand)),
                      AngebotResponse.class));
      warteAufSperrende();
      weiter.countDown();
      erzeugung = erster.get(GEDULD.toSeconds(), TimeUnit.SECONDS);
      gespeichert = speichern.get(GEDULD.toSeconds(), TimeUnit.SECONDS);
    } finally {
      weiter.countDown();
    }

    // Then — die Erzeugung hat die 7, das Speichern geht durch.
    assertThat(erzeugung.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(Objects.requireNonNull(erzeugung.getBody()).angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(gespeichert.getStatusCode()).isEqualTo(HttpStatus.OK);

    // Then — das Angebot traegt die 7 und Katis Preis; der Zaehler steht auf der 8.
    final AngebotResponse nachher = angebot(angebotId);
    assertThat(nachher.angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(nachher.version()).isGreaterThan(maskenstand);
    final Long katisKonto =
        jdbc.queryForObject("SELECT id FROM account WHERE email = ?", Long.class, KATI);
    assertThat(nachher.geaendertVon()).isEqualTo(katisKonto);
    assertThat(
            jdbc.queryForList(
                "SELECT einzelpreis::text FROM angebot_position"
                    + " WHERE angebot_id = ? ORDER BY position",
                String.class,
                Long.valueOf(angebotId)))
        .containsExactly("130.00", "130.00");
    assertThat(naechsteNummer()).isEqualTo(8);
  }

  /*
   * Issue #621: Die erste Erzeugung haelt an, nachdem sie die 7 gezogen hat — ihre Transaktion ist
   * offen, die 7 noch nicht festgeschrieben. Waehrenddessen setzt die Chefin den Zaehler auf die 7.
   * Ohne gemeinsame Sperre fand die Pruefung die 7 unvergeben, und nach dem Festschreiben der
   * Erzeugung setzte das Speichern den Zaehler auf die 7 zurueck: Jede weitere erste Erzeugung
   * scheiterte dann an der vergebenen 7, und ihr Ruecklauf hielt den Zaehler dort fest.
   */
  @Test
  void speichernDerEinstellungenWaehrendEinerVergabe_thenAbgewiesenUndDerZaehlerBleibt()
      throws Exception {
    // Given — die Erzeugung haelt beim Ablegen an, nach dem Ziehen der Nummer.
    final long erstes = angebotMitZweiPositionen("100.00");
    final long zweites = angebotMitZweiPositionen("100.00");
    final CountDownLatch gezogen = new CountDownLatch(1);
    final CountDownLatch weiter = new CountDownLatch(1);
    doAnswer(
            aufruf -> {
              gezogen.countDown();
              warte(weiter);
              return aufruf.callRealMethod();
            })
        .when(speicher)
        .ablegen(anyLong(), any(InputStream.class), anyLong());

    // When — die Chefin speichert die 7, waehrend die Vergabe der 7 offen ist.
    final ResponseEntity<AngebotsdokumentResponse> erzeugung;
    final ResponseEntity<String> gespeichert;
    try (ExecutorService ausfuehrer = Executors.newFixedThreadPool(2)) {
      final Future<ResponseEntity<AngebotsdokumentResponse>> erster =
          ausfuehrer.submit(() -> erzeuge(erstes, ich, AngebotsdokumentResponse.class));
      warte(gezogen);
      final Future<ResponseEntity<String>> speichern =
          ausfuehrer.submit(() -> angebotseinstellungenSpeichern(MUSTER, 7));
      warteAufSperrende();
      weiter.countDown();
      erzeugung = erster.get(GEDULD.toSeconds(), TimeUnit.SECONDS);
      gespeichert = speichern.get(GEDULD.toSeconds(), TimeUnit.SECONDS);
    } finally {
      weiter.countDown();
    }

    // Then — die Erzeugung hat die 7, das Speichern wird an der vergebenen 7 abgewiesen.
    assertThat(erzeugung.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(Objects.requireNonNull(erzeugung.getBody()).angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(gespeichert.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(gespeichert.getBody()).contains("\"naechsteNummer\"").contains(SIEBEN);
    assertThat(naechsteNummer()).isEqualTo(8);

    // Then — die naechste erste Erzeugung bekommt die 8, statt an der 7 zu scheitern.
    assertThat(erzeugt(zweites).angebotsnummer()).isEqualTo("AN-2026-0008");
  }

  @Test
  void scheiterndesAblegen_thenKeineNummerUndKeineAnlage() {
    // Given — der Anlagenspeicher faellt beim Schreiben aus.
    final long angebotId = angebotMitZweiPositionen("100.00");
    doThrow(new AnlageSpeicherAusfall("Speicher weg", new IOException("weg")))
        .when(speicher)
        .ablegen(anyLong(), any(InputStream.class), anyLong());

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then — alles rollt zurueck, auch der Zaehler (Kriterium 7).
    assertThat(antwort.getStatusCode().is5xxServerError()).isTrue();
    keinDokumentUndKeineNummer(angebotId);
  }

  @Test
  void internesAngebot_thenAbgewiesen() {
    // Given
    final long angebotId = angebotMitZweiPositionen("100.00");
    positionenSetzen(angebotId, "100.00", Boolean.TRUE, ich);

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(antwort.getBody()).contains(AngebotsdokumentNichtMoeglich.INTERN);
    keinDokumentUndKeineNummer(angebotId);
  }

  @Test
  void angebotOhnePosition_thenAbgewiesen() {
    // Given
    final long angebotId = angebotAnlegen();

    // When
    final ResponseEntity<String> antwort = erzeuge(angebotId, ich, String.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody()).contains(AngebotOhnePosition.MELDUNG);
    keinDokumentUndKeineNummer(angebotId);
  }

  @Test
  void umkennzeichnenZuIntern_thenBehaeltNummerUndAnlagen() {
    // Given
    final long angebotId = angebotMitZweiPositionen("100.00");
    erzeugt(angebotId);

    // When — Kriterium 13, Satz 3.
    positionenSetzen(angebotId, "100.00", Boolean.TRUE, ich);

    // Then
    final AngebotResponse ansicht = angebot(angebotId);
    assertThat(ansicht.intern()).isTrue();
    assertThat(ansicht.angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(anlagen(angebotId)).hasSize(1);
  }

  @Test
  void anlageLoeschenBehaeltDieNummer() {
    // Given
    final long angebotId = angebotMitZweiPositionen("100.00");
    final AngebotsdokumentResponse dokument = erzeugt(angebotId);

    // When — Kriterium 6, Satz 3.
    final ResponseEntity<Void> geloescht =
        rest.exchange(
            "/api/angebote/" + angebotId + "/anlagen/" + dokument.anlage().id(),
            HttpMethod.DELETE,
            new HttpEntity<>(null, ich),
            Void.class);

    // Then
    assertThat(geloescht.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    assertThat(anlagen(angebotId)).isEmpty();
    assertThat(angebot(angebotId).angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(erzeugt(angebotId).angebotsnummer()).isEqualTo(SIEBEN);
    assertThat(naechsteNummer()).isEqualTo(8);
  }

  @Test
  void dokumentNenntAnsprechpartnerTitelBeschreibungUndSteuer() throws IOException {
    // Given — ein Ansprechpartner ist gewaehlt (E9); Steuer 19 % aus den Rechnungseinstellungen.
    final long anna = ansprechpartner("Anna", "Huber");
    final long angebotId = angebotAnlegen();
    rest.exchange(
        "/api/angebote/" + angebotId,
        HttpMethod.PUT,
        new HttpEntity<>(
            angebotsrumpf("100.00", null, Long.valueOf(anna)),
            Stand.aktuell(ich, jdbc, "angebot", angebotId)),
        AngebotResponse.class);

    // When
    final AngebotsdokumentResponse dokument = erzeugt(angebotId);

    // Then — kein Leistungsjahr und kein Monat im Text (Kriterium 3).
    final String text = pdfText(angebotId, dokument.anlage().id());
    assertThat(text)
        .contains("z. Hd. Anna Huber", "Website-Relaunch", "Neugestaltung der Website")
        .contains("+ 19% Mehrwertsteuer", "1.250,00 €", "237,50 €", "1.487,50 €")
        .doesNotContain("Januar")
        .doesNotContain("Leistungsjahr")
        .doesNotContain("2025");
  }

  @Test
  void employeeErzeugt_thenCreated() {
    // Given
    final long angebotId = angebotMitZweiPositionen("100.00");

    // When / Then
    assertThat(erzeuge(angebotId, ich, String.class).getStatusCode()).isEqualTo(HttpStatus.CREATED);
  }

  // ---------------------------------------------------------------- Uhr

  /** Die Fabrik der Bean {@code clock} fuer diesen Kontext (siehe {@link TestBean}). */
  static Clock stellbareUhr() {
    return new StellbareUhr();
  }

  /**
   * Eine Uhr, die wie die Uhr der Anwendung laeuft, bis sie auf einen festen Zeitpunkt gestellt
   * wird — wie in {@code FirmaVerlaufIT}. Die Anfragen laufen in den Threads des Servers, darum
   * steht der Zeitpunkt in einer {@link AtomicReference}.
   */
  static final class StellbareUhr extends Clock {

    private static final Clock LAUFEND = Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));

    private final ZoneId zone;
    private final AtomicReference<@Nullable Instant> fest;

    StellbareUhr() {
      this(ZoneOffset.UTC, new AtomicReference<>());
    }

    private StellbareUhr(final ZoneId zone, final AtomicReference<@Nullable Instant> fest) {
      this.zone = zone;
      this.fest = fest;
    }

    void stelleAuf(final Instant zeitpunkt) {
      fest.set(zeitpunkt);
    }

    void laufeWeiter() {
      fest.set(null);
    }

    @Override
    public ZoneId getZone() {
      return zone;
    }

    @Override
    public Clock withZone(final ZoneId andere) {
      return new StellbareUhr(andere, fest);
    }

    @Override
    public Instant instant() {
      final @Nullable Instant angehalten = fest.get();
      return angehalten == null ? LAUFEND.instant() : angehalten;
    }
  }

  // ---------------------------------------------------------------- Helfer

  private void konto(final String email, final String name, final String rolle) {
    jdbc.update(
        "INSERT INTO account (email, display_name, role) VALUES (?, ?, ?)", email, name, rolle);
  }

  private static HttpHeaders aufVersion(final HttpHeaders sitzung, final long version) {
    final HttpHeaders kopf = new HttpHeaders();
    kopf.putAll(sitzung);
    kopf.setIfMatch("\"" + version + "\"");
    return kopf;
  }

  private <T> ResponseEntity<T> aufStand(
      final long angebotId,
      final HttpHeaders sitzung,
      final String pfad,
      final HttpMethod methode,
      final @Nullable Object rumpf,
      final Class<T> typ) {
    return rest.exchange(
        "/api/angebote/" + angebotId + pfad,
        methode,
        new HttpEntity<>(rumpf, Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
        typ);
  }

  private <T> ResponseEntity<T> erzeuge(
      final long angebotId, final HttpHeaders sitzung, final Class<T> typ) {
    return aufStand(angebotId, sitzung, "/dokument", HttpMethod.POST, null, typ);
  }

  private ResponseEntity<AngebotsdokumentResponse> erzeugeMit(
      final long angebotId, final HttpHeaders kopf) {
    return rest.exchange(
        "/api/angebote/" + angebotId + "/dokument",
        HttpMethod.POST,
        new HttpEntity<>(null, kopf),
        AngebotsdokumentResponse.class);
  }

  private AngebotsdokumentResponse erzeugt(final long angebotId) {
    final ResponseEntity<AngebotsdokumentResponse> antwort =
        erzeuge(angebotId, ich, AngebotsdokumentResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return Objects.requireNonNull(antwort.getBody());
  }

  /** Startet die Aufrufe so gleichzeitig wie moeglich und wartet auf alle. */
  private static <T> List<T> gleichzeitig(final List<Callable<T>> aufrufe) throws Exception {
    final ExecutorService ausfuehrer = Executors.newFixedThreadPool(aufrufe.size());
    try {
      final CountDownLatch start = new CountDownLatch(1);
      final List<Future<T>> laeufe = new ArrayList<>();
      for (final Callable<T> aufruf : aufrufe) {
        laeufe.add(
            ausfuehrer.submit(
                () -> {
                  start.await();
                  return aufruf.call();
                }));
      }
      start.countDown();
      final List<T> ergebnisse = new ArrayList<>();
      for (final Future<T> lauf : laeufe) {
        ergebnisse.add(lauf.get(GEDULD.toSeconds(), TimeUnit.SECONDS));
      }
      return ergebnisse;
    } finally {
      ausfuehrer.shutdownNow();
    }
  }

  private void keinDokumentUndKeineNummer(final long angebotId) {
    assertThat(anlagen(angebotId)).isEmpty();
    assertThat(angebot(angebotId).angebotsnummer()).isNull();
    assertThat(naechsteNummer()).isEqualTo(7);
  }

  private AngebotResponse angebot(final long angebotId) {
    return Objects.requireNonNull(
        rest.exchange(
                "/api/angebote/" + angebotId,
                HttpMethod.GET,
                new HttpEntity<>(null, ich),
                AngebotResponse.class)
            .getBody());
  }

  private List<AngebotAnlageResponse> anlagen(final long angebotId) {
    return Objects.requireNonNull(
            rest.exchange(
                    "/api/angebote/" + angebotId + "/anlagen",
                    HttpMethod.GET,
                    new HttpEntity<>(null, ich),
                    AngebotAnlagenResponse.class)
                .getBody())
        .anlagen();
  }

  private String pdfText(final long angebotId, final long anlageId) throws IOException {
    final byte[] pdf =
        Objects.requireNonNull(
            rest.exchange(
                    "/api/angebote/" + angebotId + "/anlagen/" + anlageId + "/inhalt",
                    HttpMethod.GET,
                    new HttpEntity<>(null, ich),
                    byte[].class)
                .getBody());
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(dokument);
    }
  }

  private int naechsteNummer() {
    return Objects.requireNonNull(
            rest.exchange(
                    "/api/angebot/einstellungen",
                    HttpMethod.GET,
                    new HttpEntity<>(null, chefin),
                    AngebotseinstellungenResponse.class)
                .getBody())
        .naechsteNummer();
  }

  private void angebotseinstellungenSetzen(final String muster, final int naechste) {
    assertThat(angebotseinstellungenSpeichern(muster, naechste).getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  private ResponseEntity<String> angebotseinstellungenSpeichern(
      final String muster, final int naechste) {
    return rest.exchange(
        "/api/angebot/einstellungen",
        HttpMethod.PUT,
        new HttpEntity<>(
            Map.of("nummerMuster", muster, "naechsteNummer", naechste),
            Stand.aktuell(chefin, jdbc, "angebot_einstellungen", 1L)),
        String.class);
  }

  /** Wartet, bis eine Verbindung auf eine Sperre wartet. */
  private void warteAufSperrende() throws InterruptedException {
    final long ende = System.nanoTime() + GEDULD.toNanos();
    while (Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT count(*) FROM pg_stat_activity"
                    + " WHERE datname = current_database() AND wait_event_type = 'Lock'",
                Long.class))
        == 0L) {
      assertThat(System.nanoTime()).as("Das Speichern wartet auf eine Sperre").isLessThan(ende);
      TimeUnit.MILLISECONDS.sleep(20);
    }
  }

  private static void warte(final CountDownLatch latch) {
    try {
      assertThat(latch.await(GEDULD.toSeconds(), TimeUnit.SECONDS)).isTrue();
    } catch (final InterruptedException unterbrochen) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(unterbrochen);
    }
  }

  private void rechnungseinstellungenSetzen(final String steuersatz) {
    rechnungseinstellungenSetzen(steuersatz, false);
  }

  private void rechnungseinstellungenSetzen(
      final String steuersatz, final boolean kleinunternehmer) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("nummerMuster", "{NNNN}-{JJJJ}");
    rumpf.put("naechsteNummer", Integer.valueOf(1));
    rumpf.put("steuersatz", steuersatz);
    rumpf.put("zahlungszielTage", Integer.valueOf(14));
    rumpf.put("kleinunternehmer", kleinunternehmer);
    assertThat(
            rest.exchange(
                    "/api/rechnung/einstellungen",
                    HttpMethod.PUT,
                    new HttpEntity<>(
                        rumpf, Stand.aktuell(chefin, jdbc, "rechnung_einstellungen", 1L)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  private void eigeneAngabenSetzen() {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("name", "Manfred Wolff");
    rumpf.put("berufsbezeichnung", "Softwarearchitekt");
    rumpf.put("strasse", "Am Deich 2");
    rumpf.put("plz", "28199");
    rumpf.put("ort", "Bremen");
    rumpf.put("land", "DE");
    rumpf.put("email", "post@example.org");
    assertThat(
            rest.exchange(
                    "/api/eigene-angaben",
                    HttpMethod.PUT,
                    new HttpEntity<>(rumpf, Stand.aktuell(chefin, jdbc, "eigene_angaben", 1L)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  private static Map<String, Object> firmenrumpf(final @Nullable String ort, final String land) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("name", "Adler AG");
    rumpf.put("strasse", "Hauptstrasse 1");
    rumpf.put("plz", "28195");
    rumpf.put("ort", ort);
    rumpf.put("land", land);
    rumpf.put("steuernummer", null);
    rumpf.put("umsatzsteuerId", null);
    return rumpf;
  }

  private long firmaAnlegen(final String ort, final String land) {
    rest.exchange(
        "/api/firmen",
        HttpMethod.POST,
        new HttpEntity<>(firmenrumpf(ort, land), ich),
        String.class);
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT id FROM firma WHERE name = ?", Long.class, "Adler AG"))
        .longValue();
  }

  private void firmaSetzen(final @Nullable String ort, final String land) {
    assertThat(
            rest.exchange(
                    "/api/firmen/" + firmaId,
                    HttpMethod.PUT,
                    new HttpEntity<>(
                        firmenrumpf(ort, land), Stand.aktuell(ich, jdbc, "firma", firmaId)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  private long ansprechpartner(final String vorname, final String nachname) {
    return Objects.requireNonNull(
            rest.exchange(
                    "/api/firmen/" + firmaId + "/ansprechpartner",
                    HttpMethod.POST,
                    new HttpEntity<>(Map.of("vorname", vorname, "nachname", nachname), ich),
                    AnsprechpartnerResponse.class)
                .getBody())
        .id();
  }

  private long angebotAnlegen() {
    return Objects.requireNonNull(
            rest.exchange(
                    "/api/firmen/" + firmaId + "/angebote",
                    HttpMethod.POST,
                    new HttpEntity<>(Map.of("titel", "Website-Relaunch"), ich),
                    AngebotResponse.class)
                .getBody())
        .id();
  }

  /** Ein angelegtes Angebot vom 02.11.2026, gueltig bis 30.11.2026, mit zwei Positionen. */
  private long angebotMitZweiPositionen(final String einzelpreis) {
    final long angebotId = angebotAnlegen();
    positionenSetzen(angebotId, einzelpreis, null, ich);
    return angebotId;
  }

  /*
   * Die Maske speichert das Angebot mit 10 und 2,5 Stunden zum genannten Preis. Die erste Position
   * behaelt ihre Kennung, sonst gaebe es neue Positionen statt geaenderter.
   */
  private void positionenSetzen(
      final long angebotId,
      final String einzelpreis,
      final @Nullable Boolean intern,
      final HttpHeaders sitzung) {
    assertThat(
            rest.exchange(
                    "/api/angebote/" + angebotId,
                    HttpMethod.PUT,
                    new HttpEntity<>(
                        angebotsrumpf(einzelpreis, intern, null, positionsIds(angebotId)),
                        Stand.aktuell(sitzung, jdbc, "angebot", angebotId)),
                    String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  private List<@Nullable Long> positionsIds(final long angebotId) {
    final List<@Nullable Long> ids =
        new ArrayList<>(
            jdbc.queryForList(
                "SELECT id FROM angebot_position WHERE angebot_id = ? ORDER BY position",
                Long.class,
                Long.valueOf(angebotId)));
    while (ids.size() < 2) {
      ids.add(null);
    }
    return ids;
  }

  private Map<String, Object> angebotsrumpf(
      final String einzelpreis, final @Nullable Boolean intern) {
    return angebotsrumpf(einzelpreis, intern, null, List.of());
  }

  private Map<String, Object> angebotsrumpf(
      final String einzelpreis, final @Nullable Boolean intern, final @Nullable Long anna) {
    return angebotsrumpf(einzelpreis, intern, anna, List.of());
  }

  private static Map<String, Object> angebotsrumpf(
      final String einzelpreis,
      final @Nullable Boolean intern,
      final @Nullable Long ansprechpartnerId,
      final List<@Nullable Long> ids) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("angebotDatum", "2026-11-02");
    rumpf.put("gueltigBis", "2026-11-30");
    rumpf.put("titel", "Website-Relaunch");
    rumpf.put("ansprechpartnerId", ansprechpartnerId);
    rumpf.put("beschreibung", "Neugestaltung der Website");
    rumpf.put("intern", intern);
    rumpf.put(
        "positionen",
        List.of(
            position(ids.isEmpty() ? null : ids.get(0), "Konzeption", "10.00", einzelpreis),
            position(ids.size() < 2 ? null : ids.get(1), "Umsetzung", "2.50", einzelpreis)));
    return rumpf;
  }

  private static Map<String, Object> position(
      final @Nullable Long id,
      final String bezeichnung,
      final String menge,
      final String einzelpreis) {
    final Map<String, Object> position = new LinkedHashMap<>();
    position.put("id", id);
    position.put("bezeichnung", bezeichnung);
    position.put("abrechnungsmodus", "AUFWAND");
    position.put("menge", menge);
    position.put("einheit", "STUNDE");
    position.put("einzelpreis", einzelpreis);
    // Leistungsjahr und Monat stehen nicht im Dokument (Kriterium 3); darum auffaellige Werte.
    position.put("leistungsjahr", Integer.valueOf(2025));
    position.put("leistungsmonat", Integer.valueOf(1));
    return position;
  }
}
