-- fb.crm — Der Kleinunternehmer nach § 19 UStG als Betriebsart (Issue #609; Plan #608, E1 und E13;
-- fachliche Quelle #556).
--
-- E1 — Der Schalter steht als Spalte kleinunternehmer an der einen Zeile der Rechnungseinstellungen
-- und wird mit demselben PUT samt Versionspruefung gespeichert wie Steuersatz und Zahlungsziel. Er
-- ist ausgeschaltet, bis ihn jemand einschaltet (#556, Kriterium 1); der Steuersatz bleibt daneben
-- gespeichert (Kriterium 2).
--
-- E13 — Die Datenbank sichert die Betriebsart an der Rechnung selbst ab, je Zusage ein CHECK mit
-- eigenem Namen:
--
--   rechnung_steuerbefreiung_wert       aus V43 gedroppt und neu angelegt: die drei Gruende und
--                                       die Betriebsart KLEINUNTERNEHMER
--   rechnung_kleinunternehmer_gestellt  KLEINUNTERNEHMER steht nur ausserhalb des Entwurfs; am
--                                       Entwurf ist die Betriebsart keine Wahl, sie kommt erst mit
--                                       dem Stellen an die Rechnung
--
-- rechnung_steuerbefreiung_gestellt aus V43 gilt unveraendert auch fuer KLEINUNTERNEHMER: gestellt
-- heisst Satz 0 und festgeschriebener Hinweis.
--
-- Kein UPDATE auf vorhandene Zeilen: Die Spalte entsteht mit der Vorgabe false, und keine
-- bestehende Rechnung traegt den neuen Wert. Jede bestehende Zeile erfuellt beide CHECKs schon. Die
-- Migration verliert keine Daten. Der Weg zurueck ist:
--   ALTER TABLE rechnung DROP CONSTRAINT rechnung_kleinunternehmer_gestellt,
--       DROP CONSTRAINT rechnung_steuerbefreiung_wert;
--   ALTER TABLE rechnung ADD CONSTRAINT rechnung_steuerbefreiung_wert CHECK (
--       steuerbefreiung IS NULL
--           OR steuerbefreiung IN ('GESCHAEFTSKUNDE_EU', 'AUSSERHALB_EU', 'BILDUNGSLEISTUNG'));
--   ALTER TABLE rechnung_einstellungen DROP COLUMN kleinunternehmer;
-- Ohne Datenverlust geht er nur, solange keine Rechnung im Kleinunternehmer-Betrieb gestellt ist.
-- Ist schon eine gestellt, scheitert der neue CHECK an ihr; sie muesste dann ihre Betriebsart
-- verlieren und stuende mit Satz 0 als Rechnung mit Mehrwertsteuer da — dann gibt es keinen Weg
-- zurueck ohne Datenverlust. Der Stand des Schalters geht beim Weg zurueck immer verloren.

ALTER TABLE rechnung_einstellungen
    ADD COLUMN kleinunternehmer boolean NOT NULL DEFAULT false;

ALTER TABLE rechnung
    DROP CONSTRAINT rechnung_steuerbefreiung_wert;

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_steuerbefreiung_wert CHECK (
        steuerbefreiung IS NULL
            OR steuerbefreiung IN (
                'GESCHAEFTSKUNDE_EU', 'AUSSERHALB_EU', 'BILDUNGSLEISTUNG', 'KLEINUNTERNEHMER'));

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_kleinunternehmer_gestellt CHECK (
        zustand <> 'ENTWURF'
            OR steuerbefreiung IS NULL
            OR steuerbefreiung <> 'KLEINUNTERNEHMER');
