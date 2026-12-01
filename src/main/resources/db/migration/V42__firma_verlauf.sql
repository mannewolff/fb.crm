-- fb.crm — Verlauf an der Firma (Issue #529; Plan #527, E2, E3, E4, E5, E6, E14, E21; fachliche
-- Quelle #500).
--
-- Jede Firma bekommt einen Verlauf: Eintraege mit Zeitpunkt, Verfasser und wahlweise dem
-- Ansprechpartner, um den es ging. Die Schritte und ihr Grund:
--
-- 1. Eine eigene Tabelle und nicht die der Kommentare am Angebot mit wechselndem Besitzer (E2):
--    So bleiben echte Fremdschluessel moeglich, die Kommentare am Angebot bleiben unveraendert, und
--    das Nicht-Ziel „keine gemeinsame Liste" der Quelle steht im Schema.
-- 2. ansprechpartner_id_firma UNIQUE (id, firma_id) auf ansprechpartner (E3): das Ziel des
--    zusammengesetzten Fremdschluessels unten. Da id Primaerschluessel ist, kann keine bestehende
--    Zeile die Regel verletzen; sie kostet einen Index.
-- 3. Der zusammengesetzte Fremdschluessel (ansprechpartner_id, firma_id) sichert, dass ein genannter
--    Ansprechpartner zur Firma des Eintrags gehoert — auch auf einem Weg an der Anwendung vorbei.
--    Ohne Ansprechpartner ist ansprechpartner_id NULL, und die Pruefung entfaellt (MATCH SIMPLE).
-- 4. verfasser_id verweist auf das Konto (E6), wie verfasser_id am Kommentar (V31): Der Name
--    steht nicht in der Zeile, die Anwendung liest den aktuellen beim Lesen. Konten werden
--    stillgelegt, nicht geloescht. Anders als dort NOT NULL: Die Tabelle ist neu und hat keinen
--    Bestand ohne Konto.
-- 5. version, geaendert_von, geloescht_am, geloescht_von wie an angebot_kommentar nach V33 und V34
--    (E4, E5): ein eigener Stand je Eintrag und Loeschen mit Kennzeichen, damit eine Abweisung
--    nennen kann, wer wann geloescht hat. firma_verlauf_geloescht_bindung haelt, dass ein Urheber
--    der Loeschung nur an einer geloeschten Zeile steht.
-- 6. Die CHECKs auf den Text wie an angebot_kommentar (E14); warum btrim seinen Zeichensatz
--    ausdruecklich mitbekommt und der Vertikaltabulator oktal steht, begruendet V12.
-- 7. An keinem Fremdschluessel steht ON DELETE, wie an jedem Fremdschluessel dieses Schemas.
--    TRUNCATE … CASCADE der Integrationstests erreicht die Zeilen trotzdem.
-- 8. Die Indizes tragen die beiden Lesewege: die Liste je Firma und die Pruefung am Konto.
--
-- Die Migration verliert keine Daten. Der Weg zurueck ist die Sicherung, die docs/betrieb.md unter
-- „Aktualisierung" vor jedem Update verlangt, oder
-- DROP TABLE firma_verlauf; ALTER TABLE ansprechpartner DROP CONSTRAINT ansprechpartner_id_firma;

ALTER TABLE ansprechpartner ADD CONSTRAINT ansprechpartner_id_firma UNIQUE (id, firma_id);

CREATE TABLE firma_verlauf (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    firma_id           bigint      NOT NULL,
    verfasser_id       bigint      NOT NULL,
    ansprechpartner_id bigint,
    text               text        NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    version            bigint      NOT NULL DEFAULT 0,
    geaendert_von      bigint REFERENCES account (id),
    geloescht_am       timestamptz,
    geloescht_von      bigint REFERENCES account (id),
    CONSTRAINT firma_verlauf_firma FOREIGN KEY (firma_id) REFERENCES firma (id),
    CONSTRAINT firma_verlauf_verfasser FOREIGN KEY (verfasser_id) REFERENCES account (id),
    CONSTRAINT firma_verlauf_ansprechpartner FOREIGN KEY (ansprechpartner_id, firma_id)
        REFERENCES ansprechpartner (id, firma_id),
    CONSTRAINT firma_verlauf_text CHECK (btrim(text, E' \t\n\r\f\013') <> ''),
    CONSTRAINT firma_verlauf_laenge CHECK (length(text) <= 2000),
    CONSTRAINT firma_verlauf_geloescht_bindung
        CHECK (geloescht_von IS NULL OR geloescht_am IS NOT NULL)
);

-- Gelesen wird je Firma: der Verlauf auf ihrer Seite.
CREATE INDEX firma_verlauf_firma_idx ON firma_verlauf (firma_id);
-- Traegt den Fremdschluessel auf das Konto; ohne ihn suchte Postgres bei jeder Pruefung am Konto
-- die ganze Tabelle ab.
CREATE INDEX firma_verlauf_verfasser_idx ON firma_verlauf (verfasser_id);
