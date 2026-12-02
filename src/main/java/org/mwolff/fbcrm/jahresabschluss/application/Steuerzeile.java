package org.mwolff.fbcrm.jahresabschluss.application;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;
import org.mwolff.fbcrm.rechnung.domain.Steuerbefreiung;

/**
 * Netto und Umsatzsteuer der Rechnungen eines Jahres zu einem Steuersatz (#287, Kriterium 6; Plan
 * #288, E13).
 *
 * <p>Eine Zeile je Grund ohne Mehrwertsteuer (Plan #544, E12) traegt den Grund und den Satz 0,00,
 * mit dem ihre Rechnungen festgeschrieben sind; ihre Umsatzsteuer ist 0,00.
 *
 * @param satz der Steuersatz in Prozent mit zwei Nachkommastellen; {@code null} fuer die
 *     nachgetragenen Rechnungen — „Steuersatz nicht erfasst"
 * @param grund der Grund ohne Mehrwertsteuer in der Zeile dieses Grundes, sonst {@code null}
 * @param netto die Summe netto der Rechnungen zu diesem Satz oder Grund, auf den Cent
 * @param umsatzsteuer ihre Summe brutto minus ihre Summe netto
 */
public record Steuerzeile(
    @Nullable BigDecimal satz,
    @Nullable Steuerbefreiung grund,
    BigDecimal netto,
    BigDecimal umsatzsteuer) {}
