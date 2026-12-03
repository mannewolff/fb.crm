package org.mwolff.fbcrm.rechnung.web;

import jakarta.validation.Valid;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.rechnung.application.AngebotseinstellungenLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.AngebotseinstellungenPflegenUseCase;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die zwei Wege der Einstellungen zur Angebotsnummer: lesen und fortschreiben (fachliche Quelle
 * #504, Kriterien 16 bis 18; Plan #578, E14, E15).
 *
 * <p>Gebaut wie {@link RechnungseinstellungenController}: {@code PUT} legt den Stand mit {@code
 * If-Match} vor, ohne Kopf antwortet der Weg mit 428, und die Antwort traegt den neuen Stand.
 *
 * <p>Wer was darf, regelt {@code SecurityConfig}: Der Pfad steht in deren Liste der Einstellungen —
 * lesen C-Level und ReadOnly, schreiben nur C-Level (E15).
 */
@RestController
@RequestMapping("/api/angebot/einstellungen")
public class AngebotseinstellungenController {

  private final AngebotseinstellungenLesenUseCase lesenUseCase;
  private final AngebotseinstellungenPflegenUseCase pflegenUseCase;

  public AngebotseinstellungenController(
      final AngebotseinstellungenLesenUseCase lesenUseCase,
      final AngebotseinstellungenPflegenUseCase pflegenUseCase) {
    this.lesenUseCase = lesenUseCase;
    this.pflegenUseCase = pflegenUseCase;
  }

  /** Die Einstellungen; auf einer frischen Instanz die Vorgabe der Migration. */
  @GetMapping
  public AngebotseinstellungenResponse lesen() {
    return AngebotseinstellungenResponse.of(lesenUseCase.lese());
  }

  /** Schreibt die Einstellungen fort und antwortet mit dem neuen Stand. */
  @PutMapping
  public AngebotseinstellungenResponse pflegen(
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId,
      @Valid @RequestBody final AngebotseinstellungenRequest anfrage) {
    return AngebotseinstellungenResponse.of(
        pflegenUseCase.pflege(
            anfrage.einstellungen(), anfrage.naechsteNummer(), stand.version(), accountId));
  }
}
