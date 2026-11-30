-- fb.crm — Eine gestellte Rechnung laesst sich stornieren (Issue #515; Plan #514, E1, E2, E10 und
-- E15; fachliche Quelle #509).
--
-- E2 — Zwei neue Zustaende: STORNIERT traegt die Ursprungsrechnung nach dem Storno, STORNORECHNUNG
-- die Rechnung, die sie aufhebt. Beide sind gestellte Rechnungen mit Nummer, Festschreibung und
-- Dokument; darum gelten fuer sie dieselben Pflichtfelder wie fuer GESTELLT, BEZAHLT und
-- ABGESCHRIEBEN. Die drei Zustands-CHECKs aus V21 werden durch Fassungen mit beiden ersetzt, und
-- die gegenlaeufige Form bleibt erhalten: Jeder der beiden CHECKs nennt die Gegenseite
-- ausdruecklich, statt sie nur auszunehmen. Ein siebter Zustand faellt damit durch beide.
--
-- E1 und E10 — Der Verweis steht nur an der Stornorechnung (storno_zu_id), gesetzt genau bei
-- STORNORECHNUNG. Der eindeutige Index laesst je Ursprung hoechstens eine Stornorechnung zu: Ein
-- zweites Storno derselben Rechnung scheitert schon hier. Die Gegenrichtung liest der Bestand ueber
-- diesen Index; einen zweiten Verweis in die andere Richtung gibt es nicht, weil zwei Verweise
-- auseinanderlaufen koennten.
--
-- E10 — Der Grund steht an der stornierten Rechnung, mit denselben drei Zusagen wie am Angebot
-- (V25), je Zusage ein eigener CHECK mit eigenem Namen:
--
--   rechnung_storno_grund_bindung  ein Grund steht nur an einer stornierten Rechnung
--   rechnung_storno_grund_text     ein Grund ist nicht leer — btrim mit dem Zeichensatz aus V12
--   rechnung_storno_grund_laenge   ein Grund hat hoechstens 2000 Zeichen
--
-- E1 — Die Stornorechnung traegt ihre Positionen als festgeschriebene Kopien mit negativer Menge
-- und unveraendertem Einzelpreis. Der CHECK rechnung_position_menge wird darum von menge > 0 auf
-- menge <> 0 gelockert: Eine Position ueber nichts bleibt ausgeschlossen. Das Vorzeichen setzt
-- allein die Domaene (Rechnung.stornorechnungZu); einzelpreis >= 0 bleibt, wie er ist.
--
-- Kein UPDATE auf vorhandene Zeilen: Bestehende Rechnungen sind nicht storniert, beide neuen
-- Spalten entstehen ohne DEFAULT und bleiben leer, und jede bestehende Position erfuellt den
-- gelockerten CHECK schon. Die Migration verliert keine Daten. Der Weg zurueck ist, solange keine
-- Rechnung storniert ist:
--   DROP INDEX rechnung_storno_zu_key;
--   ALTER TABLE rechnung DROP COLUMN storno_grund, DROP COLUMN storno_zu_id;
--   ALTER TABLE rechnung_position DROP CONSTRAINT rechnung_position_menge,
--       ADD CONSTRAINT rechnung_position_menge CHECK (menge > 0);
--   und die drei Zustands-CHECKs in der Fassung aus V21.
-- Ist schon storniert, gehen Stornorechnungen und Grund dabei verloren — dann gibt es keinen Weg
-- zurueck ohne Datenverlust.

ALTER TABLE rechnung DROP CONSTRAINT rechnung_zustand;
ALTER TABLE rechnung DROP CONSTRAINT rechnung_entwurf;
ALTER TABLE rechnung DROP CONSTRAINT rechnung_gestellt;

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_zustand CHECK (
        zustand IN ('ENTWURF', 'GESTELLT', 'BEZAHLT', 'ABGESCHRIEBEN', 'STORNIERT',
                    'STORNORECHNUNG'));

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_entwurf CHECK (
        zustand IN ('GESTELLT', 'BEZAHLT', 'ABGESCHRIEBEN', 'STORNIERT', 'STORNORECHNUNG')
            OR (zustand = 'ENTWURF'
                AND nummer IS NULL
                AND pdf_schluessel IS NULL
                AND gestellt_am IS NULL));

-- Das Dokument fehlt weiter bewusst in der Pflichtliste, aus dem Grund, den V18 nennt: Es entsteht
-- erst unmittelbar nach dem Festschreiben und wird im selben Zug nachgetragen (Plan #169, E7).
ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_gestellt CHECK (
        zustand = 'ENTWURF'
            OR (zustand IN ('GESTELLT', 'BEZAHLT', 'ABGESCHRIEBEN', 'STORNIERT', 'STORNORECHNUNG')
                AND nummer IS NOT NULL
                AND steuersatz IS NOT NULL
                AND zahlungsziel_tage IS NOT NULL
                AND gestellt_am IS NOT NULL
                AND empfaenger_firma IS NOT NULL
                AND absender_name IS NOT NULL));

ALTER TABLE rechnung
    ADD COLUMN storno_zu_id bigint REFERENCES rechnung (id),
    ADD COLUMN storno_grund text;

CREATE UNIQUE INDEX rechnung_storno_zu_key ON rechnung (storno_zu_id);

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_storno_zu_bindung CHECK (
        (zustand = 'STORNORECHNUNG') = (storno_zu_id IS NOT NULL));

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_storno_grund_bindung CHECK (
        storno_grund IS NULL OR zustand = 'STORNIERT');

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_storno_grund_text CHECK (
        storno_grund IS NULL OR btrim(storno_grund, E' \t\n\r\f\013') <> '');

ALTER TABLE rechnung
    ADD CONSTRAINT rechnung_storno_grund_laenge CHECK (
        storno_grund IS NULL OR length(storno_grund) <= 2000);

ALTER TABLE rechnung_position DROP CONSTRAINT rechnung_position_menge;

ALTER TABLE rechnung_position
    ADD CONSTRAINT rechnung_position_menge CHECK (menge <> 0);
