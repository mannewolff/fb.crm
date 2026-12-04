package org.mwolff.fbcrm.rechnung.infrastructure;

import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Anschrift;
import org.mwolff.fbcrm.common.Einheit;
import org.mwolff.fbcrm.common.ExcludeFromJacocoGeneratedReport;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Kaeufer;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Position;
import org.mwolff.fbcrm.rechnung.application.ERechnungsdaten.Verkaeufer;
import org.mwolff.fbcrm.rechnung.application.ERechnungsschreiber;
import org.mwolff.fbcrm.rechnung.application.Stornobezug;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.springframework.stereotype.Component;

/**
 * Setzt den Port {@link ERechnungsschreiber} um: CII D16B nach EN 16931, geschrieben mit {@code
 * javax.xml.stream} aus dem JDK (Plan #461, E1).
 *
 * <p>Wie der Drucker absichtlich duenn: Was in der E-Rechnung steht, ist in {@link ERechnungsdaten}
 * entschieden. Hier wird es an die Stelle geschrieben, die die Norm vorsieht, in der Reihenfolge
 * des Schemas. Geschrieben wird nur, was fb.crm fuellt — Kopf, Positionen, Verkaeufer und Kaeufer,
 * Zahlung, Steuer und Summen —, und eine fehlende freiwillige Angabe hinterlaesst kein leeres
 * Element.
 *
 * <p>Die Festlegungen des Plans: die Einheiten als Codes nach UN/ECE Rec. 20 (E6), der
 * Leistungszeitraum als Hinweis (E7), die SEPA-Ueberweisung mit Faelligkeit und gedrucktem
 * Zahlungssatz (E8), die Steuerkennungen mit ihrem Schema und das Land des Verkaeufers fest {@code
 * DE} (E9). Fehlt die USt-IdNr., steht die Steuernummer zusaetzlich als Kennung des Verkaeufers
 * (BT-29), weil die Regel BR-CO-26 eine Kennung verlangt und BT-32 dafuer nicht genuegt.
 *
 * <p>Die Betraege stehen mit zwei Nachkommastellen und sind die, die die Rechnung gerechnet hat;
 * Menge, Einzelpreis und Steuersatz stehen, wie sie sind.
 *
 * <p><b>Die Stornorechnung</b> erkennt der Schreiber allein am {@link Stornobezug} (Plan #514, E7,
 * E8). Sie traegt die Belegart 384, „korrigierte Rechnung", den Bezug auf die Ursprungsrechnung als
 * {@code InvoiceReferencedDocument} mit Nummer und Datum (BT-25, BT-26) und zusaetzlich als Hinweis
 * (BT-22). Faelligkeit (BT-9) und Zahlungsbedingung (BT-20) fehlen; BR-CO-25 verlangt sie bei
 * negativem Zahlbetrag nicht. Mengen, Positionsbetraege, Summen und Steuer stehen negativ, der
 * Einzelpreis positiv, wie BR-27 es verlangt — das Vorzeichen bringen die Daten mit, hier wird
 * nichts negiert.
 *
 * <p><b>Ohne Mehrwertsteuer</b> (Plan #544, E10) traegt die Rechnung die Steuerkategorie ihres
 * Grundes, im Kopf und in jeder Position: {@code AE} fuer den Geschaeftskunden im EU-Ausland,
 * {@code O} fuer den Kunden ausserhalb der EU, {@code E} fuer die Bildungsleistung und fuer die
 * Betriebsart Kleinunternehmer, deren Verkaeuferkennung bleibt wie mit Mehrwertsteuer (Plan #608,
 * E8); ohne Grund bleibt es bei {@code S}. Der festgeschriebene Hinweis steht als Befreiungsgrund
 * (BT-120), bei {@code AE} und {@code O} mit seinem Code (BT-121). Bei {@code O} steht kein Satz
 * (BR-O-05, BR-O-06) und keine USt-IdNr. als {@code VA}, weder beim Verkaeufer noch beim Kaeufer
 * (BR-O-02); die Kennung des Verkaeufers (BT-29) ist dann die Steuernummer oder, ohne sie, die
 * eigene USt-IdNr. ohne Schema, damit BR-CO-26 haelt. Die USt-IdNr. des Kaeufers (BT-48) steht
 * allein bei {@code AE}, wo BR-AE-02 sie verlangt.
 */
/*
 * PMD.TooManyMethods: Jede Methode schreibt einen Abschnitt der Norm — Kopf, Position, Partei,
 * Anschrift, Zahlung, Steuer, Summen. Sie auf mehrere Klassen zu verteilen, risse die eine
 * Reihenfolge des Schemas auseinander, die nur am Stueck zu lesen ist.
 */
@SuppressWarnings("PMD.TooManyMethods")
@Component
class CiiSchreiber implements ERechnungsschreiber {

  private static final String RSM = "urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100";

  private static final String RAM =
      "urn:un:unece:uncefact:data:standard:ReusableAggregateBusinessInformationEntity:100";

  private static final String UDT = "urn:un:unece:uncefact:data:standard:UnqualifiedDataType:100";

  /** Der Namensraum des formatierten Datums im Bezug auf die Ursprungsrechnung (BT-26). */
  private static final String QDT = "urn:un:unece:uncefact:data:standard:QualifiedDataType:100";

  /** Das Profil EN 16931 ohne Erweiterung (BT-24). */
  private static final String PROFIL = "urn:cen.eu:en16931:2017";

  /** Handelsrechnung (BT-3). */
  private static final String RECHNUNG = "380";

  /** Korrigierte Rechnung (BT-3): die Belegart der Stornorechnung (Plan #514, E7). */
  private static final String KORRIGIERTE_RECHNUNG = "384";

  /** Das Element, das in CII einen Code aus einer Codeliste traegt. */
  private static final String TYPE_CODE = "TypeCode";

  /** SEPA-Ueberweisung (BT-81, E8). */
  private static final String SEPA_UEBERWEISUNG = "58";

  /** Das Schema der Umsatzsteuer-Identifikationsnummer (BT-31, BT-48). */
  private static final String UST_ID = "VA";

  private static final String UMSATZSTEUER = "VAT";

  private static final String EURO = "EUR";

  /** Das Land des Verkaeufers (E9). */
  private static final String DEUTSCHLAND = "DE";

  /** Datumsformat 102 der UN/CEFACT: „20261001". */
  private static final String FORMAT_102 = "102";

  private static final DateTimeFormatter DATUM = DateTimeFormatter.BASIC_ISO_DATE;

  private static final int CENT = 2;

  /**
   * Die Steuerkategorie (BT-151, BT-118) mit dem Code des Befreiungsgrunds (BT-121) und der Angabe,
   * ob ein Satz steht (Plan #544, E10).
   */
  private enum Steuerkategorie {
    NORMALSATZ("S", null, true),
    REVERSE_CHARGE("AE", "VATEX-EU-AE", true),
    NICHT_STEUERBAR("O", "VATEX-EU-O", false),
    STEUERFREI("E", null, true);

    private final String code;
    private final @Nullable String befreiungscode;
    private final boolean mitSatz;

    Steuerkategorie(
        final String code, final @Nullable String befreiungscode, final boolean mitSatz) {
      this.code = code;
      this.befreiungscode = befreiungscode;
      this.mitSatz = mitSatz;
    }

    static Steuerkategorie zu(final @Nullable Steuerbefreiung grund) {
      if (grund == null) {
        return NORMALSATZ;
      }
      return switch (grund) {
        case GESCHAEFTSKUNDE_EU -> REVERSE_CHARGE;
        case AUSSERHALB_EU -> NICHT_STEUERBAR;
        case BILDUNGSLEISTUNG, KLEINUNTERNEHMER -> STEUERFREI;
      };
    }
  }

  /*
   * Ausgenommen ist allein dieser Rahmen, nicht die Arbeit darin: Der XMLStreamException-Zweig ist
   * mit einem StringWriter und Namen aus Konstanten nicht erreichbar, und ein Test dafuer
   * muesste die Bibliothek verbiegen. Methodengenaue Ausnahme nach CLAUDE-java.md §5.4, wie bei
   * PdfBoxDrucker.drucke; geschrieben() bleibt in Abdeckung und Mutationstest, geprueft von
   * CiiSchreiberTest.
   */
  @Override
  @ExcludeFromJacocoGeneratedReport
  public byte[] cii(final ERechnungsdaten daten) {
    try {
      return geschrieben(daten);
    } catch (final XMLStreamException nichtErreichbar) {
      throw new IllegalStateException(
          "Die E-Rechnung liess sich nicht schreiben.", nichtErreichbar);
    }
  }

  private static byte[] geschrieben(final ERechnungsdaten daten) throws XMLStreamException {
    // Der Schreiber des JDK und kein anderer, den der Klassenpfad anbietet (E1): Er schreibt in
    // den Text durch, ohne zu puffern — ein flush() am Ende aenderte nichts, und dass die XML
    // vollstaendig ist, lesen die Tests am Ergebnis ab. In UTF-8 wird erst am Ende kodiert.
    final StringWriter text = new StringWriter();
    final XMLStreamWriter xml = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(text);
    xml.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
    xml.writeStartElement("rsm", "CrossIndustryInvoice", RSM);
    xml.writeNamespace("rsm", RSM);
    xml.writeNamespace("ram", RAM);
    xml.writeNamespace("udt", UDT);
    xml.writeNamespace("qdt", QDT);
    kontext(xml);
    kopf(xml, daten);
    final Steuerkategorie kategorie = Steuerkategorie.zu(daten.steuerbefreiung());
    xml.writeStartElement("rsm", "SupplyChainTradeTransaction", RSM);
    for (int i = 0; i < daten.positionen().size(); i++) {
      position(xml, i + 1, daten.positionen().get(i), kategorie, daten.steuersatz());
    }
    vereinbarung(xml, daten.verkaeufer(), daten.kaeufer(), kategorie);
    xml.writeEmptyElement("ram", "ApplicableHeaderTradeDelivery", RAM);
    abrechnung(xml, daten, kategorie);
    xml.writeEndElement();
    xml.writeEndElement();
    return text.toString().getBytes(StandardCharsets.UTF_8);
  }

  private static void kontext(final XMLStreamWriter xml) throws XMLStreamException {
    xml.writeStartElement("rsm", "ExchangedDocumentContext", RSM);
    beginne(xml, "GuidelineSpecifiedDocumentContextParameter");
    element(xml, "ID", PROFIL);
    xml.writeEndElement();
    xml.writeEndElement();
  }

  private static void kopf(final XMLStreamWriter xml, final ERechnungsdaten daten)
      throws XMLStreamException {
    xml.writeStartElement("rsm", "ExchangedDocument", RSM);
    final @Nullable Stornobezug bezug = daten.stornobezug();
    element(xml, "ID", daten.nummer());
    element(xml, TYPE_CODE, bezug == null ? RECHNUNG : KORRIGIERTE_RECHNUNG);
    zeitpunkt(xml, "IssueDateTime", daten.rechnungDatum());
    if (bezug != null) {
      hinweis(xml, "Stornorechnung " + bezug.zeile());
    }
    final String leistungszeitraum = daten.leistungszeitraum();
    if (leistungszeitraum != null) {
      hinweis(xml, "Leistungszeitraum: " + leistungszeitraum);
    }
    xml.writeEndElement();
  }

  /** Ein Hinweis zum Beleg (BT-22). */
  private static void hinweis(final XMLStreamWriter xml, final String text)
      throws XMLStreamException {
    beginne(xml, "IncludedNote");
    element(xml, "Content", text);
    xml.writeEndElement();
  }

  private static void position(
      final XMLStreamWriter xml,
      final int zeile,
      final Position position,
      final Steuerkategorie kategorie,
      final BigDecimal satz)
      throws XMLStreamException {
    beginne(xml, "IncludedSupplyChainTradeLineItem");
    beginne(xml, "AssociatedDocumentLineDocument");
    element(xml, "LineID", Integer.toString(zeile));
    xml.writeEndElement();
    beginne(xml, "SpecifiedTradeProduct");
    element(xml, "Name", position.bezeichnung());
    xml.writeEndElement();
    beginne(xml, "SpecifiedLineTradeAgreement");
    beginne(xml, "NetPriceProductTradePrice");
    element(xml, "ChargeAmount", position.einzelpreis().toPlainString());
    xml.writeEndElement();
    xml.writeEndElement();
    beginne(xml, "SpecifiedLineTradeDelivery");
    beginne(xml, "BilledQuantity");
    xml.writeAttribute("unitCode", einheitencode(position.einheit()));
    xml.writeCharacters(position.menge().toPlainString());
    xml.writeEndElement();
    xml.writeEndElement();
    beginne(xml, "SpecifiedLineTradeSettlement");
    beginne(xml, "ApplicableTradeTax");
    element(xml, TYPE_CODE, UMSATZSTEUER);
    element(xml, "CategoryCode", kategorie.code);
    satz(xml, kategorie, satz);
    xml.writeEndElement();
    beginne(xml, "SpecifiedTradeSettlementLineMonetarySummation");
    element(xml, "LineTotalAmount", betrag(position.betrag()));
    xml.writeEndElement();
    xml.writeEndElement();
    xml.writeEndElement();
  }

  /** Die Einheit als Code nach UN/ECE Rec. 20 (E6). */
  private static String einheitencode(final Einheit einheit) {
    return switch (einheit) {
      case STUNDE -> "HUR";
      case PERSONENTAG -> "DAY";
      case PAUSCHAL -> "LS";
    };
  }

  /**
   * Verkaeufer und Kaeufer mit ihren Steuerkennungen. Steht die eigene USt-IdNr. nicht als {@code
   * VA} — weil sie fehlt oder weil die Kategorie {@code O} sie verbietet —, traegt der Verkaeufer
   * eine Kennung (BT-29): die Steuernummer, sonst die USt-IdNr. (BR-CO-26, E10).
   */
  private static void vereinbarung(
      final XMLStreamWriter xml,
      final Verkaeufer verkaeufer,
      final Kaeufer kaeufer,
      final Steuerkategorie kategorie)
      throws XMLStreamException {
    final boolean mitUstId = kategorie != Steuerkategorie.NICHT_STEUERBAR;
    final @Nullable String eigeneUstId = mitUstId ? verkaeufer.umsatzsteuerId() : null;
    beginne(xml, "ApplicableHeaderTradeAgreement");
    beginne(xml, "SellerTradeParty");
    if (eigeneUstId == null) {
      final @Nullable String steuernummer = verkaeufer.steuernummer();
      wennVorhanden(xml, "ID", steuernummer == null ? verkaeufer.umsatzsteuerId() : steuernummer);
    }
    element(xml, "Name", verkaeufer.name());
    anschrift(xml, verkaeufer.anschrift(), DEUTSCHLAND);
    steuerkennung(xml, UST_ID, eigeneUstId);
    steuerkennung(xml, "FC", verkaeufer.steuernummer());
    xml.writeEndElement();
    beginne(xml, "BuyerTradeParty");
    element(xml, "Name", kaeufer.name());
    anschrift(xml, kaeufer.anschrift(), kaeufer.landKuerzel());
    if (kategorie == Steuerkategorie.REVERSE_CHARGE) {
      steuerkennung(xml, UST_ID, kaeufer.umsatzsteuerId());
    }
    xml.writeEndElement();
    xml.writeEndElement();
  }

  private static void anschrift(
      final XMLStreamWriter xml, final Anschrift anschrift, final String land)
      throws XMLStreamException {
    beginne(xml, "PostalTradeAddress");
    wennVorhanden(xml, "PostcodeCode", anschrift.plz());
    wennVorhanden(xml, "LineOne", anschrift.strasse());
    wennVorhanden(xml, "CityName", anschrift.ort());
    element(xml, "CountryID", land);
    xml.writeEndElement();
  }

  private static void steuerkennung(
      final XMLStreamWriter xml, final String schema, final @Nullable String kennung)
      throws XMLStreamException {
    if (kennung != null) {
      beginne(xml, "SpecifiedTaxRegistration");
      beginne(xml, "ID");
      xml.writeAttribute("schemeID", schema);
      xml.writeCharacters(kennung);
      xml.writeEndElement();
      xml.writeEndElement();
    }
  }

  private static void abrechnung(
      final XMLStreamWriter xml, final ERechnungsdaten daten, final Steuerkategorie kategorie)
      throws XMLStreamException {
    beginne(xml, "ApplicableHeaderTradeSettlement");
    element(xml, "InvoiceCurrencyCode", EURO);
    zahlungsart(xml, daten.verkaeufer());
    beginne(xml, "ApplicableTradeTax");
    element(xml, "CalculatedAmount", betrag(daten.steuer()));
    element(xml, TYPE_CODE, UMSATZSTEUER);
    wennVorhanden(xml, "ExemptionReason", daten.steuerhinweis());
    element(xml, "BasisAmount", betrag(daten.netto()));
    element(xml, "CategoryCode", kategorie.code);
    wennVorhanden(xml, "ExemptionReasonCode", kategorie.befreiungscode);
    satz(xml, kategorie, daten.steuersatz());
    xml.writeEndElement();
    zahlungsbedingung(xml, daten);
    summen(xml, daten);
    bezug(xml, daten.stornobezug());
    xml.writeEndElement();
  }

  /**
   * Zahlungsbedingung (BT-20) und Faelligkeit (BT-9); fehlen beide, wie bei der Stornorechnung,
   * entsteht kein leeres Element.
   */
  private static void zahlungsbedingung(final XMLStreamWriter xml, final ERechnungsdaten daten)
      throws XMLStreamException {
    final @Nullable String bedingung = daten.zahlungsbedingung();
    final @Nullable LocalDate faelligkeit = daten.faelligkeit();
    if (bedingung == null && faelligkeit == null) {
      return;
    }
    beginne(xml, "SpecifiedTradePaymentTerms");
    wennVorhanden(xml, "Description", bedingung);
    if (faelligkeit != null) {
      zeitpunkt(xml, "DueDateDateTime", faelligkeit);
    }
    xml.writeEndElement();
  }

  /** Der Steuersatz, wie er ist; die Kategorie {@code O} traegt keinen (BR-O-05, BR-O-06). */
  private static void satz(
      final XMLStreamWriter xml, final Steuerkategorie kategorie, final BigDecimal satz)
      throws XMLStreamException {
    if (kategorie.mitSatz) {
      element(xml, "RateApplicablePercent", satz.toPlainString());
    }
  }

  /** Der Bezug auf die Ursprungsrechnung mit Nummer und Datum (BT-25, BT-26). */
  private static void bezug(final XMLStreamWriter xml, final @Nullable Stornobezug bezug)
      throws XMLStreamException {
    if (bezug == null) {
      return;
    }
    beginne(xml, "InvoiceReferencedDocument");
    element(xml, "IssuerAssignedID", bezug.nummer());
    beginne(xml, "FormattedIssueDateTime");
    xml.writeStartElement("qdt", "DateTimeString", QDT);
    xml.writeAttribute("format", FORMAT_102);
    xml.writeCharacters(DATUM.format(bezug.datum()));
    xml.writeEndElement();
    xml.writeEndElement();
    xml.writeEndElement();
  }

  private static void zahlungsart(final XMLStreamWriter xml, final Verkaeufer verkaeufer)
      throws XMLStreamException {
    beginne(xml, "SpecifiedTradeSettlementPaymentMeans");
    element(xml, TYPE_CODE, SEPA_UEBERWEISUNG);
    beginne(xml, "PayeePartyCreditorFinancialAccount");
    element(xml, "IBANID", verkaeufer.iban().elektronisch());
    element(xml, "AccountName", verkaeufer.kontoinhaber());
    xml.writeEndElement();
    final String bic = verkaeufer.bic();
    if (bic != null) {
      beginne(xml, "PayeeSpecifiedCreditorFinancialInstitution");
      element(xml, "BICID", bic);
      xml.writeEndElement();
    }
    xml.writeEndElement();
  }

  private static void summen(final XMLStreamWriter xml, final ERechnungsdaten daten)
      throws XMLStreamException {
    beginne(xml, "SpecifiedTradeSettlementHeaderMonetarySummation");
    element(xml, "LineTotalAmount", betrag(daten.netto()));
    element(xml, "TaxBasisTotalAmount", betrag(daten.netto()));
    beginne(xml, "TaxTotalAmount");
    xml.writeAttribute("currencyID", EURO);
    xml.writeCharacters(betrag(daten.steuer()));
    xml.writeEndElement();
    element(xml, "GrandTotalAmount", betrag(daten.brutto()));
    element(xml, "DuePayableAmount", betrag(daten.brutto()));
    xml.writeEndElement();
  }

  private static void zeitpunkt(final XMLStreamWriter xml, final String name, final LocalDate tag)
      throws XMLStreamException {
    beginne(xml, name);
    xml.writeStartElement("udt", "DateTimeString", UDT);
    xml.writeAttribute("format", FORMAT_102);
    xml.writeCharacters(DATUM.format(tag));
    xml.writeEndElement();
    xml.writeEndElement();
  }

  /**
   * Ein Betrag mit zwei Nachkommastellen; gerundet wird hier nichts, das hat die Rechnung getan.
   */
  private static String betrag(final BigDecimal wert) {
    return wert.setScale(CENT, RoundingMode.UNNECESSARY).toPlainString();
  }

  private static void wennVorhanden(
      final XMLStreamWriter xml, final String name, final @Nullable String wert)
      throws XMLStreamException {
    if (wert != null) {
      element(xml, name, wert);
    }
  }

  private static void element(final XMLStreamWriter xml, final String name, final String wert)
      throws XMLStreamException {
    beginne(xml, name);
    xml.writeCharacters(wert);
    xml.writeEndElement();
  }

  private static void beginne(final XMLStreamWriter xml, final String name)
      throws XMLStreamException {
    xml.writeStartElement("ram", name, RAM);
  }
}
