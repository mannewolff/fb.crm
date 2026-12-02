package org.mwolff.fbcrm.wiedervorlage.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;

/**
 * Die Uebersetzung zwischen Wiedervorlage und Zeile — in beide Richtungen und fuer beide Traeger
 * (Plan #568, E2, E3).
 *
 * <p>Der Adapter steht hier gegen ein gemocktes Spring-Data-Repository, damit die Abbildung selbst
 * geprueft ist. Dass sein SQL-Weg traegt, belegt {@code JpaWiedervorlageRepositoryIT}.
 */
@ExtendWith(MockitoExtension.class)
class JpaWiedervorlageRepositoryTest {

  private static final Instant ANGELEGT = Instant.parse("2026-12-01T08:00:00Z");
  private static final Instant GEAENDERT = Instant.parse("2026-12-02T14:05:00Z");
  private static final Instant ERLEDIGT = Instant.parse("2026-12-03T10:00:00Z");
  private static final LocalDate DATUM = LocalDate.parse("2026-12-15");
  private static final LocalDate BIS = LocalDate.parse("2026-12-20");
  private static final long ANNA = 3L;
  private static final long BEN = 4L;
  private static final String NOTIZ = "Angebot nachfassen";

  @Mock private SpringDataWiedervorlageRepository zeilen;

  @Captor private ArgumentCaptor<WiedervorlageEntity> gespeicherte;

  @InjectMocks private JpaWiedervorlageRepository repository;

  private static Wiedervorlage amAngebot() {
    return new Wiedervorlage(
        7L, new Traeger.Angebot(11L), DATUM, NOTIZ, ANGELEGT, GEAENDERT, 2L, ANNA, null, null);
  }

  private static Wiedervorlage anDerFirma() {
    return new Wiedervorlage(
        8L, new Traeger.Firma(21L), DATUM, null, ANGELEGT, GEAENDERT, 0L, ANNA, null, null);
  }

  private static Wiedervorlage erledigt() {
    return new Wiedervorlage(
        9L, new Traeger.Firma(22L), DATUM, NOTIZ, ANGELEGT, GEAENDERT, 4L, ANNA, ERLEDIGT, BEN);
  }

  @Test
  void save_givenAnAngebot_thenWritesEveryFieldIntoTheRowAndReadsThemBack() {
    // Given
    when(zeilen.saveAndFlush(any(WiedervorlageEntity.class)))
        .thenAnswer(aufruf -> aufruf.getArgument(0));

    // When
    final Wiedervorlage gesichert = repository.save(amAngebot());

    // Then
    verify(zeilen).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getId()).isEqualTo(7L),
            zeile -> assertThat(zeile.getAngebotId()).isEqualTo(11L),
            zeile -> assertThat(zeile.getFirmaId()).isNull(),
            zeile -> assertThat(zeile.getDatum()).isEqualTo(DATUM),
            zeile -> assertThat(zeile.getNotiz()).isEqualTo(NOTIZ),
            zeile -> assertThat(zeile.getCreatedAt()).isEqualTo(ANGELEGT),
            zeile -> assertThat(zeile.getUpdatedAt()).isEqualTo(GEAENDERT),
            zeile -> assertThat(zeile.getVersion()).isEqualTo(2L),
            zeile -> assertThat(zeile.getGeaendertVon()).isEqualTo(ANNA),
            zeile -> assertThat(zeile.getGeloeschtAm()).isNull(),
            zeile -> assertThat(zeile.getGeloeschtVon()).isNull());
    assertThat(gesichert).isEqualTo(amAngebot());
  }

  @Test
  void save_givenAFirma_thenWritesOnlyTheFirmaAndReadsItBack() {
    // Given
    when(zeilen.saveAndFlush(any(WiedervorlageEntity.class)))
        .thenAnswer(aufruf -> aufruf.getArgument(0));

    // When
    final Wiedervorlage gesichert = repository.save(anDerFirma());

    // Then
    verify(zeilen).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().getAngebotId()).isNull();
    assertThat(gespeicherte.getValue().getFirmaId()).isEqualTo(21L);
    assertThat(gesichert).isEqualTo(anDerFirma());
  }

  @Test
  void save_givenAnErledigteWiedervorlage_thenWritesTheVermerkAsKennzeichen() {
    // Given — E3: „erledigt am/von" stehen in geloescht_am/geloescht_von.
    when(zeilen.saveAndFlush(any(WiedervorlageEntity.class)))
        .thenAnswer(aufruf -> aufruf.getArgument(0));

    // When
    final Wiedervorlage gesichert = repository.save(erledigt());

    // Then
    verify(zeilen).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue().getGeloeschtAm()).isEqualTo(ERLEDIGT);
    assertThat(gespeicherte.getValue().getGeloeschtVon()).isEqualTo(BEN);
    assertThat(gesichert).isEqualTo(erledigt());
  }

  @Test
  void findByTraeger_givenAnAngebot_thenAsksByAngebotAndTranslates() {
    // Given
    when(zeilen.findByAngebot(11L)).thenReturn(Optional.of(WiedervorlageEntity.aus(amAngebot())));

    // When
    final Optional<Wiedervorlage> gefunden = repository.findByTraeger(new Traeger.Angebot(11L));

    // Then
    assertThat(gefunden).contains(amAngebot());
  }

  @Test
  void findByTraeger_givenAFirma_thenAsksByFirmaAndTranslates() {
    // Given
    when(zeilen.findByFirma(21L)).thenReturn(Optional.of(WiedervorlageEntity.aus(anDerFirma())));

    // When
    final Optional<Wiedervorlage> gefunden = repository.findByTraeger(new Traeger.Firma(21L));

    // Then
    assertThat(gefunden).contains(anDerFirma());
  }

  @Test
  void findByTraeger_givenAnErledigteWiedervorlage_thenDeliversItWithItsVermerk() {
    // Given — der Anwendungsfall braucht Urheber und Zeitpunkt des Erledigens (Kriterium 13).
    when(zeilen.findByFirma(22L)).thenReturn(Optional.of(WiedervorlageEntity.aus(erledigt())));

    // When
    final Optional<Wiedervorlage> gefunden = repository.findByTraeger(new Traeger.Firma(22L));

    // Then
    assertThat(gefunden).contains(erledigt());
  }

  @Test
  void findByTraeger_givenNoRow_thenEmpty() {
    // Given
    when(zeilen.findByAngebot(11L)).thenReturn(Optional.empty());

    // When / Then
    assertThat(repository.findByTraeger(new Traeger.Angebot(11L))).isEmpty();
  }

  @Test
  void findFaelligBis_thenLeavesOutErledigteAndTranslatesTheRest() {
    // Given
    when(zeilen.findDatumBis(BIS))
        .thenReturn(
            List.of(
                WiedervorlageEntity.aus(amAngebot()),
                WiedervorlageEntity.aus(erledigt()),
                WiedervorlageEntity.aus(anDerFirma())));

    // When
    final List<Wiedervorlage> faellig = repository.findFaelligBis(BIS);

    // Then
    assertThat(faellig).containsExactly(amAngebot(), anDerFirma());
  }
}
