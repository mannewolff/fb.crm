package org.mwolff.fbcrm.auth.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Weist jeden schreibenden Aufruf ab, der von einer fremden Origin ausgeht (Issue #635).
 *
 * <p><b>Warum {@code SameSite=Strict} nicht reicht:</b> Der Browser schickt ein solches Cookie bei
 * jedem Aufruf derselben <i>Site</i> mit, und zwei Subdomains derselben registrierbaren Domain sind
 * dieselbe Site. Wer {@code angreifer.example.org} betreibt, kann darum einen angemeldeten Nutzer
 * von {@code crm.example.org} einen vorbereiteten Multipart-POST absenden lassen, der eine Datei an
 * ein Angebot haengt — mit dessen Sitzung. Lesen kann die fremde Seite die Antwort nicht, das
 * verhindert die Same-Origin-Policy; schreiben kann sie.
 *
 * <p><b>Was die Abwehr traegt:</b> Den Kopf {@code Origin} setzt der Browser selbst, eine Seite
 * kann ihn weder faelschen noch unterdruecken, und bei einem schreibenden Aufruf einer fremden
 * Seite fehlt er nie. Ein Aufruf mit {@code POST}, {@code PUT}, {@code PATCH} oder {@code DELETE} —
 * genauer: mit jeder Methode ausser den lesenden {@code GET}, {@code HEAD}, {@code OPTIONS} und
 * {@code TRACE} — geht darum nur durch, wenn seine Origin genau die eigene ist. Eine fremde
 * Subdomain zaehlt als fremd, ebenso ein anderes Schema, ein anderer Port und die undurchsichtige
 * Origin {@code null} einer Seite in einer Sandbox.
 *
 * <p>Ohne Kopf {@code Origin} geht der Aufruf durch: Er kommt aus keiner Seite im Browser, sondern
 * etwa von {@code curl} oder einem Test, und wer so aufruft, hat die Sitzung selbst in der Hand.
 *
 * <p><b>Die eigene Origin</b> stammt aus der oeffentlichen Adresse der Instanz ({@code
 * FBCRM_BASE_URL}, {@code fbcrm.mail.base-url}) und nicht aus den Koepfen der Anfrage: Eine aus
 * Kopfzeilen gebaute Adresse liesse sich faelschen (CLAUDE-security.md). Eine Adresse ohne Schema
 * {@code http} oder {@code https} oder ohne Host verhindert den Start. Ein internationaler
 * Domainname gilt in seiner ASCII-Form, so wie der Browser ihn schickt (Issue #642).
 *
 * <p><b>Im Entwicklungsbetrieb</b> ({@code FBCRM_DEV_MODE=true}) gilt zusaetzlich genau eine
 * weitere Origin als eigene: {@value #VITE_ORIGIN}, unter der der Browser die Oberflaeche vom
 * Vite-Server laedt (Issue #641). Dessen Proxy reicht {@code /api} an Spring Boot weiter, schreibt
 * den Kopf {@code Origin} aber nicht um; ohne die Ausnahme scheiterte dort jedes Speichern samt
 * Anmeldung. Ausserhalb des Entwicklungsbetriebs gilt allein die Origin aus {@code FBCRM_BASE_URL}.
 *
 * <p>Die Abweisung ist ein 403 als RFC-9457 Problem Detail mit eigenem Satz — nicht dem der
 * Rollenpruefung, denn an der Rolle liegt es hier nicht.
 *
 * <p>Bewusst <b>keine</b> Bean, aus demselben Grund wie bei {@link SessionAuthenticationFilter}:
 * Spring Boot registrierte eine Filter-Bean zusaetzlich im Servlet-Filterband. Der Filter gehoert
 * in die Sicherheitskette, {@link SecurityConfig} erzeugt ihn selbst.
 */
public final class HerkunftsFilter extends OncePerRequestFilter {

  /** Antworttext der Abweisung. */
  public static final String FREMDE_HERKUNFT_DETAIL =
      "Dieser Aufruf kommt nicht von der Oberfläche dieser Instanz.";

  /** Die Methoden, die nichts aendern und darum aus jeder Herkunft durchgehen. */
  private static final Set<String> LESEND = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

  /** Die Schemata einer Origin mit ihrem Standardport, den eine Origin nie nennt. */
  private static final Map<String, Integer> STANDARDPORT = Map.of("http", 80, "https", 443);

  /**
   * Die Origin des Vite-Servers aus {@code frontend/vite.config.ts}, nur im Entwicklungsbetrieb.
   */
  static final String VITE_ORIGIN = "http://localhost:5173";

  private final Set<String> eigeneOrigins;
  private final ObjectMapper json;

  /**
   * Legt den Filter fuer die oeffentliche Adresse der Instanz an.
   *
   * @param oeffentlicheAdresse die Adresse aus {@code FBCRM_BASE_URL}
   * @param entwicklungsbetrieb ob {@code FBCRM_DEV_MODE} gesetzt ist; dann gilt auch die Origin des
   *     Vite-Servers als eigene
   * @param json schreibt das Problem Detail der Abweisung
   * @throws IllegalArgumentException wenn die Adresse kein Schema {@code http}/{@code https} oder
   *     keinen Host traegt
   */
  public HerkunftsFilter(
      final String oeffentlicheAdresse,
      final boolean entwicklungsbetrieb,
      final ObjectMapper json) {
    super();
    final String eigene = originVon(oeffentlicheAdresse);
    // Set.copyOf statt Set.of: Nennt FBCRM_BASE_URL selbst den Vite-Server, waeren beide gleich,
    // und Set.of wiese das Duplikat mit einer Ausnahme beim Start ab.
    this.eigeneOrigins =
        entwicklungsbetrieb ? Set.copyOf(List.of(eigene, VITE_ORIGIN)) : Set.of(eigene);
    this.json = json;
  }

  /**
   * Die Origin einer Adresse, so wie ein Browser sie in den Kopf {@code Origin} schreibt: Schema
   * und Host klein, der Port nur, wenn er nicht der Standardport des Schemas ist, ohne Pfad.
   *
   * @param adresse eine absolute Adresse mit Schema {@code http} oder {@code https}
   * @return die Origin, etwa {@code https://crm.example.org}
   * @throws IllegalArgumentException wenn die Adresse kein Schema {@code http}/{@code https} oder
   *     keinen Host traegt
   */
  static String originVon(final String adresse) {
    final URI uri;
    try {
      uri = mitAsciiHost(new URI(adresse), adresse);
    } catch (final URISyntaxException e) {
      throw new IllegalArgumentException(ungueltig(adresse), e);
    }
    final String schema = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
    final Integer standardport = STANDARDPORT.get(schema);
    if (standardport == null || uri.getHost() == null) {
      throw new IllegalArgumentException(ungueltig(adresse));
    }
    final String host = uri.getHost().toLowerCase(Locale.ROOT);
    final int port = uri.getPort();
    return port == -1 || port == standardport
        ? schema + "://" + host
        : schema + "://" + host + ":" + port;
  }

  /**
   * Dieselbe Adresse mit dem Host in seiner ASCII-Form (Issue #642).
   *
   * <p>{@link URI} erkennt einen Host nur aus ASCII-Zeichen. Bei einer Adresse mit internationalem
   * Domainnamen wie {@code https://büro.example.org} liefert {@link URI#getHost()} {@code null},
   * obwohl sie so im Browser steht. Der Browser schickt im Kopf {@code Origin} die ASCII-Form
   * (Punycode), hier {@code https://xn--bro-hoa.example.org}; gegen sie wird verglichen. Der Port
   * hinter dem letzten Doppelpunkt bleibt, wie er ist, und wird danach von {@link URI} geprueft.
   *
   * <p><b>Nur wenn Java und Browser dieselbe ASCII-Form bilden</b> (Issue #644). {@link IDN} folgt
   * der aelteren Regel (RFC 3490) und macht aus {@code faß.example.org} den <i>anderen</i> Host
   * {@code fass.example.org}; der Browser schickt {@code xn--fa-hia.example.org}. Die Instanz
   * fuehrte dann eine fremde Origin als eigene. Darum wird die ASCII-Form zurueckgewandelt und mit
   * dem eingetragenen Namen verglichen: Kommt nicht derselbe Name heraus — so bei {@code ß}, beim
   * griechischen Schluss-Sigma, bei unsichtbaren Verbindungszeichen und bei Zeichen, die erst eine
   * Normalisierung zu Buchstaben macht —, startet die Instanz nicht und verlangt die ASCII-Form in
   * der Konfiguration.
   *
   * @param uri die Adresse, wie sie in {@code FBCRM_BASE_URL} steht
   * @param adresse dieselbe Adresse als Text, fuer die Meldung
   * @return die Adresse unveraendert, wenn {@link URI} ihren Host schon kennt oder sie keinen
   *     nennt, sonst Schema, ASCII-Host und Port
   * @throws URISyntaxException wenn Schema, ASCII-Host und Port zusammen keine Adresse ergeben
   * @throws IllegalArgumentException wenn der Host kein gueltiger Domainname ist oder Java ihn
   *     anders umwandelt als ein Browser
   */
  private static URI mitAsciiHost(final URI uri, final String adresse) throws URISyntaxException {
    final String gegenstelle = uri.getAuthority();
    if (uri.getHost() != null || gegenstelle == null) {
      return uri;
    }
    final int doppelpunkt = gegenstelle.lastIndexOf(':');
    final String host = doppelpunkt < 0 ? gegenstelle : gegenstelle.substring(0, doppelpunkt);
    final String port = doppelpunkt < 0 ? "" : gegenstelle.substring(doppelpunkt);
    final String ascii;
    try {
      ascii = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES);
    } catch (final IllegalArgumentException e) {
      // Der Host ist auch als internationaler Name keiner.
      throw new IllegalArgumentException(ungueltig(adresse), e);
    }
    final String eingetragen =
        Normalizer.normalize(host.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
    // Auch die Rueckwandlung klein: IDN laesst reine ASCII-Teile wie Example.ORG, wie sie sind.
    if (!IDN.toUnicode(ascii).toLowerCase(Locale.ROOT).equals(eingetragen)) {
      throw new IllegalArgumentException(
          "FBCRM_BASE_URL nennt einen Domainnamen, den Java anders in seine ASCII-Form umwandelt"
              + " als ein Browser, etwa wegen eines ß. Bitte die ASCII-Form (Punycode) eintragen,"
              + " so wie der Browser sie nach dem Kopieren der Adresse zeigt (xn--…): "
              + adresse);
    }
    return new URI(uri.getScheme() + "://" + ascii + port);
  }

  private static String ungueltig(final String adresse) {
    return "FBCRM_BASE_URL ist keine Adresse mit Schema http oder https und Host: " + adresse;
  }

  @Override
  protected void doFilterInternal(
      final HttpServletRequest request,
      final HttpServletResponse response,
      final FilterChain filterChain)
      throws ServletException, IOException {
    final String origin = request.getHeader(HttpHeaders.ORIGIN);
    if (LESEND.contains(request.getMethod()) || origin == null || eigeneOrigins.contains(origin)) {
      filterChain.doFilter(request, response);
      return;
    }
    response.setStatus(HttpStatus.FORBIDDEN.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    json.writeValue(
        response.getOutputStream(),
        ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, FREMDE_HERKUNFT_DETAIL));
  }
}
