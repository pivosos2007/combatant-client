/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Executes compiled UI modules through retained templates or generated JVM methods. */
final class CompiledUiScriptEngine implements UiScriptEngine {
    private final Thread owner = Thread.currentThread();
    private final Set<InstanceImpl> instances = new HashSet<>();
    private boolean closed;
    private long instanceIds;
    private long evaluations;
    private long totalNanos;

    @Override public Instance openInstance() {
        checkOwner();
        if (closed) throw new IllegalStateException("Compiled script engine is closed");
        InstanceImpl instance = new InstanceImpl(++instanceIds);
        instances.add(instance);
        return instance;
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Compiled UI engine accessed outside its lane");
    }

    long evaluations() { checkOwner(); return evaluations; }
    long totalNanos() { checkOwner(); return totalNanos; }

    boolean usesRetainedProgram(UiScriptEngine.Instance instance) {
        if (!(instance instanceof InstanceImpl impl)) return false;
        Prepared prepared = impl.prepared;
        return prepared != null && prepared.retainedProgram != null;
    }

    @Override public void close() {
        checkOwner();
        if (closed) return;
        closed = true;
        for (InstanceImpl instance : List.copyOf(instances)) instance.close();
        instances.clear();
    }

    private final class InstanceImpl implements Instance {
        private final long instanceId;
        private Prepared prepared;
        private long requestRevision;
        private long acknowledgedOwnerRevision;
        private PendingOwner pendingOwner;
        private volatile UiScriptRenderResult.Publication pendingPublication;
        private volatile UiScriptRenderResult.Publication liveAcknowledgement;
        private boolean released;

        private InstanceImpl(long instanceId) { this.instanceId = instanceId; }

        @Override public UiScriptRenderResult render(UiScriptModule module, UiScriptRenderContext context) {
            return evaluate(module, context, false, false);
        }
        @Override public UiScriptRenderResult renderTracked(UiScriptModule module, UiScriptRenderContext context) {
            return evaluate(module, context, true, false);
        }
        @Override public UiScriptRenderResult renderForOwner(UiScriptModule module, UiScriptRenderContext context, boolean tracked) {
            return evaluate(module, context, tracked, true);
        }

        @Override public long acknowledgedOwnerRevision() {
            checkOwner();
            return acknowledgedOwnerRevision;
        }

        @Override public boolean prepareOwnerRender(UiScriptRenderResult result) {
            checkOwner();
            PendingOwner pending = pendingOwner;
            if (pending == null) return false;
            if (pending.result != result) throw new IllegalStateException("UI owner result identity mismatch");
            return !released && !closed && result.success() && result.publication() != null
                    && result.publication() == pendingPublication;
        }

        @Override public boolean completeOwnerRender(UiScriptRenderResult result, boolean applied) {
            checkOwner();
            PendingOwner pending = pendingOwner;
            if (pending == null) return false;
            if (pending.result != result) throw new IllegalStateException("UI owner result identity mismatch");
            if (closed || released) { pendingOwner = null; pendingPublication = null; return false; }
            boolean admitted = applied && prepareOwnerRender(result);
            pendingOwner = null;
            try {
                if (admitted) {
                    liveAcknowledgement = null;
                    if (pending.candidate) {
                        Prepared previous = prepared;
                        prepared = pending.active;
                        if (previous != null && previous != pending.active) previous.close();
                    }
                    acknowledgedOwnerRevision = result.publication().revision();
                    liveAcknowledgement = result.publication();
                } else if (pending.candidate) {
                    pending.active.close();
                }
                return admitted;
            } finally {
                pendingPublication = null;
            }
        }

        @Override public boolean ownsPublication(UiScriptRenderResult.Publication publication) {
            return publication != null && (publication == pendingPublication || publication == liveAcknowledgement);
        }

        @Override public boolean ownsAcknowledgedPublication(UiScriptRenderResult.Publication publication) {
            return publication != null && publication == liveAcknowledgement;
        }

        @Override public UiSettingEditCommand settingEditForOwner(UiScriptModule module, UiScriptRenderContext context,
                                                                  long expectedOwnerRevision) {
            checkOwner();
            var acknowledged = liveAcknowledgement;
            if (released || closed || pendingOwner != null || prepared == null || prepared.module != module
                    || acknowledged == null || expectedOwnerRevision <= 0
                    || expectedOwnerRevision != acknowledged.revision()) {
                throw new IllegalStateException("Setting edit requires the acknowledged live script instance");
            }
            Prepared active = prepared;
            if (active.retainedInstance != null) active.ensureLazyRuntime();
            if (active.settingEdit == null) throw new IllegalStateException("Script does not export settingEdit(ctx)");
            if (active.runtime == null) throw new IllegalStateException("Retained template does not expose settingEdit(ctx)");
            java.util.Objects.requireNonNull(context);
            Object input = active.runtime.trackValue(contextMap(context), List.of());
            Object result = active.runtime.callValue(active.settingEdit, new Object[] { input });
            return UiScriptEditCodec.readNative(result);
        }

        @Override public void close() {
            checkOwner();
            if (released) return;
            released = true;
            pendingPublication = null;
            liveAcknowledgement = null;
            pendingOwner = null;
            if (prepared != null) { prepared.close(); prepared = null; }
            instances.remove(this);
        }

        private UiScriptRenderResult evaluate(UiScriptModule module, UiScriptRenderContext context, boolean tracked, boolean deferOwner) {
            checkOwner();
            if (released || closed) throw new IllegalStateException("UI instance is closed");
            if (pendingOwner != null) throw new IllegalStateException("UI result is awaiting owner decision");
            if (module == null) return UiScriptRenderResult.failed(new UiScriptRuntimeError(null, "load", "Script module is null", null));
            if (!deferOwner) liveAcknowledgement = null;
            long started = System.nanoTime();
            Prepared candidate = null;
            try {
                if (prepared == null || prepared.module != module) {
                    candidate = prepare(module);
                }
                Prepared active = candidate != null ? candidate : prepared;
                UiScriptRenderResult result = active.evaluate(context);
                if (deferOwner) {
                    requestRevision = Math.incrementExact(requestRevision);
                    result = result.withPublication(new UiScriptRenderResult.Publication(
                            active.generation, instanceId, 0, requestRevision));
                    pendingOwner = new PendingOwner(active, candidate != null, result);
                    pendingPublication = result.success() ? result.publication() : null;
                    candidate = null;
                } else if (candidate != null) {
                    Prepared previous = prepared;
                    prepared = candidate;
                    candidate = null;
                    if (previous != null) previous.close();
                }
                return result;
            } catch (UiProgramCompiler.CompileFailure failure) {
                return UiScriptRenderResult.failed(new UiScriptRuntimeError(module.id(), "compile", failure.getMessage(), failure));
            } catch (RuntimeException | StackOverflowError failure) {
                return UiScriptRenderResult.failed(new UiScriptRuntimeError(module.id(), "render",
                        failure.getMessage() == null ? failure.toString() : failure.getMessage(), failure));
            } finally {
                evaluations++;
                totalNanos += System.nanoTime() - started;
                if (candidate != null) candidate.close();
            }
        }

        private Prepared prepare(UiScriptModule module) {
            UiProgram program = UiProgramCompiler.compile(module);
            if (program.autoProgram() != null) {
                UiRetainedProgram retainedProgram = program.retainedProgram();
                return new Prepared(module, program, module.sources().generation(), null, null, null,
                        retainedProgram, retainedProgram.newInstance());
            }
            // Compile the module graph to JVM bytecode once; module initialization and render
            // callbacks execute as generated methods, never through UiVm's interpreter or V8.
            UiCompiledRuntime runtime = new UiCompiledRuntime(program);
            Map<String, Object> namespace = asObjectMap(runtime.instantiate());
            Object render = namespace.get("render");
            Object settingEdit = namespace.get("settingEdit");
            if (!(settingEdit instanceof UiVm.Callable)) settingEdit = null;
            if (!(render instanceof UiVm.Callable)) render = namespace.get("buildTemplate");
            Object defaultExport = namespace.get("default");
            Object descriptor = namespace.get("program");
            if (!(descriptor instanceof Map<?, ?>) && defaultExport instanceof Map<?, ?> object) {
                if (object.containsKey("format")) descriptor = object;
                else if (object.get("program") instanceof Map<?, ?>) descriptor = object.get("program");
                else if (object.get("default") instanceof Map<?, ?>) descriptor = object.get("default");
            }
            if (!(render instanceof UiVm.Callable)) {
                if (defaultExport instanceof UiVm.Callable) render = defaultExport;
                else if (defaultExport instanceof Map<?, ?> object) {
                    render = object.get("render");
                    if (!(render instanceof UiVm.Callable)) render = object.get("buildTemplate");
                }
            }
            UiRetainedProgram retainedProgram = null;
            UiRetainedProgram.Instance retainedInstance = null;
            if (descriptor instanceof Map<?, ?>) {
                retainedProgram = UiRetainedProgram.parse(new com.google.gson.Gson().toJson(descriptor));
                retainedInstance = retainedProgram.newInstance();
            }
            if (retainedProgram == null && !(render instanceof UiVm.Callable))
                throw new UiProgramCompiler.CompileFailure("Script module does not export a compiled program or render(ctx)");
            if (retainedInstance != null) {
                return new Prepared(module, program, module.sources().generation(), runtime, render, settingEdit,
                        retainedProgram, retainedInstance);
            }
            return new Prepared(module, program, module.sources().generation(), runtime, render, settingEdit, null, null);
        }

        @SuppressWarnings("unchecked")
        private static Map<String, Object> asObjectMap(Object value) {
            if (value instanceof Map<?, ?> map) return (Map<String, Object>) map;
            throw new UiProgramCompiler.CompileFailure("Compiled UI module namespace is not an object");
        }
    }

    private static Map<String, Object> contextMap(UiScriptRenderContext context) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("frame", (double) context.frame());
        ctx.put("time", context.time());
        ctx.put("delta", context.delta());
        ctx.put("width", (double) context.width());
        ctx.put("height", (double) context.height());
        ctx.put("props", context.props().values());
        if (context.surfaceMaterials() != null) ctx.put("surfaceMaterials", context.surfaceMaterials());
        return ctx;
    }

    private static final class Prepared implements AutoCloseable {
        final UiScriptModule module;
        final UiProgram program;
        final long generation;
        UiCompiledRuntime runtime;
        Object render;
        Object settingEdit;
        final UiRetainedProgram retainedProgram;
        final UiRetainedProgram.Instance retainedInstance;
        final UiCompiledNodeConverter converter = new UiCompiledNodeConverter();
        UiNodeSpec cachedRoot;
        List<UiScriptDependencies.Dependency> cachedDependencies;
        List<List<String>> cachedFingerprintPaths;
        long cachedFingerprint;
        boolean memoized;

        Prepared(UiScriptModule module, UiProgram program, long generation, UiCompiledRuntime runtime,
                 Object render, Object settingEdit,
                 UiRetainedProgram retainedProgram, UiRetainedProgram.Instance retainedInstance) {
            this.module = module;
            this.program = program;
            this.generation = generation;
            this.runtime = runtime;
            this.render = render;
            this.settingEdit = settingEdit;
            this.retainedProgram = retainedProgram;
            this.retainedInstance = retainedInstance;
        }

        synchronized void ensureLazyRuntime() {
            if (runtime != null) return;
            UiCompiledRuntime compiled = new UiCompiledRuntime(program);
            Object instantiated = compiled.instantiate();
            if (!(instantiated instanceof Map<?, ?> map))
                throw new UiProgramCompiler.CompileFailure("Compiled UI module namespace is not an object");
            @SuppressWarnings("unchecked") Map<String, Object> namespace = (Map<String, Object>) map;
            Object edit = namespace.get("settingEdit");
            this.runtime = compiled;
            this.settingEdit = edit instanceof UiVm.Callable ? edit : null;
            Object renderCallable = namespace.get("render");
            if (!(renderCallable instanceof UiVm.Callable)) renderCallable = namespace.get("buildTemplate");
            if (renderCallable instanceof UiVm.Callable) this.render = renderCallable;
        }

        UiScriptRenderResult evaluate(UiScriptRenderContext context) {
            if (retainedInstance != null) {
                try {
                    return UiScriptRenderResult.tracked(retainedInstance.render(context), retainedProgram.dependencies());
                } catch (RuntimeException failure) {
                    String message = failure.getMessage() == null ? failure.toString() : failure.getMessage();
                    return UiScriptRenderResult.failed(new UiScriptRuntimeError(module.id(), "render", message, failure));
                }
            }
            if (memoized && fingerprint(context, cachedFingerprintPaths) == cachedFingerprint) {
                return UiScriptRenderResult.tracked(cachedRoot, cachedDependencies);
            }
            Set<DepKey> deps = new java.util.LinkedHashSet<>();
            runtime.setTracker((kind, path) -> deps.add(new DepKey(kind, path)));
            try {
                Object input = runtime.trackValue(contextMap(context), List.of());
                Object result = runtime.callValue(render, new Object[] { input });
                UiNodeSpec root = converter.convert(result);
                List<UiScriptDependencies.Dependency> dependencies = new ArrayList<>(deps.size());
                for (DepKey dep : deps) {
                    dependencies.add(new UiScriptDependencies.Dependency(dep.kind, List.copyOf(dep.path)));
                }
                List<UiScriptDependencies.Dependency> frozen = List.copyOf(dependencies);
                List<List<String>> minimal = minimalFingerprintPaths(frozen);
                long fingerprint = fingerprint(context, minimal);
                cachedRoot = root;
                cachedDependencies = frozen;
                cachedFingerprintPaths = minimal;
                cachedFingerprint = fingerprint;
                memoized = true;
                return UiScriptRenderResult.tracked(root, frozen);
            } catch (RuntimeException | StackOverflowError failure) {
                memoized = false;
                String message = failure.getMessage() == null ? failure.toString() : failure.getMessage();
                return UiScriptRenderResult.failed(new UiScriptRuntimeError(module.id(), "render", message, failure));
            } finally {
                runtime.setTracker(null);
            }
        }

        @Override public void close() {
            cachedRoot = null;
            cachedDependencies = null;
            cachedFingerprintPaths = null;
            memoized = false;
        }

        private static List<List<String>> minimalFingerprintPaths(List<UiScriptDependencies.Dependency> dependencies) {
            List<List<String>> paths = new ArrayList<>(dependencies.size());
            for (UiScriptDependencies.Dependency dependency : dependencies) {
                List<String> candidate = dependency.path();
                if (candidate.isEmpty()) continue;
                boolean covered = false;
                for (int i = paths.size() - 1; i >= 0; i--) {
                    List<String> existing = paths.get(i);
                    if (isPrefix(existing, candidate)) { covered = true; break; }
                }
                if (covered) continue;
                paths.removeIf(existing -> isPrefix(candidate, existing));
                paths.add(candidate);
            }
            return List.copyOf(paths);
        }

        private static boolean isPrefix(List<String> prefix, List<String> path) {
            if (prefix.size() > path.size()) return false;
            for (int i = 0; i < prefix.size(); i++) if (!prefix.get(i).equals(path.get(i))) return false;
            return true;
        }

        private static long fingerprint(UiScriptRenderContext context, List<List<String>> paths) {
            long hash = 0xcbf29ce484222325L;
            for (List<String> path : paths) {
                hash = mix(hash, path.size());
                for (String segment : path) hash = mixString(hash, segment);
                hash = mixValue(hash, resolve(context, path), 0);
            }
            return hash;
        }

        private static Object resolve(UiScriptRenderContext context, List<String> path) {
            if (path.isEmpty()) return UiVm.UNDEFINED;
            String first = path.get(0);
            Object current;
            int start;
            switch (first) {
                case "frame" -> { current = (double) context.frame(); start = 1; }
                case "time" -> { current = context.time(); start = 1; }
                case "delta" -> { current = context.delta(); start = 1; }
                case "width" -> { current = (double) context.width(); start = 1; }
                case "height" -> { current = (double) context.height(); start = 1; }
                case "props" -> { current = context.props().values(); start = 1; }
                case "surfaceMaterials" -> { current = context.surfaceMaterials(); start = 1; }
                default -> { return UiVm.UNDEFINED; }
            }
            for (int i = start; i < path.size(); i++) {
                if (current == null || current == UiVm.UNDEFINED) return UiVm.UNDEFINED;
                current = lookup(current, path.get(i));
            }
            return current;
        }

        private static Object lookup(Object target, String key) {
            if (target == null || target == UiVm.UNDEFINED) return UiVm.UNDEFINED;
            if (target instanceof Map<?, ?> map) return map.containsKey(key) ? map.get(key) : UiVm.UNDEFINED;
            if (target instanceof List<?> list) {
                if ("length".equals(key)) return (double) list.size();
                int index = index(key);
                return index >= 0 && index < list.size() ? list.get(index) : UiVm.UNDEFINED;
            }
            if (target instanceof Object[] array) {
                int index = index(key);
                return index >= 0 && index < array.length ? array[index] : UiVm.UNDEFINED;
            }
            if (target instanceof String text) {
                if ("length".equals(key)) return (double) text.length();
                int index = index(key);
                return index >= 0 && index < text.length() ? String.valueOf(text.charAt(index)) : UiVm.UNDEFINED;
            }
            return UiVm.UNDEFINED;
        }

        private static int index(String key) {
            if (key == null || key.isEmpty() || (key.length() > 1 && key.charAt(0) == '0')) return -1;
            int value = 0;
            for (int i = 0; i < key.length(); i++) {
                char c = key.charAt(i);
                if (c < '0' || c > '9') return -1;
                value = value * 10 + (c - '0');
                if (value > 10_000_000) return -1;
            }
            return value;
        }

        private static long mixValue(long hash, Object value, int depth) {
            if (value == UiVm.UNDEFINED) return mix(hash, 0x554e444546L);
            if (value == null) return mix(hash, 0x4e554c4cL);
            if (depth > 32) return mix(hash, 0x44454550L);
            if (value instanceof String text) return mixString(hash, text);
            if (value instanceof Boolean bool) return mix(hash, bool ? 1 : 2);
            if (value instanceof Number number) return mix(hash, Double.doubleToLongBits(number.doubleValue()));
            if (value instanceof Map<?, ?> map) {
                hash = mix(hash, 0x4d4150L + map.size());
                for (var entry : map.entrySet()) {
                    hash = mixString(hash, String.valueOf(entry.getKey()));
                    hash = mixValue(hash, entry.getValue(), depth + 1);
                }
                return hash;
            }
            if (value instanceof Iterable<?> iterable) {
                hash = mix(hash, 0x49544552L);
                for (Object item : iterable) hash = mixValue(hash, item, depth + 1);
                return hash;
            }
            if (value instanceof Object[] array) {
                hash = mix(hash, 0x415252L + array.length);
                for (Object item : array) hash = mixValue(hash, item, depth + 1);
                return hash;
            }
            return mixString(hash, String.valueOf(value));
        }

        private static long mixString(long hash, String text) {
            hash = mix(hash, text.length());
            for (int i = 0; i < text.length(); i++) hash = mix(hash, text.charAt(i));
            return hash;
        }

        private static long mix(long hash, long value) {
            hash ^= value;
            return hash * 0x100000001b3L;
        }
    }

    private record DepKey(String kind, List<String> path) { }
    private record PendingOwner(Prepared active, boolean candidate, UiScriptRenderResult result) { }
}
