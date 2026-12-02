package org.mwolff.fbcrm.rechnung.application;

import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.common.Laenderliste;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Der gewaehlte Grund, ohne Mehrwertsteuer zu stellen, passt nicht zum Land des Kunden (fachliche
 * Quelle #542, Kriterium 5; Plan #544, E8).
 *
 * <p>Eine eigene Ausnahme und kein weiterer Grund an {@link RechnungAusserhalbDesUmfangs}: Deren
 * Vorsatz „kann nicht als E-Rechnung stellen" traefe diese Abweisung nicht. Die Meldung nennt den
 * Grund mit seinem Namen aus {@link Steuerbefreiung#anzeigename()} und das Land mit seinem
 * deutschen Namen aus der {@link Laenderliste}.
 *
 * <p>422 wie {@link RechnungAusserhalbDesUmfangs}: Die Rechnung ist im richtigen Zustand, nur ihr
 * Inhalt traegt den Schritt nicht. Die Meldung ist das {@code detail} der Antwort.
 */
@ResponseStatus(code = HttpStatus.UNPROCESSABLE_ENTITY)
public final class SteuergrundPasstNichtZumLand extends RuntimeException {

  /**
   * Die Abweisung mit Grund und Land.
   *
   * @param grund der gewaehlte Grund
   * @param landKuerzel das Kuerzel des Landes des Kunden, oder {@code null}, wenn es fehlt
   */
  SteuergrundPasstNichtZumLand(final Steuerbefreiung grund, final @Nullable String landKuerzel) {
    super(
        "Der Grund „"
            + grund.anzeigename()
            + "“ passt nicht zum Land des Kunden ("
            + landname(landKuerzel)
            + ").");
  }

  /* Ein unbekanntes Kuerzel steht, wie es ist; ein fehlendes Land bleibt ohne Namen. */
  private static String landname(final @Nullable String landKuerzel) {
    return Objects.requireNonNullElse(
        Laenderliste.name(landKuerzel), Objects.requireNonNullElse(landKuerzel, "ohne Angabe"));
  }
}
