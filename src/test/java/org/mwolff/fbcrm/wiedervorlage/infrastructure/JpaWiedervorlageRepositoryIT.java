package org.mwolff.fbcrm.wiedervorlage.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Der Wiedervorlage-Adapter gegen eine echte PostgreSQL-Instanz (Plan #568, E2, E3, E4).
 *
 * <p>Gegenstand ist, was nur der Weg ueber JPA und Datenbank zeigt: Die Version zaehlt beim
 * Wiederverwenden nach dem Erledigen weiter, eine zweite Anlage am selben Traeger verletzt {@code
 * UNIQUE} und steigt ungefangen auf (E5), und die faelligen enden genau am Tag {@code bis}.
 */
class JpaWiedervorlageRepositoryIT extends AbstractIntegrationTest {

  private static final Instant ANGELEGT = Instant.parse("2026-12-01T08:00:00Z");
  private static final Instant ERLEDIGT = Instant.parse("2026-12-02T10:00:00Z");
  private static final Instant NEU_GESETZT = Instant.parse("2026-12-03T09:00:00Z");
  private static final LocalDate BIS = LocalDate.parse("2026-12-15");

  private final JpaWiedervorlageRepository repository;
  private final JdbcTemplate jdbc;

  private long konto;
  private long firma;
  private long angebot;

  @Autowired
  JpaWiedervorlageRepositoryIT(
      final JpaWiedervorlageRepository repository, final JdbcTemplate jdbc) {
    this.repository = repository;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeTraegerUndKontoAn() {
    jdbc.execute("TRUNCATE wiedervorlage, angebot, firma RESTART IDENTITY CASCADE");
    leereKonten(jdbc);
    konto =
        jdbc.queryForObject(
                "INSERT INTO account (email, display_name, role)"
                    + " VALUES ('manne@example.org', 'Manne', 'C_LEVEL') RETURNING id",
                Long.class)
            .longValue();
    firma = neueFirma("Adler AG");
    angebot =
        jdbc.queryForObject(
                "INSERT INTO angebot (firma_id, status, angebot_datum)"
                    + " VALUES (?, 'ANGELEGT', DATE '2026-11-20') RETURNING id",
                Long.class,
                firma)
            .longValue();
  }

  private long neueFirma(final String name) {
    return jdbc.queryForObject("INSERT INTO firma (name) VALUES (?) RETURNING id", Long.class, name)
        .longValue();
  }

  private Wiedervorlage neu(final Traeger traeger, final LocalDate datum) {
    return Wiedervorlage.neu(traeger, datum, "Nachfassen", konto, ANGELEGT);
  }

  @Test
  void save_thenAssignsAnIdAndFindByTraegerReadsEveryValueBack() {
    // When
    final Wiedervorlage gesichert = repository.save(neu(new Traeger.Angebot(angebot), BIS));

    // Then
    assertThat(gesichert.id()).isNotNull();
    assertThat(gesichert.version()).isZero();
    assertThat(repository.findByTraeger(new Traeger.Angebot(angebot))).contains(gesichert);
    assertThat(repository.findByTraeger(new Traeger.Firma(firma))).isEmpty();
  }

  @Test
  void save_givenASetAfterErledigt_thenTheSameRowIsReusedAndTheVersionCountsOn() {
    // Given
    final Traeger traeger = new Traeger.Firma(firma);
    final Wiedervorlage gesichert = repository.save(neu(traeger, BIS));
    final Wiedervorlage erledigt = repository.save(gesichert.erledigt(konto, ERLEDIGT));

    // When — E4: ein neues Setzen verwendet die Zeile weiter und leert den Vermerk.
    final Wiedervorlage wieder =
        repository.save(erledigt.gesetzt(BIS.plusDays(30), "Folgeauftrag", konto, NEU_GESETZT));

    // Then
    assertThat(erledigt.version()).isEqualTo(1L);
    assertThat(wieder.version()).isEqualTo(2L);
    assertThat(wieder.id()).isEqualTo(gesichert.id());
    assertThat(repository.findByTraeger(traeger))
        .hasValueSatisfying(
            zeile -> {
              assertThat(zeile.istErledigt()).isFalse();
              assertThat(zeile.erledigtVon()).isNull();
              assertThat(zeile.datum()).isEqualTo(BIS.plusDays(30));
              assertThat(zeile.notiz()).isEqualTo("Folgeauftrag");
              assertThat(zeile.updatedAt()).isEqualTo(NEU_GESETZT);
              assertThat(zeile.createdAt()).isEqualTo(ANGELEGT);
            });
  }

  @Test
  void save_givenASecondNewWiedervorlageAtTheSameTraeger_thenUniqueRejectsIt() {
    // Given — E5: der Bestand faengt die Verletzung nicht, das tut der Anwendungsfall.
    final Traeger traeger = new Traeger.Angebot(angebot);
    repository.save(neu(traeger, BIS));
    final Wiedervorlage zweite = neu(traeger, BIS.plusDays(1));

    // When / Then
    assertThatThrownBy(() -> repository.save(zweite))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("wiedervorlage_angebot_eindeutig");
  }

  @Test
  void findFaelligBis_thenTakesDatumEqualToBisButNotTheDayAfterAndLeavesOutErledigte() {
    // Given
    final long baum = neueFirma("Baum GmbH");
    final long ceder = neueFirma("Ceder KG");
    final Wiedervorlage amTag = repository.save(neu(new Traeger.Angebot(angebot), BIS));
    final Wiedervorlage frueher = repository.save(neu(new Traeger.Firma(firma), BIS.minusDays(9)));
    repository.save(neu(new Traeger.Firma(baum), BIS.plusDays(1)));
    final Wiedervorlage erledigt = repository.save(neu(new Traeger.Firma(ceder), BIS));
    repository.save(erledigt.erledigt(konto, ERLEDIGT));

    // When
    final List<Wiedervorlage> faellig = repository.findFaelligBis(BIS);

    // Then
    assertThat(faellig)
        .extracting(Wiedervorlage::id)
        .containsExactlyInAnyOrder(amTag.id(), frueher.id());
  }
}
