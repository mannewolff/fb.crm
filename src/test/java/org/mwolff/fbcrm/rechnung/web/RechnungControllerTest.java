package org.mwolff.fbcrm.rechnung.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mwolff.fbcrm.auth.AuthProperties;
import org.mwolff.fbcrm.auth.Konten;
import org.mwolff.fbcrm.auth.domain.AccountRepository;
import org.mwolff.fbcrm.auth.domain.Role;
import org.mwolff.fbcrm.auth.domain.SessionTokens;
import org.mwolff.fbcrm.auth.infrastructure.SessionTokenCodec;
import org.mwolff.fbcrm.auth.web.SecurityConfig;
import org.mwolff.fbcrm.auth.web.SessionCookieFactory;
import org.mwolff.fbcrm.auth.web.VerbotenAntwort;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.common.OperationsProperties;
import org.mwolff.fbcrm.common.Urheber;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.common.web.BedingungskopfKonfiguration;
import org.mwolff.fbcrm.common.web.GlobalExceptionHandler;
import org.mwolff.fbcrm.mail.MailProperties;
import org.mwolff.fbcrm.rechnung.application.AbrechenbareAngeboteUseCase;
import org.mwolff.fbcrm.rechnung.application.Abrechnungsangabe;
import org.mwolff.fbcrm.rechnung.application.AbrechnungsstandUseCase;
import org.mwolff.fbcrm.rechnung.application.Angebotsabrechnung;
import org.mwolff.fbcrm.rechnung.application.RechnungAendernUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungAnlegenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungDaten;
import org.mwolff.fbcrm.rechnung.application.RechnungDokumentLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungGeaendert;
import org.mwolff.fbcrm.rechnung.application.RechnungGeloescht;
import org.mwolff.fbcrm.rechnung.application.RechnungLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungLoeschenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungMitBetrag;
import org.mwolff.fbcrm.rechnung.application.RechnungNichtGefunden;
import org.mwolff.fbcrm.rechnung.application.RechnungOhnePosition;
import org.mwolff.fbcrm.rechnung.application.RechnungStellenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungStornierenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungZustandSetzenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungenUebersichtUseCase;
import org.mwolff.fbcrm.rechnung.application.Rechnungslistenzeile;
import org.mwolff.fbcrm.rechnung.application.Rechnungsverweis;
import org.mwolff.fbcrm.rechnung.application.RechnungszustandPasstNicht;
import org.mwolff.fbcrm.rechnung.application.Stornoangaben;
import org.mwolff.fbcrm.rechnung.application.ZahlungsdatumAusserhalb;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/**
 * Die Uebersetzung zwischen Anwendungsfall und HTTP fuer die Wege an der einzelnen Rechnung (#160,
 * Kriterien 3 bis 12).
 *
 * <p>Gegenstand sind die gerechneten Werte — Netto, Steuer, Brutto und je Zeile offen und
 * Ueberschreitung, obwohl keiner davon in einer Spalte steht —, die Pruefung der Anfrage und die
 * Statuscodes: {@code PUT} antwortet 200 mit dem neuen Stand, {@code DELETE} 204, beides an einer
 * gestellten Rechnung 409, eine unbekannte Rechnung 404.
 *
 * <p>Die Feldfehler stehen hier und nicht im Integrationstest: Sie sind eine Aussage der
 * Schnittstelle und haengen an keiner Datenbank.
 *
 * <p><b>Aendern, Stellen und Zustand legen den Stand vor</b> (#411, Kriterien 4 und 5; Plan #415,
 * E3, E10): Fuer jeden der drei Wege gilt dasselbe Dreigespann — ohne {@code If-Match} 428, auf
 * einem alten Stand 409 mit {@code konflikt}, auf dem aktuellen 200 mit dem erhoehten Stand; die
 * drei Wege laufen je durch dieselben drei parametrisierten Tests. Das Loeschen legt den Stand
 * ebenso vor und antwortet auf dem aktuellen 204; an einem inzwischen geloeschten Entwurf antworten
 * alle vier Wege 409 mit {@code art = "gelöscht"} (Kriterium 6; E16).
 */
@ExtendWith(MockitoExtension.class)
class RechnungControllerTest {

  private static final String PFAD = "/api/rechnungen/" + Webdoppel.RECHNUNG;

  private static final String RUMPF =
      """
      {"rechnungDatum":"2026-09-30","leistungszeitraum":"September 2026",
       "positionen":[{"angebotPositionId":101,"bezeichnung":"Beratung","menge":"80.00"}]}
      """;

  /** Der Stand, den die Maske vorlegt (Plan #415, E2). */
  private static final long STAND = 3L;

  /** Derselbe Stand als starkes Etikett im Kopf {@code If-Match}. */
  private static final String VORGELEGT = "\"" + STAND + "\"";

  /** Das angemeldete Konto. */
  private static final long ANGEMELDET = 31L;

  /** Die Stornorechnung zu {@link Webdoppel#RECHNUNG}. */
  private static final long STORNORECHNUNG = 8L;

  /** Die Ursprungsrechnung, wenn {@link Webdoppel#RECHNUNG} die Stornorechnung ist. */
  private static final long URSPRUNG = 6L;

  /** Das Konto, das inzwischen geaendert hat. */
  private static final long ANNA = 30L;

  private static final Instant ANNAS_AENDERUNG = Instant.parse("2026-09-30T08:42:00Z");

  /** Das Geheimnis, mit dem die Sitzungen hinter der echten Zugangsregel signiert sind. */
  private static final String GEHEIMNIS = "geheimnis-mit-mindestens-32-zeichen-laenge";

  private static final String SITZUNGSCOOKIE = "fbcrm_session";
  private static final Instant JETZT = Instant.parse("2026-09-30T09:00:00Z");
  private static final Duration LAUFZEIT = Duration.ofDays(30);

  @Mock private RechnungLesenUseCase lesen;
  @Mock private RechnungAendernUseCase aendern;
  @Mock private RechnungLoeschenUseCase loeschen;
  @Mock private RechnungStellenUseCase stellen;
  @Mock private RechnungZustandSetzenUseCase zustand;
  @Mock private RechnungStornierenUseCase storno;
  @Mock private RechnungDokumentLesenUseCase dokument;

  @Captor private ArgumentCaptor<RechnungDaten> daten;

  private MockMvc mockMvc;

  @BeforeEach
  void baueDenController() {
    // Die Sitzung wie im Betrieb: die Kennung des Kontos als Principal (Plan #415, E14).
    SecurityContextHolder.getContext()
        .setAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                Long.valueOf(ANGEMELDET), null, List.of()));
    mockMvc =
        MockMvcBuilders.standaloneSetup(
                new RechnungController(
                    lesen, aendern, loeschen, stellen, zustand, storno, dokument))
            .setControllerAdvice(
                new GlobalExceptionHandler(
                    konto ->
                        konto == ANNA ? Optional.of(new Urheber(ANNA, "Anna")) : Optional.empty()))
            .setCustomArgumentResolvers(
                new Bedingungskopf.Leser(), new AuthenticationPrincipalArgumentResolver())
            .setMessageConverters(Webdoppel.wandlerWieImBetrieb())
            .build();
  }

  @AfterEach
  void raeumeDieSitzungAb() {
    SecurityContextHolder.clearContext();
  }

  private String rumpfMit(final String bezeichnung, final String menge, final String zeitraum) {
    return """
        {"rechnungDatum":"2026-09-30","leistungszeitraum":"%s",
         "positionen":[{"angebotPositionId":101,"bezeichnung":"%s","menge":"%s"}]}
        """
        .formatted(zeitraum, bezeichnung, menge);
  }

  @Test
  void lesen_thenTheAnswerCarriesTheRechnungWithItsCalculatedValues() throws Exception {
    // Given — 80 Stunden zu 100,00 €: 8.000,00 netto, 19 Prozent, 9.520,00 brutto.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(Webdoppel.RECHNUNG))
        .andExpect(jsonPath("$.angebotId").value(Webdoppel.ANGEBOT))
        .andExpect(jsonPath("$.angebotTitel").value(Webdoppel.TITEL))
        .andExpect(jsonPath("$.firmaId").value(Webdoppel.FIRMA))
        .andExpect(jsonPath("$.firmaName").value(Webdoppel.FIRMENNAME))
        .andExpect(jsonPath("$.leistungszeitraum").value(Webdoppel.ZEITRAUM))
        .andExpect(jsonPath("$.zustand").value("ENTWURF"))
        .andExpect(jsonPath("$.nummer").doesNotExist())
        .andExpect(jsonPath("$.steuersatz").value(19.00))
        .andExpect(jsonPath("$.netto").value(8000.00))
        .andExpect(jsonPath("$.steuer").value(1520.00))
        .andExpect(jsonPath("$.brutto").value(9520.00));
  }

  @Test
  void lesen_withoutStorno_thenStornoGrundStornorechnungAndUrsprungAreNull() throws Exception {
    // Given
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.gestelltMitKopien("0001-2026", "10.00"), "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.zustand").value("GESTELLT"))
        .andExpect(jsonPath("$.stornoGrund").value(nullValue()))
        .andExpect(jsonPath("$.stornorechnung").value(nullValue()))
        .andExpect(jsonPath("$.ursprung").value(nullValue()));
  }

  @Test
  void lesen_aStornierteRechnung_thenItCarriesTheGrundAndNamesItsStornorechnung() throws Exception {
    // Given — Plan #514, E11: der Ursprung nennt die Stornorechnung mit Kennung, Nummer, Datum.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(
                Webdoppel.storniert("0001-2026", "10.00"),
                new Stornoangaben(
                    Webdoppel.STORNOGRUND,
                    new Rechnungsverweis(STORNORECHNUNG, "0002-2026", Webdoppel.STORNODATUM),
                    null)));

    // When / Then — der Zustand geht unveraendert als Text hinaus.
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.zustand").value("STORNIERT"))
        .andExpect(jsonPath("$.stornoGrund").value(Webdoppel.STORNOGRUND))
        .andExpect(jsonPath("$.stornorechnung.id").value(STORNORECHNUNG))
        .andExpect(jsonPath("$.stornorechnung.nummer").value("0002-2026"))
        .andExpect(jsonPath("$.stornorechnung.datum").exists())
        .andExpect(jsonPath("$.ursprung").value(nullValue()))
        .andExpect(jsonPath("$.brutto").value(1070.00));
  }

  @Test
  void lesen_aStornorechnung_thenItCarriesTheGrundNamesItsUrsprungAndCarriesAMinus()
      throws Exception {
    // Given — die Stornorechnung zu 0001-2026; der Grund kommt aus dem Ursprung (E10, E11).
    final var ursprung = Webdoppel.storniert("0001-2026", "10.00");
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(
                Webdoppel.stornorechnung(Webdoppel.RECHNUNG, ursprung, "0002-2026"),
                new Stornoangaben(
                    Webdoppel.STORNOGRUND,
                    null,
                    new Rechnungsverweis(URSPRUNG, "0001-2026", Webdoppel.RECHNUNGSDATUM))));

    // When / Then — Betraege mit Minus in derselben Schreibweise wie positive (fuehrendes -).
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.zustand").value("STORNORECHNUNG"))
        .andExpect(jsonPath("$.nummer").value("0002-2026"))
        .andExpect(jsonPath("$.stornoGrund").value(Webdoppel.STORNOGRUND))
        .andExpect(jsonPath("$.stornorechnung").value(nullValue()))
        .andExpect(jsonPath("$.ursprung.id").value(URSPRUNG))
        .andExpect(jsonPath("$.ursprung.nummer").value("0001-2026"))
        .andExpect(jsonPath("$.ursprung.datum").exists())
        .andExpect(jsonPath("$.netto").value(-1000.00))
        .andExpect(jsonPath("$.steuer").value(-70.00))
        .andExpect(jsonPath("$.brutto").value(-1070.00))
        .andExpect(content().string(containsString("\"brutto\":-1070.00")));
  }

  @Test
  void uebersicht_thenTheStornierteRechnungAndTheStornorechnungAreTwoZeilenWithTheirZustand()
      throws Exception {
    // Given — Kriterium 10: die Stornorechnung ist eine eigene Zeile mit negativem Betrag.
    final RechnungenUebersichtUseCase uebersicht = mock(RechnungenUebersichtUseCase.class);
    final MockMvc liste =
        MockMvcBuilders.standaloneSetup(
                new RechnungenController(uebersicht, mock(AbrechenbareAngeboteUseCase.class)))
            .build();
    when(uebersicht.rechnungen())
        .thenReturn(
            List.of(
                new Rechnungslistenzeile(
                    false,
                    STORNORECHNUNG,
                    "0002-2026",
                    Webdoppel.FIRMA,
                    Webdoppel.FIRMENNAME,
                    Webdoppel.STORNODATUM,
                    new BigDecimal("-1070.00"),
                    Rechnungszustand.STORNORECHNUNG,
                    true,
                    new Stornoangaben(
                        Webdoppel.STORNOGRUND,
                        null,
                        new Rechnungsverweis(URSPRUNG, "0001-2026", Webdoppel.RECHNUNGSDATUM)),
                    null,
                    false,
                    null,
                    null),
                new Rechnungslistenzeile(
                    false,
                    URSPRUNG,
                    "0001-2026",
                    Webdoppel.FIRMA,
                    Webdoppel.FIRMENNAME,
                    Webdoppel.RECHNUNGSDATUM,
                    new BigDecimal("1070.00"),
                    Rechnungszustand.STORNIERT,
                    true,
                    new Stornoangaben(
                        Webdoppel.STORNOGRUND,
                        new Rechnungsverweis(STORNORECHNUNG, "0002-2026", Webdoppel.STORNODATUM),
                        null),
                    LocalDate.of(2026, 10, 10),
                    false,
                    null,
                    null)));

    // When / Then
    liste
        .perform(get("/api/rechnungen"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rechnungen.length()").value(2))
        .andExpect(jsonPath("$.rechnungen[0].zustand").value("STORNORECHNUNG"))
        .andExpect(jsonPath("$.rechnungen[0].brutto").value(-1070.00))
        .andExpect(jsonPath("$.rechnungen[0].stornoGrund").value(Webdoppel.STORNOGRUND))
        .andExpect(jsonPath("$.rechnungen[0].ursprung.id").value(URSPRUNG))
        .andExpect(jsonPath("$.rechnungen[0].ursprung.nummer").value("0001-2026"))
        .andExpect(jsonPath("$.rechnungen[0].ursprung.datum").exists())
        .andExpect(jsonPath("$.rechnungen[0].stornorechnung").value(nullValue()))
        .andExpect(jsonPath("$.rechnungen[1].zustand").value("STORNIERT"))
        .andExpect(jsonPath("$.rechnungen[1].brutto").value(1070.00))
        .andExpect(jsonPath("$.rechnungen[1].stornoGrund").value(Webdoppel.STORNOGRUND))
        .andExpect(jsonPath("$.rechnungen[1].stornorechnung.id").value(STORNORECHNUNG))
        .andExpect(jsonPath("$.rechnungen[1].stornorechnung.nummer").value("0002-2026"))
        .andExpect(jsonPath("$.rechnungen[1].stornorechnung.datum").exists())
        .andExpect(jsonPath("$.rechnungen[1].ursprung").value(nullValue()))
        .andExpect(content().string(containsString("\"brutto\":-1070.00")));
  }

  @Test
  void abrechnung_thenTheKarteRechnungenShowsUrsprungAndStornorechnungAsTwoZeilen()
      throws Exception {
    // Given — Kriterium 14: beide je als eigene Zeile mit ihrem Zustand.
    final AbrechnungsstandUseCase abrechnungsstand = mock(AbrechnungsstandUseCase.class);
    final MockMvc karte =
        MockMvcBuilders.standaloneSetup(
                new AngebotRechnungenController(
                    mock(RechnungAnlegenUseCase.class), lesen, abrechnungsstand))
            .build();
    final var ursprung = Webdoppel.storniert("0001-2026", "10.00");
    when(abrechnungsstand.zu(Webdoppel.ANGEBOT))
        .thenReturn(
            new Angebotsabrechnung(
                List.of(),
                List.of(
                    new RechnungMitBetrag(
                        Webdoppel.stornorechnung(STORNORECHNUNG, ursprung, "0002-2026"),
                        new BigDecimal("-1070.00")),
                    new RechnungMitBetrag(ursprung, new BigDecimal("1070.00"))),
                BigDecimal.ZERO,
                true));

    // When / Then
    karte
        .perform(get("/api/angebote/" + Webdoppel.ANGEBOT + "/abrechnung"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rechnungen.length()").value(2))
        .andExpect(jsonPath("$.rechnungen[0].id").value(STORNORECHNUNG))
        .andExpect(jsonPath("$.rechnungen[0].nummer").value("0002-2026"))
        .andExpect(jsonPath("$.rechnungen[0].zustand").value("STORNORECHNUNG"))
        .andExpect(jsonPath("$.rechnungen[0].brutto").value(-1070.00))
        .andExpect(jsonPath("$.rechnungen[1].id").value(Webdoppel.RECHNUNG))
        .andExpect(jsonPath("$.rechnungen[1].zustand").value("STORNIERT"))
        .andExpect(jsonPath("$.rechnungen[1].brutto").value(1070.00))
        .andExpect(content().string(containsString("\"brutto\":-1070.00")));
  }

  @Test
  void lesen_thenEveryZeileCarriesTheStandOfItsAngebotsposition() throws Exception {
    // Given — 100 sind fremd abgerechnet, dieser Entwurf traegt 80: zusammen 20 zu viel.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "100.00"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.zeilen.length()").value(1))
        .andExpect(jsonPath("$.zeilen[0].angebotPositionId").value(Webdoppel.BERATUNG_ID))
        .andExpect(jsonPath("$.zeilen[0].bezeichnung").value("Beratung"))
        .andExpect(jsonPath("$.zeilen[0].einheit").value("STUNDE"))
        .andExpect(jsonPath("$.zeilen[0].einzelpreis").value(100.00))
        .andExpect(jsonPath("$.zeilen[0].angeboten").value(160.00))
        .andExpect(jsonPath("$.zeilen[0].abgerechnet").value(100.00))
        .andExpect(jsonPath("$.zeilen[0].offen").value(60.00))
        .andExpect(jsonPath("$.zeilen[0].menge").value(80.00))
        .andExpect(jsonPath("$.zeilen[0].ueberschreitung").value(20.00));
  }

  @Test
  void lesen_withAnAngebotWithoutTitel_thenAngebotTitelIsNull() throws Exception {
    // Given — Issue #327, Kriterium 7: das Angebot von vor #316 traegt keinen Titel.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "0", null));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.angebotId").value(Webdoppel.ANGEBOT))
        .andExpect(jsonPath("$.angebotTitel").value(nullValue()));
  }

  @Test
  void lesen_forAnEntwurf_thenZahlungszielAndBothCopiesAreAbsent() throws Exception {
    // Given — ein Entwurf traegt weder Zahlungsziel noch Kopien; sie entstehen mit dem Stellen.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.zahlungszielTage").doesNotExist())
        .andExpect(jsonPath("$.empfaenger").doesNotExist())
        .andExpect(jsonPath("$.absender").doesNotExist());
  }

  @Test
  void lesen_forAGestellteRechnungNotOverdue_thenFaelligAmAsDateAndTageUeberfaelligIsNull()
      throws Exception {
    // Given — Plan #587, E3: 30. September plus 14 Tage, nicht ueberfaellig.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.gestelltMitKopien("0001-2026", "80.00"), "0"));

    // When / Then — das Datum in der Form JJJJ-MM-TT, die Tage als null und nicht weggelassen.
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.faelligAm").value("2026-10-14"))
        .andExpect(jsonPath("$.ueberfaellig").value(false))
        .andExpect(jsonPath("$.tageUeberfaellig").value(nullValue()))
        .andExpect(content().string(containsString("\"tageUeberfaellig\":null")))
        .andExpect(jsonPath("$.bezahltAm").value(nullValue()));
  }

  @Test
  void lesen_forAnOverdueRechnung_thenUeberfaelligAndTheNumberOfDays() throws Exception {
    // Given — #507, Kriterium 7: seit 3 Tagen ueberfaellig.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansichtUeberfaellig(Webdoppel.gestelltMitKopien("0001-2026", "80.00"), 3L));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.faelligAm").value("2026-10-14"))
        .andExpect(jsonPath("$.ueberfaellig").value(true))
        .andExpect(jsonPath("$.tageUeberfaellig").value(3));
  }

  @Test
  void lesen_forABezahlteRechnung_thenBezahltAmAsDate() throws Exception {
    // Given — #507, Kriterium 13: die Seite nennt das Zahlungsdatum.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.bezahlt("0001-2026", "80.00"), "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bezahltAm").value("2026-10-12"))
        .andExpect(jsonPath("$.faelligAm").value("2026-10-14"))
        .andExpect(jsonPath("$.ueberfaellig").value(false));
  }

  @Test
  void lesen_forAnEntwurf_thenNoFaelligkeit() throws Exception {
    // Given — E9: ein Entwurf hat keine Faelligkeit.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.faelligAm").value(nullValue()))
        .andExpect(jsonPath("$.ueberfaellig").value(false))
        .andExpect(jsonPath("$.tageUeberfaellig").value(nullValue()));
  }

  @Test
  void lesen_forAGestellteRechnung_thenTheAnswerCarriesZahlungszielAndBothCopies()
      throws Exception {
    // Given — die Firma heisst heute anders als beim Stellen (Kriterium 14).
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.gestelltMitKopien("0001-2026", "80.00"), "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.nummer").value("0001-2026"))
        .andExpect(jsonPath("$.zahlungszielTage").value(14))
        .andExpect(jsonPath("$.firmaName").value("Adler Aktiengesellschaft"))
        .andExpect(jsonPath("$.empfaenger.firma").value("Adler Aktiengesellschaft"))
        .andExpect(jsonPath("$.empfaenger.strasse").value("Hauptstrasse 1"))
        .andExpect(jsonPath("$.empfaenger.plz").value("28195"))
        .andExpect(jsonPath("$.empfaenger.ort").value("Bremen"))
        .andExpect(jsonPath("$.empfaenger.land").value("Deutschland"))
        .andExpect(jsonPath("$.absender.name").value("Manfred Wolff"))
        .andExpect(jsonPath("$.absender.berufsbezeichnung").value("Softwarearchitekt"))
        .andExpect(jsonPath("$.absender.strasse").value("Am Deich 2"))
        .andExpect(jsonPath("$.absender.plz").value("28199"))
        .andExpect(jsonPath("$.absender.ort").value("Bremen"))
        .andExpect(jsonPath("$.absender.land").value("DE"))
        .andExpect(jsonPath("$.absender.email").value("post@example.org"))
        .andExpect(jsonPath("$.absender.telefon").value("0421 123456"))
        .andExpect(jsonPath("$.absender.steuernummer").value("75/123/45678"))
        .andExpect(jsonPath("$.absender.umsatzsteuerId").value("DE123456789"))
        .andExpect(
            jsonPath("$.absender.bankzeile")
                .value(
                    "Bankverbindung: Manfred Wolff · IBAN DE02 1203 0000 0000 2020 51"
                        + " · BIC BYLADEM1001"))
        .andExpect(jsonPath("$.absender.bankverbindung").doesNotExist())
        .andExpect(jsonPath("$.absender.webadresse").value("https://example.org"));
  }

  @Test
  void stellen_thenTheAnswerCarriesTheGestellteRechnung() throws Exception {
    // Given — gelesen wird derselbe Weg wie beim GET, damit beide dasselbe zeigen.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.gestelltMitKopien("0001-2026", "80.00"), "0"));

    // When / Then
    mockMvc
        .perform(post(PFAD + "/stellen").header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.zustand").value("GESTELLT"))
        .andExpect(jsonPath("$.nummer").value("0001-2026"));
    verify(stellen).stelle(Webdoppel.RECHNUNG, STAND, ANGEMELDET);
  }

  @Test
  void stellen_withoutAPosition_thenUnprocessable() throws Exception {
    // Given
    when(stellen.stelle(Webdoppel.RECHNUNG, STAND, ANGEMELDET))
        .thenThrow(new RechnungOhnePosition());

    // When / Then
    mockMvc
        .perform(post(PFAD + "/stellen").header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.detail").value(RechnungOhnePosition.MELDUNG));
    verifyNoInteractions(lesen);
  }

  @Test
  void stellen_atAGestellteRechnung_thenConflict() throws Exception {
    // Given
    when(stellen.stelle(Webdoppel.RECHNUNG, STAND, ANGEMELDET))
        .thenThrow(new RechnungszustandPasstNicht());

    // When / Then
    mockMvc
        .perform(post(PFAD + "/stellen").header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict());
    verifyNoInteractions(lesen);
  }

  @Test
  void stellen_withAnUnknownRechnung_thenNotFound() throws Exception {
    // Given
    when(stellen.stelle(Webdoppel.RECHNUNG, STAND, ANGEMELDET))
        .thenThrow(new RechnungNichtGefunden());

    // When / Then
    mockMvc
        .perform(post(PFAD + "/stellen").header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNotFound());
    verifyNoInteractions(lesen);
  }

  @Test
  void lesen_withAnUnknownRechnung_thenNotFound() throws Exception {
    // Given
    when(lesen.lese(Webdoppel.RECHNUNG)).thenThrow(new RechnungNichtGefunden());

    // When / Then
    mockMvc.perform(get(PFAD)).andExpect(status().isNotFound());
  }

  @Test
  void aendern_thenTheUseCaseSeesTheAngabenAndTheAnswerCarriesTheNewStand() throws Exception {
    // Given
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "0"));

    // When
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.netto").value(8000.00));

    // Then
    verify(aendern).aendere(eq(Webdoppel.RECHNUNG), daten.capture());
    assertThat(daten.getValue().leistungszeitraum()).isEqualTo(Webdoppel.ZEITRAUM);
    assertThat(daten.getValue().steuerbefreiung()).isNull();
    assertThat(daten.getValue().angaben())
        .singleElement()
        .satisfies(
            angabe -> assertThat(angabe.angebotPositionId()).isEqualTo(Webdoppel.BERATUNG_ID),
            angabe -> assertThat(angabe.bezeichnung()).isEqualTo("Beratung"),
            angabe -> assertThat(angabe.menge()).isEqualByComparingTo("80.00"));
  }

  @Test
  void aendern_withAMengeOfZero_thenItPassesThroughAndTheUseCaseDecides() throws Exception {
    // Given — 0 laesst die Position wegfallen; das entscheidet der Anwendungsfall, nicht die Form.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "0"));

    // When
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("Beratung", "0", Webdoppel.ZEITRAUM)))
        .andExpect(status().isOk());

    // Then
    verify(aendern).aendere(eq(Webdoppel.RECHNUNG), daten.capture());
    assertThat(daten.getValue().angaben())
        .extracting(Abrechnungsangabe::menge)
        .singleElement()
        .satisfies(menge -> assertThat(menge).isEqualByComparingTo("0"));
  }

  @Test
  void aendern_atAGestellteRechnung_thenConflict() throws Exception {
    // Given
    when(aendern.aendere(eq(Webdoppel.RECHNUNG), any()))
        .thenThrow(new RechnungszustandPasstNicht());

    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(RUMPF))
        .andExpect(status().isConflict());
    verifyNoInteractions(lesen);
  }

  @Test
  void aendern_withANegativeMenge_thenTheFieldIsNamed() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("Beratung", "-1.00", Webdoppel.ZEITRAUM)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors['positionen[0].menge']").isNotEmpty());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withThreeDecimalPlaces_thenTheFieldIsNamed() throws Exception {
    // When / Then — dieselbe Grenze wie numeric(12,2) im Schema.
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("Beratung", "1.005", Webdoppel.ZEITRAUM)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors['positionen[0].menge']").isNotEmpty());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withAnEmptyBezeichnung_thenTheFieldIsNamed() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("   ", "80.00", Webdoppel.ZEITRAUM)))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.fieldErrors['positionen[0].bezeichnung'][0]")
                .value(RechnungPositionRequest.BEZEICHNUNG_FEHLT));
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withABezeichnungOf301Characters_thenTheFieldIsNamed() throws Exception {
    // When / Then — dieselbe Grenze wie varchar(300) im Schema.
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("B".repeat(301), "80.00", Webdoppel.ZEITRAUM)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors['positionen[0].bezeichnung']").isNotEmpty());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withAnEmptyLeistungszeitraum_thenTheFieldIsNamed() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("Beratung", "80.00", "  ")))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.fieldErrors.leistungszeitraum[0]").value(RechnungRequest.ZEITRAUM_FEHLT));
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withALeistungszeitraumOf101Characters_thenTheFieldIsNamed() throws Exception {
    // When / Then — dieselbe Grenze wie varchar(100) im Schema.
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMit("Beratung", "80.00", "S".repeat(101))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.leistungszeitraum").isNotEmpty());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void loeschen_withTheCurrentStand_thenNoContentAndTheUseCaseSeesStandAndKonto() throws Exception {
    // When / Then
    mockMvc
        .perform(delete(PFAD).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNoContent());
    verify(loeschen).loesche(Webdoppel.RECHNUNG, STAND, ANGEMELDET);
  }

  @Test
  void loeschen_atAGestellteRechnung_thenConflict() throws Exception {
    // Given
    doThrow(new RechnungszustandPasstNicht())
        .when(loeschen)
        .loesche(Webdoppel.RECHNUNG, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(delete(PFAD).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict());
  }

  @Test
  void loeschen_withAnUnknownRechnung_thenNotFound() throws Exception {
    // Given
    doThrow(new RechnungNichtGefunden())
        .when(loeschen)
        .loesche(Webdoppel.RECHNUNG, STAND, ANGEMELDET);

    // When / Then
    mockMvc
        .perform(delete(PFAD).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNotFound());
  }

  @Test
  void aendern_withoutAPositionsliste_thenTheFieldIsNamed() throws Exception {
    // When / Then — die Liste darf leer sein, aber sie darf nicht fehlen.
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rechnungDatum\":\"2026-09-30\",\"leistungszeitraum\":\"Sept\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.positionen").isNotEmpty());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withAnEmptyPositionsliste_thenItPassesThrough() throws Exception {
    // Given — eine Rechnung ohne Position ist zulaessig (Kriterium 5).
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "0"));

    // When
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"rechnungDatum\":\"2026-09-30\",\"leistungszeitraum\":\"Sept\","
                        + "\"positionen\":[]}"))
        .andExpect(status().isOk());

    // Then
    verify(aendern).aendere(eq(Webdoppel.RECHNUNG), daten.capture());
    assertThat(daten.getValue().angaben()).isEmpty();
  }

  @Test
  void aendern_withoutARechnungDatum_thenTheFieldIsNamed() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"leistungszeitraum\":\"Sept\",\"positionen\":"
                        + "[{\"angebotPositionId\":101,\"bezeichnung\":\"B\",\"menge\":\"1\"}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.rechnungDatum").isNotEmpty());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withoutAnAngebotPositionId_thenTheFieldIsNamed() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"rechnungDatum\":\"2026-09-30\",\"leistungszeitraum\":\"Sept\","
                        + "\"positionen\":[{\"bezeichnung\":\"B\",\"menge\":\"1\"}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors['positionen[0].angebotPositionId']").isNotEmpty());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withoutAMenge_thenTheFieldIsNamed() throws Exception {
    // When / Then
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"rechnungDatum\":\"2026-09-30\",\"leistungszeitraum\":\"Sept\","
                        + "\"positionen\":[{\"angebotPositionId\":101,\"bezeichnung\":\"B\"}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors['positionen[0].menge']").isNotEmpty());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void dokument_thenTheAnswerCarriesThePdfWithItsStrictHeaders() throws Exception {
    // Given — dieselben Kopfzeilen wie bei den Anlagen am Angebot (Kriterium 24, E11).
    when(dokument.lese(Webdoppel.RECHNUNG)).thenReturn(Webdoppel.dokument("0001-2026"));

    // When / Then
    mockMvc
        .perform(get(PFAD + "/dokument"))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_PDF))
        .andExpect(content().bytes(Webdoppel.PDF.clone()))
        .andExpect(
            header()
                .string(
                    HttpHeaders.CONTENT_DISPOSITION,
                    "attachment; filename=\"Rechnung-0001-2026.pdf\";"
                        + " filename*=UTF-8''Rechnung-0001-2026.pdf"))
        .andExpect(header().string("Content-Security-Policy", "sandbox"))
        .andExpect(
            header().string(HttpHeaders.CONTENT_LENGTH, String.valueOf(Webdoppel.PDF.length)));
  }

  @Test
  void dokument_withASlashInTheNummer_thenTheDateinameCarriesAHyphen() throws Exception {
    // Given — „2026/3" ist mit einem eigenen Muster eine gueltige Nummer; im Dateinamen waere der
    // Schraegstrich ein Pfadtrenner.
    when(dokument.lese(Webdoppel.RECHNUNG)).thenReturn(Webdoppel.dokument("2026/3"));

    // When / Then
    mockMvc
        .perform(get(PFAD + "/dokument"))
        .andExpect(status().isOk())
        .andExpect(
            header()
                .string(
                    HttpHeaders.CONTENT_DISPOSITION,
                    "attachment; filename=\"Rechnung-2026-3.pdf\";"
                        + " filename*=UTF-8''Rechnung-2026-3.pdf"));
  }

  @Test
  void dokument_atAnEntwurf_thenConflict() throws Exception {
    // Given — ein Entwurf traegt kein Dokument.
    when(dokument.lese(Webdoppel.RECHNUNG)).thenThrow(new RechnungszustandPasstNicht());

    // When / Then
    mockMvc.perform(get(PFAD + "/dokument")).andExpect(status().isConflict());
  }

  @Test
  void dokument_withAnUnknownRechnung_thenNotFound() throws Exception {
    // Given
    when(dokument.lese(Webdoppel.RECHNUNG)).thenThrow(new RechnungNichtGefunden());

    // When / Then
    mockMvc.perform(get(PFAD + "/dokument")).andExpect(status().isNotFound());
  }

  @Test
  void zustand_toBezahlt_thenTheUseCaseSeesTheTargetAndTheAnswerCarriesTheNewStand()
      throws Exception {
    // Given — gelesen wird derselbe Weg wie beim GET, damit beide dasselbe zeigen.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.bezahlt("0001-2026", "80.00"), "0"));

    // When / Then
    mockMvc
        .perform(
            put(PFAD + "/zustand")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zustand\":\"BEZAHLT\",\"bezahltAm\":\"2026-10-12\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.zustand").value("BEZAHLT"))
        .andExpect(jsonPath("$.nummer").value("0001-2026"));
    verify(zustand)
        .setze(
            Webdoppel.RECHNUNG,
            Rechnungszustand.BEZAHLT,
            LocalDate.of(2026, 10, 12),
            STAND,
            ANGEMELDET);
  }

  @Test
  void zustand_withoutAPaymentDate_thenTheUseCaseSeesNoneAndNoBeanValidationStepsIn()
      throws Exception {
    // Given — Plan #587, E5: das Datum prueft der Anwendungsfall nach der Version, nicht der Rumpf.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.gestelltMitKopien("0001-2026", "80.00"), "0"));

    // When / Then
    mockMvc
        .perform(
            put(PFAD + "/zustand")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zustand\":\"ABGESCHRIEBEN\"}"))
        .andExpect(status().isOk());
    verify(zustand)
        .setze(Webdoppel.RECHNUNG, Rechnungszustand.ABGESCHRIEBEN, null, STAND, ANGEMELDET);
  }

  @Test
  void zustand_withAnImpossiblePaymentDate_thenUnprocessableAtBezahltAm() throws Exception {
    // Given — #507, Kriterium 12: die Rueckfrage sagt am Feld, warum.
    when(zustand.setze(
            Webdoppel.RECHNUNG,
            Rechnungszustand.BEZAHLT,
            LocalDate.of(2099, 1, 1),
            STAND,
            ANGEMELDET))
        .thenThrow(new ZahlungsdatumAusserhalb(ZahlungsdatumAusserhalb.MELDUNG_ZUKUNFT));

    // When / Then
    mockMvc
        .perform(
            put(PFAD + "/zustand")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zustand\":\"BEZAHLT\",\"bezahltAm\":\"2099-01-01\"}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.detail").value(ZahlungsdatumAusserhalb.MELDUNG_ZUKUNFT))
        .andExpect(
            jsonPath("$.fieldErrors.bezahltAm[0]").value(ZahlungsdatumAusserhalb.MELDUNG_ZUKUNFT));
    verifyNoInteractions(lesen);
  }

  @Test
  void zustand_withAnUnknownValue_thenBadRequest() throws Exception {
    // Given — was kein Zustand ist, laesst sich nicht wandeln; der Rumpf ist fehlerhaft.
    mockMvc
        .perform(
            put(PFAD + "/zustand")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zustand\":\"MAHNUNG\"}"))
        .andExpect(status().isBadRequest());

    // Then
    verifyNoInteractions(zustand, lesen);
  }

  @Test
  void zustand_withoutAZustand_thenTheFieldIsNamed() throws Exception {
    // Given — ohne Ziel gibt es keinen Uebergang.
    mockMvc
        .perform(
            put(PFAD + "/zustand")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.zustand").isArray());

    // Then
    verifyNoInteractions(zustand, lesen);
  }

  @Test
  void zustand_atAnEntwurf_thenConflict() throws Exception {
    // Given — von ENTWURF aus fuehrt kein Weg; das entscheidet die Domaene.
    when(zustand.setze(Webdoppel.RECHNUNG, Rechnungszustand.BEZAHLT, null, STAND, ANGEMELDET))
        .thenThrow(new RechnungszustandPasstNicht());

    // When / Then
    mockMvc
        .perform(
            put(PFAD + "/zustand")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zustand\":\"BEZAHLT\"}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value(RechnungszustandPasstNicht.MELDUNG));
    verifyNoInteractions(lesen);
  }

  @Test
  void zustand_towardsEntwurf_thenConflict() throws Exception {
    // Given — die Festschreibung wird nicht zurueckgenommen; kein Formfehler, ein Zustandsfehler.
    when(zustand.setze(Webdoppel.RECHNUNG, Rechnungszustand.ENTWURF, null, STAND, ANGEMELDET))
        .thenThrow(new RechnungszustandPasstNicht());

    // When / Then
    mockMvc
        .perform(
            put(PFAD + "/zustand")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zustand\":\"ENTWURF\"}"))
        .andExpect(status().isConflict());
    verifyNoInteractions(lesen);
  }

  @Test
  void zustand_withAnUnknownRechnung_thenNotFound() throws Exception {
    // Given
    when(zustand.setze(Webdoppel.RECHNUNG, Rechnungszustand.ABGESCHRIEBEN, null, STAND, ANGEMELDET))
        .thenThrow(new RechnungNichtGefunden());

    // When / Then
    mockMvc
        .perform(
            put(PFAD + "/zustand")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"zustand\":\"ABGESCHRIEBEN\"}"))
        .andExpect(status().isNotFound());
    verifyNoInteractions(lesen);
  }

  @Test
  void stornieren_thenTheAnswerCarriesTheUrsprungWithItsStornorechnung() throws Exception {
    // Given — Plan #514, E11: Die Antwort ist die Rechnung, an der storniert wurde.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(
                Webdoppel.storniert("0001-2026", "10.00"),
                new Stornoangaben(
                    Webdoppel.STORNOGRUND,
                    new Rechnungsverweis(STORNORECHNUNG, "0002-2026", Webdoppel.STORNODATUM),
                    null)));

    // When / Then
    mockMvc
        .perform(
            post(PFAD + "/storno")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"grund\":\"" + Webdoppel.STORNOGRUND + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(Webdoppel.RECHNUNG))
        .andExpect(jsonPath("$.zustand").value("STORNIERT"))
        .andExpect(jsonPath("$.stornoGrund").value(Webdoppel.STORNOGRUND))
        .andExpect(jsonPath("$.stornorechnung.id").value(STORNORECHNUNG))
        .andExpect(jsonPath("$.stornorechnung.nummer").value("0002-2026"));
    verify(storno).storniere(Webdoppel.RECHNUNG, Webdoppel.STORNOGRUND, STAND, ANGEMELDET);
  }

  @Test
  void stornieren_withoutARumpf_thenItIsStorniertWithoutAGrund() throws Exception {
    // Given — der Grund ist freiwillig; ein fehlender Rumpf heisst „ohne Grund".
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(Webdoppel.storniert("0001-2026", "10.00"), Stornoangaben.KEINE));

    // When / Then
    mockMvc
        .perform(post(PFAD + "/storno").header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isOk());
    verify(storno).storniere(eq(Webdoppel.RECHNUNG), isNull(), eq(STAND), eq(ANGEMELDET));
  }

  @Test
  void stornieren_withAGrundOf2000Characters_thenItPassesThrough() throws Exception {
    // Given
    final String grund = "x".repeat(2000);
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(Webdoppel.storniert("0001-2026", "10.00"), Stornoangaben.KEINE));

    // When / Then
    mockMvc
        .perform(
            post(PFAD + "/storno")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"grund\":\"" + grund + "\"}"))
        .andExpect(status().isOk());
    verify(storno).storniere(Webdoppel.RECHNUNG, grund, STAND, ANGEMELDET);
  }

  @Test
  void stornieren_withAGrundOf2001Characters_thenTheFieldIsNamedAndNothingIsStorniert()
      throws Exception {
    // When / Then
    mockMvc
        .perform(
            post(PFAD + "/storno")
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"grund\":\"" + "x".repeat(2001) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.grund").isNotEmpty());
    verify(storno, never()).storniere(anyLong(), any(), anyLong(), anyLong());
    verifyNoInteractions(lesen);
  }

  @Test
  void stornieren_atARechnungThatIsNotGestellt_thenConflict() throws Exception {
    // Given — eine bezahlte Rechnung geht zuerst zurueck auf gestellt (#509, Stand 2).
    when(storno.storniere(Webdoppel.RECHNUNG, null, STAND, ANGEMELDET))
        .thenThrow(new RechnungszustandPasstNicht());

    // When / Then
    mockMvc
        .perform(post(PFAD + "/storno").header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict());
    verifyNoInteractions(lesen);
  }

  @Test
  void stornieren_withAnUnknownRechnung_thenNotFound() throws Exception {
    // Given
    when(storno.storniere(Webdoppel.RECHNUNG, null, STAND, ANGEMELDET))
        .thenThrow(new RechnungNichtGefunden());

    // When / Then
    mockMvc
        .perform(post(PFAD + "/storno").header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isNotFound());
    verifyNoInteractions(lesen);
  }

  /** Die Anfrage des Wegs, noch ohne {@code If-Match}. */
  private static MockHttpServletRequestBuilder anfrageZu(final String weg) {
    return switch (weg) {
      case "aendern" -> put(PFAD).contentType(MediaType.APPLICATION_JSON).content(RUMPF);
      case "stellen" -> post(PFAD + "/stellen");
      case "zustand" ->
          put(PFAD + "/zustand")
              .contentType(MediaType.APPLICATION_JSON)
              .content("{\"zustand\":\"BEZAHLT\"}");
      case "loeschen" -> delete(PFAD);
      case "stornieren" ->
          post(PFAD + "/storno")
              .contentType(MediaType.APPLICATION_JSON)
              .content("{\"grund\":\"falscher Empfänger\"}");
      default -> throw new IllegalArgumentException(weg);
    };
  }

  /** Der Anwendungsfall des Wegs wirft den Konflikt — mit Stand und Konto aus der Anfrage. */
  private void wirftKonflikt(final String weg) {
    wirft(weg, new RechnungGeaendert(ANNA, ANGEMELDET, ANNAS_AENDERUNG));
  }

  /** Der Anwendungsfall des Wegs wirft den genannten Konflikt. */
  private void wirft(final String weg, final Bearbeitungskonflikt konflikt) {
    switch (weg) {
      case "aendern" -> when(aendern.aendere(eq(Webdoppel.RECHNUNG), any())).thenThrow(konflikt);
      case "stellen" ->
          when(stellen.stelle(Webdoppel.RECHNUNG, STAND, ANGEMELDET)).thenThrow(konflikt);
      case "zustand" ->
          when(zustand.setze(Webdoppel.RECHNUNG, Rechnungszustand.BEZAHLT, null, STAND, ANGEMELDET))
              .thenThrow(konflikt);
      case "loeschen" ->
          doThrow(konflikt).when(loeschen).loesche(Webdoppel.RECHNUNG, STAND, ANGEMELDET);
      case "stornieren" ->
          when(storno.storniere(Webdoppel.RECHNUNG, "falscher Empfänger", STAND, ANGEMELDET))
              .thenThrow(konflikt);
      default -> throw new IllegalArgumentException(weg);
    }
  }

  /** Prueft, dass der Anwendungsfall des Wegs Stand und Konto bekommen hat. */
  private void bekamStandUndKonto(final String weg) {
    switch (weg) {
      case "aendern" -> {
        verify(aendern).aendere(eq(Webdoppel.RECHNUNG), daten.capture());
        assertThat(daten.getValue().version()).isEqualTo(STAND);
        assertThat(daten.getValue().geaendertVon()).isEqualTo(ANGEMELDET);
      }
      case "stellen" -> verify(stellen).stelle(Webdoppel.RECHNUNG, STAND, ANGEMELDET);
      case "zustand" ->
          verify(zustand)
              .setze(Webdoppel.RECHNUNG, Rechnungszustand.BEZAHLT, null, STAND, ANGEMELDET);
      case "stornieren" ->
          verify(storno).storniere(Webdoppel.RECHNUNG, "falscher Empfänger", STAND, ANGEMELDET);
      default -> throw new IllegalArgumentException(weg);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"aendern", "stellen", "zustand", "stornieren", "loeschen"})
  void schreibenderWeg_withoutIfMatch_thenAnswers428AndChangesNothing(final String weg)
      throws Exception {
    // Given — E3: Ohne vorgelegten Stand wird nicht geschrieben; ein freiwilliger Kopf waere ein
    // stilles Loch im Schutz.

    // When / Then
    mockMvc
        .perform(anfrageZu(weg))
        .andExpect(status().isPreconditionRequired())
        .andExpect(jsonPath("$.detail").value(Bedingungskopf.MELDUNG));
    verifyNoInteractions(aendern, stellen, zustand, storno, loeschen, lesen);
  }

  @ParameterizedTest
  @ValueSource(strings = {"aendern", "stellen", "zustand", "stornieren", "loeschen"})
  void schreibenderWeg_withAnOutdatedStand_thenAnswers409WithTheConflict(final String weg)
      throws Exception {
    // Given — #411, Szenario „Rechnung auf veraltetem Stand stellen": Anna hat inzwischen
    // geaendert.
    wirftKonflikt(weg);

    // When / Then
    mockMvc
        .perform(anfrageZu(weg).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("veraltet"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Anna"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-09-30T08:42:00Z"))
        .andExpect(jsonPath("$.konflikt.eigenesFenster").value(false));
    verifyNoInteractions(lesen);
  }

  @ParameterizedTest
  @ValueSource(strings = {"aendern", "stellen", "zustand", "stornieren"})
  void schreibenderWeg_withTheCurrentStand_thenAnswers200WithTheRaisedVersion(final String weg)
      throws Exception {
    // Given — #411, Kriterium 8: Auf dem aktuellen Stand geht der Schritt unveraendert durch; die
    // Antwort traegt den erhoehten Stand, den die Maske beim naechsten Schritt vorlegt.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(Webdoppel.aufStand(Webdoppel.entwurf("80.00"), STAND + 1), "0"));

    // When
    mockMvc
        .perform(anfrageZu(weg).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(STAND + 1));

    // Then
    bekamStandUndKonto(weg);
  }

  @ParameterizedTest
  @ValueSource(strings = {"aendern", "stellen", "zustand", "stornieren", "loeschen"})
  void schreibenderWeg_atADeletedRechnung_thenAnswers409AsGeloescht(final String weg)
      throws Exception {
    // Given — #411, Kriterium 6; Plan #415, E16: Anna hat den Entwurf inzwischen geloescht.
    wirft(weg, new RechnungGeloescht(ANNA, ANGEMELDET, ANNAS_AENDERUNG));

    // When / Then
    mockMvc
        .perform(anfrageZu(weg).header(HttpHeaders.IF_MATCH, VORGELEGT))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.konflikt.art").value("gelöscht"))
        .andExpect(jsonPath("$.konflikt.geaendertVon").value("Anna"))
        .andExpect(jsonPath("$.konflikt.geaendertAm").value("2026-09-30T08:42:00Z"))
        .andExpect(jsonPath("$.konflikt.eigenesFenster").value(false));
    verifyNoInteractions(lesen);
  }

  // --- Rechnung ohne Mehrwertsteuer: die Wahl am Entwurf (Plan #544, E3, E13, E14) ---

  /** Der Rumpf der Maske mit einer Wahl der Mehrwertsteuer. */
  private static String rumpfMitWahl(final String wahl) {
    return """
        {"rechnungDatum":"2026-09-30","leistungszeitraum":"September 2026",
         "steuerbefreiung":"%s",
         "positionen":[{"angebotPositionId":101,"bezeichnung":"Beratung","menge":"80.00"}]}
        """
        .formatted(wahl);
  }

  @Test
  void aendern_withASteuerbefreiung_thenTheUseCaseSeesTheWahl() throws Exception {
    // Given
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(
                Webdoppel.entwurfOhneMehrwertsteuer(Steuerbefreiung.AUSSERHALB_EU, "80.00"), "0"));

    // When
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitWahl("AUSSERHALB_EU")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.steuerbefreiung").value("AUSSERHALB_EU"));

    // Then
    verify(aendern).aendere(eq(Webdoppel.RECHNUNG), daten.capture());
    assertThat(daten.getValue().steuerbefreiung()).isEqualTo(Steuerbefreiung.AUSSERHALB_EU);
  }

  @Test
  void aendern_withAnUnknownSteuerbefreiung_thenBadRequestAndNothingIsChanged() throws Exception {
    // Given — eine feste Liste ohne freien Text (#542, Geklaerter Stand 2).
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitWahl("NULLSATZ")))
        .andExpect(status().isBadRequest());

    // Then
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withKleinunternehmer_thenBadRequestWithTheMessageAtTheFieldAndNothingIsChanged()
      throws Exception {
    // Given — Plan #608, E6: die Betriebsart ist kein Grund; die API wehrt sie am Entwurf ab.
    mockMvc
        .perform(
            put(PFAD)
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitWahl("KLEINUNTERNEHMER")))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.fieldErrors.steuerbefreiung[0]")
                .value(SteuerbefreiungWaehlbarConstraint.MELDUNG));

    // Then
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void lesen_anEntwurfWithAGrund_thenTheAnswerCarriesWahlHinweisAndEinstellungssatz()
      throws Exception {
    // Given — 80 Stunden zu 100,00 EUR, ohne Mehrwertsteuer: brutto gleich netto (#542, Krit. 2).
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(
                Webdoppel.entwurfOhneMehrwertsteuer(Steuerbefreiung.BILDUNGSLEISTUNG, "80.00"),
                "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.steuerbefreiung").value("BILDUNGSLEISTUNG"))
        .andExpect(jsonPath("$.steuerhinweis").value("Steuerfrei nach § 4 Nr. 21 UStG"))
        .andExpect(jsonPath("$.einstellungssatzInHundertsteln").value(1900))
        .andExpect(jsonPath("$.steuersatz").value(0))
        .andExpect(jsonPath("$.netto").value(8000.00))
        .andExpect(jsonPath("$.steuer").value(0))
        .andExpect(jsonPath("$.brutto").value(8000.00));
  }

  @Test
  void lesen_anEntwurfWithoutAGrund_thenWahlAndHinweisAreNullAndTheEinstellungssatzComesAlong()
      throws Exception {
    // Given
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.entwurf("80.00"), "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.steuerbefreiung").value(nullValue()))
        .andExpect(jsonPath("$.steuerhinweis").value(nullValue()))
        .andExpect(jsonPath("$.einstellungssatzInHundertsteln").value(1900))
        .andExpect(jsonPath("$.kleinunternehmer").value(false))
        .andExpect(jsonPath("$.steuersatz").value(19.00));
  }

  @Test
  void lesen_anEntwurfWithAGrundInTheKleinunternehmerBetrieb_thenTheAnswerCarriesTheSchalter()
      throws Exception {
    // Given — Plan #608, E5: die Maske erfaehrt die Betriebsart ueber die Antwort; die Wahl des
    // Entwurfs bleibt, gerechnet wird mit 0 (E4).
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansichtImKleinunternehmerBetrieb(
                Webdoppel.entwurfOhneMehrwertsteuer(Steuerbefreiung.GESCHAEFTSKUNDE_EU, "80.00")));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kleinunternehmer").value(true))
        .andExpect(jsonPath("$.steuerbefreiung").value("GESCHAEFTSKUNDE_EU"))
        .andExpect(jsonPath("$.einstellungssatzInHundertsteln").value(1900))
        .andExpect(jsonPath("$.steuersatz").value(0))
        .andExpect(jsonPath("$.steuer").value(0))
        .andExpect(jsonPath("$.brutto").value(8000.00));
  }

  @Test
  void lesen_anEntwurfWithoutAGrundInTheKleinunternehmerBetrieb_thenItRechnetWithZero()
      throws Exception {
    // Given — #556, Kriterium 3: der Entwurf rechnet ohne Mehrwertsteuer.
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansichtImKleinunternehmerBetrieb(Webdoppel.entwurf("80.00")));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kleinunternehmer").value(true))
        .andExpect(jsonPath("$.steuerbefreiung").value(nullValue()))
        .andExpect(jsonPath("$.steuersatz").value(0))
        .andExpect(jsonPath("$.netto").value(8000.00))
        .andExpect(jsonPath("$.brutto").value(8000.00));
  }

  @Test
  void lesen_aGestellteRechnungWithAGrund_thenTheFestgeschriebeneHinweisAndTheUmsatzsteuerId()
      throws Exception {
    // Given — gestellt an den Kunden in Oesterreich (#542, Kriterien 4, 8, 9).
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(
                Webdoppel.gestelltOhneMehrwertsteuer(
                    Steuerbefreiung.GESCHAEFTSKUNDE_EU, "0001-2026", "80.00"),
                "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.steuerbefreiung").value("GESCHAEFTSKUNDE_EU"))
        .andExpect(
            jsonPath("$.steuerhinweis")
                .value("Steuerschuldnerschaft des Leistungsempfängers (Reverse Charge)"))
        .andExpect(jsonPath("$.steuersatz").value(0))
        .andExpect(jsonPath("$.brutto").value(8000.00))
        .andExpect(jsonPath("$.empfaenger.umsatzsteuerId").value("ATU12345678"));
  }

  @Test
  void lesen_aGestellteRechnungWhoseFestgeschriebenerHinweisDiffers_thenTheFestgeschriebeneWins()
      throws Exception {
    // Given — der beim Stellen festgeschriebene Hinweis weicht vom heutigen Text des Grundes ab
    // (Issue #566): Die Antwort zeigt den festgeschriebenen, nicht den aus der Wahl abgeleiteten.
    final Rechnung g =
        Webdoppel.gestelltOhneMehrwertsteuer(
            Steuerbefreiung.GESCHAEFTSKUNDE_EU, "0001-2026", "80.00");
    final Rechnung festgeschrieben =
        new Rechnung(
            g.id(),
            g.angebotId(),
            g.zustand(),
            g.rechnungDatum(),
            g.leistungszeitraum(),
            g.positionen(),
            g.nummer(),
            g.steuersatz(),
            g.zahlungszielTage(),
            g.gestelltAm(),
            g.pdfSchluessel(),
            g.empfaenger(),
            g.absender(),
            g.createdAt(),
            g.updatedAt(),
            g.version(),
            g.geaendertVon(),
            g.geloeschtAm(),
            g.geloeschtVon(),
            g.stornoZuId(),
            g.stornoGrund(),
            g.steuerbefreiung(),
            "Hinweis in der Fassung beim Stellen",
            null);
    when(lesen.lese(Webdoppel.RECHNUNG)).thenReturn(Webdoppel.ansicht(festgeschrieben, "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.steuerbefreiung").value("GESCHAEFTSKUNDE_EU"))
        .andExpect(jsonPath("$.steuerhinweis").value("Hinweis in der Fassung beim Stellen"));
  }

  @Test
  void lesen_aGestellteRechnungWithoutUmsatzsteuerId_thenItIsNull() throws Exception {
    // Given
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(Webdoppel.ansicht(Webdoppel.gestelltMitKopien("0001-2026", "80.00"), "0"));

    // When / Then
    mockMvc
        .perform(get(PFAD))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.empfaenger.umsatzsteuerId").value(nullValue()))
        .andExpect(jsonPath("$.steuerhinweis").value(nullValue()));
  }

  @Test
  void aendern_withASteuerbefreiungAsReadOnly_thenForbiddenAndNothingIsChanged() throws Exception {
    // Given — #542, Kriterium 13: ReadOnly sieht die Wahl, aendert sie aber nicht (E14).
    final MockMvc mitRegel = mitZugangsregel(Role.READ_ONLY);

    // When / Then
    mitRegel
        .perform(
            put(PFAD)
                .cookie(sitzung())
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitWahl("GESCHAEFTSKUNDE_EU")))
        .andExpect(status().isForbidden());
    verifyNoInteractions(aendern, lesen);
  }

  @Test
  void aendern_withASteuerbefreiungAsEmployee_thenOkAndTheUseCaseSeesTheWahl() throws Exception {
    // Given — C-Level und Employee duerfen Rechnungen bearbeiten (E14).
    final MockMvc mitRegel = mitZugangsregel(Role.EMPLOYEE);
    when(lesen.lese(Webdoppel.RECHNUNG))
        .thenReturn(
            Webdoppel.ansicht(
                Webdoppel.entwurfOhneMehrwertsteuer(Steuerbefreiung.GESCHAEFTSKUNDE_EU, "80.00"),
                "0"));

    // When
    mitRegel
        .perform(
            put(PFAD)
                .cookie(sitzung())
                .header(HttpHeaders.IF_MATCH, VORGELEGT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rumpfMitWahl("GESCHAEFTSKUNDE_EU")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.steuerbefreiung").value("GESCHAEFTSKUNDE_EU"));

    // Then — das handelnde Konto ist das der Sitzung.
    verify(aendern).aendere(eq(Webdoppel.RECHNUNG), daten.capture());
    assertThat(daten.getValue().steuerbefreiung()).isEqualTo(Steuerbefreiung.GESCHAEFTSKUNDE_EU);
    assertThat(daten.getValue().geaendertVon()).isEqualTo(ANGEMELDET);
  }

  private static AuthProperties schalter() {
    return new AuthProperties(
        GEHEIMNIS,
        LAUFZEIT,
        SITZUNGSCOOKIE,
        true,
        10,
        Duration.ofMinutes(15),
        5,
        Duration.ofHours(1),
        10,
        Duration.ofHours(24),
        Duration.ofMinutes(10),
        5,
        List.of());
  }

  private static Clock uhr() {
    return Clock.fixed(JETZT, ZoneOffset.UTC);
  }

  /** Das Sitzungscookie des angemeldeten Kontos, signiert wie im Betrieb. */
  private static Cookie sitzung() {
    return new Cookie(
        SITZUNGSCOOKIE,
        new SessionTokenCodec(schalter(), uhr()).encode(ANGEMELDET, 0, JETZT, LAUFZEIT));
  }

  /*
   * Derselbe Controller hinter der echten Zugangsregel (SecurityConfig): Die Rolle kommt wie im
   * Betrieb aus dem Konto der Sitzung. Der Rest des Tests prueft die Uebersetzung ohne Regel; dass
   * die Regel jeden schreibenden Weg erfasst, weist RollenZugangIT gegen den laufenden Server nach.
   */
  private MockMvc mitZugangsregel(final Role rolle) {
    final AccountRepository konten = mock(AccountRepository.class);
    when(konten.findById(ANGEMELDET))
        .thenReturn(Optional.of(Konten.mit(ANGEMELDET, "anna@example.org", rolle, true, 0, JETZT)));
    final GenericWebApplicationContext kontext =
        new GenericWebApplicationContext(new MockServletContext());
    AnnotationConfigUtils.registerAnnotationConfigProcessors(kontext);
    kontext.registerBean(AuthProperties.class, RechnungControllerTest::schalter);
    kontext.registerBean(Clock.class, RechnungControllerTest::uhr);
    kontext.registerBean(SessionTokens.class, () -> new SessionTokenCodec(schalter(), uhr()));
    kontext.registerBean(AccountRepository.class, () -> konten);
    kontext.registerBean(SessionCookieFactory.class, SessionCookieFactory::new);
    kontext.registerBean(VerbotenAntwort.class, () -> new VerbotenAntwort(new ObjectMapper()));
    kontext.registerBean(
        MailProperties.class,
        () -> new MailProperties(false, "no-reply@fbcrm.local", "https://localhost"));
    kontext.registerBean(OperationsProperties.class, () -> new OperationsProperties(false));
    kontext.registerBean(ObjectMapper.class, () -> new ObjectMapper());
    kontext.registerBean(
        RechnungController.class,
        () -> new RechnungController(lesen, aendern, loeschen, stellen, zustand, storno, dokument));
    kontext.registerBean(
        GlobalExceptionHandler.class, () -> new GlobalExceptionHandler(konto -> Optional.empty()));
    kontext.registerBean(BedingungskopfKonfiguration.class);
    kontext.registerBean(Webschicht.class);
    kontext.registerBean(SecurityConfig.class);
    kontext.refresh();
    return MockMvcBuilders.webAppContextSetup(kontext)
        .addFilters(kontext.getBean("springSecurityFilterChain", Filter.class))
        .build();
  }

  /** Spring MVC ohne Spring Boot — genug fuer Controller, Advice und Argumentaufloeser. */
  @Configuration
  @EnableWebMvc
  static class Webschicht {}
}
