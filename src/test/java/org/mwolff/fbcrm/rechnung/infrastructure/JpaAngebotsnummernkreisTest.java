package org.mwolff.fbcrm.rechnung.infrastructure;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.Table;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Der Zaehler-Adapter der Angebotsnummer gegen einen gemockten {@link EntityManager} (Plan #578,
 * E5).
 *
 * <p>Geprueft wird, welche nativen Anweisungen der Adapter in welcher Reihenfolge gibt und welche
 * Zahl er daraus herausgibt. Dass die Sperre wirklich sperrt, zeigt {@code AngebotseinstellungenIT}
 * gegen PostgreSQL. Dazu die Zusage, dass es fuer {@code angebot_nummernkreis} keine Entity gibt.
 */
@ExtendWith(MockitoExtension.class)
class JpaAngebotsnummernkreisTest {

  private static final int ZAEHLERJAHR = 2026;

  @Mock private EntityManager entityManager;
  @Mock private Query anlegen;
  @Mock private Query sperren;
  @Mock private Query fortschreiben;
  @Mock private Query lesen;
  @Mock private Query setzen;

  private JpaAngebotsnummernkreis nummernkreis;

  @BeforeEach
  void baueDenAdapter() {
    nummernkreis = new JpaAngebotsnummernkreis(entityManager);
  }

  /** Jede Anweisung bekommt ihr eigenes Query-Double, erkannt am Text. */
  private void richteAnweisungenEin() {
    when(entityManager.createNativeQuery(anyString()))
        .thenAnswer(
            aufruf -> {
              final String sql = aufruf.getArgument(0);
              if (sql.contains("DO NOTHING")) {
                return anlegen;
              }
              if (sql.contains("FOR UPDATE")) {
                return sperren;
              }
              if (sql.startsWith("UPDATE")) {
                return fortschreiben;
              }
              if (sql.contains("DO UPDATE")) {
                return setzen;
              }
              return lesen;
            });
    Mockito.lenient().when(anlegen.setParameter("jahr", ZAEHLERJAHR)).thenReturn(anlegen);
    Mockito.lenient().when(sperren.setParameter("jahr", ZAEHLERJAHR)).thenReturn(sperren);
    Mockito.lenient()
        .when(fortschreiben.setParameter(anyString(), Mockito.any()))
        .thenReturn(fortschreiben);
    Mockito.lenient().when(lesen.setParameter("jahr", ZAEHLERJAHR)).thenReturn(lesen);
    Mockito.lenient().when(setzen.setParameter(anyString(), Mockito.any())).thenReturn(setzen);
  }

  @Test
  void lies_givenAStoredJahr_thenAnswersWithItsStand() {
    // Given
    richteAnweisungenEin();
    when(lesen.getResultList()).thenReturn(List.of(Integer.valueOf(7)));

    // When / Then
    assertThat(nummernkreis.lies(ZAEHLERJAHR)).isEqualTo(7);
  }

  @Test
  void lies_givenAJahrWithoutARow_thenAnswersWithOne() {
    // Given — #504, Kriterium 16: ohne Zeile steht der Kreis vor seiner ersten Nummer.
    richteAnweisungenEin();
    when(lesen.getResultList()).thenReturn(List.of());

    // When / Then
    assertThat(nummernkreis.lies(ZAEHLERJAHR)).isEqualTo(1);
  }

  @Test
  void lies_thenReadsTheCounterTableOfTheAngebote() {
    // Given
    richteAnweisungenEin();
    when(lesen.getResultList()).thenReturn(List.of());

    // When
    nummernkreis.lies(ZAEHLERJAHR);

    // Then — der Kreis der Angebote, nicht der der Rechnung (Kriterium 17).
    verify(entityManager)
        .createNativeQuery("SELECT naechste_nummer FROM angebot_nummernkreis WHERE jahr = :jahr");
  }

  @Test
  void setze_thenWritesTheStandOfTheJahr() {
    // Given
    richteAnweisungenEin();

    // When
    nummernkreis.setze(ZAEHLERJAHR, 42);

    // Then
    verify(entityManager)
        .createNativeQuery(
            "INSERT INTO angebot_nummernkreis (jahr, naechste_nummer) VALUES (:jahr, :naechste)"
                + " ON CONFLICT (jahr) DO UPDATE SET naechste_nummer = EXCLUDED.naechste_nummer");
    verify(setzen).setParameter("jahr", ZAEHLERJAHR);
    verify(setzen).setParameter("naechste", 42);
    verify(setzen).executeUpdate();
  }

  @Test
  void ziehe_thenAnswersWithTheStandAndWritesTheNextOne() {
    // Given
    richteAnweisungenEin();
    when(sperren.getSingleResult()).thenReturn(Integer.valueOf(7));

    // When
    final int gezogen = nummernkreis.ziehe(ZAEHLERJAHR);

    // Then — herausgegeben wird der vorgefundene Stand, fortgeschrieben der naechste.
    assertThat(gezogen).isEqualTo(7);
    verify(fortschreiben).setParameter("jahr", ZAEHLERJAHR);
    verify(fortschreiben).setParameter("naechste", 8);
  }

  @Test
  void ziehe_thenCreatesTheRowBeforeLockingItAndWritesExplicitly() {
    // Given — ein FOR UPDATE auf eine fehlende Zeile sperrt nichts.
    richteAnweisungenEin();
    when(sperren.getSingleResult()).thenReturn(Integer.valueOf(1));

    // When
    nummernkreis.ziehe(ZAEHLERJAHR);

    // Then
    final InOrder reihenfolge = Mockito.inOrder(entityManager, anlegen, sperren, fortschreiben);
    reihenfolge
        .verify(entityManager)
        .createNativeQuery(
            "INSERT INTO angebot_nummernkreis (jahr, naechste_nummer) VALUES (:jahr, 1)"
                + " ON CONFLICT (jahr) DO NOTHING");
    reihenfolge.verify(anlegen).executeUpdate();
    reihenfolge
        .verify(entityManager)
        .createNativeQuery(
            "SELECT naechste_nummer FROM angebot_nummernkreis WHERE jahr = :jahr FOR UPDATE");
    reihenfolge.verify(sperren).getSingleResult();
    reihenfolge
        .verify(entityManager)
        .createNativeQuery(
            "UPDATE angebot_nummernkreis SET naechste_nummer = :naechste WHERE jahr = :jahr");
    reihenfolge.verify(fortschreiben).executeUpdate();
  }

  @Test
  void noEntity_thenMapsTheCounterTableOfTheAngebote() {
    // Given — E5: der Adapter arbeitet nur mit nativen Anweisungen.
    final JavaClasses klassen =
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("org.mwolff.fbcrm");

    // When / Then
    noClasses()
        .that()
        .areAnnotatedWith(Entity.class)
        .should()
        .beAnnotatedWith(
            DescribedPredicate.describe(
                "@Table(name = \"angebot_nummernkreis\")",
                annotation ->
                    annotation.getRawType().isEquivalentTo(Table.class)
                        && "angebot_nummernkreis".equals(annotation.as(Table.class).name())))
        .check(klassen);
    assertThat(klassen.contain(JpaAngebotsnummernkreis.class)).isTrue();
  }
}
