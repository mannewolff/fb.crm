package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
import org.mwolff.fbcrm.rechnung.application.RechnungsdatumNachZahlung;
import org.mwolff.fbcrm.rechnung.application.ZahlungsdatumAusserhalb;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.web.NachtragResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungResponse;
import org.mwolff.fbcrm.rechnung.web.RechnungenUebersichtResponse;
import org.mwolff.fbcrm.startseite.web.StartseiteResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;

/**
 * Fälligkeit, Überfälligkeit und Zahlungsdatum über HTTP, mit Sitzungen mehrerer Rollen und gegen
 * eine echte PostgreSQL-Instanz (Issue #592; Plan #587, E3, E5, E6, E9, E16, E17; fachliche Quelle
 * #507).
 *
 * <p>Hier stehen die sechs Szenarien der fachlichen Quelle und die Grenzfälle aus der Verifizierung
 * des Plans. Das beobachtbare Ergebnis jedes Szenarios — Fälligkeit, Kennzeichen, Summe,
 * Reihenfolge, Zahlungsdatum, Rückfrage — entscheidet der Server (E3); die Oberfläche zeigt es nur.
 *
 * <p><b>Die Uhr ist stellbar</b> ({@link StellbareUhr}, E16): Jeder Fall stellt „heute" auf einen
 * festen Zeitpunkt, nachdem er sich angemeldet hat, und lässt sie am Ende wieder laufen. Die
 * gestellten Rechnungen entstehen direkt in der Datenbank wie in {@code StartseiteControllerIT}:
 * Gegenstand ist ihre Fälligkeit, nicht der Weg des Stellens. Jeder Wechsel des Zustands dagegen
 * geht über den echten Weg mit {@code If-Match}.
 */
class FaelligkeitIT extends AbstractIntegrationTest {

  private static final String TABELLE = "rechnung";
  private static final String NACHTRAG_TABELLE = "rechnung_nachgetragen";
  private static final String RECHNUNGEN = "/api/rechnungen";
  private static final String NACHTRAEGE = "/api/nachgetragene-rechnungen";
  private static final String STARTSEITE = "/api/startseite";
  private static final String FORECAST = "/api/startseite/forecast";
  private static final String JAHRESABSCHLUESSE = "/api/jahresabschluesse";
  private static final int VIERZEHN_TAGE = 14;

  private static final LocalDate ERSTER_MAERZ = LocalDate.of(2026, 3, 1);
  private static final LocalDate FUENFZEHNTER_MAERZ = LocalDate.of(2026, 3, 15);
  private static final LocalDate SECHZEHNTER_MAERZ = LocalDate.of(2026, 3, 16);

  /** Die Uhr der Anwendung in diesem Kontext; ersetzt die Bean {@code clock} aus TimeConfig. */
  @TestBean(name = "clock", methodName = "org.mwolff.fbcrm.common.StellbareUhr#stellbareUhr")
  private Clock uhr;

  private final TestRestTemplate rest;
  private final SecretHasher hasher;
  private final JdbcTemplate jdbc;

  private HttpHeaders sitzung = new HttpHeaders();
  private long firmaId;

  @Autowired
  FaelligkeitIT(final TestRestTemplate rest, final SecretHasher hasher, final JdbcTemplate jdbc) {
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
    leereKonten(jdbc);
    firmaId =
        Objects.requireNonNull(
                jdbc.queryForObject(
                    "INSERT INTO firma (name) VALUES ('Adler AG') RETURNING id", Long.class))
            .longValue();
    konto("ich@example.org", "EMPLOYEE");
    sitzung = anmelden("ich@example.org");
  }

  @AfterEach
  void laesstDieUhrWiederLaufen() {
    uhr().laufeWeiter();
  }

  // ---------------------------------------------------------------- Uhr

  private StellbareUhr uhr() {
    return (StellbareUhr) uhr;
  }

  /** Stellt „heute" auf Mittag des genannten Tages nach deutscher Zeit. */
  private void heuteIst(final LocalDate tag) {
    uhr().stelleAuf(tag.atTime(LocalTime.NOON).atZone(Geschaeftszone.ZONE).toInstant());
  }

  // ---------------------------------------------------------------- Helfer

  private void konto(final String email, final String rolle) {
    jdbc.update(
        "INSERT INTO account (email, display_name, role) VALUES (?, ?, ?)", email, email, rolle);
  }

  private HttpHeaders anmelden(final String email) {
    return Anmeldung.perCode(rest, jdbc, hasher, email);
  }

  private <T> ResponseEntity<T> lies(final String pfad, final Class<T> typ) {
    return rest.exchange(pfad, HttpMethod.GET, new HttpEntity<>(null, sitzung), typ);
  }

  /** Ein Wechsel des Zustands auf dem aktuellen Stand der Zeile (Plan #415, E3). */
  private <T> ResponseEntity<T> zustand(
      final long id,
      final Rechnungszustand ziel,
      final @Nullable LocalDate bezahltAm,
      final Class<T> typ) {
    return zustandAufStand(Stand.aktuell(sitzung, jdbc, TABELLE, id), id, ziel, bezahltAm, typ);
  }

  private <T> ResponseEntity<T> zustandAufStand(
      final HttpHeaders kopf,
      final long id,
      final Rechnungszustand ziel,
      final @Nullable LocalDate bezahltAm,
      final Class<T> typ) {
    return rest.exchange(
        RECHNUNGEN + "/" + id + "/zustand",
        HttpMethod.PUT,
        new HttpEntity<>(zustandsrumpf(ziel, bezahltAm), kopf),
        typ);
  }

  private static Map<String, Object> zustandsrumpf(
      final Rechnungszustand ziel, final @Nullable LocalDate bezahltAm) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("zustand", ziel.name());
    if (bezahltAm != null) {
      rumpf.put("bezahltAm", bezahltAm.toString());
    }
    return rumpf;
  }

  private RechnungResponse rechnung(final long id) {
    return Objects.requireNonNull(lies(RECHNUNGEN + "/" + id, RechnungResponse.class).getBody());
  }

  private List<RechnungenUebersichtResponse.Zeile> uebersicht() {
    return Objects.requireNonNull(lies(RECHNUNGEN, RechnungenUebersichtResponse.class).getBody())
        .rechnungen();
  }

  private RechnungenUebersichtResponse.Zeile zeile(final String nummer) {
    return uebersicht().stream()
        .filter(zeile -> nummer.equals(zeile.nummer()))
        .findFirst()
        .orElseThrow();
  }

  private StartseiteResponse.OffeneRechnungenResponse offeneRechnungen() {
    return Objects.requireNonNull(lies(STARTSEITE, StartseiteResponse.class).getBody())
        .offeneRechnungen();
  }

  private String zeileAusDerDatenbank(final long id) {
    return String.valueOf(
        jdbc.queryForMap(
            "SELECT zustand, bezahlt_am, version FROM rechnung WHERE id = ?", Long.valueOf(id)));
  }

  /** Die Rückfrage an genau einem Feld, wie {@code GlobalExceptionHandler} sie schreibt. */
  private static String feldfehler(final String feld, final String meldung) {
    return "\"fieldErrors\":{\"" + feld + "\":[\"" + meldung + "\"]}";
  }

  /**
   * Legt eine gestellte Rechnung an: eine Position über {@code netto} zu 19 %, mit dem genannten
   * Zahlungsziel. Direkt in der Datenbank wie in {@code StartseiteControllerIT}.
   */
  private long gestellt(
      final String nummer, final LocalDate rechnungDatum, final int zahlungsziel, final int netto) {
    return rechnungIn(
        Rechnungszustand.GESTELLT, nummer, rechnungDatum, zahlungsziel, netto, null, null);
  }

  private long rechnungIn(
      final Rechnungszustand zustand,
      final String nummer,
      final LocalDate rechnungDatum,
      final int zahlungsziel,
      final int netto,
      final @Nullable LocalDate bezahltAm,
      final @Nullable Long stornoZu) {
    final Long angebotId =
        jdbc.queryForObject(
            """
            INSERT INTO angebot (firma_id, status, angebot_datum)
            VALUES (?, 'BESTELLT', ?) RETURNING id
            """,
            Long.class,
            Long.valueOf(firmaId),
            rechnungDatum);
    final Long angebotPositionId =
        jdbc.queryForObject(
            """
            INSERT INTO angebot_position
                (angebot_id, position, bezeichnung, abrechnungsmodus, menge, einheit, einzelpreis,
                 leistungsjahr)
            VALUES (?, 1, 'Beratung', 'AUFWAND', 1, 'STUNDE', ?, 2026) RETURNING id
            """,
            Long.class,
            angebotId,
            Integer.valueOf(netto));
    final long rechnungId =
        Objects.requireNonNull(
                jdbc.queryForObject(
                    """
                    INSERT INTO rechnung (angebot_id, zustand, rechnung_datum, nummer, steuersatz,
                                          zahlungsziel_tage, gestellt_am, empfaenger_firma,
                                          absender_name, bezahlt_am, storno_zu_id)
                    VALUES (?, ?, ?, ?, 19.00, ?, now(), 'Adler AG', 'Manfred Wolff', ?, ?)
                    RETURNING id
                    """,
                    Long.class,
                    angebotId,
                    zustand.name(),
                    rechnungDatum,
                    nummer,
                    Integer.valueOf(zahlungsziel),
                    bezahltAm,
                    stornoZu))
            .longValue();
    jdbc.update(
        """
        INSERT INTO rechnung_position (rechnung_id, angebot_position_id, position, bezeichnung,
                                       einheit, menge, einzelpreis)
        VALUES (?, ?, 1, 'Beratung', 'STUNDE', ?, ?)
        """,
        Long.valueOf(rechnungId),
        angebotPositionId,
        Integer.valueOf(zustand == Rechnungszustand.STORNORECHNUNG ? -1 : 1),
        Integer.valueOf(netto));
    return rechnungId;
  }

  /** Trägt eine Rechnung über den echten Weg nach (#507, Kriterium 10). */
  private NachtragResponse nachgetragen(final String nummer, final LocalDate rechnungDatum) {
    final ResponseEntity<NachtragResponse> antwort =
        rest.exchange(
            NACHTRAEGE,
            HttpMethod.POST,
            new HttpEntity<>(nachtragsrumpf(nummer, rechnungDatum), sitzung),
            NachtragResponse.class);
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    return Objects.requireNonNull(antwort.getBody());
  }

  private Map<String, Object> nachtragsrumpf(final String nummer, final LocalDate rechnungDatum) {
    final Map<String, Object> rumpf = new LinkedHashMap<>();
    rumpf.put("firmaId", Long.valueOf(firmaId));
    rumpf.put("nummer", nummer);
    rumpf.put("rechnungDatum", rechnungDatum.toString());
    rumpf.put("netto", "500.00");
    rumpf.put("brutto", "595.00");
    return rumpf;
  }

  // ---------------------------------------------------------------- Szenarien

  @Test
  @DisplayName("Szenario: Eine Rechnung wird überfällig")
  void szenarioEineRechnungWirdUeberfaellig() {
    // Given — Rechnungsdatum 1. März, Zahlungsziel 14 Tage, nicht bezahlt.
    gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);

    // When — am 15. März die Übersicht „Rechnungen".
    heuteIst(FUENFZEHNTER_MAERZ);
    final RechnungenUebersichtResponse.Zeile amFaelligkeitstag = zeile("RE-1");

    // Then — „Fällig am" 15. März und der Zustand „Gestellt".
    assertThat(amFaelligkeitstag.faelligAm()).isEqualTo(FUENFZEHNTER_MAERZ);
    assertThat(amFaelligkeitstag.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(amFaelligkeitstag.ueberfaellig()).isFalse();

    // And — am 16. März trägt sie das Kennzeichen „Überfällig".
    heuteIst(SECHZEHNTER_MAERZ);
    assertThat(zeile("RE-1").ueberfaellig()).isTrue();
  }

  @Test
  @DisplayName("Szenario: Überfälliges auf der Startseite")
  void szenarioUeberfaelligesAufDerStartseite() {
    // Given — heute ist der 20. März; drei offene Rechnungen mit 14 Tagen Zahlungsziel: seit zehn
    // Tagen überfällig (fällig 10. März), seit zwei Tagen (18. März), erst nächste Woche (27.
    // März).
    final LocalDate heute = LocalDate.of(2026, 3, 20);
    gestellt("RE-NOCH", heute.plusDays(7).minusDays(VIERZEHN_TAGE), VIERZEHN_TAGE, 400);
    gestellt("RE-ZWEI", heute.minusDays(2).minusDays(VIERZEHN_TAGE), VIERZEHN_TAGE, 200);
    gestellt("RE-ZEHN", heute.minusDays(10).minusDays(VIERZEHN_TAGE), VIERZEHN_TAGE, 100);
    heuteIst(heute);

    // When
    final StartseiteResponse.OffeneRechnungenResponse offene = offeneRechnungen();

    // Then — „davon überfällig" ist die Nettosumme der beiden überfälligen; die Zahl bleibt.
    assertThat(offene.anzahl()).isEqualTo(3);
    assertThat(offene.ueberfaelligNetto()).isEqualByComparingTo("300.00");

    // And — zehn Tage, zwei Tage, noch nicht fällig.
    assertThat(offene.rechnungen())
        .extracting(
            StartseiteResponse.OffeneRechnungszeile::nummer,
            StartseiteResponse.OffeneRechnungszeile::faelligAm,
            StartseiteResponse.OffeneRechnungszeile::ueberfaellig)
        .containsExactly(
            tuple("RE-ZEHN", heute.minusDays(10), true),
            tuple("RE-ZWEI", heute.minusDays(2), true),
            tuple("RE-NOCH", heute.plusDays(7), false));
  }

  @Test
  @DisplayName("Szenario: Bezahlt mit Zahlungsdatum")
  void szenarioBezahltMitZahlungsdatum() {
    // Given — als Employee angemeldet; eine überfällige Rechnung mit Rechnungsdatum vor drei
    // Wochen.
    final LocalDate heute = LocalDate.of(2026, 3, 20);
    final long id = gestellt("RE-1", heute.minusWeeks(3), VIERZEHN_TAGE, 100);
    heuteIst(heute);
    assertThat(rechnung(id).ueberfaellig()).isTrue();
    assertThat(offeneRechnungen().ueberfaelligNetto()).isEqualByComparingTo("100.00");

    // When — „Als bezahlt markieren" mit vorgestern.
    final LocalDate vorgestern = heute.minusDays(2);
    final ResponseEntity<RechnungResponse> antwort =
        zustand(id, Rechnungszustand.BEZAHLT, vorgestern, RechnungResponse.class);

    // Then — „Bezahlt", und die Seite nennt vorgestern als Zahlungsdatum.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    final RechnungResponse bezahlt = rechnung(id);
    assertThat(bezahlt.zustand()).isEqualTo(Rechnungszustand.BEZAHLT);
    assertThat(bezahlt.bezahltAm()).isEqualTo(vorgestern);

    // And — nirgends mehr „Überfällig", nicht mehr in „davon überfällig".
    assertThat(bezahlt.ueberfaellig()).isFalse();
    assertThat(zeile("RE-1").ueberfaellig()).isFalse();
    assertThat(zeile("RE-1").bezahltAm()).isEqualTo(vorgestern);
    assertThat(offeneRechnungen().ueberfaelligNetto()).isEqualByComparingTo("0.00");
    assertThat(offeneRechnungen().rechnungen()).isEmpty();
  }

  @Test
  @DisplayName("Szenario: Ein unmögliches Zahlungsdatum")
  void szenarioEinUnmoeglichesZahlungsdatum() {
    // Given — eine gestellte Rechnung mit Rechnungsdatum 1. März.
    final long id = gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    heuteIst(FUENFZEHNTER_MAERZ);

    // When — als Zahlungsdatum der 28. Februar.
    final ResponseEntity<String> antwort =
        zustand(id, Rechnungszustand.BEZAHLT, LocalDate.of(2026, 2, 28), String.class);

    // Then — die Rückfrage sagt, warum.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(antwort.getBody())
        .contains(
            feldfehler(
                ZahlungsdatumAusserhalb.FELD,
                "Das Zahlungsdatum darf nicht vor dem Rechnungsdatum liegen."));

    // And — die Rechnung bleibt „Gestellt", ohne Zahlungsdatum.
    final RechnungResponse danach = rechnung(id);
    assertThat(danach.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(danach.bezahltAm()).isNull();
  }

  @Test
  @DisplayName("Szenario: Zurück auf gestellt")
  void szenarioZurueckAufGestellt() {
    // Given — bezahlt mit Zahlungsdatum, die Fälligkeit (15. März) liegt vor heute (20. März).
    final long id =
        rechnungIn(
            Rechnungszustand.BEZAHLT,
            "RE-1",
            ERSTER_MAERZ,
            VIERZEHN_TAGE,
            100,
            LocalDate.of(2026, 3, 10),
            null);
    heuteIst(LocalDate.of(2026, 3, 20));
    assertThat(rechnung(id).ueberfaellig()).isFalse();

    // When — „Zurück auf gestellt".
    final ResponseEntity<RechnungResponse> antwort =
        zustand(id, Rechnungszustand.GESTELLT, null, RechnungResponse.class);

    // Then — kein Zahlungsdatum mehr, wieder „Überfällig".
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.OK);
    final RechnungResponse danach = rechnung(id);
    assertThat(danach.bezahltAm()).isNull();
    assertThat(danach.ueberfaellig()).isTrue();
    assertThat(danach.tageUeberfaellig()).isEqualTo(5L);
  }

  @Test
  @DisplayName("Szenario: Eine nachgetragene Rechnung")
  void szenarioEineNachgetrageneRechnung() {
    // Given — eine im laufenden Jahr nachgetragene, nicht bezahlte Rechnung, Monate alt.
    heuteIst(LocalDate.of(2026, 11, 30));
    nachgetragen("RE-ALT-1", LocalDate.of(2026, 1, 5));

    // When — die Übersicht „Rechnungen".
    final RechnungenUebersichtResponse.Zeile zeile = zeile("RE-ALT-1");

    // Then — nie überfällig, „Fällig am" leer.
    assertThat(zeile.nachgetragen()).isTrue();
    assertThat(zeile.faelligAm()).isNull();
    assertThat(zeile.ueberfaellig()).isFalse();

    // And — auch auf der Startseite nicht überfällig.
    final StartseiteResponse.OffeneRechnungenResponse offene = offeneRechnungen();
    assertThat(offene.ueberfaelligNetto()).isEqualByComparingTo("0.00");
    assertThat(offene.rechnungen())
        .extracting(
            StartseiteResponse.OffeneRechnungszeile::nummer,
            StartseiteResponse.OffeneRechnungszeile::faelligAm,
            StartseiteResponse.OffeneRechnungszeile::ueberfaellig)
        .containsExactly(tuple("RE-ALT-1", null, false));
  }

  // ---------------------------------------------------------------- Grenzfälle

  @Test
  void zahlungsziel0_thenFaelligAmIstDasRechnungsdatumUndAmTagSelbstNichtUeberfaellig() {
    // Given — #507, Kriterium 1: Zahlungsziel 0 Tage.
    final long id = gestellt("RE-1", FUENFZEHNTER_MAERZ, 0, 100);
    heuteIst(FUENFZEHNTER_MAERZ);

    // When
    final RechnungResponse amTag = rechnung(id);

    // Then
    assertThat(amTag.faelligAm()).isEqualTo(FUENFZEHNTER_MAERZ);
    assertThat(amTag.ueberfaellig()).isFalse();
    assertThat(amTag.tageUeberfaellig()).isNull();
  }

  @Test
  void zahlungsdatum_heuteUndGleichRechnungsdatum_thenAngenommen_morgen_thenAbgewiesen() {
    // Given — #507, Kriterium 12: beide Ränder sind erlaubt.
    final long amRechnungsdatum = gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    final long amHeutigenTag = gestellt("RE-2", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    final long morgen = gestellt("RE-3", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    heuteIst(FUENFZEHNTER_MAERZ);

    // When
    final ResponseEntity<RechnungResponse> rand1 =
        zustand(amRechnungsdatum, Rechnungszustand.BEZAHLT, ERSTER_MAERZ, RechnungResponse.class);
    final ResponseEntity<RechnungResponse> rand2 =
        zustand(
            amHeutigenTag, Rechnungszustand.BEZAHLT, FUENFZEHNTER_MAERZ, RechnungResponse.class);
    final ResponseEntity<String> zukunft =
        zustand(morgen, Rechnungszustand.BEZAHLT, SECHZEHNTER_MAERZ, String.class);

    // Then
    assertThat(rand1.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(rand1.getBody()).bezahltAm()).isEqualTo(ERSTER_MAERZ);
    assertThat(rand2.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(rand2.getBody()).bezahltAm()).isEqualTo(FUENFZEHNTER_MAERZ);
    assertThat(zukunft.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(zukunft.getBody())
        .contains(
            feldfehler(
                ZahlungsdatumAusserhalb.FELD,
                "Das Zahlungsdatum darf nicht in der Zukunft liegen."));
    assertThat(rechnung(morgen).zustand()).isEqualTo(Rechnungszustand.GESTELLT);
  }

  @Test
  void zustand_bezahltOhneDatumUndAbgeschriebenMitDatum_thenUnprocessableMitDenMeldungenAusE6() {
    // Given — Plan #587, E6.
    final long id = gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    heuteIst(FUENFZEHNTER_MAERZ);
    final String vorher = zeileAusDerDatenbank(id);

    // When
    final ResponseEntity<String> ohneDatum =
        zustand(id, Rechnungszustand.BEZAHLT, null, String.class);
    final ResponseEntity<String> abgeschriebenMitDatum =
        zustand(id, Rechnungszustand.ABGESCHRIEBEN, FUENFZEHNTER_MAERZ, String.class);

    // Then
    assertThat(ohneDatum.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(ohneDatum.getBody())
        .contains(feldfehler(ZahlungsdatumAusserhalb.FELD, "Bitte das Zahlungsdatum angeben."));
    assertThat(abgeschriebenMitDatum.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(abgeschriebenMitDatum.getBody())
        .contains(
            feldfehler(
                ZahlungsdatumAusserhalb.FELD,
                "Ein Zahlungsdatum gibt es nur beim Markieren als bezahlt."));
    assertThat(zeileAusDerDatenbank(id)).isEqualTo(vorher);
  }

  @Test
  void zustand_alsReadOnly_thenForbiddenUndNichtsGeaendert() {
    // Given — #507, Kriterium 17.
    final long id = gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    konto("lea@example.org", "READ_ONLY");
    sitzung = anmelden("lea@example.org");
    heuteIst(FUENFZEHNTER_MAERZ);
    final String vorher = zeileAusDerDatenbank(id);

    // When
    final ResponseEntity<String> antwort =
        zustand(id, Rechnungszustand.BEZAHLT, FUENFZEHNTER_MAERZ, String.class);

    // Then — abgelehnt; ReadOnly sieht Fälligkeit und Zustand weiter.
    assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(zeileAusDerDatenbank(id)).isEqualTo(vorher);
    final RechnungResponse gelesen = rechnung(id);
    assertThat(gelesen.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
    assertThat(gelesen.faelligAm()).isEqualTo(FUENFZEHNTER_MAERZ);
    assertThat(gelesen.bezahltAm()).isNull();
  }

  @Test
  void zustand_aufVeraltetemStandMitFehlendemOderUnmoeglichemDatum_thenKonfliktOhneBezahltAm() {
    // Given — #507, Kriterium 18; Plan #587, E5: erst die Version, dann das Datum. Ich habe die
    // Rechnung geöffnet, danach hat sie jemand bezahlt und wieder auf gestellt gesetzt.
    final long id = gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    heuteIst(FUENFZEHNTER_MAERZ);
    final HttpHeaders geoeffnet = Stand.aktuell(sitzung, jdbc, TABELLE, id);
    assertThat(zustand(id, Rechnungszustand.BEZAHLT, ERSTER_MAERZ, String.class).getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(zustand(id, Rechnungszustand.GESTELLT, null, String.class).getStatusCode())
        .isEqualTo(HttpStatus.OK);
    final String vorher = zeileAusDerDatenbank(id);

    // When — auf dem alten Stand, ohne Datum und mit einem Datum vor dem Rechnungsdatum.
    final ResponseEntity<String> ohneDatum =
        zustandAufStand(geoeffnet, id, Rechnungszustand.BEZAHLT, null, String.class);
    final ResponseEntity<String> unmoeglich =
        zustandAufStand(
            geoeffnet, id, Rechnungszustand.BEZAHLT, LocalDate.of(2026, 2, 1), String.class);

    // Then — beide Male der Konflikt, keine Rückfrage zum Datum.
    assertThat(List.of(ohneDatum, unmoeglich))
        .allSatisfy(
            antwort -> {
              assertThat(antwort.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
              assertThat(antwort.getBody()).contains("\"art\":\"veraltet\"");
              assertThat(antwort.getBody()).doesNotContain("fieldErrors");
            });

    // And — es entsteht kein Zahlungsdatum.
    assertThat(zeileAusDerDatenbank(id)).isEqualTo(vorher);
    assertThat(rechnung(id).bezahltAm()).isNull();
  }

  @Test
  void nachtrag_bezahltUndDanachRechnungsdatumNachDemZahlungsdatum_thenUnprocessableAmDatum() {
    // Given — #507, Kriterium 20: eine nachgetragene Rechnung, bezahlt am 5. März.
    heuteIst(FUENFZEHNTER_MAERZ);
    final long id = nachgetragen("RE-ALT-1", ERSTER_MAERZ).id();
    final LocalDate bezahltAm = LocalDate.of(2026, 3, 5);
    final ResponseEntity<NachtragResponse> bezahlt =
        rest.exchange(
            NACHTRAEGE + "/" + id + "/zustand",
            HttpMethod.PUT,
            new HttpEntity<>(
                zustandsrumpf(Rechnungszustand.BEZAHLT, bezahltAm),
                Stand.aktuell(sitzung, jdbc, NACHTRAG_TABELLE, id)),
            NachtragResponse.class);
    assertThat(bezahlt.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(Objects.requireNonNull(bezahlt.getBody()).bezahltAm()).isEqualTo(bezahltAm);

    // When — das Rechnungsdatum auf den 10. März, danach nur eine neue Nummer.
    final ResponseEntity<String> spaeter =
        rest.exchange(
            NACHTRAEGE + "/" + id,
            HttpMethod.PUT,
            new HttpEntity<>(
                nachtragsrumpf("RE-ALT-1", LocalDate.of(2026, 3, 10)),
                Stand.aktuell(sitzung, jdbc, NACHTRAG_TABELLE, id)),
            String.class);
    final ResponseEntity<NachtragResponse> neueNummer =
        rest.exchange(
            NACHTRAEGE + "/" + id,
            HttpMethod.PUT,
            new HttpEntity<>(
                nachtragsrumpf("RE-ALT-1b", ERSTER_MAERZ),
                Stand.aktuell(sitzung, jdbc, NACHTRAG_TABELLE, id)),
            NachtragResponse.class);

    // Then — das Datum wird abgewiesen, die Nummer gespeichert.
    assertThat(spaeter.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(spaeter.getBody())
        .contains(feldfehler(RechnungsdatumNachZahlung.FELD, RechnungsdatumNachZahlung.MELDUNG));
    assertThat(neueNummer.getStatusCode()).isEqualTo(HttpStatus.OK);
    final NachtragResponse gespeichert = Objects.requireNonNull(neueNummer.getBody());
    assertThat(gespeichert.nummer()).isEqualTo("RE-ALT-1b");
    assertThat(gespeichert.rechnungDatum()).isEqualTo(ERSTER_MAERZ);
    assertThat(gespeichert.bezahltAm()).isEqualTo(bezahltAm);
  }

  @Test
  void zahlen_nachZweiVerschiedenenZahlungsdaten_thenStartseiteForecastUndJahresabschlussGleich() {
    // Given — #507, Kriterium 16; Plan #587, E17: zuerst bezahlt wie bisher, ohne Zahlungsdatum.
    final long id = gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    gestellt("RE-2", ERSTER_MAERZ.plusDays(1), VIERZEHN_TAGE, 200);
    heuteIst(LocalDate.of(2026, 3, 20));
    jdbc.update("UPDATE rechnung SET zustand = 'BEZAHLT' WHERE id = ?", Long.valueOf(id));
    final List<String> wieBisher = zahlen();
    jdbc.update("UPDATE rechnung SET zustand = 'GESTELLT' WHERE id = ?", Long.valueOf(id));

    // When — bezahlt am 2. März, zurück, bezahlt am 19. März.
    assertThat(
            zustand(id, Rechnungszustand.BEZAHLT, LocalDate.of(2026, 3, 2), String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    final List<String> frueh = zahlen();
    assertThat(zustand(id, Rechnungszustand.GESTELLT, null, String.class).getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(
            zustand(id, Rechnungszustand.BEZAHLT, LocalDate.of(2026, 3, 19), String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    final List<String> spaet = zahlen();

    // Then — dieselben Zahlen bei jedem Zahlungsdatum, und dieselben wie bisher.
    assertThat(frueh).isEqualTo(spaet).isEqualTo(wieBisher);
    assertThat(frueh.getFirst()).contains("\"offenAnzahl\":1");
  }

  /** Startseite mit Kennzahlen und Karte „Abgerechnet", Forecast und Jahresabschluss als Text. */
  private List<String> zahlen() {
    return List.of(
            STARTSEITE + "?zeitraum=2026",
            STARTSEITE + "?zeitraum=2026-03",
            FORECAST,
            JAHRESABSCHLUESSE,
            JAHRESABSCHLUESSE + "/2026")
        .stream()
        .map(pfad -> Objects.requireNonNull(lies(pfad, String.class).getBody()))
        .toList();
  }

  @Test
  void altbestand_bezahltOhneDatum_thenBleibtBezahltUndBezahltAmIstNull() {
    // Given — #507, Kriterium 15: vor der Änderung als bezahlt markiert.
    final long id =
        rechnungIn(Rechnungszustand.BEZAHLT, "RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100, null, null);
    heuteIst(LocalDate.of(2026, 3, 20));

    // When
    final RechnungResponse seite = rechnung(id);
    final RechnungenUebersichtResponse.Zeile zeile = zeile("RE-1");

    // Then
    assertThat(seite.zustand()).isEqualTo(Rechnungszustand.BEZAHLT);
    assertThat(seite.bezahltAm()).isNull();
    assertThat(seite.ueberfaellig()).isFalse();
    assertThat(zeile.zustand()).isEqualTo(Rechnungszustand.BEZAHLT);
    assertThat(zeile.bezahltAm()).isNull();
  }

  @Test
  void storno_stornierteMitFaelligkeitUndStornorechnungOhne_thenKeineUeberfaellig() {
    // Given — #509, Kriterium 19; Plan #587, E9: storniert, fällig am 15. März, heute der 20.
    final long storniert =
        rechnungIn(
            Rechnungszustand.STORNIERT, "RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100, null, null);
    final long stornorechnung =
        rechnungIn(
            Rechnungszustand.STORNORECHNUNG,
            "RE-2",
            LocalDate.of(2026, 3, 2),
            VIERZEHN_TAGE,
            100,
            null,
            Long.valueOf(storniert));
    heuteIst(LocalDate.of(2026, 3, 20));

    // When
    final RechnungResponse seiteStorniert = rechnung(storniert);
    final RechnungResponse seiteStornorechnung = rechnung(stornorechnung);

    // Then — die stornierte trägt ihre Fälligkeit und ist nie überfällig.
    assertThat(seiteStorniert.faelligAm()).isEqualTo(FUENFZEHNTER_MAERZ);
    assertThat(seiteStorniert.ueberfaellig()).isFalse();
    assertThat(seiteStorniert.tageUeberfaellig()).isNull();

    // And — die Stornorechnung hat weder Fälligkeit noch Zahlungsdatum.
    assertThat(seiteStornorechnung.faelligAm()).isNull();
    assertThat(seiteStornorechnung.bezahltAm()).isNull();
    assertThat(seiteStornorechnung.ueberfaellig()).isFalse();

    // And — in der Übersicht und auf der Startseite keine von beiden unter den überfälligen.
    assertThat(uebersicht())
        .extracting(
            RechnungenUebersichtResponse.Zeile::nummer,
            RechnungenUebersichtResponse.Zeile::faelligAm,
            RechnungenUebersichtResponse.Zeile::ueberfaellig,
            RechnungenUebersichtResponse.Zeile::bezahltAm)
        .containsExactlyInAnyOrder(
            tuple("RE-1", FUENFZEHNTER_MAERZ, false, null), tuple("RE-2", null, false, null));
    assertThat(offeneRechnungen().ueberfaelligNetto()).isEqualByComparingTo("0.00");
    assertThat(offeneRechnungen().rechnungen()).isEmpty();
  }

  @Test
  void tageUeberfaellig_anEinerNichtUeberfaelligenRechnung_thenNull() {
    // Given — Plan #587, E3: fällig am 15. März, heute der 15.; danach der 16.
    final long id = gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    heuteIst(FUENFZEHNTER_MAERZ);

    // When
    final RechnungResponse nichtUeberfaellig = rechnung(id);
    heuteIst(SECHZEHNTER_MAERZ);
    final RechnungResponse ueberfaellig = rechnung(id);

    // Then — null, solange nicht überfällig; am Tag nach der Fälligkeit „seit 1 Tag".
    assertThat(nichtUeberfaellig.ueberfaellig()).isFalse();
    assertThat(nichtUeberfaellig.tageUeberfaellig()).isNull();
    assertThat(ueberfaellig.ueberfaellig()).isTrue();
    assertThat(ueberfaellig.tageUeberfaellig()).isEqualTo(1L);
  }

  @Test
  void heute_um2330UtcAm15Maerz_thenIstInBerlinDer16Maerz() {
    // Given — #507, Kriterium 2: „heute" ist der Kalendertag nach deutscher Zeit.
    final long id = gestellt("RE-1", ERSTER_MAERZ, VIERZEHN_TAGE, 100);
    uhr().stelleAuf(Instant.parse("2026-03-15T23:30:00Z"));

    // When
    final RechnungResponse seite = rechnung(id);

    // Then — in UTC noch der Fälligkeitstag, in Berlin schon der Tag danach.
    assertThat(seite.faelligAm()).isEqualTo(FUENFZEHNTER_MAERZ);
    assertThat(seite.ueberfaellig()).isTrue();
    assertThat(seite.tageUeberfaellig()).isEqualTo(1L);
  }
}
