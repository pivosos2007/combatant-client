/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Value helpers, module bindings and host calls used by generated JVM bytecode. */
final class UiCompiledRuntime {
    private static final int MAX_CALL_DEPTH = 512;
    private static final Object[] EMPTY_ARGS = new Object[0];

    final UiProgram program;
    final UiVm host;
    private final UiJvmCode code;
    private final Map<String, Object> modules = new LinkedHashMap<>();
    private int depth;

    UiCompiledRuntime(UiProgram program) {
        if (program == null) throw new IllegalArgumentException("Compiled UI program required");
        this.program = program;
        this.host = new UiVm();
        this.code = UiJvmProgramCompiler.compile(program);
    }

    Object invoke(int function, UiJvmFrame parent, Object[] args, Map<String, Object> namespace) {
        if (++depth > MAX_CALL_DEPTH) {
            depth--;
            throw new UiVm.Error("UI program call depth limit exceeded");
        }
        try {
            return code.invoke(this, function, parent, args != null ? args : EMPTY_ARGS, namespace);
        } finally {
            depth--;
        }
    }

    static UiJvmFrame frame(UiJvmFrame parent, int slots, int params, Object[] args) {
        Object[] locals = new Object[slots];
        Arrays.fill(locals, UiVm.UNDEFINED);
        int count = Math.min(params, args != null ? args.length : 0);
        for (int i = 0; i < count; i++) locals[i] = args[i];
        return new UiJvmFrame(locals, parent);
    }

    void setTracker(UiVm.Tracker tracker) { host.setTracker(tracker); }
    Object trackValue(Object value, List<String> path) { return host.trackValue(value, path); }

    Object property(Object target, String key) { return host.property(target, key); }

    Object getIndex(Object target, Object key) {
        return host.property(target, host.keyString(key));
    }

    Object setProperty(Object target, String key, Object value) {
        host.setProperty(target, key, value);
        return value;
    }

    Object setIndex(Object target, Object key, Object value) {
        host.setProperty(target, host.keyString(key), value);
        return value;
    }

    Object deleteProperty(Object target, String key) {
        if (target instanceof Map<?, ?> raw) raw.remove(key);
        return Boolean.TRUE;
    }

    Object callValue(Object callee, Object[] args) {
        return host.call(callee, UiVm.UNDEFINED, args);
    }

    Object callMethod(Object receiver, String name, Object[] args) {
        return host.callMethod(receiver, name, args);
    }

    static boolean isNullish(Object value) { return value == null || value == UiVm.UNDEFINED; }
    static boolean isUndefined(Object value) { return value == UiVm.UNDEFINED; }

    static RuntimeException throwScript(Object value) {
        return new UiVm.Error("Script threw: " + UiVm.stringify(value), null, value);
    }

    static Object caught(Throwable failure) {
        if (failure instanceof UiVm.Error error && error.value != null) return error.value;
        return failure;
    }

    Object getGlobal(String name) { return host.global(name); }

    Object importValue(String id) {
        Integer init = program.moduleInit(id);
        if (init == null) {
            Object external = host.externalModule(id);
            if (external != null) return external;
            throw new UiVm.Error("Missing compiled UI module: " + id);
        }
        Object existing = modules.get(id);
        if (existing != null) return existing;
        Map<String, Object> namespace = new LinkedHashMap<>();
        modules.put(id, namespace);
        try {
            invoke(init, null, EMPTY_ARGS, namespace);
            return namespace;
        } catch (RuntimeException failure) {
            modules.remove(id);
            throw failure;
        }
    }

    Object instantiate() {
        Object value = importValue(program.entry());
        if (value instanceof Map<?, ?> map) {
            @SuppressWarnings("unchecked") Map<String, Object> namespace = (Map<String, Object>) map;
            return namespace;
        }
        throw new UiVm.Error("Compiled UI module namespace is not an object: " + program.entry());
    }

    static void exportValue(Map<String, Object> namespace, String name, Object value) {
        if (namespace != null) namespace.put(name, value);
    }

    void objectSet(Object target, String key, Object value) {
        if (!(target instanceof Map<?, ?>)) throw new UiVm.Error("Expected object");
        if (value != UiVm.UNDEFINED) {
            @SuppressWarnings("unchecked") Map<String, Object> map = (Map<String, Object>) target;
            map.put(key, value);
        }
    }

    void objectSetIndex(Object target, Object key, Object value) {
        if (value == UiVm.UNDEFINED) return;
        if (!(target instanceof Map<?, ?>)) throw new UiVm.Error("Expected object");
        @SuppressWarnings("unchecked") Map<String, Object> map = (Map<String, Object>) target;
        map.put(host.keyString(key), value);
    }

    void objectExtend(Object target, Object source) {
        if (source == null || source == UiVm.UNDEFINED) return;
        if (!(target instanceof Map<?, ?>)) throw new UiVm.Error("Expected object");
        if (!(source instanceof Map<?, ?> raw)) throw new UiVm.Error("Cannot spread non-object value");
        @SuppressWarnings("unchecked") Map<String, Object> map = (Map<String, Object>) target;
        for (var entry : raw.entrySet()) map.put(host.keyString(entry.getKey()), entry.getValue());
    }

    void arrayPush(Object target, Object value) {
        if (!(target instanceof List<?>)) throw new UiVm.Error("Expected array");
        @SuppressWarnings("unchecked") List<Object> list = (List<Object>) target;
        list.add(value == UiVm.UNDEFINED ? null : value);
    }

    void arrayExtend(Object target, Object source) {
        if (!(target instanceof List<?>)) throw new UiVm.Error("Expected array");
        @SuppressWarnings("unchecked") List<Object> list = (List<Object>) target;
        if (source instanceof Iterable<?> iterable) {
            for (Object item : iterable) list.add(item);
        } else if (source instanceof Object[] array) {
            list.addAll(Arrays.asList(array));
        } else {
            throw new UiVm.Error("Cannot spread non-iterable value");
        }
    }

    Object restObject(Object source, String[] excludedKeys) {
        java.util.Set<String> excluded = new java.util.HashSet<>(Arrays.asList(excludedKeys));
        Map<String, Object> out = new LinkedHashMap<>();
        if (source instanceof Map<?, ?> raw) {
            for (var entry : raw.entrySet()) {
                String key = host.keyString(entry.getKey());
                if (!excluded.contains(key)) out.put(key, entry.getValue());
            }
        }
        return out;
    }

    Object restArray(Object source, int start) {
        return UiVm.sliceArray(source, start, Integer.MAX_VALUE);
    }

    Object restArgs(Object[] args, int start) {
        List<Object> rest = new ArrayList<>();
        if (args != null) {
            for (int i = start; i < args.length; i++) rest.add(args[i]);
        }
        return rest;
    }

    Object[] listToArray(Object value) {
        return UiVm.listView(value).toArray();
    }
}
