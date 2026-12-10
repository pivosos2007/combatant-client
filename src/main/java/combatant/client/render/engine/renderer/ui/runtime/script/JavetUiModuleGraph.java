/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.exceptions.JavetError;
import com.caoccao.javet.exceptions.JavetException;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.interop.callback.IV8ModuleResolver;
import com.caoccao.javet.values.V8Value;
import com.caoccao.javet.values.reference.IV8Module;
import com.caoccao.javet.values.reference.V8Module;
import com.caoccao.javet.values.reference.V8ValueObject;
import com.caoccao.javet.values.reference.V8ValuePromise;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Static ESM graph for one detached resource generation in one isolate. */
final class JavetUiModuleGraph implements IV8ModuleResolver, AutoCloseable {
    private static final java.util.concurrent.atomic.AtomicLong NEXT_GRAPH = new java.util.concurrent.atomic.AtomicLong();
    private final JavetScriptSession session;
    private UiScriptModuleLoader.SourceSet sources;
    private final String prefix;
    private final JavetUiModuleGraph core;
    private final Map<UiScriptModuleId, CompiledModule> compiled = new LinkedHashMap<>();
    private final Set<UiScriptModule.ImportRequest> imports = new LinkedHashSet<>();
    private boolean closed;

    private record CompiledModule(V8Module handle, String source) { }

    JavetUiModuleGraph(JavetScriptSession session, UiScriptModuleLoader.SourceSet sources) {
        this(session, sources, null);
    }

    JavetUiModuleGraph(JavetScriptSession session, UiScriptModuleLoader.SourceSet sources, JavetUiModuleGraph core) {
        this.session = session;
        this.sources = sources;
        this.core = core;
        prefix = "combatant-ui/" + sources.generation() + "/" + NEXT_GRAPH.incrementAndGet() + "/";
    }

    V8ValueObject evaluate(UiScriptModuleId id) throws JavetException {
        V8Module module = compile(id);
        if (module.getStatus() == IV8Module.Uninstantiated && !module.instantiate()) {
            throw new IllegalStateException("Cannot instantiate UI module " + id);
        }
        if (module.getStatus() == IV8Module.Instantiated) {
            try (V8Value result = module.evaluate(true)) {
                if (result instanceof V8ValuePromise promise) {
                    promise.markAsHandled();
                    if (promise.isPending()) {
                        throw new IllegalStateException("Asynchronous module initialization is not supported: " + id);
                    }
                    if (promise.isRejected()) {
                        try (V8Value error = promise.getResult()) {
                            throw new IllegalStateException("UI module evaluation failed: " + id + ": " + error);
                        }
                    }
                }
            }
        }
        if (module.getStatus() != IV8Module.Evaluated) {
            throw new IllegalStateException("UI module did not evaluate: " + id + " (" + module.getStatus() + ")");
        }
        V8Value value = module.getNamespace();
        if (value instanceof V8ValueObject namespace) return namespace;
        if (value != null) value.close();
        throw new IllegalStateException("UI module namespace unavailable: " + id);
    }

    Set<UiScriptModule.ImportRequest> imports() { return Set.copyOf(imports); }

    /** Static linking is complete: retain only the source strings for modules actually compiled. */
    void seal() {
        if (closed) throw new IllegalStateException("UI module graph is closed");
        sources = null;
    }

    boolean matches(UiScriptModuleLoader.SourceSet next) {
        if (closed) return false;
        for (var entry : compiled.entrySet()) {
            UiScriptModuleId id = entry.getKey();
            if (next.failure(id) != null || !entry.getValue().source.equals(next.code(id))) return false;
        }
        for (UiScriptModule.ImportRequest request : imports) {
            if (!request.resolved().equals(next.resolve(request.requested()))) return false;
        }
        return true;
    }

    @Override
    public String getAbsoluteResourceName(V8Runtime runtime, String specifier, IV8Module referrer) throws JavetException {
        try {
            return resourceName(resolveId(specifier, referrer));
        } catch (JavetException | RuntimeException failure) {
            closeFailedReferrer(referrer, failure);
            throw failure;
        }
    }

    @Override
    public IV8Module resolve(V8Runtime runtime, String specifier, IV8Module referrer) throws JavetException {
        try {
            return compile(resolveId(specifier, referrer));
        } catch (JavetException | RuntimeException failure) {
            closeFailedReferrer(referrer, failure);
            throw failure;
        }
    }

    private static void closeFailedReferrer(IV8Module referrer, Throwable failure) {
        // Javet 6.0.3 attempts JNI close with a pending Java exception after resolver failure.
        if (referrer == null) return;
        try { referrer.close(true); }
        catch (JavetException cleanup) { failure.addSuppressed(cleanup); }
    }

    private UiScriptModuleId resolveId(String specifier, IV8Module referrer) throws JavetException {
        if (sources == null) throw moduleError(JavetError.ModulePermissionDenied, specifier + " (static graph sealed)");
        if (referrer == null) throw moduleError(JavetError.ModulePermissionDenied, specifier + " (missing referrer)");
        String name = referrer.getResourceName();
        if (name == null || !name.startsWith(prefix)) {
            throw moduleError(JavetError.ModulePermissionDenied, specifier + " from " + name);
        }
        UiScriptModuleId owner = UiScriptModuleId.of(name.substring(prefix.length()));
        UiScriptModuleId requested;
        try {
            requested = UiScriptModuleId.resolveImport(owner, specifier);
        } catch (IllegalArgumentException failure) {
            throw new JavetException(JavetError.ModulePermissionDenied,
                    Map.of("moduleName", specifier + " from " + owner), failure);
        }
        UiScriptModuleId resolved = sources.resolve(requested);
        if (resolved == null) throw moduleError(JavetError.ModuleNotFound, specifier + " from " + owner);
        imports.add(new UiScriptModule.ImportRequest(requested, resolved));
        return resolved;
    }

    private static JavetException moduleError(JavetError error, String name) {
        return new JavetException(error, Map.of("moduleName", name));
    }

    private boolean shared(UiScriptModuleId id) {
        return core != null && (id.equals(UiScriptModuleLoader.API) || id.equals(UiScriptModuleLoader.TRACKER));
    }

    private String resourceName(UiScriptModuleId id) { return shared(id) ? core.resourceName(id) : prefix + id; }

    private V8Module compile(UiScriptModuleId id) throws JavetException {
        if (closed) throw new IllegalStateException("UI module graph is closed");
        if (shared(id)) return core.compile(id);
        CompiledModule existing = compiled.get(id);
        if (existing != null) return existing.handle;
        if (sources == null) throw moduleError(JavetError.ModulePermissionDenied, id + " (static graph sealed)");
        String source = sources.code(id);
        if (sources.failure(id) != null) {
            throw moduleError(JavetError.ModulePermissionDenied, id + ": " + sources.failure(id));
        }
        if (source == null) throw moduleError(JavetError.ModuleNotFound, id.toString());
        // compileV8Module(true) registers the handle with Javet before instantiation, including cycles.
        V8Module module = session.compileModule(resourceName(id), sources.executableCode(id), sources.bytecode(id));
        compiled.put(id, new CompiledModule(module, source));
        if (sources.bytecode(id) == null) sources.cacheBytecode(id, module.getCachedData());
        return module;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        try {
            if (session.isUsable()) {
                for (CompiledModule module : compiled.values()) {
                    try { session.releaseModule(module.handle); }
                    catch (JavetException failure) {
                        combatant.client.util.logging.DebugLog.warn("[Javet] Failed to release graph module: %s", failure);
                    }
                }
            }
        } finally {
            sources = null;
            compiled.clear();
            imports.clear();
        }
    }
}
