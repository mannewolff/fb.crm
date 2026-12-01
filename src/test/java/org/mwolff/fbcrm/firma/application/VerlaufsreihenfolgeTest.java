package org.mwolff.fbcrm.firma.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;

/**
 * Die eine Reihenfolge des Verlaufs: neuester zuerst (Plan #527, E13; fachliche Quelle #500,
 * Kriterium 6).
 *
 * <p>Gegenstand sind beide Stufen des Vergleichs — der Zeitpunkt der Anlage absteigend und, bei
 * Gleichstand, die hoehere Kennung. Die zweite Stufe sagt fachlich „der zuletzt gespeicherte steht
 * oben" und laesst zwei Aufrufe dieselbe Liste liefern.
 */
class VerlaufsreihenfolgeTest {

  private static final Instant FRUEH = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant SPAET = Instant.parse("2026-11-30T09:00:00Z");

  private static Verlaufseintrag eintrag(final long id, final Instant createdAt) {
    return new Verlaufseintrag(Long.valueOf(id), 7L, 3L, null, "Text " + id, createdAt, createdAt);
  }

  @Test
  void neuesteZuerst_thenOrdersByCreatedAtDescending() {
    // Given
    final List<Verlaufseintrag> eintraege =
        List.of(eintrag(2L, FRUEH), eintrag(1L, SPAET)).stream()
            .sorted(Verlaufsreihenfolge.NEUESTE_ZUERST)
            .toList();

    // When / Then — der spaetere Zeitpunkt gewinnt, auch gegen die hoehere Kennung.
    assertThat(eintraege).extracting(Verlaufseintrag::id).containsExactly(1L, 2L);
  }

  @Test
  void neuesteZuerst_withTheSameCreatedAt_thenTheHigherIdComesFirst() {
    // Given — Kriterium 6: bei gleichem Zeitpunkt steht der zuletzt gespeicherte oben.
    final List<Verlaufseintrag> eintraege =
        List.of(eintrag(7L, FRUEH), eintrag(9L, FRUEH), eintrag(8L, FRUEH)).stream()
            .sorted(Verlaufsreihenfolge.NEUESTE_ZUERST)
            .toList();

    // When / Then
    assertThat(eintraege).extracting(Verlaufseintrag::id).containsExactly(9L, 8L, 7L);
  }
}
