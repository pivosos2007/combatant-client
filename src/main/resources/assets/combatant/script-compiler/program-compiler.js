/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
// UI script compiler.
const OP = {
  PUSH_NULL: 0, PUSH_UNDEFINED: 1, PUSH_TRUE: 2, PUSH_FALSE: 3, PUSH_NUM: 4, PUSH_STR: 5,
  LOAD_LOCAL: 6, STORE_LOCAL: 7, POP: 8, DUP: 9, SWAP: 10, NEW_OBJECT: 11, NEW_ARRAY: 12,
  OBJECT_SET: 13, OBJECT_SET_INDEX: 14, OBJECT_EXTEND: 15, ARRAY_PUSH: 16, ARRAY_EXTEND: 17,
  GET_PROP: 18, GET_INDEX: 19, SET_PROP: 20, SET_INDEX: 21, UNARY: 22, BINARY: 23,
  JUMP: 24, JUMP_IF_FALSE: 25, JUMP_IF_TRUE: 26, JUMP_IF_NULLISH: 27, JUMP_IF_NON_NULLISH: 28,
  JUMP_IF_UNDEFINED: 29, CALL: 30, CALL_METHOD: 31, RETURN: 32, MAKE_CLOSURE: 33, IMPORT: 34,
  EXPORT: 35, EXPORT_DEFAULT: 36, REST_OBJECT: 37, REST_ARRAY: 38, THROW: 39, GET_GLOBAL: 40,
  DELETE_PROP: 41, REST_ARGS: 42, CALL_SPREAD: 43, CALL_METHOD_SPREAD: 44,
  TRY_BEGIN: 45, TRY_END: 46,
};
const UOP = { NOT: 0, NEG: 1, PLUS: 2, BITNOT: 3, TYPEOF: 4 };
const BOP = {
  ADD: 0, SUB: 1, MUL: 2, DIV: 3, MOD: 4, LT: 5, LTE: 6, GT: 7, GTE: 8, LOOSE_EQ: 9, LOOSE_NE: 10,
  STRICT_EQ: 11, STRICT_NE: 12, BIT_AND: 13, BIT_OR: 14, BIT_XOR: 15, SHL: 16, SHR: 17, USHR: 18,
};

class CompileError extends Error {
  constructor(moduleId, source, node, message) {
    let suffix = '';
    if (source && node && typeof node.getStart === 'function') {
      const start = node.getStart(source);
      const pos = source.getLineAndCharacterOfPosition(start);
      suffix = ':' + (pos.line + 1) + ':' + (pos.character + 1);
    }
    super(moduleId + suffix + ': ' + message);
    this.moduleId = moduleId;
  }
}

function compile(requestJson) {
  try {
    const request = JSON.parse(requestJson);
    if (!request || typeof request.entry !== 'string' || !request.modules || typeof request.modules !== 'object') {
      return JSON.stringify({ error: 'Invalid compiler request' });
    }
    return JSON.stringify(new ProgramCompiler(request.entry, request.modules, request.contract).compile());
  } catch (error) {
    if (error instanceof CompileError) return JSON.stringify({ error: error.message });
    return JSON.stringify({ error: 'Compiler failure: ' + (error && error.message ? error.message : String(error)) });
  }
}

class ProgramCompiler {
  constructor(entry, modules, contract) {
    this.entry = entry;
    this.sources = modules;
    this.contract = contract || null;
    this.strings = [];
    this.stringIndex = new Map();
    this.numbers = [];
    this.numberIndex = new Map();
    this.functions = [];
    this.modulesOut = {};
    this.parsed = new Map();
  }

  compile() {
    this.compileModule(this.entry, []);
    const result = {
      format: 'combatant-ui-program-v1',
      entry: this.entry,
      strings: this.strings,
      numbers: this.numbers,
      functions: this.functions,
      modules: this.modulesOut,
    };
    try {
      const auto = new AutoProgramCompiler(this, this.entry, this.parseModule(this.entry), this.contract).compile();
      if (auto) result.autoProgram = shareExpressions(auto);
    } catch (ignored) {
    }
    return result;
  }

  str(value) {
    let index = this.stringIndex.get(value);
    if (index === undefined) {
      index = this.strings.length;
      if (index >= 65536) throw new Error('Program string pool limit exceeded');
      this.strings.push(value);
      this.stringIndex.set(value, index);
    }
    return index;
  }

  num(value) {
    if (!Number.isFinite(value)) throw new Error('Non-finite program number constant');
    let index = this.numberIndex.get(value);
    if (index === undefined) {
      index = this.numbers.length;
      if (index >= 65536) throw new Error('Program number pool limit exceeded');
      this.numbers.push(value);
      this.numberIndex.set(value, index);
    }
    return index;
  }

  addFunction(name, params, slots, code) {
    if (this.functions.length >= 4096) throw new Error('Program function limit exceeded');
    const index = this.functions.length;
    this.functions.push({ name, params, slots, code });
    return index;
  }

  externalFor(specifier) {
    const name = specifier.replace(/\\/g, '/');
    if (/(?:^|\/)api\/animate\.js$/.test(name)) return 'animate';
    if (/(?:^|\/)api\/theme-effects\.js$/.test(name)) return 'themeEffects';
    if (/(?:^|\/)api\/paint\.js$/.test(name)) return 'paint';
    return null;
  }

  resolveModule(specifier, moduleId, source, node) {
    const external = this.externalFor(specifier);
    if (external) return { external };
    if (!specifier.startsWith('.')) {
      throw new CompileError(moduleId, source, node, `Unsupported import '${specifier}' in compiled UI program`);
    }
    const colon = moduleId.indexOf(':');
    const namespace = colon >= 0 ? moduleId.slice(0, colon) : '';
    const pathPart = colon >= 0 ? moduleId.slice(colon + 1) : moduleId;
    const dir = pathPart.includes('/') ? pathPart.slice(0, pathPart.lastIndexOf('/')) : '';
    const normalized = [];
    for (const segment of (dir ? dir.split('/') : []).concat(specifier.split('/'))) {
      if (!segment || segment === '.') continue;
      if (segment === '..') {
        if (normalized.length) normalized.pop();
      } else normalized.push(segment);
    }
    const joined = normalized.join('/');
    const attempts = [joined];
    if (joined.endsWith('.js')) {
      attempts.push(joined.slice(0, -3) + '.ts', joined.slice(0, -3) + '.tsx', joined.slice(0, -3) + '.jsx');
    } else if (joined.endsWith('.jsx')) {
      attempts.push(joined.slice(0, -4) + '.tsx');
    } else if (joined.endsWith('.mjs')) {
      attempts.push(joined.slice(0, -4) + '.ts');
    } else {
      attempts.push(joined + '.js', joined + '.ts', joined + '.tsx', joined + '.jsx');
    }
    for (const attempt of attempts) {
      const id = namespace ? namespace + ':' + attempt : attempt;
      if (Object.prototype.hasOwnProperty.call(this.sources, id)) return { id };
    }
    throw new CompileError(moduleId, source, node, `Cannot resolve imported module '${specifier}' (${joined})`);
  }

  parseModule(id) {
    const cached = this.parsed.get(id);
    if (cached) return cached;
    const sourceText = this.sources[id];
    if (typeof sourceText !== 'string') throw new CompileError(id, null, null, 'Missing module source');
    let text = sourceText;
    let scriptKind = ts.ScriptKind.JS;
    if (id.endsWith('.tsx')) { scriptKind = ts.ScriptKind.TSX; text = this.transpileTypeScript(id, text); }
    else if (id.endsWith('.ts')) { scriptKind = ts.ScriptKind.TS; text = this.transpileTypeScript(id, text); }
    else if (id.endsWith('.jsx')) { scriptKind = ts.ScriptKind.JSX; text = this.transpileTypeScript(id, text); }
    const source = ts.createSourceFile(id, text, ts.ScriptTarget.ES2022, true, scriptKind);
    const parsed = { id, source, text };
    this.parsed.set(id, parsed);
    return parsed;
  }

  transpileTypeScript(id, text) {
    const result = ts.transpileModule(text, {
      fileName: id.slice(id.indexOf(':') + 1),
      compilerOptions: {
        target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.ESNext,
        jsx: ts.JsxEmit.React, jsxFactory: 'ui.h', jsxFragmentFactory: 'ui.Fragment',
        newLine: ts.NewLineKind.LineFeed,
      },
      reportDiagnostics: true,
    });
    const errors = (result.diagnostics || []).filter(d => d.category === ts.DiagnosticCategory.Error);
    if (errors.length) {
      const message = ts.flattenDiagnosticMessageText(errors[0].messageText, ' ');
      throw new CompileError(id, null, null, 'TypeScript transpile failed: TS' + errors[0].code + ': ' + message);
    }
    return result.outputText;
  }

  compileModule(id, stack) {
    if (Object.prototype.hasOwnProperty.call(this.modulesOut, id)) return id;
    if (stack.includes(id)) throw new CompileError(id, null, null, 'Cyclic module compilation is not supported');
    const parsed = this.parseModule(id);
    const { source } = parsed;
    const fc = new FunctionCompiler(this, id, parsed, null, 'module:' + id);
    stack.push(id);
    fc.hoistStatements(source.statements);
    fc.emitHoistedFunctions(source.statements);
    for (const statement of source.statements) {
      if (ts.isImportDeclaration(statement)) { fc.compileImport(statement, stack); continue; }
      if (ts.isExportDeclaration(statement)) { fc.compileExportDeclaration(statement, stack); continue; }
      if (ts.isExportAssignment(statement)) {
        if (statement.isExportEquals) fc.error(statement, 'CommonJS export= is not supported');
        fc.compileExpression(statement.expression);
        fc.emit(OP.EXPORT_DEFAULT);
        continue;
      }
      const hasExport = statement.modifiers && statement.modifiers.some(m => m.kind === ts.SyntaxKind.ExportKeyword);
      const hasDefault = statement.modifiers && statement.modifiers.some(m => m.kind === ts.SyntaxKind.DefaultKeyword);
      if (hasDefault) {
        if (ts.isFunctionDeclaration(statement)) {
          if (statement.name) {
            fc.emitFunctionDeclaration(statement);
            fc.loadIdentifier(statement.name.text);
          } else {
            fc.emit(OP.MAKE_CLOSURE, fc.compileNestedFunction(statement, 'default'));
          }
          fc.emit(OP.EXPORT_DEFAULT);
          continue;
        }
        if (ts.isClassDeclaration(statement)) {
          if (statement.name) {
            fc.emitClassDeclaration(statement, false);
            fc.loadIdentifier(statement.name.text);
          } else {
            fc.emitClassValue(statement, 'default');
          }
          fc.emit(OP.EXPORT_DEFAULT);
          continue;
        }
        fc.error(statement, 'Unsupported default export declaration');
      }
      if (ts.isFunctionDeclaration(statement)) {
        if (!statement.name) fc.error(statement, 'Exported function requires a name');
        if (hasExport) {
          fc.loadIdentifier(statement.name.text);
          fc.emit(OP.EXPORT, fc.compiler.str(statement.name.text));
        }
        continue;
      }
      if (ts.isClassDeclaration(statement)) {
        fc.emitClassDeclaration(statement, hasExport);
        continue;
      }
      if (ts.isVariableStatement(statement)) {
        fc.emitVariableStatement(statement);
        if (hasExport) {
          for (const declaration of statement.declarationList.declarations) {
            for (const name of patternNames(declaration.name)) {
              fc.loadIdentifier(name);
              fc.emit(OP.EXPORT, fc.compiler.str(name));
            }
          }
        }
        continue;
      }
      if (hasExport) fc.error(statement, 'Unsupported exported declaration in compiled UI program');
      fc.compileStatement(statement);
    }
    fc.emit(OP.PUSH_UNDEFINED);
    fc.emit(OP.RETURN);
    const index = fc.finish(0);
    stack.pop();
    this.modulesOut[id] = index;
    return id;
  }
}

const AUTO_NODE_FACTORIES = new Map([
  ['root', 'root'], ['panel', 'panel'], ['row', 'row'], ['column', 'column'], ['stack', 'stack'],
  ['vector', 'vector'], ['text', 'text'], ['image', 'image'], ['svg', 'svg'], ['shape', 'shape'],
  ['connector', 'connector'], ['path', 'path'], ['item', 'item'], ['button', 'button'],
  ['scroll', 'scroll'], ['spacer', 'spacer'], ['input', 'input'], ['inputText', 'input_text'],
  ['checkbox', 'checkbox'], ['slider', 'slider'], ['divider', 'divider'], ['canvas', 'canvas']
]);
const AUTO_UI_NAMESPACES = new Set(['color', 'corner', 'edge']);
const AUTO_UI_WRAPPED_HELPERS = new Set([
  'clippedText', 'radialGlow', 'roundedGlow', 'roundedShadow', 'roundedSoftShadow',
  'roundedGradient', 'roundedGradientQuad', 'roundedStrokeGradient', 'roundedRect',
  'rounded', 'chamfered', 'box', 'rect', 'circle', 'point', 'bar', 'squircle',
  'line', 'polyline', 'spline', 'area', 'plot'
]);
const AUTO_MATH_METHODS = new Set([
  'max', 'min', 'floor', 'ceil', 'round', 'abs', 'sqrt', 'pow', 'sin', 'cos', 'tan', 'trunc', 'sign'
]);

// Helper inlining shares expressions by identity. Plain JSON would expand that DAG into a tree.
function shareExpressions(program) {
  const visited = new WeakSet(), shared = new WeakSet(), indices = new WeakMap();
  const expressions = [];
  function visit(value) {
    if (!value || typeof value !== 'object') return;
    if (visited.has(value)) {
      if (typeof value.$ === 'string') shared.add(value);
      return;
    }
    visited.add(value);
    for (const child of Object.values(value)) visit(child);
  }
  function encode(value) {
    if (!value || typeof value !== 'object') return value;
    if (indices.has(value)) return { $: 'ref', id: indices.get(value) };
    const result = Array.isArray(value) ? [] : Object.create(null);
    for (const key of Object.keys(value)) result[key] = encode(value[key]);
    if (!shared.has(value)) return result;
    const id = expressions.length;
    indices.set(value, id);
    expressions.push(result);
    return { $: 'ref', id };
  }
  visit(program);
  const result = encode(program);
  if (expressions.length) result.expressions = expressions;
  return result;
}

class AutoScope {
  constructor(parent) {
    this.parent = parent || null;
    this.bindings = new Map();
  }
  set(name, binding) {
    this.bindings.set(name, binding);
    return binding;
  }
  lookup(name) {
    for (let scope = this; scope; scope = scope.parent) {
      const binding = scope.bindings.get(name);
      if (binding !== undefined) return binding;
    }
    return null;
  }
}

class AutoProgramCompiler {
  constructor(compiler, entry, parsed, contract) {
    this.compiler = compiler;
    this.entry = entry;
    this.parsed = parsed;
    this.modules = new Map();
    this.locals = 0;
    this.callStack = [];
    this.templateChecks = new Map();
    const cfg = contract || {};
    this.nodeTypes = new Set((cfg.nodeTypes || Array.from(AUTO_NODE_FACTORIES.values())).map(type => String(type)));
    this.promoted = new Map(Object.entries(cfg.promotedStyles || {}));
    this.eventAliases = new Map(Object.entries(cfg.eventAliases || {}));
    this.styleAliases = new Map(Object.entries(cfg.styleAliases || {}));
    this.reserved = new Set(cfg.structuralNodeKeys || [
      'type', 'key', 'class', 'className', 'style', 'props', 'events', 'meta', 'children'
    ]);
  }

  compile() {
    const entryInfo = this.module(this.entry);
    if (entryInfo.explicitProgram) return null;
    let renderName = entryInfo.exports.has('render') ? 'render'
      : entryInfo.exports.has('buildTemplate') ? 'buildTemplate' : null;
    if (!renderName) return null;
    const renderBinding = this.resolveExport(entryInfo, entryInfo.exports.get(renderName));
    if (!renderBinding || renderBinding.kind !== 'function') return null;
    const ctxBinding = { kind: 'path', path: [] };
    const templates = this.invokeFunction(renderBinding, [ctxBinding], 'template', true);
    if (!templates || !templates.length) return null;
    return { format: 'combatant-ui-retained-v1', locals: this.locals, root: templates };
  }

  fail(message) {
    throw new Error(message);
  }

  module(id) {
    const cached = this.modules.get(id);
    if (cached) return cached;
    const parsed = id === this.entry ? this.parsed : this.compiler.parseModule(id);
    const info = {
      id, parsed, source: parsed.source, scope: new AutoScope(null), exports: new Map(),
      explicitProgram: false, importCache: new Map(), starExports: []
    };
    this.modules.set(id, info);
    const scope = info.scope;
    scope.set('ui', { kind: 'uiNamespace' });
    const statements = parsed.source.statements;
    const exportStatements = [];
    for (const statement of statements) {
      if (ts.isImportDeclaration(statement)) {
        this.registerImports(info, statement, scope);
        continue;
      }
      if (ts.isFunctionDeclaration(statement) && statement.name) {
        const binding = { kind: 'function', node: statement, module: info, closure: scope };
        scope.set(statement.name.text, binding);
        if (this.hasModifier(statement, ts.SyntaxKind.ExportKeyword)) {
          if (this.hasModifier(statement, ts.SyntaxKind.DefaultKeyword)) {
            info.exports.set('default', binding);
            info.exports.set(statement.name.text, binding);
          } else {
            info.exports.set(statement.name.text, binding);
          }
        }
        continue;
      }
      if (ts.isClassDeclaration(statement) && statement.name) {
        const binding = { kind: 'class', node: statement, module: info, closure: scope };
        scope.set(statement.name.text, binding);
        if (this.hasModifier(statement, ts.SyntaxKind.ExportKeyword)) info.exports.set(statement.name.text, binding);
        continue;
      }
      if (ts.isVariableStatement(statement)) {
        const exported = this.hasModifier(statement, ts.SyntaxKind.ExportKeyword);
        for (const declaration of statement.declarationList.declarations) {
          const names = patternNames(declaration.name);
          for (const name of names) {
            const binding = ts.isIdentifier(declaration.name)
              ? { kind: 'lazy', declaration, module: info }
              : { kind: 'lazyPattern', declaration, name, module: info };
            scope.set(name, binding);
            if (exported) info.exports.set(name, binding);
          }
        }
        continue;
      }
      if (ts.isExportDeclaration(statement) || ts.isExportAssignment(statement)) {
        exportStatements.push(statement);
      }
    }
    for (const statement of exportStatements) {
      if (ts.isExportAssignment(statement)) {
        info.exports.set('default', { kind: 'lazyExpression', node: statement.expression, module: info });
        continue;
      }
      const clause = statement.exportClause;
      if (statement.moduleSpecifier) {
        const specifier = statement.moduleSpecifier.text;
        if (clause && ts.isNamedExports(clause)) {
          for (const element of clause.elements) {
            const imported = (element.propertyName || element.name).text;
            const exported = element.name.text;
            info.exports.set(exported, this.makeImportBinding(info, statement, specifier, imported));
          }
        } else if (clause && ts.isNamespaceExport(clause)) {
          info.exports.set(clause.name.text, { kind: 'namespace', owner: info, specifier, node: statement });
        } else {
          info.starExports.push({ owner: info, specifier, node: statement });
        }
        continue;
      }
      if (clause && ts.isNamedExports(clause)) {
        for (const element of clause.elements) {
          const localName = (element.propertyName || element.name).text;
          const exported = element.name.text;
          const local = scope.lookup(localName);
          if (local) info.exports.set(exported, local);
        }
      }
    }
    info.explicitProgram = info.exports.has('program');
    return info;
  }

  hasModifier(node, kind) {
    return !!node.modifiers && node.modifiers.some(modifier => modifier.kind === kind);
  }

  specialModule(specifier) {
    const name = String(specifier || '').replace(/\\/g, '/');
    if (/(?:^|\/)api\/ui\.js$/.test(name)) return 'ui';
    if (/(?:^|\/)api\/theme-effects\.js$/.test(name)) return 'theme-effects';
    if (/(?:^|\/)api\/paint\.js$/.test(name)) return 'paint';
    if (/(?:^|\/)api\/animate\.js$/.test(name)) return 'animate';
    return null;
  }

  registerImports(info, statement, scope) {
    const clause = statement.importClause;
    if (!clause) return;
    const specifier = statement.moduleSpecifier.text;
    if (clause.name) scope.set(clause.name.text, this.makeImportBinding(info, statement, specifier, 'default'));
    const bindings = clause.namedBindings;
    if (!bindings) return;
    if (ts.isNamespaceImport(bindings)) {
      const special = this.specialModule(specifier);
      scope.set(bindings.name.text, { kind: 'namespace', owner: info, specifier, special, node: statement });
      return;
    }
    if (ts.isNamedImports(bindings)) {
      for (const element of bindings.elements) {
        const imported = (element.propertyName || element.name).text;
        scope.set(element.name.text, this.makeImportBinding(info, statement, specifier, imported));
      }
    }
  }

  makeImportBinding(owner, node, specifier, imported) {
    const special = this.specialModule(specifier);
    if (special === 'ui') {
      if (imported === 'ui') return { kind: 'uiNamespace' };
      return { kind: 'unsupported', module: owner, node };
    }
    if (special === 'theme-effects') {
      if (imported === 'withOpacity' || imported === 'mixColor' || imported === 'themeEffects') {
        return { kind: 'builtin', path: [imported] };
      }
      return { kind: 'unsupported', module: owner, node };
    }
    if ((special === 'paint' && (imported === 'paint' || imported === 'color'))
        || (special === 'animate' && imported === 'animate')) {
      return { kind: 'builtinNamespace', path: [imported === 'color' ? 'paintColor' : imported] };
    }
    if (special) return { kind: 'unsupported', module: owner, node, external: special, name: imported };
    return { kind: 'imported', owner, node, specifier, importedName: imported };
  }

  resolveImportTarget(owner, specifier, node) {
    const cached = owner.importCache.get(specifier);
    if (cached !== undefined) return cached;
    let target = null;
    try {
      const resolved = this.compiler.resolveModule(specifier, owner.id, owner.parsed.text, node);
      if (resolved && resolved.id) target = resolved.id;
    } catch (ignored) {
      target = null;
    }
    owner.importCache.set(specifier, target);
    return target;
  }

  resolveExport(info, binding) {
    if (!binding) return null;
    if (binding.kind === 'starExport') {
      return null;
    }
    return this.deref(binding);
  }

  moduleExport(info, name) {
    const direct = info.exports.get(name);
    if (direct) return this.deref(direct);
    for (const star of info.starExports) {
      const targetId = this.resolveImportTarget(star.owner, star.specifier, star.node);
      if (!targetId) continue;
      const targetInfo = this.module(targetId);
      const found = targetInfo.exports.get(name);
      if (found) return this.deref(found);
    }
    return null;
  }

  deref(binding) {
    let guard = 0;
    while (binding && guard++ < 128) {
      if (binding.kind === 'imported') {
        if (binding.resolved === undefined) {
          if (binding.resolving) this.fail('Cyclic import binding');
          binding.resolving = true;
          try {
            const targetId = this.resolveImportTarget(binding.owner, binding.specifier, binding.node);
            binding.resolved = targetId ? this.moduleExport(this.module(targetId), binding.importedName) : null;
          } finally {
            binding.resolving = false;
          }
        }
        if (!binding.resolved) return null;
        binding = binding.resolved;
        continue;
      }
      if (binding.kind === 'lazy' || binding.kind === 'lazyPattern' || binding.kind === 'lazyExpression') {
        if (binding.resolved !== undefined) {
          if (!binding.resolved) return null;
          binding = binding.resolved;
          continue;
        }
        if (binding.resolving) this.fail('Cyclic module constant');
        binding.resolving = true;
        try {
          if (binding.kind === 'lazy') {
            binding.resolved = this.compileInitializerBinding(
              binding.declaration.initializer, binding.module.scope, binding.module, true, null);
          } else if (binding.kind === 'lazyExpression') {
            binding.resolved = this.compileInitializerBinding(
              binding.node, binding.module.scope, binding.module, true, null);
          } else {
            binding.resolved = this.resolveLazyPattern(binding);
          }
        } finally {
          binding.resolving = false;
        }
        if (!binding.resolved) return null;
        binding = binding.resolved;
        continue;
      }
      return binding;
    }
    this.fail('Binding resolution depth exceeded');
  }

  resolveLazyPattern(binding) {
    const declaration = binding.declaration;
    const basePath = this.pathOf(declaration.initializer, binding.module.scope);
    let map;
    if (basePath) {
      map = this.patternValuesFromPath(declaration.name, basePath);
    } else {
      const base = this.compileValue(declaration.initializer, binding.module.scope, binding.module);
      map = this.patternValuesFromExpression(declaration.name, base);
    }
    const value = map.get(binding.name);
    if (value === undefined) return null;
    return { kind: 'value', value };
  }

  unwrap(node) {
    while (node && (ts.isParenthesizedExpression(node) || ts.isAsExpression(node)
        || ts.isNonNullExpression(node) || (ts.isSatisfiesExpression && ts.isSatisfiesExpression(node)))) {
      node = node.expression;
    }
    return node;
  }

  uiMember(name) {
    if (AUTO_UI_NAMESPACES.has(name)) return { kind: 'builtinNamespace', path: [name] };
    if (['color', 'corner', 'edge'].includes(name)) return { kind: 'builtinNamespace', path: [name] };
    return { kind: 'builtin', path: [name] };
  }

  resolveEntity(node, scope) {
    node = this.unwrap(node);
    if (!node) return null;
    if (ts.isIdentifier(node)) {
      const binding = scope.lookup(node.text);
      if (!binding) return null;
      return this.deref(binding);
    }
    if (ts.isPropertyAccessExpression(node)) {
      const base = this.resolveEntity(node.expression, scope);
      if (!base) return null;
      const name = node.name.text;
      if (base.kind === 'uiNamespace') return this.uiMember(name);
      if (base.kind === 'builtinNamespace') return { kind: 'builtin', path: base.path.concat([name]) };
      if (base.kind === 'namespace') {
        const special = base.special || this.specialModule(base.specifier);
        if (special === 'ui' || special === 'theme-effects') {
          const binding = this.makeImportBinding(base.owner, base.node, base.specifier, name);
          return this.deref(binding);
        }
        const targetId = this.resolveImportTarget(base.owner, base.specifier, base.node);
        if (!targetId) return null;
        return this.moduleExport(this.module(targetId), name);
      }
      return null;
    }
    return null;
  }

  pathOf(node, scope) {
    node = this.unwrap(node);
    if (!node) return null;
    if (ts.isBinaryExpression(node)
        && (node.operatorToken.kind === ts.SyntaxKind.BarBarToken
            || node.operatorToken.kind === ts.SyntaxKind.QuestionQuestionToken)) {
      const right = this.unwrap(node.right);
      if (ts.isObjectLiteralExpression(right) && right.properties.length === 0) {
        const leftPath = this.pathOf(node.left, scope);
        if (leftPath) return leftPath;
      }
      return null;
    }
    if (ts.isIdentifier(node)) {
      const raw = scope.lookup(node.text);
      if (!raw) return null;
      let binding;
      try { binding = this.deref(raw); } catch (ignored) { return null; }
      return binding && binding.kind === 'path' ? binding.path.slice() : null;
    }
    if (ts.isPropertyAccessExpression(node) && !node.questionDotToken) {
      const object = this.resolveCompileTimeObject(node.expression, scope);
      if (object) {
        const field = object.fields.get(node.name.text);
        if (field) {
          const resolved = this.deref(field);
          if (resolved && resolved.kind === 'path') return resolved.path.slice();
        }
      }
      const base = this.pathOf(node.expression, scope);
      if (base) return base.concat([node.name.text]);
      return null;
    }
    if (ts.isElementAccessExpression(node) && !node.questionDotToken) {
      const base = this.pathOf(node.expression, scope);
      if (!base) return null;
      const key = node.argumentExpression;
      if (ts.isStringLiteral(key) || ts.isNumericLiteral(key)) return base.concat([key.text]);
      if (ts.isNoSubstitutionTemplateLiteral(key)) return base.concat([key.text]);
      if (ts.isPrefixUnaryExpression(key) && key.operator === ts.SyntaxKind.MinusToken
          && ts.isNumericLiteral(key.operand)) return base.concat(['-' + key.operand.text]);
    }
    return null;
  }

  compileInitializerBinding(initializer, scope, info, allowTemplate, name) {
    if (!initializer) return { kind: 'value', value: { $: 'missing' } };
    const node = this.unwrap(initializer);
    if (ts.isArrowFunction(node) || ts.isFunctionExpression(node)) {
      return { kind: 'function', node, module: info, closure: scope };
    }
    const entity = this.resolveEntity(node, scope);
    if (entity && entity.kind !== 'value' && entity.kind !== 'callArg') {
      if (['function', 'builtin', 'builtinNamespace', 'uiNamespace', 'namespace', 'path', 'templates', 'unsupported'].includes(entity.kind)) {
        if (entity.kind === 'unsupported') this.fail('Unsupported imported binding');
        return entity;
      }
    }
    if (entity && (entity.kind === 'value' || entity.kind === 'callArg')) {
      if (node.kind !== ts.SyntaxKind.CallExpression && node.kind !== ts.SyntaxKind.ConditionalExpression
          && node.kind !== ts.SyntaxKind.BinaryExpression && !ts.isObjectLiteralExpression(node)
          && !ts.isArrayLiteralExpression(node) && !ts.isTemplateExpression(node)) {
        return entity;
      }
    }
    if (allowTemplate && this.looksLikeTemplate(initializer, scope, info)) {
      return { kind: 'templates', items: this.compileTemplates(initializer, scope, info) };
    }
    return { kind: 'value', value: this.compileValue(initializer, scope, info) };
  }

  bindParameters(params, argBindings, scope, info) {
    for (let i = 0; i < (params || []).length; i++) {
      const param = params[i];
      if (param.dotDotDotToken) this.fail('Rest parameters are not lowered automatically');
      if (ts.isIdentifier(param.name)) {
        if (param.initializer) {
          scope.set(param.name.text, {
            kind: 'paramDefault', arg: argBindings[i] || null, defaultValue: param.initializer,
            defaultScope: scope, module: info, resolved: undefined
          });
        } else {
          scope.set(param.name.text, argBindings[i] || { kind: 'value', value: { $: 'missing' } });
        }
        continue;
      }
      const arg = argBindings[i] || { kind: 'value', value: { $: 'missing' } };
      if (param.initializer) this.fail('Destructured parameter defaults are not lowered automatically');
      const base = this.bindingValue(arg);
      this.bindPatternFromExpression(param.name, base, scope, info, false);
    }
  }

  invokeFunction(fnBinding, argBindings, mode, isEntry = false) {
    const fn = fnBinding.node;
    if (!fn || !fn.body) this.fail('Invalid inlined function');
    if (this.callStack.includes(fn)) this.fail('Recursive helper cannot be inlined');
    if (this.callStack.length > 96) this.fail('Inlined call depth exceeded');
    const info = fnBinding.module;
    const scope = new AutoScope(fnBinding.closure || info.scope);
    this.bindParameters(fn.parameters || [], argBindings, scope, info);
    this.callStack.push(fn);
    try {
      if (mode === 'template') {
        if (!ts.isBlock(fn.body)) {
          const node = this.unwrap(fn.body);
          if (ts.isArrowFunction(fn) && ts.isObjectLiteralExpression(node)) this.fail('Function returned object as template');
          return this.compileTemplates(fn.body, scope, info);
        }
        const ctx = { buffers: [] };
        const result = this.compileTemplateSequence(fn.body.statements, 0, scope, info, ctx);
        if (result === null) this.fail('Template function must return templates');
        return result;
      }
      if (!ts.isBlock(fn.body)) return this.compileValue(fn.body, scope, info);
      const result = this.compileValueStatements(fn.body.statements, 0, scope, info);
      if (result === null) this.fail('Value function must return an expression');
      return result;
    } finally {
      this.callStack.pop();
    }
  }

  classDescriptor(binding) {
    binding = this.deref(binding);
    if (!binding || binding.kind !== 'class') this.fail('Expected class binding');
    if (binding.descriptor) return binding.descriptor;
    const node = binding.node;
    const descriptor = {
      binding, node, module: binding.module, base: null, ownConstructor: null, constructor: null, methods: new Map()
    };
    binding.descriptor = descriptor;
    if (node.heritageClauses) {
      for (const clause of node.heritageClauses) {
        if (clause.token !== ts.SyntaxKind.ExtendsKeyword) continue;
        for (const type of clause.types) {
          const baseBinding = this.resolveEntity(type.expression, binding.module.scope);
          if (!baseBinding || baseBinding.kind !== 'class') this.fail('Unsupported class heritage');
          descriptor.base = this.classDescriptor(baseBinding);
        }
      }
    }
    if (descriptor.base) {
      for (const [name, method] of descriptor.base.methods) descriptor.methods.set(name, method);
      descriptor.constructor = descriptor.base.constructor;
    }
    for (const member of node.members) {
      if (ts.isConstructorDeclaration(member)) {
        descriptor.ownConstructor = { node: member, module: binding.module, owner: binding };
        descriptor.constructor = descriptor.ownConstructor;
        continue;
      }
      if (ts.isMethodDeclaration(member) && member.name
          && (ts.isIdentifier(member.name) || ts.isStringLiteral(member.name))) {
        descriptor.methods.set(member.name.text, { node: member, module: binding.module, owner: binding });
        continue;
      }
      if (ts.isPropertyDeclaration(member) && member.name && ts.isIdentifier(member.name) && !member.modifiers) {
        continue;
      }
      this.fail('Unsupported class member ' + ts.SyntaxKind[member.kind]);
    }
    return descriptor;
  }

  instantiateNew(node, scope, info) {
    if (!ts.isNewExpression(node)) this.fail('Expected new expression');
    const classBinding = this.resolveEntity(node.expression, scope);
    if (!classBinding || classBinding.kind !== 'class') this.fail('Unsupported constructor expression');
    const descriptor = this.classDescriptor(classBinding);
    const args = (node.arguments || []).map(argument => this.makeCallArg(argument, scope, info));
    return this.instantiateClass(descriptor, args);
  }

  instantiateClass(descriptor, argBindings) {
    const instance = {
      kind: 'object', fields: new Map(), methods: descriptor.methods,
      descriptor, module: descriptor.module
    };
    this.runConstructor(descriptor, instance, argBindings);
    return instance;
  }

  runConstructor(descriptor, instance, argBindings) {
    if (!descriptor.ownConstructor) {
      if (descriptor.base) this.runConstructor(descriptor.base, instance, argBindings || []);
      return;
    }
    const ctor = descriptor.ownConstructor;
    const info = ctor.module;
    const scope = new AutoScope(info.scope);
    scope.set('this', instance);
    this.bindParameters(ctor.node.parameters || [], argBindings || [], scope, info);
    const body = ctor.node.body;
    if (!body) return;
    if (this.callStack.length > 96) this.fail('Inlined constructor depth exceeded');
    this.callStack.push(ctor.node);
    try {
      for (const statement of body.statements) {
        if (ts.isEmptyStatement(statement)) continue;
        if (ts.isVariableStatement(statement)) {
          this.declareVariables(statement, scope, info, false, null);
          continue;
        }
        if (!ts.isExpressionStatement(statement)) this.fail('Unsupported constructor statement');
        const expression = this.unwrap(statement.expression);
        if (ts.isCallExpression(expression)) {
          const callee = this.unwrap(expression.expression);
          if (callee.kind === ts.SyntaxKind.SuperKeyword) {
            if (!descriptor.base) this.fail('super() without base class');
            const args = expression.arguments.map(argument => this.makeCallArg(argument, scope, info));
            this.runConstructor(descriptor.base, instance, args);
            continue;
          }
        }
        if (ts.isBinaryExpression(expression) && expression.operatorToken.kind === ts.SyntaxKind.EqualsToken) {
          this.assignCompileTimeTarget(expression.left, expression.right, scope, info);
          continue;
        }
        this.fail('Unsupported constructor expression');
      }
    } finally {
      this.callStack.pop();
    }
  }

  assignCompileTimeTarget(left, right, scope, info) {
    left = this.unwrap(left);
    if (!ts.isPropertyAccessExpression(left)) this.fail('Unsupported assignment target');
    const object = this.resolveCompileTimeObject(left.expression, scope);
    if (!object) this.fail('Unsupported assignment target');
    const key = left.name.text;
    const node = this.unwrap(right);
    let binding;
    if (ts.isObjectLiteralExpression(node)) {
      binding = this.compileObjectBinding(node, scope, info);
    } else {
      const path = this.pathOf(right, scope);
      if (path) binding = { kind: 'path', path };
      else binding = { kind: 'value', value: this.compileValue(right, scope, info) };
    }
    object.fields.set(key, binding);
  }

  compileObjectBinding(node, scope, info) {
    const object = { kind: 'object', fields: new Map(), methods: new Map(), module: info };
    for (const property of node.properties) {
      if (ts.isSpreadAssignment(property)) {
        const value = this.compileValue(property.expression, scope, info);
        const entries = this.entriesFromDescriptor(value);
        if (!entries) this.fail('Dynamic object spread in class state');
        for (const entry of entries) {
          object.fields.set(entry.key, { kind: 'value', value: entry.valueNode
            ? this.compileValue(entry.valueNode, scope, info) : entry.value });
        }
        continue;
      }
      let key;
      let valueNode;
      if (ts.isPropertyAssignment(property)) {
        if (!ts.isIdentifier(property.name) && !ts.isStringLiteral(property.name)
            && !ts.isNumericLiteral(property.name)) this.fail('Computed class state key');
        key = property.name.text;
        valueNode = property.initializer;
      } else if (ts.isShorthandPropertyAssignment(property)) {
        key = property.name.text;
        valueNode = property.name;
      } else {
        this.fail('Unsupported class state property');
      }
      const unwrapped = this.unwrap(valueNode);
      if (ts.isObjectLiteralExpression(unwrapped)) {
        object.fields.set(key, this.compileObjectBinding(unwrapped, scope, info));
      } else {
        const path = this.pathOf(valueNode, scope);
        if (path) object.fields.set(key, { kind: 'path', path });
        else object.fields.set(key, { kind: 'value', value: this.compileValue(valueNode, scope, info) });
      }
    }
    return object;
  }

  resolveCompileTimeObject(node, scope) {
    node = this.unwrap(node);
    if (!node) return null;
    if (node.kind === ts.SyntaxKind.ThisKeyword) {
      const binding = scope.lookup('this');
      if (!binding) return null;
      const resolved = this.deref(binding);
      return resolved && resolved.kind === 'object' ? resolved : null;
    }
    if (ts.isIdentifier(node)) {
      const binding = scope.lookup(node.text);
      if (!binding) return null;
      const resolved = this.deref(binding);
      return resolved && resolved.kind === 'object' ? resolved : null;
    }
    if (ts.isPropertyAccessExpression(node)) {
      const base = this.resolveCompileTimeObject(node.expression, scope);
      if (!base) return null;
      const field = base.fields.get(node.name.text);
      if (!field) return null;
      const resolved = this.deref(field);
      return resolved && resolved.kind === 'object' ? resolved : null;
    }
    return null;
  }

  resolveObjectMemberBinding(node, scope) {
    if (!ts.isPropertyAccessExpression(node)) return null;
    const base = this.resolveCompileTimeObject(node.expression, scope);
    if (!base) return null;
    return base.fields.get(node.name.text) || { kind: 'value', value: { $: 'missing' } };
  }

  invokeMethod(method, instance, argBindings, mode) {
    const fn = method.node;
    if (!fn || !fn.body) this.fail('Invalid class method');
    if (this.callStack.includes(fn)) this.fail('Recursive method cannot be inlined');
    if (this.callStack.length > 96) this.fail('Inlined call depth exceeded');
    const info = method.module;
    const scope = new AutoScope(info.scope);
    scope.set('this', instance);
    this.bindParameters(fn.parameters || [], argBindings || [], scope, info);
    this.callStack.push(fn);
    try {
      if (mode === 'template') {
        if (!ts.isBlock(fn.body)) return this.compileTemplates(fn.body, scope, info);
        const ctx = { buffers: [] };
        const result = this.compileTemplateSequence(fn.body.statements, 0, scope, info, ctx);
        if (result === null) this.fail('Template method must return templates');
        return result;
      }
      if (!ts.isBlock(fn.body)) return this.compileValue(fn.body, scope, info);
      const result = this.compileValueStatements(fn.body.statements, 0, scope, info);
      if (result === null) this.fail('Value method must return an expression');
      return result;
    } finally {
      this.callStack.pop();
    }
  }

  makeCallArg(node, scope, info) {
    if (ts.isSpreadElement(node)) this.fail('Spread call arguments are not lowered automatically');
    const path = this.pathOf(node, scope);
    if (path) return { kind: 'path', path };
    const unwrapped = this.unwrap(node);
    if (ts.isArrowFunction(unwrapped) || ts.isFunctionExpression(unwrapped)) {
      return { kind: 'function', node: unwrapped, module: info, closure: scope };
    }
    return {
      kind: 'callArg', node, scope, module: info, caller: this.callStack.slice(),
      valueReady: false, valueCache: undefined, templatesReady: false, templatesCache: undefined
    };
  }

  // Lazy arguments belong to the caller. A nested row(row(...)) is not recursion.
  compileCallArgument(binding, templates) {
    const current = this.callStack;
    this.callStack = binding.caller;
    try {
      return templates ? this.compileTemplates(binding.node, binding.scope, binding.module)
        : this.compileValue(binding.node, binding.scope, binding.module);
    } finally {
      this.callStack = current;
    }
  }

  callArgValue(binding) {
    if (!binding.valueReady) {
      binding.valueCache = this.compileCallArgument(binding, false);
      binding.valueReady = true;
    }
    return binding.valueCache;
  }

  callArgTemplates(binding) {
    if (!binding.templatesReady) {
      binding.templatesCache = this.compileCallArgument(binding, true);
      binding.templatesReady = true;
    }
    return binding.templatesCache;
  }

  bindingValue(binding) {
    let guard = 0;
    while (binding && guard++ < 64) {
      binding = this.deref(binding);
      if (!binding) return { $: 'missing' };
      switch (binding.kind) {
        case 'value': return binding.value;
        case 'path':
          if (!binding.path || !binding.path.length) this.fail('Context object cannot be used as a value');
          return { $: 'input', path: binding.path.slice() };
        case 'callArg': return this.callArgValue(binding);
        case 'paramDefault': {
          if (binding.resolved === undefined) {
            const fallback = this.compileValue(binding.defaultValue, binding.defaultScope, binding.module);
            if (!binding.arg) {
              binding.resolved = { kind: 'value', value: fallback };
            } else {
              const arg = this.bindingValue(binding.arg);
              if (arg && typeof arg === 'object' && arg.$ === 'missing') {
                binding.resolved = { kind: 'value', value: fallback };
              } else if (arg === null || (typeof arg === 'object' && typeof arg.$ !== 'string')) {
                binding.resolved = { kind: 'value', value: arg };
              } else if (typeof arg !== 'object') {
                binding.resolved = { kind: 'value', value: arg };
              } else {
                binding.resolved = { kind: 'value', value: { $: 'default', args: [arg, fallback] } };
              }
            }
          }
          binding = binding.resolved;
          continue;
        }
        case 'unsupported':
          this.fail(binding.external ? 'Unsupported external import ' + binding.name : 'Unsupported class or binding');
          break;
        case 'templates':
          this.fail('Template value used as data');
          break;
        default:
          this.fail('Function or namespace used as a value');
      }
    }
    this.fail('Binding value depth exceeded');
  }

  bindingTemplates(binding) {
    binding = this.deref(binding);
    if (!binding) this.fail('Unknown template binding');
    if (binding.kind === 'templates') return binding.items.slice();
    if (binding.kind === 'callArg') return this.callArgTemplates(binding).slice();
    if (binding.kind === 'paramDefault') {
      if (!binding.arg) return this.compileTemplates(binding.defaultValue, binding.defaultScope, binding.module);
      return this.compileTemplates(binding.defaultValue, binding.defaultScope, binding.module);
    }
    if (binding.kind === 'value' || binding.kind === 'path') {
      return [{ k: 'value', v: this.bindingValue(binding) }];
    }
    this.fail('Binding is not a template');
  }

  compileValueStatements(statements, start, scope, info) {
    let index = start;
    while (index < statements.length) {
      const statement = statements[index];
      if (ts.isEmptyStatement(statement)) { index++; continue; }
      if (ts.isVariableStatement(statement)) {
        this.declareVariables(statement, scope, info, false, null);
        index++;
        continue;
      }
      if (ts.isFunctionDeclaration(statement) && statement.name) {
        scope.set(statement.name.text, { kind: 'function', node: statement, module: info, closure: scope });
        index++;
        continue;
      }
      if (ts.isReturnStatement(statement)) {
        return statement.expression ? this.compileValue(statement.expression, scope, info) : { $: 'missing' };
      }
      if (ts.isBlock(statement)) {
        const child = new AutoScope(scope);
        const result = this.compileValueStatements(statement.statements, 0, child, info);
        if (result !== null) return result;
        index++;
        continue;
      }
      if (ts.isTryStatement(statement)) {
        const tryScope = new AutoScope(scope);
        const tryResult = this.compileValueStatements(statement.tryBlock.statements, 0, tryScope, info);
        if (tryResult !== null) return tryResult;
        if (statement.catchClause) {
          const catchScope = new AutoScope(scope);
          if (statement.catchClause.variableDeclaration && ts.isIdentifier(statement.catchClause.variableDeclaration.name)) {
            catchScope.set(statement.catchClause.variableDeclaration.name.text, { kind: 'value', value: { $: 'missing' } });
          }
          const catchResult = this.compileValueStatements(statement.catchClause.block.statements, 0, catchScope, info);
          if (catchResult !== null) return catchResult;
        }
        index++;
        continue;
      }
      if (ts.isIfStatement(statement)) {
        const test = this.compileValue(statement.expression, scope, info);
        const thenExpr = this.compileValueBranchExpression(statement.thenStatement, scope, info);
        let elseExpr;
        if (statement.elseStatement) {
          elseExpr = this.compileValueBranchExpression(statement.elseStatement, scope, info);
        } else {
          elseExpr = this.compileValueStatements(statements, index + 1, scope, info);
          if (elseExpr === null) this.fail('Conditional without return continuation');
          return { $: 'select', args: [test, thenExpr, elseExpr] };
        }
        if (thenExpr === null || elseExpr === null) this.fail('Conditional branch must return in value helper');
        return { $: 'select', args: [test, thenExpr, elseExpr] };
      }
      if (ts.isExpressionStatement(statement)) {
        const expr = this.unwrap(statement.expression);
        if (ts.isVoidExpression(expr)) { index++; continue; }
        this.fail('Unsupported statement in value helper');
      }
      this.fail('Unsupported statement in value helper: ' + ts.SyntaxKind[statement.kind] + ' in ' + info.id);
    }
    return null;
  }

  compileValueBranchExpression(statement, scope, info) {
    const child = new AutoScope(scope);
    if (ts.isBlock(statement)) return this.compileValueStatements(statement.statements, 0, child, info);
    if (ts.isReturnStatement(statement)) {
      return statement.expression ? this.compileValue(statement.expression, scope, info) : { $: 'missing' };
    }
    if (ts.isIfStatement(statement)) {
      const nestedScope = child;
      const test = this.compileValue(statement.expression, scope, info);
      const thenExpr = this.compileValueBranchExpression(statement.thenStatement, scope, info);
      const elseExpr = statement.elseStatement
        ? this.compileValueBranchExpression(statement.elseStatement, scope, info)
        : null;
      if (thenExpr === null || elseExpr === null) this.fail('Nested conditional branch must return');
      return { $: 'select', args: [test, thenExpr, elseExpr] };
    }
    return null;
  }

  declareVariables(statement, scope, info, templateMode, ctx) {
    for (const declaration of statement.declarationList.declarations) {
      const initializer = declaration.initializer;
      if (ts.isIdentifier(declaration.name)) {
        const name = declaration.name.text;
        if (!initializer) {
          scope.set(name, { kind: 'value', value: { $: 'missing' } });
          continue;
        }
        const unwrapped = this.unwrap(initializer);
        if (templateMode && ts.isArrayLiteralExpression(unwrapped) && unwrapped.elements.length === 0) {
          const binding = { kind: 'templates', items: [], buffer: true };
          scope.set(name, binding);
          if (ctx) ctx.buffers.push(binding);
          continue;
        }
        if (ts.isArrowFunction(unwrapped) || ts.isFunctionExpression(unwrapped)) {
          scope.set(name, { kind: 'function', node: unwrapped, module: info, closure: scope });
          continue;
        }
        const entity = this.resolveEntity(unwrapped, scope);
        if (entity && entity.kind === 'unsupported') this.fail('Unsupported binding');
        if (entity && (entity.kind === 'builtin' || entity.kind === 'builtinNamespace'
            || entity.kind === 'uiNamespace' || entity.kind === 'namespace')) {
          scope.set(name, entity);
          continue;
        }
        const path = this.pathOf(unwrapped, scope);
        if (path) {
          scope.bindings.set(name, { kind: 'path', path });
          continue;
        }
        if (templateMode && this.looksLikeTemplate(initializer, scope, info)) {
          const binding = { kind: 'templates', items: this.compileTemplates(initializer, scope, info), buffer: true };
          scope.set(name, binding);
          if (ctx) ctx.buffers.push(binding);
          continue;
        }
        if (templateMode && entity && entity.kind === 'templates') {
          scope.set(name, entity);
          continue;
        }
        if (entity && (entity.kind === 'function' || entity.kind === 'value' || entity.kind === 'callArg')) {
          if (ts.isIdentifier(unwrapped) || ts.isPropertyAccessExpression(unwrapped)) {
            scope.set(name, entity);
            continue;
          }
        }
        scope.set(name, { kind: 'value', value: this.compileValue(initializer, scope, info) });
        continue;
      }
      if (!initializer) this.fail('Destructuring declaration requires an initializer');
      const basePath = this.pathOf(initializer, scope);
      if (basePath) {
        this.bindPatternFromPath(declaration.name, basePath, scope);
      } else {
        const base = this.compileValue(initializer, scope, info);
        this.bindPatternFromExpression(declaration.name, base, scope, info, false);
      }
    }
  }

  patternValuesFromPath(pattern, basePath) {
    const out = new Map();
    this.bindPatternFromPath(pattern, basePath, { set: (name, binding) => out.set(name, binding) });
    const values = new Map();
    for (const [name, binding] of out) {
      if (binding.kind === 'path') values.set(name, { $: 'input', path: binding.path });
      else if (binding.kind === 'value') values.set(name, binding.value);
    }
    return values;
  }

  bindPatternFromPath(pattern, basePath, scope) {
    if (ts.isIdentifier(pattern)) {
      scope.set(pattern.text, { kind: 'path', path: basePath.slice() });
      return;
    }
    if (ts.isArrayBindingPattern(pattern)) {
      for (let i = 0; i < pattern.elements.length; i++) {
        const element = pattern.elements[i];
        if (ts.isOmittedExpression(element)) continue;
        if (element.dotDotDotToken) this.fail('Rest destructuring is not lowered automatically');
        const target = element.name;
        const childPath = basePath.concat([String(i)]);
        if (element.initializer) {
          const expr = { $: 'default', args: [{ $: 'input', path: childPath }, this.compileValue(element.initializer, scope, null)] };
          this.bindPatternFromExpression(target, expr, scope, null, false);
        } else {
          this.bindPatternFromPath(target, childPath, scope);
        }
      }
      return;
    }
    if (ts.isObjectBindingPattern(pattern)) {
      for (const element of pattern.elements) {
        if (element.dotDotDotToken) this.fail('Rest destructuring is not lowered automatically');
        const property = element.propertyName || element.name;
        if (!ts.isIdentifier(property) && !ts.isStringLiteral(property) && !ts.isNumericLiteral(property)) {
          this.fail('Computed destructuring key');
        }
        const key = property.text;
        const childPath = basePath.concat([key]);
        const target = element.name;
        if (element.initializer) {
          const expr = { $: 'default', args: [{ $: 'input', path: childPath }, this.compileValue(element.initializer, scope, null)] };
          this.bindPatternFromExpression(target, expr, scope, null, false);
        } else {
          this.bindPatternFromPath(target, childPath, scope);
        }
      }
      return;
    }
    this.fail('Unsupported binding pattern');
  }

  bindPatternFromExpression(pattern, baseExpr, scope, info, templateMode) {
    if (ts.isIdentifier(pattern)) {
      scope.set(pattern.text, { kind: 'value', value: baseExpr });
      return;
    }
    if (ts.isAssignmentPattern(pattern)) {
      const fallback = this.compileValue(pattern.right, scope, info);
      this.bindPatternFromExpression(pattern.left, { $: 'default', args: [baseExpr, fallback] }, scope, info, templateMode);
      return;
    }
    if (ts.isArrayBindingPattern(pattern)) {
      for (let i = 0; i < pattern.elements.length; i++) {
        const element = pattern.elements[i];
        if (ts.isOmittedExpression(element)) continue;
        if (element.dotDotDotToken) this.fail('Rest destructuring is not lowered automatically');
        const elementExpr = { $: 'get', args: [baseExpr, i] };
        if (element.initializer) {
          const fallback = this.compileValue(element.initializer, scope, info);
          this.bindPatternFromExpression(element.name, { $: 'default', args: [elementExpr, fallback] }, scope, info, templateMode);
        } else {
          this.bindPatternFromExpression(element.name, elementExpr, scope, info, templateMode);
        }
      }
      return;
    }
    if (ts.isObjectBindingPattern(pattern)) {
      let baseEntries = null;
      let restElement = null;
      for (const element of pattern.elements) if (element.dotDotDotToken) restElement = element;
      if (restElement) {
        baseEntries = this.objectEntriesFromExpression(baseExpr);
        if (!baseEntries) this.fail('Object rest requires a static object expression');
      }
      const baseMap = baseEntries ? new Map(baseEntries.map(entry => [entry.key, entry.value])) : null;
      const consumed = new Set();
      for (const element of pattern.elements) {
        if (element.dotDotDotToken) continue;
        const property = element.propertyName || element.name;
        if (!ts.isIdentifier(property) && !ts.isStringLiteral(property) && !ts.isNumericLiteral(property)) {
          this.fail('Computed destructuring key');
        }
        const key = property.text;
        consumed.add(key);
        let value;
        if (baseMap && baseMap.has(key)) {
          value = baseMap.get(key);
        } else {
          value = { $: 'get', args: [baseExpr, key] };
        }
        if (element.initializer) {
          const fallback = this.compileValue(element.initializer, scope, info);
          value = { $: 'default', args: [value, fallback] };
        }
        this.bindPatternFromExpression(element.name, value, scope, info, templateMode);
      }
      if (restElement && ts.isIdentifier(restElement.name)) {
        const rest = {};
        for (const [key, value] of baseMap) if (!consumed.has(key)) rest[key] = value;
        scope.set(restElement.name.text, { kind: 'value', value: rest });
      } else if (restElement) {
        this.fail('Unsupported rest binding pattern');
      }
      return;
    }
    if (ts.isObjectLiteralExpression(pattern)) {
      this.fail('Invalid destructuring pattern');
    }
    this.fail('Unsupported binding pattern');
  }

  objectEntriesFromExpression(expr) {
    if (!expr || typeof expr !== 'object' || Array.isArray(expr)) return null;
    if (typeof expr.$ !== 'string') {
      return Object.entries(expr).map(([key, value]) => ({ key, value }));
    }
    if (expr.$ === 'merge' && Array.isArray(expr.args)) {
      const out = [];
      for (const arg of expr.args) {
        const entries = this.objectEntriesFromExpression(arg);
        if (!entries) return null;
        out.push(...entries);
      }
      return out;
    }
    return null;
  }

  looksLikeTemplate(node, scope, info) {
    if (!node) return false;
    node = this.unwrap(node);
    if (!node) return false;
    if (ts.isCallExpression(node)) {
      const callee = this.unwrap(node.expression);
      if (ts.isPropertyAccessExpression(callee)) {
        const name = callee.name.text;
        const entity = this.resolveEntity(callee, scope);
        if (entity && entity.kind === 'builtin') {
          const joined = entity.path.join('.');
          if (['when', 'fragment', 'children', 'group'].includes(joined)) return true;
        }
        if (ts.isIdentifier(callee.expression) && this.isUiAliasBinding(callee.expression.text, scope)) {
          if (name === 'when' || name === 'fragment' || name === 'children' || name === 'group'
              || AUTO_NODE_FACTORIES.has(name) || AUTO_UI_WRAPPED_HELPERS.has(name)) return true;
        }
        if (name === 'map' || name === 'flatMap') {
          const callback = node.arguments[0];
          if (callback) {
            const cb = this.unwrap(callback);
            if (ts.isArrowFunction(cb) || ts.isFunctionExpression(cb)) {
              if (!ts.isBlock(cb.body)) return this.looksLikeTemplate(cb.body, scope, info);
              for (const statement of cb.body.statements) {
                if (ts.isReturnStatement(statement) && statement.expression
                    && this.looksLikeTemplate(statement.expression, scope, info)) return true;
              }
              return false;
            }
            const fn = this.resolveEntity(callback, scope);
            if (fn && fn.kind === 'function') return this.functionLooksLikeTemplate(fn);
          }
        }
        if (name === 'filter' && this.isBooleanIdentityCallback(node.arguments[0])) {
          return this.looksLikeTemplate(callee.expression, scope, info);
        }
        const receiver = this.resolveCompileTimeObject(callee.expression, scope);
        if (receiver) {
          const method = receiver.methods.get(name);
          if (!method) return false;
          return this.functionLooksLikeTemplate({
            node: method.node, module: method.module, closure: method.module.scope
          });
        }
      }
      const entity = this.resolveEntity(callee, scope);
      if (entity && entity.kind === 'function') return this.functionLooksLikeTemplate(entity);
      return false;
    }
    if (ts.isArrayLiteralExpression(node)) {
      for (const element of node.elements) {
        const expr = ts.isSpreadElement(element) ? element.expression : element;
        if (this.looksLikeTemplate(expr, scope, info)) return true;
      }
      return false;
    }
    if (ts.isConditionalExpression(node)) {
      return this.looksLikeTemplate(node.whenTrue, scope, info) || this.looksLikeTemplate(node.whenFalse, scope, info);
    }
    if (ts.isBinaryExpression(node)) {
      const op = node.operatorToken.kind;
      if (op === ts.SyntaxKind.AmpersandAmpersandToken || op === ts.SyntaxKind.BarBarToken
          || op === ts.SyntaxKind.QuestionQuestionToken) return this.looksLikeTemplate(node.right, scope, info);
      return false;
    }
    if (ts.isIdentifier(node)) {
      const raw = scope.lookup(node.text);
      if (!raw) return false;
      let binding;
      try { binding = this.deref(raw); } catch (ignored) { return false; }
      return !!binding && binding.kind === 'templates';
    }
    return false;
  }

  isBooleanIdentityCallback(node) {
    if (!node) return false;
    node = this.unwrap(node);
    return ts.isIdentifier(node) && node.text === 'Boolean';
  }

  isUiAliasBinding(name, scope) {
    const binding = scope.lookup(name);
    if (!binding) return false;
    let resolved;
    try { resolved = this.deref(binding); } catch (ignored) { return false; }
    return !!resolved && resolved.kind === 'uiNamespace';
  }

  functionLooksLikeTemplate(fnBinding) {
    const fn = fnBinding.node;
    if (!fn) return false;
    if (this.templateChecks.has(fn)) return this.templateChecks.get(fn);
    this.templateChecks.set(fn, false);
    let result = false;
    const scope = fnBinding.closure || fnBinding.module.scope;
    const scan = (node) => {
      if (result || !node) return;
      if (ts.isReturnStatement(node) && node.expression) {
        if (this.looksLikeTemplate(node.expression, scope, fnBinding.module)) {
          result = true;
          return;
        }
      }
      if (ts.isCallExpression(node)) {
        const callee = this.unwrap(node.expression);
        if (callee && ts.isPropertyAccessExpression(callee)) {
          const uiPath = this.uiPathOf(callee, scope);
          if (uiPath && uiPath.length === 1 && (AUTO_NODE_FACTORIES.has(uiPath[0])
              || AUTO_UI_WRAPPED_HELPERS.has(uiPath[0])
              || ['when', 'fragment', 'children', 'group'].includes(uiPath[0]))) {
            result = true;
            return;
          }
        }
      }
      if (ts.isArrowFunction(node) && node !== fn) return;
      ts.forEachChild(node, scan);
    };
    if (!ts.isBlock(fn.body)) {
      result = this.looksLikeTemplate(fn.body, scope, fnBinding.module);
    } else {
      scan(fn.body);
    }
    this.templateChecks.set(fn, result);
    return result;
  }

  compileTemplates(node, scope, info) {
    if (!node) return [];
    node = this.unwrap(node);
    if (!node) return [];
    if (node.kind === ts.SyntaxKind.NullKeyword || node.kind === ts.SyntaxKind.TrueKeyword
        || node.kind === ts.SyntaxKind.FalseKeyword) return [];
    if (ts.isIdentifier(node)) {
      if (node.text === 'undefined') return [];
      const raw = scope.lookup(node.text);
      if (raw) {
        const binding = this.deref(raw);
        if (binding && binding.kind === 'templates') return binding.items.slice();
        if (binding && binding.kind === 'callArg') return this.callArgTemplates(binding).slice();
        if (binding && binding.kind === 'paramDefault') {
          if (binding.arg) return this.callArgOrBindingTemplates(binding.arg, binding);
          return this.compileTemplates(binding.defaultValue, binding.defaultScope, binding.module);
        }
        if (binding && (binding.kind === 'value' || binding.kind === 'path')) {
          return [{ k: 'value', v: this.bindingValue(binding) }];
        }
      }
      return [{ k: 'value', v: this.compileValue(node, scope, info) }];
    }
    if (ts.isArrayLiteralExpression(node)) {
      const out = [];
      for (const element of node.elements) {
        if (ts.isOmittedExpression(element)) continue;
        if (ts.isSpreadElement(element)) {
          const source = this.unwrap(element.expression);
          const path = this.pathOf(source, scope);
          if (path) {
            out.push({ k: 'value', v: this.compileValue(element.expression, scope, info) });
            continue;
          }
          if (this.looksLikeTemplate(source, scope, info) || this.isTemplateSource(source, scope)) {
            this.appendTemplates(out, this.compileTemplates(element.expression, scope, info));
            continue;
          }
          const raw = ts.isIdentifier(source) ? scope.lookup(source.text) : null;
          if (raw) {
            const binding = this.deref(raw);
            if (binding && binding.kind === 'templates') {
              this.appendTemplates(out, binding.items);
              continue;
            }
            if (binding && binding.kind === 'value' && Array.isArray(binding.value)) {
              for (const item of binding.value) out.push({ k: 'value', v: item });
              continue;
            }
          }
          out.push({ k: 'value', v: this.compileValue(element.expression, scope, info) });
          continue;
        }
        this.appendTemplates(out, this.compileTemplates(element, scope, info));
      }
      return out;
    }
    if (ts.isConditionalExpression(node)) {
      return [{
        k: 'if', test: this.compileValue(node.condition, scope, info),
        then: this.compileTemplates(node.whenTrue, scope, info),
        else: this.compileTemplates(node.whenFalse, scope, info)
      }];
    }
    if (ts.isBinaryExpression(node)) {
      const op = node.operatorToken.kind;
      if (op === ts.SyntaxKind.AmpersandAmpersandToken) {
        return [{
          k: 'if', test: this.compileValue(node.left, scope, info),
          then: this.compileTemplates(node.right, scope, info), else: []
        }];
      }
      if (op === ts.SyntaxKind.BarBarToken) {
        return [{
          k: 'if', test: this.compileValue(node.left, scope, info),
          then: [], else: this.compileTemplates(node.right, scope, info)
        }];
      }
      if (op === ts.SyntaxKind.QuestionQuestionToken) {
        return [{
          k: 'if', test: { $: 'present', args: [this.compileValue(node.left, scope, info)] },
          then: this.compileTemplates(node.left, scope, info),
          else: this.compileTemplates(node.right, scope, info)
        }];
      }
    }
    if (ts.isCallExpression(node)) {
      const callee = this.unwrap(node.expression);
      if (ts.isPropertyAccessExpression(callee)) {
        const name = callee.name.text;
        const uiPath = this.uiPathOf(callee, scope);
        if (uiPath) {
          const joined = uiPath.join('.');
          if (joined === 'when') {
            if (node.arguments.length < 2) this.fail('ui.when requires a condition and child');
            const test = this.compileValue(node.arguments[0], scope, info);
            const thenTemplates = this.compileTemplates(node.arguments[1], scope, info);
            const elseTemplates = node.arguments.length > 2 ? this.compileTemplates(node.arguments[2], scope, info) : [];
            return [{ k: 'if', test, then: thenTemplates, else: elseTemplates }];
          }
          if (joined === 'fragment' || joined === 'children' || joined === 'group') {
            const out = [];
            for (const argument of node.arguments) {
              if (ts.isSpreadElement(argument)) this.fail('Spread in template fragment');
              this.appendTemplates(out, this.compileTemplates(argument, scope, info));
            }
            return out;
          }
          if (joined === 'h' || joined === 'createElement') this.fail('ui.h components are not lowered automatically');
          if (uiPath.length === 1 && AUTO_NODE_FACTORIES.has(joined)) {
            return [this.compileNodeTemplate(AUTO_NODE_FACTORIES.get(joined), node.arguments, scope, info)];
          }
          if (uiPath.length === 1 && joined === 'node') {
            const first = node.arguments[0] && this.unwrap(node.arguments[0]);
            if (!first || !ts.isStringLiteral(first) && !ts.isNoSubstitutionTemplateLiteral(first)) {
              this.fail('Dynamic ui.node type');
            }
            const type = first.text;
            if (!this.nodeTypes.has(type)) this.fail('Unsupported node type ' + type);
            return [this.compileNodeTemplate(type, node.arguments.slice(1), scope, info)];
          }
          if (uiPath.length === 1 && AUTO_UI_WRAPPED_HELPERS.has(joined)) {
            return [this.compileUiWrappedNode(joined, node.arguments, scope, info)];
          }
        }
        if (!uiPath) {
          let receiver = this.resolveCompileTimeObject(callee.expression, scope);
          if (!receiver) {
            const receiverNode = this.unwrap(callee.expression);
            if (ts.isNewExpression(receiverNode)) receiver = this.instantiateNew(receiverNode, scope, info);
          }
          if (receiver) {
            const method = receiver.methods.get(name);
            if (!method) this.fail('Unknown class method ' + name);
            const args = node.arguments.map(argument => this.makeCallArg(argument, scope, info));
            return this.invokeMethod(method, receiver, args, 'template');
          }
        }
        if (name === 'filter' && this.isBooleanIdentityCallback(node.arguments[0]) && !uiPath) {
          return this.compileTemplates(callee.expression, scope, info);
        }
        if ((name === 'map' || name === 'flatMap') && node.arguments.length >= 1) {
          if (!uiPath) {
            const callback = node.arguments[0];
            if (callback) {
              const callbackBinding = this.resolveCallback(callback, scope, info);
              if (callbackBinding) {
                const list = this.compileValue(callee.expression, scope, info);
                const itemId = this.locals++;
                const indexId = this.locals++;
                const argItem = { kind: 'value', value: { $: 'local', id: itemId } };
                const argIndex = { kind: 'value', value: { $: 'local', id: indexId } };
                const body = this.invokeFunction(callbackBinding, [argItem, argIndex], 'template');
                return [{ k: 'each', list, item: itemId, index: indexId, body }];
              }
            }
          }
        }
      }
      const entity = this.resolveEntity(callee, scope);
      if (entity && entity.kind === 'function') {
        const args = [];
        for (const argument of node.arguments) args.push(this.makeCallArg(argument, scope, info));
        return this.invokeFunction(entity, args, 'template');
      }
      if (entity && entity.kind === 'builtin') {
        return [{ k: 'value', v: this.compileBuiltinCall(entity.path, node.arguments, node, scope, info) }];
      }
    }
    return [{ k: 'value', v: this.compileValue(node, scope, info) }];
  }

  isTemplateSource(node, scope) {
    node = this.unwrap(node);
    if (ts.isIdentifier(node)) {
      const raw = scope.lookup(node.text);
      if (!raw) return false;
      const binding = this.deref(raw);
      return !!binding && (binding.kind === 'templates' || binding.kind === 'callArg');
    }
    return false;
  }

  callArgOrBindingTemplates(argBinding, defaultBinding) {
    const binding = this.deref(argBinding);
    if (binding && binding.kind === 'templates') return binding.items.slice();
    if (binding && binding.kind === 'callArg') {
      try { return this.callArgTemplates(binding).slice(); } catch (ignored) { /* default below */ }
    }
    return this.compileTemplates(defaultBinding.defaultValue, defaultBinding.defaultScope, defaultBinding.module);
  }

  appendTemplates(out, templates) {
    for (const template of templates) out.push(template);
  }

  assignmentOperator(op) {
    switch (op) {
      case ts.SyntaxKind.EqualsToken: return '=';
      case ts.SyntaxKind.PlusEqualsToken: return '+';
      case ts.SyntaxKind.MinusEqualsToken: return '-';
      case ts.SyntaxKind.AsteriskEqualsToken: return '*';
      case ts.SyntaxKind.SlashEqualsToken: return '/';
      case ts.SyntaxKind.PercentEqualsToken: return '%';
      default: return null;
    }
  }

  compoundUpdate(op, current, value) {
    if (op === '=') return value;
    if (op === '+') return { $: 'add', args: [current, value] };
    if (op === '-') return { $: 'sub', args: [current, value] };
    if (op === '*') return { $: 'mul', args: [current, value] };
    if (op === '/') return { $: 'div', args: [current, value] };
    if (op === '%') return { $: 'mod', args: [current, value] };
    this.fail('Unsupported assignment operator');
  }

  lookupValueExpression(scope, name) {
    const raw = scope.lookup(name);
    if (!raw) this.fail('Unknown assignment target ' + name);
    const binding = this.deref(raw);
    if (!binding || binding.kind !== 'value') this.fail('Unsupported assignment target ' + name);
    return binding.value;
  }

  updateValueBinding(scope, name, expression) {
    for (let current = scope; current; current = current.parent) {
      if (!current.bindings.has(name)) continue;
      const binding = this.deref(current.bindings.get(name));
      if (!binding || binding.kind !== 'value') this.fail('Unsupported assignment target ' + name);
      binding.value = expression;
      return;
    }
    this.fail('Unknown assignment target ' + name);
  }

  isSymbolicAssignmentBlock(statement) {
    if (!statement) return true;
    if (ts.isEmptyStatement(statement)) return true;
    if (ts.isBlock(statement)) return statement.statements.every(child => this.isSymbolicAssignmentBlock(child));
    if (ts.isVariableStatement(statement)) return true;
    if (ts.isExpressionStatement(statement)) {
      const expression = this.unwrap(statement.expression);
      if (!ts.isBinaryExpression(expression) || !this.assignmentOperator(expression.operatorToken.kind)) return false;
      return ts.isIdentifier(this.unwrap(expression.left));
    }
    if (ts.isIfStatement(statement)) {
      return this.isSymbolicAssignmentBlock(statement.thenStatement)
        && (!statement.elseStatement || this.isSymbolicAssignmentBlock(statement.elseStatement));
    }
    return false;
  }

  executeSymbolicStatements(statements, scope, info) {
    for (const statement of statements) {
      if (!statement || ts.isEmptyStatement(statement)) continue;
      if (ts.isBlock(statement)) {
        this.executeSymbolicStatements(statement.statements, scope, info);
        continue;
      }
      if (ts.isVariableStatement(statement)) {
        this.declareVariables(statement, scope, info, false, null);
        continue;
      }
      if (ts.isExpressionStatement(statement)) {
        const expression = this.unwrap(statement.expression);
        const op = this.assignmentOperator(expression.operatorToken.kind);
        if (!ts.isIdentifier(this.unwrap(expression.left))) this.fail('Unsupported symbolic assignment');
        const name = this.unwrap(expression.left).text;
        const current = this.lookupValueExpression(scope, name);
        const rhs = this.compileValue(expression.right, scope, info);
        scope.set(name, { kind: 'value', value: this.compoundUpdate(op, current, rhs), symbolicAssigned: true });
        continue;
      }
      if (ts.isIfStatement(statement)) {
        this.applySymbolicIf(statement, scope, info, true);
        continue;
      }
      this.fail('Unsupported symbolic statement');
    }
  }

  applySymbolicIf(statement, scope, info, markAssigned) {
    const test = this.compileValue(statement.expression, scope, info);
    const thenScope = new AutoScope(scope);
    if (ts.isBlock(statement.thenStatement)) {
      this.executeSymbolicStatements(statement.thenStatement.statements, thenScope, info);
    } else {
      this.executeSymbolicStatements([statement.thenStatement], thenScope, info);
    }
    const elseScope = new AutoScope(scope);
    if (statement.elseStatement) {
      if (ts.isBlock(statement.elseStatement)) {
        this.executeSymbolicStatements(statement.elseStatement.statements, elseScope, info);
      } else {
        this.executeSymbolicStatements([statement.elseStatement], elseScope, info);
      }
    }
    const assigned = new Set();
    for (const [name, binding] of thenScope.bindings) if (binding.symbolicAssigned) assigned.add(name);
    for (const [name, binding] of elseScope.bindings) if (binding.symbolicAssigned) assigned.add(name);
    for (const name of assigned) {
      const old = this.lookupValueExpression(scope, name);
      const thenBinding = thenScope.bindings.get(name);
      const elseBinding = elseScope.bindings.get(name);
      const thenValue = thenBinding && thenBinding.symbolicAssigned ? thenBinding.value : old;
      const elseValue = elseBinding && elseBinding.symbolicAssigned ? elseBinding.value : old;
      const value = thenValue === elseValue ? thenValue : { $: 'select', args: [test, thenValue, elseValue] };
      if (markAssigned) scope.set(name, { kind: 'value', value, symbolicAssigned: true });
      else this.updateValueBinding(scope, name, value);
    }
  }

  compileTemplateSequence(statements, start, scope, info, ctx) {
    let index = start;
    while (index < statements.length) {
      const statement = statements[index];
      if (ts.isEmptyStatement(statement) || ts.isDebuggerStatement(statement)) { index++; continue; }
      if (ts.isVariableStatement(statement)) {
        this.declareVariables(statement, scope, info, true, ctx);
        index++;
        continue;
      }
      if (ts.isFunctionDeclaration(statement) && statement.name) {
        scope.set(statement.name.text, { kind: 'function', node: statement, module: info, closure: scope });
        index++;
        continue;
      }
      if (ts.isBlock(statement)) {
        const child = new AutoScope(scope);
        const result = this.compileTemplateSequence(statement.statements, 0, child, info, ctx);
        if (result !== null) return result;
        index++;
        continue;
      }
      if (ts.isIfStatement(statement) && this.isSymbolicAssignmentBlock(statement)) {
        this.applySymbolicIf(statement, scope, info, false);
        index++;
        continue;
      }
      if (ts.isReturnStatement(statement)) {
        return statement.expression ? this.compileTemplates(statement.expression, scope, info) : [];
      }
      if (ts.isIfStatement(statement) && !statement.elseStatement && this.isTemplatePresenceGuard(statement, scope)) {
        const branchStatements = ts.isBlock(statement.thenStatement)
          ? statement.thenStatement.statements : [statement.thenStatement];
        const guardScope = new AutoScope(scope);
        const guardedReturn = this.compileTemplateSequence(branchStatements, 0, guardScope, info, ctx);
        if (guardedReturn !== null) return guardedReturn;
        index++;
        continue;
      }
      if (ts.isIfStatement(statement)) {
        const test = this.compileValue(statement.expression, scope, info);
        const thenRes = this.compileTemplateBranch(statement.thenStatement, scope, info, ctx);
        const elseRes = statement.elseStatement
          ? this.compileTemplateBranch(statement.elseStatement, scope, info, ctx)
          : { returned: null, deltas: new Map() };
        const thenReturn = thenRes.returned;
        const elseReturn = elseRes.returned;
        if (thenReturn !== null || elseReturn !== null) {
          if (thenReturn !== null && elseReturn !== null) {
            return [{ k: 'if', test, then: thenReturn, else: elseReturn }];
          }
          if (thenReturn !== null && elseReturn === null) {
            if (elseRes.deltas.size) this.fail('Conditional fallthrough mutates template buffers');
            const continuation = this.compileTemplateContinuation(statements, index + 1, scope, info, ctx);
            return [{ k: 'if', test, then: thenReturn, else: continuation }];
          }
          if (thenReturn === null && elseReturn !== null) {
            if (thenRes.deltas.size) this.fail('Conditional fallthrough mutates template buffers');
            const continuation = this.compileTemplateContinuation(statements, index + 1, scope, info, ctx);
            return [{ k: 'if', test, then: continuation, else: elseReturn }];
          }
        }
        const touched = new Set([...thenRes.deltas.keys(), ...elseRes.deltas.keys()]);
        for (const buffer of touched) {
          const thenDelta = thenRes.deltas.get(buffer) || [];
          const elseDelta = elseRes.deltas.get(buffer) || [];
          if (!thenDelta.length && !elseDelta.length) continue;
          buffer.items.push({ k: 'if', test, then: thenDelta, else: elseDelta });
        }
        index++;
        continue;
      }
      if (ts.isForOfStatement(statement)) {
        this.compileTemplateForOf(statement, scope, info, ctx);
        index++;
        continue;
      }
      if (ts.isForStatement(statement)) {
        this.compileTemplateForNumber(statement, scope, info, ctx);
        index++;
        continue;
      }
      if (ts.isExpressionStatement(statement)) {
        this.compileTemplateExpressionStatement(statement.expression, scope, info, ctx);
        index++;
        continue;
      }
      if (ts.isThrowStatement(statement)) this.fail('Throw statements are not lowered automatically');
      this.fail('Unsupported render statement ' + ts.SyntaxKind[statement.kind]);
    }
    return null;
  }

  isTemplatePresenceGuard(statement, scope) {
    const test = this.unwrap(statement.expression);
    if (!test || !ts.isIdentifier(test)) return false;
    const raw = scope.lookup(test.text);
    if (!raw) return false;
    const binding = this.deref(raw);
    if (!binding || binding.kind !== 'templates') return false;
    const branchStatements = ts.isBlock(statement.thenStatement)
      ? statement.thenStatement.statements : [statement.thenStatement];
    if (!branchStatements.length) return false;
    for (const branchStatement of branchStatements) {
      if (!ts.isExpressionStatement(branchStatement)) return false;
      const call = this.unwrap(branchStatement.expression);
      if (!ts.isCallExpression(call)) return false;
      const callee = this.unwrap(call.expression);
      if (!ts.isPropertyAccessExpression(callee)) return false;
      const method = callee.name.text;
      if (method !== 'push' && method !== 'unshift') return false;
      if (!call.arguments.length) return false;
      for (const argument of call.arguments) {
        const source = ts.isSpreadElement(argument) ? this.unwrap(argument.expression) : this.unwrap(argument);
        if (!ts.isIdentifier(source) || source.text !== test.text) return false;
      }
    }
    return true;
  }

  compileTemplateContinuation(statements, start, scope, info, ctx) {
    const branchScope = new AutoScope(scope);
    const branchCtx = { buffers: ctx.buffers.slice() };
    const saved = [];
    const prefixes = new Map();
    for (const buffer of branchCtx.buffers) {
      saved.push([buffer, buffer.items]);
      prefixes.set(buffer, buffer.items.length);
      buffer.items = buffer.items.slice();
    }
    let returned = null;
    try {
      returned = this.compileTemplateSequence(statements, start, branchScope, info, branchCtx);
    } finally {
      for (const [buffer, items] of saved) buffer.items = items;
    }
    if (returned === null) this.fail('Continuation must return templates');
    return returned;
  }

  compileTemplateBranch(statement, scope, info, ctx) {
    const branchScope = new AutoScope(scope);
    const branchCtx = { buffers: ctx.buffers.slice() };
    const saved = [];
    const prefixes = new Map();
    for (const buffer of branchCtx.buffers) {
      saved.push([buffer, buffer.items]);
      prefixes.set(buffer, buffer.items.length);
      buffer.items = buffer.items.slice();
    }
    let returned = null;
    const deltas = new Map();
    try {
      const statements = ts.isBlock(statement) ? statement.statements : [statement];
      returned = this.compileTemplateSequence(statements, 0, branchScope, info, branchCtx);
      for (const buffer of ctx.buffers) {
        const appended = buffer.items.slice(prefixes.get(buffer));
        if (appended.length) deltas.set(buffer, appended);
      }
    } finally {
      for (const [buffer, items] of saved) buffer.items = items;
    }
    return { returned, deltas };
  }

  compileTemplateProcessBody(bodyStatements, scope, info, ctx, targetBuffers) {
    const saved = [];
    for (const buffer of targetBuffers) {
      saved.push([buffer, buffer.items]);
      buffer.items = [];
    }
    let returned = null;
    const result = new Map();
    try {
      returned = this.compileTemplateSequence(bodyStatements, 0, scope, info, ctx);
      for (const buffer of targetBuffers) {
        if (buffer.items.length) result.set(buffer, buffer.items.slice());
      }
    } finally {
      for (const [buffer, items] of saved) buffer.items = items;
    }
    return { returned, deltas: result };
  }

  substituteLocals(value, mapping) {
    if (Array.isArray(value)) return value.map(item => this.substituteLocals(item, mapping));
    if (!value || typeof value !== 'object') return value;
    if (typeof value.$ === 'string' && value.$ === 'local' && mapping.has(value.id)) {
      return { $: 'local', id: mapping.get(value.id) };
    }
    const out = {};
    for (const [key, item] of Object.entries(value)) out[key] = this.substituteLocals(item, mapping);
    return out;
  }

  collectLoopStateNames(bodyStatements, scope) {
    const names = [];
    for (const statement of bodyStatements) {
      if (!ts.isExpressionStatement(statement)) continue;
      const expression = this.unwrap(statement.expression);
      if (!ts.isBinaryExpression(expression) || !this.assignmentOperator(expression.operatorToken.kind)) continue;
      const left = this.unwrap(expression.left);
      if (!ts.isIdentifier(left)) continue;
      const raw = scope.lookup(left.text);
      if (!raw) continue;
      let binding;
      try { binding = this.deref(raw); } catch (ignored) { binding = null; }
      if (!binding || binding.kind !== 'value') continue;
      if (!names.includes(left.text)) names.push(left.text);
    }
    return names;
  }

  applyLoopState(listExpr, itemId, indexId, outerScope, bodyScope, bodyStatements, info) {
    const stateNames = this.collectLoopStateNames(bodyStatements, outerScope);
    for (const name of stateNames) {
      const initial = this.lookupValueExpression(outerScope, name);
      const placeholderId = this.locals++;
      const scratch = new AutoScope(bodyScope);
      scratch.set(name, { kind: 'value', value: { $: 'local', id: placeholderId } });
      let update = null;
      for (const statement of bodyStatements) {
        if (ts.isVariableStatement(statement)) {
          this.declareVariables(statement, scratch, info, false, null);
          continue;
        }
        if (ts.isExpressionStatement(statement)) {
          const expression = this.unwrap(statement.expression);
          if (!ts.isBinaryExpression(expression) || !this.assignmentOperator(expression.operatorToken.kind)) continue;
          const left = this.unwrap(expression.left);
          if (!ts.isIdentifier(left) || left.text !== name) continue;
          if (update !== null) this.fail('Repeated loop state assignment');
          const rhs = this.compileValue(expression.right, scratch, info);
          update = this.compoundUpdate(this.assignmentOperator(expression.operatorToken.kind),
            { $: 'local', id: placeholderId }, rhs);
        }
      }
      if (!update) this.fail('Unresolved loop state assignment');
      const accId = this.locals++;
      const prevItemId = this.locals++;
      const prevIndexId = this.locals++;
      const mapping = new Map([[placeholderId, accId], [itemId, prevItemId], [indexId, prevIndexId]]);
      const body = this.substituteLocals(update, mapping);
      const sliceList = { $: 'slice', args: [listExpr, 0, { $: 'local', id: indexId }] };
      const stateExpr = {
        $: 'reduce', list: sliceList, acc: accId, item: prevItemId, index: prevIndexId,
        body, initial
      };
      bodyScope.set(name, { kind: 'value', value: stateExpr, loopState: true });
    }
  }

  compileTemplateForOf(statement, scope, info, ctx) {
    const left = statement.initializer;
    let identifier = null;
    if (left && ts.isVariableDeclarationList(left) && left.declarations.length === 1
        && ts.isIdentifier(left.declarations[0].name)) {
      identifier = left.declarations[0].name.text;
    } else {
      this.fail('Unsupported for-of binding');
    }
    const list = this.compileValue(statement.expression, scope, info);
    const itemId = this.locals++;
    const indexId = this.locals++;
    const child = new AutoScope(scope);
    child.set(identifier, { kind: 'value', value: { $: 'local', id: itemId } });
    const bodyStatements = ts.isBlock(statement.statement) ? statement.statement.statements : [statement.statement];
    this.applyLoopState(list, itemId, indexId, scope, child, bodyStatements, info);
    const loopCtx = { buffers: ctx.buffers.slice() };
    const result = this.compileTemplateProcessBody(bodyStatements, child, info, loopCtx, ctx.buffers);
    if (result.returned !== null) this.fail('Returning from for-of template loop is unsupported');
    if (!result.deltas.size) this.fail('for-of loop did not append templates to a buffer');
    const each = { k: 'each', list, item: itemId, index: indexId, body: null };
    if (result.deltas.size === 1) {
      const [buffer, body] = result.deltas.entries().next().value;
      each.body = body;
      buffer.items.push(each);
      return;
    }
    this.fail('for-of loop mutates multiple template buffers');
  }

  compileTemplateForNumber(statement, scope, info, ctx) {
    const init = statement.initializer;
    const cond = statement.condition;
    const inc = statement.incrementor;
    if (!init || !ts.isVariableDeclarationList(init) || init.declarations.length !== 1
        || !ts.isIdentifier(init.declarations[0].name) || !init.declarations[0].initializer
        || !cond || !ts.isBinaryExpression(cond) || !inc) {
      this.fail('Unsupported for loop');
    }
    const variable = init.declarations[0].name.text;
    const start = this.compileValue(init.declarations[0].initializer, scope, info);
    const left = this.unwrap(cond.left);
    if (!ts.isIdentifier(left) || left.text !== variable) this.fail('Unsupported for loop condition');
    const op = cond.operatorToken.kind;
    const limit = this.compileValue(cond.right, scope, info);
    const incNode = this.unwrap(inc);
    let step = null;
    let direction = 1;
    if (ts.isPostfixUnaryExpression(incNode) || ts.isPrefixUnaryExpression(incNode)) {
      const operand = this.unwrap(incNode.operand);
      if (ts.isIdentifier(operand) && operand.text === variable) {
        if (incNode.operator === ts.SyntaxKind.PlusPlusToken) step = 1;
        else if (incNode.operator === ts.SyntaxKind.MinusMinusToken) { step = 1; direction = -1; }
      }
    } else if (ts.isBinaryExpression(incNode)) {
      const l = this.unwrap(incNode.left);
      const incOp = this.assignmentOperator(incNode.operatorToken.kind);
      if (ts.isIdentifier(l) && l.text === variable && (incOp === '+' || incOp === '-')) {
        const value = this.compileValue(incNode.right, scope, info);
        step = value;
        direction = incOp === '-' ? -1 : 1;
      }
    }
    if (step === null) this.fail('Unsupported for loop increment');
    let endExclusive;
    if (op === ts.SyntaxKind.LessThanToken) endExclusive = limit;
    else if (op === ts.SyntaxKind.LessThanEqualsToken) endExclusive = { $: 'add', args: [limit, 1] };
    else if (op === ts.SyntaxKind.GreaterThanToken) { endExclusive = limit; direction = -1; }
    else if (op === ts.SyntaxKind.GreaterThanEqualsToken) {
      endExclusive = { $: 'sub', args: [limit, 1] };
      direction = -1;
    } else this.fail('Unsupported for loop comparison');
    const stepExpr = direction < 0 ? { $: 'neg', args: [step] } : step;
    const list = { $: 'range', args: [start, endExclusive, stepExpr] };
    const itemId = this.locals++;
    const indexId = this.locals++;
    const child = new AutoScope(scope);
    child.set(variable, { kind: 'value', value: { $: 'local', id: itemId } });
    const bodyStatements = ts.isBlock(statement.statement) ? statement.statement.statements : [statement.statement];
    this.applyLoopState(list, itemId, indexId, scope, child, bodyStatements, info);
    const loopCtx = { buffers: ctx.buffers.slice() };
    const result = this.compileTemplateProcessBody(bodyStatements, child, info, loopCtx, ctx.buffers);
    if (result.returned !== null) this.fail('Returning from for template loop is unsupported');
    if (result.deltas.size !== 1) this.fail('for loop must append templates to one buffer');
    const [buffer, body] = result.deltas.entries().next().value;
    buffer.items.push({ k: 'each', list, item: itemId, index: indexId, body });
  }

  compileTemplateExpressionStatement(expression, scope, info, ctx) {
    expression = this.unwrap(expression);
    if (ts.isBinaryExpression(expression)) {
      const op = this.assignmentOperator(expression.operatorToken.kind);
      const left = this.unwrap(expression.left);
      if (op && ts.isIdentifier(left)) {
        const raw = scope.lookup(left.text);
        const binding = raw && this.deref(raw);
        if (binding && binding.loopState) return;
        const current = this.lookupValueExpression(scope, left.text);
        const rhs = this.compileValue(expression.right, scope, info);
        this.updateValueBinding(scope, left.text, this.compoundUpdate(op, current, rhs));
        return;
      }
    }
    if (ts.isCallExpression(expression)) {
      const callee = this.unwrap(expression.expression);
      if (ts.isPropertyAccessExpression(callee)) {
        const method = callee.name.text;
        if (method === 'forEach' && expression.arguments.length >= 1) {
          const callback = this.resolveCallback(expression.arguments[0], scope, info);
          if (!callback) this.fail('forEach callback must be a function');
          const list = this.compileValue(callee.expression, scope, info);
          const itemId = this.locals++;
          const indexId = this.locals++;
          const callbackScope = new AutoScope(callback.closure || callback.module.scope);
          this.bindCallbackParameters(callback.node, callbackScope, callback.module,
            [{ kind: 'value', value: { $: 'local', id: itemId } },
             { kind: 'value', value: { $: 'local', id: indexId } }]);
          const bodyStatements = ts.isBlock(callback.node.body) ? callback.node.body.statements : null;
          if (!bodyStatements) this.fail('forEach callback must have a block body');
          const loopCtx = { buffers: ctx.buffers.slice() };
          const result = this.compileTemplateProcessBody(bodyStatements, callbackScope, callback.module, loopCtx, ctx.buffers);
          if (result.returned !== null) this.fail('Returning from forEach callback is unsupported');
          if (!result.deltas.size) return;
          const each = { k: 'each', list, item: itemId, index: indexId, body: null };
          if (result.deltas.size === 1) {
            const [buffer, body] = result.deltas.entries().next().value;
            each.body = body;
            buffer.items.push(each);
            return;
          }
          this.fail('forEach callback mutates multiple template buffers');
          return;
        }
        if (method === 'push' || method === 'unshift') {
          const object = this.unwrap(callee.expression);
          if (ts.isIdentifier(object)) {
            const raw = scope.lookup(object.text);
            const binding = raw && this.deref(raw);
            if (binding && binding.kind === 'templates' && binding.buffer) {
              const added = [];
              for (const argument of expression.arguments) {
                if (ts.isSpreadElement(argument)) {
                  this.appendTemplates(added, this.compileTemplates(argument.expression, scope, info));
                } else {
                  this.appendTemplates(added, this.compileTemplates(argument, scope, info));
                }
              }
              if (method === 'push') binding.items.push(...added);
              else binding.items.unshift(...added);
              return;
            }
          }
        }
      }
    }
    this.fail('Unsupported expression statement in template function: ' + expression.getText() + ' in ' + info.id);
  }

  bindCallbackParameters(fn, scope, info, argBindings) {
    const params = fn.parameters || [];
    for (let i = 0; i < params.length; i++) {
      const param = params[i];
      if (param.dotDotDotToken) this.fail('Rest callback parameters are not lowered automatically');
      const arg = argBindings[i] || { kind: 'value', value: { $: 'missing' } };
      if (ts.isIdentifier(param.name)) {
        if (param.initializer) {
          scope.set(param.name.text, {
            kind: 'paramDefault', arg, defaultValue: param.initializer,
            defaultScope: scope, module: info, resolved: undefined
          });
        } else {
          scope.set(param.name.text, arg);
        }
      } else {
        const base = this.bindingValue(arg);
        this.bindPatternFromExpression(param.name, base, scope, info, false);
      }
    }
  }

  compileNodeTemplate(type, args, scope, info) {
    const template = {
      k: 'node', type, key: '', class: '', style: {}, props: {}, events: {}, meta: {}, children: []
    };
    let initNode = null;
    let childStart = 0;
    if (type === 'text' && args.length) {
      const first = this.unwrap(args[0]);
      if (!ts.isObjectLiteralExpression(first) && args.length === 1
          && (ts.isStringLiteral(first) || ts.isNumericLiteral(first) || ts.isNoSubstitutionTemplateLiteral(first)
              || ts.isTemplateExpression(first) || ts.isIdentifier(first) || ts.isCallExpression(first)
              || ts.isBinaryExpression(first) || ts.isConditionalExpression(first)
              || ts.isPropertyAccessExpression(first) || ts.isElementAccessExpression(first))) {
        template.props.text = this.compileValue(args[0], scope, info);
        return template;
      }
    }
    if (args.length) {
      const first = this.unwrap(args[0]);
      if (ts.isObjectLiteralExpression(first)) {
        initNode = args[0];
        childStart = 1;
      } else if (first.kind === ts.SyntaxKind.NullKeyword) {
        childStart = 1;
      } else if (first.kind === ts.SyntaxKind.TrueKeyword || first.kind === ts.SyntaxKind.FalseKeyword) {
        this.fail('Unsupported node initializer');
      } else {
        if (type === 'text') {
          if (args.length === 1) {
            template.props.text = this.compileValue(args[0], scope, info);
            return template;
          }
          this.fail('Unsupported ui.text initializer');
        }
        if (type === 'image' || type === 'svg') {
          if (args.length === 1 && (ts.isStringLiteral(first) || ts.isNoSubstitutionTemplateLiteral(first)
              || ts.isTemplateExpression(first) || ts.isBinaryExpression(first)
              || ts.isIdentifier(first) || ts.isPropertyAccessExpression(first)
              || ts.isCallExpression(first) || ts.isConditionalExpression(first))) {
            let objectInit = null;
            try {
              const value = this.compileValue(args[0], scope, info);
              if (value && typeof value === 'object' && !Array.isArray(value) && typeof value.$ !== 'string') {
                objectInit = value;
              }
            } catch (ignored) {
              objectInit = null;
            }
            if (objectInit) {
              const state = this.newNodeState();
              for (const [key, value] of Object.entries(objectInit)) {
                this.applyNodeProperty(type, state, key, value, null, scope, info);
              }
              this.finishNodeTemplate(template, state, [], scope, info);
              return template;
            }
            template.props.asset = this.compileValue(args[0], scope, info);
            return template;
          }
          this.fail('Unsupported image/svg initializer');
        }
        let value = null;
        try {
          value = this.compileValue(args[0], scope, info);
        } catch (ignored) {
          value = null;
        }
        if (value && typeof value === 'object' && !Array.isArray(value) && typeof value.$ !== 'string') {
          const state = this.newNodeState();
          for (const [key, entry] of Object.entries(value)) {
            this.applyNodeProperty(type, state, key, entry, null, scope, info);
          }
          const children = [];
          for (let i = 1; i < args.length; i++) {
            if (ts.isSpreadElement(args[i])) this.fail('Unsupported node argument spread');
            this.appendTemplates(children, this.compileTemplates(args[i], scope, info));
          }
          if (args.length > 1) state.children = children;
          this.finishNodeTemplate(template, state, state.children, scope, info);
          return template;
        }
        this.fail('Unsupported node initializer');
      }
    }
    const state = this.newNodeState();
    let hasExplicitChildren = false;
    if (initNode) {
      const entries = this.collectInitEntries(initNode, scope, info);
      for (const entry of entries) {
        if (entry.key === 'children') {
          hasExplicitChildren = true;
          if (entry.valueNode) {
            state.children = this.compileTemplates(entry.valueNode, scope, info);
          } else {
            this.fail('Dynamic children map cannot be lowered automatically');
          }
          continue;
        }
        const value = entry.valueNode
          ? this.compileValue(entry.valueNode, scope, info)
          : entry.value;
        this.applyNodeProperty(type, state, entry.key, value, entry.valueNode, scope, info);
      }
    }
    if (type === 'vector' && !state.style.has('overflow')) state.style.set('overflow', 'hidden');
    if (args.length > childStart) {
      let handled = false;
      if (type === 'text' && state.props.has('text')) {
        state.children = [];
        handled = true;
      } else if (type === 'text' && !hasExplicitChildren) {
        const rest = args.slice(childStart);
        const primitive = rest.every(argument => !ts.isSpreadElement(argument)
          && !this.looksLikeTemplate(argument, scope, info) && !this.isTemplateSource(argument, scope));
        if (primitive) {
          const parts = [];
          for (const argument of rest) {
            const value = this.compileValue(argument, scope, info);
            parts.push({ $: 'select', args: [
              { $: 'present', args: [value] }, { $: 'str', args: [value] }, ''
            ] });
          }
          state.props.set('text', parts.length === 1 ? parts[0] : { $: 'concat', args: parts });
          state.children = [];
          handled = true;
        }
      }
      if (!handled) {
        const children = [];
        for (let i = childStart; i < args.length; i++) {
          if (ts.isSpreadElement(args[i])) this.fail('Unsupported node argument spread');
          this.appendTemplates(children, this.compileTemplates(args[i], scope, info));
        }
        state.children = children;
      }
    }
    this.finishNodeTemplate(template, state, state.children, scope, info);
    return template;
  }

  newNodeState() {
    return {
      style: new Map(), props: new Map(), events: new Map(), meta: new Map(),
      styleExpr: [], propsExpr: [], eventsExpr: [], metaExpr: [],
      classValues: [], classNameValues: [], keyValue: null, children: []
    };
  }

  collectInitEntries(node, scope, info) {
    node = this.unwrap(node);
    if (ts.isObjectLiteralExpression(node)) {
      const out = [];
      for (const property of node.properties) {
        if (ts.isSpreadAssignment(property)) {
          const spread = this.unwrap(property.expression);
          if (ts.isObjectLiteralExpression(spread)) {
            for (const entry of this.collectInitEntries(spread, scope, info)) out.push(entry);
            continue;
          }
          let value = null;
          try { value = this.compileValue(property.expression, scope, info); } catch (ignored) { value = null; }
          const entries = value ? this.entriesFromDescriptor(value) : null;
          if (!entries) this.fail('Dynamic object spread is not lowered automatically');
          for (const entry of entries) out.push(entry);
          continue;
        }
        if (ts.isPropertyAssignment(property)) {
          if (!ts.isIdentifier(property.name) && !ts.isStringLiteral(property.name)
              && !ts.isNumericLiteral(property.name) && !ts.isNoSubstitutionTemplateLiteral(property.name)) {
            this.fail('Computed object key');
          }
          out.push({ key: property.name.text, valueNode: property.initializer, value: null });
          continue;
        }
        if (ts.isShorthandPropertyAssignment(property)) {
          out.push({ key: property.name.text, valueNode: property.name, value: null });
          continue;
        }
        this.fail('Unsupported object property');
      }
      return out;
    }
    const value = this.compileValue(node, scope, info);
    const entries = this.entriesFromDescriptor(value);
    if (!entries) this.fail('Node initializer must resolve to a plain object');
    return entries;
  }

  entriesFromDescriptor(value) {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
    if (typeof value.$ !== 'string') {
      const out = [];
      for (const [key, entry] of Object.entries(value)) {
        out.push({ key, valueNode: null, value: entry });
      }
      return out;
    }
    if (value.$ === 'merge') {
      const out = [];
      for (const arg of value.args || []) {
        const entries = this.entriesFromDescriptor(arg);
        if (!entries) return null;
        for (const entry of entries) out.push(entry);
      }
      return out;
    }
    if (value.$ === 'select' && Array.isArray(value.args) && value.args.length === 3) {
      const whenTrue = this.entriesFromDescriptor(value.args[1]);
      const whenFalse = this.entriesFromDescriptor(value.args[2]);
      if (!whenTrue || !whenFalse) return null;
      const trueMap = new Map(whenTrue.map(entry => [entry.key, entry]));
      const falseMap = new Map(whenFalse.map(entry => [entry.key, entry]));
      const keys = [];
      for (const entry of whenTrue) if (!keys.includes(entry.key)) keys.push(entry.key);
      for (const entry of whenFalse) if (!keys.includes(entry.key)) keys.push(entry.key);
      const out = [];
      for (const key of keys) {
        const a = trueMap.get(key);
        const b = falseMap.get(key);
        if ((a && a.valueNode) || (b && b.valueNode)) return null;
        const valueA = a ? a.value : { $: 'missing' };
        const valueB = b ? b.value : { $: 'missing' };
        if (a && a.value && a.value.$ === 'missing' && b && b.value && b.value.$ === 'missing') continue;
        out.push({ key, valueNode: null, value: { $: 'select', args: [value.args[0], valueA, valueB] } });
      }
      return out;
    }
    return null;
  }

  applyNodeProperty(type, state, key, value, valueNode, scope, info) {
    if (key === 'type') return;
    if (key === 'key') { state.keyValue = value; return; }
    if (key === 'class') { state.classValues.push(value); return; }
    if (key === 'className') { state.classNameValues.push(value); return; }
    if (key === 'style' || key === 'props' || key === 'events' || key === 'meta') {
      const target = state[key === 'style' ? 'style' : key === 'props' ? 'props' : key === 'events' ? 'events' : 'meta'];
      const exprKey = key + 'Expr';
      if (value && typeof value === 'object' && !Array.isArray(value) && typeof value.$ !== 'string') {
        for (const [k, v] of Object.entries(value)) {
          const entryKey = key === 'style' ? this.canonicalStyleKey(k) : k;
          if (v === null || v === undefined) continue;
          target.set(entryKey, v);
        }
      } else if (value === null || value === undefined) {
        return;
      } else if (typeof value === 'object' && typeof value.$ === 'string') {
        if (value.$ === 'missing') return;
        state[exprKey].push(value);
      } else if (key === 'events') {
        target.set(key, value);
      } else {
        this.fail('Node ' + key + ' must be an object');
      }
      return;
    }
    if (key === 'children') return;
    const eventName = this.eventAliases.get(key);
    if (eventName) {
      state.events.set(eventName, value);
      return;
    }
    if (this.promoted.has(key)) {
      let styleKey = this.promoted.get(key);
      if (key === 'align' && type === 'text') {
        styleKey = 'textAlign';
      }
      styleKey = this.canonicalStyleKey(styleKey);
      state.style.set(styleKey, value);
      return;
    }
    if (this.reserved.has(key)) return;
    state.props.set(key, value && typeof value === 'object' && value.$ === 'missing' ? null : value);
  }

  canonicalStyleKey(key) {
    return this.styleAliases.get(key) || key;
  }

  finishNodeTemplate(template, state, children, scope, info) {
    if (state.keyValue !== null) template.key = state.keyValue;
    const classes = [];
    for (const value of state.classNameValues) classes.push(value);
    for (const value of state.classValues) classes.push(value);
    if (classes.length === 1) template.class = classes[0];
    else if (classes.length > 1) template.class = { $: 'cls', args: classes };
    template.style = this.combineMapField(state.style, state.styleExpr);
    template.props = this.combineMapField(state.props, state.propsExpr);
    template.events = this.combineMapField(state.events, state.eventsExpr);
    template.meta = this.combineMapField(state.meta, state.metaExpr);
    if (template.type === 'svg' && template.props && typeof template.props === 'object'
        && typeof template.props.$ !== 'string' && !('assetType' in template.props) && !('kind' in template.props)) {
      template.props.assetType = 'svg';
    }
    template.children = children;
  }

  combineMapField(entries, expressions) {
    const map = {};
    for (const [key, value] of entries) {
      if (value === undefined) continue;
      map[key] = value;
    }
    const hasMap = entries.size > 0;
    const parts = [];
    if (hasMap) parts.push(map);
    for (const expression of expressions) parts.push(expression);
    if (!parts.length) return {};
    if (parts.length === 1) return parts[0];
    return { $: 'merge', args: parts };
  }

  compileUiWrappedNode(name, args, scope, info) {
    const entries = args.length ? this.collectInitEntries(args[0], scope, info) : [];
    const findLast = (key) => {
      for (let i = entries.length - 1; i >= 0; i--) if (entries[i].key === key) return entries[i];
      return null;
    };
    const has = (key) => findLast(key) !== null;
    const entryValue = (key) => {
      const entry = findLast(key);
      if (!entry) return null;
      return entry.valueNode ? this.compileValue(entry.valueNode, scope, info) : entry.value;
    };
    const resolveDefault = (expr, fallback) => {
      if (expr && typeof expr === 'object' && !Array.isArray(expr) && expr.$ === 'missing') return fallback;
      if (expr === null || (typeof expr !== 'object')) return expr;
      if (expr && typeof expr === 'object' && typeof expr.$ !== 'string') return expr;
      return { $: 'default', args: [expr, fallback] };
    };
    const defaulted = (key, fallback) => resolveDefault(entryValue(key), fallback);
    const coalesce = (a, b) => {
      if (a && typeof a === 'object' && !Array.isArray(a) && a.$ === 'missing') return b;
      if (a === null || (typeof a !== 'object')) return a;
      if (a && typeof a === 'object' && typeof a.$ !== 'string') return a;
      return { $: 'coalesce', args: [a, b] };
    };
    const restEntries = (named) => entries.filter(entry => !named.has(entry.key));
    const styleValue = (base, explicitKey = 'style') => {
      const explicit = entryValue(explicitKey);
      if (!explicit || (typeof explicit === 'object' && explicit.$ === 'missing')) return base;
      const explicitEntries = this.entriesFromDescriptor(explicit);
      if (explicitEntries) {
        const merged = { ...base };
        for (const entry of explicitEntries) {
          if (entry.valueNode) return { $: 'merge', args: [base, explicit] };
          if (entry.value && typeof entry.value === 'object' && entry.value.$ === 'missing') continue;
          merged[entry.key] = entry.value;
        }
        return merged;
      }
      return { $: 'merge', args: [base, explicit] };
    };
    const baseTemplateEntries = (keyValue, className, style, childrenMarker) => {
      const out = [];
      out.push({ key: 'key', value: keyValue });
      if (className !== undefined && className !== '') out.push({ key: 'class', value: className });
      if (style !== undefined) out.push({ key: 'style', value: style });
      if (childrenMarker !== undefined) out.push({ key: 'children', value: childrenMarker });
      return out;
    };
    const shapeWrappers = {
      roundedRect: {
        shape: 'rounded',
        named: ['key', 'x', 'y', 'w', 'h', 'radius', 'r', 'fill', 'stroke', 'strokeWidth', 'class', 'style'],
        fields: [['fill', null], ['stroke', null], ['strokeWidth', 0]]
      },
      roundedGradient: {
        shape: 'rounded-gradient',
        named: ['key', 'x', 'y', 'w', 'h', 'radius', 'r', 'startColor', 'endColor', 'angle', 'class', 'style'],
        fields: [['startColor', null], ['endColor', null], ['angle', 90]]
      },
      roundedGradientQuad: {
        shape: 'rounded-gradient-quad',
        named: ['key', 'x', 'y', 'w', 'h', 'radius', 'r', 'topLeftColor', 'topRightColor',
          'bottomRightColor', 'bottomLeftColor', 'class', 'style'],
        fields: [['topLeftColor', null], ['topRightColor', null], ['bottomRightColor', null], ['bottomLeftColor', null]]
      },
      roundedStrokeGradient: {
        shape: 'rounded-stroke-gradient',
        named: ['key', 'x', 'y', 'w', 'h', 'radius', 'r', 'thickness', 'startColor', 'endColor',
          'angle', 'class', 'style'],
        fields: [['thickness', 1], ['startColor', null], ['endColor', null], ['angle', 90]]
      },
      roundedShadow: {
        shape: 'rounded-shadow',
        named: ['key', 'x', 'y', 'w', 'h', 'radius', 'r', 'softness', 'spread', 'color', 'class', 'style'],
        fields: [['softness', 8], ['spread', 12], ['color', '#00000000']]
      },
      roundedSoftShadow: {
        shape: 'rounded-soft-shadow',
        named: ['key', 'x', 'y', 'w', 'h', 'radius', 'r', 'blur', 'innerAlpha', 'color', 'class', 'style'],
        fields: [['blur', 8], ['innerAlpha', 0.18], ['color', '#00000000']]
      },
      roundedGlow: {
        shape: 'rounded-glow',
        named: ['key', 'x', 'y', 'w', 'h', 'radius', 'r', 'softness', 'glow', 'color', 'class', 'style'],
        fields: [['softness', 0], ['glow', 8], ['color', '#00000000']]
      },
      radialGlow: {
        shape: 'radial-glow-masked',
        named: ['key', 'x', 'y', 'w', 'h', 'radius', 'r', 'glowRadius', 'cx', 'cy', 'color', 'class', 'style'],
        fields: [['glowRadius', 32], ['color', '#00000000']]
      }
    };
    if (name === 'box') {
      const out = [{ key: 'shape', value: 'box' }, ...entries];
      return this.buildWrappedTemplate('shape', out, scope, info);
    }
    if (name === 'rounded') {
      const inits = args.length ? this.collectInitEntries(args[0], scope, info) : [];
      const lookup = (key) => {
        for (let i = inits.length - 1; i >= 0; i--) if (inits[i].key === key) return inits[i];
        return null;
      };
      const out = [];
      for (const entry of inits) {
        if (['x', 'y', 'width', 'height', 'w', 'h', 'radius', 'r'].includes(entry.key)) continue;
        out.push(entry);
      }
      const x = lookup('x') ? (lookup('x').valueNode ? this.compileValue(lookup('x').valueNode, scope, info) : lookup('x').value) : 0;
      const y = lookup('y') ? (lookup('y').valueNode ? this.compileValue(lookup('y').valueNode, scope, info) : lookup('y').value) : 0;
      const w = lookup('width') || lookup('w');
      const h = lookup('height') || lookup('h');
      const width = w ? (w.valueNode ? this.compileValue(w.valueNode, scope, info) : w.value) : 0;
      const height = h ? (h.valueNode ? this.compileValue(h.valueNode, scope, info) : h.value) : 0;
      const radiusEntry = lookup('radius') || lookup('r');
      const radius = radiusEntry ? (radiusEntry.valueNode ? this.compileValue(radiusEntry.valueNode, scope, info) : radiusEntry.value) : 0;
      out.unshift({ key: 'shape', value: 'box' });
      if (x !== 0) out.push({ key: 'vectorX', value: x });
      if (y !== 0) out.push({ key: 'vectorY', value: y });
      if (width !== 0) out.push({ key: 'vectorWidth', value: width });
      if (height !== 0) out.push({ key: 'vectorHeight', value: height });
      const corner = { kind: 'rounded', radius, radiusX: radius, radiusY: radius };
      out.push({ key: 'corners', value: { tl: corner, tr: corner, br: corner, bl: corner } });
      return this.buildWrappedTemplate('shape', out, scope, info);
    }
    if (name === 'chamfered') {
      const inits = args.length ? this.collectInitEntries(args[0], scope, info) : [];
      const out = [];
      for (const entry of inits) {
        if (entry.key === 'cut' || entry.key === 'chamfer' || entry.key === 'corners') continue;
        out.push(entry);
      }
      let cut = 0;
      for (let i = inits.length - 1; i >= 0; i--) {
        if (inits[i].key === 'cut' || inits[i].key === 'chamfer') {
          cut = inits[i].valueNode ? this.compileValue(inits[i].valueNode, scope, info) : inits[i].value;
          break;
        }
      }
      out.unshift({ key: 'shape', value: 'box' });
      const corner = { kind: 'chamfered', cut, cutX: cut, cutY: cut };
      out.push({ key: 'corners', value: { tl: corner, tr: corner, br: corner, bl: corner } });
      return this.buildWrappedTemplate('shape', out, scope, info);
    }
    if (name === 'circle') {
      const out = [...entries];
      if (!has('shape')) out.push({ key: 'shape', value: 'circle' });
      return this.buildWrappedTemplate('shape', out, scope, info);
    }
    if (name === 'point') {
      const inits = [...entries];
      const find = (key) => {
        for (let i = inits.length - 1; i >= 0; i--) if (inits[i].key === key) return inits[i];
        return null;
      };
      const xEntry = find('x'), cxEntry = find('cx');
      const yEntry = find('y'), cyEntry = find('cy');
      const val = (entry) => entry ? (entry.valueNode ? this.compileValue(entry.valueNode, scope, info) : entry.value) : null;
      const out = [];
      for (const entry of inits) {
        if (entry.key === 'x' || entry.key === 'y') continue;
        out.push(entry);
      }
      if (!cxEntry) out.push({ key: 'cx', value: xEntry ? val(xEntry) : 0 });
      if (!cyEntry) out.push({ key: 'cy', value: yEntry ? val(yEntry) : 0 });
      if (!has('shape')) out.push({ key: 'shape', value: 'circle' });
      if (!has('radius')) {
        if (has('r')) out.push({ key: 'radius', value: entryValue('r') });
        else out.push({ key: 'radius', value: 2 });
      }
      return this.buildWrappedTemplate('shape', out, scope, info);
    }
    if (name === 'rect' || name === 'bar') {
      const xEntry = findLast('x') || findLast('cx');
      const yEntry = findLast('y');
      const wEntry = findLast('width') || findLast('w');
      const hEntry = findLast('height') || findLast('h');
      const val = (entry, def) => entry ? (entry.valueNode ? this.compileValue(entry.valueNode, scope, info) : entry.value) : def;
      const x = val(xEntry, 0), y = val(yEntry, 0), w = val(wEntry, 0), h = val(hEntry, 0);
      const out = [];
      for (const entry of entries) {
        if (['x', 'y', 'width', 'height', 'w', 'h', 'cx'].includes(entry.key)) continue;
        out.push(entry);
      }
      if (!has('shape')) out.push({ key: 'shape', value: 'rect' });
      if (!has('vectorX')) out.push({ key: 'vectorX', value: x });
      if (!has('vectorY')) out.push({ key: 'vectorY', value: y });
      if (!has('vectorWidth')) out.push({ key: 'vectorWidth', value: w });
      if (!has('vectorHeight')) out.push({ key: 'vectorHeight', value: h });
      return this.buildWrappedTemplate('shape', out, scope, info);
    }
    if (name === 'plot') {
      const named = new Set(['xDomain', 'yDomain', 'viewBox']);
      const xEntry = findLast('xDomain'), yEntry = findLast('yDomain'), viewBoxEntry = findLast('viewBox');
      const arrayValue = (entry, fallback) => {
        if (!entry) return fallback;
        return entry.valueNode ? this.compileValue(entry.valueNode, scope, info) : entry.value;
      };
      const xDomain = arrayValue(xEntry, [0, 1]);
      const yDomain = arrayValue(yEntry, [0, 1]);
      const at = (value, index, fallback) => {
        if (Array.isArray(value)) return index < value.length ? value[index] : fallback;
        return { $: 'get', args: [value, index] };
      };
      const minX = at(xDomain, 0, 0), maxX = at(xDomain, 1, 1);
      const minY = at(yDomain, 0, 0), maxY = at(yDomain, 1, 1);
      const viewBox = viewBoxEntry
        ? (viewBoxEntry.valueNode ? this.compileValue(viewBoxEntry.valueNode, scope, info) : viewBoxEntry.value)
        : [minX, minY,
          { $: 'max', args: [1e-9, { $: 'sub', args: [maxX, minX] }] },
          { $: 'max', args: [1e-9, { $: 'sub', args: [maxY, minY] }] }];
      const out = [
        { key: 'yAxis', value: 'up' },
        { key: 'preserveAspectRatio', value: 'none' }
      ];
      if (!has('overflow')) out.push({ key: 'overflow', value: 'hidden' });
      for (const entry of restEntries(named)) out.push(entry);
      out.push({ key: 'viewBox', value: viewBox });
      const children = [];
      for (let i = 1; i < args.length; i++) {
        if (ts.isSpreadElement(args[i])) {
          this.appendTemplates(children, this.compileTemplates(args[i].expression, scope, info));
        } else {
          this.appendTemplates(children, this.compileTemplates(args[i], scope, info));
        }
      }
      return this.buildWrappedTemplate('vector', out, scope, info, children);
    }
    if (name === 'line' || name === 'polyline' || name === 'spline' || name === 'area') {
      const out = entries.slice();
      const x1 = defaulted('x1', 0), y1 = defaulted('y1', 0), x2 = defaulted('x2', 0), y2 = defaulted('y2', 0);
      if (name === 'line' && !has('points')) out.push({ key: 'points', value: [x1, y1, x2, y2] });
      if (!has('curve')) out.push({ key: 'curve', value: name === 'spline' ? 'spline' : 'linear' });
      if (!has('strokeWidth')) out.push({ key: 'strokeWidth', value: 1 });
      if (name === 'area' && !has('area')) out.push({ key: 'area', value: true });
      return this.buildWrappedTemplate('path', out, scope, info);
    }
    if (Object.prototype.hasOwnProperty.call(shapeWrappers, name)) {
      const def = shapeWrappers[name];
      const named = new Set(def.named);
      const x = defaulted('x', 0), y = defaulted('y', 0), w = defaulted('w', 0), h = defaulted('h', 0);
      const baseStyle = { position: 'absolute', left: x, top: y, width: w, height: h };
      const style = styleValue(baseStyle);
      const radius = has('r') ? coalesce(entryValue('r'), defaulted('radius', 0)) : defaulted('radius', 0);
      const key = has('key') ? entryValue('key') : '';
      const className = has('class') ? entryValue('class') : '';
      const out = [];
      out.push({ key: 'shape', value: def.shape });
      out.push(...baseTemplateEntries(key, className, style));
      out.push({ key: 'radius', value: radius });
      for (const [field, defVal] of def.fields) {
        if (field === 'color' && (name === 'roundedShadow' || name === 'roundedSoftShadow'
            || name === 'roundedGlow' || name === 'radialGlow')) {
          const color = defaulted('color', defVal);
          out.push({ key: 'color', value: color });
          out.push({ key: 'fill', value: color });
          continue;
        }
        if (has(field)) out.push({ key: field, value: entryValue(field) });
        else if (defVal !== null) out.push({ key: field, value: defVal });
      }
      if (name === 'radialGlow') {
        const cx = has('cx') ? entryValue('cx') : { $: 'mul', args: [w, 0.5] };
        const cy = has('cy') ? entryValue('cy') : { $: 'mul', args: [h, 0.5] };
        out.push({ key: 'cx', value: cx });
        out.push({ key: 'cy', value: cy });
      }
      for (const entry of restEntries(named)) out.push(entry);
      return this.buildWrappedTemplate('shape', out, scope, info);
    }
    if (name === 'clippedText') {
      const key = has('key') ? entryValue('key') : '';
      const text = defaulted('text', '');
      const x = defaulted('x', 0), y = defaulted('y', 0);
      const w = defaulted('w', 0), h = defaulted('h', 0);
      const textClass = defaulted('textClass', '');
      const color = defaulted('color', '');
      const measuredWidth = has('measuredWidth') ? entryValue('measuredWidth') : w;
      const fadeWidth = defaulted('fadeWidth', 16);
      const scrollTime = defaulted('scrollTime', 0);
      const scrollDelay = defaulted('scrollDelay', 1.0);
      const scrollSpeed = defaulted('scrollSpeed', 18);
      const fade = defaulted('fade', true);
      const centerWhenFits = defaulted('centerWhenFits', false);
      const safeW = { $: 'max', args: [0, w] };
      const measured = { $: 'uiNum', args: [measuredWidth, safeW] };
      const fadeW = { $: 'uiNum', args: [fadeWidth, 16] };
      const overflow = { $: 'gt', args: [measured, { $: 'add', args: [safeW, 1] }] };
      const offset = {
        $: 'select', args: [
          overflow,
          {
            $: 'min', args: [
              { $: 'max', args: [0, { $: 'sub', args: [measured, { $: 'max', args: [0, { $: 'sub', args: [safeW, { $: 'mul', args: [fadeW, 0.35] }] }] }] }] },
              { $: 'mul', args: [
                { $: 'sub', args: [{ $: 'uiNum', args: [scrollTime, 0] }, { $: 'uiNum', args: [scrollDelay, 1.0] }] },
                { $: 'uiNum', args: [scrollSpeed, 18] }
              ] }
            ]
          },
          0
        ]
      };
      const centered = { $: 'and', args: [{ $: 'strictEq', args: [centerWhenFits, true] }, { $: 'not', args: [overflow] }] };
      const fadeActive = { $: 'and', args: [{ $: 'strictEq', args: [fade, true] }, overflow] };
      const textStyle = {
        position: 'absolute', left: 0, top: 0, width: safeW, height: h,
        textAlign: { $: 'select', args: [centered, 'center', { $: 'missing' }] }
      };
      const textEntries = [
        { key: 'key', value: key },
        { key: 'text', value: { $: 'or', args: [text, ''] } },
        { key: 'color', value: color },
        { key: 'class', value: textClass },
        { key: 'style', value: textStyle },
        { key: 'textOffsetX', value: { $: 'neg', args: [offset] } },
        { key: 'textFade', value: fadeActive },
        { key: 'fadeLeft', value: { $: 'select', args: [{ $: 'gt', args: [offset, 0.5] }, fadeW, 0] } },
        { key: 'fadeRight', value: { $: 'select', args: [fadeActive, fadeW, 0] } }
      ];
      const textTemplate = this.buildWrappedTemplate('text', textEntries, scope, info);
      const clipEntries = [
        { key: 'key', value: { $: 'concat', args: [key, ':clip'] } },
        { key: 'style', value: { position: 'absolute', left: x, top: y, width: safeW, height: h, overflow: 'hidden' } }
      ];
      return this.buildWrappedTemplate('stack', clipEntries, scope, info, [textTemplate]);
    }
    if (name === 'clip') {
      const named = new Set(['key', 'x', 'y', 'w', 'h', 'class', 'style', 'children']);
      const x = defaulted('x', 0), y = defaulted('y', 0), w = defaulted('w', 0), h = defaulted('h', 0);
      const baseStyle = { position: 'absolute', left: x, top: y, width: w, height: h, overflow: 'hidden' };
      const style = styleValue(baseStyle);
      const key = has('key') ? entryValue('key') : '';
      const className = has('class') ? entryValue('class') : '';
      const childrenEntry = findLast('children');
      let childrenTemplates = [];
      if (childrenEntry && childrenEntry.valueNode) {
        childrenTemplates = this.compileTemplates(childrenEntry.valueNode, scope, info);
      } else if (childrenEntry) {
        this.fail('Dynamic clip children map cannot be lowered automatically');
      }
      const out = [];
      out.push(...baseTemplateEntries(key, className, style));
      for (const entry of restEntries(named)) out.push(entry);
      return this.buildWrappedTemplate('stack', out, scope, info, childrenTemplates);
    }
    this.fail('Unsupported ui helper ' + name);
  }

  buildWrappedTemplate(type, entries, scope, info, childTemplates = null) {
    const template = { k: 'node', type, key: '', class: '', style: {}, props: {}, events: {}, meta: {}, children: [] };
    const state = this.newNodeState();
    for (const entry of entries) {
      if (entry.key === 'children') {
        if (entry.valueNode) state.children = this.compileTemplates(entry.valueNode, scope, info);
        continue;
      }
      const value = entry.valueNode ? this.compileValue(entry.valueNode, scope, info) : entry.value;
      this.applyNodeProperty(type, state, entry.key, value, entry.valueNode, scope, info);
    }
    const children = childTemplates !== null ? childTemplates : state.children;
    this.finishNodeTemplate(template, state, children, scope, info);
    return template;
  }

  uiPathOf(node, scope) {
    node = this.unwrap(node);
    if (!node) return null;
    if (ts.isIdentifier(node)) {
      const binding = scope.lookup(node.text);
      if (!binding) return null;
      let resolved;
      try { resolved = this.deref(binding); } catch (ignored) { return null; }
      if (resolved && resolved.kind === 'uiNamespace') return [];
      if (resolved && resolved.kind === 'builtin') return resolved.path.slice();
      if (resolved && resolved.kind === 'builtinNamespace') return resolved.path.slice();
      return null;
    }
    if (ts.isPropertyAccessExpression(node)) {
      const base = this.uiPathOf(node.expression, scope);
      if (!base) return null;
      const joined = base.join('.');
      if (joined === '') return [node.name.text];
      if (base.length === 1 && AUTO_UI_NAMESPACES.has(base[0])) return base.concat([node.name.text]);
      if (base.length > 1) return base.concat([node.name.text]);
      return base.concat([node.name.text]);
    }
    return null;
  }

  compileValue(node, scope, info) {
    if (!node) return { $: 'missing' };
    node = this.unwrap(node);
    if (!node) return { $: 'missing' };
    const path = this.pathOf(node, scope);
    if (path) {
      if (!path.length) this.fail('Context object cannot be used as a value');
      return { $: 'input', path };
    }
    switch (node.kind) {
      case ts.SyntaxKind.NumericLiteral: return Number(node.text);
      case ts.SyntaxKind.StringLiteral: return node.text;
      case ts.SyntaxKind.NoSubstitutionTemplateLiteral: return node.text;
      case ts.SyntaxKind.TrueKeyword: return true;
      case ts.SyntaxKind.FalseKeyword: return false;
      case ts.SyntaxKind.NullKeyword: return null;
      case ts.SyntaxKind.RegularExpressionLiteral: return null;
      default: break;
    }
    if (ts.isIdentifier(node)) {
      if (node.text === 'undefined') return { $: 'missing' };
      if (node.text === 'NaN') return { $: 'num', args: ['NaN'] };
      const raw = scope.lookup(node.text);
      if (!raw) this.fail('Unknown identifier ' + node.text);
      const binding = this.deref(raw);
      if (!binding) this.fail('Unknown identifier ' + node.text);
      if (binding.kind === 'uiNamespace' || binding.kind === 'builtinNamespace' || binding.kind === 'builtin'
          || binding.kind === 'function' || binding.kind === 'namespace' || binding.kind === 'unsupported') {
        this.fail('Identifier ' + node.text + ' cannot be used as a value');
      }
      if (binding.kind === 'templates') {
        this.fail('Template value ' + node.text + ' used as data in ' + info.id);
      }
      return this.bindingValue(binding);
    }
    if (ts.isTemplateExpression(node)) {
      const args = [node.head.text];
      for (const span of node.templateSpans) {
        args.push(this.compileValue(span.expression, scope, info));
        if (span.literal.text) args.push(span.literal.text);
      }
      if (args.length === 1) return args[0];
      return { $: 'concat', args };
    }
    if (ts.isObjectLiteralExpression(node)) return this.compileObjectValue(node, scope, info);
    if (ts.isArrayLiteralExpression(node)) return this.compileArrayValue(node, scope, info);
    if (ts.isPropertyAccessExpression(node)) {
      const memberBinding = this.resolveObjectMemberBinding(node, scope);
      if (memberBinding) {
        const resolved = this.deref(memberBinding);
        if (resolved && resolved.kind === 'object') this.fail('Object used as a value');
        return this.bindingValue(resolved);
      }
      const entity = this.resolveEntity(node, scope);
      if (entity) this.fail('Namespace or function member cannot be used as a value');
      const objectNode = this.unwrap(node.expression);
      if (ts.isIdentifier(objectNode) && objectNode.text === 'Math') {
        if (node.name.text === 'PI') return Math.PI;
        if (node.name.text === 'E') return Math.E;
        if (node.name.text === 'LN2') return Math.LN2;
        if (node.name.text === 'LN10') return Math.LN10;
        if (node.name.text === 'SQRT2') return Math.SQRT2;
      }
      let base;
      let baseStatic = null;
      const entityBase = this.resolveEntity(node.expression, scope);
      if (entityBase && entityBase.kind === 'unsupported') this.fail('Unsupported namespace member');
      base = this.compileValue(node.expression, scope, info);
      const key = node.name.text;
      if (key === 'length') {
        return { $: 'len', args: [base] };
      }
      if (base && typeof base === 'object' && !Array.isArray(base) && typeof base.$ !== 'string') {
        return Object.prototype.hasOwnProperty.call(base, key) ? base[key] : { $: 'missing' };
      }
      const result = { $: 'get', args: [base, key] };
      if (node.questionDotToken) {
        return { $: 'select', args: [{ $: 'present', args: [base] }, result, { $: 'missing' }] };
      }
      return result;
    }
    if (ts.isElementAccessExpression(node)) {
      const base = this.compileValue(node.expression, scope, info);
      const key = this.compileValue(node.argumentExpression, scope, info);
      if (base && typeof base === 'object' && !Array.isArray(base) && typeof base.$ !== 'string'
          && (typeof key === 'string' || typeof key === 'number')) {
        const keyText = String(key);
        if (Object.prototype.hasOwnProperty.call(base, keyText)) return base[keyText];
        return { $: 'missing' };
      }
      if (Array.isArray(base) && typeof key === 'number' && key >= 0 && key < base.length) return base[key];
      const result = { $: 'get', args: [base, key] };
      if (node.questionDotToken) {
        return { $: 'select', args: [{ $: 'present', args: [base] }, result, { $: 'missing' }] };
      }
      return result;
    }
    if (ts.isPrefixUnaryExpression(node)) {
      if (node.operator === ts.SyntaxKind.ExclamationToken) return { $: 'not', args: [this.compileValue(node.operand, scope, info)] };
      if (node.operator === ts.SyntaxKind.MinusToken) return { $: 'neg', args: [this.compileValue(node.operand, scope, info)] };
      if (node.operator === ts.SyntaxKind.PlusToken) return { $: 'plus', args: [this.compileValue(node.operand, scope, info)] };
      this.fail('Unsupported unary expression');
    }
    if (node.kind === ts.SyntaxKind.TypeOfExpression) {
      return { $: 'typeof', args: [this.compileValue(node.expression, scope, info)] };
    }
    if (node.kind === ts.SyntaxKind.VoidExpression) return { $: 'missing' };
    if (ts.isBinaryExpression(node)) return this.compileBinaryValue(node, scope, info);
    if (ts.isConditionalExpression(node)) {
      return {
        $: 'select', args: [
          this.compileValue(node.condition, scope, info),
          this.compileValue(node.whenTrue, scope, info),
          this.compileValue(node.whenFalse, scope, info)
        ]
      };
    }
    if (ts.isCallExpression(node)) return this.compileCallValue(node, scope, info);
    this.fail('Unsupported expression ' + ts.SyntaxKind[node.kind]);
  }

  compileBinaryValue(node, scope, info) {
    const op = node.operatorToken.kind;
    if (op === ts.SyntaxKind.CommaToken) return this.compileValue(node.right, scope, info);
    if (op === ts.SyntaxKind.AmpersandAmpersandToken) {
      const left = this.compileValue(node.left, scope, info);
      const truth = this.constantTruthiness(left);
      if (truth === false) return left;
      if (truth === true) return this.compileValue(node.right, scope, info);
      return { $: 'and', args: [left, this.compileValue(node.right, scope, info)] };
    }
    if (op === ts.SyntaxKind.BarBarToken) {
      const left = this.compileValue(node.left, scope, info);
      const truth = this.constantTruthiness(left);
      if (truth === true) return left;
      if (truth === false) return this.compileValue(node.right, scope, info);
      return { $: 'or', args: [left, this.compileValue(node.right, scope, info)] };
    }
    if (op === ts.SyntaxKind.QuestionQuestionToken) {
      const left = this.compileValue(node.left, scope, info);
      if (left === null || (typeof left === 'object' && !Array.isArray(left) && left.$ === 'missing')) {
        return this.compileValue(node.right, scope, info);
      }
      if (left !== null && (typeof left !== 'object' || Array.isArray(left) || typeof left.$ !== 'string')) {
        return left;
      }
      return { $: 'coalesce', args: [left, this.compileValue(node.right, scope, info)] };
    }
    const OPS = new Map([
      [ts.SyntaxKind.PlusToken, 'add'], [ts.SyntaxKind.MinusToken, 'sub'],
      [ts.SyntaxKind.AsteriskToken, 'mul'], [ts.SyntaxKind.SlashToken, 'div'],
      [ts.SyntaxKind.PercentToken, 'mod'], [ts.SyntaxKind.EqualsEqualsToken, 'eq'],
      [ts.SyntaxKind.ExclamationEqualsToken, 'neq'], [ts.SyntaxKind.EqualsEqualsEqualsToken, 'strictEq'],
      [ts.SyntaxKind.ExclamationEqualsEqualsToken, 'strictNeq'], [ts.SyntaxKind.LessThanToken, 'lt'],
      [ts.SyntaxKind.LessThanEqualsToken, 'lte'], [ts.SyntaxKind.GreaterThanToken, 'gt'],
      [ts.SyntaxKind.GreaterThanEqualsToken, 'gte'],
      [ts.SyntaxKind.AmpersandToken, 'bitAnd'], [ts.SyntaxKind.BarToken, 'bitOr'],
      [ts.SyntaxKind.CaretToken, 'bitXor'], [ts.SyntaxKind.LessThanLessThanToken, 'bitShl'],
      [ts.SyntaxKind.GreaterThanGreaterThanToken, 'bitShr'],
      [ts.SyntaxKind.GreaterThanGreaterThanGreaterThanToken, 'bitUshr']
    ]);
    const name = OPS.get(op);
    if (!name) this.fail('Unsupported binary operator');
    return { $: name, args: [this.compileValue(node.left, scope, info), this.compileValue(node.right, scope, info)] };
  }

  constantTruthiness(expr) {
    if (expr === null) return false;
    if (expr === undefined) return false;
    if (typeof expr === 'boolean' || typeof expr === 'number' || typeof expr === 'string') return Boolean(expr);
    if (typeof expr === 'object') {
      if (Array.isArray(expr)) return true;
      if (typeof expr.$ === 'string') {
        if (expr.$ === 'missing') return false;
        return null;
      }
      return true;
    }
    return null;
  }

  compileObjectValue(node, scope, info) {
    const parts = [];
    let current = {};
    let hasCurrent = false;
    const flush = () => {
      if (hasCurrent && Object.keys(current).length) parts.push(current);
      current = {};
      hasCurrent = false;
    };
    for (const property of node.properties) {
      if (ts.isSpreadAssignment(property)) {
        const value = this.compileValue(property.expression, scope, info);
        const entries = this.entriesFromDescriptor(value);
        if (entries) {
          hasCurrent = true;
          for (const entry of entries) {
            if (entry.valueNode) this.fail('Unsupported spread in object value');
            if (entry.value && typeof entry.value === 'object' && entry.value.$ === 'missing') continue;
            current[entry.key] = entry.value;
          }
          continue;
        }
        flush();
        parts.push(value);
        continue;
      }
      let key;
      let valueNode;
      if (ts.isPropertyAssignment(property)) {
        if (!ts.isIdentifier(property.name) && !ts.isStringLiteral(property.name)
            && !ts.isNumericLiteral(property.name) && !ts.isNoSubstitutionTemplateLiteral(property.name)) {
          this.fail('Computed object key');
        }
        key = property.name.text;
        valueNode = property.initializer;
      } else if (ts.isShorthandPropertyAssignment(property)) {
        key = property.name.text;
        valueNode = property.name;
      } else {
        this.fail('Unsupported object property');
      }
      const value = this.compileValue(valueNode, scope, info);
      if (value && typeof value === 'object' && value.$ === 'missing') continue;
      hasCurrent = true;
      current[key] = value;
    }
    flush();
    if (!parts.length) return {};
    if (parts.length === 1) return parts[0];
    return { $: 'merge', args: parts };
  }

  compileArrayValue(node, scope, info) {
    const out = [];
    for (const element of node.elements) {
      if (ts.isOmittedExpression(element)) { out.push(null); continue; }
      if (ts.isSpreadElement(element)) {
        const value = this.compileValue(element.expression, scope, info);
        if (Array.isArray(value)) {
          for (const item of value) out.push(item);
          continue;
        }
        this.fail('Dynamic array spread in value expression');
      }
      out.push(this.compileValue(element, scope, info));
    }
    return out;
  }

  compileCallValue(node, scope, info) {
    const callee = this.unwrap(node.expression);
    const optionalCall = !!node.questionDotToken;
    if (ts.isArrowFunction(callee) || ts.isFunctionExpression(callee)) {
      const fn = { kind: 'function', node: callee, module: info, closure: scope };
      const args = node.arguments.map(argument => this.makeCallArg(argument, scope, info));
      return this.invokeFunction(fn, args, 'value');
    }
    if (ts.isPropertyAccessExpression(callee)) {
      const objectNode = this.unwrap(callee.expression);
      const name = callee.name.text;
      let receiverObject = this.resolveCompileTimeObject(callee.expression, scope);
      if (!receiverObject && ts.isNewExpression(objectNode)) {
        receiverObject = this.instantiateNew(objectNode, scope, info);
      }
      if (receiverObject) {
        const method = receiverObject.methods.get(name);
        if (!method) this.fail('Unknown class method ' + name);
        const args = node.arguments.map(argument => this.makeCallArg(argument, scope, info));
        return this.invokeMethod(method, receiverObject, args, 'value');
      }
      const entity = this.resolveEntity(callee, scope);
      if (entity) {
        if (entity.kind === 'builtin') {
          if (entity.path[0] === 'num' || entity.path[0] === 'str' || entity.path[0] === 'bool'
              || entity.path[0] === 'clamp' || entity.path[0] === 'fmt' || entity.path[0] === 'cls'
              || entity.path[0] === 'style' || entity.path[0] === 'merge' || entity.path[0] === 'absolute'
              || entity.path[0] === 'inset' || entity.path[0] === 'abs' || entity.path[0] === 'prop'
              || entity.path[0] === 'arr' || entity.path[0] === 'withOpacity' || entity.path[0] === 'mixColor'
              || entity.path[0] === 'themeEffects' || entity.path[0] === 'color' || entity.path[0] === 'corner'
              || entity.path[0] === 'edge' || entity.path[0] === 'animate'
              || entity.path[0] === 'paint' || entity.path[0] === 'paintColor') {
            let result = this.compileBuiltinCall(entity.path, node.arguments, node, scope, info);
            if (optionalCall) result = { $: 'select', args: [{ $: 'present', args: [result] }, result, { $: 'missing' }] };
            return result;
          }
          this.fail('Unsupported ui helper ' + entity.path.join('.'));
        }
        if (entity.kind === 'function') {
          const args = node.arguments.map(argument => this.makeCallArg(argument, scope, info));
          let result = this.invokeFunction(entity, args, 'value');
          if (optionalCall) result = { $: 'select', args: [{ $: 'present', args: [result] }, result, { $: 'missing' }] };
          return result;
        }
        if (entity.kind === 'unsupported') this.fail('Unsupported imported function');
      }
      if (ts.isIdentifier(objectNode) && objectNode.text === 'Math') {
        if (!AUTO_MATH_METHODS.has(name)) this.fail('Unsupported Math method ' + name);
        const compiled = node.arguments.map(argument => this.compileValue(argument, scope, info));
        if (name === 'pow') return { $: 'pow', args: compiled.slice(0, 2) };
        if (name === 'sqrt') return { $: 'sqrt', args: compiled.slice(0, 1) };
        if (name === 'sin') return { $: 'sin', args: compiled.slice(0, 1) };
        if (name === 'cos') return { $: 'cos', args: compiled.slice(0, 1) };
        if (name === 'tan') return { $: 'tan', args: compiled.slice(0, 1) };
        if (name === 'trunc') return { $: 'trunc', args: compiled.slice(0, 1) };
        if (name === 'sign') return { $: 'sign', args: compiled.slice(0, 1) };
        return { $: name, args: compiled };
      }
      if (ts.isIdentifier(objectNode) && objectNode.text === 'Number') {
        if (name === 'parseInt') return this.compileBuiltinCall(['parseInt'], node.arguments, node, scope, info);
        if (name === 'parseFloat') {
          const value = node.arguments.length ? this.compileValue(node.arguments[0], scope, info) : { $: 'missing' };
          return { $: 'num', args: [value] };
        }
        if (name === 'isFinite') return { $: 'isFinite', args: [this.compileValue(node.arguments[0], scope, info)] };
        if (name === 'isNaN') return { $: 'isNaN', args: [this.compileValue(node.arguments[0], scope, info)] };
        if (name === 'isInteger') return { $: 'isInteger', args: [this.compileValue(node.arguments[0], scope, info)] };
        if (name === 'isSafeInteger') return { $: 'isSafeInteger', args: [this.compileValue(node.arguments[0], scope, info)] };
        this.fail('Unsupported Number method ' + name);
      }
      if (ts.isIdentifier(objectNode) && objectNode.text === 'Array') {
        if (name === 'isArray') return { $: 'isArray', args: [this.compileValue(node.arguments[0], scope, info)] };
        if (name === 'from') return { $: 'toList', args: [this.compileValue(node.arguments[0], scope, info)] };
        this.fail('Unsupported Array method ' + name);
      }
      if (objectNode.kind === ts.SyntaxKind.RegularExpressionLiteral && name === 'test') {
        const literal = objectNode.text;
        const slash = literal.lastIndexOf('/');
        const pattern = literal.slice(1, slash);
        const flags = literal.slice(slash + 1);
        const value = node.arguments.length ? this.compileValue(node.arguments[0], scope, info) : { $: 'missing' };
        return { $: 'regexTest', args: [value, pattern, flags] };
      }
      const receiver = this.compileValue(callee.expression, scope, info);
      if (name === 'map' || name === 'filter' || name === 'find' || name === 'findIndex'
          || name === 'some' || name === 'every' || name === 'flatMap' || name === 'reduce') {
        let result = this.compileCollectionCall(receiver, name, node.arguments, scope, info);
        if (callee.questionDotToken || node.questionDotToken) {
          result = { $: 'select', args: [{ $: 'present', args: [receiver] }, result, { $: 'missing' }] };
        }
        return result;
      }
      let result = this.compileMethodCall(receiver, name, node.arguments, scope, info, callee, node);
      if (callee.questionDotToken || node.questionDotToken) {
        result = { $: 'select', args: [{ $: 'present', args: [receiver] }, result, { $: 'missing' }] };
      }
      return result;
    }
    if (ts.isIdentifier(callee)) {
      const name = callee.text;
      if (name === 'String') {
        const arg = node.arguments.length ? this.compileValue(node.arguments[0], scope, info) : '';
        return { $: 'str', args: [arg] };
      }
      if (name === 'Number') {
        const arg = node.arguments.length ? this.compileValue(node.arguments[0], scope, info) : 0;
        return { $: 'num', args: [arg] };
      }
      if (name === 'Boolean') {
        const arg = node.arguments.length ? this.compileValue(node.arguments[0], scope, info) : false;
        return { $: 'bool', args: [arg] };
      }
      if (name === 'parseInt') return this.compileBuiltinCall(['parseInt'], node.arguments, node, scope, info);
      if (name === 'parseFloat') {
        const value = node.arguments.length ? this.compileValue(node.arguments[0], scope, info) : { $: 'missing' };
        return { $: 'num', args: [value] };
      }
      if (name === 'isFinite') return { $: 'isFinite', args: [this.compileValue(node.arguments[0], scope, info)] };
      if (name === 'isNaN') return { $: 'isNaN', args: [this.compileValue(node.arguments[0], scope, info)] };
      const raw = scope.lookup(name);
      if (!raw) this.fail('Unknown function ' + name);
      const binding = this.deref(raw);
      if (binding && binding.kind === 'builtin') {
        let result = this.compileBuiltinCall(binding.path, node.arguments, node, scope, info);
        if (optionalCall) result = { $: 'select', args: [{ $: 'present', args: [result] }, result, { $: 'missing' }] };
        return result;
      }
      if (binding && binding.kind === 'function') {
        const args = node.arguments.map(argument => this.makeCallArg(argument, scope, info));
        let result = this.invokeFunction(binding, args, 'value');
        if (optionalCall) result = { $: 'select', args: [{ $: 'present', args: [result] }, result, { $: 'missing' }] };
        return result;
      }
    }
    const entity = this.resolveEntity(callee, scope);
    if (entity && entity.kind === 'builtin') {
      return this.compileBuiltinCall(entity.path, node.arguments, node, scope, info);
    }
    if (entity && entity.kind === 'function') {
      const args = node.arguments.map(argument => this.makeCallArg(argument, scope, info));
      return this.invokeFunction(entity, args, 'value');
    }
    this.fail('Unsupported call expression: ' + node.getText() + ' in ' + info.id);
  }

  compileMethodCall(receiver, name, args, scope, info, callee, call) {
    const map = {
      trim: 'trim', toUpperCase: 'upper', toLowerCase: 'lower', slice: 'slice',
      startsWith: 'startsWith', endsWith: 'endsWith', includes: 'includes', indexOf: 'indexOf',
      split: 'split', join: 'join'
    };
    const compiledArgs = args.map(argument => {
      if (ts.isSpreadElement(argument)) this.fail('Spread in method call');
      return this.compileValue(argument, scope, info);
    });
    if (name === 'toString') {
      if (compiledArgs.length) return { $: 'toStringRadix', args: [receiver, compiledArgs[0]] };
      return { $: 'str', args: [receiver] };
    }
    if (name === 'toFixed') {
      return { $: 'toFixed', args: [receiver, compiledArgs.length ? compiledArgs[0] : 0] };
    }
    if (name === 'at') {
      return { $: 'get', args: [receiver, compiledArgs[0]] };
    }
    if (name === 'padStart' || name === 'padEnd') {
      return { $: name, args: [receiver, ...compiledArgs] };
    }
    if (name === 'substring') {
      return { $: 'substring', args: [receiver, ...compiledArgs] };
    }
    if (name === 'charAt') {
      return { $: 'charAt', args: [receiver, compiledArgs.length ? compiledArgs[0] : 0] };
    }
    if (name === 'replace') {
      return { $: 'replace', args: [receiver, ...compiledArgs] };
    }
    if (name === 'map' || name === 'filter' || name === 'find' || name === 'findIndex'
        || name === 'some' || name === 'every' || name === 'flatMap' || name === 'reduce') {
      return this.compileCollectionCall(receiver, name, args, scope, info);
    }
    if (!(name in map)) this.fail('Unsupported method ' + name);
    return { $: map[name], args: [receiver, ...compiledArgs] };
  }

  resolveCallback(callbackNode, scope, info) {
    const node = this.unwrap(callbackNode);
    if (!node) return null;
    if (ts.isArrowFunction(node) || ts.isFunctionExpression(node)) {
      return { kind: 'function', node, module: info, closure: scope };
    }
    const entity = this.resolveEntity(node, scope);
    if (entity && entity.kind === 'function') return entity;
    return null;
  }

  compileCollectionCall(receiver, name, args, scope, info) {
    if (!args.length) this.fail('Collection callback required');
    if (ts.isSpreadElement(args[0])) this.fail('Spread collection callback');
    const callback = this.resolveCallback(args[0], scope, info);
    if (!callback) this.fail('Collection callback must be a function');
    const itemId = this.locals++;
    const indexId = this.locals++;
    if (name === 'reduce') {
      const accId = this.locals++;
      const argAcc = { kind: 'value', value: { $: 'local', id: accId } };
      const argItem = { kind: 'value', value: { $: 'local', id: itemId } };
      const argIndex = { kind: 'value', value: { $: 'local', id: indexId } };
      const body = this.invokeFunction(callback, [argAcc, argItem, argIndex], 'value');
      const result = { $: 'reduce', list: receiver, acc: accId, item: itemId, index: indexId, body };
      if (args.length > 1) result.initial = this.compileValue(args[1], scope, info);
      return result;
    }
    const argItem = { kind: 'value', value: { $: 'local', id: itemId } };
    const argIndex = { kind: 'value', value: { $: 'local', id: indexId } };
    const body = this.invokeFunction(callback, [argItem, argIndex], 'value');
    return { $: name, list: receiver, item: itemId, index: indexId, body };
  }

  argValue(args, index, scope, info, fallback) {
    if (index >= args.length) return fallback === undefined ? { $: 'missing' } : fallback;
    const argument = args[index];
    if (ts.isSpreadElement(argument)) this.fail('Spread argument');
    const node = this.unwrap(argument);
    if (node.kind === ts.SyntaxKind.Identifier && node.text === 'undefined') {
      return fallback === undefined ? { $: 'missing' } : fallback;
    }
    return this.compileValue(argument, scope, info);
  }

  argWithDefault(args, index, scope, info, fallback) {
    if (index >= args.length) return fallback;
    const argument = args[index];
    if (ts.isSpreadElement(argument)) this.fail('Spread argument');
    const node = this.unwrap(argument);
    if (node.kind === ts.SyntaxKind.Identifier && node.text === 'undefined') return fallback;
    const value = this.compileValue(argument, scope, info);
    if (value === null || (typeof value !== 'object')) return value;
    if (Array.isArray(value)) return value;
    if (typeof value.$ !== 'string') return value;
    if (value.$ === 'missing') return fallback;
    return { $: 'default', args: [value, fallback] };
  }

  compileBuiltinCall(path, args, node, scope, info) {
    const name = path.join('.');
    if (path[0] === 'paint' || path[0] === 'paintColor' || path[0] === 'animate') {
      const op = {
        'paint.solid': 'paintSolid', 'paint.linear': 'paintLinear',
        'paint.stroke': 'paintStroke', 'paint.corners': 'paintCorners',
        'paintColor.normalize': 'colorNormalize', 'paintColor.alphaByte': 'colorAlphaByte',
        'paintColor.fromRgb': 'colorFromRgb', 'paintColor.toRgba': 'colorToRgba',
        'animate.tween': 'animateTween', 'animate.loop': 'animateLoop',
        'animate.plan': 'animatePlan'
      }[name];
      if (!op) this.fail('Unsupported UI API call ' + name);
      return { $: op, args: args.map(arg => this.compileValue(arg, scope, info)) };
    }
    if (name === 'num') {
      if (!args.length) return { $: 'uiNum', args: [] };
      return { $: 'uiNum', args: [this.argValue(args, 0, scope, info), this.argValue(args, 1, scope, info)] };
    }
    if (name === 'str') {
      if (!args.length) return { $: 'uiStr', args: [] };
      return { $: 'uiStr', args: [this.argValue(args, 0, scope, info), this.argValue(args, 1, scope, info)] };
    }
    if (name === 'bool') {
      return { $: 'uiBool', args: [this.argValue(args, 0, scope, info), this.argWithDefault(args, 1, scope, info, false)] };
    }
    if (name === 'clamp') {
      const lower = this.argWithDefault(args, 1, scope, info, 0);
      const upper = this.argWithDefault(args, 2, scope, info, 1);
      const value = { $: 'uiNum', args: [this.argValue(args, 0, scope, info), lower] };
      return { $: 'clamp', args: [value, lower, upper] };
    }
    if (name === 'fmt') {
      return { $: 'fmt', args: [
        this.argValue(args, 0, scope, info),
        this.argWithDefault(args, 1, scope, info, 2),
        this.argWithDefault(args, 2, scope, info, '0')
      ] };
    }
    if (name === 'cls') {
      return { $: 'cls', args: args.map(argument => this.compileValue(argument, scope, info)) };
    }
    if (name === 'style' || name === 'merge') {
      const parts = args.map(argument => this.compileValue(argument, scope, info));
      if (!parts.length) return {};
      if (parts.length === 1) return parts[0];
      return { $: 'merge', args: parts };
    }
    if (name === 'absolute') {
      const x = this.argWithDefault(args, 0, scope, info, 0);
      const y = this.argWithDefault(args, 1, scope, info, 0);
      const w = this.argWithDefault(args, 2, scope, info, 0);
      const h = this.argWithDefault(args, 3, scope, info, 0);
      const base = { position: 'absolute', left: x, top: y, width: w, height: h };
      if (args.length > 4) {
        const extra = this.compileValue(args[4], scope, info);
        const entries = this.entriesFromDescriptor(extra);
        if (entries) {
          const merged = { ...base };
          for (const entry of entries) {
            if (entry.valueNode) this.fail('Dynamic extra style');
            if (entry.value && typeof entry.value === 'object' && entry.value.$ === 'missing') continue;
            merged[entry.key] = entry.value;
          }
          return merged;
        }
        return { $: 'merge', args: [base, extra] };
      }
      return base;
    }
    if (name === 'inset') {
      const source = args.length ? this.compileValue(args[0], scope, info) : {};
      const base = { position: 'absolute', left: 0, top: 0 };
      const entries = this.entriesFromDescriptor(source);
      if (entries) {
        const merged = { ...base };
        for (const entry of entries) {
          if (entry.valueNode) this.fail('Dynamic inset member');
          if (entry.key === 'left' || entry.key === 'top') {
            if (!(entry.value && typeof entry.value === 'object' && entry.value.$ === 'missing')) merged[entry.key] = entry.value;
            continue;
          }
          if (entry.value === null || (entry.value && typeof entry.value === 'object' && entry.value.$ === 'missing')) continue;
          merged[entry.key] = entry.value;
        }
        return merged;
      }
      return { $: 'merge', args: [base, source] };
    }
    if (name === 'abs') {
      const x = this.argWithDefault(args, 0, scope, info, 0);
      const y = this.argWithDefault(args, 1, scope, info, 0);
      const w = this.argWithDefault(args, 2, scope, info, 0);
      const h = this.argWithDefault(args, 3, scope, info, 0);
      const f = (value, prefix) => ({ $: 'concat', args: [prefix, { $: 'fmt', args: [value, 2, '0'] }] });
      const parts = ['absolute', f(x, 'x-'), f(y, 'y-'), f(w, 'w-'), f(h, 'h-')];
      if (args.length > 4) parts.push(this.argWithDefault(args, 4, scope, info, ''));
      return { $: 'cls', args: parts };
    }
    if (name === 'prop') {
      const value = this.argValue(args, 0, scope, info);
      const key = this.argValue(args, 1, scope, info);
      const fallback = this.argWithDefault(args, 2, scope, info, { $: 'missing' });
      return { $: 'coalesce', args: [{ $: 'get', args: [value, key] }, fallback] };
    }
    if (name === 'arr') {
      return { $: 'toList', args: [this.argValue(args, 0, scope, info)] };
    }
    if (name === 'color.get') {
      const value = this.argWithDefault(args, 0, scope, info, {});
      const key = this.argValue(args, 1, scope, info);
      const fallback = this.argWithDefault(args, 2, scope, info, '#00000000');
      return { $: 'uiStr', args: [{ $: 'coalesce', args: [{ $: 'get', args: [value, key] }, fallback] }, fallback] };
    }
    if (name === 'color.alpha') {
      return { $: 'colorAlpha', args: [
        this.argWithDefault(args, 0, scope, info, { $: 'missing' }),
        this.argWithDefault(args, 1, scope, info, 1),
        this.argWithDefault(args, 2, scope, info, '#00000000')
      ] };
    }
    if (name === 'color.opacity') {
      return { $: 'colorOpacity', args: [
        this.argWithDefault(args, 0, scope, info, { $: 'missing' }),
        this.argWithDefault(args, 1, scope, info, 1)
      ] };
    }
    if (name === 'corner.square') return { kind: 'square' };
    if (name === 'corner.rounded') {
      const radius = this.argWithDefault(args, 0, scope, info, 0);
      return { kind: 'rounded', radius, radiusX: radius, radiusY: this.argWithDefault(args, 1, scope, info, radius) };
    }
    if (name === 'corner.chamfered') {
      const cut = this.argWithDefault(args, 0, scope, info, 0);
      return { kind: 'chamfered', cut, cutX: cut, cutY: this.argWithDefault(args, 1, scope, info, cut) };
    }
    if (name === 'corner.concave') return { kind: 'concave', radius: this.argWithDefault(args, 0, scope, info, 0) };
    if (name === 'corner.all') {
      const corner = this.argValue(args, 0, scope, info);
      return { tl: corner, tr: corner, br: corner, bl: corner };
    }
    if (name === 'corner.mixed') {
      const tl = this.argValue(args, 0, scope, info);
      const tr = this.argWithDefault(args, 1, scope, info, tl);
      const br = this.argWithDefault(args, 2, scope, info, tr);
      const bl = this.argWithDefault(args, 3, scope, info, tl);
      return { tl, tr, br, bl };
    }
    if (name === 'edge.straight') return { kind: 'straight' };
    if (name === 'edge.notch') {
      return {
        kind: 'notch', width: this.argWithDefault(args, 0, scope, info, 12),
        depth: this.argWithDefault(args, 1, scope, info, 6),
        offset: this.argWithDefault(args, 2, scope, info, 'center')
      };
    }
    if (name === 'edge.inset') return { kind: 'inset', depth: this.argWithDefault(args, 0, scope, info, 0) };
    if (name === 'withOpacity' || name === 'mixColor' || name === 'themeEffects') {
      const ops = {
        withOpacity: ['withOpacity', 2],
        mixColor: ['mixColor', 3],
        themeEffects: ['themeEffects', 1]
      };
      const [op, count] = ops[name];
      const compiled = [];
      for (let i = 0; i < count; i++) compiled.push(this.argValue(args, i, scope, info));
      return { $: op, args: compiled };
    }
    if (name === 'parseInt') {
      const value = this.argValue(args, 0, scope, info);
      if (args.length > 1) return { $: 'parseInt', args: [value, this.argValue(args, 1, scope, info)] };
      return { $: 'parseInt', args: [value] };
    }
    if (name === 'round') return { $: 'round', args: [this.argValue(args, 0, scope, info)] };
    if (name === 'floor') return { $: 'floor', args: [this.argValue(args, 0, scope, info)] };
    if (name === 'ceil') return { $: 'ceil', args: [this.argValue(args, 0, scope, info)] };
    if (name === 'min') return { $: 'min', args: args.map(argument => this.compileValue(argument, scope, info)) };
    if (name === 'max') return { $: 'max', args: args.map(argument => this.compileValue(argument, scope, info)) };
    if (name === 'sqrt') return { $: 'sqrt', args: [this.argValue(args, 0, scope, info)] };
    if (name === 'pow') return { $: 'pow', args: [this.argValue(args, 0, scope, info), this.argValue(args, 1, scope, info)] };
    this.fail('Unsupported ui helper ' + name);
  }
}

class FunctionCompiler {
  constructor(compiler, moduleId, parsed, parent, name) {
    this.compiler = compiler;
    this.moduleId = moduleId;
    this.parsed = parsed;
    this.source = parsed.source;
    this.parent = parent;
    this.name = name;
    this.code = [];
    this.slots = 0;
    this.frames = [];
    this.rootFrame = null;
    this.breakTargets = [];
    this.continueTargets = [];
    this.pushFrame(true);
  }

  pushFrame(root = false) {
    const frame = { names: new Map(), root };
    this.frames.push(frame);
    if (root) this.rootFrame = frame;
    return frame;
  }
  popFrame() { this.frames.pop(); }
  currentFrame() { return this.frames[this.frames.length - 1]; }
  declareIn(frame, name) {
    if (frame.names.has(name)) return frame.names.get(name);
    const slot = this.slots++;
    if (this.slots > 4096) throw new CompileError(this.moduleId, this.source, null, 'Local variable limit exceeded');
    frame.names.set(name, slot);
    return slot;
  }
  declare(name) { return this.declareIn(this.currentFrame(), name); }
  resolve(name) {
    for (let i = this.frames.length - 1; i >= 0; i--) {
      const slot = this.frames[i].names.get(name);
      if (slot !== undefined) return { depth: 0, slot };
    }
    let depth = 1;
    for (let f = this.parent; f; f = f.parent, depth++) {
      for (let i = f.frames.length - 1; i >= 0; i--) {
        const slot = f.frames[i].names.get(name);
        if (slot !== undefined) return { depth, slot };
      }
    }
    return null;
  }
  loadIdentifier(name) {
    if (name === 'undefined') { this.emit(OP.PUSH_UNDEFINED); return; }
    const resolved = this.resolve(name);
    if (resolved) { this.emit(OP.LOAD_LOCAL, resolved.depth, resolved.slot); return; }
    this.emit(OP.GET_GLOBAL, this.compiler.str(name));
  }

  emit(...words) { for (const word of words) this.code.push(word | 0); return this.code.length; }
  emitJump(opcode) { this.code.push(opcode); const patch = this.code.length; this.code.push(0); return patch; }
  patch(patchIndex, target = this.code.length) { this.code[patchIndex] = target; }
  here() { return this.code.length; }
  emitString(value) { this.emit(OP.PUSH_STR, this.compiler.str(String(value))); }
  emitNumber(value) { this.emit(OP.PUSH_NUM, this.compiler.num(value)); }
  finish(rawParams) { return this.compiler.addFunction(this.name, rawParams, this.slots, this.code); }
  error(node, message) { throw new CompileError(this.moduleId, this.source, node, message); }

  hoistStatements(statements) {
    const frame = this.currentFrame();
    for (const statement of statements) {
      if (ts.isImportDeclaration(statement) && statement.importClause) {
        const clause = statement.importClause;
        if (clause.name) this.declareIn(frame, clause.name.text);
        if (clause.namedBindings) {
          if (ts.isNamespaceImport(clause.namedBindings)) this.declareIn(frame, clause.namedBindings.name.text);
          else for (const element of clause.namedBindings.elements) {
            if (!element.isTypeOnly) this.declareIn(frame, element.name.text);
          }
        }
      } else if ((ts.isFunctionDeclaration(statement) || ts.isClassDeclaration(statement)) && statement.name) {
        this.declareIn(frame, statement.name.text);
      } else if (ts.isVariableStatement(statement)) {
        for (const declaration of statement.declarationList.declarations) {
          for (const name of patternNames(declaration.name)) this.declareIn(frame, name);
        }
      }
    }
  }

  emitHoistedFunctions(statements) {
    for (const statement of statements) {
      if (ts.isFunctionDeclaration(statement) && statement.name) this.emitFunctionDeclaration(statement);
    }
  }

  // ---- imports / exports ----
  compileImport(statement, stack) {
    const specifier = statement.moduleSpecifier;
    if (!ts.isStringLiteral(specifier)) this.error(statement, 'Only string import specifiers are supported');
    const resolved = this.compiler.resolveModule(specifier.text, this.moduleId, this.source, statement);
    this.emit(OP.IMPORT, this.compiler.str(resolved.external || this.compiler.compileModule(resolved.id, stack)));
    const clause = statement.importClause;
    if (!clause) { this.emit(OP.POP); return; }
    if (clause.name) {
      this.emit(OP.DUP);
      this.emit(OP.GET_PROP, this.compiler.str('default'));
      this.storeNewBinding(clause.name.text);
    }
    if (clause.namedBindings) {
      if (ts.isNamespaceImport(clause.namedBindings)) {
        if (clause.name) this.error(statement, 'Default and namespace imports cannot share a declaration');
        this.storeNewBinding(clause.namedBindings.name.text);
        return;
      }
      for (const element of clause.namedBindings.elements) {
        if (element.isTypeOnly) continue;
        this.emit(OP.DUP);
        this.emit(OP.GET_PROP, this.compiler.str((element.propertyName || element.name).text));
        this.storeNewBinding(element.name.text);
      }
    }
    this.emit(OP.POP);
  }

  compileExportDeclaration(statement, stack) {
    if (statement.isTypeOnly) return;
    if (statement.moduleSpecifier) {
      if (!ts.isStringLiteral(statement.moduleSpecifier)) this.error(statement, 'Invalid export specifier');
      if (!statement.exportClause || !ts.isNamedExports(statement.exportClause)) {
        this.error(statement, 'Re-export namespaces are not supported in compiled UI programs');
      }
      const resolved = this.compiler.resolveModule(statement.moduleSpecifier.text, this.moduleId, this.source, statement);
      this.emit(OP.IMPORT, this.compiler.str(resolved.external || this.compiler.compileModule(resolved.id, stack)));
      for (const element of statement.exportClause.elements) {
        if (element.isTypeOnly) continue;
        this.emit(OP.DUP);
        this.emit(OP.GET_PROP, this.compiler.str((element.propertyName || element.name).text));
        this.emit(OP.EXPORT, this.compiler.str(element.name.text));
      }
      this.emit(OP.POP);
      return;
    }
    if (!statement.exportClause || !ts.isNamedExports(statement.exportClause)) {
      this.error(statement, 'Unsupported export declaration in compiled UI program');
    }
    for (const element of statement.exportClause.elements) {
      if (element.isTypeOnly) continue;
      this.loadIdentifier((element.propertyName || element.name).text);
      this.emit(OP.EXPORT, this.compiler.str(element.name.text));
    }
  }

  storeNewBinding(name) {
    const slot = this.declare(name);
    this.emit(OP.STORE_LOCAL, 0, slot);
  }

  // ---- binding patterns ----
  // frame === null means assignment to existing variables; otherwise declarations go into frame.
  emitPattern(pattern, frame) {
    if (ts.isIdentifier(pattern)) {
      if (frame === null) {
        const resolved = this.resolve(pattern.text);
        if (!resolved) this.error(pattern, `Assignment to undeclared identifier '${pattern.text}'`);
        this.emit(OP.STORE_LOCAL, resolved.depth, resolved.slot);
      } else {
        this.emit(OP.STORE_LOCAL, 0, this.declareIn(frame, pattern.text));
      }
      return;
    }
    if (ts.isAssignmentPattern(pattern)) {
      this.emitDefaultIfUndefined(pattern.right);
      this.emitPattern(pattern.left, frame);
      return;
    }
    if (ts.isObjectBindingPattern(pattern)) {
      const temp = this.slots++;
      this.emit(OP.STORE_LOCAL, 0, temp);
      const excluded = [];
      for (const element of pattern.elements) {
        if (element.dotDotDotToken) {
          this.emit(OP.LOAD_LOCAL, 0, temp);
          this.emit(OP.REST_OBJECT, excluded.length);
          for (const key of excluded) this.emit(this.compiler.str(key));
          this.emitPattern(element.name, frame);
          continue;
        }
        let key = null;
        if (!element.propertyName) key = element.name.text;
        else if (ts.isIdentifier(element.propertyName) || ts.isStringLiteral(element.propertyName) || ts.isNumericLiteral(element.propertyName)) key = element.propertyName.text;
        this.emit(OP.LOAD_LOCAL, 0, temp);
        if (key === null) {
          this.compileExpression(element.propertyName);
          this.emit(OP.GET_INDEX);
        } else {
          excluded.push(key);
          this.emit(OP.GET_PROP, this.compiler.str(key));
        }
        if (element.initializer) this.emitDefaultIfUndefined(element.initializer);
        this.emitPattern(element.name, frame);
      }
      return;
    }
    if (ts.isArrayBindingPattern(pattern)) {
      const temp = this.slots++;
      this.emit(OP.STORE_LOCAL, 0, temp);
      let index = 0;
      for (const element of pattern.elements) {
        if (ts.isOmittedExpression(element)) { index++; continue; }
        if (element.dotDotDotToken) {
          this.emit(OP.LOAD_LOCAL, 0, temp);
          this.emit(OP.REST_ARRAY, index);
          this.emitPattern(element.name, frame);
          break;
        }
        this.emit(OP.LOAD_LOCAL, 0, temp);
        this.emitNumber(index);
        this.emit(OP.GET_INDEX);
        if (element.initializer) this.emitDefaultIfUndefined(element.initializer);
        this.emitPattern(element.name, frame);
        index++;
      }
      return;
    }
    this.error(pattern, 'Unsupported binding pattern in compiled UI program');
  }

  emitDefaultIfUndefined(defaultNode) {
    this.emit(OP.DUP);
    const use = this.emitJump(OP.JUMP_IF_UNDEFINED);
    const end = this.emitJump(OP.JUMP);
    this.patch(use);
    this.emit(OP.POP);
    this.compileExpression(defaultNode);
    this.patch(end);
  }

  // ---- statements ----
  compileStatement(statement) {
    if (ts.isVariableStatement(statement)) { this.emitVariableStatement(statement); return; }
    if (ts.isFunctionDeclaration(statement)) return;
    if (ts.isClassDeclaration(statement)) { this.emitClassDeclaration(statement, false); return; }
    if (ts.isTryStatement(statement)) { this.compileTryStatement(statement); return; }
    if (ts.isExpressionStatement(statement)) { this.compileExpression(statement.expression); this.emit(OP.POP); return; }
    if (ts.isReturnStatement(statement)) {
      if (statement.expression) this.compileExpression(statement.expression); else this.emit(OP.PUSH_UNDEFINED);
      this.emit(OP.RETURN); return;
    }
    if (ts.isBlock(statement)) { this.compileBlock(statement.statements); return; }
    if (ts.isIfStatement(statement)) {
      this.compileExpression(statement.expression);
      const otherwise = this.emitJump(OP.JUMP_IF_FALSE);
      this.compileStatement(statement.thenStatement);
      const end = this.emitJump(OP.JUMP);
      this.patch(otherwise);
      if (statement.elseStatement) this.compileStatement(statement.elseStatement);
      this.patch(end);
      return;
    }
    if (ts.isForStatement(statement)) {
      this.pushFrame();
      if (statement.initializer) {
        if (ts.isVariableDeclarationList(statement.initializer)) {
          for (const declaration of statement.initializer.declarations)
            for (const name of patternNames(declaration.name)) this.declare(name);
          this.emitVariableDeclarationList(statement.initializer);
        } else { this.compileExpression(statement.initializer); this.emit(OP.POP); }
      }
      const start = this.here();
      let exit = null;
      if (statement.condition) { this.compileExpression(statement.condition); exit = this.emitJump(OP.JUMP_IF_FALSE); }
      this.breakTargets.push([]); this.continueTargets.push([]);
      this.compileStatement(statement.statement);
      const continueTarget = this.here();
      for (const patch of this.continueTargets.pop()) this.patch(patch, continueTarget);
      if (statement.incrementor) { this.compileExpression(statement.incrementor); this.emit(OP.POP); }
      this.emit(OP.JUMP, start);
      const end = this.here();
      if (exit !== null) this.patch(exit, end);
      for (const patch of this.breakTargets.pop()) this.patch(patch, end);
      this.popFrame();
      return;
    }
    if (ts.isForOfStatement(statement)) {
      if (statement.awaitModifier) this.error(statement, 'for await is not supported');
      this.pushFrame();
      this.compileExpression(statement.expression);
      const iterable = this.slots++;
      this.emit(OP.STORE_LOCAL, 0, iterable);
      const index = this.slots++;
      this.emitNumber(0);
      this.emit(OP.STORE_LOCAL, 0, index);
      const start = this.here();
      this.emit(OP.LOAD_LOCAL, 0, index);
      this.emit(OP.LOAD_LOCAL, 0, iterable);
      this.emit(OP.GET_PROP, this.compiler.str('length'));
      this.emit(OP.BINARY, BOP.LT);
      const exit = this.emitJump(OP.JUMP_IF_FALSE);
      this.emit(OP.LOAD_LOCAL, 0, iterable);
      this.emit(OP.LOAD_LOCAL, 0, index);
      this.emit(OP.GET_INDEX);
      if (ts.isVariableDeclarationList(statement.initializer)) {
        this.emitPattern(statement.initializer.declarations[0].name, this.currentFrame());
      } else {
        this.emitPattern(statement.initializer, null);
      }
      this.breakTargets.push([]); this.continueTargets.push([]);
      this.compileStatement(statement.statement);
      const continueTarget = this.here();
      for (const patch of this.continueTargets.pop()) this.patch(patch, continueTarget);
      this.emit(OP.LOAD_LOCAL, 0, index);
      this.emitNumber(1);
      this.emit(OP.BINARY, BOP.ADD);
      this.emit(OP.STORE_LOCAL, 0, index);
      this.emit(OP.JUMP, start);
      const end = this.here();
      this.patch(exit, end);
      for (const patch of this.breakTargets.pop()) this.patch(patch, end);
      this.popFrame();
      return;
    }
    if (ts.isForInStatement(statement)) {
      this.pushFrame();
      this.emit(OP.GET_GLOBAL, this.compiler.str('__forInKeys'));
      this.compileExpression(statement.expression);
      this.emit(OP.CALL, 1);
      const iterable = this.slots++;
      this.emit(OP.STORE_LOCAL, 0, iterable);
      const index = this.slots++;
      this.emitNumber(0);
      this.emit(OP.STORE_LOCAL, 0, index);
      const start = this.here();
      this.emit(OP.LOAD_LOCAL, 0, index);
      this.emit(OP.LOAD_LOCAL, 0, iterable);
      this.emit(OP.GET_PROP, this.compiler.str('length'));
      this.emit(OP.BINARY, BOP.LT);
      const exit = this.emitJump(OP.JUMP_IF_FALSE);
      this.emit(OP.LOAD_LOCAL, 0, iterable);
      this.emit(OP.LOAD_LOCAL, 0, index);
      this.emit(OP.GET_INDEX);
      if (ts.isVariableDeclarationList(statement.initializer)) {
        this.emitPattern(statement.initializer.declarations[0].name, this.currentFrame());
      } else {
        this.emitPattern(statement.initializer, null);
      }
      this.breakTargets.push([]); this.continueTargets.push([]);
      this.compileStatement(statement.statement);
      const continueTarget = this.here();
      for (const patch of this.continueTargets.pop()) this.patch(patch, continueTarget);
      this.emit(OP.LOAD_LOCAL, 0, index);
      this.emitNumber(1);
      this.emit(OP.BINARY, BOP.ADD);
      this.emit(OP.STORE_LOCAL, 0, index);
      this.emit(OP.JUMP, start);
      const end = this.here();
      this.patch(exit, end);
      for (const patch of this.breakTargets.pop()) this.patch(patch, end);
      this.popFrame();
      return;
    }
    if (ts.isWhileStatement(statement)) {
      const start = this.here();
      this.compileExpression(statement.expression);
      const exit = this.emitJump(OP.JUMP_IF_FALSE);
      this.breakTargets.push([]); this.continueTargets.push([]);
      this.compileStatement(statement.statement);
      const continueTarget = this.here();
      for (const patch of this.continueTargets.pop()) this.patch(patch, continueTarget);
      this.emit(OP.JUMP, start);
      const end = this.here();
      this.patch(exit, end);
      for (const patch of this.breakTargets.pop()) this.patch(patch, end);
      return;
    }
    if (ts.isDoStatement(statement)) {
      const start = this.here();
      this.breakTargets.push([]); this.continueTargets.push([]);
      this.compileStatement(statement.statement);
      const continueTarget = this.here();
      for (const patch of this.continueTargets.pop()) this.patch(patch, continueTarget);
      this.compileExpression(statement.expression);
      this.emit(OP.JUMP_IF_TRUE, start);
      const end = this.here();
      for (const patch of this.breakTargets.pop()) this.patch(patch, end);
      return;
    }
    if (ts.isSwitchStatement(statement)) {
      this.pushFrame();
      this.compileExpression(statement.expression);
      const value = this.slots++;
      this.emit(OP.STORE_LOCAL, 0, value);
      const clauses = statement.caseBlock.clauses;
      const tests = [];
      let defaultIndex = -1;
      for (let i = 0; i < clauses.length; i++) {
        const clause = clauses[i];
        if (ts.isDefaultClause(clause)) { defaultIndex = i; continue; }
        this.emit(OP.LOAD_LOCAL, 0, value);
        this.compileExpression(clause.expression);
        this.emit(OP.BINARY, BOP.STRICT_EQ);
        tests.push({ index: i, patch: this.emitJump(OP.JUMP_IF_TRUE) });
      }
      const defaultJump = this.emitJump(OP.JUMP);
      this.breakTargets.push([]);
      const positions = new Array(clauses.length);
      for (let i = 0; i < clauses.length; i++) {
        positions[i] = this.here();
        this.compileStatements(clauses[i].statements);
      }
      const end = this.here();
      for (const test of tests) this.patch(test.patch, positions[test.index]);
      this.patch(defaultJump, defaultIndex >= 0 ? positions[defaultIndex] : end);
      for (const patch of this.breakTargets.pop()) this.patch(patch, end);
      this.popFrame();
      return;
    }
    if (ts.isBreakStatement(statement)) {
      if (!this.breakTargets.length) this.error(statement, 'break outside loop or switch');
      this.breakTargets[this.breakTargets.length - 1].push(this.emitJump(OP.JUMP));
      return;
    }
    if (ts.isContinueStatement(statement)) {
      if (!this.continueTargets.length) this.error(statement, 'continue outside loop');
      this.continueTargets[this.continueTargets.length - 1].push(this.emitJump(OP.JUMP));
      return;
    }
    if (ts.isThrowStatement(statement)) { this.compileExpression(statement.expression); this.emit(OP.THROW); return; }
    if (ts.isEmptyStatement(statement)) return;
    this.error(statement, 'Unsupported statement in compiled UI program: ' + ts.SyntaxKind[statement.kind]);
  }

  compileTryStatement(statement) {
    if (statement.finallyBlock) {
      if (statement.catchClause) this.error(statement, 'try/catch/finally is not supported in compiled UI programs');
      if (containsReturn(statement.tryBlock) || containsAbrupt(statement.finallyBlock))
        this.error(statement, 'Abrupt completion in try/finally is not supported in compiled UI programs');
      this.pushFrame();
      const handlerOperand = this.code.length + 1;
      this.emit(OP.TRY_BEGIN, 0);
      this.compileStatement(statement.tryBlock);
      this.emit(OP.TRY_END);
      this.compileBlock(statement.finallyBlock.statements);
      const skipHandler = this.emitJump(OP.JUMP);
      const handler = this.here();
      this.patch(handlerOperand, handler);
      const saved = this.slots++;
      this.emit(OP.STORE_LOCAL, 0, saved);
      this.compileBlock(statement.finallyBlock.statements);
      this.emit(OP.LOAD_LOCAL, 0, saved);
      this.emit(OP.THROW);
      this.patch(skipHandler);
      this.popFrame();
      return;
    }
    if (!statement.catchClause) this.error(statement, 'try without catch is not supported in compiled UI programs');
    this.pushFrame();
    const handlerOperand = this.code.length + 1;
    this.emit(OP.TRY_BEGIN, 0);
    this.compileStatement(statement.tryBlock);
    this.emit(OP.TRY_END);
    const skipCatch = this.emitJump(OP.JUMP);
    const handler = this.here();
    this.patch(handlerOperand, handler);
    const clause = statement.catchClause;
    if (clause.variableDeclaration) {
      this.emitPattern(clause.variableDeclaration.name, this.currentFrame());
    } else {
      this.emit(OP.POP);
    }
    this.compileBlock(clause.block.statements);
    this.patch(skipCatch);
    this.popFrame();
  }

  emitClassDeclaration(statement, exported) {
    const name = statement.name && statement.name.text;
    if (!name) this.error(statement, 'Class declaration requires a name');
    this.emitClassValue(statement, name);
    const frame = this.currentFrame();
    let slot = frame.names.get(name);
    if (slot === undefined) slot = this.declareIn(frame, name);
    this.emit(OP.STORE_LOCAL, 0, slot);
    if (exported) {
      this.loadIdentifier(name);
      this.emit(OP.EXPORT, this.compiler.str(name));
    }
  }

  emitClassValue(statement, name) {
    this.emit(OP.GET_GLOBAL, this.compiler.str('__class'));
    this.emitString(name || '<anonymous>');
    let parentExpression = null;
    for (const clause of (statement.heritageClauses || [])) {
      if (clause.token === ts.SyntaxKind.ExtendsKeyword && clause.types.length) {
        parentExpression = clause.types[0].expression;
        break;
      }
    }
    if (parentExpression) this.compileExpression(parentExpression);
    else this.emit(OP.PUSH_NULL);
    let constructor = null;
    const methods = [];
    const statics = [];
    for (const member of statement.members) {
      if (ts.isConstructorDeclaration(member)) {
        if (constructor) this.error(member, 'Duplicate class constructor');
        constructor = member;
        continue;
      }
      if (ts.isMethodDeclaration(member)) {
        if (!member.body) this.error(member, 'Class methods require a body in compiled UI programs');
        const accessors = (member.modifiers || []).some(m =>
          m.kind === ts.SyntaxKind.GetKeyword || m.kind === ts.SyntaxKind.SetKeyword);
        if (accessors) this.error(member, 'Class accessors are not supported in compiled UI programs');
        const isStatic = (member.modifiers || []).some(m => m.kind === ts.SyntaxKind.StaticKeyword);
        (isStatic ? statics : methods).push(member);
        continue;
      }
      if (ts.isSemicolonClassElement && ts.isSemicolonClassElement(member)) continue;
      this.error(member, 'Unsupported class member in compiled UI program: ' + ts.SyntaxKind[member.kind]);
    }
    if (constructor) {
      this.emit(OP.MAKE_CLOSURE, this.compileNestedFunction(constructor, (name || '<class>') + '.constructor', ['$this', '$super']));
    } else {
      this.emit(OP.PUSH_NULL);
    }
    this.emitMethodMap(methods, name);
    this.emitMethodMap(statics, name);
    this.emit(OP.CALL, 5);
  }

  emitMethodMap(members, className) {
    this.emit(OP.NEW_OBJECT);
    for (const member of members) {
      let memberName;
      if (ts.isIdentifier(member.name) || ts.isStringLiteral(member.name) || ts.isNumericLiteral(member.name)) {
        memberName = member.name.text;
      } else {
        this.error(member, 'Computed class member names are not supported in compiled UI programs');
      }
      this.emit(OP.MAKE_CLOSURE, this.compileNestedFunction(member, className + '.' + memberName, ['$this', '$super']));
      this.emit(OP.OBJECT_SET, this.compiler.str(memberName));
    }
  }

  compileBlock(statements) {
    this.pushFrame();
    this.hoistStatements(statements);
    this.emitHoistedFunctions(statements);
    this.compileStatements(statements);
    this.popFrame();
  }

  compileStatements(statements) { for (const statement of statements) this.compileStatement(statement); }

  emitVariableStatement(statement) { this.emitVariableDeclarationList(statement.declarationList); }

  emitVariableDeclarationList(list) {
    for (const declaration of list.declarations) {
      if (declaration.initializer) this.compileExpression(declaration.initializer);
      else this.emit(OP.PUSH_UNDEFINED);
      this.emitPattern(declaration.name, this.currentFrame());
    }
  }

  emitFunctionDeclaration(statement) {
    if (!statement.name) this.error(statement, 'Function declaration requires a name');
    const index = this.compileNestedFunction(statement, statement.name.text);
    this.emit(OP.MAKE_CLOSURE, index);
    const resolved = this.resolve(statement.name.text);
    if (resolved) this.emit(OP.STORE_LOCAL, resolved.depth, resolved.slot);
    else this.emit(OP.STORE_LOCAL, 0, this.declare(statement.name.text));
  }

  compileNestedFunction(node, name, hiddenNames) {
    const fc = new FunctionCompiler(this.compiler, this.moduleId, this.parsed, this, name);
    const hidden = hiddenNames || [];
    const params = node.parameters || [];
    let rawCount = 0;
    let restAt = -1;
    for (let i = 0; i < params.length; i++) {
      if (params[i].dotDotDotToken) { restAt = i; break; }
      rawCount++;
    }
    fc.slots = hidden.length + rawCount;
    for (let i = 0; i < hidden.length; i++) fc.rootFrame.names.set(hidden[i], i);
    if (node.body && ts.isBlock(node.body)) fc.hoistStatements(node.body.statements);
    for (let i = 0; i < params.length; i++) {
      const param = params[i];
      const slot = hidden.length + i;
      if (param.dotDotDotToken) {
        fc.emit(OP.REST_ARGS, slot);
        fc.emitPattern(param.name, fc.rootFrame);
        continue;
      }
      fc.emit(OP.LOAD_LOCAL, 0, slot);
      if (param.initializer) fc.emitDefaultIfUndefined(param.initializer);
      fc.emitPattern(param.name, fc.rootFrame);
    }
    if (node.body) {
      if (ts.isBlock(node.body)) {
        fc.emitHoistedFunctions(node.body.statements);
        fc.compileStatements(node.body.statements);
      } else { fc.compileExpression(node.body); fc.emit(OP.RETURN); }
    }
    fc.emit(OP.PUSH_UNDEFINED);
    fc.emit(OP.RETURN);
    return fc.finish(hidden.length + rawCount);
  }

  // ---- expressions ----
  compileExpression(node) {
    if (!node) { this.emit(OP.PUSH_UNDEFINED); return; }
    switch (node.kind) {
      case ts.SyntaxKind.NumericLiteral: this.emitNumber(Number(node.text)); return;
      case ts.SyntaxKind.StringLiteral:
      case ts.SyntaxKind.NoSubstitutionTemplateLiteral: this.emitString(node.text); return;
      case ts.SyntaxKind.TrueKeyword: this.emit(OP.PUSH_TRUE); return;
      case ts.SyntaxKind.FalseKeyword: this.emit(OP.PUSH_FALSE); return;
      case ts.SyntaxKind.NullKeyword: this.emit(OP.PUSH_NULL); return;
      case ts.SyntaxKind.Identifier: this.loadIdentifier(node.text); return;
      case ts.SyntaxKind.ParenthesizedExpression:
      case ts.SyntaxKind.NonNullExpression: this.compileExpression(node.expression); return;
      case ts.SyntaxKind.TemplateExpression: {
        this.emitString(node.head.text);
        for (const span of node.templateSpans) {
          this.compileExpression(span.expression);
          this.emit(OP.BINARY, BOP.ADD);
          if (span.literal.text) { this.emitString(span.literal.text); this.emit(OP.BINARY, BOP.ADD); }
        }
        return;
      }
      case ts.SyntaxKind.BigIntLiteral: {
        let literal = node.text;
        if (literal.endsWith('n')) literal = literal.slice(0, -1);
        this.emit(OP.GET_GLOBAL, this.compiler.str('__bigint'));
        this.emitString(literal);
        this.emit(OP.CALL, 1);
        return;
      }
      case ts.SyntaxKind.DeleteExpression: {
        const target = node.expression;
        if (ts.isPropertyAccessExpression(target)) {
          this.compileExpression(target.expression);
          this.emit(OP.DELETE_PROP, this.compiler.str(target.name.text));
        } else if (ts.isElementAccessExpression(target)) {
          this.emit(OP.GET_GLOBAL, this.compiler.str('__deleteIndex'));
          this.compileExpression(target.expression);
          this.compileExpression(target.argumentExpression);
          this.emit(OP.CALL, 2);
        } else if (ts.isIdentifier(target)) {
          this.emit(OP.PUSH_FALSE);
        } else {
          this.error(node, 'Unsupported delete target in compiled UI program');
        }
        return;
      }
      case ts.SyntaxKind.ArrayLiteralExpression: {
        this.emit(OP.NEW_ARRAY);
        for (const element of node.elements) {
          if (ts.isSpreadElement(element)) { this.compileExpression(element.expression); this.emit(OP.ARRAY_EXTEND); }
          else if (ts.isOmittedExpression(element)) { this.emit(OP.PUSH_UNDEFINED); this.emit(OP.ARRAY_PUSH); }
          else { this.compileExpression(element); this.emit(OP.ARRAY_PUSH); }
        }
        return;
      }
      case ts.SyntaxKind.ObjectLiteralExpression: {
        this.emit(OP.NEW_OBJECT);
        for (const property of node.properties) {
          if (ts.isSpreadAssignment(property)) {
            this.compileExpression(property.expression);
            this.emit(OP.OBJECT_EXTEND);
            continue;
          }
          if (ts.isShorthandPropertyAssignment(property)) {
            this.loadIdentifier(property.name.text);
            this.emit(OP.OBJECT_SET, this.compiler.str(property.name.text));
            continue;
          }
          if (ts.isPropertyAssignment(property)) {
            if (ts.isComputedPropertyName(property.name)) {
              this.compileExpression(property.name.expression);
              this.compileExpression(property.initializer);
              this.emit(OP.OBJECT_SET_INDEX);
            } else if (ts.isIdentifier(property.name) || ts.isStringLiteral(property.name) || ts.isNumericLiteral(property.name)) {
              this.compileExpression(property.initializer);
              this.emit(OP.OBJECT_SET, this.compiler.str(property.name.text));
            } else this.error(property, 'Unsupported property name');
            continue;
          }
          if (ts.isMethodDeclaration(property)) {
            if (!ts.isIdentifier(property.name) && !ts.isStringLiteral(property.name) && !ts.isNumericLiteral(property.name))
              this.error(property, 'Computed object methods are not supported');
            this.emit(OP.MAKE_CLOSURE, this.compileNestedFunction(property, property.name.text));
            this.emit(OP.OBJECT_SET, this.compiler.str(property.name.text));
            continue;
          }
          this.error(property, 'Unsupported object literal member');
        }
        return;
      }
      case ts.SyntaxKind.PropertyAccessExpression: {
        this.compileExpression(node.expression);
        if (node.questionDotToken) {
          this.emit(OP.DUP);
          const ok = this.emitJump(OP.JUMP_IF_NON_NULLISH);
          this.emit(OP.POP);
          this.emit(OP.PUSH_UNDEFINED);
          const end = this.emitJump(OP.JUMP);
          this.patch(ok);
          this.emit(OP.GET_PROP, this.compiler.str(node.name.text));
          this.patch(end);
        } else this.emit(OP.GET_PROP, this.compiler.str(node.name.text));
        return;
      }
      case ts.SyntaxKind.ElementAccessExpression: {
        this.compileExpression(node.expression);
        if (node.questionDotToken) {
          this.emit(OP.DUP);
          const ok = this.emitJump(OP.JUMP_IF_NON_NULLISH);
          this.emit(OP.POP);
          this.emit(OP.PUSH_UNDEFINED);
          const end = this.emitJump(OP.JUMP);
          this.patch(ok);
          this.compileExpression(node.argumentExpression);
          this.emit(OP.GET_INDEX);
          this.patch(end);
        } else {
          this.compileExpression(node.argumentExpression);
          this.emit(OP.GET_INDEX);
        }
        return;
      }
      case ts.SyntaxKind.PrefixUnaryExpression: {
        const op = node.operator;
        if (op === ts.SyntaxKind.ExclamationToken || op === ts.SyntaxKind.MinusToken || op === ts.SyntaxKind.PlusToken || op === ts.SyntaxKind.TildeToken) {
          this.compileExpression(node.operand);
          this.emit(OP.UNARY, op === ts.SyntaxKind.ExclamationToken ? UOP.NOT : op === ts.SyntaxKind.MinusToken ? UOP.NEG : op === ts.SyntaxKind.PlusToken ? UOP.PLUS : UOP.BITNOT);
          return;
        }
        if (op === ts.SyntaxKind.PlusPlusToken || op === ts.SyntaxKind.MinusMinusToken) {
          this.emitUpdate(node.operand, op === ts.SyntaxKind.PlusPlusToken ? 1 : -1, false, node);
          return;
        }
        if (op === ts.SyntaxKind.VoidKeyword) {
          this.compileExpression(node.operand); this.emit(OP.POP); this.emit(OP.PUSH_UNDEFINED); return;
        }
        this.error(node, 'Unsupported unary operator in compiled UI program');
        return;
      }
      case ts.SyntaxKind.PostfixUnaryExpression: {
        this.emitUpdate(node.operand, node.operator === ts.SyntaxKind.PlusPlusToken ? 1 : -1, true, node);
        return;
      }
      case ts.SyntaxKind.TypeOfExpression: {
        this.compileExpression(node.expression);
        this.emit(OP.UNARY, UOP.TYPEOF);
        return;
      }
      case ts.SyntaxKind.VoidExpression: {
        this.compileExpression(node.expression);
        this.emit(OP.POP);
        this.emit(OP.PUSH_UNDEFINED);
        return;
      }
      case ts.SyntaxKind.BinaryExpression: this.compileBinary(node); return;
      case ts.SyntaxKind.ConditionalExpression: {
        this.compileExpression(node.condition);
        const otherwise = this.emitJump(OP.JUMP_IF_FALSE);
        this.compileExpression(node.whenTrue);
        const end = this.emitJump(OP.JUMP);
        this.patch(otherwise);
        this.compileExpression(node.whenFalse);
        this.patch(end);
        return;
      }
      case ts.SyntaxKind.CallExpression: this.compileCall(node); return;
      case ts.SyntaxKind.ArrowFunction:
      case ts.SyntaxKind.FunctionExpression:
        this.emit(OP.MAKE_CLOSURE, this.compileNestedFunction(node, node.name ? node.name.text : '<arrow>'));
        return;
      case ts.SyntaxKind.SequenceExpression: {
        for (let i = 0; i < node.expressions.length; i++) {
          this.compileExpression(node.expressions[i]);
          if (i < node.expressions.length - 1) this.emit(OP.POP);
        }
        return;
      }
      case ts.SyntaxKind.ChainExpression:
        this.compileExpression(node.expression);
        return;
      case ts.SyntaxKind.RegularExpressionLiteral: {
        const text = node.text;
        const slash = text.lastIndexOf('/');
        if (slash <= 0) this.error(node, 'Invalid regular expression literal');
        const pattern = text.slice(1, slash);
        const flags = text.slice(slash + 1);
        this.emit(OP.GET_GLOBAL, this.compiler.str('RegExp'));
        this.emitString(pattern);
        this.emitString(flags);
        this.emit(OP.CALL, 2);
        return;
      }
      case ts.SyntaxKind.NewExpression: {
        this.compileExpression(node.expression);
        const args = node.arguments || [];
        if (this.compileCallArguments(args)) this.emit(OP.CALL_METHOD_SPREAD, this.compiler.str('__new'));
        else this.emit(OP.CALL_METHOD, this.compiler.str('__new'), args.length);
        return;
      }
      case ts.SyntaxKind.ThisKeyword: {
        const resolved = this.resolve('$this');
        if (!resolved) this.error(node, '"this" is only supported inside class methods');
        this.emit(OP.LOAD_LOCAL, resolved.depth, resolved.slot);
        return;
      }
      case ts.SyntaxKind.ClassExpression: {
        if (node.name) {
          const temp = this.slots++;
          this.emitClassValue(node, node.name.text);
          this.emit(OP.STORE_LOCAL, 0, temp);
          this.emit(OP.LOAD_LOCAL, 0, temp);
        } else {
          this.emitClassValue(node, '<anonymous>');
        }
        return;
      }
      default:
        this.error(node, 'Unsupported expression in compiled UI program: ' + ts.SyntaxKind[node.kind]);
    }
  }

  emitUpdate(target, delta, postfix, node) {
    if (!ts.isIdentifier(target)) this.error(node, 'Unsupported update expression target');
    const resolved = this.resolve(target.text);
    if (!resolved) this.error(target, `Assignment to undeclared identifier '${target.text}'`);
    const temp = postfix ? this.slots++ : -1;
    this.loadIdentifier(target.text);
    this.emit(OP.UNARY, UOP.PLUS);
    if (postfix) { this.emit(OP.DUP); this.emit(OP.STORE_LOCAL, 0, temp); }
    this.emitNumber(delta);
    this.emit(OP.BINARY, BOP.ADD);
    if (postfix) { this.emit(OP.STORE_LOCAL, resolved.depth, resolved.slot); this.emit(OP.LOAD_LOCAL, 0, temp); }
    else { this.emit(OP.DUP); this.emit(OP.STORE_LOCAL, resolved.depth, resolved.slot); }
  }

  emitLogical(opcode, left, right) {
    this.compileExpression(left);
    this.emit(OP.DUP);
    const skip = this.emitJump(opcode);
    this.emit(OP.POP);
    this.compileExpression(right);
    this.patch(skip);
  }

  compileBinary(node) {
    const op = node.operatorToken.kind;
    if (op === ts.SyntaxKind.AmpersandAmpersandToken) { this.emitLogical(OP.JUMP_IF_FALSE, node.left, node.right); return; }
    if (op === ts.SyntaxKind.BarBarToken) { this.emitLogical(OP.JUMP_IF_TRUE, node.left, node.right); return; }
    if (op === ts.SyntaxKind.QuestionQuestionToken) { this.emitLogical(OP.JUMP_IF_NON_NULLISH, node.left, node.right); return; }
    if (op === ts.SyntaxKind.CommaToken) { this.compileExpression(node.left); this.emit(OP.POP); this.compileExpression(node.right); return; }
    if (op === ts.SyntaxKind.BarBarEqualsToken) { this.compileLogicalAssignment(node, OP.JUMP_IF_TRUE); return; }
    if (op === ts.SyntaxKind.AmpersandAmpersandEqualsToken) { this.compileLogicalAssignment(node, OP.JUMP_IF_FALSE); return; }
    if (op === ts.SyntaxKind.QuestionQuestionEqualsToken) { this.compileLogicalAssignment(node, OP.JUMP_IF_NON_NULLISH); return; }
    if (op === ts.SyntaxKind.InKeyword) {
      this.emit(OP.GET_GLOBAL, this.compiler.str('__hasProperty'));
      this.compileExpression(node.left);
      this.compileExpression(node.right);
      this.emit(OP.CALL, 2);
      return;
    }
    const assignments = new Map([
      [ts.SyntaxKind.EqualsToken, null], [ts.SyntaxKind.PlusEqualsToken, BOP.ADD], [ts.SyntaxKind.MinusEqualsToken, BOP.SUB],
      [ts.SyntaxKind.AsteriskEqualsToken, BOP.MUL], [ts.SyntaxKind.SlashEqualsToken, BOP.DIV],
      [ts.SyntaxKind.PercentEqualsToken, BOP.MOD], [ts.SyntaxKind.AmpersandEqualsToken, BOP.BIT_AND],
      [ts.SyntaxKind.BarEqualsToken, BOP.BIT_OR], [ts.SyntaxKind.CaretEqualsToken, BOP.BIT_XOR],
      [ts.SyntaxKind.LessThanLessThanEqualsToken, BOP.SHL], [ts.SyntaxKind.GreaterThanGreaterThanEqualsToken, BOP.SHR],
      [ts.SyntaxKind.GreaterThanGreaterThanGreaterThanEqualsToken, BOP.USHR],
    ]);
    if (assignments.has(op)) { this.compileAssignment(node, assignments.get(op)); return; }
    const binary = new Map([
      [ts.SyntaxKind.PlusToken, BOP.ADD], [ts.SyntaxKind.MinusToken, BOP.SUB], [ts.SyntaxKind.AsteriskToken, BOP.MUL],
      [ts.SyntaxKind.SlashToken, BOP.DIV], [ts.SyntaxKind.PercentToken, BOP.MOD], [ts.SyntaxKind.LessThanToken, BOP.LT],
      [ts.SyntaxKind.LessThanEqualsToken, BOP.LTE], [ts.SyntaxKind.GreaterThanToken, BOP.GT],
      [ts.SyntaxKind.GreaterThanEqualsToken, BOP.GTE], [ts.SyntaxKind.EqualsEqualsToken, BOP.LOOSE_EQ],
      [ts.SyntaxKind.ExclamationEqualsToken, BOP.LOOSE_NE], [ts.SyntaxKind.EqualsEqualsEqualsToken, BOP.STRICT_EQ],
      [ts.SyntaxKind.ExclamationEqualsEqualsToken, BOP.STRICT_NE], [ts.SyntaxKind.AmpersandToken, BOP.BIT_AND],
      [ts.SyntaxKind.BarToken, BOP.BIT_OR], [ts.SyntaxKind.CaretToken, BOP.BIT_XOR],
      [ts.SyntaxKind.LessThanLessThanToken, BOP.SHL], [ts.SyntaxKind.GreaterThanGreaterThanToken, BOP.SHR],
      [ts.SyntaxKind.GreaterThanGreaterThanGreaterThanToken, BOP.USHR],
    ]);
    const index = binary.get(op);
    if (index === undefined) this.error(node, 'Unsupported binary operator in compiled UI program: ' + ts.SyntaxKind[op]);
    this.compileExpression(node.left);
    this.compileExpression(node.right);
    this.emit(OP.BINARY, index);
  }

  compileLogicalAssignment(node, skipOpcode) {
    const left = node.left;
    if (ts.isIdentifier(left)) {
      const resolved = this.resolve(left.text);
      if (!resolved) this.error(left, `Assignment to undeclared identifier '${left.text}'`);
      this.loadIdentifier(left.text);
      this.emit(OP.DUP);
      const keep = this.emitJump(skipOpcode);
      this.emit(OP.POP);
      this.compileExpression(node.right);
      this.emit(OP.DUP);
      this.emit(OP.STORE_LOCAL, resolved.depth, resolved.slot);
      this.patch(keep);
      return;
    }
    if (ts.isPropertyAccessExpression(left)) {
      const object = this.slots++;
      this.compileExpression(left.expression);
      this.emit(OP.STORE_LOCAL, 0, object);
      this.emit(OP.LOAD_LOCAL, 0, object);
      this.emit(OP.GET_PROP, this.compiler.str(left.name.text));
      this.emit(OP.DUP);
      const keep = this.emitJump(skipOpcode);
      this.emit(OP.POP);
      this.emit(OP.LOAD_LOCAL, 0, object);
      this.compileExpression(node.right);
      this.emit(OP.SET_PROP, this.compiler.str(left.name.text));
      this.patch(keep);
      return;
    }
    if (ts.isElementAccessExpression(left)) {
      const object = this.slots++, key = this.slots++;
      this.compileExpression(left.expression);
      this.emit(OP.STORE_LOCAL, 0, object);
      this.compileExpression(left.argumentExpression);
      this.emit(OP.STORE_LOCAL, 0, key);
      this.emit(OP.LOAD_LOCAL, 0, object);
      this.emit(OP.LOAD_LOCAL, 0, key);
      this.emit(OP.GET_INDEX);
      this.emit(OP.DUP);
      const keep = this.emitJump(skipOpcode);
      this.emit(OP.POP);
      this.emit(OP.LOAD_LOCAL, 0, object);
      this.emit(OP.LOAD_LOCAL, 0, key);
      this.compileExpression(node.right);
      this.emit(OP.SET_INDEX);
      this.patch(keep);
      return;
    }
    this.error(node, 'Unsupported logical assignment target in compiled UI program');
  }

  compileAssignment(node, binaryOp) {
    const left = node.left;
    if (ts.isIdentifier(left)) {
      const resolved = this.resolve(left.text);
      if (!resolved) this.error(left, `Assignment to undeclared identifier '${left.text}'`);
      if (binaryOp === null) this.compileExpression(node.right);
      else {
        this.loadIdentifier(left.text);
        this.compileExpression(node.right);
        this.emit(OP.BINARY, binaryOp);
      }
      this.emit(OP.DUP);
      this.emit(OP.STORE_LOCAL, resolved.depth, resolved.slot);
      return;
    }
    if (ts.isPropertyAccessExpression(left)) {
      if (binaryOp === null) {
        this.compileExpression(left.expression);
        this.compileExpression(node.right);
        this.emit(OP.SET_PROP, this.compiler.str(left.name.text));
      } else {
        const object = this.slots++;
        this.compileExpression(left.expression);
        this.emit(OP.STORE_LOCAL, 0, object);
        this.emit(OP.LOAD_LOCAL, 0, object);
        this.emit(OP.GET_PROP, this.compiler.str(left.name.text));
        this.compileExpression(node.right);
        this.emit(OP.BINARY, binaryOp);
        this.emit(OP.DUP);
        this.emit(OP.SET_PROP, this.compiler.str(left.name.text));
      }
      return;
    }
    if (ts.isElementAccessExpression(left)) {
      if (binaryOp === null) {
        this.compileExpression(left.expression);
        this.compileExpression(left.argumentExpression);
        this.compileExpression(node.right);
        this.emit(OP.SET_INDEX);
      } else {
        const object = this.slots++, key = this.slots++;
        this.compileExpression(left.expression); this.emit(OP.STORE_LOCAL, 0, object);
        this.compileExpression(left.argumentExpression); this.emit(OP.STORE_LOCAL, 0, key);
        this.emit(OP.LOAD_LOCAL, 0, object); this.emit(OP.LOAD_LOCAL, 0, key); this.emit(OP.GET_INDEX);
        this.compileExpression(node.right);
        this.emit(OP.BINARY, binaryOp);
        const value = this.slots++;
        this.emit(OP.STORE_LOCAL, 0, value);
        this.emit(OP.LOAD_LOCAL, 0, object);
        this.emit(OP.LOAD_LOCAL, 0, key);
        this.emit(OP.LOAD_LOCAL, 0, value);
        this.emit(OP.SET_INDEX);
        this.emit(OP.POP);
        this.emit(OP.LOAD_LOCAL, 0, value);
      }
      return;
    }
    if (ts.isObjectLiteralExpression(left) || ts.isArrayLiteralExpression(left)) {
      if (binaryOp !== null) this.error(node, 'Destructuring assignment does not support compound operators');
      this.compileExpression(node.right);
      this.emitAssignmentDestructure(left);
      return;
    }
    this.error(node, 'Unsupported assignment target in compiled UI program');
  }

  emitAssignmentDestructure(pattern) {
    if (ts.isObjectLiteralExpression(pattern)) {
      const temp = this.slots++;
      this.emit(OP.STORE_LOCAL, 0, temp);
      const excluded = [];
      for (const element of pattern.properties) {
        if (ts.isSpreadAssignment(element)) {
          this.emit(OP.LOAD_LOCAL, 0, temp);
          this.emit(OP.REST_OBJECT, excluded.length);
          for (const key of excluded) this.emit(this.compiler.str(key));
          this.emitPattern(element.expression, null);
          continue;
        }
        if (ts.isShorthandPropertyAssignment(element)) {
          excluded.push(element.name.text);
          this.emit(OP.LOAD_LOCAL, 0, temp);
          this.emit(OP.GET_PROP, this.compiler.str(element.name.text));
          if (element.objectAssignmentInitializer) this.emitDefaultIfUndefined(element.objectAssignmentInitializer);
          this.emitPattern(element.name, null);
          continue;
        }
        if (ts.isPropertyAssignment(element)) {
          if (!ts.isIdentifier(element.name) && !ts.isStringLiteral(element.name) && !ts.isNumericLiteral(element.name))
            this.error(element, 'Computed destructuring assignment keys are not supported');
          const key = element.name.text;
          excluded.push(key);
          this.emit(OP.LOAD_LOCAL, 0, temp);
          this.emit(OP.GET_PROP, this.compiler.str(key));
          const init = element.initializer;
          if (ts.isBinaryExpression(init) && init.operatorToken.kind === ts.SyntaxKind.EqualsToken) {
            this.emitDefaultIfUndefined(init.right);
            this.emitPattern(init.left, null);
          } else this.emitPattern(init, null);
          continue;
        }
        this.error(element, 'Unsupported destructuring assignment element');
      }
      return;
    }
    const temp = this.slots++;
    this.emit(OP.STORE_LOCAL, 0, temp);
    let index = 0;
    for (const element of pattern.elements) {
      if (ts.isOmittedExpression(element)) { index++; continue; }
      if (ts.isSpreadElement(element)) {
        this.emit(OP.LOAD_LOCAL, 0, temp);
        this.emit(OP.REST_ARRAY, index);
        this.emitPattern(element.expression, null);
        break;
      }
      this.emit(OP.LOAD_LOCAL, 0, temp);
      this.emitNumber(index);
      this.emit(OP.GET_INDEX);
      if (ts.isBinaryExpression(element) && element.operatorToken.kind === ts.SyntaxKind.EqualsToken) {
        this.emitDefaultIfUndefined(element.right);
        this.emitPattern(element.left, null);
      } else this.emitPattern(element, null);
      index++;
    }
  }

  compileCallArguments(args) {
    const spread = args.some(arg => ts.isSpreadElement(arg));
    if (!spread) {
      for (const arg of args) this.compileExpression(arg);
      return false;
    }
    this.emit(OP.NEW_ARRAY);
    for (const arg of args) {
      if (ts.isSpreadElement(arg)) { this.compileExpression(arg.expression); this.emit(OP.ARRAY_EXTEND); }
      else { this.compileExpression(arg); this.emit(OP.ARRAY_PUSH); }
    }
    return true;
  }

  compileCall(node) {
    const callee = node.expression;
    if (ts.isSuperKeyword(callee)) {
      this.compileSuperCall(node);
      return;
    }
    if (ts.isPropertyAccessExpression(callee)) {
      this.compileExpression(callee.expression);
      let end = null;
      if (callee.questionDotToken) {
        this.emit(OP.DUP);
        const ok = this.emitJump(OP.JUMP_IF_NON_NULLISH);
        this.emit(OP.POP);
        this.emit(OP.PUSH_UNDEFINED);
        end = this.emitJump(OP.JUMP);
        this.patch(ok);
      }
      if (this.compileCallArguments(node.arguments)) this.emit(OP.CALL_METHOD_SPREAD, this.compiler.str(callee.name.text));
      else this.emit(OP.CALL_METHOD, this.compiler.str(callee.name.text), node.arguments.length);
      if (end !== null) this.patch(end);
      return;
    }
    if (ts.isElementAccessExpression(callee)) {
      this.compileExpression(callee.expression);
      this.compileExpression(callee.argumentExpression);
      this.emit(OP.GET_INDEX);
      if (this.compileCallArguments(node.arguments)) this.emit(OP.CALL_SPREAD);
      else this.emit(OP.CALL, node.arguments.length);
      return;
    }
    this.compileExpression(callee);
    if (node.questionDotToken) {
      this.emit(OP.DUP);
      const ok = this.emitJump(OP.JUMP_IF_NON_NULLISH);
      this.emit(OP.POP);
      this.emit(OP.PUSH_UNDEFINED);
      const end = this.emitJump(OP.JUMP);
      this.patch(ok);
      if (this.compileCallArguments(node.arguments)) this.emit(OP.CALL_SPREAD);
      else this.emit(OP.CALL, node.arguments.length);
      this.patch(end);
      return;
    }
    if (this.compileCallArguments(node.arguments)) this.emit(OP.CALL_SPREAD);
    else this.emit(OP.CALL, node.arguments.length);
  }

  compileSuperCall(node) {
    const superRef = this.resolve('$super');
    if (!superRef) this.error(node, 'super() is only supported inside a class constructor');
    const thisRef = this.resolve('$this');
    if (!thisRef) this.error(node, 'super() requires a class this binding');
    const args = node.arguments || [];
    this.emit(OP.LOAD_LOCAL, superRef.depth, superRef.slot);
    if (args.some(arg => ts.isSpreadElement(arg))) {
      this.emit(OP.NEW_ARRAY);
      this.emit(OP.LOAD_LOCAL, thisRef.depth, thisRef.slot);
      this.emit(OP.ARRAY_PUSH);
      for (const arg of args) {
        if (ts.isSpreadElement(arg)) { this.compileExpression(arg.expression); this.emit(OP.ARRAY_EXTEND); }
        else { this.compileExpression(arg); this.emit(OP.ARRAY_PUSH); }
      }
      this.emit(OP.CALL_METHOD_SPREAD, this.compiler.str('__construct'));
      return;
    }
    this.emit(OP.LOAD_LOCAL, thisRef.depth, thisRef.slot);
    for (const arg of args) this.compileExpression(arg);
    this.emit(OP.CALL_METHOD, this.compiler.str('__construct'), args.length + 1);
  }
}

function containsReturn(node) {
  return containsNode(node, candidate =>
    ts.isReturnStatement(candidate));
}

function containsAbrupt(node) {
  return containsNode(node, candidate =>
    ts.isReturnStatement(candidate) || ts.isBreakStatement(candidate) || ts.isContinueStatement(candidate));
}

function containsNode(node, predicate) {
  if (!node) return false;
  let found = false;
  const visit = candidate => {
    if (found) return;
    if (candidate !== node && (ts.isFunctionDeclaration(candidate) || ts.isFunctionExpression(candidate)
        || ts.isArrowFunction(candidate) || ts.isClassDeclaration(candidate) || ts.isClassExpression(candidate))) return;
    if (predicate(candidate)) { found = true; return; }
    ts.forEachChild(candidate, visit);
  };
  visit(node);
  return found;
}

function patternNames(pattern) {
  const names = [];
  const visit = (node) => {
    if (!node) return;
    if (ts.isIdentifier(node)) { names.push(node.text); return; }
    if (ts.isObjectBindingPattern(node)) { for (const element of node.elements) visit(element.name); return; }
    if (ts.isArrayBindingPattern(node)) {
      for (const element of node.elements) if (!ts.isOmittedExpression(element)) visit(element.name);
    }
  };
  visit(pattern);
  return names;
}

return compile;
