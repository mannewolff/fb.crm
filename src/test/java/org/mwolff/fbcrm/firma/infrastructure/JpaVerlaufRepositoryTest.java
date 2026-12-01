package org.mwolff.fbcrm.firma.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;

/**
 * Die Uebersetzung zwischen Eintrag im Verlauf und Zeile — in beide Richtungen (Plan #527).
 *
 * <p>Der Adapter steht hier gegen ein gemocktes Spring-Data-Repository, damit die Abbildung selbst
 * geprueft ist. Dass sein SQL-Weg traegt, belegt {@code JpaVerlaufRepositoryIT}.
 */
@ExtendWith(MockitoExtension.class)
class JpaVerlaufRepositoryTest {

  private static final Instant ANGELEGT = Instant.parse("2026-11-20T08:00:00Z");
  private static final Instant GEAENDERT = Instant.parse("2026-11-21T14:05:00Z");
  private static final Instant GELOESCHT = Instant.parse("2026-11-22T10:00:00Z");
  private static final String TEXT = "Telefonat: Kunde ruft zurueck.";
  private static final long FIRMA = 11L;
  private static final long VERFASSER = 3L;
  private static final long URHEBER = 5L;
  private static final Long PARTNER = 21L;

  @Mock private SpringDataFirmaVerlaufRepository zeilen;

  @Captor private ArgumentCaptor<FirmaVerlaufEntity> gespeicherte;

  @InjectMocks private JpaVerlaufRepository repository;

  private static Verlaufseintrag eintrag() {
    return new Verlaufseintrag(7L, FIRMA, VERFASSER, PARTNER, TEXT, ANGELEGT, GEAENDERT);
  }

  private static FirmaVerlaufEntity zeile(final long id, final String text) {
    return new FirmaVerlaufEntity(
        new Verlaufseintrag(
            Long.valueOf(id), FIRMA, VERFASSER, PARTNER, text, ANGELEGT, GEAENDERT));
  }

  /** Ein Eintrag mit Stand, Urheber und Loeschkennzeichen (E4, E5). */
  private static Verlaufseintrag gekennzeichnet() {
    return new Verlaufseintrag(
        7L, FIRMA, VERFASSER, PARTNER, TEXT, ANGELEGT, GEAENDERT, 4L, URHEBER, GELOESCHT, URHEBER);
  }

  @Test
  void save_thenWritesEveryFieldIntoTheRow() {
    // Given
    when(zeilen.saveAndFlush(any(FirmaVerlaufEntity.class))).thenReturn(zeile(7L, TEXT));

    // When
    repository.save(eintrag());

    // Then
    verify(zeilen).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getId()).isEqualTo(7L),
            zeile -> assertThat(zeile.getFirmaId()).isEqualTo(FIRMA),
            zeile -> assertThat(zeile.getVerfasserId()).isEqualTo(VERFASSER),
            zeile -> assertThat(zeile.getAnsprechpartnerId()).isEqualTo(PARTNER),
            zeile -> assertThat(zeile.getText()).isEqualTo(TEXT),
            zeile -> assertThat(zeile.getCreatedAt()).isEqualTo(ANGELEGT),
            zeile -> assertThat(zeile.getUpdatedAt()).isEqualTo(GEAENDERT));
  }

  @Test
  void save_givenAnUnsavedEntryWithoutAnsprechpartner_thenWritesNeitherIdNorPartner() {
    // Given
    when(zeilen.saveAndFlush(any(FirmaVerlaufEntity.class))).thenReturn(zeile(7L, TEXT));

    // When
    final Verlaufseintrag gesichert =
        repository.save(
            new Verlaufseintrag(null, FIRMA, VERFASSER, null, TEXT, ANGELEGT, ANGELEGT));

    // Then
    verify(zeilen).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().getId()).isNull();
    assertThat(gespeicherte.getValue().getAnsprechpartnerId()).isNull();
    assertThat(gesichert.id()).isEqualTo(7L);
  }

  @Test
  void save_thenWritesStandUrheberAndKennzeichenIntoTheRowAndReadsThemBack() {
    // Given — E5: der vorgelegte Stand geht mit, damit Hibernate einen alten Stand bemerkt.
    when(zeilen.saveAndFlush(any(FirmaVerlaufEntity.class)))
        .thenAnswer(aufruf -> aufruf.getArgument(0));

    // When
    final Verlaufseintrag gesichert = repository.save(gekennzeichnet());

    // Then — und zurueck uebersetzt traegt der Eintrag dieselben Angaben.
    verify(zeilen).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getVersion()).isEqualTo(4L),
            zeile -> assertThat(zeile.getGeaendertVon()).isEqualTo(URHEBER),
            zeile -> assertThat(zeile.getGeloeschtAm()).isEqualTo(GELOESCHT),
            zeile -> assertThat(zeile.getGeloeschtVon()).isEqualTo(URHEBER));
    assertThat(gesichert).isEqualTo(gekennzeichnet());
  }

  @Test
  void findById_thenTranslatesTheRow() {
    // Given
    when(zeilen.findById(7L)).thenReturn(Optional.of(zeile(7L, TEXT)));

    // When
    final Optional<Verlaufseintrag> gefunden = repository.findById(7L);

    // Then
    assertThat(gefunden).contains(eintrag());
  }

  @Test
  void findById_givenAnUnknownId_thenEmpty() {
    // Given
    when(zeilen.findById(7L)).thenReturn(Optional.empty());

    // When
    final Optional<Verlaufseintrag> gefunden = repository.findById(7L);

    // Then
    assertThat(gefunden).isEmpty();
  }

  @Test
  void findById_givenADeletedEntry_thenTranslatesItWithItsKennzeichen() {
    // Given — E4: der Anwendungsfall braucht Urheber und Zeitpunkt der Loeschung.
    when(zeilen.findById(7L)).thenReturn(Optional.of(new FirmaVerlaufEntity(gekennzeichnet())));

    // When
    final Optional<Verlaufseintrag> gefunden = repository.findById(7L);

    // Then
    assertThat(gefunden).contains(gekennzeichnet());
  }

  @Test
  void findByFirma_thenTranslatesEveryRowTheQueryDelivers() {
    // Given — die Abfrage laesst gekennzeichnete Zeilen aus; was sie liefert, geht vollstaendig
    // mit.
    when(zeilen.findByFirma(FIRMA))
        .thenReturn(List.of(zeile(7L, TEXT), zeile(8L, "Termin steht.")));

    // When
    final List<Verlaufseintrag> gefunden = repository.findByFirma(FIRMA);

    // Then
    assertThat(gefunden)
        .extracting(Verlaufseintrag::id, Verlaufseintrag::text)
        .containsExactly(tuple(7L, TEXT), tuple(8L, "Termin steht."));
  }

  @Test
  void findByFirma_givenAFirmaWithoutEntries_thenEmpty() {
    // Given
    when(zeilen.findByFirma(FIRMA)).thenReturn(List.of());

    // When
    final List<Verlaufseintrag> gefunden = repository.findByFirma(FIRMA);

    // Then
    assertThat(gefunden).isEmpty();
  }
}
