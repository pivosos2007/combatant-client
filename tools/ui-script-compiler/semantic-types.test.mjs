/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import test from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { defaultRoots, typecheck } from './typecheck.mjs';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const CLI = path.join(HERE, 'typecheck.mjs');
const NEGATIVE = path.join(HERE, 'semantic-diagnostics.fixture.tsx');

test('bundled compiler semantically checks declarations and every type fixture', () => {
  const roots = defaultRoots();
  const apiDeclarations = roots.filter(file => file.endsWith('.d.ts'));
  const fixtures = roots.filter(file => file.endsWith('.types.ts') || file.endsWith('.types.tsx'));
  assert.ok(apiDeclarations.length >= 55, 'expected the complete API declaration graph');
  assert.ok(fixtures.length >= 65, 'expected every committed TS/TSX fixture');
  assert.ok(roots.some(file => file.endsWith('ui.d.ts')), 'canonical ui.d.ts is a root');
  assert.ok(roots.some(file => file.endsWith('surface-materials.types.ts')), 'recent fixtures are roots');
  const result = typecheck();
  assert.equal(result.compiler, '5.8.3');
  assert.equal(result.lib, 'bundled minimal global surface');
  assert.deepEqual(result.diagnostics, []);
  assert.equal(result.roots.length, roots.length);
});

test('semantic errors keep source locations and TypeScript diagnostic codes', () => {
  const result = typecheck({ files: [NEGATIVE] });
  assert.equal(result.compiler, '5.8.3');
  assert.equal(result.roots.length, 1);
  const firstLines = result.diagnostics.map(line => line.split('\n', 1)[0]);
  assert.equal(firstLines.length, 4, result.diagnostics.join('\n'));
  assert.match(firstLines[0], /^tools\/ui-script-compiler\/semantic-diagnostics\.fixture\.tsx:13:49 TS2345: /);
  assert.match(firstLines[0], /not assignable to parameter of type 'UiChartOptions'/);
  assert.match(result.diagnostics.join('\n'), /Property 'label' is missing/);
  assert.match(firstLines[1], /^tools\/ui-script-compiler\/semantic-diagnostics\.fixture\.tsx:15:83 TS2353: /);
  assert.match(firstLines[1], /'materialMode' does not exist in type 'UiInlineStyle'/);
  assert.match(firstLines[2], /^tools\/ui-script-compiler\/semantic-diagnostics\.fixture\.tsx:16:50 TS2322: /);
  assert.match(firstLines[2], /Type 'string' is not assignable to type 'UiInt64'/);
  assert.match(firstLines[3], /^tools\/ui-script-compiler\/semantic-diagnostics\.fixture\.tsx:17:29 TS2322: /);
  assert.match(firstLines[3], /Type 'number' is not assignable to type 'string'/);
});

test('CLI reports success, typed failures and argument errors with stable exit codes', () => {
  const clean = spawnSync(process.execPath, [CLI], { encoding: 'utf8' });
  assert.equal(clean.status, 0, clean.stderr);
  assert.match(clean.stdout, /UI semantic typecheck: \d+ root\(s\), 0 diagnostics \(TypeScript 5\.8\.3, bundled minimal global surface\)/);
  assert.equal(clean.stderr, '');

  const failed = spawnSync(process.execPath, [CLI, NEGATIVE], { encoding: 'utf8' });
  assert.equal(failed.status, 1);
  assert.match(failed.stderr, /semantic-diagnostics\.fixture\.tsx:13:49 TS2345: /);
  assert.match(failed.stderr, /UI semantic typecheck: 4 diagnostic\(s\) in 1 root\(s\)/);
  assert.equal(failed.stdout, '');

  const invalid = spawnSync(process.execPath, [CLI, '--unknown'], { encoding: 'utf8' });
  assert.equal(invalid.status, 2);
  assert.match(invalid.stderr, /Unknown option: --unknown/);
});
