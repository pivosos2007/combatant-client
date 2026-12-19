/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '..', '..');
const COMPILER = path.join(ROOT, 'src/main/resources/assets/combatant/script-compiler/typescript-5.8.3.js.gz');
const MINIMAL_LIB = path.join(HERE, 'typecheck-lib.d.ts');
const API_ROOT = path.join(ROOT, 'src/main/resources/assets/combatant/ui/api');

let cached;
export function loadTypeScript() {
  if (cached) return cached;
  const bundle = zlib.gunzipSync(fs.readFileSync(COMPILER)).toString('utf8');
  // Mirror the runtime compiler sandbox; the semantic checker never receives module/process authority.
  const ts = new Function(
    'const module = undefined, exports = undefined, require = undefined, process = undefined;\n'
    + bundle + '\nreturn ts;'
  )();
  if (ts.version !== '5.8.3') throw new Error('Unsupported TypeScript compiler: ' + ts.version);
  cached = ts;
  return ts;
}

function walk(dir, predicate, result = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) walk(full, predicate, result);
    else if (predicate(full)) result.push(full);
  }
  return result;
}

export function defaultRoots() {
  const fixtures = fs.readdirSync(HERE)
    .filter(name => name.endsWith('.types.ts') || name.endsWith('.types.tsx'))
    .sort()
    .map(name => path.join(HERE, name));
  const declarations = walk(API_ROOT, file => file.endsWith('.d.ts')).sort();
  return [...fixtures, ...declarations];
}

function createHost(ts, libFile, useLibFile) {
  const caseSensitive = process.platform !== 'win32';
  const canonical = fileName => caseSensitive ? fileName : fileName.toLowerCase();
  const sources = new Map();
  const host = {
    getSourceFile(fileName, languageVersion) {
      if (sources.has(fileName)) return sources.get(fileName);
      if (!fs.existsSync(fileName) || !fs.statSync(fileName).isFile()) return undefined;
      const text = fs.readFileSync(fileName, 'utf8');
      const source = ts.createSourceFile(fileName, text, languageVersion, true);
      sources.set(fileName, source);
      return source;
    },
    writeFile() {},
    getDefaultLibFileName: () => libFile,
    getDefaultLibLocation: () => path.dirname(libFile),
    useCaseSensitiveFileNames: () => caseSensitive,
    getCanonicalFileName: canonical,
    getCurrentDirectory: () => ROOT,
    getNewLine: () => '\n',
    fileExists: fileName => fs.existsSync(fileName) && fs.statSync(fileName).isFile(),
    readFile: fileName => fs.existsSync(fileName) ? fs.readFileSync(fileName, 'utf8') : undefined,
    directoryExists: dir => fs.existsSync(dir) && fs.statSync(dir).isDirectory(),
    getDirectories: dir => fs.existsSync(dir)
      ? fs.readdirSync(dir, { withFileTypes: true }).filter(entry => entry.isDirectory()).map(entry => entry.name)
      : [],
    realpath: fileName => fs.realpathSync(fileName),
  };
  if (useLibFile) host.getSourceFile(libFile, ts.ScriptTarget.Latest);
  return host;
}

export function formatDiagnostic(ts, diagnostic) {
  const message = ts.flattenDiagnosticMessageText(diagnostic.messageText, '\n');
  if (!diagnostic.file || diagnostic.start === undefined) return `TS${diagnostic.code}: ${message}`;
  const pos = diagnostic.file.getLineAndCharacterOfPosition(diagnostic.start);
  const id = path.relative(ROOT, diagnostic.file.fileName).replaceAll('\\', '/');
  return `${id}:${pos.line + 1}:${pos.character + 1} TS${diagnostic.code}: ${message}`;
}

export function typecheck(options = {}) {
  const ts = loadTypeScript();
  const libDir = options.libDir ?? null;
  const libFile = libDir
    ? path.join(libDir, ts.getDefaultLibFileName({
        target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ESNext,
        moduleResolution: ts.ModuleResolutionKind.Bundler, strict: true,
      }))
    : MINIMAL_LIB;
  if (!fs.existsSync(libFile)) throw new Error(`Missing TypeScript standard library: ${libFile}`);
  const roots = (options.files ?? defaultRoots()).map(file => path.resolve(file));
  if (!roots.length) throw new Error('No TypeScript roots to check');
  const compilerOptions = {
    target: ts.ScriptTarget.ES2022,
    module: ts.ModuleKind.ESNext,
    moduleResolution: ts.ModuleResolutionKind.Bundler,
    strict: true,
    noEmit: true,
    noLib: !libDir,
    types: [],
    jsx: ts.JsxEmit.React,
    jsxFactory: 'ui.h',
    jsxFragmentFactory: 'ui.Fragment',
    newLine: ts.NewLineKind.LineFeed,
    skipLibCheck: false,
  };
  const host = createHost(ts, libFile, !libDir);
  const programRoots = libDir ? roots : [libFile, ...roots];
  const program = ts.createProgram(programRoots, compilerOptions, host);
  const diagnostics = ts.getPreEmitDiagnostics(program);
  return {
    compiler: ts.version,
    lib: libDir ? `standard library (${libDir})` : 'bundled minimal global surface',
    roots: roots.map(file => path.relative(ROOT, file).replaceAll('\\', '/')),
    diagnostics: diagnostics.map(diagnostic => formatDiagnostic(ts, diagnostic)),
  };
}

function parseArguments(argv) {
  const options = { files: [] };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--lib-dir') {
      if (i + 1 >= argv.length) throw new Error('--lib-dir requires a directory');
      options.libDir = path.resolve(argv[++i]);
    } else if (arg === '--help' || arg === '-h') {
      options.help = true;
    } else if (arg.startsWith('-')) {
      throw new Error(`Unknown option: ${arg}`);
    } else {
      options.files.push(arg);
    }
  }
  if (options.files.length) {
    const explicit = options.files.map(file => path.resolve(file));
    options.files = explicit;
  }
  return options;
}

function main() {
  let options;
  try {
    options = parseArguments(process.argv.slice(2));
  } catch (error) {
    console.error(`UI semantic typecheck: ${error.message}`);
    return 2;
  }
  if (options.help) {
    console.log('Usage: node tools/ui-script-compiler/typecheck.mjs [--lib-dir <typescript/lib>] [files...]');
    return 0;
  }
  try {
    const result = options.files.length
      ? typecheck({ files: [...options.files], libDir: options.libDir })
      : typecheck({ libDir: options.libDir });
    for (const line of result.diagnostics) console.error(line);
    if (result.diagnostics.length) {
      console.error(`UI semantic typecheck: ${result.diagnostics.length} diagnostic(s) in ${result.roots.length} root(s) (TypeScript ${result.compiler}, ${result.lib})`);
      return 1;
    }
    console.log(`UI semantic typecheck: ${result.roots.length} root(s), 0 diagnostics (TypeScript ${result.compiler}, ${result.lib})`);
    return 0;
  } catch (error) {
    console.error(`UI semantic typecheck failed: ${error.message}`);
    return 1;
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  process.exitCode = main();
}
