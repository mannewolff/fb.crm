-- fb.crm — Das Zahlungsdatum einer bezahlten Rechnung (Plan #587, E2; fachliche Quelle #507).
--
-- Wer eine Rechnung als bezahlt markiert, haelt fest, wann das Geld kam. Gespeichert wird es an
-- beiden Aggregaten, die bezahlt werden koennen: an der Rechnung, die fb.crm gestellt hat, und an
-- der nachgetragenen. Die Faelligkeit dagegen wird nicht gespeichert, sondern aus Rechnungsdatum
-- und festgeschriebenem Zahlungsziel gerechnet (E1).
--
-- Die Nummer V45 aus dem Plan war bei der Umsetzung schon belegt (V45__angebotsdokument.sql); dies
-- ist die naechste freie.
--
-- Zwei harte Regeln sichert die Datenbank neben dem Aggregat ab (Datenintegritaet):
--   - Ein Zahlungsdatum gibt es nur im Zustand BEZAHLT. „Zurueck auf gestellt" und jeder andere
--     Ausgang entfernen es (#507, Kriterium 14).
--   - Ein Zahlungsdatum liegt nie vor dem Rechnungsdatum (#507, Kriterium 12). Die Grenze „nicht in
--     der Zukunft" haengt an der Uhr und steht darum in keinem CHECK.
--
-- Bewusst fehlt ein CHECK „bezahlt verlangt ein Datum": Rechnungen, die vor dieser Aenderung als
-- bezahlt markiert wurden, bleiben bezahlt und ohne Zahlungsdatum (#507, Kriterium 15).
--
-- Die Migration fuegt nur leere Spalten hinzu, jede bestehende Zeile erfuellt beide CHECKs. Der Weg
-- zurueck verliert allein die seither erfassten Zahlungsdaten:
--   ALTER TABLE rechnung DROP COLUMN bezahlt_am;
--   ALTER TABLE rechnung_nachgetragen DROP COLUMN bezahlt_am;

ALTER TABLE rechnung
    ADD COLUMN bezahlt_am date NULL,
    ADD CONSTRAINT rechnung_bezahlt_am_nur_bezahlt
        CHECK (bezahlt_am IS NULL OR zustand = 'BEZAHLT'),
    ADD CONSTRAINT rechnung_bezahlt_am_nicht_vor_rechnung
        CHECK (bezahlt_am IS NULL OR bezahlt_am >= rechnung_datum);

ALTER TABLE rechnung_nachgetragen
    ADD COLUMN bezahlt_am date NULL,
    ADD CONSTRAINT rechnung_nachgetragen_bezahlt_am_nur_bezahlt
        CHECK (bezahlt_am IS NULL OR zustand = 'BEZAHLT'),
    ADD CONSTRAINT rechnung_nachgetragen_bezahlt_am_nicht_vor_rechnung
        CHECK (bezahlt_am IS NULL OR bezahlt_am >= rechnung_datum);
