// @vitest-environment node
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createServer, type InlineConfig, type Plugin, type ViteDevServer } from 'vite';
import { afterEach, describe, expect, it } from 'vitest';

/**
 * Stellt den Angriff aus Issue #627 nach: Wer den laufenden Vite-Entwicklungsserver per HTTP
 * erreicht, etwa ueber einen freigegebenen Entwicklungsport, fordert ueber `/@fs/…` Dateien
 * ausserhalb des Frontends an — allen voran die lokalen Zugangsdaten unter `.claude/`, etwa das
 * Board-Token `.claude/toolbox.cli/tbx.token`.
 *
 * Gestartet wird ein echter Dev-Server aus `vite.config.ts` im Modus `development`, genau wie
 * ihn `npm run dev` startet, und angefragt wird ueber echtes HTTP. Weil Vite fuer eine
 * gesperrte Datei, die es nicht gibt, auf die SPA-Seite zurueckfaellt (200), fragt der Test
 * nur Dateien an, die es gibt: `.claude/workflow.config.json` liegt im Repository und damit in
 * jedem Klon. Das Board-Token liegt nur auf einem eingerichteten Rechner, im Build-Dienst
 * fehlt es. Darum legt der Test eine Attrappe gleichen Namens unter `.claude/` an: Er laeuft
 * so auf jedem Rechner denselben Weg, und das echte Token wird nie angefragt.
 */
const FRONTEND = join(dirname(fileURLToPath(import.meta.url)), '..');
const WURZEL = join(FRONTEND, '..');

const KIT_ZUSTAND = join(WURZEL, '.claude');
const KIT_KONFIG = join(KIT_ZUSTAND, 'workflow.config.json');
const ATTRAPPE_INHALT = 'attrappe-kein-echtes-token-0123456789';

const GESPERRT = 403;
const ERLAUBT = 200;
const ZEITRAHMEN_MS = 60_000;

/**
 * Schaltet den Vorab-Bau der Abhaengigkeiten ab. Das React-Plugin traegt sie in
 * `optimizeDeps.include` ein, und beim Schliessen des Servers bricht esbuild den angefangenen
 * Bau mit `[ERROR] The build was canceled` ab. Fuer den Dateizugriff spielt er keine Rolle.
 * Laeuft als letztes Plugin, damit es die Eintraege der anderen ueberschreibt.
 */
const OHNE_VORAB_BAU: Plugin = {
  name: 'test:ohne-vorab-bau',
  enforce: 'post',
  config(konfig) {
    konfig.optimizeDeps = { ...konfig.optimizeDeps, noDiscovery: true, include: [] };
  },
};

let laufend: ViteDevServer | undefined;
let zwischenablage: string | undefined;
let attrappe: string | undefined;

afterEach(async () => {
  await laufend?.close();
  laufend = undefined;
  if (zwischenablage !== undefined) {
    rmSync(zwischenablage, { recursive: true, force: true });
    zwischenablage = undefined;
  }
  if (attrappe !== undefined) {
    rmSync(attrappe, { recursive: true, force: true });
    attrappe = undefined;
  }
});

/**
 * Legt unter `.claude/` ein eigenes Verzeichnis mit `toolbox.cli/tbx.token` an und liefert den
 * Pfad der Datei. `.claude/*` ist von Git ausgenommen; `afterEach` raeumt das Verzeichnis ab.
 */
function legeTokenAttrappeAn(): string {
  attrappe = mkdtempSync(join(KIT_ZUSTAND, 'dateizugriff-test-'));
  const ordner = join(attrappe, 'toolbox.cli');
  mkdirSync(ordner);
  const datei = join(ordner, 'tbx.token');
  writeFileSync(datei, ATTRAPPE_INHALT);
  return datei;
}

/** Startet den Dev-Server aus der Projektkonfiguration und liefert seine Basis-URL. */
async function starteDevServer(zusatz: InlineConfig = {}): Promise<string> {
  // Eigener Cache je Server, damit node_modules/.vite eines parallel laufenden
  // `npm run dev` unberuehrt bleibt.
  zwischenablage = mkdtempSync(join(tmpdir(), 'fbcrm-devserver-'));
  laufend = await createServer({
    ...zusatz,
    configFile: join(FRONTEND, 'vite.config.ts'),
    root: FRONTEND,
    cacheDir: zwischenablage,
    mode: 'development',
    logLevel: 'silent',
    clearScreen: false,
    plugins: [OHNE_VORAB_BAU],
    server: {
      ...zusatz.server,
      host: '127.0.0.1',
      port: 0,
      hmr: false,
      watch: null,
    },
  });
  await laufend.listen();
  const adresse = laufend.httpServer?.address() as AddressInfo;
  return `http://127.0.0.1:${adresse.port}`;
}

function ueberFs(datei: string): string {
  return `/@fs${datei}`;
}

describe('Dev-Server: Dateizugriff ueber HTTP (Issue #627)', () => {
  it(
    'liefert die Kit-Konfiguration unter .claude/ nicht aus',
    async () => {
      const basis = await starteDevServer();
      const inhalt = readFileSync(KIT_KONFIG, 'utf-8');

      for (const anhang of ['', '?raw', '?import&raw']) {
        const antwort = await fetch(basis + ueberFs(KIT_KONFIG) + anhang);
        const text = await antwort.text();

        expect(antwort.status, `Anfrage mit "${anhang}"`).toBe(GESPERRT);
        expect(text).not.toContain(inhalt.trim().slice(0, 40));
      }
    },
    ZEITRAHMEN_MS,
  );

  it(
    'liefert ein Board-Token in einem Unterverzeichnis von .claude/ nicht aus',
    async () => {
      const token = legeTokenAttrappeAn();
      const basis = await starteDevServer();

      for (const anhang of ['', '?raw', '?import&raw']) {
        const antwort = await fetch(basis + ueberFs(token) + anhang);
        const text = await antwort.text();

        expect(antwort.status, `Anfrage mit "${anhang}"`).toBe(GESPERRT);
        expect(text).not.toContain(ATTRAPPE_INHALT);
      }
    },
    ZEITRAHMEN_MS,
  );

  it(
    'liefert auch sonst keine Datei des Repositorys ausserhalb des Frontends aus',
    async () => {
      const basis = await starteDevServer();

      const dateien = [
        join(WURZEL, 'pom.xml'),
        join(WURZEL, 'scripts', 'bump-version.mjs'),
        join(WURZEL, 'docs', 'betrieb.md'),
      ];
      for (const datei of dateien) {
        const antwort = await fetch(basis + ueberFs(datei));
        await antwort.body?.cancel();

        expect(antwort.status, datei).toBe(GESPERRT);
      }
    },
    ZEITRAHMEN_MS,
  );

  it(
    'liefert weiter die Anwendung samt der eingebundenen Dokumentation aus',
    async () => {
      const basis = await starteDevServer();

      const modul = await fetch(`${basis}/src/lib/dokumentation.ts`);
      const code = await modul.text();
      expect(modul.status).toBe(ERLAUBT);

      // Die App bindet docs/bedienung.md als Rohtext ein; der Browser holt sie unter der URL,
      // die Vite beim Umschreiben des Imports eingesetzt hat.
      const pfad = /["']([^"']*docs\/bedienung\.md\?[^"']*)["']/u.exec(code)?.[1];
      expect(pfad).toBeDefined();
      const doku = await fetch(basis + String(pfad));
      await doku.body?.cancel();

      expect(doku.status).toBe(ERLAUBT);
    },
    ZEITRAHMEN_MS,
  );

  it(
    'sperrt .claude/ auch dann, wenn jemand die Freigabe wieder auf das ganze Repository weitet',
    async () => {
      const basis = await starteDevServer({ server: { fs: { allow: [WURZEL] } } });

      const konfig = await fetch(basis + ueberFs(KIT_KONFIG));
      await konfig.body?.cancel();
      // Gegenprobe: Die Weitung wirkt, eine Datei der Wurzel kommt durch — gesperrt wird
      // .claude/ also durch die Sperrliste, nicht durch die Freigabe.
      const pom = await fetch(basis + ueberFs(join(WURZEL, 'pom.xml')));
      await pom.body?.cancel();
      // Vites eigene Sperren (.env, .env.*, Zertifikate) gelten neben der Sperrliste weiter.
      const umgebung = await fetch(basis + ueberFs(join(WURZEL, '.env.example')));
      await umgebung.body?.cancel();

      expect(konfig.status).toBe(GESPERRT);
      expect(pom.status).toBe(ERLAUBT);
      expect(umgebung.status).toBe(GESPERRT);
    },
    ZEITRAHMEN_MS,
  );
});
