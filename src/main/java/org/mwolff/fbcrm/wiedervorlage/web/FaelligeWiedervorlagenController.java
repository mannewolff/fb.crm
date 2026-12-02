package org.mwolff.fbcrm.wiedervorlage.web;

import java.time.LocalDate;
import org.mwolff.fbcrm.wiedervorlage.application.WiedervorlageUseCase;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die faelligen Wiedervorlagen fuer die Karte der Startseite (Plan #568, E7, E8; fachliche Quelle
 * #502, Kriterien 6 bis 8).
 *
 * <p><b>{@code bis} ist Pflicht</b> (E8): Die Oberflaeche schickt ihren Kalendertag in der
 * Schreibweise {@code JJJJ-MM-TT}, denn „heute" ist der Tag in der Ortszeit der Person, nicht die
 * Uhr des Servers. Fehlt der Parameter oder laesst er sich nicht wandeln, antwortet die vorhandene
 * Fehlerbehandlung mit 400. Sicherheit ist nicht beruehrt: {@code bis} grenzt nur eine Liste ein,
 * die jede angemeldete Person ohnehin ganz sehen darf.
 */
@RestController
public class FaelligeWiedervorlagenController {

  private final WiedervorlageUseCase useCase;

  public FaelligeWiedervorlagenController(final WiedervorlageUseCase useCase) {
    this.useCase = useCase;
  }

  /** Alle nicht erledigten Wiedervorlagen bis einschliesslich {@code bis}, die aelteste zuerst. */
  @GetMapping("/api/wiedervorlagen/faellig")
  public FaelligeWiedervorlagenResponse faellige(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) final LocalDate bis) {
    return FaelligeWiedervorlagenResponse.of(useCase.faellige(bis));
  }
}
