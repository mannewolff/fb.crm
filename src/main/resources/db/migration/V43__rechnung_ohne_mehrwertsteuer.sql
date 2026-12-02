-- fb.crm — Eine Rechnung laesst sich ohne Mehrwertsteuer stellen (Issue #545; Plan #544, E1, E2,
-- E4, E5 und E16; fachliche Quelle #542).
--
-- E1 — Die Wahl steht in steuerbefreiung als Name des Aufzaehlungstyps Steuerbefreiung; NULL heisst
-- „Mit Mehrwertsteuer". Im Entwurf frei aenderbar, mit dem Stellen festgeschrieben.
--
-- E2 und E4 — Beim Stellen mit Grund schreibt die Domaene den Satz 0,00 fest und den Hinweis des
-- Grundes in steuerhinweis. Der Text wird festgeschrieben und nicht beim Lesen abgeleitet: Die
-- Hinweise sind vorlaeufig, und eine gestellte Rechnung darf sich mit ihnen nicht aendern.
--
-- E5 — empfaenger_umsatzsteuer_id ergaenzt die Kopie des Empfaengers um seine USt-IdNr., wie sie
-- beim Stellen galt.
--
-- E16 — Drei Zusagen haelt die Datenbank selbst, je Zusage ein CHECK mit eigenem Namen:
--
--   rechnung_steuerbefreiung_wert      nur einer der drei Gruende
--   rechnung_steuerhinweis_bindung     ein Hinweis steht nur an einer Rechnung mit Grund
--   rechnung_steuerbefreiung_gestellt  ausser im Entwurf: mit Grund ist der Satz 0 und der Hinweis
--                                      gesetzt
--
-- Kein UPDATE auf vorhandene Zeilen: Alle drei Spalten entstehen ohne DEFAULT und bleiben leer, und
-- damit stehen bestehende Entwuerfe und gestellte Rechnungen auf „Mit Mehrwertsteuer" (#542,
-- Kriterium 12). Jede bestehende Zeile erfuellt die drei CHECKs schon. Die Migration verliert keine
-- Daten. Der Weg zurueck ist, solange keine Rechnung einen Grund traegt:
--   ALTER TABLE rechnung DROP CONSTRAINT rechnung_steuerbefreiung_gestellt,
--       DROP CONSTRAINT rechnung_steuerhinweis_bindung,
--       DROP CONSTRAINT rechnung_steuerbefreiung_wert;
--   ALTER TABLE rechnung DROP COLUMN empfaenger_umsatzsteuer_id, DROP COLUMN steuerhinweis,
--       DROP COLUMN steuerbefreiung;
-- Traegt ein Entwurf einen Grund, geht dabei nur seine Wahl verloren. Ist schon eine Rechnung mit
-- Grund gestellt, gehen Grund, Hinweis und die USt-IdNr. des Kunden verloren, und sie stuende mit
-- Satz 0 als Rechnung mit Mehrwertsteuer da — dann gibt es keinen Weg zurueck ohne Datenverlust.

ALTER TABLE rechnung
    ADD COLUMN steuerbefreiung varchar(30),
    ADD COLUMN steuerhinweis varchar(200),
    ADD COLUMN empfaenger_umsatzsteuer_id varchar(50);

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_steuerbefreiung_wert CHECK (
        steuerbefreiung IS NULL
            OR steuerbefreiung IN ('GESCHAEFTSKUNDE_EU', 'AUSSERHALB_EU', 'BILDUNGSLEISTUNG'));

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_steuerhinweis_bindung CHECK (
        steuerhinweis IS NULL OR steuerbefreiung IS NOT NULL);

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_steuerbefreiung_gestellt CHECK (
        zustand = 'ENTWURF'
            OR steuerbefreiung IS NULL
            OR (steuersatz = 0 AND steuerhinweis IS NOT NULL));
