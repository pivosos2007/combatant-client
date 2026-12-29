/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JavaScript value semantics, property/method dispatch and native builtin host shared by
 * compiled UI programs. Production execution lowers {@link UiProgram} IR to generated JVM
 * classes via {@link UiJvmProgramCompiler}; {@link UiCompiledRuntime} uses this class only for
 * value helpers, builtins and dependency tracking. The class retains the compact stack-machine
 * implementation as an internal reference oracle, but {@link CompiledUiScriptEngine} never
 * invokes it on a render or update path.
 */
final class UiVm {
    static final int PUSH_NULL = 0, PUSH_UNDEFINED = 1, PUSH_TRUE = 2, PUSH_FALSE = 3,
            PUSH_NUM = 4, PUSH_STR = 5, LOAD_LOCAL = 6, STORE_LOCAL = 7, POP = 8, DUP = 9, SWAP = 10,
            NEW_OBJECT = 11, NEW_ARRAY = 12, OBJECT_SET = 13, OBJECT_SET_INDEX = 14,
            OBJECT_EXTEND = 15, ARRAY_PUSH = 16, ARRAY_EXTEND = 17, GET_PROP = 18, GET_INDEX = 19,
            SET_PROP = 20, SET_INDEX = 21, UNARY = 22, BINARY = 23, JUMP = 24, JUMP_IF_FALSE = 25,
            JUMP_IF_TRUE = 26, JUMP_IF_NULLISH = 27, JUMP_IF_NON_NULLISH = 28, JUMP_IF_UNDEFINED = 29,
            CALL = 30, CALL_METHOD = 31, RETURN = 32, MAKE_CLOSURE = 33, IMPORT = 34, EXPORT = 35,
            EXPORT_DEFAULT = 36, REST_OBJECT = 37, REST_ARRAY = 38, THROW = 39, GET_GLOBAL = 40,
            DELETE_PROP = 41, REST_ARGS = 42, CALL_SPREAD = 43, CALL_METHOD_SPREAD = 44,
            TRY_BEGIN = 45, TRY_END = 46;

    static final int UNARY_NOT = 0, UNARY_NEGATE = 1, UNARY_PLUS = 2, UNARY_BITNOT = 3, UNARY_TYPEOF = 4;
    static final int BIN_ADD = 0, BIN_SUB = 1, BIN_MUL = 2, BIN_DIV = 3, BIN_MOD = 4,
            BIN_LT = 5, BIN_LTE = 6, BIN_GT = 7, BIN_GTE = 8, BIN_LOOSE_EQ = 9, BIN_LOOSE_NE = 10,
            BIN_STRICT_EQ = 11, BIN_STRICT_NE = 12, BIN_BIT_AND = 13, BIN_BIT_OR = 14, BIN_BIT_XOR = 15,
            BIN_SHL = 16, BIN_SHR = 17, BIN_USHR = 18;

    // Stack/local tags.
    private static final int T_UNDEFINED = 0, T_NULL = 1, T_FALSE = 2, T_TRUE = 3, T_NUM = 4, T_REF = 5;
    static final Object UNDEFINED = new Object() {
        @Override public String toString() { return "undefined"; }
    };
    private static final int MAX_CALL_DEPTH = 512;

    static final class Error extends RuntimeException {
        final Object value;
        Error(String message) { this(message, null, null); }
        Error(String message, Throwable cause) { this(message, cause, null); }
        Error(String message, Throwable cause, Object value) { super(message, cause); this.value = value; }
    }

    interface Callable {
        Object call(UiVm vm, Object thisArg, Object[] args);
    }

    interface Tracker {
        void record(String kind, List<String> path);
    }

    /** Compiled ES class value. Methods are wrapped so hidden ($this, $super) parameters are filled. */
    static final class JsClass {
        final String name;
        final JsClass parent;
        final Object constructor;
        final Map<String, Object> methods = new LinkedHashMap<>();
        final Map<String, Object> statics = new LinkedHashMap<>();

        JsClass(String name, JsClass parent, Object constructor) {
            this.name = name;
            this.parent = parent;
            this.constructor = constructor;
        }

        JsMethod findMethod(String key) {
            for (JsClass current = this; current != null; current = current.parent) {
                Object method = current.methods.get(key);
                if (method != null) return (JsMethod) method;
            }
            return null;
        }

        Object findStatic(String key) {
            for (JsClass current = this; current != null; current = current.parent) {
                if (current.statics.containsKey(key)) return current.statics.get(key);
            }
            return null;
        }
    }

    static final class JsInstance {
        final JsClass cls;
        final Map<String, Object> fields = new LinkedHashMap<>();

        JsInstance(JsClass cls) { this.cls = cls; }
    }

    static final class JsMethod implements Callable {
        final JsClass owner;
        final Object function;

        JsMethod(JsClass owner, Object function) {
            this.owner = owner;
            this.function = function;
        }

        @Override public Object call(UiVm vm, Object thisArg, Object[] args) {
            Object[] full = new Object[2 + (args == null ? 0 : args.length)];
            full[0] = thisArg;
            full[1] = owner.parent;
            if (args != null) System.arraycopy(args, 0, full, 2, args.length);
            return vm.call(function, UNDEFINED, full);
        }
    }

    static final class BoundMethod implements Callable {
        final Object receiver;
        final Object function;

        BoundMethod(Object receiver, Object function) {
            this.receiver = receiver;
            this.function = function;
        }

        @Override public Object call(UiVm vm, Object ignored, Object[] args) {
            return vm.call(function, receiver, args);
        }
    }

    static final class JsRegExp {
        final String source;
        final String flags;
        final boolean global, ignoreCase, multiline, dotAll;
        final java.util.regex.Pattern pattern;

        JsRegExp(String source, String flags) {
            this.source = source == null ? "" : source;
            this.flags = flags == null ? "" : flags;
            boolean global = false, ignoreCase = false, multiline = false, dotAll = false;
            int javaFlags = 0;
            for (int i = 0; i < this.flags.length(); i++) {
                switch (this.flags.charAt(i)) {
                    case 'g' -> global = true;
                    case 'i' -> { ignoreCase = true; javaFlags |= java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE; }
                    case 'm' -> { multiline = true; javaFlags |= java.util.regex.Pattern.MULTILINE; }
                    case 's' -> { dotAll = true; javaFlags |= java.util.regex.Pattern.DOTALL; }
                    case 'u', 'y', 'd', 'v' -> { }
                    default -> throw new Error("Invalid regular expression flag: " + this.flags.charAt(i));
                }
            }
            this.global = global;
            this.ignoreCase = ignoreCase;
            this.multiline = multiline;
            this.dotAll = dotAll;
            try {
                this.pattern = java.util.regex.Pattern.compile(this.source, javaFlags);
            } catch (java.util.regex.PatternSyntaxException failure) {
                throw new Error("Invalid regular expression: " + failure.getMessage(), failure);
            }
        }

        String literal() { return "/" + source + "/" + flags; }
    }

    static final class JsSet implements Iterable<Object> {
        final java.util.LinkedHashSet<Object> values = new java.util.LinkedHashSet<>();

        JsSet(Object iterable) {
            if (iterable != null && iterable != UNDEFINED) {
                if (iterable instanceof Iterable<?> source) {
                    for (Object item : source) values.add(normalizeValue(item));
                } else if (iterable instanceof Object[] array) {
                    for (Object item : array) values.add(normalizeValue(item));
                }
            }
        }

        private static Object normalizeValue(Object value) { return value == UNDEFINED ? null : value; }
        int size() { return values.size(); }
        @Override public java.util.Iterator<Object> iterator() { return values.iterator(); }
        List<Object> asList() { return new ArrayList<>(values); }
    }

    static final class JsMap implements Iterable<Object> {
        final java.util.LinkedHashMap<Object, Object> values = new java.util.LinkedHashMap<>();

        JsMap(Object iterable) {
            if (iterable instanceof Iterable<?> source) {
                for (Object item : source) {
                    if (item instanceof List<?> pair && pair.size() >= 2) put(pair.get(0), pair.get(1));
                    else if (item instanceof Object[] pair && pair.length >= 2) put(pair[0], pair[1]);
                }
            }
        }

        Object key(Object value) { return value == UNDEFINED ? null : value; }
        Object get(Object key) { Object found = values.get(key(key)); return found == null && !values.containsKey(key(key)) ? UNDEFINED : found; }
        Object put(Object key, Object value) { values.put(key(key), value == UNDEFINED ? null : value); return this; }
        boolean has(Object key) { return values.containsKey(key(key)); }
        boolean delete(Object key) { return values.remove(key(key)) != null || values.containsKey(key(key)); }
        int size() { return values.size(); }
        @Override public java.util.Iterator<Object> iterator() {
            List<Object> entries = new ArrayList<>(values.size());
            for (var entry : values.entrySet()) {
                List<Object> pair = new ArrayList<>(2);
                pair.add(entry.getKey() == null ? UNDEFINED : entry.getKey());
                pair.add(entry.getValue() == null ? UNDEFINED : entry.getValue());
                entries.add(pair);
            }
            return entries.iterator();
        }
        List<Object> asEntries() {
            List<Object> out = new ArrayList<>(values.size());
            for (Object entry : this) out.add(entry);
            return out;
        }
    }

    static final class JsWeakMap {
        final java.util.IdentityHashMap<Object, Object> values = new java.util.IdentityHashMap<>();
        Object get(Object key) { return values.containsKey(key) ? values.get(key) : UNDEFINED; }
        Object set(Object key, Object value) { values.put(key, value); return this; }
        boolean has(Object key) { return values.containsKey(key); }
        boolean delete(Object key) { return values.remove(key) != null; }
    }

    static final class JsWeakSet {
        final java.util.IdentityHashMap<Object, Boolean> values = new java.util.IdentityHashMap<>();
        Object add(Object value) { values.put(value, Boolean.TRUE); return this; }
        boolean has(Object value) { return values.containsKey(value); }
        boolean delete(Object value) { return values.remove(value) != null; }
    }

    static JsClass defineClass(Object[] args) {
        if (args == null || args.length < 5) throw new Error("Invalid compiled class descriptor");
        String name = stringify(args[0]);
        Object parentValue = args[1];
        JsClass parent = null;
        if (parentValue != null && parentValue != UNDEFINED) {
            if (!(parentValue instanceof JsClass cls)) throw new Error("Class extends value is not a class");
            parent = cls;
        }
        Object constructor = args[2];
        if (constructor == null || constructor == UNDEFINED) constructor = null;
        else if (!(constructor instanceof Callable) && !(constructor instanceof Closure))
            throw new Error("Class constructor is not callable");
        JsClass cls = new JsClass(name, parent, constructor);
        if (args[3] instanceof Map<?, ?> methods) {
            for (var entry : methods.entrySet()) {
                if (entry.getValue() == null || entry.getValue() == UNDEFINED) continue;
                cls.methods.put(String.valueOf(entry.getKey()), new JsMethod(cls, entry.getValue()));
            }
        }
        if (args[4] instanceof Map<?, ?> statics) {
            for (var entry : statics.entrySet()) {
                if (entry.getValue() == null || entry.getValue() == UNDEFINED) continue;
                cls.statics.put(String.valueOf(entry.getKey()), new JsMethod(cls, entry.getValue()));
            }
        }
        return cls;
    }

    static JsRegExp newRegExp(Object[] args) {
        String source = args != null && args.length > 0 && args[0] != UNDEFINED ? stringify(args[0]) : "";
        String flags = args != null && args.length > 1 && args[1] != UNDEFINED ? stringify(args[1]) : "";
        return new JsRegExp(source, flags);
    }

    static final class Locals {
        final int[] tags;
        final double[] nums;
        final Object[] refs;
        Locals(int size) {
            tags = new int[size];
            nums = new double[size];
            refs = new Object[size];
        }
    }

    static final class Closure implements Callable {
        final UiProgram.Function function;
        final Closure parent;
        final Locals locals;
        Closure(UiProgram.Function function, Closure parent, Locals locals) {
            this.function = function;
            this.parent = parent;
            this.locals = locals;
        }
        @Override public Object call(UiVm vm, Object thisArg, Object[] args) {
            return vm.execute(function, parent, args, null);
        }
    }

    private static final class Stack {
        int[] tags = new int[64];
        double[] nums = new double[64];
        Object[] refs = new Object[64];
        int sp;

        void grow() {
            int size = tags.length << 1;
            tags = java.util.Arrays.copyOf(tags, size);
            nums = java.util.Arrays.copyOf(nums, size);
            refs = java.util.Arrays.copyOf(refs, size);
        }
        void pushUndefined() { if (sp == tags.length) grow(); tags[sp] = T_UNDEFINED; refs[sp++] = null; }
        void pushNull() { if (sp == tags.length) grow(); tags[sp] = T_NULL; refs[sp++] = null; }
        void pushBool(boolean value) { if (sp == tags.length) grow(); tags[sp] = value ? T_TRUE : T_FALSE; refs[sp++] = null; }
        void pushNum(double value) { if (sp == tags.length) grow(); tags[sp] = T_NUM; nums[sp++] = value; }
        void pushRef(Object value) {
            if (sp == tags.length) grow();
            tags[sp] = T_REF; refs[sp] = value; sp++;
        }
        void pushBoxed(Object value) {
            if (value == null) { pushNull(); return; }
            if (value == UNDEFINED) { pushUndefined(); return; }
            if (value instanceof Boolean b) { pushBool(b); return; }
            if (value instanceof Number n) { pushNum(n.doubleValue()); return; }
            pushRef(value);
        }
        int popTag() { return tags[--sp]; }
        double popNum() { return nums[--sp]; }
        Object popRef() { return refs[--sp]; }
        Object popBoxed() {
            int index = --sp;
            return switch (tags[index]) {
                case T_UNDEFINED -> UNDEFINED;
                case T_NULL -> null;
                case T_FALSE -> Boolean.FALSE;
                case T_TRUE -> Boolean.TRUE;
                case T_NUM -> nums[index];
                default -> refs[index];
            };
        }
        Object peekBoxed() {
            int index = sp - 1;
            return switch (tags[index]) {
                case T_UNDEFINED -> UNDEFINED;
                case T_NULL -> null;
                case T_FALSE -> Boolean.FALSE;
                case T_TRUE -> Boolean.TRUE;
                case T_NUM -> nums[index];
                default -> refs[index];
            };
        }
        boolean popTruthy() {
            int index = --sp;
            return switch (tags[index]) {
                case T_UNDEFINED, T_NULL, T_FALSE -> false;
                case T_TRUE -> true;
                case T_NUM -> { double value = nums[index]; yield value != 0 && !Double.isNaN(value); }
                default -> {
                    Object value = refs[index];
                    yield !(value instanceof String text) || !text.isEmpty();
                }
            };
        }
        boolean isNullishTop() {
            int tag = tags[sp - 1];
            return tag == T_NULL || tag == T_UNDEFINED;
        }
        void copyTopTo(int[] t, double[] n, Object[] r, int index) {
            int top = sp - 1;
            t[index] = tags[top];
            n[index] = nums[top];
            r[index] = refs[top];
        }
        void popTo(int[] t, double[] n, Object[] r, int index) {
            int top = --sp;
            t[index] = tags[top];
            n[index] = nums[top];
            r[index] = refs[top];
        }
        void pushFrom(int[] t, double[] n, Object[] r, int index) {
            if (sp == tags.length) grow();
            tags[sp] = t[index];
            nums[sp] = n[index];
            refs[sp] = r[index];
            sp++;
        }
    }

    private final UiProgram program;
    private final String[] strings;
    private final double[] numbers;
    private final UiProgram.Function[] functions;
    private final Map<String, Object> globals = new LinkedHashMap<>();
    private final Map<String, Object> externalModules = new LinkedHashMap<>();
    private final Map<String, Object> moduleCache = new LinkedHashMap<>();
    private final java.util.IdentityHashMap<UiProgram.Function, Boolean> createsClosures = new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<UiProgram.Function, Boolean> usesRestArgs = new java.util.IdentityHashMap<>();
    private final Stack[] stackPool = new Stack[MAX_CALL_DEPTH + 2];
    private final Locals[] localsPool = new Locals[MAX_CALL_DEPTH + 2];
    private int callDepth;
    private Tracker tracker;

    /** Value-semantics support host used by compiled JVM programs; never executes bytecode. */
    UiVm() {
        this.program = null;
        this.strings = new String[0];
        this.numbers = new double[0];
        this.functions = new UiProgram.Function[0];
        UiVmBuiltins.install(this, globals, externalModules);
    }

    UiVm(UiProgram program) {
        if (program == null) throw new IllegalArgumentException("Compiled UI program required");
        this.program = program;
        this.strings = new String[program.stringCount()];
        for (int i = 0; i < this.strings.length; i++) this.strings[i] = program.string(i);
        this.numbers = new double[program.numberCount()];
        for (int i = 0; i < this.numbers.length; i++) this.numbers[i] = program.number(i);
        this.functions = new UiProgram.Function[program.functionCount()];
        for (int i = 0; i < this.functions.length; i++) {
            UiProgram.Function function = program.function(i);
            this.functions[i] = function;
            int[] code = function.code();
            boolean closures = false, rest = false;
            for (int pc = 0; pc < code.length; ) {
                int opcode = code[pc];
                if (opcode == MAKE_CLOSURE) closures = true;
                else if (opcode == REST_ARGS) rest = true;
                pc = instructionEnd(code, pc);
            }
            createsClosures.put(function, closures);
            usesRestArgs.put(function, rest);
        }
        UiVmBuiltins.install(this, globals, externalModules);
    }

    UiProgram program() { return program; }
    String string(int index) { return strings[index]; }
    double number(int index) { return numbers[index]; }
    void registerExternal(String name, Object module) { externalModules.put(name, module); }
    Object global(String name) {
        if (!globals.containsKey(name)) throw new Error("Unknown global: " + name);
        return globals.get(name);
    }
    Object externalModule(String name) { return externalModules.get(name); }
    void setTracker(Tracker tracker) { this.tracker = tracker; }

    void record(String kind, List<String> path) {
        if (tracker != null) tracker.record(kind, path);
    }

    Object trackValue(Object value, List<String> path) {
        if (tracker == null || value == null || value == UNDEFINED) return value;
        if (value instanceof Map<?, ?>) return new TrackedMap((Map<String, Object>) value, path);
        if (value instanceof List<?>) return new TrackedList((List<Object>) value, path);
        return value;
    }

    private static List<String> childPath(List<String> path, String key) {
        List<String> next = new ArrayList<>(path.size() + 1);
        next.addAll(path);
        next.add(key);
        return next;
    }

    final class TrackedMap extends java.util.AbstractMap<String, Object> {
        private final Map<String, Object> source;
        private final List<String> path;
        TrackedMap(Map<String, Object> source, List<String> path) {
            this.source = source;
            this.path = path;
        }
        Object read(String key) {
            if (path.isEmpty()) {
                if ("props".equals(key)) return trackValue(source.get(key), List.of("props"));
                List<String> next = List.of(key);
                record("value", next);
                Object value = source.get(key);
                return value == null && !source.containsKey(key) ? UNDEFINED : value;
            }
            List<String> next = childPath(path, key);
            if (!source.containsKey(key)) {
                record("has", next);
                return UNDEFINED;
            }
            record("value", next);
            return trackValue(source.get(key), next);
        }
        @Override public Object get(Object key) { return read(String.valueOf(key)); }
        @Override public boolean containsKey(Object key) { return source.containsKey(String.valueOf(key)); }
        @Override public java.util.Set<Entry<String, Object>> entrySet() { return source.entrySet(); }
        @Override public int size() { return source.size(); }
    }

    final class TrackedList extends java.util.AbstractList<Object> {
        private final List<Object> source;
        private final List<String> path;
        TrackedList(List<Object> source, List<String> path) {
            this.source = source;
            this.path = path;
        }
        private Object readIndex(int index) {
            List<String> next = childPath(path, Integer.toString(index));
            if (index < 0 || index >= source.size()) {
                record("has", next);
                return UNDEFINED;
            }
            record("value", next);
            return trackValue(source.get(index), next);
        }
        Object read(String key) {
            if ("length".equals(key)) {
                record("value", childPath(path, "length"));
                return (double) source.size();
            }
            int index = arrayIndex(key);
            return index < 0 ? UNDEFINED : readIndex(index);
        }
        @Override public Object get(int index) { return readIndex(index); }
        @Override public int size() {
            record("value", childPath(path, "length"));
            return source.size();
        }
    }

    Map<String, Object> instantiate() { return module(program.entry()); }

    @SuppressWarnings("unchecked")
    Map<String, Object> module(String id) {
        Object existing = moduleCache.get(id);
        if (existing != null) return (Map<String, Object>) existing;
        Object external = externalModules.get(id);
        if (external != null) {
            if (external instanceof Map<?, ?> map) return (Map<String, Object>) map;
            throw new Error("External UI module is not an object: " + id);
        }
        Integer init = program.moduleInit(id);
        if (init == null) throw new Error("Missing compiled UI module: " + id);
        Map<String, Object> namespace = new LinkedHashMap<>();
        moduleCache.put(id, namespace);
        try {
            execute(functions[init], null, new Object[0], namespace);
            return namespace;
        } catch (RuntimeException failure) {
            moduleCache.remove(id);
            throw failure;
        }
    }

    Object call(Object callee, Object thisArg, Object... args) {
        if (callee instanceof Closure closure) return execute(closure.function, closure.parent, args, null);
        if (callee instanceof Callable callable) {
            return callable.call(this, thisArg, args);
        }
        if (callee == null || callee == UNDEFINED) throw new Error("Cannot call undefined value");
        throw new Error("Value is not callable: " + typeName(callee));
    }

    private Locals acquireLocals(UiProgram.Function function, int depth) {
        boolean needsFresh = Boolean.TRUE.equals(createsClosures.get(function));
        Locals locals = needsFresh ? null : localsPool[depth];
        if (locals == null || locals.tags.length < function.slots()) {
            locals = new Locals(Math.max(function.slots(), 8));
            if (!needsFresh) localsPool[depth] = locals;
        }
        int slots = function.slots();
        for (int i = 0; i < slots; i++) { locals.tags[i] = T_UNDEFINED; locals.refs[i] = null; }
        return locals;
    }

    private Stack acquireStack(int depth) {
        Stack stack = stackPool[depth];
        if (stack == null) { stack = new Stack(); stackPool[depth] = stack; }
        stack.sp = 0;
        return stack;
    }

    private Object execute(UiProgram.Function function, Closure parent, Object[] args, Object namespace) {
        int depth = callDepth;
        Locals locals = acquireLocals(function, depth);
        for (int i = 0; i < function.params() && i < args.length; i++) {
            Object value = args[i];
            if (value == null) { locals.tags[i] = T_NULL; }
            else if (value == UNDEFINED) { locals.tags[i] = T_UNDEFINED; }
            else if (value instanceof Boolean b) { locals.tags[i] = b ? T_TRUE : T_FALSE; }
            else if (value instanceof Number n) { locals.tags[i] = T_NUM; locals.nums[i] = n.doubleValue(); }
            else { locals.tags[i] = T_REF; locals.refs[i] = value; }
        }
        return executePrepared(function, parent, locals, args, namespace);
    }

    private static final Object[] EMPTY_ARGS = new Object[0];

    private static void shiftArgsOverSlot(Stack stack, int slot, int argc) {
        if (argc > 0) {
            System.arraycopy(stack.tags, slot + 1, stack.tags, slot, argc);
            System.arraycopy(stack.nums, slot + 1, stack.nums, slot, argc);
            System.arraycopy(stack.refs, slot + 1, stack.refs, slot, argc);
        }
        stack.sp = slot + argc;
    }

    private void invokeClosureOnStack(Closure closure, Stack stack, int argc) {
        if (argc > closure.function.params() || Boolean.TRUE.equals(usesRestArgs.get(closure.function))) {
            Object[] args = new Object[argc];
            for (int i = argc - 1; i >= 0; i--) args[i] = stack.popBoxed();
            Object result = call(closure, UNDEFINED, args);
            stack.pushBoxed(result);
            return;
        }
        Locals locals = acquireLocals(closure.function, callDepth);
        for (int i = argc - 1; i >= 0; i--) stack.popTo(locals.tags, locals.nums, locals.refs, i);
        Object result = executePrepared(closure.function, closure.parent, locals, EMPTY_ARGS, null);
        stack.pushBoxed(result);
    }

    private Object executePrepared(UiProgram.Function function, Closure parent, Locals locals, Object[] args, Object namespace) {
        if (++callDepth > MAX_CALL_DEPTH) {
            callDepth--;
            throw new Error("UI program call depth limit exceeded");
        }
        Closure frame = new Closure(function, parent, locals);
        int[] code = function.code();
        int pc = 0;
        Stack stack = acquireStack(callDepth);
        try {
            while (pc < code.length) {
                int opcode = code[pc++];
                switch (opcode) {
                    case PUSH_NULL -> stack.pushNull();
                    case PUSH_UNDEFINED -> stack.pushUndefined();
                    case PUSH_TRUE -> stack.pushBool(true);
                    case PUSH_FALSE -> stack.pushBool(false);
                    case PUSH_NUM -> stack.pushNum(numbers[code[pc++]]);
                    case PUSH_STR -> stack.pushRef(strings[code[pc++]]);
                    case LOAD_LOCAL -> {
                        int depth = code[pc++], slot = code[pc++];
                        Closure target = frame;
                        for (int i = 0; i < depth; i++) {
                            target = target.parent;
                            if (target == null) throw new Error("Invalid closure depth");
                        }
                        if (slot < 0 || slot >= target.locals.tags.length) throw new Error("Invalid local slot");
                        stack.pushFrom(target.locals.tags, target.locals.nums, target.locals.refs, slot);
                    }
                    case STORE_LOCAL -> {
                        int depth = code[pc++], slot = code[pc++];
                        Closure target = frame;
                        for (int i = 0; i < depth; i++) {
                            target = target.parent;
                            if (target == null) throw new Error("Invalid closure depth");
                        }
                        if (slot < 0 || slot >= target.locals.tags.length) throw new Error("Invalid local slot");
                        stack.popTo(target.locals.tags, target.locals.nums, target.locals.refs, slot);
                    }
                    case POP -> stack.sp--;
                    case DUP -> {
                        if (stack.sp == stack.tags.length) stack.grow();
                        int top = stack.sp - 1;
                        stack.tags[stack.sp] = stack.tags[top];
                        stack.nums[stack.sp] = stack.nums[top];
                        stack.refs[stack.sp] = stack.refs[top];
                        stack.sp++;
                    }
                    case SWAP -> {
                        int a = stack.sp - 1, b = stack.sp - 2;
                        int t = stack.tags[a]; stack.tags[a] = stack.tags[b]; stack.tags[b] = t;
                        double n = stack.nums[a]; stack.nums[a] = stack.nums[b]; stack.nums[b] = n;
                        Object r = stack.refs[a]; stack.refs[a] = stack.refs[b]; stack.refs[b] = r;
                    }
                    case NEW_OBJECT -> stack.pushRef(new LinkedHashMap<String, Object>());
                    case NEW_ARRAY -> stack.pushRef(new ArrayList<Object>());
                    case OBJECT_SET -> {
                        String key = strings[code[pc++]];
                        Object value = stack.popBoxed();
                        Map<String, Object> object = map(stack.refs[stack.sp - 1]);
                        if (value != UNDEFINED) object.put(key, value);
                    }
                    case OBJECT_SET_INDEX -> {
                        Object value = stack.popBoxed();
                        Object key = stack.popBoxed();
                        Map<String, Object> object = map(stack.refs[stack.sp - 1]);
                        if (value != UNDEFINED) object.put(keyString(key), value);
                    }
                    case OBJECT_EXTEND -> {
                        Object source = stack.popBoxed();
                        Map<String, Object> target = map(stack.refs[stack.sp - 1]);
                        if (source == null || source == UNDEFINED) continue;
                        if (source instanceof Map<?, ?> raw) {
                            for (var entry : raw.entrySet()) target.put(keyString(entry.getKey()), entry.getValue());
                        } else throw new Error("Cannot spread non-object value");
                    }
                    case ARRAY_PUSH -> {
                        Object value = stack.popBoxed();
                        list(stack.refs[stack.sp - 1]).add(value == UNDEFINED ? null : value);
                    }
                    case ARRAY_EXTEND -> {
                        Object source = stack.popBoxed();
                        List<Object> target = list(stack.refs[stack.sp - 1]);
                        if (source instanceof Iterable<?> iterable) {
                            for (Object item : iterable) target.add(item);
                        } else if (source instanceof Object[] array) {
                            java.util.Collections.addAll(target, array);
                        } else throw new Error("Cannot spread non-iterable value");
                    }
                    case GET_PROP -> {
                        String key = strings[code[pc++]];
                        Object target = stack.sp == 0 ? null : stack.peekBoxed();
                        Object value = property(target, key);
                        stack.sp--;
                        stack.pushBoxed(value);
                    }
                    case GET_INDEX -> {
                        Object key = stack.popBoxed();
                        Object target = stack.peekBoxed();
                        Object value = property(target, keyString(key));
                        stack.sp--;
                        stack.pushBoxed(value);
                    }
                    case SET_PROP -> {
                        String key = strings[code[pc++]];
                        Object value = stack.popBoxed();
                        Object target = stack.popBoxed();
                        setProperty(target, key, value);
                        stack.pushBoxed(value);
                    }
                    case SET_INDEX -> {
                        Object value = stack.popBoxed();
                        Object key = stack.popBoxed();
                        Object target = stack.popBoxed();
                        setProperty(target, keyString(key), value);
                        stack.pushBoxed(value);
                    }
                    case DELETE_PROP -> {
                        String key = strings[code[pc++]];
                        Object target = stack.popBoxed();
                        if (target instanceof Map<?, ?> raw) raw.remove(key);
                        stack.pushBool(true);
                    }
                    case UNARY -> {
                        int op = code[pc++];
                        switch (op) {
                            case UNARY_NOT -> { boolean truthy = stack.popTruthy(); stack.pushBool(!truthy); }
                            case UNARY_NEGATE -> stack.pushNum(-toNumberValue(stack));
                            case UNARY_PLUS -> stack.pushNum(toNumberValue(stack));
                            case UNARY_BITNOT -> stack.pushNum(~(int) toInt32(stack));
                            case UNARY_TYPEOF -> {
                                Object value = stack.popBoxed();
                                stack.pushRef(typeName(value));
                            }
                            default -> throw new Error("Unknown unary opcode");
                        }
                    }
                    case BINARY -> {
                        int op = code[pc++];
                        int tagB = stack.tags[stack.sp - 1];
                        int tagA = stack.tags[stack.sp - 2];
                        if (op == BIN_ADD && (tagA == T_REF || tagB == T_REF)) {
                            Object b = stack.popBoxed(), a = stack.popBoxed();
                            if (a instanceof String || b instanceof String) { stack.pushRef(stringify(a) + stringify(b)); break; }
                            stack.pushNum(toNumber(a) + toNumber(b));
                            break;
                        }
                        if (op >= BIN_LT && op <= BIN_GTE) {
                            // Comparisons may be string vs string.
                            if (tagA == T_REF && tagB == T_REF) {
                                Object b = stack.popBoxed(), a = stack.popBoxed();
                                if (a instanceof String x && b instanceof String y) {
                                    int cmp = x.compareTo(y);
                                    stack.pushBool(switch (op) { case BIN_LT -> cmp < 0; case BIN_LTE -> cmp <= 0; case BIN_GT -> cmp > 0; default -> cmp >= 0; });
                                    break;
                                }
                                double x = toNumber(a), y = toNumber(b);
                                stack.pushBool(switch (op) { case BIN_LT -> x < y; case BIN_LTE -> x <= y; case BIN_GT -> x > y; default -> x >= y; });
                                break;
                            }
                        }
                        if (op == BIN_STRICT_EQ || op == BIN_STRICT_NE || op == BIN_LOOSE_EQ || op == BIN_LOOSE_NE) {
                            Object b = stack.popBoxed(), a = stack.popBoxed();
                            boolean equal = (op == BIN_STRICT_EQ || op == BIN_STRICT_NE) ? strictEquals(a, b) : looseEquals(a, b);
                            stack.pushBool((op == BIN_STRICT_EQ || op == BIN_LOOSE_EQ) == equal);
                            break;
                        }
                        double b = popNumber(stack), a = popNumber(stack);
                        switch (op) {
                            case BIN_ADD -> stack.pushNum(a + b);
                            case BIN_SUB -> stack.pushNum(a - b);
                            case BIN_MUL -> stack.pushNum(a * b);
                            case BIN_DIV -> stack.pushNum(a / b);
                            case BIN_MOD -> stack.pushNum(a % b);
                            case BIN_LT -> stack.pushBool(a < b);
                            case BIN_LTE -> stack.pushBool(a <= b);
                            case BIN_GT -> stack.pushBool(a > b);
                            case BIN_GTE -> stack.pushBool(a >= b);
                            case BIN_BIT_AND -> stack.pushNum((int) a & (int) b);
                            case BIN_BIT_OR -> stack.pushNum((int) a | (int) b);
                            case BIN_BIT_XOR -> stack.pushNum((int) a ^ (int) b);
                            case BIN_SHL -> stack.pushNum((int) a << ((int) b & 31));
                            case BIN_SHR -> stack.pushNum((int) a >> ((int) b & 31));
                            case BIN_USHR -> stack.pushNum((int) a >>> ((int) b & 31));
                            default -> throw new Error("Unknown binary opcode");
                        }
                    }
                    case JUMP -> pc = code[pc];
                    case JUMP_IF_FALSE -> { int target = code[pc++]; if (!stack.popTruthy()) pc = target; }
                    case JUMP_IF_TRUE -> { int target = code[pc++]; if (stack.popTruthy()) pc = target; }
                    case JUMP_IF_NULLISH -> {
                        int target = code[pc++];
                        boolean nullish = stack.isNullishTop();
                        stack.sp--;
                        if (nullish) pc = target;
                    }
                    case JUMP_IF_NON_NULLISH -> {
                        int target = code[pc++];
                        boolean nullish = stack.isNullishTop();
                        stack.sp--;
                        if (!nullish) pc = target;
                    }
                    case JUMP_IF_UNDEFINED -> {
                        int target = code[pc++];
                        boolean undefined = stack.tags[stack.sp - 1] == T_UNDEFINED;
                        stack.sp--;
                        if (undefined) pc = target;
                    }
                    case CALL -> {
                        int argc = code[pc++];
                        int calleeIndex = stack.sp - argc - 1;
                        int calleeTag = stack.tags[calleeIndex];
                        if (calleeTag == T_REF && stack.refs[calleeIndex] instanceof Closure closure) {
                            shiftArgsOverSlot(stack, calleeIndex, argc);
                            invokeClosureOnStack(closure, stack, argc);
                            break;
                        }
                        Object[] callArgs = new Object[argc];
                        for (int i = argc - 1; i >= 0; i--) callArgs[i] = stack.popBoxed();
                        Object callee = stack.popBoxed();
                        Object result = call(callee, UNDEFINED, callArgs);
                        stack.pushBoxed(result);
                    }
                    case CALL_METHOD -> {
                        String name = strings[code[pc++]];
                        int argc = code[pc++];
                        int receiverIndex = stack.sp - argc - 1;
                        if (stack.tags[receiverIndex] == T_REF) {
                            Object receiver = stack.refs[receiverIndex];
                            if (receiver instanceof Map<?, ?> raw) {
                                Object member = raw.get(name);
                                if (member instanceof Closure closure) {
                                    shiftArgsOverSlot(stack, receiverIndex, argc);
                                    invokeClosureOnStack(closure, stack, argc);
                                    break;
                                }
                            }
                        }
                        Object[] callArgs = new Object[argc];
                        for (int i = argc - 1; i >= 0; i--) callArgs[i] = stack.popBoxed();
                        Object receiver = stack.popBoxed();
                        Object result = callMethod(receiver, name, callArgs);
                        stack.pushBoxed(result);
                    }
                    case RETURN -> { return stack.popBoxed(); }
                    case MAKE_CLOSURE -> {
                        int index = code[pc++];
                        if (index < 0 || index >= functions.length) throw new Error("Invalid closure function index");
                        stack.pushRef(new Closure(functions[index], frame, null));
                    }
                    case IMPORT -> stack.pushRef(module(strings[code[pc++]]));
                    case EXPORT -> {
                        String name = strings[code[pc++]];
                        Object value = stack.popBoxed();
                        if (namespace instanceof Map<?, ?> raw) ((Map<String, Object>) raw).put(name, value);
                    }
                    case EXPORT_DEFAULT -> {
                        Object value = stack.popBoxed();
                        if (namespace instanceof Map<?, ?> raw) ((Map<String, Object>) raw).put("default", value);
                    }
                    case REST_OBJECT -> {
                        int count = code[pc++];
                        java.util.Set<String> excluded = new java.util.HashSet<>();
                        for (int i = 0; i < count; i++) excluded.add(strings[code[pc++]]);
                        Object source = stack.popBoxed();
                        Map<String, Object> out = new LinkedHashMap<>();
                        if (source instanceof Map<?, ?> raw) {
                            for (var entry : raw.entrySet()) {
                                String key = keyString(entry.getKey());
                                if (!excluded.contains(key)) out.put(key, entry.getValue());
                            }
                        }
                        stack.pushRef(out);
                    }
                    case REST_ARRAY -> {
                        int start = code[pc++];
                        Object source = stack.popBoxed();
                        stack.pushRef(sliceArray(source, start, Integer.MAX_VALUE));
                    }
                    case GET_GLOBAL -> {
                        String name = strings[code[pc++]];
                        if (!globals.containsKey(name)) throw new Error("Unknown global: " + name);
                        stack.pushBoxed(globals.get(name));
                    }
                    case THROW -> {
                        Object value = stack.popBoxed();
                        throw new Error("Script threw: " + stringify(value));
                    }
                    case REST_ARGS -> {
                        int start = code[pc++];
                        List<Object> rest = new ArrayList<>();
                        for (int i = start; i < args.length; i++) rest.add(args[i]);
                        stack.pushRef(rest);
                    }
                    case CALL_SPREAD -> {
                        List<Object> list = listView(stack.popBoxed());
                        Object callee = stack.popBoxed();
                        Object result = call(callee, UNDEFINED, list.toArray());
                        stack.pushBoxed(result);
                    }
                    case CALL_METHOD_SPREAD -> {
                        String name = strings[code[pc++]];
                        List<Object> list = listView(stack.popBoxed());
                        Object receiver = stack.popBoxed();
                        Object result = callMethod(receiver, name, list.toArray());
                        stack.pushBoxed(result);
                    }
                    default -> throw new Error("Unknown program opcode " + opcode);
                }
            }
            return UNDEFINED;
        } catch (RuntimeException failure) {
            String detail = failure.getMessage();
            if (detail != null && detail.startsWith("VM error in ")) throw failure;
            throw new Error("VM error in " + function.name() + " at pc " + pc + ": " + detail, failure);
        } finally {
            callDepth--;
        }
    }

    private static Object boxedAt(Stack stack, int index) {
        return switch (stack.tags[index]) {
            case T_UNDEFINED -> UNDEFINED;
            case T_NULL -> null;
            case T_FALSE -> Boolean.FALSE;
            case T_TRUE -> Boolean.TRUE;
            case T_NUM -> stack.nums[index];
            default -> stack.refs[index];
        };
    }

    private static double popNumber(Stack stack) {
        int index = --stack.sp;
        return stack.tags[index] == T_NUM ? stack.nums[index] : toNumber(boxedAt(stack, index));
    }

    private static double toNumberValue(Stack stack) {
        int tag = stack.tags[stack.sp - 1];
        if (tag == T_NUM) return stack.nums[--stack.sp];
        return toNumber(stack.popBoxed());
    }

    private static double toInt32(Stack stack) {
        return toInt32Object(stack.popBoxed());
    }

    private static int toInt32Object(Object value) {
        double d = toNumber(value);
        return (Double.isNaN(d) || Double.isInfinite(d)) ? 0 : (int) (long) d;
    }

    static List<Object> listView(Object value) {
        if (value instanceof List<?> list) {
            @SuppressWarnings("unchecked") List<Object> raw = (List<Object>) list;
            return raw;
        }
        if (value == null || value == UNDEFINED) return List.of();
        throw new Error("Spread call arguments must be an array");
    }

    private static Map<String, Object> map(Object value) {
        if (value instanceof Map<?, ?> raw) {
            @SuppressWarnings("unchecked") Map<String, Object> map = (Map<String, Object>) raw;
            return map;
        }
        throw new Error("Expected object, got " + typeName(value));
    }

    private static List<Object> list(Object value) {
        if (value instanceof List<?> raw) {
            @SuppressWarnings("unchecked") List<Object> list = (List<Object>) raw;
            return list;
        }
        throw new Error("Expected array, got " + typeName(value));
    }

    public String keyString(Object key) {
        if (key instanceof String s) return s;
        if (key instanceof Number n) return stringify(n);
        if (key == null) return "null";
        if (key == UNDEFINED) return "undefined";
        return stringify(key);
    }

    public Object property(Object target, String key) {
        if (target == null || target == UNDEFINED) throw new Error("Cannot read property '" + key + "' of " + typeName(target));
        if (target instanceof JsInstance instance) {
            if (instance.fields.containsKey(key)) return instance.fields.get(key);
            JsMethod method = instance.cls.findMethod(key);
            return method != null ? new BoundMethod(instance, method) : UNDEFINED;
        }
        if (target instanceof JsClass cls) {
            if ("name".equals(key)) return cls.name;
            Object member = cls.findStatic(key);
            return member != null ? new BoundMethod(cls, member) : UNDEFINED;
        }
        if (target instanceof JsRegExp regex) {
            return switch (key) {
                case "source" -> regex.source;
                case "flags" -> regex.flags;
                case "global" -> regex.global;
                case "ignoreCase" -> regex.ignoreCase;
                case "multiline" -> regex.multiline;
                case "dotAll" -> regex.dotAll;
                default -> UNDEFINED;
            };
        }
        if (target instanceof Throwable failure) {
            if ("message".equals(key)) return failure.getMessage() == null ? "" : failure.getMessage();
            if ("name".equals(key)) return failure instanceof Error ? "Error" : failure.getClass().getSimpleName();
            return UNDEFINED;
        }
        if (target instanceof JsSet set) {
            if ("size".equals(key) || "length".equals(key)) return (double) set.size();
            int index = arrayIndex(key);
            if (index >= 0 && index < set.size()) {
                var it = set.values.iterator();
                for (int i = 0; i < index; i++) it.next();
                return it.next();
            }
            return UNDEFINED;
        }
        if (target instanceof JsMap map) {
            if ("size".equals(key) || "length".equals(key)) return (double) map.size();
            int index = arrayIndex(key);
            if (index >= 0 && index < map.size()) {
                var it = map.iterator();
                for (int i = 0; i < index; i++) it.next();
                return it.next();
            }
            return UNDEFINED;
        }
        if (target instanceof java.math.BigInteger) return UNDEFINED;
        if (target instanceof UiVm.TrackedMap tracked) return tracked.read(key);
        if (target instanceof UiVm.TrackedList tracked) return tracked.read(key);
        if (target instanceof Map<?, ?> raw) return raw.containsKey(key) ? raw.get(key) : UNDEFINED;
        if (target instanceof List<?> list) {
            if (key.equals("length")) return (double) list.size();
            int index = arrayIndex(key);
            return index >= 0 && index < list.size() ? list.get(index) : UNDEFINED;
        }
        if (target instanceof String text) {
            if (key.equals("length")) return (double) text.length();
            int index = arrayIndex(key);
            if (index >= 0 && index < text.length()) return String.valueOf(text.charAt(index));
            return UNDEFINED;
        }
        if (target instanceof Object[] array) {
            if (key.equals("length")) return (double) array.length;
            int index = arrayIndex(key);
            return index >= 0 && index < array.length ? array[index] : UNDEFINED;
        }
        if (target instanceof UiVmBuiltins.ModuleCallable callable) {
            Object member = callable.members().get(key);
            return member != null ? member : UNDEFINED;
        }
        return UNDEFINED;
    }

    public void setProperty(Object target, String key, Object value) {
        if (target instanceof JsInstance instance) { instance.fields.put(key, value); return; }
        if (target instanceof JsClass cls) { cls.statics.put(key, value); return; }
        if (target instanceof Map<?, ?> raw) {
            @SuppressWarnings("unchecked") Map<String, Object> map = (Map<String, Object>) raw;
            map.put(key, value);
            return;
        }
        if (target instanceof List<?> raw) {
            @SuppressWarnings("unchecked") List<Object> list = (List<Object>) raw;
            if (key.equals("length")) { list.clear(); return; }
            int index = arrayIndex(key);
            if (index >= 0) {
                while (list.size() <= index) list.add(UNDEFINED);
                list.set(index, value);
                return;
            }
        }
        throw new Error("Cannot assign property '" + key + "' on " + typeName(target));
    }

    private static int arrayIndex(String key) {
        if (key == null || key.isEmpty()) return -1;
        if (key.length() > 1 && key.charAt(0) == '0') return -1;
        int value = 0;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') return -1;
            value = value * 10 + (c - '0');
            if (value > 10_000_000) return -1;
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    public Object callMethod(Object receiver, String name, Object[] args) {
        if (receiver == null || receiver == UNDEFINED)
            throw new Error("Cannot call '" + name + "' of " + typeName(receiver));
        if (("call".equals(name) || "apply".equals(name))
                && (receiver instanceof Callable || receiver instanceof Closure)) {
            Object[] direct = args == null ? new Object[0] : args;
            Object thisArg = direct.length > 0 ? direct[0] : UNDEFINED;
            if ("apply".equals(name)) {
                Object list = direct.length > 1 ? direct[1] : UNDEFINED;
                return call(receiver, thisArg, list == null || list == UNDEFINED ? new Object[0] : listView(list).toArray());
            }
            Object[] rest = new Object[Math.max(0, direct.length - 1)];
            if (rest.length > 0) System.arraycopy(direct, 1, rest, 0, rest.length);
            return call(receiver, thisArg, rest);
        }
        if ("__new".equals(name)) {
            if (receiver instanceof JsClass cls) return instantiate(cls, args == null ? new Object[0] : args);
            if (receiver instanceof Callable || receiver instanceof Closure)
                return call(receiver, UNDEFINED, args == null ? new Object[0] : args);
            throw new Error("Value is not a constructor: " + typeName(receiver));
        }
        if (receiver instanceof JsClass cls) {
            if ("__construct".equals(name)) {
                if (args == null || args.length == 0 || !(args[0] instanceof JsInstance instance))
                    throw new Error("Class constructor call requires an instance");
                Object[] rest = new Object[args.length - 1];
                System.arraycopy(args, 1, rest, 0, rest.length);
                construct(cls, instance, rest);
                return UNDEFINED;
            }
            Object member = cls.findStatic(name);
            if (member != null) return call(member, receiver, args == null ? new Object[0] : args);
            throw new Error("Unknown static method '" + name + "' on " + cls.name);
        }
        if (receiver instanceof JsInstance instance) {
            if (instance.fields.containsKey(name)) {
                Object member = instance.fields.get(name);
                if (member instanceof Callable || member instanceof Closure)
                    return call(member, receiver, args == null ? new Object[0] : args);
            }
            JsMethod method = instance.cls.findMethod(name);
            if (method != null) return call(method, receiver, args == null ? new Object[0] : args);
            throw new Error("Unknown method '" + name + "' on " + instance.cls.name);
        }
        if (receiver instanceof JsRegExp regex) {
            return switch (name) {
                case "test" -> regex.pattern.matcher(args != null && args.length > 0 ? stringify(args[0]) : "undefined").find();
                case "exec" -> {
                    var matcher = regex.pattern.matcher(args != null && args.length > 0 ? stringify(args[0]) : "undefined");
                    if (!matcher.find()) yield null;
                    List<Object> match = new ArrayList<>(matcher.groupCount() + 1);
                    match.add(matcher.group());
                    for (int i = 1; i <= matcher.groupCount(); i++) {
                        String group = matcher.group(i);
                        match.add(group == null ? UNDEFINED : group);
                    }
                    yield match;
                }
                case "toString" -> regex.literal();
                default -> throw new Error("Unknown RegExp method '" + name + "'");
            };
        }
        if (receiver instanceof JsSet set) {
            Object[] a = args == null ? new Object[0] : args;
            return switch (name) {
                case "add" -> { set.values.add(JsSet.normalizeValue(a.length > 0 ? a[0] : UNDEFINED)); yield set; }
                case "has" -> set.values.contains(JsSet.normalizeValue(a.length > 0 ? a[0] : UNDEFINED));
                case "delete" -> set.values.remove(JsSet.normalizeValue(a.length > 0 ? a[0] : UNDEFINED));
                case "clear" -> { set.values.clear(); yield UNDEFINED; }
                case "forEach" -> {
                    for (Object item : set.asList()) call(a.length > 0 ? a[0] : UNDEFINED, UNDEFINED, item, item, set);
                    yield UNDEFINED;
                }
                case "values", "keys" -> new ArrayList<>(set.asList());
                case "entries" -> {
                    List<Object> out = new ArrayList<>();
                    for (Object item : set.asList()) out.add(new ArrayList<>(List.of(item, item)));
                    yield out;
                }
                case "toString" -> "[object Set]";
                default -> throw new Error("Unknown Set method '" + name + "'");
            };
        }
        if (receiver instanceof JsMap map) {
            Object[] a = args == null ? new Object[0] : args;
            return switch (name) {
                case "get" -> map.get(a.length > 0 ? a[0] : UNDEFINED);
                case "set" -> map.put(a.length > 0 ? a[0] : UNDEFINED, a.length > 1 ? a[1] : UNDEFINED);
                case "has" -> map.has(a.length > 0 ? a[0] : UNDEFINED);
                case "delete" -> map.delete(a.length > 0 ? a[0] : UNDEFINED);
                case "clear" -> { map.values.clear(); yield UNDEFINED; }
                case "keys" -> new ArrayList<>(map.values.keySet());
                case "values" -> new ArrayList<>(map.values.values());
                case "entries" -> map.asEntries();
                case "forEach" -> {
                    for (var entry : map.values.entrySet())
                        call(a.length > 0 ? a[0] : UNDEFINED, UNDEFINED,
                                entry.getValue() == null ? UNDEFINED : entry.getValue(),
                                entry.getKey() == null ? UNDEFINED : entry.getKey(), map);
                    yield UNDEFINED;
                }
                case "toString" -> "[object Map]";
                default -> throw new Error("Unknown Map method '" + name + "'");
            };
        }
        if (receiver instanceof JsWeakMap weakMap) {
            Object[] a = args == null ? new Object[0] : args;
            return switch (name) {
                case "get" -> weakMap.get(a.length > 0 ? a[0] : UNDEFINED);
                case "set" -> weakMap.set(a.length > 0 ? a[0] : null, a.length > 1 ? a[1] : UNDEFINED);
                case "has" -> weakMap.has(a.length > 0 ? a[0] : UNDEFINED);
                case "delete" -> weakMap.delete(a.length > 0 ? a[0] : UNDEFINED);
                default -> throw new Error("Unknown WeakMap method '" + name + "'");
            };
        }
        if (receiver instanceof JsWeakSet weakSet) {
            Object[] a = args == null ? new Object[0] : args;
            return switch (name) {
                case "add" -> weakSet.add(a.length > 0 ? a[0] : null);
                case "has" -> weakSet.has(a.length > 0 ? a[0] : UNDEFINED);
                case "delete" -> weakSet.delete(a.length > 0 ? a[0] : UNDEFINED);
                default -> throw new Error("Unknown WeakSet method '" + name + "'");
            };
        }
        if (receiver instanceof String text) return stringMethod(text, name, args);
        if (receiver instanceof Number number) return numberMethod(number.doubleValue(), name, args);
        if (receiver instanceof UiVm.TrackedMap tracked) {
            Object member = tracked.read(name);
            if (member == null || member == UNDEFINED) throw new Error("Unknown method '" + name + "'");
            return call(member, receiver, args);
        }
        if (receiver instanceof List<?> raw) return listMethod((List<Object>) raw, name, args);
        if (receiver instanceof Map<?, ?> raw) {
            Object member = raw.get(name);
            if (member != null && member != UNDEFINED) return call(member, receiver, args);
            throw new Error("Unknown method '" + name + "'");
        }
        if (receiver instanceof UiVmBuiltins.ModuleCallable callable) {
            Object member = callable.members().get(name);
            if (member == null || member == UNDEFINED) throw new Error("Unknown static method '" + name + "'");
            return call(member, receiver, args);
        }
        if (receiver instanceof Object[] array) return listMethod(new ArrayList<>(java.util.Arrays.asList(array)), name, args);
        throw new Error("No method '" + name + "' on " + typeName(receiver));
    }

    JsInstance instantiate(JsClass cls, Object[] args) {
        JsInstance instance = new JsInstance(cls);
        construct(cls, instance, args == null ? new Object[0] : args);
        return instance;
    }

    private void construct(JsClass cls, JsInstance instance, Object[] args) {
        if (cls.constructor != null) {
            Object[] full = new Object[2 + args.length];
            full[0] = instance;
            full[1] = cls.parent;
            System.arraycopy(args, 0, full, 2, args.length);
            call(cls.constructor, UNDEFINED, full);
            return;
        }
        if (cls.parent != null) construct(cls.parent, instance, args);
    }

    private Object stringMethod(String text, String name, Object[] args) {
        return switch (name) {
            case "slice" -> {
                int start = args.length > 0 ? clampIndex((int) toNumber(args[0]), text.length()) : 0;
                int end = args.length > 1 && args[1] != UNDEFINED ? clampIndex((int) toNumber(args[1]), text.length()) : text.length();
                yield end <= start ? "" : text.substring(start, end);
            }
            case "trim" -> text.trim();
            case "toLowerCase" -> text.toLowerCase(java.util.Locale.ROOT);
            case "toUpperCase" -> text.toUpperCase(java.util.Locale.ROOT);
            case "startsWith" -> {
                if (args.length == 0) yield false;
                String search = stringify(args[0]);
                int offset = args.length > 1 && args[1] != UNDEFINED ? clampIndex((int) toNumber(args[1]), text.length()) : 0;
                yield offset + search.length() <= text.length() && text.startsWith(search, offset);
            }
            case "endsWith" -> {
                if (args.length == 0) yield false;
                String search = stringify(args[0]);
                int end = args.length > 1 && args[1] != UNDEFINED ? clampIndex((int) toNumber(args[1]), text.length()) : text.length();
                yield end >= search.length() && text.startsWith(search, end - search.length());
            }
            case "includes" -> {
                if (args.length == 0) yield false;
                String search = stringify(args[0]);
                int offset = args.length > 1 && args[1] != UNDEFINED ? clampIndex((int) toNumber(args[1]), text.length()) : 0;
                yield text.indexOf(search, offset) >= 0;
            }
            case "indexOf" -> (double) text.indexOf(args.length > 0 ? stringify(args[0]) : "undefined");
            case "charAt" -> {
                int index = args.length > 0 ? (int) toNumber(args[0]) : 0;
                yield index >= 0 && index < text.length() ? String.valueOf(text.charAt(index)) : "";
            }
            case "charCodeAt" -> {
                int index = args.length > 0 ? (int) toNumber(args[0]) : 0;
                yield index >= 0 && index < text.length() ? (double) text.charAt(index) : Double.NaN;
            }
            case "padStart", "padEnd" -> {
                int length = args.length > 0 ? (int) toNumber(args[0]) : 0;
                String fill = args.length > 1 && args[1] != UNDEFINED ? stringify(args[1]) : " ";
                if (fill.isEmpty() || length <= text.length()) yield text;
                int need = length - text.length();
                String pad = fill.repeat((need + fill.length() - 1) / fill.length()).substring(0, need);
                yield name.equals("padStart") ? pad + text : text + pad;
            }
            case "repeat" -> text.repeat(Math.max(0, args.length > 0 ? (int) toNumber(args[0]) : 0));
            case "split" -> {
                List<Object> out = new ArrayList<>();
                String sep = args.length > 0 && args[0] != UNDEFINED ? stringify(args[0]) : "";
                if (sep.isEmpty()) for (int i = 0; i < text.length(); i++) out.add(String.valueOf(text.charAt(i)));
                else {
                    int from = 0, at;
                    while ((at = text.indexOf(sep, from)) >= 0) {
                        out.add(text.substring(from, at));
                        from = at + sep.length();
                    }
                    out.add(text.substring(from));
                    if (args.length > 1 && args[1] != UNDEFINED) {
                        int limit = Math.max(0, (int) toNumber(args[1]));
                        if (out.size() > limit) out.subList(limit, out.size()).clear();
                    }
                }
                yield out;
            }
            case "replace", "replaceFirst" -> {
                if (args.length > 0 && args[0] instanceof JsRegExp regex) {
                    String replacement = args.length > 1 ? stringify(args[1]) : "undefined";
                    var matcher = regex.pattern.matcher(text);
                    yield regex.global ? matcher.replaceAll(replacement) : matcher.replaceFirst(replacement);
                }
                String search = args.length > 0 ? stringify(args[0]) : "undefined";
                String replacement = args.length > 1 ? stringify(args[1]) : "undefined";
                yield text.replaceFirst(java.util.regex.Pattern.quote(search), java.util.regex.Matcher.quoteReplacement(replacement));
            }
            case "replaceAll" -> {
                String search = args.length > 0 ? stringify(args[0]) : "undefined";
                String replacement = args.length > 1 ? stringify(args[1]) : "undefined";
                yield text.replace(search, replacement);
            }
            case "toString", "valueOf" -> text;
            default -> throw new Error("Unknown string method '" + name + "'");
        };
    }

    private Object numberMethod(double value, String name, Object[] args) {
        return switch (name) {
            case "toString" -> {
                int radix = args.length > 0 && args[0] != UNDEFINED ? (int) toNumber(args[0]) : 10;
                if (radix < 2 || radix > 36) throw new Error("Invalid radix");
                if (value == Math.rint(value) && Math.abs(value) < 1e15) yield Long.toString((long) value, radix);
                yield Double.toString(value);
            }
            case "toFixed" -> {
                int digits = args.length > 0 ? (int) toNumber(args[0]) : 0;
                yield String.format(java.util.Locale.ROOT, "%." + Math.max(0, Math.min(20, digits)) + "f", value);
            }
            case "valueOf" -> value;
            default -> throw new Error("Unknown number method '" + name + "'");
        };
    }

    @SuppressWarnings("unchecked")
    private Object listMethod(List<Object> list, String name, Object[] args) {
        return switch (name) {
            case "map" -> {
                List<Object> out = new ArrayList<>(list.size());
                for (int i = 0; i < list.size(); i++)
                    out.add(call(arg(args, 0), UNDEFINED, list.get(i), (double) i, list));
                yield out;
            }
            case "filter" -> {
                List<Object> out = new ArrayList<>();
                for (int i = 0; i < list.size(); i++) {
                    Object item = list.get(i);
                    if (truthy(call(arg(args, 0), UNDEFINED, item, (double) i, list))) out.add(item);
                }
                yield out;
            }
            case "find" -> {
                for (int i = 0; i < list.size(); i++) {
                    if (truthy(call(arg(args, 0), UNDEFINED, list.get(i), (double) i, list))) yield list.get(i);
                }
                yield UNDEFINED;
            }
            case "findIndex" -> {
                for (int i = 0; i < list.size(); i++) {
                    if (truthy(call(arg(args, 0), UNDEFINED, list.get(i), (double) i, list))) yield (double) i;
                }
                yield -1.0;
            }
            case "some" -> {
                for (int i = 0; i < list.size(); i++) {
                    if (truthy(call(arg(args, 0), UNDEFINED, list.get(i), (double) i, list))) yield true;
                }
                yield false;
            }
            case "every" -> {
                for (int i = 0; i < list.size(); i++) {
                    if (!truthy(call(arg(args, 0), UNDEFINED, list.get(i), (double) i, list))) yield false;
                }
                yield true;
            }
            case "forEach" -> {
                for (int i = 0; i < list.size(); i++)
                    call(arg(args, 0), UNDEFINED, list.get(i), (double) i, list);
                yield UNDEFINED;
            }
            case "reduce" -> {
                int start = 0;
                Object accumulator;
                if (args.length > 1) accumulator = args[1];
                else {
                    if (list.isEmpty()) throw new Error("Reduce of empty array with no initial value");
                    accumulator = list.get(0);
                    start = 1;
                }
                for (int i = start; i < list.size(); i++)
                    accumulator = call(arg(args, 0), UNDEFINED, accumulator, list.get(i), (double) i, list);
                yield accumulator;
            }
            case "slice" -> {
                int size = list.size();
                int start = args.length > 0 && args[0] != UNDEFINED ? clampIndex((int) toNumber(args[0]), size) : 0;
                int end = args.length > 1 && args[1] != UNDEFINED ? clampIndex((int) toNumber(args[1]), size) : size;
                List<Object> out = new ArrayList<>();
                for (int i = start; i < end; i++) out.add(list.get(i));
                yield out;
            }
            case "concat" -> {
                List<Object> out = new ArrayList<>(list);
                for (Object arg : args) {
                    if (arg instanceof List<?> nested) out.addAll(nested);
                    else out.add(arg);
                }
                yield out;
            }
            case "join" -> {
                String sep = args.length > 0 && args[0] != UNDEFINED ? stringify(args[0]) : ",";
                StringBuilder builder = new StringBuilder();
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) builder.append(sep);
                    Object item = list.get(i);
                    if (item != null && item != UNDEFINED) builder.append(stringify(item));
                }
                yield builder.toString();
            }
            case "push" -> {
                for (Object arg : args) list.add(arg);
                yield (double) list.size();
            }
            case "pop" -> list.isEmpty() ? UNDEFINED : list.remove(list.size() - 1);
            case "shift" -> list.isEmpty() ? UNDEFINED : list.remove(0);
            case "unshift" -> {
                for (int i = args.length - 1; i >= 0; i--) list.add(0, args[i]);
                yield (double) list.size();
            }
            case "includes" -> {
                boolean found = false;
                for (int i = 0; i < list.size(); i++) if (sameValueZero(list.get(i), arg(args, 0))) { found = true; break; }
                yield found;
            }
            case "indexOf" -> {
                int found = -1;
                for (int i = 0; i < list.size(); i++) if (strictEquals(list.get(i), arg(args, 0))) { found = i; break; }
                yield (double) found;
            }
            case "reverse" -> { java.util.Collections.reverse(list); yield list; }
            case "flat" -> {
                int depth = args.length > 0 && args[0] != UNDEFINED ? (int) toNumber(args[0]) : 1;
                List<Object> out = new ArrayList<>();
                flatten(list, depth, out);
                yield out;
            }
            case "flatMap" -> {
                List<Object> out = new ArrayList<>();
                for (int i = 0; i < list.size(); i++) {
                    Object mapped = call(arg(args, 0), UNDEFINED, list.get(i), (double) i, list);
                    if (mapped instanceof List<?> nested) out.addAll(nested);
                    else out.add(mapped);
                }
                yield out;
            }
            case "at" -> {
                int index = args.length > 0 ? (int) toNumber(args[0]) : 0;
                if (index < 0) index += list.size();
                yield index >= 0 && index < list.size() ? list.get(index) : UNDEFINED;
            }
            case "toString" -> {
                StringBuilder builder = new StringBuilder();
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0) builder.append(',');
                    Object item = list.get(i);
                    if (item != null && item != UNDEFINED) builder.append(stringify(item));
                }
                yield builder.toString();
            }
            default -> throw new Error("Unknown array method '" + name + "'");
        };
    }

    private static void flatten(List<Object> source, int depth, List<Object> out) {
        for (int i = 0; i < source.size(); i++) {
            Object item = source.get(i);
            if (depth > 0 && item instanceof List<?> nested) flatten(castList(nested), depth - 1, out);
            else out.add(item);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> castList(List<?> list) { return (List<Object>) list; }
    private static Object arg(Object[] args, int index) { return index < args.length ? args[index] : UNDEFINED; }

    private static int clampIndex(int index, int length) {
        if (index < 0) return Math.max(0, length + index);
        return Math.min(index, length);
    }

    static List<Object> sliceArray(Object source, int start, int end) {
        List<Object> out = new ArrayList<>();
        if (source instanceof List<?> list) {
            int from = Math.max(0, Math.min(start, list.size()));
            int to = Math.min(end, list.size());
            if (to > from) out.addAll(list.subList(from, to));
        } else if (source instanceof String text) {
            int from = Math.max(0, Math.min(start, text.length()));
            int to = Math.min(end, text.length());
            for (int i = from; i < to; i++) out.add(String.valueOf(text.charAt(i)));
        } else if (source != null && source.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(source);
            int from = Math.max(0, Math.min(start, length));
            int to = Math.min(end, length);
            for (int i = from; i < to; i++) out.add(java.lang.reflect.Array.get(source, i));
        }
        return out;
    }

    private static boolean sameValueZero(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y) return x.doubleValue() == y.doubleValue();
        return strictEquals(a, b);
    }

    public static boolean truthy(Object value) {
        if (value == null || value == UNDEFINED) return false;
        if (value instanceof Boolean b) return b;
        if (value instanceof Number n) {
            double d = n.doubleValue();
            return d != 0 && !Double.isNaN(d);
        }
        if (value instanceof java.math.BigInteger integer) return integer.signum() != 0;
        if (value instanceof String s) return !s.isEmpty();
        return true;
    }

    public static double toNumber(Object value) {
        if (value instanceof Number n) return n.doubleValue();
        if (value instanceof java.math.BigInteger integer) return integer.doubleValue();
        if (value instanceof Boolean b) return b ? 1 : 0;
        if (value == null) return 0;
        if (value == UNDEFINED) return Double.NaN;
        if (value instanceof String s) {
            String text = s.trim();
            if (text.isEmpty()) return 0;
            try { return Double.parseDouble(text); }
            catch (NumberFormatException failure) { return Double.NaN; }
        }
        return Double.NaN;
    }

    static String stringify(Object value) {
        if (value == null) return "null";
        if (value == UNDEFINED) return "undefined";
        if (value instanceof String s) return s;
        if (value instanceof Boolean b) return b ? "true" : "false";
        if (value instanceof Number n) {
            double d = n.doubleValue();
            if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 1e21) return Long.toString((long) d);
            return Double.toString(d);
        }
        if (value instanceof java.math.BigInteger integer) return integer.toString();
        if (value instanceof List<?> list) {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) out.append(',');
                Object item = list.get(i);
                if (item != null && item != UNDEFINED) out.append(stringify(item));
            }
            return out.toString();
        }
        if (value instanceof Map<?, ?> || value instanceof JsInstance || value instanceof JsClass) return "[object Object]";
        if (value instanceof JsRegExp regex) return regex.literal();
        if (value instanceof Throwable failure) return failure.getMessage() == null ? failure.toString() : failure.getMessage();
        return String.valueOf(value);
    }

    static java.math.BigInteger bigInteger(Object value) {
        if (value instanceof java.math.BigInteger integer) return integer;
        if (value instanceof Number number) {
            double d = number.doubleValue();
            if (!Double.isFinite(d) || d != Math.rint(d))
                throw new Error("Cannot convert non-integral number to BigInt: " + number);
            return java.math.BigDecimal.valueOf(d).toBigIntegerExact();
        }
        if (value instanceof Boolean bool) return bool ? java.math.BigInteger.ONE : java.math.BigInteger.ZERO;
        if (value instanceof String text) {
            try { return new java.math.BigInteger(text.trim()); }
            catch (NumberFormatException failure) { throw new Error("Cannot convert '" + text + "' to BigInt"); }
        }
        throw new Error("Cannot convert value to BigInt");
    }

    private static Object bigintBinary(int op, Object a, Object b) {
        java.math.BigInteger x = bigInteger(a), y = bigInteger(b);
        return switch (op) {
            case BIN_ADD -> x.add(y);
            case BIN_SUB -> x.subtract(y);
            case BIN_MUL -> x.multiply(y);
            case BIN_DIV -> { if (y.signum() == 0) throw new Error("Division by zero"); yield x.divide(y); }
            case BIN_MOD -> { if (y.signum() == 0) throw new Error("Division by zero"); yield x.remainder(y); }
            case BIN_BIT_AND -> x.and(y);
            case BIN_BIT_OR -> x.or(y);
            case BIN_BIT_XOR -> x.xor(y);
            case BIN_SHL -> x.shiftLeft(y.intValue());
            case BIN_SHR -> x.shiftRight(y.intValue());
            case BIN_USHR -> x.shiftRight(y.intValue());
            default -> null;
        };
    }

    private static int bigintCompare(int op, Object a, Object b) {
        java.math.BigInteger x = bigInteger(a), y = bigInteger(b);
        int cmp = x.compareTo(y);
        return switch (op) {
            case BIN_LT -> cmp < 0 ? -1 : 1;
            case BIN_LTE -> cmp <= 0 ? -1 : 1;
            case BIN_GT -> cmp > 0 ? -1 : 1;
            case BIN_GTE -> cmp >= 0 ? -1 : 1;
            default -> cmp;
        };
    }

    static int toInt32(Object value) {
        double d = toNumber(value);
        if (Double.isNaN(d) || Double.isInfinite(d)) return 0;
        return (int) (long) d;
    }

    static Object unary(int op, Object value) {
        return switch (op) {
            case UNARY_NOT -> !truthy(value);
            case UNARY_NEGATE -> value instanceof java.math.BigInteger integer ? integer.negate() : -toNumber(value);
            case UNARY_PLUS -> {
                if (value instanceof java.math.BigInteger) throw new Error("Cannot convert BigInt to number");
                yield toNumber(value);
            }
            case UNARY_BITNOT -> value instanceof java.math.BigInteger integer ? integer.not() : (double) ~toInt32(value);
            case UNARY_TYPEOF -> typeName(value);
            default -> throw new Error("Unknown unary opcode");
        };
    }

    static Object binary(int op, Object a, Object b) {
        if (a instanceof java.math.BigInteger || b instanceof java.math.BigInteger) {
            switch (op) {
                case BIN_ADD: if (!(a instanceof String) && !(b instanceof String)) return bigintBinary(op, a, b); break;
                case BIN_SUB, BIN_MUL, BIN_DIV, BIN_MOD, BIN_BIT_AND, BIN_BIT_OR, BIN_BIT_XOR, BIN_SHL, BIN_SHR, BIN_USHR:
                    return bigintBinary(op, a, b);
                case BIN_LT, BIN_LTE, BIN_GT, BIN_GTE:
                    return bigintCompare(op, a, b) < 0;
                case BIN_LOOSE_EQ, BIN_STRICT_EQ, BIN_LOOSE_NE, BIN_STRICT_NE: break;
                default: break;
            }
        }
        return switch (op) {
            case BIN_ADD -> a instanceof String || b instanceof String
                    ? stringify(a) + stringify(b) : toNumber(a) + toNumber(b);
            case BIN_SUB -> toNumber(a) - toNumber(b);
            case BIN_MUL -> toNumber(a) * toNumber(b);
            case BIN_DIV -> toNumber(a) / toNumber(b);
            case BIN_MOD -> toNumber(a) % toNumber(b);
            case BIN_LT -> a instanceof String x && b instanceof String y
                    ? x.compareTo(y) < 0 : toNumber(a) < toNumber(b);
            case BIN_LTE -> a instanceof String x && b instanceof String y
                    ? x.compareTo(y) <= 0 : toNumber(a) <= toNumber(b);
            case BIN_GT -> a instanceof String x && b instanceof String y
                    ? x.compareTo(y) > 0 : toNumber(a) > toNumber(b);
            case BIN_GTE -> a instanceof String x && b instanceof String y
                    ? x.compareTo(y) >= 0 : toNumber(a) >= toNumber(b);
            case BIN_LOOSE_EQ -> looseEquals(a, b);
            case BIN_LOOSE_NE -> !looseEquals(a, b);
            case BIN_STRICT_EQ -> strictEquals(a, b);
            case BIN_STRICT_NE -> !strictEquals(a, b);
            case BIN_BIT_AND -> (double) (toInt32(a) & toInt32(b));
            case BIN_BIT_OR -> (double) (toInt32(a) | toInt32(b));
            case BIN_BIT_XOR -> (double) (toInt32(a) ^ toInt32(b));
            case BIN_SHL -> (double) (toInt32(a) << (toInt32(b) & 31));
            case BIN_SHR -> (double) (toInt32(a) >> (toInt32(b) & 31));
            case BIN_USHR -> (double) (toInt32(a) >>> (toInt32(b) & 31));
            default -> throw new Error("Unknown binary opcode");
        };
    }



    static String typeName(Object value) {
        if (value == null) return "object";
        if (value == UNDEFINED) return "undefined";
        if (value instanceof Boolean) return "boolean";
        if (value instanceof Number) return "number";
        if (value instanceof java.math.BigInteger) return "bigint";
        if (value instanceof String) return "string";
        if (value instanceof Closure || value instanceof Callable) return "function";
        return "object";
    }

    static boolean strictEquals(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null || a == UNDEFINED || b == UNDEFINED) return false;
        if (a instanceof Number x && b instanceof Number y) return x.doubleValue() == y.doubleValue();
        if (a instanceof java.math.BigInteger x && b instanceof java.math.BigInteger y) return x.equals(y);
        if (a instanceof String x && b instanceof String y) return x.equals(y);
        if (a instanceof Boolean x && b instanceof Boolean y) return x.equals(y);
        return false;
    }

    static boolean looseEquals(Object a, Object b) {
        if (strictEquals(a, b)) return true;
        if ((a == null || a == UNDEFINED) && (b == null || b == UNDEFINED)) return true;
        if (a instanceof java.math.BigInteger || b instanceof java.math.BigInteger) {
            try { return bigInteger(a).compareTo(bigInteger(b)) == 0; }
            catch (RuntimeException ignored) { return false; }
        }
        if (a instanceof Number || b instanceof Number) {
            if (a instanceof String || b instanceof String) {
                double x = toNumber(a), y = toNumber(b);
                return !Double.isNaN(x) && x == y;
            }
        }
        return false;
    }

    static int instructionEnd(int[] code, int pc) {
        if (pc < 0 || pc >= code.length) throw new IllegalArgumentException("Invalid program counter");
        int opcode = code[pc];
        int next = pc + 1 + operandCount(opcode);
        if (opcode == REST_OBJECT) {
            if (next > code.length) throw new IllegalArgumentException("Truncated REST_OBJECT instruction");
            int count = code[pc + 1];
            if (count < 0 || pc + 2 + count > code.length) throw new IllegalArgumentException("Invalid REST_OBJECT operands");
            next = pc + 2 + count;
        }
        if (next > code.length) throw new IllegalArgumentException("Truncated program instruction");
        return next;
    }

    static int operandCount(int opcode) {
        return switch (opcode) {
            case PUSH_NULL, PUSH_UNDEFINED, PUSH_TRUE, PUSH_FALSE, POP, DUP, SWAP, NEW_OBJECT, NEW_ARRAY,
                 OBJECT_SET_INDEX, OBJECT_EXTEND, ARRAY_PUSH, ARRAY_EXTEND, GET_INDEX, SET_INDEX, RETURN,
                 EXPORT_DEFAULT, THROW, TRY_END -> 0;
            case PUSH_NUM, PUSH_STR, OBJECT_SET, GET_PROP, SET_PROP, UNARY, BINARY, JUMP, JUMP_IF_FALSE,
                 JUMP_IF_TRUE, JUMP_IF_NULLISH, JUMP_IF_NON_NULLISH, JUMP_IF_UNDEFINED, CALL, MAKE_CLOSURE,
                 IMPORT, EXPORT, REST_ARRAY, GET_GLOBAL, DELETE_PROP, REST_OBJECT, REST_ARGS,
                 CALL_SPREAD, CALL_METHOD_SPREAD, TRY_BEGIN -> 1;
            case LOAD_LOCAL, STORE_LOCAL, CALL_METHOD -> 2;
            default -> throw new IllegalArgumentException("Unknown program opcode: " + opcode);
        };
    }
}
