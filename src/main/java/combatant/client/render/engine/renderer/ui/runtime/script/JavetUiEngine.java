/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.exceptions.JavetException;
import com.caoccao.javet.interop.V8Runtime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class JavetUiEngine implements UiScriptEngine {
    private static final String BOOTSTRAP_SOURCE = """
            globalThis.global = globalThis;
            globalThis.console = globalThis.console || {
              log() {}, info() {}, warn() {}, error() {}, debug() {}, trace() {}
            };
            globalThis.__ui_default = undefined;
            globalThis.__combatant_render = undefined;
            globalThis.__combatant_render_ready = false;
            """;

    private static final String RESOLVE_RENDER_SOURCE = """
            globalThis.__combatant_render = (() => {
              const direct = globalThis.render;
              if (typeof direct === "function") return direct;

              const template = globalThis.buildTemplate;
              if (typeof template === "function") return template;

              const defaultExport = globalThis.__ui_default;
              if (typeof defaultExport === "function") return defaultExport;
              if (defaultExport && typeof defaultExport.render === "function") return defaultExport.render.bind(defaultExport);
              if (defaultExport && typeof defaultExport.buildTemplate === "function") return defaultExport.buildTemplate.bind(defaultExport);

              const commonModule = globalThis.module;
              const exports = commonModule && commonModule.exports;
              if (typeof exports === "function") return exports;
              if (exports && typeof exports.render === "function") return exports.render.bind(exports);
              if (exports && typeof exports.buildTemplate === "function") return exports.buildTemplate.bind(exports);
              return undefined;
            })();
            globalThis.__combatant_render_ready = typeof globalThis.__combatant_render === "function";
            if (typeof globalThis.__combatant_render_tracked !== "function" || globalThis.__combatant_render_tracked.length !== 2) {
              throw new Error("Incompatible UI dependency tracker");
            }
            globalThis.__combatant_tracked_render = globalThis.__combatant_render_ready
                ? globalThis.__combatant_render_tracked.bind(undefined, globalThis.__combatant_render.bind(globalThis))
                : undefined;
            """;

    private final UiScriptObjectConverter converter = new UiScriptObjectConverter();
    private final Map<String, Object> reusableContext = new LinkedHashMap<>(6);
    private JavetScriptSession session;
    private JavetScriptSession.Function renderFunction;
    private JavetScriptSession.Function trackedFunction;
    private UiScriptModule loadedModule;
    private String loadedSource = "";

    @Override
    public UiScriptRenderResult render(UiScriptModule module, UiScriptRenderContext context) {
        if (module == null) {
            return UiScriptRenderResult.failed(new UiScriptRuntimeError(null, "load", "Script module is null.", null));
        }

        try {
            prepare(module);
            Object raw = renderFunction.invoke(contextMap(context));
            UiNodeSpec root = converter.convert(raw);
            return UiScriptRenderResult.ok(root);
        } catch (Throwable t) {
            if (session != null && !session.isUsable()) closeRuntime();
            return UiScriptRenderResult.failed(new UiScriptRuntimeError(module.getId(), "render", message(t), t));
        } finally {
            reusableContext.clear(); // Release the potentially large detached props snapshot.
        }
    }

    @Override
    public UiScriptRenderResult renderTracked(UiScriptModule module, UiScriptRenderContext context) {
        if (module == null) {
            return UiScriptRenderResult.failed(new UiScriptRuntimeError(null, "load", "Script module is null.", null));
        }
        try {
            prepare(module);
            Object raw = trackedFunction.invoke(contextMap(context));
            if (!(raw instanceof Map<?, ?> wrapped)) {
                throw new IllegalStateException("Tracked JS render returned an invalid envelope.");
            }
            UiNodeSpec root = converter.convert(wrapped.get("tree"));
            return UiScriptRenderResult.tracked(root, UiScriptDependencies.parse(wrapped.get("dependencies")));
        } catch (Throwable error) {
            if (session != null && !session.isUsable()) closeRuntime();
            return UiScriptRenderResult.failed(new UiScriptRuntimeError(module.getId(), "render", message(error), error));
        } finally {
            reusableContext.clear();
        }
    }

    @Override
    public void close() {
        closeRuntime();
    }

    private void prepare(UiScriptModule module) throws JavetException {
        if (isLoaded(module)) return;
        JavetScriptSession candidate = null;
        try {
            UiV8StartupSnapshot.PreparedRuntime prepared = UiV8StartupSnapshot.createRuntime(this);
            candidate = prepared.session();
            V8Runtime runtime = candidate.runtime();
            if (!prepared.hasUiCore()) installCore(runtime);
            candidate.execute(module.getId().toString(), executableSource(module));
            candidate.execute("combatant:ui/resolve-render", RESOLVE_RENDER_SOURCE);
            if (!candidate.globalBoolean("__combatant_render_ready")) {
                throw new IllegalStateException("Script module does not export render(ctx).");
            }
            var nextRender = candidate.function("__combatant_render");
            var nextTracked = candidate.function("__combatant_tracked_render");
            closeRuntime();
            session = candidate;
            candidate = null;
            renderFunction = nextRender;
            trackedFunction = nextTracked;
            loadedModule = module;
            loadedSource = module.source();
        } finally {
            if (candidate != null) candidate.close();
        }
    }

    /** Shared pure-JavaScript core, safe to embed in a V8 startup snapshot. */
    static void installCore(V8Runtime runtime) throws JavetException {
        runtime.getExecutor(BOOTSTRAP_SOURCE).executeVoid();
        runtime.getExecutor(UiScriptHostApiSource.contractBootstrapSource())
                .setResourceName("combatant:ui/api/ui.contract.json").executeVoid();
        runtime.getExecutor(UiScriptHostApiSource.executableSource())
                .setResourceName("combatant:ui/api/ui.js").executeVoid();
        runtime.getExecutor(UiScriptHostApiSource.dependencyTrackingSource())
                .setResourceName("combatant:ui/api/dependency_tracking.js").executeVoid();
    }

    private boolean isLoaded(UiScriptModule module) {
        return session != null && session.isUsable()
                && loadedModule != null
                && module != null
                && Objects.equals(loadedModule.getId(), module.getId())
                && loadedModule.sourceKind() == module.sourceKind()
                && Objects.equals(loadedSource, module.source());
    }

    private static String executableSource(UiScriptModule module) {
        return UiScriptPreparedSource.prepare(module);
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
        return plainValue(value, new java.util.IdentityHashMap<>());
    }

    private static Object plainValue(Object value, java.util.IdentityHashMap<Object, Boolean> visiting) {
        if (value instanceof Map<?, ?> rawMap) {
            if (visiting.put(rawMap, Boolean.TRUE) != null) {
                throw new IllegalArgumentException("Cyclic JS props cannot be converted.");
            }
            try {
                Map<String, Object> map = new LinkedHashMap<>(rawMap.size());
                for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                    if (entry.getKey() != null) {
                        map.put(String.valueOf(entry.getKey()), plainValue(entry.getValue(), visiting));
                    }
                }
                return map;
            } finally {
                visiting.remove(rawMap);
            }
        }
        if (value instanceof Iterable<?> iterable) {
            if (visiting.put(iterable, Boolean.TRUE) != null) {
                throw new IllegalArgumentException("Cyclic JS props cannot be converted.");
            }
            try {
                List<Object> list = new ArrayList<>();
                for (Object item : iterable) {
                    list.add(plainValue(item, visiting));
                }
                return list;
            } finally {
                visiting.remove(iterable);
            }
        }
        if (value instanceof Object[] array) {
            if (visiting.put(array, Boolean.TRUE) != null) {
                throw new IllegalArgumentException("Cyclic JS props cannot be converted.");
            }
            try {
                List<Object> list = new ArrayList<>(array.length);
                for (Object item : array) {
                    list.add(plainValue(item, visiting));
                }
                return list;
            } finally {
                visiting.remove(array);
            }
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
        reusableContext.clear();
        loadedModule = null;
        loadedSource = "";
        renderFunction = null;
        trackedFunction = null;
        if (session != null) {
            session.close();
            session = null;
        }
    }

    private static String message(Throwable t) {
        String message = t != null ? t.getMessage() : null;
        return message != null && !message.isBlank() ? message : String.valueOf(t);
    }
}
