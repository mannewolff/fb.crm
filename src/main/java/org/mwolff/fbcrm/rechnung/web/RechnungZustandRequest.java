package org.mwolff.fbcrm.rechnung.web;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.domain.Rechnungszustand;

/**
 * Der Rumpf beim Umstellen des Zustands einer gestellten oder nachgetragenen Rechnung (Issue #253;
 * Plan #587, E4).
 *
 * <p>Das Ziel ist Pflicht: Ohne Ziel gibt es keinen Uebergang. Der Zustand steht als {@link
 * Rechnungszustand} und nicht als Text — was kein Zustand ist, laesst sich nicht wandeln und kommt
 * als 400 zurueck ({@code GlobalExceptionHandler}); eine eigene Pruefung dafuer waere eine zweite
 * Abschrift derselben Regel (dieselbe Form wie {@code RechnungAnlegenRequest} mit seinem Monat).
 *
 * <p><b>Welches Ziel zulaessig ist, entscheidet die Domaene</b> und nicht diese Annotation: Der Weg
 * nimmt jeden der vier Werte an, und {@code Rechnung#mitZustand} weist mit 409 ab, was keine der
 * drei Kanten ist. Ein {@code ENTWURF} im Rumpf ist kein Formfehler, sondern ein Uebergang, den der
 * Zustand nicht zulaesst.
 *
 * <p><b>Das Zahlungsdatum traegt bewusst keine Bean Validation</b> (Plan #587, E5): Bei {@code
 * BEZAHLT} ist es Pflicht, bei jedem anderen Ziel muss es fehlen, und es liegt zwischen
 * Rechnungsdatum und heute — das alles prueft der Anwendungsfall, und zwar erst nach Version und
 * Uebergang. Eine Annotation hier meldete eine 422, bevor feststeht, ob der Anwender ueberhaupt auf
 * dem aktuellen Stand ist (#507, Kriterium 18).
 *
 * @param zustand der neue Zustand der Rechnung
 * @param bezahltAm der Tag der Zahlung beim Markieren als bezahlt, sonst {@code null}
 */
public record RechnungZustandRequest(
    @NotNull Rechnungszustand zustand,
    // ohne Bean Validation: Pflicht und Grenzen prueft der Anwendungsfall (Plan #587, E5)
    @Nullable LocalDate bezahltAm) {}
