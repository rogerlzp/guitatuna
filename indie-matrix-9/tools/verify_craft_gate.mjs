#!/usr/bin/env node
/**
 * §5 Automated Anti-AI Craft CI Gate for Indie Matrix 9, Portal & Native Apps.
 * Zero external dependencies. Exits 0 on full pass, 1 on any violation.
 */

import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const MATRIX_ROOT = path.resolve(__dirname, '..');
const GUITATUNA_ROOT = path.resolve(MATRIX_ROOT, '..');

const BANNED_JARGON = [
  '多巴胺恢复舱',
  '多巴胺恢复里程碑',
  '硬核锁机舱',
  '前额叶髓鞘化',
  '催化进化',
  '确定性回放',
  '感知哈希',
  '对标 Yuka',
  '条码飞轮',
  '演示变现闭环',
  '头部诊断漏斗',
  '3D盲盒',
  'dHash:',
  '拉普拉斯',
  'AI参数',
  '8×8 dHash',
  '强力颠锅',
  '颠锅×',
];

const BANNED_SLOP_PALETTE = [
  /#8b5cf6/i,
  /#ec4899/i,
  /#6366f1/i,
  /#4f46e5/i,
  /#818cf8/i,
  /#090714/i,
  /#0b1120/i,
  /#131c31/i,
  /#0d1321/i,
  /#1a2338/i,
  /#0d1016/i,
  /#151b24/i,
  /#0f172a/i,
  /#1e293b/i,
  /#38bdf8/i,
  /#06b6d4/i,
  /\bbg-indigo-/,
  /\bbg-purple-/,
  /\bbg-violet-/,
];

const WEB_APPS_DIR = path.join(MATRIX_ROOT, 'apps');
const WEB_EXTS = new Set(['.html', '.css', '.js']);

const EXTRA_FILES = [
  { file: path.join(MATRIX_ROOT, 'portal/index.html'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'portal/portal.css'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'portal/portal.js'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'portal/pass.html'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'apps/04-luban-screw/styles.css'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'wechat-minigames/06-desk-backpack-wx/js/main.js'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'wechat-minigames/04-luban-screw-wx/js/cn-compliance-gate.js'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'wechat-minigames/05-goose-market-wx/js/main.js'), isTheme: true },
  { file: path.join(GUITATUNA_ROOT, 'luopan-web/src/styles.css'), isTheme: true },
  { file: path.join(GUITATUNA_ROOT, 'makam-tuner-android/app/src/main/java/com/daishu/makamtuner/ui/LuthierPalette.kt'), isTheme: true },
  { file: path.join(GUITATUNA_ROOT, 'android-app/app/src/main/java/com/guitatuna/app/ui/theme/DaishuLuthierPalette.kt'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'native-android/swipe-purge-apk/app/src/main/java/com/indiematrix/swipepurge/ui/theme/SwipePurgeTheme.kt'), isTheme: true },
  { file: path.join(MATRIX_ROOT, 'native-android/brick-lock-apk/app/src/main/java/com/indiematrix/bricklock/ui/theme/BrickTheme.kt'), isTheme: true },
  { file: path.join(GUITATUNA_ROOT, 'luopan-sky-android/app/src/main/java/com/luopan/sky/ui/SkyTheme.kt'), isTheme: true },
];

const PILL_REQUIRED_APPS = [
  { app: '01-diet-scanner', file: 'app.js' },
  { app: '02-focus-brick', file: 'app.js' },
  { app: '03-swipe-clean', file: 'app.js' },
  { app: '04-luban-screw', file: 'game.js' },
  { app: '05-goose-market', file: 'game.js' },
  { app: '06-desk-backpack', file: 'game.js' },
  { app: '07-adhd-unfreeze', file: 'app.js' },
  { app: '08-pawsync-meds', file: 'app.js' },
  { app: '09-lesson-ledger', file: 'app.js' },
];

const CONVOLVER_REQUIRED_APPS = [
  '01-diet-scanner',
  '02-focus-brick',
  '03-swipe-clean',
  '04-luban-screw',
  '05-goose-market',
  '06-desk-backpack',
  '07-adhd-unfreeze',
  '08-pawsync-meds',
  '09-lesson-ledger',
];

function stripCommentLine(line) {
  const t = line.trim();
  return t.startsWith('//') || t.startsWith('/*') || t.startsWith('*') || t.startsWith('<!--');
}

function collectFiles() {
  const files = [];
  if (fs.existsSync(WEB_APPS_DIR)) {
    for (const entry of fs.readdirSync(WEB_APPS_DIR, { withFileTypes: true })) {
      if (!entry.isDirectory()) continue;
      const appDir = path.join(WEB_APPS_DIR, entry.name);
      for (const f of fs.readdirSync(appDir, { withFileTypes: true })) {
        if (f.isFile() && WEB_EXTS.has(path.extname(f.name))) {
          files.push({ file: path.join(appDir, f.name), isTheme: f.name.endsWith('.css') || f.name.endsWith('.html') });
        }
      }
    }
  }
  for (const item of EXTRA_FILES) {
    if (fs.existsSync(item.file)) files.push(item);
  }
  return files;
}

function main() {
  const jargonHits = [];
  const paletteHits = [];
  const pillHits = [];
  const convolverHits = [];
  const targets = collectFiles();

  for (const { file, isTheme } of targets) {
    const rel = path.relative(GUITATUNA_ROOT, file);
    const lines = fs.readFileSync(file, 'utf8').split(/\r?\n/);

    let inBlockComment = false;
    for (let i = 0; i < lines.length; i++) {
      const line = lines[i];
      const trimmed = line.trim();
      if (inBlockComment) {
        if (trimmed.includes('*/')) inBlockComment = false;
        continue;
      }
      if (trimmed.startsWith('/*')) {
        if (!trimmed.includes('*/')) inBlockComment = true;
        continue;
      }
      if (stripCommentLine(line)) continue;
      for (const word of BANNED_JARGON) {
        if (line.includes(word)) {
          jargonHits.push({ rel, line: i + 1, word, snippet: line.trim().slice(0, 90) });
        }
      }
      if (isTheme) {
        for (const pat of BANNED_SLOP_PALETTE) {
          if (pat.test(line)) {
            paletteHits.push({ rel, line: i + 1, pat: String(pat), snippet: line.trim().slice(0, 90) });
          }
        }
      }
    }
  }

  for (const item of PILL_REQUIRED_APPS) {
    const full = path.join(WEB_APPS_DIR, item.app, item.file);
    if (!fs.existsSync(full)) continue;
    const text = fs.readFileSync(full, 'utf8');
    if (!/showFloatingPill\s*:\s*false/.test(text)) {
      pillHits.push({ rel: path.relative(GUITATUNA_ROOT, full), issue: 'Missing showFloatingPill: false' });
    }
  }

  for (const appName of CONVOLVER_REQUIRED_APPS) {
    const appDir = path.join(WEB_APPS_DIR, appName);
    if (!fs.existsSync(appDir)) continue;
    const hasConvolver = fs.readdirSync(appDir)
      .filter((f) => f.endsWith('.js'))
      .some((f) => fs.readFileSync(path.join(appDir, f), 'utf8').includes('createConvolver'));
    if (!hasConvolver) {
      convolverHits.push({ rel: path.relative(GUITATUNA_ROOT, appDir), issue: 'Missing createConvolver reverb' });
    }
  }

  console.log('========================================================================');
  console.log('Indie Matrix 9, Portal & Native UI — §5 Anti-AI Craft CI Gate');
  console.log('========================================================================');
  console.log(`Scanned files: ${targets.length}`);
  console.log(`[1/4] Banned AI/Dev Jargon Gate  : ${jargonHits.length === 0 ? 'PASS' : `FAIL (${jargonHits.length})`}`);
  console.log(`[2/4] Anti-Slop Palette Gate     : ${paletteHits.length === 0 ? 'PASS' : `FAIL (${paletteHits.length})`}`);
  console.log(`[3/4] SDK Debug Pill Gate (9/9)  : ${pillHits.length === 0 ? 'PASS' : `FAIL (${pillHits.length})`}`);
  console.log(`[4/4] Acoustic Convolver (9/9)   : ${convolverHits.length === 0 ? 'PASS' : `FAIL (${convolverHits.length})`}`);

  if (jargonHits.length > 0) {
    console.log('\n--- Jargon Violations ---');
    for (const h of jargonHits) console.log(`  ${h.rel}:${h.line} [${h.word}] ${h.snippet}`);
  }
  if (paletteHits.length > 0) {
    console.log('\n--- Palette Violations ---');
    for (const h of paletteHits) console.log(`  ${h.rel}:${h.line} [${h.pat}] ${h.snippet}`);
  }
  if (pillHits.length > 0) {
    console.log('\n--- SDK Pill Violations ---');
    for (const h of pillHits) console.log(`  ${h.rel}: ${h.issue}`);
  }
  if (convolverHits.length > 0) {
    console.log('\n--- Acoustic Convolver Violations ---');
    for (const h of convolverHits) console.log(`  ${h.rel}: ${h.issue}`);
  }

  const total = jargonHits.length + paletteHits.length + pillHits.length + convolverHits.length;
  if (total > 0) {
    console.log(`\nCRAFT GATE FAILED (${total} violation(s)).`);
    process.exit(1);
  }
  console.log('\nALL 4 CRAFT GATES PASSED.');
}

main();
