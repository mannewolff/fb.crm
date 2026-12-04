import { fileURLToPath } from 'node:url';

import react from '@vitejs/plugin-react';
import { normalizePath } from 'vite';
// defineConfig aus vitest/config, weil der Block `test` unten sonst kein bekanntes Feld
// ist — mit dem Import aus 'vite' meldet tsc TS2769, sobald die Datei geprueft wird.
import { defineConfig } from 'vitest/config';

// Lokaler Zustand des Kits im Repository: Einstellungen und Zugangsdaten wie das Board-Token
// (.claude/toolbox.cli/tbx.token). Verankert an genau diesem Verzeichnis, nicht als `**/.claude/**`:
// Eine Arbeitskopie unter <repo>/.claude/worktrees/ wuerde sonst ihr eigenes Frontend sperren.
const KIT_ZUSTAND = normalizePath(fileURLToPath(new URL('../.claude', import.meta.url)));

/** Maskiert die Zeichen, die picomatch in einem Pfad als Muster lesen wuerde. */
function alsMuster(pfad: string): string {
  return pfad.replace(/[*?[\]{}()!@+]/gu, '\\$&');
}

export default defineConfig(({ mode }) => ({
  plugins: [react()],
  server: {
    fs: {
      // Der Dev-Server ist per HTTP erreichbar, sobald jemand seinen Port freigibt; was hier
      // freigegeben ist, kann jeder ueber /@fs/… lesen (Issue #627). Darum nur das Frontend
      // selbst. Die Texte aus ../docs, die die Anwendung als Rohtext einbindet, liefert Vite
      // ohne Freigabe aus, weil sie als importiertes Modul bekannt sind. ../scripts nur im
      // Testlauf — Vitest laedt die Release-Skripte von dort (Issue #26).
      allow: mode === 'test' ? ['.', '../scripts'] : ['.'],
      // Ersetzt Vites Vorgabe, darum stehen deren drei Muster hier mit. Die Sperre fuer
      // .claude/ haelt auch dann, wenn jemand die Freigabe wieder weitet.
      deny: ['.env', '.env.*', '*.{crt,pem}', `${alsMuster(KIT_ZUSTAND)}/**`],
    },
    // Im Dev leitet der Vite-Server /api an Spring Boot weiter; in Produktion serviert
    // Spring Boot den Build aus classpath:/static/. Eine Origin, kein CORS (CLAUDE.md).
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  build: {
    // Entspricht dem Performance-Budget aus CLAUDE-react.md (600 kB je Chunk).
    chunkSizeWarningLimit: 600,
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    env: {
      // Der Testlauf sieht auf jedem Rechner dieselbe Zone (Plan #141, E9). `zeitpunktWort`
      // setzt einen Zeitstempel in der Ortszeit des Betrachters — ohne feste Zone haengt die
      // Erwartung an der Einstellung des Rechners und ein Lauf in UTC waere rot.
      TZ: 'Europe/Berlin',
    },
    css: false,
    // Die Release-Skripte unter ../scripts sind JavaScript und laufen hier mit: Im
    // Repository gibt es genau eine Node-Werkzeugkette, und ein zweiter Wurzel-Kontext mit
    // eigener package.json, eigenem Lockfile und eigenem Pflichtcheck waere ein zweites
    // Fundament fuer zwei Dateien (Issue #26). jsdom stoert sie nicht — fs, child_process
    // und git stehen in dieser Umgebung unveraendert zur Verfuegung.
    include: ['src/**/*.test.{ts,tsx}', '../scripts/**/*.test.mjs'],
    coverage: {
      provider: 'v8',
      reporter: ['text', 'lcov'],
      // Nur frontend/src. Die Release-Skripte unter ../scripts laufen zwar oben mit, sie
      // stehen aber bewusst NICHT in dieser Messung: Der v8-Provider laesst Dateien
      // ausserhalb des Projektverzeichnisses weg, und `allowExternal` liefert in Vitest
      // 2.1.9 einen leeren Report — die Schwellen liefen dann gegen null Dateien und waeren
      // ein falsches Gruen. Die Skripte sind stattdessen ueber ihre Testfaelle abgedeckt
      // (scripts/*.test.mjs, Issue #26).
      include: ['src/**/*.{ts,tsx}'],
      exclude: [
        // Reines Bootstrap: React-Root, Provider, Font-Importe — kein eigenes Verhalten.
        'src/main.tsx',
        // Reines Routen-Wiring ueber React.lazy; die Routen selbst tragen die Logik.
        'src/App.tsx',
        // Design-Tokens der Vorlage. Kein Verhalten; die Werte prueft src/theme.test.ts.
        'src/theme.ts',
        // Vitest-Setup (jest-dom-Matcher, cleanup) — laeuft vor jedem Test, testet nichts.
        'src/test/setup.ts',
        // Reine Typdeklaration (vite/client fuer die CSS-Importe) — enthaelt keinen Code.
        'src/vite-env.d.ts',
      ],
      // Ehrlicher Ist-Floor dieses Stands (E22). Ratchet: nur anheben, nie senken
      // (CLAUDE-react.md, Coverage-Philosophie).
      thresholds: {
        lines: 100,
        branches: 100,
        functions: 100,
        statements: 100,
      },
    },
  },
}));
