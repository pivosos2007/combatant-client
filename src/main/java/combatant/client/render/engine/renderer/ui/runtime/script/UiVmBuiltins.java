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
import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Host modules and language builtins for compiled UI programs. */
final class UiVmBuiltins {
    private static final Map<String, String> PROMOTED = promotedStyles();
    private static final Map<String, String> EVENT_ALIASES = Map.of(
            "onClick", "click", "onSecondaryClick", "secondaryClick", "onAuxiliaryClick", "auxiliaryClick",
            "onChange", "change", "onInput", "input", "onScroll", "scroll");
    private static final List<String> STRUCTURAL = List.of(
            "type", "key", "class", "className", "style", "props", "events", "meta", "children");
    private static final Map<String, Object> OBJECT_PROTOTYPE = objectPrototype();
    private static final Map<String, Object> ARRAY_PROTOTYPE = new LinkedHashMap<>();

    private UiVmBuiltins() { }

    static void install(UiVm vm, Map<String, Object> globals, Map<String, Object> externals) {
        Map<String, Object> math = new LinkedHashMap<>();
        math.put("PI", Math.PI);
        math.put("E", Math.E);
        math.put("min", callable((v, t, a) -> {
            double result = Double.POSITIVE_INFINITY;
            for (Object value : a) result = Math.min(result, UiVm.toNumber(value));
            return result;
        }));
        math.put("max", callable((v, t, a) -> {
            double result = Double.NEGATIVE_INFINITY;
            for (Object value : a) result = Math.max(result, UiVm.toNumber(value));
            return result;
        }));
        math.put("floor", callable((v, t, a) -> Math.floor(UiVm.toNumber(arg(a, 0)))));
        math.put("ceil", callable((v, t, a) -> Math.ceil(UiVm.toNumber(arg(a, 0)))));
        math.put("round", callable((v, t, a) -> jsRound(UiVm.toNumber(arg(a, 0)))));
        math.put("trunc", callable((v, t, a) -> UiVm.toNumber(arg(a, 0)) < 0
                ? Math.ceil(UiVm.toNumber(arg(a, 0))) : Math.floor(UiVm.toNumber(arg(a, 0)))));
        math.put("abs", callable((v, t, a) -> Math.abs(UiVm.toNumber(arg(a, 0)))));
        math.put("sign", callable((v, t, a) -> Math.signum(UiVm.toNumber(arg(a, 0)))));
        math.put("pow", callable((v, t, a) -> Math.pow(UiVm.toNumber(arg(a, 0)), UiVm.toNumber(arg(a, 1)))));
        math.put("sqrt", callable((v, t, a) -> Math.sqrt(UiVm.toNumber(arg(a, 0)))));
        math.put("fround", callable((v, t, a) -> (double) (float) UiVm.toNumber(arg(a, 0))));
        math.put("sin", callable((v, t, a) -> Math.sin(UiVm.toNumber(arg(a, 0)))));
        math.put("cos", callable((v, t, a) -> Math.cos(UiVm.toNumber(arg(a, 0)))));
        math.put("tan", callable((v, t, a) -> Math.tan(UiVm.toNumber(arg(a, 0)))));
        math.put("asin", callable((v, t, a) -> Math.asin(UiVm.toNumber(arg(a, 0)))));
        math.put("acos", callable((v, t, a) -> Math.acos(UiVm.toNumber(arg(a, 0)))));
        math.put("atan", callable((v, t, a) -> Math.atan(UiVm.toNumber(arg(a, 0)))));
        math.put("atan2", callable((v, t, a) -> Math.atan2(UiVm.toNumber(arg(a, 0)), UiVm.toNumber(arg(a, 1)))));
        math.put("log", callable((v, t, a) -> Math.log(UiVm.toNumber(arg(a, 0)))));
        math.put("log2", callable((v, t, a) -> Math.log(UiVm.toNumber(arg(a, 0))) / Math.log(2)));
        math.put("log10", callable((v, t, a) -> Math.log10(UiVm.toNumber(arg(a, 0)))));
        math.put("exp", callable((v, t, a) -> Math.exp(UiVm.toNumber(arg(a, 0)))));
        math.put("cbrt", callable((v, t, a) -> Math.cbrt(UiVm.toNumber(arg(a, 0)))));
        math.put("hypot", callable((v, t, a) -> {
            double sum = 0;
            for (Object value : a) { double d = UiVm.toNumber(value); sum += d * d; }
            return Math.sqrt(sum);
        }));
        globals.put("Math", math);

        Map<String, Object> number = new LinkedHashMap<>();
        number.put("parseInt", callable((v, t, a) -> parseInt(a)));
        number.put("parseFloat", callable((v, t, a) -> parseFloat(a)));
        number.put("isFinite", callable((v, t, a) -> Double.isFinite(UiVm.toNumber(arg(a, 0)))));
        number.put("isNaN", callable((v, t, a) -> Double.isNaN(UiVm.toNumber(arg(a, 0)))));
        number.put("isInteger", callable((v, t, a) -> {
            Object value = arg(a, 0);
            return value instanceof Number n && Double.isFinite(n.doubleValue()) && n.doubleValue() == Math.rint(n.doubleValue());
        }));
        number.put("MAX_SAFE_INTEGER", 9007199254740991d);
        number.put("MIN_SAFE_INTEGER", -9007199254740991d);
        number.put("isSafeInteger", callable((v, t, a) -> {
            Object value = arg(a, 0);
            return value instanceof Number n && Double.isFinite(n.doubleValue())
                    && n.doubleValue() == Math.rint(n.doubleValue())
                    && Math.abs(n.doubleValue()) <= 9007199254740991d;
        }));
        globals.put("Number", numberCallable(number));

        Map<String, Object> string = new LinkedHashMap<>();
        string.put("fromCharCode", callable((v, t, a) -> {
            StringBuilder builder = new StringBuilder();
            for (Object value : a) builder.append((char) UiVm.toInt32(value));
            return builder.toString();
        }));
        globals.put("String", stringCallable(string));
        globals.put("Boolean", callable((v, t, a) -> UiVm.truthy(arg(a, 0))));

        Map<String, Object> object = new LinkedHashMap<>();
        object.put("freeze", callable((v, t, a) -> arg(a, 0)));
        object.put("isFrozen", callable((v, t, a) -> arg(a, 0) instanceof Map<?, ?>));
        object.put("keys", callable((v, t, a) -> new ArrayList<>(mapOf(arg(a, 0)).keySet())));
        object.put("values", callable((v, t, a) -> new ArrayList<>(mapOf(arg(a, 0)).values())));
        object.put("entries", callable((v, t, a) -> {
            List<Object> out = new ArrayList<>();
            for (var entry : mapOf(arg(a, 0)).entrySet()) {
                List<Object> pair = new ArrayList<>(2);
                pair.add(entry.getKey());
                pair.add(entry.getValue());
                out.add(pair);
            }
            return out;
        }));
        object.put("hasOwn", callable((v, t, a) -> mapOf(arg(a, 0)).containsKey(v.keyString(arg(a, 1)))));
        object.put("create", callable((v, t, a) -> new LinkedHashMap<>()));
        object.put("getPrototypeOf", callable((v, t, a) -> {
            Object value = arg(a, 0);
            if (value == null || value == UiVm.UNDEFINED) return null;
            if (value instanceof List<?> || value instanceof Object[]) return ARRAY_PROTOTYPE;
            if (value instanceof Map<?, ?> || value instanceof UiVm.JsInstance || value instanceof UiVm.Callable
                    || value instanceof UiVm.Closure) return value == OBJECT_PROTOTYPE ? null : OBJECT_PROTOTYPE;
            return OBJECT_PROTOTYPE;
        }));
        object.put("getOwnPropertyDescriptor", callable((v, t, a) -> {
            Object target = arg(a, 0);
            String key = v.keyString(arg(a, 1));
            Map<?, ?> map = target instanceof Map<?, ?> raw ? raw : null;
            if (map == null || !map.containsKey(key)) return UiVm.UNDEFINED;
            Map<String, Object> descriptor = new LinkedHashMap<>();
            descriptor.put("value", map.get(key));
            descriptor.put("writable", true);
            descriptor.put("enumerable", true);
            descriptor.put("configurable", true);
            return descriptor;
        }));
        object.put("defineProperty", callable((v, t, a) -> {
            Object target = arg(a, 0);
            if (target instanceof Map<?, ?> raw) {
                Object descriptor = arg(a, 2);
                Object value = descriptor instanceof Map<?, ?> map ? map.get("value") : UiVm.UNDEFINED;
                @SuppressWarnings("unchecked") Map<Object, Object> map = (Map<Object, Object>) raw;
                map.put(v.keyString(arg(a, 1)), value);
            }
            return target;
        }));
        object.put("is", callable((v, t, a) -> {
            Object left = arg(a, 0), right = arg(a, 1);
            if (left instanceof Number x && right instanceof Number y) {
                if (Double.isNaN(x.doubleValue()) && Double.isNaN(y.doubleValue())) return true;
                return Double.doubleToRawLongBits(x.doubleValue()) == Double.doubleToRawLongBits(y.doubleValue());
            }
            return UiVm.strictEquals(left, right);
        }));
        object.put("assign", callable((v, t, a) -> {
            Map<String, Object> target = mapOf(arg(a, 0));
            for (int i = 1; i < a.length; i++) target.putAll(mapOf(a[i]));
            return target;
        }));
        object.put("fromEntries", callable((v, t, a) -> {
            Map<String, Object> out = new LinkedHashMap<>();
            Object source = arg(a, 0);
            if (source instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof List<?> pair && pair.size() >= 2)
                        out.put(v.keyString(pair.get(0)), pair.get(1));
                }
            }
            return out;
        }));
        object.put("prototype", OBJECT_PROTOTYPE);
        globals.put("Object", object);

        Map<String, Object> array = new LinkedHashMap<>();
        array.put("isArray", callable((v, t, a) -> arg(a, 0) instanceof List<?>));
        array.put("from", callable((v, t, a) -> {
            List<Object> out = new ArrayList<>();
            Object source = arg(a, 0);
            if (source instanceof Iterable<?> iterable) for (Object item : iterable) out.add(item);
            else if (source instanceof String text) for (int i = 0; i < text.length(); i++) out.add(String.valueOf(text.charAt(i)));
            if (a.length > 1 && (a[1] instanceof UiVm.Callable || a[1] instanceof UiVm.Closure)) {
                for (int i = 0; i < out.size(); i++) out.set(i, v.call(a[1], UiVm.UNDEFINED, out.get(i), (double) i));
            }
            return out;
        }));
        array.put("of", callable((v, t, a) -> new ArrayList<>(java.util.Arrays.asList(a))));
        globals.put("Array", new ModuleCallable(array, callable((v, t, a) -> {
            List<Object> out = new ArrayList<>();
            if (a.length == 1 && a[0] instanceof Number n && n.doubleValue() >= 0 && n.doubleValue() == Math.rint(n.doubleValue())) {
                int count = (int) n.doubleValue();
                for (int i = 0; i < count; i++) out.add(UiVm.UNDEFINED);
            } else {
                java.util.Collections.addAll(out, a);
            }
            return out;
        })));

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("stringify", callable((v, t, a) -> jsonStringify(arg(a, 0))));
        globals.put("JSON", json);

        Map<String, Object> console = new LinkedHashMap<>();
        for (String level : List.of("log", "info", "warn", "error", "debug", "trace")) {
            console.put(level, callable((v, t, a) -> UiVm.UNDEFINED));
        }
        globals.put("console", console);
        globals.put("undefined", UiVm.UNDEFINED);
        globals.put("NaN", Double.NaN);
        globals.put("Infinity", Double.POSITIVE_INFINITY);
        globals.put("parseInt", callable((v, t, a) -> parseInt(a)));
        globals.put("parseFloat", callable((v, t, a) -> parseFloat(a)));
        globals.put("isFinite", callable((v, t, a) -> Double.isFinite(UiVm.toNumber(arg(a, 0)))));
        globals.put("isNaN", callable((v, t, a) -> Double.isNaN(UiVm.toNumber(arg(a, 0)))));
        globals.put("__class", callable((v, t, a) -> UiVm.defineClass(a)));
        globals.put("__bigint", callable((v, t, a) -> UiVm.bigInteger(a.length > 0 ? a[0] : 0.0)));
        globals.put("__forInKeys", callable((v, t, a) -> forInKeys(arg(a, 0))));
        globals.put("__deleteIndex", callable((v, t, a) -> deleteIndex(v, arg(a, 0), arg(a, 1))));
        globals.put("__hasProperty", callable((v, t, a) -> hasProperty(arg(a, 1), v.keyString(arg(a, 0)))));
        globals.put("BigInt", callable((v, t, a) -> UiVm.bigInteger(a.length > 0 ? a[0] : 0.0)));
        globals.put("RegExp", callable((v, t, a) -> UiVm.newRegExp(a)));
        globals.put("Set", callable((v, t, a) -> new UiVm.JsSet(a.length > 0 ? a[0] : UiVm.UNDEFINED)));
        globals.put("Map", callable((v, t, a) -> new UiVm.JsMap(a.length > 0 ? a[0] : UiVm.UNDEFINED)));
        globals.put("WeakMap", callable((v, t, a) -> new UiVm.JsWeakMap()));
        globals.put("WeakSet", callable((v, t, a) -> new UiVm.JsWeakSet()));
        globals.put("Error", errorConstructor());
        globals.put("TypeError", errorConstructor());
        globals.put("RangeError", errorConstructor());
        Map<String, Object> reflect = new LinkedHashMap<>();
        reflect.put("apply", callable((v, t, a) -> {
            Object target = arg(a, 0), thisArg = arg(a, 1), arguments = arg(a, 2);
            return v.call(target, thisArg, arguments == null || arguments == UiVm.UNDEFINED
                    ? new Object[0] : UiVm.listView(arguments).toArray());
        }));
        reflect.put("ownKeys", callable((v, t, a) -> reflectOwnKeys(arg(a, 0))));
        reflect.put("get", callable((v, t, a) -> v.property(arg(a, 0), v.keyString(arg(a, 1)))));
        reflect.put("has", callable((v, t, a) -> hasProperty(arg(a, 0), v.keyString(arg(a, 1)))));
        globals.put("Reflect", reflect);
        Map<String, Object> symbol = new LinkedHashMap<>();
        symbol.put("iterator", "@@iterator");
        symbol.put("toStringTag", "@@toStringTag");
        java.util.concurrent.atomic.AtomicLong symbolIds = new java.util.concurrent.atomic.AtomicLong();
        globals.put("Symbol", new ModuleCallable(symbol, callable((v, t, a) ->
                "@@symbol:" + symbolIds.incrementAndGet())));
        globals.put("globalThis", globalThis());

        Map<String, Object> uiNamespace = new LinkedHashMap<>();
        uiNamespace.put("ui", uiModule(vm));
        Map<String, Object> animateNamespace = new LinkedHashMap<>();
        animateNamespace.put("animate", animateModule());
        Map<String, Object> themeEffectsNamespace = themeEffectsModule();
        Map<String, Object> paintNamespace = paintNamespace();
        externals.put("ui", uiNamespace);
        externals.put("animate", animateNamespace);
        externals.put("themeEffects", themeEffectsNamespace);
        externals.put("paint", paintNamespace);
        // Legacy script compatibility: the V8 host installs these API modules as globals too.
        globals.put("ui", uiNamespace.get("ui"));
        globals.put("animate", animateNamespace.get("animate"));
        globals.put("themeEffects", themeEffectsNamespace);
        globals.put("paint", paintNamespace.get("paint"));
        globals.put("color", paintNamespace.get("color"));
        // Compatibility aliases when a compiled module imports a canonical API resource.
        externals.put("combatant:api/ui.js", uiNamespace);
        externals.put("combatant:api/animate.js", animateNamespace);
        externals.put("combatant:api/theme-effects.js", themeEffectsNamespace);
        externals.put("combatant:api/paint.js", paintNamespace);
    }

    private static UiVm.Callable callable(UiVm.Callable callable) { return callable; }

    private static Object arg(Object[] args, int index) { return index < args.length ? args[index] : UiVm.UNDEFINED; }

    private static Object numberCallable(Map<String, Object> members) {
        // Number(x) is callable and also exposes static helpers through property lookup.
        UiVm.Callable call = (vm, thisArg, args) -> args.length == 0 ? 0.0 : UiVm.toNumber(args[0]);
        return new ModuleCallable(members, call);
    }

    private static Object stringCallable(Map<String, Object> members) {
        UiVm.Callable call = (vm, thisArg, args) -> args.length == 0 ? "" : UiVm.stringify(args[0]);
        return new ModuleCallable(members, call);
    }

    /** A callable object that also supports property access like a JS function with members. */
    static final class ModuleCallable implements UiVm.Callable {
        private final Map<String, Object> members;
        private final UiVm.Callable call;
        ModuleCallable(Map<String, Object> members, UiVm.Callable call) {
            this.members = members;
            this.call = call;
        }
        Map<String, Object> members() { return members; }
        @Override public Object call(UiVm vm, Object thisArg, Object[] args) { return call.call(vm, thisArg, args); }
    }

    static double jsRound(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return value;
        return Math.floor(value + 0.5);
    }

    private static double parseInt(Object[] args) {
        String text = UiVm.stringify(arg(args, 0)).trim();
        int radix = args.length > 1 && args[1] != UiVm.UNDEFINED ? (int) UiVm.toNumber(args[1]) : 10;
        boolean negative = text.startsWith("-");
        if (negative || text.startsWith("+")) text = text.substring(1);
        if (radix == 0) radix = 10;
        if (radix == 16 && text.startsWith("0x")) text = text.substring(2);
        int value = 0, digits = 0;
        for (int i = 0; i < text.length(); i++) {
            int digit = Character.digit(text.charAt(i), radix);
            if (digit < 0) break;
            value = value * radix + digit;
            digits++;
        }
        if (digits == 0) return Double.NaN;
        return negative ? -value : value;
    }

    private static double parseFloat(Object[] args) {
        String text = UiVm.stringify(arg(args, 0)).trim();
        int end = 0;
        boolean dot = false, exponent = false;
        while (end < text.length()) {
            char c = text.charAt(end);
            if (c >= '0' && c <= '9') { end++; continue; }
            if ((c == '+' || c == '-') && (end == 0 || text.charAt(end - 1) == 'e' || text.charAt(end - 1) == 'E')) { end++; continue; }
            if (c == '.' && !dot && !exponent) { dot = true; end++; continue; }
            if ((c == 'e' || c == 'E') && !exponent && end > 0) { exponent = true; end++; continue; }
            break;
        }
        if (end == 0) return Double.NaN;
        try { return Double.parseDouble(text.substring(0, end)); }
        catch (NumberFormatException failure) { return Double.NaN; }
    }

    private static Map<String, Object> mapOf(Object value) {
        if (value instanceof Map<?, ?> raw) {
            @SuppressWarnings("unchecked") Map<String, Object> map = (Map<String, Object>) raw;
            return map;
        }
        return Map.of();
    }

    private static String jsonStringify(Object value) {
        StringBuilder out = new StringBuilder();
        writeJson(out, value);
        return out.toString();
    }

    private static void writeJson(StringBuilder out, Object value) {
        if (value == null || value == UiVm.UNDEFINED) out.append("null");
        else if (value instanceof Boolean b) out.append(b);
        else if (value instanceof Number n) {
            if (!Double.isFinite(n.doubleValue())) out.append("null");
            else out.append(UiVm.stringify(n));
        } else if (value instanceof String s) {
            out.append('"');
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                switch (c) {
                    case '"' -> out.append("\\\"");
                    case '\\' -> out.append("\\\\");
                    case '\n' -> out.append("\\n");
                    case '\r' -> out.append("\\r");
                    case '\t' -> out.append("\\t");
                    default -> {
                        if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                        else out.append(c);
                    }
                }
            }
            out.append('"');
        } else if (value instanceof Map<?, ?> map) {
            out.append('{');
            boolean first = true;
            for (var entry : map.entrySet()) {
                if (!first) out.append(',');
                first = false;
                String key = String.valueOf(entry.getKey());
                writeJson(out, key);
                out.append(':');
                writeJson(out, entry.getValue());
            }
            out.append('}');
        } else if (value instanceof List<?> list) {
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) out.append(',');
                writeJson(out, list.get(i));
            }
            out.append(']');
        } else out.append("{}");
    }

    private static Map<String, String> promotedStyles() {
        Map<String, String> map = new LinkedHashMap<>();
        String[] keys = {
                "width", "height", "minWidth", "minHeight", "maxWidth", "maxHeight", "aspectRatio",
                "gridTemplateColumns", "gridTemplateRows", "gridRow", "gridColumn", "rowSpan", "columnSpan",
                "grow", "flexGrow", "shrink", "flexShrink", "flexBasis", "display", "flexDirection", "flexWrap",
                "padding", "paddingX", "paddingHorizontal", "paddingY", "paddingVertical", "paddingLeft", "paddingTop",
                "paddingRight", "paddingBottom", "margin", "marginX", "marginHorizontal", "marginY", "marginVertical",
                "marginLeft", "marginTop", "marginRight", "marginBottom", "gap", "lineGap", "position", "absolute",
                "left", "top", "right", "bottom", "align", "alignItems", "alignSelf", "justify", "justifyContent",
                "alignContent", "overflow", "fontSize", "lineHeight", "fontRole", "fontFamily", "fontWeight",
                "fontStyle", "textAlign", "maxTextWidth", "ellipsis", "whiteSpace", "overflowWrap", "maxLines",
                "textOverflow", "marquee", "layer", "zIndex", "layerClip", "translateX", "translateY", "scale",
                "transformOriginX", "transformOriginY"
        };
        for (String key : keys) map.put(key, key);
        map.put("x", "left");
        map.put("y", "top");
        map.put("align", "alignItems");
        map.put("justify", "justifyContent");
        return Map.copyOf(map);
    }

    private static Map<String, Object> uiModule(UiVm vm) {
        Map<String, Object> ui = new LinkedHashMap<>();
        for (String type : List.of("root", "panel", "row", "column", "stack", "text", "image", "svg", "shape",
                "connector", "vector", "path", "item", "button", "scroll", "spacer", "input", "input_text",
                "checkbox", "slider", "divider", "canvas")) {
            String canonical = type.replace('-', '_');
            ui.put(type, callable((v, thisArg, args) -> node(canonical, args)));
        }
        ui.put("node", callable((v, thisArg, args) -> {
            if (args.length == 0) throw new UiVm.Error("ui.node requires a type");
            String type = UiVm.stringify(args[0]).trim().replace('-', '_').toLowerCase(Locale.ROOT);
            Object[] rest = new Object[Math.max(0, args.length - 1)];
            System.arraycopy(args, 1, rest, 0, rest.length);
            return node(type, rest);
        }));
        ui.put("h", callable((v, thisArg, args) -> {
            if (args.length == 0) throw new UiVm.Error("ui.h requires a type");
            Object type = args[0];
            if (type == UI_FRAGMENT) {
                List<Object> children = new ArrayList<>();
                if (args.length > 1 && args[1] instanceof Map<?, ?> init && init.get("children") != null)
                    appendChildren(children, init.get("children"));
                for (int i = 2; i < args.length; i++) appendChildren(children, args[i]);
                return children;
            }
            if (type instanceof String text) {
                Object[] rest = new Object[Math.max(0, args.length - 1)];
                System.arraycopy(args, 1, rest, 0, rest.length);
                return node(text, rest);
            }
            throw new UiVm.Error("ui.h component functions are not supported in compiled scripts");
        }));
        ui.put("Fragment", UI_FRAGMENT);
        ui.put("fragment", callable((v, thisArg, args) -> {
            List<Object> out = new ArrayList<>();
            for (Object arg : args) appendChildren(out, arg);
            return out;
        }));
        ui.put("when", callable((v, thisArg, args) -> UiVm.truthy(arg(args, 0)) ? arg(args, 1) : UiVm.UNDEFINED));
        ui.put("num", callable((v, thisArg, args) -> {
            Object value = arg(args, 0);
            if (value instanceof Number n && Double.isFinite(n.doubleValue())) return n.doubleValue();
            return args.length > 1 && args[1] != UiVm.UNDEFINED ? UiVm.toNumber(args[1]) : 0.0;
        }));
        ui.put("str", callable((v, thisArg, args) -> {
            Object value = arg(args, 0);
            return value instanceof String s && !s.isEmpty() ? s
                    : args.length > 1 && args[1] != UiVm.UNDEFINED ? UiVm.stringify(args[1]) : "";
        }));
        ui.put("bool", callable((v, thisArg, args) -> arg(args, 0) instanceof Boolean b ? b : UiVm.truthy(arg(args, 1))));
        ui.put("clamp", callable((v, thisArg, args) -> {
            double value = numeric(arg(args, 0), numeric(arg(args, 1), 0));
            double min = args.length > 1 ? UiVm.toNumber(args[1]) : 0;
            double max = args.length > 2 ? UiVm.toNumber(args[2]) : 1;
            return Math.max(min, Math.min(max, value));
        }));
        ui.put("fmt", callable((v, thisArg, args) -> {
            double value = UiVm.toNumber(arg(args, 0));
            if (!Double.isFinite(value)) return args.length > 2 && args[2] != UiVm.UNDEFINED ? UiVm.stringify(args[2]) : "0";
            int digits = args.length > 1 && args[1] != UiVm.UNDEFINED
                    ? Math.max(0, Math.min(20, (int) UiVm.toNumber(args[1]))) : 2;
            return String.format(Locale.ROOT, "%." + digits + "f", value);
        }));
        ui.put("cls", callable((v, thisArg, args) -> {
            List<String> parts = new ArrayList<>();
            for (Object arg : args) if (UiVm.truthy(arg)) parts.add(UiVm.stringify(arg));
            return String.join(" ", parts);
        }));
        ui.put("style", callable((v, thisArg, args) -> mergeStyles(args)));
        ui.put("children", callable((v, thisArg, args) -> {
            List<Object> out = new ArrayList<>();
            for (Object arg : args) appendChildren(out, arg);
            return out;
        }));
        ui.put("inset", callable((v, thisArg, args) -> {
            Map<String, Object> source = arg(args, 0) instanceof Map<?, ?> ? mapOf(arg(args, 0)) : Map.of();
            Map<String, Object> style = new LinkedHashMap<>();
            style.put("position", "absolute");
            copyIfPresent(source, style, "left", 0.0);
            copyIfPresent(source, style, "top", 0.0);
            copyIfPresent(source, style, "right", null);
            copyIfPresent(source, style, "bottom", null);
            copyIfPresent(source, style, "width", null);
            copyIfPresent(source, style, "height", null);
            for (var entry : source.entrySet()) {
                if (List.of("left", "top", "right", "bottom", "width", "height").contains(entry.getKey())) continue;
                if (entry.getValue() != UiVm.UNDEFINED) style.put(entry.getKey(), entry.getValue());
            }
            return style;
        }));
        ui.put("absolute", callable((v, thisArg, args) -> absoluteStyle(
                args.length > 0 ? args[0] : 0.0, args.length > 1 ? args[1] : 0.0,
                args.length > 2 ? args[2] : 0.0, args.length > 3 ? args[3] : 0.0,
                args.length > 4 && args[4] instanceof Map<?, ?> extra ? extra : null)));
        ui.put("abs", callable((v, thisArg, args) -> {
            List<String> parts = new ArrayList<>(5);
            parts.add("absolute");
            parts.add("x-" + fmtValue(args.length > 0 ? args[0] : 0.0, 2, "0"));
            parts.add("y-" + fmtValue(args.length > 1 ? args[1] : 0.0, 2, "0"));
            parts.add("w-" + fmtValue(args.length > 2 ? args[2] : 0.0, 2, "0"));
            parts.add("h-" + fmtValue(args.length > 3 ? args[3] : 0.0, 2, "0"));
            if (args.length > 4) { Object extra = args[4]; if (UiVm.truthy(extra)) parts.add(UiVm.stringify(extra)); }
            return String.join(" ", parts);
        }));
        ui.put("prop", callable((v, thisArg, args) -> propValue(v, arg(args, 0), UiVm.stringify(arg(args, 1)), arg(args, 2))));
        ui.put("arr", callable((v, thisArg, args) -> {
            Object value = arg(args, 0);
            if (value == null || value == UiVm.UNDEFINED) return new ArrayList<>();
            if (value instanceof List<?> list) return new ArrayList<>(list);
            if (value instanceof Iterable<?> iterable) {
                List<Object> out = new ArrayList<>();
                for (Object item : iterable) out.add(item);
                return out;
            }
            if (value instanceof Object[] array) return new ArrayList<>(java.util.Arrays.asList(array));
            return new ArrayList<>();
        }));
        ui.put("corner", cornerModule());
        ui.put("color", uiColorModule());
        ui.put("clip", callable((v, thisArg, args) -> {
            Map<String, Object> init = firstMap(args);
            Object style = init.get("style");
            Map<String, Object> merged = absoluteStyle(init.get("x"), init.get("y"), init.get("w"), init.get("h"), null);
            merged.put("overflow", "hidden");
            if (style instanceof Map<?, ?> extra) for (var e : extra.entrySet()) if (e.getValue() != UiVm.UNDEFINED) merged.put(String.valueOf(e.getKey()), e.getValue());
            init.put("style", merged);
            return nodeImpl("stack", new Object[]{init});
        }));
        ui.put("plot", callable((v, thisArg, args) -> {
            Map<String, Object> init = copyMap(args.length > 0 && args[0] instanceof Map<?, ?> raw ? raw : Map.of());
            List<Object> xDomain = listOrEmpty(init.remove("xDomain"));
            List<Object> yDomain = listOrEmpty(init.remove("yDomain"));
            if (xDomain.size() < 2) xDomain = List.of(0.0, 1.0);
            if (yDomain.size() < 2) yDomain = List.of(0.0, 1.0);
            double minX = numOr(xDomain.get(0), 0);
            double maxX = numOr(xDomain.get(1), minX + 1);
            double minY = numOr(yDomain.get(0), 0);
            double maxY = numOr(yDomain.get(1), minY + 1);
            Object viewBox = init.get("viewBox");
            if (viewBox == null || viewBox == UiVm.UNDEFINED) {
                viewBox = new ArrayList<>(List.of(minX, minY, Math.max(1e-9, maxX - minX), Math.max(1e-9, maxY - minY)));
            }
            if (!init.containsKey("yAxis") || init.get("yAxis") == UiVm.UNDEFINED) init.put("yAxis", "up");
            if (!init.containsKey("preserveAspectRatio") || init.get("preserveAspectRatio") == UiVm.UNDEFINED)
                init.put("preserveAspectRatio", "none");
            init.put("viewBox", viewBox);
            Object[] nodeArgs = new Object[Math.max(1, args.length)];
            nodeArgs[0] = init;
            for (int i = 1; i < args.length; i++) nodeArgs[i] = args[i];
            return nodeImpl("vector", nodeArgs);
        }));
        ui.put("line", callable((v, thisArg, args) -> {
            Map<String, Object> init = firstMap(args);
            if (!init.containsKey("points") || init.get("points") == UiVm.UNDEFINED) {
                Object x1 = init.get("x1"), y1 = init.get("y1"), x2 = init.get("x2"), y2 = init.get("y2");
                if (x1 instanceof Number a && y1 instanceof Number b && x2 instanceof Number c && y2 instanceof Number d) {
                    init.put("points", new ArrayList<>(List.of(a, b, c, d)));
                }
            }
            init.put("curve", "linear");
            if (!init.containsKey("strokeWidth") || init.get("strokeWidth") == UiVm.UNDEFINED) init.put("strokeWidth", 1.0);
            return nodeImpl("path", new Object[]{init});
        }));
        ui.put("polyline", callable((v, thisArg, args) -> {
            Map<String, Object> init = firstMap(args);
            init.put("curve", "linear");
            if (!init.containsKey("strokeWidth") || init.get("strokeWidth") == UiVm.UNDEFINED) init.put("strokeWidth", 1.0);
            return nodeImpl("path", new Object[]{init});
        }));
        ui.put("spline", callable((v, thisArg, args) -> {
            Map<String, Object> init = firstMap(args);
            init.put("curve", "spline");
            if (!init.containsKey("strokeWidth") || init.get("strokeWidth") == UiVm.UNDEFINED) init.put("strokeWidth", 1.0);
            return nodeImpl("path", new Object[]{init});
        }));
        ui.put("area", callable((v, thisArg, args) -> {
            Map<String, Object> init = firstMap(args);
            if (!init.containsKey("curve") || init.get("curve") == UiVm.UNDEFINED) init.put("curve", "linear");
            if (!init.containsKey("area") || init.get("area") == UiVm.UNDEFINED) init.put("area", true);
            if (!init.containsKey("strokeWidth") || init.get("strokeWidth") == UiVm.UNDEFINED) init.put("strokeWidth", 1.0);
            return nodeImpl("path", new Object[]{init});
        }));
        ui.put("roundedRect", callable((v, thisArg, args) -> roundedRect(args)));
        ui.put("roundedGradient", callable((v, thisArg, args) -> roundedGradient(args)));
        ui.put("roundedGradientQuad", callable((v, thisArg, args) -> roundedGradientQuad(args)));
        ui.put("roundedStrokeGradient", callable((v, thisArg, args) -> roundedStrokeGradient(args)));
        ui.put("roundedShadow", callable((v, thisArg, args) -> roundedEffect(args, "rounded-shadow", "softness", 8.0, "spread", 12.0)));
        ui.put("roundedGlow", callable((v, thisArg, args) -> roundedEffect(args, "rounded-glow", "softness", 0.0, "glow", 8.0)));
        ui.put("roundedSoftShadow", callable((v, thisArg, args) -> roundedEffect(args, "rounded-soft-shadow", "blur", 8.0, "innerAlpha", 0.18)));
        ui.put("radialGlow", callable((v, thisArg, args) -> {
            Object[] a = args.length > 0 ? args : new Object[]{Map.of()};
            Map<String, Object> init = firstMap(a);
            double x = numOr(init.get("x"), 0), y = numOr(init.get("y"), 0), w = numOr(init.get("w"), 0), h = numOr(init.get("h"), 0);
            Map<String, Object> out = copyMap(init);
            Map<String, Object> rest = removeKeys(out, "key", "x", "y", "w", "h", "radius", "r", "glowRadius", "cx", "cy", "color", "class", "style");
            out.clear();
            putPresent(out, "key", init.get("key"));
            out.put("shape", "radial-glow-masked");
            putPresent(out, "class", valueOr(init.get("class"), ""));
            out.put("style", absoluteStyle(x, y, w, h, styleMap(init.get("style"))));
            putPresent(out, "radius", choice(init.get("r"), init.get("radius"), 0.0));
            putPresent(out, "glowRadius", valueOr(init.get("glowRadius"), 32.0));
            putPresent(out, "cx", valueOr(init.get("cx"), w * 0.5));
            putPresent(out, "cy", valueOr(init.get("cy"), h * 0.5));
            Object color = valueOr(init.get("color"), "#00000000");
            putPresent(out, "color", color);
            putPresent(out, "fill", color);
            out.putAll(rest);
            return nodeImpl("shape", new Object[]{out});
        }));
        ui.put("clippedText", callable((v, thisArg, args) -> clippedText(args)));
        ui.put("modify", callable((v, thisArg, args) -> {
            Object node = arg(args, 0);
            for (int i = 1; i < args.length; i++) {
                Object modifier = args[i];
                if (!(modifier instanceof UiVm.Callable || modifier instanceof UiVm.Closure))
                    throw new UiVm.Error("UI modifiers must be functions");
                Object beforeType = node instanceof Map<?, ?> map ? map.get("type") : null;
                Object beforeKey = node instanceof Map<?, ?> map ? map.get("key") : null;
                Object next = v.call(modifier, UiVm.UNDEFINED, new Object[] { node });
                if (!(next instanceof Map<?, ?> map))
                    throw new UiVm.Error("UI modifier must return a node");
                if (beforeType != null && !beforeType.equals(map.get("type")) || beforeKey != null && !beforeKey.equals(map.get("key")))
                    throw new UiVm.Error("UI modifier must preserve root type and identity");
                node = next;
            }
            return node;
        }));
        return ui;
    }

    private static final Object UI_FRAGMENT = new Object();

    private static Map<String, Object> objectPrototype() {
        Map<String, Object> prototype = new LinkedHashMap<>();
        prototype.put("hasOwnProperty", callable((v, t, a) -> {
            String key = v.keyString(arg(a, 0));
            if (t instanceof Map<?, ?> map) return map.containsKey(key);
            if (t instanceof UiVm.JsInstance instance) return instance.fields.containsKey(key);
            if (t instanceof List<?> list) {
                if ("length".equals(key)) return true;
                try { int index = Integer.parseInt(key); return index >= 0 && index < list.size(); }
                catch (NumberFormatException failure) { return false; }
            }
            return false;
        }));
        prototype.put("toString", callable((v, t, a) -> "[object Object]"));
        prototype.put("valueOf", callable((v, t, a) -> t));
        prototype.put("constructor", callable((v, t, a) -> t));
        return prototype;
    }

    private static UiVm.Callable errorConstructor() {
        return callable((v, t, a) -> new UiVm.Error(a.length > 0 && a[0] != UiVm.UNDEFINED
                ? UiVm.stringify(a[0]) : ""));
    }

    private static Map<String, Object> globalThis() {
        Map<String, Object> root = new LinkedHashMap<>();
        Object contract = jsonValue(JsonParser.parseString(UiAuthoringContract.rawJson()));
        root.put("__combatant_ui_contract", contract);
        root.put("__combatant_ui_validation", UiRuntimeValidation.enabled());
        return root;
    }

    private static Object jsonValue(JsonElement element) {
        if (element == null || element.isJsonNull()) return null;
        if (element.isJsonPrimitive()) {
            var primitive = element.getAsJsonPrimitive();
            if (primitive.isBoolean()) return primitive.getAsBoolean();
            if (primitive.isNumber()) return primitive.getAsDouble();
            return primitive.getAsString();
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            List<Object> out = new ArrayList<>(array.size());
            for (JsonElement item : array) out.add(jsonValue(item));
            return out;
        }
        JsonObject object = element.getAsJsonObject();
        Map<String, Object> out = new LinkedHashMap<>();
        for (var entry : object.entrySet()) out.put(entry.getKey(), jsonValue(entry.getValue()));
        return out;
    }

    private static List<Object> forInKeys(Object value) {
        List<Object> out = new ArrayList<>();
        if (value == null || value == UiVm.UNDEFINED) return out;
        if (value instanceof Map<?, ?> map) {
            for (Object key : map.keySet()) out.add(String.valueOf(key));
            return out;
        }
        if (value instanceof UiVm.JsInstance instance) {
            out.addAll(instance.fields.keySet());
            return out;
        }
        if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) out.add(Integer.toString(i));
            return out;
        }
        if (value instanceof Object[] array) {
            for (int i = 0; i < array.length; i++) out.add(Integer.toString(i));
            return out;
        }
        if (value instanceof String text) {
            for (int i = 0; i < text.length(); i++) out.add(Integer.toString(i));
            return out;
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Object deleteIndex(UiVm vm, Object target, Object key) {
        if (target instanceof Map<?, ?> map) {
            ((Map<Object, Object>) map).remove(vm.keyString(key));
            return Boolean.TRUE;
        }
        if (target instanceof UiVm.JsInstance instance) {
            instance.fields.remove(vm.keyString(key));
            return Boolean.TRUE;
        }
        if (target instanceof List<?> list) {
            try {
                int index = Integer.parseInt(vm.keyString(key));
                if (index >= 0 && index < list.size()) ((List<Object>) list).set(index, UiVm.UNDEFINED);
            } catch (NumberFormatException ignored) {
            }
            return Boolean.TRUE;
        }
        return Boolean.TRUE;
    }

    private static boolean hasProperty(Object target, String key) {
        if (target == null || target == UiVm.UNDEFINED) return false;
        if (target instanceof Map<?, ?> map) return map.containsKey(key) || OBJECT_PROTOTYPE.containsKey(key);
        if (target instanceof UiVm.JsInstance instance)
            return instance.fields.containsKey(key) || instance.cls.findMethod(key) != null;
        if (target instanceof List<?> list) {
            if ("length".equals(key)) return true;
            try { int index = Integer.parseInt(key); return index >= 0 && index < list.size(); }
            catch (NumberFormatException failure) { return false; }
        }
        if (target instanceof UiVmBuiltins.ModuleCallable callable) return callable.members().containsKey(key);
        if (target instanceof String text) return "length".equals(key);
        return OBJECT_PROTOTYPE.containsKey(key);
    }

    private static List<Object> reflectOwnKeys(Object value) {
        List<Object> out = new ArrayList<>();
        if (value instanceof Map<?, ?> map) {
            for (Object key : map.keySet()) out.add(String.valueOf(key));
        } else if (value instanceof UiVm.JsInstance instance) {
            out.addAll(instance.fields.keySet());
        } else if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) out.add(Integer.toString(i));
        }
        return out;
    }

    private static Map<String, Object> absoluteStyle(Object x, Object y, Object w, Object h, Map<?, ?> extra) {
        Map<String, Object> style = new LinkedHashMap<>();
        style.put("position", "absolute");
        style.put("left", x);
        style.put("top", y);
        style.put("width", w);
        style.put("height", h);
        if (extra != null) {
            for (var entry : extra.entrySet()) {
                if (entry.getValue() != UiVm.UNDEFINED) style.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return style;
    }

    private static String fmtValue(Object value, int digits, String fallback) {
        double number = UiVm.toNumber(value);
        if (!Double.isFinite(number)) return fallback;
        return String.format(Locale.ROOT, "%." + Math.max(0, Math.min(20, digits)) + "f", number);
    }

    private static Map<?, ?> styleMap(Object value) {
        return value instanceof Map<?, ?> map ? map : null;
    }

    private static Object argOrNull(Object[] args, int index) {
        return index >= 0 && index < args.length ? args[index] : null;
    }

    private static Object valueOr(Object value, Object fallback) {
        return value == null || value == UiVm.UNDEFINED ? fallback : value;
    }

    private static Object choice(Object first, Object second, Object fallback) {
        if (first != null && first != UiVm.UNDEFINED) return first;
        if (second != null && second != UiVm.UNDEFINED) return second;
        return fallback;
    }

    private static double numOr(Object value, double fallback) {
        return value instanceof Number n && Double.isFinite(n.doubleValue()) ? n.doubleValue() : fallback;
    }

    private static Map<String, Object> copyMap(Map<?, ?> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw != null) for (var entry : raw.entrySet()) out.put(String.valueOf(entry.getKey()), entry.getValue());
        return out;
    }

    private static Map<String, Object> firstMap(Object[] args) {
        return args != null && args.length > 0 && args[0] instanceof Map<?, ?> raw ? copyMap(raw) : new LinkedHashMap<>();
    }

    private static Map<String, Object> removeKeys(Map<String, Object> map, String... keys) {
        Map<String, Object> rest = new LinkedHashMap<>(map);
        for (String key : keys) rest.remove(key);
        return rest;
    }

    private static void putPresent(Map<String, Object> target, String key, Object value) {
        if (value != null && value != UiVm.UNDEFINED) target.put(key, value);
    }

    private static List<Object> listOrEmpty(Object value) {
        if (value instanceof List<?> list) {
            @SuppressWarnings("unchecked") List<Object> raw = (List<Object>) list;
            return raw;
        }
        if (value instanceof Object[] array) return new ArrayList<>(java.util.Arrays.asList(array));
        return new ArrayList<>();
    }

    private static String stringOr(Object value, String fallback) {
        return value instanceof String text && !text.isEmpty() ? text : fallback;
    }

    private static Object propValue(UiVm vm, Object value, String key, Object fallback) {
        if (value == null || value == UiVm.UNDEFINED) return fallback;
        try {
            Object direct = vm.property(value, key);
            if (direct != null && direct != UiVm.UNDEFINED) return direct;
        } catch (RuntimeException ignored) {
        }
        try {
            Object direct = vm.callMethod(value, "get", new Object[]{key});
            if (direct != null && direct != UiVm.UNDEFINED) return direct;
        } catch (RuntimeException ignored) {
        }
        return fallback;
    }

    private static Map<String, Object> cornerModule() {
        Map<String, Object> corner = new LinkedHashMap<>();
        corner.put("square", callable((v, t, a) -> new LinkedHashMap<>(Map.of("kind", "square"))));
        corner.put("rounded", callable((v, t, a) -> {
            Object radius = argsOrValue(a, 0, 0.0);
            Object radiusY = a.length > 1 ? a[1] : radius;
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("kind", "rounded");
            out.put("radius", radius);
            out.put("radiusX", radius);
            out.put("radiusY", radiusY);
            return out;
        }));
        corner.put("chamfered", callable((v, t, a) -> {
            Object cut = argsOrValue(a, 0, 0.0);
            Object cutY = a.length > 1 ? a[1] : cut;
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("kind", "chamfered");
            out.put("cut", cut);
            out.put("cutX", cut);
            out.put("cutY", cutY);
            return out;
        }));
        corner.put("concave", callable((v, t, a) -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("kind", "concave");
            out.put("radius", argsOrValue(a, 0, 0.0));
            return out;
        }));
        corner.put("all", callable((v, t, a) -> {
            Object c = arg(a, 0);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("tl", c); out.put("tr", c); out.put("br", c); out.put("bl", c);
            return out;
        }));
        corner.put("mixed", callable((v, t, a) -> {
            Object tl = arg(a, 0);
            Object tr = a.length > 1 ? a[1] : tl;
            Object br = a.length > 2 ? a[2] : tr;
            Object bl = a.length > 3 ? a[3] : tl;
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("tl", tl); out.put("tr", tr); out.put("br", br); out.put("bl", bl);
            return out;
        }));
        return corner;
    }

    private static Object argsOrValue(Object[] args, int index, Object fallback) {
        return index < args.length && args[index] != UiVm.UNDEFINED ? args[index] : fallback;
    }

    private static Map<String, Object> uiColorModule() {
        Map<String, Object> color = new LinkedHashMap<>();
        color.put("get", callable((v, t, a) ->
                stringOr(propValue(v, arg(a, 0), UiVm.stringify(arg(a, 1)), arg(a, 2)), stringOr(arg(a, 2), "#00000000"))));
        color.put("alpha", callable((v, t, a) -> {
            String src = stringOr(arg(a, 0), "#00000000");
            if (!src.startsWith("#") || src.length() != 9) return src;
            try {
                long raw = Long.parseLong(src.substring(1), 16);
                double amount = a.length > 1 && a[1] != UiVm.UNDEFINED ? UiVm.toNumber(a[1]) : 1.0;
                amount = Math.max(0, Math.min(1, amount));
                long nextA = Math.max(0, Math.min(255, Math.round(((raw >>> 24) & 255) * amount)));
                return String.format(Locale.ROOT, "#%08X", ((nextA << 24) | (raw & 0x00ffffffL)) & 0xffffffffL);
            } catch (NumberFormatException failure) {
                return src;
            }
        }));
        color.put("opacity", callable((v, t, a) -> {
            String src = stringOr(arg(a, 0), "#FFFFFFFF");
            if (!src.startsWith("#") || src.length() != 9) return a.length > 1 ? UiVm.toNumber(a[1]) : 1.0;
            try {
                long raw = Long.parseLong(src.substring(1), 16);
                return ((raw >>> 24) & 255) / 255.0;
            } catch (NumberFormatException failure) {
                return a.length > 1 ? UiVm.toNumber(a[1]) : 1.0;
            }
        }));
        return color;
    }

    private static Object roundedRect(Object[] args) {
        Map<String, Object> src = firstMap(args);
        double x = numOr(src.get("x"), 0), y = numOr(src.get("y"), 0);
        double w = numOr(src.get("w"), 0), h = numOr(src.get("h"), 0);
        Map<String, Object> out = new LinkedHashMap<>();
        putPresent(out, "key", src.get("key"));
        out.put("shape", "rounded");
        putPresent(out, "class", valueOr(src.get("class"), ""));
        out.put("style", absoluteStyle(x, y, w, h, styleMap(src.get("style"))));
        putPresent(out, "radius", choice(src.get("r"), src.get("radius"), 0.0));
        putPresent(out, "fill", src.get("fill"));
        putPresent(out, "stroke", src.get("stroke"));
        putPresent(out, "strokeWidth", valueOr(src.get("strokeWidth"), 0.0));
        out.putAll(removeKeys(src, "key", "x", "y", "w", "h", "radius", "r", "fill", "stroke", "strokeWidth", "class", "style"));
        return nodeImpl("shape", new Object[]{out});
    }

    private static Object roundedGradient(Object[] args) {
        Map<String, Object> src = firstMap(args);
        double x = numOr(src.get("x"), 0), y = numOr(src.get("y"), 0);
        double w = numOr(src.get("w"), 0), h = numOr(src.get("h"), 0);
        Map<String, Object> out = new LinkedHashMap<>();
        putPresent(out, "key", src.get("key"));
        out.put("shape", "rounded-gradient");
        putPresent(out, "class", valueOr(src.get("class"), ""));
        out.put("style", absoluteStyle(x, y, w, h, styleMap(src.get("style"))));
        putPresent(out, "radius", choice(src.get("r"), src.get("radius"), 0.0));
        putPresent(out, "startColor", src.get("startColor"));
        putPresent(out, "endColor", src.get("endColor"));
        putPresent(out, "angle", valueOr(src.get("angle"), 90.0));
        out.putAll(removeKeys(src, "key", "x", "y", "w", "h", "radius", "r", "startColor", "endColor", "angle", "class", "style"));
        return nodeImpl("shape", new Object[]{out});
    }

    private static Object roundedGradientQuad(Object[] args) {
        Map<String, Object> src = firstMap(args);
        double x = numOr(src.get("x"), 0), y = numOr(src.get("y"), 0);
        double w = numOr(src.get("w"), 0), h = numOr(src.get("h"), 0);
        Map<String, Object> out = new LinkedHashMap<>();
        putPresent(out, "key", src.get("key"));
        out.put("shape", "rounded-gradient-quad");
        putPresent(out, "class", valueOr(src.get("class"), ""));
        out.put("style", absoluteStyle(x, y, w, h, styleMap(src.get("style"))));
        putPresent(out, "radius", choice(src.get("r"), src.get("radius"), 0.0));
        putPresent(out, "topLeftColor", src.get("topLeftColor"));
        putPresent(out, "topRightColor", src.get("topRightColor"));
        putPresent(out, "bottomRightColor", src.get("bottomRightColor"));
        putPresent(out, "bottomLeftColor", src.get("bottomLeftColor"));
        out.putAll(removeKeys(src, "key", "x", "y", "w", "h", "radius", "r",
                "topLeftColor", "topRightColor", "bottomRightColor", "bottomLeftColor", "class", "style"));
        return nodeImpl("shape", new Object[]{out});
    }

    private static Object roundedStrokeGradient(Object[] args) {
        Map<String, Object> src = firstMap(args);
        double x = numOr(src.get("x"), 0), y = numOr(src.get("y"), 0);
        double w = numOr(src.get("w"), 0), h = numOr(src.get("h"), 0);
        Map<String, Object> out = new LinkedHashMap<>();
        putPresent(out, "key", src.get("key"));
        out.put("shape", "rounded-stroke-gradient");
        putPresent(out, "class", valueOr(src.get("class"), ""));
        out.put("style", absoluteStyle(x, y, w, h, styleMap(src.get("style"))));
        putPresent(out, "radius", choice(src.get("r"), src.get("radius"), 0.0));
        putPresent(out, "thickness", valueOr(src.get("thickness"), 1.0));
        putPresent(out, "startColor", src.get("startColor"));
        putPresent(out, "endColor", src.get("endColor"));
        putPresent(out, "angle", valueOr(src.get("angle"), 90.0));
        out.putAll(removeKeys(src, "key", "x", "y", "w", "h", "radius", "r", "thickness",
                "startColor", "endColor", "angle", "class", "style"));
        return nodeImpl("shape", new Object[]{out});
    }

    private static Object roundedEffect(Object[] args, String shape, String paramA, double defaultA,
                                        String paramB, double defaultB) {
        Map<String, Object> src = firstMap(args);
        double x = numOr(src.get("x"), 0), y = numOr(src.get("y"), 0);
        double w = numOr(src.get("w"), 0), h = numOr(src.get("h"), 0);
        Object color = valueOr(src.get("color"), "#00000000");
        Map<String, Object> out = new LinkedHashMap<>();
        putPresent(out, "key", src.get("key"));
        out.put("shape", shape);
        putPresent(out, "class", valueOr(src.get("class"), ""));
        out.put("style", absoluteStyle(x, y, w, h, styleMap(src.get("style"))));
        putPresent(out, "radius", choice(src.get("r"), src.get("radius"), 0.0));
        putPresent(out, paramA, valueOr(src.get(paramA), defaultA));
        putPresent(out, paramB, valueOr(src.get(paramB), defaultB));
        putPresent(out, "color", color);
        putPresent(out, "fill", color);
        out.putAll(removeKeys(src, "key", "x", "y", "w", "h", "radius", "r", "color", "class", "style", paramA, paramB));
        return nodeImpl("shape", new Object[]{out});
    }

    private static Object clippedText(Object[] args) {
        Map<String, Object> src = firstMap(args);
        String key = stringOr(src.get("key"), "");
        Object textValue = src.get("text");
        String text = textValue instanceof String s ? s : textValue == null || textValue == UiVm.UNDEFINED ? "" : UiVm.stringify(textValue);
        double x = numOr(src.get("x"), 0), y = numOr(src.get("y"), 0);
        double w = numOr(src.get("w"), 0), h = numOr(src.get("h"), 0);
        double safeW = Math.max(0, w);
        double measured = numOr(src.get("measuredWidth"), safeW);
        double fadeW = numOr(src.get("fadeWidth"), 16);
        boolean overflow = measured > safeW + 1;
        double scrollTime = numOr(src.get("scrollTime"), 0);
        double scrollDelay = numOr(src.get("scrollDelay"), 1.0);
        double scrollSpeed = numOr(src.get("scrollSpeed"), 18);
        double offset = overflow
                ? Math.min(Math.max(0, measured - Math.max(0, safeW - fadeW * 0.35)),
                        Math.max(0, scrollTime - scrollDelay) * scrollSpeed)
                : 0;
        boolean centered = Boolean.TRUE.equals(src.get("centerWhenFits")) && !overflow;
        boolean fade = Boolean.TRUE.equals(src.get("fade")) && overflow;

        Map<String, Object> textInit = new LinkedHashMap<>();
        textInit.put("key", key);
        textInit.put("text", text);
        textInit.put("color", valueOr(src.get("color"), ""));
        textInit.put("class", valueOr(src.get("textClass"), ""));
        Map<String, Object> center = centered ? Map.of("textAlign", "center") : null;
        textInit.put("style", absoluteStyle(0, 0, safeW, h, center));
        textInit.put("textOffsetX", -offset);
        textInit.put("textFade", fade);
        textInit.put("fadeLeft", offset > 0.5 ? fadeW : 0);
        textInit.put("fadeRight", fade ? fadeW : 0);
        Map<String, Object> clip = new LinkedHashMap<>();
        clip.put("key", key + ":clip");
        clip.put("style", absoluteStyle(x, y, safeW, h, Map.of("overflow", "hidden")));
        List<Object> children = new ArrayList<>();
        children.add(nodeImpl("text", new Object[]{textInit}));
        clip.put("children", children);
        return nodeImpl("stack", new Object[]{clip});
    }

    private static void copyIfPresent(Map<String, Object> source, Map<String, Object> target, String key, Object fallback) {
        Object value = source.get(key);
        if (value == null && !source.containsKey(key)) value = fallback;
        if (value != null && value != UiVm.UNDEFINED) target.put(key, value);
    }

    private static double numeric(Object value, double fallback) {
        return value instanceof Number n && Double.isFinite(n.doubleValue()) ? n.doubleValue() : fallback;
    }

    private static Map<String, Object> mergeStyles(Object[] parts) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Object part : parts) {
            if (part instanceof Map<?, ?> map) {
                for (var entry : map.entrySet()) {
                    if (entry.getValue() != UiVm.UNDEFINED) out.put(String.valueOf(entry.getKey()), entry.getValue());
                }
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Object sanitize(Object value) {
        if (value == UiVm.UNDEFINED) return null;
        if (value instanceof Map<?, ?> raw) {
            Map<String, Object> map = (Map<String, Object>) raw;
            var iterator = map.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                Object item = entry.getValue();
                if (item == UiVm.UNDEFINED) iterator.remove();
                else if (item instanceof Map<?, ?> || item instanceof List<?>) entry.setValue(sanitize(item));
            }
            return map;
        }
        if (value instanceof List<?> raw) {
            List<Object> list = (List<Object>) raw;
            for (int i = 0; i < list.size(); i++) {
                Object item = list.get(i);
                if (item == UiVm.UNDEFINED) list.set(i, null);
                else if (item instanceof Map<?, ?> || item instanceof List<?>) list.set(i, sanitize(item));
            }
            return list;
        }
        return value;
    }

    private static Object node(String type, Object[] args) {
        return nodeImpl(type, args);
    }

    static String exprWithOpacity(Object value, double opacity) { return withOpacity(value, opacity); }
    static String exprMixColor(Object from, Object to, double amount) { return mixColor(from, to, amount); }
    static Map<String, Object> exprThemeEffects(Map<String, Object> colors) { return themeEffects(colors); }
    static String exprNormalizeColor(Object value) { return normalize(value); }
    static Map<String, Object> exprPaintSolid(Object color) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fill", normalize(color));
        return out;
    }
    static Map<String, Object> exprPaintLinear(Object start, Object end, double angle, double offset) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("startColor", normalize(start));
        out.put("endColor", normalize(end));
        out.put("angle", angle);
        out.put("offset", offset);
        return out;
    }
    static Map<String, Object> exprPaintCorners(Object topLeft, Object topRight, Object bottomRight, Object bottomLeft) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("topLeftColor", normalize(topLeft));
        out.put("topRightColor", normalize(topRight));
        out.put("bottomRightColor", normalize(bottomRight));
        out.put("bottomLeftColor", normalize(bottomLeft));
        return out;
    }
    static Map<String, Object> exprPaintStroke(Map<String, Object> fill) { return stroke(fill); }
    static List<Object> exprHsvToRgb(double hue, double saturation, double brightness) { return hsvToRgb(hue, saturation, brightness); }
    static String exprFromRgb(double r, double g, double b, double a) { return fromRgb(r, g, b, a); }
    static int exprAlphaByte(String normalized) { return alphaByte(normalized); }
    static List<Object> exprToRgba(String normalized) {
        int argb = toArgbInt(normalized);
        return new ArrayList<>(List.of((double) ((argb >>> 16) & 255), (double) ((argb >>> 8) & 255),
                (double) (argb & 255), (double) ((argb >>> 24) & 255)));
    }

    private static final Map<String, Object> EMPTY_MAP = Map.of();
    private static final List<Object> EMPTY_LIST = List.of();

    private static Object nodeImpl(String type, Object[] args) {
        Map<?, ?> init = EMPTY_MAP;
        int start = 0;
        Object implicitField = null;
        if (args.length > 0) {
            Object first = args[0];
            if (first instanceof Map<?, ?> raw) {
                init = raw;
                start = 1;
            } else if (first == null || first == UiVm.UNDEFINED) {
                start = 1;
            } else if (first instanceof String || first instanceof Number) {
                implicitField = first;
                start = 1;
            }
        }
        Map<String, Object> style = null;
        Map<String, Object> props = null;
        Map<String, Object> events = null;
        Map<String, Object> meta = null;
        String key = "";
        String classA = null, classB = null;
        Object children = null;
        boolean hasChildren = false;
        for (var rawEntry : init.entrySet()) {
            String source = rawEntry.getKey() instanceof String text ? text : String.valueOf(rawEntry.getKey());
            Object value = rawEntry.getValue();
            if (value == UiVm.UNDEFINED) continue;
            if (source.equals("key")) {
                if (value instanceof String text) key = text;
                continue;
            }
            if (source.equals("style")) {
                if (value instanceof Map<?, ?> explicit) {
                    if (style == null) style = new LinkedHashMap<>(explicit.size() + 4);
                    for (var entry : explicit.entrySet()) {
                        if (entry.getValue() != UiVm.UNDEFINED) style.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                }
                continue;
            }
            if (source.equals("props")) {
                if (value instanceof Map<?, ?> explicit) {
                    if (props == null) props = new LinkedHashMap<>(explicit.size() + 4);
                    for (var entry : explicit.entrySet()) {
                        if (entry.getValue() != UiVm.UNDEFINED) props.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                }
                continue;
            }
            if (source.equals("events")) {
                if (value instanceof Map<?, ?> explicit) {
                    if (events == null) events = new LinkedHashMap<>();
                    for (var entry : explicit.entrySet()) {
                        Object event = entry.getValue();
                        if (event != null && event != UiVm.UNDEFINED) events.put(String.valueOf(entry.getKey()), event);
                    }
                }
                continue;
            }
            if (source.equals("meta")) {
                if (value instanceof Map<?, ?> explicit) {
                    if (meta == null) meta = new LinkedHashMap<>();
                    for (var entry : explicit.entrySet()) {
                        if (entry.getValue() != UiVm.UNDEFINED) meta.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                }
                continue;
            }
            if (source.equals("children")) {
                children = value;
                hasChildren = true;
                continue;
            }
            if (source.equals("class") || source.equals("className")) {
                if (value instanceof String text && !text.isEmpty()) {
                    if (classA == null) classA = text;
                    else if (classB == null) classB = text;
                }
                continue;
            }
            if (source.equals("type")) continue;
            String alias = EVENT_ALIASES.get(source);
            if (alias != null) {
                if (value != null) {
                    if (events == null) events = new LinkedHashMap<>();
                    events.put(alias, value);
                }
                continue;
            }
            String promoted = PROMOTED.get(source);
            if (promoted != null) {
                if (style == null) style = new LinkedHashMap<>();
                if (source.equals("align") && type.equals("text") && value instanceof String text
                        && (text.equalsIgnoreCase("left") || text.equalsIgnoreCase("right")
                        || text.equalsIgnoreCase("center") || text.equalsIgnoreCase("end"))) {
                    style.put("textAlign", value);
                } else {
                    style.put(promoted, value);
                }
                continue;
            }
            if (props == null) props = new LinkedHashMap<>();
            props.put(source, value);
        }
        if (implicitField != null) {
            if (props == null) props = new LinkedHashMap<>();
            props.put(type.equals("text") ? "text" : "value", implicitField);
        }
        if (type.equals("svg") && (props == null || (!props.containsKey("assetType") && !props.containsKey("kind")))) {
            if (props == null) props = new LinkedHashMap<>();
            props.put("assetType", "svg");
        }
        String className = "";
        if (classA != null) className = classB == null ? classA : classA + " " + classB;
        Object normalizedChildren;
        int extraStart = start;
        if (extraStart < args.length) {
            List<Object> merged = new ArrayList<>();
            if (hasChildren && children != null && children != UiVm.UNDEFINED) appendChildren(merged, children);
            for (int i = extraStart; i < args.length; i++) appendChildren(merged, args[i]);
            normalizedChildren = merged;
        } else if (!hasChildren || children == null || children == UiVm.UNDEFINED) {
            normalizedChildren = EMPTY_LIST;
        } else if (children instanceof List<?> list && list.isEmpty()) {
            normalizedChildren = EMPTY_LIST;
        } else {
            List<Object> normalized = new ArrayList<>();
            appendChildren(normalized, children);
            normalizedChildren = normalized.isEmpty() ? EMPTY_LIST : normalized;
        }
        Map<String, Object> node = new LinkedHashMap<>(16);
        node.put("type", type);
        node.put("key", key);
        node.put("class", className);
        node.put("style", style == null ? EMPTY_MAP : style);
        node.put("props", props == null ? EMPTY_MAP : props);
        node.put("events", events == null ? EMPTY_MAP : events);
        node.put("meta", meta == null ? EMPTY_MAP : meta);
        node.put("children", normalizedChildren);
        return node;
    }

    private static void appendChildren(List<Object> out, Object child) {
        if (child == null || child == UiVm.UNDEFINED || child instanceof Boolean) return;
        if (child instanceof List<?> list) for (Object item : list) appendChildren(out, item);
        else out.add(child);
    }

    private static Map<String, Object> animateModule() {
        Map<String, Object> animate = new LinkedHashMap<>();
        animate.put("properties", new ArrayList<>(List.of("runtimeOpacity", "paintTranslateX", "paintTranslateY", "paintScale", "phase")));
        animate.put("tween", callable((v, t, a) -> tween(a, false)));
        animate.put("loop", callable((v, t, a) -> loop(a)));
        animate.put("spring", callable((v, t, a) -> spring(a)));
        animate.put("keyframes", callable((v, t, a) -> keyframes(a)));
        animate.put("plan", callable((v, t, a) -> plan(a)));
        animate.put("glyphs", callable((v, t, a) -> {
            String text = UiVm.stringify(arg(a, 0));
            List<Object> out = new ArrayList<>();
            int index = 0;
            for (int offset = 0; offset < text.length(); ) {
                int cp = text.codePointAt(offset);
                Map<String, Object> glyph = new LinkedHashMap<>();
                glyph.put("char", new String(Character.toChars(cp)));
                glyph.put("index", (double) index++);
                out.add(glyph);
                offset += Character.charCount(cp);
            }
            return out;
        }));
        return animate;
    }

    static Object loop(Object[] a) {
        Map<String, Object> spec = new LinkedHashMap<>();
        if (a.length > 4 && a[4] instanceof Map<?, ?> raw) spec.putAll(mapOf(a[4]));
        spec.put("durationMs", UiVm.toNumber(arg(a, 3)));
        spec.put("easing", spec.containsKey("easing") ? spec.get("easing") : "LINEAR");
        spec.put("iterations", "infinite");
        spec.put("fill", "both");
        Object[] args = new Object[]{arg(a, 0), arg(a, 1), arg(a, 2), spec};
        return tween(args, true);
    }

    static Object tween(Object[] args, boolean loop) {
        Map<String, Object> spec = args.length > 3 && args[3] instanceof Map<?, ?> raw ? mapOf(args[3]) : Map.of();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "tween");
        out.put("property", UiVm.stringify(arg(args, 0)));
        out.put("from", UiVm.toNumber(arg(args, 1)));
        out.put("to", UiVm.toNumber(arg(args, 2)));
        Object duration = spec.get("durationMs");
        out.put("durationMs", duration instanceof Number n ? n.doubleValue() : UiVm.UNDEFINED);
        out.put("delayMs", spec.get("delayMs") instanceof Number n ? n.doubleValue() : 0.0);
        out.put("easing", spec.containsKey("easing") ? spec.get("easing") : "OUT_CUBIC");
        out.put("iterations", spec.containsKey("iterations") ? spec.get("iterations") : 1.0);
        out.put("direction", spec.containsKey("direction") ? spec.get("direction") : "normal");
        out.put("fill", spec.containsKey("fill") ? spec.get("fill") : (loop ? "both" : "both"));
        return out;
    }

    private static Object spring(Object[] args) {
        Map<String, Object> spec = args.length > 3 && args[3] instanceof Map<?, ?> raw ? mapOf(args[3]) : Map.of();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "spring");
        out.put("property", UiVm.stringify(arg(args, 0)));
        out.put("from", UiVm.toNumber(arg(args, 1)));
        out.put("to", UiVm.toNumber(arg(args, 2)));
        double delayMs = spec.get("delayMs") instanceof Number n ? n.doubleValue() : 0.0;
        out.put("delayMs", delayMs);
        out.put("restDelta", spec.get("restDelta") instanceof Number n ? n.doubleValue() : 0.001);
        out.put("restSpeed", spec.get("restSpeed") instanceof Number n ? n.doubleValue() : 0.001);
        double stiffness, damping, mass = 1;
        if (spec.containsKey("durationMs") || spec.containsKey("bounce")) {
            double durationMs = spec.get("durationMs") instanceof Number n ? n.doubleValue() : 480;
            double bounce = spec.get("bounce") instanceof Number n ? n.doubleValue() : 0;
            double dampingRatio = Math.max(0.05, 1 - bounce * 0.9);
            double seconds = durationMs / 1000.0;
            double omega = Math.max(1, (2 * Math.PI * 1.35) / seconds);
            stiffness = omega * omega;
            damping = 2 * dampingRatio * Math.sqrt(stiffness);
        } else {
            stiffness = spec.get("stiffness") instanceof Number n ? n.doubleValue() : 100;
            damping = spec.get("damping") instanceof Number n ? n.doubleValue() : 10;
            mass = spec.get("mass") instanceof Number n ? n.doubleValue() : 1;
        }
        out.put("stiffness", stiffness);
        out.put("damping", damping);
        out.put("mass", mass);
        return out;
    }

    private static Object keyframes(Object[] args) {
        Map<String, Object> spec = args.length > 2 && args[2] instanceof Map<?, ?> raw ? mapOf(args[2]) : Map.of();
        List<Object> keys = arg(args, 1) instanceof List<?> list ? new ArrayList<>(list) : List.of();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "keyframes");
        out.put("property", UiVm.stringify(arg(args, 0)));
        out.put("keys", keys);
        double durationMs = 0;
        if (!keys.isEmpty() && keys.get(keys.size() - 1) instanceof Map<?, ?> last && last.get("atMs") instanceof Number n)
            durationMs = n.doubleValue();
        out.put("durationMs", durationMs);
        out.put("delayMs", spec.get("delayMs") instanceof Number n ? n.doubleValue() : 0.0);
        out.put("easing", "LINEAR");
        out.put("iterations", spec.containsKey("iterations") ? spec.get("iterations") : 1.0);
        out.put("direction", spec.containsKey("direction") ? spec.get("direction") : "normal");
        out.put("fill", spec.containsKey("fill") ? spec.get("fill") : "both");
        return out;
    }

    static Object plan(Object[] args) {
        Map<String, Object> spec = args.length > 0 && args[0] instanceof Map<?, ?> raw ? mapOf(args[0]) : Map.of();
        Map<String, Object> out = new LinkedHashMap<>();
        if (spec.containsKey("id")) out.put("id", spec.get("id"));
        Object mount = spec.get("mount");
        Object loop = spec.get("loop");
        if (mount == null) mount = new ArrayList<>();
        if (loop == null) loop = new ArrayList<>();
        if (mount instanceof List<?> list && list.isEmpty() && loop instanceof List<?> loops && loops.isEmpty())
            throw new UiVm.Error("animate.plan requires at least one track");
        out.put("mount", mount);
        out.put("loop", loop);
        return out;
    }

    private static Map<String, Object> themeEffectsModule() {
        Map<String, Object> module = new LinkedHashMap<>();
        module.put("withOpacity", callable((v, t, a) -> withOpacity(arg(a, 0), UiVm.toNumber(arg(a, 1)))));
        module.put("mixColor", callable((v, t, a) -> mixColor(arg(a, 0), arg(a, 1), UiVm.toNumber(arg(a, 2)))));
        module.put("themeEffects", callable((v, t, a) -> themeEffects(mapOf(arg(a, 0)))));
        return module;
    }

    private static Map<String, Object> paintNamespace() {
        Map<String, Object> paint = new LinkedHashMap<>();
        paint.put("solid", callable((v, t, a) -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("fill", normalize(arg(a, 0)));
            return out;
        }));
        paint.put("linear", callable((v, t, a) -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("startColor", normalize(arg(a, 0)));
            out.put("endColor", normalize(arg(a, 1)));
            out.put("angle", argsOr(a, 2, 90.0));
            out.put("offset", argsOr(a, 3, 0.0));
            return out;
        }));
        paint.put("corners", callable((v, t, a) -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("topLeftColor", normalize(arg(a, 0)));
            out.put("topRightColor", normalize(arg(a, 1)));
            out.put("bottomRightColor", normalize(arg(a, 2)));
            out.put("bottomLeftColor", normalize(arg(a, 3)));
            return out;
        }));
        paint.put("stroke", callable((v, t, a) -> stroke(mapOf(arg(a, 0)))));
        Map<String, Object> color = new LinkedHashMap<>();
        color.put("normalize", callable((v, t, a) -> normalize(arg(a, 0))));
        color.put("fromArgb", callable((v, t, a) -> fromArgb((int) UiVm.toNumber(arg(a, 0)))));
        color.put("toArgbInt", callable((v, t, a) -> (double) toArgbInt(normalize(arg(a, 0)))));
        color.put("alphaByte", callable((v, t, a) -> (double) alphaByte(normalize(arg(a, 0)))));
        color.put("withAlphaByte", callable((v, t, a) -> withAlphaByte(normalize(arg(a, 0)), (int) UiVm.toNumber(arg(a, 1)))));
        color.put("fromRgb", callable((v, t, a) -> fromRgb(UiVm.toNumber(arg(a, 0)), UiVm.toNumber(arg(a, 1)),
                UiVm.toNumber(arg(a, 2)), argsOr(a, 3, 255.0))));
        color.put("toRgba", callable((v, t, a) -> {
            int argb = toArgbInt(normalize(arg(a, 0)));
            List<Object> out = new ArrayList<>(4);
            out.add((double) ((argb >>> 16) & 255));
            out.add((double) ((argb >>> 8) & 255));
            out.add((double) (argb & 255));
            out.add((double) ((argb >>> 24) & 255));
            return out;
        }));
        color.put("hsvToRgb", callable((v, t, a) -> hsvToRgb(UiVm.toNumber(arg(a, 0)), UiVm.toNumber(arg(a, 1)), UiVm.toNumber(arg(a, 2)))));
        color.put("fromHsv", callable((v, t, a) -> fromHsv(UiVm.toNumber(arg(a, 0)), UiVm.toNumber(arg(a, 1)),
                UiVm.toNumber(arg(a, 2)), argsOr(a, 3, 100.0))));
        color.put("toHsv", callable((v, t, a) -> toHsv(normalize(arg(a, 0)), argsOr(a, 1, 0.0))));
        Map<String, Object> namespace = new LinkedHashMap<>();
        namespace.put("paint", paint);
        namespace.put("color", color);
        return namespace;
    }

    private static double argsOr(Object[] args, int index, double fallback) {
        Object value = arg(args, index);
        return value == UiVm.UNDEFINED || value == null ? fallback : UiVm.toNumber(value);
    }

    private static Map<String, Object> stroke(Map<String, Object> fill) {
        if (fill.containsKey("startColor") || fill.containsKey("endColor")) {
            String start = normalize(fill.get("startColor"));
            String end = normalize(fill.get("endColor"));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("stroke", alphaByte(start) >= alphaByte(end) ? start : end);
            out.put("strokeStartColor", start);
            out.put("strokeEndColor", end);
            out.put("strokeAngle", fill.get("angle") instanceof Number n ? n.doubleValue() : 90.0);
            out.put("strokeOffset", fill.get("offset") instanceof Number n ? n.doubleValue() : 0.0);
            return out;
        }
        if (fill.containsKey("fill")) {
            String color = normalize(fill.get("fill"));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("stroke", color);
            out.put("strokeTopLeftColor", color);
            out.put("strokeTopRightColor", color);
            out.put("strokeBottomRightColor", color);
            out.put("strokeBottomLeftColor", color);
            return out;
        }
        if (fill.containsKey("topLeftColor")) {
            String tl = normalize(fill.get("topLeftColor"));
            String tr = fill.containsKey("topRightColor") ? normalize(fill.get("topRightColor")) : tl;
            String br = fill.containsKey("bottomRightColor") ? normalize(fill.get("bottomRightColor")) : tl;
            String bl = fill.containsKey("bottomLeftColor") ? normalize(fill.get("bottomLeftColor")) : tl;
            String best = tl;
            for (String c : List.of(tr, br, bl)) if (alphaByte(c) > alphaByte(best)) best = c;
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("stroke", best);
            out.put("strokeTopLeftColor", tl);
            out.put("strokeTopRightColor", tr);
            out.put("strokeBottomRightColor", br);
            out.put("strokeBottomLeftColor", bl);
            return out;
        }
        throw new UiVm.Error("paint.stroke requires a complete paint");
    }

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private static int hexDigit(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    private static String normalize(Object value) {
        if (!(value instanceof String text)) throw new UiVm.Error("Color must be a #RRGGBB or #AARRGGBB string");
        int length = text.length();
        int start = 0, end = length;
        while (start < end && text.charAt(start) <= ' ') start++;
        while (end > start && text.charAt(end - 1) <= ' ') end--;
        int len = end - start;
        if (text.charAt(start) != '#' || (len != 7 && len != 9)) throw new UiVm.Error("Invalid color: " + text);
        char[] chars = new char[9];
        chars[0] = '#';
        if (len == 7) { chars[1] = 'F'; chars[2] = 'F'; }
        for (int i = len == 7 ? 1 : 1, out = len == 7 ? 3 : 1; i < len; i++, out++) {
            char c = text.charAt(start + i);
            int digit = hexDigit(c);
            if (digit < 0) throw new UiVm.Error("Invalid color: " + text);
            chars[out] = HEX[digit];
        }
        return new String(chars);
    }

    private static String fromArgb(int argb) {
        char[] chars = new char[9];
        chars[0] = '#';
        chars[1] = HEX[(argb >>> 28) & 15];
        chars[2] = HEX[(argb >>> 24) & 15];
        chars[3] = HEX[(argb >>> 20) & 15];
        chars[4] = HEX[(argb >>> 16) & 15];
        chars[5] = HEX[(argb >>> 12) & 15];
        chars[6] = HEX[(argb >>> 8) & 15];
        chars[7] = HEX[(argb >>> 4) & 15];
        chars[8] = HEX[argb & 15];
        return new String(chars);
    }

    private static int toArgbInt(String normalized) {
        int value = 0;
        for (int i = 1; i < 9; i++) value = (value << 4) | hexDigit(normalized.charAt(i));
        return value;
    }

    private static int alphaByte(String normalized) {
        return (hexDigit(normalized.charAt(1)) << 4) | hexDigit(normalized.charAt(2));
    }

    private static String withAlphaByte(String normalized, int alpha) {
        if (alpha < 0 || alpha > 255) throw new UiVm.Error("Alpha must be an integer in [0, 255]");
        char[] chars = new char[9];
        chars[0] = '#';
        chars[1] = HEX[(alpha >>> 4) & 15];
        chars[2] = HEX[alpha & 15];
        normalized.getChars(3, 9, chars, 3);
        return new String(chars);
    }

    private static String fromRgb(double red, double green, double blue, double alpha) {
        int r = (int) jsRound(Math.max(0, Math.min(255, red)));
        int g = (int) jsRound(Math.max(0, Math.min(255, green)));
        int b = (int) jsRound(Math.max(0, Math.min(255, blue)));
        int a = (int) jsRound(Math.max(0, Math.min(255, alpha)));
        return fromArgb((a << 24) | (r << 16) | (g << 8) | b);
    }

    private static String withOpacity(Object value, double opacity) {
        String normalized = normalize(value);
        double clamped = Math.max(0, Math.min(1, opacity));
        return withAlphaByte(normalized, (int) jsRound(255 * clamped));
    }

    private static String mixColor(Object from, Object to, double amount) {
        int aa = toArgbInt(normalize(from)), bb = toArgbInt(normalize(to));
        int shift = 24;
        int a = (int) jsRound((((aa >>> shift) & 255)) + ((((bb >>> shift) & 255)) - (((aa >>> shift) & 255))) * amount);
        shift = 16;
        int r = (int) jsRound((((aa >>> shift) & 255)) + ((((bb >>> shift) & 255)) - (((aa >>> shift) & 255))) * amount);
        shift = 8;
        int g = (int) jsRound((((aa >>> shift) & 255)) + ((((bb >>> shift) & 255)) - (((aa >>> shift) & 255))) * amount);
        int bl = (int) jsRound(((aa & 255)) + ((bb & 255) - (aa & 255)) * amount);
        return fromArgb((clampByte(a) << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(bl));
    }

    private static int clampByte(int value) {
        return value < 0 ? 0 : Math.min(255, value);
    }

    private static Map<String, Object> themeEffects(Map<String, Object> colors) {
        Object accentRaw = colors.get("accent");
        Object softRaw = colors.get("accentSoft") != null && colors.get("accentSoft") != UiVm.UNDEFINED
                ? colors.get("accentSoft")
                : colors.get("selected") != null && colors.get("selected") != UiVm.UNDEFINED
                ? colors.get("selected") : accentRaw;
        String accent = withOpacity(accentRaw, 1);
        String soft = withOpacity(softRaw, 1);
        String surface = withOpacity(colors.get("surface"), 1);
        String bright = mixColor(accent, "#FFFFFFFF", 0.60);
        String dark = mixColor(accent, surface, 0.64);
        Object dangerRaw = colors.get("danger");
        if (dangerRaw == null || dangerRaw == UiVm.UNDEFINED) dangerRaw = "#FFF8796E";
        String danger = withOpacity(dangerRaw, 1);
        String dangerSoft = mixColor(danger, "#FFFFFFFF", 0.28);
        String dangerBright = mixColor(danger, "#FFFFFFFF", 0.60);
        String dangerDark = mixColor(danger, surface, 0.64);
        List<Object> halo = new ArrayList<>(List.of(dark, accent, bright, soft, accent, soft, bright, accent,
                dark, accent, dark, soft, dark, accent, bright, soft));
        List<Object> dangerHalo = new ArrayList<>(List.of(dangerDark, danger, dangerBright, dangerSoft,
                danger, dangerSoft, dangerBright, danger, dangerDark, danger, dangerDark, dangerSoft,
                dangerDark, danger, dangerBright, dangerSoft));
        List<Object> metal = new ArrayList<>(List.of(dark, soft, "#FFFFFFFF", bright, accent));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("halo", halo);
        out.put("dangerHalo", dangerHalo);
        out.put("metal", metal);
        out.put("dangerBright", dangerBright);
        out.put("dangerDark", dangerDark);
        return out;
    }

    private static List<Object> hsvToRgb(double hue, double saturation, double brightness) {
        double h = ((hue % 360) + 360) % 360;
        double s = Math.max(0, Math.min(100, saturation)) / 100.0;
        double v = Math.max(0, Math.min(100, brightness)) / 100.0;
        double chroma = v * s;
        double x = chroma * (1 - Math.abs(((h / 60) % 2) - 1));
        double m = v - chroma;
        double r, g, b;
        if (h < 60) { r = chroma; g = x; b = 0; }
        else if (h < 120) { r = x; g = chroma; b = 0; }
        else if (h < 180) { r = 0; g = chroma; b = x; }
        else if (h < 240) { r = 0; g = x; b = chroma; }
        else if (h < 300) { r = x; g = 0; b = chroma; }
        else { r = chroma; g = 0; b = x; }
        return new ArrayList<>(List.of(jsRound((r + m) * 255), jsRound((g + m) * 255), jsRound((b + m) * 255)));
    }

    private static String fromHsv(double hue, double saturation, double brightness, double alpha) {
        int a = (int) jsRound(Math.max(0, Math.min(100, alpha)) * 255 / 100);
        List<Object> rgb = hsvToRgb(hue, saturation, brightness);
        return fromRgb(((Number) rgb.get(0)).doubleValue(), ((Number) rgb.get(1)).doubleValue(),
                ((Number) rgb.get(2)).doubleValue(), a);
    }

    private static Map<String, Object> toHsv(String normalized, double achromaticHue) {
        int argb = toArgbInt(normalized);
        double r = ((argb >>> 16) & 255) / 255.0, g = ((argb >>> 8) & 255) / 255.0, b = (argb & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), delta = max - min;
        double hue = ((achromaticHue % 360) + 360) % 360;
        if (delta > 0) {
            double sector = max == r ? ((g - b) / delta) % 6 : max == g ? (b - r) / delta + 2 : (r - g) / delta + 4;
            hue = ((sector * 60) % 360 + 360) % 360;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("hue", hue);
        out.put("saturation", max == 0 ? 0.0 : delta / max * 100);
        out.put("brightness", max * 100);
        out.put("alpha", ((argb >>> 24) / 255.0) * 100);
        return out;
    }
}
