package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Schutzspalten;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Prueft das Schema der Rechnung nach {@code V18__rechnung.sql}, {@code
 * V21__rechnung_zustand_erledigt.sql}, {@code V22__rechnung_nachgetragen.sql}, {@code
 * V41__rechnung_storno.sql}, {@code V43__rechnung_ohne_mehrwertsteuer.sql} und {@code
 * V48__zahlungsdatum.sql} gegen eine echte PostgreSQL-Instanz.
 *
 * <p>Gegenstand sind die Zusagen, die allein die Datenbank haelt: die beiden gegenlaeufigen CHECKs
 * um den Zustand, die Eindeutigkeit der Nummer, die Wertebereiche der Positionen und die
 * Fremdschluessel. Gearbeitet wird mit {@link JdbcTemplate} und direkten Anweisungen — der Weg
 * ueber die Entities kaeme an einigen dieser Faelle gar nicht vorbei.
 */
class RechnungSchemaIT extends AbstractIntegrationTest {

  private static final String INSERT_ENTWURF =
      "INSERT INTO rechnung (angebot_id, zustand, rechnung_datum, nummer)"
          + " VALUES (?, 'ENTWURF', DATE '2026-09-30', ?)";

  private static final String INSERT_GESTELLT =
      "INSERT INTO rechnung"
          + " (angebot_id, zustand, rechnung_datum, nummer, steuersatz, zahlungsziel_tage,"
          + " gestellt_am, empfaenger_firma, absender_name)"
          + " VALUES (?, 'GESTELLT', DATE '2026-09-30', ?, CAST(? AS numeric), 10, now(),"
          + " 'Adler AG', 'Manfred Wolff')";

  /**
   * Dieselbe gestellte Rechnung in einem frei gewaehlten Zustand (Issue #253).
   *
   * <p>Der Zustand geht als Parameter hinein und nicht als Textbaustein: Was die Datenbank an einer
   * bezahlten Rechnung verlangt, soll sich an derselben Anweisung zeigen wie bei einer gestellten.
   */
  private static final String INSERT_MIT_ZUSTAND =
      "INSERT INTO rechnung"
          + " (angebot_id, zustand, rechnung_datum, nummer, steuersatz, zahlungsziel_tage,"
          + " gestellt_am, empfaenger_firma, absender_name)"
          + " VALUES (?, ?, DATE '2026-09-30', ?, CAST(? AS numeric), 10, now(),"
          + " 'Adler AG', 'Manfred Wolff')";

  /**
   * Eine gestellte Rechnung mit Verweis und Grund des Stornos (V41; Plan #514, E15).
   *
   * <p>Zustand, Verweis und Grund gehen als Parameter hinein: Jede Zusage der Migration zeigt sich
   * an derselben Anweisung, und die Kennung kommt ueber {@code RETURNING} zurueck.
   */
  private static final String INSERT_STORNO =
      "INSERT INTO rechnung"
          + " (angebot_id, zustand, rechnung_datum, nummer, steuersatz, zahlungsziel_tage,"
          + " gestellt_am, empfaenger_firma, absender_name, storno_zu_id, storno_grund)"
          + " VALUES (?, ?, DATE '2026-11-30', ?, CAST('19.00' AS numeric), 10, now(),"
          + " 'Adler AG', 'Manfred Wolff', ?, ?)"
          + " RETURNING id";

  /**
   * Eine Rechnung mit Grund, Hinweis und Steuersatz (V43; Plan #544, E16).
   *
   * <p>Zustand, Satz, Grund und Hinweis gehen als Parameter hinein: Jede der drei Zusagen zeigt
   * sich an derselben Anweisung. Im Entwurf bleiben Nummer und Zeitpunkt leer, wie {@code
   * rechnung_entwurf} es verlangt.
   */
  private static final String INSERT_STEUERBEFREIUNG =
      "INSERT INTO rechnung"
          + " (angebot_id, zustand, rechnung_datum, nummer, steuersatz, zahlungsziel_tage,"
          + " gestellt_am, empfaenger_firma, absender_name, steuerbefreiung, steuerhinweis)"
          + " VALUES (?, ?, DATE '2026-12-02', ?, CAST(? AS numeric), 10,"
          + " CASE WHEN CAST(? AS text) = 'ENTWURF' THEN NULL ELSE now() END, 'Donau GmbH', 'Manfred Wolff',"
          + " ?, ?)";

  private static final String REVERSE_CHARGE =
      "Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)";

  private static final String INSERT_POSITION =
      "INSERT INTO rechnung_position"
          + " (rechnung_id, angebot_position_id, position, bezeichnung, einheit, menge,"
          + " einzelpreis)"
          + " VALUES (?, ?, ?, 'Beratung', 'STUNDE', CAST(? AS numeric), CAST('120.00' AS numeric))";

  private static final String STEUERSATZ = "19.00";

  private final JdbcTemplate jdbc;

  private long angebotId;
  private long angebotPositionId;

  private long kontoId;

  @Autowired
  RechnungSchemaIT(final JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeEinAngebotMitPositionAn() {
    jdbc.execute(
        "TRUNCATE rechnung_position, rechnung, angebot_position, angebot, ansprechpartner, firma"
            + " RESTART IDENTITY CASCADE");
    jdbc.update("INSERT INTO firma (name) VALUES ('Adler AG')");
    final long firmaId =
        jdbc.queryForObject("SELECT id FROM firma LIMIT 1", Long.class).longValue();
    jdbc.update(
        "INSERT INTO angebot (firma_id, status, angebot_datum)"
            + " VALUES (?, 'BESTELLT', DATE '2026-09-20')",
        Long.valueOf(firmaId));
    angebotId = jdbc.queryForObject("SELECT id FROM angebot LIMIT 1", Long.class).longValue();
    jdbc.update(
        "INSERT INTO angebot_position"
            + " (angebot_id, position, bezeichnung, abrechnungsmodus, menge, einheit, einzelpreis,"
            + " leistungsjahr)"
            + " VALUES (?, 1, 'Beratung', 'AUFWAND', 10, 'STUNDE', 120.00, 2026)",
        Long.valueOf(angebotId));
    angebotPositionId =
        jdbc.queryForObject("SELECT id FROM angebot_position LIMIT 1", Long.class).longValue();
    leereKonten(jdbc);
    kontoId = Schutzspalten.konto(jdbc);
  }

  private long rechnungId() {
    jdbc.update(INSERT_ENTWURF, Long.valueOf(angebotId), null);
    return jdbc.queryForObject("SELECT id FROM rechnung LIMIT 1", Long.class).longValue();
  }

  private int position(final long rechnungId, final int platz, final String menge) {
    return jdbc.update(
        INSERT_POSITION,
        Long.valueOf(rechnungId),
        Long.valueOf(angebotPositionId),
        Integer.valueOf(platz),
        menge);
  }

  @Test
  void rechnungEntwurf_givenANumberOnADraft_thenRejectedByTheDatabase() {
    final Long angebot = Long.valueOf(angebotId);

    // When / Then — ein Entwurf traegt keine Nummer; erst das Stellen vergibt sie.
    assertThatThrownBy(() -> jdbc.update(INSERT_ENTWURF, angebot, "R26-0004"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_entwurf");
  }

  @Test
  void rechnungGestellt_givenAnIssuedInvoiceWithoutANumber_thenRejectedByTheDatabase() {
    final Long angebot = Long.valueOf(angebotId);

    // When / Then
    assertThatThrownBy(() -> jdbc.update(INSERT_GESTELLT, angebot, null, STEUERSATZ))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_gestellt");
  }

  @Test
  void rechnungGestellt_givenEveryMandatoryField_thenAccepted() {
    // When — dieselbe Anweisung mit Nummer geht durch; sonst belegte der Test nur einen Tippfehler.
    final int betroffen =
        jdbc.update(INSERT_GESTELLT, Long.valueOf(angebotId), "R26-0004", STEUERSATZ);

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void rechnungNummer_givenTheSameNumberTwice_thenRejectedByTheDatabase() {
    // Given
    jdbc.update(INSERT_GESTELLT, Long.valueOf(angebotId), "R26-0004", STEUERSATZ);

    final Long angebot = Long.valueOf(angebotId);

    // When / Then — V22: der Index ueber lower(nummer) haelt auch die gleiche Schreibweise ab.
    assertThatThrownBy(() -> jdbc.update(INSERT_GESTELLT, angebot, "R26-0004", STEUERSATZ))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nummer_lower_key");
  }

  @Test
  void rechnungNummer_givenTheSameNumberInAnotherCase_thenRejectedByTheDatabase() {
    // Given
    jdbc.update(INSERT_GESTELLT, Long.valueOf(angebotId), "RE-1", STEUERSATZ);

    final Long angebot = Long.valueOf(angebotId);

    // When / Then — #254, Kriterium 4: „RE-1" und „re-1" sind dieselbe Nummer.
    assertThatThrownBy(() -> jdbc.update(INSERT_GESTELLT, angebot, "re-1", STEUERSATZ))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nummer_lower_key");
  }

  /** Eine Rechnung mit Zustand, Verweis und Grund des Stornos; liefert ihre Kennung. */
  private long rechnungMitStorno(
      final String zustand,
      final String nummer,
      final @Nullable Long stornoZu,
      final @Nullable String grund) {
    return jdbc.queryForObject(
            INSERT_STORNO, Long.class, Long.valueOf(angebotId), zustand, nummer, stornoZu, grund)
        .longValue();
  }

  /** Eine gestellte Rechnung, die storniert werden kann; liefert ihre Kennung. */
  private Long ursprung(final String nummer) {
    return Long.valueOf(rechnungMitStorno("GESTELLT", nummer, null, null));
  }

  @Test
  void position_givenAQuantityOfZero_thenRejectedByTheDatabase() {
    // Given — eine Position ueber nichts ist keine Position; wer nicht abrechnet, laesst sie weg.
    final long rechnungId = rechnungId();

    // When / Then
    assertThatThrownBy(() -> position(rechnungId, 1, "0"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_position_menge");
  }

  @Test
  void position_givenTheSameAngebotspositionTwiceAtOneInvoice_thenRejectedByTheDatabase() {
    // Given
    final long rechnungId = rechnungId();
    position(rechnungId, 1, "3.00");

    // When / Then
    assertThatThrownBy(() -> position(rechnungId, 2, "2.00"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_position_je_angebotsposition");
  }

  @Test
  void position_givenAnUnknownAngebotsposition_thenRejectedByTheDatabase() {
    // Given
    final long rechnungId = rechnungId();

    final Long rechnung = Long.valueOf(rechnungId);
    final Long unbekanntePosition = Long.valueOf(4711L);
    final Integer platz = Integer.valueOf(1);

    // When / Then
    assertThatThrownBy(
            () -> jdbc.update(INSERT_POSITION, rechnung, unbekanntePosition, platz, "3.00"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void positionReihenfolge_thenTheUniqueConstraintIsDeferred() {
    // When — ohne das Aufschieben scheiterte das Aufruecken nach einer weggefallenen Position.
    final Boolean aufgeschoben =
        jdbc.queryForObject(
            "SELECT condeferred FROM pg_constraint"
                + " WHERE conname = 'rechnung_position_reihenfolge'",
            Boolean.class);

    // Then
    assertThat(aufgeschoben).isTrue();
  }

  @Test
  void migration_thenNoStoredAmountOrSumColumnExists() {
    // When — E5: Betrag, Summe, Steuer und Brutto werden gerechnet, nicht gefuehrt.
    final Integer spalten =
        jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'public'"
                + " AND table_name IN ('rechnung', 'rechnung_position')"
                + " AND column_name IN ('betrag', 'summe', 'netto', 'steuer', 'brutto')",
            Integer.class);

    // Then
    assertThat(spalten).isZero();
  }

  @Test
  void rechnungZustand_givenBezahltAndAbgeschrieben_thenAccepted() {
    // When — V21: beide Ausgaenge sind zugelassen (Issue #253).
    final int bezahlt =
        jdbc.update(INSERT_MIT_ZUSTAND, Long.valueOf(angebotId), "BEZAHLT", "R26-0004", STEUERSATZ);
    final int abgeschrieben =
        jdbc.update(
            INSERT_MIT_ZUSTAND, Long.valueOf(angebotId), "ABGESCHRIEBEN", "R26-0005", STEUERSATZ);

    // Then
    assertThat(bezahlt).isEqualTo(1);
    assertThat(abgeschrieben).isEqualTo(1);
  }

  @Test
  void rechnungGestellt_givenABezahlteRechnungWithoutANumber_thenRejectedByTheDatabase() {
    final Long angebot = Long.valueOf(angebotId);

    // When / Then — eine bezahlte Rechnung ist eine gestellte: Die Pflichtfelder gelten auch hier.
    assertThatThrownBy(() -> jdbc.update(INSERT_MIT_ZUSTAND, angebot, "BEZAHLT", null, STEUERSATZ))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_gestellt");
  }

  @Test
  void rechnungZustand_givenAnUnknownState_thenRejectedByTheDatabase() {
    final Long angebot = Long.valueOf(angebotId);

    // When / Then — ein fuenfter Zustand faellt durch beide gegenlaeufigen CHECKs und nicht nur
    // durch rechnung_zustand. Postgres prueft die CHECKs nach Namen und meldet den ersten
    // verletzten: rechnung_entwurf, weil der fuenfte Zustand kein Entwurf ohne Nummer ist.
    assertThatThrownBy(
            () -> jdbc.update(INSERT_MIT_ZUSTAND, angebot, "MAHNUNG", "R26-0006", STEUERSATZ))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_entwurf");
  }

  @Test
  void migration_thenTheVersionStartsAtZeroAndTheAuthorReferencesTheAccount() {
    // When — V33 (Plan #415, E1): ein eigener Zaehler und der letzte Urheber.
    final String version = Schutzspalten.spalte(jdbc, "rechnung", "version");
    final String urheber = Schutzspalten.spalte(jdbc, "rechnung", "geaendert_von");
    final String verweis = Schutzspalten.verweis(jdbc, "rechnung", "geaendert_von");

    // Then — ohne ON DELETE wie jeder Fremdschluessel dieses Schemas.
    assertThat(version).isEqualTo("bigint NO 0");
    assertThat(urheber).isEqualTo("bigint YES -");
    assertThat(verweis).isEqualTo("account.id NO ACTION");
  }

  @Test
  void migration_thenTheDeletionMarkIsOptionalAndNamesTheAccount() {
    // When — V34 (Plan #415, E17): Zeitpunkt und Urheber der Loeschung.
    final String zeitpunkt = Schutzspalten.spalte(jdbc, "rechnung", "geloescht_am");
    final String urheber = Schutzspalten.spalte(jdbc, "rechnung", "geloescht_von");
    final String verweis = Schutzspalten.verweis(jdbc, "rechnung", "geloescht_von");

    // Then
    assertThat(zeitpunkt).isEqualTo("timestamp with time zone YES -");
    assertThat(urheber).isEqualTo("bigint YES -");
    assertThat(verweis).isEqualTo("account.id NO ACTION");
  }

  @Test
  void geloeschtVon_givenNoDeletionTime_thenRejectedByTheDatabase() {
    // Given
    rechnungId();
    final Long konto = Long.valueOf(kontoId);

    // When / Then — ein Urheber der Loeschung steht nur an einer geloeschten Zeile.
    assertThatThrownBy(() -> jdbc.update("UPDATE rechnung SET geloescht_von = ?", konto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_geloescht_bindung");
  }

  @Test
  void geloeschtVon_givenADeletionTime_thenAccepted() {
    // Given
    rechnungId();

    // When
    final int betroffen =
        jdbc.update(
            "UPDATE rechnung SET geloescht_am = now(), geloescht_von = ?", Long.valueOf(kontoId));

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void rechnungNummer_givenTheSameNumberAsADeletedInvoice_thenAccepted() {
    // Given — V35: eine gekennzeichnete Rechnung haelt ihre Nummer nicht mehr fest. Dass
    // zwei ungekennzeichnete sie nicht teilen, belegt rechnungNummer_givenTheSameNumberTwice.
    jdbc.update(INSERT_GESTELLT, Long.valueOf(angebotId), "R26-0007", STEUERSATZ);
    jdbc.update("UPDATE rechnung SET geloescht_am = now()");

    // When — auch in anderer Schreibweise, der Index bleibt einer ueber lower(nummer).
    final int betroffen =
        jdbc.update(INSERT_GESTELLT, Long.valueOf(angebotId), "r26-0007", STEUERSATZ);

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void position_givenANegativeQuantity_thenAccepted() {
    // Given — V41 (Plan #514, E1): Die Stornorechnung traegt ihre Positionen mit Minus.
    final long rechnungId = rechnungId();

    // When
    final int betroffen = position(rechnungId, 1, "-3.00");

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void rechnungZustand_givenAStornierteRechnungAndItsStornorechnung_thenAccepted() {
    // Given
    final Long ursprung = ursprung("R26-0001");
    jdbc.update("UPDATE rechnung SET zustand = 'STORNIERT', storno_grund = 'Falscher Kunde'");

    // When — die Stornorechnung zeigt auf die stornierte Rechnung.
    final long storno = rechnungMitStorno("STORNORECHNUNG", "R26-0002", ursprung, null);

    // Then
    assertThat(
            jdbc.queryForObject(
                "SELECT zustand || ' ' || storno_grund FROM rechnung WHERE id = ?",
                String.class,
                ursprung))
        .isEqualTo("STORNIERT Falscher Kunde");
    assertThat(
            jdbc.queryForObject(
                "SELECT storno_zu_id FROM rechnung WHERE id = ?", Long.class, Long.valueOf(storno)))
        .isEqualTo(ursprung);
  }

  @Test
  void stornoZu_givenAStornorechnungWithoutReference_thenRejectedByTheDatabase() {
    // When / Then — eine Stornorechnung ohne Ursprung gibt es nicht.
    assertThatThrownBy(() -> rechnungMitStorno("STORNORECHNUNG", "R26-0002", null, null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_storno_zu_bindung");
  }

  @ParameterizedTest
  @ValueSource(strings = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN", "STORNIERT"})
  void stornoZu_givenAReferenceAtAnotherState_thenRejectedByTheDatabase(final String zustand) {
    // Given
    final Long ursprung = ursprung("R26-0001");

    // When / Then — der Verweis steht nur an der Stornorechnung (E10).
    assertThatThrownBy(() -> rechnungMitStorno(zustand, "R26-0002", ursprung, null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_storno_zu_bindung");
  }

  @Test
  void stornoZu_givenASecondStornoOfTheSameRechnung_thenRejectedByTheDatabase() {
    // Given
    final Long ursprung = ursprung("R26-0001");
    rechnungMitStorno("STORNORECHNUNG", "R26-0002", ursprung, null);

    // When / Then — ein zweites Storno derselben Rechnung scheitert schon hier (E10).
    assertThatThrownBy(() -> rechnungMitStorno("STORNORECHNUNG", "R26-0003", ursprung, null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_storno_zu_key");
  }

  @Test
  void stornoZu_givenAnUnknownRechnung_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(
            () -> rechnungMitStorno("STORNORECHNUNG", "R26-0002", Long.valueOf(999_999L), null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_storno_zu_id_fkey");
  }

  @ParameterizedTest
  @ValueSource(strings = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN"})
  void stornoGrund_givenAnotherStateThanStorniert_thenRejectedByTheDatabase(final String zustand) {
    // When / Then — ein Grund steht nur an der stornierten Rechnung.
    assertThatThrownBy(() -> rechnungMitStorno(zustand, "R26-0001", null, "Falscher Kunde"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_storno_grund_bindung");
  }

  @Test
  void stornoGrund_givenAStornorechnung_thenRejectedByTheDatabase() {
    // Given
    final Long ursprung = ursprung("R26-0001");

    // When / Then — auch die Stornorechnung traegt ihn nicht; er steht am Ursprung.
    assertThatThrownBy(() -> rechnungMitStorno("STORNORECHNUNG", "R26-0002", ursprung, "Grund"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_storno_grund_bindung");
  }

  @Test
  void stornoGrund_givenOnlySpace_thenRejectedByTheDatabase() {
    // When / Then — btrim mit demselben Zeichensatz wie am Angebot (V25).
    assertThatThrownBy(() -> rechnungMitStorno("STORNIERT", "R26-0001", null, " \t\n\r\f\u000B"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_storno_grund_text");
  }

  @Test
  void stornoGrund_givenMoreThan2000Characters_thenRejectedByTheDatabase() {
    // Given
    final String zuLang = "x".repeat(2001);

    // When / Then
    assertThatThrownBy(() -> rechnungMitStorno("STORNIERT", "R26-0001", null, zuLang))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_storno_grund_laenge");
  }

  @Test
  void stornoGrund_givenExactly2000Characters_thenAccepted() {
    // When
    final long id = rechnungMitStorno("STORNIERT", "R26-0001", null, "x".repeat(2000));

    // Then
    assertThat(
            jdbc.queryForObject(
                "SELECT length(storno_grund) FROM rechnung WHERE id = ?",
                Integer.class,
                Long.valueOf(id)))
        .isEqualTo(2000);
  }

  @Test
  void stornoGrund_givenAStornierteRechnungWithoutReason_thenAccepted() {
    // When — der Grund ist freiwillig (#509, Kriterium 2).
    final long id = rechnungMitStorno("STORNIERT", "R26-0001", null, null);

    // Then
    assertThat(id).isPositive();
  }

  @ParameterizedTest
  @ValueSource(strings = {"STORNIERT", "STORNORECHNUNG"})
  void rechnungGestellt_givenAStateOfTheStornoWithoutANumber_thenRejectedByTheDatabase(
      final String zustand) {
    // Given — beide sind gestellte Rechnungen; die Pflichtfelder gelten auch fuer sie.
    final Long verweis = "STORNORECHNUNG".equals(zustand) ? ursprung("R26-0001") : null;
    final Long angebot = Long.valueOf(angebotId);

    // When / Then
    assertThatThrownBy(
            () ->
                jdbc.queryForObject(
                    INSERT_STORNO, Long.class, angebot, zustand, null, verweis, null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_gestellt");
  }

  @Test
  void migration_thenTheStornoColumnsAreOptionalAndTheReferencePointsToTheRechnung() {
    // When — V41 (Plan #514, E15).
    final String verweis = Schutzspalten.spalte(jdbc, "rechnung", "storno_zu_id");
    final String grund = Schutzspalten.spalte(jdbc, "rechnung", "storno_grund");
    final String ziel = Schutzspalten.verweis(jdbc, "rechnung", "storno_zu_id");

    // Then — ohne ON DELETE wie jeder Fremdschluessel dieses Schemas.
    assertThat(verweis).isEqualTo("bigint YES -");
    assertThat(grund).isEqualTo("text YES -");
    assertThat(ziel).isEqualTo("rechnung.id NO ACTION");
  }

  private int mitSteuerbefreiung(
      final String zustand,
      final @Nullable String nummer,
      final String satz,
      final @Nullable String grund,
      final @Nullable String hinweis) {
    return jdbc.update(
        INSERT_STEUERBEFREIUNG,
        Long.valueOf(angebotId),
        zustand,
        nummer,
        satz,
        zustand,
        grund,
        hinweis);
  }

  @Test
  void steuerbefreiung_givenAnUnknownReason_thenRejectedByTheDatabase() {
    // When / Then — nur die Namen des Aufzaehlungstyps (Plan #544, E16; seit V46 mit der
    // Betriebsart, Plan #608, E13).
    assertThatThrownBy(() -> mitSteuerbefreiung("ENTWURF", null, "0.00", "UNBEKANNT", null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_steuerbefreiung_wert");
  }

  @Test
  void steuerbefreiung_givenKleinunternehmerOnADraft_thenRejectedByTheDatabase() {
    // When / Then — V46 (Plan #608, E13): Die Betriebsart ist kein Grund, den man am Entwurf
    // waehlt; sie steht erst mit dem Stellen an der Rechnung.
    assertThatThrownBy(() -> mitSteuerbefreiung("ENTWURF", null, "19.00", "KLEINUNTERNEHMER", null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_kleinunternehmer_gestellt");
  }

  @ParameterizedTest
  @ValueSource(strings = {"GESTELLT", "BEZAHLT", "ABGESCHRIEBEN"})
  void steuerbefreiung_givenKleinunternehmerOnAnIssuedRechnung_thenAccepted(final String zustand) {
    // When — ausserhalb des Entwurfs nimmt der CHECK den Wert an, mit Satz 0 und Hinweis wie
    // jeder Grund (E16 aus Plan #544 gilt weiter).
    final int betroffen =
        mitSteuerbefreiung(zustand, "R26-0001", "0.00", "KLEINUNTERNEHMER", "Hinweis");

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void steuerhinweis_givenANoteWithoutAReason_thenRejectedByTheDatabase() {
    // When / Then — ein Hinweis steht nur an einer Rechnung mit Grund.
    assertThatThrownBy(
            () -> mitSteuerbefreiung("GESTELLT", "R26-0001", "19.00", null, REVERSE_CHARGE))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_steuerhinweis_bindung");
  }

  @Test
  void steuerbefreiung_givenAnIssuedRechnungWithAReasonAndARateAboveZero_thenRejected() {
    // When / Then — gestellt mit Grund heisst Satz 0,00 (E2).
    assertThatThrownBy(
            () ->
                mitSteuerbefreiung(
                    "GESTELLT", "R26-0001", "19.00", "GESCHAEFTSKUNDE_EU", REVERSE_CHARGE))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_steuerbefreiung_gestellt");
  }

  @Test
  void steuerbefreiung_givenAnIssuedRechnungWithAReasonButNoNote_thenRejected() {
    // When / Then — gestellt mit Grund heisst festgeschriebener Hinweis (E4).
    assertThatThrownBy(
            () -> mitSteuerbefreiung("BEZAHLT", "R26-0001", "0.00", "AUSSERHALB_EU", null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_steuerbefreiung_gestellt");
  }

  @ParameterizedTest
  @ValueSource(strings = {"GESCHAEFTSKUNDE_EU", "AUSSERHALB_EU", "BILDUNGSLEISTUNG"})
  void steuerbefreiung_givenEveryReasonOnAnIssuedRechnungWithRateZeroAndNote_thenAccepted(
      final String grund) {
    // When — dieselbe Anweisung geht mit Satz 0 und Hinweis durch; sonst belegte der Fall oben
    // nur einen Tippfehler.
    final int betroffen = mitSteuerbefreiung("GESTELLT", "R26-0001", "0.00", grund, "Hinweis");

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void steuerbefreiung_givenADraftWithAReasonButNeitherRateZeroNorNote_thenAccepted() {
    // When — im Entwurf steht nur die Wahl; Satz und Hinweis schreibt erst das Stellen fest.
    final int betroffen = mitSteuerbefreiung("ENTWURF", null, "19.00", "BILDUNGSLEISTUNG", null);

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void migration_thenTheThreeColumnsAreOptionalWithoutDefault() {
    // When — V43 (Plan #544, E16): Bestehende Rechnungen stehen ohne UPDATE auf „Mit
    // Mehrwertsteuer" (Kriterium 12), weil keine der Spalten einen Vorgabewert traegt.
    final String grund = Schutzspalten.spalte(jdbc, "rechnung", "steuerbefreiung");
    final String hinweis = Schutzspalten.spalte(jdbc, "rechnung", "steuerhinweis");
    final String ustId = Schutzspalten.spalte(jdbc, "rechnung", "empfaenger_umsatzsteuer_id");

    // Then
    assertThat(List.of(grund, hinweis, ustId)).containsOnly("character varying YES -");
  }

  private int mitZustand(final String zustand) {
    return jdbc.update(
        INSERT_MIT_ZUSTAND, Long.valueOf(angebotId), zustand, "R26-0001", STEUERSATZ);
  }

  @ParameterizedTest
  @ValueSource(strings = {"GESTELLT", "ABGESCHRIEBEN"})
  void bezahltAm_givenANotPaidRow_thenRejectedByTheDatabase(final String zustand) {
    // Given — Plan #587, E2: ein Zahlungsdatum gibt es nur bei BEZAHLT.
    mitZustand(zustand);

    // When / Then
    assertThatThrownBy(() -> jdbc.update("UPDATE rechnung SET bezahlt_am = DATE '2026-10-05'"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_bezahlt_am_nur_bezahlt");
  }

  @Test
  void bezahltAm_givenADateBeforeTheInvoiceDate_thenRejectedByTheDatabase() {
    // Given — das Rechnungsdatum ist der 30. September.
    mitZustand("BEZAHLT");

    // When / Then
    assertThatThrownBy(() -> jdbc.update("UPDATE rechnung SET bezahlt_am = DATE '2026-09-29'"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_bezahlt_am_nicht_vor_rechnung");
  }

  @Test
  void bezahltAm_givenTheInvoiceDateOnAPaidRow_thenAccepted() {
    // Given
    mitZustand("BEZAHLT");

    // When — der Tag des Rechnungsdatums ist erlaubt (#507, Kriterium 12).
    final int betroffen = jdbc.update("UPDATE rechnung SET bezahlt_am = DATE '2026-09-30'");

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void bezahltAm_givenNullOnAPaidRow_thenAccepted() {
    // When — bezahlte Altbestaende bleiben ohne Datum (#507, Kriterium 15).
    final int betroffen = mitZustand("BEZAHLT");

    // Then
    assertThat(betroffen).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM rechnung WHERE zustand = 'BEZAHLT' AND bezahlt_am IS NULL",
                Integer.class))
        .isEqualTo(1);
  }
}
