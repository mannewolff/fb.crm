package org.mwolff.fbcrm.rechnung.application;

import java.util.List;
import java.util.Objects;
import org.mwolff.fbcrm.rechnung.domain.DokumentSpeicher;
import org.mwolff.fbcrm.rechnung.domain.Rechnung;
import org.mwolff.fbcrm.rechnung.domain.RechnungRepository;
import org.mwolff.fbcrm.rechnung.domain.Zahlungserinnerung;
import org.mwolff.fbcrm.rechnung.domain.ZahlungserinnerungRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Zahlungserinnerungen einer Rechnung: die Liste und das abgelegte Dokument einer Erinnerung
 * (Plan #597, E13; #511, Kriterien 2, 9 und 11).
 *
 * <p><b>Das Dokument wird gelesen und nicht gedruckt</b>, wie beim Rechnungsdokument ({@link
 * RechnungDokumentLesenUseCase}): Bei jedem Herunterladen kommt dasselbe Dokument, auch wenn danach
 * Briefpapier oder eigene Angaben geaendert wurden (Kriterium 9).
 *
 * <p>Abgewiesen wird nur, was es nicht gibt: eine unbekannte Rechnung mit {@link
 * RechnungNichtGefunden}, eine Erinnerung, die nicht an dieser Rechnung haengt, mit {@link
 * ZahlungserinnerungNichtGefunden} — beides 404. Der Zustand der Rechnung zaehlt nicht: Ist sie
 * inzwischen bezahlt, abgeschrieben oder storniert, bleiben ihre Erinnerungen abrufbar (Kriterium
 * 11). Auch das Loeschkennzeichen zaehlt nicht; geloescht wird nur ein Entwurf, und an einem
 * Entwurf haengt keine Erinnerung.
 */
@Service
@Transactional(readOnly = true)
public class ZahlungserinnerungenLesenUseCase {

  private final RechnungRepository rechnungen;
  private final ZahlungserinnerungRepository erinnerungen;
  private final DokumentSpeicher dokumente;

  ZahlungserinnerungenLesenUseCase(
      final RechnungRepository rechnungen,
      final ZahlungserinnerungRepository erinnerungen,
      final DokumentSpeicher dokumente) {
    this.rechnungen = rechnungen;
    this.erinnerungen = erinnerungen;
    this.dokumente = dokumente;
  }

  /**
   * Die Erinnerungen einer Rechnung, die neueste zuerst (#511, Kriterium 8), je mit dem Namen,
   * unter dem ihr Dokument hinausgeht (Plan #597, E4).
   *
   * @param rechnungId Kennung der Rechnung
   * @return die Erinnerungen, leer ohne Erinnerung
   * @throws RechnungNichtGefunden wenn es die Rechnung nicht gibt
   */
  public List<Zahlungserinnerungseintrag> liste(final long rechnungId) {
    final Rechnung rechnung = rechnung(rechnungId);
    // Eine Erinnerung entsteht nur an einer gestellten Rechnung, und die traegt ihre Nummer; ein
    // Entwurf ohne Nummer hat keine Erinnerung, und nach seiner Nummer wird nie gefragt.
    return erinnerungen.findeZu(rechnungId).stream()
        .map(
            erinnerung ->
                Zahlungserinnerungseintrag.von(
                    erinnerung, Objects.requireNonNull(rechnung.nummer())))
        .toList();
  }

  /**
   * Das abgelegte Dokument einer Erinnerung samt ihrem Dateinamen.
   *
   * @param rechnungId Kennung der Rechnung
   * @param erinnerungId Kennung der Erinnerung
   * @return das Dokument, Byte fuer Byte wie abgelegt
   * @throws RechnungNichtGefunden wenn es die Rechnung nicht gibt
   * @throws ZahlungserinnerungNichtGefunden wenn die Erinnerung nicht an dieser Rechnung haengt
   */
  public Zahlungserinnerungsdokument dokument(final long rechnungId, final long erinnerungId) {
    final Rechnung rechnung = rechnung(rechnungId);
    final Zahlungserinnerung erinnerung =
        erinnerungen
            .findeEine(rechnungId, erinnerungId)
            .orElseThrow(ZahlungserinnerungNichtGefunden::new);
    // Eine Erinnerung entsteht nur an einer gestellten Rechnung, und die traegt ihre Nummer.
    return Zahlungserinnerungsdokument.von(
        Objects.requireNonNull(rechnung.nummer()),
        erinnerung.datum(),
        dokumente.lies(erinnerung.pdfSchluessel()));
  }

  private Rechnung rechnung(final long rechnungId) {
    return rechnungen.findById(rechnungId).orElseThrow(RechnungNichtGefunden::new);
  }
}
