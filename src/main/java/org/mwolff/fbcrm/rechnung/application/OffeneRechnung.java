package org.mwolff.fbcrm.rechnung.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Eine Rechnung, auf die noch Geld fehlt (Issue #285).
 *
 * <p>„Offen" heisst {@link org.mwolff.fbcrm.rechnung.domain.Rechnungszustand#istOffen()} — gestellt
 * und noch nicht bezahlt, fuer die von fb.crm geschriebene Rechnung wie fuer die nachgetragene
 * gleich. Eine bezahlte, eine abgeschriebene und ein Entwurf stehen hier nicht: Die ersten beiden
 * sind ausgegangen, der dritte ist noch gar nicht draussen.
 *
 * <p><b>Die Zeile traegt ihre Art</b>, wie {@link Rechnungslistenzeile}: Erst Art und Kennung
 * zusammen bezeichnen eine Rechnung, denn die beiden Arten haben zwei Kennungsraeume — und die
 * Oberflaeche waehlt daran den Weg (Plan #259, E18).
 *
 * <p><b>Netto und nicht Brutto</b> (Entscheidung am Issue): Die Startseite rechnet durchweg netto,
 * und darum ist {@link Rechnungslistenzeile} hier nicht wiederverwendbar — sie traegt nur Brutto.
 * Mehr als diese acht Angaben braucht die Startseite nicht; den Zustand traegt die Zeile nicht,
 * denn jede Zeile dieser Liste hat denselben.
 *
 * <p>Die Nummer steht ohne {@code null} da: Eine gestellte Rechnung traegt sie, und eine
 * nachgetragene wird nur mit ihr erfasst.
 *
 * <p><b>Faelligkeit und Ueberfaelligkeit stehen fertig darin</b> (Plan #587, E3, E12): fuer den
 * Tag, an dem die Liste gebaut wurde, ueber {@link Faelligkeitsangaben} — dieselbe Stelle, an der
 * die Seite der Rechnung und die Uebersicht sie lesen. Die Startseite rechnet nichts nach (#216).
 * Eine nachgetragene Rechnung hat keine Faelligkeit und ist nie ueberfaellig (#507, Kriterium 10).
 *
 * @param nachgetragen ob die Rechnung nachgetragen und nicht von fb.crm geschrieben ist
 * @param id Kennung der Rechnung im Raum ihrer Art
 * @param nummer die Rechnungsnummer
 * @param firmaName der heutige Name der Firma, an die die Rechnung geht
 * @param rechnungDatum Datum der Rechnung
 * @param netto der Nettobetrag
 * @param faelligAm der Tag der Faelligkeit, oder {@code null} bei der nachgetragenen Rechnung
 * @param ueberfaellig ob die Rechnung an dem Tag, fuer den die Liste gebaut wurde, ueberfaellig ist
 */
public record OffeneRechnung(
    boolean nachgetragen,
    long id,
    String nummer,
    String firmaName,
    LocalDate rechnungDatum,
    BigDecimal netto,
    @Nullable LocalDate faelligAm,
    boolean ueberfaellig) {}
