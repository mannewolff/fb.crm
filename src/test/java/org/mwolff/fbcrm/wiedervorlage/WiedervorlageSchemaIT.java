package org.mwolff.fbcrm.wiedervorlage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
 * Prueft das Schema der Wiedervorlage nach {@code V44__wiedervorlage.sql} gegen eine echte
 * PostgreSQL-Instanz (Plan #568, E2, E3, E10, E11, E12).
 *
 * <p>Gegenstand sind die Zusagen, die allein die Datenbank haelt: genau ein Traeger, hoechstens
 * eine Wiedervorlage je Traeger, eine Notiz bis 200 Zeichen ohne Zeilenumbruch und nie nur aus
 * Leerraum, ein Datum als Pflicht und die Verweise auf Angebot, Firma und Konto. Gearbeitet wird
 * mit {@link JdbcTemplate} und direkten Anweisungen — am Bestand vorbei, wie es die CHECKs
 * verlangen.
 */
class WiedervorlageSchemaIT extends AbstractIntegrationTest {

  private static final String INSERT =
      "INSERT INTO wiedervorlage (angebot_id, firma_id, datum, notiz, geaendert_von)"
          + " VALUES (?, ?, DATE '2026-12-15', ?, ?)";

  private final JdbcTemplate jdbc;

  private long firma;
  private long angebot;
  private long konto;

  @Autowired
  WiedervorlageSchemaIT(final JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeTraegerUndKontoAn() {
    jdbc.execute("TRUNCATE wiedervorlage, angebot, firma RESTART IDENTITY CASCADE");
    firma = neueFirma("Adler AG");
    angebot =
        jdbc.queryForObject(
                "INSERT INTO angebot (firma_id, status, angebot_datum)"
                    + " VALUES (?, 'ANGELEGT', DATE '2026-11-20') RETURNING id",
                Long.class,
                firma)
            .longValue();
    leereKonten(jdbc);
    konto =
        jdbc.queryForObject(
                "INSERT INTO account (email, display_name, role)"
                    + " VALUES ('manne@example.org', 'Manne', 'C_LEVEL') RETURNING id",
                Long.class)
            .longValue();
  }

  private long neueFirma(final String name) {
    return jdbc.queryForObject("INSERT INTO firma (name) VALUES (?) RETURNING id", Long.class, name)
        .longValue();
  }

  private int anFirma(final @Nullable String notiz) {
    return jdbc.update(INSERT, null, firma, notiz, konto);
  }

  private int anAngebot(final @Nullable String notiz) {
    return jdbc.update(INSERT, angebot, null, notiz, konto);
  }

  private String regel(final String name) {
    return jdbc.queryForObject(
        "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = ?",
        String.class,
        name);
  }

  @Test
  void insert_givenAnAngebot_thenAcceptedWithTimestampsAndVersionSet() {
    // When
    final int betroffen = anAngebot("Nachfassen");

    // Then
    assertThat(betroffen).isEqualTo(1);
    final Integer unvollstaendig =
        jdbc.queryForObject(
            "SELECT count(*) FROM wiedervorlage WHERE created_at IS NULL OR updated_at IS NULL"
                + " OR version <> 0 OR geloescht_am IS NOT NULL",
            Integer.class);
    assertThat(unvollstaendig).isZero();
  }

  @Test
  void insert_givenAFirma_thenAccepted() {
    // When / Then
    assertThat(anFirma("Nachfassen")).isEqualTo(1);
  }

  @Test
  void insert_givenNoTraeger_thenRejectedByTheDatabase() {
    // When / Then — E2: genau ein Traeger.
    assertThatThrownBy(() -> jdbc.update(INSERT, null, null, null, konto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_traeger");
  }

  @Test
  void insert_givenBothTraeger_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> jdbc.update(INSERT, angebot, firma, null, konto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_traeger");
  }

  @Test
  void insert_givenASecondAtTheSameAngebot_thenRejectedByTheDatabase() {
    // Given — Kriterium 4: hoechstens eine je Traeger, auch eine erledigte zaehlt (E4).
    anAngebot(null);

    // When / Then
    assertThatThrownBy(() -> anAngebot(null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_angebot_eindeutig");
  }

  @Test
  void insert_givenASecondAtTheSameFirma_thenRejectedByTheDatabase() {
    // Given
    anFirma(null);

    // When / Then
    assertThatThrownBy(() -> anFirma(null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_firma_eindeutig");
  }

  @Test
  void insert_givenOneAtTheAngebotAndOneAtItsFirma_thenBothAccepted() {
    // When — NULL zaehlt in Postgres nicht als Dublette (E2).
    anAngebot(null);
    final int betroffen = anFirma(null);

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void notiz_given201Characters_thenRejectedByTheDatabase() {
    // Given
    final String zuLang = "x".repeat(201);

    // When / Then
    assertThatThrownBy(() -> anFirma(zuLang))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_notiz_laenge");
  }

  @Test
  void notiz_givenExactly200Characters_thenAccepted() {
    // When / Then
    assertThat(anFirma("x".repeat(200))).isEqualTo(1);
  }

  @Test
  void notiz_givenNull_thenAccepted() {
    // When / Then — die Notiz ist freiwillig.
    assertThat(anFirma(null)).isEqualTo(1);
  }

  @ParameterizedTest
  @ValueSource(strings = {"erste\nzweite", "erste\rzweite"})
  void notiz_givenALineBreak_thenRejectedByTheDatabase(final String mehrzeilig) {
    // When / Then — E11: die Notiz ist einzeilig.
    assertThatThrownBy(() -> anFirma(mehrzeilig))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_notiz_einzeilig");
  }

  /**
   * Leerraum ohne Umbruch, damit die Regel {@code wiedervorlage_notiz_text} selbst greift und nicht
   * die einzeilige; Zeichensatz von {@code btrim} wie in {@code V12}.
   */
  @ParameterizedTest
  @ValueSource(strings = {"", "   ", "\t", "\f", "\u000B", " \t\u000B\f "})
  void notiz_givenWhitespaceOnly_thenRejectedByTheDatabase(final String leerraum) {
    // When / Then
    assertThatThrownBy(() -> anFirma(leerraum))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_notiz_text");
  }

  @Test
  void notiz_givenAV_thenAccepted() {
    // When — der Vertikaltabulator steht oktal im Zeichensatz, nicht als \v, das fuer v stuende.
    assertThat(anFirma("v")).isEqualTo(1);
  }

  @Test
  void datum_givenNull_thenRejectedByTheDatabase() {
    // When / Then — E12: das Datum ist Pflicht.
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO wiedervorlage (firma_id, datum, geaendert_von) VALUES (?, NULL, ?)",
                    firma,
                    konto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("datum");
  }

  @Test
  void geaendertVon_givenNull_thenRejectedByTheDatabase() {
    // When / Then — E10: die Person, die zuletzt gespeichert hat, steht immer an der Zeile.
    assertThatThrownBy(() -> jdbc.update(INSERT, null, firma, null, null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("geaendert_von");
  }

  @Test
  void insert_givenAnUnknownAngebot_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> jdbc.update(INSERT, 4711L, null, null, konto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_angebot");
  }

  @Test
  void insert_givenAnUnknownFirma_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> jdbc.update(INSERT, null, 4711L, null, konto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_firma");
  }

  @Test
  void insert_givenAnUnknownKonto_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> jdbc.update(INSERT, null, firma, null, 4711L))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_geaendert_von");
  }

  @Test
  void geloeschtVon_givenNoErledigtAm_thenRejectedByTheDatabase() {
    // Given
    anFirma(null);
    final Long wer = Long.valueOf(konto);

    // When / Then — E3: ein Urheber des Erledigens steht nur an einer erledigten Zeile.
    assertThatThrownBy(() -> jdbc.update("UPDATE wiedervorlage SET geloescht_von = ?", wer))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_geloescht_bindung");
  }

  @Test
  void geloeschtVon_givenAnErledigtAm_thenAccepted() {
    // Given
    anFirma(null);

    // When
    final int betroffen =
        jdbc.update(
            "UPDATE wiedervorlage SET geloescht_am = now(), geloescht_von = ?",
            Long.valueOf(konto));

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void migration_thenTheProtectionColumnsAreThoseOfLoeschbareZeileWithAMandatoryUrheber() {
    // When — E3, E10: wie firma_verlauf, nur geaendert_von ist Pflicht.
    final String version = Schutzspalten.spalte(jdbc, "wiedervorlage", "version");
    final String urheber = Schutzspalten.spalte(jdbc, "wiedervorlage", "geaendert_von");
    final String zeitpunkt = Schutzspalten.spalte(jdbc, "wiedervorlage", "geloescht_am");
    final String erlediger = Schutzspalten.spalte(jdbc, "wiedervorlage", "geloescht_von");

    // Then
    assertThat(version).isEqualTo("bigint NO 0");
    assertThat(urheber).isEqualTo("bigint NO -");
    assertThat(zeitpunkt).isEqualTo("timestamp with time zone YES -");
    assertThat(erlediger).isEqualTo("bigint YES -");
    assertThat(Schutzspalten.verweis(jdbc, "wiedervorlage", "geaendert_von"))
        .isEqualTo("account.id NO ACTION");
    assertThat(Schutzspalten.verweis(jdbc, "wiedervorlage", "geloescht_von"))
        .isEqualTo("account.id NO ACTION");
  }

  @Test
  void migration_thenTheTraegerReferencesHaveNoOnDelete() {
    // When / Then — wie jeder Fremdschluessel dieses Schemas.
    assertThat(Schutzspalten.verweis(jdbc, "wiedervorlage", "angebot_id"))
        .isEqualTo("angebot.id NO ACTION");
    assertThat(Schutzspalten.verweis(jdbc, "wiedervorlage", "firma_id"))
        .isEqualTo("firma.id NO ACTION");
    assertThat(regel("wiedervorlage_traeger"))
        .isEqualTo("CHECK (((angebot_id IS NULL) <> (firma_id IS NULL)))");
  }

  @Test
  void migration_thenTheIndexesExist() {
    // When
    final Integer indizes =
        jdbc.queryForObject(
            "SELECT count(*) FROM pg_indexes WHERE schemaname = 'public' AND indexname IN"
                + " ('wiedervorlage_datum_idx', 'wiedervorlage_geaendert_von_idx',"
                + " 'wiedervorlage_geloescht_von_idx', 'wiedervorlage_angebot_eindeutig',"
                + " 'wiedervorlage_firma_eindeutig')",
            Integer.class);

    // Then
    assertThat(indizes).isEqualTo(5);
  }

  @Test
  void insert_givenTheTraegerIsTruncated_thenTheWiedervorlageGoesWithIt() {
    // Given — die Angebots- und Firmen-ITs leeren per TRUNCATE … CASCADE.
    anAngebot(null);
    anFirma(null);

    // When
    jdbc.execute("TRUNCATE firma RESTART IDENTITY CASCADE");

    // Then
    final Integer verbleibend =
        jdbc.queryForObject("SELECT count(*) FROM wiedervorlage", Integer.class);
    assertThat(verbleibend).isZero();
  }
}
