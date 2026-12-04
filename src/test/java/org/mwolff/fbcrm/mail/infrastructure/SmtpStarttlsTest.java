package org.mwolff.fbcrm.mail.infrastructure;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Der Transport zum SMTP-Server ist verschluesselt oder findet nicht statt (Issue #618).
 *
 * <p>Der Angriff: Ein aktiver Angreifer auf der Verbindung zum SMTP-Server unterdrueckt das
 * STARTTLS-Angebot in der Antwort auf {@code EHLO}. Mit {@code mail.smtp.starttls.enable} allein
 * setzt der Client dann laut Angus-Mail-Vertrag unverschluesselt fort — und gibt Anmeldung und
 * Einmalcode im Klartext preis. Der Server hier spielt genau diesen Angreifer: Er bietet {@code
 * AUTH} an, aber kein STARTTLS, und schreibt jede empfangene Zeile mit.
 *
 * <p>Der Test baut den {@link JavaMailSender} aus der echten {@code application.yml} ueber die
 * Autokonfiguration von Spring, ohne Umgebungsvariablen und Systemeigenschaften des Rechners — es
 * gilt also die Vorgabe, die eine Instanz ohne eigene Werte bekommt. Umgebogen werden nur Host,
 * Port und Zugangsdaten auf den Angreifer.
 */
class SmtpStarttlsTest {

  private static final String BENUTZER = "crm@example.org";
  private static final String PASSWORT = "Geheim-SMTP-Passwort-618";
  private static final String EINMALCODE = "Ihr Einmalcode: 731904";
  private static final int FRIST_MS = 5_000;

  @Test
  void send_givenTheDefaultConfigAndAnAttackerStrippingStarttls_thenNothingLeavesInClear()
      throws Exception {
    try (AngreiferServer angreifer = new AngreiferServer()) {
      // Given — die Vorgabe der application.yml, ohne eigene Werte fuer STARTTLS.
      runner(angreifer)
          .run(
              context -> {
                // When / Then — der Versand bricht ab, bevor irgendetwas uebertragen ist.
                assertThatThrownBy(() -> versenden(context))
                    .isInstanceOf(MailException.class)
                    .rootCause()
                    .hasMessageContaining("STARTTLS");
              });

      // Then — beim Angreifer kommt weder die Anmeldung noch die Nachricht an.
      final List<String> mitgelesen = angreifer.mitgelesen();
      assertThat(mitgelesen).as("die Verbindung kam zustande").isNotEmpty();
      assertThat(mitgelesen)
          .noneMatch(zeile -> zeile.toUpperCase(Locale.ROOT).startsWith("AUTH"))
          .noneMatch(zeile -> zeile.toUpperCase(Locale.ROOT).startsWith("MAIL FROM"))
          .noneMatch(zeile -> zeile.contains(PASSWORT))
          .noneMatch(zeile -> zeile.contains(base64(PASSWORT)))
          .noneMatch(zeile -> zeile.contains(base64("\0" + BENUTZER + "\0" + PASSWORT)))
          .noneMatch(zeile -> zeile.contains(EINMALCODE));
    }
  }

  /**
   * Gegenprobe: Der Angreifer liest wirklich mit, wenn nichts erzwungen wird. Ohne diesen Fall
   * bewiese der Test oben nichts — ein Server, der gar nichts mitschreibt, liesse ihn ebenfalls
   * gruen. Ausgeschaltet wird STARTTLS hier so, wie es {@code docs/betrieb.md} fuer Mailpit
   * beschreibt: mit {@code FBCRM_SMTP_STARTTLS=false}.
   */
  @Test
  void send_givenStarttlsSwitchedOffAsForMailpit_thenTheAttackerReadsEverything() throws Exception {
    try (AngreiferServer angreifer = new AngreiferServer()) {
      // Given
      runner(angreifer)
          .withPropertyValues("FBCRM_SMTP_STARTTLS=false")
          .run(
              context -> {
                // When
                versenden(context);
              });

      // Then
      assertThat(angreifer.mitgelesen())
          .anyMatch(zeile -> zeile.toUpperCase(Locale.ROOT).startsWith("AUTH"))
          .anyMatch(zeile -> zeile.contains(base64("\0" + BENUTZER + "\0" + PASSWORT)))
          .anyMatch(zeile -> zeile.contains(EINMALCODE));
    }
  }

  private static ApplicationContextRunner runner(final AngreiferServer angreifer) {
    return new ApplicationContextRunner()
        .withInitializer(SmtpStarttlsTest::nurApplicationYml)
        .withConfiguration(AutoConfigurations.of(MailSenderAutoConfiguration.class))
        .withPropertyValues(
            "FBCRM_SMTP_HOST=" + InetAddress.getLoopbackAddress().getHostAddress(),
            "FBCRM_SMTP_PORT=" + angreifer.port(),
            "FBCRM_SMTP_USER=" + BENUTZER,
            "FBCRM_SMTP_PASSWORD=" + PASSWORT,
            // Ohne feste Namen fuer EHLO und Message-ID loeste der Client erst den eigenen
            // Rechnernamen auf; das dauert auf manchem Rechner laenger als die Frist des Servers.
            "spring.mail.properties.mail.smtp.localhost=fbcrm.test",
            "spring.mail.properties.mail.host=fbcrm.test",
            "spring.mail.properties.mail.smtp.connectiontimeout=" + FRIST_MS,
            "spring.mail.properties.mail.smtp.timeout=" + FRIST_MS);
  }

  /**
   * Haengt die {@code application.yml} als unterste Quelle an und entfernt Umgebung und
   * Systemeigenschaften: Ein gesetztes {@code FBCRM_SMTP_STARTTLS} auf dem Rechner, der den Test
   * faehrt, darf die Vorgabe nicht verdecken.
   */
  private static void nurApplicationYml(final ConfigurableApplicationContext context) {
    final MutablePropertySources quellen = context.getEnvironment().getPropertySources();
    quellen.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
    quellen.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
    try {
      for (final PropertySource<?> quelle :
          new YamlPropertySourceLoader()
              .load("application.yml", new ClassPathResource("application.yml"))) {
        quellen.addLast(quelle);
      }
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void versenden(final ConfigurableApplicationContext context) {
    final SimpleMailMessage nachricht = new SimpleMailMessage();
    nachricht.setFrom("no-reply@fbcrm.local");
    nachricht.setTo("manne@example.org");
    nachricht.setSubject("Anmeldung bei fb.crm");
    nachricht.setText(EINMALCODE);
    context.getBean(JavaMailSender.class).send(nachricht);
  }

  private static String base64(final String klartext) {
    return Base64.getEncoder().encodeToString(klartext.getBytes(UTF_8));
  }

  /**
   * Ein SMTP-Server in der Hand des Angreifers: Er beantwortet {@code EHLO} ohne STARTTLS, nimmt
   * jede Anmeldung an und schreibt jede Zeile mit, die der Client schickt.
   */
  private static final class AngreiferServer implements AutoCloseable {

    private final ServerSocket socket;
    private final List<String> mitgelesen = new CopyOnWriteArrayList<>();
    private final Thread bediener;

    AngreiferServer() throws IOException {
      socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
      socket.setSoTimeout(FRIST_MS);
      bediener = Thread.ofVirtual().start(this::bedienen);
    }

    int port() {
      return socket.getLocalPort();
    }

    /** Was der Angreifer mitgelesen hat; erst nach dem Ende der Verbindung vollstaendig. */
    List<String> mitgelesen() throws InterruptedException {
      bediener.join(Duration.ofMillis(FRIST_MS));
      return List.copyOf(mitgelesen);
    }

    @Override
    public void close() throws IOException {
      socket.close();
    }

    private void bedienen() {
      try (Socket verbindung = socket.accept();
          BufferedReader ein =
              new BufferedReader(new InputStreamReader(verbindung.getInputStream(), US_ASCII));
          Writer aus = new OutputStreamWriter(verbindung.getOutputStream(), US_ASCII)) {
        verbindung.setSoTimeout(FRIST_MS);
        antworten(aus, "220 smtp.example.org ESMTP");
        gespraech(ein, aus);
      } catch (final IOException e) {
        // Der Client hat die Verbindung beendet oder die Frist ist abgelaufen — mitgelesen ist,
        // was bis dahin kam.
      }
    }

    private void gespraech(final BufferedReader ein, final Writer aus) throws IOException {
      boolean imRumpf = false;
      for (String zeile = ein.readLine(); zeile != null; zeile = ein.readLine()) {
        mitgelesen.add(zeile);
        if (imRumpf) {
          if (".".equals(zeile)) {
            imRumpf = false;
            antworten(aus, "250 2.0.0 OK");
          }
          continue;
        }
        final String befehl = zeile.toUpperCase(Locale.ROOT);
        if (befehl.startsWith("EHLO")) {
          // Das STARTTLS-Angebot des echten Servers hat der Angreifer herausgeschnitten.
          antworten(aus, "250-smtp.example.org", "250-AUTH PLAIN", "250 8BITMIME");
        } else if ("AUTH PLAIN".equals(befehl)) {
          antworten(aus, "334 ");
          final String anmeldung = ein.readLine();
          if (anmeldung == null) {
            return;
          }
          mitgelesen.add(anmeldung);
          antworten(aus, "235 2.7.0 Authentication successful");
        } else if (befehl.startsWith("AUTH")) {
          antworten(aus, "235 2.7.0 Authentication successful");
        } else if (befehl.startsWith("DATA")) {
          imRumpf = true;
          antworten(aus, "354 End data with <CR><LF>.<CR><LF>");
        } else if (befehl.startsWith("QUIT")) {
          antworten(aus, "221 2.0.0 Bye");
          return;
        } else {
          antworten(aus, "250 2.0.0 OK");
        }
      }
    }

    private static void antworten(final Writer aus, final String... zeilen) throws IOException {
      for (final String zeile : zeilen) {
        aus.write(zeile + "\r\n");
      }
      aus.flush();
    }
  }
}
