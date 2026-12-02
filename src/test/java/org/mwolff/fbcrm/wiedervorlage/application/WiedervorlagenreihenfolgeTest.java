package org.mwolff.fbcrm.wiedervorlage.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Die eine Reihenfolge der faelligen Wiedervorlagen: die aelteste zuerst (Plan #568, E9; fachliche
 * Quelle #502, Kriterium 6).
 *
 * <p>Gegenstand sind alle drei Stufen des Vergleichs — das Datum aufsteigend, bei gleichem Datum
 * der Zeitpunkt des jetzigen Stands aufsteigend („zuerst gespeichert"), und zuletzt die Kennung
 * aufsteigend, damit zwei Aufrufe dieselbe Liste liefern.
 */
class WiedervorlagenreihenfolgeTest {

  private static final LocalDate FRUEHER = LocalDate.of(2026, 11, 20);
  private static final LocalDate SPAETER = LocalDate.of(2026, 11, 25);
  private static final Instant FRUEH = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant SPAET = Instant.parse("2026-11-30T09:00:00Z");

  private static Wiedervorlage wiedervorlage(
      final long id, final LocalDate datum, final Instant updatedAt) {
    return new Wiedervorlage(
        Long.valueOf(id),
        new Traeger.Firma(id),
        datum,
        null,
        FRUEH,
        updatedAt,
        0L,
        21L,
        null,
        null);
  }

  private static List<Long> sortiert(final Wiedervorlage... wiedervorlagen) {
    return List.of(wiedervorlagen).stream()
        .sorted(Wiedervorlagenreihenfolge.AELTESTE_ZUERST)
        .map(Wiedervorlage::requireId)
        .toList();
  }

  @Test
  void aeltesteZuerst_thenOrdersByDatumAscending() {
    // Given / When — das fruehere Datum gewinnt, auch gegen frueher gespeichert und kleinere Id.
    final List<Long> ids =
        sortiert(wiedervorlage(1L, SPAETER, FRUEH), wiedervorlage(2L, FRUEHER, SPAET));

    // Then
    assertThat(ids).containsExactly(2L, 1L);
  }

  @Test
  void aeltesteZuerst_withTheSameDatum_thenTheFirstSavedComesFirst() {
    // Given / When — Kriterium 6: bei gleichem Datum steht die zuerst gespeicherte oben (E9:
    // updated_at, der Zeitpunkt des jetzigen Stands), auch gegen die kleinere Kennung.
    final List<Long> ids =
        sortiert(wiedervorlage(1L, FRUEHER, SPAET), wiedervorlage(2L, FRUEHER, FRUEH));

    // Then
    assertThat(ids).containsExactly(2L, 1L);
  }

  @Test
  void aeltesteZuerst_withTheSameDatumAndUpdatedAt_thenTheLowerIdComesFirst() {
    // Given / When — volle Gleichheit: die Kennung macht die Liste eindeutig.
    final List<Long> ids =
        sortiert(
            wiedervorlage(9L, FRUEHER, FRUEH),
            wiedervorlage(7L, FRUEHER, FRUEH),
            wiedervorlage(8L, FRUEHER, FRUEH));

    // Then
    assertThat(ids).containsExactly(7L, 8L, 9L);
  }
}
