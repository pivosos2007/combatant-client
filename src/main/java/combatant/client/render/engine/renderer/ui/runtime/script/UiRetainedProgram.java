/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Retained template program: an immutable template tree with per-field expression instructions
 * evaluated by Java. Runtime updates evaluate only fields whose input paths changed and reuse
 * unchanged subtrees by identity.
 */
final class UiRetainedProgram {
    static final String FORMAT = "combatant-ui-retained-v1";
    private static final Object[] NO_LOCALS = new Object[0];
    private static final boolean[] NO_CHANGES = new boolean[0];
    private static final int[] NO_DEPS = new int[0];
    private static final List<UiNodeSpec> NO_SPECS = List.of();

    private final Template[] roots;
    private final int maxLocals;
    private final PathSpec[] paths;
    private final List<UiScriptDependencies.Dependency> dependencies;
    private final int cacheCount;

    private UiRetainedProgram(Template[] roots, int maxLocals, PathSpec[] paths,
                              List<UiScriptDependencies.Dependency> dependencies, int cacheCount) {
        this.roots = roots;
        this.maxLocals = maxLocals;
        this.paths = paths;
        this.dependencies = dependencies;
        this.cacheCount = cacheCount;
    }

    List<UiScriptDependencies.Dependency> dependencies() { return dependencies; }

    Instance newInstance() {
        return new Instance(this);
    }

    /** One-shot render kept for callers that do not own a retained instance. */
    UiNodeSpec renderUi(UiScriptRenderContext context) {
        return new Instance(this).render(context);
    }

    // ------------------------------------------------------------------
    // Retained instance state
    // ------------------------------------------------------------------

    static final class Instance {
        private final UiRetainedProgram program;
        private final PathSpec[] paths;
        private final Object[] pathValues;
        private final boolean[] pathChanged;
        private final Object[] locals;
        private final Eval eval;
        private final TmplInst[] rootInstances;
        private UiNodeSpec root = null;
        private boolean initialized;

        Instance(UiRetainedProgram program) {
            this.program = program;
            this.paths = program.paths;
            this.pathValues = new Object[paths.length];
            Arrays.fill(pathValues, UiVm.UNDEFINED);
            this.pathChanged = new boolean[paths.length];
            this.locals = new Object[Math.max(1, program.maxLocals)];
            Arrays.fill(locals, UiVm.UNDEFINED);
            this.eval = new Eval(pathValues, pathChanged, locals, program.cacheCount);
            this.rootInstances = new TmplInst[program.roots.length];
            for (int i = 0; i < rootInstances.length; i++) {
                rootInstances[i] = program.roots[i].instantiate();
            }
        }

        UiNodeSpec render(UiScriptRenderContext context) {
            eval.renderEpoch++;
            boolean anyPathChanged = !initialized;
            for (int i = 0; i < paths.length; i++) {
                Object value = resolve(context, paths[i].segments);
                boolean changed = !initialized || !sameValue(pathValues[i], value);
                pathChanged[i] = changed;
                if (changed) {
                    anyPathChanged = true;
                    pathValues[i] = value;
                }
            }
            if (initialized && !anyPathChanged) return root;
            Arrays.fill(locals, UiVm.UNDEFINED);
            eval.localEpoch = eval.nextLocalEpoch();

            boolean rootChanged = !initialized;
            for (TmplInst inst : rootInstances) {
                inst.refresh(eval, false);
                if (inst.outputChanged) rootChanged = true;
            }
            if (rootChanged) {
                List<UiNodeSpec> all = combineRoots();
                if (all.size() == 1) {
                    root = all.get(0);
                } else {
                    root = fragment(all);
                }
            }
            initialized = true;
            return root;
        }

        private List<UiNodeSpec> combineRoots() {
            if (rootInstances.length == 1) return rootInstances[0].output;
            int size = 0;
            for (TmplInst inst : rootInstances) size += inst.output.size();
            if (size == 0) return NO_SPECS;
            ArrayList<UiNodeSpec> out = new ArrayList<>(size);
            for (TmplInst inst : rootInstances) out.addAll(inst.output);
            return out;
        }

        private static UiNodeSpec fragment(List<UiNodeSpec> children) {
            return UiNodeSpec.fromDetachedSnapshot("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "",
                    UiInlineStyle.EMPTY, Map.of(), Map.of(), children);
        }
    }

    // ------------------------------------------------------------------
    // Parsing
    // ------------------------------------------------------------------

    static UiRetainedProgram parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        String format = root.get("format").getAsString();
        if (!FORMAT.equals(format)) throw new IllegalArgumentException("Unsupported retained UI program format: " + format);
        int maxLocals = root.has("locals") ? root.get("locals").getAsInt() : 0;
        if (maxLocals < 0 || maxLocals > 4096) throw new IllegalArgumentException("Invalid retained program local count");
        Parser parser = new Parser();
        if (root.has("expressions")) {
            for (JsonElement entry : root.getAsJsonArray("expressions")) {
                parser.expressions.add(parser.value(entry));
            }
        }
        JsonElement rootElement = root.get("root");
        Template[] roots;
        if (rootElement == null || rootElement.isJsonNull()) {
            roots = new Template[0];
        } else if (rootElement.isJsonArray()) {
            roots = parser.templates(rootElement);
        } else {
            roots = new Template[] { parser.template(rootElement) };
        }
        List<UiScriptDependencies.Dependency> dependencies = new ArrayList<>(parser.paths.size());
        for (PathSpec path : parser.paths) {
            dependencies.add(new UiScriptDependencies.Dependency("value", path.segmentsAsStrings()));
        }
        return new UiRetainedProgram(roots, maxLocals, parser.paths.toArray(PathSpec[]::new),
                List.copyOf(dependencies), parser.cacheCount);
    }

    private static final class Parser {
        final List<Value> expressions = new ArrayList<>();
        final List<PathSpec> paths = new ArrayList<>();
        final Map<String, Integer> pathIndex = new LinkedHashMap<>();
        int cacheCount;

        private <T extends Value> T cached(T value) {
            value.cacheId = cacheCount++;
            return value;
        }

        int internPath(Object[] segments) {
            StringBuilder key = new StringBuilder();
            for (Object segment : segments) {
                if (segment instanceof Integer index) key.append('i').append(index).append(';');
                else key.append('s').append(((String) segment).length()).append(':').append(segment).append(';');
            }
            String encoded = key.toString();
            Integer existing = pathIndex.get(encoded);
            if (existing != null) return existing;
            int id = paths.size();
            pathIndex.put(encoded, id);
            paths.add(new PathSpec(segments));
            return id;
        }

        Template[] templates(JsonElement element) {
            if (element == null || element.isJsonNull()) return new Template[0];
            ArrayList<Template> out = new ArrayList<>();
            appendTemplates(element, out);
            return out.toArray(Template[]::new);
        }

        private void appendTemplates(JsonElement element, List<Template> out) {
            if (element == null || element.isJsonNull()) return;
            if (element.isJsonArray()) {
                for (JsonElement item : element.getAsJsonArray()) appendTemplates(item, out);
                return;
            }
            if (element.isJsonObject()) {
                JsonObject object = element.getAsJsonObject();
                if (object.has("k") && object.get("k").isJsonPrimitive()
                        && object.get("k").getAsJsonPrimitive().isString()) {
                    out.add(template(object));
                    return;
                }
                if (object.has("$") && object.get("$").isJsonPrimitive()
                        && object.get("$").getAsJsonPrimitive().isString()) {
                    out.add(new ValueTemplate(value(object)));
                    return;
                }
                // Plain literal child value (rare, e.g. authored string/number object).
                out.add(new ValueTemplate(new ConstValue(immutable(toJava(element)))));
                return;
            }
            out.add(new ValueTemplate(value(element)));
        }

        Template template(JsonElement element) {
            JsonObject object = element.getAsJsonObject();
            String kind = object.get("k").getAsString();
            return switch (kind) {
                case "node" -> new NodeTemplate(this, object);
                case "if" -> new IfTemplate(this, object);
                case "each" -> new EachTemplate(this, object);
                case "group" -> new GroupTemplate(this, object);
                case "value" -> new ValueTemplate(value(object.get("v")));
                default -> throw new IllegalArgumentException("Unknown retained UI template kind: " + kind);
            };
        }

        FieldMap fieldMap(JsonElement element) {
            return fieldMap(element, false);
        }

        FieldMap fieldMap(JsonElement element, boolean preserveUndefined) {
            if (element == null || element.isJsonNull()) return FieldMap.EMPTY;
            if (element.isJsonObject()) {
                JsonObject object = element.getAsJsonObject();
                boolean expression = object.has("$") && object.get("$").isJsonPrimitive()
                        && object.get("$").getAsJsonPrimitive().isString();
                if (!expression) {
                    int size = object.size();
                    if (size == 0) return FieldMap.EMPTY;
                    String[] keys = new String[size];
                    Value[] values = new Value[size];
                    boolean[] dynamic = new boolean[size];
                    Object[] constants = new Object[size];
                    int dynamicCount = 0;
                    int index = 0;
                    for (var entry : object.entrySet()) {
                        keys[index] = entry.getKey();
                        Value parsed = value(entry.getValue());
                        values[index] = parsed;
                        if (parsed instanceof ConstValue constant) {
                            constants[index] = constant.constant;
                        } else {
                            dynamic[index] = true;
                            dynamicCount++;
                        }
                        index++;
                    }
                    return new FieldMap(keys, values, dynamic, constants, dynamicCount, null, preserveUndefined);
                }
            }
            Value whole = value(element);
            if (whole instanceof ConstValue constant) {
                if (constant.constant instanceof Map<?, ?> map) {
                    if (map.isEmpty()) return FieldMap.EMPTY;
                    return FieldMap.constantMap(map);
                }
                if (constant.constant == null || constant.constant == UiVm.UNDEFINED) return FieldMap.EMPTY;
            }
            return new FieldMap(null, null, null, null, 1, whole, preserveUndefined);
        }

        Value value(JsonElement element) {
            if (element == null || element.isJsonNull()) return new ConstValue(null);
            if (element.isJsonPrimitive()) {
                var primitive = element.getAsJsonPrimitive();
                if (primitive.isBoolean()) return new ConstValue(primitive.getAsBoolean());
                if (primitive.isNumber()) return new ConstValue(primitive.getAsDouble());
                return new ConstValue(primitive.getAsString());
            }
            if (element.isJsonArray()) {
                if (isStatic(element)) return new ConstValue(immutable(toJava(element)));
                JsonArray array = element.getAsJsonArray();
                Value[] items = new Value[array.size()];
                int[] deps = NO_DEPS;
                for (int i = 0; i < items.length; i++) {
                    items[i] = value(array.get(i));
                    deps = union(deps, items[i].deps());
                }
                return cached(new ListBuildValue(items, deps));
            }
            JsonObject object = element.getAsJsonObject();
            if (object.has("$") && object.get("$").isJsonPrimitive()
                    && object.get("$").getAsJsonPrimitive().isString()) {
                return expression(object);
            }
            if (object.isEmpty()) return new ConstValue(Collections.emptyMap());
            if (isStatic(element)) return new ConstValue(immutable(toJava(element)));
            String[] keys = new String[object.size()];
            Value[] values = new Value[object.size()];
            int[] deps = NO_DEPS;
            int index = 0;
            for (var entry : object.entrySet()) {
                keys[index] = entry.getKey();
                values[index] = value(entry.getValue());
                deps = union(deps, values[index].deps());
                index++;
            }
            return cached(new MapBuildValue(keys, values, deps));
        }

        Value expression(JsonObject object) {
            String name = object.get("$").getAsString();
            if (name.equals("ref")) {
                int id = object.get("id").getAsInt();
                if (id < 0 || id >= expressions.size()) throw new IllegalArgumentException("Invalid expression reference " + id);
                return expressions.get(id);
            }
            if (name.equals("input")) {
                JsonArray rawPath = object.getAsJsonArray("path");
                Object[] segments = new Object[rawPath.size()];
                for (int i = 0; i < segments.length; i++) {
                    JsonElement segment = rawPath.get(i);
                    if (segment.getAsJsonPrimitive().isNumber()) segments[i] = segment.getAsInt();
                    else segments[i] = segment.getAsString();
                }
                int pathId = internPath(segments);
                return new PathValue(pathId);
            }
            if (name.equals("local")) {
                return new LocalValue(object.get("id").getAsInt());
            }
            Op op = Op.parse(name);
            if (op.isCollection()) {
                Value list = value(object.get("list"));
                Value body = value(object.get("body"));
                Value initial = object.has("initial") ? value(object.get("initial")) : null;
                int item = object.has("item") ? object.get("item").getAsInt() : -1;
                int index = object.has("index") ? object.get("index").getAsInt() : -1;
                int acc = object.has("acc") ? object.get("acc").getAsInt() : -1;
                int[] deps = union(list.deps(), body.deps());
                if (initial != null) deps = union(deps, initial.deps());
                return cached(new ExprValue(op, null, item, index, acc, list, body, initial, deps));
            }
            JsonArray rawArgs = object.has("args") ? object.getAsJsonArray("args") : new JsonArray();
            Value[] args = new Value[rawArgs.size()];
            int[] deps = NO_DEPS;
            boolean allStatic = true;
            for (int i = 0; i < args.length; i++) {
                args[i] = value(rawArgs.get(i));
                deps = union(deps, args[i].deps());
                if (!(args[i] instanceof ConstValue)) allStatic = false;
            }
            if (op.numeric()) {
                NumExprValue numeric = new NumExprValue(op, args, deps);
                if (allStatic) return new ConstValue(immutable(numeric.eval(STATIC_EVAL)));
                return cached(numeric);
            }
            ExprValue expr = new ExprValue(op, args, -1, -1, -1, null, null, null, deps);
            if (allStatic) {
                return new ConstValue(immutable(expr.eval(STATIC_EVAL)));
            }
            return cached(expr);
        }

        boolean isStatic(JsonElement element) {
            if (element == null || element.isJsonNull() || element.isJsonPrimitive()) return true;
            if (element.isJsonArray()) {
                for (JsonElement item : element.getAsJsonArray()) if (!isStatic(item)) return false;
                return true;
            }
            JsonObject object = element.getAsJsonObject();
            if (object.has("$") && object.get("$").isJsonPrimitive()
                    && object.get("$").getAsJsonPrimitive().isString()) return false;
            for (var entry : object.entrySet()) if (!isStatic(entry.getValue())) return false;
            return true;
        }
    }

    private static Object toJava(JsonElement element) {
        if (element == null || element.isJsonNull()) return null;
        if (element.isJsonPrimitive()) {
            var primitive = element.getAsJsonPrimitive();
            if (primitive.isBoolean()) return primitive.getAsBoolean();
            if (primitive.isNumber()) return primitive.getAsDouble();
            return primitive.getAsString();
        }
        if (element.isJsonArray()) {
            List<Object> list = new ArrayList<>();
            for (JsonElement item : element.getAsJsonArray()) list.add(toJava(item));
            return list;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (var entry : element.getAsJsonObject().entrySet()) map.put(entry.getKey(), toJava(entry.getValue()));
        return map;
    }

    @SuppressWarnings("unchecked")
    private static Object immutable(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> copy = new LinkedHashMap<>(map.size());
            for (var entry : map.entrySet()) copy.put(entry.getKey(), immutable(entry.getValue()));
            return Collections.unmodifiableMap(copy);
        }
        if (value instanceof List<?> list) {
            ArrayList<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) copy.add(immutable(item));
            return Collections.unmodifiableList(copy);
        }
        return value;
    }

    private static int[] union(int[] a, int[] b) {
        if (b.length == 0) return a;
        if (a.length == 0) return b;
        int[] out = a.clone();
        for (int value : b) {
            boolean present = false;
            for (int existing : out) if (existing == value) { present = true; break; }
            if (!present) {
                int[] next = Arrays.copyOf(out, out.length + 1);
                next[out.length] = value;
                out = next;
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Input path slots
    // ------------------------------------------------------------------

    private static final class PathSpec {
        final Object[] segments;
        final List<String> stringSegments;
        PathSpec(Object[] segments) {
            this.segments = segments;
            ArrayList<String> strings = new ArrayList<>(segments.length);
            for (Object segment : segments) strings.add(String.valueOf(segment));
            this.stringSegments = List.copyOf(strings);
        }
        List<String> segmentsAsStrings() { return stringSegments; }
    }

    private static Object resolve(UiScriptRenderContext context, Object[] segments) {
        if (segments.length == 0) return UiVm.UNDEFINED;
        Object first = segments[0];
        if (!(first instanceof String name)) return UiVm.UNDEFINED;
        Object current;
        int start;
        switch (name) {
            case "frame" -> { current = (double) context.frame(); start = 1; }
            case "time" -> { current = context.time(); start = 1; }
            case "delta" -> { current = context.delta(); start = 1; }
            case "width" -> { current = (double) context.width(); start = 1; }
            case "height" -> { current = (double) context.height(); start = 1; }
            case "props" -> { current = context.props().values(); start = 1; }
            case "surfaceMaterials" -> { current = context.surfaceMaterials(); start = 1; }
            default -> { return UiVm.UNDEFINED; }
        }
        for (int i = start; i < segments.length; i++) {
            if (current == null || current == UiVm.UNDEFINED) return UiVm.UNDEFINED;
            current = property(current, segments[i]);
        }
        return current;
    }

    private static Object property(Object target, Object key) {
        if (target == null || target == UiVm.UNDEFINED) return UiVm.UNDEFINED;
        if (target instanceof Map<?, ?> map) {
            if (key instanceof String text) {
                Object value = map.get(text);
                return value != null || map.containsKey(text) ? value : UiVm.UNDEFINED;
            }
            Object value = map.get(key);
            return value != null || map.containsKey(key) ? value : UiVm.UNDEFINED;
        }
        if (target instanceof List<?> list) {
            int index = key instanceof Integer i ? i : parseIntIndex(String.valueOf(key));
            if (index >= 0 && index < list.size()) return list.get(index);
            if (String.valueOf(key).equals("length")) return (double) list.size();
            return UiVm.UNDEFINED;
        }
        if (target instanceof Object[] array) {
            int index = key instanceof Integer i ? i : parseIntIndex(String.valueOf(key));
            return index >= 0 && index < array.length ? array[index] : UiVm.UNDEFINED;
        }
        if (target instanceof String text) {
            if (key instanceof String s && s.equals("length")) return (double) text.length();
            int index = key instanceof Integer i ? i : parseIntIndex(String.valueOf(key));
            return index >= 0 && index < text.length() ? String.valueOf(text.charAt(index)) : UiVm.UNDEFINED;
        }
        return UiVm.UNDEFINED;
    }

    private static int parseIntIndex(String text) {
        if (text == null || text.isEmpty() || (text.length() > 1 && text.charAt(0) == '0')) return -1;
        int value = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') return -1;
            value = value * 10 + (c - '0');
            if (value > 10_000_000) return -1;
        }
        return value;
    }

    private static boolean sameValue(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a instanceof Number x && b instanceof Number y) {
            double dx = x.doubleValue(), dy = y.doubleValue();
            return dx == dy || Double.isNaN(dx) && Double.isNaN(dy);
        }
        return a.equals(b);
    }

    // ------------------------------------------------------------------
    // Value expressions
    // ------------------------------------------------------------------

    private static final class LocalRead {
        final int slot;
        final String key;
        LocalRead(int slot, String key) { this.slot = slot; this.key = key; }
    }

    private static final LocalRead[] NO_LOCAL_READS = new LocalRead[0];

    private static LocalRead[] mergeLocalReads(LocalRead[] target, LocalRead[] add) {
        if (add.length == 0) return target;
        if (target.length == 0) return add;
        LocalRead[] out = target;
        for (LocalRead read : add) {
            boolean duplicate = false;
            for (LocalRead existing : out) {
                if (existing.slot == read.slot && (existing.key == read.key
                        || existing.key != null && existing.key.equals(read.key))) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                LocalRead[] next = Arrays.copyOf(out, out.length + 1);
                next[out.length] = read;
                out = next;
            }
        }
        return out;
    }

    private static LocalRead[] mergeLocalReadsExcluding(LocalRead[] target, LocalRead[] add,
                                                        int excludeA, int excludeB, int excludeC) {
        if (add.length == 0) return target;
        LocalRead[] out = target;
        for (LocalRead read : add) {
            if (read.slot == excludeA || read.slot == excludeB || read.slot == excludeC) continue;
            boolean duplicate = false;
            for (LocalRead existing : out) {
                if (existing.slot == read.slot && (existing.key == read.key
                        || existing.key != null && existing.key.equals(read.key))) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                LocalRead[] next = Arrays.copyOf(out, out.length + 1);
                next[out.length] = read;
                out = next;
            }
        }
        return out;
    }

    private abstract static class Value {
        LocalRead[] localReads = NO_LOCAL_READS;
        int cacheId = -1;
        boolean readsLocals() { return localReads.length != 0; }
        int[] deps() { return NO_DEPS; }
        Object eval(Eval env) {
            int id = cacheId;
            if (id < 0 || id >= env.cacheSize) return compute(env);
            if (localReads.length == 0) {
                if (env.renderEpochs[id] == env.renderEpoch) return env.renderCache[id];
                Object value = compute(env);
                env.renderCache[id] = value;
                env.renderEpochs[id] = env.renderEpoch;
                return value;
            }
            if (env.localEpochs[id] == env.localEpoch) return env.localCache[id];
            Object value = compute(env);
            env.localCache[id] = value;
            env.localEpochs[id] = env.localEpoch;
            return value;
        }
        abstract Object compute(Eval env);
    }

    private static LocalRead[] collectLocalReads(Value[] values) {
        if (values == null) return NO_LOCAL_READS;
        LocalRead[] out = NO_LOCAL_READS;
        for (Value value : values) out = mergeLocalReads(out, value.localReads);
        return out;
    }

    private static final class ConstValue extends Value {
        final Object constant;
        ConstValue(Object constant) { this.constant = constant; }
        @Override Object eval(Eval env) { return constant; }
        @Override Object compute(Eval env) { return constant; }
    }

    private static final class PathValue extends Value {
        final int pathId;
        final int[] deps;
        PathValue(int pathId) { this.pathId = pathId; this.deps = new int[] { pathId }; }
        @Override int[] deps() { return deps; }
        @Override Object eval(Eval env) { return env.inputs[pathId]; }
        @Override Object compute(Eval env) { return env.inputs[pathId]; }
    }

    private static final class LocalValue extends Value {
        final int slot;
        LocalValue(int slot) {
            this.slot = slot;
            this.localReads = new LocalRead[] { new LocalRead(slot, null) };
        }
        @Override Object eval(Eval env) {
            return slot >= 0 && slot < env.locals.length ? env.locals[slot] : UiVm.UNDEFINED;
        }
        @Override Object compute(Eval env) { return eval(env); }
    }

    private static final class ListBuildValue extends Value {
        final Value[] items;
        final int[] deps;
        ListBuildValue(Value[] items, int[] deps) {
            this.items = items; this.deps = deps; this.localReads = collectLocalReads(items);
        }
        @Override int[] deps() { return deps; }
        @Override Object compute(Eval env) {
            ArrayList<Object> out = new ArrayList<>(items.length);
            for (Value item : items) {
                Object value = item.eval(env);
                out.add(value == UiVm.UNDEFINED ? null : value);
            }
            return out;
        }
    }

    private static final class MapBuildValue extends Value {
        final String[] keys;
        final Value[] values;
        final int[] deps;
        MapBuildValue(String[] keys, Value[] values, int[] deps) {
            this.keys = keys; this.values = values; this.deps = deps;
            this.localReads = collectLocalReads(values);
        }
        @Override int[] deps() { return deps; }
        @Override Object compute(Eval env) {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>(keys.length * 2);
            for (int i = 0; i < keys.length; i++) {
                Object value = values[i].eval(env);
                if (value != UiVm.UNDEFINED) out.put(keys[i], value);
            }
            return out;
        }
    }

    private enum Op {
        ADD, SUB, MUL, DIV, MOD, NEG, PLUS, MIN, MAX, FLOOR, CEIL, ROUND, ABS, CLAMP, POW, SQRT,
        SIN, COS, TAN, TRUNC, SIGN, BIT_AND, BIT_OR, BIT_XOR, BIT_SHL, BIT_SHR, BIT_USHR,
        EQ, NEQ, STRICT_EQ, STRICT_NEQ, LT, LTE, GT, GTE, NOT, BOOL, UI_BOOL, AND, OR, COALESCE, SELECT,
        DEFAULT, IS_FINITE, IS_NAN, IS_INTEGER, IS_SAFE_INTEGER, IS_ARRAY, TO_LIST, RANGE, REGEX_TEST,
        STR, NUM, FMT, CONCAT, TRIM, UPPER, LOWER, SLICE, SUBSTRING, CHAR_AT, STARTS_WITH, ENDS_WITH,
        INCLUDES, INDEX_OF, PAD_START, PAD_END, REPLACE,
        PRESENT, MISSING, MERGE, CLS, UI_NUM, UI_STR, TYPEOF,
        SPLIT, JOIN, TO_STRING_RADIX, TO_FIXED, PARSE_INT, LEN, GET, INDEX,
        WITH_OPACITY, MIX_COLOR, THEME_EFFECTS, PAINT_SOLID, PAINT_LINEAR, PAINT_CORNERS, PAINT_STROKE,
        ANIMATE_TWEEN, ANIMATE_LOOP, ANIMATE_PLAN, COLOR_ALPHA_BYTE, COLOR_FROM_RGB, COLOR_TO_RGBA,
        COLOR_NORMALIZE, COLOR_ALPHA, COLOR_OPACITY, MAP, FILTER, FIND, FIND_INDEX, SOME, EVERY, FLAT_MAP, REDUCE;

        boolean isCollection() {
            return this == MAP || this == FILTER || this == FIND || this == FIND_INDEX
                    || this == SOME || this == EVERY || this == FLAT_MAP || this == REDUCE;
        }

        boolean numeric() {
            return this == SUB || this == MUL || this == DIV || this == MOD || this == NEG
                    || this == PLUS || this == MIN || this == MAX || this == FLOOR || this == CEIL
                    || this == ROUND || this == ABS || this == CLAMP || this == POW || this == SQRT
                    || this == SIN || this == COS || this == TAN || this == TRUNC || this == SIGN
                    || this == BIT_AND || this == BIT_OR || this == BIT_XOR || this == BIT_SHL
                    || this == BIT_SHR || this == BIT_USHR;
        }

        static Op parse(String name) {
            return switch (name) {
                case "add" -> ADD; case "sub" -> SUB; case "mul" -> MUL; case "div" -> DIV;
                case "mod" -> MOD; case "neg" -> NEG; case "plus" -> PLUS; case "min" -> MIN;
                case "max" -> MAX; case "floor" -> FLOOR; case "ceil" -> CEIL; case "round" -> ROUND;
                case "abs" -> ABS; case "clamp" -> CLAMP; case "pow" -> POW; case "sqrt" -> SQRT;
                case "sin" -> SIN; case "cos" -> COS; case "tan" -> TAN; case "trunc" -> TRUNC;
                case "sign" -> SIGN; case "bitAnd" -> BIT_AND; case "bitOr" -> BIT_OR;
                case "bitXor" -> BIT_XOR; case "bitShl" -> BIT_SHL; case "bitShr" -> BIT_SHR;
                case "bitUshr" -> BIT_USHR;
                case "eq" -> EQ; case "neq" -> NEQ;
                case "strictEq" -> STRICT_EQ; case "strictNeq" -> STRICT_NEQ; case "lt" -> LT;
                case "lte" -> LTE; case "gt" -> GT; case "gte" -> GTE; case "not" -> NOT;
                case "bool" -> BOOL; case "uiBool" -> UI_BOOL; case "and" -> AND; case "or" -> OR;
                case "coalesce" -> COALESCE; case "select" -> SELECT; case "default" -> DEFAULT;
                case "isFinite" -> IS_FINITE; case "isNaN" -> IS_NAN; case "isInteger" -> IS_INTEGER;
                case "isSafeInteger" -> IS_SAFE_INTEGER; case "isArray" -> IS_ARRAY;
                case "toList" -> TO_LIST; case "range" -> RANGE; case "regexTest" -> REGEX_TEST;
                case "str" -> STR; case "num" -> NUM; case "fmt" -> FMT;
                case "concat" -> CONCAT; case "trim" -> TRIM; case "upper" -> UPPER;
                case "lower" -> LOWER; case "slice" -> SLICE; case "substring" -> SUBSTRING;
                case "charAt" -> CHAR_AT; case "startsWith" -> STARTS_WITH;
                case "endsWith" -> ENDS_WITH; case "includes" -> INCLUDES; case "indexOf" -> INDEX_OF;
                case "padStart" -> PAD_START; case "padEnd" -> PAD_END; case "replace" -> REPLACE;
                case "present" -> PRESENT; case "missing" -> MISSING; case "merge" -> MERGE;
                case "cls" -> CLS; case "uiNum" -> UI_NUM; case "uiStr" -> UI_STR; case "typeof" -> TYPEOF;
                case "split" -> SPLIT; case "join" -> JOIN; case "toStringRadix" -> TO_STRING_RADIX;
                case "toFixed" -> TO_FIXED; case "parseInt" -> PARSE_INT; case "len" -> LEN;
                case "get" -> GET; case "index" -> INDEX; case "withOpacity" -> WITH_OPACITY;
                case "mixColor" -> MIX_COLOR; case "themeEffects" -> THEME_EFFECTS;
                case "paintSolid" -> PAINT_SOLID; case "paintLinear" -> PAINT_LINEAR;
                case "paintCorners" -> PAINT_CORNERS; case "paintStroke" -> PAINT_STROKE;
                case "animateTween" -> ANIMATE_TWEEN; case "animateLoop" -> ANIMATE_LOOP;
                case "animatePlan" -> ANIMATE_PLAN; case "colorAlphaByte" -> COLOR_ALPHA_BYTE;
                case "colorFromRgb" -> COLOR_FROM_RGB; case "colorToRgba" -> COLOR_TO_RGBA;
                case "colorNormalize" -> COLOR_NORMALIZE; case "colorAlpha" -> COLOR_ALPHA;
                case "colorOpacity" -> COLOR_OPACITY; case "map" -> MAP; case "filter" -> FILTER;
                case "find" -> FIND; case "findIndex" -> FIND_INDEX; case "some" -> SOME;
                case "every" -> EVERY; case "flatMap" -> FLAT_MAP; case "reduce" -> REDUCE;
                default -> throw new IllegalArgumentException("Unknown retained UI expression op: " + name);
            };
        }
    }

    private static final class ExprValue extends Value {
        final Op op;
        final Value[] args;
        final int item, index, acc;
        final Value list, body, initial;
        final int[] deps;

        ExprValue(Op op, Value[] args, int item, int index, int acc,
                  Value list, Value body, Value initial, int[] deps) {
            this.op = op; this.args = args; this.item = item; this.index = index; this.acc = acc;
            this.list = list; this.body = body; this.initial = initial; this.deps = deps;
            if (args != null) {
                if ((op == Op.GET || op == Op.INDEX) && args.length >= 2
                        && args[0] instanceof LocalValue local && args[1] instanceof ConstValue constant) {
                    this.localReads = new LocalRead[] { new LocalRead(local.slot, UiVm.stringify(constant.constant)) };
                } else {
                    this.localReads = collectLocalReads(args);
                }
            } else {
                LocalRead[] reads = list != null ? list.localReads : NO_LOCAL_READS;
                if (initial != null) reads = mergeLocalReads(reads, initial.localReads);
                if (body != null) reads = mergeLocalReadsExcluding(reads, body.localReads, item, index, acc);
                this.localReads = reads;
            }
        }

        @Override int[] deps() { return deps; }
        @Override Object compute(Eval env) { return env.operate(this); }
    }

    /**
     * Arithmetic expression evaluated entirely as unboxed Java doubles; only the final field
     * value is boxed. Nested numeric operations never allocate intermediate Double objects.
     */
    private static final class NumExprValue extends Value {
        final Op op;
        final Value[] args;
        final int[] deps;

        NumExprValue(Op op, Value[] args, int[] deps) {
            this.op = op; this.args = args; this.deps = deps;
            this.localReads = collectLocalReads(args);
        }

        @Override int[] deps() { return deps; }
        @Override Object compute(Eval env) { return evalNumber(env); }

        @Override Object eval(Eval env) {
            int id = cacheId;
            if (id < 0 || id >= env.cacheSize) return evalNumber(env);
            if (localReads.length == 0) {
                if (env.numberEpochs[id] == env.renderEpoch) return env.boxCache[id];
                double value = computeNumber(env);
                env.numberCache[id] = value;
                Object boxed = value;
                env.boxCache[id] = boxed;
                env.numberEpochs[id] = env.renderEpoch;
                env.renderEpochs[id] = env.renderEpoch;
                env.renderCache[id] = boxed;
                return boxed;
            }
            if (env.localEpochs[id] == env.localEpoch) return env.boxCache[id];
            double value = computeNumber(env);
            env.numberCache[id] = value;
            Object boxed = value;
            env.boxCache[id] = boxed;
            env.localEpochs[id] = env.localEpoch;
            env.localCache[id] = boxed;
            return boxed;
        }

        double evalNumber(Eval env) {
            int id = cacheId;
            if (id < 0 || id >= env.cacheSize) return computeNumber(env);
            if (localReads.length == 0) {
                if (env.numberEpochs[id] == env.renderEpoch) return env.numberCache[id];
                double value = computeNumber(env);
                env.numberCache[id] = value;
                Object boxed = value;
                env.boxCache[id] = boxed;
                env.numberEpochs[id] = env.renderEpoch;
                env.renderEpochs[id] = env.renderEpoch;
                env.renderCache[id] = boxed;
                return value;
            }
            if (env.localEpochs[id] == env.localEpoch) return env.numberCache[id];
            double value = computeNumber(env);
            env.numberCache[id] = value;
            Object boxed = value;
            env.boxCache[id] = boxed;
            env.localEpochs[id] = env.localEpoch;
            env.localCache[id] = boxed;
            return value;
        }

        private double computeNumber(Eval env) {
            return switch (op) {
                case SUB -> number(args[0], env) - number(args[1], env);
                case MUL -> number(args[0], env) * number(args[1], env);
                case DIV -> number(args[0], env) / number(args[1], env);
                case MOD -> number(args[0], env) % number(args[1], env);
                case NEG -> -number(args[0], env);
                case PLUS -> number(args[0], env);
                case FLOOR -> Math.floor(number(args[0], env));
                case CEIL -> Math.ceil(number(args[0], env));
                case ROUND -> UiVmBuiltins.jsRound(number(args[0], env));
                case ABS -> Math.abs(number(args[0], env));
                case MIN -> {
                    double result = Double.POSITIVE_INFINITY;
                    for (Value arg : args) result = Math.min(result, number(arg, env));
                    yield result;
                }
                case MAX -> {
                    double result = Double.NEGATIVE_INFINITY;
                    for (Value arg : args) result = Math.max(result, number(arg, env));
                    yield result;
                }
                case CLAMP -> {
                    double value = number(args[0], env);
                    double lo = args.length > 1 ? number(args[1], env) : 0;
                    double hi = args.length > 2 ? number(args[2], env) : 1;
                    yield Math.max(lo, Math.min(hi, value));
                }
                case POW -> Math.pow(number(args[0], env), number(args[1], env));
                case SQRT -> Math.sqrt(number(args[0], env));
                case SIN -> Math.sin(number(args[0], env));
                case COS -> Math.cos(number(args[0], env));
                case TAN -> Math.tan(number(args[0], env));
                case TRUNC -> {
                    double v = number(args[0], env);
                    yield v < 0 ? Math.ceil(v) : Math.floor(v);
                }
                case SIGN -> {
                    double v = number(args[0], env);
                    yield Double.isNaN(v) ? Double.NaN : (v > 0 ? 1 : (v < 0 ? -1 : v));
                }
                case BIT_AND -> toInt32(number(args[0], env)) & toInt32(number(args[1], env));
                case BIT_OR -> toInt32(number(args[0], env)) | toInt32(number(args[1], env));
                case BIT_XOR -> toInt32(number(args[0], env)) ^ toInt32(number(args[1], env));
                case BIT_SHL -> toInt32(number(args[0], env)) << (toInt32(number(args[1], env)) & 31);
                case BIT_SHR -> toInt32(number(args[0], env)) >> (toInt32(number(args[1], env)) & 31);
                case BIT_USHR -> (double) ((toInt32(number(args[0], env)) >>> (toInt32(number(args[1], env)) & 31)) & 0xFFFFFFFFL);
                default -> throw new IllegalStateException("Not a numeric instruction: " + op);
            };
        }

        private static int toInt32(double value) {
            if (!Double.isFinite(value) || value == 0) return 0;
            double truncated = value < 0 ? Math.ceil(value) : Math.floor(value);
            double modulo = truncated % 4294967296.0;
            if (modulo < 0) modulo += 4294967296.0;
            long bits = (long) modulo;
            return (int) bits;
        }

        private static double number(Value value, Eval env) {
            if (value instanceof NumExprValue numeric) return numeric.evalNumber(env);
            if (value instanceof ConstValue constant) {
                if (constant.constant instanceof Number n) return n.doubleValue();
                if (constant.constant instanceof Double d) return d;
                return UiVm.toNumber(constant.constant);
            }
            if (value instanceof PathValue path) {
                Object raw = env.inputs[path.pathId];
                if (raw instanceof Double d) return d;
                if (raw instanceof Number n) return n.doubleValue();
                return UiVm.toNumber(raw);
            }
            if (value instanceof LocalValue local) {
                Object raw = local.slot >= 0 && local.slot < env.locals.length ? env.locals[local.slot] : UiVm.UNDEFINED;
                if (raw instanceof Double d) return d;
                if (raw instanceof Number n) return n.doubleValue();
                return UiVm.toNumber(raw);
            }
            return UiVm.toNumber(value.eval(env));
        }
    }

    @SuppressWarnings("unchecked")
    private static final class Eval {
        private static final java.util.concurrent.ConcurrentHashMap<String, Pattern> REGEX_CACHE =
                new java.util.concurrent.ConcurrentHashMap<>();
        static final class LocalMark {
            final boolean whole;
            final String[] keys;
            LocalMark(boolean whole, String[] keys) { this.whole = whole; this.keys = keys; }
        }

        private static final LocalMark WHOLE_MARK = new LocalMark(true, null);
        static final String[] WHOLE_CHANGE = new String[0];

        final Object[] inputs;
        final boolean[] changed;
        final Object[] locals;
        final LocalMark[] localMarks;
        final int cacheSize;
        final Object[] renderCache;
        final Object[] localCache;
        final Object[] boxCache;
        final int[] renderEpochs;
        final int[] localEpochs;
        final int[] numberEpochs;
        final double[] numberCache;
        int renderEpoch;
        int localEpoch;
        int localSerial;

        Eval(Object[] inputs, boolean[] changed, Object[] locals, int cacheSize) {
            this.inputs = inputs;
            this.changed = changed;
            this.locals = locals;
            this.localMarks = new LocalMark[locals.length];
            this.cacheSize = cacheSize;
            this.renderCache = new Object[cacheSize];
            this.localCache = new Object[cacheSize];
            this.boxCache = new Object[cacheSize];
            this.renderEpochs = new int[cacheSize];
            this.localEpochs = new int[cacheSize];
            this.numberEpochs = new int[cacheSize];
            this.numberCache = new double[cacheSize];
        }

        int nextLocalEpoch() { return ++localSerial; }

        void markLocalUnchanged(int slot) {
            if (slot >= 0 && slot < localMarks.length) localMarks[slot] = null;
        }

        void markLocalChanged(int slot, String[] change) {
            if (slot < 0 || slot >= localMarks.length) return;
            localMarks[slot] = change == WHOLE_CHANGE ? WHOLE_MARK : new LocalMark(false, change);
        }

        boolean localDepsChanged(Value value) {
            LocalRead[] reads = value.localReads;
            for (int i = 0; i < reads.length; i++) {
                LocalRead read = reads[i];
                int slot = read.slot;
                if (slot < 0 || slot >= localMarks.length) continue;
                LocalMark mark = localMarks[slot];
                if (mark == null) continue;
                if (mark.whole || read.key == null) return true;
                String[] keys = mark.keys;
                for (int k = 0; k < keys.length; k++) {
                    if (keys[k].equals(read.key)) return true;
                }
            }
            return false;
        }

        boolean anyChanged(int[] deps) {
            for (int dep : deps) if (changed[dep]) return true;
            return false;
        }

        private Object arg(Value[] args, int index) {
            return index < args.length ? args[index].eval(this) : UiVm.UNDEFINED;
        }

        private Object[] arguments(Value[] args) {
            Object[] result = new Object[args.length];
            for (int i = 0; i < args.length; i++) result[i] = args[i].eval(this);
            return result;
        }

        private double num(Value[] args, int index) { return UiVm.toNumber(arg(args, index)); }

        Object operate(ExprValue expr) {
            Value[] args = expr.args;
            return switch (expr.op) {
                case ADD -> {
                    Object a = arg(args, 0), b = arg(args, 1);
                    if (a instanceof String || b instanceof String) yield UiVm.stringify(a) + UiVm.stringify(b);
                    yield UiVm.toNumber(a) + UiVm.toNumber(b);
                }
                case SUB -> num(args, 0) - num(args, 1);
                case MUL -> num(args, 0) * num(args, 1);
                case DIV -> num(args, 0) / num(args, 1);
                case MOD -> num(args, 0) % num(args, 1);
                case NEG -> -UiVm.toNumber(arg(args, 0));
                case PLUS -> UiVm.toNumber(arg(args, 0));
                case MIN -> min(args);
                case MAX -> max(args);
                case FLOOR -> Math.floor(UiVm.toNumber(arg(args, 0)));
                case CEIL -> Math.ceil(UiVm.toNumber(arg(args, 0)));
                case ROUND -> UiVmBuiltins.jsRound(UiVm.toNumber(arg(args, 0)));
                case ABS -> Math.abs(UiVm.toNumber(arg(args, 0)));
                case CLAMP -> {
                    double v = UiVm.toNumber(arg(args, 0));
                    double lo = args.length > 1 ? UiVm.toNumber(arg(args, 1)) : 0;
                    double hi = args.length > 2 ? UiVm.toNumber(arg(args, 2)) : 1;
                    yield Math.max(lo, Math.min(hi, v));
                }
                case EQ -> UiVm.looseEquals(arg(args, 0), arg(args, 1));
                case NEQ -> !UiVm.looseEquals(arg(args, 0), arg(args, 1));
                case STRICT_EQ -> UiVm.strictEquals(arg(args, 0), arg(args, 1));
                case STRICT_NEQ -> !UiVm.strictEquals(arg(args, 0), arg(args, 1));
                case LT -> compare(args) < 0;
                case LTE -> compare(args) <= 0;
                case GT -> compare(args) > 0;
                case GTE -> compare(args) >= 0;
                case NOT -> !UiVm.truthy(arg(args, 0));
                case BOOL -> UiVm.truthy(arg(args, 0));
                case UI_BOOL -> {
                    Object value = arg(args, 0);
                    if (value instanceof Boolean) yield value;
                    yield args.length > 1 ? arg(args, 1) : Boolean.FALSE;
                }
                case AND -> and(args);
                case OR -> or(args);
                case COALESCE -> coalesce(args);
                case SELECT -> UiVm.truthy(arg(args, 0)) ? arg(args, 1) : arg(args, 2);
                case DEFAULT -> {
                    Object value = arg(args, 0);
                    yield value != UiVm.UNDEFINED ? value : arg(args, 1);
                }
                case IS_FINITE -> arg(args, 0) instanceof Number n && Double.isFinite(n.doubleValue());
                case IS_NAN -> arg(args, 0) instanceof Number n && Double.isNaN(n.doubleValue());
                case IS_INTEGER -> arg(args, 0) instanceof Number n && Double.isFinite(n.doubleValue())
                        && Math.floor(n.doubleValue()) == n.doubleValue();
                case IS_SAFE_INTEGER -> arg(args, 0) instanceof Number n && Double.isFinite(n.doubleValue())
                        && Math.floor(n.doubleValue()) == n.doubleValue() && Math.abs(n.doubleValue()) <= 9007199254740991.0;
                case IS_ARRAY -> arg(args, 0) instanceof List<?>;
                case TO_LIST -> toList(arg(args, 0));
                case RANGE -> range(args);
                case REGEX_TEST -> regexTest(args);
                case STR -> UiVm.stringify(arg(args, 0));
                case NUM -> UiVm.toNumber(arg(args, 0));
                case PRESENT -> {
                    Object value = arg(args, 0);
                    yield value != null && value != UiVm.UNDEFINED;
                }
                case MISSING -> UiVm.UNDEFINED;
                case MERGE -> merge(args);
                case CLS -> cls(args);
                case UI_NUM -> {
                    Object value = arg(args, 0);
                    if (value instanceof Number number && Double.isFinite(number.doubleValue())) yield number.doubleValue();
                    yield args.length > 1 && args[1].eval(this) != UiVm.UNDEFINED ? UiVm.toNumber(args[1].eval(this)) : 0.0;
                }
                case UI_STR -> {
                    Object value = arg(args, 0);
                    if (value instanceof String text && !text.isEmpty()) yield text;
                    yield args.length > 1 && args[1].eval(this) != UiVm.UNDEFINED ? UiVm.stringify(args[1].eval(this)) : "";
                }
                case TYPEOF -> UiVm.typeName(arg(args, 0));
                case CONCAT -> concat(args);
                case FMT -> fmt(args);
                case LEN -> length(arg(args, 0));
                case GET, INDEX -> property(arg(args, 0), UiVm.stringify(arg(args, 1)));
                case TRIM -> text(arg(args, 0)).trim();
                case UPPER -> text(arg(args, 0)).toUpperCase(Locale.ROOT);
                case LOWER -> text(arg(args, 0)).toLowerCase(Locale.ROOT);
                case SLICE -> sliceValue(args);
                case SUBSTRING -> substring(args, text(arg(args, 0)));
                case CHAR_AT -> charAt(args, text(arg(args, 0)));
                case PAD_START -> pad(args, text(arg(args, 0)), true);
                case PAD_END -> pad(args, text(arg(args, 0)), false);
                case REPLACE -> replace(args, text(arg(args, 0)));
                case STARTS_WITH -> text(arg(args, 0)).startsWith(text(arg(args, 1)));
                case ENDS_WITH -> text(arg(args, 0)).endsWith(text(arg(args, 1)));
                case INCLUDES -> includes(arg(args, 0), arg(args, 1));
                case INDEX_OF -> indexOf(arg(args, 0), arg(args, 1));
                case SPLIT -> List.of(text(arg(args, 0)).split(Pattern.quote(text(arg(args, 1))), -1));
                case JOIN -> join(arg(args, 0), args.length > 1 ? text(arg(args, 1)) : ",");
                case TO_STRING_RADIX -> toStringRadix(UiVm.toNumber(arg(args, 0)),
                        args.length > 1 ? (int) UiVm.toNumber(arg(args, 1)) : 10);
                case TO_FIXED -> toFixed(UiVm.toNumber(arg(args, 0)),
                        Math.max(0, Math.min(100, (int) UiVm.toNumber(arg(args, 1)))));
                case PARSE_INT -> parseInt(arg(args, 0),
                        args.length > 1 ? (int) UiVm.toNumber(arg(args, 1)) : 10);
                case WITH_OPACITY -> UiVmBuiltins.exprWithOpacity(arg(args, 0), num(args, 1));
                case MIX_COLOR -> UiVmBuiltins.exprMixColor(arg(args, 0), arg(args, 1), num(args, 2));
                case THEME_EFFECTS -> UiVmBuiltins.exprThemeEffects(stringMap(arg(args, 0)));
                case PAINT_SOLID -> UiVmBuiltins.exprPaintSolid(arg(args, 0));
                case PAINT_LINEAR -> UiVmBuiltins.exprPaintLinear(arg(args, 0), arg(args, 1),
                        args.length > 2 ? num(args, 2) : 90,
                        args.length > 3 ? num(args, 3) : 0);
                case PAINT_CORNERS -> UiVmBuiltins.exprPaintCorners(arg(args, 0), arg(args, 1),
                        arg(args, 2), arg(args, 3));
                case PAINT_STROKE -> UiVmBuiltins.exprPaintStroke(stringMap(arg(args, 0)));
                case ANIMATE_TWEEN -> UiVmBuiltins.tween(arguments(args), false);
                case ANIMATE_LOOP -> UiVmBuiltins.loop(arguments(args));
                case ANIMATE_PLAN -> UiVmBuiltins.plan(arguments(args));
                case COLOR_ALPHA_BYTE -> (double) UiVmBuiltins.exprAlphaByte(UiVmBuiltins.exprNormalizeColor(arg(args, 0)));
                case COLOR_TO_RGBA -> UiVmBuiltins.exprToRgba(UiVmBuiltins.exprNormalizeColor(arg(args, 0)));
                case COLOR_FROM_RGB -> UiVmBuiltins.exprFromRgb(num(args, 0), num(args, 1), num(args, 2),
                        args.length > 3 ? num(args, 3) : 255);
                case COLOR_NORMALIZE -> UiVmBuiltins.exprNormalizeColor(arg(args, 0));
                case COLOR_ALPHA -> colorAlpha(args);
                case COLOR_OPACITY -> colorOpacity(args);
                case MAP -> collection(expr, "map");
                case FILTER -> collection(expr, "filter");
                case FIND -> collection(expr, "find");
                case FIND_INDEX -> collection(expr, "findIndex");
                case SOME -> collection(expr, "some");
                case EVERY -> collection(expr, "every");
                case FLAT_MAP -> collection(expr, "flatMap");
                case REDUCE -> reduce(expr);
                default -> throw new IllegalStateException("Numeric instruction escaped numeric evaluation: " + expr.op);
            };
        }

        private String text(Object value) { return UiVm.stringify(value); }

        private Object min(Value[] args) {
            double result = Double.POSITIVE_INFINITY;
            for (Value arg : args) result = Math.min(result, UiVm.toNumber(arg.eval(this)));
            return result;
        }

        private Object max(Value[] args) {
            double result = Double.NEGATIVE_INFINITY;
            for (Value arg : args) result = Math.max(result, UiVm.toNumber(arg.eval(this)));
            return result;
        }

        private int compare(Value[] args) {
            Object a = arg(args, 0), b = arg(args, 1);
            if (a instanceof String x && b instanceof String y) return x.compareTo(y);
            double x = UiVm.toNumber(a), y = UiVm.toNumber(b);
            if (Double.isNaN(x) || Double.isNaN(y)) return -1;
            return Double.compare(x, y);
        }

        private Object and(Value[] args) {
            Object last = Boolean.TRUE;
            for (Value arg : args) {
                last = arg.eval(this);
                if (!UiVm.truthy(last)) return last;
            }
            return last;
        }

        private Object or(Value[] args) {
            Object last = Boolean.FALSE;
            for (Value arg : args) {
                last = arg.eval(this);
                if (UiVm.truthy(last)) return last;
            }
            return last;
        }

        private Object coalesce(Value[] args) {
            for (Value arg : args) {
                Object value = arg.eval(this);
                if (value != null && value != UiVm.UNDEFINED) return value;
            }
            return null;
        }

        private Object concat(Value[] args) {
            StringBuilder builder = new StringBuilder();
            for (Value arg : args) builder.append(UiVm.stringify(arg.eval(this)));
            return builder.toString();
        }

        private Object merge(Value[] args) {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            for (Value arg : args) {
                Object value = arg.eval(this);
                if (value instanceof Map<?, ?> map) {
                    for (var entry : map.entrySet()) {
                        if (entry.getValue() != UiVm.UNDEFINED) out.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                }
            }
            return out;
        }

        private Object cls(Value[] args) {
            StringBuilder out = new StringBuilder();
            for (Value arg : args) {
                Object value = arg.eval(this);
                if (!UiVm.truthy(value)) continue;
                if (!out.isEmpty()) out.append(' ');
                out.append(UiVm.stringify(value));
            }
            return out.toString();
        }

        private Object fmt(Value[] args) {
            double value = UiVm.toNumber(arg(args, 0));
            if (!Double.isFinite(value)) {
                Object fallback = args.length > 2 ? arg(args, 2) : UiVm.UNDEFINED;
                return fallback == UiVm.UNDEFINED ? "0" : UiVm.stringify(fallback);
            }
            int digits = 2;
            if (args.length > 1) {
                Object rawDigits = arg(args, 1);
                if (rawDigits != UiVm.UNDEFINED) digits = Math.max(0, Math.min(20, (int) UiVm.toNumber(rawDigits)));
            }
            return toFixed(value, digits);
        }

        private static String toFixed(double value, int digits) {
            if (Double.isNaN(value)) return "NaN";
            if (Double.isInfinite(value)) return value > 0 ? "Infinity" : "-Infinity";
            java.math.RoundingMode mode = value >= 0 ? java.math.RoundingMode.HALF_UP : java.math.RoundingMode.HALF_DOWN;
            return new java.math.BigDecimal(value).setScale(digits, mode).toPlainString();
        }

        private Object toList(Object value) {
            if (value == null || value == UiVm.UNDEFINED) return new ArrayList<>();
            if (value instanceof List<?> list) return new ArrayList<>(list);
            if (value instanceof Collection<?> collection) return new ArrayList<>(collection);
            if (value instanceof Object[] array) return new ArrayList<>(Arrays.asList(array));
            if (value instanceof String text) {
                ArrayList<Object> out = new ArrayList<>(text.length());
                for (int i = 0; i < text.length(); i++) out.add(String.valueOf(text.charAt(i)));
                return out;
            }
            if (value instanceof Iterable<?> iterable) {
                ArrayList<Object> out = new ArrayList<>();
                for (Object item : iterable) out.add(item);
                return out;
            }
            if (value instanceof Map<?, ?> map) {
                ArrayList<Object> out = new ArrayList<>(map.size());
                for (var entry : map.entrySet()) {
                    out.add(List.of(entry.getKey(), entry.getValue()));
                }
                return out;
            }
            return new ArrayList<>();
        }

        private Object range(Value[] args) {
            double start = args.length > 0 ? UiVm.toNumber(arg(args, 0)) : 0;
            double end = args.length > 1 ? UiVm.toNumber(arg(args, 1)) : start;
            double step = args.length > 2 ? UiVm.toNumber(arg(args, 2)) : 1;
            if (!Double.isFinite(start) || !Double.isFinite(end) || !Double.isFinite(step) || step == 0) {
                return new ArrayList<>();
            }
            int count = 0;
            if (step > 0) {
                for (double v = start; v < end && count < 1_000_000; v += step) count++;
            } else {
                for (double v = start; v > end && count < 1_000_000; v += step) count++;
            }
            ArrayList<Object> out = new ArrayList<>(count);
            double current = start;
            for (int i = 0; i < count; i++, current += step) out.add(current);
            return out;
        }

        private Object regexTest(Value[] args) {
            Object value = arg(args, 0);
            String pattern = text(arg(args, 1));
            String flags = args.length > 2 ? text(arg(args, 2)) : "";
            int flagBits = 0;
            if (flags.indexOf('i') >= 0) flagBits |= Pattern.CASE_INSENSITIVE;
            if (flags.indexOf('m') >= 0) flagBits |= Pattern.MULTILINE;
            if (flags.indexOf('s') >= 0) flagBits |= Pattern.DOTALL;
            if (flags.indexOf('u') >= 0) flagBits |= Pattern.UNICODE_CASE;
            final String regexPattern = pattern;
            final int regexFlags = flagBits;
            Pattern compiled = REGEX_CACHE.computeIfAbsent(regexPattern + "\u0000" + regexFlags,
                    key -> Pattern.compile(regexPattern, regexFlags));
            return compiled.matcher(UiVm.stringify(value)).find();
        }

        private Object colorAlpha(Value[] args) {
            Object hex = arg(args, 0);
            Object rawAlpha = args.length > 1 ? arg(args, 1) : 1.0;
            Object rawFallback = args.length > 2 ? arg(args, 2) : "#00000000";
            String fallback = rawFallback instanceof String s ? s : "#00000000";
            String src = hex instanceof String s && !s.isEmpty() ? s : fallback;
            if (!src.startsWith("#") || src.length() != 9) return src;
            long raw;
            try { raw = Long.parseLong(src.substring(1), 16); }
            catch (NumberFormatException failure) { return src; }
            double alpha = Math.max(0, Math.min(1, UiVm.toNumber(rawAlpha)));
            int current = (int) ((raw >>> 24) & 255);
            int nextA = (int) Math.max(0, Math.min(255, UiVmBuiltins.jsRound(current * alpha)));
            long out = (((long) (nextA & 255)) << 24) | (raw & 0x00ffffffL);
            return "#" + String.format(Locale.ROOT, "%08X", out & 0xffffffffL);
        }

        private Object colorOpacity(Value[] args) {
            Object hex = arg(args, 0);
            Object rawFallback = args.length > 1 ? arg(args, 1) : 1.0;
            String src = hex instanceof String s && !s.isEmpty() ? s : "#FFFFFFFF";
            if (!src.startsWith("#") || src.length() != 9) return rawFallback;
            long raw;
            try { raw = Long.parseLong(src.substring(1), 16); }
            catch (NumberFormatException failure) { return rawFallback; }
            return (double) (((raw >>> 24) & 255) / 255.0);
        }

        private Object substring(Value[] args, String text) {
            int length = text.length();
            int start = args.length > 1 && arg(args, 1) != UiVm.UNDEFINED
                    ? Math.max(0, Math.min(length, (int) UiVm.toNumber(arg(args, 1)))) : 0;
            int end = args.length > 2 && arg(args, 2) != UiVm.UNDEFINED
                    ? Math.max(0, Math.min(length, (int) UiVm.toNumber(arg(args, 2)))) : length;
            if (start > end) { int swap = start; start = end; end = swap; }
            return start == end ? "" : text.substring(start, end);
        }

        private Object charAt(Value[] args, String text) {
            int index = args.length > 1 ? (int) UiVm.toNumber(arg(args, 1)) : 0;
            return index >= 0 && index < text.length() ? String.valueOf(text.charAt(index)) : "";
        }

        private Object pad(Value[] args, String text, boolean start) {
            if (args.length < 2) return text;
            int target = (int) UiVm.toNumber(arg(args, 1));
            if (target <= text.length()) return text;
            String fill = args.length > 2 && arg(args, 2) != UiVm.UNDEFINED ? text(arg(args, 2)) : " ";
            if (fill.isEmpty()) return text;
            int needed = target - text.length();
            StringBuilder padding = new StringBuilder(needed);
            while (padding.length() < needed) padding.append(fill);
            String prefix = padding.substring(0, needed);
            return start ? prefix + text : text + prefix;
        }

        private Object replace(Value[] args, String text) {
            if (args.length < 3) return text;
            String search = text(arg(args, 1));
            String replacement = text(arg(args, 2));
            int index = text.indexOf(search);
            if (index < 0) return text;
            return text.substring(0, index) + replacement + text.substring(index + search.length());
        }

        private Object length(Object value) {
            if (value instanceof String text) return (double) text.length();
            if (value instanceof List<?> list) return (double) list.size();
            if (value instanceof Map<?, ?> map) return (double) map.size();
            if (value instanceof Object[] array) return (double) array.length;
            if (value == null || value == UiVm.UNDEFINED) return UiVm.UNDEFINED;
            return 0.0;
        }

        private Object sliceValue(Value[] args) {
            Object source = arg(args, 0);
            if (source instanceof List<?> list) {
                int length = list.size();
                int start = args.length > 1 && arg(args, 1) != UiVm.UNDEFINED
                        ? clampIndex((int) UiVm.toNumber(arg(args, 1)), length) : 0;
                int end = args.length > 2 && arg(args, 2) != UiVm.UNDEFINED
                        ? clampIndex((int) UiVm.toNumber(arg(args, 2)), length) : length;
                if (end <= start) return new ArrayList<>();
                return new ArrayList<>(list.subList(start, end));
            }
            return slice(args, UiVm.stringify(source));
        }

        private Object slice(Value[] args, String text) {
            int start = args.length > 1 && arg(args, 1) != UiVm.UNDEFINED
                    ? clampIndex((int) UiVm.toNumber(arg(args, 1)), text.length()) : 0;
            int end = args.length > 2 && arg(args, 2) != UiVm.UNDEFINED
                    ? clampIndex((int) UiVm.toNumber(arg(args, 2)), text.length()) : text.length();
            return end <= start ? "" : text.substring(start, end);
        }

        private int clampIndex(int index, int length) {
            if (index < 0) return Math.max(0, length + index);
            return Math.min(index, length);
        }

        private Object includes(Object container, Object item) {
            if (container instanceof String text) return text.contains(UiVm.stringify(item));
            if (container instanceof List<?> list) {
                for (Object entry : list) if (UiVm.strictEquals(entry, item) || doubleEquals(entry, item)) return true;
            }
            return false;
        }

        private Object indexOf(Object container, Object item) {
            if (container instanceof String text) return (double) text.indexOf(UiVm.stringify(item));
            if (container instanceof List<?> list) {
                for (int i = 0; i < list.size(); i++) {
                    Object entry = list.get(i);
                    if (UiVm.strictEquals(entry, item) || doubleEquals(entry, item)) return (double) i;
                }
            }
            return -1.0;
        }

        private Object join(Object container, String separator) {
            if (!(container instanceof List<?> list)) return UiVm.stringify(container);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) out.append(separator);
                Object item = list.get(i);
                if (item != null && item != UiVm.UNDEFINED) out.append(UiVm.stringify(item));
            }
            return out.toString();
        }

        private boolean doubleEquals(Object a, Object b) {
            return a instanceof Number x && b instanceof Number y && x.doubleValue() == y.doubleValue();
        }

        private Object collection(ExprValue expr, String kind) {
            Object source = expr.list.eval(this);
            if (!(source instanceof Iterable<?> iterable)) {
                if (kind.equals("every")) return true;
                if (kind.equals("some")) return false;
                if (kind.equals("find")) return UiVm.UNDEFINED;
                if (kind.equals("findIndex")) return -1.0;
                return kind.equals("filter") || kind.equals("map") || kind.equals("flatMap")
                        ? new ArrayList<>() : UiVm.UNDEFINED;
            }
            List<Object> result = kind.equals("map") || kind.equals("filter") || kind.equals("flatMap")
                    ? new ArrayList<>() : null;
            Object savedItem = slotValue(expr.item), savedIndex = slotValue(expr.index);
            int savedEpoch = localEpoch;
            int index = 0;
            try {
                for (Object element : iterable) {
                    setLocal(expr.item, element);
                    setLocal(expr.index, (double) index);
                    localEpoch = nextLocalEpoch();
                    Object value = expr.body.eval(this);
                    switch (kind) {
                        case "map" -> result.add(value == UiVm.UNDEFINED ? null : value);
                        case "flatMap" -> {
                            if (value instanceof Iterable<?> nested) for (Object item : nested) result.add(item);
                            else if (value != UiVm.UNDEFINED) result.add(value);
                        }
                        case "filter" -> { if (UiVm.truthy(value)) result.add(element); }
                        case "find" -> { if (UiVm.truthy(value)) return element; }
                        case "findIndex" -> { if (UiVm.truthy(value)) return (double) index; }
                        case "some" -> { if (UiVm.truthy(value)) return true; }
                        case "every" -> { if (!UiVm.truthy(value)) return false; }
                        default -> { }
                    }
                    index++;
                }
            } finally {
                localEpoch = savedEpoch;
                restoreLocal(expr.item, savedItem);
                restoreLocal(expr.index, savedIndex);
            }
            return switch (kind) {
                case "map", "filter", "flatMap" -> result;
                case "find" -> UiVm.UNDEFINED;
                case "findIndex" -> -1.0;
                case "some" -> false;
                case "every" -> true;
                default -> UiVm.UNDEFINED;
            };
        }

        private Object reduce(ExprValue expr) {
            Object source = expr.list.eval(this);
            if (!(source instanceof Iterable<?> iterable)) {
                return expr.initial != null ? expr.initial.eval(this) : UiVm.UNDEFINED;
            }
            Object savedItem = slotValue(expr.item), savedIndex = slotValue(expr.index), savedAcc = slotValue(expr.acc);
            int savedEpoch = localEpoch;
            try {
                Object accumulator;
                int index = 0;
                if (expr.initial != null) {
                    accumulator = expr.initial.eval(this);
                } else {
                    var iterator = iterable.iterator();
                    if (!iterator.hasNext()) throw new UiVm.Error("Reduce of empty array with no initial value");
                    accumulator = iterator.next();
                    index = 1;
                    while (iterator.hasNext()) {
                        Object element = iterator.next();
                        setLocal(expr.item, element);
                        setLocal(expr.index, (double) index);
                        setLocal(expr.acc, accumulator);
                        localEpoch = nextLocalEpoch();
                        accumulator = expr.body.eval(this);
                        index++;
                    }
                    return accumulator;
                }
                for (Object element : iterable) {
                    setLocal(expr.item, element);
                    setLocal(expr.index, (double) index);
                    setLocal(expr.acc, accumulator);
                    localEpoch = nextLocalEpoch();
                    accumulator = expr.body.eval(this);
                    index++;
                }
                return accumulator;
            } finally {
                localEpoch = savedEpoch;
                restoreLocal(expr.item, savedItem);
                restoreLocal(expr.index, savedIndex);
                restoreLocal(expr.acc, savedAcc);
            }
        }

        private Object slotValue(int slot) {
            return slot >= 0 && slot < locals.length ? locals[slot] : UiVm.UNDEFINED;
        }

        private void setLocal(int slot, Object value) {
            if (slot >= 0 && slot < locals.length) locals[slot] = value;
        }

        private void restoreLocal(int slot, Object value) {
            if (slot >= 0 && slot < locals.length) locals[slot] = value;
        }

        private String toStringRadix(double value, int radix) {
            if (radix < 2 || radix > 36) throw new UiVm.Error("Invalid radix");
            if (value == Math.rint(value) && Math.abs(value) < 1e15) return Long.toString((long) value, radix);
            return Double.toString(value);
        }

        private double parseInt(Object value, int radix) {
            String text = UiVm.stringify(value).trim();
            boolean negative = text.startsWith("-");
            if (negative || text.startsWith("+")) text = text.substring(1);
            if (radix == 0) radix = 10;
            if (radix == 16 && text.startsWith("0x")) text = text.substring(2);
            int result = 0, digits = 0;
            for (int i = 0; i < text.length(); i++) {
                int digit = Character.digit(text.charAt(i), radix);
                if (digit < 0) break;
                result = result * radix + digit;
                digits++;
            }
            if (digits == 0) return Double.NaN;
            return negative ? -result : result;
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> stringMap(Object value) {
            if (value instanceof Map<?, ?> map) return (Map<String, Object>) map;
            if (value == null || value == UiVm.UNDEFINED) return Map.of();
            throw new UiVm.Error("Expected color record, got " + UiVm.typeName(value));
        }
    }

    private static final Eval STATIC_EVAL = new Eval(new Object[0], NO_CHANGES, NO_LOCALS, 0);

    // ------------------------------------------------------------------
    // Field maps with per-entry retained state
    // ------------------------------------------------------------------

    private static final class FieldMap {
        static final FieldMap EMPTY = new FieldMap(new String[0], new Value[0], new boolean[0],
                new Object[0], 0, null);

        final String[] keys;
        final Value[] values;
        final boolean[] dynamic;
        final Object[] constants;
        final int dynamicCount;
        final Value whole;
        final boolean preserveUndefined;
        Map<String, Object> staticMap;

        FieldMap(String[] keys, Value[] values, boolean[] dynamic, Object[] constants,
                 int dynamicCount, Value whole) {
            this(keys, values, dynamic, constants, dynamicCount, whole, false);
        }

        FieldMap(String[] keys, Value[] values, boolean[] dynamic, Object[] constants,
                 int dynamicCount, Value whole, boolean preserveUndefined) {
            this.keys = keys; this.values = values; this.dynamic = dynamic; this.constants = constants;
            this.dynamicCount = dynamicCount; this.whole = whole; this.preserveUndefined = preserveUndefined;
        }

        static FieldMap constantMap(Map<?, ?> map) {
            int size = map.size();
            String[] keys = new String[size];
            Value[] values = new Value[size];
            Object[] constants = new Object[size];
            int index = 0;
            for (var entry : map.entrySet()) {
                keys[index] = String.valueOf(entry.getKey());
                values[index] = new ConstValue(entry.getValue());
                constants[index] = entry.getValue();
                index++;
            }
            return new FieldMap(keys, values, new boolean[size], constants, 0, null);
        }

        boolean isStatic() { return whole == null && dynamicCount == 0; }

        Map<String, Object> staticMap() {
            if (staticMap != null) return staticMap;
            LinkedHashMap<String, Object> map = new LinkedHashMap<>(keys.length * 2);
            for (int i = 0; i < keys.length; i++) map.put(keys[i], constants[i]);
            staticMap = Collections.unmodifiableMap(map);
            return staticMap;
        }
    }

    private static final class FieldState {
        final FieldMap spec;
        final Object[] current;
        Map<String, Object> map;
        boolean first = true;

        FieldState(FieldMap spec) {
            this.spec = spec;
            if (spec.whole != null) {
                current = new Object[1];
                Arrays.fill(current, UiVm.UNDEFINED);
            } else if (spec.dynamicCount > 0) {
                current = new Object[spec.keys.length];
                Arrays.fill(current, UiVm.UNDEFINED);
            } else {
                current = null;
                map = spec.staticMap();
            }
        }

        boolean refresh(Eval env, boolean firstPass, boolean forceLocals) {
            if (spec.whole == null && spec.dynamicCount == 0) return false;
            boolean changed = false;
            if (spec.whole != null) {
                Value whole = spec.whole;
                if (firstPass || (forceLocals && env.localDepsChanged(whole)) || env.anyChanged(whole.deps())) {
                    Object value = whole.eval(env);
                    if (firstPass || !sameValue(current[0], value)) {
                        current[0] = value;
                        changed = true;
                    }
                }
                if (changed || first) map = toMap(current[0]);
            } else {
                for (int i = 0; i < spec.keys.length; i++) {
                    if (!spec.dynamic[i]) continue;
                    Value value = spec.values[i];
                    if (firstPass || (forceLocals && env.localDepsChanged(value)) || env.anyChanged(value.deps())) {
                        Object next = value.eval(env);
                        if (firstPass || !sameValue(current[i], next)) {
                            current[i] = next;
                            changed = true;
                        }
                    }
                }
                if (changed || first) {
                    LinkedHashMap<String, Object> next = new LinkedHashMap<>(spec.keys.length * 2);
                    for (int i = 0; i < spec.keys.length; i++) {
                        Object value = spec.dynamic[i] ? current[i] : spec.constants[i];
                        if (value != UiVm.UNDEFINED) next.put(spec.keys[i], value);
                        else if (spec.preserveUndefined) next.put(spec.keys[i], null);
                    }
                    map = next;
                }
            }
            first = false;
            return changed;
        }

        Map<String, Object> map() { return map; }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> toMap(Object value) {
        if (value == null || value == UiVm.UNDEFINED) return Collections.emptyMap();
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) return Collections.emptyMap();
            return (Map<String, Object>) map;
        }
        throw new IllegalArgumentException("Compiled UI field must be an object");
    }

    // ------------------------------------------------------------------
    // Templates
    // ------------------------------------------------------------------

    private abstract static class Template {
        abstract TmplInst instantiate();
    }

    private static final class NodeTemplate extends Template {
        final UiNodeType type;
        final String typeName;
        final Value classValue;
        final Value keyValue;
        final FieldMap style, props, events, meta;
        final Template[] children;
        volatile UiNodeSpec staticSpec;

        NodeTemplate(Parser parser, JsonObject object) {
            this.typeName = object.get("type").getAsString();
            UiNodeType parsedType;
            try {
                parsedType = UiNodeType.valueOf(typeName.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException("Unknown compiled UI node type: " + typeName, failure);
            }
            this.type = parsedType;
            this.classValue = object.has("class") ? parser.value(object.get("class")) : new ConstValue("");
            this.keyValue = object.has("key") ? parser.value(object.get("key")) : new ConstValue("");
            this.style = object.has("style") ? parser.fieldMap(object.get("style")) : FieldMap.EMPTY;
            this.props = object.has("props") ? parser.fieldMap(object.get("props"), true) : FieldMap.EMPTY;
            this.events = object.has("events") ? parser.fieldMap(object.get("events")) : FieldMap.EMPTY;
            this.meta = object.has("meta") ? parser.fieldMap(object.get("meta")) : FieldMap.EMPTY;
            this.children = object.has("children") ? parser.templates(object.get("children")) : new Template[0];
        }

        boolean isStaticTemplate() {
            if (!(keyValue instanceof ConstValue) || !(classValue instanceof ConstValue)) return false;
            if (!style.isStatic() || !props.isStatic() || !events.isStatic() || !meta.isStatic()) return false;
            for (Template child : children) {
                if (!(child instanceof NodeTemplate node) || !node.isStaticTemplate()) return false;
            }
            return true;
        }

        UiNodeSpec staticSpec() {
            if (staticSpec != null) return staticSpec;
            if (!isStaticTemplate()) return null;
            String key = ((ConstValue) keyValue).constant instanceof String s ? s : "";
            String styleClass = ((ConstValue) classValue).constant instanceof String s ? s : "";
            List<UiNodeSpec> childSpecs = new ArrayList<>(children.length);
            for (Template child : children) childSpecs.add(((NodeTemplate) child).staticSpec());
            staticSpec = buildSpec(type, key, styleClass, style.staticMap(), props.staticMap(), events.staticMap(),
                    meta.staticMap(), childSpecs);
            return staticSpec;
        }

        @Override TmplInst instantiate() {
            UiNodeSpec cached = staticSpec();
            if (cached != null) return new StaticInst(cached);
            return new NodeInst(this);
        }
    }

    private static final class IfTemplate extends Template {
        final Value test;
        final Template[] thenTemplates, elseTemplates;
        IfTemplate(Parser parser, JsonObject object) {
            this.test = parser.value(object.get("test"));
            this.thenTemplates = parser.templates(object.get("then"));
            this.elseTemplates = parser.templates(object.get("else"));
        }
        @Override TmplInst instantiate() { return new IfInst(this); }
    }

    private static final class EachTemplate extends Template {
        final Value list;
        final int item, index;
        final Template[] body;
        EachTemplate(Parser parser, JsonObject object) {
            this.list = parser.value(object.get("list"));
            this.item = object.has("item") ? object.get("item").getAsInt() : -1;
            this.index = object.has("index") ? object.get("index").getAsInt() : -1;
            this.body = parser.templates(object.get("body"));
        }
        @Override TmplInst instantiate() { return new EachInst(this); }
    }

    private static final class GroupTemplate extends Template {
        final Template[] body;
        GroupTemplate(Parser parser, JsonObject object) {
            this.body = parser.templates(object.get("body"));
        }
        @Override TmplInst instantiate() { return new GroupInst(body); }
    }

    private static final class ValueTemplate extends Template {
        final Value value;
        ValueTemplate(Value value) { this.value = value; }
        @Override TmplInst instantiate() { return new ValueInst(value); }
    }

    // ------------------------------------------------------------------
    // Retained template instances
    // ------------------------------------------------------------------

    private abstract static class TmplInst {
        List<UiNodeSpec> output = NO_SPECS;
        boolean outputChanged;
        abstract void refresh(Eval env, boolean force);
    }

    private static final class StaticInst extends TmplInst {
        private final List<UiNodeSpec> cached;
        StaticInst(UiNodeSpec spec) { this.cached = List.of(spec); this.output = cached; }
        @Override void refresh(Eval env, boolean force) { outputChanged = false; }
    }

    private static final class NodeInst extends TmplInst {
        final NodeTemplate template;
        final FieldState style, props, events, meta;
        final TmplInst[] children;
        final boolean dynamicKey;
        final boolean dynamicClass;
        String key;
        String styleClass;
        List<UiNodeSpec> childSpecs = NO_SPECS;
        boolean first = true;
        UiProps builtProps = UiProps.EMPTY;
        UiInlineStyle builtStyle = UiInlineStyle.EMPTY;
        Map<String, String> builtEvents = Map.of();
        Map<String, Object> builtMeta = Map.of();

        NodeInst(NodeTemplate template) {
            this.template = template;
            this.style = new FieldState(template.style);
            this.props = new FieldState(template.props);
            this.events = new FieldState(template.events);
            this.meta = new FieldState(template.meta);
            this.children = new TmplInst[template.children.length];
            for (int i = 0; i < children.length; i++) children[i] = template.children[i].instantiate();
            if (template.keyValue instanceof ConstValue constant) {
                this.key = constant.constant instanceof String s ? s : "";
                this.dynamicKey = false;
            } else {
                this.key = "";
                this.dynamicKey = true;
            }
            if (template.classValue instanceof ConstValue constant) {
                this.styleClass = constant.constant instanceof String s ? s : "";
                this.dynamicClass = false;
            } else {
                this.styleClass = "";
                this.dynamicClass = true;
            }
        }

        private void buildParts() {
            Map<String, Object> styleMap = style.map();
            Map<String, Object> propsMap = props.map();
            Map<String, Object> metaMap = meta.map();
            builtProps = propsMap == null || propsMap.isEmpty() ? UiProps.EMPTY
                    : UiProps.fromDetachedSnapshot(Collections.unmodifiableMap(propsMap));
            builtStyle = styleMap == null || styleMap.isEmpty() ? UiInlineStyle.EMPTY : new UiInlineStyle(styleMap);
            builtEvents = eventMap(events.map());
            builtMeta = metaMap == null || metaMap.isEmpty() ? Map.of()
                    : UiScriptScalarDeclaration.prepareAuthoredSlot(metaMap, propsMap);
        }

        @Override void refresh(Eval env, boolean force) {
            boolean firstPass = first;
            boolean changed = false;
            if (dynamicKey && (firstPass || (force && env.localDepsChanged(template.keyValue))
                    || env.anyChanged(template.keyValue.deps()))) {
                Object next = template.keyValue.eval(env);
                String text = next instanceof String s ? s : "";
                if (firstPass || !text.equals(key)) {
                    key = text;
                    changed = true;
                }
            }
            if (dynamicClass && (firstPass || (force && env.localDepsChanged(template.classValue))
                    || env.anyChanged(template.classValue.deps()))) {
                Object next = template.classValue.eval(env);
                String text = next instanceof String s ? s : "";
                if (firstPass || !text.equals(styleClass)) {
                    styleClass = text;
                    changed = true;
                }
            }
            if (style.refresh(env, firstPass, force)) changed = true;
            if (props.refresh(env, firstPass, force)) changed = true;
            if (events.refresh(env, firstPass, force)) changed = true;
            if (meta.refresh(env, firstPass, force)) changed = true;

            boolean childrenChanged = false;
            for (TmplInst child : children) {
                child.refresh(env, force);
                if (child.outputChanged) childrenChanged = true;
            }
            if (childrenChanged || firstPass) {
                int size = 0;
                for (TmplInst child : children) size += child.output.size();
                if (size == 0) childSpecs = NO_SPECS;
                else {
                    ArrayList<UiNodeSpec> out = new ArrayList<>(size);
                    for (TmplInst child : children) out.addAll(child.output);
                    childSpecs = out;
                }
            }
            if (firstPass || changed || childrenChanged) {
                if (firstPass || changed) buildParts();
                output = List.of(UiNodeSpec.fromDetachedSnapshot(key, template.type, builtProps, UiStyle.DEFAULT,
                        styleClass, builtStyle, builtEvents, builtMeta, childSpecs));
                outputChanged = true;
            } else {
                outputChanged = false;
            }
            first = false;
        }
    }

    private static final class IfInst extends TmplInst {
        final IfTemplate template;
        GroupInst chosen;
        boolean lastTruthy;
        boolean first = true;

        IfInst(IfTemplate template) { this.template = template; }

        @Override void refresh(Eval env, boolean force) {
            boolean firstPass = first;
            boolean evaluateTest = firstPass || (force && env.localDepsChanged(template.test))
                    || env.anyChanged(template.test.deps());
            boolean truthy = lastTruthy;
            if (evaluateTest) truthy = UiVm.truthy(template.test.eval(env));
            boolean switched = firstPass || truthy != lastTruthy;
            if (switched) {
                lastTruthy = truthy;
                chosen = new GroupInst(truthy ? template.thenTemplates : template.elseTemplates);
                chosen.refresh(env, force);
                output = chosen.output;
                outputChanged = true;
            } else {
                chosen.refresh(env, force);
                if (chosen.outputChanged) {
                    output = chosen.output;
                    outputChanged = true;
                } else {
                    outputChanged = false;
                }
            }
            first = false;
        }
    }

    private static String[] changedKeys(Object oldValue, Object newValue) {
        if (!(oldValue instanceof Map<?, ?> oldMap) || !(newValue instanceof Map<?, ?> newMap)) {
            return Eval.WHOLE_CHANGE;
        }
        ArrayList<String> keys = null;
        for (Map.Entry<?, ?> entry : oldMap.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (!newMap.containsKey(key)) {
                if (keys == null) keys = new ArrayList<>(4);
                keys.add(key);
            } else {
                Object next = newMap.get(key);
                Object current = entry.getValue();
                if (!sameValue(current, next)) {
                    if (keys == null) keys = new ArrayList<>(4);
                    keys.add(key);
                }
            }
        }
        for (Map.Entry<?, ?> entry : newMap.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (!oldMap.containsKey(key)) {
                if (keys == null) keys = new ArrayList<>(4);
                keys.add(key);
            }
        }
        return keys == null ? Eval.WHOLE_CHANGE : keys.toArray(String[]::new);
    }

    private static final class EachInst extends TmplInst {
        final EachTemplate template;
        final boolean hasLocals;
        List<Object> elements = List.of();
        GroupInst[] groups = new GroupInst[0];
        boolean first = true;

        EachInst(EachTemplate template) {
            this.template = template;
            this.hasLocals = template.item >= 0 || template.index >= 0;
        }

        @Override void refresh(Eval env, boolean force) {
            boolean firstPass = first;
            boolean evalList = firstPass || (force && env.localDepsChanged(template.list))
                    || env.anyChanged(template.list.deps());
            boolean outputsChanged = firstPass;
            Object savedItem = valueAt(env.locals, template.item);
            Object savedIndex = valueAt(env.locals, template.index);
            int savedEpoch = env.localEpoch;
            try {
                String[][] itemChanges = null;
                if (evalList) {
                    List<Object> nextElements = materialize(template.list.eval(env));
                    int oldSize = elements.size();
                    if (firstPass || nextElements.size() != oldSize) {
                        GroupInst[] nextGroups = new GroupInst[nextElements.size()];
                        for (int i = 0; i < nextGroups.length; i++) {
                            nextGroups[i] = i < groups.length ? groups[i] : new GroupInst(template.body);
                        }
                        groups = nextGroups;
                        itemChanges = new String[nextElements.size()][];
                        for (int i = 0; i < nextElements.size(); i++) {
                            if (firstPass || i >= oldSize) itemChanges[i] = Eval.WHOLE_CHANGE;
                            else if (!sameValue(elements.get(i), nextElements.get(i))) {
                                itemChanges[i] = changedKeys(elements.get(i), nextElements.get(i));
                            }
                        }
                        outputsChanged = true;
                    } else {
                        itemChanges = new String[nextElements.size()][];
                        for (int i = 0; i < nextElements.size(); i++) {
                            if (!sameValue(elements.get(i), nextElements.get(i))) {
                                itemChanges[i] = changedKeys(elements.get(i), nextElements.get(i));
                            }
                        }
                    }
                    elements = nextElements;
                }
                for (int i = 0; i < groups.length; i++) {
                    setLocal(env.locals, template.item, elements.get(i));
                    setLocal(env.locals, template.index, (double) i);
                    env.markLocalUnchanged(template.item);
                    env.markLocalUnchanged(template.index);
                    String[] change = itemChanges == null ? null : itemChanges[i];
                    if (change != null) env.markLocalChanged(template.item, change);
                    env.localEpoch = env.nextLocalEpoch();
                    boolean forceGroup = firstPass || force || change != null;
                    groups[i].refresh(env, forceGroup);
                    if (groups[i].outputChanged) outputsChanged = true;
                }
            } finally {
                env.localEpoch = savedEpoch;
                restoreLocal(env.locals, template.item, savedItem);
                restoreLocal(env.locals, template.index, savedIndex);
            }
            if (outputsChanged) {
                int size = 0;
                for (GroupInst group : groups) size += group.output.size();
                if (size == 0) output = NO_SPECS;
                else {
                    ArrayList<UiNodeSpec> out = new ArrayList<>(size);
                    for (GroupInst group : groups) out.addAll(group.output);
                    output = out;
                }
                outputChanged = true;
            } else {
                outputChanged = false;
            }
            first = false;
        }
    }

    private static final class GroupInst extends TmplInst {
        final TmplInst[] children;
        boolean first = true;

        GroupInst(Template[] templates) {
            children = new TmplInst[templates.length];
            for (int i = 0; i < templates.length; i++) children[i] = templates[i].instantiate();
        }

        @Override void refresh(Eval env, boolean force) {
            boolean firstPass = first;
            boolean changed = firstPass;
            for (TmplInst child : children) {
                child.refresh(env, force);
                if (child.outputChanged) changed = true;
            }
            if (changed) {
                if (children.length == 1 && !(children[0] instanceof GroupInst)) {
                    output = children[0].output;
                } else {
                    int size = 0;
                    for (TmplInst child : children) size += child.output.size();
                    if (size == 0) output = NO_SPECS;
                    else {
                        ArrayList<UiNodeSpec> out = new ArrayList<>(size);
                        for (TmplInst child : children) out.addAll(child.output);
                        output = out;
                    }
                }
                outputChanged = true;
            } else {
                outputChanged = false;
            }
            first = false;
        }
    }

    private static final class ValueInst extends TmplInst {
        final Value value;
        final UiCompiledNodeConverter converter = new UiCompiledNodeConverter();
        Object current = UiVm.UNDEFINED;
        boolean first = true;

        ValueInst(Value value) { this.value = value; }

        @Override void refresh(Eval env, boolean force) {
            if (!first && !(force && env.localDepsChanged(value)) && !env.anyChanged(value.deps())) {
                outputChanged = false;
                return;
            }
            Object next = value.eval(env);
            if (!first && sameValue(current, next)) {
                outputChanged = false;
                return;
            }
            current = next;
            first = false;
            if (next == null || next == UiVm.UNDEFINED || next instanceof Boolean) {
                output = NO_SPECS;
            } else if (next instanceof String || next instanceof Number) {
                String text = String.valueOf(next);
                Map<String, Object> props = new LinkedHashMap<>(2);
                props.put("text", text);
                output = List.of(UiNodeSpec.fromDetachedSnapshot("", UiNodeType.TEXT,
                        UiProps.fromDetachedSnapshot(Collections.unmodifiableMap(props)), UiStyle.DEFAULT, "",
                        UiInlineStyle.EMPTY, Map.of(), Map.of(), List.of()));
            } else {
                output = List.of(converter.convert(next));
            }
            outputChanged = true;
        }
    }

    private static List<Object> materialize(Object value) {
        if (value == null || value == UiVm.UNDEFINED) return List.of();
        if (value instanceof List<?> list) return new ArrayList<>(list);
        if (value instanceof Collection<?> collection) return new ArrayList<>(collection);
        if (value instanceof Object[] array) return Arrays.asList(array);
        if (value instanceof Map<?, ?> map) return new ArrayList<>(map.keySet());
        if (value instanceof String text) {
            ArrayList<Object> out = new ArrayList<>(text.length());
            for (int i = 0; i < text.length(); i++) out.add(String.valueOf(text.charAt(i)));
            return out;
        }
        if (value instanceof Number number) {
            int count = number.intValue();
            if (count <= 0) return List.of();
            ArrayList<Object> out = new ArrayList<>(count);
            for (int i = 0; i < count; i++) out.add((double) i);
            return out;
        }
        return List.of();
    }

    private static boolean sameElements(List<Object> previous, List<Object> next) {
        int size = previous.size();
        if (size != next.size()) return false;
        for (int i = 0; i < size; i++) {
            if (!sameValue(previous.get(i), next.get(i))) return false;
        }
        return true;
    }

    private static Object valueAt(Object[] locals, int slot) {
        return slot >= 0 && slot < locals.length ? locals[slot] : UiVm.UNDEFINED;
    }

    private static void setLocal(Object[] locals, int slot, Object value) {
        if (slot >= 0 && slot < locals.length) locals[slot] = value;
    }

    private static void restoreLocal(Object[] locals, int slot, Object value) {
        if (slot >= 0 && slot < locals.length) locals[slot] = value;
    }

    // ------------------------------------------------------------------
    // Spec construction
    // ------------------------------------------------------------------

    private static UiNodeSpec buildSpec(UiNodeType type, String key, String styleClass, Map<String, Object> style,
                                        Map<String, Object> props, Map<String, Object> events,
                                        Map<String, Object> meta, List<UiNodeSpec> children) {
        Map<String, Object> safeStyle = style == null ? Map.of() : style;
        Map<String, Object> safeProps = props == null ? Map.of() : props;
        Map<String, Object> safeMeta = meta == null ? Map.of() : meta;
        UiProps nodeProps = safeProps.isEmpty() ? UiProps.EMPTY
                : UiProps.fromDetachedSnapshot(Collections.unmodifiableMap(safeProps));
        Map<String, Object> preparedMeta = safeMeta.isEmpty() ? Map.of()
                : UiScriptScalarDeclaration.prepareAuthoredSlot(safeMeta, safeProps);
        UiInlineStyle inline = safeStyle.isEmpty() ? UiInlineStyle.EMPTY : new UiInlineStyle(safeStyle);
        Map<String, String> eventMap = eventMap(events);
        return UiNodeSpec.fromDetachedSnapshot(key == null ? "" : key, type,
                nodeProps, UiStyle.DEFAULT, styleClass == null ? "" : styleClass, inline, eventMap, preparedMeta, children);
    }

    private static Map<String, String> eventMap(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        LinkedHashMap<String, String> out = new LinkedHashMap<>(raw.size());
        for (var entry : raw.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof String action) out.put(entry.getKey(), action);
            else if (UiRuntimeValidation.enabled() && value != null && value != UiVm.UNDEFINED)
                throw new IllegalArgumentException("Compiled UI event must be a string action");
        }
        return out.isEmpty() ? Map.of() : Collections.unmodifiableMap(out);
    }
}
