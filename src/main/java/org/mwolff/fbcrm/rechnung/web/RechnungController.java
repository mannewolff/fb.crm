package org.mwolff.fbcrm.rechnung.web;

import jakarta.validation.Valid;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.web.Anlagekopf;
import org.mwolff.fbcrm.common.web.Bedingungskopf;
import org.mwolff.fbcrm.rechnung.application.RechnungAendernUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungDokumentLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungLesenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungLoeschenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungStellenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungStornierenUseCase;
import org.mwolff.fbcrm.rechnung.application.RechnungZustandSetzenUseCase;
import org.mwolff.fbcrm.rechnung.application.Rechnungsdokument;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
 * Die Wege an der einzelnen Rechnung: lesen, aendern, loeschen, stellen, Zustand, Storno, Dokument
 * (Plan #169, E7, E11; Issue #253; Plan #514, E11).
 *
 * <p>Der Controller entscheidet nichts (CLAUDE-java.md §6.3). Was der Zustand zulaesst, entscheidet
 * die Domaene: Eine gestellte Rechnung laesst sich weder aendern noch loeschen noch ein zweites Mal
 * stellen, und alles drei ist 409 ({@code RechnungszustandPasstNicht}); umgekehrt gibt ein Entwurf
 * kein Dokument heraus, weil er keines hat, und das ist aus demselben Grund 409.
 *
 * <p><b>Warum {@code PUT} mit einem Rumpf antwortet.</b> Nach dem Aendern haben sich die
 * gerechneten Werte geaendert — Netto, Steuer, Brutto und je Zeile offen und Ueberschreitung —, und
 * die Maske soll sie ohne zweiten Aufruf zeigen. Gelesen wird dafuer derselbe Weg wie beim {@code
 * GET}: Zwei Abbildungen auf dieselbe Ansicht liefen auseinander.
 *
 * <p><b>Aendern, Stellen, Zustand und Storno legen den Stand vor</b> (#411, Kriterien 4 und 5; Plan
 * #415, E2, E3, E10, E14): Sie lesen {@link Bedingungskopf} aus {@code If-Match} und das handelnde
 * Konto aus der Sitzung. Fehlt der Kopf, antwortet der Weg mit 428, ohne den Anwendungsfall zu
 * fragen. Das Loeschen ebenso; ist der Entwurf inzwischen geloescht, antwortet jeder dieser Wege
 * mit 409 und {@code konflikt.art = "gelöscht"} (E16), das Lesen dagegen mit 404.
 */
@RestController
@RequestMapping("/api/rechnungen/{id}")
public class RechnungController {

  private final RechnungLesenUseCase lesenUseCase;
  private final RechnungAendernUseCase aendernUseCase;
  private final RechnungLoeschenUseCase loeschenUseCase;
  private final RechnungStellenUseCase stellenUseCase;
  private final RechnungZustandSetzenUseCase zustandUseCase;
  private final RechnungStornierenUseCase stornoUseCase;
  private final RechnungDokumentLesenUseCase dokumentUseCase;

  public RechnungController(
      final RechnungLesenUseCase lesenUseCase,
      final RechnungAendernUseCase aendernUseCase,
      final RechnungLoeschenUseCase loeschenUseCase,
      final RechnungStellenUseCase stellenUseCase,
      final RechnungZustandSetzenUseCase zustandUseCase,
      final RechnungStornierenUseCase stornoUseCase,
      final RechnungDokumentLesenUseCase dokumentUseCase) {
    this.lesenUseCase = lesenUseCase;
    this.aendernUseCase = aendernUseCase;
    this.loeschenUseCase = loeschenUseCase;
    this.stellenUseCase = stellenUseCase;
    this.zustandUseCase = zustandUseCase;
    this.stornoUseCase = stornoUseCase;
    this.dokumentUseCase = dokumentUseCase;
  }

  /** Die Rechnung samt den Zeilen ihrer Maske. */
  @GetMapping
  public RechnungResponse lesen(@PathVariable final long id) {
    return RechnungResponse.of(lesenUseCase.lese(id));
  }

  /**
   * Aendert den Entwurf als Ganzes und liefert seinen neuen Stand (Kriterien 4, 5, 10).
   *
   * <p>Der Kopf steht vor dem Rumpf: Fehlt er, weist der Weg mit 428 ab, bevor der Rumpf gelesen
   * und geprueft wird (Plan #415, E3).
   */
  @PutMapping
  public RechnungResponse aendern(
      @PathVariable final long id,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId,
      @Valid @RequestBody final RechnungRequest anfrage) {
    aendernUseCase.aendere(id, anfrage.daten(stand.version(), accountId));
    return RechnungResponse.of(lesenUseCase.lese(id));
  }

  /**
   * Stellt den Entwurf und liefert die gestellte Rechnung (Kriterien 13 bis 16, 18 und 27).
   *
   * <p>Gelesen wird dafuer derselbe Weg wie beim {@code GET}, damit die gestellte Rechnung nach dem
   * Stellen genauso aussieht wie nach dem Neuladen. 200 und nicht 201: Es entsteht keine neue
   * Ressource, die vorhandene wechselt ihren Zustand.
   *
   * <p>Vorgelegt wird allein der Stand des Entwurfs (Plan #415, E10).
   */
  @PostMapping("/stellen")
  public RechnungResponse stellen(
      @PathVariable final long id,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId) {
    stellenUseCase.stelle(id, stand.version(), accountId);
    return RechnungResponse.of(lesenUseCase.lese(id));
  }

  /**
   * Stellt die gestellte Rechnung auf bezahlt, abgeschrieben oder zurueck auf gestellt (#253).
   *
   * <p><b>Ein Weg fuer alle drei Ziele</b> und nicht je Ziel ein eigener Pfad nach dem Muster von
   * {@code /stellen}: Das Ziel steht im Rumpf, und Controller wie Client bleiben schmal. {@code
   * /stellen} bleibt trotzdem eigen — es zieht eine Nummer und erzeugt ein Dokument, waehrend hier
   * nur ein Zustand wechselt.
   *
   * <p>{@code PUT} und nicht {@code POST}: Der Aufruf setzt den Zustand auf den genannten Wert, und
   * ein zweiter Aufruf mit demselben Rumpf aendert nichts mehr daran — er faellt dann als
   * unzulaessiger Uebergang mit 409 heraus, weil keine der drei Kanten im Kreis fuehrt.
   *
   * <p>Gelesen wird danach derselbe Weg wie beim {@code GET}, wie beim Stellen und aus demselben
   * Grund: Zwei Abbildungen auf dieselbe Ansicht liefen auseinander.
   */
  @PutMapping("/zustand")
  public RechnungResponse zustand(
      @PathVariable final long id,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId,
      @Valid @RequestBody final RechnungZustandRequest anfrage) {
    zustandUseCase.setze(id, anfrage.zustand(), anfrage.bezahltAm(), stand.version(), accountId);
    return RechnungResponse.of(lesenUseCase.lese(id));
  }

  /**
   * Storniert die gestellte Rechnung, mit oder ohne Grund, und liefert sie als storniert (Plan
   * #514, E11; #509, Kriterien 2 bis 4 und 21).
   *
   * <p>Ein eigener Weg und nicht ein Ziel von {@code /zustand}: Das Storno zieht eine Nummer und
   * legt ein zweites Dokument an, die Stornorechnung. Die Antwort ist trotzdem die Rechnung, an der
   * storniert wurde, gelesen wie beim {@code GET}; sie nennt ihre Stornorechnung. Vorgelegt wird
   * allein der Stand dieser Rechnung, nicht der des Angebots (Kriterium 21). Ein fehlender Rumpf
   * heisst „ohne Grund". Die Rollenregel steht unveraendert in {@code SecurityConfig}: Ein {@code
   * POST} unter {@code /api/**} verlangt C-Level oder Employee.
   */
  @PostMapping("/storno")
  public RechnungResponse stornieren(
      @PathVariable final long id,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId,
      @Valid @RequestBody(required = false) final @Nullable RechnungStornoRequest anfrage) {
    stornoUseCase.storniere(
        id, anfrage == null ? null : anfrage.grund(), stand.version(), accountId);
    return RechnungResponse.of(lesenUseCase.lese(id));
  }

  /**
   * Gibt das archivierte Dokument der gestellten Rechnung heraus (Kriterium 24, E11).
   *
   * <p><b>Dieselben strengen Kopfzeilen wie bei den Anlagen am Angebot</b>, und aus demselben
   * Grund: {@code attachment} statt Anzeige, die Sandbox-Regel als letzte Schranke, falls ein
   * Empfaenger den Inhalt doch rendert. Der {@code Content-Type} ist hier fest {@code
   * application/pdf} und folgt nicht einer gespeicherten Art — die Anwendung hat das Dokument
   * selbst gedruckt und weiss, was es ist. {@code X-Content-Type-Options: nosniff} und {@code
   * X-Frame-Options: DENY} stehen nicht in dieser Klasse, weil sie aus den Spring-Security-Vorgaben
   * auf jede Antwort gehen; {@code RechnungDokumentIT} prueft, dass sie <b>auch auf diesem Weg</b>
   * ankommen.
   *
   * <p>Keine Aenderung an {@code SecurityConfig}: Der Weg faellt unter das bestehende {@code
   * /api/**} fuer angemeldete Benutzer.
   */
  @GetMapping("/dokument")
  public ResponseEntity<Resource> dokument(@PathVariable final long id) {
    final Rechnungsdokument dokument = dokumentUseCase.lese(id);
    return ResponseEntity.ok()
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            Anlagekopf.contentDisposition(Rechnungsdateiname.fuer(dokument)))
        .header(Anlagekopf.INHALTSREGEL, Anlagekopf.SANDKASTEN)
        .contentType(MediaType.APPLICATION_PDF)
        .contentLength(dokument.groesse())
        .body(new InputStreamResource(dokument.inhalt()));
  }

  /**
   * Loescht den Entwurf (Kriterium 12) — mit Kennzeichen, auf dem vorgelegten Stand (Plan #415,
   * E16, E17).
   */
  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void loeschen(
      @PathVariable final long id,
      final Bedingungskopf stand,
      @AuthenticationPrincipal final Long accountId) {
    loeschenUseCase.loesche(id, stand.version(), accountId);
  }
}
