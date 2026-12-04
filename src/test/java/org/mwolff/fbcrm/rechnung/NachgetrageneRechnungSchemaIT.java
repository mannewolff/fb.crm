package org.mwolff.fbcrm.rechnung;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.AbstractIntegrationTest;
import org.mwolff.fbcrm.Schutzspalten;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Prueft das Schema der nachgetragenen Rechnung nach {@code V22__rechnung_nachgetragen.sql} gegen
 * eine echte PostgreSQL-Instanz (Plan #259, E1).
 *
 * <p>Gegenstand sind die Zusagen, die allein die Datenbank haelt: die drei CHECKs auf Zustand und
 * Betraege, der Fremdschluessel auf die Firma und die Eindeutigkeit der Nummer ohne Ansehen der
 * Schreibweise. Gearbeitet wird mit {@link JdbcTemplate} und direkten Anweisungen — ein Aggregat
 * gibt es zu dieser Tabelle noch nicht.
 */
class NachgetrageneRechnungSchemaIT extends AbstractIntegrationTest {

  private static final String INSERT =
      "INSERT INTO rechnung_nachgetragen"
          + " (firma_id, nummer, rechnung_datum, netto, brutto, zustand)"
          + " VALUES (?, ?, DATE '2026-03-15', CAST(? AS numeric), CAST(? AS numeric), ?)";

  private static final String GESTELLT = "GESTELLT";

  private final JdbcTemplate jdbc;

  private long firmaId;

  private long kontoId;

  @Autowired
  NachgetrageneRechnungSchemaIT(final JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @BeforeEach
  void leereFachtabellenUndLegeEineFirmaAn() {
    jdbc.execute("TRUNCATE rechnung_nachgetragen, ansprechpartner, firma RESTART IDENTITY CASCADE");
    jdbc.update("INSERT INTO firma (name) VALUES ('Adler AG')");
    firmaId = jdbc.queryForObject("SELECT id FROM firma LIMIT 1", Long.class).longValue();
    leereKonten(jdbc);
    kontoId = Schutzspalten.konto(jdbc);
  }

  private int nachgetragen(
      final String nummer, final String netto, final String brutto, final String zustand) {
    return jdbc.update(INSERT, Long.valueOf(firmaId), nummer, netto, brutto, zustand);
  }

  @Test
  void insert_givenEveryMandatoryField_thenAccepted() {
    // When — die gueltige Zeile geht durch; sonst belegten die Abweisungen nur einen Tippfehler.
    final int betroffen = nachgetragen("RE-1", "1000.00", "1190.00", GESTELLT);

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void zustand_givenBezahltAndAbgeschrieben_thenAccepted() {
    // When — E6: beide Ausgaenge aus #253 gelten auch hier.
    final int bezahlt = nachgetragen("RE-1", "100.00", "119.00", "BEZAHLT");
    final int abgeschrieben = nachgetragen("RE-2", "100.00", "119.00", "ABGESCHRIEBEN");

    // Then
    assertThat(bezahlt).isEqualTo(1);
    assertThat(abgeschrieben).isEqualTo(1);
  }

  @Test
  void zustand_givenEntwurf_thenRejectedByTheDatabase() {
    // When / Then — E6: einen Entwurf gibt es bei der nachgetragenen Rechnung nicht.
    assertThatThrownBy(() -> nachgetragen("RE-1", "100.00", "119.00", "ENTWURF"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_zustand");
  }

  @Test
  void netto_givenANegativeAmount_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> nachgetragen("RE-1", "-0.01", "0.00", GESTELLT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_netto");
  }

  @Test
  void brutto_givenLessThanNetto_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(() -> nachgetragen("RE-1", "100.00", "99.99", GESTELLT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_brutto");
  }

  @Test
  void brutto_givenEqualToNettoAndBothZero_thenAccepted() {
    // When — #254, Kriterium 3: Brutto gleich Netto ist zulaessig, 0,00 die Untergrenze.
    final int betroffen = nachgetragen("RE-1", "0.00", "0.00", GESTELLT);

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void firma_givenAnUnknownFirma_thenRejectedByTheDatabase() {
    // When / Then
    assertThatThrownBy(
            () -> jdbc.update(INSERT, Long.valueOf(4711L), "RE-1", "100.00", "119.00", GESTELLT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_firma_id_fkey");
  }

  @Test
  void nummer_givenTheSameNumberTwice_thenRejectedByTheDatabase() {
    // Given
    nachgetragen("RE-1", "100.00", "119.00", GESTELLT);

    // When / Then
    assertThatThrownBy(() -> nachgetragen("RE-1", "200.00", "238.00", GESTELLT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_nummer_lower_key");
  }

  @Test
  void nummer_givenTheSameNumberInAnotherCase_thenRejectedByTheDatabase() {
    // Given
    nachgetragen("RE-1", "100.00", "119.00", GESTELLT);

    // When / Then — #254, Kriterium 4: „RE-1" und „re-1" sind dieselbe Nummer.
    assertThatThrownBy(() -> nachgetragen("re-1", "200.00", "238.00", GESTELLT))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_nummer_lower_key");
  }

  @Test
  void migration_thenNoFileNameColumnExists() {
    // When — E26: der Dateiname des Originals wird nicht gespeichert.
    final Integer spalten =
        jdbc.queryForObject(
            "SELECT count(*) FROM information_schema.columns WHERE table_schema = 'public'"
                + " AND table_name = 'rechnung_nachgetragen' AND column_name = 'datei_name'",
            Integer.class);

    // Then
    assertThat(spalten).isZero();
  }

  @Test
  void migration_thenTheVersionStartsAtZeroAndTheAuthorReferencesTheAccount() {
    // When — V33 (Plan #415, E1): ein eigener Zaehler und der letzte Urheber.
    final String version = Schutzspalten.spalte(jdbc, "rechnung_nachgetragen", "version");
    final String urheber = Schutzspalten.spalte(jdbc, "rechnung_nachgetragen", "geaendert_von");
    final String verweis = Schutzspalten.verweis(jdbc, "rechnung_nachgetragen", "geaendert_von");

    // Then — ohne ON DELETE wie jeder Fremdschluessel dieses Schemas.
    assertThat(version).isEqualTo("bigint NO 0");
    assertThat(urheber).isEqualTo("bigint YES -");
    assertThat(verweis).isEqualTo("account.id NO ACTION");
  }

  @Test
  void migration_thenTheDeletionMarkIsOptionalAndNamesTheAccount() {
    // When — V34 (Plan #415, E17): Zeitpunkt und Urheber der Loeschung.
    final String zeitpunkt = Schutzspalten.spalte(jdbc, "rechnung_nachgetragen", "geloescht_am");
    final String urheber = Schutzspalten.spalte(jdbc, "rechnung_nachgetragen", "geloescht_von");
    final String verweis = Schutzspalten.verweis(jdbc, "rechnung_nachgetragen", "geloescht_von");

    // Then
    assertThat(zeitpunkt).isEqualTo("timestamp with time zone YES -");
    assertThat(urheber).isEqualTo("bigint YES -");
    assertThat(verweis).isEqualTo("account.id NO ACTION");
  }

  @Test
  void geloeschtVon_givenNoDeletionTime_thenRejectedByTheDatabase() {
    // Given
    nachgetragen("RE-9", "100.00", "119.00", GESTELLT);
    final Long konto = Long.valueOf(kontoId);

    // When / Then — ein Urheber der Loeschung steht nur an einer geloeschten Zeile.
    assertThatThrownBy(
            () -> jdbc.update("UPDATE rechnung_nachgetragen SET geloescht_von = ?", konto))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_geloescht_bindung");
  }

  @Test
  void geloeschtVon_givenADeletionTime_thenAccepted() {
    // Given
    nachgetragen("RE-9", "100.00", "119.00", GESTELLT);

    // When
    final int betroffen =
        jdbc.update(
            "UPDATE rechnung_nachgetragen SET geloescht_am = now(), geloescht_von = ?",
            Long.valueOf(kontoId));

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void nummer_givenTheSameNumberAsADeletedInvoice_thenAccepted() {
    // Given — V35: eine gekennzeichnete Rechnung haelt ihre Nummer nicht mehr fest.
    nachgetragen("RE-9", "100.00", "119.00", GESTELLT);
    jdbc.update("UPDATE rechnung_nachgetragen SET geloescht_am = now()");

    // When — auch in anderer Schreibweise, der Index bleibt einer ueber lower(nummer).
    final int betroffen = nachgetragen("re-9", "100.00", "119.00", GESTELLT);

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void bezahltAm_givenANotPaidRow_thenRejectedByTheDatabase() {
    // Given — Plan #587, E2: ein Zahlungsdatum gibt es nur bei BEZAHLT.
    nachgetragen("RE-9", "100.00", "119.00", GESTELLT);

    // When / Then
    assertThatThrownBy(
            () -> jdbc.update("UPDATE rechnung_nachgetragen SET bezahlt_am = DATE '2026-03-20'"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_bezahlt_am_nur_bezahlt");
  }

  @Test
  void bezahltAm_givenADateBeforeTheInvoiceDate_thenRejectedByTheDatabase() {
    // Given — das Rechnungsdatum ist der 15. Maerz.
    nachgetragen("RE-9", "100.00", "119.00", "BEZAHLT");

    // When / Then
    assertThatThrownBy(
            () -> jdbc.update("UPDATE rechnung_nachgetragen SET bezahlt_am = DATE '2026-03-14'"))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("rechnung_nachgetragen_bezahlt_am_nicht_vor_rechnung");
  }

  @Test
  void bezahltAm_givenTheInvoiceDateOnAPaidRow_thenAccepted() {
    // Given
    nachgetragen("RE-9", "100.00", "119.00", "BEZAHLT");

    // When — der Tag des Rechnungsdatums ist erlaubt (#507, Kriterium 12).
    final int betroffen =
        jdbc.update("UPDATE rechnung_nachgetragen SET bezahlt_am = DATE '2026-03-15'");

    // Then
    assertThat(betroffen).isEqualTo(1);
  }

  @Test
  void bezahltAm_givenNullOnAPaidRow_thenAccepted() {
    // When — bezahlte Altbestaende bleiben ohne Datum (#507, Kriterium 15).
    nachgetragen("RE-9", "100.00", "119.00", "BEZAHLT");

    // Then
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM rechnung_nachgetragen"
                    + " WHERE zustand = 'BEZAHLT' AND bezahlt_am IS NULL",
                Integer.class))
        .isEqualTo(1);
  }
}
