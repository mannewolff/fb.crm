package org.mwolff.fbcrm.rechnung.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Der Adapter der Zahlungserinnerungen gegen eine echte PostgreSQL-Instanz (Plan #597, E1, E2,
 * E13).
 *
 * <p>Gegenstand ist, was nur der Weg ueber JPA und Datenbank zeigt: die Reihenfolge „neueste
 * zuerst", die Gruppierung von {@code letzteJeRechnung} in einer Abfrage, {@code UNIQUE
 * (anfrage_id)} als zweite Linie gegen den doppelten Klick und {@code ON DELETE RESTRICT}, das die
 * Erinnerung an ihrer Rechnung haelt. Dazu belegen die Tests das Schema aus {@code
 * V49__zahlungserinnerung.sql} selbst (Issue #598, #637): beide Fremdschluessel weisen eine
 * unbekannte Rechnung und ein unbekanntes Konto ab, und der Index liegt auf {@code (rechnung_id,
 * erstellt_am DESC)}.
 */
class JpaZahlungserinnerungRepositoryIT extends AbstractIntegrationTest {

  private static final Instant FRUEH = Instant.parse("2026-11-18T08:00:00Z");
  private static final Instant SPAET = Instant.parse("2026-11-18T15:30:00Z");
  private static final Instant AM_NAECHSTEN_TAG = Instant.parse("2026-11-19T09:00:00Z");

  /** Eine Rechnung im Entwurf genuegt: Die Tabelle fragt nicht nach dem Zustand. */
  private static final String INSERT_RECHNUNG =
      "INSERT INTO rechnung (angebot_id, zustand, rechnung_datum)"
          + " VALUES (?, 'ENTWURF', DATE '2026-10-01') RETURNING id";

  private final JpaZahlungserinnerungRepository repository;
  private final JdbcTemplate jdbc;

  private long konto;
  private long rechnung;
  private long andereRechnung;

  @Autowired
  JpaZahlungserinnerungRepositoryIT(
      final JpaZahlungserinnerungRepository repository, final JdbcTemplate jdbc) {
    this.repository = repository;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeRechnungenUndKontoAn() {
    jdbc.execute(
        "TRUNCATE rechnung_zahlungserinnerung, rechnung, angebot, firma RESTART IDENTITY CASCADE");
    leereKonten(jdbc);
    konto =
        jdbc.queryForObject(
                "INSERT INTO account (email, display_name, role)"
                    + " VALUES ('manne@example.org', 'Manne', 'C_LEVEL') RETURNING id",
                Long.class)
            .longValue();
    final long firma =
        jdbc.queryForObject("INSERT INTO firma (name) VALUES ('Adler AG') RETURNING id", Long.class)
            .longValue();
    final long angebot =
        jdbc.queryForObject(
                "INSERT INTO angebot (firma_id, status, angebot_datum)"
                    + " VALUES (?, 'ANGELEGT', DATE '2026-09-20') RETURNING id",
                Long.class,
                firma)
            .longValue();
    rechnung = jdbc.queryForObject(INSERT_RECHNUNG, Long.class, angebot).longValue();
    andereRechnung = jdbc.queryForObject(INSERT_RECHNUNG, Long.class, angebot).longValue();
  }

  private Zahlungserinnerung neu(final long rechnungId, final Instant erzeugt) {
    return neu(rechnungId, erzeugt, UUID.randomUUID());
  }

  private Zahlungserinnerung neu(final long rechnungId, final Instant erzeugt, final UUID anfrage) {
    return new Zahlungserinnerung(
        null,
        rechnungId,
        erzeugt,
        konto,
        "rechnung/" + rechnungId + "/" + anfrage + ".pdf",
        anfrage);
  }

  @Test
  void lege_thenAssignsAnIdAndFindeZuReadsEveryValueBack() {
    // Given
    final UUID anfrage = UUID.randomUUID();

    // When
    final Zahlungserinnerung gelegt = repository.lege(neu(rechnung, FRUEH, anfrage));

    // Then
    assertThat(gelegt.id()).isNotNull();
    assertThat(repository.findeZu(rechnung))
        .singleElement()
        .satisfies(
            zeile -> {
              assertThat(zeile).isEqualTo(gelegt);
              assertThat(zeile.rechnungId()).isEqualTo(rechnung);
              assertThat(zeile.erstelltAm()).isEqualTo(FRUEH);
              assertThat(zeile.erstelltVon()).isEqualTo(konto);
              assertThat(zeile.anfrageId()).isEqualTo(anfrage);
              assertThat(zeile.pdfSchluessel())
                  .isEqualTo("rechnung/" + rechnung + "/" + anfrage + ".pdf");
            });
    assertThat(repository.findeZu(andereRechnung)).isEmpty();
  }

  @Test
  void findeZu_thenTheNewestComesFirst() {
    // Given — angelegt nicht in zeitlicher Folge, damit die Kennung die Reihenfolge nicht vorgibt.
    final Zahlungserinnerung spaet = repository.lege(neu(rechnung, SPAET));
    final Zahlungserinnerung frueh = repository.lege(neu(rechnung, FRUEH));
    final Zahlungserinnerung morgen = repository.lege(neu(rechnung, AM_NAECHSTEN_TAG));

    // When / Then
    assertThat(repository.findeZu(rechnung)).containsExactly(morgen, spaet, frueh);
  }

  @Test
  void findeZuAnfrage_thenFindsTheReminderOfThisKeyOnly() {
    // Given
    final UUID anfrage = UUID.randomUUID();
    final Zahlungserinnerung gelegt = repository.lege(neu(rechnung, FRUEH, anfrage));
    repository.lege(neu(rechnung, SPAET));

    // When / Then
    assertThat(repository.findeZuAnfrage(anfrage)).contains(gelegt);
    assertThat(repository.findeZuAnfrage(UUID.randomUUID())).isEmpty();
  }

  @Test
  void findeEine_givenTheReminderOfAnotherInvoice_thenEmpty() {
    // Given
    final Zahlungserinnerung gelegt = repository.lege(neu(rechnung, FRUEH));

    // When / Then
    assertThat(repository.findeEine(rechnung, gelegt.requireId())).contains(gelegt);
    assertThat(repository.findeEine(andereRechnung, gelegt.requireId())).isEmpty();
  }

  @Test
  void letzteJeRechnung_thenTheLatestPointInTimeOfEachInvoice() {
    // Given
    repository.lege(neu(rechnung, FRUEH));
    repository.lege(neu(rechnung, AM_NAECHSTEN_TAG));
    repository.lege(neu(rechnung, SPAET));
    repository.lege(neu(andereRechnung, FRUEH));

    // When / Then
    assertThat(repository.letzteJeRechnung())
        .containsOnly(entry(rechnung, AM_NAECHSTEN_TAG), entry(andereRechnung, FRUEH));
  }

  @Test
  void lege_givenASecondRowWithTheSameAnfrageId_thenUniqueRejectsIt() {
    // Given — E2: die zweite Linie hinter der Suche nach dem Schluessel.
    final UUID anfrage = UUID.randomUUID();
    repository.lege(neu(rechnung, FRUEH, anfrage));
    final Zahlungserinnerung zweite = neu(rechnung, SPAET, anfrage);

    // When / Then
    assertThatThrownBy(() -> repository.lege(zweite))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("anfrage_id");
    assertThat(repository.findeZu(rechnung)).hasSize(1);
  }

  @Test
  void lege_givenAnUnknownAccount_thenTheForeignKeyOnErstelltVonRejectsIt() {
    // Given — Issue #637: erstellt_von verweist auf ein Konto; nach dem Leeren gibt es genau eins.
    final UUID anfrage = UUID.randomUUID();
    final Zahlungserinnerung ohneKonto =
        new Zahlungserinnerung(
            null, rechnung, FRUEH, konto + 1, "rechnung/" + rechnung + "/x.pdf", anfrage);

    // When / Then
    assertThatThrownBy(() -> repository.lege(ohneKonto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_zahlungserinnerung_erstellt_von");
    assertThat(repository.findeZuAnfrage(anfrage)).isEmpty();
  }

  @Test
  void lege_givenAnUnknownInvoice_thenTheForeignKeyOnRechnungIdRejectsIt() {
    // Given — Issue #637: die Erinnerung haengt an einer vorhandenen Rechnung.
    final long unbekannt = Math.max(rechnung, andereRechnung) + 1;
    final UUID anfrage = UUID.randomUUID();

    // When / Then
    assertThatThrownBy(() -> repository.lege(neu(unbekannt, FRUEH, anfrage)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_zahlungserinnerung_rechnung");
    assertThat(repository.findeZuAnfrage(anfrage)).isEmpty();
  }

  @Test
  void migration_thenTheIndexLeadsWithTheInvoiceAndTheNewestPointInTime() {
    // When — Issue #637: der Index traegt beide Lesewege, neueste zuerst.
    final String definition =
        jdbc.queryForObject(
            "SELECT indexdef FROM pg_indexes WHERE schemaname = 'public'"
                + " AND tablename = 'rechnung_zahlungserinnerung'"
                + " AND indexname = 'rechnung_zahlungserinnerung_rechnung_idx'",
            String.class);

    // Then
    assertThat(definition).endsWith("(rechnung_id, erstellt_am DESC)");
  }

  @Test
  void deleteRechnung_givenAReminder_thenOnDeleteRestrictRejectsIt() {
    // Given — E13: die Erinnerung bleibt an ihrer Rechnung.
    repository.lege(neu(rechnung, FRUEH));

    // When / Then
    assertThatThrownBy(() -> jdbc.update("DELETE FROM rechnung WHERE id = ?", rechnung))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_zahlungserinnerung");
    assertThat(repository.findeZu(rechnung)).hasSize(1);
  }
}
