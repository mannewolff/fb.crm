package org.mwolff.fbcrm.firma.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.firma.application.VerlaufseintragMitNamen.GenannterAnsprechpartner;
import org.mwolff.fbcrm.firma.domain.Ansprechpartner;
import org.mwolff.fbcrm.firma.domain.AnsprechpartnerRepository;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.firma.domain.VerlaufRepository;
import org.mwolff.fbcrm.firma.domain.Verlaufseintrag;

/**
 * Der Verlauf an der Firma: lesen, schreiben, aendern und loeschen (Plan #527; fachliche Quelle
 * #500).
 *
 * <p>Gegenstand ist alles, was der Anwendungsfall entscheidet: Er prueft nur, dass es die Firma
 * gibt, nicht ihren Zustand (E12, Kriterium 12), schneidet Leerraum am Rand ab und weist einen
 * danach leeren Text ab (E14, Kriterium 3), setzt den Zeitpunkt aus der Uhr und den Verfasser aus
 * der Sitzung, prueft die Wahl des Ansprechpartners (E9, Kriterien 4 und 13) und sortiert neuester
 * zuerst (E13, Kriterium 6). Die Namen von Verfasser und Ansprechpartner holt er beim Lesen, je
 * einmal fuer die ganze Liste (E6, E7, Kriterien 13 und 14). Firma und Ansprechpartner liest er nur
 * und schreibt sie nie (E5, Kriterium 11).
 */
@ExtendWith(MockitoExtension.class)
class VerlaufUseCaseTest {

  private static final long FIRMA = 7L;
  private static final long FREMDE_FIRMA = 8L;
  private static final long ANNA = 21L;
  private static final long BERT = 22L;
  private static final long MAX = 31L;
  private static final long ERNA = 32L;
  private static final Instant ANGELEGT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant JETZT = Instant.parse("2026-11-30T09:30:00Z");
  private static final long EINTRAG = 41L;
  private static final long STAND = 3L;
  private static final Instant GEAENDERT = Instant.parse("2026-11-30T09:00:00Z");

  @Mock private FirmaRepository firmen;
  @Mock private VerlaufRepository verlauf;
  @Mock private AnsprechpartnerRepository ansprechpartner;
  @Mock private AccountRepository konten;

  private VerlaufUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase =
        new VerlaufUseCase(
            firmen, verlauf, ansprechpartner, konten, Clock.fixed(JETZT, ZoneOffset.UTC));
  }

  private static Firma firma(final boolean aktiv) {
    return new Firma(
        Long.valueOf(FIRMA),
        "Adler AG",
        new Anschrift("Am Wall 1", "28195", "Bremen", "DE"),
        null,
        null,
        aktiv,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  private void firmaGibtEs() {
    when(firmen.findById(FIRMA)).thenReturn(Optional.of(firma(true)));
  }

  private void stillgelegteFirmaGibtEs() {
    when(firmen.findById(FIRMA)).thenReturn(Optional.of(firma(false)));
  }

  private void firmaGibtEsNicht() {
    when(firmen.findById(FIRMA)).thenReturn(Optional.empty());
  }

  private static Ansprechpartner person(
      final long id,
      final long firmaId,
      final @Nullable String vorname,
      final String nachname,
      final boolean aktiv) {
    return new Ansprechpartner(
        Long.valueOf(id),
        firmaId,
        vorname,
        nachname,
        null,
        null,
        null,
        null,
        aktiv,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  private static Verlaufseintrag eintrag(
      final long id,
      final long verfasserId,
      final @Nullable Long ansprechpartnerId,
      final String text,
      final Instant createdAt) {
    return new Verlaufseintrag(
        Long.valueOf(id), FIRMA, verfasserId, ansprechpartnerId, text, createdAt, createdAt);
  }

  private void heisst(final long konto, final String name) {
    when(konten.displayNamesByIds(Set.of(konto))).thenReturn(Map.of(konto, name));
  }

  private void speichernGibtZurueck() {
    when(verlauf.save(any())).thenAnswer(aufruf -> aufruf.getArgument(0));
  }

  @Test
  void liste_thenReturnsTheEintraegeNewestFirst() {
    // Given — Kriterium 6: der Bestand sagt keine Reihenfolge zu (E13).
    firmaGibtEs();
    when(verlauf.findByFirma(FIRMA))
        .thenReturn(
            List.of(
                eintrag(1L, ANNA, null, "Alt", ANGELEGT),
                eintrag(2L, ANNA, null, "Neu", JETZT),
                eintrag(3L, ANNA, null, "Gleichzeitig, spaeter gespeichert", ANGELEGT)));
    when(ansprechpartner.findByFirma(FIRMA)).thenReturn(List.of());
    heisst(ANNA, "Anna");

    // When
    final List<VerlaufseintragMitNamen> liste = useCase.liste(FIRMA);

    // Then
    assertThat(liste)
        .extracting(eintrag -> eintrag.eintrag().text())
        .containsExactly("Neu", "Gleichzeitig, spaeter gespeichert", "Alt");
  }

  @Test
  void liste_thenCarriesVerfasserAndAnsprechpartnerNamesFetchedOnceEach() {
    // Given — Kriterien 13 und 14: die Namen kommen aus Konto und Ansprechpartner, nicht aus dem
    // Eintrag; ein stillgelegter Ansprechpartner wird weiter genannt (E6, E7).
    firmaGibtEs();
    when(verlauf.findByFirma(FIRMA))
        .thenReturn(
            List.of(
                eintrag(1L, ANNA, Long.valueOf(MAX), "Telefonat", ANGELEGT),
                eintrag(2L, BERT, Long.valueOf(ERNA), "Treffen", JETZT),
                eintrag(3L, ANNA, null, "Notiz", ANGELEGT)));
    when(ansprechpartner.findByFirma(FIRMA))
        .thenReturn(
            List.of(
                person(MAX, FIRMA, "Max", "Adler", true),
                person(ERNA, FIRMA, null, "Bohnsack", false)));
    when(konten.displayNamesByIds(Set.of(ANNA, BERT)))
        .thenReturn(Map.of(ANNA, "Anna Adler", BERT, "Bert Berg"));

    // When
    final List<VerlaufseintragMitNamen> liste = useCase.liste(FIRMA);

    // Then — je ein Zugriff fuer die ganze Liste.
    assertThat(liste)
        .extracting(
            eintrag -> eintrag.eintrag().text(),
            VerlaufseintragMitNamen::verfasser,
            VerlaufseintragMitNamen::ansprechpartner)
        .containsExactly(
            tuple("Treffen", "Bert Berg", new GenannterAnsprechpartner(ERNA, "Bohnsack", false)),
            tuple("Notiz", "Anna Adler", null),
            tuple("Telefonat", "Anna Adler", new GenannterAnsprechpartner(MAX, "Max Adler", true)));
    verify(konten).displayNamesByIds(Set.of(ANNA, BERT));
    verify(ansprechpartner).findByFirma(FIRMA);
    verifyNoMoreInteractions(konten, ansprechpartner);
  }

  @Test
  void liste_withoutEintraege_thenReturnsAnEmptyList() {
    // Given — Kriterium 1: die Karte sagt dann, dass noch nichts festgehalten ist.
    firmaGibtEs();
    when(verlauf.findByFirma(FIRMA)).thenReturn(List.of());

    // When / Then
    assertThat(useCase.liste(FIRMA)).isEmpty();
  }

  @Test
  void liste_whenAVerfasserHasNoAccount_thenRefusesInsteadOfShowingAPlaceholder() {
    // Given — den Fall verhindert der Fremdschluessel; tritt er doch ein, ist das ein Bruch (E6).
    firmaGibtEs();
    when(verlauf.findByFirma(FIRMA)).thenReturn(List.of(eintrag(1L, ANNA, null, "Notiz", JETZT)));
    when(ansprechpartner.findByFirma(FIRMA)).thenReturn(List.of());
    when(konten.displayNamesByIds(Set.of(ANNA))).thenReturn(Map.of());

    // When / Then
    assertThatThrownBy(() -> useCase.liste(FIRMA))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("Verfasser")
        .hasMessageContaining(String.valueOf(ANNA));
  }

  @Test
  void liste_whenANamedAnsprechpartnerIsMissing_thenRefusesInsteadOfShowingAPlaceholder() {
    // Given — den Fall verhindert der zusammengesetzte Fremdschluessel (E3); tritt er doch ein,
    // ist das ein Bruch und kein Eintrag ohne Ansprechpartner.
    firmaGibtEs();
    when(verlauf.findByFirma(FIRMA))
        .thenReturn(List.of(eintrag(1L, ANNA, Long.valueOf(MAX), "Telefonat", JETZT)));
    when(ansprechpartner.findByFirma(FIRMA)).thenReturn(List.of());
    heisst(ANNA, "Anna");

    // When / Then
    assertThatThrownBy(() -> useCase.liste(FIRMA))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining("Ansprechpartner")
        .hasMessageContaining(String.valueOf(MAX));
  }

  @Test
  void liste_whenTheFirmaIsUnknown_thenRejects() {
    // Given
    firmaGibtEsNicht();

    // When / Then
    assertThatThrownBy(() -> useCase.liste(FIRMA)).isInstanceOf(FirmaNichtGefunden.class);
    verifyNoInteractions(verlauf, ansprechpartner, konten);
  }

  @Test
  void liste_atAStillgelegteFirma_thenReads() {
    // Given — Kriterium 12, E12: gelesen wird an jeder Firma, die es gibt.
    stillgelegteFirmaGibtEs();
    when(verlauf.findByFirma(FIRMA)).thenReturn(List.of(eintrag(1L, ANNA, null, "Notiz", JETZT)));
    when(ansprechpartner.findByFirma(FIRMA)).thenReturn(List.of());
    heisst(ANNA, "Anna");

    // When / Then
    assertThat(useCase.liste(FIRMA))
        .extracting(eintrag -> eintrag.eintrag().text())
        .containsExactly("Notiz");
  }

  @Test
  void schreibe_thenStoresTheStrippedTextWithTheInstantOfTheClockAndTheAccount() {
    // Given — Kriterien 3 und 5: Leerzeilen am Rand fallen weg, den Zeitpunkt setzt fb.crm, der
    // Verfasser ist das Konto der Sitzung.
    firmaGibtEs();
    speichernGibtZurueck();
    heisst(ANNA, "Anna Adler");

    // When
    final VerlaufseintragMitNamen geschrieben =
        useCase.schreibe(FIRMA, "\n\n  Angerufen, meldet sich.  \n\n", null, ANNA);

    // Then
    final Verlaufseintrag eintrag = geschrieben.eintrag();
    assertThat(eintrag.text()).isEqualTo("Angerufen, meldet sich.");
    assertThat(eintrag.firmaId()).isEqualTo(FIRMA);
    assertThat(eintrag.verfasserId()).isEqualTo(ANNA);
    assertThat(eintrag.createdAt()).isEqualTo(JETZT);
    assertThat(eintrag.updatedAt()).isEqualTo(JETZT);
    assertThat(eintrag.id()).isNull();
    assertThat(eintrag.version()).isZero();
    assertThat(geschrieben.verfasser()).isEqualTo("Anna Adler");
    verify(verlauf).save(eintrag);
  }

  @Test
  void schreibe_withoutAnsprechpartner_thenStoresNoneAndAsksForNone() {
    // Given — Kriterium 4: ohne Angabe zeigt der Eintrag keinen Ansprechpartner.
    firmaGibtEs();
    speichernGibtZurueck();
    heisst(ANNA, "Anna");

    // When
    final VerlaufseintragMitNamen geschrieben = useCase.schreibe(FIRMA, "Notiz", null, ANNA);

    // Then
    assertThat(geschrieben.eintrag().ansprechpartnerId()).isNull();
    assertThat(geschrieben.ansprechpartner()).isNull();
    verifyNoInteractions(ansprechpartner);
  }

  @Test
  void schreibe_withAnActiveAnsprechpartnerOfTheFirma_thenStoresHimAndAnswersWithHisName() {
    // Given — Kriterium 4
    firmaGibtEs();
    when(ansprechpartner.findById(MAX))
        .thenReturn(Optional.of(person(MAX, FIRMA, "Max", "Adler", true)));
    speichernGibtZurueck();
    heisst(ANNA, "Anna");

    // When
    final VerlaufseintragMitNamen geschrieben =
        useCase.schreibe(FIRMA, "Telefonat", Long.valueOf(MAX), ANNA);

    // Then
    assertThat(geschrieben.eintrag().ansprechpartnerId()).isEqualTo(MAX);
    assertThat(geschrieben.ansprechpartner())
        .isEqualTo(new GenannterAnsprechpartner(MAX, "Max Adler", true));
  }

  @Test
  void schreibe_thenNeverStoresTheFirmaOrTheAnsprechpartner() {
    // Given — Kriterium 11, E5: der Eintrag hat seinen eigenen Stand.
    firmaGibtEs();
    when(ansprechpartner.findById(MAX))
        .thenReturn(Optional.of(person(MAX, FIRMA, "Max", "Adler", true)));
    speichernGibtZurueck();
    heisst(ANNA, "Anna");

    // When
    useCase.schreibe(FIRMA, "Telefonat", Long.valueOf(MAX), ANNA);

    // Then
    verify(firmen, never()).save(any());
    verify(ansprechpartner, never()).save(any());
  }

  @Test
  void schreibe_atAStillgelegteFirma_thenStoresTheEintrag() {
    // Given — Kriterium 12, E12: keine Sperre wie beim Anlegen eines Angebots.
    stillgelegteFirmaGibtEs();
    speichernGibtZurueck();
    heisst(ANNA, "Anna");

    // When
    final VerlaufseintragMitNamen geschrieben = useCase.schreibe(FIRMA, "Notiz", null, ANNA);

    // Then
    assertThat(geschrieben.eintrag().text()).isEqualTo("Notiz");
    verify(verlauf).save(geschrieben.eintrag());
  }

  @Test
  void schreibe_withATextOfOnlyWhitespace_thenRejectsAndWritesNothing() {
    // Given — Kriterium 3: die Transaktionsgrenze verlaesst sich nicht auf @NotBlank (E14).
    firmaGibtEs();

    // When / Then
    assertThatThrownBy(() -> useCase.schreibe(FIRMA, " \n\t\r ", null, ANNA))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(verlauf, konten);
  }

  @Test
  void schreibe_whenTheFirmaIsUnknown_thenRejects() {
    // Given
    firmaGibtEsNicht();

    // When / Then
    assertThatThrownBy(() -> useCase.schreibe(FIRMA, "Notiz", Long.valueOf(MAX), ANNA))
        .isInstanceOf(FirmaNichtGefunden.class);
    verifyNoInteractions(verlauf, ansprechpartner, konten);
  }

  @Test
  void schreibe_withAnUnknownAnsprechpartner_thenRejectsAtTheField() {
    // Given — Kriterium 4, E9
    firmaGibtEs();
    when(ansprechpartner.findById(MAX)).thenReturn(Optional.empty());

    // When / Then
    pruefeAbweisung(Long.valueOf(MAX));
  }

  @Test
  void schreibe_withAnActiveAnsprechpartnerOfAnotherFirma_thenRejectsAtTheField() {
    // Given — Kriterium 4: nur Ansprechpartner dieser Firma; die Meldung verraet nichts ueber die
    // fremde.
    firmaGibtEs();
    when(ansprechpartner.findById(MAX))
        .thenReturn(Optional.of(person(MAX, FREMDE_FIRMA, "Max", "Adler", true)));

    // When / Then
    pruefeAbweisung(Long.valueOf(MAX));
  }

  @Test
  void schreibe_withAStillgelegterAnsprechpartnerOfTheFirma_thenRejectsAtTheField() {
    // Given — Kriterium 13: fuer neue Eintraege steht er nicht mehr zur Wahl.
    firmaGibtEs();
    when(ansprechpartner.findById(ERNA))
        .thenReturn(Optional.of(person(ERNA, FIRMA, "Erna", "Bohnsack", false)));

    // When / Then
    pruefeAbweisung(Long.valueOf(ERNA));
  }

  private void pruefeAbweisung(final Long gewaehlt) {
    assertThatThrownBy(() -> useCase.schreibe(FIRMA, "Telefonat", gewaehlt, ANNA))
        .isInstanceOfSatisfying(
            VerlaufAnsprechpartnerNichtWaehlbar.class,
            abweisung ->
                assertThat(abweisung.felder())
                    .containsExactly(
                        Map.entry(
                            "ansprechpartnerId",
                            List.of(
                                "Dieser Ansprechpartner steht für den Eintrag nicht zur Wahl."))));
    verifyNoInteractions(verlauf, konten);
  }

  // --- Aendern und Loeschen (Issue #531) ---

  private static Verlaufseintrag gespeichert(final @Nullable Long ansprechpartnerId) {
    return new Verlaufseintrag(
        Long.valueOf(EINTRAG),
        FIRMA,
        BERT,
        ansprechpartnerId,
        "Alter Text",
        ANGELEGT,
        GEAENDERT,
        STAND,
        Long.valueOf(BERT),
        null,
        null);
  }

  private void eintragGibtEs(final Verlaufseintrag eintrag) {
    when(verlauf.findById(EINTRAG)).thenReturn(Optional.of(eintrag));
  }

  @Test
  void aendere_thenKeepsVerfasserAndCreatedAtAndStoresStrippedTextAndAccount() {
    // Given — Kriterium 7: Verfasser und Zeitpunkt der Anlage bleiben, gleich wer aendert.
    firmaGibtEs();
    eintragGibtEs(gespeichert(null));
    speichernGibtZurueck();
    heisst(BERT, "Bert Berg");

    // When
    final VerlaufseintragMitNamen geaendert =
        useCase.aendere(FIRMA, EINTRAG, STAND, "  \n Neuer Text \n ", null, ANNA);

    // Then
    final Verlaufseintrag eintrag = geaendert.eintrag();
    assertThat(eintrag.text()).isEqualTo("Neuer Text");
    assertThat(eintrag.verfasserId()).isEqualTo(BERT);
    assertThat(eintrag.createdAt()).isEqualTo(ANGELEGT);
    assertThat(eintrag.updatedAt()).isEqualTo(JETZT);
    assertThat(eintrag.geaendertVon()).isEqualTo(ANNA);
    assertThat(eintrag.version()).isEqualTo(STAND);
    assertThat(geaendert.verfasser()).isEqualTo("Bert Berg");
    assertThat(geaendert.ansprechpartner()).isNull();
    verify(verlauf).save(eintrag);
  }

  @Test
  void aendere_withAnotherActiveAnsprechpartner_thenStoresHimAndAnswersWithHisName() {
    // Given — Kriterium 7: der genannte Ansprechpartner laesst sich aendern.
    firmaGibtEs();
    eintragGibtEs(gespeichert(Long.valueOf(MAX)));
    when(ansprechpartner.findById(ERNA))
        .thenReturn(Optional.of(person(ERNA, FIRMA, "Erna", "Bohnsack", true)));
    speichernGibtZurueck();
    heisst(BERT, "Bert Berg");

    // When
    final VerlaufseintragMitNamen geaendert =
        useCase.aendere(FIRMA, EINTRAG, STAND, "Text", Long.valueOf(ERNA), ANNA);

    // Then
    assertThat(geaendert.eintrag().ansprechpartnerId()).isEqualTo(ERNA);
    assertThat(geaendert.ansprechpartner())
        .isEqualTo(new GenannterAnsprechpartner(ERNA, "Erna Bohnsack", true));
  }

  @Test
  void aendere_withoutAnsprechpartner_thenRemovesHim() {
    // Given — Kriterium 7: der genannte Ansprechpartner laesst sich entfernen.
    firmaGibtEs();
    eintragGibtEs(gespeichert(Long.valueOf(MAX)));
    speichernGibtZurueck();
    heisst(BERT, "Bert Berg");

    // When
    final VerlaufseintragMitNamen geaendert =
        useCase.aendere(FIRMA, EINTRAG, STAND, "Text", null, ANNA);

    // Then
    assertThat(geaendert.eintrag().ansprechpartnerId()).isNull();
    assertThat(geaendert.ansprechpartner()).isNull();
    verifyNoInteractions(ansprechpartner);
  }

  @Test
  void aendere_keepingAStillgelegterAnsprechpartner_thenStoresTheEintrag() {
    // Given — Kriterium 13, E9: der bisher gespeicherte bleibt speicherbar.
    firmaGibtEs();
    eintragGibtEs(gespeichert(Long.valueOf(ERNA)));
    when(ansprechpartner.findById(ERNA))
        .thenReturn(Optional.of(person(ERNA, FIRMA, "Erna", "Bohnsack", false)));
    speichernGibtZurueck();
    heisst(BERT, "Bert Berg");

    // When
    final VerlaufseintragMitNamen geaendert =
        useCase.aendere(FIRMA, EINTRAG, STAND, "Text", Long.valueOf(ERNA), ANNA);

    // Then
    assertThat(geaendert.eintrag().ansprechpartnerId()).isEqualTo(ERNA);
    assertThat(geaendert.ansprechpartner())
        .isEqualTo(new GenannterAnsprechpartner(ERNA, "Erna Bohnsack", false));
  }

  @Test
  void aendere_choosingAStillgelegterAnsprechpartnerNotStoredBefore_thenRejectsAtTheField() {
    // Given — Kriterium 13: nach einem Wechsel steht der stillgelegte nicht mehr zur Wahl.
    firmaGibtEs();
    eintragGibtEs(gespeichert(Long.valueOf(MAX)));
    when(ansprechpartner.findById(ERNA))
        .thenReturn(Optional.of(person(ERNA, FIRMA, "Erna", "Bohnsack", false)));

    // When / Then
    assertThatThrownBy(
            () -> useCase.aendere(FIRMA, EINTRAG, STAND, "Text", Long.valueOf(ERNA), ANNA))
        .isInstanceOf(VerlaufAnsprechpartnerNichtWaehlbar.class);
    verify(verlauf, never()).save(any());
  }

  @Test
  void aendere_withAStillgelegterAnsprechpartnerOfAnotherFirmaStoredAsSameId_thenRejects() {
    // Given — auch der bisherige muss zur Firma gehoeren (E9).
    firmaGibtEs();
    eintragGibtEs(gespeichert(Long.valueOf(ERNA)));
    when(ansprechpartner.findById(ERNA))
        .thenReturn(Optional.of(person(ERNA, FREMDE_FIRMA, "Erna", "Bohnsack", false)));

    // When / Then
    assertThatThrownBy(
            () -> useCase.aendere(FIRMA, EINTRAG, STAND, "Text", Long.valueOf(ERNA), ANNA))
        .isInstanceOf(VerlaufAnsprechpartnerNichtWaehlbar.class);
    verify(verlauf, never()).save(any());
  }

  @Test
  void aendere_withAnOldVersion_thenRejectsAsGeaendertWithUrheberAndInstant() {
    // Given — Kriterium 10, E5: der Eintrag traegt seinen eigenen Stand.
    firmaGibtEs();
    eintragGibtEs(gespeichert(null));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(FIRMA, EINTRAG, STAND - 1, "Text", null, ANNA))
        .isInstanceOfSatisfying(
            VerlaufseintragGeaendert.class,
            konflikt -> {
              assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET);
              assertThat(konflikt.urheberKonto()).hasValue(BERT);
              assertThat(konflikt.handelndesKonto()).isEqualTo(ANNA);
              assertThat(konflikt.zeitpunkt()).contains(GEAENDERT);
            });
    verify(verlauf, never()).save(any());
  }

  @Test
  void aendere_withAnOldVersionOfTheOwnAccount_thenNamesTheOwnAccount() {
    // Given — Kriterium 10: war ich es selbst, sagt die Meldung das (die Abbildung vergleicht).
    firmaGibtEs();
    eintragGibtEs(gespeichert(null));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(FIRMA, EINTRAG, STAND + 1, "Text", null, BERT))
        .isInstanceOfSatisfying(
            VerlaufseintragGeaendert.class,
            konflikt -> {
              assertThat(konflikt.urheberKonto()).hasValue(BERT);
              assertThat(konflikt.handelndesKonto()).isEqualTo(BERT);
            });
  }

  @Test
  void aendere_whenTheEintragIsGeloescht_thenRejectsAsGeloeschtBeforeComparingTheVersion() {
    // Given — Kriterium 10, E4: das Kennzeichen geht dem Stand vor.
    firmaGibtEs();
    eintragGibtEs(gespeichert(null).geloescht(MAX, JETZT));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(FIRMA, EINTRAG, STAND - 1, "Text", null, ANNA))
        .isInstanceOfSatisfying(
            VerlaufseintragGeloescht.class, VerlaufUseCaseTest::geloeschtVonMax);
    verify(verlauf, never()).save(any());
  }

  @Test
  void aendere_withAnEintragOfAnotherFirma_thenRejectsAsNichtGefunden() {
    // Given — ein fremder Eintrag existiert fuer diese Firma nicht (Entscheidung im Paket).
    firmaGibtEs();
    eintragGibtEs(
        new Verlaufseintrag(
            Long.valueOf(EINTRAG), FREMDE_FIRMA, BERT, null, "x", ANGELEGT, ANGELEGT));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(FIRMA, EINTRAG, 0L, "Text", null, ANNA))
        .isInstanceOf(VerlaufseintragNichtGefunden.class);
    verify(verlauf, never()).save(any());
  }

  @Test
  void aendere_withAnUnknownEintrag_thenRejectsAsNichtGefunden() {
    // Given
    firmaGibtEs();
    when(verlauf.findById(EINTRAG)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(FIRMA, EINTRAG, STAND, "Text", null, ANNA))
        .isInstanceOf(VerlaufseintragNichtGefunden.class);
  }

  @Test
  void aendere_whenTheFirmaIsUnknown_thenRejects() {
    // Given
    firmaGibtEsNicht();

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(FIRMA, EINTRAG, STAND, "Text", null, ANNA))
        .isInstanceOf(FirmaNichtGefunden.class);
    verifyNoInteractions(verlauf, ansprechpartner, konten);
  }

  @Test
  void aendere_withATextOfOnlyWhitespace_thenRejectsAndWritesNothing() {
    // Given — Kriterium 3, E14
    firmaGibtEs();
    eintragGibtEs(gespeichert(null));

    // When / Then
    assertThatThrownBy(() -> useCase.aendere(FIRMA, EINTRAG, STAND, " \n\t ", null, ANNA))
        .isInstanceOf(IllegalArgumentException.class);
    verify(verlauf, never()).save(any());
    verifyNoInteractions(konten);
  }

  @Test
  void aendere_atAStillgelegteFirma_thenStoresTheEintrag() {
    // Given — Kriterium 12, E12
    stillgelegteFirmaGibtEs();
    eintragGibtEs(gespeichert(null));
    speichernGibtZurueck();
    heisst(BERT, "Bert Berg");

    // When
    final VerlaufseintragMitNamen geaendert =
        useCase.aendere(FIRMA, EINTRAG, STAND, "Text", null, ANNA);

    // Then
    verify(verlauf).save(geaendert.eintrag());
  }

  @Test
  void aendere_thenNeverStoresTheFirmaOrTheAnsprechpartner() {
    // Given — Kriterium 11, E5
    firmaGibtEs();
    eintragGibtEs(gespeichert(Long.valueOf(MAX)));
    when(ansprechpartner.findById(MAX))
        .thenReturn(Optional.of(person(MAX, FIRMA, "Max", "Adler", true)));
    speichernGibtZurueck();
    heisst(BERT, "Bert Berg");

    // When
    useCase.aendere(FIRMA, EINTRAG, STAND, "Text", Long.valueOf(MAX), ANNA);

    // Then
    verify(firmen, never()).save(any());
    verify(ansprechpartner, never()).save(any());
  }

  @Test
  void loesche_thenStoresTheEintragWithTheMarkOfTheAccountAndTheClock() {
    // Given — Kriterium 8, E4: geloescht wird mit Kennzeichen.
    firmaGibtEs();
    eintragGibtEs(gespeichert(null));

    // When
    useCase.loesche(FIRMA, EINTRAG, STAND, ANNA);

    // Then
    verify(verlauf).save(gespeichert(null).geloescht(ANNA, JETZT));
    verifyNoInteractions(konten, ansprechpartner);
  }

  @Test
  void loesche_withAnOldVersion_thenRejectsAsGeaendert() {
    // Given — Kriterium 10
    firmaGibtEs();
    eintragGibtEs(gespeichert(null));

    // When / Then
    assertThatThrownBy(() -> useCase.loesche(FIRMA, EINTRAG, STAND - 1, ANNA))
        .isInstanceOfSatisfying(
            VerlaufseintragGeaendert.class,
            konflikt -> {
              assertThat(konflikt.urheberKonto()).hasValue(BERT);
              assertThat(konflikt.zeitpunkt()).contains(GEAENDERT);
            });
    verify(verlauf, never()).save(any());
  }

  @Test
  void loesche_whenTheEintragIsGeloescht_thenRejectsAsGeloescht() {
    // Given — Kriterium 10, E4
    firmaGibtEs();
    eintragGibtEs(gespeichert(null).geloescht(MAX, JETZT));

    // When / Then
    assertThatThrownBy(() -> useCase.loesche(FIRMA, EINTRAG, STAND, ANNA))
        .isInstanceOfSatisfying(
            VerlaufseintragGeloescht.class, VerlaufUseCaseTest::geloeschtVonMax);
    verify(verlauf, never()).save(any());
  }

  @Test
  void loesche_withAnEintragOfAnotherFirma_thenRejectsAsNichtGefunden() {
    // Given
    firmaGibtEs();
    eintragGibtEs(
        new Verlaufseintrag(
            Long.valueOf(EINTRAG), FREMDE_FIRMA, BERT, null, "x", ANGELEGT, ANGELEGT));

    // When / Then
    assertThatThrownBy(() -> useCase.loesche(FIRMA, EINTRAG, 0L, ANNA))
        .isInstanceOf(VerlaufseintragNichtGefunden.class);
    verify(verlauf, never()).save(any());
  }

  @Test
  void loesche_whenTheFirmaIsUnknown_thenRejects() {
    // Given
    firmaGibtEsNicht();

    // When / Then
    assertThatThrownBy(() -> useCase.loesche(FIRMA, EINTRAG, STAND, ANNA))
        .isInstanceOf(FirmaNichtGefunden.class);
    verifyNoInteractions(verlauf);
  }

  @Test
  void loesche_atAStillgelegteFirma_thenStoresTheMark() {
    // Given — Kriterium 12, E12
    stillgelegteFirmaGibtEs();
    eintragGibtEs(gespeichert(null));

    // When
    useCase.loesche(FIRMA, EINTRAG, STAND, ANNA);

    // Then
    verify(verlauf).save(gespeichert(null).geloescht(ANNA, JETZT));
    verify(firmen, never()).save(any());
    verify(ansprechpartner, never()).save(any());
  }

  private static void geloeschtVonMax(final VerlaufseintragGeloescht konflikt) {
    assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.GELOESCHT);
    assertThat(konflikt.urheberKonto()).hasValue(MAX);
    assertThat(konflikt.handelndesKonto()).isEqualTo(ANNA);
    assertThat(konflikt.zeitpunkt()).contains(JETZT);
  }
}
