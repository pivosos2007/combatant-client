/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '../..');
const API = path.join(ROOT, 'src/main/resources/assets/combatant/ui/api');
const DEV_API = path.join(ROOT, 'src/dev/resources/assets/combatant/ui/api');
const KITS = path.join(API, 'kits');
const DEV_KITS = path.join(DEV_API, 'kits');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };

function walk(dir, extension) {
  const result = [];
  if (!fs.existsSync(dir)) return result;
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) result.push(...walk(full, extension));
    else if (!extension || full.endsWith(extension)) result.push(full);
  }
  return result;
}
function stripComments(source) {
  return source.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
}

const kitFiles = [
  ...walk(KITS, '.js'),
  ...walk(DEV_KITS, '.js'),
  ...walk(path.join(DEV_API, '../modules/dev'), '.js'),
];

const forbidden = [
  [/\b(?:setTimeout|setInterval|requestAnimationFrame)\b/, 'JS timer or frame loop'],
  [/\b(?:document|window)\./, 'DOM/browser global access'],
  [/\brequire\s*\(/, 'CommonJS require'],
  [/from\s+['"](?:react|react-dom|motion|framer-motion|tailwindcss|three|@base-ui|sonner|vaul)/,
    'forbidden web UI dependency'],
];
for (const file of kitFiles) {
  const source = stripComments(fs.readFileSync(file, 'utf8'));
  for (const [pattern, label] of forbidden) {
    ok(!pattern.test(source), `${path.relative(ROOT, file)}: ${label}`);
  }
}

// Provenance notice records the verified source commits and licenses.
const notices = fs.readFileSync(path.join(ROOT, 'THIRD_PARTY_LICENSES/UI_KITS_NOTICES.md'), 'utf8');
for (const needle of ['86a9ab8b346eb38c333f1fa81d870ef52587fc12',
  'c4256ad9409425ff81abe80eb2ab432b52a35ded',
  '5b5b089cd856dbf76a2b893fb75a588fb381838c',
  'd71b1428b811c2779d46ea41b7ef8c9f9c9991c2', 'Jordan-Gilliam', 'Apache License 2.0',
  'Cult UI', 'HaloButton', 'HaloCard', 'HaloInput', 'ui_halo_glow_batch.frag']) {
  ok(notices.includes(needle), `UI kit notice includes ${needle}`);
}

console.log(`Kit source audit: ${checks} checks passed.`);
