-- fb.crm — Wiedervorlage an Angebot und Firma (Issue #569; Plan #568, E2, E3, E4, E10, E11, E12,
-- E21; fachliche Quelle #502).
--
-- Jedes Angebot und jede Firma traegt hoechstens eine Wiedervorlage: ein Datum ohne Uhrzeit und
-- wahlweise eine einzeilige Notiz. Die Schritte und ihr Grund:
--
-- 1. Eine Tabelle fuer beide Traeger, mit je einem nullbaren, echten Fremdschluessel auf angebot
--    und auf firma (E2). wiedervorlage_traeger haelt, dass genau einer gesetzt ist; die faellige
--    Liste ueber beide Traeger bleibt damit eine Abfrage.
-- 2. UNIQUE (angebot_id) und UNIQUE (firma_id) halten „hoechstens eine je Traeger" (Kriterium 4)
--    im Schema; NULL zaehlt in PostgreSQL nicht als Dublette. Legen zwei zugleich die erste an,
--    scheitert die zweite hier, und der Anwendungsfall meldet den Konflikt (E5).
-- 3. Erledigt wird mit Kennzeichen (E3): geloescht_am und geloescht_von tragen „erledigt am/von",
--    wie an firma_verlauf; wiedervorlage_geloescht_bindung haelt, dass ein Urheber nur an einer
--    erledigten Zeile steht. Ein neues Setzen verwendet dieselbe Zeile weiter, leert das
--    Kennzeichen, und version zaehlt weiter (E4) — die UNIQUE-Regeln lassen keine zweite Zeile zu.
-- 4. geaendert_von ist Pflicht (E10): Die Person, die zuletzt gespeichert hat, steht immer an der
--    Zeile; den aktuellen Namen liest die Anwendung beim Lesen. Konten werden stillgelegt, nicht
--    geloescht. Die Tabelle ist neu und hat keinen Bestand ohne Konto.
-- 5. Die Regeln der Notiz (E11): hoechstens 200 Zeichen, kein Zeilenumbruch und nie nur Leerraum.
--    Warum btrim seinen Zeichensatz ausdruecklich mitbekommt und der Vertikaltabulator oktal
--    steht, begruendet V12. Ohne Notiz ist sie NULL, und jede der drei Regeln greift nicht.
-- 6. datum ist Pflicht und hat keine Grenze nach vorn oder hinten (E12).
-- 7. An keinem Fremdschluessel steht ON DELETE, wie an jedem Fremdschluessel dieses Schemas.
--    TRUNCATE … CASCADE der Integrationstests erreicht die Zeilen trotzdem.
-- 8. Die Indizes tragen die faellige Liste (datum) und die Pruefung am Konto; die Suche je Traeger
--    tragen die Indizes der beiden UNIQUE-Regeln.
--
-- Die Migration verliert keine Daten. Der Weg zurueck ist die Sicherung, die docs/betrieb.md unter
-- „Aktualisierung" vor jedem Update verlangt, oder
-- DROP TABLE wiedervorlage;

CREATE TABLE wiedervorlage (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    angebot_id    bigint,
    firma_id      bigint,
    datum         date        NOT NULL,
    notiz         text,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    version       bigint      NOT NULL DEFAULT 0,
    geaendert_von bigint      NOT NULL,
    geloescht_am  timestamptz,
    geloescht_von bigint,
    CONSTRAINT wiedervorlage_angebot FOREIGN KEY (angebot_id) REFERENCES angebot (id),
    CONSTRAINT wiedervorlage_firma FOREIGN KEY (firma_id) REFERENCES firma (id),
    CONSTRAINT wiedervorlage_geaendert_von FOREIGN KEY (geaendert_von) REFERENCES account (id),
    CONSTRAINT wiedervorlage_geloescht_von FOREIGN KEY (geloescht_von) REFERENCES account (id),
    CONSTRAINT wiedervorlage_angebot_eindeutig UNIQUE (angebot_id),
    CONSTRAINT wiedervorlage_firma_eindeutig UNIQUE (firma_id),
    CONSTRAINT wiedervorlage_traeger CHECK ((angebot_id IS NULL) <> (firma_id IS NULL)),
    CONSTRAINT wiedervorlage_notiz_laenge CHECK (length(notiz) <= 200),
    CONSTRAINT wiedervorlage_notiz_einzeilig CHECK (notiz !~ '[\n\r]'),
    CONSTRAINT wiedervorlage_notiz_text CHECK (btrim(notiz, E' \t\n\r\f\013') <> ''),
    CONSTRAINT wiedervorlage_geloescht_bindung
        CHECK (geloescht_von IS NULL OR geloescht_am IS NOT NULL)
);

-- Gelesen wird die faellige Liste: alle Wiedervorlagen bis zu einem Tag.
CREATE INDEX wiedervorlage_datum_idx ON wiedervorlage (datum);
-- Tragen die Fremdschluessel auf das Konto; ohne sie suchte Postgres bei jeder Pruefung am Konto
-- die ganze Tabelle ab.
CREATE INDEX wiedervorlage_geaendert_von_idx ON wiedervorlage (geaendert_von);
CREATE INDEX wiedervorlage_geloescht_von_idx ON wiedervorlage (geloescht_von);
