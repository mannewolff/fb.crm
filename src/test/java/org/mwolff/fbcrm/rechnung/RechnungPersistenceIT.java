package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Schutzspalten;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.rechnung.domain.Belegabsender;
import org.mwolff.fbcrm.rechnung.domain.Belegempfaenger;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungsposition;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Der Bestand der Rechnung gegen eine echte PostgreSQL-Instanz.
 *
 * <p>Gegenstand ist die Rechnung als <b>eine</b> Einheit mit ihren Positionen: Anlegen, Lesen in
 * der Reihenfolge der Plaetze (E24), das Aufruecken nach einer weggefallenen Position — nur hier
 * pruefbar, weil es an der aufgeschobenen Eindeutigkeit von {@code rechnung_position_reihenfolge}
 * haengt —, die beiden Kopien ueber ihre sechzehn Spalten und die Frage nach einer vergebenen
 * Nummer. Geloescht wird mit Kennzeichen (Plan #415, E17): Die Zeile bleibt, keine Liste und keine
 * Nummernpruefung sieht sie.
 *
 * <p>Jeder Zug setzt seine Transaktionsgrenze selbst ueber {@link TransactionTemplate}: Der Adapter
 * schreibt die Positionszeilen im Zug des Aufrufers fort und hat keine eigene Grenze — sie gehoert
 * dem Anwendungsfall.
 */
class RechnungPersistenceIT extends AbstractIntegrationTest {

  private static final LocalDate RECHNUNGSDATUM = LocalDate.of(2026, 9, 30);
  private static final Instant ANGELEGT = Instant.parse("2026-09-30T08:00:00Z");
  private static final Instant GESTELLT_AM = Instant.parse("2026-10-01T09:15:00Z");
  private static final String ZEITRAUM = "September 2026";
  private static final BigDecimal NEUNZEHN = new BigDecimal("19.00");

  private static final Belegempfaenger EMPFAENGER =
      new Belegempfaenger(
          "Adler AG",
          new Anschrift("Hauptstrasse 1", "28195", "Bremen", "Deutschland"),
          null,
          "DE");

  private static final Belegabsender ABSENDER =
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

  private final RechnungRepository repository;
  private final TransactionTemplate transaktion;
  private final JdbcTemplate jdbc;

  private long angebotId;
  private long beratungId;
  private long konzeptionId;

  @Autowired
  RechnungPersistenceIT(
      final RechnungRepository repository,
      final TransactionTemplate transaktion,
      final JdbcTemplate jdbc) {
    this.repository = repository;
    this.transaktion = transaktion;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeEinAngebotMitZweiPositionenAn() {
    jdbc.execute(
        "TRUNCATE rechnung_position, rechnung, angebot_position, angebot, ansprechpartner, firma"
            + " RESTART IDENTITY CASCADE");
    jdbc.update("INSERT INTO firma (name) VALUES ('Adler AG')");
    final Long firmaId = jdbc.queryForObject("SELECT id FROM firma LIMIT 1", Long.class);
    jdbc.update(
        "INSERT INTO angebot (firma_id, status, angebot_datum)"
            + " VALUES (?, 'BESTELLT', DATE '2026-09-20')",
        firmaId);
    angebotId = jdbc.queryForObject("SELECT id FROM angebot LIMIT 1", Long.class).longValue();
    beratungId = angebotsposition(1, "Beratung", "10.00", "STUNDE", "120.00");
    konzeptionId = angebotsposition(2, "Konzeption", "5.00", "PERSONENTAG", "999.00");
  }

  private long angebotsposition(
      final int platz,
      final String bezeichnung,
      final String menge,
      final String einheit,
      final String einzelpreis) {
    jdbc.update(
        "INSERT INTO angebot_position"
            + " (angebot_id, position, bezeichnung, abrechnungsmodus, menge, einheit, einzelpreis,"
            + " leistungsjahr)"
            + " VALUES (?, ?, ?, 'AUFWAND', CAST(? AS numeric), ?, CAST(? AS numeric), 2026)",
        Long.valueOf(angebotId),
        Integer.valueOf(platz),
        bezeichnung,
        menge,
        einheit,
        einzelpreis);
    return jdbc.queryForObject(
            "SELECT id FROM angebot_position WHERE angebot_id = ? AND position = ?",
            Long.class,
            Long.valueOf(angebotId),
            Integer.valueOf(platz))
        .longValue();
  }

  private Rechnungsposition beratung(final String menge) {
    return new Rechnungsposition(
        beratungId, "Beratung", new BigDecimal(menge), Einheit.STUNDE, new BigDecimal("120.00"));
  }

  private Rechnungsposition konzeption() {
    return new Rechnungsposition(
        konzeptionId,
        "Konzeption",
        new BigDecimal("2.50"),
        Einheit.PERSONENTAG,
        new BigDecimal("999.00"));
  }

  private Rechnung entwurf(final List<Rechnungsposition> positionen) {
    return new Rechnung(
        null,
        angebotId,
        Rechnungszustand.ENTWURF,
        RECHNUNGSDATUM,
        ZEITRAUM,
        positionen,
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

  private Rechnung geschrieben(final Rechnung rechnung) {
    return transaktion.execute(status -> repository.save(rechnung));
  }

  private Optional<Rechnung> gelesen(final long id) {
    return transaktion.execute(status -> repository.findById(id));
  }

  private Optional<Rechnung> stornoZu(final long ursprungId) {
    return transaktion.execute(status -> repository.findStornorechnungZu(ursprungId));
  }

  private boolean vergeben(final String nummer) {
    return Boolean.TRUE.equals(
        transaktion.execute(status -> Boolean.valueOf(repository.existiertNummer(nummer))));
  }

  private List<Rechnung> zumAngebot() {
    return transaktion.execute(status -> repository.findByAngebot(angebotId));
  }

  private List<Rechnung> alle() {
    return transaktion.execute(status -> repository.findAlle());
  }

  @Test
  void save_givenADraftWithTwoPositions_thenReadsBackEveryFieldAndThePositionsInOrder() {
    // Given
    final Rechnung gespeichert = geschrieben(entwurf(List.of(konzeption(), beratung("3.00"))));

    // When
    final Optional<Rechnung> gelesen = gelesen(gespeichert.requireId());

    // Then — die Reihenfolge ist die der eingereichten Liste, nicht die der Angebotspositionen.
    assertThat(gelesen)
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.angebotId()).isEqualTo(angebotId);
              assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.ENTWURF);
              assertThat(rechnung.rechnungDatum()).isEqualTo(RECHNUNGSDATUM);
              assertThat(rechnung.leistungszeitraum()).isEqualTo(ZEITRAUM);
              assertThat(rechnung.nummer()).isNull();
              assertThat(rechnung.empfaenger()).isNull();
              assertThat(rechnung.absender()).isNull();
              assertThat(rechnung.createdAt()).isEqualTo(ANGELEGT);
              assertThat(rechnung.positionen()).containsExactly(konzeption(), beratung("3.00"));
              assertThat(rechnung.netto()).isEqualByComparingTo("2857.50");
            });
  }

  @Test
  void save_thenStoresThePlacesFromOneUpwards() {
    // Given
    final Rechnung gespeichert = geschrieben(entwurf(List.of(konzeption(), beratung("3.00"))));

    // When
    final List<Short> plaetze =
        jdbc.queryForList(
            "SELECT position FROM rechnung_position WHERE rechnung_id = ? ORDER BY position",
            Short.class,
            Long.valueOf(gespeichert.requireId()));

    // Then
    assertThat(plaetze).containsExactly((short) 1, (short) 2);
  }

  @Test
  void save_givenAnOmittedPosition_thenTheRemainingOneMovesUp() {
    // Given — der Zwischenstand traegt zwangslaeufig zweimal den Platz 1; nur die aufgeschobene
    // Eindeutigkeit laesst ihn durch.
    final Rechnung gespeichert = geschrieben(entwurf(List.of(konzeption(), beratung("3.00"))));

    // When
    geschrieben(
        gespeichert.geaendert(RECHNUNGSDATUM, ZEITRAUM, List.of(beratung("3.00")), ANGELEGT));

    // Then
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(
            rechnung -> assertThat(rechnung.positionen()).containsExactly(beratung("3.00")));
    assertThat(jdbc.queryForObject("SELECT count(*) FROM rechnung_position", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void save_givenAnIssuedRechnung_thenReadsBackBothCopiesAndTheFrozenValues() {
    // Given
    final Rechnung entwurf = geschrieben(entwurf(List.of(beratung("3.00"))));

    // When
    final Rechnung gestellt =
        geschrieben(
            entwurf
                .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM)
                .mitDokument("rechnung/1/abc.pdf"));

    // Then
    assertThat(gelesen(gestellt.requireId()))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.GESTELLT);
              assertThat(rechnung.nummer()).isEqualTo("R26-0004");
              assertThat(rechnung.steuersatz()).isEqualByComparingTo(NEUNZEHN);
              assertThat(rechnung.zahlungszielTage()).isEqualTo(10);
              assertThat(rechnung.gestelltAm()).isEqualTo(GESTELLT_AM);
              assertThat(rechnung.pdfSchluessel()).isEqualTo("rechnung/1/abc.pdf");
              assertThat(rechnung.empfaenger()).isEqualTo(EMPFAENGER);
              assertThat(rechnung.absender()).isEqualTo(ABSENDER);
            });
  }

  /* Eine gestellte Rechnung, frisch gelesen — mit dem Stand, den der Bestand ihr gegeben hat. */
  private Rechnung gestellteRechnung() {
    final Rechnung entwurf = geschrieben(entwurf(List.of(beratung("3.00"))));
    geschrieben(
        entwurf
            .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM)
            .mitDokument("rechnung/1/abc.pdf"));
    return gelesen(entwurf.requireId()).orElseThrow();
  }

  @Test
  void save_givenABezahlteRechnungWithADate_thenReadsBackThePaymentDate() {
    // Given — Plan #587, E2: das Zahlungsdatum liegt an der Zeile.
    final LocalDate zahlung = LocalDate.of(2026, 10, 12);
    final Rechnung gestellt = gestellteRechnung();

    // When
    geschrieben(gestellt.mitZustand(Rechnungszustand.BEZAHLT, zahlung, GESTELLT_AM));

    // Then
    assertThat(gelesen(gestellt.requireId()))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.zustand()).isEqualTo(Rechnungszustand.BEZAHLT);
              assertThat(rechnung.bezahltAm()).isEqualTo(zahlung);
            });
  }

  @Test
  void save_givenBackToGestellt_thenThePaymentDateIsGoneFromTheRow() {
    // Given
    final Rechnung gestellt = gestellteRechnung();
    geschrieben(
        gestellt.mitZustand(Rechnungszustand.BEZAHLT, LocalDate.of(2026, 10, 12), GESTELLT_AM));
    final Rechnung bezahlt = gelesen(gestellt.requireId()).orElseThrow();

    // When — #507, Kriterium 14.
    geschrieben(bezahlt.mitZustand(Rechnungszustand.GESTELLT, null, GESTELLT_AM));

    // Then
    assertThat(gelesen(gestellt.requireId()))
        .hasValueSatisfying(rechnung -> assertThat(rechnung.bezahltAm()).isNull());
  }

  @Test
  void existiertNummer_givenATakenAndAFreeNumber_thenAnswersBothCorrectly() {
    // Given
    final Rechnung entwurf = geschrieben(entwurf(List.of(beratung("3.00"))));
    geschrieben(entwurf.gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM));

    // When / Then
    assertThat(vergeben("R26-0004")).isTrue();
    assertThat(vergeben("R26-0005")).isFalse();
  }

  @Test
  void existiertNummer_givenTheSameNumberInAnotherCase_thenAnswersTrue() {
    // Given
    final Rechnung entwurf = geschrieben(entwurf(List.of(beratung("3.00"))));
    geschrieben(entwurf.gestellt("RE-1", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM));

    // When / Then — #254, Kriterium 4: „RE-1" und „re-1" sind dieselbe Nummer.
    assertThat(vergeben("re-1")).isTrue();
  }

  @Test
  void findByAngebot_thenLoadsEveryRechnungOfTheAngebotWithItsPositions() {
    // Given
    geschrieben(entwurf(List.of(beratung("3.00"))));
    geschrieben(entwurf(List.of(konzeption())));

    // When / Then
    assertThat(zumAngebot())
        .hasSize(2)
        .allSatisfy(rechnung -> assertThat(rechnung.positionen()).hasSize(1));
  }

  @Test
  void findAlle_thenLoadsEveryRechnung() {
    // Given
    geschrieben(entwurf(List.of(beratung("3.00"))));

    // When / Then
    assertThat(alle()).hasSize(1);
  }

  @Test
  void save_givenADeletedEntwurf_thenTheRowStaysMarkedWithoutPositionsAndNoListShowsIt() {
    // Given — ein Entwurf, aus dem nichts wird, verschwindet (#160, Kriterium 12) — mit
    // Kennzeichen (Plan #415, E17).
    leereKonten(jdbc);
    final long konto = Schutzspalten.konto(jdbc);
    final Instant geloeschtAm = Instant.parse("2026-10-05T08:42:00Z");
    final Rechnung gespeichert = geschrieben(entwurf(List.of(beratung("3.00"))));

    // When
    geschrieben(gelesen(gespeichert.requireId()).orElseThrow().geloescht(konto, geloeschtAm));

    // Then — die Zeile traegt Urheber und Zeitpunkt, die Positionszeilen sind hart fort.
    assertThat(gelesen(gespeichert.requireId()))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.geloeschtAm()).isEqualTo(geloeschtAm);
              assertThat(rechnung.geloeschtVon()).isEqualTo(konto);
              assertThat(rechnung.positionen()).isEmpty();
            });
    assertThat(jdbc.queryForObject("SELECT count(*) FROM rechnung_position", Integer.class))
        .isZero();
    assertThat(alle()).isEmpty();
    assertThat(zumAngebot()).isEmpty();
  }

  @Test
  void existiertNummer_givenADeletedRechnung_thenTheNummerIsFree() {
    // Given — eine gestellte Rechnung, gekennzeichnet (Plan #415, E17; Index seit V35).
    final Rechnung gestellt =
        geschrieben(
            entwurf(List.of(beratung("3.00")))
                .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM));
    assertThat(vergeben("R26-0004")).isTrue();
    jdbc.update(
        "UPDATE rechnung SET geloescht_am = now() WHERE id = ?",
        Long.valueOf(gestellt.requireId()));

    // When / Then
    assertThat(vergeben("R26-0004")).isFalse();
  }

  @Test
  void findById_givenAnUnknownId_thenEmpty() {
    // When / Then
    assertThat(gelesen(4711L)).isEmpty();
  }

  /**
   * Die Stornorechnung mit negativen Positionen und der stornierte Ursprung mit Grund (V41; Plan
   * #514, E1 und E10): Beide gehen in die Datenbank und kommen unveraendert zurueck, und die
   * Gegenrichtung des Verweises findet die Stornorechnung.
   */
  @Test
  void save_givenAStornierteRechnungAndItsStornorechnung_thenReadsBothBackAndFindsTheStorno() {
    // Given — eine gestellte Rechnung ueber Beratung und Konzeption.
    final Rechnung ursprung =
        geschrieben(
            entwurf(List.of(beratung("3.00"), konzeption()))
                .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM)
                .mitDokument("rechnung/1/r.pdf"));
    final Instant storniertAm = Instant.parse("2026-11-30T10:00:00Z");

    // When — storniert mit Grund, dazu die Stornorechnung mit eigener Nummer.
    final Rechnung storniert = geschrieben(ursprung.storniert("Falscher Kunde", storniertAm));
    final Rechnung stornorechnung =
        geschrieben(
            Rechnung.stornorechnungZu(
                    storniert,
                    "R26-0005",
                    LocalDate.of(2026, 11, 30),
                    EMPFAENGER,
                    ABSENDER,
                    storniertAm)
                .mitDokument("rechnung/2/s.pdf"));

    // Then
    assertThat(gelesen(storniert.requireId()))
        .hasValueSatisfying(
            r -> {
              assertThat(r.zustand()).isEqualTo(Rechnungszustand.STORNIERT);
              assertThat(r.stornoGrund()).isEqualTo("Falscher Kunde");
              assertThat(r.stornoZuId()).isNull();
              assertThat(r.positionen()).containsExactly(beratung("3.00"), konzeption());
            });
    assertThat(gelesen(stornorechnung.requireId()))
        .hasValueSatisfying(
            r -> {
              assertThat(r.zustand()).isEqualTo(Rechnungszustand.STORNORECHNUNG);
              assertThat(r.stornoZuId()).isEqualTo(ursprung.requireId());
              assertThat(r.stornoGrund()).isNull();
              assertThat(r.nummer()).isEqualTo("R26-0005");
              assertThat(r.positionen())
                  .extracting(Rechnungsposition::menge)
                  .usingElementComparator(BigDecimal::compareTo)
                  .containsExactly(new BigDecimal("-3.00"), new BigDecimal("-2.50"));
              assertThat(r.netto()).isEqualByComparingTo(ursprung.netto().negate());
            });
    final Optional<Rechnung> zumUrsprung = stornoZu(ursprung.requireId());
    final Optional<Rechnung> zurStornorechnung = stornoZu(stornorechnung.requireId());
    assertThat(zumUrsprung)
        .hasValueSatisfying(r -> assertThat(r.requireId()).isEqualTo(stornorechnung.requireId()));
    assertThat(zurStornorechnung).isEmpty();
  }

  /**
   * Die drei Spalten aus V43 (Plan #544, E1, E4, E5, E16): Grund und Hinweis einer Rechnung ohne
   * Mehrwertsteuer und die USt-IdNr. in der Kopie des Empfaengers gehen in die Datenbank und kommen
   * unveraendert zurueck — im Entwurf nur der Grund, gestellt alle drei.
   */
  @Test
  void save_givenARechnungWithoutVat_thenReadsBackReasonNoteAndTheVatIdOfTheRecipient() {
    // Given — ein Entwurf mit dem Grund „Geschaeftskunde im EU-Ausland".
    final Rechnung entwurf =
        geschrieben(
            entwurf(List.of(beratung("3.00")))
                .geaendert(
                    RECHNUNGSDATUM,
                    ZEITRAUM,
                    List.of(beratung("3.00")),
                    Steuerbefreiung.GESCHAEFTSKUNDE_EU,
                    ANGELEGT));
    final Belegempfaenger wien =
        new Belegempfaenger(
            "Donau GmbH",
            new Anschrift("Ring 1", "1010", "Wien", "Österreich"),
            null,
            "AT",
            "ATU12345678");

    // When
    final Rechnung gestellt =
        geschrieben(
            gelesen(entwurf.requireId())
                .orElseThrow()
                .gestellt("R26-0004", NEUNZEHN, 10, wien, ABSENDER, GESTELLT_AM)
                .mitDokument("rechnung/1/abc.pdf"));

    // Then
    assertThat(gelesen(gestellt.requireId()))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.steuerbefreiung()).isEqualTo(Steuerbefreiung.GESCHAEFTSKUNDE_EU);
              assertThat(rechnung.steuerhinweis())
                  .isEqualTo("Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)");
              assertThat(rechnung.steuersatz()).isEqualByComparingTo("0.00");
              assertThat(rechnung.empfaenger()).isEqualTo(wien);
              assertThat(rechnung.brutto(rechnung.steuersatz()))
                  .isEqualByComparingTo(rechnung.netto());
            });
  }

  @Test
  void save_givenARechnungWithVat_thenNeitherReasonNorNoteNorVatIdOfTheRecipient() {
    // When — Kriterium 12: mit Mehrwertsteuer bleibt alles wie bisher.
    final Rechnung gestellt =
        geschrieben(
            geschrieben(entwurf(List.of(beratung("3.00"))))
                .gestellt("R26-0004", NEUNZEHN, 10, EMPFAENGER, ABSENDER, GESTELLT_AM)
                .mitDokument("rechnung/1/abc.pdf"));

    // Then
    assertThat(gelesen(gestellt.requireId()))
        .hasValueSatisfying(
            rechnung -> {
              assertThat(rechnung.steuerbefreiung()).isNull();
              assertThat(rechnung.steuerhinweis()).isNull();
              assertThat(rechnung.empfaenger()).isEqualTo(EMPFAENGER);
              assertThat(rechnung.steuersatz()).isEqualByComparingTo(NEUNZEHN);
            });
  }
}
