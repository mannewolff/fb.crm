package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Stand;
import org.mwolff.fbcrm.auth.Anmeldung;
import org.mwolff.fbcrm.auth.domain.SecretHasher;
import org.mwolff.fbcrm.common.Geschaeftszone;
import org.mwolff.fbcrm.common.StellbareUhr;
import org.mwolff.fbcrm.rechnung.application.ErinnerungsangabenFehlen;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.web.RechnungResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungenUebersichtResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungseinstellungenResponse;
import org.mwolff.fbcrm.rechnung.web.ZahlungserinnerungResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import software.amazon.awssdk.core.exception.SdkClientException;

/**
 * Die Zahlungserinnerung über HTTP, mit Sitzungen mehrerer Rollen und gegen echte PostgreSQL- und
 * MinIO-Instanzen (Issue #604; Plan #597, E2, E3, E4, E9, E10, E11, E13, E14; fachliche Quelle
 * #511).
 *
 * <p>Hier stehen die sechs Szenarien der fachlichen Quelle und die Grenzfälle aus der Verifizierung
 * des Plans. Ob eine Erinnerung entsteht, was ihr Dokument nennt und was die Übersicht zeigt,
 * entscheidet der Server; die Oberfläche zeigt es nur.
 *
 * <p><b>Die Uhr ist stellbar</b> ({@link StellbareUhr}, Plan #587, E16): Alle Sitzungen entstehen,
 * solange sie läuft; danach stellt jeder Fall „heute" auf einen festen Zeitpunkt und lässt sie am
 * Ende wieder laufen. Die gestellten Rechnungen entstehen direkt in der Datenbank wie in {@link
 * FaelligkeitIT}: Gegenstand ist die Erinnerung, nicht der Weg des Stellens. Jeder Wechsel des
 * Zustands dagegen geht über den echten Weg mit {@code If-Match}.
 *
 * <p><b>Der Speicher ist ein Spion</b> ({@link MockitoSpyBean}): Er legt in jedem Fall echt in
 * MinIO ab, und nur der Fall „Ablage scheitert" lässt ihn einmal scheitern — wie in {@link
 * RechnungStornoGrenzfaelleIT}, ohne den geteilten Container anzuhalten.
 */
class ZahlungserinnerungIT extends AbstractIntegrationTest {

  private static final String TABELLE = "rechnung";
  private static final String RECHNUNGEN = "/api/rechnungen";
  private static final String STARTSEITE = "/api/startseite";
  private static final String FORECAST = "/api/startseite/forecast";
  private static final String JAHRESABSCHLUESSE = "/api/jahresabschluesse";
  private static final String SCHLUESSELKOPF = "Idempotency-Key";

  private static final String NUMMER = "RE-2026-0042";
  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 10, 1);
  private static final LocalDate FAELLIG = LocalDate.of(2026, 10, 15);
  private static final LocalDate ERSTE = LocalDate.of(2026, 11, 18);
  private static final LocalDate ZWEITE = LocalDate.of(2026, 12, 2);
  private static final int VIERZEHN_TAGE = 14;
  private static final int NETTO = 1000;

  private static final String NICHT_UEBERFAELLIG =
      "Für diese Rechnung entsteht keine Zahlungserinnerung, sie ist nicht überfällig.";
  private static final String ANDERE_RECHNUNG = "Diese Anfrage gehört zu einer anderen Rechnung.";

  /** Die Uhr der Anwendung in diesem Kontext; ersetzt die Bean {@code clock} aus TimeConfig. */
  @TestBean(name = "clock", methodName = "org.mwolff.fbcrm.common.StellbareUhr#stellbareUhr")
  private Clock uhr;

  @MockitoSpyBean private DokumentSpeicher dokumente;

  private final TestRestTemplate rest;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  /** Die Geschäftsleitung: eigene Angaben, Einstellungen, Briefpapier. */
  private HttpHeaders chef = new HttpHeaders();

  /** Die handelnde Person der Fälle, als Employee angemeldet. */
  private HttpHeaders sitzung = new HttpHeaders();

  /** ReadOnly. */
  private HttpHeaders lea = new HttpHeaders();

  /** Die Kollegin, als Employee angemeldet. */
  private HttpHeaders anna = new HttpHeaders();

  private long firmaId;

  @Autowired
  ZahlungserinnerungIT(
      final TestRestTemplate rest, final SecretHasher hasher, final JdbcTemplate jdbc) {
    this.rest = rest;
    this.hasher = hasher;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereDenBestandUndMeldeAn() {
    uhr().laufeWeiter();
    jdbc.execute(
        "TRUNCATE arbeitszeit, rechnung_position, rechnung, rechnung_nachgetragen,"
            + " angebot_position, angebot, ansprechpartner, firma RESTART IDENTITY CASCADE");
    jdbc.execute("DELETE FROM rechnung_nummernkreis");
    jdbc.execute("DELETE FROM rechnung_einstellungen");
    jdbc.execute("INSERT INTO rechnung_einstellungen DEFAULT VALUES");
    jdbc.execute("DELETE FROM briefbogen");
    jdbc.execute("INSERT INTO briefbogen DEFAULT VALUES");
    leereKonten(jdbc);
    chef = konto("manne@example.org", "Manne", "C_LEVEL");
    sitzung = konto("ich@example.org", "Ich", "EMPLOYEE");
    lea = konto("lea@example.org", "Lea", "READ_ONLY");
    anna = konto("anna@example.org", "Anna", "EMPLOYEE");
    eigeneAngabenSetzen("Am Deich 2");
    firmaId =
        Objects.requireNonNull(
                jdbc.queryForObject(
                    "INSERT INTO firma (name) VALUES ('Adler AG') RETURNING id", Long.class))
            .longValue();
  }

  @AfterEach
  void laesstDieUhrWiederLaufen() {
    uhr().laufeWeiter();
  }

  // ---------------------------------------------------------------- Szenarien

  @Test
  @DisplayName("Szenario: Erste Zahlungserinnerung zu einer überfälligen Rechnung")
  void szenarioErsteZahlungserinnerungZuEinerUeberfaelligenRechnung() throws IOException {
    // Given — als Employee; RE-2026-0042 vom 01.10.2026 über 1.190,00 €, fällig am 15.10.2026.
    final long id = re0042();
    heuteIst(ERSTE);
    final long version = rechnung(id).version();

    // When — am 18.11.2026 „Zahlungserinnerung erzeugen".
    final ResponseEntity<ZahlungserinnerungResponse> antwort =
        erzeuge(sitzung, id, UUID.randomUUID(), ZahlungserinnerungResponse.class);

    // Then — ein Eintrag vom 18.11.2026.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    final ZahlungserinnerungResponse eintrag = Objects.requireNonNull(antwort.getBody());
    assertThat(eintrag.datum()).isEqualTo(ERSTE);
    assertThat(liste(sitzung, id))
        .extracting(ZahlungserinnerungResponse::id, ZahlungserinnerungResponse::datum)
        .containsExactly(tuple(eintrag.id(), ERSTE));

    // And — das PDF nennt Nummer, Rechnungsdatum, Fälligkeit, Betrag und Frist.
    final String text = text(inhalt(sitzung, id, eintrag.id()));
    assertThat(text)
        .contains("Zahlungserinnerung")
        .contains(NUMMER)
        .contains("01.10.2026")
        .contains("15.10.2026")
        .contains("1.190,00 €")
        .contains("bis zum 25.11.2026");

    // And — weiter „Gestellt", überfällig seit dem 15.10.2026, auf demselben Stand.
    final RechnungResponse danach = rechnung(id);
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(danach.ueberfaellig()).isTrue();
    assertThat(danach.faelligAm()).isEqualTo(FAELLIG);
    assertThat(danach.version()).isEqualTo(version);
  }

  @Test
  @DisplayName("Szenario: Zweite Erinnerung zwei Wochen später")
  void szenarioZweiteErinnerungZweiWochenSpaeter() throws IOException {
    // Given — eine Erinnerung vom 18.11.2026, die Rechnung ist weiter überfällig.
    final long id = re0042();
    heuteIst(ERSTE);
    erzeugt(sitzung, id);

    // When — am 02.12.2026 erneut.
    heuteIst(ZWEITE);
    erzeugt(sitzung, id);

    // Then — zwei Einträge, der vom 02.12.2026 zuoberst.
    final List<ZahlungserinnerungResponse> eintraege = liste(sitzung, id);
    assertThat(eintraege)
        .extracting(ZahlungserinnerungResponse::datum)
        .containsExactly(ZWEITE, ERSTE);

    // And — beide Dokumente tragen die Überschrift „Zahlungserinnerung".
    for (final ZahlungserinnerungResponse eintrag : eintraege) {
      assertThat(text(inhalt(sitzung, id, eintrag.id())))
          .contains("Zahlungserinnerung")
          .doesNotContain("Mahnung");
    }

    // And — die Übersicht nennt „erinnert am 02.12.2026".
    assertThat(zeile(NUMMER).erinnertAm()).isEqualTo(ZWEITE);
  }

  @Test
  @DisplayName("Szenario: Noch nicht überfällig")
  void szenarioNochNichtUeberfaellig() {
    // Given — eine gestellte Rechnung, heute fällig.
    final long id = re0042();
    heuteIst(FAELLIG);

    // When
    final ResponseEntity<JsonNode> antwort =
        erzeuge(sitzung, id, UUID.randomUUID(), JsonNode.class);

    // Then — abgewiesen, keine Erinnerung.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(detail(antwort)).isEqualTo(NICHT_UEBERFAELLIG);
    assertThat(rechnung(id).ueberfaellig()).isFalse();
    assertThat(anzahlErinnerungen()).isZero();
  }

  @Test
  @DisplayName("Szenario: Rechnung wird nach der Erinnerung bezahlt")
  void szenarioRechnungWirdNachDerErinnerungBezahlt() {
    // Given — eine Erinnerung vom 18.11.2026.
    final long id = re0042();
    heuteIst(ERSTE);
    final ZahlungserinnerungResponse eintrag = erzeugt(sitzung, id);
    final byte[] vorher = inhalt(sitzung, id, eintrag.id());

    // When — als bezahlt markiert.
    assertThat(zustand(sitzung, id, Rechnungszustand.BEZAHLT, ERSTE).getStatusCode())
        .isEqualTo(HttpStatus.OK);

    // Then — die Erinnerung steht weiter da und lädt Byte für Byte gleich.
    assertThat(liste(sitzung, id))
        .extracting(ZahlungserinnerungResponse::id)
        .containsExactly(eintrag.id());
    assertThat(inhalt(sitzung, id, eintrag.id())).isEqualTo(vorher);

    // And — erzeugen geht nicht mehr.
    final ResponseEntity<JsonNode> nochmal =
        erzeuge(sitzung, id, UUID.randomUUID(), JsonNode.class);
    assertThat(nochmal.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(detail(nochmal)).isEqualTo(NICHT_UEBERFAELLIG);
    assertThat(anzahlErinnerungen()).isEqualTo(1);

    // And — die Übersicht nennt kein „erinnert am".
    assertThat(zeile(NUMMER).erinnertAm()).isNull();
  }

  @Test
  @DisplayName("Szenario: ReadOnly sieht, erzeugt aber nicht")
  void szenarioReadOnlySiehtErzeugtAberNicht() {
    // Given — eine überfällige Rechnung mit einer Erinnerung.
    final long id = re0042();
    heuteIst(ERSTE);
    final ZahlungserinnerungResponse eintrag = erzeugt(sitzung, id);

    // When — ReadOnly liest Liste und Dokument.
    final List<ZahlungserinnerungResponse> gesehen = liste(lea, id);
    final ResponseEntity<byte[]> geladen = dokument(lea, id, eintrag.id());

    // Then
    assertThat(gesehen).extracting(ZahlungserinnerungResponse::id).containsExactly(eintrag.id());
    assertThat(geladen.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(geladen.getBody()).isEqualTo(inhalt(sitzung, id, eintrag.id()));
    assertThat(zeile(NUMMER).erinnertAm()).isEqualTo(ERSTE);

    // And — erzeugen ist ReadOnly verwehrt, auch an der Oberfläche vorbei.
    final ResponseEntity<String> versuch = erzeuge(lea, id, UUID.randomUUID(), String.class);
    assertThat(versuch.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(anzahlErinnerungen()).isEqualTo(1);
  }

  @Test
  @DisplayName("Szenario: Inzwischen bezahlt")
  void szenarioInzwischenBezahlt() {
    // Given — die Seite ist offen; Anna markiert die Rechnung danach als bezahlt.
    final long id = re0042();
    heuteIst(ERSTE);
    final HttpHeaders geoeffnet = Stand.aktuell(sitzung, jdbc, TABELLE, id);
    assertThat(zustand(anna, id, Rechnungszustand.BEZAHLT, ERSTE).getStatusCode())
        .isEqualTo(HttpStatus.OK);

    // When — auf dem geöffneten Stand.
    final ResponseEntity<JsonNode> antwort =
        erzeugeAufStand(geoeffnet, id, UUID.randomUUID(), JsonNode.class);

    // Then — keine Erinnerung; die Meldung nennt Anna und die Zeit.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    final JsonNode konflikt = Objects.requireNonNull(antwort.getBody()).path("konflikt");
    assertThat(konflikt.path("art").asText()).isEqualTo("veraltet");
    assertThat(konflikt.path("geaendertVon").asText()).isEqualTo("Anna");
    assertThat(konflikt.path("geaendertAm").asText()).isNotBlank();
    assertThat(anzahlErinnerungen()).isZero();

    // And — neu geladen zeigt die Seite „Bezahlt".
    assertThat(rechnung(id).zustand()).isEqualTo(Rechnungszustand.BEZAHLT);
  }

  // ---------------------------------------------------------------- Grenzfälle

  @Test
  void schluessel_zweimalAnDerselbenRechnung_thenEineZeile_anEinerAnderen_thenKonflikt() {
    // Given — Plan #597, E2.
    final long id = re0042();
    final long andere = gestellt("RE-2026-0043", RECHNUNGSDATUM);
    heuteIst(ERSTE);
    final UUID schluessel = UUID.randomUUID();

    // When
    final ResponseEntity<ZahlungserinnerungResponse> erste =
        erzeuge(sitzung, id, schluessel, ZahlungserinnerungResponse.class);
    final ResponseEntity<ZahlungserinnerungResponse> wiederholt =
        erzeuge(sitzung, id, schluessel, ZahlungserinnerungResponse.class);
    final ResponseEntity<JsonNode> fremd = erzeuge(sitzung, andere, schluessel, JsonNode.class);

    // Then — genau eine Zeile; die Wiederholung antwortet 200 mit derselben Kennung.
    assertThat(erste.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(wiederholt.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(wiederholt.getBody()).id())
        .isEqualTo(Objects.requireNonNull(erste.getBody()).id());
    assertThat(fremd.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(detail(fremd)).isEqualTo(ANDERE_RECHNUNG);
    assertThat(anzahlErinnerungen()).isEqualTo(1);
    assertThat(liste(sitzung, andere)).isEmpty();
  }

  @Test
  void zweiSchluesselAmSelbenTag_thenZweiZeilenMitVerschiedenerUhrzeitUndGleichemDateinamen() {
    // Given — #511, Kriterien 7 und 8.
    final long id = re0042();
    heuteUm(ERSTE, LocalTime.of(10, 0));
    final ZahlungserinnerungResponse zehn = erzeugt(sitzung, id);

    // When
    heuteUm(ERSTE, LocalTime.of(10, 5));
    final ZahlungserinnerungResponse fuenfNach = erzeugt(sitzung, id);

    // Then
    assertThat(anzahlErinnerungen()).isEqualTo(2);
    assertThat(fuenfNach.erstelltAm()).isAfter(zehn.erstelltAm());
    assertThat(fuenfNach.datum()).isEqualTo(zehn.datum());
    assertThat(fuenfNach.dateiname())
        .isEqualTo(zehn.dateiname())
        .isEqualTo("Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf");
    assertThat(liste(sitzung, id))
        .extracting(ZahlungserinnerungResponse::id)
        .containsExactly(fuenfNach.id(), zehn.id());
  }

  @Test
  void erzeugen_thenNaechsteNummerStartseiteUndJahresabschlussUnveraendert() {
    // Given — #511, Kriterien 7, 10 und 13.
    final long id = re0042();
    heuteIst(ERSTE);
    final int nummerVorher = naechsteNummer();
    final List<String> zahlenVorher = zahlen();

    // When
    erzeugt(sitzung, id);

    // Then
    assertThat(naechsteNummer()).isEqualTo(nummerVorher);
    assertThat(zahlen()).isEqualTo(zahlenVorher);
  }

  @Test
  void herunterladen_nachGeaendertemBriefpapierUndEigenenAngaben_thenDieselbenBytes()
      throws IOException {
    // Given — #511, Kriterium 9; Plan #597, E13.
    final long id = re0042();
    heuteIst(ERSTE);
    final ZahlungserinnerungResponse eintrag = erzeugt(sitzung, id);
    final byte[] vorher = inhalt(sitzung, id, eintrag.id());

    // When — Briefpapier hochgeladen, Anschrift geändert.
    assertThat(ladeBriefpapierHoch().getStatusCode()).isEqualTo(HttpStatus.OK);
    eigeneAngabenSetzen("Neuer Weg 9");
    final byte[] danach = inhalt(sitzung, id, eintrag.id());

    // Then — dasselbe Dokument.
    assertThat(danach).isEqualTo(vorher);
    assertThat(text(danach)).contains("Am Deich 2").doesNotContain("Neuer Weg 9");
  }

  @Test
  void eigeneAngaben_ohneNameIbanUndStrasse_thenUnprocessableMitAllenDreiFeldern() {
    // Given — #511, Kriterium 16; Plan #597, E8.
    final long id = re0042();
    heuteIst(ERSTE);
    jdbc.update("UPDATE eigene_angaben SET name = NULL, iban = NULL, strasse = NULL");

    // When
    final ResponseEntity<JsonNode> antwort =
        erzeuge(sitzung, id, UUID.randomUUID(), JsonNode.class);

    // Then — jede fehlende Angabe genannt, nichts erzeugt.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(detail(antwort)).isEqualTo(ErinnerungsangabenFehlen.MELDUNG);
    final List<String> felder = new ArrayList<>();
    Objects.requireNonNull(antwort.getBody())
        .path("fieldErrors")
        .fieldNames()
        .forEachRemaining(felder::add);
    assertThat(felder).containsExactlyInAnyOrder("name", "strasse", "iban");
    assertThat(anzahlErinnerungen()).isZero();
  }

  @Test
  void ablage_scheitert_thenKeineZeile_undDerNaechsteVersuchGelingt() {
    // Given — #511, Kriterium 16; Plan #597, E3.
    final long id = re0042();
    heuteIst(ERSTE);
    doThrow(SdkClientException.create("Der Objektspeicher antwortet nicht."))
        .doCallRealMethod()
        .when(dokumente)
        .lege(anyLong(), any());
    final UUID schluessel = UUID.randomUUID();

    // When
    final ResponseEntity<String> gescheitert = erzeuge(sitzung, id, schluessel, String.class);

    // Then — keine Zeile, keine Erinnerung in der Liste.
    assertThat(gescheitert.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(anzahlErinnerungen()).isZero();
    assertThat(liste(sitzung, id)).isEmpty();
    assertThat(zeile(NUMMER).erinnertAm()).isNull();

    // And — derselbe Klick erneut gelingt.
    assertThat(erzeuge(sitzung, id, schluessel, String.class).getStatusCode())
        .isEqualTo(HttpStatus.CREATED);
    assertThat(anzahlErinnerungen()).isEqualTo(1);
  }

  @Test
  void abgeschriebenStorniertStornorechnungUndEntwurf_thenKonfliktOhneZeile() {
    // Given — #511, Kriterium 1: fällig lange vor heute, aber keine ist offen.
    final long abgeschrieben =
        rechnungIn(Rechnungszustand.ABGESCHRIEBEN, "RE-A", RECHNUNGSDATUM, null);
    final long storniert = rechnungIn(Rechnungszustand.STORNIERT, "RE-S", RECHNUNGSDATUM, null);
    final long stornorechnung =
        rechnungIn(
            Rechnungszustand.STORNORECHNUNG, "RE-SR", RECHNUNGSDATUM, Long.valueOf(storniert));
    final long entwurf = entwurf();
    heuteIst(ERSTE);

    // When / Then
    for (final long id : new long[] {abgeschrieben, storniert, stornorechnung, entwurf}) {
      final ResponseEntity<JsonNode> antwort =
          erzeuge(sitzung, id, UUID.randomUUID(), JsonNode.class);
      assertThat(antwort.getStatusCode()).as("Rechnung %d", id).isEqualTo(HttpStatus.CONFLICT);
      assertThat(detail(antwort)).as("Rechnung %d", id).isEqualTo(NICHT_UEBERFAELLIG);
    }
    assertThat(anzahlErinnerungen()).isZero();
  }

  @Test
  void geloeschteRechnung_thenKonfliktGeloeschtOhneZeile() {
    // Given — Plan #597, E3: die Seite eines Entwurfs ist offen, danach wird er gelöscht.
    final long id = entwurf();
    heuteIst(ERSTE);
    final HttpHeaders geoeffnet = Stand.aktuell(sitzung, jdbc, TABELLE, id);
    assertThat(
            rest.exchange(
                    RECHNUNGEN + "/" + id,
                    HttpMethod.DELETE,
                    new HttpEntity<>(null, Stand.aktuell(anna, jdbc, TABELLE, id)),
                    String.class)
                .getStatusCode()
                .is2xxSuccessful())
        .isTrue();

    // When
    final ResponseEntity<JsonNode> antwort =
        erzeugeAufStand(geoeffnet, id, UUID.randomUUID(), JsonNode.class);

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    final JsonNode konflikt = Objects.requireNonNull(antwort.getBody()).path("konflikt");
    assertThat(konflikt.path("art").asText()).isEqualTo("gelöscht");
    assertThat(konflikt.path("geaendertVon").asText()).isEqualTo("Anna");
    assertThat(anzahlErinnerungen()).isZero();
  }

  @Test
  void zurueckAufGestellt_thenWiederErzeugbarUndDieFrueherenBleiben() {
    // Given — #511, Kriterium 11: erinnert, bezahlt, zurück auf gestellt.
    final long id = re0042();
    heuteIst(ERSTE);
    final ZahlungserinnerungResponse frueher = erzeugt(sitzung, id);
    assertThat(zustand(sitzung, id, Rechnungszustand.BEZAHLT, ERSTE).getStatusCode())
        .isEqualTo(HttpStatus.OK);
    heuteIst(ZWEITE);
    assertThat(zustand(sitzung, id, Rechnungszustand.GESTELLT, null).getStatusCode())
        .isEqualTo(HttpStatus.OK);

    // When
    final ZahlungserinnerungResponse neu = erzeugt(sitzung, id);

    // Then
    assertThat(liste(sitzung, id))
        .extracting(ZahlungserinnerungResponse::id)
        .containsExactly(neu.id(), frueher.id());
    assertThat(zeile(NUMMER).erinnertAm()).isEqualTo(ZWEITE);
  }

  @Test
  void heute_um2330Utc_thenIstInBerlinDerFolgetagFuerDatumFristUndDateiname() throws IOException {
    // Given — #511, Kriterium 3; Plan #597, E14: in UTC noch der 18., in Berlin schon der 19.
    final long id = re0042();
    uhr().stelleAuf(Instant.parse("2026-11-18T23:30:00Z"));

    // When
    final ZahlungserinnerungResponse eintrag = erzeugt(sitzung, id);

    // Then
    final LocalDate neunzehnter = LocalDate.of(2026, 11, 19);
    assertThat(eintrag.datum()).isEqualTo(neunzehnter);
    assertThat(eintrag.dateiname()).isEqualTo("Zahlungserinnerung-RE-2026-0042-2026-11-19.pdf");
    final ResponseEntity<byte[]> dokument = dokument(sitzung, id, eintrag.id());
    assertThat(dokument.getHeaders().getContentDisposition().getFilename())
        .isEqualTo(eintrag.dateiname());
    assertThat(text(Objects.requireNonNull(dokument.getBody())))
        .contains("19.11.2026")
        .contains("bis zum 26.11.2026");
  }

  @Test
  void fremdeOderUnbekannteKennung_thenNotFound() {
    // Given — Plan #597, E4.
    final long id = re0042();
    final long andere = gestellt("RE-2026-0043", RECHNUNGSDATUM);
    heuteIst(ERSTE);
    final ZahlungserinnerungResponse fremd = erzeugt(sitzung, andere);
    final long unbekannt = 999_999L;

    // When / Then — die Erinnerung einer anderen Rechnung unter fremder Kennung.
    assertThat(dokument(sitzung, id, fremd.id()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

    // When / Then — Liste und Dokument zu einer unbekannten Rechnung.
    assertThat(
            rest.exchange(
                    pfad(unbekannt), HttpMethod.GET, new HttpEntity<>(null, sitzung), String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(dokument(sitzung, unbekannt, fremd.id()).getStatusCode())
        .isEqualTo(HttpStatus.NOT_FOUND);
  }

  @Test
  void dokument_thenAlsAnhangMitSandboxRegel() {
    // Given — Plan #597, E4.
    final long id = re0042();
    heuteIst(ERSTE);
    final ZahlungserinnerungResponse eintrag = erzeugt(sitzung, id);

    // When
    final ResponseEntity<byte[]> antwort = dokument(sitzung, id, eintrag.id());

    // Then
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(antwort.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
    final ContentDisposition anhang = antwort.getHeaders().getContentDisposition();
    assertThat(anhang.isAttachment()).isTrue();
    assertThat(anhang.getFilename()).isEqualTo("Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf");
    assertThat(antwort.getHeaders().getFirst("Content-Security-Policy")).isEqualTo("sandbox");
  }

  // ---------------------------------------------------------------- Uhr

  private StellbareUhr uhr() {
    return (StellbareUhr) uhr;
  }

  /** Stellt „heute" auf Mittag des genannten Tages nach deutscher Zeit. */
  private void heuteIst(final LocalDate tag) {
    heuteUm(tag, LocalTime.NOON);
  }

  private void heuteUm(final LocalDate tag, final LocalTime zeit) {
    uhr().stelleAuf(tag.atTime(zeit).atZone(Geschaeftszone.ZONE).toInstant());
  }

  // ---------------------------------------------------------------- Helfer: Erinnerungen

  private static String pfad(final long rechnungId) {
    return RECHNUNGEN + "/" + rechnungId + "/zahlungserinnerungen";
  }

  /** Erzeugt auf dem aktuellen Stand der Rechnung. */
  private <T> ResponseEntity<T> erzeuge(
      final HttpHeaders kopf, final long id, final UUID schluessel, final Class<T> typ) {
    return erzeugeAufStand(Stand.aktuell(kopf, jdbc, TABELLE, id), id, schluessel, typ);
  }

  private <T> ResponseEntity<T> erzeugeAufStand(
      final HttpHeaders stand, final long id, final UUID schluessel, final Class<T> typ) {
    final HttpHeaders kopf = new HttpHeaders();
    kopf.putAll(stand);
    kopf.set(SCHLUESSELKOPF, schluessel.toString());
    return rest.exchange(pfad(id), HttpMethod.POST, new HttpEntity<>(null, kopf), typ);
  }

  /** Erzeugt und verlangt eine neue Erinnerung. */
  private ZahlungserinnerungResponse erzeugt(final HttpHeaders kopf, final long id) {
    final ResponseEntity<ZahlungserinnerungResponse> antwort =
        erzeuge(kopf, id, UUID.randomUUID(), ZahlungserinnerungResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return Objects.requireNonNull(antwort.getBody());
  }

  private List<ZahlungserinnerungResponse> liste(final HttpHeaders kopf, final long id) {
    final ResponseEntity<ZahlungserinnerungResponse[]> antwort =
        rest.exchange(
            pfad(id),
            HttpMethod.GET,
            new HttpEntity<>(null, kopf),
            ZahlungserinnerungResponse[].class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Arrays.asList(Objects.requireNonNull(antwort.getBody()));
  }

  private ResponseEntity<byte[]> dokument(
      final HttpHeaders kopf, final long id, final long erinnerungId) {
    return rest.exchange(
        pfad(id) + "/" + erinnerungId + "/dokument",
        HttpMethod.GET,
        new HttpEntity<>(null, kopf),
        byte[].class);
  }

  private byte[] inhalt(final HttpHeaders kopf, final long id, final long erinnerungId) {
    final ResponseEntity<byte[]> antwort = dokument(kopf, id, erinnerungId);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    return Objects.requireNonNull(antwort.getBody());
  }

  private int anzahlErinnerungen() {
    return Objects.requireNonNull(
            jdbc.queryForObject("SELECT count(*) FROM rechnung_zahlungserinnerung", Integer.class))
        .intValue();
  }

  private static String detail(final ResponseEntity<JsonNode> antwort) {
    return Objects.requireNonNull(antwort.getBody()).path("detail").asText();
  }

  /** Der Text des Dokuments, jeder Zeilenumbruch und Leerraum zu einem Leerzeichen. */
  private static String text(final byte[] pdf) throws IOException {
    try (PDDocument dokument = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(dokument).replaceAll("[\\s\\u00a0]+", " ");
    }
  }

  // ---------------------------------------------------------------- Helfer: Rechnung

  private RechnungResponse rechnung(final long id) {
    return Objects.requireNonNull(
        rest.exchange(
                RECHNUNGEN + "/" + id,
                HttpMethod.GET,
                new HttpEntity<>(null, sitzung),
                RechnungResponse.class)
            .getBody());
  }

  private RechnungenUebersichtResponse.Zeile zeile(final String nummer) {
    return Objects.requireNonNull(
            rest.exchange(
                    RECHNUNGEN,
                    HttpMethod.GET,
                    new HttpEntity<>(null, sitzung),
                    RechnungenUebersichtResponse.class)
                .getBody())
        .rechnungen()
        .stream()
        .filter(zeile -> nummer.equals(zeile.nummer()))
        .findFirst()
        .orElseThrow();
  }

  /** Ein Wechsel des Zustands auf dem aktuellen Stand der Zeile (Plan #415, E3). */
  private ResponseEntity<String> zustand(
      final HttpHeaders kopf,
      final long id,
      final Rechnungszustand ziel,
      final @Nullable LocalDate bezahltAm) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("zustand", ziel.name());
    if (bezahltAm != null) {
      rumpf.put("bezahltAm", bezahltAm.toString());
    }
    return rest.exchange(
        RECHNUNGEN + "/" + id + "/zustand",
        HttpMethod.PUT,
        new HttpEntity<>(rumpf, Stand.aktuell(kopf, jdbc, TABELLE, id)),
        String.class);
  }

  /** {@code RE-2026-0042} vom 01.10.2026 über 1.190,00 €, 14 Tage Zahlungsziel. */
  private long re0042() {
    return gestellt(NUMMER, RECHNUNGSDATUM);
  }

  private long gestellt(final String nummer, final LocalDate rechnungDatum) {
    return rechnungIn(Rechnungszustand.GESTELLT, nummer, rechnungDatum, null);
  }

  /**
   * Eine festgeschriebene Rechnung über eine Position zu {@value #NETTO} € netto und 19 %, direkt
   * in der Datenbank wie in {@link FaelligkeitIT}.
   */
  private long rechnungIn(
      final Rechnungszustand zustand,
      final String nummer,
      final LocalDate rechnungDatum,
      final @Nullable Long stornoZu) {
    final long angebotId = angebot(rechnungDatum);
    final long rechnungId =
        Objects.requireNonNull(
                jdbc.queryForObject(
                    """
                    INSERT INTO rechnung (angebot_id, zustand, rechnung_datum, nummer, steuersatz,
                                          zahlungsziel_tage, gestellt_am, empfaenger_firma,
                                          empfaenger_strasse, empfaenger_plz, empfaenger_ort,
                                          absender_name, storno_zu_id)
                    VALUES (?, ?, ?, ?, 19.00, ?, now(), 'Adler AG', 'Hauptstrasse 1', '28195',
                            'Bremen', 'Manfred Wolff', ?)
                    RETURNING id
                    """,
                    Long.class,
                    Long.valueOf(angebotId),
                    zustand.name(),
                    rechnungDatum,
                    nummer,
                    Integer.valueOf(VIERZEHN_TAGE),
                    stornoZu))
            .longValue();
    position(rechnungId, angebotId, zustand == Rechnungszustand.STORNORECHNUNG ? -1 : 1);
    return rechnungId;
  }

  /** Ein Entwurf ohne Nummer und ohne Fälligkeit. */
  private long entwurf() {
    final long angebotId = angebot(RECHNUNGSDATUM);
    final long rechnungId =
        Objects.requireNonNull(
                jdbc.queryForObject(
                    """
                    INSERT INTO rechnung (angebot_id, zustand, rechnung_datum)
                    VALUES (?, 'ENTWURF', ?) RETURNING id
                    """,
                    Long.class,
                    Long.valueOf(angebotId),
                    RECHNUNGSDATUM))
            .longValue();
    position(rechnungId, angebotId, 1);
    return rechnungId;
  }

  private long angebot(final LocalDate datum) {
    return Objects.requireNonNull(
            jdbc.queryForObject(
                """
                INSERT INTO angebot (firma_id, status, angebot_datum)
                VALUES (?, 'BESTELLT', ?) RETURNING id
                """,
                Long.class,
                Long.valueOf(firmaId),
                datum))
        .longValue();
  }

  private void position(final long rechnungId, final long angebotId, final int menge) {
    final Long angebotPositionId =
        jdbc.queryForObject(
            """
            INSERT INTO angebot_position
                (angebot_id, position, bezeichnung, abrechnungsmodus, menge, einheit, einzelpreis,
                 leistungsjahr)
            VALUES (?, 1, 'Beratung', 'AUFWAND', 1, 'STUNDE', ?, 2026) RETURNING id
            """,
            Long.class,
            Long.valueOf(angebotId),
            Integer.valueOf(NETTO));
    jdbc.update(
        """
        INSERT INTO rechnung_position (rechnung_id, angebot_position_id, position, bezeichnung,
                                       einheit, menge, einzelpreis)
        VALUES (?, ?, 1, 'Beratung', 'STUNDE', ?, ?)
        """,
        Long.valueOf(rechnungId),
        angebotPositionId,
        Integer.valueOf(menge),
        Integer.valueOf(NETTO));
  }

  // ---------------------------------------------------------------- Helfer: Konten und Angaben

  private HttpHeaders konto(final String email, final String anzeigename, final String rolle) {
    jdbc.update(
        "INSERT INTO account (email, display_name, role) VALUES (?, ?, ?)",
        email,
        anzeigename,
        rolle);
    return Anmeldung.perCode(rest, jdbc, hasher, email);
  }

  private void eigeneAngabenSetzen(final String strasse) {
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

  /** Die nächste laufende Nummer, wie die Maske der Einstellungen sie zeigt. */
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

  /** Startseite mit Kennzahlen, Forecast und Jahresabschluss als Text. */
  private List<String> zahlen() {
    return List.of(
            STARTSEITE,
            STARTSEITE + "?zeitraum=2026",
            STARTSEITE + "?zeitraum=2026-10",
            FORECAST,
            JAHRESABSCHLUESSE,
            JAHRESABSCHLUESSE + "/2026")
        .stream()
        .map(
            pfad ->
                Objects.requireNonNull(
                    rest.exchange(
                            pfad, HttpMethod.GET, new HttpEntity<>(null, sitzung), String.class)
                        .getBody()))
        .toList();
  }

  /** Ein leeres Briefpapier in A4 hochkant, hochgeladen von der Geschäftsleitung. */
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
}
