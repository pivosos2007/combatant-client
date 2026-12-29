/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.ColorValue;
import combatant.client.config.values.GradientValue;
import combatant.client.config.values.ItemCooldownRulesValue.Rule;
import combatant.client.config.values.ItemCooldownRulesValue.Scope;
import combatant.client.config.values.ItemCooldownRulesValue.Trigger;
import combatant.client.config.values.ItemCooldownRulesValue.UseBlockMode;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;

/** One detached typed command returned by an explicit lane callback. The response
 * overwrites the private request buffer after decoding. The visual graph codec and
 * its acknowledgement base are unaffected. No borrowed view escapes this method. */
final class UiScriptEditCodec {
    static final int EDIT_MAGIC = 0x31444555; // UED1
    static final int EDIT_VERSION = 8;
    static final int EDIT_HEADER_BYTES = 72;
    // Private response-only tag, not a visual graph or request packet value tag.
    static final int BOOLEAN_GROUP = 0x80;
    static final int COLOR = 0x81;
    static final int STRING_LIST = 0x82;
    static final int COLOR_LIST = 0x83;
    static final int COOLDOWN_RULES = 0x84;
    static final int GRADIENT = 0x85;
    private static final int GRADIENT_PREFIX_UNITS = 3;
    private static final int GRADIENT_STOP_UNITS = 6;
    private static final int MAX_GRADIENT_UNITS = GRADIENT_PREFIX_UNITS
            + GradientValue.MAX_STOPS * (GradientValue.MAX_ID_UNITS + GRADIENT_STOP_UNITS);
    private static final int RULE_FIELDS = 7;
    private static final int MAX_RULE_UNITS = UiSettingEditCommand.CooldownRules.MAX_ENTRIES
            * (UiSettingEditCommand.CooldownRules.MAX_ID_UNITS + 1 + RULE_FIELDS);
    private static final int MAX_COLOR_LIST_UNITS = UiSettingEditCommand.ColorList.MAX_ENTRIES
            * (UiSettingEditCommand.ColorList.MAX_ID_UNITS + 4);
    private static final int MAX_LIST_UNITS = UiSettingEditCommand.StringList.MAX_ENTRIES
            * (UiSettingEditCommand.StringList.MAX_ENTRY_UNITS + 1);
    private static final int MAX_GROUP_UNITS = UiSettingEditCommand.BooleanGroup.MAX_OPTIONS
            * (UiSettingEditCommand.BooleanGroup.MAX_KEY_UNITS + 2);
    private static final int MAX_PAYLOAD_UNITS = Math.max(MAX_GRADIENT_UNITS, Math.max(MAX_RULE_UNITS, Math.max(MAX_COLOR_LIST_UNITS,
            Math.max(UiSettingEditCommand.MAX_TEXT_UNITS, Math.max(MAX_GROUP_UNITS, MAX_LIST_UNITS)))));
    static final int MAX_RESPONSE_BYTES = EDIT_HEADER_BYTES + 2 * MAX_PAYLOAD_UNITS;
    private static final int NONE = 0, BEGIN = 1, PREVIEW = 2, COMMIT = 3, CANCEL = 4, APPLY = 5;

    private UiScriptEditCodec() { }

    static UiSettingEditCommand read(ByteBuffer storage, long generation, long instance, long revision) {
        if (storage == null || storage.limit() < EDIT_HEADER_BYTES || generation <= 0 || instance <= 0 || revision <= 0) {
            throw invalid();
        }
        ByteBuffer bytes = storage.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int total = bytes.getInt(8), units = bytes.getInt(12);
        if (bytes.getInt(0) != EDIT_MAGIC || Short.toUnsignedInt(bytes.getShort(4)) != EDIT_VERSION
                || units < 0 || units > MAX_PAYLOAD_UNITS
                || total != EDIT_HEADER_BYTES + units * 2 || total > bytes.limit()
                || bytes.getLong(16) != generation || bytes.getLong(24) != instance || bytes.getLong(32) != revision) {
            throw invalid();
        }
        int op = Byte.toUnsignedInt(bytes.get(6)), tag = Byte.toUnsignedInt(bytes.get(7));
        long binding = bytes.getLong(40), sequence = bytes.getLong(48), operand = bytes.getLong(56);
        long bits = bytes.getLong(64);
        if (op == NONE) {
            if (binding != 0 || sequence != 0 || operand != 0 || tag != NULL || bits != 0 || units != 0) throw invalid();
            return null;
        }
        if (binding <= 0 || sequence <= 0 || operand < 0 || op != BEGIN && op != APPLY && operand == 0) throw invalid();
        if (op != PREVIEW && op != APPLY && (tag != NULL || units != 0 || bits != 0)) throw invalid();
        return switch (op) {
            case BEGIN -> new UiSettingEditCommand.Begin(binding, sequence, operand);
            case PREVIEW -> new UiSettingEditCommand.Preview(binding, sequence, operand, value(bytes, tag, units, bits));
            case COMMIT -> new UiSettingEditCommand.Commit(binding, sequence, operand);
            case CANCEL -> new UiSettingEditCommand.Cancel(binding, sequence, operand);
            case APPLY -> new UiSettingEditCommand.Apply(binding, sequence, operand, value(bytes, tag, units, bits));
            default -> throw invalid();
        };
    }

    private static UiSettingEditCommand.Value value(ByteBuffer bytes, int tag, int units, long bits) {
        if (tag != STRING && tag != BOOLEAN_GROUP && tag != STRING_LIST && tag != COLOR_LIST
                && tag != COOLDOWN_RULES && tag != GRADIENT && units != 0) throw invalid();
        return switch (tag) {
            case NULL, FALSE, TRUE -> {
                if (bits != 0) throw invalid();
                yield tag == NULL ? null : new UiSettingEditCommand.Bool(tag == TRUE);
            }
            case I32 -> {
                if (bits >>> 32 != 0) throw invalid();
                yield new UiSettingEditCommand.Int32((int) bits);
            }
            case I64 -> new UiSettingEditCommand.Int64(bits);
            case F32 -> {
                if (bits >>> 32 != 0) throw invalid();
                yield new UiSettingEditCommand.Float32(Float.intBitsToFloat((int) bits));
            }
            case F64 -> new UiSettingEditCommand.Float64(Double.longBitsToDouble(bits));
            case BOOLEAN_GROUP -> group(bytes, units, bits);
            case STRING_LIST -> strings(bytes, units, bits);
            case COLOR_LIST -> colors(bytes, units, bits);
            case COOLDOWN_RULES -> cooldownRules(bytes, units, bits);
            case GRADIENT -> gradient(bytes, units, bits);
            case COLOR -> {
                if (bits >>> 33 != 0) throw invalid();
                yield new UiSettingEditCommand.Color((int) bits, (bits & (1L << 32)) != 0);
            }
            case STRING -> {
                if (bits != 0 || units > UiSettingEditCommand.MAX_TEXT_UNITS) throw invalid();
                char[] chars = new char[units];
                for (int i = 0; i < units; i++) chars[i] = bytes.getChar(EDIT_HEADER_BYTES + 2 * i);
                yield new UiSettingEditCommand.Text(new String(chars));
            }
            default -> throw invalid();
        };
    }

    /** Count lives in the header bits slot; each entry is u16 length, UTF-16 key, u16 boolean.
     * Malformed wire layout is a protocol failure. A structurally valid but blank/duplicate key
     * is an invalid proposal (null preview), which clears any previous draft. */
    private static UiSettingEditCommand.Value group(ByteBuffer bytes, int units, long count) {
        if (count < 0 || count > UiSettingEditCommand.BooleanGroup.MAX_OPTIONS
                || units > MAX_GROUP_UNITS || units < count * 3L) throw invalid();
        int cursor = EDIT_HEADER_BYTES, end = cursor + units * 2;
        var values = new LinkedHashMap<String, Boolean>((int) count);
        boolean valid = true;
        for (int i = 0; i < count; i++) {
            if (end - cursor < 4) throw invalid();
            int length = bytes.getChar(cursor);
            cursor += 2;
            if (length == 0 || length > UiSettingEditCommand.BooleanGroup.MAX_KEY_UNITS
                    || end - cursor < 2 * length + 2) throw invalid();
            char[] chars = new char[length];
            for (int j = 0; j < length; j++, cursor += 2) chars[j] = bytes.getChar(cursor);
            int bit = bytes.getChar(cursor);
            cursor += 2;
            if (bit > 1) throw invalid();
            String key = new String(chars);
            if (key.isBlank() || values.putIfAbsent(key, bit == 1) != null) valid = false;
        }
        if (cursor != end) throw invalid();
        return valid ? new UiSettingEditCommand.BooleanGroup(values) : null;
    }

    /** A count followed by length-prefixed UTF-16 strings; order is part of the proposal. */
    private static UiSettingEditCommand.Value strings(ByteBuffer bytes, int units, long count) {
        if (count < 0 || count > UiSettingEditCommand.StringList.MAX_ENTRIES
                || units > MAX_LIST_UNITS || units < count * 2L) throw invalid();
        int cursor = EDIT_HEADER_BYTES, end = cursor + units * 2;
        var values = new ArrayList<String>((int) count);
        var seen = new HashSet<String>();
        boolean valid = true;
        for (int i = 0; i < count; i++) {
            if (end - cursor < 2) throw invalid();
            int length = bytes.getChar(cursor);
            cursor += 2;
            if (length == 0 || length > UiSettingEditCommand.StringList.MAX_ENTRY_UNITS
                    || end - cursor < 2 * length) throw invalid();
            char[] chars = new char[length];
            for (int j = 0; j < length; j++, cursor += 2) chars[j] = bytes.getChar(cursor);
            String entry = new String(chars);
            if (entry.isBlank() || !seen.add(entry)) valid = false;
            values.add(entry);
        }
        if (cursor != end) throw invalid();
        return valid ? new UiSettingEditCommand.StringList(values) : null;
    }

    /**
     * Ordered entries: u16 ID length, UTF-16 ID, u16 mode (inherit=0, static=1, rainbow=2),
     * and a little-endian u32 straight ARGB only for explicit modes. The fallback is never writable here.
     */
    private static UiSettingEditCommand.Value colors(ByteBuffer bytes, int units, long count) {
        if (count < 0 || count > UiSettingEditCommand.ColorList.MAX_ENTRIES
                || units > MAX_COLOR_LIST_UNITS || units < count * 3L) throw invalid();
        int cursor = EDIT_HEADER_BYTES, end = cursor + units * 2;
        var entries = new ArrayList<UiSettingEditCommand.ColorListEntry>((int) count);
        var seen = new HashSet<String>();
        boolean valid = true;
        for (int i = 0; i < count; i++) {
            if (end - cursor < 4) throw invalid();
            int length = bytes.getChar(cursor);
            cursor += 2;
            if (length == 0 || length > UiSettingEditCommand.ColorList.MAX_ID_UNITS
                    || end - cursor < length * 2 + 2) throw invalid();
            char[] chars = new char[length];
            for (int j = 0; j < length; j++, cursor += 2) chars[j] = bytes.getChar(cursor);
            String id = new String(chars);
            int mode = bytes.getChar(cursor);
            cursor += 2;
            UiSettingEditCommand.Color override = null;
            if (mode != 0) {
                if ((mode != 1 && mode != 2) || end - cursor < 4) throw invalid();
                override = new UiSettingEditCommand.Color(bytes.getInt(cursor), mode == 2);
                cursor += 4;
            }
            if (id.isBlank() || !seen.add(id)) valid = false;
            entries.add(new UiSettingEditCommand.ColorListEntry(id, override));
        }
        if (cursor != end) throw invalid();
        return valid ? new UiSettingEditCommand.ColorList(entries) : null;
    }

    /** Count in the header; each ordered entry contains u16 ID length, UTF-16 ID and
     * seven u16 fields (enabled, seconds, uses, windowSeconds, scope, trigger, blockMode).
     * Enum wire codes are explicit protocol constants, independent of declaration order.
     * Invalid ranges or duplicate/blank IDs are semantic rejection; malformed layout is a protocol failure. */
    private static UiSettingEditCommand.Value cooldownRules(ByteBuffer bytes, int units, long count) {
        if (count < 0 || count > UiSettingEditCommand.CooldownRules.MAX_ENTRIES
                || units > MAX_RULE_UNITS || units < count * (2L + RULE_FIELDS)) throw invalid();
        int cursor = EDIT_HEADER_BYTES, end = cursor + units * 2;
        var entries = new ArrayList<UiSettingEditCommand.CooldownRuleEntry>((int) count);
        var seen = new HashSet<String>();
        boolean valid = true;
        for (int i = 0; i < count; i++) {
            if (end - cursor < 2) throw invalid();
            int length = bytes.getChar(cursor);
            cursor += 2;
            if (length == 0 || length > UiSettingEditCommand.CooldownRules.MAX_ID_UNITS
                    || end - cursor < (length + RULE_FIELDS) * 2) throw invalid();
            char[] chars = new char[length];
            for (int j = 0; j < length; j++, cursor += 2) chars[j] = bytes.getChar(cursor);
            String id = new String(chars);
            int enabled = bytes.getChar(cursor);
            int seconds = bytes.getChar(cursor + 2);
            int uses = bytes.getChar(cursor + 4);
            int window = bytes.getChar(cursor + 6);
            Scope scope = switch (bytes.getChar(cursor + 8)) {
                case 0 -> Scope.ALWAYS;
                case 1 -> Scope.PVP_ONLY;
                case 2 -> Scope.PVP_GRACE;
                default -> throw invalid();
            };
            Trigger trigger = switch (bytes.getChar(cursor + 10)) {
                case 0 -> Trigger.INTERACT_ACCEPT;
                case 1 -> Trigger.CONSUME_FINISH;
                case 2 -> Trigger.TOTEM_POP;
                default -> throw invalid();
            };
            UseBlockMode blockMode = switch (bytes.getChar(cursor + 12)) {
                case 0 -> UseBlockMode.NONE;
                case 1 -> UseBlockMode.COOLDOWN;
                case 2 -> UseBlockMode.WINDOW;
                case 3 -> UseBlockMode.ANY;
                default -> throw invalid();
            };
            cursor += RULE_FIELDS * 2;
            if (enabled > 1) throw invalid();
            var rule = new Rule(enabled == 1, seconds, uses, window, scope, trigger, blockMode);
            if (id.isBlank() || !seen.add(id) || !rule.isValid()) valid = false;
            entries.add(new UiSettingEditCommand.CooldownRuleEntry(id, rule));
        }
        if (cursor != end) throw invalid();
        return valid ? new UiSettingEditCommand.CooldownRules(entries) : null;
    }

    /** Count in header; u16 enabled, f32 degrees, then length-prefixed UTF-16 IDs,
     * f32 position, u32 straight ARGB and u16 rainbow. Structural failures remain distinct
     * from semantic rejection, which must clear any previous preview. */
    private static UiSettingEditCommand.Value gradient(ByteBuffer bytes, int units, long count) {
        if (count < 2 || count > GradientValue.MAX_STOPS || units > MAX_GRADIENT_UNITS
                || units < GRADIENT_PREFIX_UNITS + count * (GRADIENT_STOP_UNITS + 1L)) throw invalid();
        int cursor = EDIT_HEADER_BYTES, end = cursor + units * 2;
        int enabled = bytes.getChar(cursor);
        float angle = bytes.getFloat(cursor + 2);
        cursor += GRADIENT_PREFIX_UNITS * 2;
        if (enabled > 1) throw invalid();
        var stops = new ArrayList<GradientValue.Stop>((int) count);
        boolean valid = true;
        for (int i = 0; i < count; i++) {
            if (end - cursor < 2) throw invalid();
            int length = bytes.getChar(cursor);
            cursor += 2;
            if (length == 0 || length > GradientValue.MAX_ID_UNITS
                    || end - cursor < length * 2 + 10) throw invalid();
            char[] chars = new char[length];
            for (int j = 0; j < length; j++, cursor += 2) chars[j] = bytes.getChar(cursor);
            float position = bytes.getFloat(cursor);
            int argb = bytes.getInt(cursor + 4);
            int rainbow = bytes.getChar(cursor + 8);
            cursor += 10;
            if (rainbow > 1) throw invalid();
            try {
                stops.add(new GradientValue.Stop(new String(chars), position,
                        new ColorValue.Semantic(argb, rainbow != 0)));
            } catch (IllegalArgumentException rejected) {
                valid = false;
            }
        }
        if (cursor != end) throw invalid();
        if (!valid) return null;
        try {
            return new UiSettingEditCommand.Gradient(new GradientValue.Spec(enabled != 0, angle, stops));
        } catch (IllegalArgumentException rejected) {
            return null;
        }
    }

    static UiSettingEditCommand readNative(Object value) {
        if (value == null) return null;
        if (!(value instanceof List<?> command) || command.isEmpty()) throw invalid();
        String op = UiVm.stringify(command.get(0));
        boolean proposal = op.equals("preview") || op.equals("apply");
        if (command.size() != (proposal ? 6 : 4)) throw invalid();
        long binding = nativeIdentity(command.get(1), false);
        long sequence = nativeIdentity(command.get(2), false);
        long operand = nativeIdentity(command.get(3), op.equals("begin") || op.equals("apply"));
        if (binding <= 0 || sequence <= 0 || operand < 0
                || !op.equals("begin") && !op.equals("apply") && operand == 0) throw invalid();
        return switch (op) {
            case "begin" -> new UiSettingEditCommand.Begin(binding, sequence, operand);
            case "preview" -> new UiSettingEditCommand.Preview(binding, sequence, operand,
                    nativeValue(command.get(4), command.get(5)));
            case "commit" -> new UiSettingEditCommand.Commit(binding, sequence, operand);
            case "cancel" -> new UiSettingEditCommand.Cancel(binding, sequence, operand);
            case "apply" -> new UiSettingEditCommand.Apply(binding, sequence, operand,
                    nativeValue(command.get(4), command.get(5)));
            default -> throw invalid();
        };
    }

    private static long nativeIdentity(Object value, boolean allowZero) {
        Long exact = nativeExactLong(value);
        if (exact == null || exact < (allowZero ? 0L : 1L)) throw invalid();
        return exact;
    }

    private static Long nativeExactLong(Object value) {
        if (value instanceof BigInteger integer) {
            try { return integer.longValueExact(); }
            catch (ArithmeticException failure) { return null; }
        }
        if (value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte)
            return ((Number) value).longValue();
        if (value instanceof Number number) {
            double d = number.doubleValue();
            if (!Double.isFinite(d) || d != Math.rint(d) || Math.abs(d) > 9007199254740991d) return null;
            try { return BigDecimal.valueOf(d).longValueExact(); }
            catch (ArithmeticException failure) { return null; }
        }
        return null;
    }

    private static UiSettingEditCommand.Value nativeValue(Object kindValue, Object raw) {
        String kind = UiVm.stringify(kindValue);
        return switch (kind) {
            case "boolean" -> raw instanceof Boolean bool ? new UiSettingEditCommand.Bool(bool) : null;
            case "i32" -> nativeI32(raw);
            case "i64" -> {
                Long value = nativeExactLong(raw);
                yield value == null ? null : new UiSettingEditCommand.Int64(value);
            }
            case "f32" -> raw instanceof Number number ? new UiSettingEditCommand.Float32((float) number.doubleValue()) : null;
            case "f64" -> raw instanceof Number number ? new UiSettingEditCommand.Float64(number.doubleValue()) : null;
            case "text" -> raw instanceof String text && text.length() <= UiSettingEditCommand.MAX_TEXT_UNITS
                    ? new UiSettingEditCommand.Text(text) : null;
            case "color" -> nativeColor(raw);
            case "string-list" -> nativeStringList(raw);
            case "color-list" -> nativeColorList(raw);
            case "cooldown-rules" -> nativeCooldownRules(raw);
            case "gradient" -> nativeGradient(raw);
            case "boolean-group" -> nativeBooleanGroup(raw);
            default -> throw invalid();
        };
    }

    private static UiSettingEditCommand.Value nativeI32(Object raw) {
        if (!(raw instanceof Number number)) return null;
        double value = number.doubleValue();
        if (!Double.isFinite(value) || value != Math.rint(value)
                || value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) return null;
        return new UiSettingEditCommand.Int32((int) value);
    }

    private static int nativeArgb(Object raw) {
        Long bits = nativeExactLong(raw);
        if (bits == null || bits < Integer.MIN_VALUE || bits > 0xffffffffL) return Integer.MIN_VALUE;
        long unsigned = bits < 0 ? bits + 0x100000000L : bits;
        return (int) unsigned;
    }

    private static UiSettingEditCommand.Color nativeColor(Object raw) {
        if (!(raw instanceof List<?> pair) || pair.size() != 2 || !(pair.get(1) instanceof Boolean rainbow)) return null;
        Long bits = nativeExactLong(pair.get(0));
        if (bits == null || bits < Integer.MIN_VALUE || bits > 0xffffffffL) return null;
        long unsigned = bits < 0 ? bits + 0x100000000L : bits;
        return new UiSettingEditCommand.Color((int) unsigned, rainbow);
    }

    private static UiSettingEditCommand.BooleanGroup nativeBooleanGroup(Object raw) {
        if (!(raw instanceof List<?> entries) || entries.size() > UiSettingEditCommand.BooleanGroup.MAX_OPTIONS) return null;
        Map<String, Boolean> values = new LinkedHashMap<>();
        for (Object item : entries) {
            if (!(item instanceof List<?> pair) || pair.size() != 2 || !(pair.get(0) instanceof String key)
                    || !(pair.get(1) instanceof Boolean enabled)) return null;
            if (key.isEmpty() || key.length() > UiSettingEditCommand.BooleanGroup.MAX_KEY_UNITS
                    || values.containsKey(key)) return null;
            values.put(key, enabled);
        }
        try { return new UiSettingEditCommand.BooleanGroup(values); }
        catch (IllegalArgumentException invalid) { return null; }
    }

    private static UiSettingEditCommand.StringList nativeStringList(Object raw) {
        if (!(raw instanceof List<?> entries) || entries.size() > UiSettingEditCommand.StringList.MAX_ENTRIES) return null;
        List<String> values = new ArrayList<>(entries.size());
        for (Object item : entries) {
            if (!(item instanceof String text)) return null;
            values.add(text);
        }
        try { return new UiSettingEditCommand.StringList(values); }
        catch (IllegalArgumentException invalid) { return null; }
    }

    private static UiSettingEditCommand.ColorList nativeColorList(Object raw) {
        if (!(raw instanceof List<?> entries) || entries.size() > UiSettingEditCommand.ColorList.MAX_ENTRIES) return null;
        List<UiSettingEditCommand.ColorListEntry> values = new ArrayList<>(entries.size());
        for (Object item : entries) {
            if (!(item instanceof List<?> pair) || pair.size() != 2 || !(pair.get(0) instanceof String id)) return null;
            UiSettingEditCommand.Color override = null;
            if (pair.get(1) != null && pair.get(1) != UiVm.UNDEFINED) {
                override = nativeColor(pair.get(1));
                if (override == null) return null;
            }
            values.add(new UiSettingEditCommand.ColorListEntry(id, override));
        }
        try { return new UiSettingEditCommand.ColorList(values); }
        catch (IllegalArgumentException invalid) { return null; }
    }

    private static UiSettingEditCommand.CooldownRules nativeCooldownRules(Object raw) {
        if (!(raw instanceof List<?> entries) || entries.size() > UiSettingEditCommand.CooldownRules.MAX_ENTRIES) return null;
        List<UiSettingEditCommand.CooldownRuleEntry> values = new ArrayList<>(entries.size());
        var seen = new HashSet<String>();
        for (Object item : entries) {
            if (!(item instanceof List<?> entry) || entry.size() != 8
                    || !(entry.get(0) instanceof String id) || id.isEmpty()
                    || id.length() > UiSettingEditCommand.CooldownRules.MAX_ID_UNITS || !seen.add(id)
                    || !(entry.get(1) instanceof Boolean enabled)) return null;
            Integer seconds = nativeRuleInt(entry.get(2), 0, 3600);
            Integer uses = nativeRuleInt(entry.get(3), 1, 64);
            Integer window = nativeRuleInt(entry.get(4), 0, 3600);
            Scope scope = switch (UiVm.stringify(entry.get(5))) {
                case "always" -> Scope.ALWAYS;
                case "pvp_only" -> Scope.PVP_ONLY;
                case "pvp_grace" -> Scope.PVP_GRACE;
                default -> null;
            };
            Trigger trigger = switch (UiVm.stringify(entry.get(6))) {
                case "interact_accept" -> Trigger.INTERACT_ACCEPT;
                case "consume_finish" -> Trigger.CONSUME_FINISH;
                case "totem_pop" -> Trigger.TOTEM_POP;
                default -> null;
            };
            UseBlockMode block = switch (UiVm.stringify(entry.get(7))) {
                case "none" -> UseBlockMode.NONE;
                case "cooldown" -> UseBlockMode.COOLDOWN;
                case "window" -> UseBlockMode.WINDOW;
                case "any" -> UseBlockMode.ANY;
                default -> null;
            };
            if (seconds == null || uses == null || window == null || scope == null || trigger == null || block == null)
                return null;
            Rule rule = new Rule(enabled, seconds, uses, window, scope, trigger, block);
            if (!rule.isValid()) return null;
            values.add(new UiSettingEditCommand.CooldownRuleEntry(id, rule));
        }
        try { return new UiSettingEditCommand.CooldownRules(values); }
        catch (IllegalArgumentException invalid) { return null; }
    }

    private static Integer nativeRuleInt(Object raw, int lower, int upper) {
        if (!(raw instanceof Number number)) return null;
        double value = number.doubleValue();
        if (!Double.isFinite(value) || value != Math.rint(value) || value < lower || value > upper) return null;
        return (int) value;
    }

    private static UiSettingEditCommand.Gradient nativeGradient(Object raw) {
        if (!(raw instanceof List<?> gradient) || gradient.size() != 3) return null;
        if (!(gradient.get(0) instanceof Boolean enabled) || !(gradient.get(1) instanceof Number angleValue)) return null;
        double angle = angleValue.doubleValue();
        if (!Double.isFinite(angle) || angle < 0 || angle > 360) return null;
        if (!(gradient.get(2) instanceof List<?> entries) || entries.size() < 2 || entries.size() > GradientValue.MAX_STOPS)
            return null;
        List<GradientValue.Stop> stops = new ArrayList<>(entries.size());
        var seen = new HashSet<String>();
        float last = -1f;
        for (int i = 0; i < entries.size(); i++) {
            Object item = entries.get(i);
            if (!(item instanceof List<?> entry) || entry.size() != 4
                    || !(entry.get(0) instanceof String id) || id.isEmpty() || id.length() > GradientValue.MAX_ID_UNITS
                    || !seen.add(id) || !(entry.get(1) instanceof Number positionValue)
                    || !(entry.get(3) instanceof Boolean rainbow)) return null;
            double rawPosition = positionValue.doubleValue();
            if (!Double.isFinite(rawPosition) || rawPosition < 0 || rawPosition > 1) return null;
            float position = (float) rawPosition;
            if (position < last || i == 0 && position != 0f || i == entries.size() - 1 && position != 1f) return null;
            UiSettingEditCommand.Color color = nativeColor(java.util.Arrays.asList(entry.get(2), rainbow));
            if (color == null) return null;
            try {
                stops.add(new GradientValue.Stop(id, position,
                        new ColorValue.Semantic(color.argb(), color.rainbow())));
            } catch (IllegalArgumentException invalid) {
                return null;
            }
            last = position;
        }
        try {
            return new UiSettingEditCommand.Gradient(new GradientValue.Spec(enabled, (float) angle, stops));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid UI setting edit response"); }

    // Evaluated before authored modules. Each callback has a separate full-context decoder.
    // The author receives only decoded values, never the reusable ArrayBuffer.
    static final String BINDER_SOURCE = """
            const bindSettingEdit = (() => {
              const editU8 = bindCall(DataView.prototype.setUint8), editU16 = bindCall(DataView.prototype.setUint16);
              const editU32 = bindCall(DataView.prototype.setUint32), editI32 = bindCall(DataView.prototype.setInt32);
              const editI64 = bindCall(DataView.prototype.setBigInt64), editF32 = bindCall(DataView.prototype.setFloat32);
              const editF64 = bindCall(DataView.prototype.setFloat64);
              const editChar = bindCall(String.prototype.charCodeAt);
              const EditSet = Set, editHas = bindCall(Set.prototype.has), editAdd = bindCall(Set.prototype.add);
              const editPush = bindCall(Array.prototype.push);
              const safeInteger = Number.isSafeInteger, isInteger = Number.isInteger, EditPromise = Promise;
              const editMaxI64 = 9223372036854775807n, editMinI64 = -9223372036854775808n;
              function exactInteger(n) {
                if (typeof n === 'number' && safeInteger(n)) n = asBigInt(n);
                return typeof n === 'bigint' && n >= editMinI64 && n <= editMaxI64 ? n : null;
              }
              function exactArgb(n) {
                const bits = exactInteger(n);
                if (bits === null || bits < -2147483648n || bits > 4294967295n) return null;
                return bits < 0n ? bits + 4294967296n : bits;
              }
              function ruleScope(value) {
                switch (value) {
                  case 'always': return 0;
                  case 'pvp_only': return 1;
                  case 'pvp_grace': return 2;
                  default: return -1;
                }
              }
              function ruleTrigger(value) {
                switch (value) {
                  case 'interact_accept': return 0;
                  case 'consume_finish': return 1;
                  case 'totem_pop': return 2;
                  default: return -1;
                }
              }
              function ruleBlock(value) {
                switch (value) {
                  case 'none': return 0;
                  case 'cooldown': return 1;
                  case 'window': return 2;
                  case 'any': return 3;
                  default: return -1;
                }
              }
              function ruleInteger(value, lower, upper) {
                return isInteger(value) && value >= lower && value <= upper;
              }
              function identity(n, allowZero) {
                const exact = exactInteger(n);
                if (exact === null || exact < (allowZero ? 0n : 1n)) throw new IntrinsicError('Invalid setting edit identity');
                return exact;
              }
              return function(handler, expectedGeneration, expectedInstance) {
            """ + UiScriptPacket.DECODER_SOURCE + String.format(java.util.Locale.ROOT, """
                return function(packet) {
                  const view = new IntrinsicDataView(packet);
                  if (byteLength(view) < %d || getI64(view, 32, true) !== 0n || getI64(view, 56, true) !== 0n) {
                    throw new IntrinsicError('Setting edit requires a full context');
                  }
                  let context;
                  try { context = decodeContext(packet); }
                  finally { inputBase = null; }
                  const revision = packetRevision;
                  const command = apply(handler, undefined, [context]);
                  if (command instanceof EditPromise) return command;
                  let op = 0, binding = 0n, sequence = 0n, operand = 0n;
                  let tag = %d, scalar = null, units = 0;
                  if (command !== null) {
                    if (!isArray(command) || !hasOwn(command, 0)) throw new IntrinsicError('Invalid setting edit command');
                    switch (command[0]) {
                      case 'begin': op = 1; break;
                      case 'preview': op = 2; break;
                      case 'commit': op = 3; break;
                      case 'cancel': op = 4; break;
                      case 'apply': op = 5; break;
                      default: throw new IntrinsicError('Unknown setting edit operation');
                    }
                    const proposal = op === 2 || op === 5;
                    const count = proposal ? 6 : 4;
                    if (command.length !== count) throw new IntrinsicError('Invalid setting edit arity');
                    for (let i = 1; i < count; i++) if (!hasOwn(command, i)) throw new IntrinsicError('Sparse setting edit command');
                    binding = identity(command[1], false);
                    sequence = identity(command[2], false);
                    operand = identity(command[3], op === 1 || op === 5);
                    if (proposal) {
                      const kind = command[4], value = command[5];
                      // A known kind with an invalid proposal becomes null: preview clears
                      // the draft, apply rejects without writing. Unknown kinds are protocol errors.
                      switch (kind) {
                        case 'boolean':
                          if (typeof value === 'boolean') tag = value ? %d : %d;
                          break;
                        case 'i32':
                          if (typeof value === 'number' && isInteger(value) && value >= -2147483648 && value <= 2147483647) {
                            tag = %d; scalar = value;
                          }
                          break;
                        case 'i64':
                          scalar = exactInteger(value);
                          if (scalar !== null) tag = %d;
                          break;
                        case 'f32':
                          if (typeof value === 'number') { tag = %d; scalar = value; }
                          break;
                        case 'f64':
                          if (typeof value === 'number') { tag = %d; scalar = value; }
                          break;
                        case 'text':
                          if (typeof value === 'string' && value.length <= %d) { tag = %d; scalar = value; units = value.length; }
                          break;
                        case 'color': {
                          if (!isArray(value) || value.length !== 2 || !hasOwn(value, 0) || !hasOwn(value, 1)) break;
                          const argb = exactArgb(value[0]), rainbow = value[1];
                          if (argb === null || typeof rainbow !== 'boolean') break;
                          tag = %d;
                          scalar = argb | (rainbow ? 4294967296n : 0n);
                          break;
                        }
                        case 'string-list': {
                          const count = isArray(value) ? value.length : -1;
                          if (!isInteger(count) || count < 0 || count > %d) break;
                          const entries = [], seen = new EditSet(); let size = 0, valid = true;
                          for (let i = 0; i < count; i++) {
                            if (!hasOwn(value, i)) { valid = false; break; }
                            const entry = value[i];
                            if (typeof entry !== 'string' || entry.length === 0 || entry.length > %d
                                || editHas(seen, entry)) { valid = false; break; }
                            editAdd(seen, entry); editPush(entries, entry);
                            size += entry.length + 1;
                          }
                          if (valid) { tag = %d; scalar = entries; units = size; }
                          break;
                        }
                        case 'color-list': {
                          const count = isArray(value) ? value.length : -1;
                          if (!isInteger(count) || count < 0 || count > %d) break;
                          const flat = [], seen = new EditSet();
                          let size = 0, valid = true;
                          for (let i = 0; i < count; i++) {
                            if (!hasOwn(value, i)) { valid = false; break; }
                            const entry = value[i];
                            if (!isArray(entry) || entry.length !== 2 || !hasOwn(entry, 0) || !hasOwn(entry, 1)) {
                              valid = false; break;
                            }
                            const id = entry[0], override = entry[1];
                            if (typeof id !== 'string' || id.length === 0 || id.length > %d || editHas(seen, id)) {
                              valid = false; break;
                            }
                            let mode = 0, argb = 0n;
                            if (override !== null) {
                              if (!isArray(override) || override.length !== 2
                                  || !hasOwn(override, 0) || !hasOwn(override, 1)) { valid = false; break; }
                              const bits = exactArgb(override[0]), rainbow = override[1];
                              if (bits === null || typeof rainbow !== 'boolean') { valid = false; break; }
                              argb = bits; mode = rainbow ? 2 : 1;
                            }
                            editAdd(seen, id); editPush(flat, id, mode, argb);
                            size += id.length + (mode === 0 ? 2 : 4);
                          }
                          if (valid) { tag = %d; scalar = flat; units = size; }
                          break;
                        }
                        case 'cooldown-rules': {
                          const count = isArray(value) ? value.length : -1;
                          if (!isInteger(count) || count < 0 || count > %d) break;
                          const flat = [], seen = new EditSet();
                          let size = 0, valid = true;
                          for (let i = 0; i < count; i++) {
                            if (!hasOwn(value, i)) { valid = false; break; }
                            const entry = value[i];
                            if (!isArray(entry) || entry.length !== 8) { valid = false; break; }
                            for (let j = 0; j < 8; j++) if (!hasOwn(entry, j)) { valid = false; break; }
                            if (!valid) break;
                            const id = entry[0], enabled = entry[1], seconds = entry[2], uses = entry[3], window = entry[4];
                            const scope = ruleScope(entry[5]), trigger = ruleTrigger(entry[6]), block = ruleBlock(entry[7]);
                            if (typeof id !== 'string' || id.length === 0 || id.length > %d || editHas(seen, id)
                                || typeof enabled !== 'boolean' || !ruleInteger(seconds, 0, 3600)
                                || !ruleInteger(uses, 1, 64) || !ruleInteger(window, 0, 3600)
                                || scope < 0 || trigger < 0 || block < 0) { valid = false; break; }
                            editAdd(seen, id);
                            editPush(flat, id, enabled ? 1 : 0, seconds, uses, window, scope, trigger, block);
                            size += id.length + 8;
                          }
                          if (valid) { tag = %d; scalar = flat; units = size; }
                          break;
                        }
                        case 'gradient': {
                          // Exact dense tuples. Capabilities are native read-only metadata, not proposal fields.
                          if (!isArray(value) || value.length !== 3 || !hasOwn(value, 0)
                              || !hasOwn(value, 1) || !hasOwn(value, 2)) break;
                          const enabled = value[0], angle = value[1], stops = value[2];
                          if (typeof enabled !== 'boolean' || typeof angle !== 'number'
                              || !(angle >= 0 && angle <= 360) || !isArray(stops)) break;
                          const count = stops.length;
                          if (!isInteger(count) || count < 2 || count > %d) break;
                          const seen = new EditSet(), flat = [enabled ? 1 : 0, angle];
                          let size = 3, valid = true, last = -1;
                          for (let i = 0; i < count; i++) {
                            if (!hasOwn(stops, i)) { valid = false; break; }
                            const entry = stops[i];
                            if (!isArray(entry) || entry.length !== 4 || !hasOwn(entry, 0)
                                || !hasOwn(entry, 1) || !hasOwn(entry, 2) || !hasOwn(entry, 3)) {
                              valid = false; break;
                            }
                            const id = entry[0], position = entry[1], argb = exactArgb(entry[2]), rainbow = entry[3];
                            if (typeof id !== 'string' || id.length === 0 || id.length > %d || editHas(seen, id)
                                || typeof position !== 'number' || !(position >= 0 && position <= 1)
                                || position < last || (i === 0 && position !== 0)
                                || (i === count - 1 && position !== 1)
                                || argb === null || typeof rainbow !== 'boolean') { valid = false; break; }
                            editAdd(seen, id); editPush(flat, id, position, argb, rainbow ? 1 : 0);
                            size += id.length + 6; last = position;
                          }
                          if (valid) { tag = %d; scalar = flat; units = size; }
                          break;
                        }
                        case 'boolean-group': {
                          // Dense ordered pairs only; never enumerate or serialize arbitrary objects.
                          // Capture each key/value exactly once before writing the private buffer.
                          if (!isArray(value)) break;
                          const count = value.length;
                          if (!isInteger(count) || count < 0 || count > %d) break;
                          const seen = new EditSet(), flat = [];
                          let size = 0, valid = true;
                          for (let i = 0; i < count; i++) {
                            if (!hasOwn(value, i)) { valid = false; break; }
                            const entry = value[i];
                            if (!isArray(entry) || entry.length !== 2 || !hasOwn(entry, 0) || !hasOwn(entry, 1)) {
                              valid = false; break;
                            }
                            const key = entry[0], enabled = entry[1];
                            if (typeof key !== 'string' || key.length === 0 || key.length > %d
                                || typeof enabled !== 'boolean' || editHas(seen, key)) { valid = false; break; }
                            editAdd(seen, key);
                            editPush(flat, key, enabled);
                            size += key.length + 2;
                          }
                          if (valid) { tag = %d; scalar = flat; units = size; }
                          break;
                        }
                        default: throw new IntrinsicError('Unknown setting edit value kind');
                      }
                    }
                  }
                  const total = %d + 2 * units;
                  if (total > byteLength(view)) throw new IntrinsicError('Setting edit response capacity');
                  editU16(view, 4, %d, true);
                  editU8(view, 6, op); editU8(view, 7, tag);
                  editU32(view, 8, total, true); editU32(view, 12, units, true);
                  editI64(view, 16, expectedGeneration, true); editI64(view, 24, expectedInstance, true);
                  editI64(view, 32, revision, true); editI64(view, 40, binding, true);
                  editI64(view, 48, sequence, true); editI64(view, 56, operand, true);
                  editI64(view, 64, 0n, true);
                  switch (tag) {
                    case %d: editI32(view, 64, scalar, true); break;
                    case %d: case %d: editI64(view, 64, scalar, true); break;
                    case %d: editF32(view, 64, scalar, true); break;
                    case %d: editF64(view, 64, scalar, true); break;
                    case %d:
                      for (let i = 0; i < units; i++) editU16(view, %d + 2 * i, editChar(scalar, i), true);
                      break;
                    case %d: {
                      editI64(view, 64, asBigInt(scalar.length), true);
                      let offset = %d;
                      for (let i = 0; i < scalar.length; i++) {
                        const entry = scalar[i];
                        editU16(view, offset, entry.length, true); offset += 2;
                        for (let j = 0; j < entry.length; j++, offset += 2) editU16(view, offset, editChar(entry, j), true);
                      }
                      break;
                    }
                    case %d: {
                      editI64(view, 64, asBigInt(scalar.length / 3), true);
                      let offset = %d;
                      for (let i = 0; i < scalar.length; i += 3) {
                        const id = scalar[i], mode = scalar[i + 1];
                        editU16(view, offset, id.length, true); offset += 2;
                        for (let j = 0; j < id.length; j++, offset += 2) editU16(view, offset, editChar(id, j), true);
                        editU16(view, offset, mode, true); offset += 2;
                        if (mode !== 0) { editU32(view, offset, asNumber(scalar[i + 2]), true); offset += 4; }
                      }
                      break;
                    }
                    case %d: {
                      editI64(view, 64, asBigInt(scalar.length / 8), true);
                      let offset = %d;
                      for (let i = 0; i < scalar.length; i += 8) {
                        const id = scalar[i];
                        editU16(view, offset, id.length, true); offset += 2;
                        for (let j = 0; j < id.length; j++, offset += 2) editU16(view, offset, editChar(id, j), true);
                        for (let j = 1; j < 8; j++, offset += 2) editU16(view, offset, scalar[i + j], true);
                      }
                      break;
                    }
                    case %d: {
                      editI64(view, 64, asBigInt((scalar.length - 2) / 4), true);
                      let offset = %d;
                      editU16(view, offset, scalar[0], true); offset += 2;
                      editF32(view, offset, scalar[1], true); offset += 4;
                      for (let i = 2; i < scalar.length; i += 4) {
                        const id = scalar[i];
                        editU16(view, offset, id.length, true); offset += 2;
                        for (let j = 0; j < id.length; j++, offset += 2) editU16(view, offset, editChar(id, j), true);
                        editF32(view, offset, scalar[i + 1], true); offset += 4;
                        editU32(view, offset, asNumber(scalar[i + 2]), true); offset += 4;
                        editU16(view, offset, scalar[i + 3], true); offset += 2;
                      }
                      break;
                    }
                    case %d: {
                      editI64(view, 64, asBigInt(scalar.length / 2), true);
                      let offset = %d;
                      for (let i = 0; i < scalar.length; i += 2) {
                        const key = scalar[i];
                        editU16(view, offset, key.length, true); offset += 2;
                        for (let j = 0; j < key.length; j++, offset += 2) editU16(view, offset, editChar(key, j), true);
                        editU16(view, offset, scalar[i + 1] ? 1 : 0, true); offset += 2;
                      }
                      break;
                    }
                  }
                  editU32(view, 0, %d, true);
                  return null;
                };
              };
            })();
            """, MAX_RESPONSE_BYTES, NULL, TRUE, FALSE, I32, I64, F32, F64,
            UiSettingEditCommand.MAX_TEXT_UNITS, STRING, COLOR,
            UiSettingEditCommand.StringList.MAX_ENTRIES, UiSettingEditCommand.StringList.MAX_ENTRY_UNITS, STRING_LIST,
            UiSettingEditCommand.ColorList.MAX_ENTRIES, UiSettingEditCommand.ColorList.MAX_ID_UNITS, COLOR_LIST,
            UiSettingEditCommand.CooldownRules.MAX_ENTRIES, UiSettingEditCommand.CooldownRules.MAX_ID_UNITS, COOLDOWN_RULES,
            GradientValue.MAX_STOPS, GradientValue.MAX_ID_UNITS, GRADIENT,
            UiSettingEditCommand.BooleanGroup.MAX_OPTIONS, UiSettingEditCommand.BooleanGroup.MAX_KEY_UNITS, BOOLEAN_GROUP,
            EDIT_HEADER_BYTES, EDIT_VERSION,
            I32, I64, COLOR, F32, F64, STRING, EDIT_HEADER_BYTES,
            STRING_LIST, EDIT_HEADER_BYTES, COLOR_LIST, EDIT_HEADER_BYTES,
            COOLDOWN_RULES, EDIT_HEADER_BYTES, GRADIENT, EDIT_HEADER_BYTES, BOOLEAN_GROUP, EDIT_HEADER_BYTES, EDIT_MAGIC);
}
