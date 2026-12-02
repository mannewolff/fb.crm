package org.mwolff.fbcrm;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.security.MessageDigest;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.mwolff.fbcrm.angebot.application.VerbotenerKontozugriff;
import org.mwolff.fbcrm.angebot.application.VerbotenerZeitzugriff;
import org.mwolff.fbcrm.angebot.web.AngebotAnlagenController;
import org.mwolff.fbcrm.auth.web.MitarbeitendeController;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.firma.application.VerbotenerVerlaufKontozugriff;
import org.mwolff.fbcrm.firma.web.VerbotenerSchreibweg;
import org.mwolff.fbcrm.wiedervorlage.application.VerbotenerWiedervorlageKontozugriff;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Schichtenregeln nach CLAUDE-java.md §6.1.
 *
 * <p>Bewusst als regulaere JUnit-Tests gegen einen {@link ClassFileImporter} geschrieben, nicht
 * ueber {@code @AnalyzeClasses}/{@code @ArchTest}: Die ArchUnit-Engine wird von Surefire nicht
 * ausgefuehrt, die Regeln liefen dann als "0 Tests" durch (falsches Gruen).
 */
class ArchitectureTest {

  private static final JavaClasses CLASSES =
      new ClassFileImporter()
          .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
          .importPackages("org.mwolff.fbcrm");

  @Test
  void domainPackages_thenFreeOfSpringAndJpa() {
    noClasses()
        .that()
        .resideInAPackage("..domain..")
        .should()
        .dependOnClassesThat()
        .resideInAnyPackage(
            "org.springframework..", "jakarta.persistence..", "jakarta.transaction..")
        .because("das Domaenenmodell ist framework-frei (CLAUDE-java.md §6.1)")
        .allowEmptyShould(true)
        .check(CLASSES);
  }

  @Test
  void webPackages_thenDoNotReachIntoInfrastructure() {
    noClasses()
        .that()
        .resideInAPackage("..web..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("..infrastructure..")
        .because("Controller delegieren an die Application-Schicht, nicht an Adapter")
        .allowEmptyShould(true)
        .check(CLASSES);
  }

  @Test
  void sessionTokenCodec_thenComparesSignaturesWithMessageDigest() {
    classes()
        .that()
        .haveSimpleName("SessionTokenCodec")
        .should()
        .callMethod(MessageDigest.class, "isEqual", byte[].class, byte[].class)
        .because("der Signaturvergleich laeuft ohne frueh abbrechenden Vergleich")
        .check(CLASSES);
  }

  @Test
  void authInfrastructure_thenNeverComparesByteArraysWithArraysEquals() {
    noClasses()
        .that()
        .resideInAPackage("..auth.infrastructure..")
        .should()
        .callMethod(Arrays.class, "equals", byte[].class, byte[].class)
        .because(
            "Arrays.equals bricht beim ersten abweichenden Byte ab und verraet damit ueber die"
                + " Laufzeit, wie weit eine geratene Signatur stimmte (CLAUDE-security.md)")
        .allowEmptyShould(true)
        .check(CLASSES);
  }

  @Test
  void angebotModule_thenDoesNotReachIntoRechnung() {
    noClasses()
        .that()
        .resideInAPackage("org.mwolff.fbcrm.angebot..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("org.mwolff.fbcrm.rechnung..")
        .because(
            "das Angebot kennt seine Rechnungen nur ueber den Port Positionsverwendung; die"
                + " Richtung der Abhaengigkeit ist rechnung -> angebot (Plan #169, E1, E12)")
        .allowEmptyShould(true)
        .check(CLASSES);
  }

  @Test
  void angebotModule_thenDoesNotReachIntoArbeitszeit() {
    angebotOhneArbeitszeit().check(CLASSES);
  }

  /**
   * Dass die Regel ueberhaupt greift (Issue #228).
   *
   * <p>Gelaufen gegen eine Klassenmenge, die den Verstoss <b>enthaelt</b>: {@code
   * VerbotenerZeitzugriff} liegt im Testbaum, haengt an {@code arbeitszeit} und ist genau das, was
   * die Regel finden soll. Ohne diesen Lauf saehe eine Regel, die nichts finden <em>kann</em>, aus
   * wie eine, die nichts findet — {@code allowEmptyShould(true)} laesst beide gruen durch.
   */
  @Test
  void angebotModule_givenAClassThatReachesIntoArbeitszeit_thenTheRuleFails() {
    final JavaClasses mitVerstoss =
        new ClassFileImporter().importClasses(VerbotenerZeitzugriff.class);

    assertThatThrownBy(() -> angebotOhneArbeitszeit().check(mitVerstoss))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(VerbotenerZeitzugriff.class.getName())
        .hasMessageContaining("arbeitszeit -> angebot")
        .hasMessageContaining("Zeitbindung");
  }

  /*
   * Die Regel als eigene Methode und nicht zweimal geschrieben: Sie laeuft gegen zwei
   * Klassenmengen — den Produktionscode und den Verstoss —, und zwei Abschriften liefen beim
   * ersten Nachziehen des Textes auseinander.
   */
  private static ArchRule angebotOhneArbeitszeit() {
    return noClasses()
        .that()
        .resideInAPackage("org.mwolff.fbcrm.angebot..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("org.mwolff.fbcrm.arbeitszeit..")
        .because(
            "das Angebot erfaehrt die erfasste Arbeitszeit nur ueber den Port Zeitbindung; die"
                + " Richtung der Abhaengigkeit ist arbeitszeit -> angebot (Plan #218, E6)")
        .allowEmptyShould(true);
  }

  @Test
  void angebotModule_thenReachesAuthOnlyThroughItsDomain() {
    nurUeberDieDomaeneVonAuth("angebot").check(CLASSES);
  }

  /**
   * Dass die Regel ueberhaupt greift (Issue #420), nach dem Muster der Gegenprobe zu {@code
   * arbeitszeit}: {@code VerbotenerKontozugriff} liegt im Testbaum und haengt an {@code
   * auth.application} — genau das, was die Regel finden soll.
   */
  @Test
  void angebotModule_givenAClassThatReachesPastTheDomainOfAuth_thenTheRuleFails() {
    final JavaClasses mitVerstoss =
        new ClassFileImporter().importClasses(VerbotenerKontozugriff.class);

    assertThatThrownBy(() -> nurUeberDieDomaeneVonAuth("angebot").check(mitVerstoss))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(VerbotenerKontozugriff.class.getName())
        .hasMessageContaining("GetCurrentAccountUseCase")
        .hasMessageContaining("auth.domain");
  }

  /** Der Verlauf an der Firma liest die Namen der Verfasser wie das Angebot (Plan #527, E1). */
  @Test
  void firmaModule_thenReachesAuthOnlyThroughItsDomain() {
    nurUeberDieDomaeneVonAuth("firma").check(CLASSES);
  }

  /**
   * Die eigene Gegenprobe fuer {@code firma} (Plan #527, Einarbeitung, Runde 1, Fund 10): Die Regel
   * laeuft mit {@code allowEmptyShould(true)}, und ein Tippfehler im Paketnamen bliebe gegen den
   * Produktionscode gruen. {@code VerbotenerVerlaufKontozugriff} liegt im Testbaum in {@code
   * firma.application} und haengt an {@code auth.application}.
   */
  @Test
  void firmaModule_givenAClassThatReachesPastTheDomainOfAuth_thenTheRuleFails() {
    final JavaClasses mitVerstoss =
        new ClassFileImporter().importClasses(VerbotenerVerlaufKontozugriff.class);

    assertThatThrownBy(() -> nurUeberDieDomaeneVonAuth("firma").check(mitVerstoss))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(VerbotenerVerlaufKontozugriff.class.getName())
        .hasMessageContaining("GetCurrentAccountUseCase")
        .hasMessageContaining("firma -> auth.domain");
  }

  /**
   * Die Wiedervorlage liest den Namen der Person, die zuletzt gespeichert hat, wie der Verlauf
   * (Plan #568, E1, E10).
   */
  @Test
  void wiedervorlageModule_thenReachesAuthOnlyThroughItsDomain() {
    nurUeberDieDomaeneVonAuth("wiedervorlage").check(CLASSES);
  }

  /**
   * Die eigene Gegenprobe fuer {@code wiedervorlage} (Plan #568, E1): Die Regel laeuft mit {@code
   * allowEmptyShould(true)}, und ein Tippfehler im Paketnamen bliebe gegen den Produktionscode
   * gruen. {@code VerbotenerWiedervorlageKontozugriff} liegt im Testbaum in {@code
   * wiedervorlage.application} und haengt an {@code auth.application}.
   */
  @Test
  void wiedervorlageModule_givenAClassThatReachesPastTheDomainOfAuth_thenTheRuleFails() {
    final JavaClasses mitVerstoss =
        new ClassFileImporter().importClasses(VerbotenerWiedervorlageKontozugriff.class);

    assertThatThrownBy(() -> nurUeberDieDomaeneVonAuth("wiedervorlage").check(mitVerstoss))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(VerbotenerWiedervorlageKontozugriff.class.getName())
        .hasMessageContaining("GetCurrentAccountUseCase")
        .hasMessageContaining("wiedervorlage -> auth.domain");
  }

  /*
   * Eine Methode fuer alle Laeufe, aus demselben Grund wie bei angebotOhneArbeitszeit: zwei
   * Abschriften liefen beim ersten Nachziehen des Textes auseinander. Das Modul ist die Angabe,
   * weil angebot, firma und wiedervorlage dieselbe Grenze zu auth haben (Plan #414, A7; Plan #527,
   * E1; Plan #568, E1).
   */
  private static ArchRule nurUeberDieDomaeneVonAuth(final String modul) {
    return noClasses()
        .that()
        .resideInAPackage("org.mwolff.fbcrm." + modul + "..")
        .should()
        .dependOnClassesThat(
            resideInAPackage("org.mwolff.fbcrm.auth..")
                .and(resideOutsideOfPackage("org.mwolff.fbcrm.auth.domain..")))
        .because(
            modul
                + " liest Konten nur ueber die Ports in auth.domain — etwa die Namen der Verfasser"
                + " ueber AccountRepository; die Richtung der Abhaengigkeit ist "
                + modul
                + " -> auth.domain (Plan #414, A7, E13; Plan #527, E1; Plan #568, E1)")
        .allowEmptyShould(true);
  }

  @Test
  void startseiteModule_thenNothingDependsOnIt() {
    noClasses()
        .that()
        .resideOutsideOfPackage("org.mwolff.fbcrm.startseite..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("org.mwolff.fbcrm.startseite..")
        .because(
            "die Startseite liest aus den Fachmodulen und wird von keinem gelesen; die Richtung"
                + " ist startseite -> angebot, arbeitszeit, rechnung, common (Plan #208, E1)")
        .allowEmptyShould(true)
        .check(CLASSES);
  }

  @Test
  void jahresabschlussModule_thenNothingDependsOnIt() {
    noClasses()
        .that()
        .resideOutsideOfPackage("org.mwolff.fbcrm.jahresabschluss..")
        .should()
        .dependOnClassesThat()
        .resideInAPackage("org.mwolff.fbcrm.jahresabschluss..")
        .because(
            "der Jahresabschluss liest aus den Fachmodulen und wird von keinem gelesen; die"
                + " Richtung ist jahresabschluss -> angebot, arbeitszeit, rechnung, common"
                + " (Plan #288, E20)")
        .allowEmptyShould(true)
        .check(CLASSES);
  }

  /**
   * Kein schreibender Weg eines geschuetzten Datensatzes kommt ohne {@link Bedingungskopf} aus
   * (Plan #415, E3, E12; Issue #456).
   *
   * <p>Geprueft wird der vollstaendige Stand, nicht eine Liste, die jedes Bereichspaket erweitert:
   * Ein vergessener Eintrag fiele dort nicht auf. Frei bleiben die anlegenden Wege (Kriterium 7 der
   * Anforderung #411) und das Loeschen der Anlage, die nie geaendert wird und darum keine Version
   * traegt (Plan #415, E7).
   */
  @Test
  void geschuetzteControllers_thenEveryWritingRouteTakesABedingungskopf() {
    schreibendeWegeMitBedingungskopf().check(CLASSES);
  }

  /**
   * Dass die Regel ueberhaupt greift, nach dem Muster der Gegenprobe zu {@code arbeitszeit}: {@code
   * VerbotenerSchreibweg} liegt im Testbaum in {@code firma.web} und aendert ohne Kopf — genau das,
   * was die Regel finden soll. Seine beiden anderen Wege laesst sie durch.
   */
  @Test
  void geschuetzteControllers_givenAWritingRouteWithoutBedingungskopf_thenTheRuleFails() {
    final JavaClasses mitVerstoss =
        new ClassFileImporter().importClasses(VerbotenerSchreibweg.class);

    assertThatThrownBy(() -> schreibendeWegeMitBedingungskopf().check(mitVerstoss))
        .isInstanceOf(AssertionError.class)
        .hasMessageContaining(VerbotenerSchreibweg.class.getName() + ".aendernOhneStand()")
        .hasMessageContaining("(1 times)")
        .hasMessageContaining("Plan #415");
  }

  /** Die Web-Pakete der geschuetzten Datensaetze; die Konten liegen als einziges in auth.web. */
  private static final DescribedPredicate<JavaClass> GESCHUETZTE_CONTROLLER =
      resideInAnyPackage(
              "org.mwolff.fbcrm.firma.web",
              "org.mwolff.fbcrm.angebot.web",
              "org.mwolff.fbcrm.rechnung.web",
              "org.mwolff.fbcrm.arbeitszeit.web",
              "org.mwolff.fbcrm.eigeneangaben.web",
              "org.mwolff.fbcrm.wiedervorlage.web")
          .or(equivalentTo(MitarbeitendeController.class));

  /*
   * Eine Methode fuer beide Laeufe, aus demselben Grund wie bei angebotOhneArbeitszeit: zwei
   * Abschriften liefen beim ersten Nachziehen des Textes auseinander.
   */
  private static ArchRule schreibendeWegeMitBedingungskopf() {
    return methods()
        .that(
            DescribedPredicate.describe(
                "schreibende Wege der geschuetzten Datensaetze",
                (JavaMethod weg) ->
                    GESCHUETZTE_CONTROLLER.test(weg.getOwner())
                        && schreibend(weg)
                        && !legtAn(weg)
                        && !loeschtAnlage(weg)))
        .should(
            ArchCondition.from(
                DescribedPredicate.describe(
                    "einen Bedingungskopf als Parameter nehmen",
                    (JavaMethod weg) ->
                        weg.getRawParameterTypes().stream()
                            .anyMatch(typ -> typ.isEquivalentTo(Bedingungskopf.class)))))
        .because(
            "ein Weg, der einen bestehenden Datensatz aendert, loescht oder seinen Zustand"
                + " wechselt, nennt den Stand, auf dem er beruht; ohne ihn ueberschriebe der"
                + " zuletzt Speichernde still (Plan #415, E3, E12)")
        .allowEmptyShould(true);
  }

  private static boolean schreibend(final JavaMethod weg) {
    return weg.isAnnotatedWith(PutMapping.class)
        || weg.isAnnotatedWith(PostMapping.class)
        || weg.isAnnotatedWith(DeleteMapping.class);
  }

  /*
   * Anlegend ist ein Weg, der mit 201 antwortet, oder ein POST auf die Sammlung ohne eigenen Pfad:
   * Die nachgetragene Rechnung setzt ihre 201 ueber ResponseEntity.created und nicht per
   * Annotation, der Entwurf zum Angebot legt unter /rechnungen an.
   */
  private static boolean legtAn(final JavaMethod weg) {
    final boolean aufDieSammlung =
        weg.tryGetAnnotationOfType(PostMapping.class)
            .map(post -> post.value().length == 0 && post.path().length == 0)
            .orElse(false);
    final boolean mit201 =
        weg.tryGetAnnotationOfType(ResponseStatus.class)
            .map(
                status ->
                    status.value() == HttpStatus.CREATED || status.code() == HttpStatus.CREATED)
            .orElse(false);
    return aufDieSammlung || mit201;
  }

  private static boolean loeschtAnlage(final JavaMethod weg) {
    return weg.getOwner().isEquivalentTo(AngebotAnlagenController.class)
        && weg.isAnnotatedWith(DeleteMapping.class);
  }

  private static final int HOECHSTENS_PARAMETER = 7;

  /**
   * Keine Entity nimmt jedes Feld einzeln (Plan #238, A5; SonarCloud S107).
   *
   * <p>Die Regel gilt ohne Ausnahme: Issue #241 hat {@code rechnung} und {@code angebot}
   * umgestellt, #242 {@code firma} und {@code eigeneangaben}, #243 {@code mail} und {@code auth} —
   * mit dem letzten Namen entfiel die Ausnahmeliste, die die Regel bis dahin trug, und mit ihr der
   * Lauf, der sie gegen die leere Liste prueft.
   */
  @Test
  void entities_thenNoConstructorTakesMoreThanSevenParameters() {
    classes()
        .that()
        .areAnnotatedWith(Entity.class)
        .should(konstruktorenMitHoechstensSiebenParametern())
        .because(
            "eine Entity bildet sich aus ihrem Domaenenobjekt und nimmt nicht jedes Feld einzeln"
                + " (Plan #238, A5; SonarCloud S107)")
        .check(CLASSES);
  }

  private static ArchCondition<JavaClass> konstruktorenMitHoechstensSiebenParametern() {
    return new ArchCondition<>(
        "hoechstens " + HOECHSTENS_PARAMETER + " Konstruktorparameter haben") {
      @Override
      public void check(final JavaClass klasse, final ConditionEvents ereignisse) {
        for (final JavaConstructor konstruktor : klasse.getConstructors()) {
          final int anzahl = konstruktor.getRawParameterTypes().size();
          final String text = konstruktor.getFullName() + " hat " + anzahl + " Parameter";
          ereignisse.add(
              anzahl > HOECHSTENS_PARAMETER
                  ? SimpleConditionEvent.violated(konstruktor, text)
                  : SimpleConditionEvent.satisfied(konstruktor, text));
        }
      }
    };
  }

  @Test
  void modules_thenFreeOfCycles() {
    slices()
        .matching("org.mwolff.fbcrm.(*)..")
        .should()
        .beFreeOfCycles()
        .because("zyklische Paketabhaengigkeiten sind verboten (CLAUDE-java.md §6.5)")
        .allowEmptyShould(true)
        .check(CLASSES);
  }
}
