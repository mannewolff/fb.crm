package org.mwolff.fbcrm.firma.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Der Eintrag im Verlauf der Firma als Fachobjekt (Plan #527).
 *
 * <p>Gegenstand sind die drei Schritte, die er traegt — {@code geaendert}, {@code durch} und {@code
 * geloescht} — und was sie stehen lassen. Was er <b>nicht</b> tut, steht hier ebenso: Er bereinigt
 * den Text nicht, das ist Sache des Anwendungsfalls (E14).
 */
class VerlaufseintragTest {

  private static final Instant ANGELEGT = Instant.parse("2026-11-20T08:00:00Z");
  private static final Instant GEAENDERT = Instant.parse("2026-11-21T14:05:00Z");
  private static final Instant SPAETER = Instant.parse("2026-11-22T09:15:00Z");
  private static final long FIRMA = 11L;
  private static final long VERFASSER = 3L;
  private static final long BEN = 4L;
  private static final Long PARTNER = 21L;
  private static final Long ANDERER_PARTNER = 22L;
  private static final String TEXT = "Telefonat: Kunde ruft zurueck.";

  private static Verlaufseintrag eintrag() {
    return new Verlaufseintrag(
        7L, FIRMA, VERFASSER, PARTNER, TEXT, ANGELEGT, GEAENDERT, 2L, VERFASSER, null, null);
  }

  @Test
  void neu_thenStartsAtVersionZeroWithoutUrheberAndNotDeleted() {
    // Given — E5: ein neuer Eintrag hat noch keinen Stand und kein Kennzeichen.
    final Verlaufseintrag frisch =
        new Verlaufseintrag(null, FIRMA, VERFASSER, null, TEXT, ANGELEGT, ANGELEGT);

    // When / Then
    assertThat(frisch)
        .isEqualTo(
            new Verlaufseintrag(
                null, FIRMA, VERFASSER, null, TEXT, ANGELEGT, ANGELEGT, 0L, null, null, null));
  }

  @Test
  void neu_givenAnAnsprechpartner_thenCarriesIt() {
    // When
    final Verlaufseintrag frisch =
        new Verlaufseintrag(null, FIRMA, VERFASSER, PARTNER, TEXT, ANGELEGT, ANGELEGT);

    // Then
    assertThat(frisch.ansprechpartnerId()).isEqualTo(PARTNER);
  }

  @Test
  void geaendert_thenCarriesTheNewTextTheNewAnsprechpartnerAndTheNewChangeTime() {
    // When
    final Verlaufseintrag geaendert =
        eintrag().geaendert("Kunde hat zugesagt.", ANDERER_PARTNER, SPAETER);

    // Then — Verfasser, Firma und Zeitpunkt der Anlage bleiben (Kriterium 7 der Quelle).
    assertThat(geaendert)
        .isEqualTo(
            new Verlaufseintrag(
                7L,
                FIRMA,
                VERFASSER,
                ANDERER_PARTNER,
                "Kunde hat zugesagt.",
                ANGELEGT,
                SPAETER,
                2L,
                VERFASSER,
                null,
                null));
  }

  @Test
  void geaendert_givenNoAnsprechpartner_thenRemovesIt() {
    // When — Kriterium 7: der genannte Ansprechpartner laesst sich auch entfernen.
    final Verlaufseintrag geaendert = eintrag().geaendert(TEXT, null, SPAETER);

    // Then
    assertThat(geaendert.ansprechpartnerId()).isNull();
  }

  @Test
  void geaendert_thenReturnsANewInstanceAndLeavesTheOriginalStanding() {
    // Given
    final Verlaufseintrag ausgangspunkt = eintrag();

    // When
    ausgangspunkt.geaendert("Kunde hat zugesagt.", null, SPAETER);

    // Then
    assertThat(ausgangspunkt).isEqualTo(eintrag());
  }

  @Test
  void geaendert_givenTextWithSurroundingWhitespace_thenKeepsItAsHandedIn() {
    // When — bereinigt wird im Anwendungsfall, nicht hier (E14).
    final Verlaufseintrag geaendert = eintrag().geaendert("  noch offen  ", PARTNER, SPAETER);

    // Then
    assertThat(geaendert.text()).isEqualTo("  noch offen  ");
  }

  @Test
  void durch_thenSetsTheUrheberAndKeepsEverythingElse() {
    // When — E5: wer aendert, steht danach als Urheber am Eintrag; die Version zaehlt der Bestand.
    final Verlaufseintrag geaendert = eintrag().durch(BEN);

    // Then
    assertThat(geaendert)
        .isEqualTo(
            new Verlaufseintrag(
                7L, FIRMA, VERFASSER, PARTNER, TEXT, ANGELEGT, GEAENDERT, 2L, BEN, null, null));
  }

  @Test
  void geloescht_thenCarriesTheKennzeichenAndKeepsTheRest() {
    // Given — E4: geloescht wird mit Kennzeichen, die Zeile bleibt.
    final Verlaufseintrag ausgangspunkt = eintrag();

    // When
    final Verlaufseintrag geloescht = ausgangspunkt.geloescht(BEN, SPAETER);

    // Then
    assertThat(geloescht)
        .isEqualTo(
            new Verlaufseintrag(
                7L, FIRMA, VERFASSER, PARTNER, TEXT, ANGELEGT, GEAENDERT, 2L, VERFASSER, SPAETER,
                BEN));
    assertThat(ausgangspunkt.geloeschtAm()).isNull();
  }

  @Test
  void requireId_givenASavedEntry_thenItsId() {
    // When / Then — der Eintrag ist ein Identifiable wie der Kommentar am Angebot.
    assertThat(eintrag().requireId()).isEqualTo(7L);
  }
}
