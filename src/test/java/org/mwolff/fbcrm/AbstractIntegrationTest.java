package org.mwolff.fbcrm;

import java.util.List;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Basis aller {@code *IT}: <b>eine</b> PostgreSQL- und <b>eine</b> MinIO-Instanz fuer die gesamte
 * Suite (E23).
 *
 * <p>Beide Container starten im statischen Initialisierer und werden bewusst nicht ueber
 * {@code @Container} verwaltet — die JUnit-Extension stoppte sie nach jeder Testklasse und jede
 * weitere Klasse zahlte den Start erneut. Die Engines sind dieselben wie in Produktion; H2 ist als
 * Postgres-Ersatz ausgeschlossen (CLAUDE-java.md §3.1).
 *
 * <p>Oeffentlich, damit auch {@code *IT} in den Fachpaketen davon erben koennen.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractIntegrationTest {

  /**
   * Nur fuer den Test. Das echte Geheimnis kommt aus {@code FBCRM_SESSION_SECRET} und hat in der
   * Anwendung keinen Default — ohne gesetzte Variable startet sie nicht.
   */
  private static final String TEST_SESSION_SECRET =
      "test-geheimnis-mit-mindestens-32-zeichen-laenge";

  /**
   * Die Grenzen je Adresse, fuer die Suite ausser Kraft gesetzt.
   *
   * <p>Alle {@code *IT} teilen sich einen Anwendungskontext und damit eine Zaehlbremse im Speicher,
   * und fast alle melden sich unter derselben Adresse an. Eine gelungene Anmeldung loescht die
   * Adresszaehler nicht (E3 des Plans #395): Mit den Vorgaben von 5 in der Stunde entschiede sonst
   * die Reihenfolge der Testklassen, ob eine spaete Anmeldung mit 429 scheitert. Die Grenzen selbst
   * weist {@code LoginAttemptLimiterTest} nach, ihre Vorgaben {@code AuthDefaultsIT}.
   */
  private static final int GRENZE_JE_ADRESSE = 1_000;

  /** Der Eimer der Suite. Die Anwendung legt ihn beim Start selbst an (S3Config). */
  private static final String TEST_BUCKET = "fbcrm-test";

  /** Die Tabellen mit {@code geaendert_von} ohne Pflicht zum Konto (V33). */
  private static final List<String> MIT_URHEBER =
      List.of(
          "angebot",
          "rechnung",
          "rechnung_nachgetragen",
          "firma",
          "ansprechpartner",
          "eigene_angaben",
          "rechnung_einstellungen",
          "angebot_einstellungen",
          "briefbogen",
          "account");

  /** Die Tabellen mit {@code geloescht_von}, die {@link #leereKonten} nicht ohnehin leert (V34). */
  private static final List<String> MIT_KENNZEICHEN =
      List.of("angebot_anlage", "rechnung", "rechnung_nachgetragen");

  /**
   * Die Verbindungsgrenze liegt ueber der Vorgabe von 100 (Issue #641): Jeder Anwendungskontext,
   * den die Suite im Cache haelt, belegt die zehn Verbindungen seines Pools bis zum Ende des Laufs.
   * Mit zehn Kontexten war die Vorgabe erreicht, und {@code AccountPersistenceIT} bekam fuer seine
   * zweite Instanz keine Verbindung mehr.
   */
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
          .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=300");

  /**
   * Dasselbe Abbild wie der Dienst {@code minio} in {@code docker-compose.yml}: {@code minio/minio}
   * gibt es auf Docker Hub nicht mehr, und quay.io antwortet mit 401 — darum {@code
   * chainguard/minio} ueber seinen Digest. {@link MinIOContainer} erwartet den Namen {@code
   * minio/minio} — daher die Gleichsetzung. Wer den Digest in {@code docker-compose.yml} erneuert,
   * zieht ihn hier nach: Test und Betrieb sollen dieselbe MinIO-Version sehen.
   */
  static final MinIOContainer MINIO =
      new MinIOContainer(
          DockerImageName.parse(
                  "chainguard/minio@sha256:"
                      + "4692462f35d97d7e82c30371d82f057703c5d9489bcae726010594c812f2d285")
              .asCompatibleSubstituteFor("minio/minio"));

  static {
    POSTGRES.start();
    MINIO.start();
  }

  /**
   * Die geteilte Datenbank der Suite.
   *
   * <p>Fuer die wenigen {@code *IT}, die den Anwendungskontext selbst hochfahren, statt von dieser
   * Klasse zu erben — etwa {@code StartupValidatorIT}, dessen Gegenstand der gescheiterte Start
   * ist. Sie brauchen dieselbe Instanz, damit nicht je Testklasse ein zweiter Container anlaeuft.
   */
  public static PostgreSQLContainer<?> datenbank() {
    return POSTGRES;
  }

  /** Der geteilte Objektspeicher der Suite, aus demselben Grund wie {@link #datenbank()}. */
  public static MinIOContainer objektspeicher() {
    return MINIO;
  }

  /**
   * Der MinIO-Zugang als Kommandozeilenargumente, fuer die {@code *IT}, die ihren Kontext selbst
   * hochfahren: Dort greift {@code @DynamicPropertySource} nicht, und ohne diese Werte scheitert
   * die Bindung von {@code MinioProperties} — die Zugangsdaten haben keinen Default.
   */
  public static String[] objektspeicherSchalter() {
    return new String[] {
      "fbcrm.minio.endpoint=" + MINIO.getS3URL(),
      "fbcrm.minio.access-key=" + MINIO.getUserName(),
      "fbcrm.minio.secret-key=" + MINIO.getPassword(),
      "fbcrm.minio.bucket=" + TEST_BUCKET
    };
  }

  /**
   * Leert Konten und Postausgang, ohne die Fachtabellen mitzunehmen (Issue #439).
   *
   * <p>Seit {@code V33} und {@code V34} verweisen die Urheberspalten {@code geaendert_von} und
   * {@code geloescht_von} fast aller Fachtabellen auf {@code account}. Ein {@code TRUNCATE account
   * … CASCADE} leerte damit Firmen, Angebote, Rechnungen und die einzeiligen Tabellen der
   * Einstellungen gleich mit, die die Anwendung als vorhanden voraussetzt. Darum leert dieser Weg
   * wie bisher die Tabellen, die ein Konto als Pflicht tragen — Kommentare, Zeiteintraege und seit
   * {@code V42} der Verlauf an der Firma, seit {@code V44} die Wiedervorlage, seit {@code V49} die
   * Zahlungserinnerungen an der Rechnung —, nimmt jeden Urheberverweis zurueck und loescht erst
   * danach die Konten zeilenweise. Die Zaehlung der Kontonummern beginnt wie nach {@code RESTART
   * IDENTITY} wieder bei 1.
   */
  protected static void leereKonten(final JdbcTemplate jdbc) {
    jdbc.execute(
        "TRUNCATE outbox_message, angebot_kommentar, arbeitszeit, firma_verlauf, wiedervorlage,"
            + " rechnung_zahlungserinnerung RESTART IDENTITY CASCADE");
    for (final String tabelle : MIT_URHEBER) {
      jdbc.execute(
          "UPDATE " + tabelle + " SET geaendert_von = NULL WHERE geaendert_von IS NOT NULL");
    }
    for (final String tabelle : MIT_KENNZEICHEN) {
      jdbc.execute(
          "UPDATE " + tabelle + " SET geloescht_von = NULL WHERE geloescht_von IS NOT NULL");
    }
    jdbc.execute("DELETE FROM account");
    jdbc.execute("ALTER TABLE account ALTER COLUMN id RESTART");
  }

  @DynamicPropertySource
  static void datasourceProperties(final DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("fbcrm.auth.session-secret", () -> TEST_SESSION_SECRET);
    registry.add("fbcrm.minio.endpoint", MINIO::getS3URL);
    registry.add("fbcrm.minio.access-key", MINIO::getUserName);
    registry.add("fbcrm.minio.secret-key", MINIO::getPassword);
    registry.add("fbcrm.minio.bucket", () -> TEST_BUCKET);
    registry.add("fbcrm.auth.login-code-per-address", () -> GRENZE_JE_ADRESSE);
    registry.add("fbcrm.auth.login-code-per-address-daily", () -> GRENZE_JE_ADRESSE);
  }
}
