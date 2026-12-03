package org.mwolff.fbcrm.angebot.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.angebot.application.Kundenangaben;
import org.mwolff.fbcrm.angebot.domain.Angebot;
import org.mwolff.fbcrm.angebot.domain.Angebotsstatus;

/**
 * Ein Angebot mit seinen Positionen, wie die Detailansicht es zeigt (Issue #127).
 *
 * <p>Die {@code summe} kommt gerechnet und steht in keiner Spalte: die Addition der gerundeten
 * Positionsbetraege (E5). Die Namen von Firma und Ansprechpartner kommen aus dem heutigen Bestand.
 *
 * @param id technische Id
 * @param firmaId Kennung der Firma, an die das Angebot geht
 * @param firmaName Name der Firma
 * @param ansprechpartnerId Kennung des Ansprechpartners, oder {@code null}
 * @param ansprechpartnerName Name des Ansprechpartners, oder {@code null}
 * @param intern ob das Angebot die eigene interne Arbeit festhaelt (Issue #226)
 * @param status wie weit das Angebot gediehen ist; am stornierten Angebot der Status, aus dem
 *     storniert wurde
 * @param storniert ob das Angebot storniert ist (Issue #334)
 * @param stornoGrund warum storniert wurde, oder {@code null} — ohne Grund oder ohne Storno
 * @param angebotDatum Datum des Angebots
 * @param angebotsnummer die Angebotsnummer, oder {@code null}, solange kein Angebotsdokument
 *     erzeugt wurde (Plan #578, E2)
 * @param gueltigBis bis wann das Angebot gilt, oder {@code null}
 * @param titel die einzeilige Benennung des Angebots, oder {@code null} fuer ein Angebot von vor
 *     dieser Aenderung (Issue #316)
 * @param beschreibung der Text des Angebots, oder {@code null}
 * @param positionen die Positionen in ihrer Reihenfolge
 * @param summe die Netto-Summe, gerechnet
 * @param version der Stand des Angebots; die Maske legt ihn beim Speichern als {@code If-Match}
 *     wieder vor (Plan #415, E2)
 * @param geaendertVon Kennung des Kontos, das das Angebot zuletzt geaendert hat, oder {@code null}
 */
public record AngebotResponse(
    long id,
    long firmaId,
    String firmaName,
    @Nullable Long ansprechpartnerId,
    @Nullable String ansprechpartnerName,
    boolean intern,
    Angebotsstatus status,
    boolean storniert,
    @Nullable String stornoGrund,
    LocalDate angebotDatum,
    @Nullable String angebotsnummer,
    @Nullable LocalDate gueltigBis,
    @Nullable String titel,
    @Nullable String beschreibung,
    List<AngebotPositionResponse> positionen,
    BigDecimal summe,
    long version,
    @Nullable Long geaendertVon) {

  /** Die Sicht der Oberflaeche auf ein Angebot, beschriftet mit den Namen seines Kunden. */
  static AngebotResponse of(final Angebot angebot, final Kundenangaben kunde) {
    return new AngebotResponse(
        angebot.requireId(),
        angebot.firmaId(),
        kunde.firmaName(),
        angebot.ansprechpartnerId(),
        kunde.ansprechpartnerName(),
        angebot.intern(),
        angebot.status(),
        angebot.storniert(),
        angebot.stornoGrund(),
        angebot.angebotDatum(),
        angebot.angebotsnummer(),
        angebot.gueltigBis(),
        angebot.titel(),
        angebot.beschreibung(),
        angebot.positionen().stream().map(AngebotPositionResponse::of).toList(),
        angebot.summe(),
        angebot.version(),
        angebot.geaendertVon());
  }
}
