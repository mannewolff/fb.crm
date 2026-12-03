package org.mwolff.fbcrm.rechnung.application;

import org.mwolff.fbcrm.angebot.domain.Angebotsanlage;

/**
 * Was das Erzeugen eines Angebotsdokuments hinterlaesst (Plan #578, E14): die neue Anlage am
 * Angebot und die Nummer, die sie traegt.
 *
 * <p>Die Nummer steht neben der Anlage und nicht nur in ihrem Dateinamen: Der Dateiname ist
 * gesaeubert ({@link Belegdateiname}), die Nummer zeigt die Ansicht, wie sie vergeben wurde.
 *
 * @param anlage die neu abgelegte Anlage mit dem PDF
 * @param angebotsnummer die Angebotsnummer — beim ersten Erzeugen frisch vergeben, sonst die alte
 */
public record Angebotsdokument(Angebotsanlage anlage, String angebotsnummer) {}
