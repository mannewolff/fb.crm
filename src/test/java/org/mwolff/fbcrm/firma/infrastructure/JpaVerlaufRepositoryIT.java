package org.mwolff.fbcrm.firma.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.firma.domain.Ansprechpartner;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Der Verlaufs-Adapter gegen eine echte PostgreSQL-Instanz (Plan #527, E3, E4, E5).
 *
 * <p>Gegenstand ist, was nur der Weg ueber JPA und Datenbank zeigt: Die Version zaehlt beim
 * Speichern weiter, ein alter Stand scheitert, die Liste laesst gekennzeichnete Eintraege aus, und
 * der zusammengesetzte Fremdschluessel weist einen Ansprechpartner einer anderen Firma ab.
 */
class JpaVerlaufRepositoryIT extends AbstractIntegrationTest {

  private static final Instant ANGELEGT = Instant.parse("2026-11-20T08:00:00Z");
  private static final Instant GEAENDERT = Instant.parse("2026-11-21T12:00:00Z");
  private static final String TEXT = "Telefonat: Kunde ruft zurueck.";

  private final JpaVerlaufRepository repository;
  private final JpaFirmaRepository firmen;
  private final JpaAnsprechpartnerRepository ansprechpartner;
  private final JdbcTemplate jdbc;

  private long verfasser;

  @Autowired
  JpaVerlaufRepositoryIT(
      final JpaVerlaufRepository repository,
      final JpaFirmaRepository firmen,
      final JpaAnsprechpartnerRepository ansprechpartner,
      final JdbcTemplate jdbc) {
    this.repository = repository;
    this.firmen = firmen;
    this.ansprechpartner = ansprechpartner;
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeEinKontoAn() {
    jdbc.execute("TRUNCATE firma_verlauf, ansprechpartner, firma RESTART IDENTITY CASCADE");
    leereKonten(jdbc);
    verfasser =
        jdbc.queryForObject(
                "INSERT INTO account (email, display_name, role)"
                    + " VALUES ('manne@example.org', 'Manne', 'C_LEVEL') RETURNING id",
                Long.class)
            .longValue();
  }

  private long neueFirma(final String name) {
    return firmen
        .save(
            new Firma(
                null,
                name,
                new Anschrift(null, null, null, "DE"),
                null,
                null,
                true,
                ANGELEGT,
                ANGELEGT,
                0L,
                null))
        .requireId();
  }

  private long neuerAnsprechpartner(final long firmaId) {
    return ansprechpartner
        .save(
            new Ansprechpartner(
                null,
                firmaId,
                "Max",
                "Mustermann",
                null,
                null,
                null,
                null,
                true,
                ANGELEGT,
                ANGELEGT,
                0L,
                null))
        .requireId();
  }

  private Verlaufseintrag neuerEintrag(final long firmaId, final @Nullable Long partner) {
    return new Verlaufseintrag(null, firmaId, verfasser, partner, TEXT, ANGELEGT, ANGELEGT);
  }

  @Test
  void save_thenAssignsAnIdAndReadsEveryValueBack() {
    // Given
    final long firmaId = neueFirma("Adler AG");
    final Long partner = Long.valueOf(neuerAnsprechpartner(firmaId));

    // When
    final Verlaufseintrag gesichert = repository.save(neuerEintrag(firmaId, partner));

    // Then
    assertThat(gesichert.id()).isNotNull();
    assertThat(repository.findById(gesichert.requireId())).contains(gesichert);
    assertThat(gesichert.ansprechpartnerId()).isEqualTo(partner);
    assertThat(gesichert.version()).isZero();
  }

  @Test
  void save_givenAChangedEntry_thenTheVersionCountsOnAndTheUrheberStays() {
    // Given
    final long firmaId = neueFirma("Adler AG");
    final Verlaufseintrag gesichert = repository.save(neuerEintrag(firmaId, null));

    // When — E5: die Antwort traegt den neuen Stand, den die Ansicht beim naechsten Aendern
    // vorlegt.
    final Verlaufseintrag geaendert =
        repository.save(gesichert.geaendert("Termin steht.", null, GEAENDERT).durch(verfasser));

    // Then
    assertThat(geaendert.version()).isEqualTo(1L);
    assertThat(repository.findById(gesichert.requireId()))
        .hasValueSatisfying(
            eintrag -> {
              assertThat(eintrag.text()).isEqualTo("Termin steht.");
              assertThat(eintrag.updatedAt()).isEqualTo(GEAENDERT);
              assertThat(eintrag.createdAt()).isEqualTo(ANGELEGT);
              assertThat(eintrag.version()).isEqualTo(1L);
              assertThat(eintrag.geaendertVon()).isEqualTo(verfasser);
            });
  }

  @Test
  void save_givenAnOutdatedVersion_thenFailsAndLeavesTheRowStanding() {
    // Given
    final long firmaId = neueFirma("Adler AG");
    final Verlaufseintrag gesichert = repository.save(neuerEintrag(firmaId, null));
    repository.save(gesichert.geaendert("Erste Aenderung.", null, GEAENDERT));

    // When / Then — der Stand 0 liegt nicht mehr an der Zeile.
    assertThatThrownBy(
            () -> repository.save(gesichert.geaendert("Zweite Aenderung.", null, GEAENDERT)))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(repository.findById(gesichert.requireId()))
        .hasValueSatisfying(eintrag -> assertThat(eintrag.text()).isEqualTo("Erste Aenderung."));
  }

  @Test
  void findByFirma_thenLeavesOutDeletedEntriesAndThoseOfAnotherFirma() {
    // Given
    final long adler = neueFirma("Adler AG");
    final long baum = neueFirma("Baum GmbH");
    final Verlaufseintrag bleibt = repository.save(neuerEintrag(adler, null));
    final Verlaufseintrag weg = repository.save(neuerEintrag(adler, null));
    repository.save(weg.geloescht(verfasser, GEAENDERT));
    repository.save(neuerEintrag(baum, null));

    // When
    final List<Verlaufseintrag> eintraege = repository.findByFirma(adler);

    // Then — E4: der geloeschte faellt aus der Liste, findById liefert ihn mit Kennzeichen.
    assertThat(eintraege).extracting(Verlaufseintrag::id).containsExactly(bleibt.id());
    assertThat(repository.findById(weg.requireId()))
        .hasValueSatisfying(
            eintrag -> {
              assertThat(eintrag.geloeschtAm()).isEqualTo(GEAENDERT);
              assertThat(eintrag.geloeschtVon()).isEqualTo(verfasser);
            });
  }

  @Test
  void findByFirma_givenAFirmaWithoutEntries_thenEmptyList() {
    // Given
    final long firmaId = neueFirma("Adler AG");

    // When / Then
    assertThat(repository.findByFirma(firmaId)).isEmpty();
  }

  @Test
  void findById_givenAnUnknownId_thenEmpty() {
    // When / Then
    assertThat(repository.findById(4711L)).isEmpty();
  }

  @Test
  void save_givenAnAnsprechpartnerOfAnotherFirma_thenRejectedAndNothingStored() {
    // Given — E3: der zusammengesetzte Fremdschluessel greift auch auf dem Weg ueber JPA.
    final long adler = neueFirma("Adler AG");
    final long baum = neueFirma("Baum GmbH");
    final Long fremderPartner = Long.valueOf(neuerAnsprechpartner(baum));
    final Verlaufseintrag eintrag = neuerEintrag(adler, fremderPartner);

    // When / Then
    assertThatThrownBy(() -> repository.save(eintrag))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("firma_verlauf_ansprechpartner");
    assertThat(repository.findByFirma(adler)).isEmpty();
  }
}
