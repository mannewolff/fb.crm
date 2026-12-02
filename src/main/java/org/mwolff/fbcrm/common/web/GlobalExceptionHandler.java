package org.mwolff.fbcrm.common.web;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Bearbeitungskonflikt;
import org.mwolff.fbcrm.common.Feldfehler;
import org.mwolff.fbcrm.common.Uploadgrenze;
import org.mwolff.fbcrm.common.Urheber;
import org.mwolff.fbcrm.common.Urheberauskunft;
import org.mwolff.fbcrm.common.ZuVieleVersuche;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Die einzige Stelle, an der Fehler auf HTTP-Antworten abgebildet werden (CLAUDE-java.md §6.3).
 *
 * <p>Ausgegeben wird durchgaengig RFC-9457 Problem Details. Bean-Validation-Fehler und fachliche
 * {@link Feldfehler} bekommen die Erweiterung {@code fieldErrors}; alles Unerwartete wird als
 * generischer 500 beantwortet, damit weder Stacktrace noch interne Meldung nach aussen gelangt
 * (CLAUDE-security.md).
 */
/*
 * PMD.TooManyMethods: Die Klasse ist die einzige Stelle, an der Fehler auf HTTP-Antworten
 * abgebildet werden (CLAUDE-java.md §6.3), und traegt darum je Fehlerart einen Zweig. Mit dem
 * Zweig fuer die verweigerte Rolle (Plan #414, A9) und den beiden fuer den Bearbeitungskonflikt
 * (Plan #415, E4) sind es vierzehn Methoden; die Schwelle der Regel liegt bei zehn. Sie zu halten
 * hiesse, die Abbildung auf zwei Klassen zu verteilen — gegen genau die eine Stelle, um derentwillen
 * es die Klasse gibt.
 */
@SuppressWarnings("PMD.TooManyMethods")
@RestControllerAdvice
public class GlobalExceptionHandler {

  /** Antworttext fuer alles, was nicht fachlich vorgesehen ist. */
  public static final String GENERIC_DETAIL = "Ein unerwarteter Fehler ist aufgetreten.";

  /** Ersatztext, wenn eine Feldverletzung keine eigene Meldung mitbringt. */
  public static final String FALLBACK_FIELD_MESSAGE = "ist ungueltig";

  /** Antworttext, wenn ein Parameter der Anfrage sich nicht in seinen Typ wandeln laesst. */
  public static final String UNGUELTIGER_PARAMETER = "Ein Parameter der Anfrage ist ungueltig.";

  /** Antworttext, wenn der Rumpf der Anfrage sich nicht lesen laesst. */
  public static final String UNLESBARER_RUMPF = "Der Rumpf der Anfrage ist ungueltig.";

  /**
   * Antworttext, wenn die Rolle der Sitzung einen Weg nicht erlaubt (Plan #414, A9). Er nennt die
   * Rolle nicht beim Namen; gelesen wird er auch von {@code auth.web.VerbotenAntwort}.
   */
  public static final String VERBOTEN_DETAIL = "Das steht deiner Rolle nicht offen.";

  /** Antworttext, wenn der Stand des Eintrags inzwischen ein anderer ist (Plan #415, E4). */
  public static final String VERALTET_DETAIL = "Dieser Eintrag wurde inzwischen geändert.";

  /** Antworttext, wenn der Eintrag inzwischen geloescht wurde (Plan #415, E16). */
  public static final String GELOESCHT_DETAIL = "Dieser Eintrag wurde inzwischen gelöscht.";

  /** Antworttext, wenn der Eintrag inzwischen erledigt wurde (Plan #568, E6). */
  public static final String ERLEDIGT_DETAIL = "Dieser Eintrag wurde inzwischen erledigt.";

  private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  private final Urheberauskunft urheberauskunft;

  /**
   * Die Abbildung mit dem Weg zum Namen des Urhebers.
   *
   * @param urheberauskunft loest das Konto eines Bearbeitungskonflikts zum Namen auf (E6)
   */
  public GlobalExceptionHandler(final Urheberauskunft urheberauskunft) {
    this.urheberauskunft = urheberauskunft;
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ProblemDetail handleBeanValidation(final MethodArgumentNotValidException exception) {
    final Map<String, List<String>> fieldErrors =
        exception.getFieldErrors().stream()
            .collect(
                Collectors.groupingBy(
                    FieldError::getField,
                    LinkedHashMap::new,
                    Collectors.mapping(GlobalExceptionHandler::messageOf, Collectors.toList())));

    final ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Die Eingabe ist ungueltig.");
    problem.setTitle("Ungueltige Eingabe");
    problem.setProperty("fieldErrors", fieldErrors);
    return problem;
  }

  /**
   * Ein fachlicher Fehler, der die betroffenen Felder nennt (E22 des Angebot-Plans).
   *
   * <p>Bisher entstand {@code fieldErrors} allein aus der Bean Validation und damit immer mit 400,
   * waehrend ein {@code @ResponseStatus}-Fehler nur {@code detail} trug. Manche fachliche Pruefung
   * nennt aber ebenfalls Felder — die Versandpruefung des Angebots zaehlt alle fehlenden Angaben
   * auf einmal auf —, und ohne diesen Zweig muesste die Oberflaeche zwei Formen fuer dieselbe
   * Aussage lesen.
   *
   * <p>Statuscode und Text kommen aus demselben Weg wie bei jeder anderen fachlichen Ausnahme:
   * {@link #handleUnexpected} liest die {@code @ResponseStatus}-Annotation. Hier kommt nur die
   * Feldliste dazu — zwei Abbildungen fuer einen Statuscode liefen auseinander.
   *
   * <p>Der Zweig nennt bewusst {@link Feldfehler} und keine Ausnahme eines Fachmoduls: Sonst zeigte
   * {@code common} auf das Fachmodul und das Fachmodul auf {@code common} ({@code
   * ArchitectureTest}, {@code modules_thenFreeOfCycles}).
   */
  @ExceptionHandler(Feldfehler.class)
  public ProblemDetail handleFeldfehler(final Feldfehler exception) {
    final ProblemDetail problem = handleUnexpected(exception);
    problem.setProperty("fieldErrors", exception.felder());
    return problem;
  }

  /**
   * Ein Schritt beruht auf einem Stand, den es so nicht mehr gibt (Plan #415, E4, E6, E15, E16).
   *
   * <p>409 wie jeder fachliche Konflikt im Projekt, dazu die Erweiterung {@code konflikt}: An ihr,
   * nicht am Status, unterscheidet die Oberflaeche diese Lage von den anderen 409-Lagen. Den Namen
   * loest diese Stelle einmal ueber {@link Urheberauskunft} auf; der Anwendungsfall kennt nur die
   * Kennungen. Ob die fremde Aenderung die eigene aus einem anderen Fenster war, entscheidet der
   * Vergleich der Kennungen — ein Vergleich der Namen waere bei gleichnamigen Konten falsch (E15).
   *
   * <p>Was die Zeile nicht weiss oder die Auskunft nicht kennt, fehlt in der Erweiterung, statt
   * leer darin zu stehen.
   */
  @ExceptionHandler(Bearbeitungskonflikt.class)
  public ProblemDetail handleBearbeitungskonflikt(final Bearbeitungskonflikt exception) {
    final Map<String, Object> konflikt = new LinkedHashMap<>();
    konflikt.put("art", exception.art().wert());
    exception.zeitpunkt().ifPresent(zeitpunkt -> konflikt.put("geaendertAm", zeitpunkt.toString()));
    exception
        .urheberKonto()
        .ifPresent(
            konto ->
                urheberauskunft
                    .zu(konto)
                    .map(Urheber::anzeigename)
                    .ifPresent(name -> konflikt.put("geaendertVon", name)));
    konflikt.put(
        "eigenesFenster",
        exception.urheberKonto().isPresent()
            && exception.urheberKonto().getAsLong() == exception.handelndesKonto());
    final String detail =
        switch (exception.art()) {
          case VERALTET -> VERALTET_DETAIL;
          case GELOESCHT -> GELOESCHT_DETAIL;
          case ERLEDIGT -> ERLEDIGT_DETAIL;
        };
    return konfliktProblem(detail, konflikt);
  }

  /**
   * Zwei Transaktionen haben dieselbe Zeile zugleich geschrieben, und Hibernate hat es erst am
   * Zaehler {@code version} bemerkt (Plan #415, E4).
   *
   * <p>Der Vergleich im Anwendungsfall faengt den Regelfall; dieser Zweig faengt das Rennen
   * dazwischen. Ohne ihn fiele die Ausnahme in {@link #handleUnexpected} und kaeme als 500 zurueck.
   * Wer zugleich geschrieben hat, weiss an dieser Stelle niemand: Die Erweiterung nennt darum weder
   * Urheber noch Zeitpunkt, und die Meldung der Ausnahme, die Klassennamen traegt, bleibt drinnen.
   */
  @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
  public ProblemDetail handleOptimisticLocking(
      final ObjectOptimisticLockingFailureException exception) {
    return konfliktProblem(
        VERALTET_DETAIL,
        Map.of("art", Bearbeitungskonflikt.Art.VERALTET.wert(), "eigenesFenster", false));
  }

  /**
   * Ein Pfad- oder Anfrageparameter laesst sich nicht in seinen Typ wandeln — etwa ein unbekannter
   * Status als Filter oder eine Kennung aus Buchstaben.
   *
   * <p>Das ist eine fehlerhafte Anfrage (400) und kein Serverfehler: Ohne diesen Zweig fiele die
   * Ausnahme in {@link #handleUnexpected} und kaeme als 500 zurueck. Der Wert selbst geht nicht in
   * die Antwort; er stammt vom Aufrufer und sagt ihm nichts Neues.
   */
  @ExceptionHandler(TypeMismatchException.class)
  public ProblemDetail handleTypeMismatch(final TypeMismatchException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, UNGUELTIGER_PARAMETER);
  }

  /**
   * Der Rumpf einer Anfrage laesst sich nicht lesen — fehlerhaftes JSON oder ein Wert, der nicht in
   * sein Feld passt, etwa ein unbekannter Zustand in {@code RechnungZustandRequest} (Issue #253).
   *
   * <p>Das Gegenstueck zu {@link #handleTypeMismatch} fuer den Rumpf statt fuer die Parameter, und
   * aus demselben Grund: Das ist eine fehlerhafte Anfrage (400) und kein Serverfehler. Ohne diesen
   * Zweig fiele die Ausnahme in {@link #handleUnexpected} und kaeme als 500 zurueck — anders als
   * bei {@code TypeMismatchException} traegt {@code HttpMessageNotReadableException} keine {@code
   * ErrorResponse}, und die Lage sieht darum von dort aus unerwartet aus.
   *
   * <p>Die Meldung von Jackson geht <b>nicht</b> in die Antwort: Sie nennt Klassennamen und den
   * eingereichten Wert und sagt dem Aufrufer nichts, was er nicht selbst geschickt hat
   * (CLAUDE-security.md).
   */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ProblemDetail handleUnreadableBody(final HttpMessageNotReadableException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, UNLESBARER_RUMPF);
  }

  /**
   * Der Rumpf einer Anfrage ueberschreitet die Multipart-Grenze des Containers (Plan #150, E8).
   *
   * <p>Der Riegel greift, <b>bevor</b> ein Anwendungsfall zum Zuge kommt: Tomcat weist den Rumpf
   * beim Zerlegen ab, und ohne diesen Zweig fiele die Ausnahme in {@link #handleUnexpected} und
   * kaeme als 500 zurueck — ein Serverfehler fuer eine Datei, die zu gross ist.
   *
   * <p>Die Antwort nennt denselben Satz, den {@link Uploadgrenze} auch am Feld {@code datei}
   * liefert, wenn die Datei den Anwendungsfall erreicht. Zwei Meldungen fuer dieselbe Grenze liefen
   * auseinander; die Oberflaeche zeigt hier {@code detail}, weil eine abgebrochene Zerlegung keine
   * Felder kennt.
   *
   * <p>413 und nicht 400: Die Anfrage ist nicht fehlerhaft gebaut, sie ist zu gross.
   */
  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public ProblemDetail handleMaxUploadSize(final MaxUploadSizeExceededException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.PAYLOAD_TOO_LARGE, Uploadgrenze.MELDUNG);
  }

  /**
   * Ein Anwendungsfall weist einen Schritt ab, den die Rolle der Sitzung nicht erlaubt (Plan #414,
   * A9).
   *
   * <p>Die Zugangsregel selbst antwortet ueber {@code VerbotenAntwort}, bevor ein Controller zum
   * Zuge kommt. Kommt die Ausnahme dagegen aus einem Anwendungsfall hoch, fiele sie ohne diesen
   * Zweig in {@link #handleUnexpected} und kaeme als 500 zurueck. Beide Wege antworten mit
   * demselben Satz {@link #VERBOTEN_DETAIL}, nach dem Muster von {@link Uploadgrenze#MELDUNG}; die
   * Meldung der Ausnahme bleibt drinnen.
   */
  @ExceptionHandler(AccessDeniedException.class)
  public ProblemDetail handleAccessDenied(final AccessDeniedException exception) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, VERBOTEN_DETAIL);
  }

  /**
   * Eine Bremse hat gegriffen (E14 des Plans #395).
   *
   * <p>Status 429, eine Meldung mit der Wartezeit in ganzen Minuten und der Kopf {@code
   * Retry-After} in Sekunden. Beide entstehen allein aus der Wartezeit: Die Meldung ist fuer jede
   * Adresse und jede Zaehlart dieselbe und nennt keine von beiden (Kriterium 5 der fachlichen
   * Quelle #392). Auch {@code getMessage()} der Ausnahme geht bewusst nicht in die Antwort.
   *
   * <p>{@code Retry-After} rechnet aus denselben ganzen Minuten wie die Meldung, damit Kopf und
   * Text nicht auseinanderlaufen.
   */
  @ExceptionHandler(ZuVieleVersuche.class)
  public ResponseEntity<ProblemDetail> handleZuVieleVersuche(final ZuVieleVersuche exception) {
    final long minuten = exception.restwartezeit().toMinutes();
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, Long.toString(Duration.ofMinutes(minuten).toSeconds()))
        .body(
            ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, wartemeldung(minuten)));
  }

  @ExceptionHandler(Exception.class)
  public ProblemDetail handleUnexpected(final Exception exception) {
    // Spring meldet eigene Lagen (404, 405, 415, …) ueber ErrorResponse und bringt den
    // passenden Statuscode mit. Ohne diesen Zweig machte der generische 500 unten aus jedem
    // unbekannten Pfad einen Serverfehler.
    if (exception instanceof final ErrorResponse springEigen) {
      return springEigen.getBody();
    }
    final ResponseStatus status =
        AnnotatedElementUtils.findMergedAnnotation(exception.getClass(), ResponseStatus.class);
    if (status == null) {
      LOG.error("Unerwarteter Fehler beim Bearbeiten einer Anfrage", exception);
      return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_DETAIL);
    }
    return ProblemDetail.forStatusAndDetail(status.code(), detailOf(exception, status));
  }

  private static ProblemDetail konfliktProblem(
      final String detail, final Map<String, Object> konflikt) {
    final ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
    problem.setProperty("konflikt", konflikt);
    return problem;
  }

  private static String wartemeldung(final long minuten) {
    final String dauer = minuten == 1 ? "einer Minute" : minuten + " Minuten";
    return "Zu viele Versuche. Bitte in " + dauer + " erneut versuchen.";
  }

  private static String messageOf(final FieldError error) {
    final @Nullable String message = error.getDefaultMessage();
    return message == null ? FALLBACK_FIELD_MESSAGE : message;
  }

  private static String detailOf(final Exception exception, final ResponseStatus status) {
    final @Nullable String message = exception.getMessage();
    return message == null ? status.reason() : message;
  }
}
