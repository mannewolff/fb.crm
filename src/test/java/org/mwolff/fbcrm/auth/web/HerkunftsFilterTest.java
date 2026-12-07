package org.mwolff.fbcrm.auth.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Die Pruefung der Herkunft schreibender Aufrufe (Issue #635), im Entwicklungsbetrieb zusaetzlich
 * mit der Origin des Vite-Servers (Issue #641).
 *
 * <p>Ob der Filter im Band der Sicherheitskette sitzt und den Angriff gegen den laufenden Server
 * abweist, belegt {@code HerkunftsPruefungIT}; hier steht die Entscheidung selbst, Fall fuer Fall.
 */
class HerkunftsFilterTest {

  private static final String EIGENE_ORIGIN = "https://crm.example.org";
  private static final String PFAD = "/api/angebote/7/anlagen";

  /** Die Vorgabe von {@code FBCRM_BASE_URL}: der lokale Stack hinter Caddy. */
  private static final String LOKALER_STACK = "https://localhost";

  /** Die Adresse, unter der der Browser die Oberflaeche vom Vite-Server laedt. */
  private static final String VITE = "http://localhost:5173";

  private final HerkunftsFilter filter =
      new HerkunftsFilter("https://crm.example.org", false, new ObjectMapper());

  private MockHttpServletRequest anfrage(final String methode, final String origin) {
    final MockHttpServletRequest anfrage = new MockHttpServletRequest(methode, PFAD);
    if (origin != null) {
      anfrage.addHeader(HttpHeaders.ORIGIN, origin);
    }
    return anfrage;
  }

  private boolean laesstDurch(
      final MockHttpServletRequest anfrage, final MockHttpServletResponse antwort)
      throws ServletException, IOException {
    return laesstDurch(filter, anfrage, antwort);
  }

  private static boolean laesstDurch(
      final HerkunftsFilter pruefung,
      final MockHttpServletRequest anfrage,
      final MockHttpServletResponse antwort)
      throws ServletException, IOException {
    final MockFilterChain kette = new MockFilterChain();
    pruefung.doFilter(anfrage, antwort, kette);
    return kette.getRequest() != null;
  }

  private static HerkunftsFilter lokal(final boolean entwicklungsbetrieb) {
    return new HerkunftsFilter(LOKALER_STACK, entwicklungsbetrieb, new ObjectMapper());
  }

  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
  void writingCall_fromForeignSubdomain_thenForbiddenAsProblemDetail(final String methode)
      throws ServletException, IOException {
    // Given
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(anfrage(methode, "https://angreifer.example.org"), antwort);

    // Then
    assertThat(durch).isFalse();
    assertThat(antwort.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    assertThat(antwort.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    assertThat(antwort.getContentAsString())
        .contains("\"status\":403")
        .contains("\"detail\":\"" + HerkunftsFilter.FREMDE_HERKUNFT_DETAIL + "\"");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "null",
        "http://crm.example.org",
        "https://crm.example.org:8443",
        "https://crm.example.org.angreifer.org",
        "https://example.org",
        ""
      })
  void post_fromAnyOtherOrigin_thenForbidden(final String origin)
      throws ServletException, IOException {
    // Given
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(anfrage("POST", origin), antwort);

    // Then
    assertThat(durch).isFalse();
    assertThat(antwort.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
  void writingCall_fromTheOwnOrigin_thenPasses(final String methode)
      throws ServletException, IOException {
    // Given
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(anfrage(methode, EIGENE_ORIGIN), antwort);

    // Then
    assertThat(durch).isTrue();
    assertThat(antwort.getStatus()).isEqualTo(HttpStatus.OK.value());
  }

  @Test
  void writingCall_withoutOrigin_thenPasses() throws ServletException, IOException {
    // Given — kein Browser: Ein Browser schickt bei jedem schreibenden Aufruf einer fremden Seite
    // eine Origin mit, ohne Kopf kommt der Aufruf aus keiner Seite.
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(anfrage("POST", null), antwort);

    // Then
    assertThat(durch).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"GET", "HEAD", "OPTIONS", "TRACE"})
  void readingCall_fromForeignSubdomain_thenPasses(final String methode)
      throws ServletException, IOException {
    // Given
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(anfrage(methode, "https://angreifer.example.org"), antwort);

    // Then
    assertThat(durch).isTrue();
  }

  @ParameterizedTest
  @CsvSource({
    "https://crm.example.org, https://crm.example.org",
    "https://crm.example.org/, https://crm.example.org",
    "https://crm.example.org/fbcrm/, https://crm.example.org",
    "HTTPS://CRM.Example.ORG, https://crm.example.org",
    "https://crm.example.org:443, https://crm.example.org",
    "https://crm.example.org:8443, https://crm.example.org:8443",
    "http://localhost:80, http://localhost",
    "http://localhost:5173, http://localhost:5173",
    "http://localhost:443, http://localhost:443",
    "https://localhost:80, https://localhost:80"
  })
  void origin_ofThePublicAddress_thenSchemeHostAndNonDefaultPort(
      final String adresse, final String origin) {
    // When / Then
    assertThat(HerkunftsFilter.originVon(adresse)).isEqualTo(origin);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "crm.example.org",
        "/nur/ein/pfad",
        "ftp://crm.example.org",
        "https://",
        "https:crm.example.org"
      })
  void origin_ofAnAddressWithoutSchemeOrHost_thenRejectedAtStart(final String adresse) {
    // When / Then
    assertThatIllegalArgumentException()
        .isThrownBy(() -> HerkunftsFilter.originVon(adresse))
        .withMessageContaining("FBCRM_BASE_URL");
  }

  @Test
  void filter_withTrailingSlashInThePublicAddress_thenOwnOriginStillPasses()
      throws ServletException, IOException {
    // Given
    final HerkunftsFilter mitSchraegstrich =
        new HerkunftsFilter("https://crm.example.org/", false, new ObjectMapper());
    final MockFilterChain kette = new MockFilterChain();

    // When
    mitSchraegstrich.doFilter(anfrage("POST", EIGENE_ORIGIN), new MockHttpServletResponse(), kette);

    // Then
    assertThat(kette.getRequest()).isNotNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
  void writingCall_fromViteInDevMode_thenPasses(final String methode)
      throws ServletException, IOException {
    // Given — der Fund aus Issue #641: Die Vorgabe erlaubt https://localhost, der Browser am
    // Vite-Server meldet http://localhost:5173, und Vites Proxy schreibt die Origin nicht um.
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(lokal(true), anfrage(methode, VITE), antwort);

    // Then
    assertThat(durch).isTrue();
    assertThat(antwort.getStatus()).isEqualTo(HttpStatus.OK.value());
  }

  @ParameterizedTest
  @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
  void writingCall_fromViteOutsideDevMode_thenForbidden(final String methode)
      throws ServletException, IOException {
    // Given — ausserhalb des Entwicklungsbetriebs gilt allein die Origin aus FBCRM_BASE_URL
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(lokal(false), anfrage(methode, VITE), antwort);

    // Then
    assertThat(durch).isFalse();
    assertThat(antwort.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  @Test
  void writingCall_fromTheOwnOriginInDevMode_thenStillPasses()
      throws ServletException, IOException {
    // Given — Vite und der lokale Stack hinter Caddy laufen nebeneinander
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(lokal(true), anfrage("POST", LOKALER_STACK), antwort);

    // Then
    assertThat(durch).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://angreifer.localhost",
        "https://localhost:5173",
        "http://localhost:5174",
        "http://localhost",
        "http://127.0.0.1:5173",
        "http://angreifer.localhost:5173",
        "http://localhost:5173.angreifer.org",
        "null"
      })
  void post_fromAnyOtherOriginInDevMode_thenForbidden(final String origin)
      throws ServletException, IOException {
    // Given — der Entwicklungsbetrieb oeffnet genau eine weitere Origin, keine Klasse von ihnen
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(lokal(true), anfrage("POST", origin), antwort);

    // Then
    assertThat(durch).isFalse();
    assertThat(antwort.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  @Test
  void filter_inDevModeWithViteAsThePublicAddress_thenStartsAndViteStillPasses()
      throws ServletException, IOException {
    // Given — wer FBCRM_BASE_URL selbst auf den Vite-Server stellt, nennt dieselbe Origin zweimal
    final HerkunftsFilter doppelt = new HerkunftsFilter(VITE, true, new ObjectMapper());
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(doppelt, anfrage("POST", VITE), antwort);

    // Then
    assertThat(durch).isTrue();
  }

  @ParameterizedTest
  @CsvSource({
    "https://büro.example.org, https://xn--bro-hoa.example.org",
    "https://büro.example.org/, https://xn--bro-hoa.example.org",
    "https://büro.example.org/fbcrm/, https://xn--bro-hoa.example.org",
    "HTTPS://BÜRO.Example.ORG, https://xn--bro-hoa.example.org",
    "https://büro.example.org:443, https://xn--bro-hoa.example.org",
    "https://büro.example.org:8443, https://xn--bro-hoa.example.org:8443",
    "http://münchen.de, http://xn--mnchen-3ya.de",
    "https://büro.example.org, https://xn--bro-hoa.example.org",
    "https://crm.büro.example, https://crm.xn--bro-hoa.example"
  })
  void origin_ofAnAddressWithAnInternationalDomain_thenTheAsciiFormTheBrowserSends(
      final String adresse, final String origin) {
    // When / Then — der Fund aus Issue #642: URI kennt fuer büro.example.org keinen Host, der
    // Browser schickt im Kopf Origin die ASCII-Form (Punycode)
    assertThat(HerkunftsFilter.originVon(adresse)).isEqualTo(origin);
  }

  @Test
  void filter_withAnInternationalDomainAsThePublicAddress_thenStartsAndTheOwnOriginPasses()
      throws ServletException, IOException {
    // Given — die Adresse so eingetragen, wie sie im Browser oben steht
    final HerkunftsFilter umlaut =
        new HerkunftsFilter("https://büro.example.org", false, new ObjectMapper());
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch =
        laesstDurch(umlaut, anfrage("POST", "https://xn--bro-hoa.example.org"), antwort);

    // Then
    assertThat(durch).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://xn--bro-hoa.angreifer.org",
        "https://angreifer.xn--bro-hoa.example.org",
        "https://buro.example.org",
        "http://xn--bro-hoa.example.org"
      })
  void post_fromAnotherOriginThanTheInternationalDomain_thenForbidden(final String origin)
      throws ServletException, IOException {
    // Given
    final HerkunftsFilter umlaut =
        new HerkunftsFilter("https://büro.example.org", false, new ObjectMapper());
    final MockHttpServletResponse antwort = new MockHttpServletResponse();

    // When
    final boolean durch = laesstDurch(umlaut, anfrage("POST", origin), antwort);

    // Then
    assertThat(durch).isFalse();
    assertThat(antwort.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://nutzer@büro.example.org",
        "https://büro_intern.example.org",
        "https://büro.example.org:hafen",
        "https://:8443",
        "https://FAẞ.example.org",
        "ftp://büro.example.org"
      })
  void origin_ofAnInternationalAddressWithoutAValidHost_thenRejectedAtStart(final String adresse) {
    // When / Then — auch auf dem Weg ueber die ASCII-Form bleibt die Pruefung beim Start streng
    assertThatIllegalArgumentException()
        .isThrownBy(() -> HerkunftsFilter.originVon(adresse))
        .withMessageContaining("FBCRM_BASE_URL");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://faß.example.org",
        "https://straße.example.org",
        "https://crm.faß.example.org:8443",
        "https://σίσυφος.example.org",
        "https://a‍b.example.org",
        "https://a‌b.example.org",
        "https://büro。example.org",
        "https://ｂüro.example.org"
      })
  void filter_withADomainJavaConvertsUnlikeABrowser_thenRejectedAtStart(final String adresse) {
    // When / Then — der Angriff aus Issue #644: Java macht aus faß.example.org den fremden Host
    // fass.example.org, der Browser schickt xn--fa-hia.example.org. Statt die fremde Origin als
    // eigene zu fuehren, startet die Instanz nicht und verlangt die ASCII-Form.
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new HerkunftsFilter(adresse, false, new ObjectMapper()))
        .withMessageContaining("FBCRM_BASE_URL")
        .withMessageContaining("Punycode");
  }

  @Test
  void post_fromTheSsDomainOfAnSzAddress_thenForbiddenAndTheOwnOriginPasses()
      throws ServletException, IOException {
    // Given — die Instanz unter https://faß.example.org, eingetragen in der ASCII-Form, die der
    // Browser schickt; der Angreifer betreibt https://fass.example.org
    final HerkunftsFilter eszett =
        new HerkunftsFilter("https://xn--fa-hia.example.org", false, new ObjectMapper());
    final MockHttpServletResponse fremd = new MockHttpServletResponse();
    final MockHttpServletResponse eigen = new MockHttpServletResponse();

    // When
    final boolean vomAngreifer =
        laesstDurch(eszett, anfrage("POST", "https://fass.example.org"), fremd);
    final boolean vonDerInstanz =
        laesstDurch(eszett, anfrage("POST", "https://xn--fa-hia.example.org"), eigen);

    // Then
    assertThat(vomAngreifer).isFalse();
    assertThat(fremd.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    assertThat(vonDerInstanz).isTrue();
  }
}
