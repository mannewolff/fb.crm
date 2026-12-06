import { readdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';

import bedienungRoh from '../../../docs/bedienung.md?raw';
import betriebRoh from '../../../docs/betrieb.md?raw';

import { TEILE, teilNach, type Kennung } from './dokumentation';
import { leseMarkdown, type Block, type Dokument, type Inline } from './markdown';

/**
 * Die Waechter ueber die echten Texte unter `docs/` (Issue #386; Plan #378, E4, E16).
 *
 * Geprueft wird gegen den Rohtext desselben Imports, den auch `dokumentation.ts` liest — kein
 * Satz der Dokumentation steht hier abgeschrieben, sonst waere dieser Test selbst die zweite
 * Fassung, die Kriterium 2 verbietet. Nur Abschnittsnamen und Stichworte der Szenarien (E16).
 */
const WURZEL = join(dirname(fileURLToPath(import.meta.url)), '..', '..', '..');

const ROH: Record<Kennung, string> = { bedienung: bedienungRoh, betrieb: betriebRoh };

const ZEILENENDE = /\r?\n/u;
const ZAUN = /^```/u;
const LISTENMARKE = /^(?:[-*]|\d+\.) +/u;

/**
 * Markdown, das der Leser nicht kennt und darum als Fliesstext ausgibt (E4): weitere `#`-Ebenen,
 * Zitat, Tabelle, HTML, Trennlinie, `+`-Aufzaehlung und `1)`-Numerierung.
 */
const UNBEKANNTE_ZEILE = /^(?:#|>|\||<|[-*_]{3,}\s*$|\+ |\d+\) )/u;

/** Auszeichnung, die nach dem Lesen noch im Klartext steht, war unvollstaendig (E4). */
const RESTAUSZEICHNUNG = /`|\*\*|\]\(/u;

interface RohZeile {
  nummer: number;
  text: string;
  imBefehl: boolean;
}

/** Die nicht leeren Zeilen ausserhalb der Zaeune samt Lage; Zaunzeilen selbst tragen keinen Inhalt. */
function rohZeilen(roh: string): RohZeile[] {
  const ergebnis: RohZeile[] = [];
  let imBefehl = false;
  roh.split(ZEILENENDE).forEach((text, index) => {
    if (ZAUN.test(text)) {
      imBefehl = !imBefehl;
      return;
    }
    if (text.trim() !== '') {
      ergebnis.push({ nummer: index + 1, text, imBefehl });
    }
  });
  return ergebnis;
}

/** Eine Inline-Folge zurueck in ihre Quellform, damit die Rohzeile darin wiederzufinden ist. */
function quellform(inhalt: Inline[]): string {
  return inhalt
    .map((stueck) => {
      switch (stueck.art) {
        case 'klartext':
          return stueck.text;
        case 'betont':
          return `**${stueck.text}**`;
        case 'schnipsel':
          return `\`${stueck.text}\``;
        case 'verweis':
          return `[${stueck.text}](${stueck.ziel})`;
      }
    })
    .join('');
}

function blockform(block: Block): string {
  switch (block.art) {
    case 'ueberschrift':
      return `${'#'.repeat(block.ebene)} ${block.text}`;
    case 'text':
      return quellform(block.inhalt);
    case 'liste':
      return block.eintraege.map((eintrag) => quellform(eintrag.inhalt)).join('\n');
    case 'befehl':
      return block.inhalt;
  }
}

function klartexte(block: Block): string[] {
  const inhalte = block.art === 'text' ? [block.inhalt] : block.art === 'liste' ? block.eintraege.map((eintrag) => eintrag.inhalt) : [];
  return inhalte.flat().flatMap((stueck) => (stueck.art === 'klartext' ? [stueck.text] : []));
}

/** Die Zeilen ausserhalb der Zaeune, deren Form der Leser nicht kennt (E4). */
function unbekannteZeilen(roh: string): string[] {
  const zeilen = rohZeilen(roh);
  const titelzeile = zeilen.find((z) => !z.imBefehl && /^# /u.test(z.text));
  return zeilen
    .filter((z) => !z.imBefehl && z !== titelzeile && !/^###? \S/u.test(z.text))
    .filter((z) => UNBEKANNTE_ZEILE.test(z.text.trim()))
    .map((z) => `${z.nummer}: ${z.text}`);
}

/**
 * Die Zeilen der Rohdatei, die in keinem Block des gelesenen Dokuments stehen (Kriterium 2), und
 * die Zahl der Stellen, die keine Zeile getroffen hat.
 */
function abgleich(roh: string, dokument: Dokument): { fehlend: string[]; ungetroffen: number } {
  // Der Titel ist kein Block (E7); er steht als eigene erste Stelle vorne.
  const stellen = [`# ${dokument.titel}`, ...dokument.bloecke.map(blockform)];
  const getroffen = new Set<number>();
  let block = 0;
  let ab = 0;
  const fehlend: string[] = [];

  // In Reihenfolge: Jede Zeile verbraucht ihre Stelle, eine doppelt vorkommende Zeile kann
  // darum nicht zweimal auf denselben Block zeigen.
  for (const zeile of rohZeilen(roh)) {
    const nadel = zeile.imBefehl ? zeile.text : zeile.text.trim().replace(LISTENMARKE, '');
    let gefunden = false;
    for (let b = block; b < stellen.length && !gefunden; b += 1) {
      const stelle = stellen[b].indexOf(nadel, b === block ? ab : 0);
      if (stelle !== -1) {
        block = b;
        ab = stelle + nadel.length;
        getroffen.add(b);
        gefunden = true;
      }
    }
    if (!gefunden) {
      fehlend.push(`${zeile.nummer}: ${zeile.text}`);
    }
  }
  return { fehlend, ungetroffen: stellen.length - getroffen.size };
}

/** Der Text eines `##`-Abschnitts bis zum naechsten `##`, in Quellform. */
function abschnitt(kennung: Kennung, name: string): string {
  const { bloecke } = teilNach(kennung).dokument;
  const start = bloecke.findIndex((b) => b.art === 'ueberschrift' && b.ebene === 2 && b.text === name);
  expect(start, `Abschnitt „${name}" in docs/${kennung}.md`).toBeGreaterThanOrEqual(0);
  const ende = bloecke.findIndex((b, i) => i > start && b.art === 'ueberschrift' && b.ebene === 2);
  return bloecke
    .slice(start + 1, ende === -1 ? undefined : ende)
    .map(blockform)
    .join('\n');
}

/** Der Text eines `###`-Unterabschnitts im Text eines Abschnitts, bis zum naechsten `###`. */
function unterabschnitt(text: string, name: string): string {
  const zeilen = text.split('\n');
  const start = zeilen.indexOf(`### ${name}`);
  expect(start, `Unterabschnitt „${name}"`).toBeGreaterThanOrEqual(0);
  const rest = zeilen.slice(start + 1);
  const ende = rest.findIndex((zeile) => zeile.startsWith('### '));
  return rest.slice(0, ende === -1 ? undefined : ende).join('\n');
}

function abschnittsnamen(kennung: Kennung): string[] {
  return teilNach(kennung).dokument.bloecke.flatMap((b) =>
    b.art === 'ueberschrift' && b.ebene === 2 ? [b.text] : [],
  );
}

/** Die Bloecke vor der ersten `##`-Ueberschrift, in Quellform (Plan #493, E3). */
function einleitung(dokument: Dokument): string {
  const ende = dokument.bloecke.findIndex((b) => b.art === 'ueberschrift' && b.ebene === 2);
  return dokument.bloecke
    .slice(0, ende === -1 ? undefined : ende)
    .map(blockform)
    .join('\n');
}

const LISTENANFANG = /^- /u;
const EINTRAGSENDE = /^(?:- |\s*$)/u;

/**
 * Der Listeneintrag zum Verweis: von seiner `- `-Zeile bis zur naechsten `- `-Zeile oder Leerzeile,
 * die Fortsetzungszeilen zu einer Zeile zusammengefuehrt (Plan #493, E2). Die angehaengte Leerzeile
 * ist das Ende eines Eintrags, der die letzte Zeile des Textes waere.
 */
function listeneintrag(text: string, verweis: string): string {
  const zeilen = [...text.split(ZEILENENDE), ''];
  const start = zeilen.findIndex((z) => LISTENANFANG.test(z) && z.includes(verweis));
  expect(start, `Listeneintrag zu ${verweis}`).toBeGreaterThanOrEqual(0);
  const ende = zeilen.findIndex((z, i) => i > start && EINTRAGSENDE.test(z));
  return zeilen.slice(start, ende).join(' ').replace(/\s+/gu, ' ').trim();
}

/** Die in „…" gesetzten Namen eines Eintrags; schliessend gelten `"` und `“` (Plan #493, E10). */
const GENANNT = /„([^"“]+)["“]/gu;

function genannteAbschnitte(eintrag: string): string[] {
  return [...eintrag.matchAll(GENANNT)].map((treffer) => treffer[1]);
}

function readme(): string {
  return readFileSync(join(WURZEL, 'README.md'), 'utf8');
}

describe('TEILE und teilNach', () => {
  it('beginnt mit dem Teil „Bedienung", danach „Betrieb" (Kriterium 1)', () => {
    expect(TEILE.map((teil) => [teil.kennung, teil.name])).toEqual([
      ['bedienung', 'Bedienung'],
      ['betrieb', 'Betrieb'],
    ]);
  });

  it.each(['bedienung', 'betrieb'] as const)('liefert zur Kennung %s den passenden Teil', (kennung) => {
    const teil = teilNach(kennung);

    expect(teil.kennung).toBe(kennung);
    expect(teil).toBe(TEILE.find((t) => t.kennung === kennung));
  });
});

describe.each(TEILE.map((teil) => [teil.kennung, teil] as const))('docs/%s.md', (kennung, teil) => {
  const roh = ROH[kennung];
  const zeilen = rohZeilen(roh);

  it('hat genau eine #-Ueberschrift, und ihr Text ist der Titel des Teils', () => {
    const titelzeilen = zeilen.filter((z) => !z.imBefehl && /^# /u.test(z.text));

    expect(titelzeilen).toHaveLength(1);
    expect(teil.dokument.titel).toBe(teil.name);
    expect(titelzeilen[0].text).toBe(`# ${teil.name}`);
  });

  it('laesst keine nicht leere Zeile in den Rueckfall laufen (E4)', () => {
    const restauszeichnung = teil.dokument.bloecke
      .flatMap(klartexte)
      .filter((text) => RESTAUSZEICHNUNG.test(text));

    expect(unbekannteZeilen(roh)).toEqual([]);
    expect(restauszeichnung).toEqual([]);
  });

  it('fuehrt eindeutige Ankernamen', () => {
    const anker = teil.dokument.bloecke.flatMap((b) => (b.art === 'ueberschrift' ? [b.anker] : []));

    expect(anker.length).toBeGreaterThan(0);
    expect(new Set(anker).size).toBe(anker.length);
  });

  it('bringt jede nicht leere Zeile in genau einem Block unter (Kriterium 2)', () => {
    expect(abgleich(roh, teil.dokument)).toEqual({ fehlend: [], ungetroffen: 0 });
  });
});

describe('Die Waechter selbst', () => {
  // Ein Gegenbeispiel je Waechter: Ein Waechter, der nie anschlaegt, waere ein falsches Gruen.
  const probe = '# Probe\n\n#### Vierte Ebene\n\nSiehe [Betrieb](betrieb.md), **fett** und `code`.\n\n- Punkt\n';

  it('meldet eine Zeile, deren Form der Leser nicht kennt', () => {
    expect(unbekannteZeilen(probe)).toEqual(['3: #### Vierte Ebene']);
  });

  it('findet jede Zeile der Probe in ihrem Block wieder, auch mit Verweis und Auszeichnung', () => {
    expect(abgleich(probe, leseMarkdown(probe))).toEqual({ fehlend: [], ungetroffen: 0 });
  });

  it('meldet eine Zeile, die im gelesenen Dokument fehlt, und eine Stelle, die keine Zeile traf', () => {
    const anderes = leseMarkdown('# Probe\n\nEin anderer Satz.');

    expect(abgleich('# Probe\n\nDer Satz aus der Quelle.', anderes)).toEqual({
      fehlend: ['3: Der Satz aus der Quelle.'],
      ungetroffen: 1,
    });
  });

  it('gibt ohne ##-Ueberschrift das ganze Dokument als Einleitung zurueck', () => {
    const dokument = leseMarkdown(probe);

    expect(einleitung(dokument)).toBe(dokument.bloecke.map(blockform).join('\n'));
    expect(einleitung(dokument)).toContain('Punkt');
  });

  it('liest aus einer Zeile ohne Anfuehrungszeichen keinen Abschnittsnamen', () => {
    expect(genannteAbschnitte('- Betrieb: Voraussetzungen, Starten und Sicherung.')).toEqual([]);
  });
});

describe('Eine Fassung der Dokumentation (Kriterium 2)', () => {
  it('legt unter frontend/public keine Markdown-Datei ab', () => {
    const public_ = readdirSync(join(WURZEL, 'frontend', 'public'), { recursive: true, encoding: 'utf8' });

    expect(public_.filter((name) => name.toLowerCase().endsWith('.md'))).toEqual([]);
  });
});

describe('Szenarien des Fachplans (E16)', () => {
  it('Szenario: Ein neuer Betreiber richtet fb.crm ein', () => {
    expect(abschnittsnamen('betrieb')).toEqual(
      expect.arrayContaining([
        'Voraussetzungen',
        'Konfiguration anlegen',
        'Starten',
        'Konto einrichten',
        'Betrieb unter eigenem Namen',
        'Mailversand einrichten',
        'Weitere Konten anlegen',
      ]),
    );
    const readme = readFileSync(join(WURZEL, 'README.md'), 'utf8');
    expect(readme).toContain('(docs/betrieb.md)');
    expect(readme).toContain('(docs/bedienung.md)');
  });

  it('Szenario: Sicherung zurückspielen', () => {
    for (const name of ['Sicherung', 'Wiederherstellung']) {
      const text = abschnitt('betrieb', name);

      expect(text, name).toMatch(/Datenbank/u);
      expect(text, name).toMatch(/Dokumente/u);
      expect(text, name).toMatch(/\.env/u);
    }
  });

  it('Szenario: Auf eine neue Version aktualisieren', () => {
    const text = abschnitt('betrieb', 'Aktualisierung');
    const sichern = text.indexOf('Sicher');
    const checkout = text.indexOf('git checkout');
    const pruefen = text.indexOf('Prüfen');

    expect(sichern).toBeGreaterThanOrEqual(0);
    expect(checkout).toBeGreaterThan(sichern);
    expect(pruefen).toBeGreaterThan(checkout);
    // Kriterium 8 und 10 (#392): Das Update auf die Anmeldung per Code beendet alle Sitzungen einmal.
    expect(text.slice(pruefen)).toMatch(/Sitzungen/u);
    expect(text.slice(pruefen)).toMatch(/Code/u);
  });

  it('Szenario: Das Konto per Code einrichten, auch ohne Mailversand', () => {
    const text = abschnitt('betrieb', 'Konto einrichten');

    // Kriterium 6 und 10 (#392): Einrichtung mit Code, ohne Mailversand aus dem Protokoll.
    expect(text).toMatch(/Code/u);
    expect(text).toMatch(/Protokoll/u);
    expect(text).not.toMatch(/Passwort/u);
  });

  it('Szenario: Erstes Konto auf frischer Installation', () => {
    const text = abschnitt('betrieb', 'Konto einrichten');

    // Kriterium 12 (#409): Das erste Konto ist C-Level, weitere entstehen in fb.crm.
    expect(text).toMatch(/C-Level/u);
    expect(text).toMatch(/Mailversand/u);
    expect(text).toMatch(/Weitere Konten anlegen/u);
  });

  it('Szenario: C-Level legt eine Mitarbeiterin an', () => {
    const weitere = abschnitt('betrieb', 'Weitere Konten anlegen');
    const rollen = abschnitt('bedienung', 'Mitarbeitende und Rollen');

    // Kriterium 12 (#409): Mailversand im Betrieb mit mehreren Personen, ohne ihn das Protokoll.
    expect(weitere).toMatch(/Mailversand/u);
    expect(weitere).toMatch(/Protokoll/u);
    expect(abschnittsnamen('bedienung')).toContain('Mitarbeitende und Rollen');
    for (const stichwort of ['Neues Konto', 'Bearbeiten', 'Stilllegen', 'Wieder aktivieren']) {
      expect(rollen, stichwort).toContain(stichwort);
    }
    for (const rolle of ['C-Level', 'Employee', 'ReadOnly']) {
      expect(rollen, rolle).toMatch(new RegExp(`^${rolle} darf|^${rolle} liest`, 'mu'));
    }
    expect(rollen).toMatch(/letzte aktive\s+C-Level-Konto/u);
    // Die Erste Schritte nennen die eigene Adresse, der Aufbau „Mitarbeitende" im Fuss.
    const erste = abschnitt('bedienung', 'Erste Schritte');
    expect(erste).toMatch(/eigenen E-Mail-Adresse/u);
    expect(erste).toMatch(/Fuß der Schiene stehen „Mitarbeitende"/u);
  });

  it('Szenario: Gleichzeitig arbeiten (#411, Kriterium 9)', () => {
    const namen = abschnittsnamen('bedienung');
    // Gleich nach dem Einstieg, vor den Bereichen, in denen die Abweisung erscheint.
    expect(namen.indexOf('Gleichzeitig arbeiten')).toBe(namen.indexOf('Erste Schritte') + 1);
    const text = abschnitt('bedienung', 'Gleichzeitig arbeiten');

    expect(text).toMatch(/^\*\*Zweck:\*\*/u);
    expect(text).toMatch(/Nicht ausgeführt/u);
    expect(text).toMatch(/in einem anderen Fenster geändert/u);
    expect(text).toMatch(/„Neu laden"/u);
    expect(text).toMatch(/„Deine Eingaben"/u);
    expect(text).toMatch(/„Verwerfen"/u);
    // Statuswechsel und Storno sind ebenso geschuetzt wie das Speichern (Kriterium 5, Issue #443).
    expect(text).toMatch(/„Status weiter"/u);
    expect(text).toMatch(/„Storno zurücknehmen"/u);
    // Kommentare tragen ihren eigenen Stand; ein geloeschter fuehrt zur Uebersicht (Issue #444).
    expect(text).toMatch(/Löschen eines Kommentars/u);
    expect(text).toMatch(/„Zur Übersicht"/u);
    expect(text).toMatch(/Einen neuen\s+Kommentar schreibt man immer ohne Rückfrage/u);
    // Eine geloeschte Anlage nennt beim zweiten Loeschen Urheber und Zeitpunkt (Issue #445).
    expect(text).toMatch(/Löschen einer Anlage/u);
    expect(text).toMatch(/Karte „Anlagen"/u);
    // Das Erzeugen des Angebotsdokuments prueft den Stand des Angebots — bei „Angebot" und als
    // Ausnahme bei „Anlagen" (#504, Kriterien 19 und 20; Issue #586).
    expect(unterabschnitt(text, 'Angebot')).toMatch(/„Angebotsdokument erzeugen" prüft den Stand/u);
    expect(unterabschnitt(text, 'Angebot')).toMatch(/vergibt keine\s+Angebotsnummer/u);
    expect(unterabschnitt(text, 'Anlagen')).toMatch(/Ausnahme ist „Angebotsdokument erzeugen"/u);
    // Der Rechnungsentwurf, das Stellen und der Ausgang der Forderung sind geschuetzt; beim Stellen
    // zaehlt allein der Entwurf (Kriterium 5, Issue #446).
    expect(text).toMatch(/„Rechnung stellen"/u);
    expect(text).toMatch(/„Als bezahlt markieren"/u);
    expect(text).toMatch(/zählt allein der\s+Entwurf/u);
    // Ein geloeschter Entwurf weist jede Taste ab und fuehrt zur Uebersicht (Issue #447).
    expect(text).toMatch(/„Entwurf löschen" löscht nur den Entwurf, den man gesehen hat/u);
    expect(text).toMatch(/„Zur Übersicht" führt zur Liste der Rechnungen/u);
    // Die nachgetragene Rechnung ist in jedem Zustand geschuetzt, samt ihrem PDF (Issue #448).
    expect(text).toMatch(/Maske „Nachgetragene Rechnung bearbeiten"/u);
    expect(text).toMatch(/Ersetzen oder Entfernen ihres PDFs/u);
    // Eine geloeschte nachgetragene Rechnung weist jede Taste ab, ihre Nummer ist frei (Issue #449).
    expect(text).toMatch(/„Löschen" an einer nachgetragenen Rechnung löscht nur die Rechnung/u);
    expect(text).toMatch(/Nummer ist wieder frei/u);
    // Einstellungen zur Rechnung und Briefbogen sind geschuetzt; der Briefbogen zaehlt als ein
    // Eintrag, auch zwischen Briefpapier und Raendern (Issue #450, E11).
    expect(text).toMatch(/Speichern der\s+Einstellungen zur Rechnung/u);
    expect(text).toMatch(/Der Briefbogen zählt als ein\s+Eintrag/u);
    // Die Eigenen Angaben sind geschuetzt und weisen das Stellen nicht ab (Issue #454, E10).
    expect(text).toMatch(/Bei den Eigenen Angaben gilt es beim\s+Speichern der Angaben/u);
    expect(text).toMatch(/weist\s+das Stellen nicht ab/u);
    // Firma und Ansprechpartner sind geschuetzt, auch beim Stilllegen und Wiederaktivieren
    // (Issue #451, E18).
    expect(text).toMatch(/Bei Firmen und Ansprechpartnern gilt es/u);
    expect(text).toMatch(/Firma und\s+Ansprechpartner sind getrennte Einträge/u);
    // Das Aendern eines Zeiteintrags ist geschuetzt, das Erfassen bleibt frei (Issue #452).
    expect(text).toMatch(/Dialog „Arbeitszeit ändern"/u);
    expect(text).toMatch(/Eine neue Arbeitszeit erfasst\s+man mit „Zeit erfassen" immer ohne Rückfrage/u);
    // Ein geloeschter Zeiteintrag weist jede Aktion ab und zaehlt nirgends mehr (Issue #453).
    expect(text).toMatch(/„Löschen" im Menü ⋯ einer Zeile der Arbeitszeit löscht nur den Eintrag/u);
    expect(text).toMatch(/„Zur\s+Übersicht" führt zurück zur Liste der Arbeitszeit/u);
    expect(text).toMatch(/seine Zeit ist für einen neuen Eintrag wieder frei/u);
    // Konten sind geschuetzt; An- und Abmelden der Person weisen nichts ab (Issue #455, E19).
    expect(text).toMatch(/Unter „Mitarbeitende" gilt es beim Speichern in der Maske „Konto bearbeiten"/u);
    expect(text).toMatch(/Dass sich die Person selbst an- oder abmeldet, weist nichts ab/u);
    expect(text).toMatch(/\*\*Ergebnis:\*\*/u);
  });

  it('Szenario: Rechnung stornieren (#509, Kriterium 22)', () => {
    const rechnungen = abschnitt('bedienung', 'Rechnungen');
    const jahre = abschnitt('bedienung', 'Jahresabschlüsse');

    expect(unterabschnitt(rechnungen, 'Rechnung stornieren')).toMatch(
      /Menü ⋯[\s\S]*„Stornieren"[\s\S]*Stornorechnung[\s\S]*nicht zurücknehmen/u,
    );
    expect(unterabschnitt(rechnungen, 'Eine gestellte Rechnung ändert sich nicht mehr')).toMatch(
      /Der Weg zurück ist ein Storno, siehe „Rechnung stornieren"/u,
    );
    expect(unterabschnitt(abschnitt('bedienung', 'Angebote'), 'Der Status und sein Weg')).toMatch(
      /Storno einer Rechnung[\s\S]*„Abgerechnet"[\s\S]*„Erledigt"/u,
    );
    expect(unterabschnitt(abschnitt('bedienung', 'Startseite'), 'Geschäftsstand lesen')).toMatch(
      /Stornorechnung zählt in „Abgerechnet" mit Minus/u,
    );
    expect(jahre).toMatch(/Stornorechnung zählt[\s\S]*mit Minus[\s\S]*Erlös je Stunde/u);
    expect(jahre).toMatch(/Ein Jahr erscheint, sobald[^.]*Stornorechnung/u);
    expect(unterabschnitt(abschnitt('bedienung', 'Gleichzeitig arbeiten'), 'Rechnung')).toMatch(
      /Auch „Stornieren" wird abgewiesen/u,
    );
    expect(
      unterabschnitt(abschnitt('bedienung', 'Mitarbeitende und Rollen'), 'Was jede Rolle darf'),
    ).toMatch(/ReadOnly storniert keine Rechnung/u);
  });

  it('Szenario: Bereich „Angebot" unter Administration (#504, Kriterien 16 bis 18 und 20)', () => {
    const text = abschnitt('bedienung', 'Rechnungseinstellungen');
    const einstieg = text.slice(text.indexOf('**Einstieg:**'), text.indexOf('\n### '));

    expect(einstieg).toMatch(/„Rechnung"[\s\S]*„Angebot"/u);
    const angebot = unterabschnitt(text, 'Bereich „Angebot"');
    expect(angebot).toContain('„Muster der Angebotsnummer"');
    expect(angebot).toContain('„Nächste laufende Nummer"');
    expect(angebot).toContain('„Nächste Angebotsnummer:"');
    expect(angebot).toContain('`AN-{JJJJ}-{NNNN}`');
    expect(angebot).toMatch(/gilt erst für die nächste vergebene Angebotsnummer/u);
    expect(unterabschnitt(abschnitt('bedienung', 'Gleichzeitig arbeiten'), 'Administration')).toMatch(
      /Karte\s+„Angebot"/u,
    );
    const rollen = unterabschnitt(
      abschnitt('bedienung', 'Mitarbeitende und Rollen'),
      'Was jede Rolle darf',
    );
    expect(rollen).toMatch(/C-Level darf alles:((?!Employee)[\s\S])*Einstellungen\s+der Angebote/u);
    expect(rollen).toMatch(/ReadOnly liest alles[\s\S]*Einstellungen\s+der Angebote/u);
  });

  it('Szenario: Kein Angebotsdokument als Kleinunternehmer (#556, Kriterium 16)', () => {
    const text = unterabschnitt(abschnitt('bedienung', 'Angebote'), 'Das Angebotsdokument');

    expect(text).toMatch(/Schalter „Kleinunternehmer nach § 19 UStG" eingeschaltet/u);
    expect(text).toMatch(/„Im\s+Kleinunternehmer-Betrieb entsteht kein Angebotsdokument\."/u);
    expect(text).toMatch(/Kleinunternehmer[\s\S]*vor der Liste fehlender Angaben/u);
  });

  it('Szenario: Arbeitszeit je Person (Kriterium 10, #410)', () => {
    const text = abschnitt('bedienung', 'Arbeitszeit');

    expect(text).toMatch(/Employee sieht und pflegt nur die eigenen Zeiten/u);
    expect(text).toMatch(/C-Level sieht zunächst die eigenen Zeiten/u);
    expect(text).toMatch(/ReadOnly sieht beim Öffnen „Alle"/u);
    expect(text).toMatch(/Überschneidungen prüft fb\.crm je Person/u);
  });

  it('Szenario: Erster Blick auf das Projekt', () => {
    const text = readme();
    const einstieg = text.slice(0, text.indexOf('\n## '));

    // Kriterium 1 (#492): Firma mit mehreren Personen, je ein Konto, drei Rollen, Verweis.
    expect(text).toContain('Ein CRM für kleine Firmen');
    expect(text).not.toContain('für eine Person');
    expect(einstieg).toMatch(/Firma/u);
    expect(einstieg).toMatch(/eigenen Konto/u);
    for (const rolle of ['C-Level', 'Employee', 'ReadOnly']) {
      expect(einstieg, rolle).toContain(rolle);
    }
    expect(einstieg).toContain('(docs/bedienung.md#was-jede-rolle-darf)');
    const anker = teilNach('bedienung').dokument.bloecke.flatMap((b) => (b.art === 'ueberschrift' ? [b.anker] : []));
    expect(anker).toContain('was-jede-rolle-darf');
  });

  it('Die Übersicht nennt je Teil genau dessen Abschnitte (Kriterium 2)', () => {
    const text = readme();

    expect(genannteAbschnitte(listeneintrag(text, 'docs/betrieb.md'))).toEqual(abschnittsnamen('betrieb'));
    expect(genannteAbschnitte(listeneintrag(text, 'docs/bedienung.md'))).toEqual(abschnittsnamen('bedienung'));
    expect(text).not.toMatch(/Passwort/u);
  });

  it('Szenario: Einrichten für ein Team', () => {
    const einl = einleitung(teilNach('betrieb').dokument);

    // Kriterium 3 (#492): erstes Konto C-Level, weitere in fb.crm, Abschnitt beim Namen.
    expect(einl).toContain('C-Level');
    expect(einl).toContain('in fb.crm');
    expect(einl).toContain('„Weitere Konten anlegen"');
    // Kriterium 5 (#492): Verlorenes Postfach nennt zuerst den Weg ueber einen C-Level.
    const konto = abschnitt('betrieb', 'Konto einrichten');
    const mitarbeitende = konto.indexOf('„Mitarbeitende"');
    const bearbeiten = konto.indexOf('„Bearbeiten"');
    const psql = konto.indexOf('UPDATE account');
    expect(mitarbeitende).toBeGreaterThanOrEqual(0);
    expect(bearbeiten).toBeGreaterThanOrEqual(0);
    expect(psql).toBeGreaterThan(Math.max(mitarbeitende, bearbeiten));
  });

  it('Szenario: Einstieg in die Bedienung', () => {
    const einl = einleitung(teilNach('bedienung').dokument);

    // Kriterium 4 (#492): drei Rollen, Abschnitt beim Namen.
    expect(einl).toContain('drei Rollen');
    expect(einl).toContain('„Mitarbeitende und Rollen"');
    const rollen = abschnitt('bedienung', 'Mitarbeitende und Rollen');
    expect(rollen).toMatch(/„Eigene Angaben" und „Administration"\s+stehen einem Employee nicht offen/u);
  });

  it('Szenario: Überfällige Rechnungen in der Übersicht (#507, Kriterien 4 bis 6, 13 und 19)', () => {
    const rechnungen = abschnitt('bedienung', 'Rechnungen');
    const einstieg = rechnungen.slice(rechnungen.indexOf('**Einstieg:**'), rechnungen.indexOf('\n### '));

    // Unter „Einstieg": die Spalten in ihrer Reihenfolge und die Wahl.
    expect(einstieg).toMatch(/„Rechnungsdatum", „Fällig am", „Bezahlt am",\s+„Betrag"/u);
    expect(einstieg).toMatch(/„Alle"[^„]*\s+oder\s+„Überfällig"/u);

    const faelligkeit = unterabschnitt(
      rechnungen,
      'Fälligkeit, überfällige Rechnungen und Zahlungsdatum',
    );
    expect(faelligkeit).toMatch(/Rechnungsdatum\s+plus\s+(?:das\s+)?(?:beim Stellen\s+)?festgeschriebene[sn]?\s+Zahlungsziel/u);
    expect(faelligkeit).toMatch(/deutscher\s+Zeit/u);
    expect(faelligkeit).toMatch(/Am\s+Fälligkeitstag\s+selbst\s+ist\s+sie\s+noch\s+nicht\s+überfällig/u);
    expect(faelligkeit).toMatch(/Kennzeichen\s+„Überfällig"/u);
    expect(faelligkeit).toMatch(/„Keine Rechnung ist überfällig\."/u);
    expect(faelligkeit).toMatch(/nachgetragene\s+Rechnung[\s\S]*keine\s+Fälligkeit/u);
  });

  it('Szenario: Fälligkeit und Zahlungsdatum auf der Seite der Rechnung (#507, Kriterien 7, 11, 12, 14 bis 16, 19)', () => {
    const faelligkeit = unterabschnitt(
      abschnitt('bedienung', 'Rechnungen'),
      'Fälligkeit, überfällige Rechnungen und Zahlungsdatum',
    );
    expect(faelligkeit).toMatch(/Seite\s+einer\s+gestellten\s+Rechnung[\s\S]*„Fällig\s+am"/u);
    expect(faelligkeit).toMatch(/„seit\s+1\s+Tag"/u);
    expect(faelligkeit).toMatch(/„seit\s+\d+\s+Tagen"/u);
    expect(faelligkeit).toMatch(/„Als\s+bezahlt\s+markieren"\s+fragt[\s\S]*Zahlungsdatum/u);
    expect(faelligkeit).toMatch(/mit\s+heute[\s\S]{0,40}vorbelegt\s+und\s+Pflicht/u);
    expect(faelligkeit).toMatch(/nicht\s+vor\s+dem\s+Rechnungsdatum\s+und\s+nicht\s+in\s+der\s+Zukunft/u);
    expect(faelligkeit).toMatch(/„Zurück\s+auf\s+gestellt"\s+entfernt\s+es/u);
    expect(faelligkeit).toMatch(/bleiben\s+bezahlt\s+und\s+ohne\s+Zahlungsdatum/u);
    expect(faelligkeit).toMatch(/An\s+den\s+Zahlen\s+ändert\s+sich\s+nichts/u);
  });

  it('Szenario: Überfällige Rechnungen auf der Startseite (#507, Kriterien 8 bis 10 und 19)', () => {
    const stand = unterabschnitt(abschnitt('bedienung', 'Startseite'), 'Geschäftsstand lesen');
    expect(stand).toMatch(/„davon\s+überfällig"[\s\S]*Nettobetrag[\s\S]*0,00\s+€/u);
    expect(stand).toMatch(/„davon\s+überfällig"[^.]*Stand\s+von\s+heute[^.]*gleich\s+welcher\s+Zeitraum/u);
    expect(stand).toMatch(/Liste\s+der\s+offenen\s+Rechnungen[\s\S]*„Fällig\s+am"[\s\S]*Kennzeichen\s+„Überfällig"/u);
    expect(stand).toMatch(/überfälligen\s+stehen\s+oben,\s+die\s+älteste\s+Fälligkeit\s+zuerst/u);
    expect(stand).toMatch(/nachgetragenen\s+Rechnung\s+bleibt\s+„Fällig\s+am"\s+leer/u);
  });

  it('Szenario: Zahlungsdatum an der nachgetragenen Rechnung (#507, Kriterien 10, 11, 19, 20)', () => {
    const bearbeiten = unterabschnitt(abschnitt('bedienung', 'Nachgetragene Rechnungen'), 'Bearbeiten');
    expect(bearbeiten).toMatch(/Zahlungsdatum/u);
    expect(bearbeiten).toMatch(/nachgetragene\s+Rechnung\s+hat\s+keine\s+Fälligkeit/u);
    expect(bearbeiten).toMatch(
      /Rechnungsdatum\s+nach\s+dem\s+Zahlungsdatum\s+nicht\s+gespeichert[\s\S]*Eingaben\s+bleiben\s+stehen/u,
    );
    expect(bearbeiten).toMatch(/Kunde,\s+Nummer\s+und\s+Beträge\s+lassen\s+sich\s+weiter\s+ändern/u);
    expect(bearbeiten).toMatch(/erst\s+mit\s+„Zurück\s+auf\s+gestellt"\s+zurück/u);
  });

  it('Szenario: Zahlungserinnerung (#511, Kriterien 1 bis 12, 14 bis 17; Plan #597, E11, E12)', () => {
    const rechnungen = abschnitt('bedienung', 'Rechnungen');
    const namen = rechnungen
      .split('\n')
      .filter((zeile) => zeile.startsWith('### '))
      .map((zeile) => zeile.slice(4));
    // Der Unterabschnitt steht unmittelbar vor „Eine gestellte Rechnung ändert sich nicht mehr".
    expect(namen.indexOf('Zahlungserinnerung')).toBeGreaterThanOrEqual(0);
    expect(namen.indexOf('Eine gestellte Rechnung ändert sich nicht mehr')).toBe(
      namen.indexOf('Zahlungserinnerung') + 1,
    );

    const text = unterabschnitt(rechnungen, 'Zahlungserinnerung');
    expect(text).toMatch(/„Zahlungserinnerung\s+erzeugen"/u);
    expect(text).toMatch(/nur\s+an\s+(?:einer\s+)?überfälligen\s+Rechnung/u);
    expect(text).toMatch(/C-Level\s+und\s+Employee/u);
    expect(text).toMatch(/Empfänger/u);
    expect(text).toMatch(/Fälligkeit/u);
    expect(text).toMatch(/Bruttobetrag/u);
    expect(text).toMatch(/7\s+Tage/u);
    expect(text).toMatch(/Briefpapier/u);
    expect(text).toMatch(/Bankzeile|Steuer-\s+und\s+Bankzeile/u);
    expect(text).toMatch(/keine\s+eigene\s+Nummer/u);
    expect(text).toMatch(/Karte\s+„Zahlungserinnerungen"/u);
    expect(text).toMatch(/„Ansehen"[\s\S]*„Herunterladen"/u);
    expect(text).toMatch(/weder\s+ändern\s+noch\s+löschen/u);
    expect(text).toMatch(/Rechnung\s+selbst\s+bleibt\s+unverändert/u);
    // „erinnert am" in der Übersicht (#511, Kriterium 12; Plan #597, E11).
    expect(text).toMatch(
      /überfälligen\s+Rechnung\s+mit\s+Zahlungserinnerung\s+unter\s+dem\s+Kennzeichen\s+„Überfällig"\s+die\s+kleine\s+Zeile\s+„erinnert\s+am"\s+mit\s+dem\s+Datum\s+der\s+letzten\s+Erinnerung/u,
    );
    expect(text).toMatch(/nicht\s+überfällig\s+ist,\s+steht\s+dort\s+nichts/u);

    expect(
      unterabschnitt(abschnitt('bedienung', 'Mitarbeitende und Rollen'), 'Was jede Rolle darf'),
    ).toMatch(/ReadOnly\s+erzeugt\s+keine\s+Zahlungserinnerung/u);

    const gleichzeitig = abschnitt('bedienung', 'Gleichzeitig arbeiten');
    expect(gleichzeitig).toMatch(/An\s+einer\s+Rechnung\s+gilt\s+es[^\n]*(?:\n[^\n-][^\n]*)*„Zahlungserinnerung\s+erzeugen"/u);
    expect(unterabschnitt(gleichzeitig, 'Rechnung')).toMatch(
      /„Zahlungserinnerung\s+erzeugen"[^.]*abgewiesen/u,
    );
  });

  it.each(['Rechnung', 'Nachgetragene Rechnung'])(
    'Szenario: Unter „Gleichzeitig arbeiten" › „%s" steht die Abweisung beim Markieren als bezahlt im Dialog (#507, Kriterium 18)',
    (name) => {
      const text = unterabschnitt(abschnitt('bedienung', 'Gleichzeitig arbeiten'), name);
      expect(text).toMatch(
        /Bei\s+„Als\s+bezahlt\s+markieren"\s+steht\s+die\s+Meldung\s+nach\s+einer\s+Abweisung\s+im\s+Dialog\s+zum\s+Zahlungsdatum,\s+nicht\s+über\s+der\s+Kopfkarte/u,
      );
      expect(text).toMatch(/eingegebene\s+Zahlungsdatum\s+bleibt\s+stehen/u);
      expect(text).toMatch(/„Abschreiben"\s+(?:und|oder)\s+„Zurück\s+auf\s+gestellt"/u);
    },
  );
});
