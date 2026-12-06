package org.mwolff.fbcrm.rechnung.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;
import org.mwolff.fbcrm.rechnung.domain.ZahlungserinnerungRepository;

/**
 * Das Lesen der Zahlungserinnerungen einer Rechnung: Liste und abgelegtes Dokument (Plan #597, E13;
 * #511, Kriterien 2, 9 und 11).
 *
 * <p>Gegenstand ist, dass das Dokument <b>gelesen und nicht gedruckt</b> wird, dass eine Erinnerung
 * nur an ihrer eigenen Rechnung zu finden ist, und dass eine unbekannte Rechnung als solche
 * abgewiesen wird. Eine Rechnung, die inzwischen bezahlt, abgeschrieben oder storniert ist, zeigt
 * ihre Erinnerungen weiter.
 */
@ExtendWith(MockitoExtension.class)
class ZahlungserinnerungenLesenUseCaseTest {

  private static final long RECHNUNG = 6L;
  private static final long ANDERE_RECHNUNG = 7L;
  private static final long ERINNERUNG = 40L;
  private static final long MANFRED = 31L;
  private static final String NUMMER = "RE-2026-0042";
  private static final String SCHLUESSEL = "rechnung/6/erinnerung.pdf";
  private static final byte[] INHALT = "%PDF-1.7 Erinnerung".getBytes(StandardCharsets.US_ASCII);

  /** 18.11.2026, 09:00 Uhr deutscher Zeit. */
  private static final Instant ERSTELLT = Instant.parse("2026-11-18T08:00:00Z");

  @Mock private RechnungRepository rechnungen;
  @Mock private ZahlungserinnerungRepository erinnerungen;
  @Mock private DokumentSpeicher dokumente;

  private ZahlungserinnerungenLesenUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase = new ZahlungserinnerungenLesenUseCase(rechnungen, erinnerungen, dokumente);
  }

  private static Rechnung rechnung() {
    return Rechnungsdoppel.gestellt(RECHNUNG, NUMMER, List.of(Rechnungsdoppel.beratung("10.00")));
  }

  private static Zahlungserinnerung erinnerung(final long id, final Instant erstellt) {
    return new Zahlungserinnerung(
        Long.valueOf(id), RECHNUNG, erstellt, MANFRED, SCHLUESSEL, UUID.randomUUID());
  }

  @Test
  void liste_aRechnungWithErinnerungen_thenTheyComeAsTheBestandDeliversThem() {
    // Given — der Bestand liefert die neueste zuerst
    final Zahlungserinnerung neueste = erinnerung(41L, ERSTELLT.plusSeconds(3_600));
    final Zahlungserinnerung aeltere = erinnerung(ERINNERUNG, ERSTELLT);
    when(rechnungen.findById(RECHNUNG)).thenReturn(Optional.of(rechnung()));
    when(erinnerungen.findeZu(RECHNUNG)).thenReturn(List.of(neueste, aeltere));

    // When
    final List<Zahlungserinnerungseintrag> liste = useCase.liste(RECHNUNG);

    // Then — je mit dem Namen ihres Dokuments, dem Tag nach deutscher Zeit
    assertThat(liste)
        .containsExactly(
            new Zahlungserinnerungseintrag(
                neueste, "Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf"),
            new Zahlungserinnerungseintrag(
                aeltere, "Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf"));
  }

  @Test
  void liste_aRechnungWithoutErinnerung_thenEmpty() {
    // Given
    when(rechnungen.findById(RECHNUNG)).thenReturn(Optional.of(rechnung()));
    when(erinnerungen.findeZu(RECHNUNG)).thenReturn(List.of());

    // When / Then
    assertThat(useCase.liste(RECHNUNG)).isEmpty();
  }

  @Test
  void liste_anEntwurfWithoutNummer_thenEmptyWithoutAskingForTheNummer() {
    // Given — ein Entwurf hat weder Nummer noch Erinnerung
    when(rechnungen.findById(RECHNUNG))
        .thenReturn(
            Optional.of(
                Rechnungsdoppel.entwurf(RECHNUNG, List.of(Rechnungsdoppel.beratung("10.00")))));
    when(erinnerungen.findeZu(RECHNUNG)).thenReturn(List.of());

    // When / Then
    assertThat(useCase.liste(RECHNUNG)).isEmpty();
  }

  @Test
  void liste_aBezahlteRechnung_thenItsErinnerungenStay() {
    // Given — Kriterium 11: nach dem Zahlungseingang bleibt die Karte stehen
    final Rechnung bezahlt =
        rechnung()
            .mitZustand(
                Rechnungszustand.BEZAHLT,
                LocalDate.of(2026, 11, 20),
                Instant.parse("2026-11-20T10:00:00Z"));
    final Zahlungserinnerung abgelegt = erinnerung(ERINNERUNG, ERSTELLT);
    when(rechnungen.findById(RECHNUNG)).thenReturn(Optional.of(bezahlt));
    when(erinnerungen.findeZu(RECHNUNG)).thenReturn(List.of(abgelegt));

    // When / Then
    assertThat(useCase.liste(RECHNUNG))
        .extracting(Zahlungserinnerungseintrag::erinnerung)
        .containsExactly(abgelegt);
  }

  @Test
  void liste_anUnknownRechnung_thenRechnungNichtGefundenAndNoQueryForErinnerungen() {
    // Given
    when(rechnungen.findById(RECHNUNG)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.liste(RECHNUNG)).isInstanceOf(RechnungNichtGefunden.class);
    verifyNoInteractions(erinnerungen);
  }

  @Test
  void dokument_anErinnerungOfTheRechnung_thenTheAbgelegtenBytesUnderTheNameOfTheErinnerung()
      throws IOException {
    // Given
    when(rechnungen.findById(RECHNUNG)).thenReturn(Optional.of(rechnung()));
    when(erinnerungen.findeEine(RECHNUNG, ERINNERUNG))
        .thenReturn(Optional.of(erinnerung(ERINNERUNG, ERSTELLT)));
    when(dokumente.lies(SCHLUESSEL)).thenReturn(INHALT.clone());

    // When
    final Zahlungserinnerungsdokument dokument = useCase.dokument(RECHNUNG, ERINNERUNG);

    // Then — Nummer der Rechnung und Datum der Erinnerung im Namen, Bytes aus dem Speicher
    assertThat(dokument.dateiname()).isEqualTo("Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf");
    assertThat(dokument.groesse()).isEqualTo(INHALT.length);
    try (InputStream strom = dokument.inhalt()) {
      assertThat(strom.readAllBytes()).isEqualTo(INHALT);
    }
  }

  @Test
  void dokument_anErinnerungLateInTheEvening_thenTheNameCarriesTheGermanDay() {
    // Given — 23:30 UTC am 17.11. ist in Deutschland schon der 18.11.
    when(rechnungen.findById(RECHNUNG)).thenReturn(Optional.of(rechnung()));
    when(erinnerungen.findeEine(RECHNUNG, ERINNERUNG))
        .thenReturn(Optional.of(erinnerung(ERINNERUNG, Instant.parse("2026-11-17T23:30:00Z"))));
    when(dokumente.lies(SCHLUESSEL)).thenReturn(INHALT.clone());

    // When / Then
    assertThat(useCase.dokument(RECHNUNG, ERINNERUNG).dateiname())
        .isEqualTo("Zahlungserinnerung-RE-2026-0042-2026-11-18.pdf");
  }

  @Test
  void dokument_anErinnerungOfAnotherRechnung_thenNichtGefundenAndNothingIsRead() {
    // Given — der Bestand findet die Erinnerung an dieser Rechnung nicht
    when(rechnungen.findById(RECHNUNG)).thenReturn(Optional.of(rechnung()));
    when(erinnerungen.findeEine(RECHNUNG, ERINNERUNG)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.dokument(RECHNUNG, ERINNERUNG))
        .isInstanceOf(ZahlungserinnerungNichtGefunden.class);
    verify(dokumente, never()).lies(anyString());
  }

  @Test
  void dokument_anUnknownRechnung_thenRechnungNichtGefundenAndNothingIsRead() {
    // Given
    when(rechnungen.findById(ANDERE_RECHNUNG)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.dokument(ANDERE_RECHNUNG, ERINNERUNG))
        .isInstanceOf(RechnungNichtGefunden.class);
    verify(erinnerungen, never()).findeEine(anyLong(), anyLong());
    verifyNoInteractions(dokumente);
  }
}
