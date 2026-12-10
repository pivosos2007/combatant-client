/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
if (ts.version !== "5.8.3") throw new Error("Unsupported TypeScript compiler: " + ts.version);
const options = Object.freeze({
    target: ts.ScriptTarget.ES2022,
    module: ts.ModuleKind.ESNext,
    moduleDetection: ts.ModuleDetectionKind.Force,
    isolatedModules: true,
    verbatimModuleSyntax: true,
    allowJs: true,
    jsx: ts.JsxEmit.React,
    jsxFactory: "ui.h",
    jsxFragmentFactory: "ui.Fragment",
    sourceMap: true,
    inlineSources: true,
    newLine: ts.NewLineKind.LineFeed,
});
return function transpile(id, source) {
    const fileName = id.slice(id.indexOf(":") + 1);
    const ast = ts.createSourceFile(fileName, source, ts.ScriptTarget.Latest, false);
    for (const pragma of ["jsx", "jsxfrag", "jsxruntime", "jsximportsource"]) {
        if (ast.pragmas.has(pragma)) {
            return { error: id + ": JSX compiler pragmas cannot override the UI authoring contract" };
        }
    }
    for (const statement of ast.statements) {
        if (ts.isImportEqualsDeclaration(statement) || (ts.isExportAssignment(statement) && statement.isExportEquals)) {
            const pos = ast.getLineAndCharacterOfPosition(statement.getStart(ast));
            return { error: id + ":" + (pos.line + 1) + ":" + (pos.character + 1) + ": CommonJS import/export is not supported" };
        }
    }
    const emitted = ts.transpileModule(source, { fileName, compilerOptions: options, reportDiagnostics: true });
    const errors = [...ast.parseDiagnostics, ...(emitted.diagnostics ?? [])]
        .filter(d => d.category === ts.DiagnosticCategory.Error)
        .map(d => {
            const pos = d.file && d.start !== undefined ? d.file.getLineAndCharacterOfPosition(d.start) : null;
            return id + (pos ? ":" + (pos.line + 1) + ":" + (pos.character + 1) : "")
                + " TS" + d.code + ": " + ts.flattenDiagnosticMessageText(d.messageText, "\n");
        });
    if (errors.length) return { error: [...new Set(errors)].join("\n") };
    const map = JSON.parse(emitted.sourceMapText);
    map.file = id;
    map.sources = [id];
    delete map.sourceRoot;
    const end = emitted.outputText.lastIndexOf("\n//# sourceMappingURL=");
    if (end < 0) throw new Error("Missing compiler source map: " + id);
    return { code: emitted.outputText.slice(0, end + 1), map: JSON.stringify(map) };
};
