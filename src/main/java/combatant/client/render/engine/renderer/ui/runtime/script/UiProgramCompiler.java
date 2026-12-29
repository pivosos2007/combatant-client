/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * In-game compiler entry point. Compiles a UI module graph into {@link UiProgram} and caches
 * the result by source-graph content hash. Call only during load or reload.
 */
public final class UiProgramCompiler {
    public static final class CompileFailure extends RuntimeException {
        CompileFailure(String message) { super(message); }
    }

    private static final int MAX_CACHE = 64;
    private static final Map<String, Object> CACHE = new LinkedHashMap<>(MAX_CACHE + 1, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
            return size() > MAX_CACHE;
        }
    };
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static int compiledCount;
    private static int cacheHits;
    private static long compileNanos;

    private UiProgramCompiler() { }

    /** Returns a cached compiled program or compiles the module graph in-game. */
    public static UiProgram compile(UiScriptModule module) {
        if (module == null) throw new CompileFailure("Script module is null");
        UiScriptModuleLoader.SourceSet sources = module.sources();
        String entry = module.id().toString();
        Map<String, String> modules = collect(sources, module.id());
        if (!modules.containsKey(entry)) throw new CompileFailure("Entry module source unavailable: " + entry);
        String key = UiProgram.graphKey(entry, modules);
        synchronized (CACHE) {
            Object cached = CACHE.get(key);
            if (cached instanceof UiProgram program) { cacheHits++; return program; }
            if (cached instanceof String failure) throw new CompileFailure(failure);
        }
        long started = System.nanoTime();
        JsonObject request = new JsonObject();
        request.addProperty("entry", entry);
        JsonObject moduleObject = new JsonObject();
        for (var source : modules.entrySet()) moduleObject.addProperty(source.getKey(), source.getValue());
        request.add("modules", moduleObject);
        request.add("contract", JsonParser.parseString(UiAuthoringContract.rawJson()));
        String artifact = UiProgramCompilerProgram.compile(GSON.toJson(request));
        JsonObject result = JsonParser.parseString(artifact).getAsJsonObject();
        if (result.has("error")) {
            String failure = result.get("error").getAsString();
            synchronized (CACHE) { CACHE.put(key, failure); }
            throw new CompileFailure(failure);
        }
        UiProgram program;
        try {
            program = UiProgram.parse(artifact);
        } catch (RuntimeException failure) {
            String message = "Invalid compiled UI program: " + failure.getMessage();
            synchronized (CACHE) { CACHE.put(key, message); }
            throw new CompileFailure(message);
        }
        synchronized (CACHE) { CACHE.put(key, program); compiledCount++; compileNanos += System.nanoTime() - started; }
        return program;
    }

    /** True when the module graph can be compiled; compilation errors are reported once and cached. */
    public static boolean canCompile(UiScriptModule module) {
        try { compile(module); return true; }
        catch (CompileFailure failure) { return false; }
    }

    public static int compiledCount() { synchronized (CACHE) { return compiledCount; } }
    public static int cacheHits() { synchronized (CACHE) { return cacheHits; } }
    public static long compileNanos() { synchronized (CACHE) { return compileNanos; } }

    public static void clearCache() { synchronized (CACHE) { CACHE.clear(); compiledCount = 0; cacheHits = 0; compileNanos = 0; } }

    private static Map<String, String> collect(UiScriptModuleLoader.SourceSet sources, UiScriptModuleId entry) {
        Map<String, String> result = new TreeMap<>();
        Set<String> visited = new HashSet<>();
        Deque<UiScriptModuleId> pending = new ArrayDeque<>();
        pending.add(entry);
        while (!pending.isEmpty()) {
            UiScriptModuleId id = pending.removeFirst();
            if (!visited.add(id.toString())) continue;
            String code = sources.code(id);
            if (code == null) continue;
            result.put(id.toString(), code);
            for (String specifier : importSpecifiers(code)) {
                if (isExternal(specifier)) continue;
                if (!specifier.startsWith(".")) continue;
                UiScriptModuleId resolved = resolve(sources, id, specifier);
                if (resolved != null && !visited.contains(resolved.toString())) pending.addLast(resolved);
            }
        }
        return result;
    }

    /** Collects relative ESM import specifiers for reachable-module discovery. */
    private static List<String> importSpecifiers(String source) {
        ArrayList<String> out = new ArrayList<>();
        int length = source.length();
        int i = 0;
        while (i < length) {
            char c = source.charAt(i);
            if (c == '/' && i + 1 < length && source.charAt(i + 1) == '/') {
                i += 2;
                while (i < length && source.charAt(i) != '\n') i++;
                continue;
            }
            if (c == '/' && i + 1 < length && source.charAt(i + 1) == '*') {
                int end = source.indexOf("*/", i + 2);
                i = end < 0 ? length : end + 2;
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                i = skipString(source, i, c);
                continue;
            }
            if (!Character.isJavaIdentifierStart(c)) { i++; continue; }
            int start = i++;
            while (i < length && Character.isJavaIdentifierPart(source.charAt(i))) i++;
            String word = source.substring(start, i);
            if (!word.equals("import") && !word.equals("export")) continue;
            int cursor = i;
            // Skip whitespace/comments after the keyword.
            cursor = skipTrivia(source, cursor);
            if (cursor >= length) break;
            char next = source.charAt(cursor);
            if (next == '\'' || next == '"') {
                int stringEnd = skipString(source, cursor, next);
                out.add(unescape(source.substring(cursor + 1, Math.max(cursor + 1, stringEnd - 1))));
                i = stringEnd;
                continue;
            }
            if (next == '.' || next == '(') continue; // import.meta / dynamic import handled elsewhere
            if (!word.equals("import")) {
                // export const/let/var/function/class/default/interface/enum/type declarations do not re-export a module.
                int after = cursor;
                int wordStart = after;
                while (after < length && Character.isJavaIdentifierPart(source.charAt(after))) after++;
                String head = source.substring(wordStart, after);
                if (head.equals("const") || head.equals("let") || head.equals("var") || head.equals("function")
                        || head.equals("class") || head.equals("default") || head.equals("async")
                        || head.equals("interface") || head.equals("enum") || head.equals("type")) {
                    continue;
                }
            }
            boolean expectingFrom = true;
            int depth = 0;
            int scan = cursor;
            while (scan < length) {
                scan = skipTrivia(source, scan);
                if (scan >= length) break;
                char ch = source.charAt(scan);
                if (ch == '\'' || ch == '"') {
                    int stringEnd = skipString(source, scan, ch);
                    if (depth == 0 && expectingFrom) {
                        out.add(unescape(source.substring(scan + 1, Math.max(scan + 1, stringEnd - 1))));
                        i = stringEnd;
                        break;
                    }
                    scan = stringEnd;
                    continue;
                }
                if (ch == '`') { scan = skipString(source, scan, ch); continue; }
                if (ch == '/' && scan + 1 < length && source.charAt(scan + 1) == '/') {
                    scan += 2;
                    while (scan < length && source.charAt(scan) != '\n') scan++;
                    continue;
                }
                if (ch == '/' && scan + 1 < length && source.charAt(scan + 1) == '*') {
                    int end = source.indexOf("*/", scan + 2);
                    scan = end < 0 ? length : end + 2;
                    continue;
                }
                if (ch == '{' || ch == '(' || ch == '[') { depth++; scan++; continue; }
                if (ch == '}' || ch == ')' || ch == ']') { if (depth > 0) depth--; scan++; continue; }
                if (ch == ';' && depth == 0) break;
                if (Character.isJavaIdentifierStart(ch)) {
                    int tokenStart = scan++;
                    while (scan < length && Character.isJavaIdentifierPart(source.charAt(scan))) scan++;
                    String token = source.substring(tokenStart, scan);
                    if (depth == 0 && token.equals("from")) expectingFrom = true;
                    else if (depth == 0 && !token.equals("as")) expectingFrom = false;
                    continue;
                }
                scan++;
            }
            i = Math.max(i, scan);
        }
        return out;
    }

    private static int skipTrivia(String source, int index) {
        int length = source.length();
        while (index < length) {
            char c = source.charAt(index);
            if (Character.isWhitespace(c)) { index++; continue; }
            if (c == '/' && index + 1 < length && source.charAt(index + 1) == '/') {
                index += 2;
                while (index < length && source.charAt(index) != '\n') index++;
                continue;
            }
            if (c == '/' && index + 1 < length && source.charAt(index + 1) == '*') {
                int end = source.indexOf("*/", index + 2);
                index = end < 0 ? length : end + 2;
                continue;
            }
            break;
        }
        return index;
    }

    private static int skipString(String source, int index, char quote) {
        int length = source.length();
        int i = index + 1;
        while (i < length) {
            char c = source.charAt(i);
            if (c == '\\') { i += 2; continue; }
            if (c == quote) return i + 1;
            i++;
        }
        return length;
    }

    private static String unescape(String value) {
        return value.replace("\\'", "'").replace("\\\"", "\"");
    }

    private static boolean isExternal(String specifier) {
        String name = specifier.replace('\\', '/');
        return name.endsWith("/api/animate.js") || name.endsWith("/api/theme-effects.js")
                || name.endsWith("/api/paint.js");
    }

    private static UiScriptModuleId resolve(UiScriptModuleLoader.SourceSet sources, UiScriptModuleId owner, String specifier) {
        UiScriptModuleId requested;
        try { requested = UiScriptModuleId.resolveImport(owner, specifier); }
        catch (IllegalArgumentException failure) {
            String normalized = specifier.replace('\\', '/');
            while (normalized.startsWith("../")) normalized = normalized.substring(3);
            try { requested = new UiScriptModuleId(owner.namespace(), normalized); }
            catch (IllegalArgumentException invalid) { return null; }
        }
        List<UiScriptModuleId> candidates = candidates(requested);
        for (UiScriptModuleId candidate : candidates) {
            if (sources.code(candidate) != null) return candidate;
        }
        return null;
    }

    private static List<UiScriptModuleId> candidates(UiScriptModuleId requested) {
        List<UiScriptModuleId> candidates = new ArrayList<>(4);
        candidates.add(requested);
        String path = requested.path();
        if (path.endsWith(".js")) {
            String base = path.substring(0, path.length() - 3);
            candidates.add(new UiScriptModuleId(requested.namespace(), base + ".ts"));
            candidates.add(new UiScriptModuleId(requested.namespace(), base + ".tsx"));
            candidates.add(new UiScriptModuleId(requested.namespace(), base + ".jsx"));
        } else if (path.endsWith(".jsx")) {
            candidates.add(new UiScriptModuleId(requested.namespace(), path.substring(0, path.length() - 4) + ".tsx"));
        } else if (path.endsWith(".mjs")) {
            candidates.add(new UiScriptModuleId(requested.namespace(), path.substring(0, path.length() - 4) + ".ts"));
        } else {
            for (String extension : List.of(".js", ".ts", ".tsx", ".jsx")) {
                candidates.add(new UiScriptModuleId(requested.namespace(), path + extension));
            }
        }
        return candidates;
    }
}
