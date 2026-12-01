package org.mwolff.fbcrm.firma.web;

import jakarta.validation.Valid;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.firma.application.VerlaufUseCase;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die Wege des Verlaufs an der Firma (Plan #527, E10; fachliche Quelle #500), nach dem Muster der
 * Kommentare am Angebot.
 *
 * <p>Eigene Wege unter {@code /api/firmen/{firmaId}/verlauf} und keine Liste in {@code
 * FirmaResponse}: Die Firmenantwort kommt nach jedem Speichern und Umschalten zurueck und truege
 * den Verlauf sonst mit.
 *
 * <p>Der Controller entscheidet nichts (CLAUDE-java.md §6.3). Der Verfasser ist das angemeldete
 * Konto aus der Sitzung ({@link AuthenticationPrincipal}), nicht aus dem Rumpf (Plan #414, A7).
 *
 * <p><b>Aendern und Loeschen legen den Stand vor</b> (Kriterium 10): {@code PUT} und {@code DELETE}
 * lesen {@link Bedingungskopf}; ohne {@code If-Match} antworten sie 428, ohne den Anwendungsfall zu
 * fragen. {@code POST} bleibt ohne Kopf — ein neuer Eintrag wird immer ohne Rueckfrage geschrieben.
 *
 * <p>Keine Aenderung an {@code SecurityConfig} (E11): Schreibende Wege unter {@code /api/**} sind
 * C-Level und Employee vorbehalten, ReadOnly bekommt 403.
 */
@RestController
@RequestMapping("/api/firmen/{firmaId}/verlauf")
public class FirmaVerlaufController {

  private final VerlaufUseCase useCase;

  public FirmaVerlaufController(final VerlaufUseCase useCase) {
    this.useCase = useCase;
  }

  /** Der Verlauf der Firma, neuester zuerst (Kriterium 6). */
  @GetMapping
  public FirmaVerlaufResponse liste(@PathVariable final long firmaId) {
    return FirmaVerlaufResponse.of(useCase.liste(firmaId));
  }

  /** Schreibt einen Eintrag in den Verlauf der Firma (Kriterien 2 bis 5). */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public FirmaVerlaufseintragResponse schreiben(
      @PathVariable final long firmaId,
      @AuthenticationPrincipal final Long accountId,
      @Valid @RequestBody final FirmaVerlaufRequest anfrage) {
    return FirmaVerlaufseintragResponse.of(
        useCase.schreibe(firmaId, anfrage.text(), anfrage.ansprechpartnerId(), accountId));
  }

  /**
   * Aendert Text und genannten Ansprechpartner eines Eintrags auf dem vorgelegten Stand (Kriterium
   * 7).
   *
   * <p>Der Kopf steht vor dem Rumpf: Fehlt er, weist der Weg mit 428 ab, bevor der Rumpf geprueft
   * wird.
   */
  @PutMapping("/{eintragId}")
  public FirmaVerlaufseintragResponse aendern(
      @PathVariable final long firmaId,
      @PathVariable final long eintragId,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId,
      @Valid @RequestBody final FirmaVerlaufRequest anfrage) {
    return FirmaVerlaufseintragResponse.of(
        useCase.aendere(
            firmaId,
            eintragId,
            stand.version(),
            anfrage.text(),
            anfrage.ansprechpartnerId(),
            accountId));
  }

  /** Loescht den Eintrag mit Kennzeichen auf dem vorgelegten Stand (Kriterium 8). */
  @DeleteMapping("/{eintragId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void loeschen(
      @PathVariable final long firmaId,
      @PathVariable final long eintragId,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId) {
    useCase.loesche(firmaId, eintragId, stand.version(), accountId);
  }
}
