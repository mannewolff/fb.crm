package org.mwolff.fbcrm.angebot.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.fbcrm.angebot.application.AngebotStorniert;
import org.mwolff.fbcrm.angebot.application.StatusGrenzeErreicht;
import org.mwolff.fbcrm.common.Abrechnungsmodus;
import org.mwolff.fbcrm.common.Einheit;

/**
 * Das Angebot als Fachobjekt: die Rechenregel der Summe, das Aendern in jedem Status und der
 * Statuswechsel um eine Stufe (Issue #127).
 *
 * <p>Die Summe ist die Summe der <b>gerundeten</b> Positionsbetraege und nicht die gerundete Summe
 * der ungerundeten — deshalb stehen unten zwei Positionen, deren Einzelrundungen sich zu einem
 * anderen Wert addieren als die Rundung ihrer Summe.
 *
 * <p><b>Dazu die Art des Angebots</b> (Issue #226): Das Kennzeichen {@code intern} und der Status
 * sagen dasselbe oder das Angebot entsteht nicht (E3), und {@code umgestellt} setzt beide zusammen.
 *
 * <p><b>Dazu der Titel</b> (Issue #316, Plan #315 E1): nicht leer und hoechstens 200 Zeichen, am
 * Rand von Leerraum befreit, und {@code null} fuer ein Angebot von vor dieser Aenderung.
 *
 * <p><b>Dazu das Storno</b> (Issue #333, Plan #332 E1 bis E4, E16): ein Kennzeichen neben dem
 * Status, gesetzt nur aus „angelegt", „abgegeben" und „bestellt", mit einem freiwilligen Grund, der
 * nur am stornierten Angebot steht. Solange es storniert ist, steht die Statuskette still.
 */
class AngebotTest {

  private static final LocalDate ANGEBOTSDATUM = LocalDate.of(2026, 9, 20);
  private static final Instant ANGELEGT = Instant.parse("2026-09-20T08:00:00Z");
  private static final Instant JETZT = Instant.parse("2026-09-27T10:30:00Z");

  /** 2,5 × 1.000,01 € = 2.500,025 € und damit gerundet 2.500,03 €. */
  private static final Angebotsposition KONZEPTION =
      new Angebotsposition(
          null,
          "Konzeption",
          Abrechnungsmodus.AUFWAND,
          new BigDecimal("2.50"),
          Einheit.PERSONENTAG,
          new BigDecimal("1000.01"),
          Year.of(2026),
          null);

  /** 1,5 × 0,01 € = 0,015 € und damit gerundet 0,02 €. */
  private static final Angebotsposition KLEINKRAM =
      new Angebotsposition(
          null,
          "Kleinkram",
          Abrechnungsmodus.AUFWAND,
          new BigDecimal("1.50"),
          Einheit.STUNDE,
          new BigDecimal("0.01"),
          Year.of(2026),
          null);

  private static final Angebotsposition PAUSCHALE =
      new Angebotsposition(
          null,
          "Schulungstag",
          Abrechnungsmodus.FESTPREIS,
          BigDecimal.ONE,
          Einheit.PAUSCHAL,
          new BigDecimal("1200.00"),
          Year.of(2026),
          null);

  private static Angebot angebot(final Angebotsstatus status) {
    return angebot(status, List.of(KONZEPTION));
  }

  /**
   * Das Angebot zu einem Status — das Kennzeichen kommt aus dem Status.
   *
   * <p>Es ist nicht frei waehlbar: Die Invariante bindet beides aneinander, und ein Testdoppel, das
   * sich daran nicht haelt, wirft schon beim Bauen. Wer die Abweisung prueft, baut darum von Hand.
   */
  private static Angebot angebot(
      final Angebotsstatus status, final List<Angebotsposition> positionen) {
    return new Angebot(
        7L,
        3L,
        8L,
        status.intern(),
        status,
        false,
        null,
        ANGEBOTSDATUM,
        "Website-Relaunch",
        "Neugestaltung der Website",
        positionen,
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  /**
   * Ein Angebot im Status {@code status} auf Stand 5, zuletzt geaendert von Konto 30 (Plan #415).
   */
  private static Angebot aufStand(final Angebotsstatus status) {
    final Angebot angebot = angebot(status);
    return new Angebot(
        angebot.id(),
        angebot.firmaId(),
        angebot.ansprechpartnerId(),
        angebot.intern(),
        angebot.status(),
        angebot.storniert(),
        angebot.stornoGrund(),
        angebot.angebotDatum(),
        angebot.titel(),
        angebot.beschreibung(),
        angebot.positionen(),
        angebot.createdAt(),
        angebot.updatedAt(),
        5L,
        30L);
  }

  @Test
  void jederUebergang_thenKeepsStandAndUrheber() {
    // Given — Plan #415, E1: Den Stand zaehlt der Bestand beim Schreiben weiter. Ein Uebergang, der
    // ihn verloere, legte dem Bestand einen fremden Stand vor, und das Schreiben scheiterte.
    final Angebot angelegt = aufStand(Angebotsstatus.ANGELEGT);

    // When
    final List<Angebot> uebergaenge =
        List.of(
            angelegt.geaendert(ANGEBOTSDATUM, null, 8L, "Wartung", null, List.of(), JETZT),
            angelegt.statusWeiter(JETZT),
            aufStand(Angebotsstatus.ABGEGEBEN).statusZurueck(JETZT),
            angelegt.abgerechnet(JETZT),
            angelegt.umgestellt(true, JETZT),
            angelegt.storniert("Kunde abgesprungen", JETZT),
            angelegt.storniert(null, JETZT).stornoZurueckgenommen(JETZT));

    // Then
    assertThat(uebergaenge)
        .allSatisfy(
            angebot -> {
              assertThat(angebot.version()).isEqualTo(5L);
              assertThat(angebot.geaendertVon()).isEqualTo(30L);
            });
  }

  @Test
  void durch_thenNamesTheActingAccountAndChangesNothingElse() {
    // Given — Plan #415, E14: wer aendert, steht am Angebot.
    final Angebot angebot = aufStand(Angebotsstatus.BESTELLT);

    // When
    final Angebot geaendert = angebot.durch(31L);

    // Then
    assertThat(geaendert.geaendertVon()).isEqualTo(31L);
    assertThat(geaendert)
        .usingRecursiveComparison()
        .ignoringFields("geaendertVon")
        .isEqualTo(angebot);
  }

  private static Angebot mitTitel(final @Nullable String titel) {
    return new Angebot(
        7L,
        3L,
        8L,
        false,
        Angebotsstatus.ANGELEGT,
        false,
        null,
        ANGEBOTSDATUM,
        titel,
        "Neugestaltung der Website",
        List.of(KONZEPTION),
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  private static Angebot angebot(final boolean intern, final Angebotsstatus status) {
    return new Angebot(
        7L,
        3L,
        8L,
        intern,
        status,
        false,
        null,
        ANGEBOTSDATUM,
        "Website-Relaunch",
        "Neugestaltung der Website",
        List.of(KONZEPTION),
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  /**
   * Das Angebot mit einem Storno von Hand — Kennzeichen und Grund frei, das Kennzeichen {@code
   * intern} aus dem Status, damit allein die Invarianten des Stornos greifen.
   */
  private static Angebot mitStorno(
      final Angebotsstatus status, final boolean storniert, final @Nullable String grund) {
    return new Angebot(
        7L,
        3L,
        8L,
        status.intern(),
        status,
        storniert,
        grund,
        ANGEBOTSDATUM,
        "Website-Relaunch",
        "Neugestaltung der Website",
        List.of(KONZEPTION),
        ANGELEGT,
        ANGELEGT,
        0L,
        null);
  }

  @Test
  void summe_thenAddsTheAmountsRoundedPerPosition() {
    // Given — einzeln gerundet 2.500,03 € + 0,02 €; die Rundung der Summe ergaebe 2.500,04 €.
    final Angebot angebot = angebot(Angebotsstatus.ANGELEGT, List.of(KONZEPTION, KLEINKRAM));

    // When
    final BigDecimal summe = angebot.summe();

    // Then
    assertThat(summe).isEqualTo(new BigDecimal("2500.05"));
  }

  @Test
  void summe_givenNoPosition_thenZeroWithTwoDecimals() {
    // Given — ein frisch angelegtes Angebot hat noch keine Position.
    final Angebot angebot = angebot(Angebotsstatus.ANGELEGT, List.of());

    // When / Then
    assertThat(angebot.summe()).isEqualTo(new BigDecimal("0.00"));
  }

  @ParameterizedTest
  @EnumSource(Angebotsstatus.class)
  void geaendert_givenAnyStatus_thenCarriesTheNewValuesAndKeepsTheStatus(
      final Angebotsstatus status) {
    // Given — Kriterium 5: das Angebot bleibt in jedem Status aenderbar.
    final LocalDate neuesDatum = LocalDate.of(2026, 9, 25);

    // When
    final Angebot geaendert =
        angebot(status)
            .geaendert(neuesDatum, null, 9L, "Wartung", "Betreuung", List.of(PAUSCHALE), JETZT);

    // Then
    assertThat(geaendert)
        .satisfies(
            a -> assertThat(a.status()).isEqualTo(status),
            a -> assertThat(a.angebotDatum()).isEqualTo(neuesDatum),
            a -> assertThat(a.ansprechpartnerId()).isEqualTo(9L),
            a -> assertThat(a.titel()).isEqualTo("Wartung"),
            a -> assertThat(a.beschreibung()).isEqualTo("Betreuung"),
            a -> assertThat(a.positionen()).containsExactly(PAUSCHALE),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT),
            a -> assertThat(a.createdAt()).isEqualTo(ANGELEGT),
            a -> assertThat(a.firmaId()).isEqualTo(3L),
            a -> assertThat(a.id()).isEqualTo(7L));
  }

  @Test
  void geaendert_givenNoContactAndNoText_thenKeepsThemAbsent() {
    // When
    final Angebot geaendert =
        angebot(Angebotsstatus.ANGELEGT)
            .geaendert(ANGEBOTSDATUM, null, null, "Wartung", null, List.of(), JETZT);

    // Then
    assertThat(geaendert)
        .satisfies(
            a -> assertThat(a.ansprechpartnerId()).isNull(),
            a -> assertThat(a.beschreibung()).isNull(),
            a -> assertThat(a.positionen()).isEmpty());
  }

  @Test
  void statusWeiter_givenAPlacedOffer_thenOneStepFurtherAndEverythingElseKept() {
    // When
    final Angebot weiter = angebot(Angebotsstatus.ABGEGEBEN).statusWeiter(JETZT);

    // Then
    assertThat(weiter)
        .satisfies(
            a -> assertThat(a.status()).isEqualTo(Angebotsstatus.BESTELLT),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT),
            a -> assertThat(a.createdAt()).isEqualTo(ANGELEGT),
            a -> assertThat(a.id()).isEqualTo(7L),
            a -> assertThat(a.firmaId()).isEqualTo(3L),
            a -> assertThat(a.ansprechpartnerId()).isEqualTo(8L),
            a -> assertThat(a.angebotDatum()).isEqualTo(ANGEBOTSDATUM),
            a -> assertThat(a.beschreibung()).isEqualTo("Neugestaltung der Website"),
            a -> assertThat(a.positionen()).containsExactly(KONZEPTION));
  }

  @Test
  void statusWeiter_givenABilledOffer_thenRejected() {
    // Given
    final Angebot angebot = angebot(Angebotsstatus.ABGERECHNET);

    // When / Then
    assertThatThrownBy(() -> angebot.statusWeiter(JETZT)).isInstanceOf(StatusGrenzeErreicht.class);
  }

  @Test
  void statusZurueck_givenADoneOffer_thenOneStepBack() {
    // When
    final Angebot zurueck = angebot(Angebotsstatus.ERLEDIGT).statusZurueck(JETZT);

    // Then
    assertThat(zurueck)
        .satisfies(
            a -> assertThat(a.status()).isEqualTo(Angebotsstatus.BESTELLT),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT));
  }

  @Test
  void statusZurueck_givenACreatedOffer_thenRejected() {
    // Given
    final Angebot angebot = angebot(Angebotsstatus.ANGELEGT);

    // When / Then
    assertThatThrownBy(() -> angebot.statusZurueck(JETZT)).isInstanceOf(StatusGrenzeErreicht.class);
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      mode = EnumSource.Mode.EXCLUDE,
      names = {"ABGERECHNET", "LAEUFT", "ABGESCHLOSSEN"})
  void abgerechnet_givenAnyOtherStatus_thenJumpsStraightToAbgerechnet(final Angebotsstatus status) {
    // Given — #160, Kriterium 27: abgerechnet wird aus jedem Status erreicht, nicht Stufe fuer
    // Stufe. Die internen Status stehen hier nicht: Interne Arbeit wird nicht abgerechnet, und die
    // Invariante weist den Sprung ab (#226).

    // When
    final Angebot abgerechnet = angebot(status).abgerechnet(JETZT);

    // Then
    assertThat(abgerechnet)
        .satisfies(
            a -> assertThat(a.status()).isEqualTo(Angebotsstatus.ABGERECHNET),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT),
            a -> assertThat(a.createdAt()).isEqualTo(ANGELEGT),
            a -> assertThat(a.id()).isEqualTo(7L),
            a -> assertThat(a.firmaId()).isEqualTo(3L),
            a -> assertThat(a.ansprechpartnerId()).isEqualTo(8L),
            a -> assertThat(a.angebotDatum()).isEqualTo(ANGEBOTSDATUM),
            a -> assertThat(a.beschreibung()).isEqualTo("Neugestaltung der Website"),
            a -> assertThat(a.positionen()).containsExactly(KONZEPTION));
  }

  @Test
  void abgerechnet_givenAnAlreadyBilledOffer_thenUnchanged() {
    // Given — es ist schon abgerechnet; der Zug ist ein Nichts und traegt darum auch keinen neuen
    // Zeitstempel ein.
    final Angebot angebot = angebot(Angebotsstatus.ABGERECHNET);

    // When
    final Angebot nochmal = angebot.abgerechnet(JETZT);

    // Then
    assertThat(nochmal).isEqualTo(angebot);
  }

  @Test
  void wiederOffen_givenABilledOffer_thenBackToErledigt() {
    // Given — Plan #514, E9; #509, Kriterium 15: Nach dem Storno einer Rechnung ist wieder etwas
    // offen, und das Angebot steht auf „Erledigt", gleich aus welchem Status es kam.
    final Angebot angebot = aufStand(Angebotsstatus.ABGERECHNET);

    // When
    final Angebot wiederOffen = angebot.wiederOffen(JETZT);

    // Then
    assertThat(wiederOffen)
        .satisfies(
            a -> assertThat(a.status()).isEqualTo(Angebotsstatus.ERLEDIGT),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT),
            a -> assertThat(a.createdAt()).isEqualTo(ANGELEGT),
            a -> assertThat(a.id()).isEqualTo(7L),
            a -> assertThat(a.firmaId()).isEqualTo(3L),
            a -> assertThat(a.ansprechpartnerId()).isEqualTo(8L),
            a -> assertThat(a.intern()).isFalse(),
            a -> assertThat(a.storniert()).isFalse(),
            a -> assertThat(a.stornoGrund()).isNull(),
            a -> assertThat(a.angebotDatum()).isEqualTo(ANGEBOTSDATUM),
            a -> assertThat(a.titel()).isEqualTo("Website-Relaunch"),
            a -> assertThat(a.beschreibung()).isEqualTo("Neugestaltung der Website"),
            a -> assertThat(a.positionen()).containsExactly(KONZEPTION),
            a -> assertThat(a.version()).isEqualTo(angebot.version()),
            a -> assertThat(a.geaendertVon()).isEqualTo(angebot.geaendertVon()));
  }

  @ParameterizedTest
  @EnumSource(value = Angebotsstatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ABGERECHNET")
  void wiederOffen_givenAnyOtherStatus_thenUnchanged(final Angebotsstatus status) {
    // Given — nur „Abgerechnet" geht zurueck; jeder andere Status bleibt, wie er ist, und traegt
    // auch keinen neuen Zeitpunkt.
    final Angebot angebot = angebot(status);

    // When / Then
    assertThat(angebot.wiederOffen(JETZT)).isSameAs(angebot);
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      names = {"ANGELEGT", "ABGEGEBEN", "BESTELLT"})
  void wiederOffen_givenAStornoedOffer_thenUnchanged(final Angebotsstatus status) {
    // Given — am stornierten Angebot steht die Statuskette still (#330, E2; #509, Kriterium 15).
    final Angebot angebot = mitStorno(status, true, "Auftrag zurueckgezogen");

    // When / Then — kein AngebotStorniert: Der Rueckweg ist ein stiller Schluss, kein Zug.
    assertThat(angebot.wiederOffen(JETZT)).isSameAs(angebot);
  }

  @Test
  void konstruktor_givenInternWithAStatusOfTheCustomerOffer_thenRejected() {
    // Given — E3: Das Kennzeichen und der Status sagen dasselbe, oder das Angebot entsteht nicht.

    // When / Then
    assertThatThrownBy(() -> angebot(true, Angebotsstatus.BESTELLT))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("BESTELLT");
  }

  @Test
  void konstruktor_givenNotInternWithAStatusOfTheInternalWork_thenRejected() {
    // When / Then — und dieselbe Abweisung in die andere Richtung.
    assertThatThrownBy(() -> angebot(false, Angebotsstatus.LAEUFT))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("LAEUFT");
  }

  @Test
  void umgestellt_towardsInternal_thenSetsTheFlagAndTheStatusTogether() {
    // Given — Kriterium 1 von #207: ein abgegebenes Angebot wird zur internen Arbeit.
    final Angebot angebot = angebot(Angebotsstatus.ABGEGEBEN);

    // When
    final Angebot umgestellt = angebot.umgestellt(true, JETZT);

    // Then
    assertThat(umgestellt)
        .satisfies(
            a -> assertThat(a.intern()).isTrue(),
            a -> assertThat(a.status()).isEqualTo(Angebotsstatus.LAEUFT),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT),
            a -> assertThat(a.createdAt()).isEqualTo(ANGELEGT),
            a -> assertThat(a.id()).isEqualTo(7L),
            a -> assertThat(a.firmaId()).isEqualTo(3L),
            a -> assertThat(a.ansprechpartnerId()).isEqualTo(8L),
            a -> assertThat(a.angebotDatum()).isEqualTo(ANGEBOTSDATUM),
            a -> assertThat(a.beschreibung()).isEqualTo("Neugestaltung der Website"),
            a -> assertThat(a.positionen()).containsExactly(KONZEPTION));
  }

  @Test
  void umgestellt_givenABilledOffer_thenEndsUpInTheClosedInternalStatus() {
    // Given — von Hand auf abgerechnet gestellt; nach innen ist das die getane Arbeit.
    final Angebot angebot = angebot(Angebotsstatus.ABGERECHNET);

    // When
    final Angebot umgestellt = angebot.umgestellt(true, JETZT);

    // Then
    assertThat(umgestellt.status()).isEqualTo(Angebotsstatus.ABGESCHLOSSEN);
    assertThat(umgestellt.intern()).isTrue();
  }

  @Test
  void umgestellt_backTowardsTheCustomerOffer_thenSetsTheFlagAndTheStatusTogether() {
    // Given — Kriterium 8 von #207 baut darauf auf: der Weg zurueck nach aussen.
    final Angebot angebot = angebot(Angebotsstatus.ABGESCHLOSSEN);

    // When
    final Angebot umgestellt = angebot.umgestellt(false, JETZT);

    // Then
    assertThat(umgestellt.intern()).isFalse();
    assertThat(umgestellt.status()).isEqualTo(Angebotsstatus.ERLEDIGT);
    assertThat(umgestellt.updatedAt()).isEqualTo(JETZT);
  }

  @ParameterizedTest
  @EnumSource(Angebotsstatus.class)
  void geaendert_givenAnyStatus_thenCarriesTheArtOnUnchanged(final Angebotsstatus status) {
    // Given — Aendern sagt nichts ueber die Art des Angebots.

    // When
    final Angebot geaendert =
        angebot(status)
            .geaendert(ANGEBOTSDATUM, null, 9L, "Wartung", "Betreuung", List.of(PAUSCHALE), JETZT);

    // Then
    assertThat(geaendert.intern()).isEqualTo(status.intern());
    assertThat(geaendert.status()).isEqualTo(status);
  }

  @Test
  void statusWeiter_givenRunningInternalWork_thenReachesTheClosedInternalStatus() {
    // Given — die interne Reihe hat ihre eigenen zwei Stufen.

    // When
    final Angebot weiter = angebot(Angebotsstatus.LAEUFT).statusWeiter(JETZT);

    // Then
    assertThat(weiter.status()).isEqualTo(Angebotsstatus.ABGESCHLOSSEN);
    assertThat(weiter.intern()).isTrue();
  }

  @Test
  void statusZurueck_givenClosedInternalWork_thenReachesTheRunningInternalStatus() {
    // When
    final Angebot zurueck = angebot(Angebotsstatus.ABGESCHLOSSEN).statusZurueck(JETZT);

    // Then
    assertThat(zurueck.status()).isEqualTo(Angebotsstatus.LAEUFT);
    assertThat(zurueck.intern()).isTrue();
  }

  @Test
  void statusWeiter_givenClosedInternalWork_thenRejected() {
    // Given — am Ende der internen Reihe geht es nicht weiter; nach ABGERECHNET fuehrt kein Weg.
    final Angebot angebot = angebot(Angebotsstatus.ABGESCHLOSSEN);

    // When / Then
    assertThatThrownBy(() -> angebot.statusWeiter(JETZT)).isInstanceOf(StatusGrenzeErreicht.class);
  }

  @Test
  void statusZurueck_givenRunningInternalWork_thenRejected() {
    // Given
    final Angebot angebot = angebot(Angebotsstatus.LAEUFT);

    // When / Then
    assertThatThrownBy(() -> angebot.statusZurueck(JETZT)).isInstanceOf(StatusGrenzeErreicht.class);
  }

  @Test
  void positionen_thenAreACopyAndNotTheHandedInList() {
    // Given — der Record ist unveraenderlich, auch wenn der Aufrufer seine Liste behaelt.
    final List<Angebotsposition> uebergeben = new ArrayList<>(List.of(KONZEPTION));
    final Angebot angebot = angebot(Angebotsstatus.ANGELEGT, uebergeben);

    // When
    uebergeben.clear();

    // Then
    assertThat(angebot.positionen()).containsExactly(KONZEPTION);
  }

  @Test
  void konstruktor_givenNoTitle_thenAcceptedAsAnOfferFromBeforeTheTitle() {
    // Given — #314, Kriterium 4: ein bestehendes Angebot hat keinen Titel und bleibt gueltig.

    // When / Then
    assertThat(mitTitel(null).titel()).isNull();
  }

  @Test
  void konstruktor_givenWhitespaceAroundTheTitle_thenStripsIt() {
    // When / Then — E1: Leerraum am Rand gehoert nicht zum Titel.
    assertThat(mitTitel("  Website-Relaunch \t").titel()).isEqualTo("Website-Relaunch");
  }

  @Test
  void konstruktor_givenATitleOfOnlyWhitespace_thenRejected() {
    // When / Then — #314, Kriterium 2: ein Titel nur aus Leerzeichen zaehlt als fehlend.
    assertThatThrownBy(() -> mitTitel("   "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Titel");
  }

  @Test
  void konstruktor_givenATitleOf201Characters_thenRejected() {
    // When / Then — #314, Kriterium 1: hoechstens 200 Zeichen.
    assertThatThrownBy(() -> mitTitel("x".repeat(201)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("200");
  }

  @Test
  void konstruktor_givenATitleOf200Characters_thenAccepted() {
    // Given — die Grenze selbst geht durch.
    final String titel = "x".repeat(200);

    // When / Then
    assertThat(mitTitel(titel).titel()).isEqualTo(titel);
  }

  @Test
  void konstruktor_givenATitleOf200CharactersAfterStripping_thenAccepted() {
    // Given — gezaehlt wird nach dem Abschneiden des Leerraums.
    final String titel = "x".repeat(200);

    // When / Then
    assertThat(mitTitel(" " + titel + " ").titel()).isEqualTo(titel);
  }

  @Test
  void umgestellt_thenKeepsTheTitle() {
    // When
    final Angebot umgestellt = angebot(Angebotsstatus.ABGEGEBEN).umgestellt(true, JETZT);

    // Then
    assertThat(umgestellt.titel()).isEqualTo("Website-Relaunch");
  }

  @Test
  void statusWeiter_thenKeepsTheTitle() {
    // When
    final Angebot weiter = angebot(Angebotsstatus.ABGEGEBEN).statusWeiter(JETZT);

    // Then
    assertThat(weiter.titel()).isEqualTo("Website-Relaunch");
  }

  @Test
  void geaendert_givenANewTitle_thenCarriesIt() {
    // Given — Issue #317: der Aenderungsweg schreibt den Titel mit.

    // When
    final Angebot geaendert =
        angebot(Angebotsstatus.ANGELEGT)
            .geaendert(ANGEBOTSDATUM, null, 9L, "Wartung", "Betreuung", List.of(PAUSCHALE), JETZT);

    // Then
    assertThat(geaendert.titel()).isEqualTo("Wartung");
  }

  @Test
  void geaendert_givenAnOfferWithoutTitle_thenGetsTheNewTitle() {
    // When — #314, Kriterium 4: ein Angebot von vor dem Titel bekommt ihn beim Aendern.
    final Angebot geaendert =
        mitTitel(null)
            .geaendert(ANGEBOTSDATUM, null, 9L, "Wartung", "Betreuung", List.of(PAUSCHALE), JETZT);

    // Then
    assertThat(geaendert.titel()).isEqualTo("Wartung");
  }

  @Test
  void geaendert_givenATitleWithSurroundingBlanks_thenStripsIt() {
    // When — getrimmt und geprueft wird im Konstruktor (E1).
    final Angebot geaendert =
        angebot(Angebotsstatus.ANGELEGT)
            .geaendert(ANGEBOTSDATUM, null, 9L, "  Wartung  ", null, List.of(), JETZT);

    // Then
    assertThat(geaendert.titel()).isEqualTo("Wartung");
  }

  @Test
  void geaendert_givenABlankTitle_thenRejected() {
    // When / Then — der Konstruktor weist den leeren Titel auch auf dem Aenderungsweg ab (E1).
    assertThatThrownBy(
            () ->
                angebot(Angebotsstatus.ANGELEGT)
                    .geaendert(ANGEBOTSDATUM, null, 9L, "   ", null, List.of(), JETZT))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      names = {"ANGELEGT", "ABGEGEBEN", "BESTELLT"})
  void storniert_givenAStatusBeforeTheWorkIsDone_thenFlagSetStatusKeptAndReasonStripped(
      final Angebotsstatus status) {
    // Given — #330, Kriterium 1 und 5; E1: der Status behaelt den Wert, aus dem storniert wurde.
    final Angebot angebot = angebot(status);

    // When
    final Angebot storniert = angebot.storniert("  vom Kunden abgelehnt \n", JETZT);

    // Then
    assertThat(storniert)
        .satisfies(
            a -> assertThat(a.storniert()).isTrue(),
            a -> assertThat(a.stornoGrund()).isEqualTo("vom Kunden abgelehnt"),
            a -> assertThat(a.status()).isEqualTo(status),
            a -> assertThat(a.intern()).isFalse(),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT),
            a -> assertThat(a.createdAt()).isEqualTo(ANGELEGT),
            a -> assertThat(a.id()).isEqualTo(7L),
            a -> assertThat(a.firmaId()).isEqualTo(3L),
            a -> assertThat(a.ansprechpartnerId()).isEqualTo(8L),
            a -> assertThat(a.angebotDatum()).isEqualTo(ANGEBOTSDATUM),
            a -> assertThat(a.titel()).isEqualTo("Website-Relaunch"),
            a -> assertThat(a.beschreibung()).isEqualTo("Neugestaltung der Website"),
            a -> assertThat(a.positionen()).containsExactly(KONZEPTION));
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      names = {"ANGELEGT", "ABGEGEBEN", "BESTELLT"})
  void laesstSichStornieren_givenAStatusBeforeTheWorkIsDone_thenTrue(final Angebotsstatus status) {
    // When / Then — Issue #334: dieselbe Statusmenge, die der Konstruktor zulaesst (E3).
    assertThat(angebot(status).laesstSichStornieren()).isTrue();
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      names = {"ERLEDIGT", "ABGERECHNET", "LAEUFT", "ABGESCHLOSSEN"})
  void laesstSichStornieren_givenAStatusAfterTheWorkOrOfInternalWork_thenFalse(
      final Angebotsstatus status) {
    // When / Then
    assertThat(angebot(status).laesstSichStornieren()).isFalse();
  }

  @Test
  void laesstSichStornieren_givenAnAlreadyStornoedOffer_thenFalse() {
    // When / Then — E17: ein zweites Storno ist kein Uebergang.
    assertThat(mitStorno(Angebotsstatus.BESTELLT, true, null).laesstSichStornieren()).isFalse();
  }

  @Test
  void storniert_givenNoReason_thenStornoWithoutReason() {
    // When — E4: der Grund ist freiwillig, null heisst „ohne Grund".
    final Angebot storniert = angebot(Angebotsstatus.ABGEGEBEN).storniert(null, JETZT);

    // Then
    assertThat(storniert.storniert()).isTrue();
    assertThat(storniert.stornoGrund()).isNull();
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      names = {"ANGELEGT", "ABGEGEBEN", "BESTELLT"})
  void stornoZurueckgenommen_thenFlagClearedReasonGoneAndStatusKept(final Angebotsstatus status) {
    // Given — #330, Kriterium 9: zurueck in genau den Zustand von vorher, ohne Grund.
    final Angebot storniert = mitStorno(status, true, "Auftrag zurueckgezogen");

    // When
    final Angebot zurueck = storniert.stornoZurueckgenommen(JETZT);

    // Then
    assertThat(zurueck)
        .satisfies(
            a -> assertThat(a.storniert()).isFalse(),
            a -> assertThat(a.stornoGrund()).isNull(),
            a -> assertThat(a.status()).isEqualTo(status),
            a -> assertThat(a.updatedAt()).isEqualTo(JETZT),
            a -> assertThat(a.createdAt()).isEqualTo(ANGELEGT),
            a -> assertThat(a.id()).isEqualTo(7L),
            a -> assertThat(a.titel()).isEqualTo("Website-Relaunch"),
            a -> assertThat(a.positionen()).containsExactly(KONZEPTION));
  }

  @Test
  void konstruktor_givenAReasonWithoutStorno_thenRejected() {
    // When / Then — ein Grund steht nur an einem stornierten Angebot.
    assertThatThrownBy(() -> mitStorno(Angebotsstatus.ABGEGEBEN, false, "vom Kunden abgelehnt"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Grund");
  }

  @ParameterizedTest
  @EnumSource(
      value = Angebotsstatus.class,
      names = {"ERLEDIGT", "ABGERECHNET", "LAEUFT", "ABGESCHLOSSEN"})
  void konstruktor_givenAStornoInAStatusAfterTheWorkOrOfInternalWork_thenRejected(
      final Angebotsstatus status) {
    // When / Then — E3: storniert wird nur aus „angelegt", „abgegeben" und „bestellt"; die
    // internen Status fallen ueber dieselbe Menge heraus.
    assertThatThrownBy(() -> mitStorno(status, true, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(status.name());
  }

  @Test
  void konstruktor_givenWhitespaceAroundTheReason_thenStripsIt() {
    // When / Then — E4: Leerraum am Rand gehoert nicht zum Grund.
    assertThat(
            mitStorno(Angebotsstatus.BESTELLT, true, "\t Auftrag zurueckgezogen  ").stornoGrund())
        .isEqualTo("Auftrag zurueckgezogen");
  }

  @Test
  void konstruktor_givenNoReason_thenAccepted() {
    // When / Then — null bleibt erlaubt, auch am stornierten Angebot.
    assertThat(mitStorno(Angebotsstatus.BESTELLT, true, null).stornoGrund()).isNull();
  }

  @Test
  void konstruktor_givenAReasonOfOnlyWhitespace_thenRejected() {
    // When / Then — E4: dieselbe Zusage wie der CHECK angebot_storno_grund_text.
    assertThatThrownBy(() -> mitStorno(Angebotsstatus.BESTELLT, true, " \n "))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("2000");
  }

  @Test
  void konstruktor_givenAReasonOf2001Characters_thenRejected() {
    // When / Then — E4: hoechstens 2000 Zeichen, wie der Kommentar am Angebot.
    assertThatThrownBy(() -> mitStorno(Angebotsstatus.BESTELLT, true, "x".repeat(2001)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("2000");
  }

  @Test
  void konstruktor_givenAReasonOf2000CharactersAfterStripping_thenAccepted() {
    // Given — die Grenze selbst geht durch, gezaehlt nach dem Abschneiden des Leerraums.
    final String grund = "x".repeat(2000);

    // When / Then
    assertThat(mitStorno(Angebotsstatus.BESTELLT, true, " " + grund + " ").stornoGrund())
        .isEqualTo(grund);
  }

  @Test
  void statusWeiter_givenAStornoedOffer_thenRejected() {
    // Given — E2: die Statuskette steht still, solange das Angebot storniert ist.
    final Angebot angebot = mitStorno(Angebotsstatus.ABGEGEBEN, true, null);

    // When / Then
    assertThatThrownBy(() -> angebot.statusWeiter(JETZT)).isInstanceOf(AngebotStorniert.class);
  }

  @Test
  void statusZurueck_givenAStornoedOffer_thenRejected() {
    // Given
    final Angebot angebot = mitStorno(Angebotsstatus.ABGEGEBEN, true, null);

    // When / Then
    assertThatThrownBy(() -> angebot.statusZurueck(JETZT)).isInstanceOf(AngebotStorniert.class);
  }

  @Test
  void abgerechnet_givenAStornoedOffer_thenRejected() {
    // Given — E2: auch der stille Sprung beim Stellen der letzten Rechnung bleibt aus.
    final Angebot angebot = mitStorno(Angebotsstatus.BESTELLT, true, "Auftrag zurueckgezogen");

    // When / Then
    assertThatThrownBy(() -> angebot.abgerechnet(JETZT)).isInstanceOf(AngebotStorniert.class);
  }

  @Test
  void angebotStorniert_thenCarriesTheSentenceOfTheInterface() {
    // When / Then — E16: der Satz, den der Anwender liest.
    assertThat(AngebotStorniert.MELDUNG)
        .isEqualTo("Am stornierten Angebot ändert sich nichts; nimm zuerst das Storno zurück.");
  }

  @Test
  void geaendert_givenAStornoedOffer_thenKeepsStornoAndReason() {
    // Given — die Sperre aus #330, Kriterium 10, steht im Anwendungsfall; das Fachobjekt traegt
    // das Storno nur weiter.
    final Angebot angebot = mitStorno(Angebotsstatus.BESTELLT, true, "Auftrag zurueckgezogen");

    // When
    final Angebot geaendert =
        angebot.geaendert(ANGEBOTSDATUM, null, 9L, "Wartung", null, List.of(), JETZT);

    // Then
    assertThat(geaendert.storniert()).isTrue();
    assertThat(geaendert.stornoGrund()).isEqualTo("Auftrag zurueckgezogen");
  }

  /*
   * Das Angebot aus angebot(status) mit Angebotsnummer und „Gueltig bis" — ueber den vollen
   * Konstruktor, den der Bestand beim Lesen nimmt (Plan #578, E2).
   */
  private static Angebot mitDokumentangaben(
      final Angebotsstatus status,
      final @Nullable String angebotsnummer,
      final @Nullable LocalDate gueltigBis) {
    final Angebot angebot = aufStand(status);
    return new Angebot(
        angebot.id(),
        angebot.firmaId(),
        angebot.ansprechpartnerId(),
        angebot.intern(),
        angebot.status(),
        angebot.storniert(),
        angebot.stornoGrund(),
        angebot.angebotDatum(),
        angebotsnummer,
        gueltigBis,
        angebot.titel(),
        angebot.beschreibung(),
        angebot.positionen(),
        angebot.createdAt(),
        angebot.updatedAt(),
        angebot.version(),
        angebot.geaendertVon());
  }

  @Test
  void konstruktor_givenGueltigBisVorDemAngebotsdatum_thenIllegalArgumentException() {
    // When / Then — Plan #578, E16: Das Fachobjekt haelt die Regel selbst, damit kein Weg an ihr
    // vorbeifuehrt; die Datenbank haelt sie als CHECK angebot_gueltig_bis.
    assertThatThrownBy(
            () -> mitDokumentangaben(Angebotsstatus.ANGELEGT, null, ANGEBOTSDATUM.minusDays(1)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("2026-09-19")
        .hasMessageContaining("2026-09-20");
  }

  @Test
  void konstruktor_givenGueltigBisAmAngebotsdatum_thenAllowed() {
    // When — derselbe Tag liegt nicht vor dem Angebotsdatum (#504, Kriterium 9).
    final Angebot angebot = mitDokumentangaben(Angebotsstatus.ANGELEGT, null, ANGEBOTSDATUM);

    // Then
    assertThat(angebot.gueltigBis()).isEqualTo(ANGEBOTSDATUM);
  }

  @Test
  void konstruktor_givenGueltigBisNachDemAngebotsdatumUndEineNummer_thenKeepsBoth() {
    // When
    final Angebot angebot =
        mitDokumentangaben(Angebotsstatus.ABGEGEBEN, "AN-2026-0001", ANGEBOTSDATUM.plusDays(30));

    // Then
    assertThat(angebot.angebotsnummer()).isEqualTo("AN-2026-0001");
    assertThat(angebot.gueltigBis()).isEqualTo(LocalDate.of(2026, 10, 20));
  }

  @Test
  void konstruktorInBisherigerForm_thenHasNeitherNummerNorGueltigBis() {
    // When — E2: Der Konstruktor in bisheriger Form bleibt fuer seine Aufrufer.
    final Angebot angebot = angebot(Angebotsstatus.ANGELEGT);

    // Then
    assertThat(angebot.angebotsnummer()).isNull();
    assertThat(angebot.gueltigBis()).isNull();
  }

  @Test
  void geaendert_thenTakesGueltigBisAndKeepsTheNummer() {
    // Given — ein Angebot mit Nummer und „Gueltig bis"
    final Angebot angebot =
        mitDokumentangaben(Angebotsstatus.ANGELEGT, "AN-2026-0001", ANGEBOTSDATUM.plusDays(10));

    // When — das Datum wird geaendert und „Gueltig bis" auf einen anderen Tag gelegt
    final LocalDate neuesDatum = ANGEBOTSDATUM.plusDays(2);
    final Angebot geaendert =
        angebot.geaendert(
            neuesDatum, neuesDatum.plusDays(14), 8L, "Wartung", null, List.of(), JETZT);

    // Then — die Nummer schreibt der Aenderungsweg nicht (E3)
    assertThat(geaendert.gueltigBis()).isEqualTo(LocalDate.of(2026, 10, 6));
    assertThat(geaendert.angebotsnummer()).isEqualTo("AN-2026-0001");
  }

  @Test
  void geaendert_givenNoGueltigBis_thenClearsIt() {
    // Given
    final Angebot angebot =
        mitDokumentangaben(Angebotsstatus.ANGELEGT, null, ANGEBOTSDATUM.plusDays(10));

    // When — #504, Kriterium 9: das Datum laesst sich wieder leeren
    final Angebot geaendert =
        angebot.geaendert(ANGEBOTSDATUM, null, 8L, "Wartung", null, List.of(), JETZT);

    // Then
    assertThat(geaendert.gueltigBis()).isNull();
  }

  @Test
  void geaendert_givenANewAngebotsdatumAfterGueltigBis_thenIllegalArgumentException() {
    // Given — E16: Die Regel gilt auch, wenn nur das Angebotsdatum geaendert wird.
    final LocalDate gueltigBis = ANGEBOTSDATUM.plusDays(1);
    final Angebot angebot = mitDokumentangaben(Angebotsstatus.ANGELEGT, null, gueltigBis);

    // When / Then
    assertThatThrownBy(
            () ->
                angebot.geaendert(
                    gueltigBis.plusDays(1), gueltigBis, 8L, "Wartung", null, List.of(), JETZT))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void jederUebergangOhneAenderung_thenKeepsNummerAndGueltigBis() {
    // Given — Status, Art, Storno und Urheber lassen beide Angaben unberuehrt (Plan #578, E2).
    final Angebot angebot =
        mitDokumentangaben(Angebotsstatus.ABGEGEBEN, "AN-2026-0007", ANGEBOTSDATUM.plusDays(30));

    // When
    final List<Angebot> uebergaenge =
        List.of(
            angebot.statusWeiter(JETZT),
            angebot.statusZurueck(JETZT),
            angebot.abgerechnet(JETZT),
            angebot.abgerechnet(JETZT).wiederOffen(JETZT),
            angebot.umgestellt(true, JETZT),
            angebot.storniert("Kunde abgesprungen", JETZT),
            angebot.storniert(null, JETZT).stornoZurueckgenommen(JETZT),
            angebot.durch(31L));

    // Then
    assertThat(uebergaenge)
        .allSatisfy(
            uebergang -> {
              assertThat(uebergang.angebotsnummer()).isEqualTo("AN-2026-0007");
              assertThat(uebergang.gueltigBis()).isEqualTo(LocalDate.of(2026, 10, 20));
            });
  }
}
