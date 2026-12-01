package org.mwolff.fbcrm.firma;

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
 * Prueft das Schema des Verlaufs an der Firma nach {@code V42__firma_verlauf.sql} gegen eine echte
 * PostgreSQL-Instanz (Plan #527, E2, E3, E4, E5, E14).
 *
 * <p>Gegenstand sind die Zusagen, die allein die Datenbank haelt: Der Text ist nie leer und nie
 * laenger als 2.000 Zeichen, ein Eintrag haengt an einer vorhandenen Firma und an einem vorhandenen
 * Konto, und ein genannter Ansprechpartner gehoert zur Firma des Eintrags. Gearbeitet wird mit
 * {@link JdbcTemplate} und direkten Anweisungen — am Bestand vorbei, wie es die CHECKs verlangen.
 */
class FirmaVerlaufSchemaIT extends AbstractIntegrationTest {

  private static final String INSERT_EINTRAG =
      "INSERT INTO firma_verlauf (firma_id, verfasser_id, ansprechpartner_id, text)"
          + " VALUES (?, ?, ?, ?)";

  private static final String TEXT = "Telefonat: Kunde ruft zurueck.";

  private final JdbcTemplate jdbc;

  private long adler;
  private long baum;
  private long partnerVonAdler;
  private long partnerVonBaum;
  private long verfasser;

  @Autowired
  FirmaVerlaufSchemaIT(final JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeZweiFirmenAn() {
    jdbc.execute("TRUNCATE firma_verlauf, ansprechpartner, firma RESTART IDENTITY CASCADE");
    adler = firma("Adler AG");
    baum = firma("Baum GmbH");
    partnerVonAdler = ansprechpartner(adler);
    partnerVonBaum = ansprechpartner(baum);
    leereKonten(jdbc);
    verfasser =
        jdbc.queryForObject(
                "INSERT INTO account (email, display_name, role)"
                    + " VALUES ('manne@example.org', 'Manne', 'C_LEVEL') RETURNING id",
                Long.class)
            .longValue();
  }

  private long firma(final String name) {
    return jdbc.queryForObject("INSERT INTO firma (name) VALUES (?) RETURNING id", Long.class, name)
        .longValue();
  }

  private long ansprechpartner(final long firmaId) {
    return jdbc.queryForObject(
            "INSERT INTO ansprechpartner (firma_id, nachname) VALUES (?, 'Mustermann')"
                + " RETURNING id",
            Long.class,
            firmaId)
        .longValue();
  }

  private int eintrag(final long firmaId, final @Nullable Long partner, final String text) {
    return jdbc.update(INSERT_EINTRAG, firmaId, verfasser, partner, text);
  }

  private int eintrag(final String text) {
    return eintrag(adler, null, text);
  }

  /** Die Definition einer benannten Regel aus dem Katalog, wie PostgreSQL sie ausgibt. */
  private String regel(final String name) {
    return jdbc.queryForObject(
        "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = ?",
        String.class,
        name);
  }

  @Test
  void eintrag_givenATextWithoutAnsprechpartner_thenAcceptedWithTimestampsAndVersionSet() {
    // When
    final int betroffen = eintrag(TEXT);

    // Then
    assertThat(betroffen).isEqualTo(1);
    final Integer unvollstaendig =
        jdbc.queryForObject(
            "SELECT count(*) FROM firma_verlauf WHERE created_at IS NULL OR updated_at IS NULL"
                + " OR version <> 0 OR geaendert_von IS NOT NULL OR geloescht_am IS NOT NULL",
            Integer.class);
    assertThat(unvollstaendig).isZero();
  }

  @Test
  void eintrag_givenAnAnsprechpartnerOfTheSameFirma_thenAccepted() {
    // When
    final int betroffen = eintrag(adler, Long.valueOf(partnerVonAdler), TEXT);

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void eintrag_givenAnAnsprechpartnerOfAnotherFirma_thenRejectedByTheDatabase() {
    // Given — E3: der Ansprechpartner der Baum GmbH an einem Eintrag der Adler AG.
    final Long fremderPartner = Long.valueOf(partnerVonBaum);

    // When / Then
    assertThatThrownBy(() -> eintrag(adler, fremderPartner, TEXT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_ansprechpartner");
  }

  @Test
  void eintrag_givenAnUnknownAnsprechpartner_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> eintrag(adler, 4711L, TEXT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_ansprechpartner");
  }

  @Test
  void eintrag_givenAnUnknownFirma_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> eintrag(4711L, null, TEXT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_firma");
  }

  @Test
  void eintrag_givenAnUnknownVerfasser_thenRejectedByTheDatabase() {
    // When / Then — E6: der Verfasser ist ein Konto.
    assertThatThrownBy(() -> jdbc.update(INSERT_EINTRAG, adler, 4711L, null, TEXT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_verfasser");
  }

  @Test
  void eintrag_givenNoVerfasser_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> jdbc.update(INSERT_EINTRAG, adler, null, null, TEXT))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void text_givenAnEmptyText_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> eintrag(""))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_text");
  }

  /**
   * Jede Art Leerraum einzeln, nicht nur das Leerzeichen: {@code btrim} ohne Zeichensatz schneidet
   * in PostgreSQL nur das Leerzeichen ab (E14, Begruendung in {@code V12}).
   */
  @ParameterizedTest
  @ValueSource(strings = {"   ", "\n", "\t", "\r", "\f", "\u000B", "  \n\t \u000B\r\f "})
  void text_givenATextOfWhitespaceOnly_thenRejectedByTheDatabase(final String leerraum) {
    // When / Then
    assertThatThrownBy(() -> eintrag(leerraum))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_text");
  }

  @Test
  void text_givenAVInTheText_thenAccepted() {
    // When — der Vertikaltabulator steht oktal im Zeichensatz, nicht als \v, das fuer v stuende.
    final int betroffen = eintrag("v");

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void text_given2001Characters_thenRejectedByTheDatabase() {
    final String zuLang = "x".repeat(2001);

    // When / Then
    assertThatThrownBy(() -> eintrag(zuLang))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_laenge");
  }

  @Test
  void text_givenExactly2000Characters_thenAccepted() {
    // When
    final int betroffen = eintrag("x".repeat(2000));

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void geloeschtVon_givenNoDeletionTime_thenRejectedByTheDatabase() {
    // Given
    eintrag(TEXT);
    final Long konto = Long.valueOf(verfasser);

    // When / Then — E4: ein Urheber der Loeschung steht nur an einer geloeschten Zeile.
    assertThatThrownBy(() -> jdbc.update("UPDATE firma_verlauf SET geloescht_von = ?", konto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_geloescht_bindung");
  }

  @Test
  void geloeschtVon_givenADeletionTime_thenAccepted() {
    // Given
    eintrag(TEXT);

    // When
    final int betroffen =
        jdbc.update(
            "UPDATE firma_verlauf SET geloescht_am = now(), geloescht_von = ?",
            Long.valueOf(verfasser));

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void migration_thenTheProtectionColumnsMatchThoseOfTheComments() {
    // When — E4, E5: dieselben Schutzspalten wie angebot_kommentar nach V33 und V34.
    final String version = Schutzspalten.spalte(jdbc, "firma_verlauf", "version");
    final String urheber = Schutzspalten.spalte(jdbc, "firma_verlauf", "geaendert_von");
    final String zeitpunkt = Schutzspalten.spalte(jdbc, "firma_verlauf", "geloescht_am");
    final String loescher = Schutzspalten.spalte(jdbc, "firma_verlauf", "geloescht_von");

    // Then
    assertThat(version).isEqualTo("bigint NO 0");
    assertThat(urheber).isEqualTo("bigint YES -");
    assertThat(zeitpunkt).isEqualTo("timestamp with time zone YES -");
    assertThat(loescher).isEqualTo("bigint YES -");
    assertThat(Schutzspalten.verweis(jdbc, "firma_verlauf", "geaendert_von"))
        .isEqualTo("account.id NO ACTION");
    assertThat(Schutzspalten.verweis(jdbc, "firma_verlauf", "geloescht_von"))
        .isEqualTo("account.id NO ACTION");
    assertThat(Schutzspalten.verweis(jdbc, "firma_verlauf", "verfasser_id"))
        .isEqualTo("account.id NO ACTION");
  }

  @Test
  void migration_thenTheForeignKeysAreNamedAndTheCompositeOneReachesTheAnsprechpartner() {
    // When — E3: firma_id steht in zwei Fremdschluesseln, darum aus pg_constraint gelesen.
    final String firma = regel("firma_verlauf_firma");
    final String partner = regel("firma_verlauf_ansprechpartner");
    final String eindeutig = regel("ansprechpartner_id_firma");

    // Then — ohne ON DELETE wie jeder Fremdschluessel dieses Schemas.
    assertThat(firma).isEqualTo("FOREIGN KEY (firma_id) REFERENCES firma(id)");
    assertThat(partner)
        .isEqualTo(
            "FOREIGN KEY (ansprechpartner_id, firma_id) REFERENCES ansprechpartner(id, firma_id)");
    assertThat(eindeutig).isEqualTo("UNIQUE (id, firma_id)");
  }

  @Test
  void migration_thenBothIndexesExist() {
    // When
    final Integer indizes =
        jdbc.queryForObject(
            "SELECT count(*) FROM pg_indexes WHERE schemaname = 'public'"
                + " AND indexname IN ('firma_verlauf_firma_idx', 'firma_verlauf_verfasser_idx')",
            Integer.class);

    // Then
    assertThat(indizes).isEqualTo(2);
  }

  @Test
  void eintrag_givenTheFirmaIsTruncated_thenTheEntryGoesWithIt() {
    // Given — die Firmen-ITs leeren per TRUNCATE … CASCADE; das darf der Verlauf nicht verhindern.
    eintrag(adler, Long.valueOf(partnerVonAdler), TEXT);

    // When
    jdbc.execute("TRUNCATE firma RESTART IDENTITY CASCADE");

    // Then
    final Integer verbleibend =
        jdbc.queryForObject("SELECT count(*) FROM firma_verlauf", Integer.class);
    assertThat(verbleibend).isZero();
  }
}
