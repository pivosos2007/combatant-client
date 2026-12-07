/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.exceptions.JavetException;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.values.V8Value;
import com.caoccao.javet.values.reference.V8ValueFunction;
import com.caoccao.javet.values.reference.V8ValueObject;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class JavetUiEngine implements UiScriptEngine {
    private static final String BOOTSTRAP_SOURCE = """
            globalThis.global = globalThis;
            globalThis.console = globalThis.console || {
              log() {}, info() {}, warn() {}, error() {}, debug() {}, trace() {}
            };
            """;

    private static final String RESOLVE_RENDER_SOURCE = """
            const defaultExport = namespace.default;
            let render;
            if (typeof namespace.render === "function") render = namespace.render.bind(undefined);
            else if (typeof namespace.buildTemplate === "function") render = namespace.buildTemplate.bind(undefined);
            else if (typeof defaultExport === "function") render = defaultExport.bind(undefined);
            else if (defaultExport && typeof defaultExport.render === "function") render = defaultExport.render.bind(defaultExport);
            else if (defaultExport && typeof defaultExport.buildTemplate === "function") render = defaultExport.buildTemplate.bind(defaultExport);
            if (typeof render !== "function") throw new Error("Script module does not export render(ctx)");
            if (typeof track !== "function" || track.length !== 2) {
              throw new Error("Incompatible UI dependency tracker");
            }
            return { render, tracked: track.bind(undefined, render) };
            """;

    private final Thread owner = Thread.currentThread();
    private final UiScriptObjectConverter converter = new UiScriptObjectConverter();
    private final Map<String, Object> reusableContext = new LinkedHashMap<>(6);
    private final java.util.Set<InstanceImpl> instances = new java.util.HashSet<>();
    private JavetScriptSession session;
    private final List<Core> cores = new ArrayList<>();
    private Core warmCore;
    private boolean closed;
    private long isolateCreations;

    private void checkOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("UI engine accessed outside its lane");
    }

    @Override public Instance openInstance() {
        checkOwner();
        if (closed) throw new IllegalStateException("UI engine is closed");
        InstanceImpl instance = new InstanceImpl();
        instances.add(instance);
        return instance;
    }

    long isolateCreations() { checkOwner(); return isolateCreations; }
    int instanceCount() { checkOwner(); return instances.size(); }
    int referenceCount() { checkOwner(); return session == null ? 0 : session.runtime().getReferenceCount(); }

    @Override public void close() {
        checkOwner();
        if (closed) return;
        closed = true;
        for (InstanceImpl instance : List.copyOf(instances)) instance.close();
        closeRuntime();
    }

    private Prepared bind(JavetScriptSession target, Core sharedCore, UiScriptModule module) throws JavetException {
        V8Runtime runtime = target.runtime();
        JavetUiModuleGraph graph = new JavetUiModuleGraph(target, module.sources(), sharedCore.graph);
        JavetScriptSession.Function render = null;
        JavetScriptSession.Function tracked = null;
        boolean published = false;
        sharedCore.activate();
        runtime.setV8ModuleResolver(graph);
        try (var guard = runtime.getGuard();
             V8ValueObject tracker = sharedCore.graph.evaluate(UiScriptModuleLoader.TRACKER);
             V8Value track = tracker.get("renderTracked");
             V8ValueObject namespace = graph.evaluate(module.id());
             V8ValueFunction binder = runtime.getExecutor(RESOLVE_RENDER_SOURCE)
                     .setResourceName("combatant:ui/bind-render")
                     .compileV8ValueFunction(new String[]{"namespace", "track"});
             V8ValueObject bound = binder.call(runtime.getGlobalObject(), namespace, track)) {
            render = target.retainFunction(bound.get("render"), "render");
            tracked = target.retainFunction(bound.get("tracked"), "tracked render");
            var imports = new java.util.HashSet<>(graph.imports());
            imports.addAll(sharedCore.graph.imports());
            module.recordImports(imports);
            Prepared result = new Prepared(module, graph, sharedCore, render, tracked);
            sharedCore.references++;
            published = true;
            return result;
        } finally {
            runtime.setV8ModuleResolver(null);
            if (!published) {
                if (tracked != null) tracked.close();
                if (render != null) render.close();
                graph.close();
            }
        }
    }

    private Prepared prepare(UiScriptModule module) throws JavetException {
        if (session == null || !session.isUsable()) {
            closeRuntime();
            UiV8StartupSnapshot.PreparedRuntime boot = UiV8StartupSnapshot.createRuntime(this);
            session = boot.session();
            isolateCreations++;
            if (!boot.hasUiCore()) installCore(session.runtime());
        }
        Core selected = null;
        for (Core candidate : cores) {
            if (candidate.graph.matches(module.sources())) { selected = candidate; break; }
        }
        if (selected == null) {
            V8Runtime runtime = session.runtime();
            JavetUiModuleGraph graph = new JavetUiModuleGraph(session, module.sources());
            V8ValueObject uiObject = null;
            boolean retained = false;
            runtime.setV8ModuleResolver(graph);
            try (var guard = runtime.getGuard(); V8ValueObject api = graph.evaluate(UiScriptModuleLoader.API)) {
                V8Value value = api.get("ui");
                if (!(value instanceof V8ValueObject object)) {
                    value.close();
                    throw new IllegalStateException("UI API does not export ui");
                }
                uiObject = object;
                runtime.getGlobalObject().set("ui", uiObject);
                try (V8ValueObject tracker = graph.evaluate(UiScriptModuleLoader.TRACKER)) { }
                selected = new Core(graph, uiObject);
                cores.add(selected);
                retained = true;
            } finally {
                runtime.setV8ModuleResolver(null);
                runtime.getGlobalObject().delete("ui");
                if (!retained) {
                    if (uiObject != null) uiObject.close();
                    graph.close();
                }
            }
        }
        try {
            Prepared prepared = bind(session, selected, module);
            warmCore = selected;
            return prepared;
        } finally {
            pruneCores();
        }
    }

    private void pruneCores() {
        var iterator = cores.iterator();
        while (iterator.hasNext()) {
            Core core = iterator.next();
            if (core.references == 0 && core != warmCore) {
                core.close();
                iterator.remove();
            }
        }
    }

    private final class Core implements AutoCloseable {
        private final JavetUiModuleGraph graph;
        private final V8ValueObject ui;
        private int references;

        private Core(JavetUiModuleGraph graph, V8ValueObject ui) { this.graph = graph; this.ui = ui; }
        private void activate() throws JavetException { session.runtime().getGlobalObject().set("ui", ui); }
        @Override public void close() {
            try { ui.close(); }
            catch (JavetException failure) { combatant.client.util.logging.DebugLog.warn("[Javet] Failed to release API: %s", failure); }
            graph.close();
        }
    }

    /** Snapshot contains only immutable schema and host globals; ESM is linked from current resources. */
    static void installCore(V8Runtime runtime) throws JavetException {
        runtime.getExecutor(BOOTSTRAP_SOURCE).executeVoid();
        runtime.getExecutor(UiScriptHostApiSource.contractBootstrapSource())
                .setResourceName("combatant:ui/api/ui.contract.json").executeVoid();
    }

    private final class InstanceImpl implements Instance {
        private Prepared prepared;
        private boolean released;

        @Override public UiScriptRenderResult render(UiScriptModule module, UiScriptRenderContext context) {
            return evaluate(module, context, false);
        }

        @Override public UiScriptRenderResult renderTracked(UiScriptModule module, UiScriptRenderContext context) {
            return evaluate(module, context, true);
        }

        private UiScriptRenderResult evaluate(UiScriptModule module, UiScriptRenderContext context, boolean tracked) {
            checkOwner();
            if (released || closed) throw new IllegalStateException("UI instance is closed");
            if (module == null) return UiScriptRenderResult.failed(new UiScriptRuntimeError(null, "load", "Script module is null", null));
            try {
                if (prepared == null || prepared.module != module || session == null || !session.isUsable()) {
                    Prepared candidate = prepare(module);
                    if (prepared != null) prepared.close();
                    prepared = candidate;
                }
                prepared.core.activate();
                Object raw = (tracked ? prepared.tracked : prepared.render).invoke(contextMap(context));
                if (!tracked) return UiScriptRenderResult.ok(converter.convert(raw));
                if (!(raw instanceof Map<?, ?> wrapped)) throw new IllegalStateException("Invalid tracked render envelope");
                return UiScriptRenderResult.tracked(converter.convert(wrapped.get("tree")),
                        UiScriptDependencies.parse(wrapped.get("dependencies")));
            } catch (Throwable failure) {
                if (failure instanceof com.caoccao.javet.exceptions.JavetTerminatedException
                        || (session != null && !session.isUsable())) closeRuntime();
                return UiScriptRenderResult.failed(new UiScriptRuntimeError(module.id(), "render", message(failure), failure));
            } finally {
                reusableContext.clear();
                if (session != null && session.isUsable()) {
                    try { session.runtime().getGlobalObject().delete("ui"); }
                    catch (JavetException failure) { closeRuntime(); }
                }
                pruneCores();
            }
        }

        @Override public void close() {
            checkOwner();
            if (released) return;
            released = true;
            if (prepared != null) prepared.close();
            prepared = null;
            instances.remove(this);
            pruneCores();
        }
    }

    private record Prepared(UiScriptModule module, JavetUiModuleGraph graph, Core core,
                            JavetScriptSession.Function render, JavetScriptSession.Function tracked) implements AutoCloseable {
        @Override public void close() {
            tracked.close();
            render.close();
            graph.close();
            core.references--;
        }
    }

    private Map<String, Object> contextMap(UiScriptRenderContext context) {
        UiScriptRenderContext ctx = context != null
                ? context
                : new UiScriptRenderContext(0L, 0.0, 0.0, 0.0f, 0.0f, null);
        Map<String, Object> map = reusableContext;
        map.put("frame", jsNumber(ctx.frame()));
        map.put("time", ctx.time());
        map.put("delta", ctx.delta());
        map.put("width", ctx.width());
        map.put("height", ctx.height());
        // Async snapshots are already immutable, recursively normalized Java/JS values.
        // Avoid a second complete deep copy immediately before Javet conversion.
        map.put("props", ctx.props() != null && ctx.props().isDetachedSnapshot()
                ? ctx.props().values()
                : plainValue(ctx.props() != null ? ctx.props().values() : Map.of()));
        return map;
    }

    static Object plainValue(Object value) {
        if (value instanceof Map<?, ?> rawMap) {
            Map<String, Object> map = new LinkedHashMap<>(rawMap.size());
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                if (entry.getKey() != null) {
                    map.put(String.valueOf(entry.getKey()), plainValue(entry.getValue()));
                }
            }
            return map;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> list = new ArrayList<>();
            for (Object item : iterable) {
                list.add(plainValue(item));
            }
            return list;
        }
        if (value instanceof Object[] array) {
            List<Object> list = new ArrayList<>(array.length);
            for (Object item : array) {
                list.add(plainValue(item));
            }
            return list;
        }
        if (value instanceof Long number) {
            return jsNumber(number);
        }
        return value;
    }

    private static Number jsNumber(long value) {
        if (value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) {
            return (int) value;
        }
        // UI scripts operate on JavaScript Number values. Passing Long directly makes
        // Javet expose it as bigint, which fails ordinary numeric guards (`typeof === "number"`).
        return (double) value;
    }

    private void closeRuntime() {
        for (InstanceImpl instance : instances) {
            if (instance.prepared != null) instance.prepared.close();
            instance.prepared = null;
        }
        for (Core core : cores) core.close();
        cores.clear();
        warmCore = null;
        if (session != null) session.close();
        session = null;
    }

    private static String message(Throwable t) {
        String message = t != null ? t.getMessage() : null;
        return message != null && !message.isBlank() ? message : String.valueOf(t);
    }
}
