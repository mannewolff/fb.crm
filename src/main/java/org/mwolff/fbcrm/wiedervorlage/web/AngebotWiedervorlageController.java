package org.mwolff.fbcrm.wiedervorlage.web;

import jakarta.validation.Valid;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageUseCase;
import org.mwolff.fbcrm.wiedervorlage.domain.Traeger;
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
 * Die Wege der Wiedervorlage am Angebot (Plan #568, E5, E7; fachliche Quelle #502), nach dem Muster
 * des Verlaufs an der Firma. Das Gegenstueck an der Firma ({@link FirmaWiedervorlageController})
 * ruft denselben Anwendungsfall mit dem anderen {@link Traeger}; dieser Controller traegt nur die
 * Abbildung des Pfads (E20).
 *
 * <p>Eigene Wege unter {@code /api/angebote/{angebotId}/wiedervorlage} und keine Wiedervorlage in
 * der Antwort des Traegers: Beide Staende bleiben getrennt (Kriterium 15).
 *
 * <p>Der Controller entscheidet nichts (CLAUDE-java.md §6.3). Wer speichert, ist das angemeldete
 * Konto aus der Sitzung ({@link AuthenticationPrincipal}), nicht aus dem Rumpf (Plan #414, A7).
 *
 * <p><b>Aendern und Erledigen legen den Stand vor</b> (E5): {@code PUT} und {@code DELETE} lesen
 * {@link Bedingungskopf}; ohne {@code If-Match} antworten sie 428, ohne den Anwendungsfall zu
 * fragen. {@code POST} bleibt ohne Kopf und antwortet 201.
 *
 * <p>Keine Aenderung an {@code SecurityConfig} (E13): Schreibende Wege unter {@code /api/**} sind
 * C-Level und Employee vorbehalten, ReadOnly bekommt 403.
 */
@RestController
@RequestMapping("/api/angebote/{angebotId}/wiedervorlage")
public class AngebotWiedervorlageController {

  private final WiedervorlageUseCase useCase;

  public AngebotWiedervorlageController(final WiedervorlageUseCase useCase) {
    this.useCase = useCase;
  }

  /** Die Wiedervorlage, oder {@code null}, wenn keine gesetzt ist (Kriterium 1). */
  @GetMapping
  public WiedervorlageLesenResponse lesen(@PathVariable final long angebotId) {
    return WiedervorlageLesenResponse.of(useCase.lesen(new Traeger.Angebot(angebotId)));
  }

  /** Setzt die Wiedervorlage (Kriterien 1 bis 4). */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public WiedervorlageResponse setzen(
      @PathVariable final long angebotId,
      @AuthenticationPrincipal final Long accountId,
      @Valid @RequestBody final WiedervorlageRequest anfrage) {
    return WiedervorlageResponse.of(
        useCase.setzen(
            new Traeger.Angebot(angebotId), anfrage.datum(), anfrage.notiz(), accountId));
  }

  /**
   * Aendert Datum und Notiz auf dem vorgelegten Stand (Kriterium 4).
   *
   * <p>Der Kopf steht vor dem Rumpf: Fehlt er, weist der Weg mit 428 ab, bevor der Rumpf geprueft
   * wird.
   */
  @PutMapping
  public WiedervorlageResponse aendern(
      @PathVariable final long angebotId,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId,
      @Valid @RequestBody final WiedervorlageRequest anfrage) {
    return WiedervorlageResponse.of(
        useCase.aendern(
            new Traeger.Angebot(angebotId),
            stand.version(),
            anfrage.datum(),
            anfrage.notiz(),
            accountId));
  }

  /** Erledigt die Wiedervorlage auf dem vorgelegten Stand (Kriterium 5). */
  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void erledigen(
      @PathVariable final long angebotId,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId) {
    useCase.erledigen(new Traeger.Angebot(angebotId), stand.version(), accountId);
  }
}
