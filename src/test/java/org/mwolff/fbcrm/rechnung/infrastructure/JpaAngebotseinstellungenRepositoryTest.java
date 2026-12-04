package org.mwolff.fbcrm.rechnung.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.rechnung.domain.Angebotseinstellungen;
import org.mwolff.fbcrm.rechnung.domain.Nummernmuster;
import org.mwolff.fbcrm.rechnung.domain.Zeilenstand;

/** Die Uebersetzung zwischen Einstellungen zur Angebotsnummer und Zeile, in beide Richtungen. */
@ExtendWith(MockitoExtension.class)
class JpaAngebotseinstellungenRepositoryTest {

  private static final Instant GEAENDERT = Instant.parse("2026-09-30T12:00:00Z");

  @Mock private SpringDataAngebotseinstellungenRepository jpa;

  @Captor private ArgumentCaptor<AngebotseinstellungenEntity> gespeicherte;

  @InjectMocks private JpaAngebotseinstellungenRepository repository;

  @Test
  void lies_thenTranslatesTheRow() {
    // Given
    when(jpa.findById(AngebotseinstellungenEntity.ZEILE))
        .thenReturn(
            Optional.of(new AngebotseinstellungenEntity("A{JJ}-{NNN}", GEAENDERT, 4L, 30L)));

    // When / Then
    assertThat(repository.lies())
        .isEqualTo(new Angebotseinstellungen(new Nummernmuster("A{JJ}-{NNN}")));
  }

  @Test
  void stand_thenTranslatesVersionUrheberAndTime() {
    // Given
    when(jpa.findById(AngebotseinstellungenEntity.ZEILE))
        .thenReturn(
            Optional.of(new AngebotseinstellungenEntity("AN-{JJJJ}-{NNNN}", GEAENDERT, 0L, null)));

    // When / Then
    assertThat(repository.stand()).isEqualTo(new Zeilenstand(0L, null, GEAENDERT));
  }

  @Test
  void sperre_thenLocksTheRowAndTranslatesItsStand() {
    // Given
    when(jpa.sperreUndLies(AngebotseinstellungenEntity.ZEILE))
        .thenReturn(
            Optional.of(new AngebotseinstellungenEntity("AN-{JJJJ}-{NNNN}", GEAENDERT, 6L, 30L)));

    // When / Then
    assertThat(repository.sperre()).isEqualTo(new Zeilenstand(6L, 30L, GEAENDERT));
  }

  @Test
  void speichere_thenWritesEveryFieldIntoTheRow() {
    // Given — das Schreiben erhoeht die Version; so liefert sie die Zeile danach.
    when(jpa.saveAndFlush(any()))
        .thenReturn(new AngebotseinstellungenEntity("A{JJ}-{NNN}", GEAENDERT, 5L, 31L));

    // When
    final Zeilenstand neu =
        repository.speichere(
            new Angebotseinstellungen(new Nummernmuster("A{JJ}-{NNN}")), GEAENDERT, 4L, 31L);

    // Then — sofort geschrieben, mit dem vorgelegten Stand, damit die Sperre greift.
    assertThat(neu).isEqualTo(new Zeilenstand(5L, 31L, GEAENDERT));
    verify(jpa).saveAndFlush(gespeicherte.capture());
    assertThat(gespeicherte.getValue())
        .satisfies(
            zeile -> assertThat(zeile.getId()).isEqualTo(AngebotseinstellungenEntity.ZEILE),
            zeile -> assertThat(zeile.getNummerMuster()).isEqualTo("A{JJ}-{NNN}"),
            zeile -> assertThat(zeile.getUpdatedAt()).isEqualTo(GEAENDERT),
            zeile -> assertThat(zeile.getVersion()).isEqualTo(4L),
            zeile -> assertThat(zeile.getGeaendertVon()).isEqualTo(31L));
  }
}
