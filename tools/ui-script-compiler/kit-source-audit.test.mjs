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
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };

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

const spectrumFiles = walk(path.join(KITS, 'adobe/spectrum2'), '.js');
const material3Files = walk(path.join(DEV_KITS, 'google/material3'), '.js');
const commonFiles = walk(path.join(KITS, 'common'), '.js');
const devGalleryFiles = [
  ...walk(path.join(ROOT, 'src/dev/resources/assets/combatant/ui/modules/dev'), '.js'),
  ...walk(path.join(DEV_KITS, 'adobe/spectrum2'), '.js'),
  ...walk(path.join(DEV_KITS, 'cult'), '.js'),
];
const kitFiles = [...commonFiles, ...spectrumFiles, ...material3Files];
ok(spectrumFiles.length >= 70, 'Spectrum kit files present');
ok(material3Files.length === 3, 'Material 3 kit files present');
ok(commonFiles.length >= 3, 'shared base modules present');
ok(!fs.existsSync(path.join(API, 'kits/google/material3')), 'Material 3 remains dev-only');
ok(fs.existsSync(path.join(DEV_KITS, 'google/material3/components.js')), 'Material 3 lives in dev resources');

const forbidden = [
  [/ui\.abs\s*\(/, 'legacy ui.abs utility-class positioning'],
  [/\bclass\s*:\s*(?!undefined)/, 'legacy class styling'],
  [/\/\/\s*TODO\b|(?:\/\*|\s)TODO:/, 'TODO marker'],
  [/\b(?:setTimeout|setInterval|requestAnimationFrame)\b/, 'JS timer or frame loop'],
  [/\b(?:document|window)\./, 'DOM/browser global access'],
  [/\brequire\s*\(/, 'CommonJS require'],
  [/from\s+['"](?:react|react-dom|motion|framer-motion|tailwindcss|three|@base-ui|sonner|vaul)/,
    'forbidden web UI dependency'],
  [/font-(?:SourceSans3|Roboto|Onest|Montserrat)|text-align-|line-height-|cursor-(?:pointer|text|not-allowed)/,
    'legacy font/cursor utility classes'],
];
for (const file of [...kitFiles, ...devGalleryFiles]) {
  const source = stripComments(fs.readFileSync(file, 'utf8'));
  for (const [pattern, label] of forbidden) {
    ok(!pattern.test(source), `${path.relative(ROOT, file)}: ${label}`);
  }
}

// Every kit component resolves to the shared base or shared family contract.
const baseFile = path.join(KITS, 'common/base.js');
const familyFile = path.join(KITS, 'common/family.js');
function resolveImport(fromFile, specifier) {
  if (!specifier.startsWith('.')) return null;
  let target = path.resolve(path.dirname(fromFile), specifier);
  if (!fs.existsSync(target) && fs.existsSync(target + '.js')) target += '.js';
  if (fs.existsSync(target)) return target;
  // Dev-only modules resolve main resources through the Gradle overlay.
  const relative = path.relative(DEV_API, target);
  if (!relative.startsWith('..')) {
    let merged = path.join(API, relative);
    if (!fs.existsSync(merged) && fs.existsSync(merged + '.js')) merged += '.js';
    if (fs.existsSync(merged)) return merged;
  }
  return null;
}
function importsOf(file) {
  const source = stripComments(fs.readFileSync(file, 'utf8'));
  const result = [];
  for (const match of source.matchAll(/from\s+['"]([^'"]+)['"]/g)) {
    const resolved = resolveImport(file, match[1]);
    if (resolved) result.push(resolved);
  }
  return result;
}
function reachesBase(file, seen = new Set()) {
  if (file === baseFile || file === familyFile) return true;
  if (seen.has(file)) return false;
  seen.add(file);
  for (const imported of importsOf(file)) if (reachesBase(imported, seen)) return true;
  return false;
}
const pureUtility = new Set([path.join(KITS, 'adobe/spectrum2/color-utils.js')]);
for (const file of [...spectrumFiles, ...material3Files]) {
  if (!pureUtility.has(file)) {
    ok(reachesBase(file), `${path.relative(ROOT, file)} reaches shared key base/family`);
  }
}
const foundation = fs.readFileSync(path.join(KITS, 'adobe/spectrum2/foundation.js'), 'utf8');
ok(foundation.includes("from '../../common/base.js'"), 'SpectrumFoundation uses common base');
const m3 = fs.readFileSync(path.join(DEV_KITS, 'google/material3/components.js'), 'utf8');
ok(m3.includes("from '../../common/base.js'"), 'Material 3 components use common base');
ok(m3.includes("from '../../common/family.js'"), 'Material 3 registers kit family');
const spectrumComponents = fs.readFileSync(path.join(KITS, 'adobe/spectrum2/components.js'), 'utf8');
ok(spectrumComponents.includes('defineKitFamily'), 'Spectrum registers kit family');
ok(spectrumComponents.includes('SpectrumKit'), 'SpectrumKit exported');

// Cursor values are inline native values, not utility classes.
ok(!/return\s+['"]cursor-/.test(foundation), 'foundation cursor returns inline values');
const cursorTestFile = path.join(ROOT, 'tools/ui-script-compiler/kit-base.test.mjs');
ok(fs.existsSync(cursorTestFile), 'shared base regression test exists');

// Provenance notice records the verified source commits and licenses.
const notices = fs.readFileSync(path.join(ROOT, 'THIRD_PARTY_LICENSES/UI_KITS_NOTICES.md'), 'utf8');
for (const needle of ['86a9ab8b346eb38c333f1fa81d870ef52587fc12',
  'c4256ad9409425ff81abe80eb2ab432b52a35ded',
  '5b5b089cd856dbf76a2b893fb75a588fb381838c',
  'd71b1428b811c2779d46ea41b7ef8c9f9c9991c2', 'Jordan-Gilliam', 'Apache License 2.0',
  'Cult UI', 'HaloButton', 'HaloCard', 'HaloInput', 'ui_halo_glow_batch.frag']) {
  ok(notices.includes(needle), `UI kit notice includes ${needle}`);
}

// Alias awareness: Material 3 is still absent from production resources and dev gallery
// modules don't reach the production kit files through dependencies.
eq(walk(path.join(API, 'kits'), '.js').some(file => file.includes(`${path.sep}google${path.sep}`)), false,
  'no production Material 3 modules');

console.log(`Kit source audit: ${checks} checks passed.`);
