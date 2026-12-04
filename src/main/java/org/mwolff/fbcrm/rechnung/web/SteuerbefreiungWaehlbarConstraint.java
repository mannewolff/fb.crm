package org.mwolff.fbcrm.rechnung.web;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Die Wahl der Mehrwertsteuer am Entwurf ist ein waehlbarer Grund oder keiner (Plan #608, E6).
 *
 * <p>Die Betriebsart {@link Steuerbefreiung#KLEINUNTERNEHMER} steht in derselben Aufzaehlung wie
 * die drei Gruende, damit das Stellen sie festschreiben kann; waehlen laesst sie sich nicht. Die
 * API setzt das durch, die Oberflaeche fuehrt nur (CLAUDE-security.md): Ohne diese Regel stuende
 * ein Entwurf mit diesem Wert bei ausgeschaltetem Schalter als Kleinunternehmer da.
 *
 * <p>Eine Pruefregel und nicht die Invariante in {@code Rechnung.geaendert} allein: Die wirft eine
 * {@code IllegalArgumentException}, und die waere nach aussen ein 500. Die Bean Validation laeuft
 * davor und macht daraus {@code fieldErrors} am Feld {@code steuerbefreiung}. Gefragt wird {@link
 * Steuerbefreiung#waehlbar()}, dieselbe Regel wie in der Domaene.
 *
 * <p>{@code null} ist gueltig: ohne Wahl wird mit Mehrwertsteuer gestellt.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.RECORD_COMPONENT, ElementType.FIELD, ElementType.PARAMETER})
@Constraint(validatedBy = SteuerbefreiungWaehlbarConstraint.Validator.class)
public @interface SteuerbefreiungWaehlbarConstraint {

  /** Der Text, den eine nicht waehlbare Betriebsart am Feld zurueckbekommt. */
  String MELDUNG =
      "Der Kleinunternehmer-Betrieb ist kein Grund, den man am Entwurf wählt; er gilt über den"
          + " Schalter in den Rechnungseinstellungen.";

  /** Die Meldung der Verletzung. */
  String message() default MELDUNG;

  /** Validierungsgruppen; von Bean Validation verlangt. */
  Class<?>[] groups() default {};

  /** Nutzlast; von Bean Validation verlangt. */
  Class<? extends Payload>[] payload() default {};

  /** Prueft die Wahl, indem sie {@link Steuerbefreiung#waehlbar()} befragt. */
  class Validator
      implements ConstraintValidator<SteuerbefreiungWaehlbarConstraint, Steuerbefreiung> {

    @Override
    public boolean isValid(
        final @Nullable Steuerbefreiung wahl, final @Nullable ConstraintValidatorContext kontext) {
      return wahl == null || wahl.waehlbar();
    }
  }
}
