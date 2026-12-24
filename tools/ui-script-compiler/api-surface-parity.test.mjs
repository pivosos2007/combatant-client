/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { loadTypeScript } from './typecheck.mjs';

const ts = loadTypeScript();
const HERE = path.dirname(fileURLToPath(import.meta.url));
const API = path.resolve(HERE, '../../src/main/resources/assets/combatant/ui/api');

function parse(file) {
  return ts.createSourceFile(file, fs.readFileSync(file, 'utf8'), ts.ScriptTarget.ES2022, true);
}

function hasModifier(node, kind) {
  return ts.canHaveModifiers(node) && (ts.getModifiers(node) ?? []).some(modifier => modifier.kind === kind);
}

/** Top-level module export names classified as value or type declarations. */
function moduleExports(file) {
  const source = parse(file);
  const result = new Map();
  for (const statement of source.statements) {
    if (ts.isExportDeclaration(statement)) {
      if (statement.exportClause && ts.isNamedExports(statement.exportClause)) {
        for (const element of statement.exportClause.elements) {
          result.set(element.name.text, statement.isTypeOnly || element.isTypeOnly ? 'type' : 'value');
        }
      } else if (statement.exportClause && ts.isNamespaceExport(statement.exportClause)) {
        result.set(statement.exportClause.name.text, statement.isTypeOnly ? 'type' : 'value');
      } else {
        result.set('*', statement.isTypeOnly ? 'type' : 'value');
      }
      continue;
    }
    if (ts.isExportAssignment(statement)) {
      result.set('default', 'value');
      continue;
    }
    if (!hasModifier(statement, ts.SyntaxKind.ExportKeyword)) continue;
    if (ts.isInterfaceDeclaration(statement) || ts.isTypeAliasDeclaration(statement)) {
      result.set(statement.name.text, 'type');
    } else if (ts.isVariableStatement(statement)) {
      for (const declaration of statement.declarationList.declarations) {
        if (ts.isIdentifier(declaration.name)) result.set(declaration.name.text, 'value');
      }
    } else if ((ts.isFunctionDeclaration(statement) || ts.isClassDeclaration(statement) || ts.isEnumDeclaration(statement))
        && statement.name) {
      result.set(statement.name.text, 'value');
    } else if (ts.isModuleDeclaration(statement) && ts.isIdentifier(statement.name)) {
      result.set(statement.name.text, 'value');
    }
  }
  return result;
}

function memberNames(typeLiteral) {
  return typeLiteral.members.map(member => {
    assert.ok(member.name && (ts.isIdentifier(member.name) || ts.isStringLiteral(member.name)), 'named type member');
    return member.name.text;
  }).sort();
}

function typeAlias(source, name) {
  const node = source.statements.find(statement => ts.isTypeAliasDeclaration(statement) && statement.name.text === name);
  assert.ok(node, `missing type alias ${name}`);
  return node.type;
}

function stringUnion(node) {
  assert.ok(ts.isUnionTypeNode(node), 'expected a string literal union');
  return node.types.map(member => {
    assert.ok(ts.isLiteralTypeNode(member) && ts.isStringLiteral(member.literal), 'expected string literal');
    return member.literal.text;
  }).sort();
}

test('every top-level API module declares exactly its runtime value exports', () => {
  const modules = fs.readdirSync(API).filter(name => name.endsWith('.js')).sort();
  assert.ok(modules.length >= 50, 'expected the top-level API modules');
  for (const name of modules) {
    const declarations = path.join(API, name.replace(/\.js$/, '.d.ts'));
    assert.ok(fs.existsSync(declarations), `missing declaration file for ${name}`);
    const js = moduleExports(path.join(API, name));
    const dts = moduleExports(declarations);
    const jsValues = [...js].filter(([, kind]) => kind === 'value').map(([key]) => key).sort();
    const dtsValues = [...dts].filter(([, kind]) => kind === 'value').map(([key]) => key).sort();
    assert.deepEqual(dtsValues, jsValues, `value export divergence in ${name}`);
  }
  const collection = moduleExports(path.join(API, 'collection.d.ts'));
  const control = moduleExports(path.join(API, 'control.d.ts'));
  const ui = moduleExports(path.join(API, 'ui.d.ts'));
  for (const [dts, name] of [[collection, 'readKeySet'], [control, 'captureOwnedChildren'],
    [ui, 'guardComponentRoot'], [ui, 'normalizeGridValue']]) assert.equal(dts.get(name), 'value', name);
});

test('runtime ui factory surface matches the declared UiFactory members', async () => {
  globalThis.__combatant_ui_contract = JSON.parse(fs.readFileSync(path.join(API, 'ui.contract.json'), 'utf8'));
  globalThis.__combatant_ui_validation = true;
  const { ui } = await import(pathToFileURL(path.join(API, 'ui.js')));
  const source = parse(path.join(API, 'ui.d.ts'));
  const factory = source.statements.find(statement => ts.isInterfaceDeclaration(statement) && statement.name.text === 'UiFactory');
  assert.ok(factory, 'missing UiFactory declaration');
  const declared = new Map(factory.members.map(member => [member.name.text, member]));
  assert.deepEqual([...declared.keys()].sort(), Object.keys(ui).sort());
  for (const [key, value] of Object.entries(ui)) {
    if (value === null || typeof value !== 'object' || Array.isArray(value)) continue;
    if (key === 'Fragment') {
      assert.deepEqual(value, { __combatantUiFragment: true });
      assert.ok(Object.isFrozen(value));
      continue;
    }
    const member = declared.get(key);
    const type = member.type;
    let literal = type;
    if (type && ts.isTypeReferenceNode(type) && ts.isIdentifier(type.typeName)) {
      const alias = source.statements.find(statement => ts.isTypeAliasDeclaration(statement) &&
        statement.name.text === type.typeName.text);
      literal = alias?.type;
    }
    assert.ok(literal && ts.isTypeLiteralNode(literal), `expected nested type literal for ui.${key}`);
    assert.deepEqual(memberNames(literal), Object.keys(value).sort(), `nested ui.${key} surface divergence`);
  }
  assert.equal(typeof ui.h, 'function');
});

test('generated runtime contract agrees with the public declaration section', async () => {
  globalThis.__combatant_ui_contract ??= JSON.parse(fs.readFileSync(path.join(API, 'ui.contract.json'), 'utf8'));
  globalThis.__combatant_ui_validation = true;
  const { ui } = await import(pathToFileURL(path.join(API, 'ui.js')));
  const source = parse(path.join(API, 'ui.d.ts'));
  const inlineStyle = typeAlias(source, 'UiInlineStyle');
  assert.ok(ts.isTypeLiteralNode(inlineStyle), 'UiInlineStyle must be a type literal');
  assert.deepEqual(memberNames(inlineStyle), [...ui.contract.styleKeys].sort());
  assert.deepEqual(stringUnion(typeAlias(source, 'UiNodeType')), [...ui.contract.nodeTypes].sort());
  const aliases = Object.keys(ui.contract.styleAliases).sort();
  const styles = new Set(ui.contract.styleKeys);
  assert.ok(aliases.length > 0, 'expected style aliases');
  for (const [alias, canonical] of Object.entries(ui.contract.styleAliases)) {
    assert.equal(typeof alias, 'string');
    assert.ok(styles.has(canonical), `style alias ${alias} targets a declared style key`);
  }
});

test('API resources are self-contained relative modules with canonical generation inputs', () => {
  const repo = path.resolve(HERE, '../..');
  const apiRoot = path.resolve(API);
  const required = [
    path.join(HERE, 'ui.schema.json'),
    path.join(HERE, 'typecheck.mjs'),
    path.join(repo, 'gradle/ui-authoring-contract.gradle'),
    path.join(repo, 'src/test/java/combatant/client/render/engine/renderer/ui/runtime/script'),
    path.join(apiRoot, 'ui.contract.json'),
    path.join(apiRoot, 'ui.d.ts'),
    path.join(apiRoot, 'mounted.js'),
    path.join(apiRoot, 'materials.js'),
  ];
  for (const file of required) assert.ok(fs.existsSync(file), `missing API boundary artifact: ${file}`);
  const contract = JSON.parse(fs.readFileSync(path.join(apiRoot, 'ui.contract.json'), 'utf8'));
  assert.ok(Array.isArray(contract.nodeTypes) && contract.nodeTypes.length > 0);
  assert.ok(Array.isArray(contract.styleKeys) && contract.styleKeys.length > 0);
  for (const name of ['ui.d.ts', 'mounted.js', 'materials.js']) {
    const text = fs.readFileSync(path.join(apiRoot, name), 'utf8');
    assert.ok(text.includes('Generated from tools/ui-script-compiler/ui.schema.json'), name);
  }
  const files = [];
  const walk = dir => {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const file = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(file);
      else if (entry.name.endsWith('.js') || entry.name.endsWith('.d.ts')) files.push(file);
    }
  };
  walk(apiRoot);
  assert.ok(files.length > 150, 'expected the complete API resource tree');
  const referenced = new Set();
  const checkSpecifier = (file, specifier) => {
    assert.equal(typeof specifier, 'string', file);
    assert.ok(specifier.startsWith('.'), `${file} must use a relative API import, got ${specifier}`);
    assert.ok(!specifier.includes('\\'), `${file} must use portable module separators`);
    let target = path.resolve(path.dirname(file), specifier);
    assert.ok(target.startsWith(apiRoot + path.sep), `${file} escapes the API resource root: ${specifier}`);
    if (!fs.existsSync(target)) {
      const resolved = [target + '.js', target + '.d.ts', target + '.ts', target + '.tsx',
        path.join(target, 'index.js'), path.join(target, 'index.d.ts')].find(candidate => fs.existsSync(candidate));
      if (resolved) target = resolved;
    }
    assert.ok(fs.existsSync(target), `${file} imports a missing resource: ${specifier}`);
    referenced.add(target);
  };
  const visit = (file, node, source) => {
    if (ts.isImportDeclaration(node) || ts.isExportDeclaration(node)) {
      if (node.moduleSpecifier) checkSpecifier(file, node.moduleSpecifier.text);
    } else if (ts.isCallExpression(node) && node.expression.kind === ts.SyntaxKind.ImportKeyword) {
      assert.fail(`${file} contains dynamic import syntax`);
    } else if (ts.isImportEqualsDeclaration(node) || ts.isImportTypeNode(node)) {
      assert.fail(`${file} contains a non-ESM import boundary`);
    }
    ts.forEachChild(node, child => visit(file, child, source));
  };
  for (const file of files) visit(file, parse(file), file);
  // Relative references resolve inside the resource tree; generated top-level modules
  // keep a matching declaration next to their implementation.
  for (const name of fs.readdirSync(apiRoot).filter(name => name.endsWith('.js'))) {
    assert.ok(fs.existsSync(path.join(apiRoot, name.replace(/\.js$/, '.d.ts'))), `missing declaration for ${name}`);
    assert.ok(referenced.size > 0, 'expected relative API references');
  }
});
