package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Schutzspalten;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Rechnungseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.RechnungseinstellungenRepository;
import org.mwolff.fbcrm.rechnung.domain.Zeilenstand;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Der Port auf den Bestand gegen eine echte PostgreSQL-Instanz.
 *
 * <p>Zwei Zusagen sind nur hier pruefbar, weil sie am Zusammenspiel von Abbildung und Schema
 * haengen und nicht an der Abbildung allein ({@code JpaRechnungseinstellungenRepositoryTest} gegen
 * ein gemocktes Spring-Data-Repository). Erstens: Auf der frischen Datenbank liest der Port ohne
 * Sonderzweig die Vorbelegungen — die Migration hat die eine Zeile schon angelegt. Zweitens: {@code
 * speichere} schreibt die bestehende Zeile fort und legt keine zweite an; dass die Kennung von
 * Anfang an steht, macht aus dem {@code save} ein UPDATE.
 *
 * <p>Der Ausgangszustand wird vor jeder Methode wiederhergestellt, wie ihn die Migration
 * hinterlaesst; die Datenbank der Suite ist geteilt.
 */
class RechnungseinstellungenPersistenceIT extends AbstractIntegrationTest {

  private static final Instant GEAENDERT = Instant.parse("2026-09-30T12:00:00Z");

  private final RechnungseinstellungenRepository repository;
  private final JdbcTemplate jdbc;

  private long konto;

  @Autowired
  RechnungseinstellungenPersistenceIT(
      final RechnungseinstellungenRepository repository, final JdbcTemplate jdbc) {
    this.repository = repository;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void stelleDenStandDerMigrationHer() {
    jdbc.execute("DELETE FROM rechnung_einstellungen");
    jdbc.execute("INSERT INTO rechnung_einstellungen DEFAULT VALUES");
    jdbc.execute("DELETE FROM rechnung_nummernkreis");
    leereKonten(jdbc);
    konto = Schutzspalten.konto(jdbc);
  }

  @Test
  void lies_givenTheFreshDatabase_thenAnswersWithTheDefaults() {
    // When — Kriterium 11: die Vorbelegungen sind von Anfang an da.
    final Rechnungseinstellungen gelesen = repository.lies();

    // Then
    assertThat(gelesen)
        .isEqualTo(
            new Rechnungseinstellungen(
                new Nummernmuster("{NNNN}-{JJJJ}"), new BigDecimal("19.00"), 10, false));
  }

  @Test
  void speichere_thenLiesAnswersWithTheStoredValues() {
    // Given
    final Rechnungseinstellungen neu =
        new Rechnungseinstellungen(
            new Nummernmuster("R{JJ}-{NNNN}"), new BigDecimal("19.50"), 14, false);

    // When
    repository.speichere(neu, GEAENDERT, 0L, konto);

    // Then
    assertThat(repository.lies()).isEqualTo(neu);
  }

  @Test
  void speichere_givenTheKleinunternehmerSwitchOn_thenLiesAnswersWithItAndTheRateStays() {
    // Given — Plan #608, E1: eingeschaltet bleibt der Satz gespeichert (#556, Kriterium 2).
    final Rechnungseinstellungen neu =
        new Rechnungseinstellungen(
            new Nummernmuster("R{JJ}-{NNNN}"), new BigDecimal("19.00"), 14, true);

    // When
    repository.speichere(neu, GEAENDERT, 0L, konto);

    // Then
    assertThat(repository.lies()).isEqualTo(neu);
  }

  @Test
  void speichere_thenUpdatesTheOneRowAndAddsNoSecond() {
    // When — die Kennung steht von Anfang an, das save ist ein UPDATE.
    repository.speichere(
        new Rechnungseinstellungen(new Nummernmuster("{N}"), new BigDecimal("7.00"), 0, false),
        GEAENDERT,
        0L,
        konto);

    // Then
    final Integer zeilen =
        jdbc.queryForObject("SELECT count(*) FROM rechnung_einstellungen", Integer.class);
    final OffsetDateTime zuletzt =
        jdbc.queryForObject("SELECT updated_at FROM rechnung_einstellungen", OffsetDateTime.class);
    assertThat(zeilen).isEqualTo(1);
    assertThat(zuletzt).isNotNull();
    assertThat(zuletzt.toInstant()).isEqualTo(GEAENDERT);
  }

  @Test
  void speichere_thenRaisesTheVersionAndSetsTheUrheber() {
    // When — Plan #415, E1, E14.
    final Zeilenstand neu =
        repository.speichere(
            new Rechnungseinstellungen(new Nummernmuster("{N}"), new BigDecimal("7.00"), 0, false),
            GEAENDERT,
            0L,
            konto);

    // Then — die Antwort und die Zeile tragen denselben, erhoehten Stand.
    assertThat(neu).isEqualTo(new Zeilenstand(1L, konto, GEAENDERT));
    assertThat(repository.stand()).isEqualTo(neu);
  }

  @Test
  void speichere_givenAnOutdatedStand_thenTheLockRefusesAndTheRowStays() {
    // Given — ein anderer hat inzwischen gespeichert.
    final Rechnungseinstellungen erste =
        new Rechnungseinstellungen(
            new Nummernmuster("A-{NNNN}"), new BigDecimal("19.00"), 10, false);
    repository.speichere(erste, GEAENDERT, 0L, konto);

    // When / Then — die Sperre greift auch ohne den Vergleich im Anwendungsfall (E1).
    assertThatThrownBy(
            () ->
                repository.speichere(
                    new Rechnungseinstellungen(
                        new Nummernmuster("B-{NNNN}"), new BigDecimal("7.00"), 0, false),
                    GEAENDERT,
                    0L,
                    konto))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(repository.lies()).isEqualTo(erste);
  }
}
