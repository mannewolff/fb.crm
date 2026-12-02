package org.mwolff.fbcrm.wiedervorlage.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.AngebotRepository;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.firma.domain.Firma;
import org.mwolff.fbcrm.firma.domain.FirmaRepository;
import org.mwolff.fbcrm.wiedervorlage.application.FaelligeWiedervorlage.Benennung;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
import org.mwolff.fbcrm.wiedervorlage.domain.Wiedervorlage;
import org.mwolff.fbcrm.wiedervorlage.domain.WiedervorlageRepository;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Die Wiedervorlage an Angebot und Firma: lesen, setzen, aendern und erledigen (Plan #568;
 * fachliche Quelle #502).
 *
 * <p>Gegenstand ist alles, was der Anwendungsfall entscheidet: Er prueft nur, dass es den Traeger
 * gibt, nicht seinen Zustand (E14, Kriterien 1 und 12), setzt den Zeitpunkt aus der Uhr und das
 * Konto aus der Sitzung (E10, Kriterium 4), weist ein Setzen neben einer nicht erledigten ab und
 * faengt das Rennen zweier Anlagen (E5, Kriterium 13), verwendet eine erledigte Zeile weiter (E4,
 * Kriterium 14) und prueft beim Aendern und Erledigen zuerst „erledigt", dann die Version (E6).
 * Angebot und Firma liest er nur und schreibt sie nie (Kriterium 15); den Namen der Person, die
 * zuletzt gespeichert hat, holt er beim Lesen (E10, Kriterium 16).
 *
 * <p>Die faelligen Wiedervorlagen der Startseite (E9, E15, Kriterien 6, 7 und 16) kommen aus
 * Angeboten und Firmen gemeinsam, in der {@link Wiedervorlagenreihenfolge}; die Namen von Angebot,
 * Firma und Konto entstehen in je einem Zug je Bestand, gleich wie viele Zeilen faellig sind.
 */
@ExtendWith(MockitoExtension.class)
class WiedervorlageUseCaseTest {

  private static final long ANGEBOT = 11L;
  private static final long FIRMA = 7L;
  private static final long ANNA = 21L;
  private static final long BERT = 22L;
  private static final long ZEILE = 41L;
  private static final long STAND = 3L;
  private static final Instant ANGELEGT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant GESPEICHERT = Instant.parse("2026-11-30T09:00:00Z");
  private static final Instant ERLEDIGT = Instant.parse("2026-11-30T09:15:00Z");
  private static final Instant JETZT = Instant.parse("2026-11-30T09:30:00Z");
  private static final LocalDate ALTES_DATUM = LocalDate.of(2026, 12, 1);
  private static final LocalDate DATUM = LocalDate.of(2026, 12, 15);
  private static final Traeger AM_ANGEBOT = new Traeger.Angebot(ANGEBOT);
  private static final Traeger AN_DER_FIRMA = new Traeger.Firma(FIRMA);

  @Mock private AngebotRepository angebote;
  @Mock private FirmaRepository firmen;
  @Mock private WiedervorlageRepository wiedervorlagen;
  @Mock private AccountRepository konten;

  private WiedervorlageUseCase useCase;

  @BeforeEach
  void baueDenAnwendungsfall() {
    useCase =
        new WiedervorlageUseCase(
            angebote, firmen, wiedervorlagen, konten, Clock.fixed(JETZT, ZoneOffset.UTC));
  }

  // --- Traeger ---------------------------------------------------------------------------------

  private static Angebot angebot(
      final boolean intern, final Angebotsstatus status, final boolean storniert) {
    return new Angebot(
        Long.valueOf(ANGEBOT),
        FIRMA,
        null,
        intern,
        status,
        storniert,
        storniert ? "Kunde hat abgesagt" : null,
        LocalDate.of(2026, 11, 1),
        "Relaunch",
        null,
        List.of(),
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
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

  private void angebotGibtEs() {
    when(angebote.findById(ANGEBOT))
        .thenReturn(Optional.of(angebot(false, Angebotsstatus.ABGEGEBEN, false)));
  }

  private void firmaGibtEs() {
    when(firmen.findById(FIRMA)).thenReturn(Optional.of(firma(true)));
  }

  // --- Wiedervorlagen --------------------------------------------------------------------------

  private static Wiedervorlage offene(final Traeger traeger, final long geaendertVon) {
    return new Wiedervorlage(
        Long.valueOf(ZEILE),
        traeger,
        ALTES_DATUM,
        "Nachfassen",
        ANGELEGT,
        GESPEICHERT,
        STAND,
        geaendertVon,
        null,
        null);
  }

  private static Wiedervorlage erledigte(final Traeger traeger, final long erledigtVon) {
    return new Wiedervorlage(
        Long.valueOf(ZEILE),
        traeger,
        ALTES_DATUM,
        "Nachfassen",
        ANGELEGT,
        GESPEICHERT,
        STAND,
        ANNA,
        ERLEDIGT,
        Long.valueOf(erledigtVon));
  }

  private void steht(final Traeger traeger, final Wiedervorlage wiedervorlage) {
    when(wiedervorlagen.findByTraeger(traeger)).thenReturn(Optional.of(wiedervorlage));
  }

  private void stehtKeine(final Traeger traeger) {
    when(wiedervorlagen.findByTraeger(traeger)).thenReturn(Optional.empty());
  }

  /* Der Bestand vergibt die Id und zaehlt die Version weiter — so wie saveAndFlush. */
  private void speichernZaehltWeiter() {
    when(wiedervorlagen.save(any()))
        .thenAnswer(
            aufruf -> {
              final Wiedervorlage w = aufruf.getArgument(0);
              final Long id = w.id();
              return new Wiedervorlage(
                  id == null ? Long.valueOf(ZEILE) : id,
                  w.traeger(),
                  w.datum(),
                  w.notiz(),
                  w.createdAt(),
                  w.updatedAt(),
                  id == null ? 0L : w.version() + 1,
                  w.geaendertVon(),
                  w.erledigtAm(),
                  w.erledigtVon());
            });
  }

  private Wiedervorlage gespeichert() {
    final ArgumentCaptor<Wiedervorlage> zeile = ArgumentCaptor.forClass(Wiedervorlage.class);
    verify(wiedervorlagen).save(zeile.capture());
    return zeile.getValue();
  }

  private void heisst(final long konto, final String name) {
    when(konten.displayNamesByIds(Set.of(konto))).thenReturn(Map.of(konto, name));
  }

  /*
   * Kriterium 15: weder gespeichert noch gesperrt — die Wiedervorlage beruehrt den Stand des
   * Traegers nicht (E5).
   */
  private void angebotUndFirmaBleibenUnberuehrt() {
    verify(angebote, never()).save(any());
    verify(angebote, never()).findByIdMitSperre(anyLong());
    verify(firmen, never()).save(any());
  }

  // --- lesen -----------------------------------------------------------------------------------

  @Test
  void lesen_thenReturnsTheWiedervorlageWithTheCurrentName() {
    // Given — Kriterium 16: der Name kommt beim Lesen aus dem Konto, nicht aus der Zeile (E10).
    angebotGibtEs();
    steht(AM_ANGEBOT, offene(AM_ANGEBOT, ANNA));
    heisst(ANNA, "Anna Umbenannt");

    // When
    final Optional<WiedervorlageMitNamen> gelesen = useCase.lesen(AM_ANGEBOT);

    // Then
    assertThat(gelesen).isPresent();
    assertThat(gelesen.orElseThrow().gespeichertVon()).isEqualTo("Anna Umbenannt");
    assertThat(gelesen.orElseThrow().wiedervorlage().datum()).isEqualTo(ALTES_DATUM);
    assertThat(gelesen.orElseThrow().wiedervorlage().version()).isEqualTo(STAND);
  }

  @Test
  void lesen_whenTheWiedervorlageIsErledigt_thenReturnsNothing() {
    // Given — Kriterium 14: den Vermerk zeigt keine Seite; erledigt gilt als keine.
    firmaGibtEs();
    steht(AN_DER_FIRMA, erledigte(AN_DER_FIRMA, BERT));

    // When / Then
    assertThat(useCase.lesen(AN_DER_FIRMA)).isEmpty();
    verifyNoInteractions(konten);
  }

  @Test
  void lesen_withoutWiedervorlage_thenReturnsNothing() {
    // Given — Kriterium 1: ohne Wiedervorlage sagt die Karte, dass nichts vorgemerkt ist.
    firmaGibtEs();
    stehtKeine(AN_DER_FIRMA);

    // When / Then
    assertThat(useCase.lesen(AN_DER_FIRMA)).isEmpty();
  }

  @Test
  void lesen_whenTheAngebotIsUnknown_thenRejects() {
    // Given
    when(angebote.findById(ANGEBOT)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.lesen(AM_ANGEBOT)).isInstanceOf(TraegerNichtGefunden.class);
    verifyNoInteractions(wiedervorlagen, konten);
  }

  @Test
  void lesen_whenTheFirmaIsUnknown_thenRejects() {
    // Given
    when(firmen.findById(FIRMA)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.lesen(AN_DER_FIRMA)).isInstanceOf(TraegerNichtGefunden.class);
    verifyNoInteractions(wiedervorlagen, konten);
  }

  @Test
  void lesen_whenTheLastSaverHasNoAccount_thenRefusesInsteadOfShowingAPlaceholder() {
    // Given — den Fall verhindert der Fremdschluessel; tritt er doch ein, ist das ein Bruch (E10).
    angebotGibtEs();
    steht(AM_ANGEBOT, offene(AM_ANGEBOT, ANNA));
    when(konten.displayNamesByIds(Set.of(ANNA))).thenReturn(Map.of());

    // When / Then
    assertThatThrownBy(() -> useCase.lesen(AM_ANGEBOT))
        .isInstanceOf(NullPointerException.class)
        .hasMessageContaining(String.valueOf(ANNA));
  }

  // --- setzen ----------------------------------------------------------------------------------

  @Test
  void setzen_atAnAngebot_thenSavesANewWiedervorlageByTheActingAccount() {
    // Given — Kriterium 1.
    angebotGibtEs();
    stehtKeine(AM_ANGEBOT);
    speichernZaehltWeiter();
    heisst(ANNA, "Anna");

    // When
    final WiedervorlageMitNamen gesetzt = useCase.setzen(AM_ANGEBOT, DATUM, "  Nachfassen ", ANNA);

    // Then
    final Wiedervorlage zeile = gespeichert();
    assertThat(zeile.id()).isNull();
    assertThat(zeile.traeger()).isEqualTo(AM_ANGEBOT);
    assertThat(zeile.datum()).isEqualTo(DATUM);
    assertThat(zeile.notiz()).isEqualTo("Nachfassen");
    assertThat(zeile.geaendertVon()).isEqualTo(ANNA);
    assertThat(zeile.createdAt()).isEqualTo(JETZT);
    assertThat(zeile.updatedAt()).isEqualTo(JETZT);
    assertThat(gesetzt.gespeichertVon()).isEqualTo("Anna");
    assertThat(gesetzt.wiedervorlage().id()).isEqualTo(ZEILE);
    angebotUndFirmaBleibenUnberuehrt();
  }

  @Test
  void setzen_atAFirma_thenSavesANewWiedervorlage() {
    // Given — Kriterium 1, ohne Notiz.
    firmaGibtEs();
    stehtKeine(AN_DER_FIRMA);
    speichernZaehltWeiter();
    heisst(BERT, "Bert");

    // When
    final WiedervorlageMitNamen gesetzt = useCase.setzen(AN_DER_FIRMA, DATUM, null, BERT);

    // Then
    assertThat(gespeichert().traeger()).isEqualTo(AN_DER_FIRMA);
    assertThat(gesetzt.wiedervorlage().notiz()).isNull();
    assertThat(gesetzt.gespeichertVon()).isEqualTo("Bert");
    angebotUndFirmaBleibenUnberuehrt();
  }

  @Test
  void setzen_atAStorniertesAngebot_thenSaves() {
    // Given — Kriterium 12, E14: nur die Existenz zaehlt, nicht der Zustand.
    when(angebote.findById(ANGEBOT))
        .thenReturn(Optional.of(angebot(false, Angebotsstatus.ABGEGEBEN, true)));
    stehtKeine(AM_ANGEBOT);
    speichernZaehltWeiter();
    heisst(ANNA, "Anna");

    // When
    useCase.setzen(AM_ANGEBOT, DATUM, null, ANNA);

    // Then
    assertThat(gespeichert().traeger()).isEqualTo(AM_ANGEBOT);
    angebotUndFirmaBleibenUnberuehrt();
  }

  @Test
  void setzen_atAnInternesAngebot_thenSaves() {
    // Given — Kriterium 1: auch ein internes Projekt traegt eine Wiedervorlage.
    when(angebote.findById(ANGEBOT))
        .thenReturn(Optional.of(angebot(true, Angebotsstatus.LAEUFT, false)));
    stehtKeine(AM_ANGEBOT);
    speichernZaehltWeiter();
    heisst(ANNA, "Anna");

    // When
    useCase.setzen(AM_ANGEBOT, DATUM, null, ANNA);

    // Then
    assertThat(gespeichert().traeger()).isEqualTo(AM_ANGEBOT);
  }

  @Test
  void setzen_atAStillgelegteFirma_thenSaves() {
    // Given — Kriterium 12, E14.
    when(firmen.findById(FIRMA)).thenReturn(Optional.of(firma(false)));
    stehtKeine(AN_DER_FIRMA);
    speichernZaehltWeiter();
    heisst(ANNA, "Anna");

    // When
    useCase.setzen(AN_DER_FIRMA, DATUM, null, ANNA);

    // Then
    assertThat(gespeichert().traeger()).isEqualTo(AN_DER_FIRMA);
    angebotUndFirmaBleibenUnberuehrt();
  }

  @Test
  void setzen_besideAnOpenWiedervorlage_thenRejectsWithItsAuthorAndTime() {
    // Given — Kriterien 4 und 13: eine zweite daneben gibt es nicht, die fremde wird nicht
    // ersetzt (E5).
    angebotGibtEs();
    steht(AM_ANGEBOT, offene(AM_ANGEBOT, BERT));

    // When / Then
    assertThatThrownBy(() -> useCase.setzen(AM_ANGEBOT, DATUM, null, ANNA))
        .isInstanceOfSatisfying(
            WiedervorlageInzwischenGesetzt.class,
            konflikt -> {
              assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET);
              assertThat(konflikt.urheberKonto()).hasValue(BERT);
              assertThat(konflikt.handelndesKonto()).isEqualTo(ANNA);
              assertThat(konflikt.zeitpunkt()).hasValue(GESPEICHERT);
            });
    verify(wiedervorlagen, never()).save(any());
  }

  @Test
  void setzen_afterErledigen_thenReusesTheRowClearsTheVermerkAndKeepsCounting() {
    // Given — Kriterium 14, E4: dieselbe Zeile, der Vermerk faellt weg, die Version zaehlt weiter.
    firmaGibtEs();
    steht(AN_DER_FIRMA, erledigte(AN_DER_FIRMA, BERT));
    speichernZaehltWeiter();
    heisst(ANNA, "Anna");

    // When
    final WiedervorlageMitNamen gesetzt = useCase.setzen(AN_DER_FIRMA, DATUM, "Neu", ANNA);

    // Then
    final Wiedervorlage zeile = gespeichert();
    assertThat(zeile.id()).isEqualTo(ZEILE);
    assertThat(zeile.version()).isEqualTo(STAND);
    assertThat(zeile.datum()).isEqualTo(DATUM);
    assertThat(zeile.notiz()).isEqualTo("Neu");
    assertThat(zeile.geaendertVon()).isEqualTo(ANNA);
    assertThat(zeile.createdAt()).isEqualTo(ANGELEGT);
    assertThat(zeile.updatedAt()).isEqualTo(JETZT);
    assertThat(zeile.erledigtAm()).isNull();
    assertThat(zeile.erledigtVon()).isNull();
    assertThat(gesetzt.wiedervorlage().version()).isEqualTo(STAND + 1);
    assertThat(gesetzt.wiedervorlage().istErledigt()).isFalse();
  }

  @Test
  void setzen_whenAnotherSessionCreatedTheFirstOneMeanwhile_thenRejectsWithoutAuthor() {
    // Given — E5: zwei legen zugleich die erste an; die zweite scheitert an UNIQUE.
    angebotGibtEs();
    stehtKeine(AM_ANGEBOT);
    final DataIntegrityViolationException verletzung =
        new DataIntegrityViolationException("wiedervorlage_angebot_key");
    when(wiedervorlagen.save(any())).thenThrow(verletzung);

    // When / Then
    assertThatThrownBy(() -> useCase.setzen(AM_ANGEBOT, DATUM, null, ANNA))
        .isInstanceOfSatisfying(
            WiedervorlageInzwischenGesetzt.class,
            konflikt -> {
              assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET);
              assertThat(konflikt.urheberKonto()).isEmpty();
              assertThat(konflikt.zeitpunkt()).isEmpty();
              assertThat(konflikt.handelndesKonto()).isEqualTo(ANNA);
              assertThat(konflikt).hasCause(verletzung);
            });
    verifyNoInteractions(konten);
  }

  @Test
  void setzen_whenTheTraegerIsUnknown_thenRejectsAndSavesNothing() {
    // Given
    when(firmen.findById(FIRMA)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.setzen(AN_DER_FIRMA, DATUM, null, ANNA))
        .isInstanceOf(TraegerNichtGefunden.class);
    verifyNoInteractions(wiedervorlagen, konten);
  }

  @Test
  void setzen_withAMultilineNotiz_thenRejectsAndSavesNothing() {
    // Given — Kriterium 3: die Regel steht im Fachobjekt; hier zaehlt, dass nichts gespeichert
    // wird.
    angebotGibtEs();
    stehtKeine(AM_ANGEBOT);

    // When / Then
    assertThatThrownBy(() -> useCase.setzen(AM_ANGEBOT, DATUM, "Zeile 1\nZeile 2", ANNA))
        .isInstanceOf(NotizMehrzeilig.class);
    verify(wiedervorlagen, never()).save(any());
  }

  // --- aendern ---------------------------------------------------------------------------------

  @Test
  void aendern_thenSavesDateNotizAndTheActingAccount() {
    // Given — Kriterium 4: nach dem Aendern nennt sie die Person, die zuletzt gespeichert hat;
    // Kriterium 12: auch am stornierten Angebot.
    when(angebote.findById(ANGEBOT))
        .thenReturn(Optional.of(angebot(false, Angebotsstatus.BESTELLT, true)));
    steht(AM_ANGEBOT, offene(AM_ANGEBOT, BERT));
    speichernZaehltWeiter();
    heisst(ANNA, "Anna");

    // When
    final WiedervorlageMitNamen geaendert =
        useCase.aendern(AM_ANGEBOT, STAND, DATUM, "Anrufen", ANNA);

    // Then
    final Wiedervorlage zeile = gespeichert();
    assertThat(zeile.id()).isEqualTo(ZEILE);
    assertThat(zeile.version()).isEqualTo(STAND);
    assertThat(zeile.datum()).isEqualTo(DATUM);
    assertThat(zeile.notiz()).isEqualTo("Anrufen");
    assertThat(zeile.geaendertVon()).isEqualTo(ANNA);
    assertThat(zeile.createdAt()).isEqualTo(ANGELEGT);
    assertThat(zeile.updatedAt()).isEqualTo(JETZT);
    assertThat(geaendert.gespeichertVon()).isEqualTo("Anna");
    assertThat(geaendert.wiedervorlage().version()).isEqualTo(STAND + 1);
    angebotUndFirmaBleibenUnberuehrt();
  }

  @Test
  void aendern_atAStillgelegteFirma_thenSaves() {
    // Given — Kriterium 12, E14.
    when(firmen.findById(FIRMA)).thenReturn(Optional.of(firma(false)));
    steht(AN_DER_FIRMA, offene(AN_DER_FIRMA, ANNA));
    speichernZaehltWeiter();
    heisst(ANNA, "Anna");

    // When
    useCase.aendern(AN_DER_FIRMA, STAND, DATUM, null, ANNA);

    // Then
    assertThat(gespeichert().datum()).isEqualTo(DATUM);
    angebotUndFirmaBleibenUnberuehrt();
  }

  @Test
  void aendern_onAnOldVersion_thenRejectsWithAuthorAndTime() {
    // Given — Kriterium 13: inzwischen hat Bert gespeichert.
    angebotGibtEs();
    steht(AM_ANGEBOT, offene(AM_ANGEBOT, BERT));

    // When / Then
    assertThatThrownBy(() -> useCase.aendern(AM_ANGEBOT, STAND - 1, DATUM, null, ANNA))
        .isInstanceOfSatisfying(
            WiedervorlageGeaendert.class,
            konflikt -> {
              assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.VERALTET);
              assertThat(konflikt.urheberKonto()).hasValue(BERT);
              assertThat(konflikt.handelndesKonto()).isEqualTo(ANNA);
              assertThat(konflikt.zeitpunkt()).hasValue(GESPEICHERT);
            });
    verify(wiedervorlagen, never()).save(any());
  }

  @Test
  void aendern_onAnOldVersionWithAMultilineNotiz_thenReportsTheConflictFirst() {
    // Given — Reihenfolge: wer auf einem veralteten Stand arbeitet, erfaehrt das zuerst.
    angebotGibtEs();
    steht(AM_ANGEBOT, offene(AM_ANGEBOT, BERT));

    // When / Then
    assertThatThrownBy(() -> useCase.aendern(AM_ANGEBOT, STAND - 1, DATUM, "a\nb", ANNA))
        .isInstanceOf(WiedervorlageGeaendert.class);
  }

  @Test
  void aendern_whenErledigt_thenRejectsWithWhoAndWhen() {
    // Given — Kriterium 13, E6: Bert hat inzwischen erledigt.
    firmaGibtEs();
    steht(AN_DER_FIRMA, erledigte(AN_DER_FIRMA, BERT));

    // When / Then
    assertThatThrownBy(() -> useCase.aendern(AN_DER_FIRMA, STAND, DATUM, null, ANNA))
        .isInstanceOfSatisfying(
            WiedervorlageErledigt.class,
            konflikt -> {
              assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.ERLEDIGT);
              assertThat(konflikt.urheberKonto()).hasValue(BERT);
              assertThat(konflikt.handelndesKonto()).isEqualTo(ANNA);
              assertThat(konflikt.zeitpunkt()).hasValue(ERLEDIGT);
            });
    verify(wiedervorlagen, never()).save(any());
  }

  @Test
  void aendern_whenErledigtAndOnAnOldVersion_thenReportsErledigt() {
    // Given — E6: „erledigt" geht der Version vor.
    firmaGibtEs();
    steht(AN_DER_FIRMA, erledigte(AN_DER_FIRMA, ANNA));

    // When / Then — die eigene Erledigung aus einem anderen Fenster ist erkennbar.
    assertThatThrownBy(() -> useCase.aendern(AN_DER_FIRMA, STAND - 1, DATUM, null, ANNA))
        .isInstanceOfSatisfying(
            WiedervorlageErledigt.class,
            konflikt -> {
              assertThat(konflikt.urheberKonto()).hasValue(ANNA);
              assertThat(konflikt.handelndesKonto()).isEqualTo(ANNA);
            });
  }

  @Test
  void aendern_whenNeverSet_thenRejectsAsNotFound() {
    // Given — E5: es gibt nichts, das inzwischen erledigt wurde.
    angebotGibtEs();
    stehtKeine(AM_ANGEBOT);

    // When / Then
    assertThatThrownBy(() -> useCase.aendern(AM_ANGEBOT, STAND, DATUM, null, ANNA))
        .isInstanceOf(KeineWiedervorlage.class);
    verify(wiedervorlagen, never()).save(any());
  }

  @Test
  void aendern_whenTheTraegerIsUnknown_thenRejects() {
    // Given
    when(angebote.findById(ANGEBOT)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.aendern(AM_ANGEBOT, STAND, DATUM, null, ANNA))
        .isInstanceOf(TraegerNichtGefunden.class);
    verifyNoInteractions(wiedervorlagen, konten);
  }

  // --- erledigen -------------------------------------------------------------------------------

  @Test
  void erledigen_thenSavesTheVermerkAndKeepsTheRest() {
    // Given — Kriterien 5 und 14; Kriterium 12: auch am stornierten Angebot.
    when(angebote.findById(ANGEBOT))
        .thenReturn(Optional.of(angebot(false, Angebotsstatus.ANGELEGT, true)));
    steht(AM_ANGEBOT, offene(AM_ANGEBOT, BERT));
    speichernZaehltWeiter();

    // When
    useCase.erledigen(AM_ANGEBOT, STAND, ANNA);

    // Then
    final Wiedervorlage zeile = gespeichert();
    assertThat(zeile.id()).isEqualTo(ZEILE);
    assertThat(zeile.version()).isEqualTo(STAND);
    assertThat(zeile.erledigtAm()).isEqualTo(JETZT);
    assertThat(zeile.erledigtVon()).isEqualTo(ANNA);
    assertThat(zeile.geaendertVon()).isEqualTo(BERT);
    assertThat(zeile.datum()).isEqualTo(ALTES_DATUM);
    verifyNoInteractions(konten);
    angebotUndFirmaBleibenUnberuehrt();
  }

  @Test
  void erledigen_atAStillgelegteFirma_thenSaves() {
    // Given — Kriterium 12, E14.
    when(firmen.findById(FIRMA)).thenReturn(Optional.of(firma(false)));
    steht(AN_DER_FIRMA, offene(AN_DER_FIRMA, ANNA));
    speichernZaehltWeiter();

    // When
    useCase.erledigen(AN_DER_FIRMA, STAND, BERT);

    // Then
    assertThat(gespeichert().erledigtVon()).isEqualTo(BERT);
    angebotUndFirmaBleibenUnberuehrt();
  }

  @Test
  void erledigen_onAnOldVersion_thenRejectsWithAuthorAndTime() {
    // Given — Kriterium 13.
    firmaGibtEs();
    steht(AN_DER_FIRMA, offene(AN_DER_FIRMA, BERT));

    // When / Then
    assertThatThrownBy(() -> useCase.erledigen(AN_DER_FIRMA, STAND + 1, ANNA))
        .isInstanceOfSatisfying(
            WiedervorlageGeaendert.class,
            konflikt -> {
              assertThat(konflikt.urheberKonto()).hasValue(BERT);
              assertThat(konflikt.zeitpunkt()).hasValue(GESPEICHERT);
            });
    verify(wiedervorlagen, never()).save(any());
  }

  @Test
  void erledigen_whenErledigt_thenRejectsWithWhoAndWhen() {
    // Given — Kriterium 13, E6.
    angebotGibtEs();
    steht(AM_ANGEBOT, erledigte(AM_ANGEBOT, BERT));

    // When / Then
    assertThatThrownBy(() -> useCase.erledigen(AM_ANGEBOT, STAND, ANNA))
        .isInstanceOfSatisfying(
            WiedervorlageErledigt.class,
            konflikt -> {
              assertThat(konflikt.art()).isEqualTo(Bearbeitungskonflikt.Art.ERLEDIGT);
              assertThat(konflikt.urheberKonto()).hasValue(BERT);
              assertThat(konflikt.zeitpunkt()).hasValue(ERLEDIGT);
            });
    verify(wiedervorlagen, never()).save(any());
  }

  @Test
  void erledigen_whenErledigtAndOnAnOldVersion_thenReportsErledigt() {
    // Given — E6: „erledigt" geht der Version vor.
    angebotGibtEs();
    steht(AM_ANGEBOT, erledigte(AM_ANGEBOT, BERT));

    // When / Then
    assertThatThrownBy(() -> useCase.erledigen(AM_ANGEBOT, STAND - 1, ANNA))
        .isInstanceOf(WiedervorlageErledigt.class);
  }

  @Test
  void erledigen_whenNeverSet_thenRejectsAsNotFound() {
    // Given — E5.
    firmaGibtEs();
    stehtKeine(AN_DER_FIRMA);

    // When / Then
    assertThatThrownBy(() -> useCase.erledigen(AN_DER_FIRMA, STAND, ANNA))
        .isInstanceOf(KeineWiedervorlage.class);
    verify(wiedervorlagen, never()).save(any());
  }

  @Test
  void erledigen_whenTheTraegerIsUnknown_thenRejects() {
    // Given
    when(firmen.findById(FIRMA)).thenReturn(Optional.empty());

    // When / Then
    assertThatThrownBy(() -> useCase.erledigen(AN_DER_FIRMA, STAND, ANNA))
        .isInstanceOf(TraegerNichtGefunden.class);
    verifyNoInteractions(wiedervorlagen, konten);
  }

  // --- faellige --------------------------------------------------------------------------------

  private static final LocalDate BIS = LocalDate.of(2026, 11, 30);
  private static final LocalDate ANGEBOTSDATUM = LocalDate.of(2026, 10, 5);

  private static Angebot angebotMit(
      final long id, final long firmaId, final boolean intern, final @Nullable String titel) {
    return new Angebot(
        Long.valueOf(id),
        firmaId,
        null,
        intern,
        intern ? Angebotsstatus.LAEUFT : Angebotsstatus.ABGEGEBEN,
        false,
        null,
        ANGEBOTSDATUM,
        titel,
        null,
        List.of(),
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  private static Firma firmaMit(final long id, final String name) {
    return new Firma(
        Long.valueOf(id),
        name,
        new Anschrift("Am Wall 1", "28195", "Bremen", "DE"),
        null,
        null,
        true,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  private static Wiedervorlage faellig(
      final long id, final Traeger traeger, final LocalDate datum, final long geaendertVon) {
    return new Wiedervorlage(
        Long.valueOf(id),
        traeger,
        datum,
        "Notiz " + id,
        ANGELEGT,
        GESPEICHERT,
        STAND,
        geaendertVon,
        null,
        null);
  }

  private void sindFaellig(final Wiedervorlage... zeilen) {
    when(wiedervorlagen.findFaelligBis(BIS)).thenReturn(List.of(zeilen));
  }

  /* Jeder Bestand liefert genau die erfragten Zeilen — wie findAllById, ohne Reihenfolge. */
  private void angeboteSind(final Angebot... bestand) {
    when(angebote.findAllById(any()))
        .thenAnswer(
            aufruf -> {
              final Collection<Long> ids = aufruf.getArgument(0);
              return List.of(bestand).stream().filter(a -> ids.contains(a.id())).toList();
            });
  }

  private void firmenSind(final Firma... bestand) {
    when(firmen.findAllById(any()))
        .thenAnswer(
            aufruf -> {
              final Collection<Long> ids = aufruf.getArgument(0);
              return List.of(bestand).stream().filter(f -> ids.contains(f.id())).toList();
            });
  }

  private void kontenHeissen(final Map<Long, String> namen) {
    when(konten.displayNamesByIds(any()))
        .thenAnswer(
            aufruf -> {
              final Collection<Long> ids = aufruf.getArgument(0);
              return namen.entrySet().stream()
                  .filter(name -> ids.contains(name.getKey()))
                  .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
            });
  }

  /*
   * ArgumentCaptor.forClass kennt nur die rohe Klasse Collection; die Elemente sind hier immer
   * Kennungen, weil findAllById nur Collection<Long> nimmt.
   */
  @SuppressWarnings("unchecked")
  private Collection<Long> erfragteFirmen() {
    final ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
    verify(firmen).findAllById(ids.capture());
    return ids.getValue();
  }

  @Test
  void faellige_thenMixesAngeboteAndFirmenInTheOrderOfTheWiedervorlagen() {
    // Given — Kriterien 6 und 7: aus Angeboten und Firmen gemeinsam, die aelteste oben; der
    // Bestand liefert ohne Reihenfolge.
    sindFaellig(
        faellig(1L, new Traeger.Angebot(11L), LocalDate.of(2026, 11, 28), ANNA),
        faellig(2L, new Traeger.Firma(7L), LocalDate.of(2026, 11, 20), BERT));
    angeboteSind(angebotMit(11L, 8L, false, "Relaunch"));
    firmenSind(firmaMit(7L, "Adler AG"), firmaMit(8L, "Birke GmbH"));
    kontenHeissen(Map.of(ANNA, "Anna", BERT, "Bert"));

    // When
    final List<FaelligeWiedervorlage> faellige = useCase.faellige(BIS);

    // Then
    assertThat(faellige)
        .extracting(f -> f.wiedervorlage().id(), FaelligeWiedervorlage::gespeichertVon)
        .containsExactly(tuple(2L, "Bert"), tuple(1L, "Anna"));
    assertThat(faellige.get(0).traeger()).isEqualTo(new Benennung.Firma(7L, "Adler AG"));
    assertThat(faellige.get(1).traeger())
        .isEqualTo(new Benennung.Angebot(11L, "Relaunch", ANGEBOTSDATUM, "Birke GmbH", false));
  }

  @Test
  void faellige_givenAnInternesAngebot_thenItHasNoFirmaName() {
    // Given — Kriterium 7: ein internes Projekt hat keine Firma; ihre Zeile wird nicht erfragt.
    sindFaellig(faellig(1L, new Traeger.Angebot(11L), BIS, ANNA));
    angeboteSind(angebotMit(11L, 8L, true, "Eigenes Werkzeug"));
    firmenSind(firmaMit(8L, "Eigene Firma"));
    kontenHeissen(Map.of(ANNA, "Anna"));

    // When
    final List<FaelligeWiedervorlage> faellige = useCase.faellige(BIS);

    // Then
    assertThat(faellige)
        .singleElement()
        .extracting(FaelligeWiedervorlage::traeger)
        .isEqualTo(new Benennung.Angebot(11L, "Eigenes Werkzeug", ANGEBOTSDATUM, null, true));
    assertThat(erfragteFirmen()).isEmpty();
  }

  @Test
  void faellige_givenAnAngebotWithoutTitel_thenCarriesItsAngebotDatum() {
    // Given — E15: ein Angebot von vor #316 hat keinen Titel; die Oberflaeche benennt es nach
    // seinem Datum.
    sindFaellig(faellig(1L, new Traeger.Angebot(11L), BIS, ANNA));
    angeboteSind(angebotMit(11L, 8L, false, null));
    firmenSind(firmaMit(8L, "Birke GmbH"));
    kontenHeissen(Map.of(ANNA, "Anna"));

    // When
    final List<FaelligeWiedervorlage> faellige = useCase.faellige(BIS);

    // Then
    assertThat(faellige)
        .singleElement()
        .extracting(FaelligeWiedervorlage::traeger)
        .isEqualTo(new Benennung.Angebot(11L, null, ANGEBOTSDATUM, "Birke GmbH", false));
  }

  @Test
  void faellige_thenAsksEveryBestandExactlyOnceHoweverManyRows() {
    // Given — E15: keine Anfrage je Zeile. Die Firma eines Angebots und die Firma einer
    // Firmenzeile kommen aus demselben Zug.
    sindFaellig(
        faellig(1L, new Traeger.Angebot(11L), BIS, ANNA),
        faellig(2L, new Traeger.Angebot(12L), BIS, BERT),
        faellig(3L, new Traeger.Angebot(13L), BIS, ANNA),
        faellig(4L, new Traeger.Firma(7L), BIS, BERT),
        faellig(5L, new Traeger.Firma(9L), BIS, ANNA));
    angeboteSind(
        angebotMit(11L, 8L, false, "A"),
        angebotMit(12L, 7L, false, "B"),
        angebotMit(13L, 8L, false, "C"));
    firmenSind(firmaMit(7L, "Adler AG"), firmaMit(8L, "Birke GmbH"), firmaMit(9L, "Cedar KG"));
    kontenHeissen(Map.of(ANNA, "Anna", BERT, "Bert"));

    // When
    final List<FaelligeWiedervorlage> faellige = useCase.faellige(BIS);

    // Then
    assertThat(faellige).hasSize(5);
    verify(angebote, times(1)).findAllById(any());
    assertThat(erfragteFirmen()).containsExactlyInAnyOrder(7L, 8L, 9L);
    verify(konten, times(1)).displayNamesByIds(any());
    verify(angebote, never()).findById(anyLong());
    verify(firmen, never()).findById(anyLong());
  }

  @Test
  void faellige_thenShowsTheCurrentNameOfTheAccount() {
    // Given — Kriterium 16: der Name kommt beim Lesen aus dem Konto, auch nach Umbenennung.
    sindFaellig(faellig(1L, new Traeger.Firma(7L), BIS, ANNA));
    firmenSind(firmaMit(7L, "Adler AG"));
    kontenHeissen(Map.of(ANNA, "Anna Umbenannt"));

    // When
    final List<FaelligeWiedervorlage> faellige = useCase.faellige(BIS);

    // Then
    assertThat(faellige)
        .singleElement()
        .extracting(FaelligeWiedervorlage::gespeichertVon)
        .isEqualTo("Anna Umbenannt");
  }

  @Test
  void faellige_givenNothingIsDue_thenAsksNoOtherBestand() {
    // Given — Kriterium 8: nichts Faelliges ist eine leere Liste.
    sindFaellig();

    // When
    final List<FaelligeWiedervorlage> faellige = useCase.faellige(BIS);

    // Then
    assertThat(faellige).isEmpty();
    verifyNoInteractions(angebote, firmen, konten);
  }
}
