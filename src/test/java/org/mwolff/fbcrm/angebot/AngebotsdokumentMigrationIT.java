package org.mwolff.fbcrm.angebot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Prueft {@code V45__angebotsdokument.sql}: Angebotsnummer, „Gueltig bis" und die Einstellungen der
 * Angebotsnummer (Issue #579; Plan #578, E2, E4, E16).
 *
 * <p>Wie in {@code LeistungsmonatMigrationIT} migriert der Test ein eigenes Schema zuerst bis
 * Version 44, legt dort ein Angebot an und migriert danach zu Ende. Im Schema der Suite gibt es den
 * Zustand vor V45 nicht mehr.
 *
 * <p>Gegenstand ist, dass die Migration nichts nachfuellt — ein bestehendes Angebot hat danach
 * weder Nummer noch „Gueltig bis" — und dass die Datenbank die Regeln selbst haelt: „Gueltig bis"
 * nie vor dem Angebotsdatum, keine Nummer zweimal ohne Ruecksicht auf Gross- und Kleinschreibung.
 */
class AngebotsdokumentMigrationIT extends AbstractIntegrationTest {

  private static final String PROBE = "migration_v45";

  private final JdbcTemplate jdbc;
  private final DataSource dataSource;

  private long firma;
  private long angebot;

  @Autowired
  AngebotsdokumentMigrationIT(final JdbcTemplate jdbc, final DataSource dataSource) {
    this.jdbc = jdbc;
    this.dataSource = dataSource;
  }

  private Flyway flywayBis(final String ziel) {
    return Flyway.configure()
        .dataSource(dataSource)
        .schemas(PROBE)
        .locations("classpath:db/migration")
        .target(ziel)
        .cleanDisabled(false)
        .load();
  }

  @BeforeEach
  void migriereBisVierundvierzigUndLegeEinAngebotAnDannZuEnde() {
    final Flyway bisVierundvierzig = flywayBis("44");
    bisVierundvierzig.clean();
    bisVierundvierzig.migrate();
    jdbc.update("INSERT INTO " + PROBE + ".firma (name) VALUES ('IT Bildungshaus')");
    firma = jdbc.queryForObject("SELECT id FROM " + PROBE + ".firma", Long.class).longValue();
    angebot = angebotAm("2026-11-02");
    flywayBis("latest").migrate();
  }

  @AfterEach
  void raeumeDasSchemaAb() {
    flywayBis("latest").clean();
  }

  private long angebotAm(final String datum) {
    return jdbc.queryForObject(
            "INSERT INTO "
                + PROBE
                + ".angebot (firma_id, status, titel, angebot_datum)"
                + " VALUES (?, 'ANGELEGT', 'KI Workshop I', CAST(? AS date)) RETURNING id",
            Long.class,
            Long.valueOf(firma),
            datum)
        .longValue();
  }

  @Test
  void migration_givenAnExistingAngebot_thenItHasNeitherNummerNorGueltigBis() {
    // When — die Migration lief in @BeforeEach.
    final Map<String, Object> zeile =
        jdbc.queryForMap(
            "SELECT nummer, gueltig_bis FROM " + PROBE + ".angebot WHERE id = ?",
            Long.valueOf(angebot));

    // Then — ein Angebot ohne Dokument hat keine Nummer (#504, Ziel).
    assertThat(zeile).containsEntry("nummer", null).containsEntry("gueltig_bis", null);
  }

  @Test
  void gueltigBis_givenADayBeforeTheAngebotsdatum_thenTheCheckRejects() {
    // When / Then — E16: der CHECK angebot_gueltig_bis
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE " + PROBE + ".angebot SET gueltig_bis = DATE '2026-11-01' WHERE id = ?",
                    Long.valueOf(angebot)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("angebot_gueltig_bis");
  }

  @Test
  void gueltigBis_givenTheAngebotsdatumItself_thenAccepted() {
    // When
    final int geaendert =
        jdbc.update(
            "UPDATE " + PROBE + ".angebot SET gueltig_bis = DATE '2026-11-02' WHERE id = ?",
            Long.valueOf(angebot));

    // Then
    assertThat(geaendert).isEqualTo(1);
  }

  @Test
  void nummer_givenTheSameNummerInOtherCase_thenTheIndexRejects() {
    // Given — E2: „AN-1" und „an-1" sind dieselbe Nummer.
    final long zweites = angebotAm("2026-11-03");
    jdbc.update(
        "UPDATE " + PROBE + ".angebot SET nummer = 'AN-2026-0001' WHERE id = ?",
        Long.valueOf(angebot));

    // When / Then
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE " + PROBE + ".angebot SET nummer = 'an-2026-0001' WHERE id = ?",
                    Long.valueOf(zweites)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("angebot_nummer_lower_key");
  }

  @Test
  void einstellungen_thenOneRowWithTheDefaultPatternAndNoCounterRow() {
    // When
    final Map<String, Object> einstellungen =
        jdbc.queryForMap(
            "SELECT id, nummer_muster, version, geaendert_von FROM "
                + PROBE
                + ".angebot_einstellungen");

    // Then — E4: das Muster AN-{JJJJ}-{NNNN}, Stand 0; der Kreis hat noch keine Jahreszeile, und
    // eine fehlende Zeile heisst „naechste Nummer 1" (#504, Kriterium 16).
    assertThat(einstellungen)
        .containsEntry("id", (short) 1)
        .containsEntry("nummer_muster", "AN-{JJJJ}-{NNNN}")
        .containsEntry("version", 0L)
        .containsEntry("geaendert_von", null);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM " + PROBE + ".angebot_nummernkreis", Integer.class))
        .isZero();
  }

  @Test
  void einstellungen_givenASecondRow_thenRejected() {
    // When / Then — genau eine Zeile je Instanz, wie bei rechnung_einstellungen (V14).
    assertThatThrownBy(
            () -> jdbc.update("INSERT INTO " + PROBE + ".angebot_einstellungen (id) VALUES (2)"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void nummernkreis_givenANaechsteNummerBelowOne_thenRejected() {
    // When / Then
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "INSERT INTO "
                        + PROBE
                        + ".angebot_nummernkreis (jahr, naechste_nummer) VALUES (2026, 0)"))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
