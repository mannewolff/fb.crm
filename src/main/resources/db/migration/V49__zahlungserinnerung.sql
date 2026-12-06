-- fb.crm — Die Zahlungserinnerungen an einer Rechnung (Issue #598; Plan #597, E1, E2, E13;
-- fachliche Quelle #511).
--
-- Jede erzeugte Zahlungserinnerung ist eine eigene Zeile an ihrer Rechnung; das PDF liegt im
-- Objektspeicher unter pdf_schluessel. Die Rechnung selbst bleibt unberuehrt (#511, Kriterium 10),
-- und zu einer Rechnung gibt es beliebig viele Erinnerungen (Kriterium 8). Die Schritte und ihr
-- Grund:
--
-- 1. Datum der Erinnerung und Zahlungsfrist werden nicht gespeichert, sondern aus erstellt_am in
--    deutscher Zeit gerechnet (E1): Nichts Gerechnetes wird gespeichert (Plan #587, E1).
-- 2. erstellt_von ist Pflicht und verweist auf das Konto, das erzeugt hat. Konten werden
--    stillgelegt, nicht geloescht; die Tabelle ist neu und hat keinen Bestand ohne Konto.
-- 3. anfrage_id ist der Schluessel, den die Oberflaeche je Absicht schickt (E2). Der
--    Anwendungsfall sucht ihn zuerst; UNIQUE ist die zweite Linie gegen einen doppelten Klick.
-- 4. ON DELETE RESTRICT haelt die Erinnerung an ihrer Rechnung (E13): Wer die Rechnung loeschen
--    wollte, scheitert, solange eine Erinnerung an ihr haengt. Aendern und Loeschen kennt die
--    Anwendung nicht; ein Trigger dagegen waere eine zweite Mechanik ohne zweiten Schreiber.
-- 5. Der Index traegt beide Lesewege: die Erinnerungen einer Rechnung, neueste zuerst, und die
--    letzte je Rechnung fuer die Uebersicht.
--
-- Die Migration verliert keine Daten. Der Weg zurueck verliert die seither abgelegten
-- Erinnerungen (ihre PDFs bleiben verwaist im Objektspeicher):
--   DROP TABLE rechnung_zahlungserinnerung;

CREATE TABLE rechnung_zahlungserinnerung (
    id             bigserial    PRIMARY KEY,
    rechnung_id    bigint       NOT NULL,
    erstellt_am    timestamptz  NOT NULL,
    erstellt_von   bigint       NOT NULL,
    pdf_schluessel varchar(255) NOT NULL,
    anfrage_id     uuid         NOT NULL,
    CONSTRAINT rechnung_zahlungserinnerung_rechnung
        FOREIGN KEY (rechnung_id) REFERENCES rechnung (id) ON DELETE RESTRICT,
    CONSTRAINT rechnung_zahlungserinnerung_erstellt_von
        FOREIGN KEY (erstellt_von) REFERENCES account (id),
    CONSTRAINT rechnung_zahlungserinnerung_anfrage_id_eindeutig UNIQUE (anfrage_id)
);

CREATE INDEX rechnung_zahlungserinnerung_rechnung_idx
    ON rechnung_zahlungserinnerung (rechnung_id, erstellt_am DESC);
