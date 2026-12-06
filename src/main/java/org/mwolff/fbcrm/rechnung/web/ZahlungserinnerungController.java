package org.mwolff.fbcrm.rechnung.web;

import java.util.List;
import java.util.UUID;
import org.mwolff.fbcrm.common.web.Anlagekopf;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.rechnung.application.ZahlungserinnerungErzeugenUseCase;
import org.mwolff.fbcrm.rechnung.application.ZahlungserinnerungenLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.Zahlungserinnerungsdokument;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Die Zahlungserinnerungen einer Rechnung: erzeugen, auflisten, herunterladen (Plan #597, E2, E4,
 * E13; #511, Kriterien 2, 8, 9, 14 bis 16).
 *
 * <p>Der Controller entscheidet nichts (CLAUDE-java.md §6.3): Ob eine Erinnerung entsteht,
 * entscheidet {@link ZahlungserinnerungErzeugenUseCase}, und jede Abweisung kommt als fachliche
 * Ausnahme ueber {@code GlobalExceptionHandler} hinaus.
 *
 * <p><b>Kein Aendern und kein Loeschen</b> (Kriterium 9, E13): Es gibt keinen {@code PUT}, keinen
 * {@code PATCH} und keinen {@code DELETE}.
 *
 * <p><b>Zugang.</b> Keine Aenderung an {@code SecurityConfig}: Ein {@code POST} unter {@code
 * /api/**} verlangt C-Level oder Employee, ein {@code GET} steht jeder Rolle offen (Kriterium 14).
 */
@RestController
@RequestMapping("/api/rechnungen/{id}/zahlungserinnerungen")
public class ZahlungserinnerungController {

  /** Der Kopf, der die Absicht eines Klicks kennzeichnet (E2). */
  static final String SCHLUESSELKOPF = "Idempotency-Key";

  private final ZahlungserinnerungErzeugenUseCase erzeugenUseCase;
  private final ZahlungserinnerungenLesenUseCase lesenUseCase;

  public ZahlungserinnerungController(
      final ZahlungserinnerungErzeugenUseCase erzeugenUseCase,
      final ZahlungserinnerungenLesenUseCase lesenUseCase) {
    this.erzeugenUseCase = erzeugenUseCase;
    this.lesenUseCase = lesenUseCase;
  }

  /**
   * Erzeugt eine Zahlungserinnerung auf dem vorgelegten Stand der Rechnung (E2, E4).
   *
   * <p>201 mit dem neuen Eintrag; kommt derselbe Schluessel noch einmal, 200 mit dem schon
   * abgelegten. Fehlt {@code Idempotency-Key} oder ist er keine UUID, weist Spring die Anfrage mit
   * 400 ab, bevor der Anwendungsfall gefragt wird; fehlt {@code If-Match}, mit 428.
   */
  @PostMapping
  public ResponseEntity<ZahlungserinnerungResponse> erzeugen(
      @PathVariable final long id,
      final Bedingungskopf stand,
      @RequestHeader(SCHLUESSELKOPF) final UUID anfrage,
      @AuthenticationPrincipal final Long accountId) {
    final ZahlungserinnerungErzeugenUseCase.Erzeugt erzeugt =
        erzeugenUseCase.erzeuge(id, stand.version(), anfrage, accountId);
    return ResponseEntity.status(erzeugt.wiederholt() ? HttpStatus.OK : HttpStatus.CREATED)
        .body(ZahlungserinnerungResponse.of(erzeugt.erinnerung(), erzeugt.dateiname()));
  }

  /** Die Erinnerungen der Rechnung, die neueste zuerst (Kriterium 8). */
  @GetMapping
  public List<ZahlungserinnerungResponse> liste(@PathVariable final long id) {
    return lesenUseCase.liste(id).stream()
        .map(eintrag -> ZahlungserinnerungResponse.of(eintrag.erinnerung(), eintrag.dateiname()))
        .toList();
  }

  /**
   * Gibt das abgelegte Dokument einer Erinnerung heraus (Kriterium 9, E13).
   *
   * <p>Dieselben strengen Kopfzeilen wie beim Rechnungsdokument: {@code attachment} statt Anzeige
   * und die Sandbox-Regel als letzte Schranke.
   */
  @GetMapping("/{erinnerungId}/dokument")
  public ResponseEntity<Resource> dokument(
      @PathVariable final long id, @PathVariable final long erinnerungId) {
    final Zahlungserinnerungsdokument dokument = lesenUseCase.dokument(id, erinnerungId);
    return ResponseEntity.ok()
        .header(
            HttpHeaders.CONTENT_DISPOSITION, Anlagekopf.contentDisposition(dokument.dateiname()))
        .header(Anlagekopf.INHALTSREGEL, Anlagekopf.SANDKASTEN)
        .contentType(MediaType.APPLICATION_PDF)
        .contentLength(dokument.groesse())
        .body(new InputStreamResource(dokument.inhalt()));
  }
}
