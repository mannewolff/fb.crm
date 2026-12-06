package org.mwolff.fbcrm.rechnung.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;

/**
 * Die Uebersetzung zwischen Zahlungserinnerung und Zeile — in beide Richtungen (Plan #597, E1,
 * E13).
 *
 * <p>Der Adapter steht hier gegen ein gemocktes Spring-Data-Repository, damit Abbildung und
 * Durchreichen selbst geprueft sind. Reihenfolge, Gruppierung und die Regeln der Tabelle kann ein
 * Mock nicht zeigen — das belegt {@code JpaZahlungserinnerungRepositoryIT} gegen Postgres.
 */
@ExtendWith(MockitoExtension.class)
class JpaZahlungserinnerungRepositoryTest {

  private static final Instant ERZEUGT = Instant.parse("2026-11-18T09:15:00Z");
  private static final UUID ANFRAGE = UUID.fromString("3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b");

  /**
   * Ein Halt fuer die Projektion statt eines Mocks: Sie traegt zwei Werte und kein Verhalten, und
   * ein Mock dafuer waere ein Mock auf einen Werttyp (CLAUDE-java.md §4).
   */
  private record Letzte(long rechnungId, Instant erstelltAm)
      implements SpringDataZahlungserinnerungRepository.LetzteJeRechnung {

    @Override
    public long getRechnungId() {
      return rechnungId;
    }

    @Override
    public Instant getLetzteAm() {
      return erstelltAm;
    }
  }

  @Mock private SpringDataZahlungserinnerungRepository zeilen;

  @Captor private ArgumentCaptor<ZahlungserinnerungEntity> gespeicherte;

  @InjectMocks private JpaZahlungserinnerungRepository repository;

  private static Zahlungserinnerung erinnerung(final Long id) {
    return new Zahlungserinnerung(id, 42L, ERZEUGT, 7L, "rechnung/42/erinnerung.pdf", ANFRAGE);
  }

  @Test
  void lege_thenWritesEveryValueAndReturnsTheStoredReminder() {
    // Given
    when(zeilen.saveAndFlush(any())).thenReturn(ZahlungserinnerungEntity.aus(erinnerung(5L)));

    // When
    final Zahlungserinnerung gespeichert = repository.lege(erinnerung(null));

    // Then
    verify(zeilen).saveAndFlush(gespeicherte.capture());
    final ZahlungserinnerungEntity zeile = gespeicherte.getValue();
    assertThat(zeile.getId()).isNull();
    assertThat(zeile.getRechnungId()).isEqualTo(42L);
    assertThat(zeile.getErstelltAm()).isEqualTo(ERZEUGT);
    assertThat(zeile.getErstelltVon()).isEqualTo(7L);
    assertThat(zeile.getPdfSchluessel()).isEqualTo("rechnung/42/erinnerung.pdf");
    assertThat(zeile.getAnfrageId()).isEqualTo(ANFRAGE);
    assertThat(gespeichert).isEqualTo(erinnerung(5L));
  }

  @Test
  void findeZu_thenMapsTheRowsInTheirOrder() {
    // Given
    final Zahlungserinnerung zweite =
        new Zahlungserinnerung(
            6L, 42L, ERZEUGT.plusSeconds(60), 8L, "rechnung/42/zweite.pdf", UUID.randomUUID());
    when(zeilen.findeZu(42L))
        .thenReturn(
            List.of(
                ZahlungserinnerungEntity.aus(zweite),
                ZahlungserinnerungEntity.aus(erinnerung(5L))));

    // When
    final List<Zahlungserinnerung> erinnerungen = repository.findeZu(42L);

    // Then
    assertThat(erinnerungen).containsExactly(zweite, erinnerung(5L));
  }

  @Test
  void findeZuAnfrage_thenMapsTheRow() {
    // Given
    when(zeilen.findByAnfrageId(ANFRAGE))
        .thenReturn(Optional.of(ZahlungserinnerungEntity.aus(erinnerung(5L))));

    // When / Then
    assertThat(repository.findeZuAnfrage(ANFRAGE)).contains(erinnerung(5L));
  }

  @Test
  void findeZuAnfrage_givenAnUnknownKey_thenEmpty() {
    // Given
    when(zeilen.findByAnfrageId(ANFRAGE)).thenReturn(Optional.empty());

    // When / Then
    assertThat(repository.findeZuAnfrage(ANFRAGE)).isEmpty();
  }

  @Test
  void findeEine_thenAsksForTheReminderAtThisInvoice() {
    // Given
    when(zeilen.findByIdAndRechnungId(5L, 42L))
        .thenReturn(Optional.of(ZahlungserinnerungEntity.aus(erinnerung(5L))));

    // When / Then
    assertThat(repository.findeEine(42L, 5L)).contains(erinnerung(5L));
  }

  @Test
  void findeEine_givenAnotherInvoice_thenEmpty() {
    // Given
    when(zeilen.findByIdAndRechnungId(5L, 43L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(repository.findeEine(43L, 5L)).isEmpty();
  }

  @Test
  void letzteJeRechnung_thenReportsEveryGroupedRow() {
    // Given
    when(zeilen.letzteJeRechnung())
        .thenReturn(List.of(new Letzte(42L, ERZEUGT), new Letzte(43L, ERZEUGT.plusSeconds(5))));

    // When
    final Map<Long, Instant> letzte = repository.letzteJeRechnung();

    // Then
    assertThat(letzte).containsOnly(entry(42L, ERZEUGT), entry(43L, ERZEUGT.plusSeconds(5)));
  }

  @Test
  void letzteJeRechnung_givenNoReminder_thenAnEmptyMap() {
    // Given
    when(zeilen.letzteJeRechnung()).thenReturn(List.of());

    // When / Then
    assertThat(repository.letzteJeRechnung()).isEmpty();
  }
}
