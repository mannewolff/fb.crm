package org.mwolff.fbcrm.rechnung.web;

import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.rechnung.application.AngebotsdokumentUseCase;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Der Weg zum Angebotsdokument (fachliche Quelle #504, Kriterien 1, 5, 18, 19; Plan #578, E1, E14,
 * E15).
 *
 * <p>{@code POST}, weil jeder Aufruf eine weitere Anlage anlegt. Der vorgelegte Stand kommt aus
 * {@code If-Match}, das handelnde Konto aus der Sitzung; fehlt der Kopf, weist der Weg mit 428 ab,
 * ohne den Anwendungsfall zu fragen. Wer erzeugen darf, setzt die Zugangsregel fuer {@code POST}
 * unter {@code /api/**} durch (E15) — der Controller entscheidet nichts (CLAUDE-java.md §6.3).
 */
@RestController
public class AngebotsdokumentController {

  private final AngebotsdokumentUseCase useCase;

  public AngebotsdokumentController(final AngebotsdokumentUseCase useCase) {
    this.useCase = useCase;
  }

  /** Erzeugt das Angebotsdokument auf dem vorgelegten Stand und liefert Anlage und Nummer. */
  @PostMapping("/api/angebote/{id}/dokument")
  @ResponseStatus(HttpStatus.CREATED)
  public AngebotsdokumentResponse erzeugen(
      @PathVariable final long id,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId) {
    return AngebotsdokumentResponse.of(useCase.erzeuge(id, stand.version(), accountId));
  }
}
