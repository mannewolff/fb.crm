-- fb.crm — Angebotsnummer, „Gueltig bis" und die Einstellungen der Angebotsnummer (Issue #579;
-- Plan #578, E2, E3, E4, E16; fachliche Quelle #504).
--
-- Die Schritte und ihr Grund:
--
-- 1. angebot.nummer (E2): die Angebotsnummer, NULL, solange kein Angebotsdokument erzeugt wurde.
--    varchar(50) wie das Muster, aus dem sie entsteht. Geschrieben wird sie allein ueber ein
--    eigenes UPDATE … WHERE nummer IS NULL, das version, updated_at und geaendert_von nicht
--    beruehrt (E3) — die Anwendung bildet die Spalte nur lesend ab.
-- 2. angebot_nummer_lower_key: Keine Nummer gibt es zweimal, und wie bei der Rechnungsnummer (V22,
--    V35) sind „AN-1" und „an-1" dieselbe Nummer. Ein eindeutiger Index ueber lower(nummer) statt
--    eines schlichten UNIQUE; NULL zaehlt in PostgreSQL nicht als Dublette, Angebote ohne Nummer
--    stoeren sich also nicht.
-- 3. angebot.gueltig_bis (E2, E16): freiwillig, ohne Uhrzeit. angebot_gueltig_bis haelt dieselbe
--    Zusage wie der kompakte Konstruktor von Angebot: nie vor dem Angebotsdatum, derselbe Tag ist
--    erlaubt.
-- 4. angebot_einstellungen (E4): genau eine Zeile je Instanz nach dem Muster von
--    V14__rechnung_einstellungen.sql, mit dem Muster der Angebotsnummer und den Spalten der
--    gefuehrten Zeile (version, updated_at, geaendert_von) wie rechnung_einstellungen seit V33.
--    Eine eigene Tabelle und keine Spalte an rechnung_einstellungen: Die Einstellungen beider
--    Nummernkreise haben getrennte Bearbeitungsstaende (#504, Kriterium 17). Die eine Zeile wird
--    gleich mit angelegt; der Leseweg braucht dann keinen Zweig „noch keine Zeile".
-- 5. angebot_nummernkreis (E4): der Zaehler je Zaehlerjahr nach dem Muster von
--    V17__rechnung_nummernkreis.sql, getrennt vom Kreis der Rechnung. Ohne Startzeile: Eine
--    fehlende Jahreszeile heisst „naechste Nummer 1" (#504, Kriterium 16).
--
-- Bestehende Angebote bleiben, wie sie sind: Kein UPDATE fuellt eine Nummer oder ein Datum nach —
-- ein Angebot ohne Dokument hat keine Nummer.
--
-- Die Migration verliert keine Daten. Der Weg zurueck ist die Sicherung, die docs/betrieb.md unter
-- „Aktualisierung" vor jedem Update verlangt, oder — solange keine Nummer vergeben ist, ohne
-- Verlust —
-- DROP TABLE angebot_nummernkreis;
-- DROP TABLE angebot_einstellungen;
-- DROP INDEX angebot_nummer_lower_key;
-- ALTER TABLE angebot DROP CONSTRAINT angebot_gueltig_bis, DROP COLUMN gueltig_bis,
--     DROP COLUMN nummer;

ALTER TABLE angebot
    ADD COLUMN nummer      varchar(50) NULL,
    ADD COLUMN gueltig_bis date        NULL;

ALTER TABLE angebot
    ADD CONSTRAINT angebot_gueltig_bis CHECK (gueltig_bis IS NULL OR gueltig_bis >= angebot_datum);

CREATE UNIQUE INDEX angebot_nummer_lower_key ON angebot (lower(nummer));

CREATE TABLE angebot_einstellungen (
    id            smallint    PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    nummer_muster varchar(50) NOT NULL DEFAULT 'AN-{JJJJ}-{NNNN}',
    updated_at    timestamptz NOT NULL DEFAULT now(),
    version       bigint      NOT NULL DEFAULT 0,
    geaendert_von bigint      REFERENCES account (id)
);

INSERT INTO angebot_einstellungen DEFAULT VALUES;

CREATE TABLE angebot_nummernkreis (
    jahr            integer PRIMARY KEY,
    naechste_nummer integer NOT NULL CHECK (naechste_nummer >= 1)
);
