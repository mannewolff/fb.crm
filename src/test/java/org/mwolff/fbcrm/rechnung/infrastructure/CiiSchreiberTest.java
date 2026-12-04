package org.mwolff.fbcrm.rechnung.infrastructure;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung.AUSSERHALB_EU;
import static org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung.BILDUNGSLEISTUNG;
import static org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung.GESCHAEFTSKUNDE_EU;
import static org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung.KLEINUNTERNEHMER;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.namespace.NamespaceContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.common.Iban;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Kaeufer;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Position;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Verkaeufer;
import org.mwolff.fbcrm.rechnung.application.Stornobezug;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.w3c.dom.Document;
import org.xml.sax.SAXException;

/**
 * Der Schreiber der E-Rechnung gegen die Norm: aus den Daten einer gestellten Rechnung wird CII
 * D16B nach EN 16931 (Plan #461, E1, E6 bis E9).
 *
 * <p>Zweierlei wird geprueft. Der Validator der KoSIT ({@link KositPruefung}) sagt, ob die XML die
 * Regeln der Norm besteht — fuer drei Rechnungen, die zusammen jede Abzweigung des Schreibers
 * nehmen (fachliche Quelle #460, Kriterium 2). Per XPath wird abgelesen, dass jede Angabe an ihrer
 * Stelle steht und dieselbe ist, die auf dem Dokument steht (Kriterium 3): Die Norm verlangt nur
 * einen Teil der Felder, und eine fehlende freiwillige Angabe bemerkte der Validator nicht.
 *
 * <p>Die Stornorechnung (Plan #514, E7, E8) erkennt der Schreiber allein am {@link Stornobezug}:
 * Sie traegt die Belegart 384, den Bezug auf die Ursprungsrechnung und keine Zahlungsbedingung,
 * ihre Mengen und Betraege stehen negativ, der Einzelpreis positiv.
 *
 * <p>Ohne Mehrwertsteuer (Plan #544, E10) traegt jede Rechnung die Steuerkategorie ihres Grundes:
 * {@code AE}, {@code O} oder {@code E}. Der Validator prueft je Kategorie, bei {@code O} mit nur
 * Steuernummer, nur USt-IdNr. und beiden, weil dort die USt-IdNr. nicht als {@code VA} stehen darf
 * (BR-O-02) und trotzdem eine Kennung des Verkaeufers verlangt ist (BR-CO-26).
 *
 * <p>Die Betriebsart Kleinunternehmer (Plan #608, E8) traegt die Kategorie {@code E} mit dem
 * Hinweis nach § 19 UStG als Befreiungsgrund und ohne Code. Der Validator prueft sie mit nur
 * Steuernummer, nur USt-IdNr. und beiden, weil der Kleinunternehmer jede der drei fuehren darf.
 */
class CiiSchreiberTest {

  private static final LocalDate DATUM = LocalDate.of(2026, 10, 1);

  private static final Anschrift EIGENE_ANSCHRIFT =
      new Anschrift("Am Deich 2", "28199", "Bremen", "Deutschland");

  private static final Kaeufer KUNDE =
      new Kaeufer(
          "Müller & Söhne GmbH",
          new Anschrift("Hauptstraße 1", "20095", "Hamburg", "Deutschland"),
          "DE",
          null);

  private static final Iban IBAN = Iban.aus("DE89 3704 0044 0532 0130 00");

  /** Mit USt-IdNr. und Steuernummer, mit BIC, drei Einheiten und einem Leistungszeitraum. */
  private static final ERechnungsdaten MIT_UST_ID =
      new ERechnungsdaten(
          "R26-0042",
          DATUM,
          "September 2026",
          new Verkaeufer(
              "Manfred Wolff",
              EIGENE_ANSCHRIFT,
              "75/123/45678",
              "DE123456789",
              IBAN,
              "COBADEFFXXX",
              "Manfred Wolff Beratung"),
          KUNDE,
          List.of(
              new Position(
                  "Beratung",
                  new BigDecimal("12.00"),
                  Einheit.STUNDE,
                  new BigDecimal("100.00"),
                  new BigDecimal("1200.00")),
              new Position(
                  "Workshop",
                  new BigDecimal("2"),
                  Einheit.PERSONENTAG,
                  new BigDecimal("800.00"),
                  new BigDecimal("1600.00")),
              new Position(
                  "Projektpauschale",
                  BigDecimal.ONE,
                  Einheit.PAUSCHAL,
                  new BigDecimal("500.00"),
                  new BigDecimal("500.00"))),
          new BigDecimal("3300.00"),
          new BigDecimal("19.00"),
          new BigDecimal("627.00"),
          new BigDecimal("3927.00"),
          DATUM.plusDays(14),
          "Bitte überweisen Sie den Betrag innerhalb von 14 Tagen",
          null,
          null,
          null);

  /** Nur mit Steuernummer, ohne BIC, ohne Leistungszeitraum, sofort faellig. */
  private static final ERechnungsdaten NUR_STEUERNUMMER =
      new ERechnungsdaten(
          "R26-0043",
          DATUM,
          null,
          new Verkaeufer(
              "Manfred Wolff", EIGENE_ANSCHRIFT, "75/123/45678", null, IBAN, null, "Manfred Wolff"),
          KUNDE,
          List.of(
              new Position(
                  "Beratung",
                  new BigDecimal("10"),
                  Einheit.STUNDE,
                  new BigDecimal("95.00"),
                  new BigDecimal("950.00"))),
          new BigDecimal("950.00"),
          new BigDecimal("19.00"),
          new BigDecimal("180.50"),
          new BigDecimal("1130.50"),
          DATUM,
          "Bitte überweisen Sie den Betrag sofort",
          null,
          null,
          null);

  /** Sieben Prozent und eine Menge mit Nachkommastellen; nur die USt-IdNr. */
  private static final ERechnungsdaten SIEBEN_PROZENT =
      new ERechnungsdaten(
          "R26-0044",
          DATUM,
          "Oktober 2026",
          new Verkaeufer(
              "Manfred Wolff",
              EIGENE_ANSCHRIFT,
              null,
              "DE123456789",
              IBAN,
              "COBADEFFXXX",
              "Manfred Wolff"),
          KUNDE,
          List.of(
              new Position(
                  "Lektorat",
                  new BigDecimal("7.50"),
                  Einheit.STUNDE,
                  new BigDecimal("80.00"),
                  new BigDecimal("600.00"))),
          new BigDecimal("600.00"),
          new BigDecimal("7.00"),
          new BigDecimal("42.00"),
          new BigDecimal("642.00"),
          DATUM.plusDays(30),
          "Bitte überweisen Sie den Betrag innerhalb von 30 Tagen",
          null,
          null,
          null);

  /** Die Stornorechnung zu {@link #MIT_UST_ID}: dieselben Positionen mit Minus und ihr Bezug. */
  private static final ERechnungsdaten STORNO =
      new ERechnungsdaten(
          "R26-0050",
          DATUM.plusDays(20),
          "September 2026",
          MIT_UST_ID.verkaeufer(),
          KUNDE,
          List.of(
              new Position(
                  "Beratung",
                  new BigDecimal("-12.00"),
                  Einheit.STUNDE,
                  new BigDecimal("100.00"),
                  new BigDecimal("-1200.00")),
              new Position(
                  "Workshop",
                  new BigDecimal("-2"),
                  Einheit.PERSONENTAG,
                  new BigDecimal("800.00"),
                  new BigDecimal("-1600.00")),
              new Position(
                  "Projektpauschale",
                  new BigDecimal("-1"),
                  Einheit.PAUSCHAL,
                  new BigDecimal("500.00"),
                  new BigDecimal("-500.00"))),
          new BigDecimal("-3300.00"),
          new BigDecimal("19.00"),
          new BigDecimal("-627.00"),
          new BigDecimal("-3927.00"),
          null,
          null,
          new Stornobezug("R26-0042", DATUM),
          null,
          null);

  private static final String KOPF = "/rsm:CrossIndustryInvoice/rsm:ExchangedDocument/";

  private static final String HANDEL = "/rsm:CrossIndustryInvoice/rsm:SupplyChainTradeTransaction/";

  private static final String VERKAEUFER =
      HANDEL + "ram:ApplicableHeaderTradeAgreement/ram:SellerTradeParty/";

  private static final String KAEUFER =
      HANDEL + "ram:ApplicableHeaderTradeAgreement/ram:BuyerTradeParty/";

  private static final String ABRECHNUNG = HANDEL + "ram:ApplicableHeaderTradeSettlement/";

  private static final String ZAHLUNGSART =
      ABRECHNUNG + "ram:SpecifiedTradeSettlementPaymentMeans/";

  private static final String SUMMEN =
      ABRECHNUNG + "ram:SpecifiedTradeSettlementHeaderMonetarySummation/";

  private static final Map<String, String> NAMENSRAEUME =
      Map.of(
          "rsm", "urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100",
          "ram",
              "urn:un:unece:uncefact:data:standard:ReusableAggregateBusinessInformationEntity:100",
          "udt", "urn:un:unece:uncefact:data:standard:UnqualifiedDataType:100",
          "qdt", "urn:un:unece:uncefact:data:standard:QualifiedDataType:100");

  private final CiiSchreiber schreiber = new CiiSchreiber();

  @Test
  void cii_withUstIdBicThreeEinheitenAndLeistungszeitraum_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_withOnlySteuernummerWithoutBicAndLeistungszeitraum_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml = schreiber.cii(NUR_STEUERNUMMER);

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_withSiebenProzentAndAFractionalMenge_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml = schreiber.cii(SIEBEN_PROZENT);

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void kositPruefung_whenTheVerkaeuferHasNoKennung_thenItReportsBrCo26() {
    // Given — ein Verkaeufer ohne USt-IdNr. und ohne Steuernummer: Die XML traegt keine Kennung.
    final ERechnungsdaten ohneKennung =
        mitVerkaeufer(
            new Verkaeufer(
                "Manfred Wolff", EIGENE_ANSCHRIFT, null, null, IBAN, null, "Manfred Wolff"));

    // When
    final byte[] xml = schreiber.cii(ohneKennung);

    // Then — die Pruefung wirkt: Sie meldet genau die Regel, die fehlt.
    assertThat(anzahl(xml, VERKAEUFER + "ram:ID")).isZero();
    assertThat(anzahl(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration")).isZero();
    assertThat(KositPruefung.fehler(xml)).anyMatch(fehler -> fehler.startsWith("BR-CO-26"));
  }

  @Test
  void cii_thenItIsUtf8WithItsDeclaration() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then — Umlaut und Kaufmanns-Und kommen unverfaelscht an.
    assertThat(new String(xml, UTF_8)).startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
    assertThat(wert(xml, KAEUFER + "ram:Name")).isEqualTo("Müller & Söhne GmbH");
  }

  @Test
  void cii_thenTheKopfNamesProfileTypeNummerAndDatum() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then
    assertThat(
            wert(
                xml,
                "/rsm:CrossIndustryInvoice/rsm:ExchangedDocumentContext"
                    + "/ram:GuidelineSpecifiedDocumentContextParameter/ram:ID"))
        .isEqualTo("urn:cen.eu:en16931:2017");
    assertThat(wert(xml, KOPF + "ram:ID")).isEqualTo("R26-0042");
    assertThat(wert(xml, KOPF + "ram:TypeCode")).isEqualTo("380");
    assertThat(wert(xml, KOPF + "ram:IssueDateTime/udt:DateTimeString")).isEqualTo("20261001");
    assertThat(wert(xml, KOPF + "ram:IssueDateTime/udt:DateTimeString/@format")).isEqualTo("102");
  }

  @Test
  void cii_withLeistungszeitraum_thenItStandsAsHinweis() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then (E7)
    assertThat(wert(xml, KOPF + "ram:IncludedNote/ram:Content"))
        .isEqualTo("Leistungszeitraum: September 2026");
  }

  @Test
  void cii_withoutLeistungszeitraum_thenThereIsNoHinweis() {
    // When
    final byte[] xml = schreiber.cii(NUR_STEUERNUMMER);

    // Then
    assertThat(anzahl(xml, KOPF + "ram:IncludedNote")).isZero();
  }

  @Test
  void cii_thenEveryEinheitBecomesItsUnitCode() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then — Stunde, Personentag und Pauschale nach UN/ECE Rec. 20 (E6).
    assertThat(positionswert(xml, 1, "ram:SpecifiedLineTradeDelivery/ram:BilledQuantity/@unitCode"))
        .isEqualTo("HUR");
    assertThat(positionswert(xml, 2, "ram:SpecifiedLineTradeDelivery/ram:BilledQuantity/@unitCode"))
        .isEqualTo("DAY");
    assertThat(positionswert(xml, 3, "ram:SpecifiedLineTradeDelivery/ram:BilledQuantity/@unitCode"))
        .isEqualTo("LS");
  }

  @Test
  void cii_thenEveryPositionCarriesItsAngabenInItsOrder() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then
    assertThat(anzahl(xml, HANDEL + "ram:IncludedSupplyChainTradeLineItem")).isEqualTo(3);
    assertThat(position(xml, 2))
        .containsExactly("2", "Workshop", "800.00", "2", "VAT", "S", "19.00", "1600.00");
    assertThat(position(xml, 3))
        .containsExactly("3", "Projektpauschale", "500.00", "1", "VAT", "S", "19.00", "500.00");
  }

  @Test
  void cii_withAFractionalMenge_thenTheMengeStandsAsItIs() {
    // When
    final byte[] xml = schreiber.cii(SIEBEN_PROZENT);

    // Then
    assertThat(position(xml, 1))
        .containsExactly("1", "Lektorat", "80.00", "7.50", "VAT", "S", "7.00", "600.00");
  }

  @Test
  void cii_thenThePaymentIsASepaUeberweisungWithIbanKontoinhaberAndBic() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then (E8) — die IBAN in der elektronischen Form, ohne Leerzeichen.
    assertThat(wert(xml, ABRECHNUNG + "ram:InvoiceCurrencyCode")).isEqualTo("EUR");
    assertThat(wert(xml, ZAHLUNGSART + "ram:TypeCode")).isEqualTo("58");
    assertThat(wert(xml, ZAHLUNGSART + "ram:PayeePartyCreditorFinancialAccount/ram:IBANID"))
        .isEqualTo("DE89370400440532013000");
    assertThat(wert(xml, ZAHLUNGSART + "ram:PayeePartyCreditorFinancialAccount/ram:AccountName"))
        .isEqualTo("Manfred Wolff Beratung");
    assertThat(wert(xml, ZAHLUNGSART + "ram:PayeeSpecifiedCreditorFinancialInstitution/ram:BICID"))
        .isEqualTo("COBADEFFXXX");
  }

  @Test
  void cii_withoutBic_thenThereIsNoInstitution() {
    // When
    final byte[] xml = schreiber.cii(NUR_STEUERNUMMER);

    // Then
    assertThat(anzahl(xml, ZAHLUNGSART + "ram:PayeeSpecifiedCreditorFinancialInstitution"))
        .isZero();
    assertThat(wert(xml, ZAHLUNGSART + "ram:PayeePartyCreditorFinancialAccount/ram:AccountName"))
        .isEqualTo("Manfred Wolff");
  }

  @Test
  void cii_thenTheFaelligkeitIsTheRechnungsdatumPlusTheZahlungsziel() {
    // When — Rechnungsdatum 01.10.2026, 14 Tage Zahlungsziel.
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then (E8)
    final String bedingung = ABRECHNUNG + "ram:SpecifiedTradePaymentTerms/";
    assertThat(wert(xml, bedingung + "ram:DueDateDateTime/udt:DateTimeString"))
        .isEqualTo("20261015");
    assertThat(wert(xml, bedingung + "ram:DueDateDateTime/udt:DateTimeString/@format"))
        .isEqualTo("102");
    assertThat(wert(xml, bedingung + "ram:Description"))
        .isEqualTo("Bitte überweisen Sie den Betrag innerhalb von 14 Tagen");
  }

  @Test
  void cii_withUstId_thenBothKennungenStandWithTheirSchemeAndThereIsNoVerkaeuferId() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then (E9)
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']"))
        .isEqualTo("DE123456789");
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='FC']"))
        .isEqualTo("75/123/45678");
    assertThat(anzahl(xml, VERKAEUFER + "ram:ID")).isZero();
  }

  @Test
  void cii_withOnlySteuernummer_thenItStandsAlsoAsVerkaeuferId() {
    // When
    final byte[] xml = schreiber.cii(NUR_STEUERNUMMER);

    // Then (E9) — BR-CO-26 verlangt BT-29, BT-30 oder BT-31; BT-32 allein genuegt nicht.
    assertThat(wert(xml, VERKAEUFER + "ram:ID")).isEqualTo("75/123/45678");
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='FC']"))
        .isEqualTo("75/123/45678");
    assertThat(anzahl(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']"))
        .isZero();
  }

  @Test
  void cii_withOnlyUstId_thenThereIsNoSteuernummer() {
    // When
    final byte[] xml = schreiber.cii(SIEBEN_PROZENT);

    // Then
    assertThat(anzahl(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration")).isEqualTo(1);
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']"))
        .isEqualTo("DE123456789");
    assertThat(anzahl(xml, VERKAEUFER + "ram:ID")).isZero();
  }

  @Test
  void cii_thenTheVerkaeuferStandsWithNameAndAnschriftInDeutschland() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then — das Land des Verkaeufers ist fest DE (E9).
    assertThat(wert(xml, VERKAEUFER + "ram:Name")).isEqualTo("Manfred Wolff");
    assertThat(anschrift(xml, VERKAEUFER)).containsExactly("28199", "Am Deich 2", "Bremen", "DE");
  }

  @Test
  void cii_thenTheKaeuferLandComesFromTheKuerzelOfTheCopy() {
    // Given — gedruckt steht „Österreich", in die XML gehoert das Kuerzel.
    final ERechnungsdaten nachWien =
        mitKaeufer(
            new Kaeufer(
                "Adler GmbH", new Anschrift("Ring 1", "1010", "Wien", "Österreich"), "AT", null));

    // When
    final byte[] xml = schreiber.cii(nachWien);

    // Then
    assertThat(wert(xml, KAEUFER + "ram:Name")).isEqualTo("Adler GmbH");
    assertThat(anschrift(xml, KAEUFER)).containsExactly("1010", "Ring 1", "Wien", "AT");
    assertThat(wert(xml, VERKAEUFER + "ram:PostalTradeAddress/ram:CountryID")).isEqualTo("DE");
  }

  @Test
  void cii_whenAnschriftenAreEmpty_thenOnlyTheLandStands() {
    // Given
    final Anschrift leer = new Anschrift(null, null, null, null);
    final ERechnungsdaten ohneAnschrift =
        mitKaeufer(
            new Kaeufer("Adler AG", leer, "DE", null),
            new Verkaeufer(
                "Manfred Wolff", leer, null, "DE123456789", IBAN, null, "Manfred Wolff"));

    // When
    final byte[] xml = schreiber.cii(ohneAnschrift);

    // Then
    assertThat(anzahl(xml, VERKAEUFER + "ram:PostalTradeAddress/*")).isEqualTo(1);
    assertThat(anzahl(xml, KAEUFER + "ram:PostalTradeAddress/*")).isEqualTo(1);
    assertThat(wert(xml, KAEUFER + "ram:PostalTradeAddress/ram:CountryID")).isEqualTo("DE");
  }

  @Test
  void cii_thenSteuerAndSummenAreTheOnesOfTheRechnung() {
    // When
    final byte[] xml = schreiber.cii(NUR_STEUERNUMMER);

    // Then — mit zwei Nachkommastellen, wie die Rechnung sie gerechnet hat.
    final String steuer = ABRECHNUNG + "ram:ApplicableTradeTax/";
    assertThat(wert(xml, steuer + "ram:CalculatedAmount")).isEqualTo("180.50");
    assertThat(wert(xml, steuer + "ram:TypeCode")).isEqualTo("VAT");
    assertThat(wert(xml, steuer + "ram:BasisAmount")).isEqualTo("950.00");
    assertThat(wert(xml, steuer + "ram:CategoryCode")).isEqualTo("S");
    assertThat(wert(xml, steuer + "ram:RateApplicablePercent")).isEqualTo("19.00");
    assertThat(wert(xml, SUMMEN + "ram:LineTotalAmount")).isEqualTo("950.00");
    assertThat(wert(xml, SUMMEN + "ram:TaxBasisTotalAmount")).isEqualTo("950.00");
    assertThat(wert(xml, SUMMEN + "ram:TaxTotalAmount")).isEqualTo("180.50");
    assertThat(wert(xml, SUMMEN + "ram:TaxTotalAmount/@currencyID")).isEqualTo("EUR");
    assertThat(wert(xml, SUMMEN + "ram:GrandTotalAmount")).isEqualTo("1130.50");
    assertThat(wert(xml, SUMMEN + "ram:DuePayableAmount")).isEqualTo("1130.50");
  }

  @Test
  void cii_whenABetragHasNoNachkommastellen_thenItStandsWithTwo() {
    // Given — dieselben Zahlen ohne Nachkommastellen.
    final ERechnungsdaten ganz =
        new ERechnungsdaten(
            "R26-0045",
            DATUM,
            null,
            NUR_STEUERNUMMER.verkaeufer(),
            KUNDE,
            List.of(
                new Position(
                    "Beratung",
                    new BigDecimal("10"),
                    Einheit.STUNDE,
                    new BigDecimal("100"),
                    new BigDecimal("1000"))),
            new BigDecimal("1000"),
            new BigDecimal("19"),
            new BigDecimal("190"),
            new BigDecimal("1190"),
            DATUM,
            "Bitte überweisen Sie den Betrag sofort",
            null,
            null,
            null);

    // When
    final byte[] xml = schreiber.cii(ganz);

    // Then
    assertThat(position(xml, 1))
        .containsExactly("1", "Beratung", "100", "10", "VAT", "S", "19", "1000.00");
    assertThat(wert(xml, ABRECHNUNG + "ram:ApplicableTradeTax/ram:CalculatedAmount"))
        .isEqualTo("190.00");
    assertThat(wert(xml, SUMMEN + "ram:GrandTotalAmount")).isEqualTo("1190.00");
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenAStornobezug_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml = schreiber.cii(STORNO);

    // Then — negative Mengen und Summen, positive Preise, ohne Faelligkeit: BR-27 und BR-CO-25
    // sind erfuellt.
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenAStornobezug_thenTheTypeCodeIs384AndTheBezugStandsAsHinweis() {
    // When
    final byte[] xml = schreiber.cii(STORNO);

    // Then (E7) — der Bezug zuerst, danach der Leistungszeitraum.
    assertThat(wert(xml, KOPF + "ram:ID")).isEqualTo("R26-0050");
    assertThat(wert(xml, KOPF + "ram:TypeCode")).isEqualTo("384");
    assertThat(wert(xml, KOPF + "ram:IssueDateTime/udt:DateTimeString")).isEqualTo("20261021");
    assertThat(anzahl(xml, KOPF + "ram:IncludedNote")).isEqualTo(2);
    assertThat(wert(xml, KOPF + "ram:IncludedNote[1]/ram:Content"))
        .isEqualTo("Stornorechnung zu Rechnung R26-0042 vom 01.10.2026");
    assertThat(wert(xml, KOPF + "ram:IncludedNote[2]/ram:Content"))
        .isEqualTo("Leistungszeitraum: September 2026");
  }

  @Test
  void cii_givenAStornobezug_thenTheInvoiceReferencedDocumentNamesNummerAndDatum() {
    // When
    final byte[] xml = schreiber.cii(STORNO);

    // Then (BT-25, BT-26) — nach den Summen, wie das Schema es verlangt.
    final String bezug = ABRECHNUNG + "ram:InvoiceReferencedDocument/";
    assertThat(wert(xml, bezug + "ram:IssuerAssignedID")).isEqualTo("R26-0042");
    assertThat(wert(xml, bezug + "ram:FormattedIssueDateTime/qdt:DateTimeString"))
        .isEqualTo("20261001");
    assertThat(wert(xml, bezug + "ram:FormattedIssueDateTime/qdt:DateTimeString/@format"))
        .isEqualTo("102");
    assertThat(
            anzahl(
                xml,
                ABRECHNUNG
                    + "ram:SpecifiedTradeSettlementHeaderMonetarySummation"
                    + "/following-sibling::ram:InvoiceReferencedDocument"))
        .isOne();
  }

  @Test
  void cii_givenAStornobezug_thenThereIsNeitherDueDateNorZahlungsbedingung() {
    // When
    final byte[] xml = schreiber.cii(STORNO);

    // Then (BT-9, BT-20) — kein leeres Element bleibt zurueck.
    assertThat(anzahl(xml, ABRECHNUNG + "ram:SpecifiedTradePaymentTerms")).isZero();
    assertThat(anzahl(xml, "//ram:DueDateDateTime")).isZero();
  }

  @Test
  void cii_givenAStornobezug_thenMengenAndSummenAreNegativeAndTheEinzelpreisPositive() {
    // When
    final byte[] xml = schreiber.cii(STORNO);

    // Then
    assertThat(position(xml, 1))
        .containsExactly("1", "Beratung", "100.00", "-12.00", "VAT", "S", "19.00", "-1200.00");
    assertThat(position(xml, 3))
        .containsExactly("3", "Projektpauschale", "500.00", "-1", "VAT", "S", "19.00", "-500.00");
    final String steuer = ABRECHNUNG + "ram:ApplicableTradeTax/";
    assertThat(wert(xml, steuer + "ram:CalculatedAmount")).isEqualTo("-627.00");
    assertThat(wert(xml, steuer + "ram:BasisAmount")).isEqualTo("-3300.00");
    assertThat(wert(xml, SUMMEN + "ram:LineTotalAmount")).isEqualTo("-3300.00");
    assertThat(wert(xml, SUMMEN + "ram:TaxBasisTotalAmount")).isEqualTo("-3300.00");
    assertThat(wert(xml, SUMMEN + "ram:TaxTotalAmount")).isEqualTo("-627.00");
    assertThat(wert(xml, SUMMEN + "ram:GrandTotalAmount")).isEqualTo("-3927.00");
    assertThat(wert(xml, SUMMEN + "ram:DuePayableAmount")).isEqualTo("-3927.00");
  }

  @Test
  void cii_withoutStornobezug_thenThereIsNoInvoiceReferencedDocument() {
    // When
    final byte[] xml = schreiber.cii(MIT_UST_ID);

    // Then — die gewoehnliche Rechnung bleibt, wie sie war.
    assertThat(wert(xml, KOPF + "ram:TypeCode")).isEqualTo("380");
    assertThat(anzahl(xml, ABRECHNUNG + "ram:InvoiceReferencedDocument")).isZero();
    assertThat(anzahl(xml, KOPF + "ram:IncludedNote")).isOne();
  }

  @Test
  void cii_withOnlyAFaelligkeit_thenThePaymentTermsCarryOnlyIt() {
    // Given — Faelligkeit ohne Zahlungsbedingung; jede der beiden steht fuer sich.
    final ERechnungsdaten nurFaelligkeit = mitZahlung(DATUM, null);

    // When
    final byte[] xml = schreiber.cii(nurFaelligkeit);

    // Then
    final String bedingung = ABRECHNUNG + "ram:SpecifiedTradePaymentTerms/";
    assertThat(wert(xml, bedingung + "ram:DueDateDateTime/udt:DateTimeString"))
        .isEqualTo("20261001");
    assertThat(anzahl(xml, bedingung + "ram:Description")).isZero();
  }

  @Test
  void cii_withOnlyAZahlungsbedingung_thenThePaymentTermsCarryOnlyIt() {
    // Given
    final ERechnungsdaten nurBedingung = mitZahlung(null, "Bitte überweisen Sie den Betrag sofort");

    // When
    final byte[] xml = schreiber.cii(nurBedingung);

    // Then
    final String bedingung = ABRECHNUNG + "ram:SpecifiedTradePaymentTerms/";
    assertThat(wert(xml, bedingung + "ram:Description"))
        .isEqualTo("Bitte überweisen Sie den Betrag sofort");
    assertThat(anzahl(xml, bedingung + "ram:DueDateDateTime")).isZero();
  }

  // --- Rechnung ohne Mehrwertsteuer (Plan #544, E10; #542, Kriterium 7) ---

  /** Die eigenen Angaben mit Steuernummer und USt-IdNr. */
  private static final Verkaeufer MIT_BEIDEN =
      new Verkaeufer(
          "Manfred Wolff",
          EIGENE_ANSCHRIFT,
          "75/123/45678",
          "DE123456789",
          IBAN,
          "COBADEFFXXX",
          "Manfred Wolff");

  /** Die eigenen Angaben nur mit Steuernummer. */
  private static final Verkaeufer NUR_MIT_STEUERNUMMER =
      new Verkaeufer(
          "Manfred Wolff", EIGENE_ANSCHRIFT, "75/123/45678", null, IBAN, null, "Manfred Wolff");

  /** Die eigenen Angaben nur mit USt-IdNr. */
  private static final Verkaeufer NUR_MIT_UST_ID =
      new Verkaeufer(
          "Manfred Wolff", EIGENE_ANSCHRIFT, null, "DE123456789", IBAN, null, "Manfred Wolff");

  /** Ein Geschaeftskunde in Oesterreich mit seiner USt-IdNr. */
  private static final Kaeufer IN_OESTERREICH =
      new Kaeufer(
          "Alpen GmbH",
          new Anschrift("Ringstraße 1", "1010", "Wien", "Österreich"),
          "AT",
          "ATU12345678");

  /** Ein Kunde in der Schweiz; seine Nummer darf in der E-Rechnung nicht stehen (BR-O-02). */
  private static final Kaeufer IN_DER_SCHWEIZ =
      new Kaeufer(
          "Berg AG",
          new Anschrift("Bahnhofstrasse 1", "8001", "Zürich", "Schweiz"),
          "CH",
          "CHE-123.456.789 MWST");

  /** Eine Bildungseinrichtung in Deutschland, die eine USt-IdNr. traegt. */
  private static final Kaeufer BILDUNGSEINRICHTUNG =
      new Kaeufer(
          "Volkshochschule Bremen",
          new Anschrift("Faulenstraße 69", "28195", "Bremen", "Deutschland"),
          "DE",
          "DE987654321");

  private static final String STEUER = ABRECHNUNG + "ram:ApplicableTradeTax/";

  private static final String POSITIONSSTEUER =
      HANDEL
          + "ram:IncludedSupplyChainTradeLineItem/ram:SpecifiedLineTradeSettlement"
          + "/ram:ApplicableTradeTax/";

  @Test
  void cii_givenGeschaeftskundeEu_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(GESCHAEFTSKUNDE_EU, MIT_BEIDEN, IN_OESTERREICH));

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenAusserhalbEuWithOnlySteuernummer_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(AUSSERHALB_EU, NUR_MIT_STEUERNUMMER, IN_DER_SCHWEIZ));

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenAusserhalbEuWithOnlyUstId_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(AUSSERHALB_EU, NUR_MIT_UST_ID, IN_DER_SCHWEIZ));

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenAusserhalbEuWithBoth_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml = schreiber.cii(ohneMehrwertsteuer(AUSSERHALB_EU, MIT_BEIDEN, IN_DER_SCHWEIZ));

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenBildungsleistung_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(BILDUNGSLEISTUNG, MIT_BEIDEN, BILDUNGSEINRICHTUNG));

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenGeschaeftskundeEu_thenTheSteuerIsReverseChargeWithHinweisAndCode() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(GESCHAEFTSKUNDE_EU, MIT_BEIDEN, IN_OESTERREICH));

    // Then — Kategorie AE mit Satz 0 im Kopf, Hinweis als Text und der Code dazu.
    assertThat(steuerbloeckeImKopf(xml))
        .containsExactly(
            "CalculatedAmount=0.00",
            "TypeCode=VAT",
            "ExemptionReason=" + GESCHAEFTSKUNDE_EU.hinweis(),
            "BasisAmount=950.00",
            "CategoryCode=AE",
            "ExemptionReasonCode=VATEX-EU-AE",
            "RateApplicablePercent=0.00");
    assertThat(position(xml, 1))
        .containsExactly("1", "Beratung", "95.00", "10", "VAT", "AE", "0.00", "950.00");
    assertThat(anzahl(xml, POSITIONSSTEUER + "ram:ExemptionReason")).isZero();
    assertThat(wert(xml, SUMMEN + "ram:TaxTotalAmount")).isEqualTo("0.00");
    assertThat(wert(xml, SUMMEN + "ram:GrandTotalAmount")).isEqualTo("950.00");
  }

  @Test
  void cii_givenGeschaeftskundeEu_thenBothUstIdsStandAsVa() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(GESCHAEFTSKUNDE_EU, MIT_BEIDEN, IN_OESTERREICH));

    // Then — BT-31 und BT-48 (BR-AE-02); die Steuernummer bleibt, eine ID entfaellt.
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']"))
        .isEqualTo("DE123456789");
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='FC']"))
        .isEqualTo("75/123/45678");
    assertThat(anzahl(xml, VERKAEUFER + "ram:ID")).isZero();
    assertThat(anzahl(xml, KAEUFER + "ram:SpecifiedTaxRegistration")).isOne();
    assertThat(wert(xml, KAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']"))
        .isEqualTo("ATU12345678");
    assertThat(anzahl(xml, KAEUFER + "ram:PostalTradeAddress/following-sibling::*")).isOne();
  }

  @Test
  void cii_givenAusserhalbEu_thenTheSteuerIsNichtSteuerbarWithoutSatz() {
    // When
    final byte[] xml = schreiber.cii(ohneMehrwertsteuer(AUSSERHALB_EU, MIT_BEIDEN, IN_DER_SCHWEIZ));

    // Then — Kategorie O ohne Satz in Kopf und Position (BR-O-05, BR-O-06).
    assertThat(steuerbloeckeImKopf(xml))
        .containsExactly(
            "CalculatedAmount=0.00",
            "TypeCode=VAT",
            "ExemptionReason=" + AUSSERHALB_EU.hinweis(),
            "BasisAmount=950.00",
            "CategoryCode=O",
            "ExemptionReasonCode=VATEX-EU-O");
    assertThat(wert(xml, POSITIONSSTEUER + "ram:CategoryCode")).isEqualTo("O");
    assertThat(anzahl(xml, POSITIONSSTEUER + "ram:RateApplicablePercent")).isZero();
    assertThat(anzahl(xml, "//ram:RateApplicablePercent")).isZero();
  }

  @Test
  void cii_givenAusserhalbEu_thenNeitherVerkaeuferNorKaeuferCarryAVa() {
    // When — beide tragen eine USt-IdNr.
    final byte[] xml = schreiber.cii(ohneMehrwertsteuer(AUSSERHALB_EU, MIT_BEIDEN, IN_DER_SCHWEIZ));

    // Then (BR-O-02) — die Steuernummer bleibt als FC und als Kennung des Verkaeufers.
    assertThat(anzahl(xml, "//ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']")).isZero();
    assertThat(anzahl(xml, KAEUFER + "ram:SpecifiedTaxRegistration")).isZero();
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='FC']"))
        .isEqualTo("75/123/45678");
    assertThat(wert(xml, VERKAEUFER + "ram:ID")).isEqualTo("75/123/45678");
  }

  @Test
  void cii_givenAusserhalbEuWithOnlyUstId_thenItStandsAsVerkaeuferIdWithoutScheme() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(AUSSERHALB_EU, NUR_MIT_UST_ID, IN_DER_SCHWEIZ));

    // Then — BR-CO-26 verlangt eine Kennung, BR-O-02 verbietet sie als VA.
    assertThat(wert(xml, VERKAEUFER + "ram:ID")).isEqualTo("DE123456789");
    assertThat(anzahl(xml, VERKAEUFER + "ram:ID/@schemeID")).isZero();
    assertThat(anzahl(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration")).isZero();
  }

  @Test
  void cii_givenAusserhalbEuWithOnlySteuernummer_thenItStandsAsVerkaeuferIdAndFc() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(AUSSERHALB_EU, NUR_MIT_STEUERNUMMER, IN_DER_SCHWEIZ));

    // Then
    assertThat(wert(xml, VERKAEUFER + "ram:ID")).isEqualTo("75/123/45678");
    assertThat(anzahl(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration")).isOne();
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='FC']"))
        .isEqualTo("75/123/45678");
  }

  @Test
  void cii_givenBildungsleistung_thenTheSteuerIsSteuerfreiWithOnlyTheHinweis() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(BILDUNGSLEISTUNG, MIT_BEIDEN, BILDUNGSEINRICHTUNG));

    // Then — Kategorie E mit Satz 0, der Hinweis als Text und kein Code.
    assertThat(steuerbloeckeImKopf(xml))
        .containsExactly(
            "CalculatedAmount=0.00",
            "TypeCode=VAT",
            "ExemptionReason=" + BILDUNGSLEISTUNG.hinweis(),
            "BasisAmount=950.00",
            "CategoryCode=E",
            "RateApplicablePercent=0.00");
    assertThat(position(xml, 1))
        .containsExactly("1", "Beratung", "95.00", "10", "VAT", "E", "0.00", "950.00");
  }

  @Test
  void cii_givenBildungsleistung_thenOnlyTheVerkaeuferCarriesAVa() {
    // When — auch die Bildungseinrichtung traegt eine USt-IdNr.
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(BILDUNGSLEISTUNG, MIT_BEIDEN, BILDUNGSEINRICHTUNG));

    // Then
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']"))
        .isEqualTo("DE123456789");
    assertThat(anzahl(xml, VERKAEUFER + "ram:ID")).isZero();
    assertThat(anzahl(xml, KAEUFER + "ram:SpecifiedTaxRegistration")).isZero();
  }

  @Test
  void cii_withoutGrund_thenTheKaeuferUstIdIsNotWrittenAndThereIsNoBefreiung() {
    // Given — ein Kunde mit USt-IdNr., aber mit Mehrwertsteuer gestellt.
    final ERechnungsdaten mitSteuer =
        mitKaeufer(new Kaeufer("Müller & Söhne GmbH", KUNDE.anschrift(), "DE", "DE987654321"));

    // When
    final byte[] xml = schreiber.cii(mitSteuer);

    // Then — die Rechnung mit Mehrwertsteuer bleibt, wie sie war.
    assertThat(anzahl(xml, KAEUFER + "ram:SpecifiedTaxRegistration")).isZero();
    assertThat(steuerbloeckeImKopf(xml))
        .containsExactly(
            "CalculatedAmount=180.50",
            "TypeCode=VAT",
            "BasisAmount=950.00",
            "CategoryCode=S",
            "RateApplicablePercent=19.00");
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  // --- Kleinunternehmer nach § 19 UStG (Plan #608, E8; #556, Kriterium 8) ---

  @Test
  void cii_givenKleinunternehmerWithOnlySteuernummer_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(KLEINUNTERNEHMER, NUR_MIT_STEUERNUMMER, KUNDE));

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenKleinunternehmerWithOnlyUstId_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml = schreiber.cii(ohneMehrwertsteuer(KLEINUNTERNEHMER, NUR_MIT_UST_ID, KUNDE));

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenKleinunternehmerWithBoth_thenTheValidatorReportsNoFehler() {
    // When
    final byte[] xml = schreiber.cii(ohneMehrwertsteuer(KLEINUNTERNEHMER, MIT_BEIDEN, KUNDE));

    // Then
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @Test
  void cii_givenKleinunternehmer_thenTheSteuerIsSteuerfreiWithTheHinweisAndWithoutCode() {
    // When
    final byte[] xml = schreiber.cii(ohneMehrwertsteuer(KLEINUNTERNEHMER, MIT_BEIDEN, KUNDE));

    // Then — Kategorie E mit Satz 0, der Hinweis nach § 19 UStG als Text und kein Code.
    assertThat(steuerbloeckeImKopf(xml))
        .containsExactly(
            "CalculatedAmount=0.00",
            "TypeCode=VAT",
            "ExemptionReason="
                + "Gemäß § 19 UStG wird keine Umsatzsteuer berechnet (Kleinunternehmer).",
            "BasisAmount=950.00",
            "CategoryCode=E",
            "RateApplicablePercent=0.00");
    assertThat(anzahl(xml, "//ram:ExemptionReasonCode")).isZero();
    assertThat(position(xml, 1))
        .containsExactly("1", "Beratung", "95.00", "10", "VAT", "E", "0.00", "950.00");
    assertThat(wert(xml, SUMMEN + "ram:TaxTotalAmount")).isEqualTo("0.00");
    assertThat(wert(xml, SUMMEN + "ram:GrandTotalAmount")).isEqualTo("950.00");
  }

  @Test
  void cii_givenKleinunternehmerWithBoth_thenTheVerkaeuferKeepsVaAndFc() {
    // When
    final byte[] xml = schreiber.cii(ohneMehrwertsteuer(KLEINUNTERNEHMER, MIT_BEIDEN, KUNDE));

    // Then — die Verkaeuferkennung wie mit Mehrwertsteuer; keine ID, keine Kaeuferkennung.
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']"))
        .isEqualTo("DE123456789");
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='FC']"))
        .isEqualTo("75/123/45678");
    assertThat(anzahl(xml, VERKAEUFER + "ram:ID")).isZero();
    assertThat(anzahl(xml, KAEUFER + "ram:SpecifiedTaxRegistration")).isZero();
  }

  @Test
  void cii_givenKleinunternehmerWithOnlySteuernummer_thenItStandsAsVerkaeuferIdAndFc() {
    // When
    final byte[] xml =
        schreiber.cii(ohneMehrwertsteuer(KLEINUNTERNEHMER, NUR_MIT_STEUERNUMMER, KUNDE));

    // Then — BR-CO-26: ohne USt-IdNr. ist die Steuernummer die Kennung des Verkaeufers.
    assertThat(wert(xml, VERKAEUFER + "ram:ID")).isEqualTo("75/123/45678");
    assertThat(wert(xml, VERKAEUFER + "ram:SpecifiedTaxRegistration/ram:ID[@schemeID='FC']"))
        .isEqualTo("75/123/45678");
    assertThat(anzahl(xml, "//ram:SpecifiedTaxRegistration/ram:ID[@schemeID='VA']")).isZero();
  }

  // --- Kein Normalsatz ohne Mehrwertsteuer (Code-Review, Issue #558) ---

  @ParameterizedTest
  @EnumSource(Steuerbefreiung.class)
  void cii_givenAGrund_thenNeitherKopfNorPositionCarriesNormalsatzAndKositAccepts(
      final Steuerbefreiung grund) {
    // When
    final byte[] xml = schreiber.cii(ohneMehrwertsteuer(grund, MIT_BEIDEN, kaeuferZu(grund)));

    // Then — die Kategorie des Grundes, nirgends S mit Satz 0 (BR-S-05).
    assertThat(wert(xml, STEUER + "ram:CategoryCode")).isEqualTo(kategorieZu(grund));
    assertThat(wert(xml, POSITIONSSTEUER + "ram:CategoryCode")).isEqualTo(kategorieZu(grund));
    assertThat(anzahl(xml, "//ram:CategoryCode[. = 'S']")).isZero();
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  @ParameterizedTest
  @EnumSource(Steuerbefreiung.class)
  void cii_givenAStornorechnungWithAGrund_thenItCarriesTheKategorieOfItsGrundAndKositAccepts(
      final Steuerbefreiung grund) {
    // When
    final byte[] xml = schreiber.cii(stornoOhneMehrwertsteuer(grund));

    // Then — die Stornorechnung erbt die Kategorie, nicht den Normalsatz (BR-S-05).
    assertThat(wert(xml, KOPF + "ram:TypeCode")).isEqualTo("384");
    assertThat(wert(xml, STEUER + "ram:CategoryCode")).isEqualTo(kategorieZu(grund));
    assertThat(wert(xml, POSITIONSSTEUER + "ram:CategoryCode")).isEqualTo(kategorieZu(grund));
    assertThat(wert(xml, STEUER + "ram:ExemptionReason")).isEqualTo(grund.hinweis());
    assertThat(anzahl(xml, "//ram:CategoryCode[. = 'S']")).isZero();
    assertThat(wert(xml, SUMMEN + "ram:DuePayableAmount")).isEqualTo("-950.00");
    assertThat(KositPruefung.fehler(xml)).isEmpty();
  }

  /** Der Kunde, zu dessen Land der Grund passt. */
  private static Kaeufer kaeuferZu(final Steuerbefreiung grund) {
    return switch (grund) {
      case GESCHAEFTSKUNDE_EU -> IN_OESTERREICH;
      case AUSSERHALB_EU -> IN_DER_SCHWEIZ;
      case BILDUNGSLEISTUNG -> BILDUNGSEINRICHTUNG;
      case KLEINUNTERNEHMER -> KUNDE;
    };
  }

  /** Die Steuerkategorie, die die Norm fuer den Grund verlangt (Plan #544, E10). */
  private static String kategorieZu(final Steuerbefreiung grund) {
    return switch (grund) {
      case GESCHAEFTSKUNDE_EU -> "AE";
      case AUSSERHALB_EU -> "O";
      case BILDUNGSLEISTUNG, KLEINUNTERNEHMER -> "E";
    };
  }

  /** Die Stornorechnung zu {@link #ohneMehrwertsteuer}: Menge und Betraege negativ, mit Bezug. */
  private static ERechnungsdaten stornoOhneMehrwertsteuer(final Steuerbefreiung grund) {
    final ERechnungsdaten ursprung = ohneMehrwertsteuer(grund, MIT_BEIDEN, kaeuferZu(grund));
    return new ERechnungsdaten(
        "R26-0061",
        ursprung.rechnungDatum().plusDays(20),
        ursprung.leistungszeitraum(),
        ursprung.verkaeufer(),
        ursprung.kaeufer(),
        List.of(
            new Position(
                "Beratung",
                new BigDecimal("-10"),
                Einheit.STUNDE,
                new BigDecimal("95.00"),
                new BigDecimal("-950.00"))),
        new BigDecimal("-950.00"),
        new BigDecimal("0.00"),
        new BigDecimal("0.00"),
        new BigDecimal("-950.00"),
        null,
        null,
        new Stornobezug(ursprung.nummer(), ursprung.rechnungDatum()),
        grund,
        grund.hinweis());
  }

  /** Eine Rechnung ueber 950,00 € mit diesem Grund, ohne Steuer und mit seinem Hinweis. */
  private static ERechnungsdaten ohneMehrwertsteuer(
      final Steuerbefreiung grund, final Verkaeufer verkaeufer, final Kaeufer kaeufer) {
    final ERechnungsdaten vorlage = NUR_STEUERNUMMER;
    return new ERechnungsdaten(
        "R26-0060",
        vorlage.rechnungDatum(),
        "November 2026",
        verkaeufer,
        kaeufer,
        vorlage.positionen(),
        vorlage.netto(),
        new BigDecimal("0.00"),
        new BigDecimal("0.00"),
        vorlage.netto(),
        vorlage.faelligkeit(),
        vorlage.zahlungsbedingung(),
        null,
        grund,
        grund.hinweis());
  }

  /** Jedes Kindelement der Steuer im Kopf als „Name=Wert", in der Reihenfolge der XML. */
  private static List<String> steuerbloeckeImKopf(final byte[] xml) {
    final int anzahl = anzahl(xml, STEUER + "*");
    final List<String> bloecke = new ArrayList<>();
    for (int i = 1; i <= anzahl; i++) {
      bloecke.add(
          wert(xml, "local-name(" + STEUER + "*[" + i + "])")
              + "="
              + wert(xml, STEUER + "*[" + i + "]"));
    }
    return bloecke;
  }

  private static ERechnungsdaten mitZahlung(
      final @Nullable LocalDate faelligkeit, final @Nullable String zahlungsbedingung) {
    final ERechnungsdaten vorlage = NUR_STEUERNUMMER;
    return new ERechnungsdaten(
        vorlage.nummer(),
        vorlage.rechnungDatum(),
        vorlage.leistungszeitraum(),
        vorlage.verkaeufer(),
        vorlage.kaeufer(),
        vorlage.positionen(),
        vorlage.netto(),
        vorlage.steuersatz(),
        vorlage.steuer(),
        vorlage.brutto(),
        faelligkeit,
        zahlungsbedingung,
        null,
        null,
        null);
  }

  private static ERechnungsdaten mitVerkaeufer(final Verkaeufer verkaeufer) {
    return mitKaeufer(KUNDE, verkaeufer);
  }

  private static ERechnungsdaten mitKaeufer(final Kaeufer kaeufer) {
    return mitKaeufer(kaeufer, NUR_STEUERNUMMER.verkaeufer());
  }

  private static ERechnungsdaten mitKaeufer(final Kaeufer kaeufer, final Verkaeufer verkaeufer) {
    final ERechnungsdaten vorlage = NUR_STEUERNUMMER;
    return new ERechnungsdaten(
        vorlage.nummer(),
        vorlage.rechnungDatum(),
        vorlage.leistungszeitraum(),
        verkaeufer,
        kaeufer,
        vorlage.positionen(),
        vorlage.netto(),
        vorlage.steuersatz(),
        vorlage.steuer(),
        vorlage.brutto(),
        vorlage.faelligkeit(),
        vorlage.zahlungsbedingung(),
        vorlage.stornobezug(),
        vorlage.steuerbefreiung(),
        vorlage.steuerhinweis());
  }

  /** Zeilennummer, Bezeichnung, Preis, Menge, Steuerart, Kategorie, Satz und Betrag. */
  private static List<String> position(final byte[] xml, final int nummer) {
    return List.of(
        positionswert(xml, nummer, "ram:AssociatedDocumentLineDocument/ram:LineID"),
        positionswert(xml, nummer, "ram:SpecifiedTradeProduct/ram:Name"),
        positionswert(
            xml,
            nummer,
            "ram:SpecifiedLineTradeAgreement/ram:NetPriceProductTradePrice/ram:ChargeAmount"),
        positionswert(xml, nummer, "ram:SpecifiedLineTradeDelivery/ram:BilledQuantity"),
        positionswert(
            xml, nummer, "ram:SpecifiedLineTradeSettlement/ram:ApplicableTradeTax/ram:TypeCode"),
        positionswert(
            xml,
            nummer,
            "ram:SpecifiedLineTradeSettlement/ram:ApplicableTradeTax/ram:CategoryCode"),
        positionswert(
            xml,
            nummer,
            "ram:SpecifiedLineTradeSettlement/ram:ApplicableTradeTax/ram:RateApplicablePercent"),
        positionswert(
            xml,
            nummer,
            "ram:SpecifiedLineTradeSettlement"
                + "/ram:SpecifiedTradeSettlementLineMonetarySummation/ram:LineTotalAmount"));
  }

  private static String positionswert(final byte[] xml, final int nummer, final String pfad) {
    return wert(xml, HANDEL + "ram:IncludedSupplyChainTradeLineItem[" + nummer + "]/" + pfad);
  }

  /** Postleitzahl, Strasse, Ort und Land, in der Reihenfolge des Schemas. */
  private static List<String> anschrift(final byte[] xml, final String partei) {
    final String adresse = partei + "ram:PostalTradeAddress/";
    return List.of(
        wert(xml, adresse + "*[1][self::ram:PostcodeCode]"),
        wert(xml, adresse + "*[2][self::ram:LineOne]"),
        wert(xml, adresse + "*[3][self::ram:CityName]"),
        wert(xml, adresse + "*[4][self::ram:CountryID]"));
  }

  private static String wert(final byte[] xml, final String pfad) {
    return auswerten(xml, "string(" + pfad + ")");
  }

  private static int anzahl(final byte[] xml, final String pfad) {
    return Integer.parseInt(auswerten(xml, "count(" + pfad + ")"));
  }

  private static String auswerten(final byte[] xml, final String ausdruck) {
    try {
      final DocumentBuilderFactory fabrik = DocumentBuilderFactory.newInstance();
      fabrik.setNamespaceAware(true);
      final Document dokument = fabrik.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
      final XPath xpath = XPathFactory.newInstance().newXPath();
      xpath.setNamespaceContext(new Namensraeume());
      return xpath.evaluate(ausdruck, dokument);
    } catch (final ParserConfigurationException
        | SAXException
        | IOException
        | XPathExpressionException fehler) {
      throw new AssertionError("Die XML laesst sich nicht auswerten: " + ausdruck, fehler);
    }
  }

  /** Die drei Praefixe der CII. */
  private static final class Namensraeume implements NamespaceContext {

    @Override
    public String getNamespaceURI(final String praefix) {
      return NAMENSRAEUME.getOrDefault(praefix, XMLConstants.NULL_NS_URI);
    }

    @Override
    public String getPrefix(final String namensraum) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Iterator<String> getPrefixes(final String namensraum) {
      throw new UnsupportedOperationException();
    }
  }
}
